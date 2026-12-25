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

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import org.fimalib.script.Script;
import org.fimalib.script.ScriptEngine;
import org.fimalib.script.ScriptException;
import org.fimalib.script.ScriptLimitException;
import org.fimalib.script.ScriptLimits;
import org.fimalib.script.ScriptResult;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import static org.junit.jupiter.api.Assertions.*;

/**
 * 
 * @author Peter Werno
 */
@Timeout(60)
public class SimulationTest {
    private static final String VARIABLES = "<script xmlns='https://fimalib.org/ns/script/2'>"
            + "<variable name='m' type='double' value='0'/><variable name='e' type='double' value='0'/>"
            + "<variable name='q' type='double' value='0'/>";

    private static ScriptEngine.Builder engine() {
        return ScriptEngine.builder().add(new SimulationBlock());
    }

    private static ScriptResult run(ScriptEngine.Builder engine, String text) {
        return engine.build().compile(VARIABLES + text + "<out value='m'/><out value='e'/><out value='q'/></script>").run();
    }

    private static String simulation(String attributes, String content) {
        return "<simulation " + attributes + ">" + content + "</simulation>";
    }

    private static ScriptException assertFails(String message, ScriptLimits limits, String text) {
        ScriptException ex = assertThrows(ScriptException.class, () -> run(engine().limits(limits), text));
        assertTrue(ex.getMessage().contains(message), ex.getMessage());
        assertEquals(1, ex.getLine());
        return ex;
    }

    private static ScriptException assertFails(String message, String text) {
        return assertFails(message, ScriptLimits.defaults(), text);
    }

    private static ScriptResult runFloater(double floor, double cap, double maxError) throws Exception {
        String source = new String(SimulationTest.class.getResourceAsStream("floater.xml").readAllBytes(), StandardCharsets.UTF_8);
        source = replace(source, "value=\"0.015\"", "value=\"" + floor + "\"");
        source = replace(source, "value=\"0.035\"", "value=\"" + cap + "\"");
        source = replace(source, "error gt 0.003", "error gt " + maxError);

        return engine().build().compile(source).run();
    }

    private static String replace(String text, String before, String after) {
        assertTrue(text.contains(before));
        return text.replace(before, after);
    }

    private static void assertPrice(double expected, ScriptResult result, double maxError) {
        assertTrue(result.getDouble("error") <= maxError);
        assertEquals(expected, result.getDouble("price"), 4 * result.getDouble("error"));
    }

    // Closed formulas for the Vasicek model, caplets and floorlets as options on zero bonds

    private static final double A = 0.2, B = 0.03, SIGMA = 0.01, R0 = 0.025;

    private static double duration(double t) {
        return (1 - Math.exp(-A * t)) / A;
    }

    private static double zeroBond(double t) {
        double d = duration(t);
        return Math.exp((d - t) * (B - SIGMA * SIGMA / (2 * A * A)) - SIGMA * SIGMA * d * d / (4 * A) - d * R0);
    }

    @Test
    void testFloaterWithoutLimits() throws Exception {
        assertPrice(100, runFloater(-9, 9, 0.003), 0.003);
    }

    @Test
    void testFixedCoupon() throws Exception {
        double expected = 100 * zeroBond(5);
        for (int i = 1; i <= 10; i++) expected += 1.5 * zeroBond(0.5 * i);
        assertPrice(expected, runFloater(0.03, 0.03, 0.015), 0.015);
    }

    @Test
    void testFloaterWithLimits() throws Exception {
        // Jamshidian (1989), calculated separately with the parameters of the script
        assertPrice(99.66950665, runFloater(0.015, 0.035, 0.005), 0.005);
    }

    @Test
    void testDistribution() {
        ScriptResult result = run(engine(), simulation("paths='100000' seed='1' years='1' steps='4'",
                "<state name='w' start='0'/><normal name='z'/>"
                + "<timestep><next name='w' value='w + sqrt(dt)*z'/></timestep><result name='x' value='w'/>"
                + "<mean of='x' into='m' error='e'/><quantile of='x' level='0.95' into='q'/>"));
        assertEquals(1 / Math.sqrt(100000), result.getDouble("e"), 5e-5);
        assertEquals(0, result.getDouble("m"), 4 * result.getDouble("e"));
        assertEquals(1.6449, result.getDouble("q"), 0.03);
    }

