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
package org.fimalib.review;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import org.fimalib.review.ReviewStore.Result;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.api.function.Executable;

/**
 * Tests the reviews with invented data on a real MariaDB server, see README.md
 * of fimalib-db for the setup. Every test is rolled back.
 * 
 * @author Peter Werno
 */
@EnabledIfEnvironmentVariable(named = "FIMALIB_TEST_DB_URL", matches = ".+")
public class ReviewStoreTest {
    /**
     * Users 1 and 2 may confirm everything, 3 has no right, 4 is deleted, 5 is the
     * technical account. Source 1 is public, source 2 licensed for group 1 only,
     * source 3 has no licence. Runs: 1 automatic, 2 by user 1, 3 a file without a
     * person, 4 automatic. Series 1 has a jump on 5 March.
     */
    private static final String SAMPLE = """
            INSERT INTO fimalib_user.tblUsers (pkUserID,fldUserKind,fldCreated,fldDeleted) VALUES
                (1,'person','2026-01-01',NULL),(2,'person','2026-01-01',NULL),(3,'person','2026-01-01',NULL),
                (4,'person','2026-01-01','2026-06-01'),(5,'technical','2026-01-01',NULL);
            INSERT INTO fimalib_user.tblGroups (pkGroupID,fldGroupName) VALUES (1,'Reviewers'),(2,'Readers');
            INSERT INTO fimalib_user.tblUserGroups (pkfkUserID,pkfkGroupID) VALUES (1,1),(2,1),(3,2),(4,1),(5,1);
            INSERT INTO fimalib_user.tblGroupRights (fkGroupID,fldArea,fldDataSourceID,fldAction,fldMinQuality) VALUES
                (1,'price',NULL,'confirm',2),(1,'curve',NULL,'confirm',2),(2,'price',NULL,'read',2);
            INSERT INTO fimalib_static.tblDataSources (pkDataSourceID,fldSourceName,fldSourceKind,fldActive) VALUES
                (1,'Public','public',1),(2,'Own','own',1),(3,'Unlicensed','public',1);
            INSERT INTO fimalib_static.tblLicences (pkLicenceID,fldLicenceName,fldStartDate,fldAllGroups,fldDerivedRule,fldEndAction) VALUES
                (1,'Free','2026-01-01',1,'free','block'),(2,'Internal','2026-01-01',0,'internal','block');
            INSERT INTO fimalib_static.tblLicenceSources (pkfkLicenceID,pkfkDataSourceID) VALUES (1,1),(2,2);
            INSERT INTO fimalib_static.tblLicenceUsages (pkfkLicenceID,pkUsage) VALUES (1,'display'),(2,'display');
            INSERT INTO fimalib_static.tblLicenceGroups (pkfkLicenceID,pkGroupID) VALUES (2,1);
            INSERT INTO fimalib_static.tblInstruments (pkInstrumentID,fkInstrumentTypeID,fldDescription,fldOrigin,fldStatus) VALUES
                (1010,24,'Share','local','active'),(1020,13,'Curve','local','active');
            INSERT INTO fimalib_static.tblCurves (pkfkInstrumentID,fldCurveKind,fldCompounding,fldDaycount,fldInterpolation,fldExtrapolation) VALUES
                (1020,'zero','annual','ACT_365','svensson','none');
            INSERT INTO fimalib_static.tblProcedures (pkProcedureID,fldProcedureName,fldKind,fldPurpose) VALUES (1,'Test import','import','import');
            INSERT INTO fimalib_static.tblProcedureVersions (pkProcedureVersionID,fkProcedureID,fldVersion,fldChecksum) VALUES (1,1,1,'x');
            INSERT INTO fimalib_data.tblRuns (pkRunID,fkProcedureVersionID,fldUserID,fldStarted,fldFinished,fldStatus,fldSoftwareVersion,fldParameters) VALUES
                (1,1,5,'2026-03-10 10:00','2026-03-10 10:05','ok','1','https://example.org/a'),
                (2,1,1,'2026-03-10 10:00','2026-03-10 10:05','ok','1','own.csv'),
                (3,1,5,'2026-03-10 10:00','2026-03-10 10:05','ok','1','old.csv'),
                (4,1,5,'2026-03-20 10:00','2026-03-20 10:05','ok','1','https://example.org/b');
            INSERT INTO fimalib_data.tblSeries (pkSeriesID,fkInstrumentID,fldSeriesName,fkDataSourceID,fldMeasure,fldFrequency,fldUnit) VALUES
                (1,1010,'Public price',1,'close','daily','perUnit'),
                (2,1010,'Own price',2,'close','daily','perUnit'),
                (3,1010,'Unlicensed price',3,'close','daily','perUnit');
            INSERT INTO fimalib_data.tblSeriesValues (pkSeriesID,pkValueDate,pkVersion,fldValue,fldRecorded,fldStatus,fkRunID) VALUES
                (1,'2026-03-02',1,100,'2026-03-10 10:01','final',1),(1,'2026-03-03',1,101,'2026-03-10 10:01','final',1),
                (1,'2026-03-04',1,100,'2026-03-10 10:01','final',1),(1,'2026-03-05',1,150,'2026-03-10 10:01','final',1),
                (1,'2026-03-06',1,151,'2026-03-10 10:01','final',1),(1,'2026-03-09',1,NULL,'2026-03-10 10:01','withdrawn',1),
                (2,'2026-03-02',1,50,'2026-03-10 10:01','final',2),(2,'2026-03-03',1,51,'2026-03-10 10:01','final',3),
                (3,'2026-03-02',1,10,'2026-03-10 10:01','final',1);
            INSERT INTO fimalib_data.tblCurveSnapshots (pkSnapshotID,fkCurveID,fldCurveDate,fkDataSourceID,fldVersion,fldRecorded,fkRunID) VALUES
                ('00000000-0000-7000-8000-000000000001',1020,'2026-03-02',1,1,'2026-03-10 10:01',1),
                ('00000000-0000-7000-8000-000000000002',1020,'2026-03-03',1,1,'2026-03-10 10:01',1);
            INSERT INTO fimalib_data.tblCurveParameters (pkfkSnapshotID,pkParameter,fldValue)
            SELECT s.pkSnapshotID, p.pkParameter, p.fldValue FROM fimalib_data.tblCurveSnapshots s JOIN (
                SELECT 'beta0' AS pkParameter, 0.03 AS fldValue UNION SELECT 'beta1', 0 UNION SELECT 'beta2', 0
                UNION SELECT 'beta3', 0 UNION SELECT 'tau1', 2 UNION SELECT 'tau2', 5) p;
            """;

