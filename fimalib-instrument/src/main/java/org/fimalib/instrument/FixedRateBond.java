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
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Currency;
import java.util.List;
import org.fimalib.calc.cal.daycount.DaycountConvention;
import org.fimalib.calc.cal.daycount.DaycountException;

/**
 * This class implements a bond with a fixed coupon that is redeemed at 100% on
 * its maturity date. A coupon rate of zero makes it a zero bond.
 * 
 * Conventions:
 * - Prices, accrued interest and cash flows are per 100 units of nominal value.
 *   Rates and yields are decimal numbers, i.e. 0.05 for 5%.
 * - Coupon dates are calculated backwards from the maturity date. If the
 *   interest start date is not a coupon date, the first coupon is short,
 *   unless a later first payment is given.
 * - Coupon dates are not moved on weekends and holidays, as is usual for the
 *   calculation of yields.
 * - Without a yield method, the yield is the ICMA yield, compounded with the
 *   coupon frequency also in the last coupon period. YieldMethod has the
 *   alternative for markets that use simple interest there (e.g. the USA).
 * - On a coupon date, the coupon belongs to the seller and the accrued interest
 *   is zero. There is no ex-dividend period.
 * 
 * @author Peter Werno
 */
public class FixedRateBond extends Bond {
    private static final double REDEMPTION = 100.0;
    private static final int MAX_ITERATIONS = 200;
    private static final double YIELD_ACCURACY = 1e-14;

    private final Currency currency;
    private final LocalDate interestStart;
    private final LocalDate firstPayment;
    private final LocalDate maturity;
    private final double couponRate;
    private final int frequency;
    private final DaycountConvention daycountConvention;
    private final boolean endOfMonth;

    // Regular coupon dates. The first one is on or before the interest start.
    private final List<LocalDate> schedule;

    /**
     * Creates a new bond whose coupons are paid on the same day of month as the
     * maturity date.
     * 
     * @param currency (Currency) the currency
     * @param interestStart (LocalDate) the date from which interest accrues
     * @param maturity (LocalDate) the maturity date
     * @param couponRate (double) the coupon per year, e.g. 0.05 for 5%
     * @param frequency (int) the number of coupons per year (1, 2, 3, 4, 6, 12)
     * @param daycountConvention (DaycountConvention) the daycount convention
     */
    public FixedRateBond(Currency currency, LocalDate interestStart, LocalDate maturity, double couponRate, int frequency, DaycountConvention daycountConvention) {
        this(currency, interestStart, maturity, couponRate, frequency, daycountConvention, false);
    }

    /**
     * Creates a new bond.
     * 
     * @param currency (Currency) the currency
     * @param interestStart (LocalDate) the date from which interest accrues
     * @param maturity (LocalDate) the maturity date
     * @param couponRate (double) the coupon per year, e.g. 0.05 for 5%
     * @param frequency (int) the number of coupons per year (1, 2, 3, 4, 6, 12)
     * @param daycountConvention (DaycountConvention) the daycount convention
     * @param endOfMonth (boolean) whether all coupons are paid at the end of
     * the month if the maturity date is the last day of a month
     */
    public FixedRateBond(Currency currency, LocalDate interestStart, LocalDate maturity, double couponRate, int frequency, DaycountConvention daycountConvention, boolean endOfMonth) {
        this(currency, interestStart, null, maturity, couponRate, frequency, daycountConvention, endOfMonth);
    }

