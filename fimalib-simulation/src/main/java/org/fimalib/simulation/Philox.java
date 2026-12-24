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
 * The counter based random number generator Philox4x64-10 by Salmon, Moraes,
 * Dror and Shaw: "Parallel random numbers: as easy as 1, 2, 3" (2011).
 * 
 * Each number is calculated directly from the seed, the path, the time step
 * and its index. The results therefore do not depend on the number of threads.
 * 
 * @author Peter Werno
 */
final class Philox {
    private static final long MULTIPLIER_0 = 0xD2E7470EE14C6C93L;
    private static final long MULTIPLIER_1 = 0xCA5A826395121157L;
    private static final long WEYL_0 = 0x9E3779B97F4A7C15L;
    private static final long WEYL_1 = 0xBB67AE8584CAA73BL;
    private static final int ROUNDS = 10;

    private Philox() {
    }

    /**
     * Calculates four random 64 bit numbers.
     * 
     * @param counter0..counter3 the position in the sequence
     * @param key0 the first part of the key
     * @param key1 the second part of the key
     * @param result (long[]) receives the four numbers
     */
    static void generate(long counter0, long counter1, long counter2, long counter3,
            long key0, long key1, long[] result) {
        long x0 = counter0;
        long x1 = counter1;
        long x2 = counter2;
        long x3 = counter3;

        for (int round = 0; round < ROUNDS; round++) {
            long high0 = multiplyHighUnsigned(MULTIPLIER_0, x0);
            long low0 = MULTIPLIER_0 * x0;
            long high1 = multiplyHighUnsigned(MULTIPLIER_1, x2);
            long low1 = MULTIPLIER_1 * x2;

            x0 = high1 ^ x1 ^ key0;
            x1 = low1;
            x2 = high0 ^ x3 ^ key1;
            x3 = low0;

            key0 += WEYL_0;
            key1 += WEYL_1;
        }

        result[0] = x0;
        result[1] = x1;
        result[2] = x2;
        result[3] = x3;
    }

    /**
     * Turns random bits into a number between 0 and 1, both excluded.
     */
    static double toUniform(long bits) {
        return ((bits >>> 12) + 0.5) * 0x1.0p-52;
    }

    // Math.unsignedMultiplyHigh needs Java 18
    private static long multiplyHighUnsigned(long a, long b) {
        return Math.multiplyHigh(a, b) + ((a >> 63) & b) + ((b >> 63) & a);
    }
}
