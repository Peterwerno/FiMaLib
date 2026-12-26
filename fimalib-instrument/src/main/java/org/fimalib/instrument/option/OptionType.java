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
 * The right that an option gives.
 * 
 * @author Peter Werno
 */
public enum OptionType {
    /** The right to buy, or to pay the agreed rate. */
    CALL(1),

    /** The right to sell, or to receive the agreed rate. */
    PUT(-1);

    private final int sign;

    OptionType(int sign) {
        this.sign = sign;
    }

    /**
     * Returns the payment on exercise.
     * 
     * @param underlying (double) the price or rate
     * @param strike (double) the agreed price or rate
     * @return the payment (double), 0 if the option is not exercised
     */
    public double getPayoff(double underlying, double strike) {
        return Math.max(this.sign * (underlying - strike), 0.0);
    }

    int getSign() {
        return sign;
    }
}
