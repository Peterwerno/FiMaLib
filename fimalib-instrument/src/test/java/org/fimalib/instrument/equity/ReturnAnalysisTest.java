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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.LocalDate;
import java.util.Map;
import java.util.TreeMap;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

/**
 * The expected values were calculated with NumPy (std with ddof = 1, corrcoef
 * and lstsq).
 * 
 * @author Peter Werno
 */
public class ReturnAnalysisTest {
    private static final double EPSILON = 1e-12;
    private static final int[] DAYS = {5, 6, 7, 8, 9, 12};
    private static final PriceHistory SHARE = history(100, 102, 101, 105, 103, 108);
    private static final PriceHistory MARKET = history(50, 50.5, 50.2, 51.5, 51, 52.4);
    private static final ReturnAnalysis DAILY = new ReturnAnalysis(ReturnPeriod.DAILY, LocalDate.of(2026, 1, 12));

    private static PriceHistory history(double... prices) {
        Map<LocalDate, Double> map = new TreeMap<>();
        for (int i = 0; i < prices.length; i++) map.put(LocalDate.of(2026, 1, DAYS[i]), prices[i]);
        return new PriceHistory(map);
    }

    @Test
    public void testVolatility() {
        assertEquals(0.4648522144996327, DAILY.getVolatility(SHARE).value(), EPSILON);
        assertEquals(5, DAILY.getVolatility(SHARE).observations());
        assertEquals(0.4648522144996327 * Math.sqrt(260.0 / 252), new ReturnAnalysis(ReturnPeriod.DAILY, 260,
                LocalDate.of(2026, 1, 12)).getVolatility(SHARE).value(), EPSILON);
        assertEquals(0, DAILY.getVolatility(history(5, 5, 5)).value());
    }

    @Test
    public void testCorrelation() {
        assertEquals(0.9945705678465577, DAILY.getCorrelation(SHARE, MARKET).value(), EPSILON);
        assertEquals(1, DAILY.getCorrelation(SHARE, SHARE).value());
        assertEquals(-1, DAILY.getCorrelation(history(1, 2, 1, 4), history(4, 2, 4, 1)).value(), EPSILON);
    }

    @Test
    public void testMarketModel() {
        ReturnAnalysis.MarketModel model = DAILY.getMarketModel(SHARE, MARKET, date -> 0.02);
        assertEquals(1.7068659599229288, model.beta(), EPSILON);
        assertEquals(-0.09308698545572623, model.alpha(), EPSILON);
        assertEquals(0.9891275553103354, model.rSquared(), EPSILON);
        assertEquals(0.10331806006772391, model.betaError(), EPSILON);
        assertEquals(0.4718977577669238, model.alphaError(), EPSILON);
        assertEquals(5, model.observations());
    }

    @Test
    public void testMarketItself() {
        ReturnAnalysis.MarketModel model = DAILY.getMarketModel(MARKET, MARKET, date -> 0.05);
        assertEquals(1, model.beta(), EPSILON);
        assertEquals(0, model.alpha(), EPSILON);
        assertEquals(1, model.rSquared(), EPSILON);
    }

    /** A holiday of one market: the return over the gap is compared with the same time of the other one. */
    @Test
    public void testDifferentTradingDays() {
        Map<LocalDate, Double> prices = MARKET.getPrices();
        prices.remove(LocalDate.of(2026, 1, 7));
        Map<LocalDate, Double> expected = SHARE.getPrices();
        expected.remove(LocalDate.of(2026, 1, 7));
        ReturnAnalysis.Estimate estimate = DAILY.getCorrelation(SHARE, new PriceHistory(prices));
        assertEquals(4, estimate.observations());
        assertEquals(DAILY.getCorrelation(new PriceHistory(expected), new PriceHistory(prices)), estimate);
    }

    @Test
    public void testNotEnoughData() {
        assertMessage("At least 2 returns", () -> DAILY.getVolatility(history(1, 2)));
        assertMessage("there are only 0", () -> DAILY.getVolatility(history()));
        assertMessage("At least 3 returns", () -> DAILY.getCorrelation(history(1, 2, 1), MARKET));
        assertMessage("never change", () -> DAILY.getCorrelation(history(5, 5, 5, 5), MARKET));
        assertMessage("never change", () -> DAILY.getMarketModel(SHARE, history(5, 5, 5, 5), date -> 0));
        assertMessage("periods per year", () -> new ReturnAnalysis(ReturnPeriod.DAILY, 0, LocalDate.of(2026, 1, 12)));
    }

    private static void assertMessage(String message, Executable task) {
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class, task);
        assertTrue(ex.getMessage().contains(message), ex.getMessage());
    }
}