    /**
     * Creates a new bond whose first coupon can be long, i.e. cover more than
     * one coupon period. This is common for German government bonds.
     * 
     * @param currency (Currency) the currency
     * @param interestStart (LocalDate) the date from which interest accrues
     * @param firstPayment (LocalDate) the date of the first coupon, null for
     * the first regular coupon date after the interest start
     * @param maturity (LocalDate) the maturity date
     * @param couponRate (double) the coupon per year, e.g. 0.05 for 5%
     * @param frequency (int) the number of coupons per year (1, 2, 3, 4, 6, 12)
     * @param daycountConvention (DaycountConvention) the daycount convention
     * @param endOfMonth (boolean) whether all coupons are paid at the end of
     * the month if the maturity date is the last day of a month
     */
    public FixedRateBond(Currency currency, LocalDate interestStart, LocalDate firstPayment, LocalDate maturity, double couponRate, int frequency, DaycountConvention daycountConvention, boolean endOfMonth) {
        if(!interestStart.isBefore(maturity)) throw new IllegalArgumentException("Interest start must be before maturity");
        if((frequency < 1) || (12 % frequency != 0)) throw new IllegalArgumentException("Unsupported coupon frequency: " + frequency);
        if(!(couponRate >= 0.0) || Double.isInfinite(couponRate)) throw new IllegalArgumentException("Invalid coupon rate: " + couponRate);

        this.currency = currency;
        this.interestStart = interestStart;
        this.maturity = maturity;
        this.couponRate = couponRate;
        this.frequency = frequency;
        this.daycountConvention = daycountConvention;
        this.endOfMonth = endOfMonth && (maturity.getDayOfMonth() == maturity.lengthOfMonth());
        this.schedule = createSchedule();
        this.firstPayment = firstPayment == null ? this.schedule.get(1) : firstPayment;
        if(this.schedule.indexOf(this.firstPayment) < 1) throw new IllegalArgumentException("First payment is not a coupon date: " + firstPayment);
    }

    private List<LocalDate> createSchedule() {
        ArrayList<LocalDate> dates = new ArrayList<>();
        LocalDate date = this.maturity;
        dates.add(date);

        for(int i=1; date.isAfter(this.interestStart); i++) {
            // Always start from maturity to keep the day of month (e.g. the 30th)
            date = this.maturity.minusMonths((long)i * 12 / this.frequency);
            if(this.endOfMonth) date = YearMonth.from(date).atEndOfMonth();
            dates.add(0, date);
        }

        return dates;
    }

    public Currency getCurrency() {
        return currency;
    }

    public LocalDate getInterestStart() {
        return interestStart;
    }

    public LocalDate getFirstPayment() {
        return firstPayment;
    }

    public LocalDate getMaturity() {
        return maturity;
    }

    public double getCouponRate() {
        return couponRate;
    }

    public int getFrequency() {
        return frequency;
    }

    public DaycountConvention getDaycountConvention() {
        return daycountConvention;
    }

    @Override
    public List<CashFlow> getCashFlows(LocalDate settlementDate) throws DaycountException {
        ArrayList<CashFlow> cashFlows = new ArrayList<>();

        for(int i=1; i<this.schedule.size(); i++) {
            LocalDate date = this.schedule.get(i);
            if(!date.isAfter(settlementDate)) continue;

            double amount = getCoupon(i);
            if(date.equals(this.maturity)) amount += REDEMPTION;
            if(amount != 0.0) cashFlows.add(new CashFlow(date, amount, this.currency));
        }

        return cashFlows;
    }

    @Override
    public double getAccruedInterest(LocalDate settlementDate) throws DaycountException, BondException {
        int next = getNextCouponIndex(settlementDate);
        double accrued = getAccruedInPeriod(next, settlementDate);

        // Nothing has been paid yet in the earlier periods of a long first coupon
        if(this.schedule.get(next).isAfter(this.firstPayment)) return accrued;
        for(int i=1; i<next; i++) accrued += getAccruedInPeriod(i, this.schedule.get(i));

        return accrued;
    }

    /**
     * Returns the interest from the start of a coupon period, or from the
     * interest start if this is later, until a date in this period.
     */
    private double getAccruedInPeriod(int index, LocalDate date) throws DaycountException {
        LocalDate periodStart = this.schedule.get(index - 1);
        LocalDate accrualStart = periodStart.isBefore(this.interestStart) ? this.interestStart : periodStart;

        return REDEMPTION * this.couponRate * this.daycountConvention.getAccrualFraction(
                accrualStart, date, periodStart, this.schedule.get(index), this.frequency);
    }

    /**
     * Returns the price including accrued interest for a given yield.
     * 
     * @param settlementDate (LocalDate) the settlement date
     * @param yield (double) the yield, e.g. 0.05 for 5%
     * @return the dirty price per 100 nominal (double)
     * @throws DaycountException if the days cannot be calculated
     * @throws BondException if the settlement date or the yield is invalid
     */
    public double getDirtyPrice(LocalDate settlementDate, double yield) throws DaycountException, BondException {
        return getDirtyPrice(settlementDate, yield, YieldMethod.COMPOUNDED);
    }

