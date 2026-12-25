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
package org.fimalib.db;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;

import org.fimalib.calc.cal.daycount.DaycountConvention;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

/**
 * Installs the schema on a real MariaDB server and checks with sample data that
 * it answers the questions it was designed for. See README.md for the setup.
 */
@EnabledIfEnvironmentVariable(named = "FIMALIB_TEST_DB_URL", matches = ".+")
class SchemaTest {

    private static final List<String> DATABASES =
            List.of("fimalib_raw", "fimalib_static", "fimalib_data", "fimalib_user");

    /** Quality of a time series value v: latest review after its recording, otherwise silver. */
    private static final String QUALITY = """
            (SELECT ifnull((SELECT r.fldLevel FROM fimalib_static.tblQualityReviews r
              WHERE r.fkSeriesID = v.pkSeriesID AND v.pkValueDate BETWEEN r.fldFromDate AND r.fldToDate
                AND r.fldReviewed >= v.fldRecorded
              ORDER BY r.fldReviewed DESC, r.pkReviewID DESC LIMIT 1), 2))
            """;

    private static Connection connection;
    private static boolean installed;

    @BeforeAll
    static void install() throws Exception {
        connection = DriverManager.getConnection(System.getenv("FIMALIB_TEST_DB_URL"));
        // Never touch an existing installation: only what this test creates is dropped later.
        assertEquals("0", query("SELECT count(*) FROM information_schema.schemata WHERE schema_name LIKE 'fimalib%'"),
                "The test server already has a FiMaLib database");
        assertEquals("0", query("SELECT count(*) FROM mysql.global_priv WHERE user = 'fimalib_app'"),
                "The test server already has the role fimalib_app");
        installed = true;
        run("schema-1.0.0.sql");
        run("roles-1.0.0.sql");
        run("sample-data.sql");
    }

    @AfterAll
    static void remove() throws SQLException {
        if (connection == null) {
            return;
        }
        try (Connection closing = connection; Statement statement = closing.createStatement()) {
            if (installed) {
                statement.execute("SET FOREIGN_KEY_CHECKS = 0");
                for (String database : DATABASES) {
                    statement.execute("DROP DATABASE IF EXISTS " + database);
                }
                statement.execute("DROP ROLE IF EXISTS fimalib_app");
            }
        }
    }

    // ---- Schema ----

    @Test
    void versionIsRecordedForEachDatabase() throws SQLException {
        assertEquals("data 1.0.0, raw 1.0.0, static 1.0.0, user 1.0.0", query("""
                SELECT group_concat(concat(pkSchemaName, ' ', fldMajorVersion, '.', fldMinorVersion, '.', fldRelease)
                    ORDER BY pkSchemaName SEPARATOR ', ')
                FROM fimalib_static.tblVersions"""));
    }

    @Test
    void secondInstallationChangesNothing() throws SQLException {
        assertThrows(SQLException.class, () -> run("schema-1.0.0.sql"));
        assertEquals("4", query("SELECT count(*) FROM fimalib_static.tblVersions"));
    }

    /** Actions of foreign keys do not fire triggers and would be missing in the audit history. */
    @Test
    void foreignKeysHaveNoActions() throws SQLException {
        assertEquals("0", query("""
                SELECT count(*) FROM information_schema.referential_constraints
                WHERE constraint_schema LIKE 'fimalib%'
                  AND (delete_rule NOT IN ('RESTRICT', 'NO ACTION') OR update_rule NOT IN ('RESTRICT', 'NO ACTION'))"""));
    }

    @Test
    void foreignKeysPointToExistingTables() throws SQLException {
        assertEquals("0", query("""
                SELECT count(*) FROM information_schema.key_column_usage k
                LEFT JOIN information_schema.columns c ON c.table_schema = k.referenced_table_schema
                    AND c.table_name = k.referenced_table_name AND c.column_name = k.referenced_column_name
                WHERE k.constraint_schema LIKE 'fimalib%' AND k.referenced_table_name IS NOT NULL
                  AND c.column_name IS NULL"""));
    }

