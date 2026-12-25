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

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;

/**
 * Scripts that try to escape or to block the computer.
 * 
 * @author Peter Werno
 */
@Timeout(30)
public class ScriptSecurityTest {
    private static final String START = "<script xmlns='https://fimalib.org/ns/script/2'>";

    private static ScriptException assertRejected(ScriptLimits limits, String source) {
        return assertThrows(ScriptException.class,
                () -> ScriptEngine.builder().limits(limits).build().compile(source).run());
    }

    private static ScriptException assertRejected(String source) {
        return assertRejected(ScriptLimits.defaults(), source);
    }

    private static void assertMessage(String expected, ScriptException ex) {
        assertTrue(ex.getMessage().contains(expected), ex.getMessage());
    }

    @Test
    void testDocumentTypes(@TempDir Path folder) throws Exception {
        Path secret = Files.writeString(folder.resolve("secret.txt"), "secret");
        String external = "<!DOCTYPE script [<!ENTITY e SYSTEM '" + secret.toUri() + "'>]>" + START + "&e;</script>";
        assertMessage("DOCTYPE", assertRejected(external));

        String expansion = "<!DOCTYPE script [<!ENTITY a '1111111111'><!ENTITY b '&a;&a;&a;&a;'>]>" + START
                + "<out value='&b;'/></script>";
        assertMessage("DOCTYPE", assertRejected(expansion));
    }

    @Test
    void testSchemaLocationIsIgnored() {
        // Would otherwise fail, because the address cannot be reached
        String source = "<script xmlns='https://fimalib.org/ns/script/2' xmlns:xsi='http://www.w3.org/2001/XMLSchema-instance'"
                + " xsi:schemaLocation='https://fimalib.org/ns/script/2 file:///missing.xsd'><out value='1'/></script>";
        assertEquals(1, ScriptEngine.builder().build().compile(source).run().getDouble("1"), 0);
    }

    @Test
    void testInclude() {
        assertRejected(START + "<xi:include xmlns:xi='http://www.w3.org/2001/XInclude' href='file:///etc/hosts' parse='text'/></script>");
    }

    @Test
    void testEndlessLoops() {
        ScriptLimits operations = ScriptLimits.defaults().withMaxOperations(1_000_000);
        ScriptLimits time = ScriptLimits.defaults().withMaxDuration(Duration.ofMillis(100));
        String[] loops = {
            "<while test='true'/>",
            "<for variable='i' start='1' end='9007199254740992'/>",
            "<out value='sum(i, 1, 9007199254740992, 1)'/>",
            "<variable name='s' type='int' value='0'/><while test='true'><assign name='s' value='1 - s'/></while>"};
        for (String loop : loops) {
            ScriptException ex = assertRejected(operations, START + loop + "</script>");
            assertInstanceOf(ScriptLimitException.class, ex);
            assertTrue(ex.getMessage().contains("operations"), ex.getMessage());

            ex = assertRejected(time, START + loop + "</script>");
            assertInstanceOf(ScriptLimitException.class, ex);
            assertTrue(ex.getMessage().contains("Time limit"), ex.getMessage());
        }
    }

    @Test
    void testInterruption() throws Exception {
        Script script = ScriptEngine.builder().build().compile(START + "<while test='true'/></script>");
        ScriptException[] result = new ScriptException[1];
        Thread thread = new Thread(() -> result[0] = assertThrows(ScriptException.class, script::run));
        thread.start();
        thread.interrupt();
        thread.join(10_000);
        assertFalse(thread.isAlive());
        assertInstanceOf(ScriptLimitException.class, result[0]);
    }

    @Test
    void testExponentialFunctions() {
        // Each function calls the previous one twice: 2^60 calls
        StringBuilder source = new StringBuilder(START + "<function name='f0' args='x' value='x'/>");
        for (int i = 1; i <= 60; i++) {
            source.append("<function name='f" + i + "' args='x' value='f" + (i - 1) + "(x) + f" + (i - 1) + "(x)'/>");
        }
        source.append("<out value='f60(1)'/></script>");
        assertInstanceOf(ScriptLimitException.class,
                assertRejected(ScriptLimits.defaults().withMaxOperations(1_000_000), source.toString()));
    }

    @Test
    void testGrowingString() {
        String source = START + "<variable name='s' type='string' value=\"'aaaaaaaa'\"/>"
                + "<while test='true'><assign name='s' value='s + s'/></while></script>";
        assertMessage("String is too long", assertRejected(source));
    }

