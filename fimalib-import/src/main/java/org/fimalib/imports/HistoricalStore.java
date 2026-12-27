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
import java.sql.Date;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * Writes shares, prices and events from the time before there were identifiers
 * and ISO currencies. Shares of historydb are recognised by their number there.
 */
class HistoricalStore {

    private static final ReferenceData.Provider STATIC = ReferenceData.Provider.HISTORYDB;
    /** The start of a period that is unknown or has no start. */
    private static final LocalDate ALWAYS = LocalDate.of(1000, 1, 1);

    private final Database database;
    private final ReferenceData references;
    private final long runId;
    private final Store store;
    private final long sourceId;
    private final Map<String, Long> series = new HashMap<>();
    private final Map<String, Long> places = new HashMap<>();

    HistoricalStore(Database database, ReferenceData references, long runId, Store store) {
        this.database = database;
        this.references = references;
        this.runId = runId;
        this.store = store;
        this.sourceId = references.id(STATIC);
    }

    long currency(String key, String name, Integer subunits) throws SQLException {
        return references.historicalCurrency(key, name, subunits);
    }

    /** A saved row. */
    record Saved(long id, boolean changed) {
    }

    /** Saves a sector. A sector without parent gets it later with {@link #saveParent}. */
    Saved saveSector(long key, String name) throws SQLException {
        return save("fimalib_static.tblSectors", "pkSectorID",
                Row.of("fkDataSourceID", sourceId).with("fldSourceKey", Long.toString(key)),
                Row.of("fldSectorName", name), null);
    }

    /** @return true if something was written */
    boolean saveParent(long sector, long parent) throws SQLException {
        return save("fimalib_static.tblSectors", "pkSectorID", Row.of("pkSectorID", sector),
                Row.of("fkParentSectorID", parent), null).changed();
    }

    /**
     * Saves a company with its sector.
     *
     * @param legalName the full name, or null
     * @param founded the date of foundation, or null
     * @param sector the number of the sector, or null
     */
    Saved saveCompany(long key, String name, String legalName, LocalDate founded, String city, Long sector,
            UUID rawRecord) throws SQLException {
        Saved company = saveInstrument("historydb/company/" + key, ReferenceData.TYPE_LEGAL_ENTITY, name);
        long id = company.id();
        boolean changed = company.changed() | save("fimalib_static.tblLegalEntities", null,
                Row.of("pkfkInstrumentID", id).with("pkfkDataSourceID", sourceId),
                Row.of("fldEntityKind", "company").with("fldFounded", founded).with("fldCity", city), rawRecord).changed();
        if (legalName != null) {
            changed |= save("fimalib_static.tblInstrumentNames", "pkNameID",
                    Row.of("fkInstrumentID", id).with("fkDataSourceID", sourceId).with("fldLanguage", "de")
                            .with("fldNameKind", "legal"), Row.of("fldName", legalName), null).changed();
        }
        if (sector != null) {
            changed |= save("fimalib_static.tblSectorMembers", null, Row.of("pkfkInstrumentID", id)
                    .with("pkfkSectorID", sector).with("pkStartDate", ALWAYS), new Row(), rawRecord)
                    .changed();
        }
        return new Saved(id, changed);
    }

    /**
     * Saves the main seat of a company, and its place if that is new.
     *
     * @param place the code in places.csv
     * @param basis stated or name
     * @param founded the date of foundation, or null
     * @param end the last day for which the source is valid
     * @return true if something was written
     */
    boolean saveSeat(long company, String place, String basis, LocalDate founded, LocalDate end, UUID rawRecord)
            throws SQLException {
        LocalDate start = founded == null || founded.isAfter(end) ? ALWAYS : founded;
        return save("fimalib_static.tblEntitySeats", null, Row.of("pkfkEntityID", company)
                .with("pkfkDataSourceID", sourceId).with("pkSeatKind", "main"), Row.of("pkStartDate", start)
                        .with("fldEndDate", end).with("fkPlaceID", place(place)).with("fldBasis", basis), rawRecord).changed();
    }

