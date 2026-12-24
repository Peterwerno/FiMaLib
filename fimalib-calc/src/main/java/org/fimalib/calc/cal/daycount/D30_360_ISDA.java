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

/**
 * This class impements the daycount convention "30/360 ISDA".
 * 
 * Convention:
 * If day(startDate) = 31, then day(startDate) is set to 30
 * If day(endDate) = 31 and day(startDate) IN (30,31), then day(endDate) is set to 30
 * 
 * daycount = (year(endDate) - year(startDate)) * 360 + (month(endDate) - month(startDate)) * 30 + day(endDate) - day(startDate)
 * 
 * @author peter
 */
public class D30_360_ISDA extends BaseDaycountConvention implements DaycountConvention {

    @Override
    public double getNumerator(LocalDate startDate, LocalDate endDate) throws DaycountException {
        checkOrder(startDate, endDate);

        int startDay = startDate.getDayOfMonth();
        int endDay = endDate.getDayOfMonth();

        if((endDay > 30) && (startDay >= 30)) endDay = 30;
        if(startDay > 30) startDay = 30;

        return days30360(startDate, startDay, endDate, endDay);
    }

    @Override
    public double getDenominator(LocalDate startDate, LocalDate endDate) {
        return 360.0;
    }

    /**
     * Checks that the start date is not after the end date.
     *
     * @param startDate (LocalDate) the start date
     * @param endDate (LocalDate) the end date
     * @throws DaycountException if the start date is after the end date
     */
    protected static void checkOrder(LocalDate startDate, LocalDate endDate) throws DaycountException {
        if(startDate.isAfter(endDate)) throw new DaycountException("Start date must be before or equal to end date!");
    }

    /**
     * Counts the days between two dates with 30 days per month, using the
     * already adjusted days of month.
     *
     * @param startDate (LocalDate) the start date (year and month are used)
     * @param startDay (int) the adjusted day of month of the start date
     * @param endDate (LocalDate) the end date (year and month are used)
     * @param endDay (int) the adjusted day of month of the end date
     * @return the number of days (int)
     */
    protected static int days30360(LocalDate startDate, int startDay, LocalDate endDate, int endDay) {
        return (endDate.getYear() - startDate.getYear()) * 360
                + (endDate.getMonthValue() - startDate.getMonthValue()) * 30
                + endDay - startDay;
    }
}
