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

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.junit.jupiter.api.Test;

/**
 * @author Peter Werno
 */
public class PriceHistoryTest {
    private static final double EPSILON = 1e-12;

    /** Prices on consecutive days from 5 January 2026, a Monday. */
    private static PriceHistory history(double... prices) {
        Map<LocalDate, Double> map = new TreeMap<>();
        for (int i = 0; i < prices.length; i++) map.put(day(5 + i), prices[i]);
        return new PriceHistory(map);
    }

    private static LocalDate day(int day) {
        return LocalDate.of(2026, 1, day);
    }

    private static void assertPrices(PriceHistory history, double... expected) {
        double[] prices = history.getPrices().values().stream().mapToDouble(Double::doubleValue).toArray();
        assertArrayEquals(expected, prices, EPSILON);
    }

    @Test
    public void testSplit() {
        assertPrices(history(100, 104, 26, 27).adjust(List.of(CorporateAction.split(day(7), 4))), 25, 26, 26, 27);
        assertPrices(history(1, 10).adjust(List.of(CorporateAction.split(day(6), 0.1))), 10, 10);
    }

    /** 100 falls to 98 with a dividend of 2: the holder has neither won nor lost. */
    @Test
    public void testDividend() {
        assertPrices(history(100, 98, 98).adjust(List.of(CorporateAction.dividend(day(6), 2))), 98, 98, 98);
        // A return of 98 / 100 + 3 / 100 - 1 = 1%
        PriceHistory adjusted = history(100, 98).adjust(List.of(CorporateAction.dividend(day(6), 3)));
        assertEquals(1.01, 98 / adjusted.getPrices().get(day(5)), EPSILON);
    }

    /** The dividend of 1 is for each of the two new shares: 2 * 49 + 2 * 1 = 100. */
    @Test
    public void testSplitAndDividendOnTheSameDay() {
        assertPrices(history(100, 49).adjust(List.of(CorporateAction.dividend(day(6), 1),
                CorporateAction.split(day(6), 2))), 49, 49);
    }

    /** Without a price on the ex dates, both actions count at the next price: one old share has 2 + 2 * 49. */
    @Test
    public void testActionsBetweenPrices() {
        PriceHistory prices = new PriceHistory(Map.of(day(5), 100.0, day(9), 49.0));
        assertPrices(prices.adjust(List.of(CorporateAction.split(day(8), 2), CorporateAction.dividend(day(7), 2))), 49, 49);
    }

    @Test
    public void testActionsOutsideOfThePeriod() {
        assertPrices(history(100, 101).adjust(List.of(CorporateAction.split(day(5), 2), CorporateAction.split(day(7), 2),
                CorporateAction.dividend(day(1), 5))), 100, 101);
        assertPrices(history().adjust(List.of(CorporateAction.split(day(5), 2))));
    }

    @Test
    public void testInvalidValues() {
        assertThrows(IllegalArgumentException.class, () -> history(100, 0));
        assertThrows(IllegalArgumentException.class, () -> history(Double.NaN));
        assertThrows(IllegalArgumentException.class, () -> CorporateAction.split(day(5), 0));
        assertThrows(IllegalArgumentException.class, () -> CorporateAction.dividend(day(5), -1));
    }

    /** Weeks end on the 9th (Friday), 16th (price of Thursday) and 23rd. */
    @Test
    public void testEndOfWeek() {
        PriceHistory prices = new PriceHistory(Map.of(day(8), 1.0, day(9), 2.0, day(12), 3.0, day(15), 4.0, day(19), 5.0));
        assertPrices(prices.atEndOf(ReturnPeriod.WEEKLY, day(19)), 2, 4);
        assertPrices(prices.atEndOf(ReturnPeriod.WEEKLY, day(22)), 2, 4);
        assertPrices(prices.atEndOf(ReturnPeriod.WEEKLY, day(23)), 2, 4, 5);
        assertPrices(prices.atEndOf(ReturnPeriod.DAILY, day(19)), 1, 2, 3, 4, 5);
    }

    /** 31 January 2026 is a Saturday, so the month is complete on the 30th. The year must count. */
    @Test
    public void testEndOfMonth() {
        PriceHistory prices = new PriceHistory(Map.of(LocalDate.of(2025, 1, 31), 1.0, LocalDate.of(2025, 12, 30), 2.0,
                day(2), 3.0, day(29), 4.0));
        assertPrices(prices.atEndOf(ReturnPeriod.MONTHLY, day(29)), 1, 2);
        assertPrices(prices.atEndOf(ReturnPeriod.MONTHLY, day(30)), 1, 2, 4);
    }
}
