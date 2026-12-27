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

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.SortedMap;
import java.util.TreeMap;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import org.fimalib.calc.cal.daycount.DAct_365;
import org.fimalib.instrument.curve.CurveInterpolationException;
import org.fimalib.instrument.curve.SvenssonCurveInterpolator;
import org.fimalib.review.Entry.Recorder;

/**
 * Reads time series and curves for one reviewer and stores the reviews.
 * 
 * The reviewer only sees sources for which one of the own groups has the right
 * to confirm and which are licensed for the reviewer. Nobody can approve values
 * that the same person has recorded, except with the right confirmOwn. These
 * reviews are marked as decided without a second person.
 * 
 * Transactions are controlled by the caller. Only the methods that say so write
 * to the database.
 * 
 * @author Peter Werno
 */
public final class ReviewStore {
    private static final int CHUNK = 200;
    /** Terms at which curves with parameters are compared and shown. */
    private static final double[] TERMS = {1.0, 2.0, 5.0, 10.0, 20.0, 30.0};
    /** A run that has not finished after this time was aborted. */
    private static final int MAX_RUN_HOURS = 6;

    private interface RowReader<T> {
        T read(ResultSet row) throws SQLException;
    }

    /** Receives an object with its values in the order of their dates. */
    public interface Visitor {
        void visit(ReviewObject object, List<Entry> entries) throws SQLException;
    }

    /**
     * Number of values by what happened to them.
     * 
     * @param done values with a new review
     * @param sole how many of them had no second person
     * @param flagged not approved, because a person has to decide about them one by one
     * @param own not approved, because the reviewer has recorded them
     * @param unknown not approved, because it is unknown who has provided them
     * @param changed not approved, because they are newer than what the reviewer has seen
     */
    public record Result(int done, int sole, int flagged, int own, int unknown, int changed) {
    }

    private record Run(LocalDateTime finished, Recorder recorder) {
    }

    private record Review(LocalDate from, LocalDate to, int level, LocalDateTime time, Long sourceId, Entry.Decision decision) {
        boolean covers(ReviewObject object, LocalDate date, LocalDateTime recorded) {
            return (this.sourceId == null || !object.curve() || this.sourceId == object.sourceId())
                    && (this.from == null || !this.from.isAfter(date)) && (this.to == null || !this.to.isBefore(date))
                    && !this.time.isBefore(recorded);
        }
    }

    private record Version(LocalDate date, int version, SortedMap<Double, Double> values, String status, LocalDateTime recorded, long runId) {
    }

    private final Connection connection;
    private final long userId;
    private final Map<Long, Run> runs = new HashMap<>();

    /**
     * @param connection (Connection) the FiMaLib database
     * @param userId (long) the number of the reviewer in tblUsers. The caller
     * has to make sure that it is really this user.
     */
    public ReviewStore(Connection connection, long userId) {
        this.connection = connection;
        this.userId = userId;
    }

    /** Returns the current time in UTC. What is recorded later is not covered by an approval for this time. */
    public static LocalDateTime now() {
        return LocalDateTime.now(ZoneOffset.UTC).truncatedTo(ChronoUnit.MICROS);
    }

    // ---- Reading ----

