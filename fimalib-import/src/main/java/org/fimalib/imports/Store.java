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

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Date;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import java.util.UUID;

/**
 * Writes converted data. Nothing is written if the database already has the same
 * data, so an import can be repeated at any time.
 */
class Store {

    private final Database database;
    private final ReferenceData references;
    private final long sourceId;
    private final long runId;
    private final Map<String, Long> bonds = new HashMap<>();
    private final Map<String, Long> series = new HashMap<>();
    private final Map<String, Share> shares = new HashMap<>();

    Store(Database database, ReferenceData references, ReferenceData.Provider provider, long runId) {
        this.database = database;
        this.references = references;
        this.sourceId = references.id(provider);
        this.runId = runId;
    }

    /** Returns a store for shares that were traded before there were identifiers. */
    HistoricalStore historical() {
        return new HistoricalStore(database, references, runId, this);
    }

    /** Returns the number of a bond, or null if it is unknown. */
    Long findBond(ReferenceData.Provider codeType, String code) throws SQLException {
        Long id = bonds.get(code);
        if (id == null) {
            id = database.number("SELECT fkInstrumentID FROM fimalib_static.tblInstrumentCodes "
                    + "WHERE fldCode = ? AND fkInstrumentCodeTypeID = ?", code, references.codeType(codeType));
            if (id != null) {
                bonds.put(code, id);
            }
        }
        return id;
    }

    /**
     * Creates a bond. If it exists, its terms are compared: they never change
     * during the life of a bond, so a difference needs a person to look at it.
     *
     * @return true if the bond is new
     */
    boolean saveBond(Bond bond, UUID rawRecord) throws ConversionException, SQLException {
        Long id = findBond(bond.codeType, bond.code);
        if (id != null) {
            checkTerms(id, bond.maturity, bond.kind == Bond.Kind.FLOATING ? null : bond.rate);
            return false;
        }
        id = database.insert("fimalib_static.tblInstruments", Row
                .of("fldUUID", ReferenceData.uuid(bond.codeType + "/" + bond.code))
                .with("fkInstrumentTypeID", ReferenceData.TYPE_BOND).with("fldDescription", bond.description)
                .with("fldOrigin", "local").with("fldStatus", "active"));
        database.insert("fimalib_static.tblInstrumentCodes", Row.of("fkInstrumentID", id)
                .with("fkInstrumentCodeTypeID", references.codeType(bond.codeType)).with("fldCode", bond.code)
                .with("fkRawRecordID", rawRecord));
        long currency = references.instrument(bond.currency);
        long country = references.instrument(bond.country);
        database.insert("fimalib_static.tblBonds", Row.of("pkfkInstrumentID", id)
                .with("pkfkDataSourceID", sourceId).with("fkIssuerID", references.instrument(bond.issuer))
                .with("fkCurrencyID", currency).with("fldIssueDate", bond.issueDate)
                .with("fldMaturityDate", bond.maturity).with("fldSeniority", "senior")
                .with("fldSecured", "unsecured").with("fldForm", "bookEntry").with("fkCountryOfLawID", country)
                .with("fldDenomination", bond.denomination).with("fldMinimumAmount", bond.denomination)
                .with("fldQuotation", "cleanPercent").with("fkConventionID", references.convention(bond.convention))
                .with("fldUseOfProceeds", bond.useOfProceeds).with("fkRawRecordID", rawRecord));
        database.insert("fimalib_static.tblLegs", Row.of("pkfkInstrumentID", id)
                .with("pkfkDataSourceID", sourceId).with("pkLegNumber", 1).with("fldDirection", 1)
                .with("fkCurrencyID", currency).with("fldNotional", 100)
                .with("fldInterestStart", bond.interestStart).with("fldFirstPayment", bond.firstPayment)
                .with("fldEndDate", bond.maturity).with("fldFrequency", bond.frequency)
                .with("fldDaycount", bond.daycount).with("fldBusinessDayRule", "following")
                .with("fldAdjustInterest", false).with("fldEndOfMonth",
                        bond.frequency > 0 && bond.maturity.getDayOfMonth() == bond.maturity.lengthOfMonth()));
        database.insert("fimalib_static.tblLegPeriods", Row.of("pkfkInstrumentID", id)
                .with("pkfkDataSourceID", sourceId).with("pkfkLegNumber", 1)
                .with("pkStartDate", bond.interestStart)
                .with("fldRateKind", bond.kind.name().toLowerCase(Locale.ROOT))
                .with("fldRate", bond.rate)
                .with("fkReferenceID", bond.reference == null ? null : references.instrument(bond.reference))
                .with("fldSpread", bond.spread).with("fldFloor", bond.floor)
                .with("fldFixingMethod", bond.fixingMethod)
                .with("fldIndexBase", bond.indexBase).with("fldIndexLag", bond.indexLag));
        database.insert("fimalib_static.tblLegNotionals", Row.of("pkfkInstrumentID", id)
                .with("pkfkDataSourceID", sourceId).with("pkfkLegNumber", 1).with("pkDate", bond.maturity)
                .with("fldKind", "redemption").with("fldAmount", 100).with("fldPrice", 100)
                .with("fldIndexed", bond.kind == Bond.Kind.INFLATION)
                // Both Germany and the USA redeem at par at least
                .with("fldMinimumPrice", bond.kind == Bond.Kind.INFLATION ? 100 : null));
        if (bond.callDate != null) {
            database.insert("fimalib_static.tblExerciseRights", Row.of("fkInstrumentID", id)
                    .with("fkDataSourceID", sourceId).with("fldKind", "call").with("fldHolder", "issuer")
                    .with("fldStyle", "bermudan").with("fldFirstDate", bond.callDate).with("fldPrice", 100)
                    .with("fldNoticeDays", bond.callNoticeDays));
        }
        bonds.put(bond.code, id);
        return true;
    }

