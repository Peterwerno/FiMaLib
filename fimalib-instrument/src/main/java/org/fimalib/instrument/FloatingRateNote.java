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
 * This class implements a floating rate note (floater) that is redeemed at 100%
 * with its last interest payment.
 * 
 * - Prices, accrued interest and cash flows are per 100 units of nominal value.
 * - The prices apply to payment on the settlement date, which may be later than
 *   the valuation date.
 * - The interest of a period belongs to the seller if the note is settled at the
 *   end of this period or later.
 * - The credit risk of the issuer is expressed as a spread over the zero rates
 *   of the discount curve. It does not change the projected interest.
 * - There is no cap and no floor. The value of a floor at 0% for the interest,
 *   as many notes have, is not included.
 * 
 * @author Peter Werno
 */
public class FloatingRateNote extends Instrument {
    private static final double NOMINAL = 100.0;

    private final FloatingLeg leg;

    /**
     * Creates a new floating rate note with the daycount convention of the
     * reference rate.
     * 
     * @param currency (Currency) the currency
     * @param index (RateIndex) the reference rate
     * @param margin (double) the margin over the reference rate, e.g. 0.001 for
     * 10 basis points
     * @param schedule (PaymentSchedule) the interest periods
     */
    public FloatingRateNote(Currency currency, RateIndex index, double margin, PaymentSchedule schedule) {
        this(currency, index, margin, schedule, index.getDaycountConvention());
    }

    /**
     * Creates a new floating rate note.
     * 
     * @param currency (Currency) the currency
     * @param index (RateIndex) the reference rate
     * @param margin (double) the margin over the reference rate, e.g. 0.001 for
     * 10 basis points
     * @param schedule (PaymentSchedule) the interest periods
     * @param daycountConvention (DaycountConvention) the convention for the
     * interest
     */
    public FloatingRateNote(Currency currency, RateIndex index, double margin, PaymentSchedule schedule, DaycountConvention daycountConvention) {
        this.leg = new FloatingLeg(currency, NOMINAL, index, margin, schedule, daycountConvention);
    }

    /**
     * Returns the interest payments without the redemption.
     * 
     * @return the leg (FloatingLeg) with a notional of 100
     */
    public FloatingLeg getLeg() {
        return leg;
    }

    /**
     * Returns the cash flows that a buyer receives, with projected interest.
     * 
     * @param settlementDate (LocalDate) the settlement date
     * @param market (RateMarket) the curves and fixings
     * @return the cash flows (List of CashFlow) in chronological order
     * @throws DaycountException if the days cannot be calculated
     * @throws CurveInterpolationException if a curve has no rate for a date
     * @throws ValuationException if a forward curve or a fixing is missing
     */
    public List<CashFlow> getCashFlows(LocalDate settlementDate, RateMarket market) throws DaycountException, CurveInterpolationException, ValuationException {
        ArrayList<CashFlow> cashFlows = new ArrayList<>();
        List<InterestPeriod> periods = this.leg.getSchedule().getPeriods();

        for(int i=0; i<periods.size(); i++) {
            InterestPeriod period = periods.get(i);
            if(!period.end().isAfter(settlementDate)) continue;

            double amount = NOMINAL * this.leg.getRate(period, market) * this.leg.getFraction(period, period.end());
            if(i == periods.size() - 1) amount += NOMINAL;
            cashFlows.add(new CashFlow(period.paymentDate(), amount, this.leg.getCurrency()));
        }

        return cashFlows;
    }

    /**
     * Returns the interest accrued since the start of the interest period.
     * 
     * @param settlementDate (LocalDate) the settlement date
     * @param market (RateMarket) the curves and fixings
     * @return the accrued interest per 100 nominal (double)
     * @throws DaycountException if the days cannot be calculated
     * @throws CurveInterpolationException if a curve has no rate for a date
     * @throws ValuationException if a forward curve or a fixing is missing or if
     * the settlement date is outside of the life of the note
     */
    public double getAccruedInterest(LocalDate settlementDate, RateMarket market) throws DaycountException, CurveInterpolationException, ValuationException {
        InterestPeriod period = this.getPeriod(settlementDate);
        if(!settlementDate.isAfter(period.start())) return 0.0;

        // A term rate applies to the whole period, an overnight rate is only
        // compounded until the settlement date
        double rate = this.leg.getIndex().isOvernight()
                ? market.getRate(this.leg.getIndex(), period.start(), settlementDate) + this.leg.getSpread()
                : this.leg.getRate(period, market);
        return NOMINAL * rate * this.leg.getFraction(period, settlementDate);
    }

