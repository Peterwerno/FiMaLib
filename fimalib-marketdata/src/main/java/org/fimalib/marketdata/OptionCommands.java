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
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import org.fimalib.instrument.CapFloor;
import org.fimalib.instrument.InterestRateSwap;
import org.fimalib.instrument.PaymentSchedule;
import org.fimalib.instrument.RateMarket;
import org.fimalib.instrument.SwapRule;
import org.fimalib.instrument.Swaption;
import org.fimalib.instrument.option.ExerciseStyle;
import org.fimalib.instrument.option.FutureMarket;
import org.fimalib.instrument.option.FutureOption;
import org.fimalib.instrument.option.OptionType;
import org.fimalib.instrument.option.OptionValuation;
import org.fimalib.instrument.option.PremiumStyle;
import org.fimalib.instrument.option.ShareMarket;
import org.fimalib.instrument.option.ShareOption;
import org.fimalib.instrument.option.Volatility;
import org.fimalib.script.Expression;
import org.fimalib.script.Frame;
import org.fimalib.script.ScriptCompiler;
import org.fimalib.script.ScriptElement;
import org.fimalib.script.ScriptException;
import org.fimalib.script.Statement;
import org.fimalib.script.Type;
import org.fimalib.script.Variable;

/**
 * Translates the commands for options: optionValue, futureOptionValue, capValue
 * and swaptionValue with the Greeks, and optionVolatility, futureOptionVolatility,
 * capVolatility and swaptionVolatility for the volatility of a price.
 * 
 * @author Peter Werno
 */
final class OptionCommands {
    /** Calculation steps counted for each valuation of an American option */
    private static final int AMERICAN_COST = 100_000;

    /** Valuations until a volatility is found, at most about this many */
    private static final int SEARCH_VALUATIONS = 20;

    private interface Output {
        void store(Frame frame, OptionValuation valuation);
    }

    private final MarketDataCompiler commands;
    private final SwapCommands swaps;

    OptionCommands(MarketDataCompiler commands, SwapCommands swaps) {
        this.commands = commands;
        this.swaps = swaps;
    }

    /**
     * Compiles optionValue and optionVolatility.
     * 
     * @param toVolatility true for the volatility of a price
     */
    Statement option(ScriptElement element, ScriptCompiler compiler, boolean toVolatility) {
        Expression type = compiler.formula(element, "type", Type.STRING);
        Expression style = compiler.formula(element, "style", Type.STRING);
        Expression spot = compiler.formula(element, "spot", Type.DOUBLE);
        Expression strike = compiler.formula(element, "strike", Type.DOUBLE);
        Expression expiry = compiler.formula(element, "expiry", Type.DATE);
        Expression given = compiler.formula(element, toVolatility ? "price" : "volatility", Type.DOUBLE);
        Function<Frame, CurveFilter> curve = this.commands.curveFilter(element, compiler, "curve", "curveSource", "curveQuality", "curveMaxAge");
        Expression dividendYield = compiler.formula(element, "dividendYield", Type.DOUBLE);
        Expression dividendDates = compiler.formula(element, "dividendDates", Type.DATE_LIST);
        Expression dividends = compiler.formula(element, "dividends", Type.DOUBLE_LIST);
        if ((dividendDates == null) != (dividends == null)) throw element.error("dividendDates and dividends belong together");
        Variable into = compiler.target(element, "into", Type.DOUBLE);
        Output greeks = toVolatility ? null : greeks(element, compiler);

        return this.commands.command(element, (frame, data) -> {
            ExerciseStyle exercise = exerciseStyle(style, frame);
            OptionType right = callOrPut(type, frame);
            Map<LocalDate, Double> expected = dividends == null ? Map.of() : dividends(dividendDates.list(frame), dividends.list(frame));
            if (exercise == ExerciseStyle.AMERICAN) {
                frame.charge(AMERICAN_COST * (toVolatility ? SEARCH_VALUATIONS : 6L));
                frame.flush();
            }

            CurveData found = data.readCurve(curve.apply(frame));
            SwapCommands.calculate(() -> {
                ShareOption option = new ShareOption(right, exercise, strike.number(frame), MarketDataCompiler.date(expiry, frame));
                ShareMarket market = new ShareMarket(spot.number(frame), found.toZeroCurve(data.getTradeDate()),
                        dividendYield == null ? 0 : dividendYield.number(frame), expected);
                if (toVolatility) {
                    into.store(frame, option.getImpliedVolatility(market, given.number(frame)));
                }
                else {
                    OptionValuation valuation = option.getValue(market, given.number(frame));
                    into.store(frame, valuation.value());
                    greeks.store(frame, valuation);
                }
                return null;
            });
        });
    }

