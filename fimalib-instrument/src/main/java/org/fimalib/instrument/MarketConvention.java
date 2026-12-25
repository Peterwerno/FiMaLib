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
 * The conventions of a market, e.g. of German government bonds, and how they
 * change over time.
 * 
 * Each rule applies from its start date until the next rule starts. The rule is
 * always chosen by the date of the trade and never by the date of the
 * calculation. A trade in 2026 is therefore settled with T+2 even if it is
 * calculated again after the market has changed to T+1.
 * 
 * @author Peter Werno
 */
public class MarketConvention {
    private final String code;
    private final TreeMap<LocalDate, MarketRule> rules;

    /**
     * Creates a new convention.
     * 
     * @param code (String) the code, e.g. DE_GOVT
     * @param rules (Map) the rules by the first date on which they apply
     */
    public MarketConvention(String code, Map<LocalDate, MarketRule> rules) {
        if(rules.isEmpty()) throw new IllegalArgumentException("Convention " + code + " has no rules");

        this.code = code;
        this.rules = new TreeMap<>(rules);
    }

    public String getCode() {
        return code;
    }

    /**
     * Returns the rule that is in force on a date.
     * 
     * @param date (LocalDate) the trade date, or the interest start for the
     * terms of a bond
     * @return the rule (MarketRule)
     * @throws BondException if the date is before the first known rule
     */
    public MarketRule getRule(LocalDate date) throws BondException {
        Map.Entry<LocalDate, MarketRule> entry = rules.floorEntry(date);
        if(entry == null) throw new BondException("Convention " + code + " has no rule for " + date + ", the first one starts on " + rules.firstKey());

        return entry.getValue();
    }
}
