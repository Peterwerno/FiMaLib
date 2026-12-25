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

import java.time.DateTimeException;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.DoubleBinaryOperator;
import java.util.function.DoubleUnaryOperator;

/**
 * Translates formulas. Numbers always use a decimal point, the comma separates
 * arguments. All names and types are checked here, before a script runs.
 * 
 * From weakest to strongest: or, xor, and, not, comparisons, + -, * /, sign, ^.
 * Powers are evaluated from right to left: 2^3^2 = 2^(3^2), -2^2 = -(2^2).
 * 
 * @author Peter Werno
 */
final class FormulaParser {
    private static final Set<String> RESERVED = Set.of("lt", "le", "gt", "ge", "eq", "ne",
            "and", "or", "xor", "not", "true", "false");

    private static final Map<String, DoubleUnaryOperator> FUNCTIONS = new HashMap<>();

    static {
        FUNCTIONS.put("exp", Math::exp);
        FUNCTIONS.put("ln", Math::log);
        FUNCTIONS.put("log", Math::log10);
        FUNCTIONS.put("sqrt", Math::sqrt);
        FUNCTIONS.put("sin", Math::sin);
        FUNCTIONS.put("cos", Math::cos);
        FUNCTIONS.put("tan", Math::tan);
        FUNCTIONS.put("cot", x -> 1 / Math.tan(x));
        FUNCTIONS.put("sec", x -> 1 / Math.cos(x));
        FUNCTIONS.put("csc", x -> 1 / Math.sin(x));
        FUNCTIONS.put("sinh", Math::sinh);
        FUNCTIONS.put("cosh", Math::cosh);
        FUNCTIONS.put("tanh", Math::tanh);
        FUNCTIONS.put("arcsin", Math::asin);
        FUNCTIONS.put("arccos", Math::acos);
        FUNCTIONS.put("arctan", Math::atan);
    }

    private static final Set<String> SPECIAL_FUNCTIONS = Set.of("abs", "sgn", "int", "round",
            "min", "max", "if", "sum", "prod", "date", "year", "month", "day", "len", "total");

    private final String text;
    private final ScriptCompiler compiler;
    private int position;
    private int depth;

    FormulaParser(String text, ScriptCompiler compiler) {
        this.text = text;
        this.compiler = compiler;
    }

    static boolean isReserved(String name) {
        return RESERVED.contains(name);
    }

    static boolean isBuiltInFunction(String name) {
        return FUNCTIONS.containsKey(name) || SPECIAL_FUNCTIONS.contains(name);
    }

    Expression parse() {
        Expression result = this.parseOr();
        this.skipSpaces();
        if (this.position < this.text.length()) {
            throw this.error("Unexpected '" + this.text.charAt(this.position) + "'");
        }

        return result;
    }

    private Expression parseOr() {
        if (++this.depth > ScriptLimits.MAX_FORMULA_DEPTH / 4) throw this.error("Formula is nested too deeply");

        Expression left = this.parseXor();
        while (this.acceptWord("or") || this.accept("||")) {
            Expression a = this.require(Type.BOOLEAN, left);
            Expression b = this.require(Type.BOOLEAN, this.parseXor());
            left = Expression.ofNumber(Type.BOOLEAN, f -> a.number(f) != 0 || b.number(f) != 0 ? 1 : 0, a, b);
        }

        this.depth--;
        return left;
    }

    private Expression parseXor() {
        Expression left = this.parseAnd();
        while (this.acceptWord("xor") || this.accept("##")) {
            Expression a = this.require(Type.BOOLEAN, left);
            Expression b = this.require(Type.BOOLEAN, this.parseAnd());
            left = Expression.ofNumber(Type.BOOLEAN, f -> a.number(f) != b.number(f) ? 1 : 0, a, b);
        }

        return left;
    }

    private Expression parseAnd() {
        Expression left = this.parseNot();
        while (this.acceptWord("and") || this.accept("&&")) {
            Expression a = this.require(Type.BOOLEAN, left);
            Expression b = this.require(Type.BOOLEAN, this.parseNot());
            left = Expression.ofNumber(Type.BOOLEAN, f -> a.number(f) != 0 && b.number(f) != 0 ? 1 : 0, a, b);
        }

        return left;
    }

