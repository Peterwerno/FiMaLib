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

import java.util.List;

/**
 * A compiled formula. Numbers and booleans (0 or 1) are calculated as double
 * without creating objects, strings and dates as objects.
 * 
 * @author Peter Werno
 */
public abstract class Expression {
    interface NumberCode {
        double calculate(Frame frame);
    }

    interface ObjectCode {
        Object calculate(Frame frame);
    }

    private final Type type;
    private final int size;
    private final int depth;

    private Expression(Type type, int size, int depth) {
        if (depth > ScriptLimits.MAX_FORMULA_DEPTH) throw new ScriptException("Formula is nested too deeply");

        this.type = type;
        this.size = size;
        this.depth = depth;
    }

    public Type getType() {
        return this.type;
    }

    /**
     * @return the number of calculation steps, without those of called functions
     */
    public int getSize() {
        return this.size;
    }

    int getDepth() {
        return this.depth;
    }

    /**
     * Calculates a number or a boolean (0 or 1).
     */
    public double number(Frame frame) {
        throw new IllegalStateException("Formula has the type " + this.type);
    }

    /**
     * Calculates a string or a date.
     */
    public Object object(Frame frame) {
        throw new IllegalStateException("Formula has the type " + this.type);
    }

    public boolean isTrue(Frame frame) {
        return this.number(frame) != 0;
    }

    /**
     * Calculates a list, which cannot be changed. Its elements are Double, Long,
     * Boolean, String or LocalDate.
     */
    public List<?> list(Frame frame) {
        return ((ScriptList) this.object(frame)).toJava();
    }

    /**
     * Calculates the value as Double, Long, Boolean, String or LocalDate,
     * a list as List.
     */
    Object toJava(Frame frame) {
        if (this.type.isList()) return ((ScriptList) this.object(frame)).toJava();
        if (!this.type.isPrimitive()) return this.object(frame);

        double value = this.number(frame);
        if (!Double.isFinite(value)) throw new ScriptException("Result is not a finite number (" + value + ")");

        return Variable.toJava(this.type, value, null);
    }

    static Expression ofNumber(Type type, NumberCode code, Expression... parts) {
        return new Expression(type, size(parts), depth(parts)) {
            @Override
            public double number(Frame frame) {
                return code.calculate(frame);
            }
        };
    }

    static Expression ofObject(Type type, ObjectCode code, Expression... parts) {
        return new Expression(type, size(parts), depth(parts)) {
            @Override
            public Object object(Frame frame) {
                return code.calculate(frame);
            }
        };
    }

    static Expression constant(Type type, double value) {
        return new Expression(type, 1, 1) {
            @Override
            public double number(Frame frame) {
                return value;
            }
        };
    }

    static Expression variable(Variable variable) {
        int slot = variable.getSlot();

        if (!variable.getType().isPrimitive()) return ofObject(variable.getType(), f -> f.objects[slot]);

        return new Expression(variable.getType(), 1, 1) {
            @Override
            public double number(Frame frame) {
                return frame.numbers[slot];
            }
        };
    }

    // The four operators have classes of their own because they are used most

    static Expression add(Type type, Expression left, Expression right) {
        return new Expression(type, size(left, right), depth(left, right)) {
            @Override
            public double number(Frame frame) {
                return left.number(frame) + right.number(frame);
            }
        };
    }

    static Expression subtract(Type type, Expression left, Expression right) {
        return new Expression(type, size(left, right), depth(left, right)) {
            @Override
            public double number(Frame frame) {
                return left.number(frame) - right.number(frame);
            }
        };
    }

    static Expression multiply(Type type, Expression left, Expression right) {
        return new Expression(type, size(left, right), depth(left, right)) {
            @Override
            public double number(Frame frame) {
                return left.number(frame) * right.number(frame);
            }
        };
    }

    static Expression divide(Expression left, Expression right) {
        return new Expression(Type.DOUBLE, size(left, right), depth(left, right)) {
            @Override
            public double number(Frame frame) {
                return left.number(frame) / right.number(frame);
            }
        };
    }

    /**
     * A call of a function from the script. All arguments are calculated
     * before the first one is stored, because they may call the same function.
     */
    static Expression call(ScriptFunction function, Expression[] arguments, int[] temporary) {
        int[] slots = function.slots();
        Expression body = function.body();
        int cost = body.getSize() + 1;

        return new Expression(body.getType(), size(arguments), Math.max(depth(arguments), 1 + body.getDepth())) {
            @Override
            public double number(Frame frame) {
                this.prepare(frame);
                return body.number(frame);
            }

            @Override
            public Object object(Frame frame) {
                this.prepare(frame);
                return body.object(frame);
            }

            private void prepare(Frame frame) {
                frame.charge(cost);
                if (slots.length == 1) {
                    frame.numbers[slots[0]] = arguments[0].number(frame);
                    return;
                }
                for (int i = 0; i < slots.length; i++) frame.numbers[temporary[i]] = arguments[i].number(frame);
                for (int i = 0; i < slots.length; i++) frame.numbers[slots[i]] = frame.numbers[temporary[i]];
            }
        };
    }

    private static int size(Expression... parts) {
        int size = 1;
        for (Expression part : parts) size += part.size;
        return size;
    }

    private static int depth(Expression... parts) {
        int depth = 0;
        for (Expression part : parts) depth = Math.max(depth, part.depth);
        return depth + 1;
    }
}
