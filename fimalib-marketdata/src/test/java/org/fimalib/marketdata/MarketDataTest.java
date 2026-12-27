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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.Currency;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.LongStream;
import javax.sql.DataSource;
import org.fimalib.calc.cal.daycount.DAct_Act_ICMA;
import org.fimalib.instrument.BondFuture;
import org.fimalib.instrument.ConversionFactorMethod;
import org.fimalib.instrument.DeliverableBond;
import org.fimalib.instrument.FixedRateBond;
import org.fimalib.instrument.option.ForwardOption;
import org.fimalib.instrument.option.OptionType;
import org.fimalib.instrument.option.Volatility;
import org.fimalib.portfolio.BookingFile;
import org.fimalib.portfolio.Grant;
import org.fimalib.portfolio.PortfolioStore;
import org.fimalib.script.BuildingBlock;
import org.fimalib.script.Frame;
import org.fimalib.script.Script;
import org.fimalib.script.ScriptEngine;
import org.fimalib.script.ScriptException;
import org.fimalib.script.ScriptResult;
import org.fimalib.script.SourceReference;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.api.function.Executable;
import org.mariadb.jdbc.MariaDbDataSource;

/**
 * Runs scripts with invented data on a real MariaDB server, see README.md of
 * fimalib-db for the setup.
 * 
 * @author Peter Werno
 */
@EnabledIfEnvironmentVariable(named = "FIMALIB_TEST_DB_URL", matches = ".+")
public class MarketDataTest {
    private static final double EPSILON = 1e-12;

    private static Connection connection;
    private static boolean installed;
    private static DataSource database;

    @BeforeAll
    public static void install() throws Exception {
        database = new MariaDbDataSource(System.getenv("FIMALIB_TEST_DB_URL"));
        connection = DriverManager.getConnection(System.getenv("FIMALIB_TEST_DB_URL"));
        // Never touch an existing installation: only what this test creates is dropped later
        assertEquals(0, count("information_schema.schemata WHERE schema_name LIKE 'fimalib%'"),
                "The test server already has a FiMaLib database");
        installed = true;
        for (String name : List.of("db/schema-1.0.0", "db/schema-1.1.0", "db/schema-1.2.0", "db/schema-1.3.0",
                "db/schema-1.4.0", "db/schema-1.5.0", "marketdata/sample", "db/schema-1.6.0", "db/schema-1.7.0", "db/schema-1.8.0",
                "db/schema-1.9.0", "db/schema-1.10.0", "db/schema-1.11.0", "db/schema-1.12.0", "db/schema-1.13.0", "db/schema-1.14.0", "db/schema-1.15.0", "db/schema-1.16.0",
                "marketdata/sample-inflation")) {
            try (InputStream in = MarketDataTest.class.getResourceAsStream("/org/fimalib/" + name + ".sql")) {
                String script = new String(in.readAllBytes(), StandardCharsets.UTF_8).replaceAll("(?m)^--.*$", "");
                for (String sql : script.split(";\\s*(\\n|$)")) {
                    if (!sql.isBlank()) execute(sql);
                }
            }
        }
    }

    @AfterAll
    public static void remove() throws SQLException {
        if (connection == null) return;

        try (Connection closing = connection) {
            if (installed) {
                execute("SET FOREIGN_KEY_CHECKS = 0");
                for (String name : List.of("raw", "static", "data", "user")) execute("DROP DATABASE IF EXISTS fimalib_" + name);
            }
        }
    }

    private static void execute(String sql) throws SQLException {
        try (Statement statement = connection.createStatement()) {
            statement.execute(sql);
        }
    }

    private static int count(String from) throws SQLException {
        try (Statement statement = connection.createStatement();
                ResultSet result = statement.executeQuery("SELECT count(*) FROM " + from)) {
            result.next();
            return result.getInt(1);
        }
    }

    // ---- Prices ----

    @Test
    public void testParallelSeries() {
        assertEquals(95.5, quote("2026-12-21", "source='`Public`' closing='`COB_EU`'"));
        assertEquals(95.1, quote("2026-12-21", "source='`Public`' closing='`COB_US`'"));
        assertEquals(95.2, quote("2026-12-21", "priceType='`mid`'"));
        assertEquals(97.6, quote("2026-12-21", "quotation='`dirtyPercent`'"));
        assertEquals(0.0315, quote("2026-12-21", "measure='`yield`'"));
        assertFails("the choice must be unique: Public, reference, COB_EU; Public, reference, COB_US",
                () -> quote("2026-12-21", "source='`Public`'"));
        assertFails("no time series close that matches", () -> quote("2026-12-21", "source='`Unknown`'"));
        assertFails("no time series close that matches", () -> quote("2026-12-21", "venue='`XFRA`'"));
        assertFails("no time series close that matches", () -> quote("2026-12-21", "frequency='`monthly`'"));
    }

    /** Correction on 22 December at 9:00 UTC. */
    @Test
    public void testKnownAt() {
        String filter = "source='`Public`' closing='`COB_EU`'";
        assertEquals(95.0, quote(1, "2026-12-21", "2026-12-22T08:00:00Z", filter));
        assertEquals(95.0, quote(1, "2026-12-21", "2026-12-22T09:30:00+01:00", filter));
        assertEquals(95.5, quote(1, "2026-12-21", "2026-12-22T10:00:00Z", filter));
        assertFails("has no close for 2026-12-21", () -> quote(1, "2026-12-21", "2026-12-21T12:00:00Z", filter));
        assertFails("a time with its zone", () -> quote(1, "2026-12-21", "2026-12-21", filter));
    }

    /** The correction of 24 December came after the review, so gold keeps the reviewed value. */
    @Test
    public void testQuality() {
        String filter = "source='`Public`' closing='`COB_EU`' quality=";
        assertEquals(96.5, quote("2026-12-22", filter + "'`silver`'"));
        assertEquals(96.0, quote("2026-12-22", filter + "'`gold`'"));
        assertFails("has no close", () -> quote(1, "2026-12-22", "2026-12-23T19:00:00Z", filter + "'`gold`'"));
        assertFails("Quality must be", () -> quote("2026-12-22", filter + "'`bronze`'"));
    }

    @Test
    public void testWithdrawnValue() {
        String filter = "source='`Public`' closing='`COB_EU`'";
        assertEquals(97.0, quote(1, "2026-12-23", "2026-12-23T21:00:00Z", filter));
        assertFails("has no close", () -> quote("2026-12-23", filter));
        assertFails("has no close", () -> quote("2026-12-23", filter + " quality='`gold`'"));
        assertEquals(96.5, quote("2026-12-23", filter + " maxAge='1'"));
    }

    @Test
    public void testMaxAge() {
        String filter = "source='`Public`' closing='`COB_EU`'";
        assertFails("has no close", () -> quote("2026-12-20", filter + " maxAge='1'"));
        Map<String, Object> values = run(1, "2026-12-20", null, "<variable name='x' type='double' value='0'/>"
                + "<quote of='10' " + filter + " maxAge='2' into='x' date='d'/><out name='d' value='d'/>");
        assertEquals(LocalDate.of(2026, 12, 18), values.get("d"));
        assertFails("maxAge must be", () -> quote("2026-12-20", filter + " maxAge='-1'"));
    }

    /** House: vendor first, then gold of the public source up to three days old. */
    @Test
    public void testSelection() {
        assertEquals(95.2, quote("2026-12-21", "selection='`House`'"));
        assertEquals(96.0, quote("2026-12-22", "selection='`House`'"));
        assertEquals(96.0, quote("2026-12-24", "selection='`House`'"));
        assertFails("has no close", () -> quote("2026-12-24", "selection='`House`' maxAge='0'"));
        assertEquals(95.2, quote("2026-12-21", "selection='`Trading`'"));
        assertFails("No selection Trading", () -> quote(2, "2026-12-21", null, "selection='`Trading`'"));
        assertFails("the choice must be unique", () -> quote("2026-12-21", "selection='`Unclear`'"));
    }

    @Test
    public void testHistory() {
        String command = "<variable name='ds' type='date[]' value='[]'/><variable name='vs' type='double[]' value='[]'/>"
                + "<quotes of='10' from='date(`2026-12-01`)' %s dates='ds' values='vs'/><out name='d' value='ds'/><out name='v' value='vs'/>";
        Map<String, Object> values = run(1, "2026-12-23", null, command.formatted("source='`Public`' closing='`COB_EU`'"));
        assertEquals(List.of(94.0, 95.5, 96.5), values.get("v"));
        assertEquals(List.of(LocalDate.of(2026, 12, 18), LocalDate.of(2026, 12, 21), LocalDate.of(2026, 12, 22)), values.get("d"));

        // Vendor on the 21st, gold of the public source on the other days
        values = run(1, "2026-12-23", null, command.formatted("selection='`House`'"));
        assertEquals(List.of(94.0, 95.2, 96.0), values.get("v"));

        values = run(1, "2026-12-23", null, command.formatted("to='date(`2026-12-18`)' source='`Public`' closing='`COB_EU`'"));
        assertEquals(List.of(94.0), values.get("v"));
    }

    // ---- Licences ----

    @Test
    public void testLicences() {
        assertFails("no valid licence for: Vendor", () -> quote(2, "2026-12-21", null, "priceType='`mid`' source='`Vendor`'"));
        assertFails("no valid licence for: Expired", () -> quote("2026-12-21", "source='`Expired`'"));
        assertFails("no valid licence for: Display only", () -> quote("2026-12-21", "source='`Display only`'"));
        assertFails("no valid licence", () -> quote(3, "2026-12-21", null, "source='`Public`'"));
        assertFails("no valid licence", () -> quote(99, "2026-12-21", null, "source='`Public`'"));
        assertFails("no valid licence for: Vendor", () -> run(2, "2026-12-21", null, "<bond of='14' maturity='d'/>"));
        // The ranking skips sources without a licence
        assertEquals(96.0, quote(2, "2026-12-22", null, "selection='`House`'"));
    }

    /** Each source is named once, and only if the script got data from it. */
    @Test
    public void testSourcesOfResult() throws SQLException {
        SourceReference open = new SourceReference("Public", "https://example.org/", "Source: Public");
        SourceReference vendor = new SourceReference("Vendor", null, null);
        String x = "<variable name='x' type='double' value='0'/>";
        String quote = "<quote of='10' source='`Public`' closing='`COB_EU`' into='x'/>";

        assertEquals(List.of(), sources(1, "<variable name='i' type='int' value='0'/><instrument code='`B10`' into='i'/>"));
        assertEquals(List.of(open), sources(1, x + quote + quote));
        assertEquals(List.of(vendor, open), sources(1, x + "<quote of='10' priceType='`mid`' into='x'/>" + quote));
        assertEquals(List.of(open), sources(1, x + "<bondYield of='10' price='95' into='x'/>"));
        assertEquals(List.of(vendor), sources(1, x + "<zeroRate of='24' term='1' into='x'/>"));
        assertEquals(List.of(open, vendor), sources(1, x + "<bondPrice of='10' curve='24' into='x'/>"));
        assertEquals(List.of(open, vendor), sources(1, "<variable name='b' type='int[]' value='[]'/><bonds into='b'/>"));
        assertEquals(List.of(open), sources(2, "<variable name='b' type='int[]' value='[]'/><bonds into='b'/>"));

        // A failed attempt is not a use
        assertEquals(List.of(open), sources(1, x + "<try><quote of='10' source='`Vendor`' closing='`COB_US`' into='x'/>"
                + "<catch/></try>" + quote));

        // House: vendor on the 21st, the public source on the other days
        String quotes = "<variable name='ds' type='date[]' value='[]'/><variable name='vs' type='double[]' value='[]'/>"
                + "<quotes of='10' from='date(`2026-12-%s`)' selection='`House`' dates='ds' values='vs'/>";
        assertEquals(List.of(vendor, open), sources(1, quotes.formatted("01")));
        assertEquals(List.of(vendor), sources(1, quotes.formatted("21")));

        // The credit lines of all valid licences count
        execute("INSERT INTO fimalib_static.tblLicences (pkLicenceID,fldLicenceName,fldStartDate,fldAllGroups,fldDerivedRule,"
                + "fldAttribution,fldEndAction) VALUES (9,'Second','2020-01-01',1,'free','Copyright','block')");
        execute("INSERT INTO fimalib_static.tblLicenceSources (pkfkLicenceID,pkfkDataSourceID) VALUES (9,1)");
        execute("INSERT INTO fimalib_static.tblLicenceUsages (pkfkLicenceID,pkUsage) VALUES (9,'display'),(9,'calculate')");
        try {
            assertEquals("Source: Public; Copyright", sources(1, x + quote).get(0).attribution());
        }
        finally {
            execute("DELETE FROM fimalib_static.tblLicenceUsages WHERE pkfkLicenceID = 9");
            execute("DELETE FROM fimalib_static.tblLicenceSources WHERE pkfkLicenceID = 9");
            execute("DELETE FROM fimalib_static.tblLicences WHERE pkLicenceID = 9");
        }
    }

    /** The first payment of a bond can come from another source, which then needs a licence too. */
    @Test
    public void testSourceOfFirstPayment() throws SQLException {
        String command = "<variable name='x' type='double' value='0'/><bondYield of='10' price='95' into='x'/>"
                + "<bondYield of='10' price='96' into='x'/>";
        execute("UPDATE fimalib_static.tblLegs SET fldFirstPayment = '2026-02-15', fkFirstPaymentSourceID = 2 WHERE pkfkInstrumentID = 10");
        try {
            assertEquals(List.of("Public", "Vendor"), sources(1, command).stream().map(SourceReference::name).toList());
            assertFails("no valid licence for: Vendor", () -> sources(2, command));
            assertTrue(bonds(1, "2026-12-21", "").contains(10L));
            assertEquals(List.of(11L, 13L), bonds(2, "2026-12-21", ""));
        }
        finally {
            execute("UPDATE fimalib_static.tblLegs SET fldFirstPayment = NULL, fkFirstPaymentSourceID = NULL WHERE pkfkInstrumentID = 10");
        }
    }

