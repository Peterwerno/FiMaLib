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
import java.util.ArrayList;
import java.util.Currency;
import org.fimalib.calc.cal.daycount.D30E_360_ISMA;
import org.fimalib.calc.cal.daycount.DAct_365;
import org.fimalib.calc.cal.daycount.DAct_Act_ICMA;
import org.fimalib.calc.cal.daycount.DaycountConvention;
import org.fimalib.calc.cal.daycount.DaycountException;
import org.fimalib.instrument.curve.Compounding;
import org.fimalib.instrument.curve.CubicSplinesInterpolator;
import org.fimalib.instrument.curve.CurveInterpolationException;
import org.fimalib.instrument.curve.LinearCurveInterpolatorExtrapolator;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/**
 * Tests the valuation of bonds with a zero curve.
 * 
 * @author Peter Werno
 */
public class BondCurveValuationTest {
    private static final LocalDate TODAY = LocalDate.of(2025, 2, 15);

    private static ZeroCurve curve(Compounding compounding, DaycountConvention convention, double... rates) throws Exception {
        ArrayList<TermRate> pillars = new ArrayList<>();
        for(int i=0; i<rates.length; i++) pillars.add(new TermRate(rates[i], TODAY, TODAY.plusYears(i + 1)));

        return new ZeroCurve(pillars, TODAY,
                new LinearCurveInterpolatorExtrapolator(convention, LinearCurveInterpolatorExtrapolator.EXTRAPOLATE_CONSTANT),
                convention, compounding);
    }

    private static FixedRateBond bond(LocalDate maturity, double coupon) {
        return new FixedRateBond(Currency.getInstance("EUR"), LocalDate.of(2020, 2, 15), maturity, coupon, 1, new D30E_360_ISMA());
    }

    @Test
    public void testDiscountFactor() throws Exception {
        ZeroCurve annual = curve(Compounding.ANNUAL, new D30E_360_ISMA(), 0.02, 0.03);
        ZeroCurve continuous = curve(Compounding.CONTINUOUS, new D30E_360_ISMA(), 0.02, 0.03);

        assertEquals(1.0, annual.getDiscountFactor(TODAY), 0.0);
        assertEquals(1.0 / (1.03 * 1.03), annual.getDiscountFactor(TODAY.plusYears(2)), 1e-14);
        assertEquals(Math.pow(1.025, -1.5), annual.getDiscountFactor(TODAY.plusMonths(18)), 1e-14);
        assertEquals(Math.exp(-0.06), continuous.getDiscountFactor(TODAY.plusYears(2)), 1e-14);
        assertThrows(DaycountException.class, () -> annual.getDiscountFactor(TODAY.minusDays(1)));
    }

    @Test
    public void testPriceWithRisingCurve() throws Exception {
        ZeroCurve curve = curve(Compounding.ANNUAL, new D30E_360_ISMA(), 0.02, 0.025, 0.03);
        double expected = 5.0 / 1.02 + 5.0 / (1.025 * 1.025) + 105.0 / (1.03 * 1.03 * 1.03);
        double withSpread = 5.0 / 1.03 + 5.0 / (1.035 * 1.035) + 105.0 / (1.04 * 1.04 * 1.04);
        FixedRateBond bond = bond(TODAY.plusYears(3), 0.05);

        assertEquals(expected, bond.getCleanPrice(TODAY, curve, 0.0), 1e-12);
        assertEquals(withSpread, bond.getCleanPrice(TODAY, curve, 0.01), 1e-12);
        assertEquals(0.01, bond.getZSpread(TODAY, curve, withSpread), 1e-13);
    }

    /**
     * With a flat curve, the price is the same as with the yield, also between
     * coupon dates and for settlement after the date of the curve.
     */
    @Test
    public void testFlatCurveMatchesYield() throws Exception {
        ZeroCurve curve = curve(Compounding.ANNUAL, new D30E_360_ISMA(), 0.03, 0.03);
        FixedRateBond bond = bond(LocalDate.of(2034, 9, 20), 0.0225);

        for(LocalDate settlement : new LocalDate[] {TODAY, TODAY.plusDays(2), LocalDate.of(2025, 11, 4)}) {
            double price = bond.getCleanPrice(settlement, 0.045);

            assertEquals(price, bond.getCleanPrice(settlement, curve, 0.015), 1e-10);
            assertEquals(0.015, bond.getZSpread(settlement, curve, price), 1e-12);
        }
    }

    @Test
    public void testZSpreadRoundTrip() throws Exception {
        ArrayList<TermRate> pillars = new ArrayList<>();
        double[] rates = {0.024, 0.021, 0.0205, 0.023, 0.027, 0.029};
        int[] years = {1, 2, 3, 5, 10, 30};
        for(int i=0; i<rates.length; i++) pillars.add(new TermRate(rates[i], TODAY, TODAY.plusYears(years[i])));

        for(Compounding compounding : Compounding.values()) {
            ZeroCurve curve = new ZeroCurve(pillars, TODAY,
                    new CubicSplinesInterpolator(new DAct_365(), LinearCurveInterpolatorExtrapolator.EXTRAPOLATE_CONSTANT),
                    new DAct_365(), compounding);

            for(double coupon : new double[] {0.0, 0.0225, 0.09}) {
                FixedRateBond bond = bond(LocalDate.of(2041, 8, 31), coupon);

                for(double spread : new double[] {-0.03, 0.0, 0.0085, 0.25, 2.0}) {
                    double price = bond.getCleanPrice(TODAY.plusDays(2), curve, spread);
                    assertEquals(spread, bond.getZSpread(TODAY.plusDays(2), curve, price), 1e-9);
                }
            }
        }
    }

    @Test
    public void testInvalidInput() throws Exception {
        ZeroCurve curve = curve(Compounding.ANNUAL, new D30E_360_ISMA(), 0.02, 0.03);
        FixedRateBond bond = bond(TODAY.plusYears(3), 0.05);

        assertThrows(DaycountException.class, () -> bond.getCleanPrice(TODAY.minusDays(1), curve, 0.0));
        assertThrows(BondException.class, () -> bond.getDirtyPrice(TODAY.plusYears(3), curve, 0.0));
        assertThrows(BondException.class, () -> bond.getDirtyPrice(TODAY, curve, -1.5));
        assertThrows(BondException.class, () -> bond.getZSpread(TODAY, curve, -10.0));

        // No rates beyond the last pillar without extrapolation
        ArrayList<TermRate> pillars = new ArrayList<>();
        pillars.add(new TermRate(0.02, TODAY, TODAY.plusYears(1)));
        ZeroCurve shortCurve = new ZeroCurve(pillars, TODAY,
                new LinearCurveInterpolatorExtrapolator(new D30E_360_ISMA(), LinearCurveInterpolatorExtrapolator.EXTRAPOLATE_NONE),
                new D30E_360_ISMA(), Compounding.ANNUAL);
        assertThrows(CurveInterpolationException.class, () -> bond.getCleanPrice(TODAY, shortCurve, 0.0));

        // Act/Act ICMA cannot measure the time of a curve
        assertThrows(DaycountException.class, () -> curve(Compounding.ANNUAL, new DAct_Act_ICMA(), 0.02).getDiscountFactor(TODAY.plusYears(1)));
    }
}
