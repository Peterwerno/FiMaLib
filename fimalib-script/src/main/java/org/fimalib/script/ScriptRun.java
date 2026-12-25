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
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Supplier;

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
    private final Set<SourceReference> sources = new LinkedHashSet<>();
    private final AtomicLong operations = new AtomicLong();
    private final AtomicLong memory = new AtomicLong();
    private final long start = System.nanoTime();
    private final long maxNanos;
    private final Map<Object, AutoCloseable> resources = new HashMap<>();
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

    /**
     * @return the time that is left for this run, at least one millisecond
     */
    public Duration getRemainingTime() {
        return Duration.ofNanos(Math.max(1_000_000, this.maxNanos - (System.nanoTime() - this.start)));
    }

    /**
     * Returns something that a building block needs during the whole run, such
     * as a connection. It is created on first use and closed when the run ends.
     * Only commands outside of parallel parts may use it.
     * 
     * @param owner (Object) the building block
     * @param type (Class) the type of the resource
     * @param creator (Supplier) creates the resource
     * @return the resource of this run
     */
    public <T extends AutoCloseable> T getResource(Object owner, Class<T> type, Supplier<T> creator) {
        AutoCloseable resource = this.resources.get(owner);
        if (resource == null) {
            resource = creator.get();
            this.resources.put(owner, resource);
        }

        return type.cast(resource);
    }

    /**
     * Adds a source to the result of this run. A building block calls this
     * whenever a script gets data from it. Only commands outside of parallel
     * parts may use it.
     * 
     * @param source (SourceReference) the source, repeated calls have no effect
     */
    public void addSource(SourceReference source) {
        this.sources.add(source);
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
        return new ScriptResult(Collections.unmodifiableMap(this.results), this.operations.get(),
                List.copyOf(this.sources));
    }

    void close() {
        if (this.executor != null) this.executor.shutdownNow();
        for (AutoCloseable resource : this.resources.values()) {
            try {
                resource.close();
            }
            catch (Exception ex) {
                // The result of the script does not depend on it
                System.getLogger(ScriptRun.class.getName()).log(System.Logger.Level.WARNING, "Resource cannot be closed", ex);
            }
        }
    }
}