    /** Compares the maturity and, if not null, the coupon with the stored terms from any source. */
    void checkTerms(long bond, LocalDate maturity, BigDecimal rate) throws ConversionException, SQLException {
        Map<String, Object> stored = database.row("SELECT b.fldMaturityDate, p.fldRate FROM fimalib_static.tblBonds b "
                + "JOIN fimalib_static.tblLegPeriods p ON p.pkfkInstrumentID = b.pkfkInstrumentID "
                + "AND p.pkfkDataSourceID = b.pkfkDataSourceID WHERE b.pkfkInstrumentID = ?", bond);
        LocalDate storedMaturity = ((Date)stored.get("fldMaturityDate")).toLocalDate();
        if (!storedMaturity.equals(maturity)) {
            throw new ConversionException("Maturity " + maturity + " contradicts the stored date " + storedMaturity);
        }
        BigDecimal storedRate = (BigDecimal)stored.get("fldRate");
        if (rate != null && storedRate != null && rate.compareTo(storedRate) != 0) {
            throw new ConversionException("Coupon " + Values.plain(rate) + " contradicts the stored coupon "
                    + storedRate.stripTrailingZeros().toPlainString());
        }
    }

    /**
     * Completes the first interest payment of a bond where it is not known yet,
     * and notes this source, because the other terms come from another one.
     *
     * @return true if something was written
     */
    boolean saveFirstPayment(long bond, LocalDate date, UUID rawRecord) throws SQLException {
        boolean changed = false;
        for (Map<String, Object> leg : database.rows("SELECT pkfkDataSourceID, pkLegNumber FROM fimalib_static.tblLegs "
                + "WHERE pkfkInstrumentID = ? AND (fldFirstPayment IS NULL OR fldFirstPayment = ? "
                + "AND fkFirstPaymentSourceID = ? AND fkFirstPaymentRawRecordID IS NULL)", bond, date, sourceId)) {
            long legSource = ((Number)leg.get("pkfkDataSourceID")).longValue();
            Row values = Row.of("fldFirstPayment", date);
            if (legSource != sourceId) {
                values.with("fkFirstPaymentSourceID", sourceId).with("fkFirstPaymentRawRecordID", rawRecord);
            }
            changed |= database.update("fimalib_static.tblLegs", values, Row.of("pkfkInstrumentID", bond)
                    .with("pkfkDataSourceID", legSource).with("pkLegNumber", leg.get("pkLegNumber"))) > 0;
        }
        return changed;
    }

