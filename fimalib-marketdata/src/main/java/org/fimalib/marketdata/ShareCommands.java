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
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.function.Function;
import java.util.function.Supplier;
import org.fimalib.instrument.equity.PriceHistory;
import org.fimalib.instrument.equity.ReturnAnalysis;
import org.fimalib.instrument.equity.ReturnPeriod;
import org.fimalib.script.Expression;
import org.fimalib.script.Frame;
import org.fimalib.script.ScriptCompiler;
import org.fimalib.script.ScriptElement;
import org.fimalib.script.ScriptException;
import org.fimalib.script.Statement;
import org.fimalib.script.Type;
import org.fimalib.script.Variable;

/**
 * Translates the commands for shares and equity indices: adjustedQuotes,
 * volatility, correlation and beta.
 * 
 * @author Peter Werno
 */
final class ShareCommands {
    /** Which prices to read, and how to adjust them */
    private interface PriceReader {
        PriceHistory read(Frame frame, MarketData data, long instrument, String source);
    }

    private final MarketDataCompiler commands;

    ShareCommands(MarketDataCompiler commands) {
        this.commands = commands;
    }

    Statement adjustedQuotes(ScriptElement element, ScriptCompiler compiler) {
        Expression of = compiler.formula(element, "of", Type.INT);
        Expression source = compiler.formula(element, "source", Type.STRING);
        PriceReader reader = reader(element, compiler);
        Variable dates = compiler.target(element, "dates", Type.DATE_LIST);
        Variable values = compiler.target(element, "values", Type.DOUBLE_LIST);

        return this.commands.command(element, (frame, data) -> {
            PriceHistory history = reader.read(frame, data, (long) of.number(frame), MarketDataCompiler.string(source, frame));
            Collection<Double> prices = history.getPrices().values();
            dates.store(frame, new ArrayList<Object>(history.getPrices().keySet()));
            values.store(frame, new ArrayList<Object>(prices));
        });
    }

    Statement volatility(ScriptElement element, ScriptCompiler compiler) {
        Expression of = compiler.formula(element, "of", Type.INT);
        Expression source = compiler.formula(element, "source", Type.STRING);
        PriceReader reader = reader(element, compiler);
        Function<Frame, ReturnAnalysis> analysis = analysis(element, compiler);
        Variable into = compiler.target(element, "into", Type.DOUBLE);
        Variable observations = compiler.target(element, "observations", Type.INT);

        return this.commands.command(element, (frame, data) -> {
            PriceHistory prices = reader.read(frame, data, (long) of.number(frame), MarketDataCompiler.string(source, frame));
            ReturnAnalysis.Estimate result = calculate(() -> analysis.apply(frame).getVolatility(prices));
            into.store(frame, result.value());
            MarketDataCompiler.store(observations, frame, (long) result.observations());
        });
    }

    Statement correlation(ScriptElement element, ScriptCompiler compiler) {
        Expression of = compiler.formula(element, "of", Type.INT);
        Expression source = compiler.formula(element, "source", Type.STRING);
        Expression with = compiler.formula(element, "with", Type.INT);
        Expression withSource = compiler.formula(element, "withSource", Type.STRING);
        PriceReader reader = reader(element, compiler);
        Function<Frame, ReturnAnalysis> analysis = analysis(element, compiler);
        Variable into = compiler.target(element, "into", Type.DOUBLE);
        Variable observations = compiler.target(element, "observations", Type.INT);

        return this.commands.command(element, (frame, data) -> {
            PriceHistory first = reader.read(frame, data, (long) of.number(frame), MarketDataCompiler.string(source, frame));
            PriceHistory second = reader.read(frame, data, (long) with.number(frame), MarketDataCompiler.string(withSource, frame));
            ReturnAnalysis.Estimate result = calculate(() -> analysis.apply(frame).getCorrelation(first, second));
            into.store(frame, result.value());
            MarketDataCompiler.store(observations, frame, (long) result.observations());
        });
    }

