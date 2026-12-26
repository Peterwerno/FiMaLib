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
package org.fimalib.instrument.equity;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.NavigableMap;
import java.util.SortedMap;
import java.util.TreeMap;

/**
 * The prices of a share or the levels of an index by date, in ascending order.
 * All prices must be greater than 0.
 * 
 * @author Peter Werno
 */
public final class PriceHistory {
    private final NavigableMap<LocalDate, Double> prices;

    public PriceHistory(Map<LocalDate, Double> prices) {
        this.prices = new TreeMap<>(prices);
        this.prices.forEach((date, price) -> {
            if (!(price > 0) || price.isInfinite()) {
                throw new IllegalArgumentException("Invalid price " + price + " on " + date);
            }
        });
    }

    public SortedMap<LocalDate, Double> getPrices() {
        return new TreeMap<>(this.prices);
    }

    /**
     * Removes the jumps caused by dividends and splits. The last price stays as
     * it is and the earlier ones are changed, so that the ratio of two adjusted
     * prices is the return of a holder. Dividends are reinvested at the next
     * price, without taxes. On the same day, splits come before dividends, so a
     * dividend is always the amount for one share after the split.
     * 
     * An action counts from the first price on or after its ex date. Actions
     * before the second or after the last price have no effect.
     * 
     * @param actions (Collection) the dividends and splits. Without the
     * dividends, the result contains the changes of the price only.
     * @return (PriceHistory) the adjusted prices
     */
    public PriceHistory adjust(Collection<CorporateAction> actions) {
        List<CorporateAction> remaining = new ArrayList<>(actions);
        remaining.sort(Comparator.comparing(CorporateAction::exDate)
                .thenComparing(CorporateAction::kind, Comparator.reverseOrder()));

        Map<LocalDate, Double> adjusted = new TreeMap<>();
        double factor = 1;
        int next = remaining.size() - 1;
        for (Map.Entry<LocalDate, Double> entry : this.prices.descendingMap().entrySet()) {
            LocalDate date = entry.getKey();
            adjusted.put(date, entry.getValue() * factor);

            LocalDate before = this.prices.lowerKey(date);
            if (before == null) break;

            while (next >= 0 && remaining.get(next).exDate().isAfter(date)) next--;
            int last = next;
            while (next >= 0 && remaining.get(next).exDate().isAfter(before)) next--;

            // What a holder of one share on the day before has now
            double shares = 1;
            double cash = 0;
            for (CorporateAction action : remaining.subList(next + 1, last + 1)) {
                if (action.kind() == CorporateAction.Kind.SPLIT) shares *= action.value();
                else cash += shares * action.value();
            }
            factor *= entry.getValue() / (shares * entry.getValue() + cash);
        }

        return new PriceHistory(adjusted);
    }

    /**
     * @return (PriceHistory) only the prices of the days on which the other one
     * has a price too
     */
    PriceHistory onDatesOf(PriceHistory other) {
        Map<LocalDate, Double> common = new TreeMap<>(this.prices);
        common.keySet().retainAll(other.prices.keySet());
        return new PriceHistory(common);
    }

    /**
     * Returns the last price of each period. The last period is left out if it
     * is not complete, i.e. if a day from Monday to Friday is still missing.
     * 
     * @param end (LocalDate) the last day that prices were requested for
     */
    PriceHistory atEndOf(ReturnPeriod period, LocalDate end) {
        if (period == ReturnPeriod.DAILY) return this;

        Map<LocalDate, Double> selected = new TreeMap<>();
        for (Map.Entry<LocalDate, Double> entry : this.prices.entrySet()) {
            LocalDate next = this.prices.higherKey(entry.getKey());
            LocalDate lastDay = lastWeekday(period, entry.getKey());
            if (next == null ? !end.isBefore(lastDay) : lastWeekday(period, next).isAfter(lastDay)) {
                selected.put(entry.getKey(), entry.getValue());
            }
        }

        return new PriceHistory(selected);
    }

    private static LocalDate lastWeekday(ReturnPeriod period, LocalDate date) {
        if (period == ReturnPeriod.WEEKLY) {
            return date.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)).plusDays(4);
        }

        LocalDate last = date.with(TemporalAdjusters.lastDayOfMonth());
        return last.getDayOfWeek().getValue() > 5 ? last.with(TemporalAdjusters.previous(DayOfWeek.FRIDAY)) : last;
    }
}
