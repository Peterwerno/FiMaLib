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
 * This interface describes all the methods that a Daycount convention
 * implementation needs to provide.
 * 
 * @author peter
 */
public interface DaycountConvention {
    public double getFraction(LocalDate startDate, LocalDate endDate) throws DaycountException;
    public double getNumerator(LocalDate startDate, LocalDate endDate) throws DaycountException;
    public double getDenominator(LocalDate startDate, LocalDate endDate) throws DaycountException;

    /**
     * Returns the fraction of a year for which interest accrues between two
     * dates within one (regular) coupon period.
     * 
     * Most conventions only depend on the two dates. Conventions that also
     * depend on the coupon period, such as Act/Act ICMA, override this method.
     * 
     * @param startDate (LocalDate) the date from which interest accrues
     * @param endDate (LocalDate) the date until which interest accrues
     * @param periodStart (LocalDate) the start of the regular coupon period
     * @param periodEnd (LocalDate) the end of the regular coupon period
     * @param frequency (int) the number of coupon periods per year
     * @return the fraction of a year (double)
     * @throws DaycountException
     */
    public default double getAccrualFraction(LocalDate startDate, LocalDate endDate, LocalDate periodStart, LocalDate periodEnd, int frequency) throws DaycountException {
        return getFraction(startDate, endDate);
    }
}
