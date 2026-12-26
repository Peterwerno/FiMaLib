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
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import org.fimalib.portfolio.Booking;
import org.fimalib.portfolio.Portfolio;
import org.fimalib.portfolio.Positions;
import org.fimalib.script.Expression;
import org.fimalib.script.Frame;
import org.fimalib.script.ScriptCompiler;
import org.fimalib.script.ScriptElement;
import org.fimalib.script.ScriptException;
import org.fimalib.script.Statement;
import org.fimalib.script.Type;
import org.fimalib.script.Variable;

/**
 * Translates the commands for portfolios: portfolio, positions and
 * portfolioValue. They only see portfolios the user may read.
 * 
 * @author Peter Werno
 */
final class PortfolioCommands {
    private interface Column {
        Object get(PortfolioValuation.Line line);
    }

    private final MarketDataCompiler commands;

    PortfolioCommands(MarketDataCompiler commands) {
        this.commands = commands;
    }

    Statement portfolio(ScriptElement element, ScriptCompiler compiler) {
        Expression name = compiler.formula(element, "name", Type.STRING);
        Variable into = compiler.target(element, "into", Type.INT);
        Variable currency = compiler.target(element, "currency", Type.STRING);

        return this.commands.command(element, (frame, data) -> {
            Portfolio portfolio = data.readPortfolio(store -> store.find(MarketDataCompiler.string(name, frame)));
            into.store(frame, portfolio.id());
            MarketDataCompiler.store(currency, frame, portfolio.currency());
        });
    }

    Statement positions(ScriptElement element, ScriptCompiler compiler) {
        Expression of = compiler.formula(element, "of", Type.INT);
        Variable instruments = compiler.target(element, "instruments", Type.INT_LIST);
        Variable names = compiler.target(element, "names", Type.STRING_LIST);
        Variable kinds = compiler.target(element, "kinds", Type.STRING_LIST);
        Variable quantities = compiler.target(element, "quantities", Type.DOUBLE_LIST);
        Variable currencies = compiler.target(element, "currencies", Type.STRING_LIST);

        return this.commands.command(element, (frame, data) -> {
            List<Booking> bookings = bookings((long) of.number(frame), frame, data);
            List<Object> foundInstruments = new ArrayList<>();
            List<Object> foundNames = new ArrayList<>();
            List<Object> foundKinds = new ArrayList<>();
            List<Object> foundQuantities = new ArrayList<>();
            List<Object> foundCurrencies = new ArrayList<>();
            Positions.of(bookings, data.getTradeDate()).quantities().forEach((holding, quantity) -> {
                foundInstruments.add(holding.id());
                foundNames.add(holding.name());
                foundKinds.add(PortfolioValuation.code(holding.kind()));
                foundQuantities.add(quantity.doubleValue());
                foundCurrencies.add(holding.currency());
            });
            MarketDataCompiler.store(instruments, frame, foundInstruments);
            MarketDataCompiler.store(names, frame, foundNames);
            MarketDataCompiler.store(kinds, frame, foundKinds);
            MarketDataCompiler.store(quantities, frame, foundQuantities);
            MarketDataCompiler.store(currencies, frame, foundCurrencies);
        });
    }

    private static List<Booking> bookings(long portfolio, Frame frame, MarketData data) {
        List<Booking> bookings = data.readPortfolio(store -> store.readBookings(portfolio, data.getTradeDate(), data.getKnownAt()));
        frame.charge(bookings.size());
        return bookings;
    }