    /** Returns the time series and curves of a selection that the reviewer may see. */
    public List<ReviewObject> find(Selection selection) throws SQLException {
        List<ReviewObject> objects = new ArrayList<>();
        Map<Long, Boolean> prices = this.sources("price");
        if (selection.curveId() == null && !prices.isEmpty()) {
            objects.addAll(this.select("""
                    SELECT s.pkSeriesID, s.fldSeriesName, d.pkDataSourceID, d.fldSourceName, s.fkIndicatorID, i.fldIndicatorCode,
                        ifnull(c.fldCountryCode, g.fldGroupCode) AS fldArea, s.fldMeasure, s.fldFrequency, s.fldUnit
                    FROM fimalib_data.tblSeries s
                    JOIN fimalib_static.tblDataSources d ON d.pkDataSourceID = s.fkDataSourceID
                    LEFT JOIN fimalib_static.tblIndicators i ON i.pkIndicatorID = s.fkIndicatorID
                    LEFT JOIN fimalib_static.tblCountries c ON c.pkfkInstrumentID = s.fkInstrumentID
                    LEFT JOIN fimalib_static.tblCountryGroups g ON g.pkfkInstrumentID = s.fkInstrumentID
                    WHERE (? IS NULL OR s.fkDataSourceID = ?) AND (? IS NULL OR s.pkSeriesID = ?) AND (? IS NULL OR i.fldIndicatorCode = ?)
                      AND (? IS NULL OR ifnull(c.fldCountryCode, g.fldGroupCode) = ?) AND s.fkDataSourceID IN (""" + join(prices.keySet()) + """
                    ) ORDER BY d.pkDataSourceID, s.fkIndicatorID, s.fldFrequency, fldArea, s.fldSeriesName, s.pkSeriesID""",
                    row -> new ReviewObject(false, row.getLong(1), row.getString(2), row.getLong(3), row.getString(4),
                            row.getObject(5, Long.class), row.getString(6), row.getString(7), row.getString(8), row.getString(9), row.getString(10),
                            prices.get(row.getLong(3))),
                    selection.sourceId(), selection.sourceId(), selection.seriesId(), selection.seriesId(), selection.indicator(),
                    selection.indicator(), selection.area(), selection.area()));
        }
        Map<Long, Boolean> curves = this.sources("curve");
        if (selection.seriesId() == null && selection.indicator() == null && !curves.isEmpty()) {
            objects.addAll(this.select("""
                    SELECT x.fkCurveID, i.fldDescription, d.pkDataSourceID, d.fldSourceName, c.fldCurveKind
                    FROM (SELECT DISTINCT fkCurveID, fkDataSourceID FROM fimalib_data.tblCurveSnapshots) x
                    JOIN fimalib_static.tblCurves c ON c.pkfkInstrumentID = x.fkCurveID
                    JOIN fimalib_static.tblInstruments i ON i.pkInstrumentID = x.fkCurveID
                    JOIN fimalib_static.tblDataSources d ON d.pkDataSourceID = x.fkDataSourceID
                    WHERE (? IS NULL OR x.fkDataSourceID = ?) AND (? IS NULL OR x.fkCurveID = ?) AND x.fkDataSourceID IN (""" + join(curves.keySet()) + """
                    ) ORDER BY d.pkDataSourceID, i.fldDescription, x.fkCurveID""",
                    row -> new ReviewObject(true, row.getLong(1), row.getString(2), row.getLong(3), row.getString(4), null, null, null,
                            row.getString(5), "daily", "rate", curves.get(row.getLong(3))),
                    selection.sourceId(), selection.sourceId(), selection.curveId(), selection.curveId()));
        }
        if (objects.isEmpty()) throw new ReviewException("Nothing found that you may review");

        return objects;
    }

    /**
     * Returns the sources the reviewer may review, and whether this is possible
     * without a second person. The right confirm without a source counts for all
     * sources that are licensed for everybody, confirmOwn without a source for all
     * sources that are licensed for the reviewer.
     */
    private Map<Long, Boolean> sources(String area) throws SQLException {
        LocalDate today = now().toLocalDate();
        Map<Long, Boolean> sources = new HashMap<>();
        this.select("""
                SELECT d.pkDataSourceID, max(r.fldAction = 'confirmOwn') FROM fimalib_static.tblDataSources d
                JOIN fimalib_static.tblLicenceSources s ON s.pkfkDataSourceID = d.pkDataSourceID
                JOIN fimalib_static.tblLicences l ON l.pkLicenceID = s.pkfkLicenceID
                JOIN fimalib_static.tblLicenceUsages x ON x.pkfkLicenceID = l.pkLicenceID AND x.pkUsage = 'display'
                JOIN fimalib_user.tblUsers u ON u.pkUserID = ? AND u.fldUserKind = 'person' AND u.fldDeleted IS NULL
                JOIN fimalib_user.tblUserGroups m ON m.pkfkUserID = u.pkUserID
                JOIN fimalib_user.tblGroupRights r ON r.fkGroupID = m.pkfkGroupID AND r.fldArea = ? AND r.fldAction IN ('confirm', 'confirmOwn')
                    AND r.fldMinQuality <= 2
                WHERE d.fldActive AND l.fldStartDate <= ? AND (l.fldEndDate IS NULL OR l.fldEndDate >= ?)
                  AND (r.fldDataSourceID = d.pkDataSourceID OR (r.fldDataSourceID IS NULL AND (l.fldAllGroups OR r.fldAction = 'confirmOwn')))
                  AND (l.fldAllGroups OR EXISTS (SELECT 1 FROM fimalib_static.tblLicenceGroups g
                      JOIN fimalib_user.tblUserGroups n ON n.pkfkGroupID = g.pkGroupID
                      WHERE g.pkfkLicenceID = l.pkLicenceID AND n.pkfkUserID = u.pkUserID))
                GROUP BY d.pkDataSourceID""",
                row -> sources.put(row.getLong(1), row.getBoolean(2)), this.userId, area, today, today);

        return sources;
    }