    /**
     * Compiles futureOptionValue and futureOptionVolatility.
     * 
     * @param toVolatility true for the volatility of a price
     */
    Statement futureOption(ScriptElement element, ScriptCompiler compiler, boolean toVolatility) {
        Expression type = compiler.formula(element, "type", Type.STRING);
        Expression style = compiler.formula(element, "style", Type.STRING);
        Expression premium = compiler.formula(element, "premium", Type.STRING);
        Expression futurePrice = compiler.formula(element, "futurePrice", Type.DOUBLE);
        Expression strike = compiler.formula(element, "strike", Type.DOUBLE);
        Expression expiry = compiler.formula(element, "expiry", Type.DATE);
        Expression given = compiler.formula(element, toVolatility ? "price" : "volatility", Type.DOUBLE);
        boolean hasCurve = element.getAttribute("curve") != null;
        Function<Frame, CurveFilter> curve = this.commands.curveFilter(element, compiler, "curve", "curveSource", "curveQuality", "curveMaxAge");
        Variable into = compiler.target(element, "into", Type.DOUBLE);
        Output greeks = toVolatility ? null : greeks(element, compiler);

        return this.commands.command(element, (frame, data) -> {
            ExerciseStyle exercise = exerciseStyle(style, frame);
            OptionType right = callOrPut(type, frame);
            PremiumStyle payment = choose("premium", MarketDataCompiler.string(premium, frame),
                    Map.of("margined", PremiumStyle.MARGINED, "upfront", PremiumStyle.UPFRONT));
            if ((payment == PremiumStyle.UPFRONT) != hasCurve) {
                throw new ScriptException(hasCurve ? "An option with a margined premium has no curve" : "An option with a premium paid upfront needs a curve");
            }
            if (hasCurve && exercise == ExerciseStyle.AMERICAN) {
                frame.charge(AMERICAN_COST * (toVolatility ? SEARCH_VALUATIONS : 6L));
                frame.flush();
            }

            CurveData found = hasCurve ? data.readCurve(curve.apply(frame)) : null;
            SwapCommands.calculate(() -> {
                FutureOption option = new FutureOption(right, exercise, payment, strike.number(frame), MarketDataCompiler.date(expiry, frame));
                FutureMarket market = new FutureMarket(futurePrice.number(frame), data.getTradeDate(),
                        found == null ? null : found.toZeroCurve(data.getTradeDate()));
                if (toVolatility) {
                    into.store(frame, option.getImpliedVolatility(market, given.number(frame)));
                }
                else {
                    OptionValuation valuation = option.getValue(market, given.number(frame));
                    into.store(frame, valuation.value());
                    greeks.store(frame, valuation);
                }
                return null;
            });
        });
    }

