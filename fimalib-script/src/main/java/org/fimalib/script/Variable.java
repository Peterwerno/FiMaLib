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
 * A variable of a script. The value is kept in the Frame, so a script can run
 * several times at once.
 * 
 * @author Peter Werno
 */
public final class Variable {
    private final String name;
    private final Type type;
    private final int slot;
    private final int region;
    private final boolean writable;

    Variable(String name, Type type, int slot, int region, boolean writable) {
        this.name = name;
        this.type = type;
        this.slot = slot;
        this.region = region;
        this.writable = writable;
    }

    public String getName() {
        return this.name;
    }

    public Type getType() {
        return this.type;
    }

    int getSlot() {
        return this.slot;
    }

    int getRegion() {
        return this.region;
    }

    boolean isWritable() {
        return this.writable;
    }

    /**
     * Sets a number or boolean (0 or 1) in the frame. Values that are not
     * finite are rejected, so an error shows up where it happens.
     */
    public void set(Frame frame, double value) {
        if (!Double.isFinite(value)) {
            throw new ScriptException("Value of " + this.name + " is not a finite number (" + value + ")");
        }
        if (this.type == Type.INT && (value != Math.rint(value) || Math.abs(value) > Type.MAX_INT)) {
            throw new ScriptException("Value of " + this.name + " is not a valid whole number (" + value + ")");
        }

        frame.numbers[this.slot] = value;
    }

    public double get(Frame frame) {
        return frame.numbers[this.slot];
    }

    void setObject(Frame frame, Object value) {
        frame.objects[this.slot] = value;
    }

    /**
     * Evaluates a formula and stores the result.
     */
    void assign(Frame frame, Expression value) {
        if (this.type.isPrimitive()) this.set(frame, value.number(frame));
        else this.setObject(frame, value.object(frame));
    }

    /**
     * @return the value as Double, Long, Boolean, String or LocalDate
     */
    Object toJava(Frame frame) {
        return toJava(this.type, this.type.isPrimitive() ? frame.numbers[this.slot] : 0, frame.objects[this.slot]);
    }

    static Object toJava(Type type, double number, Object object) {
        return switch (type) {
            case DOUBLE -> number;
            case INT -> (long) number;
            case BOOLEAN -> number != 0;
            case STRING, DATE -> object;
        };
    }
}