    private static String join(Collection<Long> ids) {
        return ids.stream().map(String::valueOf).collect(Collectors.joining(","));
    }

    /**
     * Reads the latest versions of all values with their quality and the
     * findings of the checks. Large selections are read in parts.
     */
    public void read(Selection selection, Visitor visitor) throws SQLException {
        Map<List<Object>, List<ReviewObject>> groups = new LinkedHashMap<>();
        int number = 0;
        for (ReviewObject object : this.find(selection)) {
            // Countries are compared, therefore all series of an indicator are read together
            groups.computeIfAbsent(object.curve() ? List.of("curve", object.key()) : object.indicatorId() == null ? List.of("series", number++ / CHUNK)
                    : List.of(object.sourceId(), object.indicatorId(), object.frequency()), key -> new ArrayList<>()).add(object);
        }
        for (List<ReviewObject> group : groups.values()) {
            ReviewObject first = group.get(0);
            Collection<ReviewObject> loaded = first.indicatorId() == null || (selection.area() == null && selection.seriesId() == null) ? group
                    : this.find(new Selection(first.sourceId(), first.indicator(), null, null, null)).stream()
                            .filter(object -> object.frequency().equals(first.frequency())).toList();
            Map<ReviewObject, List<Entry>> entries = first.curve() ? Map.of(first, this.readCurve(first)) : this.readSeries(loaded);
            Checks.check(entries);
            for (ReviewObject object : group) visitor.visit(object, entries.get(object));
        }
    }

    private Map<ReviewObject, List<Entry>> readSeries(Collection<ReviewObject> objects) throws SQLException {
        String ids = join(objects.stream().map(ReviewObject::id).toList());
        Map<Long, List<Version>> versions = new HashMap<>();
        this.select("SELECT pkSeriesID, pkValueDate, pkVersion, fldValue, fldStatus, fldRecorded, fkRunID FROM fimalib_data.tblSeriesValues "
                + "WHERE pkSeriesID IN (" + ids + ") ORDER BY pkSeriesID, pkValueDate, pkVersion DESC",
                row -> versions.computeIfAbsent(row.getLong(1), id -> new ArrayList<>()).add(new Version(row.getObject(2, LocalDate.class),
                        row.getInt(3), row.getBigDecimal(4) == null || row.getString(5).equals("withdrawn") ? new TreeMap<>()
                                : new TreeMap<>(Map.of(0.0, row.getDouble(4))),
                        row.getString(5), row.getObject(6, LocalDateTime.class), row.getLong(7))));
        Map<Long, List<Review>> reviews = this.readReviews("series", "fkSeriesID", ids);
        Map<ReviewObject, List<Entry>> entries = new LinkedHashMap<>();
        for (ReviewObject object : objects) {
            entries.put(object, this.latest(object, versions.getOrDefault(object.id(), List.of()), reviews.getOrDefault(object.id(), List.of())));
        }

        return entries;
    }

