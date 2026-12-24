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
 * This class impements the daycount convention "30E+/360".
 * 
 * Convention:
 * If day(startDate) = 31, then day(startDate) is set to 30
 * If day(endDate) = 31, then day(endDate) is set to 1, month(endDate)++
 * 
 * 
 * daycount = (year(endDate) - year(startDate)) * 360 + (month(endDate) - month(startDate)) * 30 + day(endDate) - day(startDate)
 *
 * @author peter
 */
public class D30EP_360 extends D30E_360_ISMA {

    @Override
    public double getNumerator(LocalDate startDate, LocalDate endDate) throws DaycountException {
        checkOrder(startDate, endDate);

        // An end date on the 31st counts as the 1st of the following month,
        // which is the same as 31 days in a month of 30 days
        return days30360(startDate, Math.min(startDate.getDayOfMonth(), 30), endDate, endDate.getDayOfMonth());
    }
}
