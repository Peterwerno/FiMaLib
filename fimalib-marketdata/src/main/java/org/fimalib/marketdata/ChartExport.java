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
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.PosixFilePermissions;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import javax.sql.DataSource;
import org.fimalib.script.ScriptEngine;
import org.fimalib.script.ScriptException;
import org.fimalib.script.ScriptResult;
import org.mariadb.jdbc.MariaDbDataSource;

/**
 * Writes the current values of the charts on the website into a JSON file, so
 * that the website needs no access to the database. Only sources whose licence
 * permits the use on a website are written.
 * 
 * @author Peter Werno
 */
public final class ChartExport {
    private static final String US_CURVE = "US Treasury par curve";
    private static final String GERMAN_CURVE = "German government zero curve, Bundesbank";
    private static final LocalDate FIRST_MONTH = LocalDate.of(2015, 1, 1);

    /** The user of the imports belongs to no group, so it can only use what everybody may use. */
    private static final String USER = "SELECT min(pkUserID) FROM fimalib_user.tblUsers "
            + "WHERE fldUserKind = 'technical' AND fldDisplayName = 'FiMaLib import' AND fldDeleted IS NULL";

    /** The latest day on which both curves exist */
    private static final String CURVE_DATE = """
            SELECT max(g.fldCurveDate) FROM fimalib_data.tblCurveSnapshots g
            JOIN fimalib_static.tblInstruments gi ON gi.pkInstrumentID = g.fkCurveID AND gi.fldDescription = ?
            JOIN fimalib_data.tblCurveSnapshots u ON u.fldCurveDate = g.fldCurveDate
            JOIN fimalib_static.tblInstruments ui ON ui.pkInstrumentID = u.fkCurveID AND ui.fldDescription = ?
            """;

    /** Latest versions of the values, without those that a review has rejected */
    private static final String INFLATION = """
            SELECT v.pkValueDate, max(if(i.fldDescription = 'Germany', v.fldValue, NULL)),
                max(if(i.fldDescription LIKE 'Euro area%', v.fldValue, NULL))
            FROM fimalib_data.tblSeries s
            JOIN fimalib_static.tblInstruments i ON i.pkInstrumentID = s.fkInstrumentID
            JOIN fimalib_static.tblIndicators n ON n.pkIndicatorID = s.fkIndicatorID
            JOIN fimalib_static.tblDataSources d ON d.pkDataSourceID = s.fkDataSourceID
            JOIN fimalib_data.tblSeriesValues v ON v.pkSeriesID = s.pkSeriesID
            WHERE n.fldIndicatorCode = 'HICP_INFLATION' AND s.fldFrequency = 'monthly' AND d.fldSourceName = 'Eurostat'
              AND (i.fldDescription = 'Germany' OR i.fldDescription LIKE 'Euro area%') AND v.pkValueDate >= ?
              AND v.pkVersion = (SELECT max(w.pkVersion) FROM fimalib_data.tblSeriesValues w
                  WHERE w.pkSeriesID = v.pkSeriesID AND w.pkValueDate = v.pkValueDate)
              AND ifnull((SELECT r.fldLevel FROM fimalib_static.tblQualityReviews r
                  WHERE r.fldDataArea = 'series' AND r.fkSeriesID = v.pkSeriesID
                    AND (r.fldFromDate IS NULL OR r.fldFromDate <= v.pkValueDate)
                    AND (r.fldToDate IS NULL OR r.fldToDate >= v.pkValueDate) AND r.fldReviewed >= v.fldRecorded
                  ORDER BY r.fldReviewed DESC, r.pkReviewID DESC LIMIT 1), 2) >= 2
            GROUP BY v.pkValueDate ORDER BY v.pkValueDate
            """;

    private static final String PUBLIC_SOURCES = """
            SELECT DISTINCT d.fldSourceName FROM fimalib_static.tblDataSources d
            JOIN fimalib_static.tblLicenceSources s ON s.pkfkDataSourceID = d.pkDataSourceID
            JOIN fimalib_static.tblLicences l ON l.pkLicenceID = s.pkfkLicenceID
            JOIN fimalib_static.tblLicenceUsages u ON u.pkfkLicenceID = l.pkLicenceID AND u.pkUsage = 'website'
            WHERE d.fldActive AND l.fldAllGroups AND l.fldStartDate <= ? AND (l.fldEndDate IS NULL OR l.fldEndDate >= ?)
            """;

    /**
     * All values are in percent.
     *
     * @param state the day or month of the latest values
     * @param series the values by name, one for each label
     */
    record Chart(String state, List<?> labels, Map<String, List<Double>> series, List<String> sources) {
    }

    private ChartExport() {
    }

    public static void main(String[] args) throws IOException, SQLException {
        if (args.length != 1) {
            System.err.println("""
                    Usage: ChartExport <file>
                    Environment: FIMALIB_DB_URL, FIMALIB_DB_USER, FIMALIB_DB_PASSWORD""");
            System.exit(2);
        }
        MariaDbDataSource database = new MariaDbDataSource(System.getenv("FIMALIB_DB_URL"));
        database.setUser(System.getenv("FIMALIB_DB_USER"));
        database.setPassword(System.getenv("FIMALIB_DB_PASSWORD"));
        try {
            Map<String, Chart> charts = read(database);
            write(Path.of(args[0]), toJson(charts));
            charts.forEach((name, chart) -> System.out.println(name + ": " + chart.state() + ", " + chart.sources()));
        }
        catch (ScriptException ex) {
            System.err.println(ex.getMessage());
            System.exit(1);
        }
    }

