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

import java.time.LocalDate;
import org.fimalib.instrument.ZeroCurve;

/**
 * The market data for the valuation of options on a future.
 * 
 * @param price the price of the future
 * @param valuationDate the date of the price
 * @param curve the curve for discounting, or null. Only options whose premium is
 * paid upfront need it.
 * 
 * @author Peter Werno
 */
public record FutureMarket(double price, LocalDate valuationDate, ZeroCurve curve) {
    public FutureMarket {
        if(!(price > 0.0) || Double.isInfinite(price)) throw new IllegalArgumentException("Invalid price of a future: " + price);
        if((curve != null) && !curve.getTradeDate().equals(valuationDate)) {
            throw new IllegalArgumentException("Curve of " + curve.getTradeDate() + " does not fit to the price of " + valuationDate);
        }
    }

    /**
     * Creates a market for options with a margined premium.
     */
    public FutureMarket(double price, LocalDate valuationDate) {
        this(price, valuationDate, null);
    }

    /**
     * Creates a market for all options.
     */
    public FutureMarket(double price, ZeroCurve curve) {
        this(price, curve.getTradeDate(), curve);
    }
}
