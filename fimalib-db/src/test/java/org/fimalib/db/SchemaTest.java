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
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;

import org.fimalib.calc.cal.daycount.D30_360_ISDA;
import org.fimalib.calc.cal.daycount.DAct_Act_ICMA;
import org.fimalib.calc.cal.daycount.DaycountConvention;
import org.fimalib.instrument.Bond;
import org.fimalib.instrument.BondException;
import org.fimalib.instrument.DiscountBill;
import org.fimalib.instrument.FixedLeg;
import org.fimalib.instrument.FixedRateBond;
import org.fimalib.instrument.InflationLinkedBond;
import org.fimalib.instrument.InterestRateSwap;
import org.fimalib.instrument.MarketConvention;
import org.fimalib.instrument.MarketRule;
import org.fimalib.instrument.SwapConvention;
import org.fimalib.instrument.SwapRule;
import org.fimalib.instrument.ValuationException;
import org.fimalib.instrument.YieldMethod;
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
        // The sample data was written with 1.0.0, so this also tests the upgrade.
        run("schema-1.1.0.sql");
        run("roles-1.1.0.sql");
        assertThrows(SQLException.class, () -> run("schema-1.3.0.sql"), "1.2.0 is missing");
        run("schema-1.2.0.sql");
        run("schema-1.3.0.sql");
        upgradeFirstPayments();
        run("schema-1.5.0.sql");
        run("roles-1.5.0.sql");
        run("schema-1.6.0.sql");
        run("roles-1.6.0.sql");
        run("schema-1.7.0.sql");
        run("roles-1.7.0.sql");
        run("schema-1.8.0.sql");
        run("sample-conventions.sql");
        run("schema-1.9.0.sql");
        run("roles-1.9.0.sql");
        run("schema-1.10.0.sql");
        run("roles-1.10.0.sql");
        run("schema-1.11.0.sql");
        run("schema-1.12.0.sql");
        run("schema-1.13.0.sql");
        run("schema-1.14.0.sql");
        run("schema-1.15.0.sql");
        run("roles-1.15.0.sql");
        run("schema-1.16.0.sql");
        run("roles-1.16.0.sql");
    }

    /** Older imports put the first payment from the Bundesbank into the leg of the Finanzagentur. */
    private static void upgradeFirstPayments() throws IOException, SQLException {
        execute("UPDATE fimalib_static.tblDataSources SET fldSourceName = if(pkDataSourceID = 1, "
                + "'Bundesrepublik Deutschland - Finanzagentur GmbH', "
                + "'Deutsche Bundesbank, prices of German government securities') WHERE pkDataSourceID IN (1, 2)");
        execute("UPDATE fimalib_static.tblLegs SET fldFirstPayment = '2024-04-15' WHERE pkfkInstrumentID IN (31, 32)");
        run("schema-1.4.0.sql");
        assertEquals("31 1 1 2", query("SELECT concat_ws(' ', pkfkInstrumentID, pkfkDataSourceID, pkLegNumber, "
                + "fkFirstPaymentSourceID) FROM fimalib_static.tblLegs WHERE fkFirstPaymentSourceID IS NOT NULL"));
        assertRejected("UPDATE fimalib_static.tblLegs SET fldFirstPayment = NULL WHERE pkfkInstrumentID = 31");
        execute("UPDATE fimalib_static.tblLegs SET fldFirstPayment = NULL, fkFirstPaymentSourceID = NULL");
        execute("UPDATE fimalib_static.tblDataSources SET fldSourceName = if(pkDataSourceID = 1, 'Amtlich', 'Vendor A') "
                + "WHERE pkDataSourceID IN (1, 2)");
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
        assertEquals("data 1.3.0, raw 1.0.0, static 1.16.0, user 1.1.0", query("""
                SELECT group_concat(concat(pkSchemaName, ' ', fldMajorVersion, '.', fldMinorVersion, '.', fldRelease)
                    ORDER BY pkSchemaName SEPARATOR ', ')
                FROM fimalib_static.tblVersions"""));
    }

    @Test
    void secondInstallationChangesNothing() throws SQLException {
        assertThrows(SQLException.class, () -> run("schema-1.0.0.sql"));
        assertThrows(SQLException.class, () -> run("schema-1.1.0.sql"));
        assertThrows(SQLException.class, () -> run("schema-1.2.0.sql"));
        assertThrows(SQLException.class, () -> run("schema-1.3.0.sql"));
        assertThrows(SQLException.class, () -> run("schema-1.4.0.sql"));
        assertThrows(SQLException.class, () -> run("schema-1.5.0.sql"));
        assertThrows(SQLException.class, () -> run("schema-1.6.0.sql"));
        assertThrows(SQLException.class, () -> run("schema-1.7.0.sql"));
        assertThrows(SQLException.class, () -> run("schema-1.8.0.sql"));
        assertThrows(SQLException.class, () -> run("schema-1.9.0.sql"));
        assertThrows(SQLException.class, () -> run("schema-1.10.0.sql"));
        assertThrows(SQLException.class, () -> run("schema-1.11.0.sql"));
        assertThrows(SQLException.class, () -> run("schema-1.12.0.sql"));
        assertThrows(SQLException.class, () -> run("schema-1.13.0.sql"));
        assertThrows(SQLException.class, () -> run("schema-1.14.0.sql"));
        assertThrows(SQLException.class, () -> run("schema-1.15.0.sql"));
        assertThrows(SQLException.class, () -> run("schema-1.16.0.sql"));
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

    /** A share is adjusted with these values, so they must be complete. */
    @Test
    void incompleteDividendsAndSplitsAreRejected() throws SQLException {
        String insert = "INSERT INTO fimalib_static.tblInstrumentEvents (fkInstrumentID, fldEventType, fldEffective, "
                + "fldValue, fkCurrencyID, fkDataSourceID) SELECT 30, '%s', '2026-05-04', %s, %s, 1 "
                + "FROM fimalib_static.tblCurrencies LIMIT 1";
        assertRejected(insert.formatted("dividend", "NULL", "pkfkInstrumentID"));
        assertRejected(insert.formatted("dividend", "1.5", "NULL"));
        assertRejected(insert.formatted("dividend", "-1", "pkfkInstrumentID"));
        assertRejected(insert.formatted("split", "NULL", "NULL"));
        assertRejected(insert.formatted("split", "0", "NULL"));
        assertRejected(insert.formatted("bonus", "1", "NULL"));
        execute(insert.formatted("split", "4", "NULL"));
        execute(insert.formatted("defaulted", "NULL", "NULL"));
    }

    /** Two series of the same indicator, country and source would make every query ambiguous. */
    @Test
    void indicatorsHaveOneSeriesPerCountryAndSource() throws SQLException {
        String insert = "INSERT INTO fimalib_data.tblSeries (fkInstrumentID, fldSeriesName, fkDataSourceID, fldMeasure, "
                + "fkIndicatorID, fldFrequency, fldUnit) SELECT pkfkInstrumentID, 'GDP growth', 1, '%s', %s, 'yearly', "
                + "'rate' FROM fimalib_static.tblCountries WHERE fldCountryCode3 = 'FRA'";
        execute(insert.formatted("indicator", "3"));
        assertRejected(insert.formatted("indicator", "3"));
        assertRejected(insert.formatted("indicator", "999"));
        assertRejected(insert.formatted("indicator", "NULL"));
        assertRejected(insert.formatted("yield", "4"));
        assertRejected("INSERT INTO fimalib_static.tblIndicators (fldIndicatorCode, fldIndicatorName, fldCategory, "
                + "fldUnit, fldDefinition) VALUES ('X', 'Amount without currency', 'prices', 'amount', '')");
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
        assertEquals("13 tables: Select,Insert", query("""
                SELECT concat(count(*), ' tables: ', group_concat(DISTINCT Table_priv))
                FROM mysql.tables_priv
                WHERE User = 'fimalib_app' AND (Db = 'fimalib_raw' OR Table_name IN ('tblPriceObservations',
                    'tblObservationFlags', 'tblSeriesValues', 'tblCurveSnapshots', 'tblCurvePoints',
                    'tblCurveParameters', 'tblRunInputs', 'tblQualityReviews', 'tblAccessLog',
                    'tblPortfolioTransactions'))"""));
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

    // ---- Countries ----

    @Test
    void allCountriesAreThereOnce() throws SQLException {
        assertEquals("249 249 249", query("SELECT concat_ws(' ', count(*), count(DISTINCT fldISOCode), "
                + "count(DISTINCT fldISONumeric)) FROM fimalib_static.tblCountries WHERE fldISOCode IS NOT NULL"));
        assertEquals("0", query("SELECT count(*) FROM fimalib_static.tblCountries "
                + "WHERE fldCountryCode IS NULL OR fldCountryCode <> ifnull(fldISOCode, fldCountryCode)"));
        assertEquals("0", query("""
                SELECT count(*) FROM (SELECT 1 FROM fimalib_static.tblInstruments WHERE fkInstrumentTypeID IN (2, 4)
                    GROUP BY fldDescription HAVING count(*) > 1) d"""));
    }

    /** Germany is in the sample data, so the upgrade must not create it again or rename it. */
    @Test
    void existingCountryKeepsItsNumberAndName() throws SQLException {
        assertEquals("1 Deutschland DEU 276 country", query("""
                SELECT concat_ws(' ', c.pkfkInstrumentID, i.fldDescription, c.fldCountryCode3, c.fldISONumeric, c.fldCountryKind)
                FROM fimalib_static.tblCountries c
                JOIN fimalib_static.tblInstruments i ON i.pkInstrumentID = c.pkfkInstrumentID
                WHERE c.fldCountryCode = 'DE'"""));
    }

    /** The import looks for this UUID, see ReferenceData. */
    @Test
    void newCountriesHaveTheUuidOfTheImport() throws SQLException {
        assertEquals(UUID.nameUUIDFromBytes("https://fimalib.org/country/US".getBytes(StandardCharsets.UTF_8)).toString(),
                query("""
                SELECT i.fldUUID FROM fimalib_static.tblCountries c
                JOIN fimalib_static.tblInstruments i ON i.pkInstrumentID = c.pkfkInstrumentID
                WHERE c.fldCountryCode = 'US'"""));
    }

    @Test
    void historicalCountriesHaveSuccessors() throws SQLException {
        assertEquals("CSXX RS", query("""
                SELECT concat_ws(' ', s.fldCountryCode, t.fldCountryCode) FROM fimalib_static.tblCountries c
                JOIN fimalib_static.tblCountries s ON s.pkfkInstrumentID = c.fkSuccessorID
                JOIN fimalib_static.tblCountries t ON t.pkfkInstrumentID = s.fkSuccessorID
                WHERE c.fldCountryCode = 'YUCS'"""));
    }

    @Test
    void formerCountriesHaveSeveralSuccessors() throws SQLException {
        String successors = """
                SELECT group_concat(concat(s.fldCountryCode, ' ', x.fldKind) ORDER BY s.fldCountryCode SEPARATOR ', ')
                FROM fimalib_static.tblCountrySuccessors x
                JOIN fimalib_static.tblCountries c ON c.pkfkInstrumentID = x.pkfkCountryID
                JOIN fimalib_static.tblCountries s ON s.pkfkInstrumentID = x.pkfkSuccessorID
                WHERE c.fldCountryCode = '%s'""";
        assertEquals("CZ successor, SK successor", query(successors.formatted("CSHH")));
        assertEquals("DE continued, GERMANY_SOVIET_ZONE successor, GERMANY_WEST_ZONES successor, PL successor, SUHH successor",
                query(successors.formatted("GERMAN_REICH")));
        assertEquals("15", query("""
                SELECT count(*) FROM fimalib_static.tblCountrySuccessors x
                JOIN fimalib_static.tblCountries c ON c.pkfkInstrumentID = x.pkfkCountryID WHERE c.fldCountryCode = 'SUHH'"""));
    }

    @Test
    void germanyIsAGroupWithoutGaps() throws SQLException {
        assertEquals("1", members("GERMANY", "1857-04-01"));
        assertEquals("1", members("GERMANY", "1945-06-04"));
        assertEquals("2", members("GERMANY", "1945-06-05"));
        assertEquals("2", members("GERMANY", "1949-05-24"));
        assertEquals("2", members("GERMANY", "1990-10-02"));
        assertEquals("1", members("GERMANY", "1990-10-03"));
    }

    /** The place changes its country, the company moves to another place. */
    @Test
    void countryOfACompanyFollowsFromItsSeat() throws SQLException {
        execute("""
                INSERT INTO fimalib_static.tblInstruments (pkInstrumentID, fkInstrumentTypeID, fldDescription, fldOrigin, fldStatus)
                VALUES (9001, 5, 'Straßburg', 'local', 'active'), (9002, 5, 'Berlin (Ost)', 'local', 'active'),
                    (9003, 3, 'Kingdom', 'local', 'active')""");
        execute("INSERT INTO fimalib_static.tblPlaces VALUES (9001, 'STRASSBURG'), (9002, 'BERLIN_EAST')");
        execute("""
                INSERT INTO fimalib_static.tblPlaceCountries (pkfkPlaceID, pkStartDate, fldEndDate, fkCountryID, fldStatus)
                SELECT 9001, '1000-01-01', '1871-05-09', pkfkInstrumentID, 'regular' FROM fimalib_static.tblCountries WHERE fldCountryCode = 'FR'
                UNION SELECT 9001, '1871-05-10', '1918-11-21', pkfkInstrumentID, 'regular' FROM fimalib_static.tblCountries WHERE fldCountryCode = 'GERMAN_REICH'
                UNION SELECT 9001, '1918-11-22', NULL, pkfkInstrumentID, 'regular' FROM fimalib_static.tblCountries WHERE fldCountryCode = 'FR'
                UNION SELECT 9002, '1000-01-01', '1870-12-31', pkfkInstrumentID, 'laterTerritory' FROM fimalib_static.tblCountries WHERE fldCountryCode = 'GERMAN_REICH'
                UNION SELECT 9002, '1949-10-07', '1990-10-02', pkfkInstrumentID, 'regular' FROM fimalib_static.tblCountries WHERE fldCountryCode = 'DDDE'
                UNION SELECT 9002, '1990-10-03', NULL, pkfkInstrumentID, 'regular' FROM fimalib_static.tblCountries WHERE fldCountryCode = 'DE'""");
        execute("INSERT INTO fimalib_static.tblLegalEntities (pkfkInstrumentID, pkfkDataSourceID, fldEntityKind) VALUES (9003, 1, 'government')");
        String seat = "INSERT INTO fimalib_static.tblEntitySeats (pkfkEntityID, pkfkDataSourceID, pkStartDate, fldEndDate, fkPlaceID) VALUES (%s)";
        execute(seat.formatted("9003, 1, '1860-01-01', '1959-12-31', 9001"));
        execute(seat.formatted("9003, 1, '1960-01-01', NULL, 9002"));
        assertRejected(seat.formatted("9003, 2, '1960-01-01', NULL, 9002")); // the source does not know the company
        assertRejected(seat.formatted("9003, 1, '1970-01-01', '1969-12-31', 9002"));
        assertEquals("1860-01-01 1871-05-09 FR, 1871-05-10 1918-11-21 GERMAN_REICH, 1918-11-22 1959-12-31 FR, "
                + "1960-01-01 1990-10-02 DDDE, 1990-10-03 - DE", query("""
                SELECT group_concat(concat_ws(' ', v.fldStartDate, ifnull(v.fldEndDate, '-'), c.fldCountryCode)
                    ORDER BY v.fldStartDate SEPARATOR ', ')
                FROM fimalib_static.vwEntityCountries v
                JOIN fimalib_static.tblCountries c ON c.pkfkInstrumentID = v.fkCountryID WHERE v.fkEntityID = 9003"""));
    }

    @Test
    void membersOfGroupsChangeOverTime() throws SQLException {
        assertEquals("6", members("EU", "1958-01-01"));
        assertEquals("28", members("EU", "2020-01-31"));
        assertEquals("27", members("EU", "2020-02-01"));
        assertEquals("11", members("EURO_AREA", "1999-01-01"));
        assertEquals("21", members("EURO_AREA", "2026-01-01"));
        assertEquals("7", members("G7", "2026-01-01"));
    }

    private static String members(String group, String date) throws SQLException {
        return query("""
                SELECT count(*) FROM fimalib_static.tblCountryGroupMembers m
                JOIN fimalib_static.tblCountryGroups g ON g.pkfkInstrumentID = m.pkfkGroupID
                WHERE g.fldGroupCode = '%s' AND m.pkStartDate <= '%s'
                  AND (m.fldEndDate IS NULL OR m.fldEndDate >= '%s')""".formatted(group, date, date));
    }

    /** Otherwise a breakdown by continent would count something twice or not at all. */
    @Test
    void everyCountryIsInOneContinentAndAtMostOneRegion() throws SQLException {
        String differences = """
                SELECT count(*) FROM (SELECT c.fldCountryCode FROM fimalib_static.tblCountries c
                    LEFT JOIN (fimalib_static.tblCountryGroupMembers m
                        JOIN fimalib_static.tblCountryGroups g ON g.pkfkInstrumentID = m.pkfkGroupID AND g.fldGroupKind = '%s')
                      ON m.pkfkCountryID = c.pkfkInstrumentID
                    WHERE c.fldCountryKind = 'country'
                    GROUP BY c.fldCountryCode HAVING count(m.pkfkCountryID) %s) d""";
        assertEquals("0", query(differences.formatted("continent", "<> 1")));
        assertEquals("0", query(differences.formatted("region", "> 1")));
    }

    @Test
    void supranationalIsNoCountry() throws SQLException {
        assertEquals("SNAT", query("""
                SELECT fldCountryCode FROM fimalib_static.tblCountries
                WHERE fldCountryKind = 'supranational' AND fldISOCode IS NULL"""));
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

    /** The issuer of the sample bond is a company, so the upgrade adds no minimum redemption. */
    @Test
    void readsInflationLinkedBond() throws Exception {
        BondReader reader = new BondReader(connection);
        InflationLinkedBond bond = assertInstanceOf(InflationLinkedBond.class, reader.readBond(31, 1));
        assertEquals(104.5, bond.getBaseIndex());
        assertEquals(3, bond.getIndexLag());
        assertEquals(0, bond.getMinimumRedemption());
        assertEquals(LocalDate.of(2033, 4, 15), bond.getRealBond().getMaturity());

        execute("UPDATE fimalib_static.tblLegNotionals SET fldMinimumPrice = 100 WHERE pkfkInstrumentID = 31");
        assertEquals(100, ((InflationLinkedBond)reader.readBond(31, 1)).getMinimumRedemption());
        assertRejected("UPDATE fimalib_static.tblLegNotionals SET fldMinimumPrice = 100 WHERE pkfkInstrumentID = 30");
        execute("UPDATE fimalib_static.tblLegPeriods SET fldIndexBase = NULL WHERE pkfkInstrumentID = 31");
        assertThrows(BondException.class, () -> reader.readBond(31, 1));
        execute("UPDATE fimalib_static.tblLegPeriods SET fldIndexBase = 104.5 WHERE pkfkInstrumentID = 31");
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

    // ---- Market conventions ----

    /** Price and yield of the Bundesbank for 23 December 2026, settled in T+2 on 28 December. */
    @Test
    void pastTradesKeepTheirRule() throws Exception {
        BondReader reader = new BondReader(connection);
        Bond bond = reader.readBond(60, 7);
        MarketConvention convention = reader.readConvention(60, 7);
        LocalDate trade = LocalDate.of(2026, 12, 23);
        LocalDate settlement = convention.getRule(trade).getSettlementDate(trade);
        assertEquals(LocalDate.of(2026, 12, 28), settlement);
        assertEquals(97.344, 95.180 + bond.getAccruedInterest(settlement), 0.0005);
        assertEquals(0.0318, bond.getYieldOfTrade(trade, 95.180, convention), 0.00005);
    }

    @Test
    void settlementFollowsTheTradeDate() throws Exception {
        MarketConvention bund = new BondReader(connection).readConvention(60, 7);
        assertEquals("2014-10-08", settlement(bund, "2014-10-03")); // Friday, T+3
        assertEquals("2014-10-08", settlement(bund, "2014-10-06")); // Monday, T+2
        assertEquals("2027-10-12", settlement(bund, "2027-10-08")); // Friday, T+2
        assertEquals("2027-10-12", settlement(bund, "2027-10-11")); // Monday, T+1
        assertEquals("2027-03-31", settlement(bund, "2027-03-25")); // Easter, 28 March
        assertEquals("2002-01-04", settlement(bund, "2001-12-28")); // 31 December 2001 was closed
        assertThrows(BondException.class, () -> settlement(bund, "1998-12-30"));
    }

    @Test
    void holidaysOfTheFederalReserve() throws Exception {
        MarketConvention treasury = new BondReader(connection).readConvention(62, 8);
        assertEquals("2026-07-03", settlement(treasury, "2026-07-02")); // 4 July is a Saturday
        assertEquals("2027-07-06", settlement(treasury, "2027-07-02")); // 4 July is a Sunday
        assertEquals("2027-06-01", settlement(treasury, "2027-05-28")); // Memorial Day
        assertEquals("2021-06-21", settlement(treasury, "2021-06-18")); // before Juneteenth
        assertEquals("2022-06-21", settlement(treasury, "2022-06-17")); // Juneteenth is a Sunday
    }

    /** The upgrade removes the settlement days of the import, but not those entered by hand. */
    @Test
    void upgradeLinksImportedBonds() throws SQLException {
        assertEquals("30:-:-, 31:-:-, 60:DE_GOVT:-, 61:DE_BILL:-, 62:US_GOVT:-, 63:-:5", query("""
                SELECT group_concat(concat_ws(':', b.pkfkInstrumentID, ifnull(c.fldConventionCode, '-'),
                    ifnull(b.fldSettlementDays, '-')) ORDER BY b.pkfkInstrumentID SEPARATOR ', ')
                FROM (SELECT DISTINCT pkfkInstrumentID, fkConventionID, fldSettlementDays
                      FROM fimalib_static.tblBonds WHERE pkfkInstrumentID < 70) b
                LEFT JOIN fimalib_static.tblConventions c ON c.pkConventionID = b.fkConventionID"""));
    }

    @Test
    void conventionProvidesMissingTerms() throws Exception {
        BondReader reader = new BondReader(connection);
        FixedRateBond bond = assertInstanceOf(FixedRateBond.class, reader.readBond(70, 4));
        assertInstanceOf(DAct_Act_ICMA.class, bond.getDaycountConvention());
        assertEquals(2, bond.getFrequency());
        DiscountBill bill = assertInstanceOf(DiscountBill.class, reader.readBond(61, 7));
        LocalDate trade = LocalDate.of(2026, 12, 23);
        assertEquals(0.02, bill.getYieldOfTrade(trade, 100 / (1 + 0.02 * 79 / 360), reader.readConvention(61, 7)), 1e-12);
    }

    /** Bond 70 is always settled in T+4, everything else comes from its convention. */
    @Test
    void bondCanDifferFromItsConvention() throws Exception {
        MarketRule rule = new BondReader(connection).readConvention(70, 4).getRule(LocalDate.of(2026, 12, 14));
        assertEquals(4, rule.getSettlementDays());
        assertEquals(YieldMethod.SIMPLE_LAST_PERIOD, rule.getYieldMethod());
        assertEquals(LocalDate.of(2026, 12, 18), rule.getSettlementDate(LocalDate.of(2026, 12, 14)));
    }

    /** 10-year note auctioned on 7 October 2026: 5.300% are a price of 94.864261. */
    @Test
    void auctionsHaveTheirOwnYieldMethod() throws Exception {
        BondReader reader = new BondReader(connection);
        MarketConvention treasury = reader.readConvention(70, 4);
        LocalDate auction = LocalDate.of(2026, 10, 7);
        assertEquals(YieldMethod.SIMPLE_FIRST_PERIOD, treasury.getRule(auction).getAuctionYieldMethod());
        FixedRateBond note = new FixedRateBond(null, LocalDate.of(2026, 8, 15), LocalDate.of(2036, 8, 15), 0.04625, 2,
                new DAct_Act_ICMA());
        assertEquals(94.864261, note.getCleanPriceOfAuction(auction, LocalDate.of(2026, 10, 15), 0.053, treasury), 1e-6);
        // Empty in the database: the same formula as for trades
        assertEquals(YieldMethod.COMPOUNDED, reader.readConvention(60, 7).getRule(auction).getAuctionYieldMethod());
        assertEquals(YieldMethod.MONEY_MARKET, reader.readConvention(61, 7).getRule(auction).getAuctionYieldMethod());
    }

    @Test
    void irregularLastCouponIsRead() throws Exception {
        Bond bond = new BondReader(connection).readBond(71, 4);
        assertEquals(1, bond.getCashFlows(LocalDate.of(2029, 2, 15)).size());
        assertEquals(103 + 3.0 * 59 / 365, bond.getCashFlows(LocalDate.of(2029, 2, 15)).get(0).getCashFlow(), 1e-10);
    }

    /** Business days of the examples in the methodology of the Brazilian treasury (29 April 2024). */
    @Test
    void businessDaysInBrazil() throws Exception {
        FixedRateBond bond = assertInstanceOf(FixedRateBond.class, new BondReader(connection).readBond(72, 4));
        DaycountConvention daycount = bond.getDaycountConvention();
        LocalDate settlement = LocalDate.of(2008, 5, 21);
        assertEquals(532, daycount.getNumerator(settlement, LocalDate.of(2010, 7, 1)));
        assertEquals(1415, daycount.getNumerator(settlement, LocalDate.of(2014, 1, 1)));
        // Black Consciousness Day is a holiday since 2024
        assertEquals(1, daycount.getNumerator(LocalDate.of(2023, 11, 20), LocalDate.of(2023, 11, 21)));
        assertEquals(0, daycount.getNumerator(LocalDate.of(2024, 11, 20), LocalDate.of(2024, 11, 21)));
        // From 2 January to 15 March 2012: 53 weekdays without 2 days of carnival
        assertEquals(10 * 51 / 252.0, bond.getAccruedInterest(LocalDate.of(2012, 3, 15))
                - bond.getAccruedInterest(LocalDate.of(2012, 1, 2)), 1e-12);
    }

    @Test
    void unsupportedBondsAreRejected() {
        BondReader reader = new BondReader(connection);
        assertThrows(BondException.class, () -> reader.readBond(30, 1)); // steps, floating, callable
        assertThrows(BondException.class, () -> reader.readConvention(30, 1)); // no convention
        assertThrows(BondException.class, () -> reader.readBond(999, 1));
    }

    @Test
    void yieldMethodsOfDatabaseAndJavaMatch() throws SQLException {
        assertEquals(Arrays.stream(YieldMethod.values()).map(YieldMethod::getCode).sorted()
                .collect(Collectors.joining(",")), query("""
                SELECT group_concat(pkCode ORDER BY pkCode) FROM fimalib_static.tblCodeValues
                WHERE pkCodeList = 'yieldMethod'"""));
    }

    private static String settlement(MarketConvention convention, String trade) throws BondException {
        LocalDate date = LocalDate.parse(trade);
        return convention.getRule(date).getSettlementDate(date).toString();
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
    void swapsFollowTheirConvention() throws Exception {
        SwapConventionReader reader = new SwapConventionReader(connection, new BondReader(connection));
        LocalDate tradeDate = LocalDate.of(2026, 12, 23);
        SwapRule euribor = reader.readConvention("EUR_EURIBOR_6M").getRule(tradeDate);
        LocalDate spot = euribor.getSpotDate(tradeDate);
        assertEquals(LocalDate.of(2026, 12, 28), spot);
        assertEquals(6, euribor.tenorMonths());
        assertEquals("Euribor 6M", euribor.index().getName());
        assertEquals(tradeDate, euribor.index().getFixingDate(spot));
        InterestRateSwap swap = euribor.createSwap(spot, spot.plusYears(2), 0.025, 0, 100, true);
        assertInstanceOf(FixedLeg.class, swap.getPayLeg());
        assertInstanceOf(D30_360_ISDA.class, swap.getPayLeg().getDaycountConvention());
        assertEquals(2, swap.getPayLeg().getSchedule().getPeriods().size());
        assertEquals(4, swap.getReceiveLeg().getSchedule().getPeriods().size());

        assertEquals(4, reader.readConvention("EUR_EURIBOR_3M").getRule(tradeDate).floatingFrequency());
        SwapConvention ois = reader.readConvention("EUR_ESTR_OIS");
        SwapRule estr = ois.getRule(tradeDate);
        assertTrue(estr.index().isOvernight());
        // 28 December 2027 is a Tuesday, the payment is one business day later
        assertEquals(LocalDate.of(2027, 12, 29),
                estr.createSwap(spot, spot.plusYears(1), 0.02, 0, 100, true).getPayLeg().getSchedule().getLastPaymentDate());
        assertThrows(ValuationException.class, () -> ois.getRule(LocalDate.of(2019, 10, 1)));
        assertThrows(IllegalArgumentException.class, () -> estr.createForwardRateAgreement(spot, 0.02, 100));
        assertNull(reader.readConvention("DE_GOVT"));
        assertNull(reader.readConvention("UNKNOWN"));
    }

    /** The currency of an existing installation is used, not a second one. */
    @Test
    void newReferenceRatesUseTheExistingEuro() throws SQLException {
        assertEquals("1", query("SELECT count(*) FROM fimalib_static.tblCurrencies WHERE fldISOCode = 'EUR'"));
        assertEquals("ESTR, Euribor 3M, Euribor 6M", query("""
                SELECT group_concat(DISTINCT i.fldDescription ORDER BY i.fldDescription SEPARATOR ', ')
                FROM fimalib_static.tblSwapRules r JOIN fimalib_static.tblReferenceRates f ON f.pkfkInstrumentID = r.fkReferenceRateID
                JOIN fimalib_static.tblCurrencies c ON c.pkfkInstrumentID = f.fkCurrencyID AND c.fldISOCode = 'EUR'
                JOIN fimalib_static.tblInstruments i ON i.pkInstrumentID = f.pkfkInstrumentID"""));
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