    /**
     * Completes the base index of an inflation linked bond of this source. A
     * value that only has more digits than the stored one replaces it.
     *
     * @param base the reference index at the start of the bond for the base year of its index
     * @return true if something was written
     */
    boolean saveIndexBase(long bond, BigDecimal base) throws ConversionException, SQLException {
        Map<String, Object> period = database.row("SELECT pkfkLegNumber, pkStartDate, fldIndexBase "
                + "FROM fimalib_static.tblLegPeriods WHERE pkfkInstrumentID = ? AND pkfkDataSourceID = ? "
                + "AND fldRateKind = 'inflation'", bond, sourceId);
        if (period == null) {
            return false;
        }
        BigDecimal stored = (BigDecimal)period.get("fldIndexBase");
        if (stored != null) {
            BigDecimal rounded = stored.setScale(5, RoundingMode.HALF_UP);
            if (rounded.compareTo(base.setScale(5, RoundingMode.HALF_UP)) != 0) {
                throw new ConversionException("Base index " + Values.plain(base) + " of bond " + bond
                        + " contradicts the stored value " + Values.plain(stored));
            }
            if (rounded.compareTo(base) == 0 || same(base, stored)) {
                return false;
            }
        }
        return database.update("fimalib_static.tblLegPeriods", Row.of("fldIndexBase", base),
                Row.of("pkfkInstrumentID", bond).with("pkfkDataSourceID", sourceId)
                        .with("pkfkLegNumber", period.get("pkfkLegNumber")).with("pkStartDate", period.get("pkStartDate"))) > 0;
    }

    /**
     * Saves the result of an auction or another change of the outstanding amount.
     *
     * @return true if something was written
     */
    boolean saveIssuance(long bond, String kind, LocalDate tradeDate, LocalDate settlementDate, BigDecimal amount,
            BigDecimal price, BigDecimal lowestPrice, BigDecimal yield, BigDecimal bids, UUID rawRecord)
            throws SQLException {
        Row values = Row.of("fldAmount", amount).with("fldPrice", price).with("fldLowestPrice", lowestPrice)
                .with("fldYield", yield).with("fldBids", bids);
        Map<String, Object> stored = database.row("SELECT * FROM fimalib_static.tblIssuances WHERE fkInstrumentID = ? "
                + "AND fkDataSourceID = ? AND fldKind = ? AND fldTradeDate = ? AND fldSettlementDate <=> ?",
                bond, sourceId, kind, tradeDate, settlementDate);
        if (stored != null && values.entrySet().stream()
                .allMatch(e -> same((BigDecimal)e.getValue(), (BigDecimal)stored.get(e.getKey())))) {
            return false;
        }
        values.with("fkRawRecordID", rawRecord);
        if (stored != null) {
            database.update("fimalib_static.tblIssuances", values, Row.of("pkIssuanceID", stored.get("pkIssuanceID")));
        } else {
            database.insert("fimalib_static.tblIssuances", values.with("fkInstrumentID", bond)
                    .with("fkDataSourceID", sourceId).with("fldKind", kind).with("fldTradeDate", tradeDate)
                    .with("fldSettlementDate", settlementDate));
        }
        return true;
    }

    /**
     * Saves a daily reference price or its yield. A different value for a known
     * date becomes a new version.
     *
     * @param measure close for the price per 100, yield for the yield as a decimal number
     * @return true if something was written
     */
    boolean saveDailyValue(long bond, String measure, LocalDate date, BigDecimal value, UUID rawRecord)
            throws SQLException {
        return saveValue(findSeries(bond, measure), date, value, rawRecord);
    }

    /** Saves a value. If it is null, the stored one is withdrawn. */
    boolean saveValue(long seriesId, LocalDate date, BigDecimal value, UUID rawRecord) throws SQLException {
        return saveValue(seriesId, date, value, null, rawRecord);
    }

    /**
     * Saves a value. A different status alone is a new version, too.
     *
     * @param status provisional or final, null for final without comparing it with the stored one
     */
    boolean saveValue(long seriesId, LocalDate date, BigDecimal value, String status, UUID rawRecord)
            throws SQLException {
        Map<String, Object> stored = database.row("SELECT pkVersion, fldValue, fldStatus FROM fimalib_data.tblSeriesValues "
                + "WHERE pkSeriesID = ? AND pkValueDate = ? ORDER BY pkVersion DESC LIMIT 1", seriesId, date);
        if (stored == null ? value == null : same(value, (BigDecimal)stored.get("fldValue"))
                && (status == null || status.equals(stored.get("fldStatus")))) {
            return false;
        }
        database.insert("fimalib_data.tblSeriesValues", Row.of("pkSeriesID", seriesId).with("pkValueDate", date)
                .with("pkVersion", stored == null ? 1 : ((Number)stored.get("pkVersion")).intValue() + 1)
                .with("fldValue", value).with("fldRecorded", Import.now())
                .with("fldStatus", value == null ? "withdrawn" : status == null ? "final" : status)
                .with("fkRawRecordID", rawRecord).with("fkRunID", runId));
        return true;
    }

