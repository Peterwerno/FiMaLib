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
package org.fimalib.instrument;

import java.time.LocalDate;
import java.util.Currency;
import java.util.List;
import org.fimalib.calc.cal.daycount.D30E_360_ISMA;
import org.fimalib.calc.cal.daycount.D30U_360_SIA;
import org.fimalib.calc.cal.daycount.DAct_Act_ICMA;
import org.fimalib.calc.cal.daycount.DAct_365;
import org.fimalib.calc.cal.daycount.DaycountConvention;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/**
 *
 * @author Peter Werno
 */
public class FixedRateBondTest {
    private static final Currency EUR = Currency.getInstance("EUR");
    private static final Currency USD = Currency.getInstance("USD");

    private static LocalDate date(String date) {
        return LocalDate.parse(date);
    }

    /**
     * Examples from the documentation of the Excel functions PRICE and YIELD.
     */
    @Test
    public void testExcelPriceAndYield() throws Exception {
        LocalDate settlement = date("2008-02-15");

        FixedRateBond price = new FixedRateBond(USD, date("2007-11-15"), date("2017-11-15"), 0.0575, 2, new D30U_360_SIA());
        assertEquals(94.63436162, price.getCleanPrice(settlement, 0.065), 1e-8);
        assertEquals(0.065, price.getYield(settlement, 94.63436162), 1e-10);

        FixedRateBond yield = new FixedRateBond(USD, date("2007-11-15"), date("2016-11-15"), 0.0575, 2, new D30U_360_SIA());
        assertEquals(0.065, yield.getYield(settlement, 95.04287), 1e-7);
    }

    /**
     * Examples from the documentation of the Excel functions DURATION and
     * MDURATION.
     */
    @Test
    public void testExcelDuration() throws Exception {
        FixedRateBond duration = new FixedRateBond(USD, date("2018-01-01"), date("2048-01-01"), 0.08, 2, new DAct_Act_ICMA());
        assertEquals(10.9191453, duration.getMacaulayDuration(date("2018-07-01"), 0.09), 1e-7);

        FixedRateBond modified = new FixedRateBond(USD, date("2008-01-01"), date("2016-01-01"), 0.08, 2, new DAct_Act_ICMA());
        assertEquals(5.73567, modified.getModifiedDuration(date("2008-01-01"), 0.09), 1e-5);
    }

    @Test
    public void testAccruedInterest() throws Exception {
        // 100 days in a leap year period of 366 days
        FixedRateBond icma = new FixedRateBond(EUR, date("2020-02-15"), date("2030-02-15"), 0.03, 1, new DAct_Act_ICMA());
        assertEquals(3.0 * 100 / 366, icma.getAccruedInterest(date("2024-05-25")), 1e-12);
        assertEquals(0.0, icma.getAccruedInterest(date("2024-02-15")), 0.0);

        // 3 months and 10 days
        FixedRateBond isma = new FixedRateBond(EUR, date("2020-02-15"), date("2030-02-15"), 0.03, 1, new D30E_360_ISMA());
        assertEquals(3.0 * 100 / 360, isma.getAccruedInterest(date("2024-05-25")), 1e-12);
    }

    @Test
    public void testParBond() throws Exception {
        // On a coupon date, a bond with yield = coupon is worth 100
        for(int frequency : new int[] {1, 2, 4, 12}) {
            FixedRateBond bond = new FixedRateBond(EUR, date("2020-02-15"), date("2030-02-15"), 0.04, frequency, new DAct_Act_ICMA());
            assertEquals(100.0, bond.getCleanPrice(date("2025-02-15"), 0.04), 1e-10);
            assertEquals(0.04, bond.getYield(date("2025-02-15"), 100.0), 1e-12);
        }
    }

    @Test
    public void testZeroBond() throws Exception {
        FixedRateBond bond = new FixedRateBond(EUR, date("2020-02-15"), date("2030-02-15"), 0.0, 1, new DAct_Act_ICMA());

        assertEquals(1, bond.getCashFlows(date("2025-02-15")).size());
        assertEquals(100.0 / Math.pow(1.03, 5), bond.getCleanPrice(date("2025-02-15"), 0.03), 1e-10);
        assertEquals(5.0, bond.getMacaulayDuration(date("2025-02-15"), 0.03), 1e-12);
    }

