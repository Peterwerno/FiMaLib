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
 * The memory of a running script. Each thread uses a frame of its own, see
 * {@link #fork()}.
 * 
 * @author Peter Werno
 */
public final class Frame {
    private static final int REPORT_INTERVAL = 4096;

    final double[] numbers;
    final Object[] objects;
    private final ScriptRun run;
    /** Values shared with the frame this one was forked from, or null */
    private final Object[] shared;
    private long pending;
    private long held;

    Frame(int size, ScriptRun run) {
        this(new double[size], new Object[size], run, null);
    }

    private Frame(double[] numbers, Object[] objects, ScriptRun run, Object[] shared) {
        this.numbers = numbers;
        this.objects = objects;
        this.run = run;
        this.shared = shared;
    }

    /**
     * Copies the current values into a new frame for another thread.
     */
    public Frame fork() {
        return new Frame(this.numbers.clone(), this.objects.clone(), this.run, this.objects.clone());
    }

    /**
     * Stores a string, date or list and counts its memory. Shared values are
     * already counted by the frame they come from.
     */
    void setObject(int slot, Object value) {
        boolean isShared = this.shared != null && this.shared[slot] != null;
        this.hold(ScriptList.bytes(value) - (isShared ? 0 : ScriptList.bytes(this.objects[slot])));
        if (isShared) this.shared[slot] = null;
        this.objects[slot] = value;
    }

    /**
     * Counts memory for strings and lists that this frame keeps.
     * 
     * @param bytes (long) the additional memory, negative if less is needed
     */
    void hold(long bytes) {
        if (bytes == 0) return;
        this.run.hold(bytes);
        this.held += bytes;
    }

    /**
     * Returns the memory of a forked frame that is no longer used.
     */
    public void release() {
        this.hold(-this.held);
    }

    public ScriptRun getRun() {
        return this.run;
    }

    /**
     * Counts calculation steps. The run is stopped if there are too many.
     * 
     * @param operations (long) the number of steps
     */
    public void charge(long operations) {
        this.pending += operations;
        if (this.pending >= REPORT_INTERVAL) this.flush();
    }

    /**
     * Reports the counted steps to the run and checks the limits.
     */
    public void flush() {
        long operations = this.pending;
        this.pending = 0;
        this.run.charge(operations);
    }
}
