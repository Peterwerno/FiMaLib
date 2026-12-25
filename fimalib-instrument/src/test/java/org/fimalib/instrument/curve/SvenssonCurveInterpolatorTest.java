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
package org.fimalib.instrument.curve;

import java.time.LocalDate;
import java.util.ArrayList;
import org.fimalib.calc.cal.daycount.DAct_365;
import org.fimalib.instrument.ZeroCurve;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import static org.junit.jupiter.api.Assertions.*;

/**
 * Tests the formula of Svensson with parameters and rates that were published
 * for 23 December 2026.
 * 
 * @author Peter Werno
 */
public class SvenssonCurveInterpolatorTest {
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 23);

    /** Source: ECB statistics, euro area AAA governments, rounded to 1e-12 */
    private static SvenssonCurveInterpolator ecb() throws CurveInterpolationException {
        return new SvenssonCurveInterpolator(0.016452173531, 0.010008871432, 0.019676518309, 0.065019762734,
                0.9616486052, 15.8019938344, new DAct_365());
    }

    @Test
    public void testEcb() throws Exception {
        assertEquals(0.032953301081, ecb().getRate(10.0), 2e-12);
        assertEquals(0.027929510794, ecb().getRate(0.25), 2e-12);

        // The ECB also publishes the par yield with continuous coupons. It only
        // matches if the zero rates have continuous compounding.
        int steps = 10000;
        double integral = 0.0;
        for(int i=0; i<steps; i++) {
            double time = (i + 0.5) * 10.0 / steps;
            integral += Compounding.CONTINUOUS.getDiscountFactor(ecb().getRate(time), time) * 10.0 / steps;
        }
        double last = Compounding.CONTINUOUS.getDiscountFactor(ecb().getRate(10.0), 10.0);
        assertEquals(0.032692294146, (1.0 - last) / integral, 1e-10);
    }

    /** Source: Deutsche Bundesbank, rounded to 0.01 % */
    @ParameterizedTest
    @CsvSource({"21, 0.0370", "25, 0.0376", "30, 0.0381"})
    public void testBundesbank(double term, double expected) throws Exception {
        SvenssonCurveInterpolator curve = new SvenssonCurveInterpolator(0.0408091, -0.0133646, 0.2020653, -0.2166024,
                1.64526, 1.80444, new DAct_365());

        assertEquals(expected, curve.getRate(term), 0.00005);
    }

    @Test
    public void testZeroCurve() throws Exception {
        ZeroCurve curve = new ZeroCurve(new ArrayList<>(), TODAY, ecb(), new DAct_365(), Compounding.CONTINUOUS);

        assertEquals(1.0, curve.getDiscountFactor(TODAY), 0.0);
        assertEquals(Math.exp(-10.0 * ecb().getRate(10.0)), curve.getDiscountFactor(TODAY.plusDays(3650)), 1e-14);
    }

    @Test
    public void testLimits() throws Exception {
        assertEquals(0.016452173531 + 0.010008871432, ecb().getRate(0.0), 1e-15);
        assertEquals(ecb().getRate(0.0), ecb().getRate(1e-9), 1e-10);
        assertEquals(0.016452173531, ecb().getRate(1e9), 1e-8);
        assertThrows(CurveInterpolationException.class, () -> ecb().getRate(-1.0));
        assertThrows(CurveInterpolationException.class, () -> ecb().getRate(Double.NaN));
        assertThrows(CurveInterpolationException.class, () -> new SvenssonCurveInterpolator(0.02, 0, 0, 0, 0, 1, new DAct_365()));
    }

    @Test
    public void testCompoundingInverse() {
        for(Compounding compounding : Compounding.values()) {
            for(double rate : new double[] {-0.01, 0.0, 0.04}) {
                assertEquals(rate, compounding.getRate(compounding.getDiscountFactor(rate, 2.5), 2.5), 1e-15);
            }
        }
    }
}
