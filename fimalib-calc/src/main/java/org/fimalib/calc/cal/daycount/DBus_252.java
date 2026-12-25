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
package org.fimalib.calc.cal.daycount;

import java.time.LocalDate;
import org.fimalib.calc.cal.Calendar;

/**
 * This class implements the daycount convention "Bus/252", the usual convention
 * in Brazil.
 * 
 * Convention:
 * fraction = business days(startDate, endDate) / 252
 * 
 * The start date is included, the end date is not. The holidays come from a
 * calendar, which is given in the constructor or with forCalendar.
 * 
 * @author Peter Werno
 */
public class DBus_252 extends BaseDaycountConvention {
    private final Calendar calendar;

    /**
     * Creates the convention without a calendar. It can only calculate after
     * forCalendar.
     */
    public DBus_252() {
        this(null);
    }

    /**
     * @param calendar (Calendar) the calendar with the holidays
     */
    public DBus_252(Calendar calendar) {
        this.calendar = calendar;
    }

    @Override
    public DaycountConvention forCalendar(Calendar calendar) {
        return new DBus_252(calendar);
    }

    @Override
    public double getNumerator(LocalDate startDate, LocalDate endDate) throws DaycountException {
        if(this.calendar == null) throw new DaycountException("Bus/252 needs a calendar, use forCalendar");
        if(startDate.isAfter(endDate)) throw new DaycountException("Start date must be before or equal to end date!");

        return this.calendar.calcBusinessDays(startDate, endDate);
    }

    @Override
    public double getDenominator(LocalDate startDate, LocalDate endDate) {
        return 252.0;
    }
}