    static Map<String, Chart> read(DataSource database) throws SQLException {
        Map<String, Chart> charts = new LinkedHashMap<>();
        try (Connection connection = database.getConnection()) {
            charts.put("curves", readCurves(database, connection));
            charts.put("inflation", readInflation(connection));
            List<String> permitted = new ArrayList<>();
            try (PreparedStatement statement = connection.prepareStatement(PUBLIC_SOURCES)) {
                statement.setObject(1, LocalDate.now());
                statement.setObject(2, LocalDate.now());
                ResultSet rows = statement.executeQuery();
                while (rows.next()) permitted.add(rows.getString(1));
            }
            for (Chart chart : charts.values()) {
                if (chart.sources().isEmpty() || !permitted.containsAll(chart.sources())) {
                    throw new ScriptException("The licence does not permit the use on a website: " + chart.sources());
                }
            }
        }

        return charts;
    }

    private static Chart readCurves(DataSource database, Connection connection) throws SQLException {
        long user;
        LocalDate date;
        try (PreparedStatement users = connection.prepareStatement(USER);
                PreparedStatement dates = connection.prepareStatement(CURVE_DATE)) {
            ResultSet row = users.executeQuery();
            row.next();
            user = row.getLong(1);
            dates.setString(1, GERMAN_CURVE);
            dates.setString(2, US_CURVE);
            row = dates.executeQuery();
            row.next();
            date = row.getObject(1, LocalDate.class);
        }
        if (date == null) throw new ScriptException("There is no day with both curves");

        ScriptEngine engine = ScriptEngine.builder().add(new MarketDataBlock(database, user)).build();
        ScriptResult result;
        try (InputStream script = ChartExport.class.getResourceAsStream("chart-curves.xml")) {
            result = engine.compile(script.readAllBytes())
                    .run(Map.of("tradeDate", date, "usCurveName", US_CURVE, "bundCurveName", GERMAN_CURVE));
        }
        catch (IOException ex) {
            throw new IllegalStateException(ex);
        }
        Map<String, List<Double>> series = new LinkedHashMap<>();
        series.put("Germany", numbers(result.values().get("bund")));
        series.put("United States", numbers(result.values().get("us")));

        return new Chart(date.toString(), (List<?>) result.values().get("years"), series,
                result.sources().stream().map(source -> source.name()).toList());
    }

    private static List<Double> numbers(Object list) {
        return ((List<?>) list).stream().map(value -> ((Number) value).doubleValue()).toList();
    }

    private static Chart readInflation(Connection connection) throws SQLException {
        List<String> months = new ArrayList<>();
        List<Double> germany = new ArrayList<>();
        List<Double> euroArea = new ArrayList<>();
        try (PreparedStatement statement = connection.prepareStatement(INFLATION)) {
            statement.setObject(1, FIRST_MONTH);
            ResultSet rows = statement.executeQuery();
            while (rows.next()) {
                if (rows.getBigDecimal(2) == null || rows.getBigDecimal(3) == null) continue;
                months.add(YearMonth.from(rows.getObject(1, LocalDate.class)).toString());
                germany.add(rows.getBigDecimal(2).movePointRight(2).doubleValue());
                euroArea.add(rows.getBigDecimal(3).movePointRight(2).doubleValue());
            }
        }
        if (months.isEmpty()) throw new ScriptException("There are no values of inflation");

        Map<String, List<Double>> series = new LinkedHashMap<>();
        series.put("Germany", germany);
        series.put("Euro area", euroArea);

        return new Chart(months.get(months.size() - 1), months, series, List.of("Eurostat"));
    }

    static String toJson(Map<String, Chart> charts) {
        return charts.entrySet().stream().map(entry -> {
            Chart chart = entry.getValue();
            return text(entry.getKey()) + ":{\"state\":" + text(chart.state()) + ",\"sources\":" + list(chart.sources())
                    + ",\"labels\":" + list(chart.labels()) + ",\"series\":" + chart.series().entrySet().stream()
                            .map(series -> "[" + text(series.getKey()) + "," + list(series.getValue()) + "]")
                            .collect(Collectors.joining(",", "[", "]"))
                    + "}";
        }).collect(Collectors.joining(",\n", "{", "}\n"));
    }

    private static String list(List<?> values) {
        return values.stream().map(value -> value instanceof Number ? value.toString() : text(value.toString()))
                .collect(Collectors.joining(",", "[", "]"));
    }

    private static String text(String value) {
        return '"' + value.replace("\\", "\\\\").replace("\"", "\\\"") + '"';
    }

    /** A visitor never sees half a file. The web server is another user, so everybody can read it. */
    private static void write(Path file, String content) throws IOException {
        Path temporary = file.resolveSibling(file.getFileName() + ".new");
        Files.writeString(temporary, content, StandardCharsets.UTF_8);
        Files.setPosixFilePermissions(temporary, PosixFilePermissions.fromString("rw-r--r--"));
        Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
    }
}
