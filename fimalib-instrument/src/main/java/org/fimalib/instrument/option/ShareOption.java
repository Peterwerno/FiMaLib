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

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.Map;
import org.fimalib.calc.cal.daycount.DaycountException;
import org.fimalib.instrument.Instrument;
import org.fimalib.instrument.ValuationException;
import org.fimalib.instrument.ZeroCurve;
import org.fimalib.instrument.curve.CurveInterpolationException;

/**
 * This class implements an option on a share or an equity index. All values are
 * those of the holder for one share.
 * 
 * - European options are valued with the formula of Black and Scholes, American
 *   options with finite differences.
 * - Dividends that are given as amounts are certain. Their present value is
 *   subtracted from the price of the share and the volatility applies to the
 *   rest (escrowed dividends). It is a bit higher than the volatility of the
 *   price itself.
 * - The option is paid or delivered on the day of the exercise.
 * - The time for the volatility is measured in calendar days (Act/365).
 * 
 * @author Peter Werno
 */
public class ShareOption extends Instrument {
    /** The range in which a volatility is searched, from 0.01% to 10,000% */
    private static final double MIN_VOLATILITY = 1e-4;
    private static final double MAX_VOLATILITY = 100.0;

    /** Changes of volatility and rates for the Greeks of American options */
    private static final double RELATIVE_VOLATILITY_STEP = 0.01;
    private static final double RATE_STEP = 5e-4;

    private final OptionType type;
    private final ExerciseStyle style;
    private final double strike;
    private final LocalDate expiry;

    /**
     * Creates a new option.
     * 
     * @param type (OptionType) call or put
     * @param style (ExerciseStyle) when it can be exercised
     * @param strike (double) the agreed price of the share
     * @param expiry (LocalDate) the last day for the exercise
     */
    public ShareOption(OptionType type, ExerciseStyle style, double strike, LocalDate expiry) {
        if(!(strike > 0.0) || Double.isInfinite(strike)) throw new IllegalArgumentException("Invalid strike: " + strike);

        this.type = type;
        this.style = style;
        this.strike = strike;
        this.expiry = expiry;
    }

    public OptionType getType() {
        return type;
    }

    public ExerciseStyle getStyle() {
        return style;
    }

    public double getStrike() {
        return strike;
    }

    public LocalDate getExpiry() {
        return expiry;
    }

    /**
     * Returns the value and the Greeks. If the underlying goes ex dividend on the
     * next day, theta expects its price to fall by the dividend.
     * 
     * @param market (ShareMarket) the price, the curve and the dividends
     * @param volatility (double) the volatility per year, e.g. 0.2 for 20%
     * @return the value and the Greeks (OptionValuation)
     * @throws DaycountException if the days cannot be calculated
     * @throws CurveInterpolationException if the curve has no rate for a date
     * @throws ValuationException if the option has expired or if the dividends are
     * worth more than the share
     */
    public OptionValuation getValue(ShareMarket market, double volatility) throws DaycountException, CurveInterpolationException, ValuationException {
        checkVolatility(volatility);
        ShareOptionInputs inputs = this.getInputs(market);
        if(inputs.days() == 0) {
            ForwardOption payment = ForwardOption.calculate(this.type, market.spot(), this.strike, 0.0, Volatility.lognormal(volatility));
            return new OptionValuation(payment.value(), payment.delta(), 0.0, 0.0, 0.0, 0.0);
        }

        return this.style == ExerciseStyle.EUROPEAN ? this.getEuropeanValue(inputs, volatility) : this.getAmericanValue(inputs, volatility);
    }