    private Expression parseNot() {
        boolean negate = false;
        while (this.acceptWord("not") || (!this.isNext("!=") && this.accept("!"))) negate = !negate;

        Expression value = this.parseComparison();
        if (!negate) return value;

        Expression a = this.require(Type.BOOLEAN, value);
        return Expression.ofNumber(Type.BOOLEAN, f -> a.number(f) != 0 ? 0 : 1, a);
    }

    private Expression parseComparison() {
        Expression left = this.parseSum();
        String operator = this.acceptComparison();
        if (operator == null) return left;

        Expression right = this.parseSum();
        if (this.acceptComparison() != null) throw this.error("Comparisons cannot be chained");

        return this.compare(operator, left, right);
    }

    private String acceptComparison() {
        // Longer operators first, so that <= is not read as <
        String[][] operators = {{"le", "<="}, {"ge", ">="}, {"eq", "=="}, {"ne", "!="}, {"lt", "<"}, {"gt", ">"}};
        for (String[] operator : operators) {
            if (this.acceptWord(operator[0]) || this.accept(operator[1])) return operator[0];
        }

        return null;
    }

    private Expression compare(String operator, Expression left, Expression right) {
        Type a = left.getType();
        Type b = right.getType();
        boolean equality = operator.equals("eq") || operator.equals("ne");

        if (a.isNumeric() && b.isNumeric()) {
            return switch (operator) {
                case "lt" -> comparison((x, y) -> x < y ? 1 : 0, left, right);
                case "le" -> comparison((x, y) -> x <= y ? 1 : 0, left, right);
                case "gt" -> comparison((x, y) -> x > y ? 1 : 0, left, right);
                case "ge" -> comparison((x, y) -> x >= y ? 1 : 0, left, right);
                case "eq" -> comparison((x, y) -> x == y ? 1 : 0, left, right);
                default -> comparison((x, y) -> x != y ? 1 : 0, left, right);
            };
        }
        if (a == Type.BOOLEAN && b == Type.BOOLEAN && equality) {
            double equal = operator.equals("eq") ? 1 : 0;
            return Expression.ofNumber(Type.BOOLEAN,
                    f -> left.number(f) == right.number(f) ? equal : 1 - equal, left, right);
        }
        if (a == Type.STRING && b == Type.STRING && equality) {
            double equal = operator.equals("eq") ? 1 : 0;
            return Expression.ofNumber(Type.BOOLEAN,
                    f -> left.object(f).equals(right.object(f)) ? equal : 1 - equal, left, right);
        }
        if (a == Type.DATE && b == Type.DATE) {
            Expression zero = Expression.constant(Type.INT, 0);
            Expression difference = this.daysBetween(left, right);
            return this.compare(operator, difference, zero);
        }

        throw this.error("Cannot compare " + a + " and " + b + " with " + operator);
    }

    /**
     * A comparison with "not a number" would silently be false, so it is an error.
     */
    private static Expression comparison(DoubleBinaryOperator test, Expression left, Expression right) {
        return Expression.ofNumber(Type.BOOLEAN, f -> {
            double x = left.number(f);
            double y = right.number(f);
            if (Double.isNaN(x) || Double.isNaN(y)) throw new ScriptException("Comparison with an undefined number");
            return test.applyAsDouble(x, y);
        }, left, right);
    }

    private Expression parseSum() {
        Expression left = this.parseProduct();
        while (true) {
            if (this.accept("+")) left = this.add(left, this.parseProduct());
            else if (this.accept("-")) left = this.subtract(left, this.parseProduct());
            else return left;
        }
    }

