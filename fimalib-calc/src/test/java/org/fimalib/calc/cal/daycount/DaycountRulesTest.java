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
import org.fimalib.calc.cal.Calendar;
import org.fimalib.calc.cal.GregorianCalendar;
import org.fimalib.calc.cal.HolidayRuleCron;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/**
 * Tests the conventions that depend on leap years, the coupon period, the
 * maturity date or a calendar.
 */
public class DaycountRulesTest {
    private static final double DELTA = 1e-13;

    private static LocalDate date(String date) {
        return LocalDate.parse(date);
    }

    private static void check(DaycountConvention convention, String start, String end, double expected) throws DaycountException {
        LocalDate startDate = date(start);
        LocalDate endDate = date(end);
        String message = start + " - " + end;
        assertEquals(expected, convention.getFraction(startDate, endDate), DELTA, message);
        assertEquals(expected, convention.getNumerator(startDate, endDate) / convention.getDenominator(startDate, endDate), DELTA, message);
    }

    private static void checkDays(DaycountConvention convention, String start, String end, double expected) throws DaycountException {
        assertEquals(expected, convention.getNumerator(date(start), date(end)), start + " - " + end);
    }

    /**
     * Examples of the ISDA paper "EMU and Market Conventions: Recent
     * Developments" (1998).
     */
    @Test
    public void testExamplesOfIsda() throws DaycountException {
        DaycountConvention isda = new DAct_Act_ISDA();
        check(isda, "2003-11-01", "2004-05-01", 61 / 365.0 + 121 / 366.0);
        check(isda, "1999-02-01", "1999-07-01", 150 / 365.0);
        check(isda, "1999-07-01", "2000-07-01", 184 / 365.0 + 182 / 366.0);
        check(isda, "2002-08-15", "2003-07-15", 334 / 365.0);
        check(isda, "1999-07-30", "2000-01-30", 155 / 365.0 + 29 / 366.0);
        check(isda, "2000-01-30", "2000-06-30", 152 / 366.0);
        check(isda, "1999-11-30", "2000-04-30", 32 / 365.0 + 120 / 366.0);

        DaycountConvention afb = new DAct_Act_AFB();
        check(afb, "2003-11-01", "2004-05-01", 182 / 366.0);
        check(afb, "1999-02-01", "1999-07-01", 150 / 365.0);
        check(afb, "1999-07-01", "2000-07-01", 1.0);
        check(afb, "2002-08-15", "2003-07-15", 334 / 365.0);
        check(afb, "1999-07-30", "2000-01-30", 184 / 365.0);
        check(afb, "2000-01-30", "2000-06-30", 152 / 366.0);
        check(afb, "1999-11-30", "2000-04-30", 152 / 366.0);
    }

    @Test
    public void testActActIsda() throws DaycountException {
        DaycountConvention isda = new DAct_Act_ISDA();
        check(isda, "2023-12-31", "2024-01-01", 1 / 365.0);
        check(isda, "2023-12-30", "2024-01-02", 2 / 365.0 + 1 / 366.0);
        check(isda, "2019-07-01", "2025-07-01", 184 / 365.0 + 5 + 181 / 365.0);
        check(isda, "2024-01-01", "2025-01-01", 1.0);
        check(isda, "2024-05-05", "2024-05-05", 0.0);
        assertThrows(DaycountException.class, () -> isda.getFraction(date("2024-05-06"), date("2024-05-05")));
        assertThrows(DaycountException.class, () -> isda.getFraction(date("2025-05-06"), date("2024-05-05")));
    }

    @Test
    public void testActActAfb() throws DaycountException {
        DaycountConvention afb = new DAct_Act_AFB();
        // Whole years are counted back from the end
        check(afb, "2021-01-15", "2025-07-15", 4 + 181 / 365.0);
        check(afb, "2020-01-15", "2025-07-15", 5 + 182 / 366.0);
        // The start date is part of the period, the end date is not
        check(afb, "2024-02-29", "2024-08-29", 182 / 366.0);
        check(afb, "2023-08-29", "2024-02-29", 184 / 365.0);
        check(afb, "2023-08-29", "2024-03-01", 185 / 366.0);
        // From February 28th back to February 29th in leap years
        check(afb, "2024-02-29", "2025-02-28", 1.0);
        check(afb, "2024-02-28", "2025-02-28", 1 + 1 / 365.0);
        check(afb, "2020-02-29", "2025-02-28", 5.0);
        check(afb, "2020-02-29", "2024-02-29", 4.0);
        check(afb, "2024-05-05", "2024-05-05", 0.0);
        assertThrows(DaycountException.class, () -> afb.getFraction(date("2024-05-06"), date("2024-05-05")));
    }