    // ---- Instruments and bonds ----

    @Test
    public void testFindInstrument() {
        String command = "<variable name='i' type='int' value='0'/><instrument %s into='i'/><out name='i' value='i'/>";
        assertEquals(10L, run(1, "2026-12-21", null, command.formatted("code='`B10`'")).get("i"));
        assertEquals(4L, run(1, "2026-12-21", null, command.formatted("name='`Overnight rate`'")).get("i"));
        assertEquals(11L, run(1, "2026-06-30", null, command.formatted("code='`MOVED`'")).get("i"));
        assertEquals(13L, run(1, "2026-07-01", null, command.formatted("code='`MOVED`'")).get("i"));
        assertFails("No instrument", () -> run(1, "2026-12-21", null, command.formatted("code='`B10%`'")));
        assertFails("More than one", () -> run(1, "2026-12-21", null, command.formatted("name='`Two descriptions`'")));
    }

    /** The callable bond is missing, because it cannot be valued. */
    @Test
    public void testFindSupranationalBonds() throws SQLException {
        String issuer = "UPDATE fimalib_static.tblLegalEntities SET fkCountryID = "
                + "(SELECT pkfkInstrumentID FROM fimalib_static.tblCountries WHERE fldCountryCode = '%s') WHERE pkfkInstrumentID = 3";
        assertEquals(List.of(), bonds(1, "2026-12-21", "country='`SNAT`'"));
        execute(issuer.formatted("SNAT"));
        try {
            assertEquals(List.of(11L, 13L, 14L, 10L), bonds(1, "2026-12-21", "country='`SNAT`'"));
            assertEquals(List.of(), bonds(1, "2026-12-21", "country='`DE`'"));
        } finally {
            execute(issuer.formatted("DE"));
        }
    }

    @Test
    public void testFindBonds() {
        assertEquals(List.of(11L, 13L, 14L, 10L), bonds(1, "2026-12-21", ""));
        assertEquals(List.of(11L, 13L, 10L), bonds(2, "2026-12-21", "country='`DE`' currency='`EUR`'"));
        assertEquals(List.of(), bonds(1, "2026-12-21", "country='`US`'"));
        assertEquals(List.of(), bonds(1, "2026-12-21", "currency='`USD`'"));
        assertEquals(List.of(13L, 14L), bonds(1, "2026-12-21", "source='`Vendor`'"));
        assertEquals(List.of(13L, 14L), bonds(1, "2026-12-21", "maturityFrom='date(`2030-02-15`)' maturityTo='date(`2031-02-15`)'"));
        assertEquals(List.of(13L, 14L, 10L), bonds(1, "2027-03-17", ""));
        assertEquals(List.of(13L, 14L, 10L), bonds(1, "2026-03-17", ""));
        assertEquals(List.of(), bonds(3, "2026-12-21", ""));
    }

    @Test
    public void testBondTerms() {
        String command = "<variable name='n' type='string' value='``'/><variable name='u' type='string' value='``'/>"
                + "<variable name='c' type='double' value='-1'/><variable name='m' type='date' value='d'/>"
                + "<bond of='%d' name='n' currency='u' coupon='c' start='d' maturity='m'/>"
                + "<out name='all' value='[n, u]'/><out name='c' value='c'/><out name='dates' value='[d, m]'/>";
        assertEquals(Map.of("all", List.of("Bond 2035", "EUR"), "c", 0.025, "dates",
                List.of(LocalDate.of(2025, 2, 15), LocalDate.of(2035, 2, 15))), run(1, "2026-12-21", null, command.formatted(10)));
        assertEquals(Map.of("all", List.of("Bill 2027", "EUR"), "c", 0.0, "dates",
                List.of(LocalDate.of(2026, 3, 18), LocalDate.of(2027, 3, 17))), run(1, "2026-12-21", null, command.formatted(11)));
        assertFails("Callable: ", () -> run(1, "2026-12-21", null, command.formatted(12)));
        assertFails("is unknown", () -> run(1, "2026-12-21", null, command.formatted(4)));
    }

    /** The ranking changes on 23 December. */
    @Test
    public void testSourceOfTerms() {
        String command = "<variable name='c' type='double' value='0'/><bond of='13' %s coupon='c'/><out name='c' value='c'/>";
        assertEquals(0.01, run(1, "2026-12-22", null, command.formatted("")).get("c"));
        assertEquals(0.02, run(1, "2026-12-23", null, command.formatted("")).get("c"));
        assertEquals(0.01, run(1, "2026-12-23", null, command.formatted("source='`Public`'")).get("c"));
        assertEquals(0.01, run(2, "2026-12-23", null, command.formatted("")).get("c"));
        assertFails("Several sources describe instrument 13", () -> run(1, "2025-12-31", null, command.formatted("")));
    }

    /** Settlement in T+2, from 11 October 2027 in T+1. */
    @Test
    public void testYieldAndPrice() throws Exception {
        String command = "<variable name='y' type='double' value='0'/><variable name='p' type='double' value='0'/>"
                + "<variable name='a' type='double' value='0'/><variable name='s' type='date' value='d'/>"
                + "<bondYield of='10' price='95.5' into='y' settlement='s' accrued='a'/><bondPrice of='10' yield='y' into='p'/>"
                + "<out name='y' value='y'/><out name='p' value='p'/><out name='a' value='a'/><out name='s' value='s'/>";
        FixedRateBond bond = new FixedRateBond(Currency.getInstance("EUR"), LocalDate.of(2025, 2, 15),
                LocalDate.of(2035, 2, 15), 0.025, 1, new DAct_Act_ICMA());

        Map<String, Object> values = run(1, "2026-12-23", null, command);
        LocalDate settlement = LocalDate.of(2026, 12, 28);
        assertEquals(settlement, values.get("s"));
        assertEquals(bond.getYield(settlement, 95.5), (double) values.get("y"), EPSILON);
        assertEquals(bond.getAccruedInterest(settlement), (double) values.get("a"), EPSILON);
        assertEquals(95.5, (double) values.get("p"), 1e-9);

        assertEquals(LocalDate.of(2027, 10, 12), run(1, "2027-10-11", null, command).get("s"));
        assertFails("Bond 2035: ", () -> run(1, "2035-02-15", null, command));
    }

    // ---- Inflation linked bonds ----

    /** The trade of 21 December is settled on the 23rd. */
    @Test
    public void testIndexRatio() {
        String command = "<variable name='x' type='double' value='0'/><variable name='i' type='double' value='0'/>"
                + "<variable name='s' type='string' value='``'/><indexRatio of='942' %s into='x' referenceIndex='i' sourceName='s'/>"
                + "<out name='x' value='x'/><out name='i' value='i'/><out name='s' value='s'/>";
        Map<String, Object> values = run(1, "2026-12-21", null, command.formatted(""));
        assertEquals(104.63774, (double) values.get("i"), 1e-9);
        assertEquals(1.28308, (double) values.get("x"), 1e-9);
        assertEquals("Vendor", values.get("s"));
        // Before and after the change of the base year, published for a bond with this base index
        assertEquals(1.23362, (double) run(1, "2026-12-21", null, command.formatted("date='date(`2026-02-28`)'")).get("x"), 1e-9);
        assertEquals(1.23369, (double) run(1, "2026-12-21", null, command.formatted("date='date(`2026-03-01`)'")).get("x"), 1e-9);
        assertEquals(1.23362, (double) run(1, "2026-02-26", null, command.formatted("date='date(`2026-02-28`)'")).get("x"), 1e-9);

        // November counts as published from 21 December
        assertEquals(1.27636, (double) run(1, "2026-12-21", null, command.formatted("date='date(`2027-02-01`)'")).get("x"), 1e-9);
        assertFails("no level for 2026-11", () -> run(1, "2026-12-18", null, command.formatted("date='date(`2027-02-01`)'")));
        assertFails("no level for 2026-11", () -> run(1, "2026-12-21", "2026-12-16T00:00:00Z", command.formatted("date='date(`2027-02-01`)'")));
        assertFails("is not an inflation linked bond", () -> run(1, "2026-12-21", null, command.replace("942", "10").formatted("")));
        assertFails("no valid licence for: Vendor", () -> run(2, "2026-12-21", null, command.formatted("")));
    }

    @Test
    public void testPublicationOfTheIndex() {
        assertEquals(YearMonth.of(2026, 10), MarketData.lastPublished(LocalDate.of(2026, 12, 20)));
        assertEquals(YearMonth.of(2026, 11), MarketData.lastPublished(LocalDate.of(2026, 12, 21)));
        assertEquals(YearMonth.of(2025, 12), MarketData.lastPublished(LocalDate.of(2026, 2, 28)));
        assertEquals(YearMonth.of(2026, 1), MarketData.lastPublished(LocalDate.of(2026, 3, 1)));
    }

    /** Price and yield are real, as they are quoted. */
    @Test
    public void testLinkedBondWithCurve() throws Exception {
        String x = "<variable name='x' type='double' value='0'/><variable name='y' type='double' value='0'/><variable name='m' type='date' value='d'/>";
        String out = "<out name='x' value='x'/><out name='y' value='y'/><out name='m' value='m'/>";
        FixedRateBond real = new FixedRateBond(Currency.getInstance("EUR"), LocalDate.of(2021, 4, 15), LocalDate.of(2033, 4, 15), 0.01, 1, new DAct_Act_ICMA());
        Map<String, Object> values = run(1, "2026-12-21", null, x + "<bondYield of='942' price='98.5' into='x'/>" + out);
        assertEquals(real.getYield(LocalDate.of(2026, 12, 23), 98.5), (double) values.get("x"), EPSILON);

        values = run(1, "2026-12-21", null, x + "<breakevenInflation of='942' price='98.5' curve='20' into='x' lastMonth='m'/>"
                + "<bondPrice of='942' curve='20' inflation='x' into='y'/>" + out);
        assertEquals(98.5, (double) values.get("y"), 1e-8);
        assertEquals(LocalDate.of(2026, 11, 30), values.get("m"));
        // Roughly the nominal yield minus the real one
        assertEquals(0.028, (double) values.get("x"), 0.004);

        values = run(1, "2026-12-21", null, x + "<bondPrice of='942' curve='20' spread='0.002' inflation='0.02' into='x'/>"
                + "<bondSpread of='942' curve='20' price='x' inflation='0.02' into='y'/>" + out);
        assertEquals(0.002, (double) values.get("y"), 1e-11);

        assertEquals(List.of("Public", "Vendor"), sources(1, x + "<breakevenInflation of='942' price='98.5' curve='20' into='x'/>")
                .stream().map(SourceReference::name).toList());
        assertFails("the expected inflation is needed", () -> run(1, "2026-12-21", null, x + "<bondPrice of='942' curve='20' into='x'/>"));
        assertFails("is not linked to inflation", () -> run(1, "2026-12-21", null, x + "<bondPrice of='10' curve='20' inflation='0.02' into='x'/>"));
        assertFails("is not linked to inflation", () -> run(1, "2026-12-21", null, x + "<bondSpread of='10' price='95' curve='20' inflation='0.02' into='x'/>"));
    }

    /** Existing scripts treat all bonds as nominal ones, so the others have to be asked for. */
    @Test
    public void testFindLinkedBonds() {
        assertEquals(List.of(942L), bonds(1, "2026-12-21", "kind='`inflation`'"));
        assertEquals(List.of(943L, 942L), bonds(1, "2026-06-01", "kind='`inflation`'"));
        assertEquals(List.of(11L, 13L, 14L, 10L), bonds(1, "2026-12-21", "kind='`nominal`'"));
        assertFails("kind must be", () -> bonds(1, "2026-12-21", "kind='`real`'"));
    }

    @Test
    public void testSourceOfQuote() {
        assertEquals("Vendor", run(1, "2026-12-21", null, "<variable name='x' type='double' value='0'/><variable name='s' type='string' value='``'/>"
                + "<quote of='10' selection='`House`' into='x' sourceName='s'/><out name='s' value='s'/>").get("s"));
        assertEquals("Vendor", run(1, "2026-12-21", null, "<variable name='s' type='string' value='``'/>"
                + "<curve of='24' sourceName='s'/><out name='s' value='s'/>").get("s"));
    }

    /** The bond has 1.28308 times the nominal, the coupon of April 1.24205 and the other bond is redeemed at 100. */
    @Test
    public void testPortfolioWithLinkedBonds() throws SQLException {
        portfolio("Linked", null, BOOKINGS + """
                2026-03-02,2026-03-04,buy,LINKER,1000,99,10,,1
                2026-03-02,2026-03-04,buy,OLDLINKER,1000,99,10,,2
                """);
        Map<String, Object> values = value(1, "2026-12-21", "Linked", EUROPE);
        double april = (100.01 + 14 / 30.0 * 0.65) / 81.55194;
        double accrued = 10 * 252 / 365.0 * 1.28308;
        int linker = ((List<?>) values.get("names")).indexOf("Linker 2033");
        assertEquals(98.5, (double) ((List<?>) values.get("prices")).get(linker));
        assertEquals(10 * april, (double) ((List<?>) values.get("due")).get(linker), 1e-3);
        assertEquals(985 * 1.28308 + accrued + 10 * april, (double) ((List<?>) values.get("values")).get(linker), 1e-3);
        // Less than the base index: the coupon falls, the redemption does not
        int old = 1 - linker;
        double october = (103.21 + 14 / 31.0 * 0.45) / 105;
        assertEquals(1000 + 10 * october, (double) ((List<?>) values.get("values")).get(old), 1e-3);
    }

    // ---- Curves ----

