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

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The time series and curves a command is about. Missing criteria are null.
 * 
 * @param sourceId number of the source
 * @param indicator code of the economic indicator
 * @param area code of the country or country group of the indicator
 * @param seriesId number of one time series
 * @param curveId number of one curve
 * 
 * @author Peter Werno
 */
public record Selection(Long sourceId, String indicator, String area, Long seriesId, Long curveId) {
    /** Everything the reviewer may see. */
    public static final Selection ALL = new Selection(null, null, null, null, null);

    private static final Pattern NUMBER = Pattern.compile("(source|series|curve):(\\d{1,18})(?:/(\\d{1,18}))?");
    private static final Pattern INDICATOR = Pattern.compile("indicator:([A-Z0-9_]+)(?:/([A-Z_]+))?");

    /**
     * Reads a selection as it is written on the command line.
     * 
     * @param text (String) all, source:5, indicator:GDP_USD, indicator:GDP_USD/DE,
     * series:12, curve:7 or, if a curve has several sources, curve:7/5
     * @throws ReviewException if the text is none of these
     */
    public static Selection parse(String text) {
        if (text.equals("all")) return ALL;

        Matcher indicator = INDICATOR.matcher(text);
        if (indicator.matches()) return new Selection(null, indicator.group(1), indicator.group(2), null, null);

        Matcher number = NUMBER.matcher(text);
        if (!number.matches() || (number.group(3) != null && !number.group(1).equals("curve"))) {
            throw new ReviewException("Not a selection: " + text);
        }
        long id = Long.parseLong(number.group(2));
        return switch (number.group(1)) {
            case "source" -> new Selection(id, null, null, null, null);
            case "series" -> new Selection(null, null, null, id, null);
            default -> new Selection(number.group(3) == null ? null : Long.valueOf(number.group(3)), null, null, null, id);
        };
    }
}
