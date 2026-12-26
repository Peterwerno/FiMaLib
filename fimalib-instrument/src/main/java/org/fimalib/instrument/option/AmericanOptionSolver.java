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

import org.fimalib.instrument.ValuationException;

/**
 * Values an American option on a share with finite differences.
 * 
 * The grid contains the logarithm of the price without dividends and without its
 * growth, which therefore only moves by the volatility. All values are discounted
 * to the valuation date. Going back from the expiry with the method of Crank and
 * Nicolson, the holder exercises wherever this is worth more. A European option
 * is calculated on the same grid, and its known error is subtracted.
 * 
 * @author Peter Werno
 */
final class AmericanOptionSolver {
    /** Grid points on each side of the current price */
    private static final int HALF_SIZE = 400;
    private static final int SIZE = 2 * HALF_SIZE + 1;

    /** Range of the grid in standard deviations until the expiry */
    private static final double DEVIATIONS = 6.0;

    /** Time steps until the expiry, and the least number between two dividends */
    private static final int STEPS = 300;
    private static final int MIN_STEPS = 20;
    private static final int MAX_POLICY_ITERATIONS = 100;

    /**
     * @param value the value of the option
     * @param delta the change of the value for the price
     * @param gamma the change of delta for the price
     * @param exercised whether an immediate exercise is best
     */
    record Result(double value, double delta, double gamma, boolean exercised) {
    }

    private final OptionType type;
    private final double strike;
    private final ShareOptionInputs inputs;
    private final Volatility volatility;

    private final double basePrice;
    private final double width;
    private final double lower;
    private final double upper;
    private final double[] prices = new double[SIZE];

    private double[] american = new double[SIZE];
    private double[] european = new double[SIZE];
    private final double[] payoff = new double[SIZE];
    private final boolean[] exercised = new boolean[SIZE];

    // Workspace for the equations of a time step
    private final double[] right = new double[SIZE];
    private final double[] factor = new double[SIZE];

    /**
     * @param gridVolatility the volatility that determines the range of the grid
     */
    AmericanOptionSolver(OptionType type, double strike, ShareOptionInputs inputs, double volatility, double gridVolatility) {
        this.type = type;
        this.strike = strike;
        this.inputs = inputs;
        this.volatility = Volatility.lognormal(volatility);
        this.basePrice = inputs.getPriceWithoutDividends();
        this.width = DEVIATIONS * gridVolatility * Math.sqrt(inputs.getTime()) / HALF_SIZE;
        for(int i=0; i<SIZE; i++) this.prices[i] = this.basePrice * Math.exp((i - HALF_SIZE) * this.width);

        // With these weights, the price is expected to stay the same on the grid, too
        this.lower = volatility * volatility / (this.width * this.width) / (1.0 + Math.exp(-this.width));
        this.upper = this.lower * Math.exp(-this.width);
    }

    Result solve() throws ValuationException {
        int end = this.inputs.days();
        this.setPayoff(end, 0.0);
        System.arraycopy(this.payoff, 0, this.american, 0, SIZE);
        System.arraycopy(this.payoff, 0, this.european, 0, SIZE);

        double dividends = 0.0;
        while(end > 0) {
            // Before the share goes ex, the holder still gets the dividend
            if(this.inputs.dividends()[end] > 0.0) {
                dividends += this.inputs.getDividendValue(end);
                this.setPayoff(end, dividends);
                for(int i=0; i<SIZE; i++) this.american[i] = Math.max(this.american[i], this.payoff[i]);
            }
            int start = end - 1;
            while((start > 0) && !(this.inputs.dividends()[start] > 0.0)) start--;

            this.goBack(start, end, dividends);
            end = start;
        }

        double intrinsicValue = this.type.getPayoff(this.inputs.spot(), this.strike);
        ForwardOption exact = this.getEuropeanOption(HALF_SIZE, 0.0);
        double discountFactor = this.inputs.discountFactors()[this.inputs.days()];
        double exactValue = discountFactor * exact.value();
        double value = this.american[HALF_SIZE] - this.european[HALF_SIZE] + exactValue;
        if(this.exercised[HALF_SIZE] || (value <= intrinsicValue)) {
            return new Result(intrinsicValue, intrinsicValue > 0.0 ? this.type.getSign() : 0.0, 0.0, true);
        }

        double growth = this.inputs.getForwardPrice() / this.basePrice;
        return new Result(Math.max(value, exactValue),
                this.getDelta(this.american) - this.getDelta(this.european) + discountFactor * exact.delta() * growth,
                this.getGamma(this.american) - this.getGamma(this.european) + discountFactor * exact.gamma() * growth * growth, false);
    }

    /** Goes back from one ex date to the previous one, with short steps first. */
    private void goBack(int start, int end, double dividends) throws ValuationException {
        int steps = Math.max(MIN_STEPS, (int)Math.ceil((double)STEPS * (end - start) / this.inputs.days()));
        double last = end;
        for(int i=1; i<=steps; i++) {
            double position = (double)i / steps;
            double day = i == steps ? start : end - (end - start) * position * position;
            this.setPayoff(day, dividends);
            // The first step has to be implicit, because the payoff has a kink
            this.step(day, (last - day) / ShareOptionInputs.DAYS_PER_YEAR, i == 1 ? 1.0 : 0.5);
            last = day;
        }
    }