    /**
     * Saves the price index of inflation linked bonds for a month.
     *
     * @param index the name of the reference rate
     * @param month the last day of the month
     * @return true if something was written
     */
    boolean savePriceIndex(String index, LocalDate month, BigDecimal value, UUID rawRecord) throws SQLException {
        long instrument = references.instrument(index);
        Long id = series.get(index);
        if (id == null) {
            id = database.number("SELECT pkSeriesID FROM fimalib_data.tblSeries WHERE fkInstrumentID = ? "
                    + "AND fkDataSourceID = ? AND fldMeasure = 'indexLevel' AND fldFrequency = 'monthly'",
                    instrument, sourceId);
        }
        if (id == null) {
            id = database.insert("fimalib_data.tblSeries", Row.of("fkInstrumentID", instrument)
                    .with("fldSeriesName", index).with("fkDataSourceID", sourceId).with("fldPriceType", "reference")
                    .with("fldMeasure", "indexLevel").with("fldFrequency", "monthly").with("fldUnit", "index")
                    .with("fkCurrencyID", references.instrument("EUR")));
        }
        series.put(index, id);
        return saveValue(id, month, value, rawRecord);
    }

    /**
     * Creates a share or an equity index. If it exists, only its name can change.
     *
     * @param codeType ISIN or OWN
     * @param currency ISO code of the currency
     * @return true if something was written
     */
    boolean saveShare(ReferenceData.Provider codeType, String code, String name, String currency, boolean index,
            UUID rawRecord) throws ConversionException, SQLException {
        long currencyId = references.currency(currency);
        Long known = findBond(codeType, code);
        if (known != null) {
            Share share = findShare(codeType, code);
            if (share.future()) {
                throw new ConversionException(code + " is already stored as a future");
            }
            if (share.index() != index) {
                throw new ConversionException(code + " is already stored as " + (index ? "a share" : "an index"));
            }
            if (share.currency() != currencyId) {
                throw new ConversionException("Currency " + currency + " contradicts the stored currency");
            }
            return rename(known, name);
        }
        long id = createInstrument(codeType, code, name, index ? ReferenceData.TYPE_RATE : ReferenceData.TYPE_SHARE,
                rawRecord);
        if (index) {
            database.insert("fimalib_static.tblReferenceRates", Row.of("pkfkInstrumentID", id)
                    .with("fldRateKind", "equityIndex").with("fkCurrencyID", currencyId).with("fldUnit", "index"));
        } else {
            database.insert("fimalib_static.tblShares", Row.of("pkfkInstrumentID", id)
                    .with("pkfkDataSourceID", sourceId).with("fkCurrencyID", currencyId)
                    .with("fkRawRecordID", rawRecord));
        }
        return true;
    }

    /**
     * Creates a listed future. If it exists, only its name can change, because
     * the value of all positions depends on the terms.
     *
     * @param multiplier the value of one price point of one contract
     * @param expiry the last trading day
     * @return true if something was written
     */
    boolean saveFuture(ReferenceData.Provider codeType, String code, String name, String currency,
            BigDecimal multiplier, LocalDate expiry, UUID rawRecord) throws ConversionException, SQLException {
        long currencyId = references.currency(currency);
        Long known = findBond(codeType, code);
        if (known != null) {
            Map<String, Object> stored = database.row("SELECT fkCurrencyID, fldMultiplier, fldEndDate "
                    + "FROM fimalib_static.tblContracts WHERE pkfkInstrumentID = ? AND fldContractKind = 'future'", known);
            if (stored == null) {
                throw new ConversionException(code + " is already stored, but not as a future");
            }
            if (((Number)stored.get("fkCurrencyID")).longValue() != currencyId
                    || !same(multiplier, (BigDecimal)stored.get("fldMultiplier"))
                    || !expiry.equals(((Date)stored.get("fldEndDate")).toLocalDate())) {
                throw new ConversionException("Currency, multiplier or expiry contradict the stored terms of " + code);
            }
            return rename(known, name);
        }
        long id = createInstrument(codeType, code, name, ReferenceData.TYPE_FUTURE, rawRecord);
        database.insert("fimalib_static.tblContracts", Row.of("pkfkInstrumentID", id).with("fldContractKind", "future")
                .with("fkCurrencyID", currencyId).with("fldEndDate", expiry).with("fldMultiplier", multiplier)
                .with("fkRawRecordID", rawRecord));
        return true;
    }