    @Test
    void daycountCodesNameExistingClasses() throws Exception {
        String classes = query("""
                SELECT group_concat(fldClassName) FROM fimalib_static.tblCodeValues WHERE pkCodeList = 'daycount'""");
        for (String name : classes.split(",")) {
            assertInstanceOf(DaycountConvention.class, Class.forName(name).getDeclaredConstructor().newInstance());
        }
    }

    @Test
    void invalidRowsAreRejected() {
        assertRejected("INSERT INTO fimalib_static.tblCountries (pkfkInstrumentID) VALUES (999)");
        assertRejected("DELETE FROM fimalib_static.tblInstruments WHERE pkInstrumentID = 11");
        assertRejected("UPDATE fimalib_static.tblInstruments SET fldStatus = 'aktiv' WHERE pkInstrumentID = 30");
        assertRejected("UPDATE fimalib_static.tblInstruments SET fldStatus = 'ACTIVE' WHERE pkInstrumentID = 30");
        assertRejected("UPDATE fimalib_static.tblQualityReviews SET fldLevel = 4 WHERE pkReviewID = 1");
        assertRejected("UPDATE fimalib_static.tblLicences SET fldEndDate = '2019-01-01' WHERE pkLicenceID = 1");
        assertRejected("""
                INSERT INTO fimalib_raw.tblRawDeliveries (pkDeliveryID, fkDataSourceID, fkRunID, fldReceived,
                    fldOrigin, fldFormat, fldChecksum, fldSize)
                VALUES (UUID(), 2, 1, '2026-12-02', 'kurse.csv', 'csv', 'abc', 60)""");
    }

    /** Trade numbers that differ in case only are different trades. */
    @Test
    void tradeNumbersAreUniqueAndCaseSensitive() throws SQLException {
        String insert = """
                INSERT INTO fimalib_data.tblPriceObservations (pkTradeDate, pkObservationID, fkInstrumentID,
                    fkDataSourceID, fldExternalID, fldVersion, fldStatus, fldPriceType, fldQuotation, fldRecorded, fkRunID)
                VALUES ('2026-11-02', UUID(), 40, 1, '%s', 1, 'new', 'trade', 'cleanPercent', '2026-11-02', 1)""";
        execute(insert.formatted("aB"));
        execute(insert.formatted("Ab"));
        assertRejected(insert.formatted("aB"));
    }

    @Test
    void applicationCannotChangeMarketData() throws SQLException {
        assertEquals("12 tables: Select,Insert", query("""
                SELECT concat(count(*), ' tables: ', group_concat(DISTINCT Table_priv))
                FROM mysql.tables_priv
                WHERE User = 'fimalib_app' AND (Db = 'fimalib_raw' OR Table_name IN ('tblPriceObservations',
                    'tblObservationFlags', 'tblSeriesValues', 'tblCurveSnapshots', 'tblCurvePoints',
                    'tblCurveParameters', 'tblRunInputs', 'tblQualityReviews', 'tblAccessLog'))"""));
        assertEquals("0", query("""
                SELECT count(*) FROM mysql.tables_priv
                WHERE User = 'fimalib_app' AND (Table_priv LIKE '%Drop%' OR Table_priv LIKE '%Alter%')"""));
    }

    @Test
    void applicationHasRightsOnEveryTable() throws SQLException {
        assertEquals("0", query("""
                SELECT count(*) FROM information_schema.tables t
                LEFT JOIN mysql.tables_priv p ON p.Db = t.table_schema AND p.Table_name = t.table_name
                    AND p.User = 'fimalib_app'
                WHERE t.table_schema LIKE 'fimalib%' AND p.User IS NULL"""));
    }

    // ---- Bonds and swaps ----

    @Test
    void couponStepsAndChangesToFloating() throws SQLException {
        String rule = """
                SELECT concat_ws(' ', fldRateKind, round(fldRate, 3), round(fldSpread, 4))
                FROM fimalib_static.tblLegPeriods
                WHERE pkfkInstrumentID = 30 AND pkfkDataSourceID = 1 AND pkStartDate <= '%s'
                ORDER BY pkStartDate DESC LIMIT 1""";
        assertEquals("fixed 0.030", query(rule.formatted("2026-06-01")));
        assertEquals("fixed 0.035", query(rule.formatted("2029-06-01")));
        assertEquals("floating 0.0125", query(rule.formatted("2031-06-01")));
    }

