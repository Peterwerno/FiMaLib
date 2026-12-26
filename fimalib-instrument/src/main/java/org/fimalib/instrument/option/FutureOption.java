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
import org.fimalib.calc.cal.daycount.DaycountException;
import org.fimalib.instrument.Instrument;
import org.fimalib.instrument.ValuationException;
import org.fimalib.instrument.curve.CurveInterpolationException;

/**
 * This class implements an option on a future, e.g. on the Euro-Bund future. All
 * values are those of the holder, in the unit of the price of the future.
 * 
 * - The model is that of Black (1976), the volatility is that of the price of the
 *   future and not that of a yield.
 * - If the premium is margined, nothing is discounted. An early exercise would
 *   then only give up time value, so that American options are worth as much as
 *   European ones.
 * - The time for the volatility is measured in calendar days (Act/365).
 * 
 * @author Peter Werno
 */
public class FutureOption extends Instrument {
    private final OptionType type;
    private final ExerciseStyle style;
    private final PremiumStyle premiumStyle;
    private final double strike;
    private final LocalDate expiry;

    /**
     * Creates a new option.
     * 
     * @param type (OptionType) call or put
     * @param style (ExerciseStyle) when it can be exercised
     * @param premiumStyle (PremiumStyle) when the premium is paid
     * @param strike (double) the agreed price of the future
     * @param expiry (LocalDate) the last day for the exercise, which is usually
     * before the delivery of the future
     */
    public FutureOption(OptionType type, ExerciseStyle style, PremiumStyle premiumStyle, double strike, LocalDate expiry) {
        if(!(strike > 0.0) || Double.isInfinite(strike)) throw new IllegalArgumentException("Invalid strike: " + strike);

        this.type = type;
        this.style = style;
        this.premiumStyle = premiumStyle;
        this.strike = strike;
        this.expiry = expiry;
    }

    public OptionType getType() {
        return type;
    }

    public ExerciseStyle getStyle() {
        return style;
    }

    public PremiumStyle getPremiumStyle() {
        return premiumStyle;
    }

    public double getStrike() {
        return strike;
    }

    public LocalDate getExpiry() {
        return expiry;
    }

    /**
     * Returns the value and the Greeks. Rho is for an unchanged price of the
     * future, and 0 if the premium is margined.
     * 
     * @param market (FutureMarket) the price of the future and the curve
     * @param volatility (double) the volatility per year, e.g. 0.06 for 6%
     * @return the value and the Greeks (OptionValuation)
     * @throws DaycountException if the days cannot be calculated
     * @throws CurveInterpolationException if the curve has no rate for a date
     * @throws ValuationException if the option has expired or if a curve is needed
     * and missing
     */
    public OptionValuation getValue(FutureMarket market, double volatility) throws DaycountException, CurveInterpolationException, ValuationException {
        OptionValuation valuation = this.getModel().getValue(this.getInputs(market), volatility);
        if(this.premiumStyle == PremiumStyle.UPFRONT) return valuation;

        return new OptionValuation(valuation.value(), valuation.delta(), valuation.gamma(), valuation.vega(), valuation.theta(), 0.0);
    }

    /**
     * Returns the volatility with which the option has a given price.
     * 
     * @param market (FutureMarket) the price of the future and the curve
     * @param price (double) the price of the option
     * @return the volatility per year (double), e.g. 0.06 for 6%
     * @throws DaycountException if the days cannot be calculated
     * @throws CurveInterpolationException if the curve has no rate for a date
     * @throws ValuationException if the option has expired or if no volatility
     * gives this price
     */
    public double getImpliedVolatility(FutureMarket market, double price) throws DaycountException, CurveInterpolationException, ValuationException {
        return this.getModel().getImpliedVolatility(this.getInputs(market), price);
    }

    private OptionModel getModel() {
        return new OptionModel(this.type, this.premiumStyle == PremiumStyle.MARGINED ? ExerciseStyle.EUROPEAN : this.style, this.strike);
    }

    private OptionInputs getInputs(FutureMarket market) throws DaycountException, CurveInterpolationException, ValuationException {
        LocalDate today = market.valuationDate();
        if(this.expiry.isBefore(today)) throw new ValuationException("The option expired on " + this.expiry);
        boolean margined = this.premiumStyle == PremiumStyle.MARGINED;
        if(!margined && (market.curve() == null)) throw new ValuationException("An option with a premium paid upfront needs a curve");

        double[] factors = new double[(int)ChronoUnit.DAYS.between(today, this.expiry) + 1];
        for(int i=0; i<factors.length; i++) {
            factors[i] = margined ? 1.0 : market.curve().getDiscountFactor(today.plusDays(i));
        }

        return new OptionInputs(market.price(), true, 0.0, factors, new double[factors.length]);
    }
}
