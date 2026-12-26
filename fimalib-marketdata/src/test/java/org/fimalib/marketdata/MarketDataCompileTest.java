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
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.sql.SQLException;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.fimalib.script.Script;
import org.fimalib.script.ScriptEngine;
import org.fimalib.script.ScriptException;
import org.fimalib.script.SourceReference;
import org.fimalib.simulation.SimulationBlock;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mariadb.jdbc.MariaDbDataSource;

/**
 * Tests that need no database.
 * 
 * @author Peter Werno
 */
public class MarketDataCompileTest {
    private static final String START = "<script xmlns='https://fimalib.org/ns/script/2'>";
    private static final String VARIABLES = "<variable name='x' type='double' value='0'/>"
            + "<variable name='s' type='string' value='&apos;&apos;'/><variable name='d' type='date' value='date(&apos;2026-12-23&apos;)'/>";

    private static Script compile(String body) throws SQLException {
        // Nothing listens on this port
        return ScriptEngine.builder().add(new SimulationBlock())
                .add(new MarketDataBlock(new MariaDbDataSource("jdbc:mariadb://127.0.0.1:1/?connectTimeout=1000"), 1)).build()
                .compile(START + body + "</script>");
    }

    @ParameterizedTest
    @CsvSource(delimiter = '~', value = {
        "<quote of='1' into='x'/> ~ <quote> is not allowed here",
        "<marketdata tradeDate='d'><quote of='1' into='s'/></marketdata> ~ Variable s must be double",
        "<marketdata tradeDate='d'><quote of='1' into='y'/></marketdata> ~ Unknown variable y",
        "<marketdata tradeDate='d'><quote of='1.5' into='x'/></marketdata> ~ Attribute of must be int",
        "<marketdata tradeDate='d'><quote of='1' source='s' selection='s' into='x'/></marketdata> ~ A selection already contains",
        "<marketdata tradeDate='d'><instrument into='x'/></marketdata> ~ Either code or name",
        "<marketdata tradeDate='d'><bondPrice of='1' into='x'/></marketdata> ~ Either yield or curve",
        "<marketdata tradeDate='d'><bondPrice of='1' yield='1' curve='1' into='x'/></marketdata> ~ Either yield or curve",
        "<marketdata tradeDate='d'><bondPrice of='1' yield='1' spread='1' into='x'/></marketdata> ~ spread needs a curve",
        "<marketdata tradeDate='d'><beta of='1' market='2' from='d' into='x' alpha='x'/></marketdata> ~ alpha needs riskFree",
        "<marketdata tradeDate='d'><swapRate convention='s' discountCurve='1' into='x'/></marketdata> ~ Either term or end",
        "<marketdata tradeDate='d'><swapRate convention='s' discountCurve='1' term='1' fixings='[1.0]' into='x'/></marketdata> ~ fixingDates and fixings belong",
        "<marketdata tradeDate='d'><swapRate convention='s' discountCurve='1' term='1' fixingDates='[d]' fixings='[1.0]' fixingSource='s' into='x'/></marketdata> ~ fixingSource is for",
        "<marketdata tradeDate='d'><cheapestToDeliver bonds='[1]' prices='[1.0]' delivery='d' method='s' into='x'/></marketdata> ~ Either futurePrice or repoRate",
        "<marketdata tradeDate='d'><optionValue type='s' style='s' spot='1' strike='1' expiry='d' volatility='1' curve='1' dividends='[1.0]' into='x'/></marketdata> ~ dividendDates and dividends belong",
        "<marketdata tradeDate='d'><swaptionValue convention='s' expiry='d' strike='1' notional='1' payFixed='true' volatility='1' volatilityType='s' discountCurve='1' into='x'/></marketdata> ~ Either term or end",
        "<marketdata tradeDate='d'><capValue convention='s' type='s' start='d' end='d' strike='1' notional='1' volatility='1' discountCurve='1' forwardCurve='1' into='x'/></marketdata> ~ volatilityType",
        "<marketdata/> ~ tradeDate",
        "<procedure name='p'><quote of='1' into='x'/></procedure> ~ <quote> is not allowed here"})
    public void testInvalidScripts(String body, String message) {
        ScriptException ex = assertThrows(ScriptException.class, () -> compile(VARIABLES + body));
        assertTrue(ex.getMessage().contains(message), ex.getMessage());
    }

    /** Several threads must not share the connection. */
    @Test
    public void testNotInsideSimulation() {
        String simulation = "<marketdata tradeDate='d'><simulation paths='10' seed='1' years='1' steps='1'><normal name='z'/>"
                + "<timestep>%s</timestep><result name='r' value='z'/><mean of='r' into='x'/></simulation></marketdata>";
        for (String command : List.of("<quote of='1' into='x'/>", "<marketdata tradeDate='d'/>")) {
            ScriptException ex = assertThrows(ScriptException.class, () -> compile(VARIABLES + simulation.formatted(command)));
            assertTrue(ex.getMessage().contains("is not allowed here"), ex.getMessage());
        }
    }

    @Test
    public void testDatabaseErrorHidesDetails() throws SQLException {
        Script script = compile(VARIABLES + "<try><marketdata tradeDate='d'/><catch message='m'><out name='m' value='m'/></catch></try>");
        assertEquals("Market data cannot be read from the database", script.run().values().get("m"));
    }

    @Test
    public void testCommandLine() throws SQLException {
        Script script = compile("<variable name='d' type='date' value='date(&apos;2026-12-23&apos;)' input='true'/>"
                + "<variable name='n' type='int' value='1' input='true'/><out name='d' value='d + n'/>");
        assertEquals("d: 2026-01-07\n", Main.format(script.run(Main.inputs(script, List.of("d=2026-01-02", "n=5"))).values()));
        assertThrows(ScriptException.class, () -> Main.inputs(script, List.of("n=1.5")));
        assertThrows(ScriptException.class, () -> Main.inputs(script, List.of("unknown=1")));

        Map<String, Object> results = new LinkedHashMap<>();
        results.put("a", List.of(1L, 2L));
        results.put("total", 3.5);
        results.put("b", List.of(LocalDate.of(2026, 1, 2)));
        assertEquals("total: 3.5\na\tb\n1\t2026-01-02\n2\t\n", Main.format(results));

        assertEquals("", Main.formatSources(List.of()));
        assertEquals("\nSources of the data:\n- A, https://example.org/ (Source: A)\n- B\n", Main.formatSources(List.of(
                new SourceReference("A", "https://example.org/", "Source: A"), new SourceReference("B", null, null))));
    }
}
