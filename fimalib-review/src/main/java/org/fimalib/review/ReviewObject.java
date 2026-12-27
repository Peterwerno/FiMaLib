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

/**
 * A time series, or a curve of one source.
 * 
 * @param curve true for a curve, false for a time series
 * @param id number in tblSeries or tblCurves
 * @param name name for the user
 * @param sourceId number of the source
 * @param source name of the source
 * @param indicatorId number of the economic indicator, or null
 * @param indicator code of the economic indicator, or null
 * @param area code of the country or country group of the indicator, or null
 * @param measure what the values are, such as close, yield or indicator
 * @param frequency daily, monthly, quarterly or yearly
 * @param unit unit of the values, rate for curves
 * @param sole true if the reviewer may approve without a second person
 * 
 * @author Peter Werno
 */
public record ReviewObject(boolean curve, long id, String name, long sourceId, String source, Long indicatorId, String indicator,
        String area, String measure, String frequency, String unit, boolean sole) {
    /** Returns the selection of this object alone, as it is written on the command line. */
    public String key() {
        return this.curve ? "curve:" + this.id + "/" + this.sourceId : "series:" + this.id;
    }
}