    @Test
    void swapHasTwoLegs() throws SQLException {
        assertEquals("-1 fixed, 1 floating", query("""
                SELECT group_concat(concat(l.fldDirection, ' ', p.fldRateKind) ORDER BY l.pkLegNumber SEPARATOR ', ')
                FROM fimalib_static.tblLegs l
                JOIN fimalib_static.tblLegPeriods p ON p.pkfkInstrumentID = l.pkfkInstrumentID
                    AND p.pkfkDataSourceID = l.pkfkDataSourceID AND p.pkfkLegNumber = l.pkLegNumber
                WHERE l.pkfkInstrumentID = 32"""));
    }

    @Test
    void inflationLinkedBondHasIndexAndBase() throws SQLException {
        assertEquals("HVPI 104.5 3 1", query("""
                SELECT concat_ws(' ', i.fldDescription, round(p.fldIndexBase, 1), p.fldIndexLag, n.fldIndexed)
                FROM fimalib_static.tblLegPeriods p
                JOIN fimalib_static.tblInstruments i ON i.pkInstrumentID = p.fkReferenceID
                JOIN fimalib_static.tblLegNotionals n ON n.pkfkInstrumentID = p.pkfkInstrumentID
                WHERE p.pkfkInstrumentID = 31"""));
    }

    @Test
    void outstandingAmountAfterTapAndBuyback() throws SQLException {
        assertEquals("650000000", query("""
                SELECT round(sum(fldAmount)) FROM fimalib_static.tblIssuances
                WHERE fkInstrumentID = 30 AND fldTradeDate <= '2026-12-25'"""));
    }

    @Test
    void bestRankedSourceWinsForStaticData() throws SQLException {
        assertEquals("subordinated", query("""
                SELECT b.fldSeniority FROM fimalib_static.tblBonds b
                JOIN fimalib_static.tblSourcePriorities p ON p.pkfkDataSourceID = b.pkfkDataSourceID
                    AND p.pkDataDomain = 'static'
                WHERE b.pkfkInstrumentID = 30 ORDER BY p.fldRank LIMIT 1"""));
    }

    // ---- Prices, series and curves ----

    /** T2 is corrected later, T3 cancelled, and the price of T4 is published later. */
    @Test
    void averagePriceDependsOnTheKnowledgeTime() throws SQLException {
        String average = """
                SELECT round(sum(fldValue * fldAmount) / sum(fldAmount), 4)
                FROM (SELECT *, row_number() OVER (PARTITION BY fkDataSourceID, fldExternalID
                          ORDER BY fldVersion DESC) latest
                      FROM fimalib_data.tblPriceObservations
                      WHERE pkTradeDate = '2026-12-21' AND fkInstrumentID = 30 AND fldRecorded <= '%s') o
                WHERE latest = 1 AND fldStatus <> 'cancelled' AND fldValue IS NOT NULL""";
        assertEquals("88.1111", query(average.formatted("2026-12-21 23:59"))); // (99*1 + 98*3 + 80*5) / 9
        assertEquals("99.3125", query(average.formatted("2026-12-24")));       // (99*1 + 99.5*3 + 99.25*4) / 8
    }

    @Test
    void historicalPriceKeepsCurrencyAndEvidence() throws SQLException {
        assertEquals("1857-04-28 90.50 percentOfNominal Vereinsthaler newspaper", query("""
                SELECT concat_ws(' ', o.pkTradeDate, round(o.fldValue, 2), o.fldQuotation, i.fldDescription,
                    d.fldDocumentKind)
                FROM fimalib_data.tblPriceObservations o
                JOIN fimalib_static.tblInstruments i ON i.pkInstrumentID = o.fkCurrencyID
                JOIN fimalib_static.tblDocuments d ON d.pkDocumentID = o.fkDocumentID
                WHERE o.fkInstrumentID = 40 AND o.pkTradeDate < '1900-01-01'"""));
    }