    private boolean rename(long instrument, String name) throws SQLException {
        Map<String, Object> stored = database.row(
                "SELECT fldDescription FROM fimalib_static.tblInstruments WHERE pkInstrumentID = ?", instrument);
        if (name.equals(stored.get("fldDescription"))) {
            return false;
        }
        database.update("fimalib_static.tblInstruments", Row.of("fldDescription", name),
                Row.of("pkInstrumentID", instrument));
        return true;
    }

    private long createInstrument(ReferenceData.Provider codeType, String code, String name, int type, UUID rawRecord)
            throws SQLException {
        // Own codes have a meaning in one installation only, so they get a UUID of their own.
        long id = database.insert("fimalib_static.tblInstruments", Row
                .of("fldUUID", codeType == ReferenceData.Provider.OWN ? Import.newId()
                        : ReferenceData.uuid(codeType + "/" + code))
                .with("fkInstrumentTypeID", type)
                .with("fldDescription", name).with("fldOrigin", "local").with("fldStatus", "active"));
        database.insert("fimalib_static.tblInstrumentCodes", Row.of("fkInstrumentID", id)
                .with("fkInstrumentCodeTypeID", references.codeType(codeType)).with("fldCode", code)
                .with("fkRawRecordID", rawRecord));
        return id;
    }

    /** Returns the number of a currency by its ISO code. */
    long currency(String code) throws ConversionException, SQLException {
        return references.currency(code);
    }

    /** A share, an equity index or a future with the numbers of the instrument and its currency. */
    record Share(long id, long currency, boolean index, boolean future) {
    }

    /** Returns a share, an equity index or a future by its code. */
    Share findShare(ReferenceData.Provider codeType, String code) throws ConversionException, SQLException {
        Share share = shares.get(code);
        if (share == null) {
            Long id = findBond(codeType, code);
            if (id == null) {
                throw new ConversionException("Unknown code " + code + ", import the list of shares first");
            }
            Map<String, Object> row = database.row("SELECT fkCurrencyID, 0 AS fldKind FROM fimalib_static.tblShares "
                    + "WHERE pkfkInstrumentID = ? AND pkfkDataSourceID = ? UNION ALL SELECT fkCurrencyID, 1 "
                    + "FROM fimalib_static.tblReferenceRates WHERE pkfkInstrumentID = ? AND fldRateKind = 'equityIndex' "
                    + "UNION ALL SELECT fkCurrencyID, 2 FROM fimalib_static.tblContracts "
                    + "WHERE pkfkInstrumentID = ? AND fldContractKind = 'future'", id, sourceId, id, id);
            if (row == null) {
                throw new ConversionException(code + " is neither a share nor an index nor a future");
            }
            int kind = ((Number)row.get("fldKind")).intValue();
            share = new Share(id, ((Number)row.get("fkCurrencyID")).longValue(), kind == 1, kind == 2);
            shares.put(code, share);
        }
        return share;
    }

    /**
     * Saves the closing price of a share or the closing level of an index. A
     * different value for a known date becomes a new version.
     *
     * @param value the price, or null to withdraw the stored one
     * @return true if something was written
     */
    boolean saveSharePrice(Share share, LocalDate date, BigDecimal value, UUID rawRecord) throws SQLException {
        String measure = share.index() ? "indexLevel" : "close";
        String key = share.id() + "/" + measure;
        Long id = series.get(key);
        if (id == null) {
            id = database.number("SELECT pkSeriesID FROM fimalib_data.tblSeries WHERE fkInstrumentID = ? "
                    + "AND fkDataSourceID = ? AND fldMeasure = ? AND fldPriceType = 'reference'",
                    share.id(), sourceId, measure);
        }
        if (id == null) {
            id = database.insert("fimalib_data.tblSeries", Row.of("fkInstrumentID", share.id())
                    .with("fldSeriesName", share.index() ? "Index level" : share.future() ? "Price of the future" : "Share price")
                    .with("fkDataSourceID", sourceId).with("fldPriceType", "reference")
                    .with("fldQuotation", share.index() ? null : "perUnit").with("fldMeasure", measure)
                    .with("fldFrequency", "daily").with("fldUnit", share.index() ? "index" : "perUnit")
                    .with("fkCurrencyID", share.currency()));
        }
        series.put(key, id);
        return saveValue(id, date, value, rawRecord);
    }