    /**
     * Returns the price including accrued interest for a given yield.
     * 
     * @param settlementDate (LocalDate) the settlement date
     * @param yield (double) the yield, e.g. 0.05 for 5%
     * @param method (YieldMethod) COMPOUNDED or SIMPLE_LAST_PERIOD
     * @return the dirty price per 100 nominal (double)
     * @throws DaycountException if the days cannot be calculated
     * @throws BondException if the settlement date, the yield or the method is
     * invalid
     */
    public double getDirtyPrice(LocalDate settlementDate, double yield, YieldMethod method) throws DaycountException, BondException {
        return new Valuation(settlementDate, method).calculate(yield)[0];
    }

    @Override
    public double getCleanPrice(LocalDate settlementDate, double yield, YieldMethod method) throws DaycountException, BondException {
        return getDirtyPrice(settlementDate, yield, method) - getAccruedInterest(settlementDate);
    }

    /**
     * Returns the price without accrued interest (as quoted) for a given yield.
     * 
     * @param settlementDate (LocalDate) the settlement date
     * @param yield (double) the yield, e.g. 0.05 for 5%
     * @return the clean price per 100 nominal (double)
     * @throws DaycountException if the days cannot be calculated
     * @throws BondException if the settlement date or the yield is invalid
     */
    public double getCleanPrice(LocalDate settlementDate, double yield) throws DaycountException, BondException {
        return getDirtyPrice(settlementDate, yield) - getAccruedInterest(settlementDate);
    }

    /**
     * Returns the yield for a given price without accrued interest.
     * 
     * @param settlementDate (LocalDate) the settlement date
     * @param cleanPrice (double) the clean price per 100 nominal
     * @return the yield (double), e.g. 0.05 for 5%
     * @throws DaycountException if the days cannot be calculated
     * @throws BondException if there is no yield for this price
     */
    public double getYield(LocalDate settlementDate, double cleanPrice) throws DaycountException, BondException {
        return getYield(settlementDate, cleanPrice, YieldMethod.COMPOUNDED);
    }

    @Override
    public double getYield(LocalDate settlementDate, double cleanPrice, YieldMethod method) throws DaycountException, BondException {
        return new Valuation(settlementDate, method).solveYield(cleanPrice + getAccruedInterest(settlementDate));
    }

    /**
     * Returns the modified duration, i.e. the relative change of the dirty
     * price for a change of the yield (with opposite sign).
     * 
     * @param settlementDate (LocalDate) the settlement date
     * @param yield (double) the yield, e.g. 0.05 for 5%
     * @return the modified duration in years (double)
     * @throws DaycountException if the days cannot be calculated
     * @throws BondException if the settlement date or the yield is invalid
     */
    public double getModifiedDuration(LocalDate settlementDate, double yield) throws DaycountException, BondException {
        double[] priceAndSlope = new Valuation(settlementDate, YieldMethod.COMPOUNDED).calculate(yield);
        return -priceAndSlope[1] / priceAndSlope[0];
    }

    /**
     * Returns the Macaulay duration, i.e. the average time until payment
     * weighted with the present values of the cash flows.
     * 
     * @param settlementDate (LocalDate) the settlement date
     * @param yield (double) the yield, e.g. 0.05 for 5%
     * @return the Macaulay duration in years (double)
     * @throws DaycountException if the days cannot be calculated
     * @throws BondException if the settlement date or the yield is invalid
     */
    public double getMacaulayDuration(LocalDate settlementDate, double yield) throws DaycountException, BondException {
        return getModifiedDuration(settlementDate, yield) * (1.0 + yield / this.frequency);
    }

    private double getCoupon(int index) throws DaycountException {
        LocalDate date = this.schedule.get(index);
        if(date.isBefore(this.firstPayment)) return 0.0;

        double regular = REDEMPTION * this.couponRate / this.frequency;
        if(date.isAfter(this.firstPayment)) return regular;

        double coupon = 0.0;
        for(int i=1; i<=index; i++) {
            coupon += this.schedule.get(i - 1).isBefore(this.interestStart) ? getAccruedInPeriod(i, this.schedule.get(i)) : regular;
        }

        return coupon;
    }

