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

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.Month;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Collectors;
import javax.sql.DataSource;
import org.fimalib.db.BondReader;
import org.fimalib.db.SwapConventionReader;
import org.fimalib.instrument.Bond;
import org.fimalib.instrument.BondException;
import org.fimalib.instrument.InflationIndex;
import org.fimalib.instrument.InflationLinkedBond;
import org.fimalib.instrument.SwapConvention;
import org.fimalib.instrument.equity.CorporateAction;
import org.fimalib.instrument.equity.PriceHistory;
import org.fimalib.portfolio.PortfolioException;
import org.fimalib.portfolio.PortfolioStore;
import org.fimalib.script.ScriptException;
import org.fimalib.script.ScriptRun;
import org.fimalib.script.SourceReference;

/**
 * Reads market data for one run of a script. All commands of the run see the
 * same state of the database, and the transaction is read only.
 * 
 * @author Peter Werno
 */
final class MarketData implements AutoCloseable {
    private static final int MAX_BONDS = 10_000;
    private static final int MAX_DERIVED_CURVES = 10_000;
    private static final int MAX_QUERY_SECONDS = 86_400;
    /** Limits of the period in which price indices are read */
    private static final LocalDate FIRST_LEVEL = LocalDate.of(1900, 1, 1);
    private static final LocalDate LAST_LEVEL = LocalDate.of(9999, 12, 31);

    /** Quality of a time series value v: latest review after its recording, otherwise silver. */
    private static final String QUALITY = """
            ifnull((SELECT r.fldLevel FROM fimalib_static.tblQualityReviews r
              WHERE r.fldDataArea = 'series' AND r.fkSeriesID = v.pkSeriesID
                AND (r.fldFromDate IS NULL OR r.fldFromDate <= v.pkValueDate)
                AND (r.fldToDate IS NULL OR r.fldToDate >= v.pkValueDate)
                AND r.fldReviewed >= v.fldRecorded AND r.fldReviewed <= ?
              ORDER BY r.fldReviewed DESC, r.pkReviewID DESC LIMIT 1), 2)
            """;

    /** The same for a state s of a curve. A review can be limited to one source. */
    private static final String CURVE_QUALITY = """
            ifnull((SELECT r.fldLevel FROM fimalib_static.tblQualityReviews r
              WHERE r.fldDataArea = 'curve' AND r.fkCurveID = s.fkCurveID
                AND (r.fkDataSourceID IS NULL OR r.fkDataSourceID = s.fkDataSourceID)
                AND (r.fldFromDate IS NULL OR r.fldFromDate <= s.fldCurveDate)
                AND (r.fldToDate IS NULL OR r.fldToDate >= s.fldCurveDate)
                AND r.fldReviewed >= s.fldRecorded AND r.fldReviewed <= ?
              ORDER BY r.fldReviewed DESC, r.pkReviewID DESC LIMIT 1), 2)
            """;

    /**
     * @param tradeDate the date of the trades and prices
     * @param knownAt only data recorded up to this time (UTC) is used
     */
    record Context(LocalDate tradeDate, LocalDateTime knownAt) {
    }

    private record Source(long id, String name) {
    }

    private record Series(long id, Source source, String priceType, String closing, String venue, Long currency) {
        @Override
        public String toString() {
            return this.source.name + (this.priceType == null ? "" : ", " + this.priceType)
                    + (this.closing == null ? "" : ", " + this.closing) + (this.venue == null ? "" : ", " + this.venue);
        }
    }

    /** One step of a selection. Missing criteria are null. */
    private record Rule(Long sourceId, String source, String closing, String priceType, int minQuality, long maxAge) {
        boolean accepts(Series series) {
            return (this.sourceId == null || this.sourceId == series.source.id)
                    && (this.source == null || this.source.equals(series.source.name))
                    && (this.closing == null || this.closing.equals(series.closing))
                    && (this.priceType == null || this.priceType.equals(series.priceType));
        }
    }

    private record Priority(long sourceId, LocalDate start, LocalDate end, int rank) {
    }

    private record BondKey(long id, long sourceId) {
    }

    private record DerivedCurve(CurveData curve, LocalDate tradeDate) {
    }

    private record IndexKey(long index, LocalDateTime knownAt) {
    }

    private record CurveKey(CurveFilter filter, Context context) {
    }

    interface PortfolioReader<T> {
        T read(PortfolioStore portfolios) throws SQLException;
    }

    private interface RowReader<T> {
        T read(ResultSet row) throws SQLException;
    }

    private final ScriptRun run;
    private final long userId;
    private final LocalDateTime start = LocalDateTime.now(ZoneOffset.UTC);
    private final Connection connection;
    private final BondReader reader;
    private final SwapConventionReader swapReader;
    private final PortfolioStore portfolios;
    /** The sources this user may use */
    private final Map<Long, SourceReference> licensed;
    private final Map<Long, List<Source>> bondSources = cache();
    private final Map<BondKey, BondData> bonds = cache();
    private final Map<CurveKey, CurveData> curves = cache();
    private final Map<IndexKey, IndexData> indices = cache();
    private final Map<Long, Set<Long>> indexSources = new HashMap<>();
    /** The curves the script derived from quotes. The number of the first one is -1 */
    private final List<DerivedCurve> derivedCurves = new ArrayList<>();
    private List<Priority> priorities;
    private Context context;

