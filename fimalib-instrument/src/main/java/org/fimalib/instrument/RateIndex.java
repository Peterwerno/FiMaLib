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
import org.fimalib.calc.cal.Calendar;
import org.fimalib.calc.cal.daycount.DaycountConvention;

/**
 * A reference rate for floating interest.
 * 
 * There are two kinds:
 * - Term rates such as Euribor are known at the start of an interest period and
 *   apply to the whole period.
 * - Overnight rates such as €STR or SOFR are fixed every business day and
 *   compounded over the period.
 * 
 * @author Peter Werno
 */
public class RateIndex {
    private final String name;
    private final boolean overnight;
    private final int fixingDays;
    private final Calendar calendar;
    private final DaycountConvention daycountConvention;

    private RateIndex(String name, boolean overnight, int fixingDays, Calendar calendar, DaycountConvention daycountConvention) {
        this.name = name;
        this.overnight = overnight;
        this.fixingDays = fixingDays;
        this.calendar = calendar;
        this.daycountConvention = daycountConvention;
    }

    /**
     * Creates a term rate, e.g. Euribor for 6 months.
     * 
     * @param name (String) the name, which identifies the rate. Each tenor is a
     * rate of its own.
     * @param fixingDays (int) the business days from the fixing to the start of
     * the interest period, e.g. 2
     * @param calendar (Calendar) the calendar of the fixings
     * @param daycountConvention (DaycountConvention) the convention of the rate
     * @return the index (RateIndex)
     */
    public static RateIndex term(String name, int fixingDays, Calendar calendar, DaycountConvention daycountConvention) {
        if(fixingDays < 0) throw new IllegalArgumentException("Invalid fixing days: " + fixingDays);
        return new RateIndex(name, false, fixingDays, calendar, daycountConvention);
    }

    /**
     * Creates an overnight rate, e.g. €STR. A fixing applies from its date until
     * the next business day.
     * 
     * @param name (String) the name, which identifies the rate
     * @param calendar (Calendar) the calendar of the fixings
     * @param daycountConvention (DaycountConvention) the convention of the rate
     * @return the index (RateIndex)
     */
    public static RateIndex overnight(String name, Calendar calendar, DaycountConvention daycountConvention) {
        return new RateIndex(name, true, 0, calendar, daycountConvention);
    }

    public String getName() {
        return name;
    }

    public boolean isOvernight() {
        return overnight;
    }

    public Calendar getCalendar() {
        return calendar;
    }

    public DaycountConvention getDaycountConvention() {
        return daycountConvention;
    }

    /**
     * Returns the date on which the rate for a period is fixed.
     * 
     * @param start (LocalDate) the start of the interest period
     * @return the fixing date (LocalDate). For an overnight rate, it is the date
     * of the first fixing.
     */
    public LocalDate getFixingDate(LocalDate start) {
        return this.fixingDays == 0 ? BusinessDayRule.PRECEDING.adjust(start, this.calendar)
                : this.calendar.calcBusinessDayOffset(start, -this.fixingDays);
    }
}