    private Expression add(Expression left, Expression right) {
        Type a = left.getType();
        Type b = right.getType();

        if (a.isNumeric() && b.isNumeric()) return Expression.add(commonType(a, b), left, right);
        if (a == Type.DATE && b == Type.INT) return this.addDays(left, right, 1);
        if (a == Type.STRING && b == Type.STRING) {
            return Expression.ofObject(Type.STRING, f -> {
                String x = (String) left.object(f);
                String y = (String) right.object(f);
                if ((long) x.length() + y.length() > f.getRun().getMaxStringLength()) {
                    throw new ScriptLimitException("String is too long");
                }
                f.charge((x.length() + y.length()) / 16);
                return x + y;
            }, left, right);
        }

        throw this.error("Cannot add " + a + " and " + b);
    }

    private Expression subtract(Expression left, Expression right) {
        Type a = left.getType();
        Type b = right.getType();

        if (a.isNumeric() && b.isNumeric()) return Expression.subtract(commonType(a, b), left, right);
        if (a == Type.DATE && b == Type.INT) return this.addDays(left, right, -1);
        if (a == Type.DATE && b == Type.DATE) return this.daysBetween(left, right);

        throw this.error("Cannot subtract " + b + " from " + a);
    }

    private Expression addDays(Expression date, Expression days, int sign) {
        return Expression.ofObject(Type.DATE, f -> {
            try {
                return ((LocalDate) date.object(f)).plusDays(sign * (long) days.number(f));
            }
            catch (DateTimeException | ArithmeticException ex) {
                throw new ScriptException("Date is out of range");
            }
        }, date, days);
    }

    private Expression daysBetween(Expression end, Expression start) {
        return Expression.ofNumber(Type.INT,
                f -> ChronoUnit.DAYS.between((LocalDate) start.object(f), (LocalDate) end.object(f)), end, start);
    }

    private Expression parseProduct() {
        Expression left = this.parseSign();
        while (true) {
            if (this.accept("*")) {
                Expression right = this.parseSign();
                this.requireNumbers(left, right);
                left = Expression.multiply(commonType(left.getType(), right.getType()), left, right);
            }
            else if (this.accept("/")) {
                Expression right = this.parseSign();
                this.requireNumbers(left, right);
                left = Expression.divide(left, right);
            }
            else return left;
        }
    }

    private Expression parseSign() {
        boolean negative = false;
        while (true) {
            if (this.accept("-")) negative = !negative;
            else if (!this.accept("+")) break;
        }

        Expression value = this.parsePower();
        if (!negative) return value;

        this.requireNumbers(value);
        return Expression.ofNumber(value.getType(), f -> -value.number(f), value);
    }

    private Expression parsePower() {
        Expression base = this.parseElement();
        if (!this.accept("^")) return base;

        if (++this.depth > ScriptLimits.MAX_FORMULA_DEPTH / 4) throw this.error("Formula is nested too deeply");
        Expression exponent = this.parseSign();
        this.depth--;

        this.requireNumbers(base, exponent);
        return Expression.ofNumber(Type.DOUBLE, f -> Math.pow(base.number(f), exponent.number(f)), base, exponent);
    }

    /**
     * Parses a value, optionally with an index: list[1].
     */
    private Expression parseElement() {
        Expression value = this.parseValue();
        if (!this.accept("[")) return value;

        Type type = value.getType();
        if (!type.isList() || type == Type.EMPTY_LIST) throw this.error("Expected a list, but found " + type);
        Expression index = this.require(Type.INT, this.parseOr());
        this.expect("]");

        Type element = type.getElementType();
        return element.isPrimitive()
                ? Expression.ofNumber(element, f -> ((ScriptList) value.object(f)).getNumber(index.number(f)), value, index)
                : Expression.ofObject(element, f -> ((ScriptList) value.object(f)).getObject(index.number(f)), value, index);
    }

    private Expression parseList() {
        if (this.accept("]")) return Expression.ofObject(Type.EMPTY_LIST, f -> new ScriptList(null, 0));

        Expression[] elements = this.parseArguments("]");
        Type type = elements[0].getType();
        for (Expression element : elements) {
            boolean numbers = type.isNumeric() && element.getType().isNumeric();
            if (type != element.getType() && !numbers) throw this.error("All elements of a list must have the same type");
            if (numbers) type = commonType(type, element.getType());
        }

        Type common = type;
        return Expression.ofObject(type.getListType(), f -> {
            ScriptList list = new ScriptList(common, elements.length);
            for (Expression element : elements) {
                if (common.isPrimitive()) list.addNumber(finite(element.number(f)));
                else list.addObject(element.object(f));
            }
            return list;
        }, elements);
    }