    Statement portfolioValue(ScriptElement element, ScriptCompiler compiler) {
        Expression of = compiler.formula(element, "of", Type.INT);
        Function<Frame, SeriesFilter> filter = this.commands.filter(element, compiler);
        Expression maxAge = compiler.formula(element, "maxAge", Type.INT);
        Expression eventSource = compiler.formula(element, "eventSource", Type.STRING);
        Expression currencies = compiler.formula(element, "exchangeCurrencies", Type.STRING_LIST);
        Expression rates = compiler.formula(element, "exchangeRates", Type.DOUBLE_LIST);
        if ((currencies == null) != (rates == null)) throw element.error("exchangeCurrencies and exchangeRates belong together");
        Function<Frame, CurveFilter> discount = element.getAttribute("discountCurve") == null ? null
                : this.commands.curveFilter(element, compiler, "discountCurve", "curveSource", "curveQuality", "curveMaxAge");
        Expression conventions = compiler.formula(element, "conventions", Type.STRING_LIST);
        Expression forwardCurves = compiler.formula(element, "forwardCurves", Type.INT_LIST);
        if ((conventions == null) != (forwardCurves == null)) throw element.error("conventions and forwardCurves belong together");
        if (forwardCurves != null && discount == null) throw element.error("forwardCurves need a discountCurve");
        Expression floaterSpread = compiler.formula(element, "floaterSpread", Type.DOUBLE);
        Expression fixingRates = compiler.formula(element, "fixingRates", Type.STRING_LIST);
        Expression fixingDates = compiler.formula(element, "fixingDates", Type.DATE_LIST);
        Expression fixings = compiler.formula(element, "fixings", Type.DOUBLE_LIST);
        if ((fixingRates == null) != (fixings == null) || (fixingDates == null) != (fixings == null)) {
            throw element.error("fixingRates, fixingDates and fixings belong together");
        }
        Expression volatilityOf = compiler.formula(element, "volatilityOf", Type.STRING_LIST);
        Expression volatilities = compiler.formula(element, "volatilities", Type.DOUBLE_LIST);
        Expression volatilityTypes = compiler.formula(element, "volatilityTypes", Type.STRING_LIST);
        Expression shifts = compiler.formula(element, "shifts", Type.DOUBLE_LIST);
        if ((volatilityOf == null) != (volatilities == null)) throw element.error("volatilityOf and volatilities belong together");
        if (volatilities == null && (volatilityTypes != null || shifts != null)) throw element.error("volatilityTypes and shifts need volatilities");
        Expression optionCurves = compiler.formula(element, "optionCurves", Type.INT_LIST);
        if (optionCurves != null && discount == null) throw element.error("optionCurves need a discountCurve");
        Expression dividendInstruments = compiler.formula(element, "dividendInstruments", Type.INT_LIST);
        Expression dividendDates = compiler.formula(element, "dividendDates", Type.DATE_LIST);
        Expression dividends = compiler.formula(element, "dividends", Type.DOUBLE_LIST);
        if ((dividendInstruments == null) != (dividends == null) || (dividendDates == null) != (dividends == null)) {
            throw element.error("dividendInstruments, dividendDates and dividends belong together");
        }
        Expression yieldInstruments = compiler.formula(element, "yieldInstruments", Type.INT_LIST);
        Expression dividendYields = compiler.formula(element, "dividendYields", Type.DOUBLE_LIST);
        if ((yieldInstruments == null) != (dividendYields == null)) throw element.error("yieldInstruments and dividendYields belong together");
        Expression fixingSource = compiler.formula(element, "fixingSource", Type.STRING);
        boolean ownFilter = List.of("source", "priceType", "closing", "quality", "selection").stream()
                .anyMatch(name -> element.getAttribute(name) != null);

        Variable into = compiler.target(element, "into", Type.DOUBLE);
        Map<Variable, Column> columns = new HashMap<>();
        this.column(columns, element, compiler, "instruments", Type.INT_LIST, PortfolioValuation.Line::instrument);
        this.column(columns, element, compiler, "names", Type.STRING_LIST, PortfolioValuation.Line::name);
        this.column(columns, element, compiler, "kinds", Type.STRING_LIST, PortfolioValuation.Line::kind);
        this.column(columns, element, compiler, "quantities", Type.DOUBLE_LIST, PortfolioValuation.Line::quantity);
        this.column(columns, element, compiler, "prices", Type.DOUBLE_LIST, PortfolioValuation.Line::price);
        this.column(columns, element, compiler, "priceDates", Type.DATE_LIST, PortfolioValuation.Line::priceDate);
        this.column(columns, element, compiler, "accrued", Type.DOUBLE_LIST, PortfolioValuation.Line::accrued);
        this.column(columns, element, compiler, "due", Type.DOUBLE_LIST, PortfolioValuation.Line::due);
        this.column(columns, element, compiler, "values", Type.DOUBLE_LIST, PortfolioValuation.Line::value);
        this.column(columns, element, compiler, "currencies", Type.STRING_LIST, PortfolioValuation.Line::currency);
        this.column(columns, element, compiler, "deltas", Type.DOUBLE_LIST, line -> line.greeks().delta());
        this.column(columns, element, compiler, "gammas", Type.DOUBLE_LIST, line -> line.greeks().gamma());
        this.column(columns, element, compiler, "vegas", Type.DOUBLE_LIST, line -> line.greeks().vega());
        this.column(columns, element, compiler, "thetas", Type.DOUBLE_LIST, line -> line.greeks().theta());
        this.column(columns, element, compiler, "rhos", Type.DOUBLE_LIST, line -> line.greeks().rho());
        Variable baseValues = compiler.target(element, "baseValues", Type.DOUBLE_LIST);
        Variable messages = compiler.target(element, "messages", Type.STRING_LIST);

        return this.commands.command(element, (frame, data) -> {
            long id = (long) of.number(frame);
            Portfolio portfolio = data.readPortfolio(store -> store.get(id));
            Map<String, Double> exchange = new HashMap<>();
            if (rates != null) {
                List<?> codes = currencies.list(frame);
                List<?> given = rates.list(frame);
                SwapCommands.checkSizes("exchangeCurrencies", codes, "exchangeRates", given);
                for (int i = 0; i < codes.size(); i++) {
                    double rate = SwapCommands.number(given.get(i));
                    if (!(rate > 0)) throw new ScriptException("Exchange rates must be greater than 0, but one is " + rate);
                    if (exchange.put((String) codes.get(i), rate) != null) throw new ScriptException("Two exchange rates for " + codes.get(i));
                }
            }
            if (exchange.containsKey(portfolio.currency())) throw new ScriptException(portfolio.currency() + " is the currency of the portfolio and needs no exchange rate");
            exchange.put(portfolio.currency(), 1.0);

            CurveData discountCurve = discount == null ? null : data.readCurve(discount.apply(frame));
            Map<String, CurveData> curvesOfOptions = new HashMap<>();
            if (discountCurve != null) curvesOfOptions.put(discountCurve.currency(), discountCurve);
            if (optionCurves != null) {
                CurveFilter settings = discount.apply(frame);
                for (Object number : optionCurves.list(frame)) {
                    CurveData curve = data.readCurve(new CurveFilter((Long) number, settings.source(), settings.quality(), settings.maxAge()));
                    if (curvesOfOptions.put(curve.currency(), curve) != null) throw new ScriptException("Two curves for options in " + curve.currency());
                }
            }

            Map<String, CurveData> forwards = new HashMap<>();
            if (conventions != null) {
                List<?> codes = conventions.list(frame);
                List<?> numbers = forwardCurves.list(frame);
                SwapCommands.checkSizes("conventions", codes, "forwardCurves", numbers);
                CurveFilter settings = discount.apply(frame);
                for (int i = 0; i < codes.size(); i++) {
                    forwards.put((String) codes.get(i), data.readCurve(new CurveFilter((Long) numbers.get(i), settings.source(),
                            settings.quality(), settings.maxAge())));
                }
            }
            Map<String, Map<LocalDate, Double>> given = new HashMap<>();
            if (fixings != null) {
                List<?> names = fixingRates.list(frame);
                List<?> dates = fixingDates.list(frame);
                List<?> values = fixings.list(frame);
                SwapCommands.checkSizes("fixingRates", names, "fixings", values);
                SwapCommands.checkSizes("fixingDates", dates, "fixings", values);
                for (int i = 0; i < names.size(); i++) {
                    given.computeIfAbsent((String) names.get(i), name -> new HashMap<>()).put((LocalDate) dates.get(i), SwapCommands.number(values.get(i)));
                }
            }

            SeriesFilter prices = ownFilter || portfolio.selection() == null ? filter.apply(frame)
                    : new SeriesFilter(null, null, null, null, portfolio.selection(), null, null, null, null);
            PortfolioValuation valuation = new PortfolioValuation(frame, data, id, bookings(id, frame, data),
                    new PortfolioValuation.Settings(prices, maxAge == null ? null : (long) maxAge.number(frame),
                            MarketDataCompiler.string(eventSource, frame), discountCurve,
                            forwards, given, MarketDataCompiler.string(fixingSource, frame),
                            floaterSpread == null ? 0 : floaterSpread.number(frame),
                            curvesOfOptions, volatilities == null ? Map.of() : volatilities(volatilityOf.list(frame), volatilities.list(frame),
                                    volatilityTypes == null ? null : volatilityTypes.list(frame), shifts == null ? null : shifts.list(frame)),
                            dividends == null ? Map.of() : dividends(dividendInstruments.list(frame), dividendDates.list(frame), dividends.list(frame)),
                            dividendYields == null ? Map.of() : yields(yieldInstruments.list(frame), dividendYields.list(frame))));
            List<PortfolioValuation.Line> lines = valuation.calculate();

            double total = 0;
            List<Object> converted = new ArrayList<>();
            for (PortfolioValuation.Line line : lines) {
                Double rate = exchange.get(line.currency());
                if (rate == null) throw new ScriptException("No exchange rate from " + line.currency() + " to " + portfolio.currency());
                converted.add(line.value() * rate);
                total += line.value() * rate;
            }
            into.store(frame, total);
            columns.forEach((variable, column) -> {
                List<Object> values = new ArrayList<>(lines.size());
                lines.forEach(line -> values.add(column.get(line)));
                variable.store(frame, values);
            });
            MarketDataCompiler.store(baseValues, frame, converted);
            MarketDataCompiler.store(messages, frame, new ArrayList<Object>(valuation.getMessages()));
        });
    }