    private List<Entry> readCurve(ReviewObject curve) throws SQLException {
        Map<String, TreeMap<Double, Double>> points = new HashMap<>();
        this.select("""
                SELECT s.pkSnapshotID, p.pkTerm, p.fldValue FROM fimalib_data.tblCurveSnapshots s
                JOIN fimalib_data.tblCurvePoints p ON p.pkfkSnapshotID = s.pkSnapshotID AND p.pkSecondAxis = 0
                WHERE s.fkCurveID = ? AND s.fkDataSourceID = ?""",
                row -> points.computeIfAbsent(row.getString(1), id -> new TreeMap<>()).put(row.getDouble(2), row.getDouble(3)),
                curve.id(), curve.sourceId());
        Map<String, Map<String, Double>> parameters = new HashMap<>();
        this.select("""
                SELECT s.pkSnapshotID, p.pkParameter, p.fldValue FROM fimalib_data.tblCurveSnapshots s
                JOIN fimalib_data.tblCurveParameters p ON p.pkfkSnapshotID = s.pkSnapshotID
                WHERE s.fkCurveID = ? AND s.fkDataSourceID = ?""",
                row -> parameters.computeIfAbsent(row.getString(1), id -> new HashMap<>()).put(row.getString(2), row.getDouble(3)),
                curve.id(), curve.sourceId());
        for (Map.Entry<String, Map<String, Double>> entry : parameters.entrySet()) points.put(entry.getKey(), rates(entry.getValue()));

        List<Version> versions = this.select("""
                SELECT fldCurveDate, fldVersion, pkSnapshotID, fldRecorded, fkRunID FROM fimalib_data.tblCurveSnapshots
                WHERE fkCurveID = ? AND fkDataSourceID = ? ORDER BY fldCurveDate, fldVersion DESC""",
                row -> new Version(row.getObject(1, LocalDate.class), row.getInt(2), points.getOrDefault(row.getString(3), new TreeMap<>()),
                        "", row.getObject(4, LocalDateTime.class), row.getLong(5)),
                curve.id(), curve.sourceId());

        return this.latest(curve, versions, this.readReviews("curve", "fkCurveID", String.valueOf(curve.id())).getOrDefault(curve.id(), List.of()));
    }

    private static TreeMap<Double, Double> rates(Map<String, Double> parameters) {
        TreeMap<Double, Double> rates = new TreeMap<>();
        try {
            double tau1 = parameters.getOrDefault("tau1", Double.NaN);
            SvenssonCurveInterpolator curve = new SvenssonCurveInterpolator(parameters.getOrDefault("beta0", Double.NaN),
                    parameters.getOrDefault("beta1", Double.NaN), parameters.getOrDefault("beta2", Double.NaN),
                    parameters.getOrDefault("beta3", 0.0), tau1, parameters.getOrDefault("tau2", tau1), new DAct_365());
            for (double term : TERMS) rates.put(term, curve.getRate(term));
        }
        catch (CurveInterpolationException ex) {
            throw new ReviewException("A curve has wrong parameters " + parameters, ex);
        }

        return rates;
    }

    /** Keeps the latest version of each date. The versions are ordered by date, the latest one comes first. */
    private List<Entry> latest(ReviewObject object, List<Version> versions, List<Review> reviews) throws SQLException {
        List<Entry> entries = new ArrayList<>();
        for (int i = 0; i < versions.size();) {
            Version version = versions.get(i);
            Review review = review(object, version, reviews);
            int quality = review == null ? Entry.SILVER : review.level;
            SortedMap<Double, Double> approved = null;
            for (i++; i < versions.size() && versions.get(i).date.equals(version.date); i++) {
                if (approved == null && quality != Entry.GOLD) {
                    Review earlier = review(object, versions.get(i), reviews);
                    if (earlier != null && earlier.level == Entry.GOLD && !versions.get(i).values.isEmpty()) approved = versions.get(i).values;
                }
            }
            Run run = this.run(version.runId);
            entries.add(new Entry(version.date, version.version, version.values, version.status, version.recorded, run.finished, run.recorder,
                    quality, approved, review == null ? null : review.decision, null));
        }

        return entries;
    }

    /** The latest review after the recording counts, as for scripts. The reviews are ordered, the latest one comes first. */
    private static Review review(ReviewObject object, Version version, List<Review> reviews) {
        for (Review review : reviews) {
            if (review.covers(object, version.date, version.recorded)) return review;
        }

        return null;
    }

    private Map<Long, List<Review>> readReviews(String area, String column, String ids) throws SQLException {
        Map<Long, List<Review>> reviews = new HashMap<>();
        this.select("SELECT " + column + ", fldFromDate, fldToDate, fldLevel, fldReviewed, fkDataSourceID, fldReviewUserID, fldSoleDecision "
                + "FROM fimalib_static.tblQualityReviews "
                + "WHERE fldDataArea = ? AND " + column + " IN (" + ids + ") ORDER BY fldReviewed DESC, pkReviewID DESC",
                row -> reviews.computeIfAbsent(row.getLong(1), id -> new ArrayList<>()).add(new Review(row.getObject(2, LocalDate.class),
                        row.getObject(3, LocalDate.class), row.getInt(4), row.getObject(5, LocalDateTime.class), row.getObject(6, Long.class),
                        new Entry.Decision(row.getLong(7), row.getBoolean(8)))),
                area);

        return reviews;
    }

