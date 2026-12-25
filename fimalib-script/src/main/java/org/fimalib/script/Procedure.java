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
 * A procedure defined in a script.
 * 
 * @param parameters the parameters by their names, in the order of the script
 * @param body the commands
 * @param depth the nesting of the commands, including called procedures
 * @param calculationsOnly true if it can run in a simulation, because it only
 * calculates
 * 
 * @author Peter Werno
 */
record Procedure(Map<String, Parameter> parameters, Statement[] body, int depth, boolean calculationsOnly) {
    /**
     * @param variable holds the value during a call
     * @param value the default or starting value, null if an argument is required
     * @param output true if the parameter returns a result
     */
    record Parameter(Variable variable, Expression value, boolean output) {
    }
}
