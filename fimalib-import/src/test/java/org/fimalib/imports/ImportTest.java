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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

/**
 * Imports invented files into a real MariaDB server, see README.md of fimalib-db.
 * The tests build on each other, as the imports do.
 */
@EnabledIfEnvironmentVariable(named = "FIMALIB_TEST_DB_URL", matches = ".+")
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class ImportTest {

    private static final String LIST_HEADING = "WERTPAPIERART\tISIN \tKUPON\tLAUFZEIT AB\tFÄLLIGKEIT\t30.11.2026";
    private static final String AUCTION_HEADING = "Nr.\tTermin\t\tAnleihe1\tKupon\tLaufzeit\tLaufzeit-\tvolumen\tTyp2\t"
            + "Emissions-\tBietungen\tgebote\tohne Kurs\tlungs-\takzept.\tDurch-\tschnitts-\tpflege-\tCover-";
    private static final String PRICE_HEADING = "Kurse/Renditen börsennotierter Bundeswertpapiere vom ";

    private static Database database;
    private static Import imports;
    private static boolean installed;

    @BeforeAll
    static void install() throws Exception {
        Connection connection = DriverManager.getConnection(System.getenv("FIMALIB_TEST_DB_URL"));
        database = new Database(connection);
        assertEquals(0L, database.number(
                "SELECT count(*) FROM information_schema.schemata WHERE schema_name LIKE 'fimalib%'"),
                "The test server already has a FiMaLib database");
        installed = true;
        String script = script("schema-1.0.0.sql") + script("schema-1.1.0.sql") + script("schema-1.2.0.sql")
                + script("schema-1.3.0.sql") + script("schema-1.4.0.sql")
                + script("schema-1.5.0.sql") + script("schema-1.6.0.sql")
                + script("schema-1.7.0.sql") + script("schema-1.8.0.sql")
                + script("schema-1.9.0.sql") + script("schema-1.10.0.sql")
                + script("schema-1.11.0.sql") + script("schema-1.12.0.sql")
                + script("schema-1.13.0.sql") + script("schema-1.14.0.sql")
                + script("schema-1.15.0.sql") + script("schema-1.16.0.sql");
        try (Statement statement = connection.createStatement()) {
            for (String sql : script.replaceAll("(?m)^--.*$", "").split(";\\s*(\\n|$)")) {
                if (!sql.isBlank()) {
                    statement.execute(sql);
                }
            }
        }
        imports = new Import(database, null, null);
    }

    private static String script(String name) throws IOException {
        try (InputStream in = ImportTest.class.getResourceAsStream("/org/fimalib/db/" + name)) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    @AfterAll
    static void remove() throws SQLException {
        if (database == null) {
            return;
        }
        try (Database closing = database) {
            closing.rollback();
            if (installed) {
                closing.rows("SET FOREIGN_KEY_CHECKS = 0");
                for (String name : List.of("raw", "static", "data", "user")) {
                    closing.rows("DROP DATABASE IF EXISTS fimalib_" + name);
                }
            }
        }
    }

    @Test
    @Order(1)
    void germanListCreatesBonds() throws Exception {
        byte[] file = Files.workbook(List.of("Ausstehende Bundeswertpapiere", LIST_HEADING,
                "10-jährige inflationsindexierte Anleihen des Bundes\tDE0000000001\t0,500\t10.04.2014\t15.04.2030\t5",
                "\tZwischensumme\t \t \t \t5",
                "10-jährige Bundesanleihen\tDE0000000002\t2,500\t10.01.2025\t15.02.2035\t5",
                "\tDE0000000003\t6,250\t04.01.1988\t04.01.1998\t",
                "\tDE0000000004\t\t04.01.1988\t04.01.1998\t",
                "10-jährige Grüne Bundesanleihen\tDE0000000005\t0,000\t09.09.2020\t15.08.2030\t5",
                "Bundesschatzanweisungen\tDE0000000006\t2,000\t16.10.2025\t16.12.2027\t5",
                "Bundesschatzbriefe Typ A\tDE0000000007\t\t01.10.1993\t01.10.1999\t5",
                "Zinsstrips\tDE0000000008\t\t01.10.1993\t01.10.2029\t5"));
        assertEquals(Map.of("converted", 5, "failed", 1, "skipped", 5), imports.run(new BundList(), "list", file));
        assertEquals("Bund 2.5% 2035-02-15 | fixed 0.0250 1 ACT_ACT_ICMA EUR none", bond("DE0000000002"));
        assertEquals("Bund 6.25% 1998-01-04 | fixed 0.0625 1 30E_360 DEM none", bond("DE0000000003"));
        assertEquals("Green Bund 0% 2030-08-15 | fixed 0.0000 1 ACT_ACT_ICMA EUR green", bond("DE0000000005"));
        assertEquals("Bund ILB 0.5% 2030-04-15 | inflation 0.0050 1 ACT_ACT_ICMA EUR none", bond("DE0000000001"));

        assertEquals(Map.of("failed", 1, "skipped", 5, "unchanged", 5), imports.run(new BundList(), "list", file));
        assertEquals(1, count("fimalib_raw.tblRawDeliveries"));
    }

    @Test
    @Order(2)
    void contradictionsAreReported() throws Exception {
        byte[] file = Files.workbook(List.of(LIST_HEADING,
                "10-jährige Bundesanleihen\tDE0000000002\t2,600\t10.01.2025\t15.02.2035\t5"));
        assertEquals(Map.of("failed", 1, "skipped", 1), imports.run(new BundList(), "list", file));
        assertEquals("Coupon 0.026 contradicts the stored coupon 0.025", text(
                "SELECT fldMessage FROM fimalib_raw.tblRawResults ORDER BY pkfkRunID DESC, fldStatus LIMIT 1"));
    }

    @Test
    @Order(3)
    void changedFormatFailsAsAWhole() throws Exception {
        byte[] file = Files.workbook(List.of("Art\tKennung", "Bundesobligationen\tDE0000000009"));
        assertThrows(IOException.class, () -> imports.run(new BundList(), "list", file));
        assertEquals("failed", text("SELECT fldStatus FROM fimalib_data.tblRuns ORDER BY pkRunID DESC LIMIT 1"));
        assertEquals(2, database.number("SELECT count(*) FROM fimalib_raw.tblRawRecords r "
                + "LEFT JOIN fimalib_raw.tblRawResults x ON x.pkfkRawRecordID = r.pkRawRecordID "
                + "WHERE x.fldStatus IS NULL"), "the raw data is kept");
    }

    /** 5,000 million: 3,820.8 allotted, the rest retained. The bill is created from its auction. */
    @Test
    @Order(4)
    void germanAuctions() throws Exception {
        String bill = "2\t46027\tDE0000000010\tBubill\t\t46127\t12 M\t2000\tN\tM-A\t3590\t2510\t1080\t1400\t"
                + "99.46147\t99.46174\t1.988\t600\t2.6";
        byte[] file = Files.workbook(List.of(AUCTION_HEADING,
                "1\t46026\tDE0000000002\tBund\t0.025\t49355\t10 J\t5000\tA\tAuk\t5180\t3652\t1528\t3820.8\t"
                        + "98.18\t98.19\t3.22\t1179.2\t1.4",
                bill, "3\t46028\tDE0000000099\tBund\t0.01\t49355\t10 J\t1\tA\tAuk\t1\t1\t1\t1\t98\t98\t3\t0\t1"));
        assertEquals(Map.of("converted", 2, "failed", 1, "skipped", 1),
                imports.run(new BundAuctions(), "auctions", file));
        assertEquals("auction 2026-01-04 3820800000 98.19 0.0322, retained 2026-01-04 1179200000", text("""
                SELECT group_concat(concat_ws(' ', fldKind, fldTradeDate, round(fldAmount), round(fldPrice, 2),
                    round(fldYield, 4)) ORDER BY fldKind SEPARATOR ', ')
                FROM fimalib_static.tblIssuances JOIN fimalib_static.tblInstrumentCodes USING (fkInstrumentID)
                WHERE fldCode = 'DE0000000002'"""));
        assertEquals("Bubill 2026-04-15 | zero 0 ACT_360 EUR none", bond("DE0000000010"));

        // A corrected result replaces the old one.
        byte[] corrected = Files.workbook(List.of(AUCTION_HEADING, bill.replace("99.46174", "99.47")));
        assertEquals(Map.of("converted", 1, "skipped", 1),
                imports.run(new BundAuctions(), "auctions", corrected));
        assertEquals(4, count("fimalib_static.tblIssuances"));
    }

    @Test
    @Order(5)
    void bundesbankPrices() throws Exception {
        String line = "DE0000000002  2,500 DBR 2.5 02/15/35 TWIN  15.02.2035  8/1  35,00  95,180  3,18  96,755";
        String note = "DE0000000006  2,000 BKO 2 12/16/27  16.12.2027  1/2  21,00  98,717  3,10  100,657";
        assertEquals(Map.of("converted", 2, "skipped", 1), imports.run(new BundPrices(), "prices",
                Files.pdf(PRICE_HEADING + "01.10.2026", line, note)));
        assertEquals("95.180", price(1));
        assertEquals("2026-12-16", text("SELECT group_concat(fldFirstPayment) FROM fimalib_static.tblLegs"));
        String source = """
                SELECT group_concat(k.fldCode, ' ', d.fldSourceName, ' ', left(r.fldContent, 12))
                FROM fimalib_static.tblLegs l
                JOIN fimalib_static.tblInstrumentCodes k ON k.fkInstrumentID = l.pkfkInstrumentID
                JOIN fimalib_static.tblDataSources d ON d.pkDataSourceID = l.fkFirstPaymentSourceID
                JOIN fimalib_raw.tblRawRecords r ON r.pkRawRecordID = l.fkFirstPaymentRawRecordID""";
        String expected = "DE0000000006 Deutsche Bundesbank, prices of German government securities DE0000000006";
        assertEquals(expected, text(source));

        // An upgraded database knows the source, but not the raw record
        database.rows("UPDATE fimalib_static.tblLegs SET fkFirstPaymentRawRecordID = NULL");
        assertEquals(Map.of("converted", 1, "skipped", 1), imports.run(new BundPrices(), "prices",
                Files.pdf(PRICE_HEADING + "01.10.2026", note)));
        assertEquals(expected, text(source));

        // A correction is a new version, the same value is not.
        assertEquals(Map.of("converted", 1, "skipped", 1, "unchanged", 1), imports.run(new BundPrices(), "prices",
                Files.pdf(PRICE_HEADING + "01.10.2026", line.replace("95,180", "95,190"), note)));
        assertEquals("95.180", price(1));
        assertEquals("95.190", price(2));
    }

    @Test
    @Order(6)
    void treasuryAuctions() throws Exception {
        String note = auction("cusip", "000000AA1", "security_type", "Note", "dated_date", "2026-08-31",
                "first_int_payment_length", "Normal", "maturity_date", "2028-08-31", "int_rate", "4.500000",
                "int_payment_frequency", "Semi-Annual", "high_yield", "4.5120");
        String bill = auction("cusip", "000000AA2", "security_type", "Bill", "maturity_date", "2026-12-03",
                "investment_rate", "3.859000", "int_payment_frequency", "None");
        String floater = auction("cusip", "000000AA3", "security_type", "Note", "dated_date", "2026-07-31",
                "first_int_payment_length", "Long", "maturity_date", "2028-07-31", "spread", "0.0500",
                "int_payment_frequency", "Quarterly", "floating_rate", "Yes");
        String linker = auction("cusip", "000000AA4", "security_type", "Bond", "dated_date", "2026-08-15",
                "original_dated_date", "2026-02-15", "maturity_date", "2056-02-15", "int_rate", "2.375000",
                "int_payment_frequency", "Semi-Annual", "reopening", "Yes", "inflation_protected", "Yes",
                "ref_cpi_on_orig_dated_date", "324.088000", "high_yield", "2.9730");
        String open = auction("cusip", "000000AA5", "security_type", "Bill",
                "grand_total_par_awarded", "null");
        byte[] file = ("{\"data\":[" + String.join(",", note, bill, floater, linker, open)
                + "],\"meta\":{\"total-pages\":1}}").getBytes(StandardCharsets.UTF_8);
        assertEquals(1, TreasuryAuctions.pages(file));
        assertEquals(Map.of("converted", 4, "skipped", 1), imports.run(new TreasuryAuctions(), "us", file));
        assertEquals("US Treasury Note 4.5% 2028-08-31 | fixed 0.0450 2 ACT_ACT_ICMA USD none", bond("000000AA1"));
        assertEquals("US Treasury Bill 2026-12-03 | zero 0 ACT_360 USD none", bond("000000AA2"));
        assertEquals("US Treasury Floating Rate Note 2028-07-31 | floating 4 ACT_360 USD none", bond("000000AA3"));
        assertEquals("US Treasury Inflation-Protected Bond 2.375% 2056-02-15 | inflation 0.0238 2 ACT_ACT_ICMA USD none",
                bond("000000AA4"));
        assertEquals("2026-02-15 324.088", text("""
                SELECT concat(pkStartDate, ' ', round(fldIndexBase, 3)) FROM fimalib_static.tblLegPeriods
                JOIN fimalib_static.tblInstrumentCodes ON fkInstrumentID = pkfkInstrumentID
                WHERE fldCode = '000000AA4'"""));
        // The next payment day after the start, and the one after that for a long first period
        assertEquals("000000AA1 2027-02-28, 000000AA3 2027-01-31", text("""
                SELECT group_concat(fldCode, ' ', fldFirstPayment ORDER BY fldCode SEPARATOR ', ')
                FROM fimalib_static.tblLegs
                JOIN fimalib_static.tblInstrumentCodes ON fkInstrumentID = pkfkInstrumentID
                WHERE fldCode LIKE '000000AA%' AND fldFirstPayment IS NOT NULL"""));
        assertEquals(Map.of("unchanged", 4, "skipped", 1), imports.run(new TreasuryAuctions(), "us", file));
    }

    /** The file of the Bundesbank has a column for each parameter and one for its flags. */
    @Test
    @Order(7)
    void bundesbankCurve() throws Exception {
        String key = "BBSIS.D.I.ZST.%s.EUR.S1311.B.A604._Z.R.A.A._Z._Z.A";
        StringBuilder heading = new StringBuilder("\uFEFF\"\"");
        for (String code : List.of("B0", "B1", "B2", "B3", "T1", "T2")) {
            heading.append(',').append(key.formatted(code)).append(',').append(key.formatted(code)).append("_FLAGS");
        }
        String day = "2026-12-23,4.08091,,-1.33646,,20.20653,,-21.66024,,1.64526,,1.80444,";
        String file = String.join("\n", heading, "\"\",\"Title, with comma\",,,,,,,,,,,", "unit,,,,,,,,,,,,", day,
                "2026-12-24,4.0,,-1.0,,.,No value available,-2.0,,1.0,,2.0,",
                "2026-12-25,.,No value available,.,,.,,.,,.,,.,", "2026-12-28,4,,-1,,1,,-2,,1,,0,");
        assertEquals(Map.of("converted", 1, "failed", 2, "skipped", 4), curves(new BundCurve(), file));
        assertEquals("zero annual svensson EUR 2026-12-23 1 beta0=0.0408091 beta1=-0.0133646 beta2=0.2020653 "
                + "beta3=-0.2166024 tau1=1.64526 tau2=1.80444", curve(ReferenceData.CURVE_BUND));

        assertEquals(Map.of("unchanged", 1, "failed", 2, "skipped", 4), curves(new BundCurve(), file));
        // A correction of one parameter is a new version of the whole curve
        assertEquals(Map.of("converted", 1, "skipped", 1),
                curves(new BundCurve(), heading + "\n" + day.replace("4.08091", "4.08092")));
        assertEquals("zero annual svensson EUR 2026-12-23 2 beta0=0.0408092 beta1=-0.0133646 beta2=0.2020653 "
                + "beta3=-0.2166024 tau1=1.64526 tau2=1.80444", curve(ReferenceData.CURVE_BUND));
        assertThrows(IOException.class, () -> curves(new BundCurve(), file.replace("ZST.T2", "ZST.T3")));
    }

    /** The file of the ECB has a line for each parameter, and more digits than the database. */
    @Test
    @Order(8)
    void ecbCurves() throws Exception {
        StringBuilder file = new StringBuilder("KEY,FREQ,REF_AREA,CURRENCY,PROVIDER_FM,INSTRUMENT_FM,PROVIDER_FM_ID,"
                + "DATA_TYPE_FM,TIME_PERIOD,OBS_VALUE\n");
        for (String instrument : List.of("G_N_A", "G_N_C")) {
            for (String type : List.of("BETA0", "BETA1", "BETA2", "BETA3", "TAU1", "TAU2")) {
                file.append("YC.B,B,U2,EUR,4F,").append(instrument).append(",SV_C_YM,").append(type)
                        .append(",2026-12-23,1.123456789012345\n");
            }
        }
        String missing = file.toString().replaceFirst("YC.B,B,U2,EUR,4F,G_N_C.*\n", "");
        assertEquals(Map.of("converted", 2, "skipped", 1), curves(new EcbCurves(), file.toString()));
        assertEquals("zero continuous svensson EUR 2026-12-23 1 beta0=0.01123456789 beta1=0.01123456789 "
                + "beta2=0.01123456789 beta3=0.01123456789 tau1=1.123456789012 tau2=1.123456789012",
                curve(ReferenceData.CURVE_EURO_AAA));
        assertEquals(Map.of("unchanged", 1, "failed", 1, "skipped", 1), curves(new EcbCurves(), missing));
        assertThrows(IOException.class, () -> curves(new EcbCurves(), missing.replace("KEY,", "ID,")));
    }

    /** The terms differ between the years, and some have no value. */
    @Test
    @Order(9)
    void treasuryCurve() throws Exception {
        String file = "Date,\"1 Mo\",\"1.5 Month\",\"10 Yr\",\"30 Yr\"\n12/24/2026,4.35,4.44,5.04,\n12/25/2026,N/A,,,\n"
                + "2026-12-26,1,1,1,1\n";
        assertEquals(Map.of("converted", 1, "failed", 1, "skipped", 2), curves(new TreasuryCurve(), file));
        assertEquals("par semiannual linear USD 2026-12-24 1 1M/0.083333333333=0.0435 1.5M/0.125=0.0444 10Y/10=0.0504",
                curve(ReferenceData.CURVE_TREASURY));
        assertEquals(Map.of("unchanged", 1, "failed", 1, "skipped", 2), curves(new TreasuryCurve(), file));
        assertThrows(IOException.class, () -> curves(new TreasuryCurve(), file.replace("30 Yr", "30 Days")));
    }

    private static Map<String, Integer> curves(Source source, String file) throws Exception {
        return imports.run(source, "curve", file.getBytes(StandardCharsets.UTF_8));
    }

    /** Returns the definition and the latest state of a curve. */
    private static String curve(String name) throws SQLException {
        return text("""
                SELECT concat_ws(' ', c.fldCurveKind, c.fldCompounding, c.fldInterpolation, u.fldISOCode, s.fldCurveDate,
                    s.fldVersion,
                    (SELECT group_concat(pkParameter, '=', trim(TRAILING '0' FROM fldValue) ORDER BY pkParameter
                        SEPARATOR ' ') FROM fimalib_data.tblCurveParameters WHERE pkfkSnapshotID = s.pkSnapshotID),
                    (SELECT group_concat(fldTenor, '/', trim(TRAILING '.' FROM trim(TRAILING '0' FROM pkTerm)), '=',
                        trim(TRAILING '0' FROM fldValue) ORDER BY pkTerm SEPARATOR ' ')
                        FROM fimalib_data.tblCurvePoints WHERE pkfkSnapshotID = s.pkSnapshotID AND pkPointKind = c.fldCurveKind))
                FROM fimalib_static.tblInstruments i
                JOIN fimalib_static.tblCurves c ON c.pkfkInstrumentID = i.pkInstrumentID
                JOIN fimalib_static.tblCurrencies u ON u.pkfkInstrumentID = c.fkCurrencyID
                JOIN fimalib_data.tblCurveSnapshots s ON s.fkCurveID = i.pkInstrumentID
                WHERE i.fldDescription = ? ORDER BY s.fldCurveDate DESC, s.fldVersion DESC LIMIT 1""", name);
    }

    /** Bundesbank prices, ISIN and CUSIP must not be accessible without a decision of an administrator. */
    @Test
    @Order(10)
    void unclearSourcesAreNotAccessible() throws Exception {
        assertEquals("Bundesrepublik Deutschland - Finanzagentur GmbH, Deutsche Bundesbank, statistics, "
                + "European Central Bank, ECB Data Portal, Eurostat, U.S. Department of the Treasury, interest rate statistics, "
                + "U.S. Treasury Fiscal Data, World Bank, World Development Indicators", text("""
                SELECT group_concat(s.fldSourceName ORDER BY s.fldSourceName SEPARATOR ', ')
                FROM fimalib_static.tblDataSources s
                JOIN fimalib_static.tblLicenceSources x ON x.pkfkDataSourceID = s.pkDataSourceID
                JOIN fimalib_static.tblLicences l ON l.pkLicenceID = x.pkfkLicenceID
                WHERE l.fldAllGroups"""));
        assertEquals(0, count("fimalib_static.tblLicenceGroups"));
    }

    @Test
    @Order(11)
    void everyValueLeadsBackToItsRawRecord() throws Exception {
        assertEquals(0L, database.number("""
                SELECT (SELECT count(*) FROM fimalib_static.tblBonds WHERE fkRawRecordID IS NULL)
                    + (SELECT count(*) FROM fimalib_static.tblIssuances WHERE fkRawRecordID IS NULL)
                    + (SELECT count(*) FROM fimalib_data.tblSeriesValues v LEFT JOIN fimalib_raw.tblRawRecords r
                        ON r.pkRawRecordID = v.fkRawRecordID WHERE r.pkRawRecordID IS NULL)
                    + (SELECT count(*) FROM fimalib_data.tblCurveSnapshots WHERE fkRawRecordID IS NULL)"""));
        assertEquals("DE_BILL, DE_GOVT, US_BILL, US_GOVT", text("""
                SELECT group_concat(DISTINCT c.fldConventionCode ORDER BY c.fldConventionCode SEPARATOR ', ')
                FROM fimalib_static.tblBonds b
                JOIN fimalib_static.tblConventions c ON c.pkConventionID = b.fkConventionID"""));
        assertEquals(0L, database.number("SELECT count(*) FROM fimalib_static.tblBonds "
                + "WHERE fkConventionID IS NULL OR fldSettlementDays IS NOT NULL"));
        new ReferenceData(database); // a second start creates nothing
        assertEquals(15, count("fimalib_static.tblDataSources"));
        assertEquals(4, count("fimalib_static.tblCurves"));
        assertEquals(1, count("fimalib_user.tblUsers"));
    }

    /** Who provided a file decides who may approve it. */
    @Test
    @Order(20)
    void personIsRecorded() throws Exception {
        assertThrows(IllegalArgumentException.class, () -> new Import(database, null, 99L));
        // The technical account is not a person
        long technical = database.number("SELECT min(pkUserID) FROM fimalib_user.tblUsers");
        assertThrows(IllegalArgumentException.class, () -> new Import(database, null, technical));

        long person = database.insert("fimalib_user.tblUsers",
                Row.of("fldUserKind", "person").with("fldCreated", Import.now()));
        new Import(database, null, person).run(new Shares(), "own.csv",
                "code,name,currency,kind\nMINE,Mine,EUR,share\n".getBytes(StandardCharsets.UTF_8));
        assertEquals(person, database.number("SELECT fldUserID FROM fimalib_data.tblRuns ORDER BY pkRunID DESC LIMIT 1"));
    }

    /** Every accessible source needs what a user has to be told. Older installations are completed. */
    @Test
    @Order(12)
    void sourcesAreComplete() throws Exception {
        String incomplete = """
                SELECT count(*) FROM fimalib_static.tblDataSources s
                JOIN fimalib_static.tblLicenceSources x ON x.pkfkDataSourceID = s.pkDataSourceID
                JOIN fimalib_static.tblLicences l ON l.pkLicenceID = x.pkfkLicenceID
                WHERE s.fldSourceKind = 'public' AND (s.fldURL IS NULL OR s.fldTermsURL IS NULL
                    OR s.fldTermsChecked IS NULL OR l.fldAttribution IS NULL)""";
        assertEquals(13, count("fimalib_static.tblLicenceSources"));
        assertEquals(0L, database.number(incomplete));

        database.rows("UPDATE fimalib_static.tblDataSources SET fldTermsURL = if(fldSourceName LIKE 'Euro%', 'own', NULL)");
        new ReferenceData(database);
        assertEquals(0L, database.number(incomplete));
        assertEquals("own", text("SELECT fldTermsURL FROM fimalib_static.tblDataSources WHERE fldSourceName LIKE 'Euro%'"));
    }

    /** Files with a decimal point, and files of German programs with semicolons and a decimal comma. */
    @Test
    @Order(13)
    void ownShares() throws Exception {
        assertEquals(Map.of("converted", 3, "failed", 5, "skipped", 1), shares("""
                Code,Name,Currency,Kind
                ACME,Acme Corp.,USD,
                XS0000000017,Swiss share,CHF,share
                IDX,"Index, total return",EUR,index
                ACME,Again,USD,share
                XS0000000018,Wrong check digit,EUR,share
                PENCE,Quoted in pence,GBX,share
                ODD,Unknown kind,EUR,fund
                SHORT,Line,EUR"""));
        assertEquals("Acme Corp. 24 USD, Index, total return 12 EUR, Swiss share 24 CHF", text("""
                SELECT group_concat(concat_ws(' ', i.fldDescription, i.fkInstrumentTypeID, c.fldISOCode)
                    ORDER BY i.fldDescription SEPARATOR ', ')
                FROM (SELECT pkfkInstrumentID AS id, fkCurrencyID FROM fimalib_static.tblShares UNION ALL
                    SELECT pkfkInstrumentID, fkCurrencyID FROM fimalib_static.tblReferenceRates
                    WHERE fldRateKind = 'equityIndex') x
                JOIN fimalib_static.tblInstruments i ON i.pkInstrumentID = x.id
                JOIN fimalib_static.tblCurrencies c ON c.pkfkInstrumentID = x.fkCurrencyID"""));
        assertEquals(Map.of("converted", 1, "failed", 2, "skipped", 1, "unchanged", 1), shares("""
                code,name,currency,kind
                ACME,Acme Inc.,USD,share
                XS0000000017,Swiss share,EUR,share
                IDX,"Index, total return",EUR,share
                IDX,"Index, total return",EUR,index"""));
        assertEquals("Acme Inc.", text("SELECT fldDescription FROM fimalib_static.tblInstruments "
                + "JOIN fimalib_static.tblInstrumentCodes ON fkInstrumentID = pkInstrumentID WHERE fldCode = 'ACME'"));
    }

    @Test
    @Order(14)
    void ownSharePrices() throws Exception {
        assertEquals(Map.of("converted", 4, "failed", 6, "skipped", 1), shares("""
                date;code;close
                02.01.2026;ACME;1.234,50
                2026-01-05;ACME;1240
                06.01.2026;ACME;1250,25
                02.01.2026;IDX;20000,5
                02.01.2026;ACME;1300
                07.01.2026;ACME;1.250
                07.01.2026;ACME;12.50
                07.01.2026;ACME;0
                32.01.2026;ACME;1
                07.01.2026;NONE;1"""));
        String values = """
                SELECT group_concat(concat_ws(' ', v.pkValueDate, v.pkVersion, round(v.fldValue, 2), v.fldStatus)
                    ORDER BY v.pkValueDate, v.pkVersion SEPARATOR ', ')
                FROM fimalib_data.tblSeriesValues v JOIN fimalib_data.tblSeries s USING (pkSeriesID)
                JOIN fimalib_static.tblInstrumentCodes k USING (fkInstrumentID)
                WHERE k.fldCode = ? AND concat_ws(' ', s.fldMeasure, s.fldQuotation, s.fldUnit) = ?""";
        assertEquals("2026-01-02 1 1234.50 final, 2026-01-05 1 1240.00 final, 2026-01-06 1 1250.25 final",
                text(values, "ACME", "close perUnit perUnit"));
        assertEquals("2026-01-02 1 20000.50 final", text(values, "IDX", "indexLevel index"));

        // A correction, a withdrawn price and one that never existed
        assertEquals(Map.of("converted", 2, "skipped", 1, "unchanged", 1),
                shares("code,date,close\nACME,2026-01-05,1241\nACME,2026-01-06,\nACME,2026-01-07,"));
        assertEquals("2026-01-02 1 1234.50 final, 2026-01-05 1 1240.00 final, 2026-01-05 2 1241.00 final, "
                + "2026-01-06 1 1250.25 final, 2026-01-06 2 withdrawn", text(values, "ACME", "close perUnit perUnit"));
    }

    @Test
    @Order(15)
    void ownShareEvents() throws Exception {
        String events = """
                SELECT group_concat(concat_ws(' ', e.fldEffective, e.fldEventType, round(e.fldValue, 4), c.fldISOCode)
                    ORDER BY e.fldEffective, e.fldEventType SEPARATOR ', ')
                FROM fimalib_static.tblInstrumentEvents e
                LEFT JOIN fimalib_static.tblCurrencies c ON c.pkfkInstrumentID = e.fkCurrencyID""";
        assertEquals(Map.of("converted", 4, "failed", 6, "skipped", 1), shares("""
                code;date;event;value;currency
                ACME;04.05.2026;Dividend;1,25;
                ACME;04.05.2026;split;4;
                XS0000000017;05.05.2026;dividend;2;EUR
                ACME;06.05.2026;split;0,333333333333333;
                ACME;04.05.2026;dividend;0,5;
                ACME;07.05.2026;dividend;-1;
                ACME;07.05.2026;split;0;
                ACME;07.05.2026;bonus;1;
                ACME;07.05.2026;dividend;;
                IDX;07.05.2026;dividend;1;"""));
        assertEquals("2026-05-04 dividend 1.2500 USD, 2026-05-04 split 4.0000, 2026-05-05 dividend 2.0000 EUR, "
                + "2026-05-06 split 0.3333", text(events));

        // The column currency can be missing
        assertEquals(Map.of("converted", 1, "skipped", 1, "unchanged", 1),
                shares("event,code,date,value\ndividend,ACME,2026-05-04,1.3\nsplit,ACME,2026-05-06,0.333333333333333"));
        assertEquals("2026-05-04 dividend 1.3000 USD", text(events).split(", ")[0]);
        assertThrows(IOException.class, () -> shares("code,date,price\nACME,2026-05-04,1"));
        assertEquals(0L, database.number("SELECT count(*) FROM fimalib_static.tblInstrumentEvents "
                + "WHERE fkRawRecordID IS NULL"));
        assertEquals("own 0", text("""
                SELECT concat(d.fldSourceKind, ' ', l.fldAllGroups) FROM fimalib_static.tblDataSources d
                JOIN fimalib_static.tblLicenceSources x ON x.pkfkDataSourceID = d.pkDataSourceID
                JOIN fimalib_static.tblLicences l ON l.pkLicenceID = x.pkfkLicenceID
                WHERE d.fldSourceName = 'Own share data'"""));
    }

    @Test
    @Order(16)
    void ownFutures() throws Exception {
        assertEquals(Map.of("converted", 1, "failed", 5, "skipped", 1), shares("""
                code;name;currency;kind;multiplier;expiry
                FGBL;Bund future;EUR;future;1.000,00;08.03.2027
                FGBM;No multiplier;EUR;future;;08.03.2027
                FGBS;No expiry;EUR;future;1000;
                FGBX;Zero;EUR;future;0;08.03.2027
                ACME;Not a future;USD;future;1;08.03.2027
                NEW;Share with terms;EUR;share;1;"""));
        assertEquals("Bund future 25 EUR 1000.00 2027-03-08", text("""
                SELECT concat_ws(' ', i.fldDescription, i.fkInstrumentTypeID, c.fldISOCode, round(k.fldMultiplier, 2), k.fldEndDate)
                FROM fimalib_static.tblContracts k JOIN fimalib_static.tblInstruments i ON i.pkInstrumentID = k.pkfkInstrumentID
                JOIN fimalib_static.tblCurrencies c ON c.pkfkInstrumentID = k.fkCurrencyID
                WHERE k.fkPortfolioID IS NULL AND k.fkRawRecordID IS NOT NULL"""));
        // The name can change, the terms cannot
        assertEquals(Map.of("converted", 1, "skipped", 1), shares("code,name,currency,kind,multiplier,expiry\nFGBL,Euro-Bund future,EUR,future,1000,2027-03-08"));
        assertEquals(Map.of("failed", 2, "skipped", 1), shares("code,name,currency,kind,multiplier,expiry\n"
                + "FGBL,Euro-Bund future,EUR,future,100,2027-03-08\nFGBL,Euro-Bund future,EUR,share,,"));
        assertEquals(Map.of("converted", 2, "skipped", 1), shares("code,date,close\nFGBL,2026-12-21,130.52\nFGBL,2026-12-22,-1"));
        assertEquals("close perUnit perUnit 2", text("""
                SELECT concat_ws(' ', s.fldMeasure, s.fldQuotation, s.fldUnit, count(*)) FROM fimalib_data.tblSeries s
                JOIN fimalib_data.tblSeriesValues v USING (pkSeriesID) JOIN fimalib_static.tblContracts k ON k.pkfkInstrumentID = s.fkInstrumentID"""));
        assertEquals(Map.of("failed", 1, "skipped", 1), shares("code,date,event,value\nFGBL,2026-12-21,split,2"));
    }

    @Test
    @Order(17)
    void worldBankIndicators() throws Exception {
        String countries = """
                "AFE","","","A note
                with two lines","Africa Eastern and Southern",
                "CHI","Europe & Central Asia","High income","","Channel Islands",
                "DEU","Europe & Central Asia","High income","A ""quoted"" note","Germany",
                "EMU","","","","Euro area",
                "XKX","Europe & Central Asia","Upper middle income","","Kosovo",""";
        String values = """
                "Euro area","EMU","Inflation","FP.CPI.TOTL.ZG","","5.5","2.25",
                "Germany","DEU","Inflation","FP.CPI.TOTL.ZG","6.87257438551102","5.94643728499043","2.25649810405055",
                "Kosovo","XKX","Inflation","FP.CPI.TOTL.ZG","","","",
                "Africa Eastern and Southern","AFE","Inflation","FP.CPI.TOTL.ZG","1","2","3",
                "Channel Islands","CHI","Inflation","FP.CPI.TOTL.ZG","1","2","3",
                "Not classified","INX","Inflation","FP.CPI.TOTL.ZG","","","",
                "Atlantis","ATL","Inflation","FP.CPI.TOTL.ZG","1","2","3",""";
        // 5 headings, 5 countries, 3 that are not a country, 1 without values
        assertEquals(Map.of("converted", 3, "failed", 1, "skipped", 14),
                indicators("FP.CPI.TOTL.ZG", countries, values));
        String sql = """
                SELECT group_concat(concat_ws(' ', year(v.pkValueDate), v.pkVersion, round(v.fldValue, 6), v.fldStatus)
                    ORDER BY v.pkValueDate, v.pkVersion SEPARATOR ', ')
                FROM fimalib_data.tblSeriesValues v JOIN fimalib_data.tblSeries s USING (pkSeriesID)
                JOIN fimalib_static.tblIndicators i ON i.pkIndicatorID = s.fkIndicatorID
                WHERE i.fldIndicatorCode = 'INFLATION' AND s.fldUnit = 'rate' AND s.fldSourceKey = ?""";
        assertEquals("2022 1 0.068726 final, 2023 1 0.059464 final, 2024 1 0.022565 final",
                text(sql, "FP.CPI.TOTL.ZG/DEU"));
        assertEquals("2023 1 0.055000 final, 2024 1 0.022500 final", text(sql, "FP.CPI.TOTL.ZG/EMU"));
        assertEquals("Inflation, consumer prices, Germany | Fund, and others", text("""
                SELECT concat(s.fldSeriesName, ' | ', x.fldOriginalSource) FROM fimalib_data.tblSeries s
                JOIN fimalib_static.tblCountries c ON c.pkfkInstrumentID = s.fkInstrumentID
                JOIN fimalib_static.tblIndicatorSources x ON x.pkfkIndicatorID = s.fkIndicatorID
                    AND x.pkfkDataSourceID = s.fkDataSourceID
                WHERE c.fldCountryCode = 'DE'"""));

        // The same values in another file, then a revision and a value that was removed
        assertEquals(Map.of("failed", 1, "skipped", 14, "unchanged", 3),
                indicators("FP.CPI.TOTL.ZG", countries, values + "\n"));
        assertEquals(Map.of("converted", 1, "failed", 1, "skipped", 14, "unchanged", 2), indicators("FP.CPI.TOTL.ZG",
                countries, values.replace("5.94643728499043", "6").replace("6.87257438551102", "")));
        assertEquals("2022 1 0.068726 final, 2022 2 withdrawn, 2023 1 0.059464 final, 2023 2 0.060000 final, "
                + "2024 1 0.022565 final", text(sql, "FP.CPI.TOTL.ZG/DEU"));

        // Amounts have a currency and are not divided by 100
        indicators("NY.GDP.MKTP.CD", countries, """
                "Germany","DEU","GDP","NY.GDP.MKTP.CD","","","4685592577804.74",""");
        assertEquals("amount USD 4685592577804.74", text("""
                SELECT concat_ws(' ', s.fldUnit, c.fldISOCode, round(v.fldValue, 2)) FROM fimalib_data.tblSeries s
                JOIN fimalib_data.tblSeriesValues v USING (pkSeriesID)
                JOIN fimalib_static.tblCurrencies c ON c.pkfkInstrumentID = s.fkCurrencyID
                WHERE s.fldSourceKey = 'NY.GDP.MKTP.CD/DEU'"""));
        assertThrows(IOException.class, () -> indicators("FP.CPI.TOTL.ZG", countries, ""));
    }

    @Test
    @Order(18)
    void eurostatIndicators() throws Exception {
        String yearly = """
                freq,unit,sector,na_item,geo\\TIME_PERIOD\t2022 \t2023 \t2024\s
                A,PC_GDP,S13,B9,DE\t-1.9 \t-2.5 \t-2.7 p
                A,PC_GDP,S13,GD,DE\t65.0 \t62.3 \t62.2 p
                A,PC_GDP,S13,GD,EA19\t90.0 \t88.0 \t88.0\s
                A,PC_GDP,S13,GD,EA21\t89.0 \t87.0 \t87.1\s
                A,PC_GDP,S13,GD,EL\t177.8 e\t164.3 b\t:\s
                A,PC_GDP,S13,GD,UK\t: \t: \t:\s
                A,PC_GDP,S13,D41PAY,DE\t1.0 \t1.0 \t1.0\s
                """;
        assertEquals(Map.of("converted", 4, "failed", 1, "skipped", 3), eurostat(yearly));
        assertEquals("2022-12-31 1 0.650000 final, 2023-12-31 1 0.623000 final, 2024-12-31 1 0.622000 provisional",
                eurostat("GOVERNMENT_DEBT", "A.PC_GDP.S13.GD.DE"));
        assertEquals("2022-12-31 1 1.778000 estimated, 2023-12-31 1 1.643000 final",
                eurostat("GOVERNMENT_DEBT", "A.PC_GDP.S13.GD.EL"));
        assertEquals("2022-12-31 1 -0.019000 final, 2023-12-31 1 -0.025000 final, "
                + "2024-12-31 1 -0.027000 provisional", eurostat("GOVERNMENT_BALANCE", "A.PC_GDP.S13.B9.DE"));

        // The same value is final now, another one is removed
        assertEquals(Map.of("converted", 2, "failed", 1, "skipped", 3, "unchanged", 2),
                eurostat(yearly.replace("62.2 p", "62.2 ").replace("177.8 e", ": ")));
        assertEquals("2022-12-31 1 0.650000 final, 2023-12-31 1 0.623000 final, 2024-12-31 1 0.622000 provisional, "
                + "2024-12-31 2 0.622000 final", eurostat("GOVERNMENT_DEBT", "A.PC_GDP.S13.GD.DE"));
        assertEquals("2022-12-31 1 1.778000 estimated, 2022-12-31 2 withdrawn, 2023-12-31 1 1.643000 final",
                eurostat("GOVERNMENT_DEBT", "A.PC_GDP.S13.GD.EL"));

        // Quarterly values are a series of their own
        eurostat("""
                freq,na_item,sector,unit,geo\\TIME_PERIOD\t2025-Q4 \t2026-Q1\s
                Q,GD,S13,PC_GDP,DE\t63.0 \t63.5\s
                """);
        assertEquals("2025-12-31 1 0.630000 final, 2026-03-31 1 0.635000 final",
                eurostat("GOVERNMENT_DEBT", "Q.GD.S13.PC_GDP.DE"));

        // Rates are divided by 100, the index is not
        eurostat("""
                freq,unit,coicop18,geo\\TIME_PERIOD\t2026-02 \t2026-03\s
                M,I25,TOTAL,DE\t100.9 \t101.2 e
                M,RCH_A,TOTAL,DE\t2.0 \t2.1 e
                M,RCH_A,TOTAL,EA\t1.9 \t2.6\s
                M,RCH_A,TOTAL,EA21\t1.9 \t2.5\s
                M,RCH_A,TOT_X_TBC,DE\t2.0 \t2.7\s
                M,RCH_A,TOTAL,US\t2.5 \t2.6\s
                """);
        assertEquals("2026-02-28 1 100.900000 final, 2026-03-31 1 101.200000 estimated",
                eurostat("HICP", "M.I25.TOTAL.DE"));
        assertEquals("2026-02-28 1 0.020000 final, 2026-03-31 1 0.021000 estimated",
                eurostat("HICP_INFLATION", "M.RCH_A.TOTAL.DE"));
        assertEquals("2026-02-28 1 0.020000 final, 2026-03-31 1 0.027000 final",
                eurostat("HICP_X_TOBACCO_INFLATION", "M.RCH_A.TOT_X_TBC.DE"));
        assertEquals("M.RCH_A.TOTAL.DE, M.RCH_A.TOTAL.EA", text("SELECT group_concat(fldSourceKey ORDER BY fldSourceKey "
                + "SEPARATOR ', ') FROM fimalib_data.tblSeries WHERE fldSourceKey LIKE ?", "M.RCH_A.TOTAL%"));
        assertThrows(IOException.class, () -> eurostat("<error>Not found</error>"));
    }

    /** The first day of a month has the index of the third month before, 46082 is 1 March 2026. */
    @Test
    @Order(18)
    void priceIndexOfGermanBonds() throws Exception {
        String heading = "\tDate\tDaily reference index\tIndexation coefficient DE0000000001";
        String terms = "\t\t\tMaturity: 15.04.2030";
        byte[] old = Files.workbook(List.of("\tArchive", heading, terms, "\t46054\t128.68\t1.29776",
                "\t46081\t128.8825\t1.2998", "\t46082\t128.88999999999999\t1.29987"));
        assertEquals(Map.of("converted", 2, "skipped", 4), imports.run(new BundIndex(), "index", old));
        assertEquals(Map.of("skipped", 4, "unchanged", 2), imports.run(new BundIndex(), "index", old));
        imports.run(new BundIndex(), "index", Files.workbook(List.of(heading, terms,
                "\t46082\t100.61\t1.29987", "\t46083\t100.59\t1.29962", "\t46113\t100.01\t1.29212")));
        String sql = """
                SELECT group_concat(concat_ws(' ', v.pkValueDate, round(v.fldValue, 5)) ORDER BY v.pkValueDate SEPARATOR ', ')
                FROM fimalib_data.tblSeriesValues v JOIN fimalib_data.tblSeries s USING (pkSeriesID)
                JOIN fimalib_static.tblInstruments i ON i.pkInstrumentID = s.fkInstrumentID
                WHERE s.fldFrequency = 'monthly' AND i.fldDescription = ?""";
        assertEquals("2025-11-30 128.68000, 2025-12-31 128.89000", text(sql, ReferenceData.HICP_BUND_2015));
        assertEquals("2025-12-31 100.61000, 2026-01-31 100.01000", text(sql, ReferenceData.HICP_BUND));
        assertEquals(1L, database.number("SELECT count(*) FROM fimalib_static.tblReferenceRates n "
                + "JOIN fimalib_static.tblInstruments i ON i.pkInstrumentID = n.fkFormerID WHERE i.fldDescription = ?",
                ReferenceData.HICP_BUND_2015));
        assertThrows(IOException.class, () -> imports.run(new BundIndex(), "index", Files.workbook(List.of("\tArchive"))));
    }

    /** Ratios of the Finanzagentur for DE0001030583, whose base index is 104.47500 or 81.55194. */
    @Test
    @Order(20)
    void baseIndexFollowsFromTheRatios() throws Exception {
        String heading = "\tDate\tDaily reference index\tIndexation coefficient DE0000000001\tIndexation coefficient DE9999999999";
        String terms = "\t\t\t1. Coupon: 15.04.2015\t1. Coupon: 15.04.2015";
        String sql = """
                SELECT concat_ws(' ', p.fldIndexBase, l.fldFirstPayment, ifnull(l.fkFirstPaymentSourceID, 'same'), n.fldMinimumPrice)
                FROM fimalib_static.tblLegPeriods p
                JOIN fimalib_static.tblLegs l USING (pkfkInstrumentID, pkfkDataSourceID)
                JOIN fimalib_static.tblLegNotionals n USING (pkfkInstrumentID, pkfkDataSourceID)
                JOIN fimalib_static.tblInstrumentCodes c ON c.fkInstrumentID = p.pkfkInstrumentID
                WHERE c.fldCode = 'DE0000000001'""";

        // Two days are not enough
        imports.run(new BundIndex(), "index", Files.workbook(List.of(heading, "\t46082\t100.61\t1.23369\t", "\t46113\t100.01\t1.22634\t")));
        assertEquals("same 100.000000000000", text(sql));

        // A made up file whose ratios leave only one number
        List<String> rows = new ArrayList<>(List.of(heading, terms));
        for (int i = 0; i < 400; i++) {
            BigDecimal level = BigDecimal.valueOf(10061 + i * 7L, 2);
            rows.add("\t" + (46082 + i) + "\t" + level + "\t" + level.divide(new BigDecimal("81.55194"), 5, RoundingMode.HALF_UP) + "\t");
        }
        imports.run(new BundIndex(), "index", Files.workbook(rows));
        assertEquals("81.551940000000 2015-04-15 same 100.000000000000", text(sql));

        // The old file has the original value, so more digits are known. The new one does not remove them.
        List<String> old = new ArrayList<>(List.of(heading, terms));
        for (int i = 399; i >= 0; i--) { // in the order of the dates, the first one tells the base year
            BigDecimal level = BigDecimal.valueOf(12889 - i * 11L, 2);
            old.add("\t" + (46082 - i) + "\t" + level + "\t" + level.divide(new BigDecimal("104.475"), 5, RoundingMode.HALF_UP) + "\t");
        }
        imports.run(new BundIndex(), "index", Files.workbook(old));
        assertEquals("81.551941578090 2015-04-15 same 100.000000000000", text(sql));
        imports.run(new BundIndex(), "index", Files.workbook(rows));
        assertEquals("81.551941578090 2015-04-15 same 100.000000000000", text(sql));

        // A ratio that does not fit is reported
        rows.set(300, rows.get(300).replaceFirst("\\d\\.\\d+\t$", "1.1\t"));
        assertEquals(1, imports.run(new BundIndex(), "index", Files.workbook(rows)).get("failed"));
    }

    private static Map<String, Integer> eurostat(String file) throws Exception {
        return imports.run(new EurostatIndicators(), "eurostat", file.getBytes(StandardCharsets.UTF_8));
    }

    /** Returns all versions of the values of a series. */
    private static String eurostat(String indicator, String key) throws SQLException {
        return text("""
                SELECT group_concat(concat_ws(' ', v.pkValueDate, v.pkVersion, round(v.fldValue, 6), v.fldStatus)
                    ORDER BY v.pkValueDate, v.pkVersion SEPARATOR ', ')
                FROM fimalib_data.tblSeriesValues v JOIN fimalib_data.tblSeries s USING (pkSeriesID)
                JOIN fimalib_static.tblIndicators i ON i.pkIndicatorID = s.fkIndicatorID
                WHERE i.fldIndicatorCode = ? AND s.fldSourceKey = ?""", indicator, key);
    }

    /** Every indicator that is imported is described in the schema and the other way round. */
    @Test
    @Order(19)
    void everyIndicatorIsImported() throws Exception {
        assertEquals(Stream.concat(WorldBankIndicators.INDICATORS.values().stream(),
                EurostatIndicators.indicators().stream()).sorted().toList(),
                database.rows("SELECT fldIndicatorCode FROM fimalib_static.tblIndicators ORDER BY fldIndicatorCode")
                        .stream().map(row -> row.get("fldIndicatorCode")).toList());
    }

    /** The rows are invented, their form is that of a dump of MariaDB 11.8. */
    private static final String HISTORYDB = """
            CREATE TABLE `tblcompanies` (
              `fldcompanyid` int(11) NOT NULL AUTO_INCREMENT,
              `fldcompanyname` varchar(255) DEFAULT NULL,
              `fldfounded` datetime DEFAULT NULL,
              `fldsectorid` int(11) DEFAULT NULL,
              `fldlongname` varchar(255) DEFAULT NULL,
              `fldcity` varchar(255) DEFAULT NULL,
              `flddefaultcurrencyid` int(11) DEFAULT NULL,
              PRIMARY KEY (`fldcompanyid`)
            ) ENGINE=MyISAM;
            INSERT INTO `tblcompanies` VALUES
            (1,'Bahn (A); \\'B\\'','1847-01-01 00:00:00',2,'Bahn, A','Köln',1),
            (2,'Roggen',NULL,3,'','',1);
            CREATE TABLE `tblcurrencies` (
              `fldcurrencyid` int(11),
              `fldcurrency` varchar(255),
              `flddescription` varchar(255)
            ) ENGINE=MyISAM;
            INSERT INTO `tblcurrencies` VALUES
            (1,'Thlr','Taler'),
            (2,'Frcs','Francs');
            CREATE TABLE `tblevents` (
              `fldshareid` int(11),
              `fldeventtypeid` int(11),
              `fldeventstartdate` datetime,
              `fldeventenddate` datetime,
              `fldeventdate` datetime,
              `fldamount` double,
              `fldfactor` double,
              `fldpercentage` double
            ) ENGINE=MyISAM;
            INSERT INTO `tblevents` VALUES
            (1,1,'0000-00-00 00:00:00','0000-00-00 00:00:00','1857-02-01 00:00:00',-5000,0.4,NULL),
            (1,2,'1856-01-01 00:00:00','1857-01-01 00:00:00','1857-05-01 00:00:00',NULL,NULL,8.33333333333333),
            (1,2,'1857-01-01 00:00:00','1858-01-01 00:00:00','0000-00-00 00:00:00',NULL,NULL,2),
            (1,4,'0000-00-00 00:00:00','0000-00-00 00:00:00','1847-01-01 00:00:00',NULL,NULL,4);
            CREATE TABLE `tbleventtypes` (
              `fldeventtypeid` int(11),
              `fldevent` varchar(255)
            ) ENGINE=MyISAM;
            INSERT INTO `tbleventtypes` VALUES (1,'share issue'),(2,'dividend payment'),(4,'accrued interest');
            CREATE TABLE `tblexchanges` (
              `fldexchangeid` int(11),
              `fldexchangename` varchar(255)
            ) ENGINE=MyISAM;
            INSERT INTO `tblexchanges` VALUES (1,'Berliner Börse');
            CREATE TABLE `tblpriceannexes` (
              `fldannexid` int(11),
              `fldannexshort` varchar(32)
            ) ENGINE=MyISAM;
            INSERT INTO `tblpriceannexes` VALUES (1,'bez'),(4,'G'),(5,'B'),(10,'-');
            CREATE TABLE `tblprices` (
              `fldshareid` int(11),
              `flddate` datetime,
              `fldopen` double,
              `fldhigh` double,
              `fldlow` double,
              `fldclose` double,
              `fldannexid` int(11),
              `fldannex` varchar(128),
              `fldexchangeid` int(11),
              `fldsourceid` int(11)
            ) ENGINE=MyISAM;
            INSERT INTO `tblprices` VALUES
            (1,'1857-04-01 00:00:00',NULL,NULL,NULL,143.5,10,'a 141 a 142 bez',1,1),
            (1,'1857-04-02 00:00:00',NULL,NULL,NULL,142,5,NULL,1,1),
            (1,'1857-04-03 00:00:00',NULL,NULL,NULL,141.33333333,NULL,NULL,1,1),
            (1,'1857-04-04 00:00:00',141,140,141,140,1,NULL,1,1),
            (1,'1870-12-31 00:00:00',99,101,98,100,1,NULL,1,2),
            (2,'1857-04-01 00:00:00',NULL,NULL,NULL,41,1,NULL,1,1),
            (3,'1857-04-01 00:00:00',NULL,NULL,NULL,12.5,4,NULL,1,1),
            (3,'1872-01-31 00:00:00',NULL,NULL,NULL,112.5,4,NULL,1,1),
            (4,'1857-04-01 00:00:00',NULL,NULL,NULL,140,1,NULL,1,1);
            CREATE TABLE `tblquotetypes` (
              `fldquotetypeid` int(11),
              `fldquotetype` varchar(255)
            ) ENGINE=MyISAM;
            INSERT INTO `tblquotetypes` VALUES (1,'per cent'),(2,'per share');
            CREATE TABLE `tblsectors` (
              `fldsectorid` int(8),
              `fldsectorname` varchar(255),
              `fldparentsectorid` int(11)
            ) ENGINE=MyISAM;
            INSERT INTO `tblsectors` VALUES (2,'railroad',4),(4,'transportation',NULL),(38,'agriculturals',36);
            CREATE TABLE `tblsharecurrencies` (
              `fldshareid` int(11),
              `fldcurrencyid` int(11)
            ) ENGINE=MyISAM;
            INSERT INTO `tblsharecurrencies` VALUES (3,2);
            CREATE TABLE `tblshares` (
              `fldshareid` int(11),
              `fldcompanyid` int(11),
              `fldsharetypeid` int(11),
              `fldquotetypeid` int(11)
            ) ENGINE=MyISAM;
            INSERT INTO `tblshares` VALUES (1,1,1,1),(2,2,1,2),(3,1,6,2),(4,1,12,1),(5,9,1,1);
            CREATE TABLE `tblsharetypes` (
              `fldsharetypeid` int(11),
              `fldsharetype` varchar(255)
            ) ENGINE=MyISAM;
            INSERT INTO `tblsharetypes` VALUES (1,'regular share'),(6,'lit B'),(12,'1 month');
            CREATE TABLE `tblsources` (
              `fldsourceid` int(11),
              `fldsourceshort` varchar(50)
            ) ENGINE=MyISAM;
            INSERT INTO `tblsources` VALUES (1,'BBZ'),(2,'Saling 1870/71');
            """.replace("(2,'Roggen',NULL,3,", "(2,'Roggen',NULL,38,");

    @Test
    @Order(21)
    void historicalSharesAreQuotedInPercent() throws Exception {
        byte[] file = HISTORYDB.getBytes(StandardCharsets.UTF_8);
        // Failed: an event without date, high below low, a share of an unknown company
        HistoryDb source = new HistoryDb(Map.of(3L, "Corrected"), Map.of(1L, new HistoryDb.Seat("KOELN", "stated")));
        Map<String, Integer> first = imports.run(source, "historydb", file);
        assertEquals(3, first.get("failed"), first::toString);
        assertEquals("""
                Berliner Börsen-Zeitung, transcribed by hand 1857-04-01 trade close percentOfNominal 143.5000 Taler, \
                Berliner Börsen-Zeitung, transcribed by hand 1857-04-02 ask close percentOfNominal 142.0000 Taler, \
                Berliner Börsen-Zeitung, transcribed by hand 1857-04-03 - close percentOfNominal 141.3333 Taler, \
                Saling, Die Börsen-Papiere, 1870/71, transcribed by hand 1870-12-31 trade close percentOfNominal 100.0000 Taler""",
                historicalPrices("Bahn (A); 'B'"));
        assertEquals("Berliner Börsen-Zeitung, transcribed by hand 1857-04-01 bid close perUnit 12.5000 Francs, "
                + "Berliner Börsen-Zeitung, transcribed by hand 1872-01-31 bid close percentOfNominal 112.5000 Francs",
                historicalPrices("Bahn (A); 'B', lit B"));
        assertEquals("Corrected", text("SELECT s.fldParameters FROM fimalib_data.tblSeries s WHERE s.fldParameters IS NOT NULL"));
        assertEquals("tblprices (3,'1872-01-31 00:00:00',NULL,NULL,NULL,112.5,4,NULL,1,1)", text("SELECT r.fldContent "
                + "FROM fimalib_raw.tblRawResults x JOIN fimalib_raw.tblRawRecords r ON r.pkRawRecordID = x.pkfkRawRecordID "
                + "WHERE x.fldMessage = 'Corrected'"));
        assertEquals("accruedInterest 1847-01-01 4.0000 percentOfNominal, capitalChange 1857-02-01 -5000.0000 0.4000 Taler, "
                + "dividend 1857-05-01 8.3333 percentOfNominal 1856-01-01 1857-01-01", text("""
                SELECT group_concat(concat_ws(' ', e.fldEventType, e.fldEffective, round(e.fldValue, 4), e.fldValueUnit,
                    round(e.fldPaidUp, 4), e.fldPeriodStart, e.fldPeriodEnd, c.fldDescription) ORDER BY e.fldEventType SEPARATOR ', ')
                FROM fimalib_static.tblInstrumentEvents e
                JOIN fimalib_static.tblInstrumentCodes k ON k.fkInstrumentID = e.fkInstrumentID
                JOIN fimalib_static.tblInstrumentCodeTypes t ON t.pkInstrumentCodeTypeID = k.fkInstrumentCodeTypeID
                LEFT JOIN fimalib_static.tblInstruments c ON c.pkInstrumentID = e.fkCurrencyID
                WHERE t.fldInstrumentCodeTypeName = 'Number in historydb' AND k.fldCode = '1'"""));
        assertEquals("transportation / railroad, 1847-01-01 Köln Bahn, A", text("""
                SELECT concat(p.fldSectorName, ' / ', s.fldSectorName, ', ', l.fldFounded, ' ', l.fldCity, ' ', n.fldName)
                FROM fimalib_static.tblSectorMembers m
                JOIN fimalib_static.tblSectors s ON s.pkSectorID = m.pkfkSectorID
                JOIN fimalib_static.tblSectors p ON p.pkSectorID = s.fkParentSectorID
                JOIN fimalib_static.tblLegalEntities l ON l.pkfkInstrumentID = m.pkfkInstrumentID
                JOIN fimalib_static.tblInstrumentNames n ON n.fkInstrumentID = m.pkfkInstrumentID"""));
        assertEquals("Köln stated GERMAN_REICH laterTerritory 1847-01-01 1870-12-31, "
                + "Köln stated GERMAN_REICH regular 1871-01-01 1872-12-31", text("""
                SELECT group_concat(concat_ws(' ', p.fldDescription, v.fldBasis, c.fldCountryCode, v.fldStatus,
                    v.fldStartDate, v.fldEndDate) ORDER BY v.fldStartDate SEPARATOR ', ')
                FROM fimalib_static.vwEntityCountries v
                JOIN fimalib_static.tblInstruments p ON p.pkInstrumentID = v.fkPlaceID
                JOIN fimalib_static.tblCountries c ON c.pkfkInstrumentID = v.fkCountryID"""));

        Map<String, Integer> second = imports.run(source, "historydb", file);
        assertEquals(Map.of("failed", 3, "skipped", first.get("skipped"),
                "unchanged", first.get("converted")), second);
    }

    /** Every shipped seat has a place, whose periods fit to the countries of the database. */
    @Test
    @Order(22)
    void shippedPlacesFitToTheCountries() throws SQLException {
        Map<String, String> places = HistoryDb.readResource("places.csv").stream()
                .collect(Collectors.toMap(cells -> cells.get(0), cells -> cells.get(2)));
        List<List<String>> histories = HistoryDb.readResource("place-histories.csv");
        assertEquals(new TreeSet<>(places.keySet()), HistoryDb.readSeats().values().stream().map(HistoryDb.Seat::place)
                .collect(Collectors.toCollection(TreeSet::new)));
        assertEquals(new TreeSet<>(places.values()), histories.stream().map(cells -> cells.get(0))
                .collect(Collectors.toCollection(TreeSet::new)));
        String history = "";
        LocalDate end = null;
        for (List<String> cells : histories) {
            LocalDate start = LocalDate.parse(cells.get(1));
            if (cells.get(0).equals(history)) {
                assertTrue(end != null && start.isAfter(end), () -> "Overlap: " + cells);
            }
            history = cells.get(0);
            end = cells.get(2).isEmpty() ? null : LocalDate.parse(cells.get(2));
            assertEquals(1L, database.number("""
                    SELECT count(*) FROM fimalib_static.tblCountries WHERE fldCountryCode = ?
                    AND if(? = 'laterTerritory', ? < fldExistsFrom, ifnull(fldExistsFrom, '1000-01-01') <= ?
                        AND ifnull(fldExistsTo, '9999-12-31') >= ?)""", cells.get(3), cells.get(4), end, start,
                    end == null ? LocalDate.of(9999, 12, 31) : end), cells::toString);
        }
    }

    private static String historicalPrices(String share) throws SQLException {
        return text("""
                SELECT group_concat(concat_ws(' ', d.fldSourceName, v.pkValueDate, ifnull(s.fldPriceType, '-'), s.fldMeasure,
                    s.fldQuotation, round(v.fldValue, 4), c.fldDescription) ORDER BY v.pkValueDate SEPARATOR ', ')
                FROM fimalib_data.tblSeriesValues v JOIN fimalib_data.tblSeries s USING (pkSeriesID)
                JOIN fimalib_static.tblDataSources d ON d.pkDataSourceID = s.fkDataSourceID
                JOIN fimalib_static.tblInstruments i ON i.pkInstrumentID = s.fkInstrumentID
                JOIN fimalib_static.tblInstruments c ON c.pkInstrumentID = s.fkCurrencyID
                WHERE i.fldDescription = ? AND s.fldMeasure = 'close'""", share);
    }

    /** The accounts of the website must not get into the raw data. */
    @Test
    @Order(22)
    void accountsAreRejected() {
        String dump = HISTORYDB + "INSERT INTO `tblusers` VALUES (1,'name');\n";
        assertThrows(IOException.class, () -> imports.run(new HistoryDb(), "historydb", dump.getBytes(StandardCharsets.UTF_8)));
        assertThrows(IOException.class, () -> new HistoryDb().split("CREATE TABLE".getBytes(StandardCharsets.UTF_8)));
    }

    /** Invented prices in the format of the lists that were read from the scans. */
    @Test
    @Order(23)
    void exchangeLists() throws Exception {
        String berlin = """
                datum,papier_id,papier,gattung,kursart,kurs,kurs_letzter_genannter,einheit,boerse,bruch_unsicher,einheit_beleg,bemerkung
                1872-05-31,1,Bahn,regular share,bezahlt Geld,120,121.5,per cent,Berliner Börse,nein,gedruckt: pr. Ct.,
                1872-06-29,1,Bahn,regular share,bezahlt,122.5,122.5,per cent,Berliner Börse,ja,vermutet: keine Angabe,
                1872-06-29,1,Bahn,regular share,bezahlt,122.5,122.5,per cent,Berliner Börse,nein,gedruckt: pr. Ct.,Kurs per Juli (Termin)
                1872-06-29,,Neue Bank,regular preferred,Brief,99,99,per share,Berliner Börse,nein,gedruckt: pr. St.,
                1872-06-29,,Brauerei,,Geld,98,98,per cent,Berliner Börse,nein,gedruckt: pr. Ct.,"Obligation, keine Aktie"
                1872-06-29,999,Bahn,regular share,Geld,98,98,per cent,Berliner Börse,nein,gedruckt: pr. Ct.,
                """;
        assertEquals(Map.of("converted", 4, "failed", 1, "skipped", 2), exchangeLists(berlin));
        assertEquals("1872-05-31 trade close percentOfNominal 121.5000 final, "
                + "1872-06-29 trade close percentOfNominal 122.5000 provisional", listPrices("Bahn (A); 'B'"));
        assertEquals("1872-06-29 ask close perUnit 99.0000 final", listPrices("Neue Bank"));
        assertEquals("21", text("SELECT fkInstrumentTypeID FROM fimalib_static.tblInstruments WHERE fldDescription = 'Brauerei'"));
        assertEquals("Hard to read; Unit assumed", text("SELECT max(fldMessage) FROM fimalib_raw.tblRawResults WHERE fldMessage LIKE 'Hard%'"));
        assertEquals(Map.of("unchanged", 4, "failed", 1, "skipped", 2), exchangeLists(berlin));
        // The price was read again and is certain now
        assertEquals(1, exchangeLists(berlin.replace("ja,vermutet", "nein,vermutet")).get("converted"));

        assertEquals(Map.of("converted", 4, "skipped", 2), exchangeLists("""
                datum,boerse,papier,art,kurs,kurs_weiterer,kursart,kursstand,einheit,unsicher
                1872-05-31,Wiener Börse,Bahn X,Aktie,350.5,350.8,,"Vorbörse, 2. Depesche",,nein
                1872-05-31,Wiener Börse,Bahn X,Aktie,351,,,Eröffnung,,nein
                1872-05-30,Wiener Börse,Bahn X,Aktie,349,,Geld,Schluss,,ja
                1872-05-31,Wiener Börse,Bahn X (pr medio),Aktie,351,,,Eröffnung,,nein
                1872-05-31,Zwickauer Börse,Grube,Prioritätsaktie,60,,Brief,ohne Angabe,Thaler je Stück,nein
                """));
        assertEquals("1872-05-30 bid close - 349.0000 provisional, 1872-05-31 - open - 351.0000 final, "
                + "1872-05-31 - price - 350.8000 final Vorbörse, 2. Depesche", listPrices("Bahn X, Wiener Börse"));
        assertEquals("1872-05-31 ask price perUnit 60.0000 final ohne Angabe", listPrices("Grube, Zwickauer Börse"));
        assertThrows(IOException.class, () -> exchangeLists("datum,kurs\n1872-05-31,1\n"));
    }

    private static Map<String, Integer> exchangeLists(String file) throws Exception {
        return imports.run(new ExchangeLists(), "exchange-lists", file.getBytes(StandardCharsets.UTF_8));
    }

    private static String listPrices(String security) throws SQLException {
        return text("""
                SELECT group_concat(concat_ws(' ', v.pkValueDate, ifnull(s.fldPriceType, '-'), s.fldMeasure,
                    ifnull(s.fldQuotation, '-'), round(v.fldValue, 4), v.fldStatus, s.fldSourceKey)
                    ORDER BY v.pkValueDate, s.fldMeasure SEPARATOR ', ')
                FROM fimalib_data.tblSeriesValues v JOIN fimalib_data.tblSeries s USING (pkSeriesID)
                JOIN fimalib_static.tblDataSources d ON d.pkDataSourceID = s.fkDataSourceID
                JOIN fimalib_static.tblInstruments i ON i.pkInstrumentID = s.fkInstrumentID
                WHERE d.fldSourceName LIKE '%read from scans%' AND i.fldDescription = ?""", security);
    }

    private static Map<String, Integer> indicators(String code, String countries, String values) throws Exception {
        return imports.run(new WorldBankIndicators(), code, Files.zip(Map.of("API_" + code + "_DS2_en_csv_v2_1.csv", """
                \uFEFF"Data Source","World Development Indicators",

                "Last Updated Date","2026-12-18",

                "Country Name","Country Code","Indicator Name","Indicator Code","2022","2023","2024",
                """ + values, "Metadata_Country_API_" + code + "_DS2_en_csv_v2_1.csv", """
                \uFEFF"Country Code","Region","IncomeGroup","SpecialNotes","TableName",
                """ + countries, "Metadata_Indicator_API_" + code + "_DS2_en_csv_v2_1.csv", """
                \uFEFF"INDICATOR_CODE","INDICATOR_NAME","SOURCE_NOTE","SOURCE_ORGANIZATION",
                "%s","Name","Definition","Fund, and others",
                """.formatted(code))));
    }

    private static Map<String, Integer> shares(String file) throws Exception {
        return imports.run(new Shares(), "shares", file.getBytes(StandardCharsets.UTF_8));
    }

    /** Returns an auction as the API sends it. */
    private static String auction(String... values) {
        Map<String, String> fields = new java.util.TreeMap<>(Map.of("comp_auction_close_date", "2026-08-25",
                "issue_date", "2026-08-31", "maturity_date", "2027-01-01", "high_price", "99.047028",
                "grand_total_par_awarded", "1000", "grand_total_par_recog", "2000",
                "int_rate", "null", "reopening", "No"));
        for (int i = 0; i < values.length; i += 2) {
            fields.put(values[i], values[i + 1]);
        }
        return fields.entrySet().stream().map(e -> '"' + e.getKey() + "\":\"" + e.getValue() + '"')
                .collect(Collectors.joining(",", "{", "}"));
    }

    private static String bond(String code) throws SQLException {
        return text("""
                SELECT concat(i.fldDescription, ' | ', concat_ws(' ', p.fldRateKind, round(p.fldRate, 4),
                    l.fldFrequency, l.fldDaycount, c.fldISOCode, b.fldUseOfProceeds))
                FROM fimalib_static.tblInstrumentCodes k
                JOIN fimalib_static.tblInstruments i ON i.pkInstrumentID = k.fkInstrumentID
                JOIN fimalib_static.tblBonds b ON b.pkfkInstrumentID = i.pkInstrumentID
                JOIN fimalib_static.tblCurrencies c ON c.pkfkInstrumentID = b.fkCurrencyID
                JOIN fimalib_static.tblLegs l ON l.pkfkInstrumentID = i.pkInstrumentID
                JOIN fimalib_static.tblLegPeriods p ON p.pkfkInstrumentID = i.pkInstrumentID
                WHERE k.fldCode = ?""", code);
    }

    private static String price(int version) throws SQLException {
        return text("""
                SELECT round(v.fldValue, 3) FROM fimalib_data.tblSeriesValues v
                JOIN fimalib_data.tblSeries s ON s.pkSeriesID = v.pkSeriesID
                JOIN fimalib_static.tblInstrumentCodes k ON k.fkInstrumentID = s.fkInstrumentID
                WHERE k.fldCode = 'DE0000000002' AND s.fldMeasure = 'close' AND v.pkValueDate = '2026-10-01'
                  AND v.pkVersion = ?""", version);
    }

    private static String text(String sql, Object... parameters) throws SQLException {
        return database.row(sql, parameters).values().iterator().next().toString();
    }

    private static long count(String table) throws SQLException {
        return database.number("SELECT count(*) FROM " + table);
    }
}
