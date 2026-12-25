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

import java.util.Map;
import java.util.Set;

/**
 * A compiled script. It can run any number of times, also in several threads.
 * 
 * @author Peter Werno
 */
public final class Script {
    private final String name;
    private final Statement[] program;
    private final int slots;
    private final Map<String, Type> inputs;
    private final ScriptLimits limits;
    private final int parallelism;

    Script(String name, Statement[] program, int slots, Map<String, Type> inputs, ScriptLimits limits, int parallelism) {
        this.name = name;
        this.program = program;
        this.slots = slots;
        this.inputs = inputs;
        this.limits = limits;
        this.parallelism = parallelism;
    }

    /**
     * @return the name of the script or null if it has none
     */
    public String getName() {
        return this.name;
    }

    /**
     * @return the names of the variables that can be set for a run
     */
    public Set<String> getInputs() {
        return this.inputs.keySet();
    }

    /**
     * @return the types of the variables that can be set for a run, by name
     */
    public Map<String, Type> getInputTypes() {
        return this.inputs;
    }

    public ScriptResult run() {
        return this.run(Map.of());
    }

    /**
     * Runs the script.
     * 
     * @param values values for variables with input="true", the others keep
     * the value from the script
     * @return the results (ScriptResult)
     * @throws ScriptException if the script fails or exceeds its limits
     */
    public ScriptResult run(Map<String, ?> values) {
        for (String input : values.keySet()) {
            if (!this.inputs.containsKey(input)) throw new ScriptException("Script has no input " + input);
        }

        ScriptRun run = new ScriptRun(this.limits, this.parallelism, Map.copyOf(values));
        try {
            Frame frame = new Frame(this.slots, run);
            Statement.executeAll(this.program, frame);
            frame.flush();
            return run.finish();
        }
        finally {
            run.close();
        }
    }
}
