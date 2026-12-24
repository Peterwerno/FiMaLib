/*
 * Copyright (C) 2024 peter.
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
package org.fimalib.calc;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/**
 * This unit test tests various methods of the Double class
 * 
 * @author Peter Werno
 */
public class DoubleTest {
    public static final double delta = 0.000001;
    
    public DoubleTest() {
    }
    
    double[] testValues = {
        26.5, 13.123, 7, 0, -55, 123456789.1, -0.00001, Math.PI, Math.E
    };
    
    /* =======================================================================
    * Testing Access, constructor and comparison methods
    * ========================================================================
    */
    
    @Test
    public void testConstructor() {
        for(int i=0; i<testValues.length; i++) {
            try {
                Double db = new Double(testValues[i]);
                
                assertEquals(db.getValue(), testValues[i], delta, "Values should be identical");
            }
            catch (Exception ex) {
                assertTrue(false, "There should not be an exception");
            }
        }
    }
    
    @Test
    public void testEquals() {
        for(int i=0; i<testValues.length; i++) {
            for(int j=0; j<testValues.length; j++) {
                try {
                    Double db = new Double(testValues[i]);
                    Double db2 = new Double(testValues[j]);
                    
                    if(testValues[i] == testValues[j])
                        assertTrue(db.equals(db2), "Method .equals should return true");
                    else
                        assertFalse(db.equals(db2), "Method .equals should return false");
                }
                catch (Exception ex) {
                    assertTrue(false, "There should not be an exception");
                }
            }
        }
    }
    
    @Test
    public void testCompare() {
        for(int i=0; i<testValues.length; i++) {
            for(int j=0; j<testValues.length; j++) {
                try {
                    Double db = new Double(testValues[i]);
                    Double db2 = new Double(testValues[j]);
                    
                    int compare = db.compareTo(db2);
                    
                    if(testValues[i] < testValues[j])
                        assertEquals(-1, compare, "Method .compareTo should return -1");
                    else if(testValues[i] > testValues[j])
                        assertEquals(1, compare, "Method .compareTo should return +1");
                    else
                        assertEquals(0, compare, "Method .compareTo should return 0");
                }
                catch (Exception ex) {
                    assertTrue(false, "There should not be an exception");
                }
            }
        }
    }
    
    /* =======================================================================
    * Testing basic arithmetic functions
    * ========================================================================
    */
    
    @Test
    public void testAdd() {
        for(int i=0; i<testValues.length; i++) {
            for(int j=0; j<testValues.length; j++) {
                try {
                    Double db = new Double(testValues[i]);
                    Double db2 = new Double(testValues[j]);
                    
                    assertEquals(testValues[i] + testValues[j], db.add(db2).getValue(), delta, "Result of add operation is incorrect");
                    
                }
                catch (Exception ex) {
                    assertTrue(false, "There should not be an exception");
                }
            }
        }
    }
    
    @Test
    public void testSub() {
        for(int i=0; i<testValues.length; i++) {
            for(int j=0; j<testValues.length; j++) {
                try {
                    Double db = new Double(testValues[i]);
                    Double db2 = new Double(testValues[j]);
                    
                    assertEquals(testValues[i] - testValues[j], db.sub(db2).getValue(), delta, "Result of sub operation is incorrect");
                    
                }
                catch (Exception ex) {
                    assertTrue(false, "There should not be an exception");
                }
            }
        }
    }
    
    @Test
    public void testMul() {
        for(int i=0; i<testValues.length; i++) {
            for(int j=0; j<testValues.length; j++) {
                try {
                    Double db = new Double(testValues[i]);
                    Double db2 = new Double(testValues[j]);
                    
                    assertEquals(testValues[i] * testValues[j], db.mul(db2).getValue(), delta, "Result of mul operation is incorrect (" + testValues[i] + "*" + testValues[j] + ")");
                    
                }
                catch (Exception ex) {
                    assertTrue(false, "There should not be an exception");
                }
            }
        }
    }

    @Test
    public void testDiv() {
        for(int i=0; i<testValues.length; i++) {
            for(int j=0; j<testValues.length; j++) {
                try {
                    Double db = new Double(testValues[i]);
                    Double db2 = new Double(testValues[j]);
                    
                    if(testValues[j] != 0.0) 
                        assertEquals(testValues[i] / testValues[j], db.div(db2).getValue(), delta, "Result of div operation is incorrect");
                    else {
                        try {
                            db.div(db2);
                            assertTrue(false, "There should be an exception");
                        }
                        catch (FiMaLibDivisionByZeroException ex) {
                            // It would be ok to be here
                        }
                    }
                }
                catch (FiMaLibDivisionByZeroException ex) {
                    assertTrue(false, "There should not be an exception");
                }
            }
        }
    }

    @Test
    public void testPow() {
        for(int i=0; i<testValues.length; i++) {
            for(int j=0; j<testValues.length; j++) {
                try {
                    Double db = new Double(testValues[i]);
                    Double db2 = new Double(testValues[j]);
                    double result = Math.pow(testValues[i], testValues[j]);
                    
                    assertEquals(result, db.pow(db2).getValue(), delta, "Result of pow operation is incorrect (" + testValues[i] + "^" + testValues[j] + ")");
                    
                }
                catch (Exception ex) {
                    assertTrue(false, "There should not be an exception");
                }
            }
        }
    }

