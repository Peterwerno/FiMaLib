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

/**
 * A compiled command of a script.
 * 
 * @author Peter Werno
 */
public abstract class Statement {
    private final int line;
    private final int cost;

    /**
     * @param element (ScriptElement) the element that contains the command
     * @param formulas (Expression...) the formulas calculated in each execution
     */
    protected Statement(ScriptElement element, Expression... formulas) {
        this.line = element.getLine();

        int size = 1;
        for (Expression formula : formulas) size += formula.getSize();
        this.cost = size;
    }

    protected abstract void execute(Frame frame);

    /**
     * Executes commands in their order and counts their calculation steps.
     */
    public static void executeAll(Statement[] statements, Frame frame) {
        for (Statement statement : statements) {
            try {
                frame.charge(statement.cost);
                statement.execute(frame);
            }
            catch (ScriptException ex) {
                throw ex.atLine(statement.line);
            }
        }
    }
}
