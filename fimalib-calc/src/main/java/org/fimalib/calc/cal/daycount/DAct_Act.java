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

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;

/**
 * This class implements a simple daycount convention "Act/Act".
 * 
 * Convention:
 * fraction = days(startDate, endDate) / days(startDate, startDate + 1 year)
 * 
 * This is neither Act/Act ISDA (DAct_Act_ISDA), nor Act/Act ICMA
 * (DAct_Act_ICMA), nor Act/Act AFB (DAct_Act_AFB).
 * 
 * @author Peter Werno
 */
public class DAct_Act extends DAct_360 {

    /**
     * Returns the length of the year that begins on the start date
     * 
     * @param startDate (LocalDate) the start date
     * @param endDate (LocalDate) the end date
     * @return the number of days in this year, 365 or 366 (double)
     * @throws DaycountException 
     */
    @Override
    public double getDenominator(LocalDate startDate, LocalDate endDate) throws DaycountException {
        return ChronoUnit.DAYS.between(startDate, startDate.plusYears(1));
    }

}
