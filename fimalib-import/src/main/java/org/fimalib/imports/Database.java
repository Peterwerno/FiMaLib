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
package org.fimalib.imports;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Small helper around a JDBC connection that reuses prepared statements.
 */
class Database implements AutoCloseable {

    private final Connection connection;
    private final Map<String, PreparedStatement> statements = new HashMap<>();

    Database(Connection connection) throws SQLException {
        this.connection = connection;
        connection.setAutoCommit(false);
    }

    /** Inserts a row and returns the number given by the database, or 0 if the key is not generated. */
    long insert(String table, Map<String, ?> values) throws SQLException {
        PreparedStatement statement = prepare("INSERT INTO " + table + " (" + String.join(", ", values.keySet())
                + ") VALUES (" + "?, ".repeat(values.size() - 1) + "?)");
        set(statement, values.values());
        statement.executeUpdate();
        try (ResultSet keys = statement.getGeneratedKeys()) {
            return keys.next() ? keys.getLong(1) : 0;
        }
    }

    /** Inserts many rows with the same columns. */
    void insertAll(String table, List<Map<String, ?>> rows) throws SQLException {
        if (rows.isEmpty()) {
            return;
        }
        Collection<String> columns = rows.get(0).keySet();
        try (PreparedStatement statement = connection.prepareStatement("INSERT INTO " + table + " ("
                + String.join(", ", columns) + ") VALUES (" + "?, ".repeat(columns.size() - 1) + "?)")) {
            int count = 0;
            for (Map<String, ?> row : rows) {
                set(statement, row.values());
                statement.addBatch();
                if (++count % 1000 == 0) {
                    statement.executeBatch();
                }
            }
            statement.executeBatch();
        }
    }

    int update(String table, Map<String, ?> values, Map<String, ?> key) throws SQLException {
        PreparedStatement statement = prepare("UPDATE " + table + " SET "
                + values.keySet().stream().map(name -> name + " = ?").collect(Collectors.joining(", "))
                + " WHERE " + key.keySet().stream().map(name -> name + " = ?").collect(Collectors.joining(" AND ")));
        List<Object> parameters = new ArrayList<>(values.values());
        parameters.addAll(key.values());
        set(statement, parameters);
        return statement.executeUpdate();
    }

    /** Returns the first row of a query, or null if there is none. */
    Map<String, Object> row(String sql, Object... parameters) throws SQLException {
        List<Map<String, Object>> rows = rows(sql, parameters);
        return rows.isEmpty() ? null : rows.get(0);
    }

    List<Map<String, Object>> rows(String sql, Object... parameters) throws SQLException {
        PreparedStatement statement = prepare(sql);
        set(statement, Arrays.asList(parameters));
        try (ResultSet result = statement.executeQuery()) {
            List<Map<String, Object>> rows = new ArrayList<>();
            int columns = result.getMetaData().getColumnCount();
            while (result.next()) {
                Map<String, Object> row = new HashMap<>();
                for (int i = 1; i <= columns; i++) {
                    row.put(result.getMetaData().getColumnLabel(i), result.getObject(i));
                }
                rows.add(row);
            }
            return rows;
        }
    }

    /** Returns the number selected by a query, or null if there is no row. */
    Long number(String sql, Object... parameters) throws SQLException {
        Map<String, Object> row = row(sql, parameters);
        Object value = row == null ? null : row.values().iterator().next();
        return value == null ? null : ((Number)value).longValue();
    }

    void commit() throws SQLException {
        connection.commit();
    }

    void rollback() throws SQLException {
        connection.rollback();
    }

    @Override
    public void close() throws SQLException {
        connection.close();
    }

    private PreparedStatement prepare(String sql) throws SQLException {
        PreparedStatement statement = statements.get(sql);
        if (statement == null) {
            statement = connection.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS);
            statements.put(sql, statement);
        }
        return statement;
    }

    private static void set(PreparedStatement statement, Collection<?> parameters) throws SQLException {
        int i = 1;
        for (Object parameter : parameters) {
            statement.setObject(i++, parameter);
        }
    }
}