    /**
     * Short first period from the ISDA paper on Act/Act (1998): February 1st to
     * July 1st 1999 with annual coupon has the fraction 150/365.
     */
    @Test
    public void testShortFirstCoupon() throws Exception {
        FixedRateBond bond = new FixedRateBond(EUR, date("1999-02-01"), date("2001-07-01"), 0.10, 1, new DAct_Act_ICMA());
        List<CashFlow> cashFlows = bond.getCashFlows(date("1999-02-01"));

        assertEquals(3, cashFlows.size());
        assertEquals(date("1999-07-01"), cashFlows.get(0).getCashFlowDate());
        assertEquals(10.0 * 150 / 365, cashFlows.get(0).getCashFlow(), 1e-12);
        assertEquals(10.0, cashFlows.get(1).getCashFlow(), 1e-12);
        assertEquals(110.0, cashFlows.get(2).getCashFlow(), 1e-12);
        assertEquals(EUR, cashFlows.get(2).getCurrency());

        assertEquals(0.0, bond.getAccruedInterest(date("1999-02-01")), 0.0);
        assertEquals(10.0 * 28 / 365, bond.getAccruedInterest(date("1999-03-01")), 1e-12);
    }

    @Test
    public void testScheduleAtEndOfMonth() throws Exception {
        LocalDate start = date("2023-08-31");
        LocalDate maturity = date("2025-02-28");

        List<CashFlow> endOfMonth = new FixedRateBond(USD, start, maturity, 0.04, 2, new DAct_Act_ICMA(), true).getCashFlows(start);
        assertEquals(date("2024-02-29"), endOfMonth.get(0).getCashFlowDate());
        assertEquals(date("2024-08-31"), endOfMonth.get(1).getCashFlowDate());

        List<CashFlow> sameDay = new FixedRateBond(USD, start, maturity, 0.04, 2, new DAct_Act_ICMA()).getCashFlows(start);
        assertEquals(date("2024-02-28"), sameDay.get(0).getCashFlowDate());
        assertEquals(date("2024-08-28"), sameDay.get(1).getCashFlowDate());

        // The 30th must not turn into the 28th after February
        List<CashFlow> thirtieth = new FixedRateBond(USD, date("2023-08-30"), date("2025-08-30"), 0.04, 2, new DAct_Act_ICMA()).getCashFlows(start);
        assertEquals(date("2024-02-29"), thirtieth.get(0).getCashFlowDate());
        assertEquals(date("2024-08-30"), thirtieth.get(1).getCashFlowDate());
    }

    @Test
    public void testYieldRoundTrip() throws Exception {
        DaycountConvention[] conventions = {new DAct_Act_ICMA(), new D30E_360_ISMA(), new D30U_360_SIA(), new DAct_365()};
        double[] yields = {-0.02, -0.001, 0.0, 0.01, 0.08, 0.5, 3.0};

        for(DaycountConvention convention : conventions) {
            for(double coupon : new double[] {0.0, 0.0225, 0.12}) {
                FixedRateBond bond = new FixedRateBond(EUR, date("2015-03-10"), date("2035-08-31"), coupon, 2, convention);

                for(String settlement : new String[] {"2015-03-10", "2024-12-30", "2025-02-28", "2035-08-29"}) {
                    for(double yield : yields) {
                        double price = bond.getCleanPrice(date(settlement), yield);
                        assertEquals(yield, bond.getYield(date(settlement), price), 1e-9, coupon + " " + settlement);
                    }
                }
            }
        }
    }

