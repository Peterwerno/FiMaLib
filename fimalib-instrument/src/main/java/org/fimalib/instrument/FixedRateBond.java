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
 *   interest start date is not a coupon date, the first coupon is short.
 * - Coupon dates are not moved on weekends and holidays, as is usual for the
 *   calculation of yields.
 * - The yield is the ICMA yield, compounded with the coupon frequency. This
 *   also applies in the last coupon period, where some markets (e.g. the USA)
 *   use simple interest instead.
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

    /**
     * Returns the interest accrued since the last coupon date.
     * 
     * @param settlementDate (LocalDate) the settlement date
     * @return the accrued interest per 100 nominal (double)
     * @throws DaycountException if the accrued interest cannot be calculated
     * @throws BondException if the settlement date is outside of the bond's life
     */
    public double getAccruedInterest(LocalDate settlementDate) throws DaycountException, BondException {
        int next = getNextCouponIndex(settlementDate);
        LocalDate periodStart = this.schedule.get(next - 1);
        LocalDate accrualStart = periodStart.isBefore(this.interestStart) ? this.interestStart : periodStart;

        return REDEMPTION * this.couponRate * this.daycountConvention.getAccrualFraction(
                accrualStart, settlementDate, periodStart, this.schedule.get(next), this.frequency);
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
        return new Valuation(settlementDate).calculate(yield)[0];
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
        return new Valuation(settlementDate).solveYield(cleanPrice + getAccruedInterest(settlementDate));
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
        double[] priceAndSlope = new Valuation(settlementDate).calculate(yield);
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
        LocalDate periodStart = this.schedule.get(index - 1);
        LocalDate periodEnd = this.schedule.get(index);

        if(periodStart.isBefore(this.interestStart)) {
            return REDEMPTION * this.couponRate * this.daycountConvention.getAccrualFraction(
                    this.interestStart, periodEnd, periodStart, periodEnd, this.frequency);
        }

        return REDEMPTION * this.couponRate / this.frequency;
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

        Valuation(LocalDate settlementDate) throws DaycountException, BondException {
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
        }

        /**
         * Returns the dirty price and its derivative with respect to the yield.
         */
        double[] calculate(double yield) throws BondException {
            double growth = 1.0 + yield / frequency;
            if(!(growth > 0.0)) throw new BondException("Invalid yield: " + yield);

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