    @Test
    void referenceRateBeforeItsCorrection() throws SQLException {
        assertEquals("0.0193", query("""
                SELECT round(fldValue, 4) FROM fimalib_data.tblSeriesValues
                WHERE pkSeriesID = 1 AND pkValueDate = '2026-12-21' AND fldRecorded <= '2026-12-22 08:00'
                ORDER BY pkVersion DESC LIMIT 1"""));
    }

    @Test
    void parallelSeriesForOneBond() throws SQLException {
        assertEquals("4 COB_EU 99.10, 4 COB_US 99.40, 1 COB_EU 99.20, 2 COB_EU 99.30", query("""
                SELECT group_concat(concat_ws(' ', s.fkDataSourceID, t.fldSnapCode, round(v.fldValue, 2))
                    ORDER BY s.pkSeriesID SEPARATOR ', ')
                FROM fimalib_data.tblSeries s
                JOIN fimalib_static.tblSnapTimes t ON t.pkSnapTimeID = s.fkSnapTimeID
                JOIN fimalib_data.tblSeriesValues v ON v.pkSeriesID = s.pkSeriesID
                WHERE s.fkInstrumentID = 30 AND v.pkValueDate = '2026-12-21'"""));
    }

    /** Selection 1 prefers the own price, selection 2 accepts gold only and falls back to the reviewed source. */
    @Test
    void selectionFollowsRankAndQuality() throws SQLException {
        String selected = """
                SELECT round(z.fldValue, 2)
                FROM fimalib_static.tblSeriesSelectionRules x
                JOIN fimalib_data.tblSeries s ON (x.fkDataSourceID IS NULL OR x.fkDataSourceID = s.fkDataSourceID)
                    AND (x.fkSnapTimeID IS NULL OR x.fkSnapTimeID = s.fkSnapTimeID)
                JOIN (SELECT v.*, """ + QUALITY + """
                       quality FROM fimalib_data.tblSeriesValues v) z
                    ON z.pkSeriesID = s.pkSeriesID AND z.quality >= x.fldMinQuality
                WHERE x.pkfkSelectionID = %d AND s.fkInstrumentID = 30 AND s.fldMeasure = 'close'
                  AND z.pkValueDate = '2026-12-21'
                ORDER BY x.pkRank, z.pkVersion DESC LIMIT 1""";
        assertEquals("99.10", query(selected.formatted(1)));
        assertEquals("99.20", query(selected.formatted(2)));
    }

    @Test
    void correctionAfterReviewIsSilverAgain() throws SQLException {
        assertEquals("1:3, 2:2", query("SELECT group_concat(concat(v.pkVersion, ':', " + QUALITY + """
                ) ORDER BY v.pkVersion SEPARATOR ', ')
                FROM fimalib_data.tblSeriesValues v
                WHERE v.pkSeriesID = 12 AND v.pkValueDate = '2026-12-22'"""));
    }

    @Test
    void svenssonParametersGiveTheZeroRate() throws SQLException {
        double b0 = parameter("beta0");
        double b1 = parameter("beta1");
        double b2 = parameter("beta2");
        double b3 = parameter("beta3");
        double x1 = 10 / parameter("tau1");
        double x2 = 10 / parameter("tau2");
        double slope1 = (1 - Math.exp(-x1)) / x1;
        double slope2 = (1 - Math.exp(-x2)) / x2;
        double rate = b0 + b1 * slope1 + b2 * (slope1 - Math.exp(-x1)) + b3 * (slope2 - Math.exp(-x2));
        assertEquals(3.221197, rate, 1e-6);
    }

    // ---- Raw data, licences ----

