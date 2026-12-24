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
 * This class implements the daycount convention "Act/Act ICMA" (ICMA rule 251),
 * the usual convention for government bonds in the euro area.
 * 
 * Convention:
 * fraction = days(startDate, endDate) / (days(periodStart, periodEnd) * frequency)
 * 
 * The convention is only defined within a coupon period. The fraction must
 * therefore be calculated with getAccrualFraction.
 * 
 * @author Peter Werno
 */
public class DAct_Act_ICMA extends DAct_360 {

    /**
     * Not defined for this convention, as the coupon period is unknown.
     * 
     * @param startDate (LocalDate) the start date
     * @param endDate (LocalDate) the end date
     * @return never returns a value
     * @throws DaycountException always
     */
    @Override
    public double getDenominator(LocalDate startDate, LocalDate endDate) throws DaycountException {
        throw new DaycountException("Act/Act ICMA needs a coupon period, use getAccrualFraction");
    }

    @Override
    public double getAccrualFraction(LocalDate startDate, LocalDate endDate, LocalDate periodStart, LocalDate periodEnd, int frequency) throws DaycountException {
        return getNumerator(startDate, endDate) / (getNumerator(periodStart, periodEnd) * frequency);
    }
}