    @Test
    public void testModifiedDurationIsPriceSensitivity() throws Exception {
        FixedRateBond bond = new FixedRateBond(EUR, date("2020-02-15"), date("2035-02-15"), 0.025, 1, new DAct_Act_ICMA());
        LocalDate settlement = date("2025-06-20");
        double step = 1e-5;

        double slope = (bond.getDirtyPrice(settlement, 0.03 + step) - bond.getDirtyPrice(settlement, 0.03 - step)) / (2 * step);
        assertEquals(-slope / bond.getDirtyPrice(settlement, 0.03), bond.getModifiedDuration(settlement, 0.03), 1e-7);
    }

    @Test
    public void testInvalidInput() {
        FixedRateBond bond = new FixedRateBond(EUR, date("2020-02-15"), date("2030-02-15"), 0.03, 1, new DAct_Act_ICMA());

        assertThrows(BondException.class, () -> bond.getAccruedInterest(date("2020-02-14")));
        assertThrows(BondException.class, () -> bond.getCleanPrice(date("2030-02-15"), 0.03));
        assertThrows(BondException.class, () -> bond.getCleanPrice(date("2025-02-15"), -1.0));
        assertThrows(BondException.class, () -> bond.getYield(date("2025-02-15"), -5.0));
        assertThrows(IllegalArgumentException.class, () -> new FixedRateBond(EUR, date("2020-02-15"), date("2030-02-15"), 0.03, 5, new DAct_Act_ICMA()));
        assertThrows(IllegalArgumentException.class, () -> new FixedRateBond(EUR, date("2030-02-15"), date("2030-02-15"), 0.03, 1, new DAct_Act_ICMA()));
    }

    /**
     * Schatz 3% December 2028 with a first coupon from October 8th 2026 to
     * December 13th 2027. Price and yield of the Bundesbank for December 23rd
     * 2026, which is settled on the 28th.
     */
    @Test
    public void testLongFirstCoupon() throws Exception {
        LocalDate settlement = date("2026-12-28");
        FixedRateBond bond = new FixedRateBond(EUR, date("2026-10-08"), date("2027-12-13"), date("2028-12-13"), 0.03, 1, new DAct_Act_ICMA(), false);

        assertEquals(100.536, 99.870 + bond.getAccruedInterest(settlement), 0.0005);
        assertEquals(0.0306, bond.getYield(settlement, 99.870), 0.00005);

        List<CashFlow> cashFlows = bond.getCashFlows(settlement);
        assertEquals(2, cashFlows.size());
        assertEquals(3.0 + 3.0 * 66 / 365, cashFlows.get(0).getCashFlow(), 1e-12);
        assertEquals(103.0, cashFlows.get(1).getCashFlow(), 1e-12);
        assertEquals(0.0, bond.getAccruedInterest(date("2027-12-13")), 0.0);

        assertThrows(IllegalArgumentException.class, () -> new FixedRateBond(EUR, date("2026-10-08"), date("2027-12-14"), date("2028-12-13"), 0.03, 1, new DAct_Act_ICMA(), false));
    }

    @Test
    public void testSimpleInterestInLastPeriod() throws Exception {
        FixedRateBond bond = new FixedRateBond(USD, date("2020-02-15"), date("2030-02-15"), 0.04, 2, new DAct_Act_ICMA());

        // 102 is paid in 92 of 184 days
        LocalDate last = date("2029-11-15");
        assertEquals(102.0 / (1.0 + 0.05 / 2 * 92 / 184) - 1.0, bond.getCleanPrice(last, 0.05, YieldMethod.SIMPLE_LAST_PERIOD), 1e-12);
        assertEquals(0.05, bond.getYield(last, bond.getCleanPrice(last, 0.05, YieldMethod.SIMPLE_LAST_PERIOD), YieldMethod.SIMPLE_LAST_PERIOD), 1e-12);
        assertTrue(bond.getYield(last, 99.0) > bond.getYield(last, 99.0, YieldMethod.SIMPLE_LAST_PERIOD));

        // No difference before
        LocalDate earlier = date("2029-05-15");
        assertEquals(bond.getYield(earlier, 99.0), bond.getYield(earlier, 99.0, YieldMethod.SIMPLE_LAST_PERIOD), 0.0);

        assertThrows(BondException.class, () -> bond.getYield(last, 99.0, YieldMethod.MONEY_MARKET));
    }
}
