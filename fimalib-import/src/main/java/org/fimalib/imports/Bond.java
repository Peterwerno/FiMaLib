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
package org.fimalib.imports;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * Terms of a government bond as far as the sources provide them. Fields that are
 * null are unknown or do not apply.
 */
class Bond {

    enum Kind { ZERO, FIXED, FLOATING, INFLATION }

    ReferenceData.Provider codeType;
    String code;
    String description;
    Kind kind;
    String issuer;
    String country;
    String currency;
    LocalDate issueDate;
    LocalDate interestStart;
    LocalDate firstPayment;
    LocalDate maturity;
    /** The coupon as a decimal number, 0.05 for 5 %. */
    BigDecimal rate;
    BigDecimal spread;
    BigDecimal floor;
    int frequency;
    String daycount;
    /** Name of the reference rate or index in {@link ReferenceData}. */
    String reference;
    String fixingMethod;
    BigDecimal indexBase;
    Integer indexLag;
    LocalDate callDate;
    Integer callNoticeDays;
    BigDecimal denomination;
    /** Code of the market convention in tblConventions, e.g. DE_GOVT. */
    String convention;
    String useOfProceeds;
}
