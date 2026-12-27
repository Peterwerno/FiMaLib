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
import java.time.YearMonth;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Currency;
import java.util.List;
import java.util.TreeMap;
import org.fimalib.calc.cal.daycount.DAct_365;
import org.fimalib.calc.cal.daycount.DAct_Act_ICMA;
import org.fimalib.instrument.curve.Compounding;
import org.fimalib.instrument.curve.LinearCurveInterpolatorExtrapolator;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/**
 * Tests the inflation linked bonds with values that the Finanzagentur and the
 * Bundesbank have published for German bonds.
 * 
 * @author Peter Werno
 */
public class InflationLinkedBondTest {
    private static final LocalDate SETTLEMENT = LocalDate.of(2026, 12, 28);
    /** From base year 2015 to 2025 */
    private static final double CONVERSION = 100.61 / 128.89;

    /** HICP of the euro area excluding tobacco, unrevised */
    private static final InflationIndex FORMER = new InflationIndex(levels("2025-09", 128.8, 129.07, 128.68, 128.89));
    private static final InflationIndex INDEX = new InflationIndex(levels("2025-12", 100.61, 100.01, 100.66, 101.96, 103.02,
            103.1, 102.98, 103.21, 103.66, 104.29, 104.78, 104.09), FORMER);

    private static TreeMap<YearMonth, Double> levels(String first, double... values) {
        TreeMap<YearMonth, Double> levels = new TreeMap<>();
        for(int i=0; i<values.length; i++) levels.put(YearMonth.parse(first).plusMonths(i), values[i]);
        return levels;
    }

    /** @param base the base index for the base year 2015 */
    private static InflationLinkedBond bond(LocalDate start, LocalDate maturity, double coupon, double base) {
        return new InflationLinkedBond(new FixedRateBond(Currency.getInstance("EUR"), start, start.withMonth(4).withDayOfMonth(15).plusYears(1), null,
                maturity, coupon, 1, new DAct_Act_ICMA(), false), base * CONVERSION, 3, 100.0);
    }

    private static final InflationLinkedBond BOND_2030 = bond(LocalDate.of(2014, 4, 10), LocalDate.of(2030, 4, 15), 0.005, 99.15592);
    private static final InflationLinkedBond BOND_2033 = bond(LocalDate.of(2021, 2, 11), LocalDate.of(2033, 4, 15), 0.001, 104.475);
    private static final InflationLinkedBond BOND_2046 = bond(LocalDate.of(2015, 4, 15), LocalDate.of(2046, 4, 15), 0.001, 98.67766);

    private static ZeroCurve curve(double rate) throws Exception {
        LocalDate today = LocalDate.of(2026, 12, 23);
        ArrayList<TermRate> pillars = new ArrayList<>(List.of(new TermRate(rate, today, today.plusYears(1)), new TermRate(rate, today, today.plusYears(30))));
        return new ZeroCurve(pillars, today, new LinearCurveInterpolatorExtrapolator(new DAct_365(), LinearCurveInterpolatorExtrapolator.EXTRAPOLATE_CONSTANT),
                new DAct_365(), Compounding.ANNUAL);
    }

    @Test
    public void testPublishedReferenceIndex() throws Exception {
        assertEquals(104.71677, INDEX.getReferenceIndex(SETTLEMENT, 3), 1e-9);
        assertEquals(104.78, INDEX.getReferenceIndex(LocalDate.of(2027, 1, 1), 3), 1e-9);
        assertEquals(104.11226, INDEX.getReferenceIndex(LocalDate.of(2027, 1, 31), 3), 1e-9);
        assertEquals(100.61, INDEX.getReferenceIndex(LocalDate.of(2026, 3, 1), 3), 1e-9);
        assertEquals(128.8825, INDEX.getReferenceIndex(LocalDate.of(2026, 2, 28), 3), 1e-9);
    }

    /** The change of the base year on 1 March 2026 does not change the ratios. */
    @Test
    public void testPublishedIndexRatios() throws Exception {
        LocalDate before = LocalDate.of(2026, 2, 28);
        LocalDate change = LocalDate.of(2026, 3, 1);
        assertEquals(1.29980, BOND_2030.getIndexRatio(before, INDEX), 1e-9);
        assertEquals(1.29987, BOND_2030.getIndexRatio(change, INDEX), 1e-9);
        assertEquals(1.35293, BOND_2030.getIndexRatio(SETTLEMENT, INDEX), 1e-9);
        assertEquals(1.23362, BOND_2033.getIndexRatio(before, INDEX), 1e-9);
        assertEquals(1.23369, BOND_2033.getIndexRatio(change, INDEX), 1e-9);
        assertEquals(1.28405, BOND_2033.getIndexRatio(SETTLEMENT, INDEX), 1e-9);
        assertEquals(1.30610, BOND_2046.getIndexRatio(before, INDEX), 1e-9);
        assertEquals(1.35949, BOND_2046.getIndexRatio(SETTLEMENT, INDEX), 1e-9);
    }

    /** Reference prices of the Bundesbank for 23 December 2026 with real yield and price including interest and inflation. */
    @Test
    public void testPublishedPrices() throws Exception {
        assertPublished(BOND_2030, 97.73, 1.21, 132.698);
        assertPublished(BOND_2033, 93.49, 1.18, 120.136);
        assertPublished(BOND_2046, 75.83, 1.56, 103.186);
    }