    /**
     * Returns the number of a place. A new place gets its countries from
     * place-histories.csv. Existing ones stay as they are, they may have been
     * corrected in the database.
     */
    private long place(String code) throws SQLException {
        Long id = places.get(code);
        if (id == null) {
            id = database.number("SELECT pkfkInstrumentID FROM fimalib_static.tblPlaces WHERE fldPlaceCode = ?", code);
        }
        if (id == null) {
            List<String> place = HistoryDb.readResource("places.csv").stream().filter(cells -> cells.get(0).equals(code))
                    .findFirst().orElseThrow(() -> new IllegalStateException("Unknown place " + code));
            id = save("fimalib_static.tblInstruments", "pkInstrumentID", Row.of("fldUUID", ReferenceData.uuid("place/" + code)),
                    Row.of("fkInstrumentTypeID", ReferenceData.TYPE_PLACE).with("fldDescription", place.get(1))
                            .with("fldOrigin", "local").with("fldStatus", "active"), null).id();
            database.insert("fimalib_static.tblPlaces", Row.of("pkfkInstrumentID", id).with("fldPlaceCode", code));
            for (List<String> period : HistoryDb.readResource("place-histories.csv")) {
                if (period.get(0).equals(place.get(2))) {
                    database.insert("fimalib_static.tblPlaceCountries", Row.of("pkfkPlaceID", id)
                            .with("pkStartDate", LocalDate.parse(period.get(1)))
                            .with("fldEndDate", period.get(2).isEmpty() ? null : LocalDate.parse(period.get(2)))
                            .with("fkCountryID", database.number("SELECT pkfkInstrumentID FROM fimalib_static.tblCountries "
                                    + "WHERE fldCountryCode = ?", period.get(3)))
                            .with("fldStatus", period.get(4)));
                }
            }
        }
        places.put(code, id);
        return id;
    }

    /** Saves a share. The nominal value is unknown. */
    Saved saveShare(long key, String name, long company, boolean preferred, Long currency, UUID rawRecord)
            throws SQLException {
        Saved share = saveInstrument("historydb/share/" + key, ReferenceData.TYPE_SHARE, name);
        boolean changed = share.changed() | save("fimalib_static.tblInstrumentCodes", "pkCodeID",
                Row.of("fkInstrumentCodeTypeID", references.codeType(STATIC)).with("fldCode", Long.toString(key)),
                Row.of("fkInstrumentID", share.id()), rawRecord).changed()
                | save("fimalib_static.tblShares", null,
                        Row.of("pkfkInstrumentID", share.id()).with("pkfkDataSourceID", sourceId),
                        Row.of("fkIssuerID", company).with("fldShareClass", preferred ? "preferred" : "common")
                                .with("fkCurrencyID", currency), rawRecord).changed();
        return new Saved(share.id(), changed);
    }

    /** Returns the number of a share of historydb, or null if it was not imported. */
    Long findShare(long key) throws SQLException {
        return find("historydb/share/" + key);
    }

    /**
     * Saves a security that has neither a number nor a known issuer. It is
     * recognised by its key. Bonds get no terms, because the lists do not have them.
     *
     * @param shareClass common, preferred or null, only for shares
     */
    Saved saveSecurity(String key, String name, boolean bond, String shareClass, UUID rawRecord) throws SQLException {
        Saved security = saveInstrument(key, bond ? ReferenceData.TYPE_BOND : ReferenceData.TYPE_SHARE, name);
        boolean changed = security.changed();
        if (!bond) {
            changed |= save("fimalib_static.tblShares", null, Row.of("pkfkInstrumentID", security.id())
                    .with("pkfkDataSourceID", references.id(ReferenceData.Provider.BBZ_SCANS)),
                    Row.of("fldShareClass", shareClass), rawRecord).changed();
        }
        return new Saved(security.id(), changed);
    }

    /**
     * How a price was quoted.
     *
     * @param provider the publication
     * @param venue the name of the exchange
     * @param priceType trade, bid, ask or null if it is not clear
     * @param unit percentOfNominal, perUnit for an amount per share, or null if the publication does not state it
     * @param time the time of the price in the words of the publication, or null for the prices of the whole day
     * @param correction what was corrected in the quotation, or null
     */
    record Quotation(ReferenceData.Provider provider, String venue, String priceType, String unit, Long currency,
            String time, String correction) {
    }