    MarketData(DataSource dataSource, long userId, ScriptRun run) {
        this.run = run;
        this.userId = userId;
        Connection opened = null;
        try {
            opened = dataSource.getConnection();
            this.connection = opened;
            try (Statement statement = opened.createStatement()) {
                statement.execute("SET TRANSACTION ISOLATION LEVEL REPEATABLE READ");
                statement.execute("START TRANSACTION WITH CONSISTENT SNAPSHOT, READ ONLY");
            }
            this.reader = new BondReader(opened);
            this.swapReader = new SwapConventionReader(opened, this.reader);
            this.portfolios = new PortfolioStore(opened, userId);
            this.licensed = this.readLicensedSources();
        }
        catch (SQLException | RuntimeException ex) {
            if (opened != null) {
                try {
                    opened.close();
                }
                catch (SQLException closing) {
                    ex.addSuppressed(closing);
                }
            }
            throw ex instanceof SQLException sql ? failure(sql) : (RuntimeException) ex;
        }
    }

    private static <K, V> Map<K, V> cache() {
        return new LinkedHashMap<>(16, 0.75f, true) {
            private static final long serialVersionUID = 1L;

            @Override
            protected boolean removeEldestEntry(Map.Entry<K, V> eldest) {
                return this.size() > MAX_BONDS;
            }
        };
    }

    @Override
    public void close() throws SQLException {
        try (Connection closing = this.connection; Statement statement = closing.createStatement()) {
            statement.execute("ROLLBACK");
        }
    }

    /**
     * Sets the trade date and the state of knowledge for the following commands.
     * 
     * @param knownAt (LocalDateTime) the time in UTC, null for the start of the run
     * @return the context before
     */
    Context enter(LocalDate tradeDate, LocalDateTime knownAt) {
        Context before = this.context;
        this.context = new Context(tradeDate, knownAt == null ? this.start : knownAt);
        return before;
    }

    void leave(Context before) {
        this.context = before;
    }

    LocalDate getTradeDate() {
        return this.context.tradeDate;
    }

    /**
     * The values of a script can be shown to the user, therefore the licence
     * must permit both, calculating and displaying. It has to be valid today.
     */
    private Map<Long, SourceReference> readLicensedSources() throws SQLException {
        LocalDate today = this.start.toLocalDate();
        Map<Long, SourceReference> sources = new HashMap<>();
        this.query("""
                SELECT d.pkDataSourceID, d.fldSourceName, d.fldURL,
                    group_concat(DISTINCT nullif(l.fldAttribution, '') ORDER BY l.pkLicenceID SEPARATOR '; ')
                FROM fimalib_static.tblLicences l
                JOIN fimalib_static.tblLicenceSources s ON s.pkfkLicenceID = l.pkLicenceID
                JOIN fimalib_static.tblDataSources d ON d.pkDataSourceID = s.pkfkDataSourceID AND d.fldActive
                WHERE l.fldStartDate <= ? AND (l.fldEndDate IS NULL OR l.fldEndDate >= ?)
                  AND (SELECT count(*) FROM fimalib_static.tblLicenceUsages u
                       WHERE u.pkfkLicenceID = l.pkLicenceID AND u.pkUsage IN ('calculate', 'display')) = 2
                  AND EXISTS (SELECT 1 FROM fimalib_user.tblUsers x WHERE x.pkUserID = ? AND x.fldDeleted IS NULL)
                  AND (l.fldAllGroups OR EXISTS (SELECT 1 FROM fimalib_static.tblLicenceGroups g
                      JOIN fimalib_user.tblUserGroups m ON m.pkfkGroupID = g.pkGroupID
                      WHERE g.pkfkLicenceID = l.pkLicenceID AND m.pkfkUserID = ?))
                GROUP BY d.pkDataSourceID, d.fldSourceName, d.fldURL""",
                row -> sources.put(row.getLong(1), new SourceReference(row.getString(2), row.getString(3), row.getString(4))),
                today, today, this.userId, this.userId);

        return sources;
    }

    /**
     * Returns the sources this user may use, or fails if there are only others.
     */
    private List<Source> accessible(Collection<Source> sources) {
        List<Source> result = sources.stream().filter(source -> this.licensed.containsKey(source.id)).toList();
        if (result.isEmpty()) {
            throw new ScriptException("No access, the user has no valid licence for: "
                    + sources.stream().map(Source::name).distinct().collect(Collectors.joining("; ")));
        }

        return result;
    }

    /** Returns the name of a source this user may use. A curve derived by the script has none. */
    String sourceName(long source) {
        SourceReference reference = this.licensed.get(source);
        return reference == null ? "" : reference.name();
    }

    /** The result of the script names every source it got data from. */
    private void use(long source) {
        this.run.addSource(this.licensed.get(source));
    }

    // ---- Instruments and bonds ----

    long findCode(String code) {
        return this.single("code " + code, this.select("""
                SELECT DISTINCT fkInstrumentID FROM fimalib_static.tblInstrumentCodes
                WHERE fldCode = ? AND (fldStartDate IS NULL OR fldStartDate <= ?)
                  AND (fldEndDate IS NULL OR fldEndDate >= ?) LIMIT 2""",
                row -> row.getLong(1), code, this.context.tradeDate, this.context.tradeDate));
    }

