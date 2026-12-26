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

import java.time.LocalDate;
import java.util.Currency;
import org.fimalib.calc.cal.daycount.DaycountException;
import org.fimalib.instrument.curve.CurveInterpolationException;

/**
 * This class implements a forward rate agreement (FRA). The buyer receives the
 * reference rate and pays the agreed rate for one period.
 * 
 * As usual in the market, the difference is already paid at the start of the
 * period, discounted with the reference rate. The value neglects that this rate
 * and the discount curve do not move exactly in parallel (convexity), which is
 * very small for usual terms.
 * 
 * @author Peter Werno
 */
public class ForwardRateAgreement extends Instrument {
    private final Currency currency;
    private final double notional;
    private final RateIndex index;
    private final LocalDate start;
    private final LocalDate end;
    private final double rate;

    /**
     * Creates a new FRA.
     * 
     * @param currency (Currency) the currency
     * @param notional (double) the notional
     * @param index (RateIndex) the reference rate, which must be a term rate
     * @param start (LocalDate) the start of the period and the payment date
     * @param end (LocalDate) the end of the period
     * @param rate (double) the agreed rate, e.g. 0.03 for 3%
     */
    public ForwardRateAgreement(Currency currency, double notional, RateIndex index, LocalDate start, LocalDate end, double rate) {
        if(!(notional > 0.0) || Double.isInfinite(notional)) throw new IllegalArgumentException("Invalid notional: " + notional);
        if(!start.isBefore(end)) throw new IllegalArgumentException("Start must be before end");
        if(index.isOvernight()) throw new IllegalArgumentException("A FRA needs a term rate, not " + index.getName());
        if(!Double.isFinite(rate)) throw new IllegalArgumentException("Invalid rate: " + rate);

        this.currency = currency;
        this.notional = notional;
        this.index = index;
        this.start = start;
        this.end = end;
        this.rate = rate;
    }

    public Currency getCurrency() {
        return currency;
    }

    public double getNotional() {
        return notional;
    }

    public RateIndex getIndex() {
        return index;
    }

    public LocalDate getStart() {
        return start;
    }

    public LocalDate getEnd() {
        return end;
    }

    public double getRate() {
        return rate;
    }

    /**
     * Returns the agreed rate with which the FRA is worth nothing, i.e. the
     * forward rate or the fixing.
     * 
     * @param market (RateMarket) the curves and fixings
     * @return the rate (double), e.g. 0.03 for 3%
     * @throws DaycountException if the days cannot be calculated
     * @throws CurveInterpolationException if a curve has no rate for a date
     * @throws ValuationException if the forward curve or the fixing is missing
     */
    public double getParRate(RateMarket market) throws DaycountException, CurveInterpolationException, ValuationException {
        return market.getRate(this.index, this.start, this.end);
    }

    /**
     * Returns the value for the buyer.
     * 
     * @param market (RateMarket) the curves and fixings
     * @return the present value (double) in units of the currency, 0 if the
     * payment is not after the valuation date
     * @throws DaycountException if the days cannot be calculated
     * @throws CurveInterpolationException if a curve has no rate for a date
     * @throws ValuationException if the forward curve or the fixing is missing
     */
    public double getPresentValue(RateMarket market) throws DaycountException, CurveInterpolationException, ValuationException {
        if(!this.start.isAfter(market.getValuationDate())) return 0.0;

        double parRate = this.getParRate(market);
        double fraction = this.index.getDaycountConvention().getFraction(this.start, this.end);
        double payment = this.notional * (parRate - this.rate) * fraction / (1.0 + parRate * fraction);

        return payment * market.getDiscountCurve().getDiscountFactor(this.start);
    }
}