    @Test
    void testUniformNumbersAreIndependent() {
        // E[u1 * u2 * ... * u5] = 1/32, uses more than one block of the generator
        ScriptResult result = run(engine(), simulation("paths='100000' seed='7' years='1' steps='1'",
                "<uniform name='a'/><uniform name='b'/><uniform name='c'/><uniform name='d'/><uniform name='f'/><state name='s' start='0'/>"
                + "<timestep><next name='s' value='a*b*c*d*f'/></timestep><result name='x' value='s'/><mean of='x' into='m' error='e'/>"));
        assertEquals(1.0 / 32, result.getDouble("m"), 4 * result.getDouble("e"));
    }

    @Test
    void testNumberOfThreadsDoesNotMatter() {
        String text = simulation("paths='12345' seed='3' years='2' steps='5'",
                "<state name='s' start='100'/><normal name='z'/><timestep><next name='s' value='s*exp(0.2*sqrt(dt)*z)'/></timestep>"
                + "<result name='x' value='max(s - 100, 0)'/><mean of='x' into='m' error='e'/><quantile of='x' level='0.9' into='q'/>");
        ScriptResult expected = run(engine().parallelism(1), text);
        assertEquals(expected.values(), run(engine().parallelism(2), text).values());
        assertEquals(expected.values(), run(engine().parallelism(7), text).values());
        assertNotEquals(expected.values(), run(engine(), text.replace("seed='3'", "seed='4'")).values());
    }

    @Test
    void testTimeScheduleAndOldValues() {
        // a and b exchange their values in each step, the order of next does not matter
        ScriptResult result = run(engine(), simulation("paths='2' seed='1' years='2' steps='5'",
                "<schedule name='pay' every='2'/><state name='a' start='1'/><state name='b' start='a + 1'/>"
                + "<state name='sum' start='0'/><state name='count' start='0'/>"
                + "<timestep><next name='a' value='b'/><next name='b' value='a'/><next name='sum' value='sum + t'/>"
                + "<if test='pay'><then><next name='count' value='count + 1'/></then></if></timestep>"
                + "<result name='x' value='1000*t + 100*a + 10*b + count'/><result name='y' value='sum'/>"
                + "<mean of='x' into='m'/><mean of='y' into='q'/>"));
        assertEquals(2000 + 200 + 10 + 2, result.getDouble("m"), 1e-9);
        assertEquals(0 + 0.4 + 0.8 + 1.2 + 1.6, result.getDouble("q"), 1e-12);
    }

    private static final String END = "<result name='x' value='s'/><mean of='x' into='m'/>";

    @Test
    void testForbiddenCommands() {
        String attributes = "paths='10' seed='1' years='1' steps='1'";
        String start = "<state name='s' start='0'/>";
        String[][] steps = {
            {"<out value='s'/>", "not allowed here"},
            {"<function name='f' args='x' value='x'/>", "not allowed here"},
            {simulation(attributes, start + "<timestep/>" + END), "not allowed here"},
            {"<assign name='m' value='1'/>", "defined outside"},
            {"<assign name='s' value='1'/>", "cannot be changed"},
            {"<next name='m' value='1'/>", "not a state"}};
        for (String[] step : steps) {
            assertFails(step[1], simulation(attributes, start + "<timestep>" + step[0] + "</timestep>" + END));
        }

        assertFails("not allowed here", "<next name='m' value='1'/>");
        assertFails("Unknown variable z", simulation(attributes, "<normal name='z'/><state name='s' start='z'/><timestep/>" + END));
        assertFails("Unknown result", simulation(attributes, start + "<timestep/><result name='y' value='s'/><mean of='x' into='m'/>"));
    }

