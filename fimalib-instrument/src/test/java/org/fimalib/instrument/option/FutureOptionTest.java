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
package org.fimalib.instrument.option;

import java.time.LocalDate;
import org.fimalib.instrument.ValuationException;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/**
 * Tests options on futures. The reference values were calculated with QuantLib
 * 1.44.1 (BlackProcess), American options with finite differences on a fine grid.
 * 
 * @author Peter Werno
 */
public class FutureOptionTest {
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 23);
    private static final LocalDate EXPIRY = TODAY.plusDays(730);

    private static FutureOption option(OptionType type, ExerciseStyle style, PremiumStyle premiumStyle, double strike) {
        return new FutureOption(type, style, premiumStyle, strike, EXPIRY);
    }

    @Test
    public void testPremiumUpfrontLikeQuantLib() throws Exception {
        FutureMarket market = new FutureMarket(128.5, ShareOptionTest.curve(0.01, 0.05));

        ShareOptionTest.assertValuation(new double[] {6.051453204642726, 0.6216417940971986, 0.03303196015162346, 65.451838, -0.002524905529500465, -12.1029064},
                new double[] {1e-9, 1e-9, 1e-9, 1e-4, 1e-9, 1e-5},
                option(OptionType.CALL, ExerciseStyle.EUROPEAN, PremiumStyle.UPFRONT, 125.0).getValue(market, 0.06));
        double[] tolerances = {5e-4, 1e-4, 1e-4, 0.05, 1e-5, 0.1};
        ShareOptionTest.assertValuation(new double[] {8.26732025163842, -0.6971793387890801, 0.032480916383161564, 60.702037, -0.0024190225373406093, -10.1163105},
                tolerances, option(OptionType.PUT, ExerciseStyle.AMERICAN, PremiumStyle.UPFRONT, 135.0).getValue(market, 0.06));
        ShareOptionTest.assertValuation(new double[] {6.122497837718868, 0.633171082613618, 0.03449127333784756, 65.970966, -0.0026417552781214937, -8.288186},
                tolerances, option(OptionType.CALL, ExerciseStyle.AMERICAN, PremiumStyle.UPFRONT, 125.0).getValue(market, 0.06));
    }

    /** With a margined premium, interest rates and an early exercise do not matter. */
    @Test
    public void testMarginedPremium() throws Exception {
        FutureMarket market = new FutureMarket(128.5, TODAY);
        FutureMarket withCurve = new FutureMarket(128.5, ShareOptionTest.curve(0.01, 0.05));

        for(OptionType type : OptionType.values()) {
            ForwardOption expected = ForwardOption.calculate(type, 128.5, 128.0, 2.0, Volatility.lognormal(0.06));
            for(ExerciseStyle style : ExerciseStyle.values()) {
                FutureOption option = option(type, style, PremiumStyle.MARGINED, 128.0);
                OptionValuation actual = option.getValue(market, 0.06);
                assertEquals(expected.value(), actual.value(), 1e-12);
                assertEquals(expected.delta(), actual.delta(), 1e-12);
                assertEquals(expected.gamma(), actual.gamma(), 1e-12);
                assertEquals(expected.vega(), actual.vega(), 1e-10);
                assertEquals(0.0, actual.rho());
                assertTrue(actual.theta() < 0.0);
                assertEquals(actual, option.getValue(withCurve, 0.06));
            }
        }
    }

    @Test
    public void testImpliedVolatility() throws Exception {
        FutureMarket market = new FutureMarket(128.5, ShareOptionTest.curve(0.01, 0.05));
        for(PremiumStyle premiumStyle : PremiumStyle.values()) {
            for(ExerciseStyle style : ExerciseStyle.values()) {
                for(double strike : new double[] {120.0, 128.0, 137.0}) {
                    FutureOption option = option(OptionType.PUT, style, premiumStyle, strike);
                    assertEquals(0.06, option.getImpliedVolatility(market, option.getValue(market, 0.06).value()), 1e-8);
                }
            }
        }
    }

    @Test
    public void testInvalidInputAndExpiry() throws Exception {
        FutureMarket market = new FutureMarket(128.5, TODAY);

        assertThrows(IllegalArgumentException.class, () -> new FutureMarket(0.0, TODAY));
        assertThrows(IllegalArgumentException.class, () -> new FutureMarket(128.5, TODAY.plusDays(1), ShareOptionTest.curve(0.01, 0.05)));
        assertThrows(ValuationException.class, () -> option(OptionType.CALL, ExerciseStyle.AMERICAN, PremiumStyle.UPFRONT, 128.0).getValue(market, 0.06));
        FutureOption expiring = new FutureOption(OptionType.CALL, ExerciseStyle.AMERICAN, PremiumStyle.MARGINED, 128.0, TODAY);
        assertEquals(new OptionValuation(0.5, 1.0, 0.0, 0.0, 0.0, 0.0), expiring.getValue(market, 0.06));
        assertThrows(ValuationException.class, () -> expiring.getValue(new FutureMarket(128.5, TODAY.plusDays(1)), 0.06));
    }
}