    long findName(String name) {
        return this.single("name " + name, this.select(
                """
                SELECT i.pkInstrumentID FROM fimalib_static.tblInstruments i
                JOIN fimalib_static.tblInstrumentTypes t ON t.pkInstrumentTypeID = i.fkInstrumentTypeID
                WHERE i.fldDescription = ? AND t.fldFamily <> 'portfolio' AND NOT EXISTS (SELECT 1 FROM fimalib_static.tblContracts c
                    WHERE c.pkfkInstrumentID = i.pkInstrumentID AND c.fkPortfolioID IS NOT NULL) LIMIT 2""",
                row -> row.getLong(1), name));
    }

    private long single(String description, List<Long> found) {
        if (found.isEmpty()) throw new ScriptException("No instrument with the " + description);
        if (found.size() > 1) throw new ScriptException("More than one instrument with the " + description);

        return found.get(0);
    }

    /**
     * Finds the bonds that are outstanding on the trade date and that
     * FiMaLib can value, in the order of their maturity.
     *
     * @param inflation (boolean) true for inflation linked bonds, false for all
     * others
     */
    List<Long> findBonds(boolean inflation, String country, String currency, LocalDate maturityFrom, LocalDate maturityTo, String source) {
        if (this.licensed.isEmpty()) return List.of();

        String sources = this.licensed.keySet().stream().map(String::valueOf).collect(Collectors.joining(","));
        LocalDate date = this.context.tradeDate;
        List<BondKey> found = this.select("""
                SELECT b.pkfkInstrumentID, b.pkfkDataSourceID
                FROM fimalib_static.tblBonds b
                JOIN fimalib_static.tblDataSources d ON d.pkDataSourceID = b.pkfkDataSourceID
                JOIN fimalib_static.tblLegs l USING (pkfkInstrumentID, pkfkDataSourceID)
                JOIN fimalib_static.tblLegPeriods p ON p.pkfkInstrumentID = l.pkfkInstrumentID
                    AND p.pkfkDataSourceID = l.pkfkDataSourceID AND p.pkfkLegNumber = l.pkLegNumber
                JOIN fimalib_static.tblCurrencies c ON c.pkfkInstrumentID = l.fkCurrencyID
                WHERE b.pkfkDataSourceID IN (""" + sources + """
                ) AND (l.fkFirstPaymentSourceID IS NULL OR l.fkFirstPaymentSourceID IN (""" + sources + """
                )) AND b.fkConventionID IS NOT NULL
                  AND NOT EXISTS (SELECT 1 FROM fimalib_static.tblExerciseRights x
                      WHERE x.fkInstrumentID = b.pkfkInstrumentID AND x.fkDataSourceID = b.pkfkDataSourceID)
                  AND l.fldInterestStart <= ? AND l.fldEndDate > ?
                  AND (? IS NULL OR l.fldEndDate >= ?) AND (? IS NULL OR l.fldEndDate <= ?)
                  AND (? IS NULL OR c.fldISOCode = ?) AND (? IS NULL OR d.fldSourceName = ?)
                  AND (? IS NULL OR EXISTS (SELECT 1 FROM fimalib_static.tblLegalEntities e
                      JOIN fimalib_static.tblCountries k ON k.pkfkInstrumentID = e.fkCountryID
                      WHERE e.pkfkInstrumentID = b.fkIssuerID AND k.fldCountryCode = ?))
                GROUP BY b.pkfkInstrumentID, b.pkfkDataSourceID
                HAVING count(*) = 1 AND min(p.fldRateKind IN (""" + (inflation ? "'inflation'" : "'fixed', 'zero'") + """
                )) = 1
                ORDER BY min(l.fldEndDate), b.pkfkInstrumentID""", row -> new BondKey(row.getLong(1), row.getLong(2)),
                date, date, maturityFrom, maturityFrom, maturityTo, maturityTo, currency, currency, source, source,
                country, country);
        found.forEach(bond -> this.use(bond.sourceId));

        return found.stream().map(BondKey::id).distinct().toList();
    }

    BondData readBond(long id, String sourceName) {
        List<Source> sources = this.bondSources.get(id);
        if (sources == null) {
            sources = this.select("""
                    SELECT d.pkDataSourceID, d.fldSourceName FROM fimalib_static.tblBonds b
                    JOIN fimalib_static.tblDataSources d ON d.pkDataSourceID = b.pkfkDataSourceID
                    WHERE b.pkfkInstrumentID = ?""", row -> new Source(row.getLong(1), row.getString(2)), id);
            this.bondSources.put(id, sources);
        }
        List<Source> matching = sources.stream()
                .filter(source -> sourceName == null || sourceName.equals(source.name)).toList();
        if (matching.isEmpty()) {
            throw new ScriptException("Bond " + id + " is unknown" + (sourceName == null ? "" : " to " + sourceName));
        }

        BondKey key = new BondKey(id, this.bestSource(id, this.accessible(matching)));
        BondData bond = this.bonds.get(key);
        if (bond == null) {
            String name = this.select("SELECT fldDescription FROM fimalib_static.tblInstruments WHERE pkInstrumentID = ?",
                    row -> row.getString(1), id).get(0);
            List<Source> further = this.select("""
                    SELECT DISTINCT d.pkDataSourceID, d.fldSourceName FROM fimalib_static.tblLegs l
                    JOIN fimalib_static.tblDataSources d ON d.pkDataSourceID = l.fkFirstPaymentSourceID
                    WHERE l.pkfkInstrumentID = ? AND l.pkfkDataSourceID = ?""",
                    row -> new Source(row.getLong(1), row.getString(2)), id, key.sourceId);
            // Without the first payment the values would be wrong, so every source needs a licence
            further.forEach(source -> this.accessible(List.of(source)));
            try {
                Bond terms = this.reader.readBond(id, key.sourceId);
                bond = new BondData(name, further.stream().map(Source::id).toList(), terms, this.reader.readConvention(id, key.sourceId),
                        terms instanceof InflationLinkedBond ? this.readIndexId(name, id, key.sourceId) : null);
            }
            catch (BondException ex) {
                throw new ScriptException(name + ": " + ex.getMessage(), 0, ex);
            }
            catch (SQLException ex) {
                throw failure(ex);
            }
            this.bonds.put(key, bond);
        }
        this.use(key.sourceId);
        bond.furtherSources().forEach(this::use);

        return bond;
    }