    private InterestPeriod getPeriod(LocalDate settlementDate) throws ValuationException {
        PaymentSchedule schedule = this.leg.getSchedule();
        if(settlementDate.isBefore(schedule.getStart())) throw new ValuationException("Settlement date is before the interest start");

        for(InterestPeriod period : schedule.getPeriods()) {
            if(period.end().isAfter(settlementDate)) return period;
        }
        throw new ValuationException("Settlement date must be before maturity");
    }

    /**
     * Returns the price including accrued interest.
     * 
     * @param settlementDate (LocalDate) the settlement date
     * @param market (RateMarket) the curves and fixings
     * @param spread (double) the spread added to all zero rates of the discount
     * curve, in the compounding of this curve, e.g. 0.01 for 100 basis points
     * @return the dirty price per 100 nominal (double)
     * @throws DaycountException if the days cannot be calculated
     * @throws CurveInterpolationException if a curve has no rate for a date
     * @throws ValuationException if a forward curve or a fixing is missing or if
     * the settlement date is outside of the life of the note
     * @throws BondException if the spread is invalid
     */
    public double getDirtyPrice(LocalDate settlementDate, RateMarket market, double spread) throws DaycountException, CurveInterpolationException, ValuationException, BondException {
        return this.getValuation(settlementDate, market).calculate(spread);
    }

    /**
     * Returns the price without accrued interest (as quoted).
     * 
     * @param settlementDate (LocalDate) the settlement date
     * @param market (RateMarket) the curves and fixings
     * @param spread (double) the spread added to all zero rates of the discount
     * curve, in the compounding of this curve, e.g. 0.01 for 100 basis points
     * @return the clean price per 100 nominal (double)
     * @throws DaycountException if the days cannot be calculated
     * @throws CurveInterpolationException if a curve has no rate for a date
     * @throws ValuationException if a forward curve or a fixing is missing or if
     * the settlement date is outside of the life of the note
     * @throws BondException if the spread is invalid
     */
    public double getCleanPrice(LocalDate settlementDate, RateMarket market, double spread) throws DaycountException, CurveInterpolationException, ValuationException, BondException {
        return this.getDirtyPrice(settlementDate, market, spread) - this.getAccruedInterest(settlementDate, market);
    }

    /**
     * Returns the constant spread over all zero rates of the discount curve that
     * results in a given price (z-spread). It differs slightly from the discount
     * margin, which is a simple spread per interest period.
     * 
     * @param settlementDate (LocalDate) the settlement date
     * @param market (RateMarket) the curves and fixings
     * @param cleanPrice (double) the clean price per 100 nominal
     * @return the spread (double) in the compounding of the discount curve, e.g.
     * 0.01 for 100 basis points
     * @throws DaycountException if the days cannot be calculated
     * @throws CurveInterpolationException if a curve has no rate for a date
     * @throws ValuationException if a forward curve or a fixing is missing or if
     * the settlement date is outside of the life of the note
     * @throws BondException if there is no spread for this price
     */
    public double getZSpread(LocalDate settlementDate, RateMarket market, double cleanPrice) throws DaycountException, CurveInterpolationException, ValuationException, BondException {
        return this.getValuation(settlementDate, market).solveSpread(cleanPrice + this.getAccruedInterest(settlementDate, market));
    }

    private CurveValuation getValuation(LocalDate settlementDate, RateMarket market) throws DaycountException, CurveInterpolationException, ValuationException {
        this.getPeriod(settlementDate);
        return new CurveValuation(settlementDate, market.getDiscountCurve(), this.getCashFlows(settlementDate, market));
    }
}