    @Test
    void testListsAndProceduresInSimulation() {
        String text = "<variable name='rates' type='double[]' value='[0.1, 0.2]'/>"
                + "<procedure name='grow'><parameter name='value' type='double'/><parameter name='k' type='int'/>"
                + "<parameter name='grown' type='double' value='0' output='true'/>"
                + "<variable name='parts' type='double[]' value='[value, value * rates[k]]'/>"
                + "<assign name='grown' value='total(parts)'/></procedure>"
                + "<procedure name='print'><out value='1'/></procedure><procedure name='indirect'><call procedure='print'/></procedure>"
                + "<call procedure='grow'><argument name='value' value='1'/><argument name='k' value='1'/><argument name='grown' into='e'/></call>"
                + simulation("paths='5000' seed='1' years='2' steps='2'", "<state name='s' start='100'/><uniform name='u'/>"
                + "<timestep><variable name='x' type='double' value='0'/><call procedure='grow'><argument name='value' value='s'/>"
                + "<argument name='k' value='1 + int(t)'/><argument name='grown' into='x'/></call>"
                + "<try><if test='u gt 0.5'><then><throw message=\"'skip'\"/></then></if><next name='s' value='x'/>"
                + "<catch><next name='s' value='x'/></catch></try></timestep>" + END);
        ScriptEngine.Builder small = engine().limits(ScriptLimits.defaults().withMaxMemoryBytes(20_000));
        assertEquals(132, run(small, text).getDouble("m"), 1e-9);
        assertEquals(1.1, run(small, text).getDouble("e"), 1e-12);

        for (String name : new String[] {"print", "indirect"}) {
            assertFails("not allowed here", text.replace("<timestep>", "<timestep><call procedure='" + name + "'/>"));
        }
        assertFails("defined outside", text.replace("<timestep>", "<timestep><append name='rates' value='1'/>"));
        assertFails("Memory limit", text.replace("<timestep>",
                "<timestep><variable name='l' type='double[]' value='[]'/><while test='true'><append name='l' value='1'/></while>"));
    }

    @Test
    void testInvalidValues() {
        String content = "<state name='s' start='0'/><timestep/>" + END;
        assertFails("at least two paths", simulation("paths='1' seed='1' years='1' steps='1'", content));
        assertFails("Number of steps", simulation("paths='10' seed='1' years='1' steps='0'", content));
        assertFails("years must be positive", simulation("paths='10' seed='1' years='0' steps='1'", content));
        assertFails("not a finite number", simulation("paths='5000' seed='1' years='1' steps='1'",
                "<state name='s' start='0'/><timestep><next name='s' value='1/s'/></timestep>" + END));
        assertFails("Result of path", simulation("paths='10' seed='1' years='1' steps='1'",
                "<state name='s' start='0'/><timestep/><result name='x' value='1/s'/><mean of='x' into='m'/>"));
    }

    @Test
    void testLimits() {
        ScriptLimits limits = ScriptLimits.defaults();
        String content = "<state name='s' start='0'/><timestep/>" + END;

        // Rejected before the first path
        long start = System.nanoTime();
        assertInstanceOf(ScriptLimitException.class, assertFails("operations",
                simulation("paths='2000000000' seed='1' years='1' steps='2000000000'", content)));
        assertInstanceOf(ScriptLimitException.class, assertFails("Memory limit",
                simulation("paths='2000000000' seed='1' years='1' steps='1'",
                        content + "<quantile of='x' level='0.5' into='q'/>")));
        assertTrue(System.nanoTime() - start < 5_000_000_000L);

        // An endless loop in all threads
        String endless = simulation("paths='100000' seed='1' years='1' steps='1'",
                "<state name='s' start='0'/><timestep><while test='true'/></timestep>" + END);
        assertInstanceOf(ScriptLimitException.class,
                assertFails("Time limit", limits.withMaxDuration(Duration.ofMillis(200)), endless));
        assertInstanceOf(ScriptLimitException.class,
                assertFails("operations", limits.withMaxOperations(10_000_000), endless));
    }

    @Test
    void testBuildingBlockMustBeAdded() {
        Script script = engine().build().compile("<script xmlns='https://fimalib.org/ns/script/2'/>");
        assertTrue(script.run().values().isEmpty());
        assertThrows(ScriptException.class, () -> ScriptEngine.builder().build().compile(VARIABLES
                + simulation("paths='10' seed='1' years='1' steps='1'", "<state name='s' start='0'/><timestep/>" + END) + "</script>"));
    }
}
