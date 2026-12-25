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
import org.fimalib.calc.cal.daycount.D30E_360_ISDA;
import org.fimalib.calc.cal.daycount.D30E_360_ISMA;
import org.fimalib.calc.cal.daycount.D30U_360_SIA;
import org.fimalib.calc.cal.daycount.DAct_Act_ICMA;
import org.fimalib.calc.cal.daycount.DAct_365;
import org.fimalib.calc.cal.daycount.DAct_365L;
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
        FixedRateBond bond = new FixedRateBond(EUR, date("2026-10-08"), date("2027-12-13"), null, date("2028-12-13"), 0.03, 1, new DAct_Act_ICMA(), false);

        assertEquals(100.536, 99.870 + bond.getAccruedInterest(settlement), 0.0005);
        assertEquals(0.0306, bond.getYield(settlement, 99.870), 0.00005);

        List<CashFlow> cashFlows = bond.getCashFlows(settlement);
        assertEquals(2, cashFlows.size());
        assertEquals(3.0 + 3.0 * 66 / 365, cashFlows.get(0).getCashFlow(), 1e-12);
        assertEquals(103.0, cashFlows.get(1).getCashFlow(), 1e-12);
        assertEquals(0.0, bond.getAccruedInterest(date("2027-12-13")), 0.0);

        assertThrows(IllegalArgumentException.class, () -> new FixedRateBond(EUR, date("2026-10-08"), date("2027-12-14"), null, date("2028-12-13"), 0.03, 1, new DAct_Act_ICMA(), false));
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

    /** Results of auctions published by the US Treasury. */
    @Test
    public void testAuctionsOfUsTreasury() throws Exception {
        Object[][] auctions = {
            // Interest start, maturity, coupon, payment, highest yield, price
            {"2026-08-15", "2036-08-15", 4.625, "2026-10-15", 5.300, 94.864261},
            {"2023-08-15", "2053-08-15", 4.125, "2023-09-15", 4.345, 96.329971},
            {"2023-05-15", "2033-05-15", 3.375, "2023-07-17", 3.857, 96.080353},
            {"2026-06-30", "2031-06-30", 4.125, "2026-06-30", 4.200, 99.664909}
        };

        for(Object[] auction : auctions) {
            LocalDate maturity = date((String)auction[1]);
            FixedRateBond bond = new FixedRateBond(USD, date((String)auction[0]), maturity, (double)auction[2] / 100.0, 2, new DAct_Act_ICMA(), maturity.getDayOfMonth() == maturity.lengthOfMonth());
            LocalDate payment = date((String)auction[3]);
            double yield = (double)auction[4] / 100.0;

            assertEquals((double)auction[5], bond.getCleanPrice(payment, yield, YieldMethod.SIMPLE_FIRST_PERIOD), 1e-6);
            assertEquals(yield, bond.getYield(payment, (double)auction[5], YieldMethod.SIMPLE_FIRST_PERIOD), 1e-8);
        }
    }

    @Test
    public void testSimpleInterestInFirstPeriod() throws Exception {
        FixedRateBond bond = new FixedRateBond(USD, date("2020-02-15"), date("2030-02-15"), 0.04, 2, new DAct_Act_ICMA());

        // No difference on a coupon date, and in the last period the same as SIMPLE_LAST_PERIOD
        assertEquals(bond.getCleanPrice(date("2026-08-15"), 0.05), bond.getCleanPrice(date("2026-08-15"), 0.05, YieldMethod.SIMPLE_FIRST_PERIOD), 1e-12);
        assertEquals(bond.getCleanPrice(date("2029-11-15"), 0.05, YieldMethod.SIMPLE_LAST_PERIOD), bond.getCleanPrice(date("2029-11-15"), 0.05, YieldMethod.SIMPLE_FIRST_PERIOD), 1e-12);

        for(double yield : new double[] {-0.6, 0.0, 0.05, 3.0}) {
            double price = bond.getCleanPrice(date("2026-11-15"), yield, YieldMethod.SIMPLE_FIRST_PERIOD);
            assertEquals(yield, bond.getYield(date("2026-11-15"), price, YieldMethod.SIMPLE_FIRST_PERIOD), 1e-10);
        }
    }

    private static FixedRateBond irregular(String start, String first, String lastRegular, String maturity, double rate, int frequency, DaycountConvention daycount, boolean endOfMonth) {
        return new FixedRateBond(EUR, date(start), first == null ? null : date(first), lastRegular == null ? null : date(lastRegular), date(maturity), rate, frequency, daycount, endOfMonth);
    }

    private static void checkCoupons(FixedRateBond bond, String settlement, Object... datesAndAmounts) throws Exception {
        List<CashFlow> cashFlows = bond.getCashFlows(date(settlement));
        assertEquals(datesAndAmounts.length / 2, cashFlows.size());
        for(int i=0; i<cashFlows.size(); i++) {
            double redemption = i == cashFlows.size() - 1 ? 100.0 : 0.0;
            assertEquals(date((String)datesAndAmounts[2 * i]), cashFlows.get(i).getCashFlowDate());
            assertEquals((double)datesAndAmounts[2 * i + 1], cashFlows.get(i).getCashFlow() - redemption, 1e-10);
        }
    }

    /**
     * Examples for the ISMA method from the ISDA paper on Act/Act (1998), there
     * with 10,000 nominal.
     */
    @Test
    public void testIrregularCouponsOfIsdaPaper() throws Exception {
        checkCoupons(irregular("2002-08-15", "2003-07-15", null, "2004-01-15", 0.10, 2, new DAct_Act_ICMA(), false), "2002-08-15",
                "2003-07-15", 10.0 * (153.0 / (184 * 2) + 0.5), "2004-01-15", 5.0);
        checkCoupons(irregular("1999-07-30", null, "2000-01-30", "2000-06-30", 0.10, 2, new DAct_Act_ICMA(), false), "1999-07-30",
                "2000-01-30", 5.0, "2000-06-30", 10.0 * 152 / (182 * 2));
        checkCoupons(irregular("1999-08-31", null, "1999-11-30", "2000-04-30", 0.10, 4, new DAct_Act_ICMA(), true), "1999-08-31",
                "1999-11-30", 2.5, "2000-04-30", 10.0 * (0.25 + 61.0 / (92 * 4)));
    }

    /**
     * Examples from the documentation of the Excel functions ODDLPRICE and
     * ODDLYIELD, which use simple interest in the last period.
     */
    @Test
    public void testExcelIrregularLastCoupon() throws Exception {
        FixedRateBond price = irregular("2007-10-15", null, "2007-10-15", "2008-06-15", 0.0375, 2, new D30U_360_SIA(), false);
        assertEquals(99.88, price.getCleanPrice(date("2008-02-07"), 0.0405, YieldMethod.SIMPLE_LAST_PERIOD), 0.005);

        // Long last coupon: 240 days in total, 112 accrued, 128 remaining
        double dirty = (100.0 + 3.75 * 240 / 360) / (1.0 + 0.0405 * 128 / 360);
        assertEquals(dirty - 3.75 * 112 / 360, price.getCleanPrice(date("2008-02-07"), 0.0405, YieldMethod.SIMPLE_LAST_PERIOD), 1e-10);

        FixedRateBond yield = irregular("2006-12-24", null, "2007-12-24", "2008-06-15", 0.0375, 2, new D30U_360_SIA(), false);
        assertEquals(0.04519, yield.getYield(date("2008-04-20"), 99.875, YieldMethod.SIMPLE_LAST_PERIOD), 0.000005);
    }

    @Test
    public void testLongLastCoupon() throws Exception {
        // Last coupon from February 15th 2029 to April 15th 2030
        FixedRateBond bond = irregular("2025-02-15", null, "2029-02-15", "2030-04-15", 0.03, 1, new DAct_Act_ICMA(), false);
        double last = 3.0 + 3.0 * 59 / 365;
        checkCoupons(bond, "2028-02-15", "2029-02-15", 3.0, "2030-04-15", last);

        // Accrues over the skipped coupon date
        assertEquals(3.0 * 364 / 365, bond.getAccruedInterest(date("2030-02-14")), 1e-12);
        assertEquals(3.0, bond.getAccruedInterest(date("2030-02-15")), 1e-12);
        assertEquals(3.0 + 3.0 * 58 / 365, bond.getAccruedInterest(date("2030-04-14")), 1e-12);
        assertThrows(BondException.class, () -> bond.getAccruedInterest(date("2030-04-15")));

        double years = 1.0 + 59.0 / 365;
        assertEquals((100.0 + last) * Math.pow(1.04, -years), bond.getDirtyPrice(date("2029-02-15"), 0.04), 1e-10);
        assertEquals((100.0 + last) / (1.0 + 0.04 * years), bond.getDirtyPrice(date("2029-02-15"), 0.04, YieldMethod.SIMPLE_LAST_PERIOD), 1e-10);
        assertEquals(3.0 / 1.04 + (100.0 + last) * Math.pow(1.04, -1.0 - years), bond.getDirtyPrice(date("2028-02-15"), 0.04, YieldMethod.SIMPLE_LAST_PERIOD), 1e-10);

        for(YieldMethod method : new YieldMethod[] {YieldMethod.COMPOUNDED, YieldMethod.SIMPLE_LAST_PERIOD}) {
            for(double yield : new double[] {-0.6, 0.0, 0.04, 3.0}) {
                double price = bond.getCleanPrice(date("2029-03-01"), yield, method);
                assertEquals(yield, bond.getYield(date("2029-03-01"), price, method), 1e-10);
            }
        }
    }

    @Test
    public void testIrregularFirstAndLastCoupon() throws Exception {
        // Regular dates are January 15th and July 15th, both ends long
        FixedRateBond both = irregular("2025-03-15", "2026-01-15", "2027-01-15", "2027-10-15", 0.04, 2, new DAct_Act_ICMA(), false);
        checkCoupons(both, "2025-03-15", "2026-01-15", 4.0 * 122 / (181 * 2) + 2.0, "2026-07-15", 2.0, "2027-01-15", 2.0, "2027-10-15", 2.0 + 4.0 * 92 / (184 * 2));

        // Both ends short, with only one date between them
        FixedRateBond shorts = irregular("2025-03-15", null, "2025-07-15", "2025-10-15", 0.04, 2, new DAct_Act_ICMA(), false);
        checkCoupons(shorts, "2025-03-15", "2025-07-15", 4.0 * 122 / (181 * 2), "2025-10-15", 4.0 * 92 / (184 * 2));

        // The curve valuation uses the same cash flows and accrued interest
        assertEquals(4.0 * 122 / (181 * 2) + 4.0 * 92 / (184 * 2), both.getAccruedInterest(date("2025-10-15")), 1e-12);
    }

    @Test
    public void testLastRegularPaymentOfRegularBond() throws Exception {
        FixedRateBond given = irregular("2020-02-15", null, "2029-08-15", "2030-02-15", 0.04, 2, new DAct_Act_ICMA(), false);
        FixedRateBond regular = irregular("2020-02-15", null, null, "2030-02-15", 0.04, 2, new DAct_Act_ICMA(), false);
        assertEquals(regular.getYield(date("2025-05-02"), 97.0), given.getYield(date("2025-05-02"), 97.0), 0.0);

        assertThrows(IllegalArgumentException.class, () -> irregular("2020-02-15", null, "2030-02-15", "2030-02-15", 0.04, 2, new DAct_Act_ICMA(), false));
        assertThrows(IllegalArgumentException.class, () -> irregular("2020-02-15", null, "2020-01-15", "2030-02-15", 0.04, 2, new DAct_Act_ICMA(), false));
        assertThrows(IllegalArgumentException.class, () -> irregular("2020-02-15", "2030-02-15", "2029-08-15", "2030-02-15", 0.04, 2, new DAct_Act_ICMA(), false));
    }

    @Test
    public void testDaycountConventionsKnowTheMaturity() throws Exception {
        // Short last coupon until the end of February: 28 - 0 days instead of 30
        FixedRateBond german = irregular("2023-01-31", null, "2025-01-31", "2025-02-28", 0.036, 1, new D30E_360_ISDA(), false);
        checkCoupons(german, "2023-01-31", "2024-01-31", 3.6, "2025-01-31", 3.6, "2025-02-28", 0.28);

        // The last coupon period would end in the leap year 2024, but the bond is redeemed before
        FixedRateBond sterling = irregular("2022-11-15", null, "2023-11-15", "2023-12-15", 0.0365, 4, new DAct_365L(), false);
        assertEquals(0.3, sterling.getCashFlows(date("2023-11-15")).get(0).getCashFlow() - 100.0, 1e-12);
    }
}
