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
import java.util.Map;

/**
 * The commands of the language itself.
 * 
 * @author Peter Werno
 */
final class CoreStatements {
    private CoreStatements() {
    }

    static Map<String, BuildingBlock.StatementCompiler> create() {
        return Map.of(
                "variable", CoreStatements::variable,
                "assign", CoreStatements::assign,
                "function", CoreStatements::function,
                "if", CoreStatements::condition,
                "switch", CoreStatements::selection,
                "for", CoreStatements::counter,
                "while", CoreStatements::loop,
                "out", CoreStatements::output);
    }

    private static Statement variable(ScriptElement element, ScriptCompiler compiler) {
        String name = element.getAttribute("name");
        Type type = Type.parse(element.getAttribute("type"));
        Expression value = compiler.formula(element, "value", type);
        Variable variable = compiler.declareWritable(name, type);

        String input = element.getAttribute("input");
        if (!"true".equals(input) && !"1".equals(input)) {
            return new Statement(element, value) {
                @Override
                protected void execute(Frame frame) {
                    variable.assign(frame, value);
                }
            };
        }

        compiler.declareInput(name);
        return new Statement(element, value) {
            @Override
            protected void execute(Frame frame) {
                Object given = frame.getRun().getInputs().get(name);
                if (given == null) variable.assign(frame, value);
                else setInput(frame, variable, given);
            }
        };
    }

    private static void setInput(Frame frame, Variable variable, Object value) {
        switch (variable.getType()) {
            case DOUBLE, INT -> {
                if (value instanceof java.lang.Number number) {
                    variable.set(frame, number.doubleValue());
                    return;
                }
            }
            case BOOLEAN -> {
                if (value instanceof Boolean flag) {
                    variable.set(frame, flag ? 1 : 0);
                    return;
                }
            }
            case STRING -> {
                if (value instanceof String text) {
                    if (text.length() > frame.getRun().getMaxStringLength()) throw new ScriptLimitException("String is too long");
                    variable.setObject(frame, text);
                    return;
                }
            }
            case DATE -> {
                if (value instanceof java.time.LocalDate) {
                    variable.setObject(frame, value);
                    return;
                }
            }
        }

        throw new ScriptException("Input " + variable.getName() + " must be " + variable.getType()
                + ", but is " + value.getClass().getSimpleName());
    }

    private static Statement assign(ScriptElement element, ScriptCompiler compiler) {
        Variable variable = compiler.resolveWritable(element.getAttribute("name"));
        Expression value = compiler.formula(element, "value", variable.getType());

        return new Statement(element, value) {
            @Override
            protected void execute(Frame frame) {
                variable.assign(frame, value);
            }
        };
    }

    private static Statement function(ScriptElement element, ScriptCompiler compiler) {
        compiler.defineFunction(element);
        return null;
    }

    private static Statement condition(ScriptElement element, ScriptCompiler compiler) {
        Expression test = compiler.formula(element, "test", Type.BOOLEAN);
        Statement[] then = compiler.compileAll(element.getChild("then").getChildren());
        ScriptElement otherwise = element.getChild("else");
        Statement[] other = compiler.compileAll(otherwise == null ? List.of() : otherwise.getChildren());

        return new Statement(element, test) {
            @Override
            protected void execute(Frame frame) {
                executeAll(test.isTrue(frame) ? then : other, frame);
            }
        };
    }

    private static Statement selection(ScriptElement element, ScriptCompiler compiler) {
        Expression value = compiler.formula(element, "value");
        List<ScriptElement> cases = element.getChildren("case");
        Expression[] candidates = new Expression[cases.size()];
        Statement[][] bodies = new Statement[cases.size()][];
        for (int i = 0; i < candidates.length; i++) {
            Expression candidate = compiler.formula(cases.get(i), "value");
            boolean comparable = candidate.getType() == value.getType()
                    || (candidate.getType().isNumeric() && value.getType().isNumeric());
            if (!comparable) {
                throw cases.get(i).error("Case is " + candidate.getType() + ", but switch is " + value.getType());
            }
            candidates[i] = candidate;
            bodies[i] = compiler.compileAll(cases.get(i).getChildren());
        }
        ScriptElement otherwise = element.getChild("default");
        Statement[] other = compiler.compileAll(otherwise == null ? List.of() : otherwise.getChildren());

        return new Statement(element, value) {
            @Override
            protected void execute(Frame frame) {
                boolean primitive = value.getType().isPrimitive();
                double number = primitive ? value.number(frame) : 0;
                Object object = primitive ? null : value.object(frame);
                for (int i = 0; i < candidates.length; i++) {
                    frame.charge(candidates[i].getSize());
                    boolean equal = primitive
                            ? candidates[i].number(frame) == number
                            : candidates[i].object(frame).equals(object);
                    if (equal) {
                        executeAll(bodies[i], frame);
                        return;
                    }
                }
                executeAll(other, frame);
            }
        };
    }

    private static Statement counter(ScriptElement element, ScriptCompiler compiler) {
        Expression start = compiler.formula(element, "start", Type.INT);
        Expression end = compiler.formula(element, "end", Type.INT);
        Expression given = compiler.formula(element, "step", Type.INT);
        Expression step = given == null ? Expression.constant(Type.INT, 1) : given;

        return compiler.inScope(() -> {
            Variable variable = compiler.declareReadOnly(element.getAttribute("variable"), Type.INT);
            Statement[] body = compiler.compileAll(element.getChildren());

            return new Statement(element, start, end, step) {
                @Override
                protected void execute(Frame frame) {
                    double increment = step.number(frame);
                    double last = end.number(frame);
                    if (increment == 0) throw new ScriptException("Step of a loop cannot be 0");

                    for (double i = start.number(frame); increment > 0 ? i <= last : i >= last; i += increment) {
                        frame.charge(1);
                        variable.set(frame, i);
                        executeAll(body, frame);
                    }
                }
            };
        });
    }

    private static Statement loop(ScriptElement element, ScriptCompiler compiler) {
        Expression test = compiler.formula(element, "test", Type.BOOLEAN);
        Statement[] body = compiler.compileAll(element.getChildren());

        return new Statement(element) {
            @Override
            protected void execute(Frame frame) {
                while (true) {
                    frame.charge(test.getSize());
                    if (!test.isTrue(frame)) return;
                    executeAll(body, frame);
                }
            }
        };
    }

    private static Statement output(ScriptElement element, ScriptCompiler compiler) {
        Expression value = compiler.formula(element, "value");
        String given = element.getAttribute("name");
        String name = given == null ? element.getAttribute("value").trim() : given;

        return new Statement(element, value) {
            @Override
            protected void execute(Frame frame) {
                frame.getRun().putResult(name, value.toJava(frame));
            }
        };
    }
}
