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

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * A booking as the user enters it. Values that are not needed or that follow
 * from the others are null.
 * 
 * @param settlementDate null for the trade date
 * @param instrument a code such as the ISIN, the name of a contract of this
 * portfolio, or a currency or null for money
 * @param quantity the nominal or number, always positive except for splits,
 * exercise and expiry
 * @param accrued the accrued interest as an amount, always positive
 * @param amount the change of the cash balance, negative if the portfolio pays
 * @param currency ISO code, null for the currency of the instrument
 * @param reference a text that identifies the booking in its portfolio, e.g. the
 * number of the statement
 * 
 * @author Peter Werno
 */
public record BookingRequest(LocalDate tradeDate, LocalDate settlementDate, BookingKind kind, String instrument,
        BigDecimal quantity, BigDecimal price, BigDecimal accrued, BigDecimal fees, BigDecimal amount, String currency,
        String reference, String comment) {
}