    /** Quality of each latest version as scripts see it, the same rule as in MarketData. */
    private static final String SCRIPT_QUALITY = """
            SELECT group_concat(ifnull((SELECT r.fldLevel FROM fimalib_static.tblQualityReviews r
                WHERE r.fldDataArea = 'series' AND r.fkSeriesID = v.pkSeriesID
                  AND (r.fldFromDate IS NULL OR r.fldFromDate <= v.pkValueDate) AND (r.fldToDate IS NULL OR r.fldToDate >= v.pkValueDate)
                  AND r.fldReviewed >= v.fldRecorded ORDER BY r.fldReviewed DESC, r.pkReviewID DESC LIMIT 1), 2)
                ORDER BY v.pkValueDate SEPARATOR ' ')
            FROM fimalib_data.tblSeriesValues v WHERE v.fldStatus <> 'withdrawn' AND v.pkSeriesID = 1 AND v.pkVersion =
                (SELECT max(x.pkVersion) FROM fimalib_data.tblSeriesValues x WHERE x.pkSeriesID = v.pkSeriesID AND x.pkValueDate = v.pkValueDate)""";

    private static final Selection PUBLIC = Selection.parse("series:1");
    private static final Selection OWN = Selection.parse("series:2");
    private static final LocalDate FIRST = LocalDate.of(2026, 3, 2);
    private static final LocalDate JUMP = LocalDate.of(2026, 3, 5);
    private static final LocalDate LAST = LocalDate.of(2026, 3, 31);
    private static final LocalDateTime SEEN = LocalDateTime.of(2026, 3, 15, 0, 0);