    private Long readIndexId(String name, long bond, long source) {
        Long index = this.select("""
                SELECT fkReferenceID FROM fimalib_static.tblLegPeriods WHERE pkfkInstrumentID = ? AND pkfkDataSourceID = ?""",
                row -> row.getObject(1, Long.class), bond, source).get(0);
        if (index == null) throw new ScriptException(name + " has no price index");

        return index;
    }

    /**
     * @param source the name of the source
     */
    record IndexData(InflationIndex index, String source) {
    }

    /**
     * Returns the price index of an inflation linked bond as it was known on the
     * trade date. The level of a month counts as published from the 21st of the
     * next month, that of January from 1 March, because it is published later.
     * The levels for the settlement date are always included.
     */
    IndexData readInflationIndex(BondData bond) {
        if (bond.linked() == null) throw new ScriptException(bond.name() + " is not an inflation linked bond");

        LocalDate settlement = later(bond.settlement(this.context.tradeDate), bond.start());
        int lag = bond.linked().getIndexLag();
        YearMonth needed = YearMonth.from(settlement).minusMonths(settlement.getDayOfMonth() == 1 ? lag : lag - 1);
        YearMonth published = lastPublished(this.context.tradeDate);
        IndexData found = this.readLevels(bond.indexId());
        try {
            return new IndexData(found.index.until(needed.isAfter(published) ? needed : published), found.source);
        }
        catch (IllegalArgumentException ex) {
            throw new ScriptException(bond.name() + ": " + ex.getMessage(), 0, ex);
        }
    }

    private static LocalDate later(LocalDate a, LocalDate b) {
        return a.isAfter(b) ? a : b;
    }

    static YearMonth lastPublished(LocalDate date) {
        YearMonth month = YearMonth.from(date).minusMonths(date.getDayOfMonth() > 20 ? 1 : 2);
        return month.getMonth() == Month.JANUARY && date.getMonth() == Month.FEBRUARY ? month.minusMonths(1) : month;
    }

    /** Reads the levels of a price index, also those with the former base year. */
    private IndexData readLevels(long index) {
        IndexData known = this.indices.get(new IndexKey(index, this.context.knownAt));
        if (known == null) {
            Long former = this.select("SELECT fkFormerID FROM fimalib_static.tblReferenceRates WHERE pkfkInstrumentID = ?",
                    row -> row.getObject(1, Long.class), index).get(0);
            SeriesFilter filter = new SeriesFilter(null, null, null, null, null, "indexLevel", null, "monthly", null);
            Series series = this.match(this.findSeries(index, filter), this.rules(filter).get(0));
            Map<YearMonth, Double> levels = new TreeMap<>();
            this.readValues(series, filter.minQuality(), FIRST_LEVEL, LAST_LEVEL)
                    .forEach((date, value) -> levels.put(YearMonth.from(date), value));
            try {
                known = new IndexData(new InflationIndex(levels, former == null ? null : this.readLevels(former).index), series.source.name);
            }
            catch (IllegalArgumentException ex) {
                throw new ScriptException("Price index " + index + ": " + ex.getMessage(), 0, ex);
            }
            this.indices.put(new IndexKey(index, this.context.knownAt), known);
            this.indexSources.computeIfAbsent(index, key -> new LinkedHashSet<>()).add(series.source.id);
            if (former != null) this.indexSources.get(index).addAll(this.indexSources.get(former));
        }
        this.indexSources.get(index).forEach(this::use);

        return known;
    }

