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
import java.util.ArrayList;
import java.util.List;
import org.fimalib.calc.cal.daycount.DaycountConvention;
import org.fimalib.calc.cal.daycount.DaycountException;
import org.fimalib.instrument.curve.Compounding;
import org.fimalib.instrument.curve.CurveInterpolationException;
import org.fimalib.instrument.curve.CurveInterpolator;

/**
 * This class derives the forward curve of a reference rate from quoted swaps,
 * FRAs and fixings.
 * 
 * - Without a discount curve, the swaps are discounted with the curve itself.
 *   This is the way to get the OIS curve from overnight index swaps.
 * - With a discount curve (e.g. the OIS curve), the result is only used for the
 *   projection of the reference rate, e.g. of the Euribor for 6 months.
 * - The curve has one zero rate for the last date of each quote. In between, the
 *   zero rates are interpolated with the given interpolator, which must
 *   extrapolate until the first date.
 * - Each reference rate, and each tenor, needs a curve of its own.
 * 
 * @author Peter Werno
 */
public class SwapCurveBootstrapper {
    private final LocalDate tradeDate;
    private final RateIndex index;
    private final ZeroCurve discountCurve;
    private final CurveFitter fitter;
    private final DaycountConvention timeConvention;
    private final Compounding compounding;
    private final List<CurveFitter.Quote> quotes = new ArrayList<>();

    /**
     * Creates a new bootstrapper without quotes.
     * 
     * @param index (RateIndex) the reference rate
     * @param tradeDate (LocalDate) the date of the curve
     * @param discountCurve (ZeroCurve) the curve for discounting, null if the
     * swaps are discounted with the new curve
     * @param interpolator (CurveInterpolator) the interpolator for the zero
     * rates. It becomes part of the curve and must not be used elsewhere.
     * @param timeConvention (DaycountConvention) the convention for the time in
     * years of the zero rates. Act/Act ICMA is not possible.
     * @param compounding (Compounding) the compounding of the zero rates
     */
    public SwapCurveBootstrapper(RateIndex index, LocalDate tradeDate, ZeroCurve discountCurve, CurveInterpolator interpolator, DaycountConvention timeConvention, Compounding compounding) {
        if((discountCurve != null) && !discountCurve.getTradeDate().equals(tradeDate)) {
            throw new IllegalArgumentException("Discount curve of " + discountCurve.getTradeDate() + " does not fit to the trade date " + tradeDate);
        }

        this.index = index;
        this.tradeDate = tradeDate;
        this.discountCurve = discountCurve;
        this.timeConvention = timeConvention;
        this.compounding = compounding;
        this.fitter = new CurveFitter(tradeDate, interpolator, timeConvention, compounding);
    }

    /**
     * Adds a simple rate for one period, e.g. the current fixing of a term rate,
     * a deposit or the rate of a FRA.
     * 
     * @param start (LocalDate) the start of the period
     * @param end (LocalDate) the end of the period
     * @param rate (double) the rate in the daycount convention of the index
     * @return this bootstrapper (SwapCurveBootstrapper)
     * @throws DaycountException if the days cannot be calculated
     */
    public SwapCurveBootstrapper addRate(LocalDate start, LocalDate end, double rate) throws DaycountException {
        if(start.isBefore(this.tradeDate) || !start.isBefore(end)) throw new IllegalArgumentException("Invalid period from " + start + " to " + end);
        double interest = rate * this.index.getDaycountConvention().getFraction(start, end);
        if(!(interest > -1.0) || Double.isInfinite(interest)) throw new IllegalArgumentException("Invalid rate: " + rate);

        this.add(end, rate, curve -> curve.getDiscountFactor(start) / curve.getDiscountFactor(end) - 1.0 - interest);
        return this;
    }

    /**
     * Adds a swap whose fixed rate is the quoted rate, so that it is worth
     * nothing on the trade date.
     * 
     * @param swap (InterestRateSwap) a swap of a fixed rate against the
     * reference rate of this curve that has not started before the trade date
     * @return this bootstrapper (SwapCurveBootstrapper)
     * @throws DaycountException if the days cannot be calculated
     */
    public SwapCurveBootstrapper addSwap(InterestRateSwap swap) throws DaycountException {
        FixedLeg fixedLeg = swap.getFixedLeg();
        if(fixedLeg == null) throw new IllegalArgumentException("The swap must have exactly one fixed leg");

        InterestLeg otherLeg = fixedLeg == swap.getPayLeg() ? swap.getReceiveLeg() : swap.getPayLeg();
        if(!(otherLeg instanceof FloatingLeg floatingLeg) || !floatingLeg.getIndex().getName().equals(this.index.getName())) {
            throw new IllegalArgumentException("The swap has no leg with " + this.index.getName());
        }
        if(floatingLeg.getSchedule().getStart().isBefore(this.tradeDate)) throw new IllegalArgumentException("The swap has already started");

        LocalDate last = floatingLeg.getSchedule().getEnd();
        if(this.discountCurve == null) {
            for(InterestLeg leg : List.of(fixedLeg, floatingLeg)) {
                if(leg.getSchedule().getLastPaymentDate().isAfter(last)) last = leg.getSchedule().getLastPaymentDate();
            }
        }

        this.add(last, fixedLeg.getRate(), curve -> swap.getPresentValue(
                new RateMarket(this.discountCurve == null ? curve : this.discountCurve).setForwardCurve(this.index, curve)) / fixedLeg.getNotional());
        return this;
    }

    private interface ErrorFunction {
        double getError(ZeroCurve curve) throws CurveInterpolationException, DaycountException, ValuationException;
    }

    private void add(LocalDate last, double rate, ErrorFunction function) throws DaycountException {
        for(CurveFitter.Quote quote : this.quotes) {
            if(quote.getDate().equals(last)) throw new IllegalArgumentException("Second quote until " + last);
        }

        double time = this.timeConvention.getFraction(this.tradeDate, last);
        double estimate = this.compounding.getRate(Math.exp(-rate * time), time);

        this.quotes.add(new CurveFitter.Quote() {
            @Override
            public LocalDate getDate() {
                return last;
            }

            @Override
            public double estimateZeroRate() {
                return estimate;
            }

            @Override
            public double getError(ZeroCurve curve) throws CurveInterpolationException, DaycountException {
                try {
                    return 100.0 * function.getError(curve);
                }
                catch(ValuationException ex) {
                    throw new CurveInterpolationException(ex.getMessage());
                }
            }

            @Override
            public String toString() {
                return "quoted rate " + rate + " until " + last;
            }
        });
    }

    /**
     * Derives the curve.
     * 
     * @return the forward curve (ZeroCurve)
     * @throws CurveInterpolationException if there are no quotes, if no curve
     * fits them or if the interpolator has no rate for a date
     * @throws DaycountException if the days cannot be calculated
     */
    public ZeroCurve build() throws CurveInterpolationException, DaycountException {
        return this.fitter.fit(this.quotes);
    }
}
