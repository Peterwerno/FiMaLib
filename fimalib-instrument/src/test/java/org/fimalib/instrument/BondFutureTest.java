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
import org.fimalib.calc.cal.daycount.DAct_365;
import org.fimalib.calc.cal.daycount.DAct_Act_ICMA;
import org.fimalib.instrument.curve.Compounding;
import org.fimalib.instrument.curve.LinearCurveInterpolatorExtrapolator;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/**
 * Tests bond futures with published examples.
 * 
 * @author Peter Werno
 */
public class BondFutureTest {
    private static final BondFuture BUND_2004 = new BondFuture(LocalDate.of(2004, 9, 10), 0.06, ConversionFactorMethod.EUREX_ANNUAL);
    private static final BondFuture BUND_2009 = new BondFuture(LocalDate.of(2009, 9, 10), 0.06, ConversionFactorMethod.EUREX_ANNUAL);

    /** 3.75% January 2019, whose first coupon was paid after more than a year */
    private static final FixedRateBond LONG_FIRST_COUPON = bund(0.0375, LocalDate.of(2008, 11, 14), LocalDate.of(2010, 1, 4), LocalDate.of(2019, 1, 4));

    private static FixedRateBond bund(double coupon, LocalDate interestStart, LocalDate firstPayment, LocalDate maturity) {
        return new FixedRateBond(Currency.getInstance("EUR"), interestStart, firstPayment, null, maturity, coupon, 1, new DAct_Act_ICMA(), false);
    }

    private static FixedRateBond bund(double coupon, LocalDate maturity) {
        return new FixedRateBond(Currency.getInstance("EUR"), maturity.minusYears(10), maturity, coupon, 1, new DAct_Act_ICMA());
    }

    private static FixedRateBond treasury(double coupon, int years, LocalDate maturity) {
        return new FixedRateBond(Currency.getInstance("USD"), maturity.minusYears(years), maturity, coupon, 2, new DAct_Act_ICMA(), true);
    }

    /**
     * Factors from the Eurex brochure "Fixed Income Trading Strategies" (2004) and
     * from the documentation of MATLAB (2009).
     */
    @Test
    public void testEurexFactors() throws Exception {
        assertEquals(0.849220, BUND_2004.getConversionFactor(bund(0.0375, LocalDate.of(2013, 7, 4))), 1e-9);
        assertEquals(0.877404, BUND_2004.getConversionFactor(bund(0.0425, LocalDate.of(2003, 10, 31), LocalDate.of(2005, 1, 4), LocalDate.of(2014, 1, 4))), 1e-9);
        assertEquals(0.872591, BUND_2004.getConversionFactor(bund(0.0425, LocalDate.of(2004, 5, 28), LocalDate.of(2005, 7, 4), LocalDate.of(2014, 7, 4))), 1e-9);
        assertEquals(0.882668, BUND_2009.getConversionFactor(bund(0.0425, LocalDate.of(2018, 7, 4))), 1e-9);
        assertEquals(0.842556, BUND_2009.getConversionFactor(LONG_FIRST_COUPON), 1e-9);
        assertEquals(0.818193, BUND_2009.getConversionFactor(bund(0.035, LocalDate.of(2009, 5, 22), LocalDate.of(2010, 7, 4), LocalDate.of(2019, 7, 4))), 1e-9);
    }

    /**
     * Without a coupon, the factor is the discount factor with 6%.
     */
    @Test
    public void testEurexFactorWithoutCoupon() throws Exception {
        LocalDate maturity = LocalDate.of(2018, 9, 10);
        assertEquals(Math.pow(1.06, -9), BUND_2009.getConversionFactor(bund(0.0, maturity)), 5.1e-7);
        assertEquals(1.0, BUND_2009.getConversionFactor(bund(0.06, maturity)), 1e-9);
    }

    /**
     * Factors that CBOT published for December 2008.
     */
    @Test
    public void testCbotFactors() throws Exception {
        LocalDate delivery = LocalDate.of(2008, 12, 31);
        BondFuture quarters = new BondFuture(delivery, 0.06, ConversionFactorMethod.CBOT_QUARTERS);
        BondFuture months = new BondFuture(delivery, 0.06, ConversionFactorMethod.CBOT_MONTHS);

        assertEquals(0.8357, quarters.getConversionFactor(treasury(0.0375, 10, LocalDate.of(2018, 11, 15))), 1e-9);
        assertEquals(0.7943, quarters.getConversionFactor(treasury(0.045, 30, LocalDate.of(2038, 5, 15))), 1e-9);
        assertEquals(0.8653, months.getConversionFactor(treasury(0.0275, 5, LocalDate.of(2013, 10, 31))), 1e-9);
        assertEquals(0.9229, months.getConversionFactor(treasury(0.015, 2, LocalDate.of(2010, 10, 31))), 1e-9);

        // CME Group, "Treasury Futures Basis Spreads": factor for September 2016
        BondFuture september = new BondFuture(LocalDate.of(2016, 9, 30), 0.06, ConversionFactorMethod.CBOT_QUARTERS);
        assertEquals(0.6928, september.getConversionFactor(treasury(0.01625, 10, LocalDate.of(2026, 2, 15))), 1e-9);

        assertThrows(BondException.class, () -> quarters.getConversionFactor(bund(0.04, LocalDate.of(2018, 7, 4))));
        assertThrows(BondException.class, () -> months.getConversionFactor(treasury(0.015, 2, LocalDate.of(2008, 11, 30))));
    }

