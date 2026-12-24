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
 * This class implements the julian calendar.
 *
 * @author Peter Werno
 */
public class JulianCalendar extends GregorianCalendar {
    /** Days between the julian March 1st of the year -4800 and 1970-01-01. */
    private static final long EPOCH_OFFSET = 2440588L + 32082L;

    /**
     * Converts a date into year, month and day of the julian calendar.
     *
     * The calculation uses years starting on March 1st, so that the leap day is
     * the last day of the year.
     */
    private static int[] toJulian(LocalDate date) {
        long days = date.toEpochDay() + EPOCH_OFFSET;
        long year = Math.floorDiv(4 * days + 3, 1461L);
        long dayOfYear = days - Math.floorDiv(1461L * year, 4L);
        long month = (5 * dayOfYear + 2) / 153;
        long day = dayOfYear - (153 * month + 2) / 5 + 1;

        return new int[] {
            (int)(year - 4800 + month / 10),
            (int)(month + 3 - 12 * (month / 10)),
            (int)day
        };
    }

    @Override
    public int getYear(LocalDate date) {
        return toJulian(date)[0];
    }

    @Override
    public int getMonth(LocalDate date) {
        return toJulian(date)[1];
    }

    @Override
    public int getDayOfMonth(LocalDate date) {
        return toJulian(date)[2];
    }
}
