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
package org.fimalib.instrument;

import java.time.LocalDate;
import java.util.List;
import org.fimalib.calc.cal.daycount.DaycountException;

/**
 * This class is the base class for all bonds.
 * 
 * @author Peter Werno
 */
public abstract class Bond extends Instrument {
    /**
     * Returns the cash flows that a buyer receives after a settlement date, in
     * chronological order and per 100 units of nominal value.
     * 
     * @param settlementDate (LocalDate) the settlement date
     * @return the cash flows (List of CashFlow)
     * @throws DaycountException if a coupon cannot be calculated
     */
    public abstract List<CashFlow> getCashFlows(LocalDate settlementDate) throws DaycountException;
}
