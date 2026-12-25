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
 * Chooses the state of a curve. Missing criteria are null.
 * 
 * @param curve the number of the curve
 * @param source name of the source
 * @param quality silver or gold
 * @param maxAge the greatest age in calendar days
 * 
 * @author Peter Werno
 */
record CurveFilter(long curve, String source, String quality, long maxAge) {
    CurveFilter {
        SeriesFilter.checkQuality(quality);
        SeriesFilter.checkMaxAge(maxAge);
    }

    int minQuality() {
        return SeriesFilter.minQuality(this.quality);
    }
}
