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

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * The value of a list variable. Each variable has a list of its own, storing
 * a list in a variable copies it. Indexes in scripts start with 1.
 * 
 * @author Peter Werno
 */
final class ScriptList {
    private static final int BYTES_PER_ELEMENT = 8;

    private final Type elementType;
    private double[] numbers;
    private Object[] objects;
    private int size;
    private long contentBytes;

    /**
     * @param elementType (Type) the type of the elements or null for []
     * @param capacity (int) the expected number of elements
     */
    ScriptList(Type elementType, int capacity) {
        this.elementType = elementType;
        if (elementType == null || elementType.isPrimitive()) this.numbers = new double[capacity];
        else this.objects = new Object[capacity];
    }

    int size() {
        return this.size;
    }

    /**
     * Copies the list, a list of int can become a list of double.
     */
    ScriptList copyAs(Type elementType) {
        ScriptList copy = new ScriptList(elementType, this.size);
        copy.size = this.size;
        copy.contentBytes = this.contentBytes;
        if (this.size > 0) {
            if (this.numbers != null) System.arraycopy(this.numbers, 0, copy.numbers, 0, this.size);
            else System.arraycopy(this.objects, 0, copy.objects, 0, this.size);
        }

        return copy;
    }

    private int position(double index) {
        if (!(index >= 1 && index <= this.size)) {
            throw new ScriptException(this.size == 0 ? "The list is empty"
                    : "Index " + (long) index + " is not between 1 and " + this.size);
        }

        return (int) index - 1;
    }

    double getNumber(double index) {
        return this.numbers[this.position(index)];
    }

    Object getObject(double index) {
        return this.objects[this.position(index)];
    }

    void setNumber(double index, double value) {
        this.numbers[this.position(index)] = value;
    }

    void setObject(double index, Object value) {
        int position = this.position(index);
        this.contentBytes += bytes(value) - bytes(this.objects[position]);
        this.objects[position] = value;
    }

    void addNumber(double value) {
        if (this.size == this.numbers.length) this.numbers = Arrays.copyOf(this.numbers, this.nextCapacity());
        this.numbers[this.size++] = value;
    }

    void addObject(Object value) {
        if (this.size == this.objects.length) this.objects = Arrays.copyOf(this.objects, this.nextCapacity());
        this.objects[this.size++] = value;
        this.contentBytes += bytes(value);
    }

    private int nextCapacity() {
        if (this.size == Integer.MAX_VALUE - 8) throw new ScriptLimitException("List is too long");
        return (int) Math.min(Integer.MAX_VALUE - 8L, this.size + (this.size >> 1) + 4L);
    }

    /**
     * @return the memory needed to add one more element, for a check before
     * the memory is used
     */
    long bytesToGrow() {
        int capacity = this.numbers != null ? this.numbers.length : this.objects.length;
        return this.size < capacity ? 0 : (long) BYTES_PER_ELEMENT * this.nextCapacity();
    }

    long bytes() {
        long capacity = this.numbers != null ? this.numbers.length : this.objects.length;
        return 48 + BYTES_PER_ELEMENT * capacity + this.contentBytes;
    }

    /**
     * Estimates the memory of a string, date or list.
     */
    static long bytes(Object value) {
        if (value instanceof ScriptList list) return list.bytes();
        if (value instanceof String text) return 48 + 2L * text.length();
        return value == null ? 0 : 24;
    }

    /**
     * @return a list of Double, Long, Boolean, String or LocalDate
     */
    List<Object> toJava() {
        List<Object> result = new ArrayList<>(this.size);
        for (int i = 0; i < this.size; i++) {
            result.add(this.numbers != null
                    ? Variable.toJava(this.elementType, this.numbers[i], null)
                    : this.objects[i]);
        }

        return Collections.unmodifiableList(result);
    }
}