    private static Connection connection;
    private static boolean installed;

    private final ReviewStore first = new ReviewStore(connection, 1);
    private final ReviewStore second = new ReviewStore(connection, 2);

    @BeforeAll
    public static void install() throws Exception {
        connection = DriverManager.getConnection(System.getenv("FIMALIB_TEST_DB_URL"));
        // Never touch an existing installation: only what this test creates is dropped later
        assertEquals("0", text("SELECT count(*) FROM information_schema.schemata WHERE schema_name LIKE 'fimalib%'"),
                "The test server already has a FiMaLib database");
        installed = true;
        for (int minor = 0; minor <= 13; minor++) {
            try (InputStream in = ReviewStoreTest.class.getResourceAsStream("/org/fimalib/db/schema-1." + minor + ".0.sql")) {
                run(new String(in.readAllBytes(), StandardCharsets.UTF_8));
            }
        }
        run(SAMPLE);
        connection.setAutoCommit(false);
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
    public void testOnlySourcesWithRightAndLicence() throws SQLException {
        assertEquals(List.of("series:1", "curve:1020/1"), keys(this.first));

        execute("INSERT INTO fimalib_user.tblGroupRights (fkGroupID,fldArea,fldDataSourceID,fldAction,fldMinQuality) VALUES (1,'price',2,'confirm',2),(1,'price',3,'confirm',2)");
        assertEquals(List.of("series:1", "series:2", "curve:1020/1"), keys(this.first));

        execute("DELETE FROM fimalib_static.tblLicenceGroups");
        assertEquals(List.of("series:1", "curve:1020/1"), keys(this.first));

        // No right, deleted, technical
        for (long user : new long[] {3, 4, 5, 6}) {
            assertFails("Nothing found that you may review", () -> new ReviewStore(connection, user).find(Selection.ALL));
            assertFails("Nothing found", () -> new ReviewStore(connection, user).approve(PUBLIC, SEEN, null, null, null));
        }
        assertFails("Nothing found", () -> this.first.reject(Selection.parse("series:3"), FIRST, LAST, "x"));
    }

    // ---- Approval ----

    /** The jump stays silver, although the values before and after it are approved. */
    @Test
    public void testApproveLeavesOutFindings() throws SQLException {
        assertEquals(new Result(4, 0, 1, 0, 0, 0), this.first.approve(PUBLIC, SEEN, null, null, null));
        assertEquals("3 3 3 2 3", text(SCRIPT_QUALITY));
        assertEquals("3 3 3 2 3", qualities(PUBLIC));
        assertEquals("2026-03-02 2026-03-04, 2026-03-06 2026-03-06", text(
                "SELECT group_concat(concat(fldFromDate, ' ', fldToDate) ORDER BY pkReviewID SEPARATOR ', ') FROM fimalib_static.tblQualityReviews"));

        assertEquals(new Result(0, 0, 1, 0, 0, 0), this.first.approve(PUBLIC, SEEN, null, null, null));

        assertEquals(new Result(1, 0, 0, 0, 0, 0), this.first.approveFlagged(PUBLIC, SEEN, FIRST, LAST, "Checked"));
        assertEquals("3 3 3 3 3", text(SCRIPT_QUALITY));
        assertEquals("Checked [jump from 100]", text("SELECT fldComment FROM fimalib_static.tblQualityReviews ORDER BY pkReviewID DESC LIMIT 1"));
    }

    @Test
    public void testApprovePeriod() throws SQLException {
        assertEquals(new Result(2, 0, 0, 0, 0, 0), this.first.approve(PUBLIC, SEEN, LocalDate.of(2026, 3, 3), LocalDate.of(2026, 3, 4), "Ok"));
        assertEquals("2 3 3 2 2", text(SCRIPT_QUALITY));
    }

    @Test
    public void testCorrectionIsSilverAgain() throws SQLException {
        this.first.approve(PUBLIC, SEEN, null, null, null);
        execute("INSERT INTO fimalib_data.tblSeriesValues (pkSeriesID,pkValueDate,pkVersion,fldValue,fldRecorded,fldStatus,fkRunID) "
                + "VALUES (1,'2026-03-03',2,100.5,'" + ReviewStore.now() + "','final',4)");
        assertEquals("3 2 3 2 3", text(SCRIPT_QUALITY));
        assertEquals("3 2 3 2 3", qualities(PUBLIC));
        // The earlier version stays gold for scripts
        assertEquals(101.0, entries(PUBLIC).get(1).approved().get(0.0));
    }

    /** Values that were stored after the reviewer has looked are left out. */
    @Test
    public void testNewerValuesAreLeftOut() throws SQLException {
        execute("INSERT INTO fimalib_data.tblSeriesValues (pkSeriesID,pkValueDate,pkVersion,fldValue,fldRecorded,fldStatus,fkRunID) "
                + "VALUES (1,'2026-03-03',2,100.5,'2026-03-20 10:01','final',4)");
        assertEquals(new Result(3, 0, 1, 0, 0, 1), this.first.approve(PUBLIC, SEEN, null, null, null));
        assertEquals("3 2 3 2 3", text(SCRIPT_QUALITY));
        // Recorded before, but committed by the run only at 10:05
        assertEquals(1, this.first.approve(PUBLIC, LocalDateTime.of(2026, 3, 20, 10, 3), null, null, null).changed());
        assertEquals(1, this.first.approve(PUBLIC, LocalDateTime.of(2026, 3, 20, 10, 5), null, null, null).done());
        assertFails("in the future", () -> this.first.approve(PUBLIC, ReviewStore.now().plusHours(1), null, null, null));
    }

    /** User 1 recorded the first value, nobody knows who recorded the second one. */
    @Test
    public void testFourEyes() throws SQLException {
        execute("INSERT INTO fimalib_user.tblGroupRights (fkGroupID,fldArea,fldDataSourceID,fldAction,fldMinQuality) VALUES (1,'price',2,'confirm',2)");
        assertEquals(new Result(0, 0, 0, 1, 1, 0), this.first.approve(OWN, SEEN, null, null, null));
        assertEquals(new Result(1, 0, 0, 0, 1, 0), this.second.approve(OWN, SEEN, null, null, null));

        // Everybody may lower the quality, but not undo this for own values
        assertEquals(new Result(2, 0, 0, 0, 0, 0), this.first.reject(OWN, FIRST, LAST, "Wrong"));
        assertEquals("0 0", qualities(OWN));
        assertEquals(new Result(0, 0, 0, 1, 1, 0), this.first.reset(OWN, FIRST, LAST, "Correct"));
        assertEquals(new Result(0, 0, 0, 1, 1, 0), this.first.approveFlagged(OWN, SEEN, FIRST, LAST, "Correct"));
        assertEquals(new Result(1, 0, 0, 0, 1, 0), this.second.reset(OWN, FIRST, LAST, "Correct"));
    }

    /** User 1 decides alone, and the reviews say so. For user 2 nothing changes. */
    @Test
    public void testSoleDecision() throws SQLException {
        execute("INSERT INTO fimalib_user.tblGroups (pkGroupID,fldGroupName) VALUES (3,'Owner')");
        execute("INSERT INTO fimalib_user.tblUserGroups (pkfkUserID,pkfkGroupID) VALUES (1,3)");
        execute("INSERT INTO fimalib_user.tblGroupRights (fkGroupID,fldArea,fldAction,fldMinQuality) VALUES (3,'price','confirmOwn',2)");
        execute("INSERT INTO fimalib_data.tblSeriesValues (pkSeriesID,pkValueDate,pkVersion,fldValue,fldRecorded,fldStatus,fkRunID) "
                + "VALUES (2,'2026-03-04',1,50,'2026-03-10 10:01','final',1),(2,'2026-03-05',1,90,'2026-03-10 10:01','final',2)");
        // Without a source, the right covers source 2, but still not source 3 without a licence
        assertEquals(List.of("series:1", "series:2", "curve:1020/1"), keys(this.first));
        assertEquals(List.of("series:1", "curve:1020/1"), keys(this.second));
        assertTrue(Main.run(connection, 1, "overview", "series:2").contains("\t4\t0\t3\t1\t0\n"));

        // Conspicuous values still need their own decision. The value of the import has two pairs of eyes
        assertEquals(new Result(3, 2, 1, 0, 0, 0), this.first.approve(OWN, SEEN, null, null, null));
        assertEquals(new Result(1, 1, 0, 0, 0, 0), this.first.approveFlagged(OWN, SEEN, FIRST, LAST, "Checked"));
        assertEquals("02-03 1, 04-04 0, 05-05 1", text("SELECT group_concat(concat(date_format(fldFromDate, '%d'), '-', "
                + "date_format(fldToDate, '%d'), ' ', fldSoleDecision) ORDER BY pkReviewID SEPARATOR ', ') FROM fimalib_static.tblQualityReviews"));
        String show = Main.run(connection, 1, "show", "series:2");
        assertTrue(show.contains("gold\t\t2026-03-10T10:01\tuser 1\tuser 1 alone\t"), show);
        assertTrue(show.contains("gold\t\t2026-03-10T10:01\timport\tuser 1\t"), show);

        assertEquals(new Result(4, 0, 0, 0, 0, 0), this.first.reject(OWN, FIRST, LAST, "Wrong"));
        assertEquals(new Result(4, 3, 0, 0, 0, 0), this.first.reset(OWN, FIRST, LAST, "Correct"));
        assertEquals(new Result(4, 0, 1, 0, 0, 0), this.first.approve(PUBLIC, SEEN, null, null, null));
    }

    @Test
    public void testSuspectAndReject() throws SQLException {
        assertEquals(1, this.first.suspect(PUBLIC, JUMP, JUMP, "Ask the source").done());
        assertEquals("2 2 2 1 2", text(SCRIPT_QUALITY));
        assertEquals(1, this.first.reject(PUBLIC, JUMP, JUMP, "Typing error").done());
        assertEquals("2 2 2 0 2", text(SCRIPT_QUALITY));
        // An approval of the whole series does not touch it
        assertEquals(new Result(4, 0, 1, 0, 0, 0), this.first.approve(PUBLIC, SEEN, null, null, null));
        assertEquals("3 3 3 0 3", text(SCRIPT_QUALITY));
        assertEquals(5, this.first.reset(PUBLIC, FIRST, LAST, "Start again").done());
        assertEquals("2 2 2 2 2", text(SCRIPT_QUALITY));

        assertFails("A comment is needed", () -> this.first.reject(PUBLIC, FIRST, LAST, " "));
        assertFails("The first and the last date are needed", () -> this.first.approveFlagged(PUBLIC, SEEN, null, null, "x"));
    }

    /** What an import has recorded but not committed would be covered unseen. */
    @Test
    public void testRunningImport() throws SQLException {
        execute("INSERT INTO fimalib_data.tblRuns (pkRunID,fkProcedureVersionID,fldUserID,fldStarted,fldStatus,fldSoftwareVersion) VALUES (9,1,5,'"
                + ReviewStore.now().minusHours(1) + "','running','1')");
        assertFails("Test import is still running", () -> this.first.approve(PUBLIC, SEEN, null, null, null));
        execute("UPDATE fimalib_data.tblRuns SET fldStarted = '" + ReviewStore.now().minusHours(7) + "' WHERE pkRunID = 9");
        assertEquals(4, this.first.approve(PUBLIC, SEEN, null, null, null).done());
    }

    @Test
    public void testCurve() throws SQLException {
        Selection curve = Selection.parse("curve:1020");
        assertEquals(0.03, entries(curve).get(0).values().get(10.0), 1e-12);
        assertEquals(new Result(2, 0, 0, 0, 0, 0), this.first.approve(curve, SEEN, null, null, null));
        assertEquals("3 3", qualities(curve));
        assertEquals("curve 1020 1 2026-03-02 2026-03-03 3 1", text("SELECT concat_ws(' ', fldDataArea, fkCurveID, fkDataSourceID, "
                + "fldFromDate, fldToDate, fldLevel, fldReviewUserID) FROM fimalib_static.tblQualityReviews"));
    }

    // ---- Command line ----

    @Test
    public void testCommands() throws SQLException {
        String overview = Main.run(connection, 1, "overview");
        assertTrue(overview.contains("source:1\tclose\tPublic\t5\t0\t4\t1\t0\n"), overview);
        assertTrue(overview.contains("curve:1020/1\tCurve\tPublic\t2\t0\t2\t0\t0\n"), overview);
        String state = overview.substring(overview.indexOf("State: ") + 7);

        String flagged = Main.run(connection, 1, "flagged", "all");
        assertTrue(flagged.contains("series:1\tPublic price\t2026-03-05\t150\tPublic\tsilver\tjump from 100"), flagged);
        assertEquals("4 values approved\n1 left out, conspicuous: see flagged", Main.run(connection, 1, "approve", "series:1", state));
        assertEquals("1 values approved", Main.run(connection, 1, "approve-flagged", "series:1", state, "2026-03-05", "2026-03-05", "Checked"));
        String show = Main.run(connection, 1, "show", "series:1", "2026-03-05", "2026-03-05");
        assertTrue(show.contains("2026-03-05\t1\t150\tPublic\tfinal\tgold\t\t2026-03-10T10:01\timport\tuser 1\tjump from 100"), show);
        assertFalse(show.contains("2026-03-04"), show);
        assertFalse(Main.run(connection, 1, "flagged", "all").contains("2026-03-05"));

        assertFails("2 time series and curves match", () -> Main.run(connection, 1, "show", "all"));
        assertFails("Usage", () -> Main.run(connection, 1, "approve", "all"));
        assertFails("Usage", () -> Main.run(connection, 1, "delete", "all"));
        assertFails("Not a date", () -> Main.run(connection, 1, "show", "series:1", "yesterday"));
        assertFails("Not a state", () -> Main.run(connection, 1, "approve", "series:1", "2026-03-05"));
    }

    // ---- Helpers ----

    private static List<String> keys(ReviewStore store) throws SQLException {
        return store.find(Selection.ALL).stream().map(ReviewObject::key).toList();
    }

    private List<Entry> entries(Selection selection) throws SQLException {
        List<Entry> entries = new ArrayList<>();
        this.first.read(selection, (object, list) -> entries.addAll(list));
        return entries;
    }

    private String qualities(Selection selection) throws SQLException {
        return String.join(" ", this.entries(selection).stream().filter(entry -> !entry.withdrawn())
                .map(entry -> String.valueOf(entry.quality())).toList());
    }

    private static void assertFails(String message, Executable task) {
        String actual = assertThrows(ReviewException.class, task).getMessage();
        assertTrue(actual.contains(message), actual);
    }

    private static void run(String script) throws SQLException {
        for (String sql : script.replaceAll("(?m)^--.*$", "").split(";\\s*(\\n|$)")) {
            if (!sql.isBlank()) execute(sql);
        }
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
}
