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
import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * An XML element of a script with its line.
 * 
 * @author Peter Werno
 */
public final class ScriptElement {
    private final String name;
    private final Map<String, String> attributes;
    private final List<ScriptElement> children = new ArrayList<>();
    private final int line;

    ScriptElement(String name, Map<String, String> attributes, int line) {
        this.name = name;
        this.attributes = attributes;
        this.line = line;
    }

    void add(ScriptElement child) {
        this.children.add(child);
    }

    public String getName() {
        return this.name;
    }

    public int getLine() {
        return this.line;
    }

    /**
     * @return the value of the attribute or null if it is missing
     */
    public String getAttribute(String name) {
        return this.attributes.get(name);
    }

    public List<ScriptElement> getChildren() {
        return Collections.unmodifiableList(this.children);
    }

    /**
     * @return the child elements with this name
     */
    public List<ScriptElement> getChildren(String name) {
        return this.children.stream().filter(child -> child.name.equals(name)).toList();
    }

    /**
     * @return the first child element with this name or null
     */
    public ScriptElement getChild(String name) {
        List<ScriptElement> found = this.getChildren(name);
        return found.isEmpty() ? null : found.get(0);
    }

    public ScriptException error(String text) {
        return new ScriptException(text, this.line);
    }
}
