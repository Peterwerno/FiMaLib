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
import java.util.HashMap;
import java.util.Map;
import org.fimalib.calc.cal.daycount.DaycountException;
import org.fimalib.instrument.curve.CurveInterpolationException;

/**
 * The market data for the valuation of interest rate products on one date: one
 * curve for discounting (e.g. OIS), one forward curve for each reference rate
 * and the fixings that are already known.
 * 
 * - The valuation date is the date of the discount curve.
 * - There is no default for a missing forward curve or fixing. To project and
 *   discount with the same curve, it has to be set for both.
 * - Rates that were fixed before the valuation date have to be given as
 *   fixings. A term rate that is fixed on the valuation date is taken from the
 *   fixings if it is known and from the forward curve otherwise. For overnight
 *   rates, the forward curve starts on the valuation date.
 * 
 * @author Peter Werno
 */
public class RateMarket {
    private final ZeroCurve discountCurve;
    private final Map<String, ZeroCurve> forwardCurves = new HashMap<>();
    private final Map<String, Map<LocalDate, Double>> fixings = new HashMap<>();

    /**
     * Creates a new market without forward curves.
     * 
     * @param discountCurve (ZeroCurve) the curve for discounting
     */
    public RateMarket(ZeroCurve discountCurve) {
        this.discountCurve = discountCurve;
    }

    /**
     * Sets the forward curve of a reference rate. The forward rates are derived
     * from its discount factors.
     * 
     * @param index (RateIndex) the reference rate
     * @param curve (ZeroCurve) the forward curve
     * @return this market (RateMarket)
     */
    public RateMarket setForwardCurve(RateIndex index, ZeroCurve curve) {
        if(!curve.getTradeDate().equals(this.getValuationDate())) {
            throw new IllegalArgumentException("Forward curve of " + curve.getTradeDate() + " does not fit to the discount curve of " + this.getValuationDate());
        }

        this.forwardCurves.put(index.getName(), curve);
        return this;
    }

    /**
     * Adds a rate that has been fixed.
     * 
     * @param index (RateIndex) the reference rate
     * @param fixingDate (LocalDate) the date to which the fixing belongs. For
     * overnight rates, this is the start of the night and not the day of
     * publication.
     * @param rate (double) the rate, e.g. 0.02 for 2%
     * @return this market (RateMarket)
     */
    public RateMarket addFixing(RateIndex index, LocalDate fixingDate, double rate) {
        if(!Double.isFinite(rate)) throw new IllegalArgumentException("Invalid fixing: " + rate);

        this.fixings.computeIfAbsent(index.getName(), name -> new HashMap<>()).put(fixingDate, rate);
        return this;
    }

    public LocalDate getValuationDate() {
        return this.discountCurve.getTradeDate();
    }

    public ZeroCurve getDiscountCurve() {
        return this.discountCurve;
    }

    /**
     * Returns the rate of an index for an interest period, either from the
     * fixings, from the forward curve or, if the period of an overnight rate has
     * already started, from both.
     * 
     * @param index (RateIndex) the reference rate
     * @param start (LocalDate) the start of the interest period
     * @param end (LocalDate) the end of the interest period
     * @return the simple rate per year for the whole period (double) in the
     * daycount convention of the index
     * @throws DaycountException if the days cannot be calculated
     * @throws CurveInterpolationException if the curve has no rate for a date
     * @throws ValuationException if the forward curve or a fixing is missing
     */
    public double getRate(RateIndex index, LocalDate start, LocalDate end) throws DaycountException, CurveInterpolationException, ValuationException {
        if(index.isOvernight()) return (this.getOvernightGrowth(index, start, end) - 1.0) / index.getDaycountConvention().getFraction(start, end);

        LocalDate fixingDate = index.getFixingDate(start);
        if(fixingDate.isBefore(this.getValuationDate())) return this.getFixing(index, fixingDate);
        if(fixingDate.equals(this.getValuationDate())) {
            Double fixing = this.findFixing(index, fixingDate);
            if(fixing != null) return fixing;
        }

        return this.getForwardCurve(index).getForwardRate(start, end, index.getDaycountConvention());
    }

    /**
     * Compounds the known fixings until the valuation date and continues with
     * the forward curve.
     */
    private double getOvernightGrowth(RateIndex index, LocalDate start, LocalDate end) throws DaycountException, CurveInterpolationException, ValuationException {
        double growth = 1.0;
        LocalDate date = start;

        while(date.isBefore(this.getValuationDate()) && date.isBefore(end)) {
            LocalDate next = index.getCalendar().calcBusinessDayOffset(date, 1);
            if(next.isAfter(end)) next = end;

            growth *= 1.0 + this.getFixing(index, index.getFixingDate(date)) * index.getDaycountConvention().getFraction(date, next);
            date = next;
        }
        if(!date.isBefore(end)) return growth;

        ZeroCurve curve = this.getForwardCurve(index);
        return growth * curve.getDiscountFactor(date) / curve.getDiscountFactor(end);
    }

    private ZeroCurve getForwardCurve(RateIndex index) throws ValuationException {
        ZeroCurve curve = this.forwardCurves.get(index.getName());
        if(curve == null) throw new ValuationException("No forward curve for " + index.getName());

        return curve;
    }

    private Double findFixing(RateIndex index, LocalDate date) {
        return this.fixings.getOrDefault(index.getName(), Map.of()).get(date);
    }

    private double getFixing(RateIndex index, LocalDate date) throws ValuationException {
        Double fixing = this.findFixing(index, date);
        if(fixing == null) throw new ValuationException("No fixing of " + index.getName() + " for " + date);

        return fixing;
    }
}
