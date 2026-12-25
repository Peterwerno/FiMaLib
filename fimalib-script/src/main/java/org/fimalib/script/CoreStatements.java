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

import java.util.ArrayList;
import java.util.HashMap;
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
        return Map.ofEntries(
                Map.entry("variable", CoreStatements::variable),
                Map.entry("assign", CoreStatements::assign),
                Map.entry("append", CoreStatements::append),
                Map.entry("function", CoreStatements::function),
                Map.entry("procedure", CoreStatements::procedure),
                Map.entry("call", CoreStatements::call),
                Map.entry("if", CoreStatements::condition),
                Map.entry("switch", CoreStatements::selection),
                Map.entry("for", CoreStatements::counter),
                Map.entry("foreach", CoreStatements::iteration),
                Map.entry("while", CoreStatements::loop),
                Map.entry("try", CoreStatements::attempt),
                Map.entry("throw", CoreStatements::failure),
                Map.entry("out", CoreStatements::output));
    }

    static boolean isTrue(String attribute) {
        return "true".equals(attribute) || "1".equals(attribute);
    }

    private static Statement variable(ScriptElement element, ScriptCompiler compiler) {
        String name = element.getAttribute("name");
        Type type = Type.parse(element.getAttribute("type"));
        Expression value = compiler.formula(element, "value", type);
        Variable variable = compiler.declareWritable(name, type);

        if (!isTrue(element.getAttribute("input"))) {
            return new Statement(element, value) {
                @Override
                protected void execute(Frame frame) {
                    variable.assign(frame, value);
                }
            };
        }

        compiler.declareInput(name, type);
        return new Statement(element, value) {
            @Override
            protected void execute(Frame frame) {
                Object given = frame.getRun().getInputs().get(name);
                if (given == null) variable.assign(frame, value);
                else setInput(frame, variable, given);
            }
        };
    }

    static void setInput(Frame frame, Variable variable, Object value) {
        Type type = variable.getType();
        if (type.isList() && value instanceof List<?> list) {
            Type element = type.getElementType();
            ScriptList result = new ScriptList(element, list.size());
            for (Object item : list) {
                if (element.isPrimitive()) result.addNumber(inputNumber(variable, element, item));
                else result.addObject(inputObject(frame, variable, element, item));
            }
            variable.setObject(frame, result);
            return;
        }

        if (type.isList()) throw invalidInput(variable, type, value);

        if (type.isPrimitive()) variable.set(frame, inputNumber(variable, type, value));
        else variable.setObject(frame, inputObject(frame, variable, type, value));
    }

    private static double inputNumber(Variable variable, Type type, Object value) {
        if (type.isNumeric() && value instanceof java.lang.Number number) return variable.check(type, number.doubleValue());
        if (type == Type.BOOLEAN && value instanceof Boolean flag) return flag ? 1 : 0;

        throw invalidInput(variable, type, value);
    }

    private static Object inputObject(Frame frame, Variable variable, Type type, Object value) {
        if (type == Type.STRING && value instanceof String text) {
            if (text.length() > frame.getRun().getMaxStringLength()) throw new ScriptLimitException("String is too long");
            return text;
        }
        if (type == Type.DATE && value instanceof java.time.LocalDate) return value;

        throw invalidInput(variable, type, value);
    }

    private static ScriptException invalidInput(Variable variable, Type type, Object value) {
        return new ScriptException("Value of " + variable.getName() + " must be " + type
                + ", but is " + (value == null ? "null" : value.getClass().getSimpleName()));
    }

    private static Statement assign(ScriptElement element, ScriptCompiler compiler) {
        Variable variable = compiler.resolveWritable(element.getAttribute("name"));
        Expression index = compiler.formula(element, "index", Type.INT);
        if (index != null) {
            Expression value = compiler.formula(element, "value", elementType(variable));
            return new Statement(element, index, value) {
                @Override
                protected void execute(Frame frame) {
                    variable.assignElement(frame, index.number(frame), value);
                }
            };
        }

        Expression value = compiler.formula(element, "value", variable.getType());

        return new Statement(element, value) {
            @Override
            protected void execute(Frame frame) {
                variable.assign(frame, value);
            }
        };
    }

    private static Type elementType(Variable variable) {
        if (!variable.getType().isList()) throw new ScriptException("Variable " + variable.getName() + " is not a list");
        return variable.getType().getElementType();
    }

    private static Statement append(ScriptElement element, ScriptCompiler compiler) {
        Variable variable = compiler.resolveWritable(element.getAttribute("name"));
        Expression value = compiler.formula(element, "value", elementType(variable));

        return new Statement(element, value) {
            @Override
            protected void execute(Frame frame) {
                variable.append(frame, value);
            }
        };
    }

    private static Statement function(ScriptElement element, ScriptCompiler compiler) {
        compiler.defineFunction(element);
        return null;
    }

    private static Statement procedure(ScriptElement element, ScriptCompiler compiler) {
        compiler.defineProcedure(element);
        return null;
    }

    private static Statement call(ScriptElement element, ScriptCompiler compiler) {
        String name = element.getAttribute("procedure");
        Procedure procedure = compiler.resolveProcedure(name);

        Map<String, Expression> given = new HashMap<>();
        List<Variable> sources = new ArrayList<>();
        List<Variable> targets = new ArrayList<>();
        for (ScriptElement argument : element.getChildren()) {
            compiler.located(argument, () -> {
                String parameterName = argument.getAttribute("name");
                Procedure.Parameter parameter = procedure.parameters().get(parameterName);
                if (parameter == null) throw new ScriptException("Procedure " + name + " has no parameter " + parameterName);

                Variable variable = parameter.variable();
                String into = argument.getAttribute("into");
                Expression value = compiler.formula(argument, "value", variable.getType());
                if (parameter.output() ? into == null || value != null : into != null || value == null) {
                    throw new ScriptException("Argument " + parameterName + " needs " + (parameter.output() ? "into" : "value")
                            + " and nothing else");
                }
                if (parameter.output()) {
                    Variable target = compiler.resolveWritable(into);
                    if (!target.getType().accepts(variable.getType())) {
                        throw new ScriptException("Variable " + into + " must be " + variable.getType()
                                + ", but is " + target.getType());
                    }
                    if (sources.contains(variable)) throw new ScriptException("Argument " + parameterName + " is given twice");
                    sources.add(variable);
                    targets.add(target);
                }
                else if (given.put(parameterName, value) != null) {
                    throw new ScriptException("Argument " + parameterName + " is given twice");
                }
                return null;
            });
        }

        // In the order of the parameters, because a default value may use earlier ones
        Variable[] variables = new Variable[procedure.parameters().size()];
        Expression[] values = new Expression[variables.length];
        int count = 0;
        for (Procedure.Parameter parameter : procedure.parameters().values()) {
            Expression value = given.getOrDefault(parameter.variable().getName(), parameter.value());
            if (value == null) throw new ScriptException("Argument " + parameter.variable().getName() + " is missing");
            variables[count] = parameter.variable();
            values[count++] = value;
        }
        Expression[] results = sources.stream().map(Expression::variable).toArray(Expression[]::new);

        return new Statement(element, values) {
            @Override
            protected void execute(Frame frame) {
                for (int i = 0; i < values.length; i++) variables[i].assign(frame, values[i]);
                executeAll(procedure.body(), frame);
                for (int i = 0; i < results.length; i++) targets.get(i).assign(frame, results[i]);
            }
        };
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
        if (value.getType().isList()) throw new ScriptException("Attribute value cannot be a list");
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

    private static Statement iteration(ScriptElement element, ScriptCompiler compiler) {
        Expression in = compiler.formula(element, "in");
        Type type = in.getType();
        if (!type.isList() || type == Type.EMPTY_LIST) throw new ScriptException("Attribute in must be a list, but is " + type);

        return compiler.inScope(() -> {
            Variable variable = compiler.declareReadOnly(element.getAttribute("variable"), type.getElementType());
            Statement[] body = compiler.compileAll(element.getChildren());

            return new Statement(element, in) {
                @Override
                protected void execute(Frame frame) {
                    // A copy, because the body may change the list
                    ScriptList list = ((ScriptList) in.object(frame)).copyAs(type.getElementType());
                    frame.charge(list.size() / 8);
                    long bytes = list.bytes();
                    frame.hold(bytes);
                    try {
                        for (int i = 1; i <= list.size(); i++) {
                            frame.charge(1);
                            if (variable.getType().isPrimitive()) variable.set(frame, list.getNumber(i));
                            else variable.setObject(frame, list.getObject(i));
                            executeAll(body, frame);
                        }
                    }
                    finally {
                        frame.hold(-bytes);
                    }
                }
            };
        });
    }

    private static Statement attempt(ScriptElement element, ScriptCompiler compiler) {
        ScriptElement handler = element.getChild("catch");
        ScriptElement cleanup = element.getChild("finally");
        if (handler == null && cleanup == null) throw new ScriptException("<try> needs <catch> or <finally>");

        List<ScriptElement> commands = element.getChildren().stream()
                .filter(child -> child != handler && child != cleanup).toList();
        Statement[] body = compiler.compileAll(commands);
        Statement[] last = compiler.compileAll(cleanup == null ? List.of() : cleanup.getChildren());

        return compiler.inScope(() -> {
            Variable message = handlerVariable(handler, "message", Type.STRING, compiler);
            Variable line = handlerVariable(handler, "line", Type.INT, compiler);
            Statement[] caught = handler == null ? null : compiler.compileAll(handler.getChildren());

            return new Statement(element) {
                @Override
                protected void execute(Frame frame) {
                    try {
                        this.executeBody(frame);
                    }
                    catch (ScriptLimitException ex) {
                        // The run is over, not even finally may continue it
                        throw ex;
                    }
                    catch (ScriptException ex) {
                        executeAll(last, frame);
                        throw ex;
                    }
                    executeAll(last, frame);
                }

                private void executeBody(Frame frame) {
                    try {
                        executeAll(body, frame);
                    }
                    catch (ScriptLimitException ex) {
                        throw ex;
                    }
                    catch (ScriptException ex) {
                        if (caught == null) throw ex;
                        if (message != null) {
                            String text = ex.getText();
                            int length = Math.min(text.length(), frame.getRun().getMaxStringLength());
                            message.setObject(frame, text.substring(0, length));
                        }
                        if (line != null) line.set(frame, ex.getLine());
                        executeAll(caught, frame);
                    }
                }
            };
        });
    }

    private static Variable handlerVariable(ScriptElement handler, String attribute, Type type, ScriptCompiler compiler) {
        String name = handler == null ? null : handler.getAttribute(attribute);
        return name == null ? null : compiler.located(handler, () -> compiler.declareReadOnly(name, type));
    }

    private static Statement failure(ScriptElement element, ScriptCompiler compiler) {
        Expression message = compiler.formula(element, "message", Type.STRING);

        return new Statement(element, message) {
            @Override
            protected void execute(Frame frame) {
                throw new ScriptException((String) message.object(frame));
            }
        };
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
