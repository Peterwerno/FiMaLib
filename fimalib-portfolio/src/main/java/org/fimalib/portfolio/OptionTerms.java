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

import java.time.LocalDate;
import org.fimalib.instrument.option.ExerciseStyle;
import org.fimalib.instrument.option.OptionType;
import org.fimalib.instrument.option.PremiumStyle;

/**
 * The additional terms of options, caps, floors and swaptions.
 * 
 * @param type call or put, null for caps, floors and swaptions
 * @param style when it can be exercised, null for caps, floors and swaptions
 * @param premium when the premium is paid, null for caps, floors and swaptions
 * @param underlying null for caps, floors and swaptions
 * @param strike the agreed price or rate
 * @param expiry the last day for the exercise, null for caps and floors
 * 
 * @author Peter Werno
 */
public record OptionTerms(OptionType type, ExerciseStyle style, PremiumStyle premium, Underlying underlying, double strike,
        LocalDate expiry) {
    /** What an option on a price refers to. */
    public enum UnderlyingKind {
        SHARE, INDEX, FUTURE
    }

    /**
     * @param id the number of the instrument
     * @param currency ISO code of the currency
     * @param multiplier the value of one price point of a future, otherwise 0
     * @param lastTradingDay the last trading day of a future, otherwise null
     */
    public record Underlying(long id, UnderlyingKind kind, String currency, double multiplier, LocalDate lastTradingDay) {
    }

    /** Terms of caps, floors (without expiry) and swaptions. */
    public static OptionTerms onRate(double strike, LocalDate expiry) {
        return new OptionTerms(null, null, null, null, strike, expiry);
    }

    boolean isMargined() {
        return this.premium == PremiumStyle.MARGINED;
    }
}
