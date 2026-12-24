/*
 * Copyright (C) 2023 peter.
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
import org.fimalib.calc.cal.daycount.D30_360_ISDA;
import org.fimalib.instrument.TermRate;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/**
 *
 * @author peter
 */
public class CubicSplinesInterpolatorTest {
    LocalDate tradeDate;
    double delta = 1e-12;
    
    LocalDate[] dateList = { 
        LocalDate.of(2001, 2, 1),
        LocalDate.of(2001, 6, 24),
        LocalDate.of(2000, 7, 1),
        LocalDate.of(2008, 12, 17),
        LocalDate.of(2015, 2, 1)
    };
    
    // Calculated independently as natural spline (tridiagonal system)
    double[] resultList = {
        0.02,
        0.02088234484949501,
        0.018680065359477124,
        0.02821714956776675,
        0.03246078431372549
    };
    
    public CubicSplinesInterpolatorTest() {
    }
    
    @AfterEach
    public void tearDown() {
    }

    // TODO add test methods here.
    // The methods must be annotated with annotation @Test. For example:
    //
    // @Test
    // public void hello() {}
    
    private ArrayList<TermRate> getTermRateList() {
        tradeDate = LocalDate.of(2000, 2, 1);
        TermRate rate1y = new TermRate(0.02, tradeDate, LocalDate.of(2001, 2, 1));
        TermRate rate2y = new TermRate(0.022, tradeDate, LocalDate.of(2002, 2, 1));
        TermRate rate3y = new TermRate(0.023, tradeDate, LocalDate.of(2003, 2, 1));
        TermRate rate5y = new TermRate(0.025, tradeDate, LocalDate.of(2005, 2, 1));
        TermRate rate10y = new TermRate(0.029, tradeDate, LocalDate.of(2010, 2, 1));
        
        ArrayList<TermRate> rateList = new ArrayList<>();
        
        rateList.add(rate1y);
        rateList.add(rate2y);
        rateList.add(rate3y);
        rateList.add(rate5y);
        rateList.add(rate10y);
        
        return rateList;
    }
    
    @Test
    public void testCubicSplineInterpolation() throws Exception {
        CubicSplinesInterpolator csi = new CubicSplinesInterpolator(new D30_360_ISDA(), LinearCurveInterpolatorExtrapolator.EXTRAPOLATE_LINEAR);
        
        csi.initialize(tradeDate, getTermRateList());
        
        for(int i=0; i<dateList.length; i++) {
            LocalDate date = dateList[i];
            double expResult = resultList[i];
            double result = csi.interpolate(date).getRate();
            
            System.out.println("result: " + result);
            assertEquals(expResult, result, delta, "CubicSplineInterpolator should have returned " + expResult);
        }
    }

    @Test
    public void testCurvatureAtLastPillarIsZero() throws Exception {
        CubicSplinesInterpolator csi = new CubicSplinesInterpolator(new D30_360_ISDA(), LinearCurveInterpolatorExtrapolator.EXTRAPOLATE_LINEAR);
        csi.initialize(tradeDate, getTermRateList());

        CubicSplinesInterpolator.CubePolynomial last = csi.splines.get(csi.splines.size() - 1);
        double length = new D30_360_ISDA().getNumerator(LocalDate.of(2005, 2, 1), LocalDate.of(2010, 2, 1));

        assertEquals(0.0, 6.0 * last.a * length + 2.0 * last.b, 1e-18);
    }

    @Test
    public void testExtrapolationIsContinuous() throws Exception {
        CubicSplinesInterpolator csi = new CubicSplinesInterpolator(new D30_360_ISDA(), LinearCurveInterpolatorExtrapolator.EXTRAPOLATE_LINEAR);
        csi.initialize(tradeDate, getTermRateList());

        double before = csi.interpolate(LocalDate.of(2010, 1, 31).minusDays(1)).getRate();
        double at = csi.interpolate(LocalDate.of(2010, 2, 1)).getRate();
        double after = csi.interpolate(LocalDate.of(2010, 2, 2)).getRate();

        assertEquals(0.029, at, 1e-12);
        assertEquals(at - before, after - at, 1e-9);
    }

    @Test
    public void testReinitialize() throws Exception {
        CubicSplinesInterpolator csi = new CubicSplinesInterpolator(new D30_360_ISDA(), LinearCurveInterpolatorExtrapolator.EXTRAPOLATE_CONSTANT);
        ArrayList<TermRate> shifted = new ArrayList<>();
        for(TermRate rate : getTermRateList()) shifted.add(new TermRate(rate.getRate() + 0.01, tradeDate, rate.getSettlementDate()));

        csi.initialize(tradeDate, getTermRateList());
        csi.initialize(tradeDate, shifted);

        assertEquals(resultList[1] + 0.01, csi.interpolate(dateList[1]).getRate(), delta);
    }

    @Test
    public void testTooFewPillars() {
        CubicSplinesInterpolator csi = new CubicSplinesInterpolator(new D30_360_ISDA(), LinearCurveInterpolatorExtrapolator.EXTRAPOLATE_LINEAR);
        ArrayList<TermRate> single = new ArrayList<>(getTermRateList().subList(0, 1));

        assertThrows(CurveInterpolationException.class, () -> csi.initialize(tradeDate, single));
    }
}
