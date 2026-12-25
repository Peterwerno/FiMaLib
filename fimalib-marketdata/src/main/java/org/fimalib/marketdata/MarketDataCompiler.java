/*
 * Copyright (C) 2026 Peter Werno.
 *
 * This library is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Lesser General Public
 * License as published by the Free Software Foundation; either
 * version 2.1 of the License, or (at your option) any later version.
 *
 * This library is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the GNU
 * Lesser General Public License for more details.
 *
 * You should have received a copy of the GNU Lesser General Public
 * License along with this library; if not, write to the Free Software
 * Foundation, Inc., 51 Franklin Street, Fifth Floor, Boston,
 * MA 02110-1301  USA
 */
package org.fimalib.marketdata;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import org.fimalib.script.Expression;
import org.fimalib.script.Frame;
import org.fimalib.script.ScriptCompiler;
import org.fimalib.script.ScriptElement;
import org.fimalib.script.ScriptException;
import org.fimalib.script.ScriptRun;
import org.fimalib.script.Statement;
import org.fimalib.script.Type;
import org.fimalib.script.Variable;

/**
 * Translates the element marketdata and the commands in it.
 * 
 * @author Peter Werno
 */
final class MarketDataCompiler {
    /** Calculation steps counted for a command, because it reads from the database */
    private static final int COST = 1000;

    private interface Command {
        void execute(Frame frame, MarketData data);
    }

    private final Function<ScriptRun, MarketData> session;

    /**
     * @param session returns the access to the database for a run
     */
    MarketDataCompiler(Function<ScriptRun, MarketData> session) {
        this.session = session;
    }

    Statement compile(ScriptElement element, ScriptCompiler compiler) {
        Expression tradeDate = compiler.formula(element, "tradeDate", Type.DATE);
        Expression knownAt = compiler.formula(element, "knownAt", Type.STRING);
        Statement[] body = compiler.withStatements(Map.of(
                "instrument", this::instrument,
                "bonds", this::bonds,
                "bond", this::bond,
                "quote", this::quote,
                "quotes", this::quotes,
                "bondYield", (child, c) -> this.valuation(child, c, true),
                "bondPrice", (child, c) -> this.valuation(child, c, false)),
                () -> compiler.compileAll(element.getChildren()));

        return new Statement(element, tradeDate) {
            @Override
            protected void execute(Frame frame) {
                LocalDate date = (LocalDate) tradeDate.object(frame);
                LocalDateTime time = knownAt == null ? null : parseTime(string(knownAt, frame));
                MarketData data = MarketDataCompiler.this.session.apply(frame.getRun());
                MarketData.Context before = data.enter(date, time);
                try {
                    executeAll(body, frame);
                }
                finally {
                    data.leave(before);
                }
            }
        };
    }

    private static LocalDateTime parseTime(String text) {
        try {
            return OffsetDateTime.parse(text).withOffsetSameInstant(ZoneOffset.UTC).toLocalDateTime();
        }
        catch (DateTimeParseException ex) {
            throw new ScriptException("knownAt must be a time with its zone, such as 2026-12-23T18:00:00Z");
        }
    }

    private Statement instrument(ScriptElement element, ScriptCompiler compiler) {
        Expression code = compiler.formula(element, "code", Type.STRING);
        Expression name = compiler.formula(element, "name", Type.STRING);
        if ((code == null) == (name == null)) throw element.error("Either code or name is needed");
        Variable into = compiler.target(element, "into", Type.INT);

        return this.command(element, (frame, data) -> into.store(frame, code != null
                ? data.findCode(string(code, frame)) : data.findName(string(name, frame))));
    }

    private Statement bonds(ScriptElement element, ScriptCompiler compiler) {
        Expression country = compiler.formula(element, "country", Type.STRING);
        Expression currency = compiler.formula(element, "currency", Type.STRING);
        Expression from = compiler.formula(element, "maturityFrom", Type.DATE);
        Expression to = compiler.formula(element, "maturityTo", Type.DATE);
        Expression source = compiler.formula(element, "source", Type.STRING);
        Variable into = compiler.target(element, "into", Type.INT_LIST);

        return this.command(element, (frame, data) -> {
            List<Long> found = data.findBonds(string(country, frame), string(currency, frame),
                    date(from, frame), date(to, frame), string(source, frame));
            frame.charge(found.size());
            into.store(frame, found);
        });
    }

    private Statement bond(ScriptElement element, ScriptCompiler compiler) {
        Expression of = compiler.formula(element, "of", Type.INT);
        Expression source = compiler.formula(element, "source", Type.STRING);
        Variable name = compiler.target(element, "name", Type.STRING);
        Variable currency = compiler.target(element, "currency", Type.STRING);
        Variable coupon = compiler.target(element, "coupon", Type.DOUBLE);
        Variable start = compiler.target(element, "start", Type.DATE);
        Variable maturity = compiler.target(element, "maturity", Type.DATE);

        return this.command(element, (frame, data) -> {
            BondData bond = data.readBond((long) of.number(frame), string(source, frame));
            store(name, frame, bond.name());
            store(currency, frame, bond.currency());
            store(coupon, frame, bond.coupon());
            store(start, frame, bond.start());
            store(maturity, frame, bond.maturity());
        });
    }

