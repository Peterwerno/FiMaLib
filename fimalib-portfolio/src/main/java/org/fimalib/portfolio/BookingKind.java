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

import java.util.Locale;

/**
 * What a booking stands for.
 * 
 * @author Peter Werno
 */
public enum BookingKind {
    BUY, SELL,
    /** Interest of a bond or floating rate note */
    COUPON,
    /** Dividend of a share, booked on the ex date */
    DIVIDEND,
    /** Payment of a swap, FRA, cap or floor, or interest on the cash balance */
    INTEREST,
    /** Repayment of a bond */
    REDEMPTION,
    /** Variation margin of a future or an option with a margined premium */
    MARGIN,
    /** Change of the number of shares, booked on the ex date */
    SPLIT,
    /** Closes an option that is exercised or assigned. The delivery is a booking of its own */
    EXERCISE,
    /** Closes an option that expires without being exercised */
    EXPIRY,
    /** Money or securities that come from outside of the portfolio */
    DEPOSIT, WITHDRAWAL, FEE,
    /** One side of an exchange of currencies */
    EXCHANGE;

    /** Returns the code in the database. */
    public String getCode() {
        return this.name().toLowerCase(Locale.ROOT);
    }

    public static BookingKind ofCode(String code) {
        for (BookingKind kind : values()) {
            if (kind.getCode().equals(code)) return kind;
        }

        throw new PortfolioException("Unknown kind of booking: " + code);
    }
}