    /**
     * The ranking of the sources on the trade date decides whose description of
     * the instrument is used.
     */
    private long bestSource(long id, List<Source> sources) {
        if (sources.size() == 1) return sources.get(0).id;

        if (this.priorities == null) {
            this.priorities = this.select("""
                    SELECT pkfkDataSourceID, pkStartDate, fldEndDate, fldRank
                    FROM fimalib_static.tblSourcePriorities WHERE pkDataDomain = 'static'""",
                    row -> new Priority(row.getLong(1), row.getObject(2, LocalDate.class),
                            row.getObject(3, LocalDate.class), row.getInt(4)));
        }
        TreeMap<Integer, Set<Long>> ranks = new TreeMap<>();
        for (Priority priority : this.priorities) {
            if (priority.start.isAfter(this.context.tradeDate)
                    || (priority.end != null && priority.end.isBefore(this.context.tradeDate))) continue;
            if (sources.stream().anyMatch(source -> source.id == priority.sourceId)) {
                ranks.computeIfAbsent(priority.rank, rank -> new LinkedHashSet<>()).add(priority.sourceId);
            }
        }
        if (ranks.isEmpty() || ranks.firstEntry().getValue().size() > 1) {
            throw new ScriptException("Several sources describe instrument " + id + ", choose one: "
                    + sources.stream().map(Source::name).collect(Collectors.joining("; ")));
        }

        return ranks.firstEntry().getValue().iterator().next();
    }

    // ---- Time series ----

    /**
     * Returns the value for the trade date, or the latest one before it.
     * 
     * @param maxAge (Long) the greatest age in calendar days, null for the age
     * in the selection, or 0 without one
     */
    Quote readQuote(long instrument, SeriesFilter filter, Long maxAge) {
        if (maxAge != null) SeriesFilter.checkMaxAge(maxAge);

        List<Series> series = this.findSeries(instrument, filter);
        LocalDate date = this.context.tradeDate;
        for (Rule rule : this.rules(filter)) {
            Series match = this.match(series, rule);
            if (match == null) continue;

            LocalDate from = date.minusDays(maxAge == null ? rule.maxAge : maxAge);
            Map.Entry<LocalDate, Double> last = this.readValues(match, rule.minQuality, from, date).lastEntry();
            if (last != null) {
                this.use(match.source.id);
                return new Quote(last.getKey(), last.getValue(), match.source.name);
            }
        }

        throw new ScriptException("Instrument " + instrument + " has no " + filter.measure() + " for " + date);
    }

    /**
     * Returns the values of a period. With a selection, the first series of the
     * ranking that has a value is used for each day.
     * 
     * @param to (LocalDate) the last day, null for the trade date
     */
    List<Quote> readQuotes(long instrument, SeriesFilter filter, LocalDate from, LocalDate to) {
        List<Series> series = this.findSeries(instrument, filter);
        TreeMap<LocalDate, Quote> values = new TreeMap<>();
        for (Rule rule : this.rules(filter)) {
            Series match = this.match(series, rule);
            if (match == null) continue;

            int before = values.size();
            this.readValues(match, rule.minQuality, from, to == null ? this.context.tradeDate : to)
                    .forEach((date, value) -> values.putIfAbsent(date, new Quote(date, value, match.source.name)));
            if (values.size() > before) this.use(match.source.id);
        }

        return List.copyOf(values.values());
    }

    private List<Series> findSeries(long instrument, SeriesFilter filter) {
        List<Series> series = this.select("""
                SELECT s.pkSeriesID, d.pkDataSourceID, d.fldSourceName, s.fldPriceType, t.fldSnapCode, n.fldMIC,
                    s.fkCurrencyID
                FROM fimalib_data.tblSeries s
                JOIN fimalib_static.tblDataSources d ON d.pkDataSourceID = s.fkDataSourceID
                LEFT JOIN fimalib_static.tblSnapTimes t ON t.pkSnapTimeID = s.fkSnapTimeID
                LEFT JOIN fimalib_static.tblVenues n ON n.pkVenueID = s.fkVenueID
                WHERE s.fkInstrumentID = ? AND s.fldMeasure = ? AND s.fldFrequency = ?
                  AND s.fkSecondInstrumentID IS NULL
                  AND (s.fldQuotation = ? OR (? IS NULL
                      AND (s.fldMeasure <> 'close' OR s.fldQuotation IN ('cleanPercent', 'perUnit'))))
                  AND (? IS NULL OR n.fldMIC = ?)
                ORDER BY s.pkSeriesID""",
                row -> new Series(row.getLong(1), new Source(row.getLong(2), row.getString(3)), row.getString(4),
                        row.getString(5), row.getString(6), row.getObject(7, Long.class)),
                instrument, filter.measure(), filter.frequency(), filter.quotation(), filter.quotation(), filter.venue(), filter.venue());
        if (filter.selection() == null) {
            Rule rule = this.rules(filter).get(0);
            series = series.stream().filter(rule::accepts).toList();
        }
        if (series.isEmpty()) {
            throw new ScriptException("Instrument " + instrument + " has no time series " + filter.measure()
                    + " that matches");
        }

        Set<Source> sources = new LinkedHashSet<>(this.accessible(series.stream().map(Series::source).toList()));
        return series.stream().filter(item -> sources.contains(item.source)).toList();
    }

    private Series match(List<Series> series, Rule rule) {
        List<Series> matching = series.stream().filter(rule::accepts).toList();
        if (matching.size() > 1) {
            throw new ScriptException("Several time series match, the choice must be unique: "
                    + matching.stream().map(Series::toString).collect(Collectors.joining("; ")));
        }

        return matching.isEmpty() ? null : matching.get(0);
    }

