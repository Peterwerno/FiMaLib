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
import java.time.Year;

/**
 * This class implements the daycount convention "NL/365" (no leap year), also
 * known as "Act/365 No Leap".
 * 
 * Convention:
 * fraction = (days(startDate, endDate) - number of February 29ths) / 365
 * 
 * A February 29th counts if it is after startDate and not after endDate.
 * 
 * @author Peter Werno
 */
public class DNL_365 extends DAct_365 {

    @Override
    public double getNumerator(LocalDate startDate, LocalDate endDate) throws DaycountException {
        return super.getNumerator(startDate, endDate) - countLeapDays(startDate, endDate);
    }

    /**
     * Counts the February 29ths after the start date until the end date
     * (included).
     */
    static int countLeapDays(LocalDate startDate, LocalDate endDate) {
        int count = 0;

        for(int year = startDate.getYear(); year <= endDate.getYear(); year++) {
            if(!Year.isLeap(year)) continue;
            LocalDate leapDay = LocalDate.of(year, 2, 29);
            if(leapDay.isAfter(startDate) && !leapDay.isAfter(endDate)) count++;
        }

        return count;
    }
}