    /**
     * Returns the volatility with which the option has a given price.
     * 
     * @param market (ShareMarket) the price, the curve and the dividends
     * @param price (double) the price of the option
     * @return the volatility per year (double), e.g. 0.2 for 20%
     * @throws DaycountException if the days cannot be calculated
     * @throws CurveInterpolationException if the curve has no rate for a date
     * @throws ValuationException if the option has expired or if no volatility
     * gives this price, e.g. because it is not above the value of an immediate
     * exercise
     */
    public double getImpliedVolatility(ShareMarket market, double price) throws DaycountException, CurveInterpolationException, ValuationException {
        ShareOptionInputs inputs = this.getInputs(market);
        if(inputs.days() == 0) throw new ValuationException("An option has no implied volatility on its expiry date");

        return ImpliedVolatility.find(price, MIN_VOLATILITY, MAX_VOLATILITY, volatility -> this.getPrice(inputs, volatility, volatility));
    }

    private static void checkVolatility(double volatility) {
        if(!(volatility > 0.0) || (volatility > MAX_VOLATILITY)) throw new IllegalArgumentException("Invalid volatility: " + volatility);
    }

    private ShareOptionInputs getInputs(ShareMarket market) throws DaycountException, CurveInterpolationException, ValuationException {
        LocalDate today = market.getValuationDate();
        if(this.expiry.isBefore(today)) throw new ValuationException("The option expired on " + this.expiry);

        ZeroCurve curve = market.curve();
        Map<LocalDate, Double> expected = market.getDividendsUntil(this.expiry);
        double[] factors = new double[(int)ChronoUnit.DAYS.between(today, this.expiry) + 1];
        double[] dividends = new double[factors.length];
        for(int i=0; i<factors.length; i++) {
            LocalDate date = today.plusDays(i);
            dividends[i] = expected.getOrDefault(date, 0.0);
            // European options do not depend on the other days
            if((this.style == ExerciseStyle.AMERICAN) || (i <= 1) || (i == factors.length - 1) || (dividends[i] > 0.0)) {
                factors[i] = curve.getDiscountFactor(date);
            }
        }

        ShareOptionInputs inputs = new ShareOptionInputs(market.spot(), market.dividendYield(), factors, dividends);
        if(!(inputs.getPriceWithoutDividends() > 0.0)) throw new ValuationException("The dividends until " + this.expiry + " are worth more than the share");
        return inputs;
    }

    private OptionValuation getEuropeanValue(ShareOptionInputs inputs, double volatility) throws ValuationException {
        ForwardOption option = this.getForwardOption(inputs, volatility);
        double factor = inputs.discountFactors()[inputs.days()];
        double forward = inputs.getForwardPrice();
        double growth = forward / inputs.getPriceWithoutDividends();

        double value = factor * option.value();
        double delta = factor * option.delta() * growth;
        // Higher rates reduce the present values of the strike and of the dividends
        double rho = inputs.getTime() * factor * (forward * option.delta() - option.value()) + delta * inputs.getDividendDuration();

        return new OptionValuation(value, delta, factor * option.gamma() * growth * growth, factor * option.vega(),
                this.getPrice(inputs.getNextDay(), volatility, volatility) - value, rho);
    }

    private OptionValuation getAmericanValue(ShareOptionInputs inputs, double volatility) throws ValuationException {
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
    private double getPrice(ShareOptionInputs inputs, double volatility, double gridVolatility) throws ValuationException {
        if(inputs.days() == 0) return this.type.getPayoff(inputs.spot(), this.strike);
        if(this.style == ExerciseStyle.AMERICAN) return this.solve(inputs, volatility, gridVolatility).value();

        return inputs.discountFactors()[inputs.days()] * this.getForwardOption(inputs, volatility).value();
    }

    private ForwardOption getForwardOption(ShareOptionInputs inputs, double volatility) throws ValuationException {
        return ForwardOption.calculate(this.type, inputs.getForwardPrice(), this.strike, inputs.getTime(), Volatility.lognormal(volatility));
    }

    private AmericanOptionSolver.Result solve(ShareOptionInputs inputs, double volatility, double gridVolatility) throws ValuationException {
        return new AmericanOptionSolver(this.type, this.strike, inputs, volatility, gridVolatility).solve();
    }
}
