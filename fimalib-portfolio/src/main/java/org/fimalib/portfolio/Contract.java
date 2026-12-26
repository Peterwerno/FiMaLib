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
package org.fimalib.portfolio;

import java.time.LocalDate;

/**
 * The terms of a swap, FRA, floating rate note, future or option. All values are
 * for a notional of 1, the quantity in the portfolio is the notional or, for
 * futures and options on a price, the number of contracts.
 * 
 * @param name the name in its portfolio, null for futures
 * @param convention code of the convention that provides all other terms, null
 * for futures and options on a price
 * @param start the start of interest, null for futures and options on a price
 * @param end the end or maturity, the last trading day of a future, null for
 * FRAs and options on a price
 * @param rate the fixed rate of a swap or FRA, otherwise 0
 * @param spread the spread on the reference rate
 * @param payFixed true if a positive quantity pays the fixed rate, or has the
 * right to pay it
 * @param multiplier the value of one price point of a future or an option on a
 * price, otherwise 0
 * @param option the additional terms of an option, cap, floor or swaption,
 * otherwise null
 * 
 * @author Peter Werno
 */
public record Contract(String name, InstrumentKind kind, String convention, LocalDate start, LocalDate end, double rate,
        double spread, boolean payFixed, double multiplier, OptionTerms option) {
    /** Creates a contract that is not an option. */
    public Contract(String name, InstrumentKind kind, String convention, LocalDate start, LocalDate end, double rate, double spread,
            boolean payFixed, double multiplier) {
        this(name, kind, convention, start, end, rate, spread, payFixed, multiplier, null);
    }

    /** Returns whether gains and losses are paid as margins, and no price when it is bought. */
    public boolean isMargined() {
        return this.kind == InstrumentKind.FUTURE || this.option != null && this.option.isMargined();
    }
}