    /**
     * Saves a dividend or a split. A different value for a known date replaces
     * the old one, because events have no versions.
     *
     * @param type dividend or split
     * @param currency number of the currency, null for a split
     * @return true if something was written
     */
    boolean saveEvent(Share share, String type, LocalDate exDate, BigDecimal value, Long currency, UUID rawRecord)
            throws SQLException {
        Map<String, Object> stored = database.row("SELECT pkEventID, fldValue, fkCurrencyID "
                + "FROM fimalib_static.tblInstrumentEvents WHERE fkInstrumentID = ? AND fkDataSourceID = ? "
                + "AND fldEventType = ? AND fldEffective = ?", share.id(), sourceId, type, exDate);
        Row values = Row.of("fldValue", round(value)).with("fkCurrencyID", currency).with("fkRawRecordID", rawRecord);
        if (stored == null) {
            database.insert("fimalib_static.tblInstrumentEvents", values.with("fkInstrumentID", share.id())
                    .with("fkDataSourceID", sourceId).with("fldEventType", type).with("fldEffective", exDate));
            return true;
        }
        if (same(round(value), (BigDecimal)stored.get("fldValue"))
                && Objects.equals(currency, stored.get("fkCurrencyID"))) {
            return false;
        }
        database.update("fimalib_static.tblInstrumentEvents", values, Row.of("pkEventID", stored.get("pkEventID")));
        return true;
    }

    /**
     * Saves the state of a curve on a date. If a parameter or point differs from
     * the stored state, the whole curve becomes a new version.
     *
     * @param curve the name of the curve
     * @param parameters the parameters by their names, or an empty map
     * @param points the points, or an empty list
     * @return true if something was written
     */
    boolean saveCurve(String curve, LocalDate date, Map<String, BigDecimal> parameters, List<CurvePoint> points,
            UUID rawRecord) throws SQLException {
        long curveId = references.instrument(curve);
        Map<String, BigDecimal> values = new HashMap<>();
        parameters.forEach((name, value) -> values.put(name, round(value)));
        points.forEach(point -> values.put(point.tenor(), round(point.value())));
        Map<String, Object> latest = database.row("SELECT pkSnapshotID, fldVersion "
                + "FROM fimalib_data.tblCurveSnapshots WHERE fkCurveID = ? AND fldCurveDate = ? AND fkDataSourceID = ? "
                + "ORDER BY fldVersion DESC LIMIT 1", curveId, date, sourceId);
        if (latest != null) {
            Map<String, BigDecimal> stored = new HashMap<>();
            for (Map<String, Object> row : database.rows("SELECT pkParameter AS name, fldValue "
                    + "FROM fimalib_data.tblCurveParameters WHERE pkfkSnapshotID = ? UNION ALL "
                    + "SELECT fldTenor, fldValue FROM fimalib_data.tblCurvePoints WHERE pkfkSnapshotID = ?",
                    latest.get("pkSnapshotID"), latest.get("pkSnapshotID"))) {
                stored.put((String)row.get("name"), round((BigDecimal)row.get("fldValue")));
            }
            if (stored.equals(values)) {
                return false;
            }
        }
        UUID id = Import.newId();
        database.insert("fimalib_data.tblCurveSnapshots", Row.of("pkSnapshotID", id).with("fkCurveID", curveId)
                .with("fldCurveDate", date).with("fkDataSourceID", sourceId)
                .with("fldVersion", latest == null ? 1 : ((Number)latest.get("fldVersion")).intValue() + 1)
                .with("fldRecorded", Import.now()).with("fkRunID", runId).with("fkRawRecordID", rawRecord));
        for (String name : parameters.keySet()) {
            database.insert("fimalib_data.tblCurveParameters", Row.of("pkfkSnapshotID", id)
                    .with("pkParameter", name).with("fldValue", values.get(name)));
        }
        for (CurvePoint point : points) {
            database.insert("fimalib_data.tblCurvePoints", Row.of("pkfkSnapshotID", id)
                    .with("pkPointKind", point.kind()).with("pkTerm", point.term()).with("pkSecondAxis", 0)
                    .with("fldTenor", point.tenor()).with("fldValue", values.get(point.tenor())));
        }
        return true;
    }

