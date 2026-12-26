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
import java.util.Objects;
import org.fimalib.calc.cal.Calendar;
import org.fimalib.calc.cal.daycount.DaycountConvention;
import org.fimalib.instrument.option.OptionType;

/**
 * The usual terms of swaps with one reference rate in a period of time. They
 * are also used for FRAs, floating rate notes, caps and floors with this rate.
 * 
 * @param currency the currency
 * @param index the reference rate of the floating leg
 * @param tenorMonths the term of the reference rate in months, 0 for an
 * overnight rate
 * @param settlementDays the business days from the trade to the start
 * @param calendar the calendar of the business days
 * @param fixedFrequency the payments per year of the fixed leg
 * @param fixedDaycount the daycount convention of the fixed leg. The floating
 * leg uses that of the reference rate.
 * @param floatingFrequency the payments per year of the floating leg
 * @param businessDayRule how the dates of both legs are moved to business days
 * @param paymentLag the business days from the end of a period until its payment
 * 
 * @author Peter Werno
 */
public record SwapRule(Currency currency, RateIndex index, int tenorMonths, int settlementDays, Calendar calendar, int fixedFrequency,
        DaycountConvention fixedDaycount, int floatingFrequency, BusinessDayRule businessDayRule, int paymentLag) {
    public SwapRule {
        Objects.requireNonNull(currency);
        Objects.requireNonNull(calendar);
        Objects.requireNonNull(fixedDaycount);
        Objects.requireNonNull(businessDayRule);
        if(index.isOvernight() != (tenorMonths == 0)) throw new IllegalArgumentException("The term of " + index.getName() + " does not fit: " + tenorMonths + " months");
        if((tenorMonths < 0) || (settlementDays < 0) || (paymentLag < 0)) throw new IllegalArgumentException("Term, settlement days and payment lag must not be negative");
    }

    /**
     * Returns the date on which a new swap usually starts.
     * 
     * @param tradeDate (LocalDate) the trade date
     * @return the start date (LocalDate)
     */
    public LocalDate getSpotDate(LocalDate tradeDate) {
        return this.settlementDays == 0 ? BusinessDayRule.FOLLOWING.adjust(tradeDate, this.calendar)
                : this.calendar.calcBusinessDayOffset(tradeDate, this.settlementDays);
    }

    /**
     * Returns a business day some months after a date.
     * 
     * @param start (LocalDate) the date
     * @param months (int) the number of months
     * @return the date (LocalDate), moved with the rule of the swaps
     */
    public LocalDate getDate(LocalDate start, int months) {
        return this.businessDayRule.adjust(start.plusMonths(months), this.calendar);
    }

    /**
     * Creates a swap of a fixed rate against the reference rate.
     * 
     * @param start (LocalDate) the start date
     * @param end (LocalDate) the end date, before it is moved to a business day
     * @param rate (double) the fixed rate, e.g. 0.025 for 2.5%
     * @param spread (double) the spread on the reference rate
     * @param notional (double) the notional
     * @param payFixed (boolean) true if the value is that of the party that pays
     * the fixed rate
     * @return the swap (InterestRateSwap)
     */
    public InterestRateSwap createSwap(LocalDate start, LocalDate end, double rate, double spread, double notional, boolean payFixed) {
        FixedLeg fixedLeg = new FixedLeg(this.currency, notional, rate, this.createSchedule(start, end, this.fixedFrequency, this.paymentLag), this.fixedDaycount);
        FloatingLeg floatingLeg = new FloatingLeg(this.currency, notional, this.index, spread, this.createSchedule(start, end, this.floatingFrequency, this.paymentLag));

        return payFixed ? new InterestRateSwap(fixedLeg, floatingLeg) : new InterestRateSwap(floatingLeg, fixedLeg);
    }

    /**
     * Creates a FRA for one period of the reference rate.
     * 
     * @param start (LocalDate) the start of the period
     * @param rate (double) the agreed rate, e.g. 0.025 for 2.5%
     * @param notional (double) the notional
     * @return the FRA (ForwardRateAgreement)
     */
    public ForwardRateAgreement createForwardRateAgreement(LocalDate start, double rate, double notional) {
        if(this.index.isOvernight()) throw new IllegalArgumentException("A FRA needs a term rate, not " + this.index.getName());

        return new ForwardRateAgreement(this.currency, notional, this.index, start, this.getDate(start, this.tenorMonths), rate);
    }

    /**
     * Creates a floating rate note that pays the reference rate at the end of
     * each period, without payment lag.
     * 
     * @param start (LocalDate) the start of interest
     * @param maturity (LocalDate) the maturity, before it is moved to a business
     * day
     * @param margin (double) the margin on the reference rate
     * @return the note (FloatingRateNote)
     */
    public FloatingRateNote createFloatingRateNote(LocalDate start, LocalDate maturity, double margin) {
        // Notes with an overnight rate fix it some days in advance (lookback)
        if(this.index.isOvernight()) throw new IllegalArgumentException("Floating rate notes with an overnight rate are not supported: " + this.index.getName());

        return new FloatingRateNote(this.currency, this.index, margin, this.createSchedule(start, maturity, this.floatingFrequency, 0));
    }

    /**
     * Creates a cap or a floor on the reference rate.
     * 
     * @param type (OptionType) CALL for a cap, PUT for a floor
     * @param start (LocalDate) the start of the first period
     * @param end (LocalDate) the end date, before it is moved to a business day
     * @param strike (double) the agreed rate, e.g. 0.03 for 3%
     * @param notional (double) the notional
     * @return the cap or floor (CapFloor)
     */
    public CapFloor createCapFloor(OptionType type, LocalDate start, LocalDate end, double strike, double notional) {
        return new CapFloor(type, new FloatingLeg(this.currency, notional, this.index, 0.0,
                this.createSchedule(start, end, this.floatingFrequency, this.paymentLag)), strike);
    }

    private PaymentSchedule createSchedule(LocalDate start, LocalDate end, int frequency, int lag) {
        return new PaymentSchedule(start, end, frequency, this.calendar, this.businessDayRule, true, false, lag);
    }
}
