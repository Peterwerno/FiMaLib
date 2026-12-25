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
package org.fimalib.script;

import java.util.List;
import java.util.Map;

/**
 * The results of a script: one value for each name used in an out element.
 * 
 * @param values the values as Double, Long, Boolean, String or LocalDate, or a
 * List of them
 * @param operations the number of calculation steps
 * @param sources the sources of the data that the script has read, in the order
 * of their first use. Whoever shows the values has to show the credit lines too
 * 
 * @author Peter Werno
 */
public record ScriptResult(Map<String, Object> values, long operations, List<SourceReference> sources) {
    /**
     * Returns a result that is a number.
     * 
     * @param name (String) the name of the result
     * @return the value (double)
     */
    public double getDouble(String name) {
        if (this.values.get(name) instanceof java.lang.Number number) return number.doubleValue();

        throw new IllegalArgumentException("No numeric result " + name + " in " + this.values.keySet());
    }
}