    @Test
    void testLimitsCannotBeCaught() {
        ScriptLimits limits = ScriptLimits.defaults().withMaxOperations(1_000_000);
        String endless = "<while test='true'/>";
        String[] sources = {
            "<try>" + endless + "<catch><out value='1'/></catch></try>",
            "<try>" + endless + "<finally>" + endless + "</finally></try>",
            "<while test='true'><try>" + endless + "<catch/></try></while>",
            "<while test='true'><try><throw message=\"'again'\"/><catch/></try></while>"};
        for (String source : sources) {
            assertInstanceOf(ScriptLimitException.class, assertRejected(limits, START + source + "</script>"));
        }
    }

    @Test
    void testMemory() {
        ScriptLimits limits = ScriptLimits.defaults().withMaxMemoryBytes(10_000_000);
        String list = "<variable name='x' type='int[]' value='[1]'/>";
        String[] sources = {
            // One list that grows, also with texts
            list + "<while test='true'><append name='x' value='1'/></while>",
            "<variable name='s' type='string[]' value='[]'/><variable name='t' type='string' value=\"'" + "a".repeat(1000) + "'\"/>"
                + "<while test='true'><append name='s' value='t + t'/></while>",
            // Copies in nested loops, each of them fits
            list + "<for variable='i' start='2' end='500000'><append name='x' value='i'/></for>"
                + "<foreach variable='a' in='x'><foreach variable='b' in='x'><foreach variable='c' in='x'/></foreach></foreach>",
            // Results count as well
            list + "<for variable='i' start='2' end='200000'><append name='x' value='i'/></for><out value='x'/><out name='y' value='x'/>"};
        for (String source : sources) {
            ScriptException ex = assertRejected(limits, START + source + "</script>");
            assertInstanceOf(ScriptLimitException.class, ex);
            assertMessage("Memory limit", ex);
        }
    }

    @Test
    void testMemoryIsReturned() {
        // Uses the same variables again and again, never more than 1 MB
        ScriptLimits limits = ScriptLimits.defaults().withMaxMemoryBytes(1_000_000);
        ScriptEngine.builder().limits(limits).build().compile(START
                + "<for variable='i' start='1' end='200'><variable name='x' type='int[]' value='[]'/>"
                + "<for variable='j' start='1' end='5000'><append name='x' value='j'/></for>"
                + "<try><foreach variable='k' in='x'><throw message=\"'stop'\"/></foreach><catch/></try></for></script>").run();
    }

    @Test
    void testNestedProcedures() {
        // Each procedure calls the previous one
        StringBuilder chain = new StringBuilder(START + "<procedure name='p0'/>");
        for (int i = 1; i <= 1000; i++) {
            chain.append("<procedure name='p" + i + "'><call procedure='p" + (i - 1) + "'/></procedure>");
        }
        assertMessage("nested too deeply", assertRejected(chain + "</script>"));

        // The deepest allowed nesting still runs, and 2^60 calls are stopped
        StringBuilder tree = new StringBuilder(START + "<procedure name='p0'/>");
        for (int i = 1; i <= 190; i++) {
            String call = "<call procedure='p" + (i - 1) + "'/>";
            tree.append("<procedure name='p" + i + "'>" + (i > 130 ? call + call : call) + "</procedure>");
        }
        assertInstanceOf(ScriptLimitException.class,
                assertRejected(ScriptLimits.defaults().withMaxOperations(1_000_000), tree + "<call procedure='p190'/></script>"));
    }

    @Test
    void testNesting() {
        String[] formulas = {
            "(".repeat(1900) + "1" + ")".repeat(1900),
            "1" + "+1".repeat(1900),
            "2" + "^2".repeat(1900),
            "abs(".repeat(700) + "1" + ")".repeat(700)};
        for (String formula : formulas) {
            assertMessage("nested too deeply", assertRejected(START + "<out value='" + formula + "'/></script>"));
        }

        assertMessage("nested too deeply", assertRejected(START + "<while test='false'>".repeat(5000) + "</while>".repeat(5000) + "</script>"));

        // Each function calls the previous one
        StringBuilder chain = new StringBuilder(START + "<function name='f0' args='x' value='x'/>");
        for (int i = 1; i <= 2000; i++) chain.append("<function name='f" + i + "' args='x' value='f" + (i - 1) + "(x)'/>");
        assertMessage("nested too deeply", assertRejected(chain + "</script>"));
    }

    @Test
    void testSize() {
        assertMessage("larger than", assertRejected(START + "<!--" + "x".repeat(1 << 20) + "--></script>"));
        assertMessage("elements", assertRejected(START + "<out value='1'/>".repeat(10_001) + "</script>"));
        assertMessage("too long", assertRejected(START + "<out value='1" + " ".repeat(4000) + "'/></script>"));
    }
}
