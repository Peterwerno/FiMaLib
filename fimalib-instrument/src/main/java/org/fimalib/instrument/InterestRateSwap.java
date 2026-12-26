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
package org.fimalib.instrument;

import org.fimalib.calc.cal.daycount.DaycountException;
import org.fimalib.instrument.curve.CurveInterpolationException;

/**
 * This class implements an interest rate swap in one currency: fixed against
 * floating (including overnight index swaps) or floating against floating
 * (basis swap). All values are those of the party that pays the first leg.
 * 
 * @author Peter Werno
 */
public class InterestRateSwap extends Instrument {
    private final InterestLeg payLeg;
    private final InterestLeg receiveLeg;

    /**
     * Creates a new swap.
     * 
     * @param payLeg (InterestLeg) the interest that is paid
     * @param receiveLeg (InterestLeg) the interest that is received
     */
    public InterestRateSwap(InterestLeg payLeg, InterestLeg receiveLeg) {
        if(!payLeg.getCurrency().equals(receiveLeg.getCurrency())) throw new IllegalArgumentException("Both legs must have the same currency");

        this.payLeg = payLeg;
        this.receiveLeg = receiveLeg;
    }

    public InterestLeg getPayLeg() {
        return payLeg;
    }

    public InterestLeg getReceiveLeg() {
        return receiveLeg;
    }

    /**
     * Returns the value of the swap including accrued interest.
     * 
     * @param market (RateMarket) the curves and fixings
     * @return the present value (double) in units of the currency
     * @throws DaycountException if the days cannot be calculated
     * @throws CurveInterpolationException if a curve has no rate for a date
     * @throws ValuationException if a forward curve or a fixing is missing
     */
    public double getPresentValue(RateMarket market) throws DaycountException, CurveInterpolationException, ValuationException {
        return this.receiveLeg.getPresentValue(market) - this.payLeg.getPresentValue(market);
    }

    /**
     * Returns the fixed rate with which the swap is worth nothing.
     * 
     * @param market (RateMarket) the curves and fixings
     * @return the par rate (double), e.g. 0.03 for 3%
     * @throws DaycountException if the days cannot be calculated
     * @throws CurveInterpolationException if a curve has no rate for a date
     * @throws ValuationException if a forward curve or a fixing is missing, if
     * the swap does not have exactly one fixed leg or if there are no more fixed
     * payments
     */
    public double getParRate(RateMarket market) throws DaycountException, CurveInterpolationException, ValuationException {
        FixedLeg fixedLeg = this.getFixedLeg();
        if(fixedLeg == null) throw new ValuationException("A par rate needs exactly one fixed leg");

        double annuity = fixedLeg.getAnnuity(market);
        if(annuity == 0.0) throw new ValuationException("The swap has no fixed payments after " + market.getValuationDate());

        InterestLeg otherLeg = fixedLeg == this.payLeg ? this.receiveLeg : this.payLeg;
        return otherLeg.getPresentValue(market) / annuity;
    }

    /**
     * Returns the fixed leg, null if there is none or if both are fixed.
     */
    FixedLeg getFixedLeg() {
        if(this.payLeg instanceof FixedLeg == this.receiveLeg instanceof FixedLeg) return null;
        return (FixedLeg)(this.payLeg instanceof FixedLeg ? this.payLeg : this.receiveLeg);
    }
}
