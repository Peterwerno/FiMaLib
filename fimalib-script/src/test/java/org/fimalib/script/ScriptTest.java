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

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/**
 * 
 * @author Peter Werno
 */
public class ScriptTest {
    private static Script compile(String... lines) {
        return ScriptEngine.builder().build().compile(
                "<script xmlns='https://fimalib.org/ns/script/2'>\n" + String.join("\n", lines) + "\n</script>");
    }

    private static ScriptException assertInvalid(int line, String message, String... lines) {
        ScriptException ex = assertThrows(ScriptException.class, () -> compile(lines).run());
        assertTrue(ex.getMessage().contains(message), ex.getMessage());
        assertEquals(line, ex.getLine());
        return ex;
    }

    @Test
    void testLoops() {
        ScriptResult result = compile(
                "<variable name='a' type='int' value='0'/><variable name='b' type='int' value='0'/><variable name='c' type='int' value='1'/>",
                "<for variable='i' start='1' end='10'><assign name='a' value='a + i'/></for>",
                "<for variable='i' start='10' end='1' step='-3'><assign name='b' value='b + i'/></for>",
                "<while test='c lt 1000'><variable name='old' type='int' value='c'/><assign name='c' value='old * 2'/></while>",
                "<out value='a'/><out value='b'/><out name='power' value='c'/>").run();
        assertEquals(Map.of("a", 55L, "b", 22L, "power", 1024L), result.values());
        assertEquals(1024, result.getDouble("power"), 0);
        assertThrows(IllegalArgumentException.class, () -> result.getDouble("missing"));
    }

    @Test
    void testConditions() {
        Script script = compile("<variable name='x' type='int' value='1' input='true'/>",
                "<variable name='text' type='string' value=\"''\"/>",
                "<switch value='x'><case value='1'><assign name='text' value=\"'one'\"/></case>",
                "<case value='2'><assign name='text' value=\"'two'\"/></case>",
                "<default><if test='x gt 9'><then><assign name='text' value=\"'large'\"/></then>",
                "<else><assign name='text' value=\"'other'\"/></else></if></default></switch><out value='text'/>");
        assertEquals("one", script.run().values().get("text"));
        assertEquals("two", script.run(Map.of("x", 2)).values().get("text"));
        assertEquals("other", script.run(Map.of("x", 3)).values().get("text"));
        assertEquals("large", script.run(Map.of("x", 10)).values().get("text"));
    }

    @Test
    void testInputs() {
        Script script = compile("<variable name='d' type='date' value=\"date('2026-01-01')\" input='true'/>",
                "<variable name='r' type='double' value='0.02' input='true'/><variable name='n' type='int' value='1' input='true'/>",
                "<variable name='flag' type='boolean' value='false' input='true'/><variable name='s' type='string' value=\"'a'\" input='true'/>",
                "<variable name='fixed' type='int' value='1'/>",
                "<out value='d'/><out value='r'/><out value='n'/><out value='flag'/><out value='s'/>");
        LocalDate date = LocalDate.of(2027, 3, 4);
        Map<String, Object> inputs = Map.of("d", date, "r", 3, "n", 7L, "flag", true, "s", "b");
        assertEquals(inputs.keySet(), script.getInputs());
        assertEquals(Map.of("d", date, "r", 3.0, "n", 7L, "flag", true, "s", "b"), script.run(inputs).values());
        assertThrows(ScriptException.class, () -> script.run(Map.of("fixed", 2)));
        assertThrows(ScriptException.class, () -> script.run(Map.of("n", 1.5)));
        assertThrows(ScriptException.class, () -> script.run(Map.of("d", "2026-01-01")));
    }

    @Test
    void testErrorsBeforeRunning() {
        assertInvalid(3, "Unknown variable b", "<variable name='a' type='int' value='1'/>", "<assign name='a' value='b'/>");
        assertInvalid(2, "use int() or round()", "<variable name='a' type='int' value='1/2'/>");
        assertInvalid(3, "already defined", "<variable name='a' type='int' value='1'/>", "<variable name='a' type='int' value='1'/>");
        assertInvalid(3, "Unknown variable a", "<if test='true'><then><variable name='a' type='int' value='1'/></then></if>", "<out value='a'/>");
        assertInvalid(2, "cannot be changed", "<for variable='i' start='1' end='2'><assign name='i' value='1'/></for>");
        assertInvalid(2, "cannot call itself", "<function name='f' args='x' value='f(x)'/>");
        assertInvalid(2, "Unknown function g", "<function name='f' args='x' value='g(x)'/>", "<function name='g' args='x' value='f(x)'/>");
        assertInvalid(2, "built-in", "<function name='exp' args='x' value='x'/>");
        assertInvalid(2, "used twice", "<function name='f' args='x, x' value='x'/>");
        assertInvalid(2, "top of the script", "<if test='true'><then><function name='f' args='x' value='x'/></then></if>");
        assertInvalid(2, "reserved word", "<variable name='and' type='int' value='1'/>");
        assertInvalid(2, "file", "<file name='x'/>");
        assertInvalid(2, "vlaue", "<variable name='a' type='int' vlaue='1'/>");
    }

