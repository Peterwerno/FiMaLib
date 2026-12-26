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
package org.fimalib.instrument.equity;

import java.time.LocalDate;

/**
 * A dividend or split, which changes the price of a share without changing the
 * wealth of its holder.
 * 
 * @param exDate (LocalDate) the first day on which the share trades without the
 * dividend, or on which the new number of shares counts
 * @param kind (Kind) dividend or split
 * @param value (double) the dividend per share in the currency of the price, or
 * the number of new shares for each old share, e.g. 4 for a 4:1 split and 0.1
 * for a reverse split of ten shares into one
 * 
 * @author Peter Werno
 */
public record CorporateAction(LocalDate exDate, Kind kind, double value) {
    public enum Kind {
        DIVIDEND, SPLIT
    }

    public CorporateAction {
        if (!(value >= 0) || Double.isInfinite(value) || (kind == Kind.SPLIT && value == 0)) {
            throw new IllegalArgumentException("Invalid value " + value + " for the " + kind + " on " + exDate);
        }
    }

    public static CorporateAction dividend(LocalDate exDate, double amount) {
        return new CorporateAction(exDate, Kind.DIVIDEND, amount);
    }

    public static CorporateAction split(LocalDate exDate, double ratio) {
        return new CorporateAction(exDate, Kind.SPLIT, ratio);
    }
}
