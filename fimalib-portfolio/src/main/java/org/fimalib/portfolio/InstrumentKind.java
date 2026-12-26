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

/**
 * The kinds of instruments a portfolio can hold.
 * 
 * @author Peter Werno
 */
public enum InstrumentKind {
    CASH, BOND, SHARE, FUTURE, SWAP, FRA, FLOATER,
    /** An option on a share, an equity index or a future */
    OPTION,
    CAP, FLOOR, SWAPTION;

    /** Returns whether prices are per 100 nominal and accrued interest is paid. */
    boolean isNote() {
        return this == BOND || this == FLOATER;
    }

    /** Returns whether it is an agreement that has a value, but no price. */
    boolean isAgreement() {
        return this == SWAP || this == FRA || this.isRateOption();
    }

    boolean isRateOption() {
        return this == CAP || this == FLOOR || this == SWAPTION;
    }
}