    /** beta0 is 0.043 on the 21st, 0.042 before the correction and 0.041 on the 18th. */
    @Test
    public void testZeroRate() {
        double shape = -0.01 * (1 - Math.exp(-1)); // for 2 years with tau1 = 2
        assertEquals(0.043 + shape, curve("zeroRate of='20' term='2'"), EPSILON);
        assertEquals(Math.log(1.043 + shape), curve("zeroRate of='20' term='2' compounding='`continuous`'"), EPSILON);
        assertEquals(0.03, curve("zeroRate of='22' term='5'"), EPSILON);
        assertEquals(Math.exp(0.03) - 1, curve("zeroRate of='22' term='5' compounding='`annual`'"), EPSILON);

        assertFails("Zero curve has zero rates, but par rates are needed", () -> curve("parRate of='20' term='2'"));
        assertFails("Instrument 10 is not a curve", () -> curve("zeroRate of='10' term='2'"));
        assertFails("The term must be greater than 0", () -> curve("zeroRate of='20' term='0'"));
        assertFails("Compounding of zero rates must be", () -> curve("zeroRate of='20' term='2' compounding='`simple`'"));
    }

    @Test
    public void testForwardRate() {
        double two = curve("zeroRate of='20' term='2'");
        double five = curve("zeroRate of='20' term='5'");
        double forward = Math.pow(Math.pow(1 + five, 5) / Math.pow(1 + two, 2), 1.0 / 3) - 1;
        assertEquals(forward, curve("forwardRate of='20' start='2' term='3'"), EPSILON);
        assertEquals(Math.log(1 + forward), curve("forwardRate of='20' start='2' term='3' compounding='`continuous`'"), EPSILON);
        assertEquals(two, curve("forwardRate of='20' start='0' term='2'"), EPSILON);
        assertEquals(0.03, curve("forwardRate of='22' start='1.5' term='0.25'"), EPSILON);

        // Par rates are converted to zero rates first
        double first = 1 + curve("zeroRate of='21' term='1' compounding='`annual`'");
        double second = 1 + curve("zeroRate of='21' term='2' compounding='`annual`'");
        assertEquals(second * second / first - 1, curve("forwardRate of='21' start='1' term='1' compounding='`annual`'"), EPSILON);

        assertFails("The start must not be less than 0", () -> curve("forwardRate of='20' start='-1' term='2'"));
        assertFails("The term must be greater than 0", () -> curve("forwardRate of='20' start='1' term='0'"));
    }

    @Test
    public void testParRate() {
        assertEquals(0.03, curve("parRate of='21' term='1'"), EPSILON);
        assertEquals(0.035, curve("parRate of='21' term='2'"), EPSILON);
        assertEquals(0.04, curve("parRate of='21' term='3'"), EPSILON);
        assertFails("Par curve has no rate for 3.5 years, only from 1.0 to 3.0", () -> curve("parRate of='21' term='3.5'"));
    }

    @Test
    public void testDiscountFactor() {
        assertEquals(1, curve("discountFactor of='20' to='d'"));
        assertEquals(Math.exp(-0.03 * 730 / 365), curve("discountFactor of='22' to='d + 730'"), EPSILON);
        assertFails("Zero curve: ", () -> curve("discountFactor of='20' to='d - 1'"));
    }

    @Test
    public void testStateOfCurve() {
        double shape = -0.01 * (1 - Math.exp(-1));
        String rate = "zeroRate of='20' term='2' ";
        assertEquals(0.042 + shape, curve(1, "2026-12-21", "2026-12-22T08:00:00Z", rate), EPSILON);
        assertEquals(0.043 + shape, curve(1, "2026-12-21", "2026-12-22T10:00:00Z", rate), EPSILON);
        // The review came before the correction and does not cover the 18th
        assertEquals(0.042 + shape, curve(rate + "quality='`gold`'"), EPSILON);
        assertFails("Zero curve has no rates for 2026-12-18", () -> curve(1, "2026-12-18", null, rate + "quality='`gold`'"));
        assertFails("Zero curve has no rates", () -> curve(1, "2026-12-21", "2026-12-21T19:00:00Z", rate + "quality='`gold`'"));

        assertFails("Zero curve has no rates for 2026-12-20", () -> curve(1, "2026-12-20", null, rate));
        assertFails("Zero curve has no rates for 2026-12-20", () -> curve(1, "2026-12-20", null, rate + "maxAge='1'"));
        assertEquals(0.041 + shape, curve(1, "2026-12-20", null, rate + "maxAge='2'"), EPSILON);
        assertFails("maxAge must be", () -> curve(rate + "maxAge='-1'"));
        assertFails("Quality must be", () -> curve(rate + "quality='`bronze`'"));

        Map<String, Object> values = run(1, "2026-12-20", null, "<variable name='a' type='string' value='``'/>"
                + "<variable name='b' type='string' value='``'/><variable name='c' type='string' value='``'/>"
                + "<variable name='e' type='string' value='``'/>"
                + "<curve of='20' maxAge='5' name='a' currency='b' kind='c' compounding='e' date='d'/>"
                + "<out name='all' value='[a, b, c, e]'/><out name='d' value='d'/>");
        assertEquals(Map.of("all", List.of("Zero curve", "EUR", "zero", "annual"), "d", LocalDate.of(2026, 12, 18)), values);
    }

    @Test
    public void testLicenceOfCurve() {
        assertFails("Several sources have rates for Two sources, choose one: Public; Vendor", () -> curve("zeroRate of='23' term='1'"));
        assertEquals(0.02, curve("zeroRate of='23' term='1' source='`Vendor`'"));
        assertEquals(0.01, curve(2, "2026-12-21", null, "zeroRate of='23' term='1'"));
        assertEquals(0.02, curve("zeroRate of='24' term='1'"));
        for (String command : List.of("zeroRate of='24' term='1'", "discountFactor of='24' to='d'",
                "bondPrice of='10' curve='24'", "bondSpread of='10' price='95' curve='24'")) {
            assertFails("no valid licence for: Vendor", () -> curve(2, "2026-12-21", null, command));
        }
        assertFails("has no rates from Unknown", () -> curve("zeroRate of='20' term='1' source='`Unknown`'"));
    }

    @Test
    public void testBondWithCurve() {
        double price = curve("bondPrice of='10' curve='22'");
        LocalDate settlement = LocalDate.of(2026, 12, 23);
        double expected = -2.5 * settlement.toEpochDay() / 365 + 2.5 * LocalDate.of(2026, 2, 15).toEpochDay() / 365;
        for (int year = 2027; year <= 2035; year++) {
            long days = LocalDate.of(year, 2, 15).toEpochDay() - settlement.toEpochDay();
            expected += (year == 2035 ? 102.5 : 2.5) * Math.exp(-0.03 * days / 365);
        }
        assertEquals(expected, price, 1e-9);
        assertEquals(0, curve("bondSpread of='10' curve='22' price='" + price + "'"), 1e-10);

        double cheaper = curve("bondPrice of='10' curve='22' spread='0.01'");
        assertEquals(0.01, curve("bondSpread of='10' curve='22' price='" + cheaper + "'"), 1e-10);
        assertTrue(cheaper < price);

        // Bill: settlement on 23 December 2026, maturity 84 days later
        assertEquals(100 * Math.exp(-0.03 * 84 / 365), curve("bondPrice of='11' curve='22'"), 1e-9);
        // An older curve counts from the trade date
        assertEquals(100 * Math.exp(-0.03 * 83 / 365), curve(1, "2026-12-22", null, "bondPrice of='11' curve='22' curveMaxAge='3'"), 1e-9);

        assertFails("Bond 2035: ", () -> curve("bondPrice of='10' curve='22' spread='1e9'"));
        assertFails("Bond 2035 is in EUR, but Dollar curve in USD", () -> curve("bondPrice of='10' curve='25'"));
    }

    /**
     * Curve 21 has the par rates 3% for 1 year and 4% for 3 years with
     * semiannual coupons and no extrapolation.
     */
    @Test
    public void testZeroRatesFromParRates() {
        // The bond for 1 year: the coupon after 6 months is discounted with the constant first rate
        double first = curve("discountFactor of='21' to='date(`2027-06-21`)'");
        double second = curve("discountFactor of='21' to='date(`2027-12-21`)'");
        assertEquals(1, 0.015 * first + 1.015 * second, 1e-11);

        // The bond for 3 years
        double sum = 0;
        for (String date : List.of("2027-06-21", "2027-12-21", "2028-06-21", "2028-12-21", "2029-06-21", "2029-12-21")) {
            sum += 0.02 * curve("discountFactor of='21' to='date(`" + date + "`)'");
        }
        double last = curve("discountFactor of='21' to='date(`2029-12-21`)'");
        assertEquals(1, sum + last, 1e-11);

        // 3 years are 1096 days, the compounding is that of the par rates
        double rate = curve("zeroRate of='21' term='3'");
        assertEquals(last, Math.pow(1 + rate / 2, -2 * 1096 / 365.0), EPSILON);
        assertTrue(rate > 0.04);
        assertEquals(2 * Math.log(1 + rate / 2), curve("zeroRate of='21' term='3' compounding='`continuous`'"), EPSILON);
        assertEquals(0.04, curve("parRate of='21' term='3'"), EPSILON);

        // The bill matures before the first term, settlement is on 23 December 2026
        double firstRate = curve("zeroRate of='21' term='1'");
        double price = curve("bondPrice of='11' curve='21'");
        assertEquals(100 * Math.pow(1 + firstRate / 2, -2 * 84 / 365.0), price, 1e-9);
        assertEquals(0.01, curve("bondSpread of='11' curve='21' price='" + curve("bondPrice of='11' curve='21' spread='0.01'") + "'"), 1e-10);

        assertFails("Par curve: No zero rate for 2030-06-21, only until 2029-12-21", () -> curve("zeroRate of='21' term='3.5'"));
        assertFails("Bond 2035: No zero rate for", () -> curve("bondPrice of='10' curve='21'"));
        assertFails("The term must be greater than 0", () -> curve("zeroRate of='21' term='0'"));
    }

    // ---- Connection ----

    @Test
    public void testNestedContext() {
        Map<String, Object> values = run(1, "2026-12-21", null, "<variable name='x' type='double' value='0'/>"
                + "<marketdata tradeDate='d + 1'><quote of='10' source='`Public`' closing='`COB_EU`' into='x'/><out name='inner' value='x'/></marketdata>"
                + "<quote of='10' source='`Public`' closing='`COB_US`' into='x'/><out name='outer' value='x'/>");
        assertEquals(Map.of("inner", 96.5, "outer", 95.1), values);
    }

    /** The database itself rejects changes, and the connection is closed after an error, too. */
    @Test
    public void testReadOnlyAndClosed() throws Exception {
        AtomicReference<Connection> used = new AtomicReference<>();
        DataSource observed = (DataSource) Proxy.newProxyInstance(MarketDataTest.class.getClassLoader(),
                new Class<?>[] {DataSource.class}, (proxy, method, arguments) -> {
                    used.set(database.getConnection());
                    return used.get();
                });
        AtomicReference<SQLException> rejected = new AtomicReference<>();
        BuildingBlock write = new BuildingBlock() {
            @Override
            public String getSchema() {
                return "<xs:element name='write' substitutionGroup='statement'><xs:complexType/></xs:element>";
            }

            @Override
            public Map<String, StatementCompiler> getStatements() {
                return Map.of("write", (element, compiler) -> new org.fimalib.script.Statement(element) {
                    @Override
                    protected void execute(Frame frame) {
                        try (Statement statement = used.get().createStatement()) {
                            statement.execute("INSERT INTO fimalib_user.tblGroups (fldGroupName) VALUES ('x')");
                        }
                        catch (SQLException ex) {
                            rejected.set(ex);
                        }
                    }
                });
            }
        };
        ScriptEngine engine = ScriptEngine.builder().add(new MarketDataBlock(observed, 1)).add(write).build();
        assertThrows(ScriptException.class, () -> engine.compile("<script xmlns='https://fimalib.org/ns/script/2'>"
                + "<marketdata tradeDate='date(&apos;2026-12-21&apos;)'><write/><throw message='&apos;x&apos;'/></marketdata></script>").run());
        assertTrue(rejected.get().getMessage().contains("READ ONLY"), String.valueOf(rejected.get()));
        assertTrue(used.get().isClosed());
        assertEquals(1, count("fimalib_user.tblGroups"));
    }

    @Test
    public void testExample() throws IOException, SQLException {
        execute("UPDATE fimalib_data.tblSeries SET fldFrequency = 'monthly' WHERE pkSeriesID = 2");
        try {
            Map<String, Object> values = ScriptEngine.builder().add(new MarketDataBlock(database, 1)).build()
                    .compile(Files.readAllBytes(Path.of("examples/bund-yields.xml")))
                    .run(Map.of("tradeDate", LocalDate.of(2026, 12, 21))).values();
            assertEquals(List.of("Bond 2035"), values.get("name"));
            assertEquals(List.of(95.5), values.get("price"));
            assertEquals(3L, values.get("withoutResult"));
        }
        finally {
            execute("UPDATE fimalib_data.tblSeries SET fldFrequency = 'daily' WHERE pkSeriesID = 2");
        }
    }

    @Test
    public void testSpreadExample() throws IOException, SQLException {
        execute("UPDATE fimalib_data.tblSeries SET fldFrequency = 'monthly' WHERE pkSeriesID = 2");
        try {
            Map<String, Object> values = ScriptEngine.builder().add(new MarketDataBlock(database, 1)).build()
                    .compile(Files.readAllBytes(Path.of("examples/bund-spreads.xml")))
                    .run(Map.of("tradeDate", LocalDate.of(2026, 12, 21), "curveName", "Zero curve")).values();
            assertEquals(List.of("Bond 2035"), values.get("name"));
            assertEquals(3L, values.get("withoutResult"));
        }
        finally {
            execute("UPDATE fimalib_data.tblSeries SET fldFrequency = 'daily' WHERE pkSeriesID = 2");
        }
    }

