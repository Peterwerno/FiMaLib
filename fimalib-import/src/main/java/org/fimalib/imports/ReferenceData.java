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
import java.nio.charset.StandardCharsets;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.Currency;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * Creates the sources, licences, countries, currencies and other rows that the
 * imports refer to. Existing rows are left as they are, so that an administrator
 * can change them.
 */
class ReferenceData {

    /** The day on which the terms of use were read. */
    private static final LocalDate TERMS_CHECKED = LocalDate.of(2026, 12, 25);

    /** Numbers of tblInstrumentTypes, the same in every installation. */
    static final int TYPE_COUNTRY = 2;
    static final int TYPE_LEGAL_ENTITY = 3;
    static final int TYPE_PLACE = 5;
    static final int TYPE_CURRENCY = 11;
    static final int TYPE_RATE = 12;
    static final int TYPE_CURVE = 13;
    static final int TYPE_BOND = 21;
    static final int TYPE_SHARE = 24;
    static final int TYPE_FUTURE = 25;

    /** Names of the curves. */
    static final String CURVE_BUND = "German government zero curve, Bundesbank";
    static final String CURVE_EURO_AAA = "Euro area AAA government zero curve, ECB";
    static final String CURVE_EURO_ALL = "Euro area government zero curve, all ratings, ECB";
    static final String CURVE_TREASURY = "US Treasury par curve";

    /** The price index of the German inflation linked bonds, 2025 = 100. */
    static final String HICP_BUND = "HICP excluding tobacco, euro area, unrevised";
    /** The same with the base year that was used until 1 March 2026. */
    static final String HICP_BUND_2015 = "HICP excluding tobacco, euro area, unrevised, 2015 = 100";

    private static final String BUNDESBANK_TERMS = "https://www.bundesbank.de/de/startseite/benutzerhinweise/"
            + "nutzungsbedingungen-fuer-den-allgemeinen-gebrauch-der-website-763554";

    /** Data sources. ISIN and CUSIP decide on the use of the identifiers only. */
    enum Provider {
        TREASURY("U.S. Treasury Fiscal Data", "https://fiscaldata.treasury.gov/",
                "https://fiscaldata.treasury.gov/api-documentation/"),
        FINANZAGENTUR("Bundesrepublik Deutschland - Finanzagentur GmbH", "https://www.deutsche-finanzagentur.de/",
                "https://www.deutsche-finanzagentur.de/impressum"),
        BUNDESBANK("Deutsche Bundesbank, prices of German government securities", "https://www.bundesbank.de/",
                BUNDESBANK_TERMS),
        BUNDESBANK_STATISTICS("Deutsche Bundesbank, statistics", "https://www.bundesbank.de/", BUNDESBANK_TERMS),
        ECB("European Central Bank, ECB Data Portal", "https://data.ecb.europa.eu/",
                "https://www.ecb.europa.eu/stats/ecb_statistics/governance_and_quality_framework/html/usage_policy.en.html"),
        TREASURY_RATES("U.S. Department of the Treasury, interest rate statistics", "https://home.treasury.gov/",
                "https://home.treasury.gov/subfooter/site-policies-and-notices"),
        WORLD_BANK("World Bank, World Development Indicators", "https://databank.worldbank.org/source/world-development-indicators",
                "https://www.worldbank.org/ext/en/legal/terms-conditions/datasets"),
        EUROSTAT("Eurostat", "https://ec.europa.eu/eurostat", "https://ec.europa.eu/eurostat/help/copyright-notice"),
        ISIN("ISIN", null, null),
        CUSIP("CUSIP", null, null),
        HISTORYDB("historydb.werno.com, transcribed by hand", null, null),
        BBZ("Berliner Börsen-Zeitung, transcribed by hand", null, null),
        BBZ_SCANS("Berliner Börsen-Zeitung, read from scans of the Staatsbibliothek zu Berlin (ZEFYS)",
                "https://zefys.staatsbibliothek-berlin.de/", null),
        SALING("Saling, Die Börsen-Papiere, 1870/71, transcribed by hand", null, null),
        OWN("Own share data", null, null);

        final String title;
        final String url;
        final String termsUrl;

        Provider(String title, String url, String termsUrl) {
            this.title = title;
            this.url = url;
            this.termsUrl = termsUrl;
        }

        /** Data that the user provides, without terms of a website. */
        boolean own() {
            return this == OWN || this == HISTORYDB || this == BBZ || this == BBZ_SCANS || this == SALING;
        }
    }

