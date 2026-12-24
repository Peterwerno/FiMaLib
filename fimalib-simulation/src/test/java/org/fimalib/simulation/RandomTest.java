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

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import static org.junit.jupiter.api.Assertions.*;

/**
 * 
 * @author Peter Werno
 */
public class RandomTest {
    /**
     * Known answers from the Random123 library (file kat_vectors).
     */
    @Test
    void testPhilox() {
        long[] result = new long[4];

        Philox.generate(0, 0, 0, 0, 0, 0, result);
        assertArrayEquals(new long[] {0x16554d9eca36314cL, 0xdb20fe9d672d0fdcL, 0xd7e772cee186176bL, 0x7e68b68aec7ba23bL}, result);

        Philox.generate(-1, -1, -1, -1, -1, -1, result);
        assertArrayEquals(new long[] {0x87b092c3013fe90bL, 0x438c3c67be8d0224L, 0x9cc7d7c69cd777b6L, 0xa09caebf594f0ba0L}, result);

        Philox.generate(0x243f6a8885a308d3L, 0x13198a2e03707344L, 0xa4093822299f31d0L, 0x082efa98ec4e6c89L,
                0x452821e638d01377L, 0xbe5466cf34e90c6cL, result);
        assertArrayEquals(new long[] {0xa528f45403e61d95L, 0x38c72dbd566e9788L, 0xa5a1610e72fd18b5L, 0x57bd43b5e52b7fe6L}, result);
    }

    @Test
    void testUniformExcludesLimits() {
        assertTrue(Philox.toUniform(0) > 0);
        assertTrue(Philox.toUniform(-1) < 1);
        assertTrue(Double.isFinite(NormalQuantile.calculate(Philox.toUniform(0))));
        assertTrue(Double.isFinite(NormalQuantile.calculate(Philox.toUniform(-1))));
    }

    @ParameterizedTest
    @CsvSource({"1e-300, -37.0470962993612", "1e-10, -6.361340902404056", "0.01, -2.3263478740408408", "0.3, -0.5244005127080407", "0.5, 0.0", "0.95, 1.6448536269514715", "0.999999, 4.753424308817089"})
    void testNormalQuantile(double p, double expected) {
        assertEquals(expected, NormalQuantile.calculate(p), Math.abs(expected) * 1e-14);
    }

    @Test
    void testStatistics() {
        Statistics all = new Statistics();
        Statistics first = new Statistics();
        Statistics second = new Statistics();
        double[] values = {1, 2, 4, 8, 16};
        for (int i = 0; i < values.length; i++) {
            all.add(values[i]);
            (i < 2 ? first : second).add(values[i]);
        }
        first.add(second);

        assertEquals(6.2, all.getMean(), 1e-14);
        assertEquals(Math.sqrt(37.2 / 5), all.getError(), 1e-14);
        assertEquals(all.getMean(), first.getMean(), 1e-14);
        assertEquals(all.getError(), first.getError(), 1e-14);

        assertEquals(1, Statistics.quantile(values, 0), 0);
        assertEquals(3, Statistics.quantile(values, 0.375), 1e-14);
        assertEquals(16, Statistics.quantile(values, 1), 0);
    }
}
