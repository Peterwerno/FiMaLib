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
    void testRepeatedRunsAreIndependent() {
        Script script = compile("<variable name='a' type='int' value='1'/><assign name='a' value='a + 1'/><out value='a'/>");
        assertEquals(script.run(), script.run());
    }
}
