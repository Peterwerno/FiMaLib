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

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.SortedMap;

/**
 * The latest version of a value, or of a whole curve, on a date.
 * 
 * @param values the value with the key 0, or the rates of a curve by their terms
 * in years. Empty if the value was withdrawn
 * @param status provisional, estimated, final or withdrawn, empty for curves
 * @param recorded time of recording (UTC)
 * @param visible time from which the value could be seen (UTC), null if this is unknown
 * @param recorder who recorded it
 * @param quality 0 = rejected, 1 = suspicious, 2 = silver, 3 = gold
 * @param approved the latest gold version if this one is not gold, or null
 * @param finding why the value is conspicuous, or null
 * 
 * @author Peter Werno
 */
public record Entry(LocalDate date, int version, SortedMap<Double, Double> values, String status, LocalDateTime recorded,
        LocalDateTime visible, Recorder recorder, int quality, SortedMap<Double, Double> approved, String finding) {
    public static final int REJECTED = 0;
    public static final int SUSPICIOUS = 1;
    public static final int SILVER = 2;
    public static final int GOLD = 3;

    /**
     * Who recorded a value.
     * 
     * @param userId the person, or null
     * @param automatic true if FiMaLib got the value from the source without a
     * person in between. If this is false and there is no person, it is unknown
     * who provided the value.
     */
    public record Recorder(Long userId, boolean automatic) {
        static final Recorder UNKNOWN = new Recorder(null, false);

        /** Four eyes: nobody approves what this person or somebody unknown has recorded. */
        boolean allowsApprovalBy(long reviewer) {
            return this.automatic || (this.userId != null && this.userId != reviewer);
        }
    }

    boolean withdrawn() {
        return this.values.isEmpty();
    }

    /** Returns true if this is silver and nothing speaks against it. */
    boolean open() {
        return !this.withdrawn() && this.quality == SILVER && this.finding == null;
    }

    /** Returns true if a person has to decide about this value on its own. */
    boolean flagged() {
        return !this.withdrawn() && (this.quality < SILVER || (this.quality == SILVER && this.finding != null));
    }

    Entry withFinding(String text) {
        return new Entry(this.date, this.version, this.values, this.status, this.recorded, this.visible, this.recorder, this.quality,
                this.approved, text);
    }
}