    @Test
    void testErrorsWhileRunning() {
        assertInvalid(3, "not a finite", "<variable name='a' type='double' value='0'/>", "<assign name='a' value='1/a'/>");
        assertInvalid(2, "Step", "<for variable='i' start='1' end='2' step='0'/>");
        assertInvalid(2, "whole number", "<variable name='a' type='int' value='9007199254740992 * 9007199254740992'/>");
    }

    @Test
    void testLists() {
        ScriptResult result = compile(
                "<variable name='x' type='double[]' value='[1, 2.5, 3]'/><variable name='copy' type='double[]' value='x'/>",
                "<assign name='x' index='2' value='20'/><append name='x' value='x[1] + len(x)'/>",
                "<variable name='n' type='int[]' value='[]'/><for variable='i' start='1' end='4'><append name='n' value='i*i'/></for>",
                "<variable name='widened' type='double[]' value='n'/><variable name='names' type='string[]' value=\"['a', 'b']\"/>",
                "<assign name='names' index='1' value=\"names[2] + 'c'\"/>",
                "<out value='x'/><out value='copy'/><out value='n'/><out value='widened'/><out value='names'/><out name='none' value='[]'/>",
                "<out name='sums' value='[total(x), min(x), max(x), total(if(n[1] gt 0, n, [0]))]'/>").run();
        assertEquals(List.of(1.0, 20.0, 3.0, 4.0), result.values().get("x"));
        assertEquals(List.of(1.0, 2.5, 3.0), result.values().get("copy"));
        assertEquals(List.of(1L, 4L, 9L, 16L), result.values().get("n"));
        assertEquals(List.of(1.0, 4.0, 9.0, 16.0), result.values().get("widened"));
        assertEquals(List.of("bc", "b"), result.values().get("names"));
        assertEquals(List.of(), result.values().get("none"));
        assertEquals(List.of(28.0, 1.0, 20.0, 30.0), result.values().get("sums"));
    }

    @Test
    void testForeach() {
        // The loop uses the list as it was at the start
        ScriptResult result = compile("<variable name='x' type='int[]' value='[1, 2, 3]'/><variable name='s' type='int' value='0'/>",
                "<foreach variable='e' in='x'><append name='x' value='e * 10'/><assign name='s' value='s + e'/></foreach>",
                "<variable name='last' type='date' value=\"date('2000-01-01')\"/>",
                "<foreach variable='d' in=\"[date('2026-01-01'), date('2027-01-01')]\"><assign name='last' value='d'/></foreach>",
                "<out value='x'/><out value='s'/><out value='last'/>").run();
        assertEquals(List.of(1L, 2L, 3L, 10L, 20L, 30L), result.values().get("x"));
        assertEquals(6L, result.values().get("s"));
        assertEquals(LocalDate.of(2027, 1, 1), result.values().get("last"));
    }

    @Test
    void testListErrors() {
        String x = "<variable name='x' type='int[]' value='[1, 2]'/>";
        assertInvalid(3, "Index 3 is not between 1 and 2", x, "<out value='x[3]'/>");
        assertInvalid(3, "Index 0 is not between", x, "<assign name='x' index='0' value='1'/>");
        assertInvalid(3, "must be int, but is double", x, "<append name='x' value='1.5'/>");
        assertInvalid(3, "Expected int", x, "<out value='x[1.5]'/>");
        assertInvalid(3, "Cannot compare", x, "<out value='x eq x'/>");
        assertInvalid(3, "Cannot add", x, "<out value='x + 1'/>");
        assertInvalid(3, "cannot be a list", x, "<switch value='x'><case value='x'/></switch>");
        assertInvalid(2, "same type", "<out value=\"[1, 'a']\"/>");
        assertInvalid(2, "cannot contain lists", "<out value='[[1]]'/>");
        assertInvalid(2, "not a finite", "<out value='[1/0]'/>");
        assertInvalid(2, "list is empty", "<variable name='y' type='double[]' value='[]'/><out value='max(y)'/>");
        assertInvalid(2, "not a list", "<variable name='y' type='int' value='1'/><append name='y' value='1'/>");
        assertInvalid(2, "Expected a list", "<variable name='y' type='int' value='1'/><out value='y[1]'/>");
        assertInvalid(2, "must be a list", "<foreach variable='y' in='1'/>");
    }

    @Test
    void testListInputs() {
        Script script = compile("<variable name='x' type='double[]' value='[1]' input='true'/><out value='x'/>");
        assertEquals(List.of(2.0, 3.5), script.run(Map.of("x", List.of(2, 3.5))).values().get("x"));
        assertThrows(ScriptException.class, () -> script.run(Map.of("x", List.of("a"))));
        assertThrows(ScriptException.class, () -> script.run(Map.of("x", 1)));
    }

