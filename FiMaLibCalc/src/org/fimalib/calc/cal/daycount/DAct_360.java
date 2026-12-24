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
 * This class impements the daycount convention "Act/360".
 * 
 * Convention:
 * The year(base) is always treated as 360 days, while the denominator
 * uses the calendar's actual number of days, including the additional days
 * on leap years.
 * 
 * @author Peter Werno
 */
public class DAct_360 extends BaseDaycountConvention implements DaycountConvention {

    /**
     * Returns the numerator between the two dates
     * 
     * @param startDate (Date) the start date
     * @param endDate (Date) the end date
     * @return the number of days in the numerator (double)
     * @throws DaycountException 
     */
    @Override
    public double getNumerator(Date startDate, Date endDate) throws DaycountException {
        long endDay = endDate.getTime() / 86400000L;
        long startDay = startDate.getTime() / 86400000L;

        if(endDay<startDay) throw new DaycountException("End date must be after the start date");
        
        return (double)(endDay - startDay);
    }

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
        return 360.0;
    }
    
}
