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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.SortedMap;
import java.util.TreeMap;
import org.junit.jupiter.api.Test;

/**
 * Tests the checks and the selections, without a database.
 * 
 * @author Peter Werno
 */
public class ChecksTest {
    private static final LocalDate START = LocalDate.of(2026, 1, 1);

    @Test
    public void testJumpOfPrices() {
        // The price moves by 1% every day and once by 20%
        double[] prices = {100, 101, 100, 101, 100, 101, 100, 101, 100, 101, 121, 122, 121};
        List<Entry> entries = check(object("daily", "perUnit", null), prices);
        assertEquals("jump from 101", entries.get(10).finding());
        assertEquals(1, entries.stream().filter(entry -> entry.finding() != null).count());

        // The same move is normal for a series that always moves this much
        double[] wild = {100, 121, 100, 121, 100, 121, 100, 121, 100, 121, 100, 121, 100};
        assertEquals(0, check(object("daily", "perUnit", null), wild).stream().filter(entry -> entry.finding() != null).count());
    }

    @Test
    public void testSmallChangesOfQuietSeries() {
        // Ten times the usual change, but below the lowest limit
        double[] rates = {0.02, 0.0201, 0.02, 0.0201, 0.02, 0.0201, 0.02, 0.0201, 0.02, 0.0221, 0.0250};
        List<Entry> entries = check(object("daily", "rate", null), rates);
        assertNull(entries.get(9).finding());
        assertEquals("jump from 0.0221", entries.get(10).finding());
    }

    @Test
    public void testShortSeries() {
        assertEquals("jump from 0.02", check(object("yearly", "rate", null), 0.02, 0.15).get(1).finding());
        assertNull(check(object("yearly", "rate", null), 0.02, 0.10).get(1).finding());
        assertNull(check(object("yearly", "rate", null), 0.02).get(0).finding());
    }

    @Test
    public void testNotPositive() {
        List<Entry> entries = check(object("daily", "perUnit", null), 100, 0, 100);
        assertEquals("not positive", entries.get(1).finding());
        assertNull(check(object("daily", "rate", null), 0.001, -0.001).get(1).finding());
    }

    /** The change is measured against the last value that exists. */
    @Test
    public void testWithdrawnValue() {
        List<Entry> entries = new ArrayList<>(List.of(entry(0, 100.0, null), entry(1, (Double) null, null), entry(2, 150.0, null)));
        Checks.check(Map.of(object("daily", "perUnit", null), entries));
        assertNull(entries.get(1).finding());
        assertEquals("jump from 100", entries.get(2).finding());
    }

    @Test
    public void testLargeCorrection() {
        List<Entry> entries = new ArrayList<>(List.of(entry(0, 100.0, 99.0), entry(1, 100.0, 50.0)));
        Checks.check(Map.of(object("daily", "perUnit", null), entries));
        assertNull(entries.get(0).finding());
        assertEquals("large correction, approved was 50", entries.get(1).finding());
    }

    @Test
    public void testOtherCountries() {
        Map<ReviewObject, List<Entry>> countries = new LinkedHashMap<>();
        for (int i = 0; i < 25; i++) {
            countries.put(new ReviewObject(false, i, "Debt", 1, "Source", 1L, "DEBT", "C" + i, "indicator", "yearly", "rate", false),
                    new ArrayList<>(List.of(entry(0, i == 24 ? 12_200.0 : 0.4 + 0.01 * i, null))));
        }
        Checks.check(countries);
        List<String> findings = countries.values().stream().map(entries -> entries.get(0).finding()).filter(text -> text != null).toList();
        assertEquals(List.of("far from other countries, their median is 0.52"), findings);
    }

    @Test
    public void testCurveNamesTheTerm() {
        ReviewObject curve = new ReviewObject(true, 1, "Curve", 1, "Source", null, null, null, "par", "daily", "rate", false);
        List<Entry> entries = new ArrayList<>();
        entries.add(entry(0, new TreeMap<>(Map.of(0.25, 0.03, 10.0, 0.04)), null));
        // A term that is new is no jump
        entries.add(entry(1, new TreeMap<>(Map.of(0.25, 0.02, 10.0, 0.041, 30.0, 0.09)), null));
        Checks.check(Map.of(curve, entries));
        assertEquals("jump from 0.03 to 0.02 for 3M", entries.get(1).finding());
    }

    @Test
    public void testSelection() {
        assertEquals(Selection.ALL, Selection.parse("all"));
        assertEquals(new Selection(5L, null, null, null, null), Selection.parse("source:5"));
        assertEquals(new Selection(null, "GDP_USD", null, null, null), Selection.parse("indicator:GDP_USD"));
        assertEquals(new Selection(null, "GDP_USD", "EURO_AREA", null, null), Selection.parse("indicator:GDP_USD/EURO_AREA"));
        assertEquals(new Selection(null, null, null, 12L, null), Selection.parse("series:12"));
        assertEquals(new Selection(null, null, null, null, 7L), Selection.parse("curve:7"));
        assertEquals(new Selection(5L, null, null, null, 7L), Selection.parse("curve:7/5"));
        for (String wrong : List.of("", "12", "series:", "series:12/5", "source:x", "indicator:gdp")) {
            assertThrows(ReviewException.class, () -> Selection.parse(wrong), wrong);
        }
    }

    private static ReviewObject object(String frequency, String unit, String indicator) {
        return new ReviewObject(false, 1, "Series", 1, "Source", null, indicator, null, "close", frequency, unit, false);
    }

    private static List<Entry> check(ReviewObject object, double... values) {
        List<Entry> entries = new ArrayList<>();
        for (double value : values) entries.add(entry(entries.size(), value, null));
        Checks.check(Map.of(object, entries));
        return entries;
    }

    private static Entry entry(int day, Double value, Double approved) {
        return entry(day, value == null ? new TreeMap<>() : new TreeMap<>(Map.of(0.0, value)),
                approved == null ? null : new TreeMap<>(Map.of(0.0, approved)));
    }

    private static Entry entry(int day, SortedMap<Double, Double> values, SortedMap<Double, Double> approved) {
        LocalDateTime time = START.atStartOfDay();
        return new Entry(START.plusDays(day), 1, values, "final", time, time, new Entry.Recorder(null, true), Entry.SILVER, approved, null, null);
    }
}