    /* =======================================================================
    * Testing non-trigonometric functions
    * ========================================================================
    */
    
    @Test
    public void testAbs() {
        for(int i=0; i<testValues.length; i++) {
            try {
                Double db = new Double(testValues[i]);
                double result = Math.abs(testValues[i]);
                
                assertEquals(result, db.abs().getValue(), delta, "Values should be identical");
            }
            catch (Exception ex) {
                assertTrue(false, "There should not be an exception");
            }
        }
    }
    
    @Test
    public void testSgn() {
        for(int i=0; i<testValues.length; i++) {
            try {
                Double db = new Double(testValues[i]);
                double result = Math.signum(testValues[i]);
                
                assertEquals(result, db.sgn().getValue(), delta, "Values should be identical");
            }
            catch (Exception ex) {
                assertTrue(false, "There should not be an exception");
            }
        }
    }
    
    @Test
    public void testSqrt() {
        for(int i=0; i<testValues.length; i++) {
            try {
                Double db = new Double(testValues[i]);
                double result = Math.sqrt(testValues[i]);
                
                if(java.lang.Double.isNaN(result))
                    assertTrue(java.lang.Double.isNaN(db.sqrt().getValue()), "Value should be NaN");
                else
                    assertEquals(result, db.sqrt().getValue(), delta, "Values should be identical");
            }
            catch (FiMaLibUndefinedException ex) {
                assertTrue(testValues[i] < 0.0, "There should not be an exception");
            }
        }
    }
    
    @Test
    public void testExp() {
        for(int i=0; i<testValues.length; i++) {
            try {
                Double db = new Double(testValues[i]);
                double result = Math.exp(testValues[i]);
                
                if(java.lang.Double.isNaN(result))
                    assertTrue(java.lang.Double.isNaN(db.exp().getValue()), "Value should be NaN");
                else
                    assertEquals(result, db.exp().getValue(), delta, "Values should be identical");
            }
            catch (Exception ex) {
                assertTrue(false, "There should not be an exception");
            }
        }
    }
    
    @Test
    public void testLn() {
        for(int i=0; i<testValues.length; i++) {
            try {
                Double db = new Double(testValues[i]);
                double result = Math.log(testValues[i]);
                
                if(java.lang.Double.isNaN(result))
                    assertTrue(java.lang.Double.isNaN(db.ln().getValue()), "Value should be NaN");
                else
                    assertEquals(result, db.ln().getValue(), delta, "Values should be identical");
            }
            catch (FiMaLibUndefinedException ex) {
                assertTrue(testValues[i] <= 0.0, "There should not be an exception " + testValues[i]);
            }
        }
    }
    
    @Test
    public void testLog() {
        for(int i=0; i<testValues.length; i++) {
            try {
                Double db = new Double(testValues[i]);
                double result = Math.log10(testValues[i]);
                
                if(java.lang.Double.isNaN(result))
                    assertTrue(java.lang.Double.isNaN(db.log().getValue()), "Value should be NaN");
                else
                    assertEquals(result, db.log().getValue(), delta, "Values should be identical");
            }
            catch (FiMaLibUndefinedException ex) {
                assertTrue(testValues[i] <= 0.0, "There should not be an exception");
            }
        }
    }
    
    /* =======================================================================
    * Testing trigonometric functions
    * ========================================================================
    */
    
    
    @Test
    public void testSin() {
        for(int i=0; i<testValues.length; i++) {
            try {
                Double db = new Double(testValues[i]);
                double result = Math.sin(testValues[i]);
                
                if(java.lang.Double.isNaN(result))
                    assertTrue(java.lang.Double.isNaN(db.sin().getValue()), "Value should be NaN");
                else
                    assertEquals(result, db.sin().getValue(), delta, "Values should be identical");
            }
            catch (Exception ex) {
                assertTrue(false, "There should not be an exception");
            }
        }
    }
    
    @Test
    public void testCos() {
        for(int i=0; i<testValues.length; i++) {
            try {
                Double db = new Double(testValues[i]);
                double result = Math.cos(testValues[i]);
                
                if(java.lang.Double.isNaN(result))
                    assertTrue(java.lang.Double.isNaN(db.cos().getValue()), "Value should be NaN");
                else
                    assertEquals(result, db.cos().getValue(), delta, "Values should be identical");
            }
            catch (Exception ex) {
                assertTrue(false, "There should not be an exception");
            }
        }
    }
    
    @Test
    public void testTan() {
        for(int i=0; i<testValues.length; i++) {
            try {
                Double db = new Double(testValues[i]);
                double result = Math.tan(testValues[i]);
                
                if(java.lang.Double.isNaN(result))
                    assertTrue(java.lang.Double.isNaN(db.tan().getValue()), "Value should be NaN");
                else
                    assertEquals(result, db.tan().getValue(), delta, "Values should be identical");
            }
            catch (Exception ex) {
                assertTrue(false, "There should not be an exception");
            }
        }
    }
    
}