    /** An economic indicator of tblIndicators. */
    record Indicator(long id, String code, String name, String unit, String currency) {
    }

    Indicator findIndicator(String code) throws ConversionException, SQLException {
        Map<String, Object> row = database.row("SELECT * FROM fimalib_static.tblIndicators WHERE fldIndicatorCode = ?",
                code);
        if (row == null) {
            throw new ConversionException("The indicator " + code + " is missing in tblIndicators");
        }
        return new Indicator(((Number)row.get("pkIndicatorID")).longValue(), code, (String)row.get("fldIndicatorName"),
                (String)row.get("fldUnit"), (String)row.get("fldCurrencyCode"));
    }

    /**
     * Saves how this source defines an indicator and who collected the data.
     *
     * @return true if something was written
     */
    boolean saveIndicatorSource(Indicator indicator, String key, String name, String definition, String originalSource,
            UUID rawRecord) throws SQLException {
        Row id = Row.of("pkfkIndicatorID", indicator.id()).with("pkfkDataSourceID", sourceId);
        Row values = Row.of("fldSourceKey", key).with("fldSourceName", name).with("fldDefinition", definition)
                .with("fldOriginalSource", originalSource);
        Map<String, Object> stored = database.row("SELECT * FROM fimalib_static.tblIndicatorSources "
                + "WHERE pkfkIndicatorID = ? AND pkfkDataSourceID = ?", indicator.id(), sourceId);
        if (stored != null && values.entrySet().stream().allMatch(e -> e.getValue().equals(stored.get(e.getKey())))) {
            return false;
        }
        values.with("fkRawRecordID", rawRecord);
        if (stored == null) {
            values.putAll(id);
            database.insert("fimalib_static.tblIndicatorSources", values);
        } else {
            database.update("fimalib_static.tblIndicatorSources", values, id);
        }
        return true;
    }

    /** Returns the number of a country by its code with three letters. */
    long findCountry(String code) throws ConversionException, SQLException {
        Long id = database.number("SELECT pkfkInstrumentID FROM fimalib_static.tblCountries WHERE fldCountryCode3 = ?",
                code);
        if (id == null) {
            throw new ConversionException("Unknown country " + code);
        }
        return id;
    }

    /** Returns the number of a country by its code with two letters. */
    long findCountryByShortCode(String code) throws ConversionException, SQLException {
        Long id = database.number("SELECT pkfkInstrumentID FROM fimalib_static.tblCountries WHERE fldCountryCode = ?",
                code);
        if (id == null) {
            throw new ConversionException("Unknown country " + code);
        }
        return id;
    }

    long findCountryGroup(String code) throws ConversionException, SQLException {
        Long id = database.number("SELECT pkfkInstrumentID FROM fimalib_static.tblCountryGroups WHERE fldGroupCode = ?",
                code);
        if (id == null) {
            throw new ConversionException("Unknown country group " + code);
        }
        return id;
    }

    /**
     * A value of an indicator.
     *
     * @param value the value, or null if there is none
     * @param status provisional, estimated or final, see tblSeriesValues
     */
    record Observation(BigDecimal value, String status) {
    }

    /** Saves the yearly values of a source that does not tell which of them are provisional. */
    boolean saveIndicator(Indicator indicator, long area, String key, Map<LocalDate, BigDecimal> values,
            UUID rawRecord) throws ConversionException, SQLException {
        Map<LocalDate, Observation> observations = new TreeMap<>();
        values.forEach((date, value) -> observations.put(date, new Observation(value, "final")));
        return saveIndicator(indicator, area, key, "yearly", observations, rawRecord);
    }