    @Test
    public void test30E360Isda() throws DaycountException {
        DaycountConvention convention = new D30E_360_ISDA().forMaturity(date("2025-02-28"));
        checkDays(convention, "2024-01-15", "2024-03-31", 75.0);
        checkDays(convention, "2024-01-31", "2024-03-30", 60.0);
        // The last day of February counts as the 30th
        checkDays(convention, "2023-02-28", "2024-02-29", 360.0);
        checkDays(convention, "2024-02-29", "2024-08-31", 180.0);
        checkDays(convention, "2023-08-31", "2024-02-29", 180.0);
        checkDays(convention, "2023-08-31", "2024-02-28", 178.0);
        // ... but not at maturity
        checkDays(convention, "2024-08-31", "2025-02-28", 178.0);
        checkDays(convention, "2024-02-29", "2025-02-28", 358.0);
        checkDays(convention, "2025-02-28", "2025-02-28", 0.0);
        check(convention, "2024-08-31", "2025-02-28", 178 / 360.0);

        // Without the maturity date, only the end of February is unknown
        DaycountConvention unknown = new D30E_360_ISDA();
        checkDays(unknown, "2024-02-29", "2024-08-31", 180.0);
        checkDays(unknown, "2023-08-31", "2024-02-28", 178.0);
        assertThrows(DaycountException.class, () -> unknown.getNumerator(date("2023-08-31"), date("2024-02-29")));
        assertThrows(DaycountException.class, () -> convention.getNumerator(date("2024-05-06"), date("2024-05-05")));
    }

    private static void checkAccrual(DaycountConvention convention, String start, String end, String periodEnd, int frequency, double expected) throws DaycountException {
        assertEquals(expected, convention.getAccrualFraction(date(start), date(end), date(start), date(periodEnd), frequency), DELTA);
    }

    @Test
    public void testAct365L() throws DaycountException {
        DaycountConvention convention = new DAct_365L();
        // Annual: February 29th in the coupon period, even if it is not reached yet
        checkAccrual(convention, "2023-07-01", "2023-12-01", "2024-07-01", 1, 153 / 366.0);
        checkAccrual(convention, "2024-07-01", "2024-12-01", "2025-07-01", 1, 153 / 365.0);
        checkAccrual(convention, "2024-02-29", "2025-02-28", "2025-02-28", 1, 365 / 365.0);
        checkAccrual(convention, "2023-02-28", "2024-02-29", "2024-02-29", 1, 366 / 366.0);
        // Otherwise: the year in which the coupon period ends
        checkAccrual(convention, "2023-11-15", "2023-12-15", "2024-02-15", 4, 30 / 366.0);
        checkAccrual(convention, "2024-08-15", "2024-12-15", "2025-02-15", 2, 122 / 365.0);
        // A short last period ends at maturity
        checkAccrual(convention.forMaturity(date("2023-12-15")), "2023-11-15", "2023-12-15", "2024-02-15", 4, 30 / 365.0);

        assertThrows(DaycountException.class, () -> convention.getFraction(date("2024-01-01"), date("2024-07-01")));
    }

    @Test
    public void testNl365() throws DaycountException {
        DaycountConvention convention = new DNL_365();
        check(convention, "2024-01-01", "2025-01-01", 1.0);
        check(convention, "2020-01-01", "2025-01-01", 5.0);
        check(convention, "2023-12-01", "2024-03-01", 90 / 365.0);
        // As if February 29th was still February 28th
        checkDays(convention, "2024-02-28", "2024-02-29", 0.0);
        checkDays(convention, "2024-02-28", "2024-03-01", 1.0);
        checkDays(convention, "2024-02-29", "2024-03-01", 1.0);
        assertThrows(DaycountException.class, () -> convention.getNumerator(date("2024-05-06"), date("2024-05-05")));
    }

    @Test
    public void testBus252() throws DaycountException {
        GregorianCalendar weekend = new GregorianCalendar();
        weekend.setWeekend(6, true);
        weekend.setWeekend(7, true);
        Calendar calendar = new Calendar(weekend);
        calendar.addRule(new HolidayRuleCron(new int[] {25}, new int[] {12}, null));

        DaycountConvention convention = new DBus_252().forCalendar(calendar);
        check(convention, "2026-12-21", "2026-12-28", 4 / 252.0); // Friday is a holiday
        checkDays(convention, "2026-12-24", "2026-12-25", 1.0);
        checkDays(convention, "2026-12-25", "2026-12-28", 0.0);

        assertThrows(DaycountException.class, () -> new DBus_252().getNumerator(date("2026-12-21"), date("2026-12-28")));
        assertThrows(DaycountException.class, () -> convention.getNumerator(date("2024-05-06"), date("2024-05-05")));
    }

    @Test
    public void testOtherConventionsIgnoreMaturityAndCalendar() {
        DaycountConvention convention = new DAct_360();
        assertSame(convention, convention.forMaturity(date("2025-02-28")));
        assertSame(convention, convention.forCalendar(new Calendar(new GregorianCalendar())));
    }
}