    private final Database database;
    private final Map<Provider, Long> providers = new EnumMap<>(Provider.class);
    private final Map<Provider, Long> codeTypes = new EnumMap<>(Provider.class);
    private final Map<String, Long> instruments = new HashMap<>();
    private final Map<String, Long> conventions = new HashMap<>();
    private final long userId;

    ReferenceData(Database database) throws SQLException {
        this.database = database;
        // Shipped with the schema. The table is missing before version 1.1.0.
        for (Map<String, Object> row : database.rows(
                "SELECT fldConventionCode, pkConventionID FROM fimalib_static.tblConventions")) {
            conventions.put((String)row.get("fldConventionCode"), ((Number)row.get("pkConventionID")).longValue());
        }
        for (Provider provider : Provider.values()) {
            providers.put(provider, find("fimalib_static.tblDataSources", "pkDataSourceID",
                    Row.of("fldSourceName", provider.title), Row
                            .of("fldSourceKind", provider.own() ? "own" : "public")
                            .with("fldURL", provider.url).with("fldTermsURL", provider.termsUrl)
                            .with("fldTermsChecked", provider.own() ? null
                                    : provider == Provider.WORLD_BANK || provider == Provider.EUROSTAT
                                            ? LocalDate.of(2026, 12, 26) : TERMS_CHECKED).with("fldActive", true)));
            // Older versions did not store the address of the terms.
            database.update("fimalib_static.tblDataSources", Row.of("fldTermsURL", provider.termsUrl),
                    Row.of("pkDataSourceID", id(provider)).with("ifnull(fldTermsURL, '')", ""));
        }
        for (Provider provider : List.of(Provider.ISIN, Provider.CUSIP)) {
            int length = provider == Provider.ISIN ? 12 : 9;
            codeTypes.put(provider, find("fimalib_static.tblInstrumentCodeTypes", "pkInstrumentCodeTypeID",
                    Row.of("fldInstrumentCodeTypeName", provider.title), Row.of("fldMinLength", length)
                            .with("fldMaxLength", length).with("fkDataSourceID", providers.get(provider))));
        }
        codeTypes.put(Provider.OWN, find("fimalib_static.tblInstrumentCodeTypes", "pkInstrumentCodeTypeID",
                Row.of("fldInstrumentCodeTypeName", "Own code"), Row.of("fkDataSourceID", id(Provider.OWN))));
        codeTypes.put(Provider.HISTORYDB, find("fimalib_static.tblInstrumentCodeTypes", "pkInstrumentCodeTypeID",
                Row.of("fldInstrumentCodeTypeName", "Number in historydb"),
                Row.of("fkDataSourceID", id(Provider.HISTORYDB))));
        createLicences();
        createInstruments();
        userId = find("fimalib_user.tblUsers", "pkUserID",
                Row.of("fldUserKind", "technical").with("fldDisplayName", "FiMaLib import"),
                Row.of("fldCreated", Import.now()));
    }

    long id(Provider provider) {
        return providers.get(provider);
    }

    long codeType(Provider provider) {
        return codeTypes.get(provider);
    }

    /** Returns the number of a country (DE, US), currency (EUR, DEM, USD), issuer, rate or curve. */
    long instrument(String key) {
        return instruments.get(key);
    }

    /** Returns the number of a currency by its ISO code and creates it if it is missing. */
    long currency(String code) throws ConversionException, SQLException {
        Currency currency;
        try {
            currency = Currency.getInstance(code);
        } catch (IllegalArgumentException e) {
            throw new ConversionException("Unknown currency: " + code);
        }
        int decimals = currency.getDefaultFractionDigits();
        if (decimals < 0) {
            throw new ConversionException("Not a currency of a country: " + code);
        }
        // Not only once: the row is missing again if an earlier import was rolled back.
        create("currency/" + code, code, TYPE_CURRENCY, currency.getDisplayName(Locale.ENGLISH),
                "fimalib_static.tblCurrencies", Row.of("fldISOCode", code).with("fldDecimals", decimals)
                        .with("fldSubunits", BigDecimal.TEN.pow(decimals)));
        return instrument(code);
    }

    /** Returns the number of a currency that existed before ISO 4217 and creates it if it is missing. */
    long historicalCurrency(String key, String name, Integer subunits) throws SQLException {
        String code = "historical/" + key;
        create("currency/" + code, code, TYPE_CURRENCY, name, "fimalib_static.tblCurrencies",
                Row.of("fldSubunits", subunits));
        return instrument(code);
    }

    /** Returns the number of a venue without MIC and creates it if it is missing. */
    long venue(String name, String kind) throws SQLException {
        return find("fimalib_static.tblVenues", "pkVenueID", Row.of("fldVenueName", name), Row.of("fldVenueKind", kind));
    }