    private static Map<String, PortfolioValuation.GivenVolatility> volatilities(List<?> names, List<?> values, List<?> types, List<?> shifts) {
        SwapCommands.checkSizes("volatilityOf", names, "volatilities", values);
        if (types != null) SwapCommands.checkSizes("volatilityOf", names, "volatilityTypes", types);
        if (shifts != null) SwapCommands.checkSizes("volatilityOf", names, "shifts", shifts);
        Map<String, PortfolioValuation.GivenVolatility> volatilities = new HashMap<>();
        for (int i = 0; i < names.size(); i++) {
            String type = types == null ? null : (String) types.get(i);
            if (type != null && !type.equals("normal") && !type.equals("lognormal")) {
                throw new ScriptException("volatilityTypes must be lognormal or normal, but one is " + type);
            }
            if (volatilities.put((String) names.get(i), new PortfolioValuation.GivenVolatility(SwapCommands.number(values.get(i)), type,
                    shifts == null ? 0 : SwapCommands.number(shifts.get(i)))) != null) {
                throw new ScriptException("Two volatilities of " + names.get(i));
            }
        }

        return volatilities;
    }

    private static Map<Long, Map<LocalDate, Double>> dividends(List<?> instruments, List<?> dates, List<?> amounts) {
        SwapCommands.checkSizes("dividendInstruments", instruments, "dividends", amounts);
        SwapCommands.checkSizes("dividendDates", dates, "dividends", amounts);
        Map<Long, Map<LocalDate, Double>> dividends = new HashMap<>();
        for (int i = 0; i < instruments.size(); i++) {
            dividends.computeIfAbsent((Long) instruments.get(i), key -> new HashMap<>()).merge((LocalDate) dates.get(i),
                    SwapCommands.number(amounts.get(i)), Double::sum);
        }

        return dividends;
    }

    private static Map<Long, Double> yields(List<?> instruments, List<?> values) {
        SwapCommands.checkSizes("yieldInstruments", instruments, "dividendYields", values);
        Map<Long, Double> yields = new HashMap<>();
        for (int i = 0; i < instruments.size(); i++) yields.put((Long) instruments.get(i), SwapCommands.number(values.get(i)));

        return yields;
    }

    private void column(Map<Variable, Column> columns, ScriptElement element, ScriptCompiler compiler, String name, Type type, Column column) {
        Variable variable = compiler.target(element, name, type);
        if (variable != null) columns.put(variable, column);
    }
}
