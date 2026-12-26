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

/**
 * One interest period of a payment schedule.
 * 
 * @param start the date from which interest accrues
 * @param end the date until which interest accrues
 * @param regularStart the start of the regular period without moving it to a
 * business day, which is before start if the period is short
 * @param regularEnd the end of the regular period
 * @param paymentDate the date on which the interest is paid
 * 
 * @author Peter Werno
 */
public record InterestPeriod(LocalDate start, LocalDate end, LocalDate regularStart, LocalDate regularEnd, LocalDate paymentDate) {
    public InterestPeriod {
        if(!start.isBefore(end)) throw new IllegalArgumentException("Interest period must start before it ends: " + start + " to " + end);
    }
}