    private static void assertPublished(InflationLinkedBond bond, double price, double yield, double amount) throws Exception {
        assertEquals(yield, 100 * bond.getYield(SETTLEMENT, price, YieldMethod.COMPOUNDED), 0.005);
        assertEquals(amount, bond.getSettlementAmount(SETTLEMENT, price, INDEX), 0.0005);
    }

    /** Before the new base year was needed, everything was calculated with the former one. */
    @Test
    public void testIndexKnownEarlier() throws Exception {
        InflationIndex known = INDEX.until(YearMonth.of(2025, 11));
        assertEquals(YearMonth.of(2025, 11), known.getLastMonth());
        assertEquals(1.29775, BOND_2030.getIndexRatio(LocalDate.of(2026, 2, 1), known), 1e-9);
        assertThrows(BondException.class, () -> BOND_2030.getIndexRatio(LocalDate.of(2026, 2, 2), known));
        double later = BOND_2030.getIndexRatio(LocalDate.of(2027, 2, 1), known.withInflation(0.02));
        assertEquals(128.68 * 1.02 / 99.15592, later, 1e-12);

        assertEquals(INDEX.getLastMonth(), INDEX.until(YearMonth.of(2030, 1)).getLastMonth());
        assertThrows(IllegalArgumentException.class, () -> INDEX.until(YearMonth.of(2020, 1)));
    }

    @Test
    public void testFutureLevels() throws Exception {
        LocalDate date = LocalDate.of(2028, 2, 1);
        assertThrows(BondException.class, () -> INDEX.getReferenceIndex(date, 3));
        assertEquals(104.09 * 1.02, INDEX.withInflation(0.02).getReferenceIndex(date, 3), 1e-10);
        // 16 days of 29 between the levels of November and December
        double first = 104.09 * 1.02;
        double second = 104.09 * Math.pow(1.02, 13.0 / 12.0);
        assertEquals(first + 15.0 / 29.0 * (second - first), INDEX.withInflation(0.02).getReferenceIndex(date.plusDays(15), 3), 1e-10);
        // Known days do not depend on the future
        assertEquals(104.71677, INDEX.withInflation(0.5).getReferenceIndex(SETTLEMENT, 3), 1e-9);
    }

    @Test
    public void testBreakevenInflation() throws Exception {
        ZeroCurve curve = curve(0.03);
        for(double inflation : new double[] {-0.01, 0.0, 0.0213, 0.08}) {
            double price = BOND_2033.getCleanPrice(SETTLEMENT, curve, 0.0, INDEX, inflation);
            assertEquals(inflation, BOND_2033.getBreakevenInflation(SETTLEMENT, curve, price, INDEX), 1e-11);
            double wider = BOND_2033.getCleanPrice(SETTLEMENT, curve, 0.004, INDEX, inflation);
            assertEquals(0.004, BOND_2033.getZSpread(SETTLEMENT, curve, wider, INDEX, inflation), 1e-11);
        }
        assertThrows(BondException.class, () -> BOND_2033.getBreakevenInflation(SETTLEMENT, curve, 1.0, INDEX));
    }

    /** The value is the sum of the discounted payments, calculated by hand. */
    @Test
    public void testPriceWithNominalCurve() throws Exception {
        InflationLinkedBond bond = bond(LocalDate.of(2015, 4, 15), LocalDate.of(2028, 4, 15), 0.01, 99.0);
        InflationIndex future = INDEX.withInflation(0.02);
        double value = 0.0;
        for(int year : new int[] {2027, 2028}) {
            LocalDate date = LocalDate.of(year, 4, 15);
            double amount = (year == 2028 ? 101.0 : 1.0) * bond.getIndexRatio(date, future);
            value += amount * Math.pow(1.03, -SETTLEMENT.until(date, ChronoUnit.DAYS) / 365.0);
        }
        double expected = value / bond.getIndexRatio(SETTLEMENT, INDEX) - 257.0 / 365.0;
        assertEquals(expected, bond.getCleanPrice(SETTLEMENT, curve(0.03), 0.0, INDEX, 0.02), 1e-10);
    }

    /** With deflation, the redemption stays at 100 while the coupons fall. */
    @Test
    public void testMinimumRedemption() throws Exception {
        LocalDate maturity = LocalDate.of(2033, 4, 15);
        FixedRateBond real = new FixedRateBond(Currency.getInstance("EUR"), LocalDate.of(2026, 4, 15), maturity, 0.01, 1, new DAct_Act_ICMA());
        InflationIndex deflation = INDEX.withInflation(-0.05);
        double ratio = new InflationLinkedBond(real, 104.0, 3, 0.0).getIndexRatio(maturity, deflation);
        assertTrue(ratio < 1.0);

        List<CashFlow> protectedFlows = new InflationLinkedBond(real, 104.0, 3, 100.0).getIndexedCashFlows(SETTLEMENT, deflation);
        List<CashFlow> plainFlows = new InflationLinkedBond(real, 104.0, 3, 0.0).getIndexedCashFlows(SETTLEMENT, deflation);
        assertEquals(100.0 + ratio, protectedFlows.get(6).getCashFlow(), 1e-10);
        assertEquals(101.0 * ratio, plainFlows.get(6).getCashFlow(), 1e-10);
        assertEquals(plainFlows.get(5).getCashFlow(), protectedFlows.get(5).getCashFlow(), 0.0);
    }
}
