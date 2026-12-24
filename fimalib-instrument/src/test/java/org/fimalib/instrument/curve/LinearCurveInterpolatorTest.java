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

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

import java.time.LocalDate;
import java.util.ArrayList;
import org.fimalib.calc.cal.daycount.D30_360_ISDA;
import org.fimalib.instrument.Curve;
import org.fimalib.instrument.TermRate;
import org.fimalib.instrument.curve.LinearCurveInterpolator;

/**
 *
 * @author peter
 */
public class LinearCurveInterpolatorTest {
    LocalDate tradeDate;
    double delta = 0.000001;
    
    LocalDate[] dateList = { 
        LocalDate.of(2001, 2, 1),
        LocalDate.of(2001, 6, 24),
        LocalDate.of(2000, 7, 1),
        LocalDate.of(2008, 12, 17),
        LocalDate.of(2015, 2, 1)
    };
    
    double[] resultList = {
        0.02,
        0.020794444444444444,
        0.02,
        0.028102222222222224,
        0.029
    };
    
    public LinearCurveInterpolatorTest() {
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
    public void testLinearCurveInterpolation() throws Exception {
        LinearCurveInterpolator lci = new LinearCurveInterpolator(new D30_360_ISDA());
        
        lci.initialize(tradeDate, getTermRateList());
        
        for(int i=0; i<dateList.length; i++) {
            LocalDate date = dateList[i];
            double expResult = resultList[i];
            double result = lci.interpolate(date).getRate();
            assertEquals(expResult, result, delta, "LinearCurveInterpolator should have returned " + expResult);
        }
    }

    @Test
    public void testExtrapolation() throws Exception {
        // Pillars in descending order
        ArrayList<TermRate> pillars = getTermRateList();
        java.util.Collections.reverse(pillars);

        LinearCurveInterpolatorExtrapolator linear = new LinearCurveInterpolatorExtrapolator(new D30_360_ISDA(), LinearCurveInterpolatorExtrapolator.EXTRAPOLATE_LINEAR);
        linear.initialize(tradeDate, pillars);

        // Slope of the first year 0.002 and of the last five years 0.004 / 5
        assertEquals(0.018, linear.interpolate(LocalDate.of(2000, 2, 1)).getRate(), delta);
        assertEquals(0.033, linear.interpolate(LocalDate.of(2015, 2, 1)).getRate(), delta);

        LinearCurveInterpolatorExtrapolator none = new LinearCurveInterpolatorExtrapolator(new D30_360_ISDA(), LinearCurveInterpolatorExtrapolator.EXTRAPOLATE_NONE);
        none.initialize(tradeDate, pillars);

        assertThrows(CurveInterpolationException.class, () -> none.interpolate(LocalDate.of(2000, 2, 1)));
        assertThrows(CurveInterpolationException.class, () -> none.interpolate(LocalDate.of(2015, 2, 1)));
    }

    @Test
    public void testCurve() throws Exception {
        Curve curve = new Curve(getTermRateList(), tradeDate, new LinearCurveInterpolator(new D30_360_ISDA()));

        assertEquals(0.021, curve.interpolateRate(LocalDate.of(2001, 8, 1)).getRate(), delta);
    }
}
