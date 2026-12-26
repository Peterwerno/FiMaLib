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
package org.fimalib.review;

import java.math.BigDecimal;
import java.math.MathContext;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.SortedMap;

/**
 * Finds conspicuous values, so that a person looks at them before they are
 * approved. A finding does not mean that the value is wrong: a crash or a
 * hyperinflation is conspicuous too.
 * 
 * <ul>
 * <li>The change against the previous value, or against the approved version of
 * the same value, is many times the median change of the series.</li>
 * <li>A rate of a country is far away from those of all other countries.</li>
 * <li>A price, an amount or an index is not positive.</li>
 * </ul>
 * 
 * The limits were chosen with all values the import had loaded by December 2026.
 * 
 * @author Peter Werno
 */
final class Checks {
    /** With fewer changes their median says little, then only the lowest limit counts. */
    private static final int MIN_CHANGES = 8;
    private static final int MIN_PEERS = 20;
    private static final double PEER_RANGES = 20.0;
    private static final double MIN_PEER_DISTANCE = 1.0;

    /**
     * How the changes of a series are measured.
     * 
     * @param relative true for the logarithm of the ratio, false for the difference
     * @param multiple a change is conspicuous from this multiple of the median change
     * @param lowest smaller changes are never conspicuous
     */
    private record Scale(boolean relative, double multiple, double lowest) {
        static Scale of(ReviewObject object) {
            boolean relative = !object.unit().equals("rate");
            return object.frequency().equals("daily") ? new Scale(relative, 10.0, relative ? 0.03 : 0.0025)
                    : new Scale(relative, 15.0, relative ? Math.log(2.0) : 0.1);
        }

        /** Returns the largest change of the values both have, or NaN if there is none. */
        double change(SortedMap<Double, Double> from, SortedMap<Double, Double> to) {
            double largest = Double.NaN;
            for (Map.Entry<Double, Double> entry : to.entrySet()) {
                Double before = from.get(entry.getKey());
                if (before == null || (this.relative && (before <= 0.0 || entry.getValue() <= 0.0))) continue;
                double change = Math.abs(this.relative ? Math.log(entry.getValue() / before) : entry.getValue() - before);
                if (!(change <= largest)) largest = change;
            }
            return largest;
        }
    }

    /** Median and interquartile range of all countries. */
    private record Peers(double median, double range) {
    }

    private Checks() {
    }

    /**
     * Checks all series of one indicator from one source with one frequency, or
     * a single series or curve.
     * 
     * @param entries the values of each object in the order of their dates
     */
    static void check(Map<ReviewObject, List<Entry>> entries) {
        Map<LocalDate, Peers> peers = peers(entries);
        entries.forEach((object, values) -> check(object, values, peers));
    }

    private static void check(ReviewObject object, List<Entry> entries, Map<LocalDate, Peers> peers) {
        Scale scale = Scale.of(object);
        double[] changes = new double[entries.size()];
        SortedMap<Double, Double> previous = null;
        for (int i = 0; i < changes.length; i++) {
            SortedMap<Double, Double> values = entries.get(i).values();
            changes[i] = previous == null || values.isEmpty() ? Double.NaN : scale.change(previous, values);
            if (!values.isEmpty()) previous = values;
        }
        double[] known = Arrays.stream(changes).filter(change -> !Double.isNaN(change)).sorted().toArray();
        double limit = Math.max(scale.lowest, known.length < MIN_CHANGES ? 0.0 : scale.multiple * quantile(known, 0.5));

        previous = null;
        for (int i = 0; i < changes.length; i++) {
            Entry entry = entries.get(i);
            if (entry.withdrawn()) continue;

            List<String> findings = new ArrayList<>();
            if (scale.relative && entry.values().values().stream().anyMatch(value -> value <= 0.0)) findings.add("not positive");
            if (changes[i] > limit) findings.add("jump from " + format(previous, entry.values()));
            Peers others = peers.get(entry.date());
            if (others != null && Math.abs(entry.values().get(0.0) - others.median) > Math.max(MIN_PEER_DISTANCE, PEER_RANGES * others.range)) {
                findings.add("far from other countries, their median is " + format(others.median));
            }
            if (entry.approved() != null && scale.change(entry.approved(), entry.values()) > limit) {
                findings.add("large correction, approved was " + format(entry.approved(), entry.values()));
            }
            if (!findings.isEmpty()) entries.set(i, entry.withFinding(String.join("; ", findings)));
            previous = entry.values();
        }
    }

    private static Map<LocalDate, Peers> peers(Map<ReviewObject, List<Entry>> entries) {
        Map<LocalDate, List<Double>> values = new HashMap<>();
        entries.forEach((object, list) -> {
            if (object.indicator() == null || !object.unit().equals("rate")) return;
            for (Entry entry : list) {
                if (!entry.withdrawn()) values.computeIfAbsent(entry.date(), date -> new ArrayList<>()).add(entry.values().get(0.0));
            }
        });
        Map<LocalDate, Peers> peers = new HashMap<>();
        values.forEach((date, list) -> {
            if (list.size() < MIN_PEERS) return;
            double[] sorted = list.stream().mapToDouble(Double::doubleValue).sorted().toArray();
            peers.put(date, new Peers(quantile(sorted, 0.5), quantile(sorted, 0.75) - quantile(sorted, 0.25)));
        });

        return peers;
    }

    private static double quantile(double[] sorted, double share) {
        double position = share * (sorted.length - 1);
        int below = (int) position;
        return below + 1 == sorted.length ? sorted[below] : sorted[below] + (position - below) * (sorted[below + 1] - sorted[below]);
    }

    /** Formats the earlier values, of a curve only the term with the largest difference. */
    private static String format(SortedMap<Double, Double> from, SortedMap<Double, Double> to) {
        if (to.size() == 1) return format(from.get(to.firstKey()));

        double term = to.keySet().stream().filter(from::containsKey)
                .max((a, b) -> Double.compare(Math.abs(to.get(a) - from.get(a)), Math.abs(to.get(b) - from.get(b)))).orElseThrow();
        return format(from.get(term)) + " to " + format(to.get(term)) + " for " + formatTerm(term);
    }

    /** Formats a term in years as 3M or 10Y. */
    static String formatTerm(double years) {
        return years < 1.0 ? Math.round(years * 12.0) + "M" : format(years) + "Y";
    }

    static String format(double value) {
        return new BigDecimal(value).round(new MathContext(6)).stripTrailingZeros().toPlainString();
    }
}
