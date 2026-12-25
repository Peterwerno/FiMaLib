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
 * This class implements the daycount convention "30E/360 ISDA" (2006 ISDA
 * Definitions, section 4.16(h)), also known as the German method.
 * 
 * Convention:
 * If startDate is the last day of a month, then day(startDate) is set to 30
 * If endDate is the last day of a month, then day(endDate) is set to 30, unless
 * endDate is the maturity date and in February
 * 
 * The maturity date is given with forMaturity. Without it, only periods that
 * end on the last day of February cannot be calculated.
 * 
 * @author Peter Werno
 */
public class D30E_360_ISDA extends D30_360_ISDA {
    private final LocalDate maturity;

    public D30E_360_ISDA() {
        this(null);
    }

    /**
     * @param maturity (LocalDate) the maturity date of the instrument
     */
    public D30E_360_ISDA(LocalDate maturity) {
        this.maturity = maturity;
    }

    @Override
    public DaycountConvention forMaturity(LocalDate maturity) {
        return new D30E_360_ISDA(maturity);
    }

    @Override
    public double getNumerator(LocalDate startDate, LocalDate endDate) throws DaycountException {
        checkOrder(startDate, endDate);
        if(startDate.equals(endDate)) return 0.0;

        int startDay = isEndOfMonth(startDate) ? 30 : startDate.getDayOfMonth();
        int endDay = endDate.getDayOfMonth();

        if(isEndOfMonth(endDate)) {
            boolean february = endDate.getMonthValue() == 2;
            if(february && (this.maturity == null)) {
                throw new DaycountException("30E/360 ISDA needs the maturity date for a period until the end of February, use forMaturity");
            }
            if(!february || !endDate.equals(this.maturity)) endDay = 30;
        }

        return days30360(startDate, startDay, endDate, endDay);
    }

    private static boolean isEndOfMonth(LocalDate date) {
        return date.getDayOfMonth() == date.lengthOfMonth();
    }
}