    private static double finite(double value) {
        if (!Double.isFinite(value)) throw new ScriptException("Element of a list is not a finite number (" + value + ")");
        return value;
    }

    private Expression[] parseArguments(String end) {
        List<Expression> list = new ArrayList<>();
        do {
            list.add(this.parseOr());
        } while (this.accept(","));
        this.expect(end);

        return list.toArray(new Expression[0]);
    }

    private Expression parseValue() {
        this.skipSpaces();
        if (this.position >= this.text.length()) throw this.error("Formula ends too early");

        char c = this.text.charAt(this.position);
        if (this.accept("(")) {
            Expression value = this.parseOr();
            this.expect(")");
            return value;
        }
        if (this.accept("[")) return this.parseList();
        if (isDigit(c) || c == '.') return this.parseNumber();
        if (c == '\'') return this.parseString();
        if (isLetter(c)) return this.parseName();

        throw this.error("Unexpected '" + c + "'");
    }

    private Expression parseNumber() {
        int start = this.position;
        boolean whole = true;

        int digits = this.skipDigits();
        if (this.position < this.text.length() && this.text.charAt(this.position) == '.') {
            whole = false;
            this.position++;
            digits += this.skipDigits();
        }
        if (digits == 0) throw this.error("Invalid number");
        if (this.position < this.text.length() && (this.text.charAt(this.position) | 32) == 'e') {
            whole = false;
            this.position++;
            if (this.position < this.text.length() && "+-".indexOf(this.text.charAt(this.position)) >= 0) this.position++;
            if (this.skipDigits() == 0) throw this.error("Invalid number");
        }
        if (this.position < this.text.length()
                && (isLetter(this.text.charAt(this.position)) || this.text.charAt(this.position) == '.')) {
            throw this.error("Invalid number");
        }

        double value = Double.parseDouble(this.text.substring(start, this.position));
        if (Double.isInfinite(value) || (whole && value > Type.MAX_INT)) throw this.error("Number is too large");

        return Expression.constant(whole ? Type.INT : Type.DOUBLE, value);
    }

    private int skipDigits() {
        int start = this.position;
        while (this.position < this.text.length() && isDigit(this.text.charAt(this.position))) this.position++;
        return this.position - start;
    }

    private Expression parseString() {
        int end = this.text.indexOf('\'', this.position + 1);
        if (end < 0) throw this.error("String is not closed");

        String value = this.text.substring(this.position + 1, end);
        this.position = end + 1;
        return Expression.ofObject(Type.STRING, f -> value);
    }

    private Expression parseName() {
        String name = this.readName();
        if (name.equals("true")) return Expression.constant(Type.BOOLEAN, 1);
        if (name.equals("false")) return Expression.constant(Type.BOOLEAN, 0);
        if (isReserved(name)) throw this.error("Unexpected '" + name + "'");

        if (this.accept("(")) return this.parseCall(name);

        return Expression.variable(this.compiler.resolve(name));
    }

    private String readName() {
        int start = this.position;
        while (this.position < this.text.length()
                && (isLetter(this.text.charAt(this.position)) || isDigit(this.text.charAt(this.position)))) {
            this.position++;
        }

        return this.text.substring(start, this.position);
    }

