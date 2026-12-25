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

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.fimalib.script.Expression;
import org.fimalib.script.Frame;
import org.fimalib.script.ScriptCompiler;
import org.fimalib.script.ScriptElement;
import org.fimalib.script.ScriptException;
import org.fimalib.script.Statement;
import org.fimalib.script.Type;
import org.fimalib.script.Variable;

/**
 * Translates the element simulation.
 * 
 * @author Peter Werno
 */
final class SimulationCompiler {
    /**
     * @param current the value during the time step
     * @param next the value for the following time step
     */
    record State(Variable current, Variable next, Expression start) {
    }

    record Schedule(Variable variable, Expression every) {
    }

    record Random(Variable variable, boolean normal) {
    }

    record Mean(int result, Variable into, Variable error) {
    }

    record Quantile(int result, Expression level, Variable into) {
    }

    private final ScriptElement element;
    private final ScriptCompiler compiler;

    SimulationCompiler(ScriptElement element, ScriptCompiler compiler) {
        this.element = element;
        this.compiler = compiler;
    }

    Statement compile() {
        Simulation simulation = new Simulation(this.element);
        simulation.paths = this.compiler.formula(this.element, "paths", Type.INT);
        simulation.seed = this.compiler.formula(this.element, "seed", Type.INT);
        simulation.years = this.compiler.formula(this.element, "years", Type.DOUBLE);
        simulation.steps = this.compiler.formula(this.element, "steps", Type.INT);

        Map<String, State> states = new LinkedHashMap<>();
        Map<String, Integer> results = new HashMap<>();
        this.compiler.inParallelRegion(Map.of("next", (next, c) -> compileNext(next, c, states)), () -> {
            this.compileDefinitions(simulation, states);
            simulation.step = this.compiler.compileAll(this.element.getChild("timestep").getChildren());

            List<Expression> values = new ArrayList<>();
            for (ScriptElement result : this.element.getChildren("result")) {
                if (results.put(result.getAttribute("name"), values.size()) != null) {
                    throw result.error("Result " + result.getAttribute("name") + " is already defined");
                }
                values.add(this.compiler.formula(result, "value", Type.DOUBLE));
            }
            simulation.results = values.toArray(new Expression[0]);
            return null;
        });

        // The statistics are stored in variables outside of the simulation
        for (ScriptElement mean : this.element.getChildren("mean")) {
            simulation.means.add(new Mean(findResult(mean, results), this.target(mean, "into"), this.target(mean, "error")));
        }
        for (ScriptElement quantile : this.element.getChildren("quantile")) {
            simulation.quantiles.add(new Quantile(findResult(quantile, results),
                    this.compiler.formula(quantile, "level", Type.DOUBLE), this.target(quantile, "into")));
        }

        return simulation;
    }

    private void compileDefinitions(Simulation simulation, Map<String, State> states) {
        // Starting values cannot use random numbers, schedules or the time
        for (ScriptElement state : this.element.getChildren("state")) {
            this.compiler.located(state, () -> {
                String name = state.getAttribute("name");
                Expression start = this.compiler.formula(state, "start", Type.DOUBLE);
                Variable current = this.compiler.declareReadOnly(name, Type.DOUBLE);
                // The space keeps the name out of reach for scripts
                Variable next = this.compiler.declareReadOnly("next " + name, Type.DOUBLE);
                return states.put(name, new State(current, next, start));
            });
        }
        simulation.states = states.values().toArray(new State[0]);

        simulation.time = this.compiler.declareReadOnly("t", Type.DOUBLE);
        simulation.stepLength = this.compiler.declareReadOnly("dt", Type.DOUBLE);
        for (ScriptElement child : this.element.getChildren()) {
            this.compiler.located(child, () -> {
                String name = child.getAttribute("name");
                switch (child.getName()) {
                    case "schedule" -> simulation.schedules.add(new Schedule(
                            this.compiler.declareReadOnly(name, Type.BOOLEAN),
                            this.compiler.formula(child, "every", Type.INT)));
                    case "normal", "uniform" -> simulation.randoms.add(new Random(
                            this.compiler.declareReadOnly(name, Type.DOUBLE), child.getName().equals("normal")));
                    default -> {
                    }
                }
                return null;
            });
        }
    }

    private static Statement compileNext(ScriptElement element, ScriptCompiler compiler, Map<String, State> states) {
        State state = states.get(element.getAttribute("name"));
        if (state == null) throw element.error(element.getAttribute("name") + " is not a state of the simulation");
        Expression value = compiler.formula(element, "value", Type.DOUBLE);

        return new Statement(element, value) {
            @Override
            protected void execute(Frame frame) {
                state.next().set(frame, value.number(frame));
            }
        };
    }

    private static int findResult(ScriptElement element, Map<String, Integer> results) {
        Integer index = results.get(element.getAttribute("of"));
        if (index == null) throw element.error("Unknown result " + element.getAttribute("of"));

        return index;
    }

    private Variable target(ScriptElement element, String attribute) {
        String name = element.getAttribute(attribute);
        if (name == null) return null;

        return this.compiler.located(element, () -> {
            Variable variable = this.compiler.resolveWritable(name);
            if (variable.getType() != Type.DOUBLE) throw new ScriptException("Variable " + name + " must be double");
            return variable;
        });
    }
}
