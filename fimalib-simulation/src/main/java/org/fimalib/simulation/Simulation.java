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
package org.fimalib.simulation;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import org.fimalib.script.Expression;
import org.fimalib.script.Frame;
import org.fimalib.script.ScriptElement;
import org.fimalib.script.ScriptException;
import org.fimalib.script.ScriptLimitException;
import org.fimalib.script.Statement;
import org.fimalib.script.Variable;

/**
 * Runs a Monte Carlo simulation. The paths are divided into blocks of a fixed
 * size, and the statistics of the blocks are merged in their order. The results
 * are therefore the same for any number of threads.
 * 
 * @author Peter Werno
 */
final class Simulation extends Statement {
    private static final int BLOCK_SIZE = 1000;

    /** Estimate for the statistics of one result in one block */
    private static final int STATISTICS_BYTES = 48;

    /** Calculation steps for one random number, compared to one operator */
    private static final int RANDOM_COST = 10;

    Expression paths;
    Expression seed;
    Expression years;
    Expression steps;
    Statement[] step;
    Expression[] results;
    SimulationCompiler.State[] states;
    Variable time;
    Variable stepLength;
    final List<SimulationCompiler.Schedule> schedules = new ArrayList<>();
    final List<SimulationCompiler.Random> randoms = new ArrayList<>();
    final List<SimulationCompiler.Mean> means = new ArrayList<>();
    final List<SimulationCompiler.Quantile> quantiles = new ArrayList<>();

    Simulation(ScriptElement element) {
        super(element);
    }

    @Override
    protected void execute(Frame frame) {
        new Run(frame).execute();
    }

    private static int positive(String name, double value) {
        if (!(value >= 1 && value <= Integer.MAX_VALUE)) {
            throw new ScriptException("Number of " + name + " must be between 1 and " + Integer.MAX_VALUE);
        }

        return (int) value;
    }

    /**
     * The values for one execution of the simulation.
     */
    private final class Run {
        private final Frame frame;
        private final int pathCount;
        private final int stepCount;
        private final long seedValue;
        private final double yearCount;
        private final int[] intervals;
        private final double[] starts;
        private final double[] levels;
        private final Statistics[][] statistics;
        private final double[][] samples;
        private final AtomicInteger nextBlock = new AtomicInteger();
        private final AtomicBoolean stopped = new AtomicBoolean();

        Run(Frame frame) {
            Simulation s = Simulation.this;
            this.frame = frame;
            this.pathCount = positive("paths", s.paths.number(frame));
            if (this.pathCount < 2) throw new ScriptException("A simulation needs at least two paths");
            this.stepCount = positive("steps", s.steps.number(frame));
            this.seedValue = (long) s.seed.number(frame);
            this.yearCount = s.years.number(frame);
            if (!(this.yearCount > 0 && this.yearCount < Double.POSITIVE_INFINITY)) {
                throw new ScriptException("Number of years must be positive");
            }

            this.levels = new double[s.quantiles.size()];
            for (int i = 0; i < this.levels.length; i++) {
                this.levels[i] = s.quantiles.get(i).level().number(frame);
                if (!(this.levels[i] >= 0 && this.levels[i] <= 1)) {
                    throw new ScriptException("Level of a quantile must be between 0 and 1");
                }
            }

            int blocks = (this.pathCount - 1) / BLOCK_SIZE + 1;
            long sampled = s.quantiles.stream().mapToInt(SimulationCompiler.Quantile::result).distinct().count();
            frame.getRun().requireOperations((double) this.pathCount * this.stepCount * (1 + RANDOM_COST * s.randoms.size()));
            frame.getRun().requireMemory(8.0 * this.pathCount * sampled
                    + (double) STATISTICS_BYTES * blocks * s.results.length);
            this.statistics = new Statistics[blocks][];
            this.samples = new double[s.results.length][];
            for (SimulationCompiler.Quantile quantile : s.quantiles) {
                if (this.samples[quantile.result()] == null) this.samples[quantile.result()] = new double[this.pathCount];
            }

            this.intervals = new int[s.schedules.size()];
            for (int i = 0; i < this.intervals.length; i++) {
                this.intervals[i] = positive("steps in a schedule", s.schedules.get(i).every().number(frame));
            }

            // Later states can use the starting values of earlier ones
            this.starts = new double[s.states.length];
            for (int i = 0; i < this.starts.length; i++) {
                s.states[i].current().set(frame, s.states[i].start().number(frame));
                this.starts[i] = s.states[i].current().get(frame);
            }
            s.stepLength.set(frame, this.yearCount / this.stepCount);
        }

        void execute() {
            int workers = Math.min(this.frame.getRun().getParallelism(), this.statistics.length);
            if (workers == 1) this.work(this.frame.fork());
            else this.executeParallel(workers);

            this.storeResults();
        }

