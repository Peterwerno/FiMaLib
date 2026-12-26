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
package org.fimalib.instrument.equity;

/**
 * The distance between the prices that returns are calculated from.
 * 
 * @author Peter Werno
 */
public enum ReturnPeriod {
    /** From each price to the next one. */
    DAILY(252),

    /** From the last price of a week (Monday to Sunday) to that of the next one. */
    WEEKLY(52),

    /** From the last price of a month to that of the next one. */
    MONTHLY(12);

    private final double periodsPerYear;

    ReturnPeriod(double periodsPerYear) {
        this.periodsPerYear = periodsPerYear;
    }

    /**
     * @return the usual number of periods for converting results to a year
     */
    public double getPeriodsPerYear() {
        return this.periodsPerYear;
    }
}