    @Test
    public void testInflationExample() throws IOException, SQLException {
        execute("UPDATE fimalib_data.tblSeries SET fldFrequency = 'monthly' WHERE pkSeriesID = 2");
        try {
            Map<String, Object> values = ScriptEngine.builder().add(new MarketDataBlock(database, 1)).build()
                    .compile(Files.readAllBytes(Path.of("examples/bund-inflation.xml")))
                    .run(Map.of("tradeDate", LocalDate.of(2026, 12, 21), "curveName", "Zero curve", "maxDifference", 800)).values();
            assertEquals(List.of(), values.get("withoutResult"));
            assertEquals(List.of("Linker 2033"), values.get("name"));
            assertEquals(List.of("Bond 2035"), values.get("comparedWith"));
            for (String source : List.of("priceSource", "indexSource", "curveSource")) {
                assertEquals(1, ((List<?>) values.get(source)).size());
                assertFalse(((List<?>) values.get(source)).contains(""));
            }

            values = ScriptEngine.builder().add(new MarketDataBlock(database, 1)).build()
                    .compile(Files.readAllBytes(Path.of("examples/bund-inflation.xml")))
                    .run(Map.of("tradeDate", LocalDate.of(2026, 12, 21), "curveName", "Zero curve")).values();
            assertEquals(List.of("Linker 2033: no ordinary bond with a similar maturity has a price"), values.get("withoutResult"));
        }
        finally {
            execute("UPDATE fimalib_data.tblSeries SET fldFrequency = 'daily' WHERE pkSeriesID = 2");
        }
    }

    @Test
    public void testCurveComparisonExample() throws IOException {
        Script script = ScriptEngine.builder().add(new MarketDataBlock(database, 1)).build()
                .compile(Files.readAllBytes(Path.of("examples/us-bund-curves.xml")));
        Map<String, Object> values = script.run(Map.of("tradeDate", LocalDate.of(2026, 12, 21),
                "usCurveName", "Flat curve", "bundCurveName", "Zero curve")).values();
        List<?> us = (List<?>) values.get("us");
        List<?> bund = (List<?>) values.get("bund");
        List<?> differences = (List<?>) values.get("usMinusBundBp");
        assertEquals(LongStream.rangeClosed(1, 10).boxed().toList(), values.get("years"));
        assertEquals(10, differences.size());
        for (int i = 0; i < 10; i++) {
            assertEquals(100 * curve("zeroRate of='22' term='" + (i + 1) + "' compounding='`annual`'"), (double) us.get(i), 5.1e-4);
            assertEquals(100 * curve("zeroRate of='20' term='" + (i + 1) + "' compounding='`annual`'"), (double) bund.get(i), 5.1e-4);
            assertEquals(((double) us.get(i) - (double) bund.get(i)) * 100, (double) differences.get(i), 0.16);
        }

        assertFails("Zero curve has no rates for 2026-12-20", () -> script.run(Map.of("tradeDate", LocalDate.of(2026, 12, 20),
                "usCurveName", "Zero curve", "bundCurveName", "Zero curve")));
    }

    // ---- Swaps ----

    /** The quotes of InterestRateSwapTest, whose results come from QuantLib 1.44.1. */
    private static final String SWAP_CURVES = "<variable name='x' type='double' value='0'/><variable name='y' type='double' value='0'/>"
            + "<variable name='estr' type='int' value='0'/><variable name='euribor' type='int' value='0'/>"
            + "<swapCurve convention='`EUR_ESTR_OIS`' terms='[1/12, 0.5, 1, 2, 5, 10]' rates='[0.0193, 0.0196, 0.0201, 0.0212, 0.0238, 0.0269]' into='estr'/>"
            + "<swapCurve convention='`EUR_EURIBOR_6M`' discountCurve='estr' fixing='0.0213' fraStarts='[0.5]' fraRates='[0.0218]' "
            + "terms='[2, 5, 10]' rates='[0.0229, 0.0254, 0.0282]' into='euribor'/>";
    private static final String BOTH_CURVES = " discountCurve='estr' forwardCurve='euribor' ";

    private static List<?> swaps(String commands) {
        return swaps(1, "2026-12-23", null, commands);
    }

    private static List<?> swaps(long user, String tradeDate, String knownAt, String commands) {
        return (List<?>) run(user, tradeDate, knownAt, SWAP_CURVES + commands + "<out name='all' value='[x, y]'/>").get("all");
    }

    private static void assertValues(double first, double firstDelta, double second, double secondDelta, List<?> values) {
        assertEquals(first, (double) values.get(0), firstDelta);
        assertEquals(second, (double) values.get(1), secondDelta);
    }

    @Test
    public void testSwapCurvesLikeQuantLib() {
        assertValues(0.7613048059779705, 1e-10, 0.7548118427622, 1e-10, swaps("<discountFactor of='estr' to='date(`2036-12-29`)' into='x'/>"
                + "<discountFactor of='euribor' to='date(`2036-12-29`)' into='y'/>"));
        // Flat before the first quote, no rates after the last one
        assertEquals(1, (double) swaps("<discountFactor of='estr' to='date(`2026-12-24`)' into='x'/>").get(0), 1e-3);
        assertFails("Swap curve ESTR has no rate for", () -> swaps("<discountFactor of='estr' to='date(`2037-06-30`)' into='x'/>"));
        // The curves work in the other commands, too
        assertTrue((double) swaps("<bondPrice of='10' curve='estr' into='x'/>").get(0) > 90);
        assertEquals(0.0282, (double) swaps("<swapRate convention='`EUR_EURIBOR_6M`' term='10'" + BOTH_CURVES + "into='x'/>").get(0), 1e-10);
        assertEquals(0.0212, (double) swaps("<swapRate convention='`EUR_ESTR_OIS`' term='2' discountCurve='estr' into='x'/>").get(0), 1e-10);
    }

    @Test
    public void testSwapValuesLikeQuantLib() {
        String swap = "<swapValue convention='`EUR_EURIBOR_6M`' start='date(`2024-03-15`)' end='date(`2033-03-15`)' rate='0.025' spread='0.001' "
                + "notional='1e7' payFixed='%s'" + BOTH_CURVES + "%s into='x' parRate='y'/>";
        String fixing = "fixingDates='[date(`2026-09-11`)]' fixings='[0.0207]'";
        assertValues(-13638.693178681191, 0.01, 0.02479009273868205, 1e-9, swaps(swap.formatted("true", fixing)));
        assertValues(13638.693178681191, 0.01, 0.02479009273868205, 1e-9, swaps(swap.formatted("false", fixing)));
        assertFails("No fixing of Euribor 6M for 2026-09-11", () -> swaps(swap.formatted("true", "")));

        String fra = "<fraValue convention='`EUR_EURIBOR_6M`' start='date(`2027-09-28`)' rate='0.02' notional='1e7' payFixed='%s'"
                + BOTH_CURVES + "into='x' parRate='y'/>";
        assertValues(11300.395367688445, 0.01, 0.022295203491991038, 1e-9, swaps(fra.formatted("true")));
        assertValues(-11300.395367688445, 0.01, 0.022295203491991038, 1e-9, swaps(fra.formatted("false")));

        String note = "convention='`EUR_EURIBOR_6M`' start='date(`2024-03-15`)' maturity='date(`2033-03-15`)' margin='0.001' "
                + "settlement='date(`2026-12-28`)'" + BOTH_CURVES + fixing + " into='x' accrued='y'/>";
        assertValues(98.91939241447969, 1e-8, 0.6268888888888888, 1e-12, swaps("<floaterPrice spread='0.004' " + note));
        assertValues(0.004, 1e-10, 0.6268888888888888, 1e-12, swaps("<floaterSpread price='98.91939241447969' " + note));
    }

    /** Fixings follow the same rules for licences and the state of knowledge as all time series. */
    @Test
    public void testFixingsFromDatabase() throws SQLException {
        String swap = "<swapValue convention='`EUR_EURIBOR_6M`' start='date(`2024-03-15`)' end='date(`2033-03-15`)' rate='0.025' spread='0.001' "
                + "notional='1e7' payFixed='true'" + BOTH_CURVES + "into='x' parRate='y'/>";
        execute("INSERT INTO fimalib_data.tblSeries (pkSeriesID,fkInstrumentID,fldSeriesName,fkDataSourceID,fldMeasure,fldFrequency,fldUnit) "
                + "SELECT 90, pkInstrumentID, 'Fixing', 2, 'fixing', 'daily', 'rate' FROM fimalib_static.tblInstruments WHERE fldDescription = 'Euribor 6M'");
        execute("INSERT INTO fimalib_data.tblSeriesValues (pkSeriesID,pkValueDate,pkVersion,fldValue,fldRecorded,fldStatus,fkRunID) VALUES "
                + "(90,'2026-09-11',1,0.0207,'2026-09-12','final',1),(90,'2026-09-14',1,0.03,'2026-09-15','final',1)");
        try {
            assertEquals(-13638.693178681191, (double) swaps(swap).get(0), 0.01);
            assertFails("no valid licence for: Vendor", () -> swaps(2, "2026-12-23", null, swap));
            assertFails("No fixing of Euribor 6M", () -> swaps(1, "2026-12-23", "2026-09-11T12:00:00Z", swap));
            assertEquals(List.of("Vendor"), result(1, "2026-12-23", null, SWAP_CURVES + swap).sources().stream().map(SourceReference::name).toList());
        }
        finally {
            execute("DELETE FROM fimalib_data.tblSeriesValues WHERE pkSeriesID = 90");
            execute("DELETE FROM fimalib_data.tblSeries WHERE pkSeriesID = 90");
        }
    }

    @Test
    public void testInvalidSwaps() {
        String rate = "<swapRate convention='`%s`' term='%s' %s into='x'/>";
        assertFails("No convention for swaps DE_GOVT", () -> swaps(rate.formatted("DE_GOVT", "2", "discountCurve='estr'")));
        assertFails("Euribor 6M need a forwardCurve", () -> swaps(rate.formatted("EUR_EURIBOR_6M", "2", "discountCurve='estr'")));
        assertFails("whole months", () -> swaps(rate.formatted("EUR_ESTR_OIS", "0.3", "discountCurve='estr'")));
        assertFails("Unknown curve -3", () -> swaps(rate.formatted("EUR_ESTR_OIS", "2", "discountCurve='-3'")));
        assertFails("in EUR, but Dollar curve in USD", () -> swaps(1, "2026-12-21", null, rate.formatted("EUR_ESTR_OIS", "2", "discountCurve='25'")));
        assertFails("was derived for 2026-12-23 and not for 2026-12-24", () -> swaps("<marketdata tradeDate='date(`2026-12-24`)'>"
                + rate.formatted("EUR_ESTR_OIS", "2", "discountCurve='estr'") + "</marketdata>"));
        assertFails("starts before the trade date", () -> swaps("<swapRate convention='`EUR_ESTR_OIS`' start='date(`2026-12-01`)' term='1' discountCurve='estr' into='x'/>"));

        String curve = "<swapCurve convention='`%s`' terms='[1, 2]' rates='%s' %s into='estr'/>";
        assertFails("needs a discountCurve", () -> swaps(curve.formatted("EUR_EURIBOR_6M", "[0.02, 0.02]", "")));
        assertFails("terms has 2 values, but rates has 1", () -> swaps(curve.formatted("EUR_ESTR_OIS", "[0.02]", "")));
        assertFails("need a term rate", () -> swaps(curve.formatted("EUR_ESTR_OIS", "[0.02, 0.02]", "fixing='0.02'")));
        assertFails("overnight rate are not supported", () -> swaps("<floaterPrice convention='`EUR_ESTR_OIS`' start='d' maturity='date(`2030-01-01`)' "
                + "settlement='date(`2026-12-28`)'" + BOTH_CURVES + "into='x'/>"));
        assertFails("has no rule for 2019-01-02", () -> run(1, "2019-01-02", null, SWAP_CURVES));
    }

    // ---- Options ----

    @Test
    public void testShareOptions() throws Exception {
        String option = " type='`put`' style='`%s`' spot='100.0' strike='105' expiry='date(`2027-12-23`)' curve='estr' "
                + "dividendDates='[date(`2027-05-12`), date(`2027-05-12`)]' dividends='[1.5, 0.5]' ";
        double end = (double) swaps("<discountFactor of='estr' to='date(`2027-12-23`)' into='x'/>").get(0);
        double dividend = 2 * (double) swaps("<discountFactor of='estr' to='date(`2027-05-12`)' into='x'/>").get(0);
        ForwardOption expected = ForwardOption.calculate(OptionType.PUT, (100 - dividend) / end, 105, 1, Volatility.lognormal(0.25));

        String value = "<optionValue" + option + "volatility='0.25' into='x' %s='y'/>";
        assertValues(end * expected.value(), EPSILON, expected.delta(), EPSILON, swaps(value.formatted("european", "delta")));
        assertEquals(end * expected.vega(), (double) swaps(value.formatted("european", "vega")).get(1), 1e-10);
        double american = (double) swaps(value.formatted("american", "rho")).get(0);
        assertTrue(american > end * expected.value() + 0.1);
        for (String style : List.of("european", "american")) {
            assertEquals(0.25, (double) swaps(value.formatted(style, "gamma")
                    + "<optionVolatility" + option.formatted(style) + "price='x' into='y'/>").get(1), 1e-8);
        }
    }

