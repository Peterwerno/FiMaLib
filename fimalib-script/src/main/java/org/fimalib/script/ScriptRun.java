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

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicLong;

/**
 * One run of a script: its limits, results and threads.
 * 
 * @author Peter Werno
 */
public final class ScriptRun {
    private final ScriptLimits limits;
    private final int parallelism;
    private final Map<String, Object> inputs;
    private final Map<String, Object> results = new LinkedHashMap<>();
    private final AtomicLong operations = new AtomicLong();
    private final AtomicLong memory = new AtomicLong();
    private final long start = System.nanoTime();
    private final long maxNanos;
    private ExecutorService executor;

    ScriptRun(ScriptLimits limits, int parallelism, Map<String, Object> inputs) {
        this.limits = limits;
        this.parallelism = parallelism;
        this.inputs = inputs;
        // Durations beyond 292 years do not fit, they mean "no limit"
        long nanos;
        try {
            nanos = limits.maxDuration().toNanos();
        }
        catch (ArithmeticException ex) {
            nanos = Long.MAX_VALUE;
        }
        this.maxNanos = nanos;
    }

    void charge(long count) {
        if (this.operations.addAndGet(count) > this.limits.maxOperations()) throw this.tooManyOperations();
        if (System.nanoTime() - this.start > this.maxNanos) {
            throw new ScriptLimitException("Time limit of " + this.limits.maxDuration().toMillis() + " ms exceeded");
        }
        if (Thread.currentThread().isInterrupted()) throw new ScriptLimitException("Script was interrupted");
    }

    /**
     * Stops the run at once if the given number of steps is more than what is left.
     * 
     * @param count (double) the least number of steps that will be needed
     */
    public void requireOperations(double count) {
        if (count > this.limits.maxOperations() - this.operations.get()) throw this.tooManyOperations();
    }

    /**
     * Stops the run if more memory is needed than allowed, together with the
     * strings and lists that the script already keeps.
     * 
     * @param bytes (double) the number of bytes
     */
    public void requireMemory(double bytes) {
        if (this.memory.get() + bytes > this.limits.maxMemoryBytes()) {
            throw new ScriptLimitException("Memory limit of " + this.limits.maxMemoryBytes() + " bytes exceeded");
        }
    }

    void hold(long bytes) {
        if (bytes > 0) this.requireMemory(bytes);
        this.memory.addAndGet(bytes);
    }

    private ScriptLimitException tooManyOperations() {
        return new ScriptLimitException("Limit of " + this.limits.maxOperations() + " operations exceeded");
    }

    public int getParallelism() {
        return this.parallelism;
    }

    /**
     * @return the threads of this run, they end with the run
     */
    public ExecutorService getExecutor() {
        if (this.executor == null) {
            this.executor = Executors.newFixedThreadPool(this.parallelism, task -> {
                Thread thread = new Thread(task, "fimalib-script");
                thread.setDaemon(true);
                return thread;
            });
        }

        return this.executor;
    }

    int getMaxStringLength() {
        return this.limits.maxStringLength();
    }

    Map<String, Object> getInputs() {
        return this.inputs;
    }

    void putResult(String name, Object value) {
        this.hold(resultBytes(value) - resultBytes(this.results.get(name)));
        this.results.put(name, value);
    }

    private static long resultBytes(Object value) {
        if (!(value instanceof List<?> list)) return ScriptList.bytes(value);

        long bytes = 48;
        for (Object element : list) bytes += 8 + ScriptList.bytes(element);
        return bytes;
    }

    ScriptResult finish() {
        return new ScriptResult(Collections.unmodifiableMap(this.results), this.operations.get());
    }

    void close() {
        if (this.executor != null) this.executor.shutdownNow();
    }
}