    /**
     * Saves a price. A different value for a known date becomes a new version.
     *
     * @param measure open, high, low, close, or price for any other time
     * @param status provisional, final or null, see {@link Store#saveValue}
     * @return true if something was written
     */
    boolean savePrice(long security, Quotation quotation, String measure, LocalDate date, BigDecimal value,
            String status, UUID rawRecord) throws SQLException {
        long source = references.id(quotation.provider());
        long venue = references.venue(quotation.venue(), quotation.venue().equals("OTC") ? "otc" : "exchange");
        String key = security + "/" + source + "/" + venue + "/" + quotation.priceType() + "/" + measure
                + "/" + quotation.unit() + "/" + quotation.time();
        Long id = series.get(key);
        if (id == null) {
            id = database.number("SELECT pkSeriesID FROM fimalib_data.tblSeries WHERE fkInstrumentID = ? "
                    + "AND fkDataSourceID = ? AND fkVenueID = ? AND fldPriceType <=> ? AND fldMeasure = ? "
                    + "AND fldQuotation <=> ? AND fldSourceKey <=> ?", security, source, venue, quotation.priceType(),
                    measure, quotation.unit(), quotation.time());
        }
        if (id == null) {
            id = database.insert("fimalib_data.tblSeries", Row.of("fkInstrumentID", security).with("fkVenueID", venue)
                    .with("fldSeriesName", "Share price, " + quotation.venue()
                            + (quotation.time() == null ? "" : ", " + quotation.time()))
                    .with("fkDataSourceID", source)
                    .with("fldPriceType", quotation.priceType()).with("fldQuotation", quotation.unit())
                    .with("fldMeasure", measure).with("fldFrequency", "daily")
                    .with("fldUnit", quotation.unit() == null ? "amount" : quotation.unit())
                    .with("fldSourceKey", quotation.time())
                    .with("fkCurrencyID", quotation.currency()).with("fldParameters", quotation.correction()));
        }
        series.put(key, id);
        return store.saveValue(id, date, value, status, rawRecord);
    }

    /**
     * Saves an event of a share. Other values for a known date replace the old
     * ones, because events have no versions.
     *
     * @param values the columns of tblInstrumentEvents
     * @return true if something was written
     */
    boolean saveEvent(long share, String type, LocalDate date, Row values, UUID rawRecord) throws SQLException {
        return save("fimalib_static.tblInstrumentEvents", "pkEventID", Row.of("fkInstrumentID", share)
                .with("fkDataSourceID", sourceId).with("fldEventType", type).with("fldEffective", date), values, rawRecord)
                .changed();
    }

    private Long find(String key) throws SQLException {
        return database.number("SELECT pkInstrumentID FROM fimalib_static.tblInstruments WHERE fldUUID = ?",
                ReferenceData.uuid(key));
    }

    private Saved saveInstrument(String key, int type, String name) throws SQLException {
        return save("fimalib_static.tblInstruments", "pkInstrumentID",
                Row.of("fldUUID", ReferenceData.uuid(key)),
                Row.of("fkInstrumentTypeID", type).with("fldDescription", name).with("fldOrigin", "local")
                        .with("fldStatus", "active"), null);
    }

    /**
     * Inserts a row, or updates it if one of its values has changed.
     *
     * @param idColumn the column with the number of the row, or null
     * @param rawRecord the raw record to note, or null if the table has no column for it
     */
    private Saved save(String table, String idColumn, Row key, Row values, UUID rawRecord) throws SQLException {
        Map<String, Object> stored = database.row("SELECT * FROM " + table + " WHERE "
                + String.join(" = ? AND ", key.keySet()) + " = ?", key.values().toArray());
        Row row = new Row();
        row.putAll(values);
        if (rawRecord != null) {
            row.with("fkRawRecordID", rawRecord);
        }
        if (stored == null) {
            row.putAll(key);
            return new Saved(database.insert(table, row), true);
        }
        long id = idColumn == null ? 0 : ((Number)stored.get(idColumn)).longValue();
        if (values.entrySet().stream().allMatch(entry -> same(entry.getValue(), stored.get(entry.getKey())))) {
            return new Saved(id, false);
        }
        database.update(table, row, key);
        return new Saved(id, true);
    }

    private static boolean same(Object value, Object stored) {
        if (value instanceof BigDecimal number && stored instanceof BigDecimal other) {
            return Store.same(Store.round(number), other);
        }
        if (value instanceof LocalDate && stored instanceof Date date) {
            return value.equals(date.toLocalDate());
        }
        if (value instanceof Number number && stored instanceof Number other) {
            return number.longValue() == other.longValue();
        }
        return Objects.equals(value, stored);
    }
}