    /**
     * Imports from the address of the source run with a technical account. If
     * this account has read a file, nobody knows who provided it.
     */
    private Run run(long id) throws SQLException {
        Run run = this.runs.get(id);
        if (run == null) {
            run = this.select("""
                    SELECT r.fldFinished, r.fldUserID, u.fldUserKind = 'technical' AND ifnull(r.fldParameters, '') LIKE 'https://%',
                        u.fldUserKind = 'person'
                    FROM fimalib_data.tblRuns r LEFT JOIN fimalib_user.tblUsers u ON u.pkUserID = r.fldUserID WHERE r.pkRunID = ?""",
                    row -> new Run(row.getObject(1, LocalDateTime.class), row.getBoolean(3) ? new Recorder(null, true)
                            : row.getBoolean(4) ? new Recorder(row.getLong(2), false) : Recorder.UNKNOWN), id)
                    .stream().findFirst().orElse(new Run(null, Recorder.UNKNOWN));
            this.runs.put(id, run);
        }

        return run;
    }

    // ---- Reviews ----

    /**
     * Approves the silver values of a period without a finding as gold. Writes
     * to the database.
     * 
     * @param seen (LocalDateTime) when the reviewer looked at the values (UTC).
     * Newer ones are left out.
     * @param from (LocalDate) the first date, or null
     * @param to (LocalDate) the last date, or null
     * @param comment (String) a remark, or null
     */
    public Result approve(Selection selection, LocalDateTime seen, LocalDate from, LocalDate to, String comment) throws SQLException {
        return this.approve(selection, seen, from, to, comment, false);
    }

    /**
     * Approves only the values of a period that the checks have found, or that
     * somebody has marked as suspicious or rejected. Each value gets a review of
     * its own with the finding. Writes to the database.
     * 
     * @param comment (String) why the values are correct
     */
    public Result approveFlagged(Selection selection, LocalDateTime seen, LocalDate from, LocalDate to, String comment) throws SQLException {
        checkComment(comment);
        checkPeriod(from, to);
        return this.approve(selection, seen, from, to, comment, true);
    }

    private Result approve(Selection selection, LocalDateTime seen, LocalDate from, LocalDate to, String comment, boolean flagged)
            throws SQLException {
        if (seen.isAfter(now())) throw new ReviewException("The state " + seen + " is in the future");

        return this.review(selection, from, to, Entry.GOLD, comment, seen, flagged ? Entry::flagged : Entry::open, !flagged);
    }

    /**
     * Marks values as suspicious. Scripts do not use them any more until they
     * are approved or corrected. Writes to the database.
     * 
     * @param comment (String) the reason
     */
    public Result suspect(Selection selection, LocalDate from, LocalDate to, String comment) throws SQLException {
        return this.mark(selection, from, to, Entry.SUSPICIOUS, comment);
    }

    /**
     * Rejects values. This has the same effect as suspicious, but says that the
     * values are wrong. Writes to the database.
     * 
     * @param comment (String) the reason
     */
    public Result reject(Selection selection, LocalDate from, LocalDate to, String comment) throws SQLException {
        return this.mark(selection, from, to, Entry.REJECTED, comment);
    }

    /**
     * Withdraws earlier reviews, so that the values are silver again. Nobody can
     * do this for own values that were marked as suspicious or rejected, except
     * with the right confirmOwn. Writes
     * to the database.
     * 
     * @param comment (String) the reason
     */
    public Result reset(Selection selection, LocalDate from, LocalDate to, String comment) throws SQLException {
        return this.mark(selection, from, to, Entry.SILVER, comment);
    }

    private Result mark(Selection selection, LocalDate from, LocalDate to, int level, String comment) throws SQLException {
        checkComment(comment);
        checkPeriod(from, to);
        return this.review(selection, from, to, level, comment, null, entry -> !entry.withdrawn() && entry.quality() != level, false);
    }

