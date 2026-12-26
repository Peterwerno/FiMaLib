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
import java.util.Map;
import java.util.TreeMap;
import org.fimalib.instrument.ZeroCurve;

/**
 * The market data for the valuation of options on a share or an equity index.
 * 
 * @param spot the price of the underlying on the date of the curve
 * @param curve the curve for discounting and for the growth of the price
 * @param dividendYield the dividends as a continuous rate per year (Act/365),
 * e.g. 0.02 for 2%, which fits best to an index. It can also contain the costs
 * of borrowing the share.
 * @param dividends the expected dividends as amounts for one share by ex date
 * 
 * @author Peter Werno
 */
public record ShareMarket(double spot, ZeroCurve curve, double dividendYield, Map<LocalDate, Double> dividends) {
    public ShareMarket {
        if(!(spot > 0.0) || Double.isInfinite(spot)) throw new IllegalArgumentException("Invalid price of a share: " + spot);
        if(!Double.isFinite(dividendYield)) throw new IllegalArgumentException("Invalid dividend yield: " + dividendYield);
        dividends.forEach((date, amount) -> {
            if(!(amount >= 0.0) || Double.isInfinite(amount)) throw new IllegalArgumentException("Invalid dividend " + amount + " on " + date);
        });
        dividends = Map.copyOf(dividends);
    }

    /**
     * Creates a market without dividends.
     */
    public ShareMarket(double spot, ZeroCurve curve) {
        this(spot, curve, 0.0, Map.of());
    }

    public LocalDate getValuationDate() {
        return this.curve.getTradeDate();
    }

    /**
     * Returns the dividends whose ex date is after the valuation date and not
     * after another date.
     */
    TreeMap<LocalDate, Double> getDividendsUntil(LocalDate end) {
        return new TreeMap<>(new TreeMap<>(this.dividends).subMap(this.getValuationDate(), false, end, true));
    }
}