    /**
     * Compiles capValue and capVolatility.
     * 
     * @param toVolatility true for the volatility of a value
     */
    Statement cap(ScriptElement element, ScriptCompiler compiler, boolean toVolatility) {
        Expression convention = compiler.formula(element, "convention", Type.STRING);
        Expression type = compiler.formula(element, "type", Type.STRING);
        Expression start = compiler.formula(element, "start", Type.DATE);
        Expression end = compiler.formula(element, "end", Type.DATE);
        Expression strike = compiler.formula(element, "strike", Type.DOUBLE);
        Expression notional = compiler.formula(element, "notional", Type.DOUBLE);
        Expression value = toVolatility ? compiler.formula(element, "value", Type.DOUBLE) : null;
        Function<Frame, Volatility> volatility = volatility(element, compiler, toVolatility);
        SwapCommands.MarketReader reader = this.swaps.marketReader(element, compiler);
        Variable into = compiler.target(element, "into", Type.DOUBLE);
        Output greeks = toVolatility ? null : greeks(element, compiler);

        return this.commands.command(element, (frame, data) -> {
            LocalDate from = MarketDataCompiler.date(start, frame);
            SwapRule rule = SwapCommands.rule(data, MarketDataCompiler.string(convention, frame), from);
            OptionType right = choose("type", MarketDataCompiler.string(type, frame), Map.of("cap", OptionType.CALL, "floor", OptionType.PUT));
            CapFloor option = SwapCommands.calculate(() -> rule.createCapFloor(right, from, MarketDataCompiler.date(end, frame),
                    strike.number(frame), notional.number(frame)));
            Volatility given = volatility.apply(frame);
            PaymentSchedule schedule = option.getLeg().getSchedule();
            frame.charge(schedule.getPeriods().size() * (toVolatility ? 10L * SEARCH_VALUATIONS : 10L));
            RateMarket market = reader.read(frame, data, rule, schedule);
            if (toVolatility) {
                into.store(frame, SwapCommands.calculate(() -> option.getImpliedVolatility(market, value.number(frame), given)).value());
            }
            else {
                OptionValuation valuation = SwapCommands.calculate(() -> option.getValue(market, given));
                into.store(frame, valuation.value());
                greeks.store(frame, valuation);
            }
        });
    }

    /**
     * Compiles swaptionValue and swaptionVolatility.
     * 
     * @param toVolatility true for the volatility of a value
     */
    Statement swaption(ScriptElement element, ScriptCompiler compiler, boolean toVolatility) {
        Expression convention = compiler.formula(element, "convention", Type.STRING);
        Expression expiry = compiler.formula(element, "expiry", Type.DATE);
        Expression from = compiler.formula(element, "start", Type.DATE);
        Expression term = compiler.formula(element, "term", Type.DOUBLE);
        Expression to = compiler.formula(element, "end", Type.DATE);
        if ((term == null) == (to == null)) throw element.error("Either term or end is needed");
        Expression strike = compiler.formula(element, "strike", Type.DOUBLE);
        Expression notional = compiler.formula(element, "notional", Type.DOUBLE);
        Expression payFixed = compiler.formula(element, "payFixed", Type.BOOLEAN);
        Expression value = toVolatility ? compiler.formula(element, "value", Type.DOUBLE) : null;
        Function<Frame, Volatility> volatility = volatility(element, compiler, toVolatility);
        SwapCommands.MarketReader reader = this.swaps.marketReader(element, compiler);
        Variable into = compiler.target(element, "into", Type.DOUBLE);
        Variable forwardRate = compiler.target(element, "forwardRate", Type.DOUBLE);
        Output greeks = toVolatility ? null : greeks(element, compiler);

        return this.commands.command(element, (frame, data) -> {
            LocalDate exercise = MarketDataCompiler.date(expiry, frame);
            SwapRule rule = SwapCommands.rule(data, MarketDataCompiler.string(convention, frame), exercise);
            LocalDate start = from == null ? rule.getSpotDate(exercise) : MarketDataCompiler.date(from, frame);
            LocalDate end = to == null ? start.plusMonths(SwapCommands.months(term.number(frame))) : MarketDataCompiler.date(to, frame);
            boolean pay = payFixed.isTrue(frame);
            InterestRateSwap swap = SwapCommands.calculate(() -> rule.createSwap(start, end, strike.number(frame), 0, notional.number(frame), pay));
            Swaption option = SwapCommands.calculate(() -> new Swaption(swap, exercise));
            Volatility given = volatility.apply(frame);
            RateMarket market = reader.read(frame, data, rule, (pay ? swap.getReceiveLeg() : swap.getPayLeg()).getSchedule());
            if (toVolatility) {
                frame.charge(100L * SEARCH_VALUATIONS);
                into.store(frame, SwapCommands.calculate(() -> option.getImpliedVolatility(market, value.number(frame), given)).value());
            }
            else {
                OptionValuation valuation = SwapCommands.calculate(() -> option.getValue(market, given));
                into.store(frame, valuation.value());
                greeks.store(frame, valuation);
            }
            if (forwardRate != null) forwardRate.store(frame, SwapCommands.calculate(() -> swap.getParRate(market)));
        });
    }