    private Expression parseCall(String name) {
        if (name.equals("sum") || name.equals("prod")) return this.parseSeries(name);

        Expression[] arguments = this.accept(")") ? new Expression[0] : this.parseArguments(")");

        DoubleUnaryOperator function = FUNCTIONS.get(name);
        if (function != null) {
            Expression x = this.single(name, arguments);
            this.requireNumbers(x);
            return Expression.ofNumber(Type.DOUBLE, f -> function.applyAsDouble(x.number(f)), x);
        }

        switch (name) {
            case "abs", "sgn", "int", "round" -> {
                Expression x = this.single(name, arguments);
                this.requireNumbers(x);
                return switch (name) {
                    case "abs" -> Expression.ofNumber(x.getType(), f -> Math.abs(x.number(f)), x);
                    case "sgn" -> Expression.ofNumber(Type.INT, f -> Math.signum(x.number(f)), x);
                    // Truncates towards zero
                    case "int" -> Expression.ofNumber(Type.INT, f -> {
                        double value = x.number(f);
                        return value < 0 ? Math.ceil(value) : Math.floor(value);
                    }, x);
                    // Commercial rounding, 2.5 becomes 3 and -2.5 becomes -3
                    default -> Expression.ofNumber(Type.INT, f -> {
                        double value = x.number(f);
                        double whole = Math.floor(Math.abs(value));
                        return Math.copySign(Math.abs(value) - whole >= 0.5 ? whole + 1 : whole, value);
                    }, x);
                };
            }
            case "min", "max" -> {
                if (arguments.length == 1 && arguments[0].getType().isList()) return this.aggregate(name, arguments[0]);
                if (arguments.length < 2) throw this.error(name + " needs at least two arguments");
                this.requireNumbers(arguments);
                boolean min = name.equals("min");
                Expression result = arguments[0];
                for (int i = 1; i < arguments.length; i++) {
                    Expression a = result;
                    Expression b = arguments[i];
                    Type type = commonType(a.getType(), b.getType());
                    result = min
                            ? Expression.ofNumber(type, f -> Math.min(a.number(f), b.number(f)), a, b)
                            : Expression.ofNumber(type, f -> Math.max(a.number(f), b.number(f)), a, b);
                }
                return result;
            }
            case "if" -> {
                return this.conditional(arguments);
            }
            case "date" -> {
                Expression x = this.require(Type.STRING, this.single(name, arguments));
                return Expression.ofObject(Type.DATE, f -> {
                    try {
                        return LocalDate.parse((String) x.object(f));
                    }
                    catch (DateTimeException ex) {
                        throw new ScriptException("Invalid date, expected for example 2026-12-31");
                    }
                }, x);
            }
            case "year", "month", "day" -> {
                Expression x = this.require(Type.DATE, this.single(name, arguments));
                return switch (name) {
                    case "year" -> Expression.ofNumber(Type.INT, f -> ((LocalDate) x.object(f)).getYear(), x);
                    case "month" -> Expression.ofNumber(Type.INT, f -> ((LocalDate) x.object(f)).getMonthValue(), x);
                    default -> Expression.ofNumber(Type.INT, f -> ((LocalDate) x.object(f)).getDayOfMonth(), x);
                };
            }
            case "len" -> {
                Expression x = this.single(name, arguments);
                if (x.getType().isList()) return Expression.ofNumber(Type.INT, f -> ((ScriptList) x.object(f)).size(), x);
                this.require(Type.STRING, x);
                return Expression.ofNumber(Type.INT, f -> ((String) x.object(f)).length(), x);
            }
            case "total" -> {
                return this.aggregate(name, this.single(name, arguments));
            }
            default -> {
                return this.callFunction(name, arguments);
            }
        }
    }

    /**
     * Calculates total, min or max of a list of numbers.
     */
    private Expression aggregate(String name, Expression list) {
        if (list.getType() != Type.DOUBLE_LIST && list.getType() != Type.INT_LIST) {
            throw this.error("Expected a list of numbers, but found " + list.getType());
        }

        DoubleBinaryOperator operator = switch (name) {
            case "min" -> Math::min;
            case "max" -> Math::max;
            default -> Double::sum;
        };
        return Expression.ofNumber(list.getType().getElementType(), f -> {
            ScriptList values = (ScriptList) list.object(f);
            f.charge(values.size());
            if (values.size() == 0) {
                if (name.equals("total")) return 0;
                throw new ScriptException("The list is empty");
            }
            double result = values.getNumber(1);
            for (int i = 2; i <= values.size(); i++) result = operator.applyAsDouble(result, values.getNumber(i));
            return result;
        }, list);
    }

