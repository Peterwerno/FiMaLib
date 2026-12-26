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
 * - If the last regular payment is given, coupon dates are calculated from this
 *   date in both directions instead. The last coupon is short or long then.
 *   Interest and yield of an irregular period refer to the regular coupon
 *   periods in which it lies.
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
    private final LocalDate lastRegularPayment;
    private final LocalDate maturity;
    private final double couponRate;
    private final int frequency;
    private final DaycountConvention daycountConvention;
    private final boolean endOfMonth;

    // Regular coupon dates. The first one is on or before the interest start, the
    // last one on or after maturity. Irregular coupons skip some of these dates.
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
        this(currency, interestStart, null, null, maturity, couponRate, frequency, daycountConvention, endOfMonth);
    }

    /**
     * Creates a new bond whose first and last coupon can be irregular, i.e.
     * shorter or longer than one coupon period. Long first coupons are common
     * for German government bonds.
     * 
     * @param currency (Currency) the currency
     * @param interestStart (LocalDate) the date from which interest accrues
     * @param firstPayment (LocalDate) the date of the first coupon, null for
     * the first regular coupon date after the interest start
     * @param lastRegularPayment (LocalDate) the coupon date before the last
     * coupon, null if the last coupon is regular. If the bond only pays at
     * maturity, this is the interest start.
     * @param maturity (LocalDate) the maturity date
     * @param couponRate (double) the coupon per year, e.g. 0.05 for 5%
     * @param frequency (int) the number of coupons per year (1, 2, 3, 4, 6, 12)
     * @param daycountConvention (DaycountConvention) the daycount convention
     * @param endOfMonth (boolean) whether all coupons are paid at the end of
     * the month if the last regular payment, or the maturity date
     * without one, is the last day of a month
     */
    public FixedRateBond(Currency currency, LocalDate interestStart, LocalDate firstPayment, LocalDate lastRegularPayment, LocalDate maturity, double couponRate, int frequency, DaycountConvention daycountConvention, boolean endOfMonth) {
        if(!interestStart.isBefore(maturity)) throw new IllegalArgumentException("Interest start must be before maturity");
        if((frequency < 1) || (12 % frequency != 0)) throw new IllegalArgumentException("Unsupported coupon frequency: " + frequency);
        if(!(couponRate >= 0.0) || Double.isInfinite(couponRate)) throw new IllegalArgumentException("Invalid coupon rate: " + couponRate);

        if((lastRegularPayment != null) && (lastRegularPayment.isBefore(interestStart) || !lastRegularPayment.isBefore(maturity))) {
            throw new IllegalArgumentException("Last regular payment must be between interest start and maturity: " + lastRegularPayment);
        }

        this.currency = currency;
        this.interestStart = interestStart;
        this.maturity = maturity;
        this.couponRate = couponRate;
        this.frequency = frequency;
        this.daycountConvention = daycountConvention.forMaturity(maturity);
        this.lastRegularPayment = lastRegularPayment;

        LocalDate anchor = lastRegularPayment == null ? maturity : lastRegularPayment;
        this.endOfMonth = endOfMonth && (anchor.getDayOfMonth() == anchor.lengthOfMonth());
        this.schedule = createSchedule(anchor);

        // Without a regular payment, the only coupon is paid at maturity
        LocalDate defaultPayment = interestStart.equals(lastRegularPayment) ? maturity : this.schedule.get(1);
        this.firstPayment = firstPayment == null ? defaultPayment : firstPayment;

        LocalDate latest = lastRegularPayment == null || interestStart.equals(lastRegularPayment) ? maturity : lastRegularPayment;
        boolean couponDate = this.firstPayment.equals(maturity) || (this.schedule.indexOf(this.firstPayment) >= 1);
        if(!couponDate || this.firstPayment.isAfter(latest)) throw new IllegalArgumentException("First payment is not a coupon date: " + firstPayment);
    }

    private List<LocalDate> createSchedule(LocalDate anchor) {
        ArrayList<LocalDate> dates = new ArrayList<>();
        dates.add(anchor);

        for(int i=1; dates.get(0).isAfter(this.interestStart); i++) dates.add(0, getCouponDate(anchor, -i));
        for(int i=1; dates.get(dates.size() - 1).isBefore(this.maturity); i++) dates.add(getCouponDate(anchor, i));

        return dates;
    }

    /**
     * Returns the regular coupon date a number of periods after (or before) the
     * anchor. Always starts from the anchor to keep the day of month (e.g. the
     * 30th).
     */
    private LocalDate getCouponDate(LocalDate anchor, int periods) {
        LocalDate date = anchor.plusMonths((long)periods * 12 / this.frequency);
        return this.endOfMonth ? YearMonth.from(date).atEndOfMonth() : date;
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

    /**
     * Returns the coupon date before an irregular last coupon.
     * 
     * @return the date (LocalDate), null if the last coupon is regular
     */
    public LocalDate getLastRegularPayment() {
        return lastRegularPayment;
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
            LocalDate date = getPeriodEnd(i);
            if(!date.isAfter(settlementDate)) continue;

            double amount = getPayment(i);
            if(amount != 0.0) cashFlows.add(new CashFlow(date, amount, this.currency));
        }

        return cashFlows;
    }

    @Override
    public double getAccruedInterest(LocalDate settlementDate) throws DaycountException, BondException {
        int next = getNextCouponIndex(settlementDate);
        return getUnpaidInterest(next) + getAccruedInPeriod(next, settlementDate);
    }

    /**
     * Returns the end of a period, which is the maturity date for the last one.
     */
    private LocalDate getPeriodEnd(int index) {
        LocalDate date = this.schedule.get(index);
        return date.isAfter(this.maturity) ? this.maturity : date;
    }

    /**
     * Returns whether a coupon is paid at the end of a period. There is none
     * within a long first or last coupon.
     */
    private boolean isPaid(int index) {
        LocalDate date = getPeriodEnd(index);
        if(date.equals(this.maturity)) return true;
        if(date.isBefore(this.firstPayment)) return false;
        return (this.lastRegularPayment == null) || !date.isAfter(this.lastRegularPayment);
    }

    /**
     * Returns the first payment date after a date before maturity, also if the
     * coupon is zero.
     */
    LocalDate getNextPaymentDate(LocalDate date) {
        for(int i=1; i<this.schedule.size(); i++) {
            if(isPaid(i) && getPeriodEnd(i).isAfter(date)) return getPeriodEnd(i);
        }
        return this.maturity;
    }

    /**
     * Returns the last payment date on or before a date, or the interest start if
     * there was no payment.
     */
    LocalDate getLastPaymentDate(LocalDate date) {
        LocalDate last = this.interestStart;
        for(int i=1; i<this.schedule.size(); i++) {
            if(isPaid(i) && !getPeriodEnd(i).isAfter(date)) last = getPeriodEnd(i);
        }
        return last;
    }

    /**
     * Returns the interest of the earlier periods that has not been paid when a
     * period starts. This is only the case within a long first or last coupon.
     */
    private double getUnpaidInterest(int index) throws DaycountException {
        double interest = 0.0;
        for(int i=index-1; (i > 0) && !isPaid(i); i--) interest += getPeriodInterest(i);
        return interest;
    }

    /**
     * Returns the interest of a whole period.
     */
    private double getPeriodInterest(int index) throws DaycountException {
        boolean regular = !this.schedule.get(index - 1).isBefore(this.interestStart) && !this.schedule.get(index).isAfter(this.maturity);
        return regular ? REDEMPTION * this.couponRate / this.frequency : getAccruedInPeriod(index, getPeriodEnd(index));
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

    /**
     * Returns the coupon and redemption paid at the end of a period.
     */
    private double getPayment(int index) throws DaycountException {
        if(!isPaid(index)) return 0.0;

        double coupon = getUnpaidInterest(index) + getPeriodInterest(index);
        return getPeriodEnd(index).equals(this.maturity) ? coupon + REDEMPTION : coupon;
    }

    private int getNextCouponIndex(LocalDate settlementDate) throws BondException {
        if(settlementDate.isBefore(this.interestStart)) throw new BondException("Settlement date is before the interest start");

        for(int i=1; i<this.schedule.size(); i++) {
            if(getPeriodEnd(i).isAfter(settlementDate)) return i;
        }

        throw new BondException("Settlement date must be before maturity");
    }

    /**
     * The remaining cash flows with their time to payment in coupon periods.
     */
    private class Valuation {
        private final double[] amounts;
        private final double[] periods;
        /** The coupon periods from settlement with simple interest, 0 = none */
        private final double simplePeriods;

        Valuation(LocalDate settlementDate, YieldMethod method) throws DaycountException, BondException {
            if((method != YieldMethod.COMPOUNDED) && (method != YieldMethod.SIMPLE_LAST_PERIOD) && (method != YieldMethod.SIMPLE_FIRST_PERIOD)) {
                throw new BondException("Yield method " + method + " does not apply to bonds with coupons");
            }

            int next = getNextCouponIndex(settlementDate);
            double elapsed = getPeriodFraction(next, settlementDate);
            int count = schedule.size() - next;
            int payments = 0;

            this.amounts = new double[count];
            this.periods = new double[count];

            for(int i=0; i<count; i++) {
                this.amounts[i] = getPayment(next + i);
                this.periods[i] = i + getPeriodFraction(next + i, getPeriodEnd(next + i)) - elapsed;
                if(isPaid(next + i)) payments++;
            }

            // The last period of a long last coupon can be more than one period away
            if((method == YieldMethod.SIMPLE_LAST_PERIOD) && (payments == 1)) this.simplePeriods = this.periods[count - 1];
            else if(method == YieldMethod.SIMPLE_FIRST_PERIOD) this.simplePeriods = this.periods[0];
            else this.simplePeriods = 0.0;
        }

        private double getPeriodFraction(int index, LocalDate date) throws DaycountException {
            LocalDate periodStart = schedule.get(index - 1);
            return daycountConvention.getNumerator(periodStart, date)
                    / daycountConvention.getNumerator(periodStart, schedule.get(index));
        }

        /**
         * Returns the dirty price and its derivative with respect to the yield.
         */
        double[] calculate(double yield) throws BondException {
            double growth = 1.0 + yield / frequency;
            if(!(growth > 0.0)) throw new BondException("Invalid yield: " + yield);

            double simpleGrowth = 1.0 + yield / frequency * this.simplePeriods;
            if(!(simpleGrowth > 0.0)) throw new BondException("Invalid yield: " + yield);

            double price = 0.0;
            double slope = 0.0;

            for(int i=0; i<this.amounts.length; i++) {
                double compoundedPeriods = this.periods[i] - this.simplePeriods;
                double presentValue = this.amounts[i] * Math.pow(growth, -compoundedPeriods) / simpleGrowth;
                price += presentValue;
                slope -= presentValue * (compoundedPeriods / growth + this.simplePeriods / simpleGrowth) / frequency;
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
            double longest = Math.max(1.0, this.simplePeriods);
            double low = -frequency / longest * (1.0 - 1e-9);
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