    private List<Rule> rules(SeriesFilter filter) {
        if (filter.selection() == null) {
            return List.of(new Rule(null, filter.source(), filter.closing(), filter.priceType(), filter.minQuality(), 0));
        }

        List<Long> ids = this.select("""
                SELECT pkSelectionID FROM fimalib_static.tblSeriesSelections
                WHERE fldSelectionName = ? AND (fldOwnerGroupID IS NULL OR fldOwnerGroupID IN
                    (SELECT pkfkGroupID FROM fimalib_user.tblUserGroups WHERE pkfkUserID = ?))""",
                row -> row.getLong(1), filter.selection(), this.userId);
        if (ids.size() != 1) {
            throw new ScriptException((ids.isEmpty() ? "No selection " : "More than one selection ") + filter.selection());
        }

        return this.select("""
                SELECT x.fkDataSourceID, t.fldSnapCode, x.fldPriceType, x.fldMinQuality, ifnull(x.fldMaxAgeDays, 0)
                FROM fimalib_static.tblSeriesSelectionRules x
                LEFT JOIN fimalib_static.tblSnapTimes t ON t.pkSnapTimeID = x.fkSnapTimeID
                WHERE x.pkfkSelectionID = ? ORDER BY x.pkRank""",
                row -> new Rule(row.getObject(1, Long.class), null, row.getString(2), row.getString(3), row.getInt(4),
                        row.getLong(5)), ids.get(0));
    }

    /**
     * Reads the values that were known at the time of the context. The latest
     * version with the required quality counts. A withdrawn value is missing,
     * whatever the quality of its earlier versions.
     */
    private TreeMap<LocalDate, Double> readValues(Series series, int minQuality, LocalDate from, LocalDate to) {
        record Version(LocalDate date, BigDecimal value, boolean withdrawn, int quality) {
        }

        LocalDateTime knownAt = this.context.knownAt;
        List<Version> versions = this.select("SELECT v.pkValueDate, v.fldValue, v.fldStatus, " + QUALITY + """
                FROM fimalib_data.tblSeriesValues v
                WHERE v.pkSeriesID = ? AND v.pkValueDate BETWEEN ? AND ? AND v.fldRecorded <= ?
                ORDER BY v.pkValueDate, v.pkVersion DESC""",
                row -> new Version(row.getObject(1, LocalDate.class), row.getBigDecimal(2),
                        row.getBigDecimal(2) == null || row.getString(3).equals("withdrawn"), row.getInt(4)),
                knownAt, series.id, from, to, knownAt);

        TreeMap<LocalDate, Double> values = new TreeMap<>();
        Set<LocalDate> decided = new HashSet<>();
        for (Version version : versions) {
            if (decided.contains(version.date) || (!version.withdrawn && version.quality < minQuality)) continue;
            decided.add(version.date);
            if (!version.withdrawn) values.put(version.date, version.value.doubleValue());
        }

        return values;
    }

    // ---- Shares ----

    /**
     * Returns the prices of a share without the jumps caused by splits and
     * dividends, or the levels of an equity index. Splits are always removed.
     * 
     * @param dividends (boolean) false to keep the jumps caused by dividends
     * @param eventSource (String) the source of splits and dividends, or null
     */
    PriceHistory readAdjusted(long instrument, String source, String priceType, String closing, String quality,
            String eventSource, boolean dividends, LocalDate from, LocalDate to) {
        boolean index = this.isIndex(instrument);
        SeriesFilter filter = new SeriesFilter(source, priceType, closing, quality, null, index ? "indexLevel" : "close",
                index ? null : this.shareQuotation(instrument), null, null);
        List<Series> series = this.findSeries(instrument, filter);
        Series prices = this.match(series, this.rules(filter).get(0));
        TreeMap<LocalDate, Double> values = this.readValues(prices, filter.minQuality(), from, to);
        if (!values.isEmpty()) this.use(prices.source.id);
        try {
            PriceHistory history = new PriceHistory(values);
            return index || values.isEmpty() ? history : history.adjust(this.readActions(instrument, eventSource,
                    dividends, prices.currency, values.firstKey(), values.lastKey()));
        }
        catch (IllegalArgumentException ex) {
            throw new ScriptException("Instrument " + instrument + ": " + ex.getMessage(), 0, ex);
        }
    }

    /** Until the 20th century, many shares were quoted in percent of their nominal value. */
    private String shareQuotation(long instrument) {
        List<String> found = this.select("""
                SELECT DISTINCT fldQuotation FROM fimalib_data.tblSeries
                WHERE fkInstrumentID = ? AND fldMeasure = 'close' AND fldQuotation IN ('perUnit', 'percentOfNominal')""",
                row -> row.getString(1), instrument);

        return found.equals(List.of("percentOfNominal")) ? "percentOfNominal" : "perUnit";
    }

    private boolean isIndex(long instrument) {
        List<Boolean> found = this.select("""
                SELECT 0 FROM fimalib_static.tblShares WHERE pkfkInstrumentID = ?
                UNION SELECT 1 FROM fimalib_static.tblReferenceRates
                WHERE pkfkInstrumentID = ? AND fldRateKind = 'equityIndex'""",
                row -> row.getBoolean(1), instrument, instrument);
        if (found.isEmpty()) throw new ScriptException("Instrument " + instrument + " is neither a share nor an equity index");

        return found.get(0);
    }