    private static Output greeks(ScriptElement element, ScriptCompiler compiler) {
        Variable delta = compiler.target(element, "delta", Type.DOUBLE);
        Variable gamma = compiler.target(element, "gamma", Type.DOUBLE);
        Variable vega = compiler.target(element, "vega", Type.DOUBLE);
        Variable theta = compiler.target(element, "theta", Type.DOUBLE);
        Variable rho = compiler.target(element, "rho", Type.DOUBLE);

        return (frame, valuation) -> {
            MarketDataCompiler.store(delta, frame, valuation.delta());
            MarketDataCompiler.store(gamma, frame, valuation.gamma());
            MarketDataCompiler.store(vega, frame, valuation.vega());
            MarketDataCompiler.store(theta, frame, valuation.theta());
            MarketDataCompiler.store(rho, frame, valuation.rho());
        };
    }

    /**
     * Returns the volatility with its model. There is no default for the model,
     * because a value for the wrong one gives a wrong price without any error.
     * 
     * @param searched true if only the model is known
     */
    private static Function<Frame, Volatility> volatility(ScriptElement element, ScriptCompiler compiler, boolean searched) {
        Expression value = searched ? null : compiler.formula(element, "volatility", Type.DOUBLE);
        Expression model = compiler.formula(element, "volatilityType", Type.STRING);
        Expression shift = compiler.formula(element, "shift", Type.DOUBLE);

        return frame -> {
            Volatility.Model chosen = choose("volatilityType", MarketDataCompiler.string(model, frame),
                    Map.of("normal", Volatility.Model.BACHELIER, "lognormal", Volatility.Model.BLACK));
            return SwapCommands.calculate(() -> new Volatility(chosen, searched ? 1 : value.number(frame), shift == null ? 0 : shift.number(frame)));
        };
    }

    private static Map<LocalDate, Double> dividends(List<?> dates, List<?> amounts) {
        SwapCommands.checkSizes("dividendDates", dates, "dividends", amounts);
        Map<LocalDate, Double> dividends = new HashMap<>();
        for (int i = 0; i < dates.size(); i++) dividends.merge((LocalDate) dates.get(i), SwapCommands.number(amounts.get(i)), Double::sum);

        return dividends;
    }

    private static ExerciseStyle exerciseStyle(Expression style, Frame frame) {
        return choose("style", MarketDataCompiler.string(style, frame),
                Map.of("european", ExerciseStyle.EUROPEAN, "american", ExerciseStyle.AMERICAN));
    }

    private static OptionType callOrPut(Expression type, Frame frame) {
        return choose("type", MarketDataCompiler.string(type, frame), Map.of("call", OptionType.CALL, "put", OptionType.PUT));
    }

    private static <T> T choose(String attribute, String name, Map<String, T> values) {
        T value = values.get(name);
        if (value == null) throw new ScriptException(attribute + " must be " + String.join(" or ", values.keySet().stream().sorted().toList()) + ", but is " + name);

        return value;
    }
}