    /**
     * Saves the values of an indicator. A different value or status for a known
     * period becomes a new version, a value that the source has removed is
     * withdrawn.
     *
     * @param area number of the country or country group
     * @param key key of the series at the source
     * @param frequency yearly, quarterly or monthly
     * @param values the values by the last day of the period
     * @return true if something was written
     */
    boolean saveIndicator(Indicator indicator, long area, String key, String frequency,
            Map<LocalDate, Observation> values, UUID rawRecord) throws ConversionException, SQLException {
        Long id = database.number("SELECT pkSeriesID FROM fimalib_data.tblSeries WHERE fkIndicatorID = ? "
                + "AND fkInstrumentID = ? AND fkDataSourceID = ? AND fldFrequency = ?",
                indicator.id(), area, sourceId, frequency);
        Map<LocalDate, Map<String, Object>> latest = new HashMap<>();
        if (id != null) {
            // Later versions replace earlier ones.
            for (Map<String, Object> row : database.rows("SELECT pkValueDate, pkVersion, fldValue, fldStatus "
                    + "FROM fimalib_data.tblSeriesValues WHERE pkSeriesID = ? ORDER BY pkValueDate, pkVersion", id)) {
                latest.put(((Date)row.get("pkValueDate")).toLocalDate(), row);
            }
        }
        List<Map<String, ?>> rows = new ArrayList<>();
        for (Map.Entry<LocalDate, Observation> entry : values.entrySet()) {
            Map<String, Object> stored = latest.get(entry.getKey());
            BigDecimal value = entry.getValue().value() == null ? null : round(entry.getValue().value());
            String status = value == null ? "withdrawn" : entry.getValue().status();
            if (stored == null ? value == null
                    : same(value, (BigDecimal)stored.get("fldValue")) && status.equals(stored.get("fldStatus"))) {
                continue;
            }
            if (id == null) {
                id = createIndicatorSeries(indicator, area, key, frequency);
            }
            rows.add(Row.of("pkSeriesID", id).with("pkValueDate", entry.getKey())
                    .with("pkVersion", stored == null ? 1 : ((Number)stored.get("pkVersion")).intValue() + 1)
                    .with("fldValue", value).with("fldRecorded", Import.now())
                    .with("fldStatus", status)
                    .with("fkRawRecordID", rawRecord).with("fkRunID", runId));
        }
        database.insertAll("fimalib_data.tblSeriesValues", rows);
        return !rows.isEmpty();
    }

    private long createIndicatorSeries(Indicator indicator, long area, String key, String frequency)
            throws ConversionException, SQLException {
        Map<String, Object> row = database.row(
                "SELECT fldDescription FROM fimalib_static.tblInstruments WHERE pkInstrumentID = ?", area);
        return database.insert("fimalib_data.tblSeries", Row.of("fkInstrumentID", area)
                .with("fldSeriesName", indicator.name() + ", " + row.get("fldDescription"))
                .with("fkDataSourceID", sourceId).with("fldMeasure", "indicator").with("fkIndicatorID", indicator.id())
                .with("fldFrequency", frequency).with("fldUnit", indicator.unit())
                .with("fkCurrencyID", indicator.currency() == null ? null : references.currency(indicator.currency()))
                .with("fldSourceKey", key));
    }

    /** Rounds to the precision of the database, otherwise every import would find a difference. */
    static BigDecimal round(BigDecimal value) {
        return value.setScale(12, RoundingMode.HALF_UP);
    }

    private long findSeries(long bond, String measure) throws SQLException {
        String key = bond + "/" + measure;
        Long id = series.get(key);
        if (id == null) {
            id = database.number("SELECT pkSeriesID FROM fimalib_data.tblSeries WHERE fkInstrumentID = ? "
                    + "AND fkDataSourceID = ? AND fldMeasure = ? AND fldPriceType = 'reference'",
                    bond, sourceId, measure);
        }
        if (id == null) {
            boolean price = measure.equals("close");
            Map<String, Object> data = database.row("SELECT i.fldDescription, b.fkCurrencyID "
                    + "FROM fimalib_static.tblInstruments i JOIN fimalib_static.tblBonds b "
                    + "ON b.pkfkInstrumentID = i.pkInstrumentID WHERE i.pkInstrumentID = ?", bond);
            id = database.insert("fimalib_data.tblSeries", Row.of("fkInstrumentID", bond)
                    .with("fldSeriesName", data.get("fldDescription") + (price ? ", price" : ", yield"))
                    .with("fkDataSourceID", sourceId).with("fldPriceType", "reference")
                    .with("fldQuotation", price ? "cleanPercent" : "yield").with("fldMeasure", measure)
                    .with("fldFrequency", "daily").with("fldUnit", price ? "percentOfNominal" : "rate")
                    .with("fkCurrencyID", data.get("fkCurrencyID")));
        }
        series.put(key, id);
        return id;
    }

    static boolean same(BigDecimal a, BigDecimal b) {
        return a == null || b == null ? Objects.equals(a, b) : a.compareTo(b) == 0;
    }
}
