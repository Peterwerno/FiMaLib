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
package org.fimalib.instrument.option;

import org.fimalib.calc.cal.daycount.DaycountException;
import org.fimalib.instrument.ValuationException;
import org.fimalib.instrument.curve.CurveInterpolationException;

/**
 * Values options on shares and futures: European options with the formula of
 * Black, American options with finite differences.
 * 
 * @author Peter Werno
 */
final class OptionModel {
    /** The range in which a volatility is searched, from 0.01% to 10,000% */
    private static final double MIN_VOLATILITY = 1e-4;
    private static final double MAX_VOLATILITY = 100.0;

    /** Changes of volatility and rates for the Greeks of American options */
    private static final double RELATIVE_VOLATILITY_STEP = 0.01;
    private static final double RATE_STEP = 5e-4;

    private final OptionType type;
    private final ExerciseStyle style;
    private final double strike;

    OptionModel(OptionType type, ExerciseStyle style, double strike) {
        this.type = type;
        this.style = style;
        this.strike = strike;
    }

    OptionValuation getValue(OptionInputs inputs, double volatility) throws ValuationException {
        if(!(volatility > 0.0) || (volatility > MAX_VOLATILITY)) throw new IllegalArgumentException("Invalid volatility: " + volatility);
        if(inputs.days() == 0) {
            double payoff = this.type.getPayoff(inputs.spot(), this.strike);
            return new OptionValuation(payoff, payoff > 0.0 ? this.type.getSign() : 0.0, 0.0, 0.0, 0.0, 0.0);
        }

        return this.style == ExerciseStyle.EUROPEAN ? this.getEuropeanValue(inputs, volatility) : this.getAmericanValue(inputs, volatility);
    }

    double getImpliedVolatility(OptionInputs inputs, double price) throws DaycountException, CurveInterpolationException, ValuationException {
        if(inputs.days() == 0) throw new ValuationException("An option has no implied volatility on its expiry date");

        return ImpliedVolatility.find(price, MIN_VOLATILITY, MAX_VOLATILITY, volatility -> this.getPrice(inputs, volatility, volatility));
    }

    private OptionValuation getEuropeanValue(OptionInputs inputs, double volatility) throws ValuationException {
        ForwardOption option = this.getForwardOption(inputs, volatility);
        double factor = inputs.discountFactors()[inputs.days()];
        double forward = inputs.getForwardPrice();
        double growth = forward / inputs.getPriceWithoutDividends();

        double value = factor * option.value();
        double delta = factor * option.delta() * growth;
        // Higher rates reduce the present values of the strike and of the dividends,
        // and for a future that of the whole payment
        double rho = inputs.future() ? -inputs.getTime() * value
                : inputs.getTime() * factor * (forward * option.delta() - option.value()) + delta * inputs.getDividendDuration();

        return new OptionValuation(value, delta, factor * option.gamma() * growth * growth, factor * option.vega(),
                this.getPrice(inputs.getNextDay(), volatility, volatility) - value, rho);
    }

    private OptionValuation getAmericanValue(OptionInputs inputs, double volatility) throws ValuationException {
        AmericanOptionSolver.Result result = this.solve(inputs, volatility, volatility);
        double theta = this.getPrice(inputs.getNextDay(), volatility, volatility) - result.value();
        if(result.exercised()) return new OptionValuation(result.value(), result.delta(), 0.0, 0.0, theta, 0.0);

        double step = volatility * RELATIVE_VOLATILITY_STEP;
        double vega = (this.getPrice(inputs, volatility + step, volatility) - this.getPrice(inputs, volatility - step, volatility)) / (2.0 * step);
        double rho = (this.getPrice(inputs.shiftRates(RATE_STEP), volatility, volatility)
                - this.getPrice(inputs.shiftRates(-RATE_STEP), volatility, volatility)) / (2.0 * RATE_STEP);

        return new OptionValuation(result.value(), result.delta(), result.gamma(), vega, theta, rho);
    }

    /**
     * Returns the value.
     * 
     * @param gridVolatility the volatility that determines the grid. It stays the
     * same for the derivatives, so that errors of the grid cancel out.
     */
    private double getPrice(OptionInputs inputs, double volatility, double gridVolatility) throws ValuationException {
        if(inputs.days() == 0) return this.type.getPayoff(inputs.spot(), this.strike);
        if(this.style == ExerciseStyle.AMERICAN) return this.solve(inputs, volatility, gridVolatility).value();

        return inputs.discountFactors()[inputs.days()] * this.getForwardOption(inputs, volatility).value();
    }

    private ForwardOption getForwardOption(OptionInputs inputs, double volatility) throws ValuationException {
        return ForwardOption.calculate(this.type, inputs.getForwardPrice(), this.strike, inputs.getTime(), Volatility.lognormal(volatility));
    }

    private AmericanOptionSolver.Result solve(OptionInputs inputs, double volatility, double gridVolatility) throws ValuationException {
        return new AmericanOptionSolver(this.type, this.strike, inputs, volatility, gridVolatility).solve();
    }
}