    /**
     * Calculates the present value of an exercise. The price of the share is the
     * price without dividends, with its growth, plus the dividends to come.
     */
    private void setPayoff(double day, double dividends) {
        double strikeValue = this.strike * this.getDiscountFactor(day);
        double yieldFactor = this.getYieldFactor(day);
        for(int i=0; i<SIZE; i++) this.payoff[i] = this.type.getPayoff(this.prices[i] * yieldFactor + dividends, strikeValue);
    }

    private double getYieldFactor(double day) {
        return Math.exp(-this.inputs.dividendYield() * day / ShareOptionInputs.DAYS_PER_YEAR);
    }

    private double getDiscountFactor(double day) {
        double[] factors = this.inputs.discountFactors();
        int before = Math.min((int)day, factors.length - 1);
        if(before == day) return factors[before];

        return factors[before] * Math.pow(factors[before + 1] / factors[before], day - before);
    }

    private ForwardOption getEuropeanOption(int index, double day) throws ValuationException {
        double forward = this.prices[index] * this.getYieldFactor(this.inputs.days()) / this.inputs.discountFactors()[this.inputs.days()];
        return ForwardOption.calculate(this.type, forward, this.strike, (this.inputs.days() - day) / ShareOptionInputs.DAYS_PER_YEAR, this.volatility);
    }

    /** Calculates the values at the time that is one step earlier. */
    private void step(double day, double time, double implicitPart) throws ValuationException {
        double discountFactor = this.inputs.discountFactors()[this.inputs.days()];
        double first = discountFactor * this.getEuropeanOption(0, day).value();
        double last = discountFactor * this.getEuropeanOption(SIZE - 1, day).value();

        this.setRightSide(this.european, (1.0 - implicitPart) * time, first, last);
        this.solveEquations(this.european, implicitPart * time, null);

        this.setRightSide(this.american, (1.0 - implicitPart) * time, Math.max(first, this.payoff[0]), Math.max(last, this.payoff[SIZE - 1]));
        for(int i=0; i<MAX_POLICY_ITERATIONS; i++) {
            this.solveEquations(this.american, implicitPart * time, this.exercised);
            if(!this.updateExercise(implicitPart * time)) return;
        }
        throw new ValuationException("The exercise of the American option could not be determined");
    }

    private void setRightSide(double[] values, double time, double first, double last) {
        this.right[0] = first;
        this.right[SIZE - 1] = last;
        for(int i=1; i<SIZE-1; i++) this.right[i] = values[i] + time * this.getChange(values, i);
    }

    /** Returns the change of a value per year, going back in time. */
    private double getChange(double[] values, int i) {
        return this.lower * (values[i - 1] - values[i]) + this.upper * (values[i + 1] - values[i]);
    }

    /**
     * Solves the equations of a step (tridiagonal matrix).
     * 
     * @param fixed the points at which the value is the payoff, or null
     */
    private void solveEquations(double[] values, double time, boolean[] fixed) {
        this.factor[0] = 0.0;
        values[0] = this.right[0];
        for(int i=1; i<SIZE-1; i++) {
            if((fixed != null) && fixed[i]) {
                this.factor[i] = 0.0;
                values[i] = this.payoff[i];
                continue;
            }
            double pivot = 1.0 + time * (this.lower + this.upper) - time * this.lower * this.factor[i - 1];
            this.factor[i] = time * this.upper / pivot;
            values[i] = (this.right[i] + time * this.lower * values[i - 1]) / pivot;
        }
        values[SIZE - 1] = this.right[SIZE - 1];
        for(int i=SIZE-2; i>0; i--) values[i] += this.factor[i] * values[i + 1];
    }

    /**
     * Decides again where to exercise: where the value is below the payoff, and
     * no longer where waiting would be worth more.
     * 
     * @return whether anything has changed
     */
    private boolean updateExercise(double time) {
        boolean changed = false;
        double accuracy = 1e-13 * (1.0 + time * (this.lower + this.upper));
        for(int i=1; i<SIZE-1; i++) {
            double tolerance = accuracy * (this.strike + this.payoff[i]);
            boolean exercise = this.exercised[i]
                    ? this.american[i] - time * this.getChange(this.american, i) - this.right[i] >= -tolerance
                    : this.american[i] < this.payoff[i] - tolerance;
            // Out of the money, nothing is lost by waiting
            if(this.payoff[i] == 0.0) exercise = false;
            changed |= exercise != this.exercised[i];
            this.exercised[i] = exercise;
        }
        return changed;
    }

    private double getDelta(double[] values) {
        return (values[HALF_SIZE + 1] - values[HALF_SIZE - 1]) / (2.0 * this.width * this.basePrice);
    }

    private double getGamma(double[] values) {
        double second = (values[HALF_SIZE + 1] - 2.0 * values[HALF_SIZE] + values[HALF_SIZE - 1]) / (this.width * this.width);
        return second / (this.basePrice * this.basePrice) - this.getDelta(values) / this.basePrice;
    }
}
