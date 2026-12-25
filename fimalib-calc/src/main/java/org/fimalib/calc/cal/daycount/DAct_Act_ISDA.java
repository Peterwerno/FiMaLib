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

/**
 * This class implements the daycount convention "Act/Act ISDA" (2006 ISDA
 * Definitions, section 4.16(b)), which is common for swaps.
 * 
 * Convention:
 * fraction = days in leap years / 366 + days in other years / 365
 * 
 * The start date is included, the end date is not: 31 December to 1 January is
 * one day of the old year.
 * 
 * @author Peter Werno
 */
public class DAct_Act_ISDA extends DAct_360 {

    @Override
    public double getFraction(LocalDate startDate, LocalDate endDate) throws DaycountException {
        if(startDate.isAfter(endDate)) throw new DaycountException("Start date must be before or equal to end date!");

        int startYear = startDate.getYear();
        int endYear = endDate.getYear();
        if(startYear == endYear) return getNumerator(startDate, endDate) / startDate.lengthOfYear();

        return getNumerator(startDate, LocalDate.of(startYear + 1, 1, 1)) / startDate.lengthOfYear()
                + (endYear - startYear - 1)
                + getNumerator(LocalDate.of(endYear, 1, 1), endDate) / endDate.lengthOfYear();
    }

    /**
     * Returns the average length of a year between the two dates, so that
     * numerator / denominator is the fraction. It lies between 365 and 366.
     * 
     * @param startDate (LocalDate) the start date
     * @param endDate (LocalDate) the end date
     * @return the average number of days in a year (double)
     * @throws DaycountException if the start date is after the end date
     */
    @Override
    public double getDenominator(LocalDate startDate, LocalDate endDate) throws DaycountException {
        double days = getNumerator(startDate, endDate);
        return days == 0.0 ? startDate.lengthOfYear() : days / getFraction(startDate, endDate);
    }
}