    private Expression callFunction(String name, Expression[] arguments) {
        ScriptFunction function = this.compiler.resolveFunction(name);
        if (arguments.length != function.slots().length) {
            throw this.error(name + " needs " + function.slots().length + " argument(s), but got " + arguments.length);
        }
        this.requireNumbers(arguments);

        return Expression.call(function, arguments, this.compiler.reserveSlots(arguments.length));
    }

    private Expression conditional(Expression[] arguments) {
        if (arguments.length != 3) throw this.error("if needs a condition and two values");

        Expression condition = this.require(Type.BOOLEAN, arguments[0]);
        Expression a = arguments[1];
        Expression b = arguments[2];
        if (a.getType() != b.getType() && !(a.getType().isNumeric() && b.getType().isNumeric())) {
            throw this.error("Both values of if must have the same type");
        }
        if (!a.getType().isPrimitive()) {
            return Expression.ofObject(a.getType(), f -> condition.isTrue(f) ? a.object(f) : b.object(f), condition, a, b);
        }

        Type type = a.getType() == b.getType() ? a.getType() : Type.DOUBLE;
        return Expression.ofNumber(type, f -> condition.isTrue(f) ? a.number(f) : b.number(f), condition, a, b);
    }

    /**
     * Parses sum(i, 1, 10, formula with i) and prod in the same way.
     */
    private Expression parseSeries(String name) {
        this.skipSpaces();
        String index = this.readName();
        if (index.isEmpty()) throw this.error(name + " needs the name of its index first");
        this.expect(",");
        Expression start = this.require(Type.INT, this.parseOr());
        this.expect(",");
        Expression end = this.require(Type.INT, this.parseOr());
        this.expect(",");

        return this.compiler.inScope(() -> {
            Variable variable = this.compiler.declareLocal(index, Type.INT);
            Expression term = this.parseOr();
            this.expect(")");
            this.requireNumbers(term);

            boolean product = name.equals("prod");
            Type type = product ? Type.DOUBLE : term.getType();
            return Expression.ofNumber(type, f -> {
                double last = end.number(f);
                double result = product ? 1 : 0;
                for (double i = start.number(f); i <= last; i++) {
                    f.charge(term.getSize());
                    variable.set(f, i);
                    double value = term.number(f);
                    result = product ? result * value : result + value;
                }
                return result;
            }, start, end, term);
        });
    }

    private Expression single(String name, Expression[] arguments) {
        if (arguments.length != 1) throw this.error(name + " needs one argument");
        return arguments[0];
    }

    private void requireNumbers(Expression... values) {
        for (Expression value : values) {
            if (!value.getType().isNumeric()) throw this.error("Expected a number, but found " + value.getType());
        }
    }

    private Expression require(Type type, Expression value) {
        if (value.getType() != type) throw this.error("Expected " + type + ", but found " + value.getType());
        return value;
    }

    private static Type commonType(Type a, Type b) {
        return a == Type.INT && b == Type.INT ? Type.INT : Type.DOUBLE;
    }

    private void expect(String symbol) {
        if (!this.accept(symbol)) throw this.error("Expected '" + symbol + "'");
    }

    private boolean isNext(String symbol) {
        this.skipSpaces();
        return this.text.startsWith(symbol, this.position);
    }

    private boolean accept(String symbol) {
        if (!this.isNext(symbol)) return false;
        this.position += symbol.length();
        return true;
    }

    private boolean acceptWord(String word) {
        if (!this.isNext(word)) return false;

        int end = this.position + word.length();
        if (end < this.text.length() && (isLetter(this.text.charAt(end)) || isDigit(this.text.charAt(end)))) return false;

        this.position = end;
        return true;
    }

    private void skipSpaces() {
        while (this.position < this.text.length() && Character.isWhitespace(this.text.charAt(this.position))) {
            this.position++;
        }
    }

    private static boolean isDigit(char c) {
        return c >= '0' && c <= '9';
    }

    private static boolean isLetter(char c) {
        return (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || c == '_';
    }

    private ScriptException error(String message) {
        return new ScriptException(message + " at character " + (Math.min(this.position, this.text.length()) + 1)
                + " of formula \"" + this.text + "\"");
    }
}
