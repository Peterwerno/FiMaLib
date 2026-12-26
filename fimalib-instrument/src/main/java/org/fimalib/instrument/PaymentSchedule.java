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
import java.util.List;
import org.fimalib.calc.cal.Calendar;

/**
 * The interest periods and payment dates of a swap leg or a floating rate note.
 * 
 * The dates are calculated backwards from the end date. If the start date does
 * not fit, the first period is short. Other irregular periods are possible with
 * the constructor that takes a list of periods.
 * 
 * @author Peter Werno
 */
public class PaymentSchedule {
    private final int frequency;
    private final List<InterestPeriod> periods;

    /**
     * Creates a new schedule in which interest also accrues until the moved
     * dates and is paid on these dates, as is usual for swaps.
     * 
     * @param start (LocalDate) the start date
     * @param end (LocalDate) the end date, before it is moved to a business day
     * @param frequency (int) the number of payments per year (1, 2, 3, 4, 6, 12)
     * @param calendar (Calendar) the calendar of the business days
     * @param rule (BusinessDayRule) how dates are moved to business days
     */
    public PaymentSchedule(LocalDate start, LocalDate end, int frequency, Calendar calendar, BusinessDayRule rule) {
        this(start, end, frequency, calendar, rule, true, false, 0);
    }

    /**
     * Creates a new schedule.
     * 
     * @param start (LocalDate) the start date
     * @param end (LocalDate) the end date, before it is moved to a business day
     * @param frequency (int) the number of payments per year (1, 2, 3, 4, 6, 12)
     * @param calendar (Calendar) the calendar of the business days, can be null
     * if dates are not moved and there is no payment lag
     * @param rule (BusinessDayRule) how dates are moved to business days
     * @param adjustInterest (boolean) whether interest accrues until the moved
     * date. Otherwise only the payment is moved.
     * @param endOfMonth (boolean) whether all periods end at the end of the
     * month if the end date is the last day of a month
     * @param paymentLag (int) the business days from the end of the period until
     * the payment
     */
    public PaymentSchedule(LocalDate start, LocalDate end, int frequency, Calendar calendar, BusinessDayRule rule, boolean adjustInterest, boolean endOfMonth, int paymentLag) {
        if(!start.isBefore(end)) throw new IllegalArgumentException("Start must be before end");
        if((frequency < 1) || (12 % frequency != 0)) throw new IllegalArgumentException("Unsupported payment frequency: " + frequency);
        if(paymentLag < 0) throw new IllegalArgumentException("Invalid payment lag: " + paymentLag);
        if((calendar == null) && ((rule != BusinessDayRule.NONE) || (paymentLag > 0))) throw new IllegalArgumentException("A calendar is needed");

        ArrayList<LocalDate> dates = new ArrayList<>();
        dates.add(end);
        boolean monthEnd = endOfMonth && (end.getDayOfMonth() == end.lengthOfMonth());
        for(int i=1; dates.get(0).isAfter(start); i++) {
            LocalDate date = end.minusMonths((long)i * 12 / frequency);
            dates.add(0, monthEnd ? YearMonth.from(date).atEndOfMonth() : date);
        }

        ArrayList<InterestPeriod> newPeriods = new ArrayList<>();
        for(int i=1; i<dates.size(); i++) {
            LocalDate regularStart = dates.get(i - 1);
            LocalDate regularEnd = dates.get(i);
            LocalDate periodStart = i == 1 ? start : regularStart;
            LocalDate adjustedStart = rule.adjust(periodStart, calendar);
            LocalDate adjustedEnd = rule.adjust(regularEnd, calendar);
            LocalDate paymentDate = paymentLag == 0 ? adjustedEnd : calendar.calcBusinessDayOffset(adjustedEnd, paymentLag);

            // A first period of a few days can vanish when its dates are moved
            if(adjustInterest && !adjustedStart.isBefore(adjustedEnd)) continue;

            newPeriods.add(new InterestPeriod(adjustInterest ? adjustedStart : periodStart, adjustInterest ? adjustedEnd : regularEnd,
                    regularStart, regularEnd, paymentDate));
        }
        if(newPeriods.isEmpty()) throw new IllegalArgumentException("There is no business day between " + start + " and " + end);

        this.frequency = frequency;
        this.periods = List.copyOf(newPeriods);
    }

    /**
     * Creates a schedule from its periods, e.g. with a long first period.
     * 
     * @param frequency (int) the number of regular payments per year
     * @param periods (List of InterestPeriod) the periods in chronological order
     */
    public PaymentSchedule(int frequency, List<InterestPeriod> periods) {
        if(periods.isEmpty()) throw new IllegalArgumentException("A schedule needs at least one period");
        for(int i=1; i<periods.size(); i++) {
            if(periods.get(i).start().isBefore(periods.get(i - 1).end())) throw new IllegalArgumentException("Periods overlap: " + periods.get(i).start());
        }

        this.frequency = frequency;
        this.periods = List.copyOf(periods);
    }

    public int getFrequency() {
        return frequency;
    }

    public List<InterestPeriod> getPeriods() {
        return periods;
    }

    public LocalDate getStart() {
        return periods.get(0).start();
    }

    public LocalDate getEnd() {
        return periods.get(periods.size() - 1).end();
    }

    public LocalDate getLastPaymentDate() {
        return periods.get(periods.size() - 1).paymentDate();
    }
}
