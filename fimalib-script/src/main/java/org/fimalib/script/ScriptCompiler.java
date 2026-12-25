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

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;

/**
 * Translates the elements of a script into commands and checks all names and
 * types. Building blocks use it to translate their own elements.
 * 
 * A variable is visible from its declaration to the end of the surrounding
 * element. Its name cannot be used for a second variable while it is visible.
 * 
 * @author Peter Werno
 */
public final class ScriptCompiler {
    /** Commands without effects outside of the calculation */
    private static final Set<String> CALCULATIONS = Set.of("variable", "assign", "append", "if", "switch", "for", "foreach",
            "while", "try", "throw", "call");

    private final ScriptLimits limits;
    private final Map<String, BuildingBlock.StatementCompiler> coreStatements;
    private Map<String, BuildingBlock.StatementCompiler> statements;
    private final Deque<Map<String, Variable>> scopes = new ArrayDeque<>();
    private final Map<String, ScriptFunction> functions = new HashMap<>();
    private final Map<String, Type> inputs = new LinkedHashMap<>();
    private final Map<String, Procedure> procedures = new HashMap<>();
    private String currentDefinition;
    private Map<String, Variable> hiddenScope;
    private boolean parallel;
    private boolean calculationsOnly;
    private int depth;
    private int deepest;
    private int slots;
    private int region;

    ScriptCompiler(ScriptLimits limits, Map<String, BuildingBlock.StatementCompiler> blockStatements) {
        this.limits = limits;
        this.coreStatements = CoreStatements.create();
        this.statements = new HashMap<>(blockStatements);
        this.statements.putAll(this.coreStatements);
    }

    Script compile(ScriptElement root, int parallelism) {
        Statement[] program = this.compileAll(root.getChildren());
        return new Script(root.getAttribute("name"), program, this.slots, Collections.unmodifiableMap(this.inputs), this.limits, parallelism);
    }

    /**
     * Compiles commands in a scope of their own.
     */
    public Statement[] compileAll(List<ScriptElement> elements) {
        this.checkDepth(1);
        this.depth++;
        Statement[] compiled = this.compileInScope(elements);
        this.depth--;
        return compiled;
    }

    /**
     * Commands are executed recursively, so their nesting must be limited.
     */
    private void checkDepth(int additional) {
        this.deepest = Math.max(this.deepest, this.depth + additional);
        if (this.deepest > ScriptLimits.MAX_COMMAND_DEPTH) throw new ScriptException("Commands are nested too deeply");
    }

    private Statement[] compileInScope(List<ScriptElement> elements) {
        return this.inScope(() -> {
            List<Statement> result = new ArrayList<>();
            for (ScriptElement element : elements) {
                BuildingBlock.StatementCompiler statement = this.statements.get(element.getName());
                if (statement == null) throw element.error("<" + element.getName() + "> is not allowed here");

                if (!CALCULATIONS.contains(element.getName())) this.calculationsOnly = false;
                Statement compiled = this.located(element, () -> statement.compile(element, this));
                // Definitions, such as functions, do not produce a command
                if (compiled != null) result.add(compiled);
            }
            return result.toArray(new Statement[0]);
        });
    }

    /**
     * Compiles a part of the script that runs in several threads. It can read
     * all variables, but only change those that it declares itself. Only
     * commands that calculate are allowed, and the additional ones given here.
     * 
     * @param additional the additional commands by the name of their element
     * @param task compiles the part
     */
    public <T> T inParallelRegion(Map<String, BuildingBlock.StatementCompiler> additional, Supplier<T> task) {
        Map<String, BuildingBlock.StatementCompiler> before = this.statements;
        this.statements = new HashMap<>(additional);
        for (String name : CALCULATIONS) this.statements.put(name, this.coreStatements.get(name));
        boolean parallelBefore = this.parallel;
        this.parallel = true;
        this.region++;
        try {
            return this.inScope(task);
        }
        finally {
            this.region--;
            this.parallel = parallelBefore;
            this.statements = before;
        }
    }

