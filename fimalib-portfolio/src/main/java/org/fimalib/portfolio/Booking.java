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
 * A booking that has not been reversed.
 * 
 * @param quantity the change of the nominal or number, 0 for money
 * @param price the price without accrued interest, or null
 * @param accrued the accrued interest as an amount, or null
 * @param fees the fees, or null
 * @param cashAmount the change of the cash balance
 * @param currency ISO code of the currency of the cash amount
 * 
 * @author Peter Werno
 */
public record Booking(Holding holding, BookingKind kind, LocalDate tradeDate, LocalDate settlementDate, BigDecimal quantity,
        BigDecimal price, BigDecimal accrued, BigDecimal fees, BigDecimal cashAmount, String currency, String reference,
        String comment) {
}
