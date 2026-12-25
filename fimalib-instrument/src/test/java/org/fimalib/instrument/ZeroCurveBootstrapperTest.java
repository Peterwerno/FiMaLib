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
import java.util.List;
import org.fimalib.calc.cal.daycount.D30E_360_ISMA;
import org.fimalib.calc.cal.daycount.DAct_360;
import org.fimalib.calc.cal.daycount.DAct_365;
import org.fimalib.calc.cal.daycount.DAct_Act_ICMA;
import org.fimalib.calc.cal.daycount.DaycountConvention;
import org.fimalib.instrument.curve.Compounding;
import org.fimalib.instrument.curve.CubicSplinesInterpolator;
import org.fimalib.instrument.curve.CurveInterpolationException;
import org.fimalib.instrument.curve.CurveInterpolator;
import org.fimalib.instrument.curve.LinearCurveInterpolatorExtrapolator;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/**
 * Tests the derivation of zero curves from par rates.
 * 
 * @author Peter Werno
 */
public class ZeroCurveBootstrapperTest {
    private static final LocalDate TODAY = LocalDate.of(2025, 2, 14);

    // Terms in months of the par yield curve of the US Treasury, typical rates
    private static final int[] MONTHS = {1, 2, 3, 4, 6, 12, 24, 36, 60, 84, 120, 240, 360};
    private static final double[] RATES = {0.0437, 0.0436, 0.0434, 0.0434, 0.0431, 0.0423, 0.0426, 0.0426, 0.0433, 0.0440, 0.0447, 0.0475, 0.0469};

    private static CurveInterpolator linear() {
        return new LinearCurveInterpolatorExtrapolator(new DAct_365(), LinearCurveInterpolatorExtrapolator.EXTRAPOLATE_CONSTANT);
    }

    private static CurveInterpolator splines() {
        return new CubicSplinesInterpolator(new DAct_365(), LinearCurveInterpolatorExtrapolator.EXTRAPOLATE_CONSTANT);
    }

    private static List<TermRate> parRates(LocalDate tradeDate, double shift) {
        List<TermRate> rates = new ArrayList<>();
        for(int i=0; i<MONTHS.length; i++) rates.add(new TermRate(RATES[i] + shift, tradeDate, tradeDate.plusMonths(MONTHS[i])));
        return rates;
    }

    /**
     * With a par rate for every coupon date, the discount factors follow
     * directly from the shorter ones.
     */
    @Test
    public void testAnnualRates() throws Exception {
        ZeroCurve curve = new ZeroCurveBootstrapper(TODAY, linear(), new D30E_360_ISMA(), Compounding.ANNUAL)
                .addParRate(TODAY.plusYears(3), 0.03, 1, new D30E_360_ISMA())
                .addParRate(TODAY.plusYears(1), 0.02, 1, new D30E_360_ISMA())
                .addParRate(TODAY.plusYears(2), 0.025, 1, new D30E_360_ISMA())
                .build();

        double first = 1.0 / 1.02;
        double second = (1.0 - 0.025 * first) / 1.025;
        double third = (1.0 - 0.03 * (first + second)) / 1.03;

        assertEquals(first, curve.getDiscountFactor(TODAY.plusYears(1)), 1e-12);
        assertEquals(second, curve.getDiscountFactor(TODAY.plusYears(2)), 1e-12);
        assertEquals(third, curve.getDiscountFactor(TODAY.plusYears(3)), 1e-12);
        assertEquals(0.02, curve.interpolateRate(TODAY.plusYears(1)).getRate(), 1e-12);
    }

    /**
     * Bonds with the par rate as their coupon must be worth 100, also if there
     * are coupon dates between the maturities. The trade dates include the end
     * of a month and a leap day.
     */
    @Test
    public void testParBondsAreWorth100() throws Exception {
        LocalDate[] tradeDates = {TODAY, LocalDate.of(2025, 8, 29), LocalDate.of(2025, 8, 31), LocalDate.of(2024, 2, 29)};
        DaycountConvention[] conventions = {new DAct_Act_ICMA(), new D30E_360_ISMA()};

        for(LocalDate tradeDate : tradeDates) {
            for(CurveInterpolator interpolator : new CurveInterpolator[] {linear(), splines()}) {
                for(Compounding compounding : Compounding.values()) {
                    for(DaycountConvention convention : conventions) {
                        for(int frequency : new int[] {1, 2, 4}) {
                            List<TermRate> rates = parRates(tradeDate, 0.0);
                            ZeroCurve curve = new ZeroCurveBootstrapper(tradeDate, interpolator, new DAct_365(), compounding)
                                    .addParRates(rates, frequency, convention).build();

                            for(TermRate rate : rates) {
                                FixedRateBond bond = new FixedRateBond(Currency.getInstance("USD"), tradeDate, rate.getSettlementDate(),
                                        rate.getRate(), frequency, convention, tradeDate.getDayOfMonth() == tradeDate.lengthOfMonth());
                                assertEquals(100.0, bond.getDirtyPrice(tradeDate, curve, 0.0), 1e-9, tradeDate + " " + rate.getSettlementDate());
                            }
                        }
                    }
                }
            }
        }
    }

