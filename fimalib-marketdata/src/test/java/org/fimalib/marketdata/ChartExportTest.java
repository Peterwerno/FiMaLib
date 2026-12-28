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
package org.fimalib.marketdata;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * @author Peter Werno
 */
public class ChartExportTest {
    @Test
    public void testJson() {
        Map<String, List<Double>> series = new LinkedHashMap<>();
        series.put("Germany", List.of(3.03, -0.5));
        series.put("\"A\\B\"", List.of(4.0, 5.12));
        assertEquals("""
                {"curves":{"state":"2026-12-23","sources":["Bundesbank"],"labels":[1,2],\
                "series":[["Germany",[3.03,-0.5]],["\\"A\\\\B\\"",[4.0,5.12]]]}}
                """, ChartExport.toJson(Map.of("curves",
                new ChartExport.Chart("2026-12-23", List.of(1L, 2L), series, List.of("Bundesbank")))));
    }
}