    @Test
    public void testFutureOptions() throws Exception {
        String option = " type='`call`' style='`american`' premium='`%s`' futurePrice='128.5' strike='129' expiry='date(`2027-12-23`)' %s ";
        String value = "<futureOptionValue" + option + "volatility='0.06' into='x' delta='y'/>";
        ForwardOption expected = ForwardOption.calculate(OptionType.CALL, 128.5, 129, 1, Volatility.lognormal(0.06));
        assertValues(expected.value(), EPSILON, expected.delta(), EPSILON, swaps(value.formatted("margined", "")));

        // Discounted, but not as much as a European option
        double upfront = (double) swaps(value.formatted("upfront", "curve='estr'")).get(0);
        double factor = (double) swaps("<discountFactor of='estr' to='date(`2027-12-23`)' into='x'/>").get(0);
        assertTrue(upfront < expected.value() && upfront > factor * expected.value());
        for (String[] terms : new String[][] {{"margined", ""}, {"upfront", "curve='estr'"}}) {
            assertEquals(0.06, (double) swaps(value.formatted((Object[]) terms)
                    + "<futureOptionVolatility" + option.formatted((Object[]) terms) + "price='x' into='y'/>").get(1), 1e-8);
        }

        assertFails("needs a curve", () -> swaps(value.formatted("upfront", "")));
        assertFails("has no curve", () -> swaps(value.formatted("margined", "curve='estr'")));
        assertFails("premium must be margined or upfront, but is late", () -> swaps(value.formatted("late", "")));
    }

    @Test
    public void testFutureOptionExample() throws IOException {
        Map<String, Object> values = ScriptEngine.builder().add(new MarketDataBlock(database, 1)).build()
                .compile(Files.readAllBytes(Path.of("examples/bund-future-option.xml"))).run().values();
        // d1 and the density of the normal distribution, calculated separately
        assertEquals(6.126, (double) values.get("impliedVolatility"), 1e-9);
        assertEquals(0.4416, (double) values.get("delta"), 1e-9);
        assertEquals(202.16, (double) values.get("vegaPerContract"), 0.011);
        assertEquals(-10.72, (double) values.get("thetaPerContract"), 0.011);
    }

    @Test
    public void testRateOptions() {
        String swaption = " convention='`EUR_EURIBOR_6M`' expiry='date(`2027-12-23`)' term='5' strike='%s' notional='1e7' payFixed='%s' "
                + "volatilityType='`normal`'" + BOTH_CURVES;
        String value = "<swaptionValue" + swaption + "volatility='0.0075' into='x' %s='y'/>";
        // At the money, the Bachelier formula only contains the volatility
        double rate = (double) swaps(value.formatted("0.03", "true", "forwardRate")).get(1);
        assertEquals((double) swaps("<swapRate convention='`EUR_EURIBOR_6M`' start='date(`2027-12-27`)' term='5'" + BOTH_CURVES + "into='x'/>").get(0), rate, 1e-15);
        List<?> payer = swaps(value.formatted(rate, "true", "delta"));
        assertEquals((double) payer.get(0), (double) payer.get(1) * 2 * 0.0075 / Math.sqrt(2 * Math.PI), 1e-6);

        // Payer minus receiver is the swap
        double swap = (double) swaps("<swapValue convention='`EUR_EURIBOR_6M`' start='date(`2027-12-27`)' end='date(`2032-12-27`)' rate='0.03' "
                + "notional='1e7' payFixed='true'" + BOTH_CURVES + "into='x'/>").get(0);
        assertEquals(swap, (double) swaps(value.formatted("0.03", "true", "rho")).get(0)
                - (double) swaps(value.formatted("0.03", "false", "theta")).get(0), 1e-6);
        assertEquals(0.0075, (double) swaps(value.formatted("0.03", "false", "gamma")
                + "<swaptionVolatility" + swaption.formatted("0.03", "false") + "value='x' into='y'/>").get(1), 1e-10);

        // The first period was fixed at 2.07%, above the strike
        String cap = " convention='`EUR_EURIBOR_6M`' type='`cap`' start='date(`2026-09-15`)' end='date(`2030-03-15`)' strike='0.02' notional='1e7' "
                + "volatilityType='`lognormal`' shift='0.03'" + BOTH_CURVES + "%s ";
        String fixing = "fixingDates='[date(`2026-09-11`)]' fixings='[0.0207]'";
        assertEquals(0.15, (double) swaps("<capValue" + cap.formatted(fixing) + "volatility='0.15' into='x'/>"
                + "<capVolatility" + cap.formatted(fixing) + "value='x' into='y'/>").get(1), 1e-10);
        assertFails("No fixing of Euribor 6M for 2026-09-11", () -> swaps("<capValue" + cap.formatted("") + "volatility='0.15' into='x'/>"));
    }

    @Test
    public void testInvalidOptions() {
        String option = "<optionValue type='`%s`' style='`european`' spot='100.0' strike='100' expiry='date(`%s`)' volatility='%s' curve='estr' into='x'/>";
        assertFails("type must be call or put, but is cap", () -> swaps(option.formatted("cap", "2027-12-23", "0.2")));
        assertFails("The option expired on 2026-12-01", () -> swaps(option.formatted("call", "2026-12-01", "0.2")));
        assertFails("Invalid volatility: 0.0", () -> swaps(option.formatted("call", "2027-12-23", "0")));
        assertFails("no rate for", () -> swaps(option.formatted("call", "2040-12-23", "0.2")));
        assertFails("volatilityType must be lognormal or normal, but is black", () -> swaps("<swaptionValue convention='`EUR_ESTR_OIS`' "
                + "expiry='date(`2027-12-23`)' term='5' strike='0.03' notional='1' payFixed='true' volatility='0.2' volatilityType='`black`' "
                + "discountCurve='estr' into='x'/>"));
        assertFails("need a term rate, not ESTR", () -> swaps("<capValue convention='`EUR_ESTR_OIS`' type='`cap`' start='date(`2027-12-23`)' "
                + "end='date(`2030-12-23`)' strike='0.03' notional='1' volatility='0.2' volatilityType='`lognormal`'" + BOTH_CURVES + "into='x'/>"));
    }

    @Test
    public void testOptionExample() throws IOException {
        Map<String, Object> values = ScriptEngine.builder().add(new MarketDataBlock(database, 1)).build()
                .compile(Files.readAllBytes(Path.of("examples/options.xml"))).run().values();
        // Calculated with QuantLib 1.44.1
        assertEquals(9.8802, (double) values.get("put"), 5e-4);
        assertEquals(25.312, (double) values.get("impliedVolatility"), 2e-3);
        assertEquals(118854.44, (double) values.get("cap"), 0.011);
        assertEquals(121818.59, (double) values.get("swaption"), 0.011);
        assertEquals(2.684, (double) values.get("swaptionForwardRate"), 1e-9);
    }

    // ---- Portfolios ----

    private static final String EUROPE = "source='`Public`' closing='`COB_EU`' ";
    private static final String CURVES = "discountCurve='estr' conventions='[`EUR_EURIBOR_6M`]' forwardCurves='[euribor]' ";

    /** Creates a portfolio of user 1 with the bookings of a CSV file. */
    private static long portfolio(String name, String selection, String... files) throws SQLException {
        PortfolioStore store = new PortfolioStore(connection, 1);
        long id = store.create(name, "real", "EUR", selection);
        for (String file : files) BookingFile.load(store, id, file.getBytes(StandardCharsets.UTF_8));

        return id;
    }

    private static void book(String name, String line) throws SQLException {
        PortfolioStore store = new PortfolioStore(connection, 1);
        BookingFile.load(store, store.find(name).id(), (BOOKINGS + line).getBytes(StandardCharsets.UTF_8));
    }

    private static final String BOOKINGS = "date,settlement,kind,instrument,quantity,price,accrued,amount,reference\n";

    /** Values a portfolio, with all lists as results. */
    private static Map<String, Object> value(long user, String tradeDate, String name, String attributes) {
        StringBuilder commands = new StringBuilder(SWAP_CURVES + "<variable name='p' type='int' value='0'/><variable name='total' type='double' value='0'/>");
        StringBuilder targets = new StringBuilder();
        StringBuilder results = new StringBuilder("<out name='total' value='total'/>");
        for (String list : List.of("instruments:int", "names:string", "kinds:string", "quantities:double", "prices:double", "priceDates:date",
                "accrued:double", "due:double", "deltas:double", "vegas:double", "thetas:double", "values:double", "currencies:string", "baseValues:double", "messages:string")) {
            String[] parts = list.split(":");
            commands.append("<variable name='").append(parts[0]).append("' type='").append(parts[1]).append("[]' value='[]'/>");
            targets.append(' ').append(parts[0]).append("='").append(parts[0]).append("'");
            results.append("<out name='").append(parts[0]).append("' value='").append(parts[0]).append("'/>");
        }
        return run(user, tradeDate, null, commands + "<portfolio name='`" + name + "`' into='p'/><portfolioValue of='p' into='total' "
                + attributes + targets + "/>" + results);
    }

    private static double first(Map<String, Object> values, String list) {
        return (double) ((List<?>) values.get(list)).get(0);
    }

    @Test
    public void testPortfolioWithBond() throws SQLException {
        portfolio("Bond", null, BOOKINGS + """
                2026-12-01,,deposit,EUR,,,,100000,1
                2026-12-01,2026-12-03,buy,B10,100000,95,2000,,2
                2026-12-22,2026-12-24,sell,B10,50000,96.5,1070,,3
                """);
        // A trade on the 21st is settled on the 23rd, 311 days after the coupon
        double accrued = 2500 * 311 / 365.0;
        Map<String, Object> values = value(1, "2026-12-21", "Bond", EUROPE);
        assertEquals(List.of("Bond 2035", "Cash"), values.get("names"));
        assertEquals(List.of("bond", "cash"), values.get("kinds"));
        assertEquals(List.of(10L, 0L), values.get("instruments"));
        assertEquals(List.of(100000.0, 3000.0), values.get("quantities"));
        assertEquals(List.of(95.5, 1.0), values.get("prices"));
        assertEquals(accrued, first(values, "accrued"), 1e-9);
        assertEquals(95500 + accrued, first(values, "values"), 1e-9);
        assertEquals(98500 + accrued, (double) values.get("total"), 1e-9);
        assertEquals(List.of(), values.get("messages"));

        assertEquals(List.of(50000.0, 52320.0), value(1, "2026-12-22", "Bond", EUROPE).get("quantities"));
        assertFails("The portfolio cannot be valued. Bond 2035: ", () -> value(1, "2026-12-23", "Bond", EUROPE));
        assertEquals(List.of(LocalDate.of(2026, 12, 22), LocalDate.of(2026, 12, 24)),
                value(1, "2026-12-24", "Bond", EUROPE + "maxAge='2'").get("priceDates"));
        assertFails("the choice must be unique", () -> value(1, "2026-12-21", "Bond", ""));
        assertEquals(List.of("Public"), sources(1, "<variable name='x' type='double' value='0'/><variable name='p' type='int' value='0'/>"
                + "<portfolio name='`Bond`' into='p'/><portfolioValue of='p' " + EUROPE + " into='x'/>").stream().map(SourceReference::name).toList());
    }

    /** The selection of the portfolio applies unless the script chooses other prices. */
    @Test
    public void testSelectionOfPortfolio() throws SQLException {
        portfolio("Selected", "House", BOOKINGS + "2026-12-01,2026-12-03,buy,B10,1000,95,20,,1\n");
        assertEquals(95.2, first(value(1, "2026-12-21", "Selected", ""), "prices"));
        assertEquals(95.5, first(value(1, "2026-12-21", "Selected", EUROPE), "prices"));
    }

    @Test
    public void testCouponThatIsNotBooked() throws SQLException {
        portfolio("Coupon", null, BOOKINGS + """
                2025-12-01,2025-12-03,buy,B10,1000,95,20,,1
                2026-06-01,2026-06-03,sell,B10,1000,95,7.40,,2
                """);
        // -970 + 957.40
        Map<String, Object> values = value(1, "2026-12-21", "Coupon", EUROPE);
        assertEquals(12.4, (double) values.get("total"), 1e-9);
        assertEquals(25, first(values, "due"), 1e-9);
        assertTrue(values.get("messages").toString().contains("Bond 2035: the coupon of 2026-02-1"), values.get("messages").toString());

        // The money is received one day later
        book("Coupon", "2026-02-17,,coupon,B10,,,,25,3");
        values = value(1, "2026-12-21", "Coupon", EUROPE);
        assertEquals(12.4, (double) values.get("total"), 1e-9);
        assertEquals(List.of("Cash"), values.get("names"));
        assertEquals(List.of(), values.get("messages"));
    }

    /** Between the trade and the settlement date, the coupon is neither in the price nor in the cash balance. */
    @Test
    public void testCouponBeforeSettlement() throws SQLException {
        portfolio("Settlement", null, BOOKINGS + "2026-01-05,2026-01-07,buy,B10,1000,95,20,,1\n");
        execute("INSERT INTO fimalib_data.tblSeriesValues (pkSeriesID,pkValueDate,pkVersion,fldValue,fldRecorded,fldStatus,fkRunID) VALUES "
                + "(1,'2026-02-11',1,95,'2026-02-11 18:00','final',1),(1,'2026-02-13',1,95,'2026-02-13 18:00','final',1)");
        try {
            // Settlement on 13 February, two days before the coupon
            double before = (double) value(1, "2026-02-11", "Settlement", EUROPE).get("total");
            assertEquals(-970 + 950 + 25 * 363 / 365.0, before, 1e-9);
            // Settlement on 17 February, two days after it
            Map<String, Object> values = value(1, "2026-02-13", "Settlement", EUROPE);
            assertEquals(25, first(values, "due"), 1e-9);
            assertEquals(-970 + 950 + 25 + 25 * 2 / 365.0, (double) values.get("total"), 1e-9);
            // It could not have been booked yet
            assertEquals(List.of(), values.get("messages"));
        }
        finally {
            execute("DELETE FROM fimalib_data.tblSeriesValues WHERE pkSeriesID = 1 AND pkValueDate < '2026-12-01'");
        }
    }

