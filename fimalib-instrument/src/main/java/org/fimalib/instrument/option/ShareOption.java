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
        return this.getModel().getValue(this.getInputs(market), volatility);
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
        return this.getModel().getImpliedVolatility(this.getInputs(market), price);
    }

    private OptionModel getModel() {
        return new OptionModel(this.type, this.style, this.strike);
    }

    private OptionInputs getInputs(ShareMarket market) throws DaycountException, CurveInterpolationException, ValuationException {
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

        OptionInputs inputs = new OptionInputs(market.spot(), false, market.dividendYield(), factors, dividends);
        if(!(inputs.getPriceWithoutDividends() > 0.0)) throw new ValuationException("The dividends until " + this.expiry + " are worth more than the share");
        return inputs;
    }
}
