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
package org.fimalib.marketdata;

import org.fimalib.script.ScriptException;

/**
 * Chooses between the parallel time series of an instrument. Missing criteria
 * are null.
 * 
 * @param source name of the source
 * @param priceType bid, ask, mid, trade, reference, indicative or model
 * @param closing code of the closing time, e.g. COB_EU
 * @param quality silver or gold
 * @param selection name of a selection in tblSeriesSelections, which replaces
 * the first four
 * @param measure close, yield, fixing etc.
 * @param quotation cleanPercent, yield etc.
 * @param frequency daily, monthly, quarterly or yearly
 * @param venue market identifier code (MIC)
 * 
 * @author Peter Werno
 */
record SeriesFilter(String source, String priceType, String closing, String quality, String selection,
        String measure, String quotation, String frequency, String venue) {
    static final int SILVER = 2;
    static final int GOLD = 3;

    SeriesFilter {
        if (measure == null) measure = "close";
        if (frequency == null) frequency = "daily";
        // A price with accrued interest must not be mistaken for a clean price
        if (quotation == null && measure.equals("close")) quotation = "cleanPercent";
        checkQuality(quality);
    }

    int minQuality() {
        return minQuality(this.quality);
    }

    static int minQuality(String quality) {
        return "gold".equals(quality) ? GOLD : SILVER;
    }

    static void checkQuality(String quality) {
        if (quality != null && !quality.equals("silver") && !quality.equals("gold")) {
            throw new ScriptException("Quality must be silver or gold, but is " + quality);
        }
    }

    static void checkMaxAge(long maxAge) {
        if (maxAge < 0 || maxAge > 36_500) throw new ScriptException("maxAge must be between 0 and 36500 days");
    }
}