        private void executeParallel(int workers) {
            List<Future<?>> futures = new ArrayList<>();
            for (int i = 0; i < workers; i++) {
                Frame copy = this.frame.fork();
                futures.add(this.frame.getRun().getExecutor().submit(() -> this.work(copy)));
            }

            // Wait for all threads before reporting, so none is still running
            RuntimeException failure = null;
            for (Future<?> future : futures) {
                try {
                    future.get();
                }
                catch (InterruptedException ex) {
                    this.stopped.set(true);
                    Thread.currentThread().interrupt();
                    throw new ScriptLimitException("Script was interrupted");
                }
                catch (ExecutionException ex) {
                    if (failure == null) {
                        if (ex.getCause() instanceof Error error) throw error;
                        failure = (RuntimeException) ex.getCause();
                    }
                }
            }
            if (failure != null) throw failure;
        }

        private void work(Frame copy) {
            try {
                PathRunner runner = new PathRunner(copy);
                int block;
                while (!this.stopped.get() && (block = this.nextBlock.getAndIncrement()) < this.statistics.length) {
                    Statistics[] result = new Statistics[Simulation.this.results.length];
                    Arrays.setAll(result, i -> new Statistics());
                    int first = block * BLOCK_SIZE;
                    int count = Math.min(BLOCK_SIZE, this.pathCount - first);
                    for (int i = 0; i < count; i++) runner.run(first + i, result);
                    this.statistics[block] = result;
                }
                copy.flush();
            }
            catch (Throwable ex) {
                this.stopped.set(true);
                throw ex;
            }
            finally {
                copy.release();
            }
        }

        private void storeResults() {
            Statistics[] total = new Statistics[Simulation.this.results.length];
            Arrays.setAll(total, i -> new Statistics());
            for (Statistics[] block : this.statistics) {
                for (int i = 0; i < total.length; i++) total[i].add(block[i]);
            }

            for (SimulationCompiler.Mean mean : Simulation.this.means) {
                mean.into().set(this.frame, total[mean.result()].getMean());
                if (mean.error() != null) mean.error().set(this.frame, total[mean.result()].getError());
            }

            for (double[] values : this.samples) {
                if (values == null) continue;
                this.frame.charge(20L * values.length);
                Arrays.sort(values);
            }
            for (int i = 0; i < this.levels.length; i++) {
                SimulationCompiler.Quantile quantile = Simulation.this.quantiles.get(i);
                quantile.into().set(this.frame, Statistics.quantile(this.samples[quantile.result()], this.levels[i]));
            }
        }

        /**
         * Calculates paths in one thread.
         */
        private final class PathRunner {
            private final Frame copy;
            private final SimulationCompiler.State[] states = Simulation.this.states;
            private final Variable[] schedules = Simulation.this.schedules.stream()
                    .map(SimulationCompiler.Schedule::variable).toArray(Variable[]::new);
            private final SimulationCompiler.Random[] randoms
                    = Simulation.this.randoms.toArray(new SimulationCompiler.Random[0]);
            private final long[] bits = new long[4];
            private final int stepCost = 1 + this.states.length + this.schedules.length + RANDOM_COST * this.randoms.length;
            private final int resultCost = Arrays.stream(Simulation.this.results).mapToInt(Expression::getSize).sum();

            PathRunner(Frame copy) {
                this.copy = copy;
            }

            void run(int path, Statistics[] statistics) {
                double[] starts = Run.this.starts;
                for (int i = 0; i < starts.length; i++) this.states[i].current().set(this.copy, starts[i]);

                for (int i = 0; i < Run.this.stepCount; i++) this.runStep(path, i);

                Simulation.this.time.set(this.copy, Run.this.yearCount);
                this.copy.charge(this.resultCost);
                for (int i = 0; i < statistics.length; i++) {
                    double value = Simulation.this.results[i].number(this.copy);
                    if (!Double.isFinite(value)) {
                        throw new ScriptException("Result of path " + path + " is not a finite number (" + value + ")");
                    }
                    statistics[i].add(value);
                    if (Run.this.samples[i] != null) Run.this.samples[i][path] = value;
                }
            }

            private void runStep(int path, int index) {
                this.copy.charge(this.stepCost);
                Simulation.this.time.set(this.copy, index * Run.this.yearCount / Run.this.stepCount);
                for (int i = 0; i < this.schedules.length; i++) {
                    this.schedules[i].set(this.copy, (index + 1) % Run.this.intervals[i] == 0 ? 1 : 0);
                }
                for (int i = 0; i < this.randoms.length; i++) {
                    if ((i & 3) == 0) Philox.generate(path, index, i >> 2, 0, Run.this.seedValue, 0, this.bits);
                    double uniform = Philox.toUniform(this.bits[i & 3]);
                    this.randoms[i].variable().set(this.copy,
                            this.randoms[i].normal() ? NormalQuantile.calculate(uniform) : uniform);
                }

                for (SimulationCompiler.State state : this.states) state.next().set(this.copy, state.current().get(this.copy));
                executeAll(Simulation.this.step, this.copy);
                for (SimulationCompiler.State state : this.states) state.current().set(this.copy, state.next().get(this.copy));
            }
        }
    }
}
