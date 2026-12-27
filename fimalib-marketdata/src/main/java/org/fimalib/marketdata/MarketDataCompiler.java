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
import org.fimalib.script.BuildingBlock;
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

    interface Command {
        void execute(Frame frame, MarketData data);
    }

    private interface Calculation {
        BondData.Valuation value(Frame frame, MarketData data, BondData bond);
    }

    private interface CurveCalculation {
        double value(Frame frame, MarketData data, CurveData curve);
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
        ShareCommands shares = new ShareCommands(this);
        SwapCommands swaps = new SwapCommands(this);
        OptionCommands options = new OptionCommands(this, swaps);
        FutureCommands futures = new FutureCommands(this);
        PortfolioCommands portfolios = new PortfolioCommands(this);
        Statement[] body = compiler.withStatements(Map.ofEntries(
                entry("instrument", this::instrument),
                entry("bonds", this::bonds),
                entry("bond", this::bond),
                entry("quote", this::quote),
                entry("quotes", this::quotes),
                entry("bondYield", (child, c) -> this.valuation(child, c, "price")),
                entry("bondPrice", (child, c) -> this.valuation(child, c, "yield")),
                entry("bondSpread", this::bondSpread),
                entry("indexRatio", this::indexRatio),
                entry("breakevenInflation", this::breakevenInflation),
                entry("curve", this::curve),
                entry("zeroRate", this::zeroRate),
                entry("forwardRate", this::forwardRate),
                entry("parRate", this::parRate),
                entry("discountFactor", this::discountFactor),
                entry("adjustedQuotes", shares::adjustedQuotes),
                entry("volatility", shares::volatility),
                entry("correlation", shares::correlation),
                entry("beta", shares::beta),
                entry("swapCurve", swaps::swapCurve),
                entry("swapRate", swaps::swapRate),
                entry("swapValue", swaps::swapValue),
                entry("fraValue", swaps::fraValue),
                entry("floaterPrice", (child, c) -> swaps.floater(child, c, false)),
                entry("floaterSpread", (child, c) -> swaps.floater(child, c, true)),
                entry("optionValue", (child, c) -> options.option(child, c, false)),
                entry("optionVolatility", (child, c) -> options.option(child, c, true)),
                entry("futureOptionValue", (child, c) -> options.futureOption(child, c, false)),
                entry("futureOptionVolatility", (child, c) -> options.futureOption(child, c, true)),
                entry("capValue", (child, c) -> options.cap(child, c, false)),
                entry("capVolatility", (child, c) -> options.cap(child, c, true)),
                entry("swaptionValue", (child, c) -> options.swaption(child, c, false)),
                entry("swaptionVolatility", (child, c) -> options.swaption(child, c, true)),
                entry("conversionFactor", futures::conversionFactor),
                entry("cheapestToDeliver", futures::cheapestToDeliver),
                entry("portfolio", portfolios::portfolio),
                entry("positions", portfolios::positions),
                entry("portfolioValue", portfolios::portfolioValue)),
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

    private static Map.Entry<String, BuildingBlock.StatementCompiler> entry(String name, BuildingBlock.StatementCompiler compiler) {
        return Map.entry(name, compiler);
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
        Expression kind = compiler.formula(element, "kind", Type.STRING);
        Expression country = compiler.formula(element, "country", Type.STRING);
        Expression currency = compiler.formula(element, "currency", Type.STRING);
        Expression from = compiler.formula(element, "maturityFrom", Type.DATE);
        Expression to = compiler.formula(element, "maturityTo", Type.DATE);
        Expression source = compiler.formula(element, "source", Type.STRING);
        Variable into = compiler.target(element, "into", Type.INT_LIST);

        return this.command(element, (frame, data) -> {
            List<Long> found = data.findBonds(isInflation(string(kind, frame)), string(country, frame), string(currency, frame),
                    date(from, frame), date(to, frame), string(source, frame));
            frame.charge(found.size());
            into.store(frame, found);
        });
    }

    private static boolean isInflation(String kind) {
        if (kind == null || kind.equals("nominal")) return false;
        if (kind.equals("inflation")) return true;

        throw new ScriptException("kind must be nominal or inflation, but is " + kind);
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
        Variable sourceName = compiler.target(element, "sourceName", Type.STRING);

        return this.command(element, (frame, data) -> {
            Quote quote = data.readQuote((long) of.number(frame), filter.apply(frame),
                    maxAge == null ? null : (long) maxAge.number(frame));
            into.store(frame, quote.value());
            store(date, frame, quote.date());
            store(sourceName, frame, quote.source());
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

    Function<Frame, SeriesFilter> filter(ScriptElement element, ScriptCompiler compiler) {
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
     * Compiles bondYield and bondPrice.
     * 
     * @param input price for the yield of a price, yield for the price of a yield
     * or of a curve
     */
    private Statement valuation(ScriptElement element, ScriptCompiler compiler, String input) {
        boolean toYield = input.equals("price");
        Expression given = compiler.formula(element, input, Type.DOUBLE);
        if (toYield) {
            return this.valuation(element, compiler, (frame, data, bond) -> bond.value(data.getTradeDate(), given.number(frame), true));
        }

        Expression spread = compiler.formula(element, "spread", Type.DOUBLE);
        Expression inflation = compiler.formula(element, "inflation", Type.DOUBLE);
        if ((given == null) == (element.getAttribute("curve") == null)) throw element.error("Either yield or curve is needed");
        Function<Frame, CurveFilter> curve = this.curveFilter(element, compiler, "curve", "curveSource", "curveQuality", "curveMaxAge");
        if (given != null) {
            for (String name : List.of("spread", "inflation", "curveSource", "curveQuality", "curveMaxAge")) {
                if (element.getAttribute(name) != null) throw element.error(name + " needs a curve");
            }
            return this.valuation(element, compiler, (frame, data, bond) -> bond.value(data.getTradeDate(), given.number(frame), false));
        }

        return this.valuation(element, compiler, (frame, data, bond) -> value(frame, data, bond, curve,
                spread == null ? 0 : spread.number(frame), false, inflation));
    }

    /** Values a bond with a curve. The curves in the database have nominal rates. */
    private static BondData.Valuation value(Frame frame, MarketData data, BondData bond, Function<Frame, CurveFilter> curve,
            double given, boolean toSpread, Expression inflation) {
        boolean linked = bond.linked() != null;
        if (linked && inflation == null) throw new ScriptException(bond.name() + " is linked to inflation, so the expected inflation is needed");
        if (!linked && inflation != null) throw new ScriptException(bond.name() + " is not linked to inflation");

        return bond.value(data.getTradeDate(), data.readCurve(curve.apply(frame)), given, toSpread,
                linked ? data.readInflationIndex(bond).index() : null, linked ? inflation.number(frame) : 0);
    }

    private Statement bondSpread(ScriptElement element, ScriptCompiler compiler) {
        Expression price = compiler.formula(element, "price", Type.DOUBLE);
        Expression inflation = compiler.formula(element, "inflation", Type.DOUBLE);
        Function<Frame, CurveFilter> curve = this.curveFilter(element, compiler, "curve", "curveSource", "curveQuality", "curveMaxAge");

        return this.valuation(element, compiler, (frame, data, bond) -> value(frame, data, bond, curve,
                price.number(frame), true, inflation));
    }

    private Statement indexRatio(ScriptElement element, ScriptCompiler compiler) {
        Expression of = compiler.formula(element, "of", Type.INT);
        Expression source = compiler.formula(element, "source", Type.STRING);
        Expression date = compiler.formula(element, "date", Type.DATE);
        Variable into = compiler.target(element, "into", Type.DOUBLE);
        Variable referenceIndex = compiler.target(element, "referenceIndex", Type.DOUBLE);
        Variable indexSource = compiler.target(element, "sourceName", Type.STRING);

        return this.command(element, (frame, data) -> {
            BondData bond = data.readBond((long) of.number(frame), string(source, frame));
            MarketData.IndexData index = data.readInflationIndex(bond);
            LocalDate day = date == null ? bond.settlement(data.getTradeDate()) : date(date, frame);
            into.store(frame, bond.indexRatio(day, index.index()));
            if (referenceIndex != null) referenceIndex.store(frame, bond.referenceIndex(day, index.index()));
            store(indexSource, frame, index.source());
        });
    }

    private Statement breakevenInflation(ScriptElement element, ScriptCompiler compiler) {
        Expression of = compiler.formula(element, "of", Type.INT);
        Expression source = compiler.formula(element, "source", Type.STRING);
        Expression price = compiler.formula(element, "price", Type.DOUBLE);
        Function<Frame, CurveFilter> curve = this.curveFilter(element, compiler, "curve", "curveSource", "curveQuality", "curveMaxAge");
        Variable into = compiler.target(element, "into", Type.DOUBLE);
        Variable lastMonth = compiler.target(element, "lastMonth", Type.DATE);

        return this.command(element, (frame, data) -> {
            BondData bond = data.readBond((long) of.number(frame), string(source, frame));
            MarketData.IndexData index = data.readInflationIndex(bond);
            into.store(frame, bond.breakevenInflation(data.getTradeDate(), data.readCurve(curve.apply(frame)), price.number(frame),
                    index.index()));
            store(lastMonth, frame, index.index().getLastMonth().atEndOfMonth());
        });
    }

    private Statement valuation(ScriptElement element, ScriptCompiler compiler, Calculation calculation) {
        Expression of = compiler.formula(element, "of", Type.INT);
        Expression source = compiler.formula(element, "source", Type.STRING);
        Variable into = compiler.target(element, "into", Type.DOUBLE);
        Variable settlement = compiler.target(element, "settlement", Type.DATE);
        Variable accrued = compiler.target(element, "accrued", Type.DOUBLE);

        return this.command(element, (frame, data) -> {
            BondData bond = data.readBond((long) of.number(frame), string(source, frame));
            BondData.Valuation result = calculation.value(frame, data, bond);
            into.store(frame, result.value());
            store(settlement, frame, result.settlement());
            store(accrued, frame, result.accrued());
        });
    }

    private Statement curve(ScriptElement element, ScriptCompiler compiler) {
        Function<Frame, CurveFilter> filter = this.curveFilter(element, compiler);
        Variable name = compiler.target(element, "name", Type.STRING);
        Variable currency = compiler.target(element, "currency", Type.STRING);
        Variable kind = compiler.target(element, "kind", Type.STRING);
        Variable compounding = compiler.target(element, "compounding", Type.STRING);
        Variable sourceName = compiler.target(element, "sourceName", Type.STRING);
        Variable date = compiler.target(element, "date", Type.DATE);

        return this.command(element, (frame, data) -> {
            CurveData curve = data.readCurve(filter.apply(frame));
            store(name, frame, curve.name());
            store(currency, frame, curve.currency());
            store(kind, frame, curve.kind());
            store(compounding, frame, curve.compounding());
            store(date, frame, curve.date());
            if (sourceName != null) sourceName.store(frame, data.sourceName(curve.sourceId()));
        });
    }

    private Statement zeroRate(ScriptElement element, ScriptCompiler compiler) {
        Expression term = compiler.formula(element, "term", Type.DOUBLE);
        Expression compounding = compiler.formula(element, "compounding", Type.STRING);
        return this.curveValue(element, compiler, (frame, data, curve) ->
                curve.zeroRate(data.getTradeDate(), term.number(frame), string(compounding, frame)));
    }

    private Statement forwardRate(ScriptElement element, ScriptCompiler compiler) {
        Expression start = compiler.formula(element, "start", Type.DOUBLE);
        Expression term = compiler.formula(element, "term", Type.DOUBLE);
        Expression compounding = compiler.formula(element, "compounding", Type.STRING);
        return this.curveValue(element, compiler, (frame, data, curve) ->
                curve.forwardRate(data.getTradeDate(), start.number(frame), term.number(frame), string(compounding, frame)));
    }

    private Statement parRate(ScriptElement element, ScriptCompiler compiler) {
        Expression term = compiler.formula(element, "term", Type.DOUBLE);
        return this.curveValue(element, compiler, (frame, data, curve) -> curve.parRate(term.number(frame)));
    }

    private Statement discountFactor(ScriptElement element, ScriptCompiler compiler) {
        Expression to = compiler.formula(element, "to", Type.DATE);
        return this.curveValue(element, compiler, (frame, data, curve) ->
                curve.discountFactor(data.getTradeDate(), date(to, frame)));
    }

    private Statement curveValue(ScriptElement element, ScriptCompiler compiler, CurveCalculation calculation) {
        Function<Frame, CurveFilter> filter = this.curveFilter(element, compiler);
        Variable into = compiler.target(element, "into", Type.DOUBLE);
        Variable date = compiler.target(element, "date", Type.DATE);

        return this.command(element, (frame, data) -> {
            CurveData curve = data.readCurve(filter.apply(frame));
            into.store(frame, calculation.value(frame, data, curve));
            store(date, frame, curve.date());
        });
    }

    private Function<Frame, CurveFilter> curveFilter(ScriptElement element, ScriptCompiler compiler) {
        return this.curveFilter(element, compiler, "of", "source", "quality", "maxAge");
    }

    Function<Frame, CurveFilter> curveFilter(ScriptElement element, ScriptCompiler compiler, String curveName,
            String sourceName, String qualityName, String maxAgeName) {
        Expression curve = compiler.formula(element, curveName, Type.INT);
        Expression source = compiler.formula(element, sourceName, Type.STRING);
        Expression quality = compiler.formula(element, qualityName, Type.STRING);
        Expression maxAge = compiler.formula(element, maxAgeName, Type.INT);

        return frame -> new CurveFilter((long) curve.number(frame), string(source, frame), string(quality, frame),
                maxAge == null ? 0 : (long) maxAge.number(frame));
    }

    MarketData data(Frame frame) {
        return this.session.apply(frame.getRun());
    }

    Statement command(ScriptElement element, Command command) {
        return new Statement(element) {
            @Override
            protected void execute(Frame frame) {
                frame.charge(COST);
                frame.flush();
                command.execute(frame, MarketDataCompiler.this.data(frame));
            }
        };
    }

    static void store(Variable variable, Frame frame, Object value) {
        if (variable != null) variable.store(frame, value);
    }

    static String string(Expression formula, Frame frame) {
        return formula == null ? null : (String) formula.object(frame);
    }

    static LocalDate date(Expression formula, Frame frame) {
        return formula == null ? null : (LocalDate) formula.object(frame);
    }
}
