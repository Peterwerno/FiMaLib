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
import java.time.Month;
import java.time.Year;

/**
 * This class implements the daycount convention "Act/Act AFB" of the
 * Association Francaise des Banques (1994), used for older French instruments.
 * 
 * Convention:
 * Whole years are counted back from the end date, each of them counts as 1.
 * The rest at the start is divided by 366 if it contains February 29th (start
 * date included, end date not), otherwise by 365.
 * 
 * When counting back leads to February 28th in a leap year, February 29th is
 * used, as in the ISDA paper "EMU and Market Conventions" of 1998.
 * 
 * @author Peter Werno
 */
public class DAct_Act_AFB extends DAct_360 {

    @Override
    public double getFraction(LocalDate startDate, LocalDate endDate) throws DaycountException {
        if(startDate.isAfter(endDate)) throw new DaycountException("Start date must be before or equal to end date!");

        int years = 0;
        LocalDate restEnd = endDate;

        for(LocalDate date = yearBefore(endDate); !date.isBefore(startDate); date = yearBefore(date)) {
            restEnd = date;
            years++;
        }

        return years + getNumerator(startDate, restEnd) / (containsLeapDay(startDate, restEnd) ? 366.0 : 365.0);
    }

    /**
     * Returns the average length of a year between the two dates, so that
     * numerator / denominator is the fraction.
     * 
     * @param startDate (LocalDate) the start date
     * @param endDate (LocalDate) the end date
     * @return the average number of days in a year (double)
     * @throws DaycountException if the start date is after the end date
     */
    @Override
    public double getDenominator(LocalDate startDate, LocalDate endDate) throws DaycountException {
        double days = getNumerator(startDate, endDate);
        return days == 0.0 ? 365.0 : days / getFraction(startDate, endDate);
    }

    private static LocalDate yearBefore(LocalDate date) {
        LocalDate result = date.minusYears(1);
        boolean useLeapDay = result.isLeapYear() && (result.getMonth() == Month.FEBRUARY) && (result.getDayOfMonth() == 28);
        return useLeapDay ? result.plusDays(1) : result;
    }

    private static boolean containsLeapDay(LocalDate startDate, LocalDate endDate) {
        for(int year = startDate.getYear(); year <= endDate.getYear(); year++) {
            if(!Year.isLeap(year)) continue;
            LocalDate leapDay = LocalDate.of(year, 2, 29);
            if(!leapDay.isBefore(startDate) && leapDay.isBefore(endDate)) return true;
        }

        return false;
    }
}
