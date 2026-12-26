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
import java.util.Currency;
import java.util.List;
import org.fimalib.calc.cal.daycount.DaycountConvention;
import org.fimalib.calc.cal.daycount.DaycountException;
import org.fimalib.instrument.curve.CurveInterpolationException;

/**
 * This class is the base class for a series of interest payments on a constant
 * notional, e.g. one side of a swap. The notional itself is not paid.
 * 
 * Payments on or before the valuation date are not part of the value.
 * 
 * @author Peter Werno
 */
public abstract class InterestLeg extends Instrument {
    private final Currency currency;
    private final double notional;
    private final PaymentSchedule schedule;
    private final DaycountConvention daycountConvention;

    /**
     * Creates a new leg.
     * 
     * @param currency (Currency) the currency
     * @param notional (double) the notional
     * @param schedule (PaymentSchedule) the interest periods
     * @param daycountConvention (DaycountConvention) the convention for the
     * interest
     */
    protected InterestLeg(Currency currency, double notional, PaymentSchedule schedule, DaycountConvention daycountConvention) {
        if(!(notional > 0.0) || Double.isInfinite(notional)) throw new IllegalArgumentException("Invalid notional: " + notional);

        this.currency = currency;
        this.notional = notional;
        this.schedule = schedule;
        this.daycountConvention = daycountConvention.forMaturity(schedule.getEnd());
    }

    public Currency getCurrency() {
        return currency;
    }

    public double getNotional() {
        return notional;
    }

    public PaymentSchedule getSchedule() {
        return schedule;
    }

    public DaycountConvention getDaycountConvention() {
        return daycountConvention;
    }

    /**
     * Returns the interest rate of a period.
     * 
     * @param period (InterestPeriod) the period
     * @param market (RateMarket) the curves and fixings
     * @return the rate per year (double)
     * @throws DaycountException if the days cannot be calculated
     * @throws CurveInterpolationException if a curve has no rate for a date
     * @throws ValuationException if a forward curve or a fixing is missing
     */
    public abstract double getRate(InterestPeriod period, RateMarket market) throws DaycountException, CurveInterpolationException, ValuationException;

    /**
     * Returns the fraction of a year for which interest accrues from the start
     * of a period until a date in this period.
     */
    double getFraction(InterestPeriod period, LocalDate date) throws DaycountException {
        return this.daycountConvention.getAccrualFraction(period.start(), date, period.regularStart(), period.regularEnd(), this.schedule.getFrequency());
    }

    private double getInterest(InterestPeriod period, RateMarket market) throws DaycountException, CurveInterpolationException, ValuationException {
        return this.notional * this.getRate(period, market) * this.getFraction(period, period.end());
    }

    /**
     * Returns the payments after the valuation date.
     * 
     * @param market (RateMarket) the curves and fixings
     * @return the interest payments (List of CashFlow) in chronological order
     * @throws DaycountException if the days cannot be calculated
     * @throws CurveInterpolationException if a curve has no rate for a date
     * @throws ValuationException if a forward curve or a fixing is missing
     */
    public List<CashFlow> getCashFlows(RateMarket market) throws DaycountException, CurveInterpolationException, ValuationException {
        ArrayList<CashFlow> cashFlows = new ArrayList<>();
        for(InterestPeriod period : this.schedule.getPeriods()) {
            if(!period.paymentDate().isAfter(market.getValuationDate())) continue;
            cashFlows.add(new CashFlow(period.paymentDate(), this.getInterest(period, market), this.currency));
        }

        return cashFlows;
    }

    /**
     * Returns the value of the payments after the valuation date.
     * 
     * @param market (RateMarket) the curves and fixings
     * @return the present value (double) in units of the currency
     * @throws DaycountException if the days cannot be calculated
     * @throws CurveInterpolationException if a curve has no rate for a date
     * @throws ValuationException if a forward curve or a fixing is missing
     */
    public double getPresentValue(RateMarket market) throws DaycountException, CurveInterpolationException, ValuationException {
        double value = 0.0;
        for(CashFlow cashFlow : this.getCashFlows(market)) {
            value += cashFlow.getCashFlow() * market.getDiscountCurve().getDiscountFactor(cashFlow.getCashFlowDate());
        }

        return value;
    }

    /**
     * Returns the value of an interest rate of 100%, i.e. the change of the
     * present value for a change of the fixed rate or the spread. Divided by
     * 10,000, it is the value of one basis point.
     * 
     * @param market (RateMarket) the curves, only the discount curve is used
     * @return the annuity (double) in units of the currency
     * @throws DaycountException if the days cannot be calculated
     * @throws CurveInterpolationException if the curve has no rate for a date
     */
    public double getAnnuity(RateMarket market) throws DaycountException, CurveInterpolationException {
        double annuity = 0.0;
        for(InterestPeriod period : this.schedule.getPeriods()) {
            if(!period.paymentDate().isAfter(market.getValuationDate())) continue;
            annuity += this.notional * this.getFraction(period, period.end()) * market.getDiscountCurve().getDiscountFactor(period.paymentDate());
        }

        return annuity;
    }
}
