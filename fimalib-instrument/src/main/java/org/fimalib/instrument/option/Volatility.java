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
 * The volatility of a forward price or rate per year, together with the model it
 * belongs to. A number without its model has no meaning: 0.2 for the Black model
 * and 0.0065 for the Bachelier model can describe the same price.
 * 
 * @param model the model
 * @param value the volatility per year, e.g. 0.2 for 20% (Black) or 0.0065 for 65
 * basis points (Bachelier)
 * @param shift the amount that is added to forward and strike in the Black model,
 * so that it also works for negative rates, otherwise 0
 * 
 * @author Peter Werno
 */
public record Volatility(Model model, double value, double shift) {
    /** The distribution of the forward price or rate. */
    public enum Model {
        /** Relative changes, the forward plus the shift is always positive. */
        BLACK,

        /** Absolute changes, the forward can be negative. */
        BACHELIER
    }

    public Volatility {
        if(!(value > 0.0) || Double.isInfinite(value)) throw new IllegalArgumentException("Invalid volatility: " + value);
        if(!(shift >= 0.0) || Double.isInfinite(shift)) throw new IllegalArgumentException("Invalid shift: " + shift);
        if((model == Model.BACHELIER) && (shift != 0.0)) throw new IllegalArgumentException("Normal volatilities have no shift");
    }

    /**
     * Creates a lognormal volatility (Black model).
     * 
     * @param value (double) the volatility, e.g. 0.2 for 20%
     * @return the volatility (Volatility)
     */
    public static Volatility lognormal(double value) {
        return new Volatility(Model.BLACK, value, 0.0);
    }

    /**
     * Creates a shifted lognormal volatility, as it is used for low rates.
     * 
     * @param value (double) the volatility, e.g. 0.2 for 20%
     * @param shift (double) the shift, e.g. 0.03 for 3%
     * @return the volatility (Volatility)
     */
    public static Volatility shiftedLognormal(double value, double shift) {
        return new Volatility(Model.BLACK, value, shift);
    }

    /**
     * Creates a normal volatility (Bachelier model).
     * 
     * @param value (double) the volatility in units of the rate or price, e.g.
     * 0.0065 for 65 basis points
     * @return the volatility (Volatility)
     */
    public static Volatility normal(double value) {
        return new Volatility(Model.BACHELIER, value, 0.0);
    }

    /**
     * Returns another volatility of the same model.
     */
    public Volatility withValue(double newValue) {
        return new Volatility(this.model, newValue, this.shift);
    }
}
