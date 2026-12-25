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

/**
 * The types of variables and formulas.
 * 
 * @author Peter Werno
 */
public enum Type {
    DOUBLE, INT, BOOLEAN, STRING, DATE;

    /** Largest whole number that a double represents without gaps */
    static final double MAX_INT = 9007199254740992.0;

    static Type parse(String name) {
        for (Type type : values()) {
            if (type.toString().equals(name)) return type;
        }

        throw new ScriptException("Unknown type " + name);
    }

    public boolean isNumeric() {
        return this == DOUBLE || this == INT;
    }

    /**
     * @return true if values of this type are kept as numbers (booleans are 0
     * or 1), false if they are kept as objects
     */
    boolean isPrimitive() {
        return this.isNumeric() || this == BOOLEAN;
    }

    /**
     * Checks if a value of another type can be stored in a variable of this type.
     */
    boolean accepts(Type other) {
        return this == other || (this == DOUBLE && other == INT);
    }

    @Override
    public String toString() {
        return this.name().toLowerCase(java.util.Locale.ROOT);
    }
}
