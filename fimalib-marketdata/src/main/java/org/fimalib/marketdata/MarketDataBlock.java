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
package org.fimalib.marketdata;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import javax.sql.DataSource;
import org.fimalib.script.BuildingBlock;

/**
 * Adds the element marketdata to the script language. It reads bonds and
 * prices from the FiMaLib database and never writes to it.
 * 
 * @author Peter Werno
 */
public final class MarketDataBlock implements BuildingBlock {
    private final DataSource dataSource;
    private final long userId;

    /**
     * @param dataSource (DataSource) the FiMaLib database, each run of a script
     * uses one connection
     * @param userId (long) the number of the user in tblUsers, for whom the
     * scripts run. Scripts only see sources that are licensed for this user.
     */
    public MarketDataBlock(DataSource dataSource, long userId) {
        this.dataSource = dataSource;
        this.userId = userId;
    }

    @Override
    public String getSchema() {
        try (InputStream in = MarketDataBlock.class.getResourceAsStream("marketdata.xsd.inc")) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
        catch (IOException ex) {
            throw new IllegalStateException("Schema cannot be read", ex);
        }
    }

    @Override
    public Map<String, StatementCompiler> getStatements() {
        return Map.of("marketdata", new MarketDataCompiler(run -> run.getResource(this, MarketData.class,
                () -> new MarketData(this.dataSource, this.userId, run)))::compile);
    }
}
