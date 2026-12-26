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
 * A portfolio as one user sees it.
 * 
 * @param id the number of the portfolio
 * @param ownerId the number of the user it belongs to
 * @param kind real or model
 * @param currency ISO code of the currency for totals
 * @param selection name of the selection of prices, or null
 * @param owned true if it belongs to this user, who then may also grant access
 * @param writable true if this user may add bookings and contracts
 * 
 * @author Peter Werno
 */
public record Portfolio(long id, String name, long ownerId, String kind, String currency, String selection,
        boolean owned, boolean writable) {
}