    @Test
    public void testPortfolioWithShare() throws SQLException {
        portfolio("Share", null, BOOKINGS + "2026-01-05,2026-01-07,buy,SHARE,10,400,,,1\n");
        // Split 1:4 on the 8th, dividend of 2 on the 12th
        Map<String, Object> values = value(1, "2026-01-07", "Share", "");
        assertEquals(4040, first(values, "values"), 1e-9);
        assertEquals(List.of(), values.get("messages"));
        values = value(1, "2026-01-12", "Share", "");
        assertEquals(40, first(values, "quantities"), 1e-9);
        assertEquals(80, first(values, "due"), 1e-9);
        assertEquals(400, (double) values.get("total"), 1e-9);
        assertEquals(2, ((List<?>) values.get("messages")).size());

        book("Share", "2026-01-08,,split,SHARE,30,,,,2\n2026-01-12,2026-01-14,dividend,SHARE,,,,80,3\n");
        values = value(1, "2026-01-12", "Share", "");
        assertEquals(400, (double) values.get("total"), 1e-9);
        assertEquals(List.of(40.0, -3920.0), values.get("quantities"));
        assertEquals(List.of(), values.get("messages"));
    }

    @Test
    public void testPortfolioWithFuture() throws SQLException {
        execute("INSERT INTO fimalib_static.tblInstruments (pkInstrumentID,fkInstrumentTypeID,fldDescription,fldOrigin,fldStatus) VALUES "
                + "(900,25,'Bund future','local','active')");
        execute("INSERT INTO fimalib_static.tblInstrumentCodes (fkInstrumentID,fkInstrumentCodeTypeID,fldCode) VALUES (900,1,'FGBL')");
        execute("INSERT INTO fimalib_static.tblContracts (pkfkInstrumentID,fldContractKind,fkCurrencyID,fldEndDate,fldMultiplier) VALUES "
                + "(900,'future',2,'2026-12-22',1000)");
        execute("INSERT INTO fimalib_data.tblSeries (pkSeriesID,fkInstrumentID,fldSeriesName,fkDataSourceID,fldPriceType,fldQuotation,fldMeasure,"
                + "fldFrequency,fldUnit,fkCurrencyID) VALUES (900,900,'Future',1,'reference','perUnit','close','daily','perUnit',2)");
        execute("INSERT INTO fimalib_data.tblSeriesValues (pkSeriesID,pkValueDate,pkVersion,fldValue,fldRecorded,fldStatus,fkRunID) VALUES "
                + "(900,'2026-12-21',1,131,'2026-12-21 18:00','final',1)");

        portfolio("Future", null, BOOKINGS + "2026-12-01,,buy,FGBL,3,130,,,1\n2026-12-02,,sell,FGBL,1,130.4,,,2\n");
        // 2 x 1000 + 400
        Map<String, Object> values = value(1, "2026-12-21", "Future", "");
        assertEquals(2400, (double) values.get("total"), 1e-9);
        assertEquals(List.of(2.0, 0.0), values.get("quantities"));
        // Booked margins only move the profit to the cash account
        book("Future", "2026-12-02,,margin,FGBL,,,,900,3");
        values = value(1, "2026-12-21", "Future", "");
        assertEquals(1500, first(values, "values"), 1e-9);
        assertEquals(2400, (double) values.get("total"), 1e-9);

        assertFails("The future expired on 2026-12-22", () -> value(1, "2026-12-23", "Future", ""));
        book("Future", "2026-12-22,,sell,FGBL,2,131.5,,,4\n");
        values = value(1, "2026-12-23", "Future", "");
        assertEquals(List.of(0.0, 900.0), values.get("quantities"));
        assertEquals(3400, (double) values.get("total"), 1e-9);
        book("Future", "2026-12-23,,margin,FGBL,,,,2500,5");
        assertEquals(List.of("Cash"), value(1, "2026-12-23", "Future", "").get("names"));
    }

    /** The values of testSwapValuesLikeQuantLib. */
    @Test
    public void testPortfolioWithSwaps() throws SQLException {
        portfolio("Swaps", null, """
                name,kind,convention,start,end,rate,spread,payfixed
                Payer,swap,EUR_EURIBOR_6M,2024-03-15,2033-03-15,0.025,0.001,true
                Forward,fra,EUR_EURIBOR_6M,2027-09-28,,0.02,,true
                Note,floater,EUR_EURIBOR_6M,2024-03-15,2033-03-15,,0.001,
                """, BOOKINGS + """
                2026-10-01,,buy,Payer,10000000,,,,1
                2026-10-01,,buy,Forward,10000000,,,,2
                2026-10-01,2026-10-05,buy,Note,1000,99,1,,3
                """);
        String fixing = "fixingRates='[`Euribor 6M`]' fixingDates='[date(`2026-09-11`)]' fixings='[0.0207]' floaterSpread='0.004'";
        Map<String, Object> values = value(1, "2026-12-23", "Swaps", CURVES + fixing);
        assertEquals(List.of("Payer", "Forward", "Note", "Cash"), values.get("names"));
        assertEquals(List.of(), values.get("messages"));
        List<?> found = (List<?>) values.get("values");
        assertEquals(-13638.693178681191, (double) found.get(0), 0.01);
        assertEquals(11300.395367688445, (double) found.get(1), 0.01);
        assertEquals(989.1939241447969 + 6.268888888888888, (double) found.get(2), 1e-7);
        assertEquals(98.91939241447969, (double) ((List<?>) values.get("prices")).get(2), 1e-8);

        ScriptException ex = assertThrows(ScriptException.class, () -> value(1, "2026-12-23", "Swaps", ""));
        assertTrue(ex.getMessage().contains("Payer: A discountCurve is needed; Forward: A discountCurve is needed; Note: "), ex.getMessage());
        assertFails("needs a forward curve", () -> value(1, "2026-12-23", "Swaps", "discountCurve='estr'"));
        assertFails("No fixing of Euribor 6M for 2026-09-11", () -> value(1, "2026-12-23", "Swaps", CURVES));
    }

    @Test
    public void testSwapPaymentsThatAreNotBooked() throws SQLException {
        portfolio("Payments", null, """
                name,kind,convention,start,end,rate,spread,payfixed
                Payer,swap,EUR_EURIBOR_6M,2024-03-15,2033-03-15,0.025,0.001,true
                Started,fra,EUR_EURIBOR_6M,2026-12-15,,0.02,,false
                """, BOOKINGS + "2026-06-01,,buy,Payer,10000000,,,,1\n2026-06-01,,buy,Started,10000000,,,,2\n");
        String fixings = "fixingRates='[`Euribor 6M`, `Euribor 6M`, `Euribor 6M`]' "
                + "fixingDates='[date(`2026-03-12`), date(`2026-09-11`), date(`2026-12-11`)]' fixings='[0.02, 0.0207, 0.0213]'";
        Map<String, Object> values = value(1, "2026-12-23", "Payments", CURVES + fixings);
        List<?> due = (List<?>) values.get("due");
        // Floating interest from 16 March to 15 September
        assertEquals(1e7 * 0.021 * 183 / 360, (double) due.get(0), 1e-6);
        assertEquals(1e7 * 0.021 * 183 / 360 - 13638.693178681191, first(values, "values"), 0.01);
        double fraction = 182 / 360.0;
        assertEquals(-1e7 * 0.0013 * fraction / (1 + 0.0213 * fraction), (double) due.get(1), 1e-6);
        assertEquals(2, ((List<?>) values.get("messages")).size());

        // Without the old fixing the value is incomplete, and says so
        values = value(1, "2026-12-23", "Payments", CURVES + "fixingRates='[`Euribor 6M`, `Euribor 6M`]' "
                + "fixingDates='[date(`2026-09-11`), date(`2026-12-11`)]' fixings='[0.0207, 0.0213]'");
        assertEquals(-13638.693178681191, first(values, "values"), 0.01);
        assertTrue(values.get("messages").toString().contains("the payment of 2026-09-15 is not booked and NOT included"), values.get("messages").toString());

        book("Payments", "2026-09-15,,interest,Payer,,,,106750,3\n2026-12-15,,interest,Started,,,,-6500,4\n");
        values = value(1, "2026-12-23", "Payments", CURVES + fixings);
        assertEquals(List.of("Payer", "Cash"), values.get("names"));
        assertEquals(List.of(), values.get("messages"));
    }

    @Test
    public void testPortfolioInTwoCurrencies() throws SQLException {
        portfolio("Currencies", null, BOOKINGS + "2026-12-01,,deposit,EUR,,,,100,1\n2026-12-01,,deposit,USD,,,,100,2\n");
        Map<String, Object> values = value(1, "2026-12-21", "Currencies", "exchangeCurrencies='[`USD`]' exchangeRates='[0.8]'");
        assertEquals(List.of("EUR", "USD"), values.get("currencies"));
        assertEquals(List.of(100.0, 80.0), values.get("baseValues"));
        assertEquals(180, (double) values.get("total"), 1e-9);
        assertFails("No exchange rate from USD to EUR", () -> value(1, "2026-12-21", "Currencies", ""));
        assertFails("greater than 0", () -> value(1, "2026-12-21", "Currencies", "exchangeCurrencies='[`USD`]' exchangeRates='[0]'"));
        assertFails("needs no exchange rate", () -> value(1, "2026-12-21", "Currencies", "exchangeCurrencies='[`EUR`]' exchangeRates='[1]'"));
    }

    @Test
    public void testPortfolioExample() throws IOException, SQLException {
        Path files = Path.of("../fimalib-portfolio/examples");
        portfolio("Example", null, Files.readString(files.resolve("contracts.csv")), Files.readString(files.resolve("bookings.csv")));
        Map<String, Object> values = ScriptEngine.builder().add(new MarketDataBlock(database, 1)).build()
                .compile(Files.readAllBytes(Path.of("examples/portfolio-value.xml")))
                .run(Map.of("portfolioName", "Example")).values();
        assertEquals(500000 - 13638.693178681191, (double) values.get("total"), 0.01);
        assertEquals(List.of("Payer 2033", "Cash"), values.get("name"));
        assertEquals(List.of(), values.get("messages"));
    }

    private static final String OPTIONS = "name,kind,convention,start,end,payfixed,underlying,type,style,premium,strike,expiry,multiplier\n";

    @Test
    public void testPortfolioWithShareOptions() throws SQLException {
        portfolio("Share options", null, OPTIONS + """
                Put,option,,,,,SHARE,put,american,,110,2026-06-19,10
                Call,option,,,,,INDEX,call,european,,50,2026-06-19,5
                """, BOOKINGS + "2026-01-09,,buy,Put,3,6,,,1\n2026-01-09,,sell,Call,2,3,,,2\n");
        execute("INSERT INTO fimalib_data.tblCurveSnapshots (pkSnapshotID,fkCurveID,fldCurveDate,fkDataSourceID,fldVersion,fldRecorded,fkRunID) VALUES "
                + "('00000000-0000-7000-8000-000000000099',22,'2026-01-12',1,1,'2026-01-12 18:00',1)");
        execute("INSERT INTO fimalib_data.tblCurvePoints (pkfkSnapshotID,pkPointKind,pkTerm,pkSecondAxis,fldTenor,fldValue) VALUES "
                + "('00000000-0000-7000-8000-000000000099','zero',1,0,'1Y',0.03)");
        try {
            String vols = "discountCurve='22' volatilityOf='[`Put`, `Call`]' volatilities='[0.3, 0.2]' ";
            Map<String, Object> values = value(1, "2026-01-12", "Share options", vols + "dividendInstruments='[30]' "
                    + "dividendDates='[date(`2026-05-12`)]' dividends='[2.0]' yieldInstruments='[31]' dividendYields='[0.01]'");
            List<?> single = (List<?>) run(1, "2026-01-12", null, "<variable name='a' type='double' value='0'/><variable name='b' type='double' value='0'/>"
                    + "<variable name='c' type='double' value='0'/><variable name='e' type='double' value='0'/>"
                    + "<optionValue type='`put`' style='`american`' spot='108.0' strike='110.0' expiry='date(`2026-06-19`)' volatility='0.3' curve='22' "
                    + "dividendDates='[date(`2026-05-12`)]' dividends='[2.0]' into='a' delta='b'/>"
                    + "<optionValue type='`call`' style='`european`' spot='52.4' strike='50.0' expiry='date(`2026-06-19`)' volatility='0.2' curve='22' "
                    + "dividendYield='0.01' into='c' vega='e'/><out name='all' value='[a, b, c, e]'/>").get("all");
            assertEquals(List.of("Put", "Call", "Cash"), values.get("names"));
            assertEquals(List.of("option", "option", "cash"), values.get("kinds"));
            assertEquals(30 * (double) single.get(0), first(values, "values"), 1e-9);
            assertEquals(30 * (double) single.get(1), first(values, "deltas"), 1e-9);
            assertEquals(-10 * (double) single.get(2), (double) ((List<?>) values.get("values")).get(1), 1e-9);
            assertEquals(-10 * (double) single.get(3), (double) ((List<?>) values.get("vegas")).get(1), 1e-9);
            // -180 + 30
            assertEquals(30 * (double) single.get(0) - 10 * (double) single.get(2) - 150, (double) values.get("total"), 1e-9);
            assertEquals(List.of(), values.get("messages"));

            assertEquals(2, ((List<?>) value(1, "2026-01-12", "Share options", vols).get("messages")).size());
            assertFails("Put: Its volatility is missing; Call: Its volatility is missing", () -> value(1, "2026-01-12", "Share options", "discountCurve='22'"));
            assertFails("Put: A discountCurve or one of the optionCurves in EUR is needed", () -> value(1, "2026-01-12", "Share options",
                    "volatilityOf='[`Put`, `Call`]' volatilities='[0.3, 0.2]'"));
            assertFails("must be lognormal", () -> value(1, "2026-01-12", "Share options", vols + "volatilityTypes='[`normal`, `normal`]'"));
            // The split on 8 January changed the terms of older options
            portfolio("Old option", null, OPTIONS + "Put,option,,,,,SHARE,put,american,,440,2026-06-19,10\n",
                    BOOKINGS + "2026-01-07,,buy,Put,3,6,,,1\n");
            assertFails("The share was split on 2026-01-08", () -> value(1, "2026-01-12", "Old option",
                    "discountCurve='22' volatilityOf='[`Put`]' volatilities='[0.3]'"));
        }
        finally {
            execute("DELETE FROM fimalib_data.tblCurvePoints WHERE pkfkSnapshotID = '00000000-0000-7000-8000-000000000099'");
            execute("DELETE FROM fimalib_data.tblCurveSnapshots WHERE pkSnapshotID = '00000000-0000-7000-8000-000000000099'");
        }
    }

