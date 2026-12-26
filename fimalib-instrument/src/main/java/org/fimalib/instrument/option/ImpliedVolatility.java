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

import org.fimalib.calc.cal.daycount.DaycountException;
import org.fimalib.instrument.ValuationException;
import org.fimalib.instrument.curve.CurveInterpolationException;

/**
 * Finds the volatility with which an option has a given price.
 * 
 * @author Peter Werno
 */
public final class ImpliedVolatility {
    private static final double ACCURACY = 1e-11;
    private static final int MAX_ITERATIONS = 200;

    /** The value of an option, which must not fall if the volatility rises. */
    public interface Valuation {
        double getValue(double volatility) throws DaycountException, CurveInterpolationException, ValuationException;
    }

    private ImpliedVolatility() {
    }

    /**
     * Returns the volatility for a price.
     * 
     * @param price (double) the price
     * @param min (double) the lowest volatility
     * @param max (double) the highest volatility
     * @param valuation (Valuation) the value of the option for a volatility
     * @return the volatility (double)
     * @throws DaycountException if the days cannot be calculated
     * @throws CurveInterpolationException if a curve has no rate for a date
     * @throws ValuationException if no volatility in this range gives the price
     */
    public static double find(double price, double min, double max, Valuation valuation) throws DaycountException, CurveInterpolationException, ValuationException {
        if(!Double.isFinite(price)) throw new ValuationException("Invalid price of an option: " + price);

        double low = min;
        double lowError = valuation.getValue(low) - price;
        // Without any time value, every low volatility would fit
        if(lowError >= -1e-13 * Math.abs(price)) {
            throw new ValuationException("No volatility for the price " + price + ", it must be above " + (lowError + price));
        }

        double high = low;
        double highError = lowError;
        while(highError < 0.0) {
            if(high >= max) throw new ValuationException("No volatility for the price " + price + ", it must be below " + (highError + price));
            low = high;
            lowError = highError;
            high = Math.min(high * 4.0, max);
            highError = valuation.getValue(high) - price;
        }

        // Regula falsi, with a bisection whenever it is too slow
        double lastWidth = high - low;
        boolean bisect = false;
        for(int i=0; i<MAX_ITERATIONS; i++) {
            if((high - low <= ACCURACY * high) || (highError == 0.0)) return high;

            double middle = bisect ? 0.5 * (low + high) : low - lowError * (high - low) / (highError - lowError);
            // Stay inside, so that both ends move towards the result
            double margin = 0.25 * ACCURACY * high;
            middle = Math.min(Math.max(middle, low + margin), high - margin);
            double error = valuation.getValue(middle) - price;
            if(error < 0.0) {
                low = middle;
                lowError = error;
            }
            else {
                high = middle;
                highError = error;
            }
            bisect = !bisect && (high - low > 0.5 * lastWidth);
            lastWidth = high - low;
        }

        return 0.5 * (low + high);
    }
}