    @Test
    public void testFlatCurve() throws Exception {
        ZeroCurveBootstrapper bootstrapper = new ZeroCurveBootstrapper(TODAY, linear(), new D30E_360_ISMA(), Compounding.ANNUAL);
        for(int months : new int[] {6, 12, 60, 360}) bootstrapper.addParRate(TODAY.plusMonths(months), 0.04, 2, new D30E_360_ISMA());

        // 2% per half year
        assertEquals(1.02 * 1.02 - 1.0, bootstrapper.build().interpolateRate(TODAY.plusMonths(180)).getRate(), 1e-12);
    }

    @Test
    public void testNegativeRates() throws Exception {
        List<TermRate> rates = parRates(TODAY, -0.05);
        ZeroCurve curve = new ZeroCurveBootstrapper(TODAY, linear(), new DAct_365(), Compounding.CONTINUOUS)
                .addParRates(rates, 1, new DAct_Act_ICMA()).build();

        assertTrue(curve.getDiscountFactor(TODAY.plusYears(5)) > 1.0);
        assertEquals(-0.0077, (1.0 - curve.getDiscountFactor(TODAY.plusYears(1))) / curve.getDiscountFactor(TODAY.plusYears(1)), 1e-12);
    }

    /**
     * Money market rates and swap rates with their own conventions.
     */
    @Test
    public void testMixedConventions() throws Exception {
        LocalDate halfYear = TODAY.plusMonths(6);
        ZeroCurve curve = new ZeroCurveBootstrapper(TODAY, linear(), new DAct_365(), Compounding.CONTINUOUS)
                .addParRate(halfYear, 0.025, 1, new DAct_360())
                .addParRate(TODAY.plusYears(1), 0.023, 1, new D30E_360_ISMA())
                .addParRate(TODAY.plusYears(2), 0.022, 1, new D30E_360_ISMA())
                .build();

        assertEquals(1.0 / (1.0 + 0.025 * 181 / 360), curve.getDiscountFactor(halfYear), 1e-12);
        assertEquals(1.0 / 1.023, curve.getDiscountFactor(TODAY.plusYears(1)), 1e-12);
    }

    @Test
    public void testInvalidInput() throws Exception {
        DaycountConvention convention = new DAct_Act_ICMA();
        ZeroCurveBootstrapper bootstrapper = new ZeroCurveBootstrapper(TODAY, linear(), new DAct_365(), Compounding.ANNUAL);

        assertThrows(CurveInterpolationException.class, bootstrapper::build);
        assertThrows(IllegalArgumentException.class, () -> bootstrapper.addParRate(TODAY, 0.02, 1, convention));
        assertThrows(IllegalArgumentException.class, () -> bootstrapper.addParRate(TODAY.plusYears(1), Double.NaN, 1, convention));
        bootstrapper.addParRate(TODAY.plusYears(1), 0.02, 1, convention);
        assertThrows(IllegalArgumentException.class, () -> bootstrapper.addParRate(TODAY.plusYears(1), 0.03, 1, convention));

        // The first coupon alone would be worth more than 100
        bootstrapper.addParRate(TODAY.plusYears(2), 1.5, 1, convention);
        assertThrows(CurveInterpolationException.class, bootstrapper::build);

        // Coupons before the shortest maturity need extrapolation
        ZeroCurveBootstrapper none = new ZeroCurveBootstrapper(TODAY,
                new LinearCurveInterpolatorExtrapolator(new DAct_365(), LinearCurveInterpolatorExtrapolator.EXTRAPOLATE_NONE), new DAct_365(), Compounding.ANNUAL)
                .addParRate(TODAY.plusYears(2), 0.02, 1, convention);
        assertThrows(CurveInterpolationException.class, none::build);
    }
}