    private int getNextCouponIndex(LocalDate settlementDate) throws BondException {
        if(settlementDate.isBefore(this.interestStart)) throw new BondException("Settlement date is before the interest start");

        for(int i=1; i<this.schedule.size(); i++) {
            if(this.schedule.get(i).isAfter(settlementDate)) return i;
        }

        throw new BondException("Settlement date must be before maturity");
    }

    /**
     * The remaining cash flows with their time to payment in coupon periods.
     */
    private class Valuation {
        private final double[] amounts;
        private final double[] periods;
        private final boolean simple;

        Valuation(LocalDate settlementDate, YieldMethod method) throws DaycountException, BondException {
            if((method != YieldMethod.COMPOUNDED) && (method != YieldMethod.SIMPLE_LAST_PERIOD)) {
                throw new BondException("Yield method " + method + " does not apply to bonds with coupons");
            }

            int next = getNextCouponIndex(settlementDate);
            LocalDate periodStart = schedule.get(next - 1);
            LocalDate periodEnd = schedule.get(next);
            double elapsed = daycountConvention.getNumerator(periodStart, settlementDate)
                    / daycountConvention.getNumerator(periodStart, periodEnd);
            int count = schedule.size() - next;

            this.amounts = new double[count];
            this.periods = new double[count];

            for(int i=0; i<count; i++) {
                this.amounts[i] = getCoupon(next + i);
                this.periods[i] = i + 1 - elapsed;
            }

            this.amounts[count - 1] += REDEMPTION;
            this.simple = (method == YieldMethod.SIMPLE_LAST_PERIOD) && (count == 1);
        }

        /**
         * Returns the dirty price and its derivative with respect to the yield.
         */
        double[] calculate(double yield) throws BondException {
            double growth = 1.0 + yield / frequency;
            if(!(growth > 0.0)) throw new BondException("Invalid yield: " + yield);

            if(this.simple) {
                double factor = 1.0 + yield / frequency * this.periods[0];
                return new double[] {this.amounts[0] / factor, -this.amounts[0] * this.periods[0] / (frequency * factor * factor)};
            }

            double price = 0.0;
            double slope = 0.0;

            for(int i=0; i<this.amounts.length; i++) {
                double presentValue = this.amounts[i] * Math.pow(growth, -this.periods[i]);
                price += presentValue;
                slope -= presentValue * this.periods[i] / (growth * frequency);
            }

            return new double[] {price, slope};
        }

        /**
         * Solves for the yield with Newton's method. Steps that leave the
         * interval known to contain the solution are replaced by bisection.
         */
        double solveYield(double dirtyPrice) throws BondException {
            if(!(dirtyPrice > 0.0) || Double.isInfinite(dirtyPrice)) throw new BondException("Invalid price: " + dirtyPrice);

            // The price falls with rising yield
            double low = -frequency * (1.0 - 1e-9);
            double high = 1.0;

            if(calculate(low)[0] < dirtyPrice) throw new BondException("No yield for price " + dirtyPrice);
            while(calculate(high)[0] > dirtyPrice) {
                high *= 2.0;
                if(high > 1e12) throw new BondException("No yield for price " + dirtyPrice);
            }

            double yield = couponRate;

            for(int i=0; i<MAX_ITERATIONS; i++) {
                double[] priceAndSlope = calculate(yield);
                double difference = priceAndSlope[0] - dirtyPrice;
                if(difference == 0.0) return yield;

                if(difference > 0.0) low = yield;
                else high = yield;

                double newYield = yield - difference / priceAndSlope[1];
                if(!(newYield > low) || !(newYield < high)) newYield = (low + high) / 2.0;
                if(Math.abs(newYield - yield) <= YIELD_ACCURACY * Math.max(1.0, Math.abs(newYield))) return newYield;

                yield = newYield;
            }

            throw new BondException("Yield calculation did not converge for price " + dirtyPrice);
        }
    }
}