    /**
     * Compiles a part of the script in which additional commands are allowed,
     * for example inside of an element that provides what they need.
     * 
     * @param additional the additional commands by the name of their element
     * @param task compiles the part
     */
    public <T> T withStatements(Map<String, BuildingBlock.StatementCompiler> additional, Supplier<T> task) {
        Map<String, BuildingBlock.StatementCompiler> before = this.statements;
        this.statements = new HashMap<>(before);
        this.statements.putAll(additional);
        try {
            return task.get();
        }
        finally {
            this.statements = before;
        }
    }

    /**
     * Variables declared in the task are not visible after it.
     */
    public <T> T inScope(Supplier<T> task) {
        this.scopes.push(new HashMap<>());
        try {
            return task.get();
        }
        finally {
            this.scopes.pop();
        }
    }

    /**
     * Runs a task and adds the line of the element to its errors.
     */
    public <T> T located(ScriptElement element, Supplier<T> task) {
        try {
            return task.get();
        }
        catch (ScriptException ex) {
            throw ex.atLine(element.getLine());
        }
    }

    /**
     * Declares a variable that scripts can change with assign.
     */
    Variable declareWritable(String name, Type type) {
        return this.declare(name, type, true);
    }

    /**
     * Declares a variable that scripts can only read.
     */
    public Variable declareReadOnly(String name, Type type) {
        return this.declare(name, type, false);
    }

    private Variable declare(String name, Type type, boolean writable) {
        for (Map<String, Variable> scope : this.scopes) {
            // Names in a procedure may hide variables of the script
            if (scope == this.hiddenScope) break;
            if (scope.containsKey(name)) throw new ScriptException("Variable " + name + " is already defined");
        }

        return this.define(name, type, writable);
    }

    /**
     * Declares an argument or index of a formula. It may hide another variable.
     */
    Variable declareLocal(String name, Type type) {
        if (this.scopes.element().containsKey(name)) throw new ScriptException(name + " is used twice");

        return this.define(name, type, false);
    }

    private Variable define(String name, Type type, boolean writable) {
        if (FormulaParser.isReserved(name)) throw new ScriptException(name + " is a reserved word");

        Variable variable = new Variable(name, type, this.slots++, this.region, writable);
        this.scopes.element().put(name, variable);
        return variable;
    }

    public Variable resolve(String name) {
        for (Map<String, Variable> scope : this.scopes) {
            Variable variable = scope.get(name);
            if (variable != null) return variable;
        }

        throw new ScriptException("Unknown variable " + name);
    }

    /**
     * Finds a variable that the current part of the script may change.
     */
    public Variable resolveWritable(String name) {
        Variable variable = this.resolve(name);
        if (!variable.isWritable()) throw new ScriptException("Variable " + name + " cannot be changed here");
        if (variable.getRegion() < this.region) {
            throw new ScriptException("Variable " + name + " was defined outside and cannot be changed here");
        }

        return variable;
    }

    /**
     * Finds the variable named in an attribute, in which a command stores a result.
     * 
     * @param element (ScriptElement) the element
     * @param attribute (String) the name of the attribute
     * @param type (Type) the type of the result
     * @return the variable or null if the attribute is missing
     */
    public Variable target(ScriptElement element, String attribute, Type type) {
        String name = element.getAttribute(attribute);
        if (name == null) return null;

        return this.located(element, () -> {
            Variable variable = this.resolveWritable(name);
            if (!variable.getType().accepts(type)) throw new ScriptException("Variable " + name + " must be " + type);
            return variable;
        });
    }

    /**
     * Translates the formula in an attribute.
     * 
     * @param element (ScriptElement) the element
     * @param attribute (String) the name of the attribute
     * @return the formula or null if the attribute is missing
     */
    public Expression formula(ScriptElement element, String attribute) {
        String text = element.getAttribute(attribute);
        if (text == null) return null;
        if (text.length() > this.limits.maxFormulaLength()) throw element.error("Formula in " + attribute + " is too long");

        return this.located(element, () -> new FormulaParser(text, this).parse());
    }

    /**
     * Translates the formula in an attribute and checks its type.
     */
    public Expression formula(ScriptElement element, String attribute, Type type) {
        Expression formula = this.formula(element, attribute);
        if (formula != null && !type.accepts(formula.getType())) {
            String hint = type == Type.INT && formula.getType() == Type.DOUBLE ? ", use int() or round()" : "";
            throw element.error("Attribute " + attribute + " must be " + type + ", but is " + formula.getType() + hint);
        }

        return formula;
    }

