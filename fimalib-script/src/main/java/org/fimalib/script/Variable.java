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
        this.check(this.type, value);
        frame.numbers[this.slot] = value;
    }

    double check(Type expected, double value) {
        if (!Double.isFinite(value)) {
            throw new ScriptException("Value of " + this.name + " is not a finite number (" + value + ")");
        }
        if (expected == Type.INT && (value != Math.rint(value) || Math.abs(value) > Type.MAX_INT)) {
            throw new ScriptException("Value of " + this.name + " is not a valid whole number (" + value + ")");
        }

        return value;
    }

    public double get(Frame frame) {
        return frame.numbers[this.slot];
    }

    /**
     * Stores a value from outside of the script.
     * 
     * @param frame (Frame) the frame
     * @param value (Object) a Number, Boolean, String, LocalDate or a List of them
     * @throws ScriptException if the value does not fit the type of the variable
     */
    public void store(Frame frame, Object value) {
        CoreStatements.setInput(frame, this, value);
    }

    void setObject(Frame frame, Object value) {
        frame.setObject(this.slot, value);
    }

    private ScriptList getList(Frame frame) {
        return (ScriptList) frame.objects[this.slot];
    }

    /**
     * Copies a list into this variable.
     */
    void setList(Frame frame, ScriptList list) {
        frame.charge(list.size() / 8);
        this.setObject(frame, list.copyAs(this.type.getElementType()));
    }

    /**
     * Changes one element of a list, indexes start with 1.
     */
    void assignElement(Frame frame, double index, Expression value) {
        Type element = this.type.getElementType();
        if (element.isPrimitive()) {
            double number = value.number(frame);
            this.check(element, number);
            this.getList(frame).setNumber(index, number);
            return;
        }

        Object object = value.object(frame);
        ScriptList list = this.getList(frame);
        long before = list.bytes();
        list.setObject(index, object);
        frame.hold(list.bytes() - before);
    }

    /**
     * Adds an element at the end of a list.
     */
    void append(Frame frame, Expression value) {
        Type element = this.type.getElementType();
        ScriptList list = this.getList(frame);
        // Growing copies the list, both copies exist for a moment
        frame.getRun().requireMemory(list.bytesToGrow());

        long before = list.bytes();
        if (element.isPrimitive()) {
            double number = value.number(frame);
            this.check(element, number);
            list.addNumber(number);
        }
        else {
            list.addObject(value.object(frame));
        }
        frame.hold(list.bytes() - before);
    }

    /**
     * Evaluates a formula and stores the result.
     */
    void assign(Frame frame, Expression value) {
        if (this.type.isPrimitive()) this.set(frame, value.number(frame));
        else if (this.type.isList()) this.setList(frame, (ScriptList) value.object(frame));
        else this.setObject(frame, value.object(frame));
    }

    static Object toJava(Type type, double number, Object object) {
        return switch (type) {
            case DOUBLE -> number;
            case INT -> (long) number;
            case BOOLEAN -> number != 0;
            case STRING, DATE -> object;
            default -> ((ScriptList) object).toJava();
        };
    }
}
