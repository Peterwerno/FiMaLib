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
    private long pending;

    Frame(int size, ScriptRun run) {
        this(new double[size], new Object[size], run);
    }

    private Frame(double[] numbers, Object[] objects, ScriptRun run) {
        this.numbers = numbers;
        this.objects = objects;
        this.run = run;
    }

    /**
     * Copies the current values into a new frame for another thread.
     */
    public Frame fork() {
        return new Frame(this.numbers.clone(), this.objects.clone(), this.run);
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