    private static final String ANNUITY = "<procedure name='annuity'><parameter name='rate' type='double'/>"
            + "<parameter name='years' type='int' value='2'/><parameter name='payment' type='double' value='100 * years'/>"
            + "<parameter name='result' type='double' value='0' output='true'/><parameter name='flows' type='double[]' value='[]' output='true'/>"
            + "<for variable='i' start='1' end='years'><assign name='result' value='result + payment / (1 + rate)^i'/>"
            + "<append name='flows' value='payment'/></for></procedure>";

    @Test
    void testProcedures() {
        ScriptResult result = compile("<variable name='rate' type='double' value='9'/>", ANNUITY,
                "<variable name='a' type='double' value='0'/><variable name='b' type='double' value='0'/><variable name='f' type='double[]' value='[7]'/>",
                "<call procedure='annuity'><argument name='rate' value='0.1'/><argument name='result' into='a'/><argument name='flows' into='f'/></call>",
                "<call procedure='annuity'><argument name='result' into='b'/><argument name='payment' value='a'/>"
                + "<argument name='years' value='1'/><argument name='rate' value='1'/></call>",
                "<out value='a'/><out value='b'/><out value='f'/><out value='rate'/>").run();
        double a = 200 / 1.1 + 200 / 1.21;
        assertEquals(a, result.getDouble("a"), 1e-12);
        assertEquals(a / 2, result.getDouble("b"), 1e-12);
        assertEquals(List.of(200.0, 200.0), result.values().get("f"));
        assertEquals(9, result.getDouble("rate"), 0);
    }

    @Test
    void testProcedureErrors() {
        String x = "<variable name='x' type='int' value='1'/>";
        assertInvalid(2, "Unknown procedure p", "<call procedure='p'/>");
        assertInvalid(2, "cannot call itself", "<procedure name='p'><call procedure='p'/></procedure>");
        assertInvalid(3, "already defined", "<procedure name='p'/>", "<procedure name='p'/>");
        assertInvalid(3, "defined outside", x, "<procedure name='p'><assign name='x' value='2'/></procedure>");
        assertInvalid(2, "top of the script", "<if test='true'><then><procedure name='p'/></then></if>");
        assertInvalid(2, "needs a starting value", "<procedure name='p'><parameter name='r' type='int' output='true'/></procedure>");
        assertInvalid(3, "rate is missing", ANNUITY, "<call procedure='annuity'/>");
        assertInvalid(3, "no parameter z", ANNUITY, "<call procedure='annuity'><argument name='z' value='1'/></call>");
        assertInvalid(3, "given twice", ANNUITY,
                "<call procedure='annuity'><argument name='rate' value='1'/><argument name='rate' value='1'/></call>");
        assertInvalid(3, "needs into", ANNUITY, "<call procedure='annuity'><argument name='rate' value='1'/><argument name='result' value='1'/></call>");
        assertInvalid(3, "needs value", ANNUITY + x, "<call procedure='annuity'><argument name='rate' into='x'/></call>");
        assertInvalid(3, "must be double, but is int", ANNUITY + x,
                "<call procedure='annuity'><argument name='rate' value='1'/><argument name='result' into='x'/></call>");
    }

    @Test
    void testTry() {
        ScriptResult result = compile("<variable name='log' type='string[]' value='[]'/><variable name='zero' type='double' value='0'/>",
                "<try><append name='log' value=\"'body'\"/>",
                "<assign name='zero' value='1/zero'/><append name='log' value=\"'never'\"/>",
                "<catch message='m' line='n'><append name='log' value='m'/><out name='line' value='n'/></catch>",
                "<finally><append name='log' value=\"'finally'\"/></finally></try>",
                "<try><append name='log' value=\"'good'\"/><catch><append name='log' value=\"'never'\"/></catch></try>",
                "<try><try><throw message=\"'own'\"/><finally><append name='log' value=\"'inner'\"/></finally></try>",
                "<catch message='m'><append name='log' value='m'/></catch></try>",
                "<out value='log'/>").run();
        assertEquals(List.of("body", "Value of zero is not a finite number (Infinity)", "finally", "good", "inner", "own"),
                result.values().get("log"));
        assertEquals(4L, result.values().get("line"));

        assertInvalid(2, "own message", "<throw message=\"'own message'\"/>");
        assertInvalid(3, "second", "<try><throw message=\"'first'\"/><catch>", "<throw message=\"'second'\"/></catch></try>");
        assertInvalid(2, "needs <catch> or <finally>", "<try/>");
    }

    @Test
    void testRepeatedRunsAreIndependent() {
        Script script = compile("<variable name='a' type='int' value='1'/><assign name='a' value='a + 1'/><out value='a'/>");
        assertEquals(script.run(), script.run());
    }
}
