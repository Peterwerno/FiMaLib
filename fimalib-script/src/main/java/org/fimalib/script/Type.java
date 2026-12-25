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
    DOUBLE("double"), INT("int"), BOOLEAN("boolean"), STRING("string"), DATE("date"),
    DOUBLE_LIST("double[]"), INT_LIST("int[]"), BOOLEAN_LIST("boolean[]"), STRING_LIST("string[]"), DATE_LIST("date[]"),
    /** The type of the formula [], which fits every list. Variables cannot have it. */
    EMPTY_LIST("[]");

    /** Largest whole number that a double represents without gaps */
    static final double MAX_INT = 9007199254740992.0;

    private final String text;

    Type(String text) {
        this.text = text;
    }

    static Type parse(String name) {
        for (Type type : values()) {
            if (type != EMPTY_LIST && type.text.equals(name)) return type;
        }

        throw new ScriptException("Unknown type " + name);
    }

    public boolean isNumeric() {
        return this == DOUBLE || this == INT;
    }

    public boolean isList() {
        return this.ordinal() >= DOUBLE_LIST.ordinal();
    }

    /**
     * @return true if values of this type are kept as numbers (booleans are 0
     * or 1), false if they are kept as objects
     */
    boolean isPrimitive() {
        return this.isNumeric() || this == BOOLEAN;
    }

    /**
     * @return the type of the elements of a list
     */
    Type getElementType() {
        return switch (this) {
            case DOUBLE_LIST -> DOUBLE;
            case INT_LIST -> INT;
            case BOOLEAN_LIST -> BOOLEAN;
            case STRING_LIST -> STRING;
            case DATE_LIST -> DATE;
            default -> throw new IllegalStateException(this + " has no elements");
        };
    }

    /**
     * @return the type of a list with elements of this type
     */
    Type getListType() {
        return switch (this) {
            case DOUBLE -> DOUBLE_LIST;
            case INT -> INT_LIST;
            case BOOLEAN -> BOOLEAN_LIST;
            case STRING -> STRING_LIST;
            case DATE -> DATE_LIST;
            default -> throw new ScriptException("Lists cannot contain lists");
        };
    }

    /**
     * Checks if a value of another type can be stored in a variable of this type.
     */
    boolean accepts(Type other) {
        return this == other || (this == DOUBLE && other == INT) || (this == DOUBLE_LIST && other == INT_LIST)
                || (this.isList() && other == EMPTY_LIST);
    }

    @Override
    public String toString() {
        return this.text;
    }
}