    Statement beta(ScriptElement element, ScriptCompiler compiler) {
        Expression of = compiler.formula(element, "of", Type.INT);
        Expression source = compiler.formula(element, "source", Type.STRING);
        Expression market = compiler.formula(element, "market", Type.INT);
        Expression marketSource = compiler.formula(element, "marketSource", Type.STRING);
        Expression riskFree = compiler.formula(element, "riskFree", Type.DOUBLE);
        PriceReader reader = reader(element, compiler);
        Function<Frame, ReturnAnalysis> analysis = analysis(element, compiler);
        Variable into = compiler.target(element, "into", Type.DOUBLE);
        Variable error = compiler.target(element, "error", Type.DOUBLE);
        Variable alpha = compiler.target(element, "alpha", Type.DOUBLE);
        Variable alphaError = compiler.target(element, "alphaError", Type.DOUBLE);
        Variable rSquared = compiler.target(element, "rSquared", Type.DOUBLE);
        Variable observations = compiler.target(element, "observations", Type.INT);
        // Without it, alpha would contain the interest on the part that is not explained by beta
        if (riskFree == null && (alpha != null || alphaError != null)) throw element.error("alpha needs riskFree");

        return this.commands.command(element, (frame, data) -> {
            PriceHistory share = reader.read(frame, data, (long) of.number(frame), MarketDataCompiler.string(source, frame));
            PriceHistory index = reader.read(frame, data, (long) market.number(frame), MarketDataCompiler.string(marketSource, frame));
            double rate = riskFree == null ? 0 : riskFree.number(frame);
            ReturnAnalysis.MarketModel result = calculate(() -> analysis.apply(frame).getMarketModel(share, index, date -> rate));
            into.store(frame, result.beta());
            MarketDataCompiler.store(error, frame, result.betaError());
            MarketDataCompiler.store(alpha, frame, result.alpha());
            MarketDataCompiler.store(alphaError, frame, result.alphaError());
            MarketDataCompiler.store(rSquared, frame, result.rSquared());
            MarketDataCompiler.store(observations, frame, (long) result.observations());
        });
    }

    private static PriceReader reader(ScriptElement element, ScriptCompiler compiler) {
        Expression from = compiler.formula(element, "from", Type.DATE);
        Expression to = compiler.formula(element, "to", Type.DATE);
        Expression returns = compiler.formula(element, "returns", Type.STRING);
        Expression priceType = compiler.formula(element, "priceType", Type.STRING);
        Expression closing = compiler.formula(element, "closing", Type.STRING);
        Expression quality = compiler.formula(element, "quality", Type.STRING);
        Expression eventSource = compiler.formula(element, "eventSource", Type.STRING);

        return (frame, data, instrument, source) -> {
            PriceHistory history = data.readAdjusted(instrument, source, MarketDataCompiler.string(priceType, frame),
                    MarketDataCompiler.string(closing, frame), MarketDataCompiler.string(quality, frame),
                    MarketDataCompiler.string(eventSource, frame), isTotal(MarketDataCompiler.string(returns, frame)),
                    MarketDataCompiler.date(from, frame), end(to, frame, data));
            frame.charge(history.getPrices().size());
            return history;
        };
    }

    private Function<Frame, ReturnAnalysis> analysis(ScriptElement element, ScriptCompiler compiler) {
        Expression to = compiler.formula(element, "to", Type.DATE);
        Expression period = compiler.formula(element, "period", Type.STRING);
        Expression periodsPerYear = compiler.formula(element, "periodsPerYear", Type.DOUBLE);

        return frame -> {
            ReturnPeriod chosen = period(MarketDataCompiler.string(period, frame));
            return new ReturnAnalysis(chosen, periodsPerYear == null ? chosen.getPeriodsPerYear() : periodsPerYear.number(frame),
                    end(to, frame, this.commands.data(frame)));
        };
    }

    private static LocalDate end(Expression to, Frame frame, MarketData data) {
        return to == null ? data.getTradeDate() : MarketDataCompiler.date(to, frame);
    }

    private static boolean isTotal(String returns) {
        if (returns == null || returns.equals("total")) return true;
        if (returns.equals("price")) return false;

        throw new ScriptException("returns must be total or price, but is " + returns);
    }

    private static ReturnPeriod period(String name) {
        if (name == null) return ReturnPeriod.DAILY;

        List<ReturnPeriod> periods = Arrays.asList(ReturnPeriod.values());
        return periods.stream().filter(period -> period.name().toLowerCase(Locale.ROOT).equals(name)).findAny()
                .orElseThrow(() -> new ScriptException("period must be daily, weekly or monthly, but is " + name));
    }

    private static <T> T calculate(Supplier<T> calculation) {
        try {
            return calculation.get();
        }
        catch (IllegalArgumentException ex) {
            throw new ScriptException(ex.getMessage(), 0, ex);
        }
    }
}
