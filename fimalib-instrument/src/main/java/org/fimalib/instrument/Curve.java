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
package org.fimalib.instrument;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import org.fimalib.calc.cal.daycount.DaycountException;
import org.fimalib.instrument.curve.CurveInterpolationException;
import org.fimalib.instrument.curve.CurveInterpolator;

/**
 * Curve implements the methods for a curve calculation.
 * A curve is usually based on certain pillars (e.g. spot rates for a number
 * of maturities) and allows to interpolate between these pillars.
 * 
 * @author Peter Werno
 */
public class Curve extends Instrument {
    ArrayList<TermRate> pillars;
    LocalDate tradeDate;
    CurveInterpolator interpolator;
    
    public Curve(ArrayList<TermRate> pillars, LocalDate tradeDate, CurveInterpolator interpolator) throws CurveInterpolationException, DaycountException {
        this.pillars = pillars;
        this.tradeDate = tradeDate;
        this.interpolator = interpolator;
        
        interpolator.initialize(tradeDate, pillars);
    }
    
    public LocalDate getTradeDate() {
        return tradeDate;
    }

    /**
     * Returns the rates that define the curve. Curves with a formula have none.
     * 
     * @return the rates (List of TermRate)
     */
    public List<TermRate> getPillars() {
        return List.copyOf(this.pillars);
    }

    public Rate interpolateRate(LocalDate forwardDate) throws CurveInterpolationException, DaycountException {
        return interpolator.interpolate(forwardDate);
    }
}