    /** Returns the number of a market convention that is shipped with the schema. */
    long convention(String code) {
        Long id = conventions.get(code);
        if (id == null) {
            throw new IllegalStateException("The convention " + code + " is missing in tblConventions");
        }
        return id;
    }

    long userId() {
        return userId;
    }

    /** The same security gets the same UUID in every installation. */
    static UUID uuid(String key) {
        return UUID.nameUUIDFromBytes(("https://fimalib.org/" + key).getBytes(StandardCharsets.UTF_8));
    }

    private void createLicences() throws SQLException {
        licence(Provider.TREASURY, "U.S. Treasury Fiscal Data, open data", true,
                "Source: U.S. Department of the Treasury, Fiscal Data", null,
                "display", "calculate", "export", "redistribute", "website");
        licence(Provider.FINANZAGENTUR, "Finanzagentur, terms of the website", true,
                "Quelle: Bundesrepublik Deutschland - Finanzagentur GmbH",
                "Storing, copying and passing on is permitted. The information must not be altered.",
                "display", "calculate", "export", "redistribute", "website");
        // No group: nobody has access until an administrator adds one to tblLicenceGroups.
        licence(Provider.BUNDESBANK, "Bundesbank reference prices, publication not confirmed", false,
                "Quelle: Deutsche Bundesbank",
                "The prices are determined at the Frankfurt Stock Exchange. Ask the Bundesbank before publishing them.",
                "display", "calculate");
        licence(Provider.BUNDESBANK_STATISTICS, "Bundesbank, terms of the website", true,
                "Quelle: Deutsche Bundesbank",
                "Storing, copying and passing on is permitted, also for business. The information must not be altered.",
                "display", "calculate", "export", "redistribute", "website");
        licence(Provider.ECB, "ESCB statistics, free reuse", true, "Source: ECB statistics",
                "Free of charge if the source is quoted. The statistics and their metadata must not be modified.",
                "display", "calculate", "export", "redistribute", "website");
        licence(Provider.TREASURY_RATES, "U.S. Treasury interest rate statistics, work of the US government", true,
                "Source: U.S. Department of the Treasury",
                "The website has no terms of use for the rates. Works of the US government have no copyright in the US.",
                "display", "calculate", "export", "redistribute", "website");
        licence(Provider.WORLD_BANK, "World Bank datasets, CC BY 4.0", true,
                "The World Bank: World Development Indicators",
                "The original source in tblIndicatorSources belongs to the credit line. Do not suggest that the World Bank "
                        + "supports FiMaLib. Before adding an indicator, check its licence: some belong to others.",
                "display", "calculate", "export", "redistribute", "website");
        licence(Provider.EUROSTAT, "Eurostat, reuse with acknowledgement of the source", true, "Source: Eurostat",
                "Commercial use is permitted for the EU, EFTA and the candidate countries only. State changes of the data. "
                        + "Eurostat is not responsible for them.",
                "display", "calculate", "export", "redistribute", "website");
        // The user got the data from somewhere, FiMaLib does not know under which terms.
        licence(Provider.OWN, "Own share data, internal use", false, null,
                "Check the terms of the provider the data comes from before giving access to a group.",
                "display", "calculate");
        for (Provider provider : List.of(Provider.HISTORYDB, Provider.BBZ, Provider.BBZ_SCANS, Provider.SALING)) {
            licence(provider, provider.title + ", internal use", false, "Source: " + provider.title,
                    "The administrator decides who has access and whether the data is published.", "display", "calculate");
        }
        // ISIN and CUSIP have no licence on purpose: their use has not been clarified.
    }

    private void licence(Provider provider, String name, boolean allGroups, String attribution, String notes,
            String... usages) throws SQLException {
        String table = "fimalib_static.tblLicences";
        if (database.row("SELECT pkLicenceID FROM " + table + " WHERE fldLicenceName = ?", name) != null) {
            return;
        }
        long id = database.insert(table, Row.of("fldLicenceName", name).with("fldStartDate", TERMS_CHECKED)
                .with("fldAllGroups", allGroups).with("fldDerivedRule", allGroups ? "free" : "internal")
                .with("fldAttribution", attribution).with("fldEndAction", "block").with("fldNotes", notes));
        database.insert("fimalib_static.tblLicenceSources",
                Row.of("pkfkLicenceID", id).with("pkfkDataSourceID", id(provider)));
        for (String usage : usages) {
            database.insert("fimalib_static.tblLicenceUsages", Row.of("pkfkLicenceID", id).with("pkUsage", usage));
        }
    }

