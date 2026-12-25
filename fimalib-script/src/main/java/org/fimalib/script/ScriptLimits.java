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

import java.time.Duration;

/**
 * The limits for one script. Every run has limits, because it is not possible
 * to tell in advance whether a script with a while loop ever ends.
 * 
 * @param maxSourceBytes size of the XML source
 * @param maxElements number of XML elements
 * @param maxFormulaLength number of characters in one formula
 * @param maxStringLength number of characters in a string value
 * @param maxOperations number of calculation steps in one run
 * @param maxDuration elapsed time of one run
 * @param maxMemoryBytes estimated memory for strings, lists and the results of
 * building blocks
 * 
 * @author Peter Werno
 */
public record ScriptLimits(int maxSourceBytes, int maxElements, int maxFormulaLength,
        int maxStringLength, long maxOperations, Duration maxDuration, long maxMemoryBytes) {
    /** Maximum nesting of XML elements */
    static final int MAX_ELEMENT_DEPTH = 64;

    /** Maximum nesting of commands, including the procedures they call */
    static final int MAX_COMMAND_DEPTH = 200;

    /** Maximum depth of a formula, including the functions it calls */
    static final int MAX_FORMULA_DEPTH = 500;

    public ScriptLimits {
        if (maxSourceBytes <= 0 || maxElements <= 0 || maxFormulaLength <= 0 || maxStringLength <= 0
                || maxOperations <= 0 || maxMemoryBytes <= 0
                || maxDuration.isNegative() || maxDuration.isZero()) {
            throw new IllegalArgumentException("Limits must be positive");
        }
    }

    /**
     * @return limits for scripts on the own computer: 1 MB source, five
     * minutes, 256 MB for strings, lists and results
     */
    public static ScriptLimits defaults() {
        return new ScriptLimits(1 << 20, 10_000, 4_000, 10_000,
                1_000_000_000_000L, Duration.ofMinutes(5), 256L << 20);
    }

    public ScriptLimits withMaxOperations(long operations) {
        return new ScriptLimits(this.maxSourceBytes, this.maxElements, this.maxFormulaLength,
                this.maxStringLength, operations, this.maxDuration, this.maxMemoryBytes);
    }

    public ScriptLimits withMaxDuration(Duration duration) {
        return new ScriptLimits(this.maxSourceBytes, this.maxElements, this.maxFormulaLength,
                this.maxStringLength, this.maxOperations, duration, this.maxMemoryBytes);
    }

    public ScriptLimits withMaxMemoryBytes(long bytes) {
        return new ScriptLimits(this.maxSourceBytes, this.maxElements, this.maxFormulaLength,
                this.maxStringLength, this.maxOperations, this.maxDuration, bytes);
    }
}
