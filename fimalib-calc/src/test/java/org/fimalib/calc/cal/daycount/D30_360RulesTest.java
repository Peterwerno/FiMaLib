/*
 * Copyright (C) 2023 peter.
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
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/**
 * Tests the end of month rules in which the 30/360 conventions differ.
 */
public class D30_360RulesTest {

    private static void check(DaycountConvention convention, String start, String end, double expected) throws DaycountException {
        assertEquals(expected, convention.getNumerator(LocalDate.parse(start), LocalDate.parse(end)), start + " - " + end);
    }

    /**
     * A start in December with a later day of month than the end date used to
     * run through an integer overflow.
     */
    @Test
    public void testStartInDecember() throws DaycountException {
        for(DaycountConvention convention : new DaycountConvention[] {
                new D30_360_ISDA(), new D30E_360_ISMA(), new D30EP_360(), new D30U_360_SIA()}) {
            check(convention, "2023-12-20", "2024-01-10", 20.0);
            check(convention, "2023-12-20", "2024-12-10", 350.0);
        }
    }

    @Test
    public void testEndOn31st() throws DaycountException {
        check(new D30_360_ISDA(), "2024-01-15", "2024-03-31", 76.0);
        check(new D30U_360_SIA(), "2024-01-15", "2024-03-31", 76.0);
        check(new D30E_360_ISMA(), "2024-01-15", "2024-03-31", 75.0);
        check(new D30EP_360(), "2024-01-15", "2024-03-31", 76.0);

        check(new D30_360_ISDA(), "2024-01-30", "2024-03-31", 60.0);
        check(new D30U_360_SIA(), "2024-01-30", "2024-03-31", 60.0);
        check(new D30E_360_ISMA(), "2024-01-30", "2024-03-31", 60.0);
        check(new D30EP_360(), "2024-01-30", "2024-12-31", 331.0);
    }

    @Test
    public void testEndOfFebruary() throws DaycountException {
        check(new D30U_360_SIA(), "2023-02-28", "2024-02-29", 360.0);
        check(new D30U_360_SIA(), "2023-02-28", "2023-08-31", 180.0);
        check(new D30_360_ISDA(), "2023-02-28", "2023-08-31", 183.0);
    }
}
