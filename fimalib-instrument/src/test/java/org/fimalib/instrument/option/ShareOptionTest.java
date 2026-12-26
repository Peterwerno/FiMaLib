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
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.fimalib.calc.cal.daycount.DAct_365;
import org.fimalib.instrument.TermRate;
import org.fimalib.instrument.ValuationException;
import org.fimalib.instrument.ZeroCurve;
import org.fimalib.instrument.curve.Compounding;
import org.fimalib.instrument.curve.LinearCurveInterpolatorExtrapolator;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/**
 * Tests options on shares. The reference values were calculated with QuantLib
 * 1.44.1: European options with AnalyticDividendEuropeanEngine, American ones with
 * FdBlackScholesVanillaEngine (escrowed dividends, 4,000 time steps and 1,000
 * prices). Vega, rho and theta are differences of its values.
 * 
 * @author Peter Werno
 */
public class ShareOptionTest {
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 23);
    private static final LocalDate EXPIRY = TODAY.plusDays(730);
    private static final Map<LocalDate, Double> DIVIDENDS = Map.of(TODAY.plusDays(100), 2.0, TODAY.plusDays(465), 2.5);

    private static ZeroCurve curve(double first, double last) throws Exception {
        return new ZeroCurve(new ArrayList<>(List.of(new TermRate(first, TODAY, TODAY.plusDays(1)), new TermRate(last, TODAY, TODAY.plusDays(4000)))),
                TODAY, new LinearCurveInterpolatorExtrapolator(new DAct_365(), LinearCurveInterpolatorExtrapolator.EXTRAPOLATE_CONSTANT),
                new DAct_365(), Compounding.CONTINUOUS);
    }

    private static void assertValuation(double[] expected, double[] tolerances, OptionValuation actual) {
        double[] values = {actual.value(), actual.delta(), actual.gamma(), actual.vega(), actual.theta(), actual.rho()};
        String[] names = {"value", "delta", "gamma", "vega", "theta", "rho"};
        for(int i=0; i<values.length; i++) assertEquals(expected[i], values[i], tolerances[i], names[i]);
    }

    /** J. C. Hull, Options, Futures, and Other Derivatives: price 42, strike 40, 10%, 20%, six months */
    @Test
    public void testTextbookExample() throws Exception {
        double growth = Math.exp(0.05);
        Volatility volatility = Volatility.lognormal(0.2);

        assertEquals(4.76, ForwardOption.calculate(OptionType.CALL, 42.0 * growth, 40.0, 0.5, volatility).value() / growth, 0.005);
        assertEquals(0.81, ForwardOption.calculate(OptionType.PUT, 42.0 * growth, 40.0, 0.5, volatility).value() / growth, 0.005);
    }

    @Test
    public void testNormalDistribution() {
        // Values with 16 digits from mpmath
        assertEquals(0.5, NormalDistribution.getProbability(0.0), 1e-15);
        assertEquals(0.8413447460685429, NormalDistribution.getProbability(1.0), 1e-15);
        assertEquals(1.0, NormalDistribution.getProbability(-3.0) / 0.001349898031630094527, 1e-13);
        assertEquals(1.0, NormalDistribution.getProbability(-8.0) / 6.220960574271784e-16, 1e-6);
        assertEquals(0.0, NormalDistribution.getProbability(-40.0));
        assertEquals(1.0, NormalDistribution.getProbability(40.0));
    }

    @Test
    public void testEuropeanOptionLikeQuantLib() throws Exception {
        double[] tolerances = {1e-9, 1e-10, 1e-10, 1e-5, 1e-9, 1e-5};
        ShareMarket market = new ShareMarket(100.0, curve(0.01, 0.05), 0.0, DIVIDENDS);

        assertValuation(new double[] {12.963172352508742, 0.5580030045061254, 0.01168399691290216, 53.3387615, -0.010310262971783501, 82.7596932},
                tolerances, new ShareOption(OptionType.CALL, ExerciseStyle.EUROPEAN, 100.0, EXPIRY).getValue(market, 0.25));
        assertValuation(new double[] {14.011713836561656, -0.4419969954938745, 0.01168399691290216, 53.3387615, -0.007541771856091728, -114.1141868},
                tolerances, new ShareOption(OptionType.PUT, ExerciseStyle.EUROPEAN, 100.0, EXPIRY).getValue(market, 0.25));
        assertValuation(new double[] {11.217220197723105, 0.47934600807488725, 0.01040409966260285, 52.0204983, -0.004663816765758, 73.4347612},
                tolerances, new ShareOption(OptionType.CALL, ExerciseStyle.EUROPEAN, 100.0, EXPIRY)
                        .getValue(new ShareMarket(100.0, curve(0.01, 0.05), 0.04, Map.of()), 0.25));
    }

    @Test
    public void testAmericanOptionLikeQuantLib() throws Exception {
        double[] tolerances = {5e-4, 1e-4, 1e-5, 0.02, 1e-5, 0.1};
        ShareMarket market = new ShareMarket(100.0, curve(0.01, 0.05), 0.0, DIVIDENDS);

        assertValuation(new double[] {13.024802734027018, 0.5622991570451532, 0.011869280820288888, 53.1136027, -0.010465720022116543, 75.8044738},
                tolerances, new ShareOption(OptionType.CALL, ExerciseStyle.AMERICAN, 100.0, EXPIRY).getValue(market, 0.25));
        assertValuation(new double[] {14.461763325535735, -0.45861316550384984, 0.012165744191300511, 53.2165753, -0.00786065777526268, -93.2791891},
                tolerances, new ShareOption(OptionType.PUT, ExerciseStyle.AMERICAN, 100.0, EXPIRY).getValue(market, 0.25));
        assertValuation(new double[] {11.73789243555854, 0.511691695599618, 0.011891080713629498, 52.7285602, -0.00565617445642097, 57.5934255},
                tolerances, new ShareOption(OptionType.CALL, ExerciseStyle.AMERICAN, 100.0, EXPIRY)
                        .getValue(new ShareMarket(100.0, curve(0.01, 0.05), 0.04, Map.of()), 0.25));
    }

    /** Without dividends and with positive rates, nobody exercises a call early. */
    @Test
    public void testAmericanCallWithoutDividends() throws Exception {
        ShareMarket market = new ShareMarket(100.0, curve(0.03, 0.03));
        double european = new ShareOption(OptionType.CALL, ExerciseStyle.EUROPEAN, 90.0, EXPIRY).getValue(market, 0.3).value();

        assertEquals(european, new ShareOption(OptionType.CALL, ExerciseStyle.AMERICAN, 90.0, EXPIRY).getValue(market, 0.3).value(), 1e-9);
    }

    @Test
    public void testImmediateExercise() throws Exception {
        ShareMarket market = new ShareMarket(100.0, curve(0.05, 0.05));
        ShareOption put = new ShareOption(OptionType.PUT, ExerciseStyle.AMERICAN, 180.0, EXPIRY);

        assertEquals(new OptionValuation(80.0, -1.0, 0.0, 0.0, 0.0, 0.0), put.getValue(market, 0.2));
        // Many volatilities lead to an immediate exercise
        assertTrue(assertThrows(ValuationException.class, () -> put.getImpliedVolatility(market, 80.0)).getMessage().contains("must be above 80.0"));

        // The last chance for the dividend: tomorrow, the price is 10 lower
        ShareMarket exTomorrow = new ShareMarket(100.0, curve(0.05, 0.05), 0.0, Map.of(TODAY.plusDays(1), 10.0));
        OptionValuation call = new ShareOption(OptionType.CALL, ExerciseStyle.AMERICAN, 50.0, TODAY.plusDays(30)).getValue(exTomorrow, 0.2);
        assertEquals(50.0, call.value(), 0.01);
        assertEquals(-10.0 + 50.0 * 0.05 * 29 / 365, call.theta(), 0.01);
    }

    @Test
    public void testImpliedVolatility() throws Exception {
        ShareMarket market = new ShareMarket(100.0, curve(0.01, 0.05), 0.0, DIVIDENDS);
        for(OptionType type : OptionType.values()) {
            for(ExerciseStyle style : ExerciseStyle.values()) {
                for(double strike : new double[] {70.0, 100.0, 150.0}) {
                    ShareOption option = new ShareOption(type, style, strike, EXPIRY);
                    assertEquals(0.25, option.getImpliedVolatility(market, option.getValue(market, 0.25).value()), 1e-8);
                }
            }
        }

        ShareOption call = new ShareOption(OptionType.CALL, ExerciseStyle.EUROPEAN, 100.0, EXPIRY);
        assertTrue(assertThrows(ValuationException.class, () -> call.getImpliedVolatility(market, 99.0)).getMessage().contains("must be below"));
        assertTrue(assertThrows(ValuationException.class, () -> call.getImpliedVolatility(market, 0.0)).getMessage().contains("must be above"));
    }

    @Test
    public void testExpiry() throws Exception {
        ShareMarket market = new ShareMarket(100.0, curve(0.03, 0.03));

        for(ExerciseStyle style : ExerciseStyle.values()) {
            assertEquals(new OptionValuation(20.0, 1.0, 0.0, 0.0, 0.0, 0.0), new ShareOption(OptionType.CALL, style, 80.0, TODAY).getValue(market, 0.2));
            // On the last day, only the payment remains
            OptionValuation tomorrow = new ShareOption(OptionType.PUT, style, 100.0, TODAY.plusDays(1)).getValue(market, 0.2);
            assertEquals(-tomorrow.value(), tomorrow.theta(), 1e-15);
            ShareOption expired = new ShareOption(OptionType.CALL, style, 80.0, TODAY.minusDays(1));
            assertEquals("The option expired on 2026-12-22", assertThrows(ValuationException.class, () -> expired.getValue(market, 0.2)).getMessage());
        }
    }

    @Test
    public void testInvalidInput() throws Exception {
        ZeroCurve curve = curve(0.03, 0.03);
        ShareOption option = new ShareOption(OptionType.CALL, ExerciseStyle.EUROPEAN, 100.0, EXPIRY);

        assertThrows(IllegalArgumentException.class, () -> new ShareOption(OptionType.CALL, ExerciseStyle.EUROPEAN, 0.0, EXPIRY));
        assertThrows(IllegalArgumentException.class, () -> new ShareMarket(-1.0, curve));
        assertThrows(IllegalArgumentException.class, () -> option.getValue(new ShareMarket(100.0, curve), 0.0));
        assertThrows(ValuationException.class, () -> option.getValue(new ShareMarket(100.0, curve, 0.0, Map.of(EXPIRY, 120.0)), 0.2));
        // Dividends of the past and after the expiry have no effect
        assertEquals(option.getValue(new ShareMarket(100.0, curve), 0.2),
                option.getValue(new ShareMarket(100.0, curve, 0.0, Map.of(TODAY, 50.0, EXPIRY.plusDays(1), 50.0)), 0.2));
    }
}
