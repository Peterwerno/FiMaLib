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

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import static org.junit.jupiter.api.Assertions.*;

/**
 * 
 * @author Peter Werno
 */
public class FormulaTest {
    private static Object calculate(String formula) {
        String escaped = formula.replace("&", "&amp;").replace("<", "&lt;").replace("\"", "&quot;");
        ScriptResult result = ScriptEngine.builder().build().compile(
                "<script xmlns=\"https://fimalib.org/ns/script/2\">"
                + "<variable name=\"x\" type=\"double\" value=\"5\"/><variable name=\"n\" type=\"int\" value=\"5\"/>"
                + "<variable name=\"d\" type=\"date\" value=\"date('2026-12-24')\"/>"
                + "<function name=\"twice\" args=\"a\" value=\"2*a\"/><function name=\"minus\" args=\"a, x\" value=\"a - x\"/>"
                + "<out name=\"result\" value=\"" + escaped + "\"/></script>").run();
        return result.values().get("result");
    }

    @ParameterizedTest
    @CsvSource(delimiter = ';', quoteCharacter = '~', value = {
        "1+2*3 ; 7", "(1+2)*3 ; 9", "8/4/2 ; 1", "x-2-1 ; 2", "7/2 ; 3.5",
        "2^3^2 ; 512", "-x^2 ; -25", "2^-1 ; 0.5", "2*-3 ; -6", "--3 ; 3", "+3 ; 3",
        "1e-3 ; 0.001", "1.5E+2 ; 150", ".5 ; 0.5", "1e0 ; 1",
        "sqrt(4) ; 2", "ln(exp(2)) ; 2", "log(1000) ; 3", "abs(-3) ; 3", "sgn(-2.5) ; -1",
        "int(-2.7) ; -2", "round(2.5) ; 3", "round(-2.5) ; -3", "round(0.49999999999999994) ; 0",
        "min(3, 1, 2) ; 1", "max(3, 1, 2) ; 3", "if(x>3, 1, 2) ; 1", "if(x lt 3, 1, 2) ; 2",
        "sum(i, 1, 4, i^2) ; 30", "prod(i, 1, 5, i) ; 120", "sum(i, 1, 3, sum(j, 1, i, j)) ; 10", "sum(i, 2, 1, i) ; 0",
        "twice(x) ; 10", "twice(twice(x)) ; 20", "minus(minus(9, 1), minus(5, 2)) ; 5", "minus(x, 1) ; 4",
        "d - date('2026-01-01') ; 357", "day(d + 8) ; 1", "year(d + 8) ; 2027", "month(d) ; 12", "len('abc' + 'de') ; 5"})
    void testNumbers(String formula, double expected) {
        assertEquals(expected, ((java.lang.Number) calculate(formula)).doubleValue(), 1e-12);
    }

    @ParameterizedTest
    @CsvSource(delimiter = ';', quoteCharacter = '~', value = {
        "x<6&&x>1 ; true", "x lt 6 and x gt 1 ; true", "!(x>1) ; false", "not x gt 1 ; false", "not not true ; true",
        "x>9||x==5 ; true", "true or false and false ; true", "true ## true ; false", "true xor false ; true",
        "x<=5 ; true", "x>=5.1 ; false", "x!=5 ; false", "x eq n ; true", "'a' == 'a' ; true", "'a' ne 'a' ; false",
        "d lt date('2027-01-01') ; true", "true == false ; false"})
    void testBooleans(String formula, boolean expected) {
        assertEquals(expected, calculate(formula));
    }

    @ParameterizedTest
    @CsvSource(delimiter = ';', quoteCharacter = '~', value = {
        "1,5+1 ; Unexpected ','", "12abc ; Invalid number", "1.2.3 ; Invalid number", "1e ; Invalid number", "1e999 ; too large",
        "unknown+1 ; Unknown variable unknown", "unknown(1) ; Unknown function unknown", "sin(0)+ ; ends too early",
        "(1+2 ; Expected ')'", "1+2) ; Unexpected ')'", "x=5 ; Unexpected '='", "1 < 2 < 3 ; cannot be chained",
        "x and true ; Expected boolean", "'a' + 1 ; Cannot add", "'a' < 'b' ; Cannot compare", "'a ; not closed",
        "twice(1, 2) ; needs 1 argument", "sqrt() ; needs one argument", "sum(i, 1, 2.5, i) ; Expected int",
        "date('24.12.2026') ; Invalid date", "sqrt(-1) ; not a finite", "1/0 ; not a finite", "sqrt(-1) gt 0 ; undefined number",
        "lt ; Unexpected 'lt'", "$ ; Unexpected '$'"})
    void testErrors(String formula, String message) {
        ScriptException ex = assertThrows(ScriptException.class, () -> calculate(formula));
        assertTrue(ex.getMessage().contains(message), ex.getMessage());
        assertEquals(1, ex.getLine());
    }
}