    @Test
    public void testPortfolioWithFutureOptions() throws SQLException {
        execute("INSERT INTO fimalib_static.tblInstruments (pkInstrumentID,fkInstrumentTypeID,fldDescription,fldOrigin,fldStatus) VALUES "
                + "(890,25,'Bund future March','local','active')");
        execute("INSERT INTO fimalib_static.tblInstrumentCodes (fkInstrumentID,fkInstrumentCodeTypeID,fldCode) VALUES (890,1,'FGBLH7')");
        execute("INSERT INTO fimalib_static.tblContracts (pkfkInstrumentID,fldContractKind,fkCurrencyID,fldEndDate,fldMultiplier) VALUES "
                + "(890,'future',2,'2027-03-08',1000)");
        execute("INSERT INTO fimalib_data.tblSeries (pkSeriesID,fkInstrumentID,fldSeriesName,fkDataSourceID,fldPriceType,fldQuotation,fldMeasure,"
                + "fldFrequency,fldUnit,fkCurrencyID) VALUES (890,890,'Future',1,'reference','perUnit','close','daily','perUnit',2)");
        execute("INSERT INTO fimalib_data.tblSeriesValues (pkSeriesID,pkValueDate,pkVersion,fldValue,fldRecorded,fldStatus,fkRunID) VALUES "
                + "(890,'2026-12-23',1,128.5,'2026-12-23 18:00','final',1),(890,'2027-02-22',1,130,'2026-12-23 18:00','final',1)");

        portfolio("Future options", null, OPTIONS + """
                Margined,option,,,,,FGBLH7,call,american,margined,129,2027-02-19,
                Upfront,option,,,,,FGBLH7,call,european,upfront,129,2027-02-19,
                """, BOOKINGS + "2026-12-01,,buy,Margined,2,0.9,,,1\n2026-12-01,,buy,Upfront,1,0.9,,,2\n2026-12-02,,margin,Margined,,,,100,3\n");
        String vols = CURVES + "volatilityOf='[`Margined`, `Upfront`]' volatilities='[0.06, 0.06]'";
        String command = "<futureOptionValue type='`call`' style='`european`' premium='`%s`' %s futurePrice='128.5' strike='129.0' "
                + "expiry='date(`2027-02-19`)' volatility='0.06' into='%s'/>";
        List<?> single = swaps(command.formatted("margined", "", "x") + command.formatted("upfront", "curve='estr'", "y"));
        Map<String, Object> values = value(1, "2026-12-23", "Future options", vols);
        assertEquals((double) single.get(0), first(values, "prices"), 1e-12);
        // Profit since the purchase without the margin of 100 that is already in the cash balance
        assertEquals(2000 * ((double) single.get(0) - 0.9) - 100, first(values, "values"), 1e-8);
        assertEquals(1000 * (double) single.get(1), (double) ((List<?>) values.get("values")).get(1), 1e-8);
        assertTrue(first(values, "deltas") > 0 && first(values, "deltas") < 2000);

        assertFails("Margined: The option expired on 2027-02-19, book its exercise or expiry", () -> value(1, "2027-02-22", "Future options", ""));
        // The future is delivered at the strike: 1 point of profit for each of the two contracts, minus the premium
        book("Future options", "2027-02-19,,exercise,Margined,-2,,,,4\n2027-02-19,,buy,FGBLH7,2,129,,,5\n2027-02-19,,expiry,Upfront,-1,,,,6\n");
        values = value(1, "2027-02-22", "Future options", "");
        assertEquals(2000 * (130 - 129 - 0.9) - 900, (double) values.get("total"), 1e-8);
        book("Future options", "2027-02-19,,margin,Margined,,,,-1900,7\n");
        values = value(1, "2027-02-22", "Future options", "");
        assertEquals(List.of("Bund future March", "Cash"), values.get("names"));
        assertEquals(2000 * (130 - 129 - 0.9) - 900, (double) values.get("total"), 1e-8);
    }

    @Test
    public void testPortfolioWithRateOptions() throws SQLException {
        portfolio("Rate options", null, OPTIONS + """
                Cap,cap,EUR_EURIBOR_6M,2027-06-28,2031-12-28,,,,,,0.03,,
                Floor,floor,EUR_EURIBOR_6M,2026-03-16,2028-03-15,,,,,,0.022,,
                Swaption,swaption,EUR_EURIBOR_6M,,2032-12-28,true,,,,,0.0275,2027-12-23,
                """, BOOKINGS + "2026-06-01,,buy,Cap,10000000,,,0,1\n2026-06-01,,sell,Floor,10000000,,,0,2\n2026-06-01,,buy,Swaption,10000000,,,0,3\n");
        String both = "volatility='0.0075' volatilityType='`normal`' notional='1e7' discountCurve='estr' forwardCurve='euribor' ";
        String fixed = "fixingDates='[date(`2026-03-12`), date(`2026-09-11`)]' fixings='[0.02, 0.0207]' ";
        double cap = (double) swaps("<capValue convention='`EUR_EURIBOR_6M`' type='`cap`' start='date(`2027-06-28`)' end='date(`2031-12-28`)' strike='0.03' "
                + both + "into='x'/>").get(0);
        List<?> floor = swaps("<capValue convention='`EUR_EURIBOR_6M`' type='`floor`' start='date(`2026-03-16`)' end='date(`2028-03-15`)' strike='0.022' "
                + both + fixed + "into='x' delta='y'/>");
        double swaption = (double) swaps("<swaptionValue convention='`EUR_EURIBOR_6M`' expiry='date(`2027-12-23`)' end='date(`2032-12-28`)' strike='0.0275' "
                + "payFixed='true' " + both + "into='x'/>").get(0);

        String names = "volatilityOf='[`Cap`, `Floor`, `Swaption`]' volatilities='[0.0075, 0.0075, 0.0075]' ";
        String attributes = CURVES + names + "volatilityTypes='[`normal`, `normal`, `normal`]' fixingRates='[`Euribor 6M`, `Euribor 6M`]' " + fixed;
        Map<String, Object> values = value(1, "2026-12-23", "Rate options", attributes);
        List<?> found = (List<?>) values.get("values");
        // The first period of the sold floor is over: it cost 0.2 % for 183 days
        double paid = -1e7 * 0.002 * 183 / 360;
        assertEquals(paid, (double) ((List<?>) values.get("due")).get(1), 1e-6);
        assertEquals(cap, (double) found.get(0), 1e-6);
        assertEquals(paid - (double) floor.get(0), (double) found.get(1), 1e-6);
        assertEquals(-(double) floor.get(1), (double) ((List<?>) values.get("deltas")).get(1), 1e-3);
        assertEquals(swaption, (double) found.get(2), 1e-6);
        assertEquals(1, ((List<?>) values.get("messages")).size());

        book("Rate options", "2026-09-15,,interest,Floor,,,,-10166.67,4\n");
        values = value(1, "2026-12-23", "Rate options", attributes);
        assertEquals(List.of(), values.get("messages"));
        assertEquals(-(double) floor.get(0), (double) ((List<?>) values.get("values")).get(1), 1e-6);

        assertFails("The type of its volatility is missing", () -> value(1, "2026-12-23", "Rate options", CURVES + names));
        assertFails("Two volatilities of Cap", () -> value(1, "2026-12-23", "Rate options", CURVES + "volatilityOf='[`Cap`, `Cap`]' volatilities='[1.0, 1.0]'"));
        assertFails("Swaption: The option expired on 2027-12-23", () -> value(1, "2027-12-24", "Rate options", ""));
    }

    @Test
    public void testPortfolioOptionsExample() throws IOException, SQLException {
        Path files = Path.of("../fimalib-portfolio/examples");
        portfolio("Example of options", null, Files.readString(files.resolve("options.csv")), Files.readString(files.resolve("option-bookings.csv")));
        Map<String, Object> values = ScriptEngine.builder().add(new MarketDataBlock(database, 1)).build()
                .compile(Files.readAllBytes(Path.of("examples/portfolio-options.xml")))
                .run(Map.of("portfolioName", "Example of options")).values();
        assertEquals(List.of("Cap 2031", "Payer 1y5y", "Cash"), values.get("name"));
        List<?> found = (List<?>) values.get("value");
        assertTrue((double) found.get(0) > 0 && (double) found.get(1) < 0);
        assertEquals(455000.0, found.get(2));
        assertEquals(List.of(), values.get("messages"));
    }

    /** User 2 has no licence for the prices of the vendor. */
    @Test
    public void testAccessToPortfolio() throws SQLException {
        long id = portfolio("Private", null, "name,kind,convention,start,end,rate,payfixed\nSecret,swap,EUR_EURIBOR_6M,2024-03-15,2033-03-15,0.025,true\n",
                BOOKINGS + "2026-12-01,2026-12-03,buy,B10,1000,95,20,,1\n");
        String positions = "<variable name='p' type='int' value='0'/><variable name='c' type='string' value='``'/><variable name='n' type='string[]' value='[]'/>"
                + "<variable name='q' type='double[]' value='[]'/><portfolio name='`Private`' into='p' currency='c'/>"
                + "<positions of='%s' names='n' quantities='q'/><out name='n' value='n'/><out name='q' value='q'/><out name='c' value='c'/>";
        assertFails("No portfolio Private", () -> run(2, "2026-12-21", null, positions.formatted("p")));
        String byNumber = "<variable name='x' type='double' value='0'/><%s of='" + id + "' %s/>";
        assertFails("No portfolio " + id, () -> run(2, "2026-12-21", null, byNumber.formatted("positions", "")));
        assertFails("No portfolio " + id, () -> run(2, "2026-12-21", null, byNumber.formatted("portfolioValue", "into='x'")));
        // Portfolios and contracts cannot be found as instruments, not even by the owner
        for (String name : List.of("Private", "Portfolio", "Secret", "Swap")) {
            assertFails("No instrument", () -> run(1, "2026-12-21", null, "<variable name='i' type='int' value='0'/><instrument name='`" + name + "`' into='i'/>"));
        }

        new PortfolioStore(connection, 1).grant(id, new Grant(false, 2, false));
        Map<String, Object> values = run(2, "2026-12-21", null, positions.formatted("p"));
        assertEquals(List.of("Bond 2035"), values.get("n"));
        assertEquals(List.of(1000.0), values.get("q"));
        assertEquals("EUR", values.get("c"));
        assertEquals(95.2, first(value(1, "2026-12-21", "Private", "source='`Vendor`'"), "prices"));
        assertFails("Bond 2035: ", () -> value(2, "2026-12-21", "Private", "source='`Vendor`'"));
        assertEquals(95.5, first(value(2, "2026-12-21", "Private", EUROPE), "prices"));

        assertFails("No portfolio Private", () -> run(3, "2026-12-21", null, positions.formatted("p")));
        // Nothing was recorded at that time
        assertEquals(List.of(), run(1, "2026-12-21", "2020-01-01T00:00:00Z", positions.formatted("p")).get("n"));
    }

    // ---- Futures ----

    @Test
    public void testFutures() throws Exception {
        LocalDate delivery = LocalDate.of(2027, 3, 10);
        LocalDate settlement = LocalDate.of(2026, 12, 28);
        BondFuture future = new BondFuture(delivery, 0.06, ConversionFactorMethod.EUREX_ANNUAL);
        List<DeliverableBond> bonds = List.of(
                new DeliverableBond(new FixedRateBond(Currency.getInstance("EUR"), LocalDate.of(2025, 2, 15), LocalDate.of(2035, 2, 15), 0.025, 1, new DAct_Act_ICMA()), 95.5),
                new DeliverableBond(new FixedRateBond(Currency.getInstance("EUR"), LocalDate.of(2025, 2, 15), LocalDate.of(2031, 2, 15), 0.03, 1, new DAct_Act_ICMA()), 99));
        String factor = "<conversionFactor of='10' delivery='date(`2027-03-10`)' method='`%s`' into='x'/>";
        assertEquals(future.getConversionFactor(bonds.get(0).bond()), (double) swaps(factor.formatted("eurex")).get(0), EPSILON);
        assertFails("method must be eurex", () -> swaps(factor.formatted("other")));

        String command = "<variable name='i' type='int' value='0'/><variable name='f' type='double' value='0'/><variable name='r' type='double' value='0'/>"
                + "<variable name='g' type='double' value='0'/><cheapestToDeliver bonds='[10, 14]' prices='[95.5, 99]' delivery='date(`2027-03-10`)' "
                + "method='`eurex`' into='i' factor='f' %s/><out name='i' value='i'/><out name='v' value='[f, r, g]'/>";
        DeliverableBond cheapest = future.getCheapestToDeliver(bonds, settlement, 121);
        Map<String, Object> values = run(1, "2026-12-23", null, command.formatted("futurePrice='121' impliedRepo='r' grossBasis='g'"));
        assertEquals(cheapest == bonds.get(0) ? 10L : 14L, values.get("i"));
        assertPrices(List.of(future.getConversionFactor(cheapest.bond()), future.getImpliedRepoRate(cheapest, settlement, 121),
                future.getGrossBasis(cheapest, 121)), (List<?>) values.get("v"));

        double fair = future.getFairPrice(bonds, settlement, 0.02);
        values = run(1, "2026-12-23", null, command.formatted("repoRate='0.02' fairPrice='g'"));
        assertEquals(fair, (double) ((List<?>) values.get("v")).get(2), EPSILON);
        assertEquals(future.getCheapestToDeliver(bonds, settlement, fair) == bonds.get(0) ? 10L : 14L, values.get("i"));
        for (int id : new int[] {11, 942}) { // a bill and an inflation linked bond
            assertFails("has no fixed coupons", () -> swaps("<conversionFactor of='" + id
                    + "' delivery='date(`2027-03-10`)' method='`eurex`' into='x'/>"));
        }
    }

