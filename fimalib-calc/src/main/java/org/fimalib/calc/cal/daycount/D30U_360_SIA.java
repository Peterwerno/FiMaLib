/*
 * Copyright (C) 2021 peter.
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
import java.time.Month;

/**
 * This class impements the daycount convention "30US/360 SIA".
 * 
 * Convention:
 * If month(endDate) = February and day(endDate) = lastday and month(startDate) = February and day(startDate) = lastday, then set day(endDate) = 30
 * If month(startDate) = February and day(startDate) = lastday, then set day(startDate) = 30
 * 
 * If day(startDate) = 31, then day(startDate) is set to 30
 * If day(endDate) = 31 and day(startDate) IN (30,31), then day(endDate) is set to 30
 * 
 * daycount = (year(endDate) - year(startDate)) * 360 + (month(endDate) - month(startDate)) * 30 + day(endDate) - day(startDate)
 *
 * @author peter
 */
public class D30U_360_SIA extends D30_360_ISDA {

    /**
     * This method checks if a given date is the "last day of February".
     * 
     * @param date (LocalDate) the date to check
     * @return whether this is the last day in february (boolean)
     */
    public boolean isEndOfFebruary(LocalDate date) {
        return (date.getMonth() == Month.FEBRUARY) && (date.getDayOfMonth() == date.lengthOfMonth());
    }
    
    @Override
    public double getNumerator(LocalDate startDate, LocalDate endDate) throws DaycountException {
        checkOrder(startDate, endDate);

        int startDay = startDate.getDayOfMonth();
        int endDay = endDate.getDayOfMonth();

        if(isEndOfFebruary(startDate)) {
            if(isEndOfFebruary(endDate)) endDay = 30;
            startDay = 30;
        }

        if((endDay > 30) && (startDay >= 30)) endDay = 30;
        if(startDay > 30) startDay = 30;

        return days30360(startDate, startDay, endDate, endDay);
    }
}