    @Test
    void valueLeadsBackToTheRawRecord() throws SQLException {
        assertEquals("101.25 | S11;21.12.26;101,25 | kurse.csv", query("""
                SELECT concat_ws(' | ', round(v.fldValue, 2), r.fldContent, d.fldOrigin)
                FROM fimalib_data.tblSeriesValues v
                JOIN fimalib_raw.tblRawRecords r ON r.pkRawRecordID = v.fkRawRecordID
                JOIN fimalib_raw.tblRawDeliveries d ON d.pkDeliveryID = r.fkDeliveryID
                WHERE v.pkSeriesID = 20"""));
    }

    @Test
    void failedConversionsAreFound() throws SQLException {
        assertEquals("2: Kennung unbekannt", query("""
                SELECT concat(r.fldRecordNumber, ': ', x.fldMessage) FROM fimalib_raw.tblRawResults x
                JOIN fimalib_raw.tblRawRecords r ON r.pkRawRecordID = x.pkfkRawRecordID
                WHERE x.fldStatus = 'failed'"""));
    }

    /** User 1 is in the licensed group, user 2 is not. The licence of source 3 has expired. */
    @Test
    void licencesDecideWhichSourcesAreAccessible() throws SQLException {
        String sources = """
                SELECT group_concat(DISTINCT s.pkfkDataSourceID ORDER BY s.pkfkDataSourceID)
                FROM fimalib_static.tblLicences l
                JOIN fimalib_static.tblLicenceSources s ON s.pkfkLicenceID = l.pkLicenceID
                JOIN fimalib_static.tblLicenceUsages u ON u.pkfkLicenceID = l.pkLicenceID AND u.pkUsage = '%s'
                WHERE l.fldStartDate <= '2026-12-25' AND (l.fldEndDate IS NULL OR l.fldEndDate >= '2026-12-25')
                  AND (l.fldAllGroups OR EXISTS (SELECT 1 FROM fimalib_static.tblLicenceGroups g
                      JOIN fimalib_user.tblUserGroups m ON m.pkfkGroupID = g.pkGroupID
                      WHERE g.pkfkLicenceID = l.pkLicenceID AND m.pkfkUserID = %d))""";
        assertEquals("1,2,4,6", query(sources.formatted("display", 1)));
        assertEquals("1,4,6", query(sources.formatted("export", 1)));
        assertEquals("1,4,6", query(sources.formatted("display", 2)));
    }

    @Test
    void resultInheritsTheStrictestRule() throws SQLException {
        assertEquals("internal", query("""
                SELECT l.fldDerivedRule FROM fimalib_data.tblRunInputs i
                JOIN fimalib_static.tblLicenceSources s ON s.pkfkDataSourceID = i.pkfkDataSourceID
                JOIN fimalib_static.tblLicences l ON l.pkLicenceID = s.pkfkLicenceID
                WHERE i.pkfkRunID = 2
                ORDER BY field(l.fldDerivedRule, 'forbidden', 'internal', 'free') LIMIT 1"""));
    }

    // ---- Helpers ----

    private static double parameter(String name) throws SQLException {
        return Double.parseDouble(query(
                "SELECT fldValue FROM fimalib_data.tblCurveParameters WHERE pkParameter = '" + name + "'"));
    }

    /** Returns the single value of a query. */
    private static String query(String sql) throws SQLException {
        try (Statement statement = connection.createStatement(); ResultSet result = statement.executeQuery(sql)) {
            List<String> rows = new ArrayList<>();
            while (result.next()) {
                rows.add(result.getString(1));
            }
            assertEquals(1, rows.size(), "Number of rows of " + sql);
            return rows.get(0);
        }
    }

    private static void execute(String sql) throws SQLException {
        try (Statement statement = connection.createStatement()) {
            statement.execute(sql);
        }
    }

    private static void assertRejected(String sql) {
        assertThrows(SQLException.class, () -> execute(sql), sql);
    }

    /** Runs a script. Statements end with a semicolon at the end of a line. */
    private static void run(String resource) throws IOException, SQLException {
        String script;
        try (InputStream in = SchemaTest.class.getResourceAsStream(resource)) {
            script = new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
        for (String sql : script.replaceAll("(?m)^--.*$", "").split(";\\s*(\\n|$)")) {
            if (!sql.isBlank()) {
                execute(sql);
            }
        }
    }
}
