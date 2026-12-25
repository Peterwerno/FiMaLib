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
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.fimalib.script.Script;
import org.fimalib.script.ScriptEngine;
import org.fimalib.script.ScriptException;
import org.fimalib.script.ScriptResult;
import org.fimalib.script.SourceReference;
import org.fimalib.script.Type;
import org.fimalib.simulation.SimulationBlock;
import org.mariadb.jdbc.MariaDbDataSource;

/**
 * Runs a script with market data and simulations from the command line and
 * prints its results.
 * 
 * @author Peter Werno
 */
public final class Main {
    private Main() {
    }

    public static void main(String[] args) throws IOException, SQLException {
        if (args.length == 0) {
            System.err.println("""
                    Usage: Main <script> [input=value ...]
                    Environment: FIMALIB_DB_URL, FIMALIB_DB_USER, FIMALIB_DB_PASSWORD, FIMALIB_USER_ID""");
            System.exit(2);
        }

        MariaDbDataSource database = new MariaDbDataSource(environment("FIMALIB_DB_URL"));
        database.setUser(environment("FIMALIB_DB_USER"));
        database.setPassword(environment("FIMALIB_DB_PASSWORD"));
        ScriptEngine engine = ScriptEngine.builder().add(new SimulationBlock())
                .add(new MarketDataBlock(database, Long.parseLong(environment("FIMALIB_USER_ID")))).build();
        try {
            Script script = engine.compile(Files.readAllBytes(Path.of(args[0])));
            ScriptResult result = script.run(inputs(script, Arrays.asList(args).subList(1, args.length)));
            System.out.print(format(result.values()) + formatSources(result.sources()));
        }
        catch (ScriptException ex) {
            System.err.println(ex.getMessage());
            for (Throwable cause = ex.getCause(); cause != null; cause = cause.getCause()) {
                if (cause instanceof SQLException) System.err.println(cause.getMessage());
            }
            System.exit(1);
        }
    }

    static Map<String, Object> inputs(Script script, List<String> arguments) {
        Map<String, Object> inputs = new HashMap<>();
        for (String argument : arguments) {
            int end = argument.indexOf('=');
            Type type = end < 0 ? null : script.getInputTypes().get(argument.substring(0, end));
            if (type == null) {
                throw new ScriptException("Unknown input " + argument + ", the script has " + script.getInputTypes());
            }
            inputs.put(argument.substring(0, end), parse(type, argument.substring(end + 1)));
        }

        return inputs;
    }

    private static Object parse(Type type, String text) {
        try {
            return switch (type) {
                case DOUBLE -> Double.valueOf(text);
                case INT -> Long.valueOf(text);
                case BOOLEAN -> Boolean.valueOf(text);
                case DATE -> LocalDate.parse(text);
                case STRING -> text;
                default -> throw new ScriptException("Lists cannot be given on the command line");
            };
        }
        catch (NumberFormatException | DateTimeParseException ex) {
            throw new ScriptException(text + " is not a valid " + type, 0, ex);
        }
    }

    /**
     * Formats single results as lines and lists as the columns of a table.
     */
    static String format(Map<String, Object> results) {
        StringBuilder text = new StringBuilder();
        Map<String, List<?>> lists = new LinkedHashMap<>();
        results.forEach((name, value) -> {
            if (value instanceof List<?> list) lists.put(name, list);
            else text.append(name).append(": ").append(value).append('\n');
        });
        if (lists.isEmpty()) return text.toString();

        text.append(String.join("\t", lists.keySet())).append('\n');
        int rows = lists.values().stream().mapToInt(List::size).max().orElse(0);
        for (int i = 0; i < rows; i++) {
            int row = i;
            text.append(lists.values().stream().map(list -> row < list.size() ? String.valueOf(list.get(row)) : "")
                    .collect(Collectors.joining("\t"))).append('\n');
        }

        return text.toString();
    }

    static String formatSources(List<SourceReference> sources) {
        if (sources.isEmpty()) return "";

        return "\nSources of the data:\n" + sources.stream().map(source -> "- " + source.name()
                + (source.url() == null ? "" : ", " + source.url())
                + (source.attribution() == null ? "" : " (" + source.attribution() + ")") + "\n").collect(Collectors.joining());
    }

    private static String environment(String name) {
        String value = System.getenv(name);
        if (value == null) throw new IllegalArgumentException("The environment variable " + name + " is not set");
        return value;
    }
}
