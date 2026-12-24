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
 * This class is the base class for all calendar classes.
 *
 * A calendar implements the behaviour of a certain calendar, e.g. the julian,
 * the gregorian, islamic, etc. calendars. It allows to define public holidays
 * based on a non-gregorian calendar.
 *
 * All dates are passed as java.time.LocalDate, i.e. as (gregorian) calendar
 * days without time of day and time zone. Months are counted from 1 to 12 and
 * weekdays from 1 (Monday) to 7 (Sunday), as in java.time.
 *
 * @author Peter Werno
 */
public abstract class CalendarBase {

    /**
     * Calculates the (gregorian) date of easter sunday for a given year.
     *
     * @param year (int) the year
     * @return the date of easter sunday (LocalDate)
     */
    public LocalDate getEaster(int year) {
        int a = year % 19;
        int bc = (year + year/4) % 7;
        int k = year / 100;
        int p = (13 + 8*k) / 25;
        int q = k/4;
        int M = 15 - p + k - q;
        int N = 4 + k - q;
        int d = (19*a + M) % 30;
        if((d == 29) || ((d == 28) && (a > 10))) d--;
        int e = (35 + N - bc - d) % 7;

        // Easter is d + e days after March 22nd
        return LocalDate.of(year, 3, 22).plusDays(d + e);
    }

    /**
     * Checks if the date is the last day of a month in this calendar.
     *
     * @param date (LocalDate) the date
     * @return whether the date is the last day of the month (boolean)
     */
    public boolean isUltimo(LocalDate date) {
        return this.getMonth(date) != this.getMonth(date.plusDays(1));
    }

    /**
     * Returns the number of the weekday.
     *
     * @param date (LocalDate) the date
     * @return the weekday (int) from 1 (Monday) to 7 (Sunday)
     */
    public int getDayOfWeek(LocalDate date) {
        return date.getDayOfWeek().getValue();
    }

    /**
     * Returns the number of a month (1 to 12) for its name.
     *
     * @param monthName (String) the name as defined in getMonthNames
     * @return the number of the month (int)
     * @throws CalendarException if the name is unknown
     */
    public int getMonth(String monthName) throws CalendarException {
        return indexOf(this.getMonthNames(), monthName, "Month");
    }

    /**
     * Returns the number of a weekday (1 = Monday to 7 = Sunday) for its name.
     *
     * @param weekdayName (String) the name as defined in getWeekdayNames
     * @return the number of the weekday (int)
     * @throws CalendarException if the name is unknown
     */
    public int getWeekday(String weekdayName) throws CalendarException {
        return indexOf(this.getWeekdayNames(), weekdayName, "Weekday");
    }

    private static int indexOf(String[] names, String name, String type) throws CalendarException {
        for(int i=0; i<names.length; i++) {
            if(names[i].equals(name)) return i + 1;
        }

        throw new CalendarException(type + " " + name + " not found");
    }

    public abstract int getYear(LocalDate date);
    public abstract int getMonth(LocalDate date);
    public abstract int getDayOfMonth(LocalDate date);
    public abstract String[] getMonthNames();
    public abstract String[] getWeekdayNames();
    public abstract void setWeekend(int weekDay, boolean isWeekend);
    public abstract boolean isWeekend(LocalDate date);
}
