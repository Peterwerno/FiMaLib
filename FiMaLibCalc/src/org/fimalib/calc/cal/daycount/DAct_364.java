/*
 * Copyright (C) 2024 peter.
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

import java.util.Date;

/**
 * This class impements the daycount convention "Act/364".
 * 
 * Convention:
 * The year(base) is always treated as 364 days, while the denominator
 * uses the calendar's actual number of days, including the additional days
 * on leap years.
 * 
 * @author Peter Werno
 */
public class DAct_364 extends DAct_360 {
    /**
     * Returns the denominator "between the two dates"
     * 
     * @param startDate (Date) the start date
     * @param endDate (Date) the end date
     * @return the number of days in a year (double)
     * @throws DaycountException 
     */
    @Override
    public double getDenominator(Date startDate, Date endDate) throws DaycountException {
        return 364.0;
    }
}
