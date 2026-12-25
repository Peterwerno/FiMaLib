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

/**
 * Defines how a zero rate is turned into a discount factor.
 * 
 * @author Peter Werno
 */
public enum Compounding {
    /** Discount factor (1 + rate) ^ -time */
    ANNUAL {
        @Override
        public double getDiscountFactor(double rate, double time) {
            // Whole years would otherwise give a number for rates below -100%
            return rate > -1.0 ? Math.pow(1.0 + rate, -time) : Double.NaN;
        }

        @Override
        public double getRate(double discountFactor, double time) {
            return Math.pow(discountFactor, -1.0 / time) - 1.0;
        }
    },

    /** Discount factor (1 + rate / 2) ^ (-2 * time) */
    SEMIANNUAL {
        @Override
        public double getDiscountFactor(double rate, double time) {
            return ANNUAL.getDiscountFactor(rate / 2.0, 2.0 * time);
        }

        @Override
        public double getRate(double discountFactor, double time) {
            return 2.0 * ANNUAL.getRate(discountFactor, 2.0 * time);
        }
    },

    /** Discount factor e ^ (-rate * time) */
    CONTINUOUS {
        @Override
        public double getDiscountFactor(double rate, double time) {
            return Math.exp(-rate * time);
        }

        @Override
        public double getRate(double discountFactor, double time) {
            return -Math.log(discountFactor) / time;
        }
    };

    /**
     * Returns the discount factor for a zero rate.
     * 
     * @param rate (double) the zero rate per year, e.g. 0.05 for 5%
     * @param time (double) the time in years
     * @return the discount factor (double), NaN if the rate is not possible
     */
    public abstract double getDiscountFactor(double rate, double time);

    /**
     * Returns the zero rate for a discount factor.
     * 
     * @param discountFactor (double) the discount factor
     * @param time (double) the time in years, greater than 0
     * @return the zero rate per year (double), e.g. 0.05 for 5%
     */
    public abstract double getRate(double discountFactor, double time);
}
