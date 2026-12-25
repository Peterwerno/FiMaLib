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
 * This class implements the daycount convention "Act/365L" (ICMA rule 251.1(i),
 * 2006 ISDA Definitions, section 4.16(i)), used for floating rate notes in
 * sterling.
 * 
 * Convention:
 * fraction = days(startDate, endDate) / 365 or 366
 * One coupon per year: 366 if February 29th is after startDate and not after
 * the end of the coupon period
 * Several coupons per year: 366 if the coupon period ends in a leap year
 * 
 * The denominator depends on the coupon period. The fraction must therefore be
 * calculated with getAccrualFraction. If the last coupon is short, its period
 * ends at maturity, which is given with forMaturity.
 * 
 * @author Peter Werno
 */
public class DAct_365L extends DAct_360 {
    private final LocalDate maturity;

    public DAct_365L() {
        this(null);
    }

    /**
     * @param maturity (LocalDate) the maturity date of the instrument
     */
    public DAct_365L(LocalDate maturity) {
        this.maturity = maturity;
    }

    @Override
    public DaycountConvention forMaturity(LocalDate maturity) {
        return new DAct_365L(maturity);
    }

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
        throw new DaycountException("Act/365L needs a coupon period, use getAccrualFraction");
    }

    @Override
    public double getAccrualFraction(LocalDate startDate, LocalDate endDate, LocalDate periodStart, LocalDate periodEnd, int frequency) throws DaycountException {
        LocalDate couponDate = (this.maturity != null) && this.maturity.isBefore(periodEnd) ? this.maturity : periodEnd;
        boolean leap = couponDate.isLeapYear();
        if(frequency == 1) leap = DNL_365.countLeapDays(startDate, couponDate) > 0;

        return getNumerator(startDate, endDate) / (leap ? 366.0 : 365.0);
    }
}