    private void createInstruments() throws SQLException {
        country("DE", "Germany");
        country("US", "United States");
        currency("EUR", "Euro", Row.of("fldValidFrom", LocalDate.of(1999, 1, 1)));
        currency("USD", "US dollar", new Row());
        currency("DEM", "Deutsche Mark", Row.of("fldValidTo", LocalDate.of(1998, 12, 31))
                .with("fkSuccessorID", instrument("EUR"))
                .with("fldSuccessorRate", new BigDecimal("0.511291881196"))); // 1 / 1.95583
        issuer("Federal Republic of Germany", "DE", Provider.FINANZAGENTUR);
        issuer("United States of America", "US", Provider.TREASURY);
        rate(HICP_BUND, "inflation", "EUR", null, "index");
        rate(HICP_BUND_2015, "inflation", "EUR", null, "index");
        // Older versions did not store that both are the same index.
        database.update("fimalib_static.tblReferenceRates", Row.of("fkFormerID", instrument(HICP_BUND_2015)),
                Row.of("pkfkInstrumentID", instrument(HICP_BUND)).with("ifnull(fkFormerID, 0)", 0));
        rate("CPI-U, U.S. city average, not seasonally adjusted", "inflation", "USD", null, "index");
        rate("13-week Treasury bill, high rate at auction", "term", "USD", "3M", "rate");
        // The compounding follows from the definitions of the sources, see README.md.
        curve(CURVE_BUND, "zero", "EUR", "German government", "annual", "svensson");
        curve(CURVE_EURO_AAA, "zero", "EUR", "AAA governments", "continuous", "svensson");
        curve(CURVE_EURO_ALL, "zero", "EUR", "governments", "continuous", "svensson");
        curve(CURVE_TREASURY, "par", "USD", "US government", "semiannual", "linear");
    }

    private void country(String code, String name) throws SQLException {
        create("country/" + code, code, TYPE_COUNTRY, name, "fimalib_static.tblCountries",
                Row.of("fldISOCode", code));
    }

    private void currency(String code, String name, Row values) throws SQLException {
        create("currency/" + code, code, TYPE_CURRENCY, name, "fimalib_static.tblCurrencies",
                values.with("fldISOCode", code).with("fldDecimals", 2).with("fldSubunits", 100));
    }

    private void issuer(String name, String country, Provider provider) throws SQLException {
        create("issuer/" + country, name, TYPE_LEGAL_ENTITY, name, "fimalib_static.tblLegalEntities",
                Row.of("pkfkDataSourceID", id(provider)).with("fldEntityKind", "government")
                        .with("fkCountryID", instrument(country))
                        .with("fkEconomicCountryID", instrument(country)));
    }

    private void rate(String name, String kind, String currency, String tenor, String unit) throws SQLException {
        create("rate/" + name, name, TYPE_RATE, name, "fimalib_static.tblReferenceRates",
                Row.of("fldRateKind", kind).with("fkCurrencyID", instrument(currency))
                        .with("fldTenor", tenor).with("fldUnit", unit));
    }

    private void curve(String name, String kind, String currency, String issuers, String compounding,
            String interpolation) throws SQLException {
        create("curve/" + name, name, TYPE_CURVE, name, "fimalib_static.tblCurves",
                Row.of("fldCurveKind", kind).with("fkCurrencyID", instrument(currency))
                        .with("fldIssuerGroup", issuers).with("fldCompounding", compounding)
                        .with("fldDaycount", "ACT_365").with("fldInterpolation", interpolation)
                        .with("fldExtrapolation", "none"));
    }

    private void create(String uuidKey, String key, int type, String name, String table, Row values)
            throws SQLException {
        UUID uuid = uuid(uuidKey);
        Long id = database.number("SELECT pkInstrumentID FROM fimalib_static.tblInstruments WHERE fldUUID = ?", uuid);
        if (id == null) {
            id = database.insert("fimalib_static.tblInstruments", Row.of("fldUUID", uuid)
                    .with("fkInstrumentTypeID", type).with("fldDescription", name)
                    .with("fldOrigin", "local").with("fldStatus", "active"));
            database.insert(table, values.with("pkfkInstrumentID", id));
        }
        instruments.put(key, id);
    }

    /** Returns the number of the row with the given key and creates the row if it does not exist. */
    private long find(String table, String idColumn, Row key, Row values) throws SQLException {
        String condition = String.join(" = ? AND ", key.keySet()) + " = ?";
        Long id = database.number("SELECT min(" + idColumn + ") FROM " + table + " WHERE " + condition,
                key.values().toArray());
        if (id != null) {
            return id;
        }
        Row row = new Row();
        row.putAll(key);
        row.putAll(values);
        return database.insert(table, row);
    }
}