    /**
     * Reads the splits and dividends after the first and up to the last day.
     * They must come from one source, otherwise they would count twice.
     */
    List<CorporateAction> readActions(long instrument, String sourceName, boolean dividends, Long currency,
            LocalDate first, LocalDate last) {
        record Event(LocalDate exDate, boolean dividend, double value, Long currency) {
        }

        List<Source> sources = this.select("""
                SELECT DISTINCT d.pkDataSourceID, d.fldSourceName FROM fimalib_static.tblInstrumentEvents e
                JOIN fimalib_static.tblDataSources d ON d.pkDataSourceID = e.fkDataSourceID
                WHERE e.fkInstrumentID = ? AND e.fldEventType IN ('dividend', 'split')""",
                row -> new Source(row.getLong(1), row.getString(2)), instrument).stream()
                .filter(source -> sourceName == null || sourceName.equals(source.name)).toList();
        if (sources.isEmpty()) {
            if (sourceName == null) return List.of();
            throw new ScriptException("Instrument " + instrument + " has no dividends and splits from " + sourceName);
        }

        long source = this.bestSource(instrument, this.accessible(sources));
        List<Event> events = this.select("""
                SELECT fldEffective, fldEventType, fldValue, fkCurrencyID FROM fimalib_static.tblInstrumentEvents
                WHERE fkInstrumentID = ? AND fkDataSourceID = ? AND fldEffective > ? AND fldEffective <= ?
                  AND fldEventType IN ('dividend', 'split')""",
                row -> new Event(row.getObject(1, LocalDate.class), row.getString(2).equals("dividend"), row.getDouble(3),
                        row.getObject(4, Long.class)), instrument, source, first, last).stream()
                .filter(event -> dividends || !event.dividend).toList();
        for (Event event : events) {
            // The price of that time did not fall by the dividend on this date, see README.md of fimalib-import
            if (event.dividend && event.currency == null) {
                throw new ScriptException("Instrument " + instrument + ": the dividend of " + event.exDate
                        + " is in percent of the nominal value and cannot be reinvested, use returns=\"'price'\"");
            }
            if (event.dividend && !event.currency.equals(currency)) {
                throw new ScriptException("Instrument " + instrument + ": the dividend of " + event.exDate
                        + " and the prices have different currencies");
            }
        }
        if (!events.isEmpty()) this.use(source);

        return events.stream().map(event -> event.dividend ? CorporateAction.dividend(event.exDate, event.value)
                : CorporateAction.split(event.exDate, event.value)).toList();
    }

    // ---- Swaps ----

    SwapConvention readSwapConvention(String code) {
        SwapConvention convention;
        try {
            convention = this.swapReader.readConvention(code);
        }
        catch (SQLException ex) {
            throw failure(ex);
        }
        if (convention == null) throw new ScriptException("No convention for swaps " + code);

        return convention;
    }

    /**
     * Returns the fixings of a reference rate that were known at the time of the
     * context, up to the trade date. The list is empty if there is no series.
     */
    List<Quote> readFixings(String rate, String source, LocalDate from) {
        long instrument = this.findName(rate);
        boolean exists = !this.select("SELECT 1 FROM fimalib_data.tblSeries WHERE fkInstrumentID = ? AND fldMeasure = 'fixing' LIMIT 1",
                row -> row.getInt(1), instrument).isEmpty();
        if (!exists && source == null) return List.of();

        return this.readQuotes(instrument, new SeriesFilter(source, null, null, null, null, "fixing", null, null, null), from, null);
    }

    // ---- Curves ----

    /**
     * Returns the state of a curve on the trade date, or the latest one before
     * it within the greatest age. The latest version with the required quality
     * counts.
     */
    CurveData readCurve(CurveFilter filter) {
        if (filter.curve() < 0) return this.derivedCurve(filter.curve());

        CurveKey key = new CurveKey(filter, this.context);
        CurveData curve = this.curves.get(key);
        if (curve == null) {
            curve = this.loadCurve(filter);
            this.curves.put(key, curve);
        }
        this.use(curve.sourceId());

        return curve;
    }

    /**
     * Keeps a curve for the rest of the run. The result already names the
     * sources of the data it was derived from.
     * 
     * @return the number of the curve, which is negative in contrast to those in
     * the database
     */
    long addCurve(CurveData curve) {
        if (this.derivedCurves.size() == MAX_DERIVED_CURVES) {
            throw new ScriptException("A script can derive " + MAX_DERIVED_CURVES + " curves at most");
        }
        this.derivedCurves.add(new DerivedCurve(curve, this.context.tradeDate));

        return -this.derivedCurves.size();
    }

    private CurveData derivedCurve(long number) {
        if (number < -this.derivedCurves.size()) throw new ScriptException("Unknown curve " + number);

        DerivedCurve found = this.derivedCurves.get((int) (-number - 1));
        if (!found.tradeDate.equals(this.context.tradeDate)) {
            throw new ScriptException(found.curve.name() + " was derived for " + found.tradeDate + " and not for "
                    + this.context.tradeDate);
        }

        return found.curve;
    }

