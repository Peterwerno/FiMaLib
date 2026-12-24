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
 * This exception is thrown if a script is invalid or fails while running.
 * It carries the line of the script, or 0 if the line is not known.
 * 
 * @author Peter Werno
 */
public class ScriptException extends RuntimeException {
    private static final long serialVersionUID = 1L;

    private final int line;
    private final String text;

    public ScriptException(String text) {
        this(text, 0, null);
    }

    public ScriptException(String text, int line) {
        this(text, line, null);
    }

    public ScriptException(String text, int line, Throwable cause) {
        super(line > 0 ? "Line " + line + ": " + text : text, cause);
        this.line = line;
        this.text = text;
    }

    /**
     * @return the line in the script or 0 if it is not known
     */
    public int getLine() {
        return this.line;
    }

    /**
     * Returns this exception with a line, unless it already has one.
     * 
     * @param line (int) the line in the script
     * @return the exception (ScriptException)
     */
    public ScriptException atLine(int line) {
        return this.line > 0 ? this : new ScriptException(this.text, line, this);
    }

    /**
     * @return the message without the line
     */
    protected String getText() {
        return this.text;
    }
}