    /**
     * Example from CME Group, "Treasury Futures Basis Spreads". The published
     * carry is 0.2588755 points.
     */
    @Test
    public void testBasisLikeCme() throws Exception {
        BondFuture future = new BondFuture(LocalDate.of(2016, 9, 30), 0.06, ConversionFactorMethod.CBOT_QUARTERS);
        DeliverableBond bond = new DeliverableBond(treasury(0.01625, 10, LocalDate.of(2026, 2, 15)), 102.1171875);
        LocalDate settlement = LocalDate.of(2016, 7, 8);
        double price = 147.015625;

        assertEquals(0.2647625, future.getGrossBasis(bond, price), 1e-7);
        // CME does not reduce the financing by the coupon of 15 August, which makes 0.0005
        assertEquals(0.005887, future.getNetBasis(bond, settlement, price, 0.00475), 1e-3);
    }

    /**
     * Example from the Eurex brochure "Fixed Income Trading Strategies".
     */
    @Test
    public void testFairPriceLikeEurex() throws Exception {
        DeliverableBond bond = new DeliverableBond(bund(0.0375, LocalDate.of(2013, 7, 4)), 96.30);
        LocalDate settlement = LocalDate.of(2004, 8, 25);

        assertEquals(113.31, BUND_2004.getFairPrice(bond, settlement, 0.021), 0.005);
        assertEquals(0.021, BUND_2004.getImpliedRepoRate(bond, settlement, BUND_2004.getFairPrice(bond, settlement, 0.021)), 1e-12);
    }

    /**
     * Example from the documentation of MATLAB. All bonds pay a coupon or accrue
     * a long first coupon before delivery.
     */
    @Test
    public void testCheapestToDeliver() throws Exception {
        LocalDate settlement = LocalDate.of(2009, 6, 9);
        DeliverableBond first = new DeliverableBond(bund(0.0425, LocalDate.of(2018, 7, 4)), 105.00);
        DeliverableBond second = new DeliverableBond(LONG_FIRST_COUPON, 100.89);
        double price = 118.54;

        assertEquals(0.0261, BUND_2009.getImpliedRepoRate(first, settlement, price), 5.1e-5);
        assertEquals(-0.0022, BUND_2009.getImpliedRepoRate(second, settlement, price), 5.1e-5);
        assertSame(first, BUND_2009.getCheapestToDeliver(List.of(second, first), settlement, price));
        assertEquals(118.0126, BUND_2009.getFairPrice(first, settlement, 0.0091), 5.1e-5);
        assertEquals(BUND_2009.getFairPrice(first, settlement, 0.0091), BUND_2009.getFairPrice(List.of(second, first), settlement, 0.0091));

        assertEquals(0.0, BUND_2009.getNetBasis(first, settlement, BUND_2009.getFairPrice(first, settlement, 0.01), 0.01), 1e-12);
        assertThrows(BondException.class, () -> BUND_2009.getCheapestToDeliver(List.of(), settlement, price));
        assertThrows(BondException.class, () -> BUND_2009.getImpliedRepoRate(first, LocalDate.of(2009, 9, 10), price));
    }

    @Test
    public void testFairPriceWithCurve() throws Exception {
        LocalDate today = LocalDate.of(2009, 6, 9);
        ZeroCurve curve = new ZeroCurve(new ArrayList<>(List.of(new TermRate(0.035, today, today.plusYears(10)))), today,
                new LinearCurveInterpolatorExtrapolator(new DAct_365(), LinearCurveInterpolatorExtrapolator.EXTRAPOLATE_CONSTANT), new DAct_365(), Compounding.CONTINUOUS);
        FixedRateBond bond = bund(0.0425, LocalDate.of(2019, 6, 9));

        // The repo rate of the curve gives the same price
        double repoRate = (1.0 / curve.getDiscountFactor(BUND_2009.getDeliveryDate()) - 1.0) * 360 / 93;
        double price = bond.getCleanPrice(today, curve, 0.0);
        assertEquals(BUND_2009.getFairPrice(new DeliverableBond(bond, price), today, repoRate), BUND_2009.getFairPrice(bond, curve, 0.0), 1e-10);
    }
}
