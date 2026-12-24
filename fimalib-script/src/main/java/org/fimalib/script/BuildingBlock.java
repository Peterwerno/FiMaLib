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

/**
 * An extension of the script language, for example the Monte Carlo simulation.
 * A script can only use the building blocks that were added to the engine.
 * 
 * @author Peter Werno
 */
public interface BuildingBlock {
    /**
     * Turns an element into a command.
     */
    interface StatementCompiler {
        Statement compile(ScriptElement element, ScriptCompiler compiler);
    }

    /**
     * Returns the XML schema definitions of the elements, without the
     * surrounding schema element. Commands belong to the substitution group
     * "statement". The definitions become part of the schema of the language,
     * so they can use its types, such as "name" and "formula".
     * 
     * @return the definitions (String)
     */
    String getSchema();

    /**
     * @return the compiler for each command, by the name of its element
     */
    Map<String, StatementCompiler> getStatements();
}
