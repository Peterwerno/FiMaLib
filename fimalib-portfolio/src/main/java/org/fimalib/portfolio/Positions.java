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
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * The quantities and cash balances that follow from bookings. A trade counts
 * from its trade date, also for the cash balance.
 * 
 * @param quantities the quantities that are not 0
 * @param cash the balances by the ISO codes of their currencies
 * @param settledCash the part of the balances that has been paid already
 * 
 * @author Peter Werno
 */
public record Positions(Map<Holding, BigDecimal> quantities, Map<String, BigDecimal> cash, Map<String, BigDecimal> settledCash) {
    /**
     * @param bookings (List) the bookings, later ones are ignored
     * @param date (LocalDate) the last day that counts
     */
    public static Positions of(List<Booking> bookings, LocalDate date) {
        Map<Holding, BigDecimal> quantities = new LinkedHashMap<>();
        Map<String, BigDecimal> cash = new TreeMap<>();
        Map<String, BigDecimal> settled = new TreeMap<>();
        for (Booking booking : bookings) {
            if (booking.tradeDate().isAfter(date)) continue;

            if (booking.holding().kind() != InstrumentKind.CASH) quantities.merge(booking.holding(), booking.quantity(), BigDecimal::add);
            cash.merge(booking.currency(), booking.cashAmount(), BigDecimal::add);
            settled.merge(booking.currency(), booking.settlementDate().isAfter(date) ? BigDecimal.ZERO : booking.cashAmount(), BigDecimal::add);
        }
        quantities.values().removeIf(quantity -> quantity.signum() == 0);

        return new Positions(quantities, cash, settled);
    }
}