    private CurveData loadCurve(CurveFilter filter) {
        record Definition(String name, String currency, String kind, String compounding, String daycount,
                String interpolation, String extrapolation) {
        }
        record Snapshot(String id, LocalDate date) {
        }

        List<Definition> definitions = this.select("""
                SELECT i.fldDescription, u.fldISOCode, c.fldCurveKind, c.fldCompounding, c.fldDaycount,
                    c.fldInterpolation, c.fldExtrapolation
                FROM fimalib_static.tblCurves c
                JOIN fimalib_static.tblInstruments i ON i.pkInstrumentID = c.pkfkInstrumentID
                LEFT JOIN fimalib_static.tblCurrencies u ON u.pkfkInstrumentID = c.fkCurrencyID
                WHERE c.pkfkInstrumentID = ?""",
                row -> new Definition(row.getString(1), row.getString(2), row.getString(3), row.getString(4),
                        row.getString(5), row.getString(6), row.getString(7)), filter.curve());
        if (definitions.isEmpty()) throw new ScriptException("Instrument " + filter.curve() + " is not a curve");

        Definition curve = definitions.get(0);
        long source = this.curveSource(curve.name, filter);
        LocalDate date = this.context.tradeDate;
        List<Snapshot> snapshots = this.select("SELECT s.pkSnapshotID, s.fldCurveDate, " + CURVE_QUALITY + """
                AS quality FROM fimalib_data.tblCurveSnapshots s
                WHERE s.fkCurveID = ? AND s.fkDataSourceID = ? AND s.fldCurveDate BETWEEN ? AND ? AND s.fldRecorded <= ?
                HAVING quality >= ? ORDER BY s.fldCurveDate DESC, s.fldVersion DESC LIMIT 1""",
                row -> new Snapshot(row.getString(1), row.getObject(2, LocalDate.class)),
                this.context.knownAt, filter.curve(), source, date.minusDays(filter.maxAge()), date, this.context.knownAt,
                filter.minQuality());
        if (snapshots.isEmpty()) throw new ScriptException(curve.name + " has no rates for " + date);

        Snapshot snapshot = snapshots.get(0);
        Map<String, Double> parameters = new TreeMap<>();
        this.select("SELECT pkParameter, fldValue FROM fimalib_data.tblCurveParameters WHERE pkfkSnapshotID = ?",
                row -> parameters.put(row.getString(1), row.getDouble(2)), snapshot.id);
        TreeMap<Double, Double> points = new TreeMap<>();
        this.select("""
                SELECT pkTerm, fldValue FROM fimalib_data.tblCurvePoints
                WHERE pkfkSnapshotID = ? AND pkPointKind = ? AND pkSecondAxis = 0""",
                row -> points.put(row.getDouble(1), row.getDouble(2)), snapshot.id, curve.kind);
        try {
            return new CurveData(source, curve.name, curve.currency == null ? "" : curve.currency, curve.kind, curve.compounding,
                    this.reader.readDaycount(curve.daycount), curve.interpolation, curve.extrapolation, snapshot.date,
                    parameters, points);
        }
        catch (SQLException ex) {
            throw failure(ex);
        }
    }

    private long curveSource(String name, CurveFilter filter) {
        List<Source> sources = this.select("""
                SELECT d.pkDataSourceID, d.fldSourceName FROM fimalib_static.tblDataSources d
                WHERE EXISTS (SELECT 1 FROM fimalib_data.tblCurveSnapshots s
                    WHERE s.fkCurveID = ? AND s.fkDataSourceID = d.pkDataSourceID)""",
                row -> new Source(row.getLong(1), row.getString(2)), filter.curve()).stream()
                .filter(source -> filter.source() == null || filter.source().equals(source.name)).toList();
        if (sources.isEmpty()) {
            throw new ScriptException(name + " has no rates" + (filter.source() == null ? "" : " from " + filter.source()));
        }

        List<Source> accessible = this.accessible(sources);
        if (accessible.size() > 1) {
            throw new ScriptException("Several sources have rates for " + name + ", choose one: "
                    + accessible.stream().map(Source::name).collect(Collectors.joining("; ")));
        }

        return accessible.get(0).id;
    }

    // ---- Portfolios ----

    /** Reads portfolios with the access of the user, in the same transaction. */
    <T> T readPortfolio(PortfolioReader<T> reader) {
        try {
            return reader.read(this.portfolios);
        }
        catch (PortfolioException ex) {
            throw new ScriptException(ex.getMessage(), 0, ex);
        }
        catch (SQLException ex) {
            throw failure(ex);
        }
    }

    LocalDateTime getKnownAt() {
        return this.context.knownAt;
    }

    // ---- Helpers ----

    private <T> List<T> select(String sql, RowReader<T> reader, Object... parameters) {
        try {
            return this.query(sql, reader, parameters);
        }
        catch (SQLException ex) {
            throw failure(ex);
        }
    }

    private <T> List<T> query(String sql, RowReader<T> reader, Object... parameters) throws SQLException {
        try (PreparedStatement statement = this.connection.prepareStatement(sql)) {
            statement.setQueryTimeout((int) Math.min(MAX_QUERY_SECONDS, this.run.getRemainingTime().toSeconds() + 1));
            for (int i = 0; i < parameters.length; i++) statement.setObject(i + 1, parameters[i]);
            try (ResultSet result = statement.executeQuery()) {
                List<T> rows = new ArrayList<>();
                while (result.next()) rows.add(reader.read(result));
                return rows;
            }
        }
    }

    /**
     * Scripts can read the message of an error, so it must not contain details
     * of the database.
     */
    private static ScriptException failure(SQLException ex) {
        return new ScriptException("Market data cannot be read from the database", 0, ex);
    }
}
