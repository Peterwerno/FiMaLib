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
package org.fimalib.instrument.curve;

import java.time.LocalDate;
import java.util.ArrayList;
import org.fimalib.calc.cal.daycount.DaycountConvention;
import org.fimalib.calc.cal.daycount.DaycountException;
import org.fimalib.instrument.TermRate;

/**
 * This class calculates rates with the formula of Svensson from the parameters
 * that central banks publish for their curves:
 * 
 * <pre>
 * rate(t) = beta0 + beta1 * a(t / tau1) + beta2 * (a(t / tau1) - e^(-t / tau1))
 *         + beta3 * (a(t / tau2) - e^(-t / tau2))   with a(x) = (1 - e^(-x)) / x
 * </pre>
 * 
 * The formula gives a rate for every term. Rates outside of the terms that were
 * used for the estimation (often 3 months to 30 years) have no basis in the
 * market.
 * 
 * @author Peter Werno
 */
public class SvenssonCurveInterpolator implements CurveInterpolator {
    private final double beta0;
    private final double beta1;
    private final double beta2;
    private final double beta3;
    private final double tau1;
    private final double tau2;
    private final DaycountConvention daycountConvention;
    private LocalDate tradeDate;

    /**
     * Creates a new interpolator.
     * 
     * @param beta0 (double) the first parameter as a decimal number, e.g. 0.04
     * for 4%, which is the rate for very long terms
     * @param beta1 (double) the second parameter as a decimal number
     * @param beta2 (double) the third parameter as a decimal number
     * @param beta3 (double) the fourth parameter as a decimal number
     * @param tau1 (double) the first decay parameter in years
     * @param tau2 (double) the second decay parameter in years
     * @param daycountConvention (DaycountConvention) the convention for the time
     * in years
     * @throws CurveInterpolationException if a decay parameter is not positive
     */
    public SvenssonCurveInterpolator(double beta0, double beta1, double beta2, double beta3, double tau1, double tau2, DaycountConvention daycountConvention) throws CurveInterpolationException {
        if(!(tau1 > 0.0) || !(tau2 > 0.0)) throw new CurveInterpolationException("The decay parameters must be positive, but are " + tau1 + " and " + tau2);

        this.beta0 = beta0;
        this.beta1 = beta1;
        this.beta2 = beta2;
        this.beta3 = beta3;
        this.tau1 = tau1;
        this.tau2 = tau2;
        this.daycountConvention = daycountConvention;
    }

    /**
     * Sets the date of the curve.
     * 
     * @param tradeDate (LocalDate) the date of the curve
     * @param pillars (ArrayList of TermRate) not used, as the parameters contain
     * the whole curve
     */
    @Override
    public void initialize(LocalDate tradeDate, ArrayList<TermRate> pillars) {
        this.tradeDate = tradeDate;
    }

    @Override
    public TermRate interpolate(LocalDate forwardDate) throws CurveInterpolationException, DaycountException {
        return new TermRate(this.getRate(this.daycountConvention.getFraction(this.tradeDate, forwardDate)), this.tradeDate, forwardDate);
    }

    /**
     * Returns the rate for a term.
     * 
     * @param time (double) the term in years
     * @return the rate (double) as a decimal number
     * @throws CurveInterpolationException if the term is negative
     */
    public double getRate(double time) throws CurveInterpolationException {
        if(!(time >= 0.0)) throw new CurveInterpolationException("No rate for the term " + time);
        if(time == 0.0) return this.beta0 + this.beta1;

        double x1 = time / this.tau1;
        double x2 = time / this.tau2;
        double a1 = -Math.expm1(-x1) / x1;
        double a2 = -Math.expm1(-x2) / x2;

        return this.beta0 + this.beta1 * a1 + this.beta2 * (a1 - Math.exp(-x1)) + this.beta3 * (a2 - Math.exp(-x2));
    }
}
