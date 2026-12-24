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

/**
 * Running mean and variance (Welford), can be merged (Chan et al.).
 * 
 * @author Peter Werno
 */
final class Statistics {
    private long count;
    private double mean;
    private double squares;

    void add(double value) {
        this.count++;
        double difference = value - this.mean;
        this.mean += difference / this.count;
        this.squares += difference * (value - this.mean);
    }

    void add(Statistics other) {
        if (other.count == 0) return;

        long total = this.count + other.count;
        double difference = other.mean - this.mean;
        this.squares += other.squares + difference * difference * ((double) this.count * other.count / total);
        this.mean += difference * other.count / total;
        this.count = total;
    }

    double getMean() {
        return this.mean;
    }

    /**
     * @return the standard error of the mean
     */
    double getError() {
        return Math.sqrt(this.squares / (this.count - 1) / this.count);
    }

    /**
     * Interpolates between the sorted values, so that level 0 is the smallest
     * and level 1 the largest value.
     */
    static double quantile(double[] sorted, double level) {
        double position = level * (sorted.length - 1);
        int index = (int) position;
        if (index >= sorted.length - 1) return sorted[sorted.length - 1];

        return sorted[index] + (position - index) * (sorted[index + 1] - sorted[index]);
    }
}
