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
import java.util.Map;
import java.util.TreeMap;

/**
 * The conventions of swaps with one reference rate, and how they change over
 * time. Each rule applies from its start date until the next rule starts.
 * 
 * @author Peter Werno
 */
public class SwapConvention {
    private final String code;
    private final TreeMap<LocalDate, SwapRule> rules;

    /**
     * Creates a new convention.
     * 
     * @param code (String) the code, e.g. EUR_ESTR_OIS
     * @param rules (Map) the rules by the first date on which they apply
     */
    public SwapConvention(String code, Map<LocalDate, SwapRule> rules) {
        if(rules.isEmpty()) throw new IllegalArgumentException("Convention " + code + " has no rules for swaps");

        this.code = code;
        this.rules = new TreeMap<>(rules);
    }

    public String getCode() {
        return code;
    }

    /**
     * Returns the rule that is in force on a date.
     * 
     * @param date (LocalDate) the trade date, or the start of a running contract
     * whose trade date is not known
     * @return the rule (SwapRule)
     * @throws ValuationException if the date is before the first known rule
     */
    public SwapRule getRule(LocalDate date) throws ValuationException {
        Map.Entry<LocalDate, SwapRule> entry = this.rules.floorEntry(date);
        if(entry == null) throw new ValuationException("Convention " + this.code + " has no rule for " + date + ", the first one starts on " + this.rules.firstKey());

        return entry.getValue();
    }
}
