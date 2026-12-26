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

/**
 * The standard normal distribution.
 * 
 * @author Peter Werno
 */
final class NormalDistribution {
    private static final double SQRT_TWO_PI = Math.sqrt(2.0 * Math.PI);

    private static final double[] NUMERATOR = {3.52624965998911e-2, 0.700383064443688, 6.37396220353165, 33.912866078383,
        112.079291497871, 221.213596169931, 220.206867912376};
    private static final double[] DENOMINATOR = {8.83883476483184e-2, 1.75566716318264, 16.064177579207, 86.7807322029461,
        296.564248779674, 637.333633378831, 793.826512519948, 440.413735824752};

    private NormalDistribution() {
    }

    static double getDensity(double x) {
        return Math.exp(-0.5 * x * x) / SQRT_TWO_PI;
    }

    /**
     * Returns the probability of a value up to x, with the algorithm of Hart as
     * published by G. West, "Better approximations to cumulative normal
     * functions" (2005). The error is below 1e-14.
     */
    static double getProbability(double x) {
        double distance = Math.abs(x);
        double tail;
        if(distance > 37.0) {
            tail = 0.0;
        }
        else if(distance < 7.07106781186547) {
            tail = Math.exp(-0.5 * distance * distance) * evaluate(NUMERATOR, distance) / evaluate(DENOMINATOR, distance);
        }
        else {
            double fraction = distance + 0.65;
            for(int i=4; i>0; i--) fraction = distance + i / fraction;
            tail = getDensity(distance) / fraction;
        }

        return x > 0.0 ? 1.0 - tail : tail;
    }

    private static double evaluate(double[] coefficients, double x) {
        double value = 0.0;
        for(double coefficient : coefficients) value = value * x + coefficient;
        return value;
    }
}