    void declareInput(String name, Type type) {
        if (this.scopes.size() > 1) throw new ScriptException("Inputs must be defined at the top of the script");
        this.inputs.put(name, type);
    }

    void defineFunction(ScriptElement element) {
        String name = element.getAttribute("name");
        if (this.scopes.size() > 1) throw element.error("Functions must be defined at the top of the script");
        if (FormulaParser.isBuiltInFunction(name) || FormulaParser.isReserved(name)) {
            throw element.error(name + " is a built-in function");
        }
        if (this.functions.containsKey(name)) throw element.error("Function " + name + " is already defined");

        this.currentDefinition = name;
        ScriptFunction function = this.inScope(() -> {
            String[] names = element.getAttribute("args").split(",");
            int[] arguments = new int[names.length];
            for (int i = 0; i < names.length; i++) {
                arguments[i] = this.declareLocal(names[i].trim(), Type.DOUBLE).getSlot();
            }
            return new ScriptFunction(arguments, this.formula(element, "value"));
        });
        this.currentDefinition = null;
        this.functions.put(name, function);
    }

    ScriptFunction resolveFunction(String name) {
        ScriptFunction function = this.functions.get(name);
        if (function != null) return function;
        if (name.equals(this.currentDefinition)) throw new ScriptException("Function " + name + " cannot call itself");

        throw new ScriptException("Unknown function " + name);
    }

    /**
     * Translates a procedure. It can read variables that were defined before
     * it, but it returns results only through its output parameters.
     */
    void defineProcedure(ScriptElement element) {
        String name = element.getAttribute("name");
        if (this.scopes.size() > 1) throw element.error("Procedures must be defined at the top of the script");
        if (this.procedures.containsKey(name)) throw element.error("Procedure " + name + " is already defined");

        int depthBefore = this.depth;
        int deepestBefore = this.deepest;
        this.depth = 0;
        this.deepest = 0;
        this.calculationsOnly = true;
        this.currentDefinition = name;
        this.hiddenScope = this.scopes.element();
        this.region++;
        Procedure procedure = this.inScope(() -> {
            Map<String, Procedure.Parameter> parameters = new LinkedHashMap<>();
            for (ScriptElement child : element.getChildren("parameter")) {
                Procedure.Parameter parameter = this.located(child, () -> this.compileParameter(child));
                parameters.put(parameter.variable().getName(), parameter);
            }
            List<ScriptElement> commands = element.getChildren().stream()
                    .filter(child -> !child.getName().equals("parameter")).toList();
            Statement[] body = this.compileAll(commands);
            return new Procedure(parameters, body, this.deepest, this.calculationsOnly);
        });
        this.region--;
        this.hiddenScope = null;
        this.currentDefinition = null;
        this.depth = depthBefore;
        this.deepest = deepestBefore;
        this.procedures.put(name, procedure);
    }

    private Procedure.Parameter compileParameter(ScriptElement element) {
        Type type = Type.parse(element.getAttribute("type"));
        Expression value = this.formula(element, "value", type);
        boolean output = CoreStatements.isTrue(element.getAttribute("output"));
        if (output && value == null) throw new ScriptException("An output parameter needs a starting value");

        return new Procedure.Parameter(this.declareWritable(element.getAttribute("name"), type), value, output);
    }

    /**
     * Finds a procedure that can be called in the current part of the script.
     */
    Procedure resolveProcedure(String name) {
        Procedure procedure = this.procedures.get(name);
        if (procedure == null) {
            throw new ScriptException(name.equals(this.currentDefinition)
                    ? "Procedure " + name + " cannot call itself" : "Unknown procedure " + name);
        }
        if (!procedure.calculationsOnly()) {
            if (this.parallel) throw new ScriptException("Procedure " + name + " does more than calculate and is not allowed here");
            this.calculationsOnly = false;
        }
        this.checkDepth(procedure.depth());

        return procedure;
    }

    int[] reserveSlots(int count) {
        int[] result = new int[count];
        for (int i = 0; i < count; i++) result[i] = this.slots++;
        return result;
    }
}
