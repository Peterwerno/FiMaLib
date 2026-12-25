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

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import javax.xml.validation.Schema;

/**
 * Compiles scripts. The operator chooses the building blocks and limits here,
 * scripts cannot change them.
 * 
 * @author Peter Werno
 */
public final class ScriptEngine {
    private final ScriptLimits limits;
    private final int parallelism;
    private final Map<String, BuildingBlock.StatementCompiler> statements = new HashMap<>();
    private final String schemaText;
    private final Schema schema;

    private ScriptEngine(Builder builder) {
        this.limits = builder.limits;
        this.parallelism = builder.parallelism;

        StringBuilder definitions = new StringBuilder();
        for (BuildingBlock block : builder.blocks) {
            definitions.append(block.getSchema());
            block.getStatements().forEach((name, statement) -> {
                if (this.statements.put(name, statement) != null) {
                    throw new IllegalArgumentException("Element " + name + " is defined by two building blocks");
                }
            });
        }
        this.schemaText = ScriptReader.createSchemaText(definitions.toString());
        this.schema = ScriptReader.createSchema(this.schemaText);
    }

    public static Builder builder() {
        return new Builder();
    }

    /**
     * @return the XML schema of the language with all building blocks of this
     * engine, for example for an editor
     */
    public String getSchema() {
        return this.schemaText;
    }

    public Script compile(String source) {
        return this.compile(source.getBytes(StandardCharsets.UTF_8));
    }

    /**
     * Reads and checks a script.
     * 
     * @param source (byte[]) the XML document
     * @return the script (Script)
     * @throws ScriptException if the script is invalid
     */
    public Script compile(byte[] source) {
        ScriptElement root = ScriptReader.read(source, this.schema, this.limits);
        return new ScriptCompiler(this.limits, this.statements).compile(root, this.parallelism);
    }

    /**
     * Collects the settings of an engine.
     */
    public static final class Builder {
        private final List<BuildingBlock> blocks = new ArrayList<>();
        private ScriptLimits limits = ScriptLimits.defaults();
        private int parallelism = Runtime.getRuntime().availableProcessors();

        private Builder() {
        }

        public Builder add(BuildingBlock block) {
            this.blocks.add(block);
            return this;
        }

        public Builder limits(ScriptLimits limits) {
            this.limits = limits;
            return this;
        }

        /**
         * @param threads (int) the number of threads for one run
         */
        public Builder parallelism(int threads) {
            if (threads < 1) throw new IllegalArgumentException("At least one thread is needed");
            this.parallelism = threads;
            return this;
        }

        public ScriptEngine build() {
            return new ScriptEngine(this);
        }
    }
}
