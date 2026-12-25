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
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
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

    Store(Database database, ReferenceData references, ReferenceData.Provider provider, long runId) {
        this.database = database;
        this.references = references;
        this.sourceId = references.id(provider);
        this.runId = runId;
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
                .with("fldIndexed", bond.kind == Bond.Kind.INFLATION));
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
        long seriesId = findSeries(bond, measure);
        Map<String, Object> stored = database.row("SELECT pkVersion, fldValue FROM fimalib_data.tblSeriesValues "
                + "WHERE pkSeriesID = ? AND pkValueDate = ? ORDER BY pkVersion DESC LIMIT 1", seriesId, date);
        if (stored != null && same(value, (BigDecimal)stored.get("fldValue"))) {
            return false;
        }
        database.insert("fimalib_data.tblSeriesValues", Row.of("pkSeriesID", seriesId).with("pkValueDate", date)
                .with("pkVersion", stored == null ? 1 : ((Number)stored.get("pkVersion")).intValue() + 1)
                .with("fldValue", value).with("fldRecorded", Import.now()).with("fldStatus", "final")
                .with("fkRawRecordID", rawRecord).with("fkRunID", runId));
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

    /** Rounds to the precision of the database, otherwise every import would find a difference. */
    private static BigDecimal round(BigDecimal value) {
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

    private static boolean same(BigDecimal a, BigDecimal b) {
        return a == null || b == null ? Objects.equals(a, b) : a.compareTo(b) == 0;
    }
}
