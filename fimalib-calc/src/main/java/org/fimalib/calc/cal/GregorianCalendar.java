/*
 * Copyright (C) 2025 peter.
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
package org.fimalib.calc.cal;

import java.time.LocalDate;

/**
 * This class implements the gregorian calendar.
 *
 * @author Peter Werno
 */
public class GregorianCalendar extends CalendarBase {
    private static final String[] MONTH_NAMES = {
        "January", "February", "March", "April", "May", "June", "July", "August", "September", "October", "November", "December"
    };

    private static final String[] WEEKDAY_NAMES = {
        "Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday", "Sunday"
    };

    private final boolean[] weekend = new boolean[7];

    @Override
    public int getYear(LocalDate date) {
        return date.getYear();
    }

    @Override
    public int getMonth(LocalDate date) {
        return date.getMonthValue();
    }

    @Override
    public int getDayOfMonth(LocalDate date) {
        return date.getDayOfMonth();
    }

    @Override
    public String[] getMonthNames() {
        return MONTH_NAMES.clone();
    }

    @Override
    public String[] getWeekdayNames() {
        return WEEKDAY_NAMES.clone();
    }

    /**
     * Defines whether a weekday belongs to the weekend.
     *
     * @param weekDay (int) the weekday from 1 (Monday) to 7 (Sunday)
     * @param isWeekend (boolean) whether it belongs to the weekend
     */
    @Override
    public void setWeekend(int weekDay, boolean isWeekend) {
        this.weekend[weekDay - 1] = isWeekend;
    }

    @Override
    public boolean isWeekend(LocalDate date) {
        return this.weekend[this.getDayOfWeek(date) - 1];
    }
}
