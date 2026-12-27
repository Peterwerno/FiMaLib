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
package org.fimalib.imports;

/**
 * Result of the conversion of a raw record, see tblRawResults.
 *
 * @param status converted, unchanged, skipped or failed
 * @param message the reason if the record was skipped or failed, or a note
 */
record Outcome(String status, String message) {

    static final Outcome CONVERTED = new Outcome("converted", null);
    static final Outcome UNCHANGED = new Outcome("unchanged", null);

    /** Headings, sums and empty lines. */
    static final Outcome NO_DATA = new Outcome("skipped", null);

    static Outcome skipped(String reason) {
        return new Outcome("skipped", reason);
    }

    static Outcome failed(String reason) {
        return new Outcome("failed", reason);
    }

    static Outcome changed(boolean changed) {
        return changed ? CONVERTED : UNCHANGED;
    }

    /** The same with a note, e.g. that a mistake of the source was corrected. */
    static Outcome changed(boolean changed, String note) {
        return new Outcome(changed(changed).status, note);
    }
}
