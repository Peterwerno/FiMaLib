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
package org.fimalib.portfolio;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.InputStream;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.api.function.Executable;
import org.junit.jupiter.api.io.TempDir;

/**
 * Tests portfolios with invented data on a real MariaDB server, see README.md
 * of fimalib-db for the setup. Every test is rolled back.
 * 
 * @author Peter Werno
 */
@EnabledIfEnvironmentVariable(named = "FIMALIB_TEST_DB_URL", matches = ".+")
public class PortfolioStoreTest {
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 21);

    /** Users 1 to 3 are active, 4 is deleted. Users 2 and 3 are in group 1, user 1 in group 2. */
    private static final String SAMPLE = """
            INSERT INTO fimalib_user.tblUsers (pkUserID,fldUserKind,fldCreated,fldDeleted) VALUES
                (1,'person','2026-01-01',NULL),(2,'person','2026-01-01',NULL),(3,'person','2026-01-01',NULL),(4,'person','2026-01-01','2026-06-01');
            INSERT INTO fimalib_user.tblGroups (pkGroupID,fldGroupName) VALUES (1,'Trading'),(2,'Sales');
            INSERT INTO fimalib_user.tblUserGroups (pkfkUserID,pkfkGroupID) VALUES (1,2),(2,1),(3,1),(4,1);
            INSERT INTO fimalib_static.tblInstruments (pkInstrumentID,fkInstrumentTypeID,fldDescription,fldOrigin,fldStatus) VALUES
                (1001,2,'Germany','local','active'),(1002,11,'US dollar','local','active'),(1003,3,'Issuer','local','active'),
                (1010,21,'Bond 2035','local','active'),(1011,21,'Bill 2027','local','active'),(1012,24,'Share','local','active'),
                (1013,25,'Bund future','local','active'),(1014,12,'Index','local','active');
            INSERT INTO fimalib_static.tblCountries (pkfkInstrumentID,fldISOCode) VALUES (1001,'DE');
            INSERT INTO fimalib_static.tblCurrencies (pkfkInstrumentID,fldISOCode,fldDecimals,fldSubunits) VALUES (1002,'USD',2,100);
            INSERT INTO fimalib_static.tblDataSources (pkDataSourceID,fldSourceName,fldSourceKind,fldActive) VALUES (1,'Test','own',1);
            INSERT INTO fimalib_static.tblLegalEntities (pkfkInstrumentID,pkfkDataSourceID,fldEntityKind,fkCountryID) VALUES (1003,1,'government',1001);
            INSERT INTO fimalib_static.tblInstrumentCodeTypes (pkInstrumentCodeTypeID,fldInstrumentCodeTypeName,fkDataSourceID) VALUES (101,'Test',1);
            INSERT INTO fimalib_static.tblInstrumentCodes (fkInstrumentID,fkInstrumentCodeTypeID,fldCode) VALUES
                (1010,101,'BOND'),(1011,101,'BILL'),(1012,101,'SHARE'),(1013,101,'FGBL'),(1014,101,'INDEX');
            INSERT INTO fimalib_static.tblBonds (pkfkInstrumentID,pkfkDataSourceID,fkIssuerID,fkCurrencyID,fldQuotation)
            SELECT i.pkInstrumentID, 1, 1003, c.pkfkInstrumentID, 'cleanPercent' FROM fimalib_static.tblInstruments i
            JOIN fimalib_static.tblCurrencies c ON c.fldISOCode = 'EUR' WHERE i.pkInstrumentID IN (1010, 1011);
            INSERT INTO fimalib_static.tblLegs (pkfkInstrumentID,pkfkDataSourceID,pkLegNumber,fldDirection,fkCurrencyID,fldNotional,fldInterestStart,fldEndDate,fldBusinessDayRule,fldAdjustInterest,fldEndOfMonth)
            SELECT pkfkInstrumentID, 1, 1, 1, fkCurrencyID, 100, '2025-02-15', '2035-02-15', 'following', 0, 0 FROM fimalib_static.tblBonds;
            INSERT INTO fimalib_static.tblLegPeriods (pkfkInstrumentID,pkfkDataSourceID,pkfkLegNumber,pkStartDate,fldRateKind,fldRate) VALUES
                (1010,1,1,'2025-02-15','fixed',0.025),(1011,1,1,'2025-02-15','zero',NULL);
            INSERT INTO fimalib_static.tblShares (pkfkInstrumentID,pkfkDataSourceID,fkCurrencyID) VALUES (1012,1,1002);
            INSERT INTO fimalib_static.tblReferenceRates (pkfkInstrumentID,fldRateKind,fkCurrencyID,fldUnit)
            SELECT 1014, 'equityIndex', pkfkInstrumentID, 'index' FROM fimalib_static.tblCurrencies WHERE fldISOCode = 'EUR';
            INSERT INTO fimalib_static.tblContracts (pkfkInstrumentID,fldContractKind,fkCurrencyID,fldEndDate,fldMultiplier)
            SELECT 1013, 'future', pkfkInstrumentID, '2027-03-08', 1000 FROM fimalib_static.tblCurrencies WHERE fldISOCode = 'EUR';
            """;

    private static Connection connection;
    private static boolean installed;

    private final PortfolioStore owner = new PortfolioStore(connection, 1);
    private final PortfolioStore second = new PortfolioStore(connection, 2);
    private final PortfolioStore third = new PortfolioStore(connection, 3);
    private final PortfolioStore deleted = new PortfolioStore(connection, 4);

    @BeforeAll
    public static void install() throws Exception {
        connection = DriverManager.getConnection(System.getenv("FIMALIB_TEST_DB_URL"));
        // Never touch an existing installation: only what this test creates is dropped later
        assertEquals(0, number("SELECT count(*) FROM information_schema.schemata WHERE schema_name LIKE 'fimalib%'"),
                "The test server already has a FiMaLib database");
        installed = true;
        for (int minor = 0; minor <= 8; minor++) {
            try (InputStream in = PortfolioStoreTest.class.getResourceAsStream("/org/fimalib/db/schema-1." + minor + ".0.sql")) {
                run(new String(in.readAllBytes(), StandardCharsets.UTF_8));
            }
        }
        run(SAMPLE);
        connection.setAutoCommit(false);
    }

    private static void run(String script) throws SQLException {
        for (String sql : script.replaceAll("(?m)^--.*$", "").split(";\\s*(\\n|$)")) {
            if (!sql.isBlank()) execute(sql);
        }
    }

    @AfterEach
    public void rollBack() throws SQLException {
        connection.rollback();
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

    // ---- Access ----

    @Test
    public void testNewPortfolioIsPrivate() throws SQLException {
        long id = this.owner.create("Bonds", "real", "EUR", null);

        Portfolio portfolio = this.owner.find("bonds");
        assertEquals(new Portfolio(id, "Bonds", 1, "real", "EUR", null, true, true), portfolio);
        assertEquals(portfolio, this.owner.find(String.valueOf(id)));
        assertEquals(List.of(portfolio), this.owner.list());

        // Every method must reject other users, with the same message as for a number that does not exist
        assertEquals(List.of(), this.second.list());
        assertFails("No portfolio Bonds", () -> this.second.find("Bonds"));
        for (Executable task : List.<Executable>of(
                () -> this.second.get(id),
                () -> this.second.readBookings(id, TODAY, null),
                () -> this.second.readContract(id, 1013),
                () -> this.second.book(id, money("1", "100")),
                () -> this.second.reverse(id, "1", null),
                () -> this.second.addContract(id, swap("Swap")),
                () -> this.second.listGrants(id),
                () -> this.second.grant(id, new Grant(false, 2, true)),
                () -> this.second.revoke(id, false, 2))) {
            assertFails("No portfolio " + id, task);
        }
        assertFails("No portfolio 1010", () -> this.owner.get(1010));

        // The name must not be in the table that everybody can read
        assertEquals("Portfolio", text("SELECT fldDescription FROM fimalib_static.tblInstruments WHERE pkInstrumentID = " + id));
    }

    @Test
    public void testShareWithUser() throws SQLException {
        long id = this.owner.create("Bonds", "real", "EUR", null);
        this.owner.book(id, money("1", "100"));

        this.owner.grant(id, new Grant(false, 2, false));
        Portfolio shared = this.second.find("Bonds");
        assertFalse(shared.owned());
        assertFalse(shared.writable());
        assertEquals(1, this.second.readBookings(id, TODAY, null).size());
        for (Executable task : List.<Executable>of(
                () -> this.second.book(id, money("2", "100")),
                () -> this.second.reverse(id, "1", null),
                () -> this.second.addContract(id, swap("Swap")))) {
            assertFails("You may only read", task);
        }
        assertFails("No portfolio", () -> this.third.get(id));

        this.owner.grant(id, new Grant(false, 2, true));
        assertTrue(this.second.get(id).writable());
        assertTrue(this.second.book(id, money("2", "100")));
        assertEquals("1,2", text("SELECT group_concat(fldUserID ORDER BY pkTransactionID) FROM fimalib_data.tblPortfolioTransactions"));
        for (Executable task : List.<Executable>of(
                () -> this.second.grant(id, new Grant(false, 3, false)),
                () -> this.second.revoke(id, false, 2),
                () -> this.second.listGrants(id))) {
            assertFails("Only the owner", task);
        }
        assertEquals(List.of(new Grant(false, 2, true)), this.owner.listGrants(id));

        this.owner.revoke(id, false, 2);
        assertFails("No portfolio", () -> this.second.get(id));
        assertFails("no access of its own", () -> this.owner.revoke(id, false, 2));
    }

    @Test
    public void testShareWithGroup() throws SQLException {
        long id = this.owner.create("Bonds", "real", "EUR", null);
        this.owner.grant(id, new Grant(true, 1, false));
        assertFalse(this.second.get(id).writable());
        assertFalse(this.third.get(id).writable());
        // Deleted users have no access, even if they are still in the group
        assertEquals(List.of(), this.deleted.list());
        assertFails("No portfolio", () -> this.deleted.get(id));

        // The higher right counts
        this.owner.grant(id, new Grant(false, 2, true));
        assertTrue(this.second.get(id).writable());
        assertFalse(this.third.get(id).writable());
        assertEquals(1, this.second.list().size());
        assertEquals(List.of(new Grant(false, 2, true), new Grant(true, 1, false)), this.owner.listGrants(id));

        // Without the own right, the one of the group remains
        this.owner.revoke(id, false, 2);
        assertFalse(this.second.get(id).writable());
        execute("DELETE FROM fimalib_user.tblUserGroups WHERE pkfkUserID = 2");
        assertFails("No portfolio", () -> this.second.get(id));
    }

    @Test
    public void testInvalidAccess() throws SQLException {
        long id = this.owner.create("Bonds", "real", "EUR", null);
        assertFails("The owner always has access", () -> this.owner.grant(id, new Grant(false, 1, false)));
        assertFails("No user 4", () -> this.owner.grant(id, new Grant(false, 4, false)));
        assertFails("No user 99", () -> this.owner.grant(id, new Grant(false, 99, false)));
        assertFails("No group 99", () -> this.owner.grant(id, new Grant(true, 99, false)));
        assertFails("No user 4", () -> this.deleted.create("Bonds", "real", "EUR", null));
        assertFails("already have", () -> this.owner.create("bonds", "real", "EUR", null));
        assertFails("must not be a number", () -> this.owner.create("12", "real", "EUR", null));
        assertFails("Unknown currency", () -> this.owner.create("New", "real", "XXX", null));
        assertFails("No selection", () -> this.owner.create("New", "real", "EUR", "House"));
        assertFails("real or model", () -> this.owner.create("New", "other", "EUR", null));
    }

    @Test
    public void testSameNames() throws SQLException {
        long first = this.owner.create("Bonds", "real", "EUR", null);
        long other = this.second.create("Bonds", "real", "EUR", null);
        this.owner.grant(first, new Grant(false, 3, false));
        this.owner.grant(first, new Grant(false, 2, false));
        this.second.grant(other, new Grant(false, 3, false));

        assertEquals(other, this.second.find("Bonds").id());
        assertEquals(first, this.second.find(String.valueOf(first)).id());
        assertFails("Several users have shared a portfolio Bonds", () -> this.third.find("Bonds"));
    }

    // ---- Bookings ----

    @Test
    public void testPositions() throws SQLException {
        long id = this.owner.create("Mixed", "real", "EUR", null);
        load(id, """
                date,settlement,kind,instrument,quantity,price,accrued,fees,amount,currency,reference
                2026-12-01,,deposit,,,,,,200000,EUR,1
                2026-12-01,,deposit,USD,,,,,5000,,2
                2026-12-02,2026-12-04,buy,BOND,100000,95.5,2000,10,-97510,EUR,3
                2026-12-03,2026-12-07,sell,BOND,40000,96,810,,,,4
                2026-12-03,2026-12-07,buy,BILL,10000,99.1234567,,,,,5
                2026-12-03,,buy,FGBL,2,130.5,,5,,,6
                2026-12-04,,margin,FGBL,,,,,-400,,7
                2026-12-07,2026-12-08,buy,SHARE,10,50,,1,,,8
                2026-12-08,2026-12-10,dividend,SHARE,,,,,7.5,,9
                2026-12-09,,split,SHARE,30,,,,,,10
                2026-12-10,,fee,,,,,,-3,EUR,11
                2026-12-11,,exchange,,,,,,-900,EUR,12
                2026-12-11,,exchange,,,,,,1000,USD,13
                2026-12-20,2026-12-22,sell,SHARE,40,20,,,,,14
                """);

        List<Booking> bookings = this.owner.readBookings(id, TODAY, null);
        assertEquals(14, bookings.size());
        Positions positions = Positions.of(bookings, TODAY);
        assertEquals("Bond 2035 60000, Bill 2027 10000, Bund future 2", describe(positions));
        // 200000 - 97510 + 39210 - 9912.35 - 5 - 400 - 3 - 900
        assertAmount("130479.65", positions.cash().get("EUR"));
        assertAmount("6306.50", positions.cash().get("USD"));
        assertAmount("5506.50", positions.settledCash().get("USD"));
        assertEquals("Bond 2035 100000", describe(Positions.of(bookings, LocalDate.of(2026, 12, 2))));
        assertEquals(3, this.owner.readBookings(id, LocalDate.of(2026, 12, 2), null).size());
    }

    @Test
    public void testLoadAgain() throws SQLException {
        long id = this.owner.create("Mixed", "real", "EUR", null);
        String heading = "date;settlement;kind;instrument;quantity;price;accrued;reference;comment\n";
        String line = "02.12.2026;04.12.2026;buy;BOND;1.000,00;95,5;20;A1;\"first; with fees\"\n";
        assertEquals(new BookingFile.Result(1, 0), load(id, heading + line));
        assertEquals("first; with fees", this.owner.readBookings(id, TODAY, null).get(0).comment());
        assertEquals(new BookingFile.Result(1, 1), load(id, heading + line + line.replace("A1", "A2")));
        assertFails("Line 2: There is already a different booking A1", () -> load(id, heading + line.replace("95,5", "95,6")));
        // All errors are listed
        assertFails("Line 2: Not a number with a decimal comma: 95.500\nLine 3: Not a date: 31.11.2026",
                () -> load(id, heading + line.replace("95,5", "95.500") + line.replace("02.12", "31.11")));
        assertFails("Unknown heading", () -> load(id, "date,kind,ref\n"));
        assertFails("Unknown heading", () -> load(id, "date,kind\n"));
        assertFails("empty", () -> load(id, ""));
        assertFails("has 2 columns", () -> load(id, heading + "a;b\n"));
    }

    @Test
    public void testReversal() throws SQLException {
        long id = this.owner.create("Mixed", "real", "EUR", null);
        this.owner.book(id, money("1", "100"));
        this.owner.book(id, money("2", "50"));
        execute("UPDATE fimalib_data.tblPortfolioTransactions SET fldRecorded = '2026-12-01 10:00'");
        LocalDateTime before = LocalDateTime.now(ZoneOffset.UTC).minusSeconds(5);

        this.owner.reverse(id, "2", "typing error");
        assertEquals(List.of("1"), references(this.owner.readBookings(id, TODAY, null)));
        // The earlier state of knowledge stays available
        assertEquals(List.of("1", "2"), references(this.owner.readBookings(id, TODAY, before)));
        assertEquals(List.of(), this.owner.readBookings(id, TODAY, LocalDateTime.of(2026, 12, 1, 9, 0)));
        assertEquals(3, number("SELECT count(*) FROM fimalib_data.tblPortfolioTransactions"));
        assertEquals(100, number("SELECT sum(fldCashAmount) FROM fimalib_data.tblPortfolioTransactions"));

        assertFails("already reversed", () -> this.owner.reverse(id, "2", null));
        assertFails("No booking 3", () -> this.owner.reverse(id, "3", null));
        // The reference stays in use, so that loading the old file again does not bring the mistake back
        assertFalse(this.owner.book(id, money("2", "50")));
        assertEquals(List.of("1"), references(this.owner.readBookings(id, TODAY, null)));
    }

    @Test
    public void testInvalidBookings() throws SQLException {
        long id = this.owner.create("Mixed", "real", "EUR", null);
        String heading = "date,settlement,kind,instrument,quantity,price,accrued,amount,currency,reference\n";
        String[][] lines = {
            {"2026-12-02,2026-12-04,buy,NONE,1,1,,,,1", "no instrument with the code NONE"},
            {"2026-12-02,2026-12-04,buy,INDEX,1,1,,,,1", "cannot be held in a portfolio"},
            {"2026-12-02,2026-12-04,buy,BOND,1000,95,,,,1", "The accrued interest is missing"},
            {"2026-12-02,,buy,BOND,1000,95,0,,,1", "The settlement date is missing"},
            {"2026-12-02,2026-12-01,buy,BOND,1000,95,0,,,1", "before the trade date"},
            {"2026-12-02,2026-12-04,buy,BOND,-1000,95,0,,,1", "greater than 0"},
            {"2026-12-02,2026-12-04,buy,BOND,1000,,0,,,1", "The price is missing"},
            {"2026-12-02,2026-12-04,buy,BOND,1000,-95,0,,,1", "must not be negative"},
            {"2026-12-02,2026-12-04,buy,BOND,1000,95,0,,USD,1", "is in EUR, but the booking in USD"},
            {"2026-12-02,2026-12-04,buy,BOND,1000,95,0,950,,1", "The amount should be -950.00, but is 950"},
            {"2026-12-02,2026-12-04,buy,SHARE,1,95,1,,,1", "no accrued interest"},
            {"2026-12-02,,dividend,BOND,,,,5,,1", "does not fit"},
            {"2026-12-02,,coupon,BOND,,,,,,1", "The amount is missing"},
            {"2026-12-02,2026-12-04,coupon,BOND,,,,5,,1", "only one date"},
            {"2026-12-02,,coupon,BOND,1000,,,5,,1", "no quantity"},
            {"2026-12-02,,withdrawal,EUR,,,,5,,1", "less than 0"},
            {"2026-12-02,,deposit,BOND,1000,95,,5,,1", "no money is moved"},
            {"2026-12-02,,deposit,,,,,5,,1", "The instrument or the currency is missing"},
            {"2026-12-02,,deposit,EUR,,,,5,,", "The reference is missing"},
            {",,deposit,EUR,,,,5,,1", "The date is missing"},
            {"2026-12-02,,reversal,EUR,,,,5,,1", "reversal"},
        };
        for (String[] line : lines) assertFails(line[1], () -> load(id, heading + line[0] + "\n"));
        assertEquals(0, number("SELECT count(*) FROM fimalib_data.tblPortfolioTransactions"));
    }

    @Test
    public void testContracts() throws SQLException {
        long id = this.owner.create("Swaps", "real", "EUR", null);
        long other = this.owner.create("Other", "real", "EUR", null);
        String contracts = """
                name,kind,convention,start,end,rate,spread,payfixed
                Payer 2033,swap,EUR_EURIBOR_6M,2024-03-15,2033-03-15,0.025,0.001,true
                FRA 9x15,fra,EUR_EURIBOR_6M,2027-09-28,,0.02,,false
                Note 2033,floater,EUR_EURIBOR_6M,2024-03-15,2033-03-15,,0.004,
                """;
        assertEquals(new BookingFile.Result(3, 0), load(id, contracts));
        assertEquals(new BookingFile.Result(0, 3), load(id, contracts));
        assertFails("already has a different contract Payer 2033", () -> load(id, contracts.replace("0.025", "0.026")));
        assertEquals(new BookingFile.Result(3, 0), load(other, contracts.replace("0.025", "0.026")));

        load(id, """
                date,settlement,kind,instrument,quantity,price,accrued,amount,reference
                2024-03-13,,buy,Payer 2033,10000000,,,,1
                2026-12-02,,buy,FRA 9x15,5000000,,,-1200,2
                2026-12-02,2026-12-04,buy,Note 2033,1000,99.5,2,,3
                2026-03-16,,interest,Payer 2033,,,,-5000,4
                """);
        Positions positions = Positions.of(this.owner.readBookings(id, TODAY, null), TODAY);
        assertEquals("Payer 2033 10000000, FRA 9x15 5000000, Note 2033 1000", describe(positions));
        assertAmount("-7197", positions.cash().get("EUR"));

        // The contracts of one portfolio cannot be used in another one
        long swap = positions.quantities().keySet().iterator().next().id();
        assertEquals(0.025, this.owner.readContract(id, swap).rate());
        assertFails("No contract " + swap, () -> this.owner.readContract(other, swap));
        assertEquals(1000, this.owner.readContract(other, 1013).multiplier());
        assertEquals(3, number("SELECT count(*) FROM fimalib_static.tblInstruments WHERE fldDescription IN "
                + "('Swap', 'Forward rate agreement', 'Floating rate note') AND pkInstrumentID IN "
                + "(SELECT pkfkInstrumentID FROM fimalib_static.tblContracts WHERE fkPortfolioID = " + id + ")"));

        assertFails("No convention for swaps NONE", () -> load(id, contracts.replace("EUR_EURIBOR_6M", "NONE").replace("2033,", "2034,")));
        assertFails("The end is missing", () -> load(id, "name,kind,convention,start,rate,payfixed\nA,swap,EUR_EURIBOR_6M,2024-03-15,0.02,true\n"));
        assertFails("payfixed must be", () -> load(id, "name,kind,convention,start,rate\nA,swap,EUR_EURIBOR_6M,2024-03-15,0.02\n"));
        assertFails("must be swap, fra, floater, option", () -> load(id, "name,kind,convention,start\nA,future,EUR_EURIBOR_6M,2024-03-15\n"));
    }

    private static final String OPTIONS = """
            name,kind,convention,start,end,payfixed,underlying,type,style,premium,strike,expiry,multiplier
            Share put,option,,,,,SHARE,put,american,,45,2027-06-18,100
            Index call,option,,,,,INDEX,call,european,,20000,2027-06-18,5
            Bund call,option,,,,,FGBL,call,american,margined,131,2027-02-19,
            Bund put,option,,,,,FGBL,put,european,upfront,130,2027-02-19,1000
            Cap 2031,cap,EUR_EURIBOR_6M,2027-06-28,2031-12-28,,,,,,0.03,,
            Floor 2031,floor,EUR_EURIBOR_6M,2027-06-28,2031-12-28,,,,,,0.01,,
            Payer 1y5y,swaption,EUR_EURIBOR_6M,,2032-12-28,true,,,,,0.0275,2027-12-23,
            """;

    @Test
    public void testOptions() throws SQLException {
        long id = this.owner.create("Options", "real", "EUR", null);
        assertEquals(new BookingFile.Result(7, 0), load(id, OPTIONS));
        assertEquals(new BookingFile.Result(0, 7), load(id, OPTIONS));
        assertFails("already has a different contract Share put", () -> load(id, OPTIONS.replace(",45,", ",46,")));
        assertFails("already has a different contract Cap 2031", () -> load(id, OPTIONS.replace("0.03,", "0.031,")));

        load(id, """
                date,settlement,kind,instrument,quantity,price,fees,amount,reference
                2026-12-01,2026-12-02,buy,Share put,3,2.5,4,,1
                2026-12-01,,sell,Index call,2,300,,,2
                2026-12-01,,buy,Bund call,5,0.8,,,3
                2026-12-01,,buy,Bund put,1,0.5,,,4
                2026-12-01,,buy,Cap 2031,1000000,,,-9000,5
                2026-12-01,,sell,Floor 2031,1000000,,,2000,6
                2026-12-01,,buy,Payer 1y5y,1000000,,,-15000,7
                2026-12-02,,margin,Bund call,,,,150,8
                2026-12-03,,expiry,Index call,2,,,,9
                2026-12-03,,exercise,Share put,-1,,,,10
                2026-12-03,,exercise,Payer 1y5y,-1000000,,,12000,11
                2026-12-03,,exercise,Bund call,-2,,,,12
                """);
        Positions positions = Positions.of(this.owner.readBookings(id, TODAY, null), TODAY);
        assertEquals("Share put 2, Bund call 3, Bund put 1, Cap 2031 1000000, Floor 2031 -1000000", describe(positions));
        // Share in US dollars: 3 x 100 x 2.5 + 4
        assertAmount("-754", positions.cash().get("USD"));
        // 2 x 5 x 300 - 500 - 9000 + 2000 - 15000 + 150 + 12000, nothing for the margined option
        assertAmount("-7350", positions.cash().get("EUR"));

        Holding swaption = this.owner.readBookings(id, TODAY, null).get(6).holding();
        // Two business days after the expiry, without the Christmas holidays
        assertEquals(LocalDate.of(2027, 12, 27), this.owner.readContract(id, swaption.id()).start());
        assertEquals(0, number("SELECT count(*) FROM fimalib_static.tblInstruments WHERE fldDescription IN ('Share put', 'Cap 2031')"));
    }

    @Test
    public void testInvalidOptions() throws SQLException {
        long id = this.owner.create("Options", "real", "EUR", null);
        String heading = "name,kind,convention,start,end,rate,payfixed,underlying,type,style,premium,strike,expiry,multiplier\n";
        String[][] lines = {
            {"A,option,,,,,,NONE,put,american,,45,2027-06-18,100", "No underlying with the code NONE"},
            {"A,option,,,,,,BOND,put,american,,45,2027-06-18,100", "must be a share, an equity index or a future"},
            {"A,option,,,,,,SHARE,put,american,,45,2027-06-18,", "The multiplier is missing"},
            {"A,option,,,,,,SHARE,put,american,margined,45,2027-06-18,100", "Only options on futures have a margined premium"},
            {"A,option,,,,,,SHARE,put,bermudan,,45,2027-06-18,100", "The style must be european or american, but is bermudan"},
            {"A,option,,,,,,SHARE,,american,,45,2027-06-18,100", "The type must be call or put"},
            {"A,option,,,,,,SHARE,put,american,,0,2027-06-18,100", "greater than 0"},
            {"A,option,,,,,,FGBL,put,american,,130,2027-02-19,", "The premium must be upfront or margined"},
            {"A,option,,,,,,FGBL,put,american,margined,130,2027-02-19,100", "must be that of the future"},
            {"A,option,,,,,,FGBL,put,american,margined,130,2027-03-19,", "after the last trading day"},
            {"A,option,EUR_EURIBOR_6M,,,,,SHARE,put,american,,45,2027-06-18,100", "An option has no convention"},
            {"A,cap,EUR_EURIBOR_6M,2027-06-28,2031-12-28,,,,,,,,,", "The strike is missing"},
            {"A,cap,EUR_ESTR_OIS,2027-06-28,2031-12-28,,,,,,,0.03,,", "need a term rate"},
            {"A,cap,EUR_EURIBOR_6M,2027-06-28,,,,,,,,0.03,,", "The end is missing"},
            {"A,cap,EUR_EURIBOR_6M,2027-06-28,2031-12-28,,,,,,,0.03,2027-01-01,", "caps and floors have none"},
            {"A,cap,EUR_EURIBOR_6M,2027-06-28,2031-12-28,0.02,,,,,,0.03,,", "no rate"},
            {"A,swaption,EUR_EURIBOR_6M,,2032-12-28,,true,,,,,0.03,,", "A swaption needs an expiry"},
            {"A,swaption,EUR_EURIBOR_6M,,2032-12-28,,,,,,,0.03,2027-12-23,", "payfixed must be"},
            {"A,swaption,EUR_EURIBOR_6M,2027-12-01,2032-12-28,,true,,,,,0.03,2027-12-23,", "before the option expires"},
            {"A,swap,EUR_EURIBOR_6M,2027-12-01,2032-12-28,0.02,true,,,,,0.03,,", "Only options have a strike"},
        };
        for (String[] line : lines) assertFails(line[1], () -> load(id, heading + line[0] + "\n"));

        load(id, OPTIONS);
        String bookings = "date,kind,instrument,quantity,price,amount,reference\n";
        lines = new String[][] {
            {"2026-12-01,buy,Share put,3,,,1", "The price is missing"},
            {"2026-12-01,buy,Share put,3,2.5,-7.5,1", "The amount should be -750.00"},
            {"2026-12-01,buy,Cap 2031,1000000,,,1", "Enter the premium, or 0"},
            {"2026-12-01,margin,Bund put,,,100,1", "does not fit"},
            {"2026-12-01,interest,Payer 1y5y,,,100,1", "does not fit"},
            {"2026-12-01,exercise,Cap 2031,-1000000,,,1", "does not fit"},
            {"2026-12-01,exercise,Bund call,-1,,100,1", "no money is moved"},
            {"2026-12-01,expiry,Share put,-1,,100,1", "no money is moved"},
            {"2026-12-01,expiry,Share put,,,,1", "The change of the quantity is missing"},
            {"2026-12-01,deposit,Bund call,1,,,1", "The price is missing"},
        };
        for (String[] line : lines) assertFails(line[1], () -> load(id, bookings + line[0] + "\n"));
    }

    // ---- Program ----

    @Test
    public void testProgram(@TempDir Path directory) throws Exception {
        String created = Main.run(this.owner, "create", "Bonds", "EUR");
        assertTrue(created.matches("Portfolio \\d+ created"), created);
        Path file = Files.writeString(directory.resolve("bookings.csv"), "date,kind,amount,currency,reference\n2026-12-01,deposit,100,EUR,1\n");
        assertEquals("1 added, 0 unchanged", Main.run(this.owner, "load", "Bonds", file.toString()));
        assertEquals("Bonds shared with group 1 (read)", Main.run(this.owner, "share", "Bonds", "group", "1", "read"));
        assertTrue(Main.run(this.second, "list").endsWith("\tBonds\tEUR\treal\tread"));
        assertEquals("holder\tnumber\taccess\ngroup\t1\tread", Main.run(this.owner, "access", "Bonds"));
        assertEquals("instrument\tkind\tquantity\tcurrency\tpaid\nCash\tcash\t100\tEUR\t100", Main.run(this.second, "positions", "Bonds", "2026-12-21"));
        assertTrue(Main.run(this.second, "bookings", "Bonds", "2026-12-21").contains("\tdeposit\t"));
        assertFails("only read", () -> Main.run(this.second, "reverse", "Bonds", "1"));
        assertEquals("Booking 1 reversed", Main.run(this.owner, "reverse", "Bonds", "1"));
        assertEquals("Bonds no longer shared with group 1", Main.run(this.owner, "unshare", "Bonds", "group", "1"));
        assertFails("Usage", () -> Main.run(this.owner, "delete", "Bonds"));
        assertFails("Expected user or group", () -> Main.run(this.owner, "share", "Bonds", "all", "1", "read"));
    }

    // ---- Helpers ----

    private BookingFile.Result load(long id, String file) throws SQLException {
        return BookingFile.load(this.owner, id, file.getBytes(StandardCharsets.UTF_8));
    }

    private static BookingRequest money(String reference, String amount) {
        return new BookingRequest(LocalDate.of(2026, 12, 1), null, BookingKind.DEPOSIT, null, null, null, null, null, new BigDecimal(amount),
                "EUR", reference, null);
    }

    private static Contract swap(String name) {
        return new Contract(name, InstrumentKind.SWAP, "EUR_EURIBOR_6M", LocalDate.of(2024, 3, 15), LocalDate.of(2033, 3, 15), 0.025, 0, true, 0);
    }

    private static List<String> references(List<Booking> bookings) {
        return bookings.stream().map(Booking::reference).toList();
    }

    private static String describe(Positions positions) {
        return String.join(", ", positions.quantities().entrySet().stream()
                .map(entry -> entry.getKey().name() + " " + entry.getValue().stripTrailingZeros().toPlainString()).toList());
    }

    private static void assertAmount(String expected, BigDecimal actual) {
        assertEquals(0, new BigDecimal(expected).compareTo(actual), "Expected " + expected + ", but was " + actual);
    }

    private static void assertFails(String message, Executable task) {
        PortfolioException ex = assertThrows(PortfolioException.class, task);
        assertTrue(ex.getMessage().contains(message), ex.getMessage());
    }

    private static void execute(String sql) throws SQLException {
        try (Statement statement = connection.createStatement()) {
            statement.execute(sql);
        }
    }

    private static String text(String sql) throws SQLException {
        try (Statement statement = connection.createStatement(); ResultSet result = statement.executeQuery(sql)) {
            result.next();
            return result.getString(1);
        }
    }

    private static int number(String sql) throws SQLException {
        return new BigDecimal(text(sql)).intValue();
    }
}