    private Statement quote(ScriptElement element, ScriptCompiler compiler) {
        Expression of = compiler.formula(element, "of", Type.INT);
        Expression maxAge = compiler.formula(element, "maxAge", Type.INT);
        Function<Frame, SeriesFilter> filter = this.filter(element, compiler);
        Variable into = compiler.target(element, "into", Type.DOUBLE);
        Variable date = compiler.target(element, "date", Type.DATE);

        return this.command(element, (frame, data) -> {
            Quote quote = data.readQuote((long) of.number(frame), filter.apply(frame),
                    maxAge == null ? null : (long) maxAge.number(frame));
            into.store(frame, quote.value());
            store(date, frame, quote.date());
        });
    }

    private Statement quotes(ScriptElement element, ScriptCompiler compiler) {
        Expression of = compiler.formula(element, "of", Type.INT);
        Expression from = compiler.formula(element, "from", Type.DATE);
        Expression to = compiler.formula(element, "to", Type.DATE);
        Function<Frame, SeriesFilter> filter = this.filter(element, compiler);
        Variable dates = compiler.target(element, "dates", Type.DATE_LIST);
        Variable values = compiler.target(element, "values", Type.DOUBLE_LIST);

        return this.command(element, (frame, data) -> {
            List<Quote> found = data.readQuotes((long) of.number(frame), filter.apply(frame),
                    date(from, frame), date(to, frame));
            frame.charge(found.size());
            List<Object> foundDates = new ArrayList<>(found.size());
            List<Object> foundValues = new ArrayList<>(found.size());
            for (Quote quote : found) {
                foundDates.add(quote.date());
                foundValues.add(quote.value());
            }
            dates.store(frame, foundDates);
            values.store(frame, foundValues);
        });
    }

    private Function<Frame, SeriesFilter> filter(ScriptElement element, ScriptCompiler compiler) {
        Expression source = compiler.formula(element, "source", Type.STRING);
        Expression priceType = compiler.formula(element, "priceType", Type.STRING);
        Expression closing = compiler.formula(element, "closing", Type.STRING);
        Expression quality = compiler.formula(element, "quality", Type.STRING);
        Expression selection = compiler.formula(element, "selection", Type.STRING);
        Expression measure = compiler.formula(element, "measure", Type.STRING);
        Expression quotation = compiler.formula(element, "quotation", Type.STRING);
        Expression frequency = compiler.formula(element, "frequency", Type.STRING);
        Expression venue = compiler.formula(element, "venue", Type.STRING);
        if (selection != null && (source != null || priceType != null || closing != null || quality != null)) {
            throw element.error("A selection already contains source, priceType, closing and quality");
        }

        return frame -> new SeriesFilter(string(source, frame), string(priceType, frame), string(closing, frame),
                string(quality, frame), string(selection, frame), string(measure, frame), string(quotation, frame),
                string(frequency, frame), string(venue, frame));
    }

    /**
     * @param toYield true for the yield of a price, false for the price of a yield
     */
    private Statement valuation(ScriptElement element, ScriptCompiler compiler, boolean toYield) {
        Expression of = compiler.formula(element, "of", Type.INT);
        Expression given = compiler.formula(element, toYield ? "price" : "yield", Type.DOUBLE);
        Expression source = compiler.formula(element, "source", Type.STRING);
        Variable into = compiler.target(element, "into", Type.DOUBLE);
        Variable settlement = compiler.target(element, "settlement", Type.DATE);
        Variable accrued = compiler.target(element, "accrued", Type.DOUBLE);

        return this.command(element, (frame, data) -> {
            BondData bond = data.readBond((long) of.number(frame), string(source, frame));
            BondData.Valuation result = bond.value(data.getTradeDate(), given.number(frame), toYield);
            into.store(frame, result.value());
            store(settlement, frame, result.settlement());
            store(accrued, frame, result.accrued());
        });
    }

    private Statement command(ScriptElement element, Command command) {
        return new Statement(element) {
            @Override
            protected void execute(Frame frame) {
                frame.charge(COST);
                frame.flush();
                command.execute(frame, MarketDataCompiler.this.session.apply(frame.getRun()));
            }
        };
    }

    private static void store(Variable variable, Frame frame, Object value) {
        if (variable != null) variable.store(frame, value);
    }

    private static String string(Expression formula, Frame frame) {
        return formula == null ? null : (String) formula.object(frame);
    }

    private static LocalDate date(Expression formula, Frame frame) {
        return formula == null ? null : (LocalDate) formula.object(frame);
    }
}