    @Test
    public void testSwapExample() throws IOException {
        Map<String, Object> values = ScriptEngine.builder().add(new MarketDataBlock(database, 1)).build()
                .compile(Files.readAllBytes(Path.of("examples/swap-values.xml"))).run().values();
        assertEquals(-13638.69, (double) values.get("swapValue"), 0.011);
        assertEquals(2.479, (double) values.get("swapParRate"), 1e-9);
        assertEquals(98.9194, (double) values.get("floaterPrice"), 1e-9);
    }

    @Test
    public void testFutureExample() throws IOException, SQLException {
        execute("UPDATE fimalib_data.tblSeries SET fldFrequency = 'monthly' WHERE pkSeriesID = 2");
        try {
            Map<String, Object> values = ScriptEngine.builder().add(new MarketDataBlock(database, 1)).build()
                    .compile(Files.readAllBytes(Path.of("examples/bund-future.xml")))
                    .run(Map.of("tradeDate", LocalDate.of(2026, 12, 21), "delivery", LocalDate.of(2027, 3, 10), "futurePrice", 123.0,
                            "yearsFrom", 3.0)).values();
            assertEquals("Bond 2035", values.get("cheapest"));
            assertEquals(1L, values.get("bonds"));
            assertEquals(1L, values.get("withoutPrice"));
        }
        finally {
            execute("UPDATE fimalib_data.tblSeries SET fldFrequency = 'daily' WHERE pkSeriesID = 2");
        }
    }

    // ---- Shares ----

    /** 103 * 108 / (108 + 2) is the price before the dividend. */
    @Test
    public void testAdjustedQuotes() {
        assertPrices(List.of(100.0, 102.0, 101.0, 105.0, 103.0, 108.0), adjusted(30, "returns='`price`'"));
        double dividend = 108.0 / 110;
        assertPrices(List.of(100 * dividend, 102 * dividend, 101 * dividend, 105 * dividend, 103 * dividend, 108.0), adjusted(30, ""));
        // Actions after the last or on the first day have no effect
        assertPrices(List.of(400.0, 408.0, 404.0), adjusted(30, "to='date(`2026-01-07`)'"));
        assertPrices(List.of(105.0, 103.0), adjusted(30, "from='date(`2026-01-08`)' to='date(`2026-01-09`)'"));
        assertPrices(List.of(50.0, 50.5, 50.2, 51.5, 51.0, 52.4), adjusted(31, ""));
        assertPrices(List.of(), adjusted(30, "to='date(`2026-01-01`)'"));

        // Splits of one source only, by default of the first one in the ranking
        assertPrices(List.of(100.0, 102.0, 101.0, 105.0, 103.0, 108.0), adjusted(32, ""));
        assertPrices(List.of(200.0, 204.0, 202.0, 105.0, 103.0, 108.0), adjusted(32, "eventSource='`Vendor`'"));
        assertFails("has no dividends and splits from Unknown", () -> adjusted(32, "eventSource='`Unknown`'"));
        assertFails("different currencies", () -> adjusted(33, ""));
        assertEquals(6, adjusted(33, "returns='`price`'").size());
        assertFails("neither a share nor an equity index", () -> adjusted(10, ""));
        assertFails("neither a share nor an equity index", () -> adjusted(4, ""));
        assertFails("returns must be total or price", () -> adjusted(30, "returns='`net`'"));
        assertFails("has no time series close", () -> adjusted(30, "source='`Vendor`'"));
        // Shares need no quotation
        assertEquals(108.0, run(1, "2026-01-12", null, "<variable name='x' type='double' value='0'/>"
                + "<quote of='30' into='x'/><out name='x' value='x'/>").get("x"));
    }

    /** Historical shares with prices and dividends in percent of the nominal value. */
    @Test
    public void testSharesInPercentOfNominal() throws SQLException {
        execute("UPDATE fimalib_data.tblSeries SET fldQuotation = 'percentOfNominal' WHERE fkInstrumentID = 30 AND fldMeasure = 'close'");
        try {
            assertPrices(List.of(100.0, 102.0, 101.0, 105.0, 103.0, 108.0), adjusted(30, "returns='`price`'"));
            assertFails("has no time series close", () -> run(1, "2026-01-12", null, "<variable name='x' type='double' value='0'/>"
                    + "<quote of='30' into='x'/><out name='x' value='x'/>"));
            assertEquals(108.0, run(1, "2026-01-12", null, "<variable name='x' type='double' value='0'/>"
                    + "<quote of='30' quotation='`percentOfNominal`' into='x'/><out name='x' value='x'/>").get("x"));
            execute("""
                    INSERT INTO fimalib_static.tblInstrumentEvents (fkInstrumentID, fldEventType, fldEffective, fldValue, fldValueUnit, fkDataSourceID)
                    SELECT 30, 'dividend', '2026-01-08', 8, 'percentOfNominal', fkDataSourceID FROM fimalib_data.tblSeries
                    WHERE fkInstrumentID = 30 AND fldMeasure = 'close' LIMIT 1""");
            assertFails("cannot be reinvested", () -> adjusted(30, ""));
            assertPrices(List.of(100.0, 102.0, 101.0, 105.0, 103.0, 108.0), adjusted(30, "returns='`price`'"));
        }
        finally {
            execute("DELETE FROM fimalib_static.tblInstrumentEvents WHERE fkInstrumentID = 30 AND fldValueUnit = 'percentOfNominal'");
            execute("UPDATE fimalib_data.tblSeries SET fldQuotation = 'perUnit' WHERE fkInstrumentID = 30 AND fldMeasure = 'close'");
        }
    }

    /** The same numbers as in ReturnAnalysisTest. */
    @Test
    public void testShareStatistics() {
        String period = " from='date(`2026-01-01`)' returns='`price`' ";
        String variables = "<variable name='x' type='double' value='0'/><variable name='n' type='int' value='0'/>";
        String out = "<out name='x' value='x'/><out name='n' value='n'/>";
        Map<String, Object> values = run(1, "2026-01-12", null, variables + "<volatility of='30'" + period
                + "into='x' observations='n'/>" + out);
        assertEquals(0.4648522144996327, (double) values.get("x"), EPSILON);
        assertEquals(5L, values.get("n"));
        values = run(1, "2026-01-12", null, variables + "<correlation of='30' with='31'" + period
                + "into='x' observations='n'/>" + out);
        assertEquals(0.9945705678465577, (double) values.get("x"), EPSILON);
        assertEquals(5L, values.get("n"));

        values = run(1, "2026-01-12", null, "<variable name='v' type='double[]' value='[]'/>"
                + "<variable name='b' type='double' value='0'/><variable name='be' type='double' value='0'/>"
                + "<variable name='a' type='double' value='0'/><variable name='ae' type='double' value='0'/>"
                + "<variable name='r' type='double' value='0'/><beta of='30' market='31'" + period
                + "riskFree='0.02' into='b' error='be' alpha='a' alphaError='ae' rSquared='r'/><out name='v' value='[b, be, a, ae, r]'/>");
        assertPrices(List.of(1.7068659599229288, 0.10331806006772391, -0.09308698545572623, 0.4718977577669238,
                0.9891275553103354), (List<?>) values.get("v"));

        // The dividend raises the last return
        double total = (double) run(1, "2026-01-12", null, variables + "<volatility of='30' from='date(`2026-01-01`)' into='x'/>" + out).get("x");
        assertTrue(total > 0.4649, "" + total);
        assertEquals(0.4648522144996327 * Math.sqrt(250.0 / 252), (double) run(1, "2026-01-12", null, variables
                + "<volatility of='30'" + period + "periodsPerYear='250' into='x'/>" + out).get("x"), EPSILON);

        String volatility = variables + "<volatility of='30'" + period + "%s into='x'/>" + out;
        assertFails("At least 2 returns are needed, but there are only 0",
                () -> run(1, "2026-01-12", null, volatility.formatted("period='`weekly`'")));
        assertFails("period must be daily", () -> run(1, "2026-01-12", null, volatility.formatted("period='`yearly`'")));
        assertFails("no valid licence", () -> run(3, "2026-01-12", null, volatility.formatted("")));
    }

    /** Events without a licence make the prices wrong, so they must not be ignored. */
    @Test
    public void testLicenceOfEvents() throws SQLException {
        String command = "<variable name='x' type='double' value='0'/><volatility of='30' from='date(`2026-01-01`)' "
                + "to='date(`2026-01-12`)' into='x'/>";
        execute("UPDATE fimalib_static.tblInstrumentEvents SET fkDataSourceID = 2 WHERE fkInstrumentID = 30");
        try {
            assertEquals(List.of("Public", "Vendor"), sources(1, command).stream().map(SourceReference::name).toList());
            assertFails("no valid licence for: Vendor", () -> sources(2, command));
        }
        finally {
            execute("UPDATE fimalib_static.tblInstrumentEvents SET fkDataSourceID = 1 WHERE fkInstrumentID = 30");
        }
        assertEquals(List.of("Public"), sources(1, command).stream().map(SourceReference::name).toList());
    }

    @Test
    public void testShareExample() throws IOException {
        Script script = ScriptEngine.builder().add(new MarketDataBlock(database, 1)).build()
                .compile(Files.readAllBytes(Path.of("examples/share-statistics.xml")));
        Map<String, Object> values = script.run(Map.of("shareCode", "SHARE", "marketCode", "INDEX",
                "from", LocalDate.of(2026, 1, 1), "tradeDate", LocalDate.of(2026, 1, 12), "period", "daily")).values();
        assertEquals("SHARE", values.get("share"));
        assertEquals(5L, values.get("returns"));
        assertTrue((double) values.get("beta") > 1.7);
    }

    private static List<?> adjusted(long id, String attributes) {
        return (List<?>) run(1, "2026-01-12", null, "<variable name='ds' type='date[]' value='[]'/>"
                + "<variable name='vs' type='double[]' value='[]'/><adjustedQuotes of='" + id + "' "
                + (attributes.contains("from=") ? "" : "from='date(`2026-01-01`)' ") + attributes
                + " dates='ds' values='vs'/><out name='v' value='vs'/>").get("v");
    }

    private static void assertPrices(List<Double> expected, List<?> values) {
        assertEquals(expected.size(), values.size());
        for (int i = 0; i < expected.size(); i++) assertEquals(expected.get(i), (double) values.get(i), 1e-10);
    }

    @Test
    public void testForwardExample() throws IOException {
        Map<String, Object> values = ScriptEngine.builder().add(new MarketDataBlock(database, 1)).build()
                .compile(Files.readAllBytes(Path.of("examples/bund-forwards.xml")))
                .run(Map.of("tradeDate", LocalDate.of(2026, 12, 21), "curveName", "Zero curve")).values();
        List<?> zero = (List<?>) values.get("zeroUntilEnd");
        List<?> forward = (List<?>) values.get("forward");
        assertEquals(LongStream.rangeClosed(0, 14).boxed().toList(), values.get("startInYears"));
        assertEquals(zero.get(0), forward.get(0));

        // The forward rates compound to the zero rate
        double growth = 1;
        for (Object rate : forward) growth *= 1 + (double) rate / 100;
        assertEquals((double) zero.get(14), 100 * (Math.pow(growth, 1.0 / 15) - 1), 1.1e-3);
    }

    // ---- Helpers ----

    private static double quote(String tradeDate, String filter) {
        return quote(1, tradeDate, null, filter);
    }

    private static double quote(long user, String tradeDate, String knownAt, String filter) {
        return (double) run(user, tradeDate, knownAt, "<variable name='x' type='double' value='0'/>"
                + "<quote of='10' " + filter + " into='x'/><out name='x' value='x'/>").get("x");
    }

    private static double curve(String command) {
        return curve(1, "2026-12-21", null, command);
    }

    private static double curve(long user, String tradeDate, String knownAt, String command) {
        return (double) run(user, tradeDate, knownAt, "<variable name='x' type='double' value='0'/>"
                + "<" + command + " into='x'/><out name='x' value='x'/>").get("x");
    }

    private static List<?> bonds(long user, String tradeDate, String filter) {
        return (List<?>) run(user, tradeDate, null, "<variable name='b' type='int[]' value='[]'/><bonds " + filter
                + " into='b'/><out name='b' value='b'/>").get("b");
    }

    /**
     * Runs commands inside of marketdata. The trade date is also in the
     * variable d, and ` stands for the quotes of a string.
     */
    private static Map<String, Object> run(long user, String tradeDate, String knownAt, String commands) {
        return result(user, tradeDate, knownAt, commands).values();
    }

    private static List<SourceReference> sources(long user, String commands) {
        return result(user, "2026-12-21", null, commands).sources();
    }

    private static ScriptResult result(long user, String tradeDate, String knownAt, String commands) {
        String script = "<script xmlns='https://fimalib.org/ns/script/2'><variable name='d' type='date' value='date(`" + tradeDate
                + "`)'/><marketdata tradeDate='d'" + (knownAt == null ? "" : " knownAt='`" + knownAt + "`'") + ">" + commands
                + "</marketdata></script>";
        return ScriptEngine.builder().add(new MarketDataBlock(database, user)).build()
                .compile(script.replace("`", "&apos;")).run();
    }

    private static void assertFails(String message, Executable task) {
        ScriptException ex = assertThrows(ScriptException.class, task);
        assertTrue(ex.getMessage().contains(message), ex.getMessage());
    }
}
