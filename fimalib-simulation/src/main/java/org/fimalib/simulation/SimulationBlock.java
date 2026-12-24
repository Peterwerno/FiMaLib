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

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import org.fimalib.script.BuildingBlock;

/**
 * Adds the element simulation (Monte Carlo) to the script language.
 * 
 * @author Peter Werno
 */
public final class SimulationBlock implements BuildingBlock {
    @Override
    public String getSchema() {
        try (InputStream in = SimulationBlock.class.getResourceAsStream("simulation.xsd.inc")) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
        catch (IOException ex) {
            throw new IllegalStateException("Schema cannot be read", ex);
        }
    }

    @Override
    public Map<String, StatementCompiler> getStatements() {
        return Map.of("simulation", (element, compiler) -> new SimulationCompiler(element, compiler).compile());
    }
}