    /** Adds one review for each uninterrupted sequence of values, so that it never covers a value in between. */
    private Result review(Selection selection, LocalDate from, LocalDate to, int level, String comment, LocalDateTime seen,
            Predicate<Entry> wanted, boolean countFlagged) throws SQLException {
        this.checkNoImport();
        int[] counts = new int[6];
        this.read(selection, (object, entries) -> {
            Entry first = null;
            Entry last = null;
            boolean firstSole = false;
            for (Entry entry : entries) {
                boolean inPeriod = (from == null || !entry.date().isBefore(from)) && (to == null || !entry.date().isAfter(to));
                boolean chosen = inPeriod && wanted.test(entry);
                if (inPeriod && countFlagged && entry.flagged()) counts[2]++;
                if (chosen && level > entry.quality() && !entry.allowsApprovalBy(this.userId, object)) {
                    counts[entry.recorder().userId() == null ? 4 : 3]++;
                    chosen = false;
                }
                if (chosen && seen != null && (entry.visible() == null || entry.visible().isAfter(seen) || entry.recorded().isAfter(seen))) {
                    counts[5]++;
                    chosen = false;
                }
                boolean sole = level > entry.quality() && !entry.recorder().differsFrom(this.userId);
                // The finding belongs to one value only
                if (first != null && (!chosen || sole != firstSole || entry.finding() != null || last.finding() != null)) {
                    this.insert(object, first, last, level, firstSole, comment);
                    first = null;
                }
                if (!chosen) continue;

                counts[0]++;
                if (sole) counts[1]++;
                if (first == null) first = entry;
                firstSole = sole;
                last = entry;
            }
            if (first != null) this.insert(object, first, last, level, firstSole, comment);
        });

        return new Result(counts[0], counts[1], counts[2], counts[3], counts[4], counts[5]);
    }

    private void insert(ReviewObject object, Entry first, Entry last, int level, boolean sole, String comment) throws SQLException {
        String text = first.finding() == null ? comment : comment + " [" + first.finding() + "]";
        try (PreparedStatement statement = this.connection.prepareStatement("""
                INSERT INTO fimalib_static.tblQualityReviews (fldDataArea, fkSeriesID, fkCurveID, fkDataSourceID, fldFromDate, fldToDate,
                    fldLevel, fldReviewed, fldReviewUserID, fldSoleDecision, fldComment) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)""")) {
            Object[] values = {object.curve() ? "curve" : "series", object.curve() ? null : object.id(), object.curve() ? object.id() : null,
                object.sourceId(), first.date(), last.date(), level, now(), this.userId, sole, text};
            for (int i = 0; i < values.length; i++) statement.setObject(i + 1, values[i]);
            statement.executeUpdate();
        }
    }

    /**
     * A review covers what was recorded before it. The values of an import that
     * is still running are recorded, but cannot be seen yet.
     */
    private void checkNoImport() throws SQLException {
        List<String> running = this.select("""
                SELECT p.fldProcedureName FROM fimalib_data.tblRuns r
                JOIN fimalib_static.tblProcedureVersions v ON v.pkProcedureVersionID = r.fkProcedureVersionID
                JOIN fimalib_static.tblProcedures p ON p.pkProcedureID = v.fkProcedureID
                WHERE r.fldStatus = 'running' AND r.fldStarted > ? LIMIT 1""", row -> row.getString(1), now().minusHours(MAX_RUN_HOURS));
        if (!running.isEmpty()) {
            throw new ReviewException("The import " + running.get(0) + " is still running, try again when it has finished. If it was aborted, "
                    + "wait " + MAX_RUN_HOURS + " hours or set its fldStatus in tblRuns to stopped");
        }
    }

    private static void checkComment(String comment) {
        if (comment == null || comment.isBlank()) throw new ReviewException("A comment is needed");
    }

    private static void checkPeriod(LocalDate from, LocalDate to) {
        if (from == null || to == null) throw new ReviewException("The first and the last date are needed");
    }

    private <T> List<T> select(String sql, RowReader<T> reader, Object... parameters) throws SQLException {
        try (PreparedStatement statement = this.connection.prepareStatement(sql)) {
            for (int i = 0; i < parameters.length; i++) statement.setObject(i + 1, parameters[i]);
            try (ResultSet result = statement.executeQuery()) {
                List<T> rows = new ArrayList<>();
                while (result.next()) rows.add(reader.read(result));
                return rows;
            }
        }
    }
}
