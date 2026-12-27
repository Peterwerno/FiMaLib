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

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Prices of the Berlin exchange from 1857 to 1872, which were transcribed by
 * hand from the Berliner Börsen-Zeitung and from Saling. Reads the dump of the
 * database historydb of historydb.werno.com. See README.md.
 */
class HistoryDb implements Source {

    /** The tables in the order in which they depend on each other. */
    private static final List<String> TABLES = List.of("tblcurrencies", "tblexchanges", "tblsources", "tblquotetypes",
            "tblsharetypes", "tblpriceannexes", "tbleventtypes", "tblsectors", "tblcompanies", "tblsharecurrencies",
            "tblshares", "tblprices", "tblevents", "tblevents_old");
    /** Accounts of the website. They must not get into the raw data. */
    private static final String USERS = "tblusers";

    private static final Pattern CREATE = Pattern.compile("^CREATE TABLE `(\\w+)` \\((.*?)^\\)", Pattern.MULTILINE | Pattern.DOTALL);
    private static final Pattern COLUMN = Pattern.compile("^\\s*`(\\w+)`", Pattern.MULTILINE);
    private static final Pattern INSERT = Pattern.compile("^INSERT INTO `(\\w+)` VALUES\\s*", Pattern.MULTILINE);

    /** The sectors of historydb that are not companies: commodities, precious metals, interest and exchange rates. */
    private static final Set<Long> OTHER_MARKETS = Set.of(36L, 37L, 38L, 39L, 40L, 41L, 42L, 43L, 44L);
    /** The first of the share types that mean a delivery at the end of a month instead of a kind of share. */
    private static final long FIRST_FORWARD = 11;
    /** The time for which the newspaper was compared with the quotations of historydb. */
    private static final LocalDate CORRECTED_FROM = LocalDate.of(1871, 1, 1);
    private static final LocalDate CORRECTED_TO = LocalDate.of(1872, 12, 31);

    /** The last day with prices. Later seats are unknown. */
    private static final LocalDate LAST_DAY = LocalDate.of(1872, 12, 31);

    /** Why a price is in percent, although historydb has it as an amount, by the number of the share. */
    private final Map<Long, String> corrections;
    /** The seats of the companies, by the number of the company. */
    private final Map<Long, Seat> seats;

    /**
     * The seat of a company.
     *
     * @param place the code in places.csv
     * @param basis stated by historydb, or name if it was derived from the name of the company
     */
    record Seat(String place, String basis) {
    }

    HistoryDb() {
        this(readCorrections(), readSeats());
    }

    HistoryDb(Map<Long, String> corrections, Map<Long, Seat> seats) {
        this.corrections = corrections;
        this.seats = seats;
    }

    /** Reads the shares whose prices of 1871 and 1872 were compared with the newspaper, see README.md. */
    static Map<Long, String> readCorrections() {
        Map<Long, String> corrections = new HashMap<>();
        for (List<String> cells : readResource("historydb-percent.csv")) {
            corrections.put(Long.valueOf(cells.get(0)), "Quotation corrected to percent, "
                    + (cells.get(1).equals("printed") ? "printed in the newspaper: " : "assumed: ") + cells.get(2));
        }
        return corrections;
    }

    /** Reads the places of the companies, see README.md. */
    static Map<Long, Seat> readSeats() {
        Map<Long, Seat> seats = new HashMap<>();
        for (List<String> cells : readResource("historydb-seats.csv")) {
            seats.put(Long.valueOf(cells.get(0)), new Seat(cells.get(1), cells.get(2)));
        }
        return seats;
    }

    /** Returns the rows of a CSV file that is shipped with the import, without the header. */
    static List<List<String>> readResource(String name) {
        try (InputStream in = HistoryDb.class.getResourceAsStream(name)) {
            return Values.lines(in.readAllBytes()).stream().skip(1).map(Values::csv).toList();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @Override
    public String name() {
        return "historydb";
    }

    @Override
    public ReferenceData.Provider provider() {
        return ReferenceData.Provider.HISTORYDB;
    }

    @Override
    public String format() {
        return "sql";
    }

    /** One record for the columns of each table and one for each row, sorted by {@link #TABLES}. */
    @Override
    public List<String> split(byte[] file) throws IOException {
        String text = new String(file, StandardCharsets.UTF_8);
        Map<String, List<String>> records = new LinkedHashMap<>();
        TABLES.forEach(table -> records.put(table, new ArrayList<>()));
        for (Matcher create = CREATE.matcher(text); create.find();) {
            if (records.containsKey(create.group(1))) {
                List<String> columns = COLUMN.matcher(create.group(2)).results().map(column -> column.group(1)).toList();
                records.get(create.group(1)).add(create.group(1) + ":" + String.join(",", columns));
            }
        }
        for (Matcher insert = INSERT.matcher(text); insert.find();) {
            String table = insert.group(1);
            if (table.equals(USERS)) {
                throw new IOException("The file contains the accounts of the website. Create it without the table "
                        + USERS + ", see README.md");
            }
            List<String> rows = records.get(table);
            if (rows == null || rows.isEmpty()) {
                throw new IOException("Unexpected table " + table);
            }
            readRows(text, insert.end()).forEach(row -> rows.add(table + " " + row));
        }
        for (String table : TABLES) {
            // The old events are not needed
            if (records.get(table).isEmpty() && !table.equals("tblevents_old")) {
                throw new IOException("The table " + table + " is missing");
            }
        }
        return records.values().stream().flatMap(List::stream).toList();
    }

    /** Returns the rows of an INSERT statement as they are, each with its parentheses. */
    private static List<String> readRows(String text, int start) throws IOException {
        List<String> rows = new ArrayList<>();
        int row = -1;
        boolean quoted = false;
        for (int i = start; i < text.length(); i++) {
            char c = text.charAt(i);
            if (quoted) {
                if (c == '\\') {
                    i++;
                } else if (c == '\'') {
                    quoted = false; // A doubled quote opens the text again
                }
            } else if (c == '\'') {
                quoted = true;
            } else if (c == '(') {
                row = i;
            } else if (c == ')') {
                rows.add(text.substring(row, i + 1));
            } else if (c == ';') {
                return rows;
            }
        }
        throw new IOException("The file is incomplete");
    }

    /** Splits a row into its values, null for NULL. */
    static List<String> values(String row) {
        List<String> values = new ArrayList<>();
        StringBuilder value = new StringBuilder();
        boolean quoted = false;
        boolean text = false;
        for (int i = 1; i < row.length(); i++) {
            char c = row.charAt(i);
            if (quoted && c == '\\') {
                char escaped = row.charAt(++i);
                value.append(escaped == 'n' ? '\n' : escaped == 'r' ? '\r' : escaped == 't' ? '\t' : escaped);
            } else if (c == '\'') {
                if (quoted && row.charAt(i + 1) == '\'') {
                    value.append(row.charAt(++i));
                } else {
                    quoted = !quoted;
                    text = true;
                }
            } else if (!quoted && (c == ',' || c == ')')) {
                values.add(!text && value.toString().equals("NULL") ? null : value.toString());
                value.setLength(0);
                text = false;
            } else {
                value.append(c);
            }
        }
        return values;
    }

    /**
     * Returns the type of a price from its addition in the newspaper: bez
     * (bezahlt) is a trade, also with the rest of the orders as in "bez G", Br or
     * B (Brief) is ask, G (Geld) is bid.
     *
     * @return trade, bid, ask, or null if it is not clear
     */
    static String priceType(String annex) {
        // Several prices for whole, half and quarter shares, only one of which is the stored price
        if (annex == null || annex.matches(".*(\\bv\\.|\\bg\\.|Q).*")) {
            return null;
        }
        if (annex.matches("(?s).*\\bbe?z\\b.*")) {
            return "trade";
        }
        boolean ask = annex.matches("(?s).*\\b([Bb]r|B)\\b.*");
        boolean bid = annex.matches("(?s).*\\b(G|Gld)\\b.*");
        return ask == bid ? null : ask ? "ask" : "bid";
    }

    @Override
    public Converter converter(Store store) {
        return new HistoryConverter(store.historical(), corrections, seats);
    }

    private static final class HistoryConverter implements Converter {

        /** @param unsupported the reason why prices and events cannot be stored, or null */
        private record Share(long id, boolean percent, Long currency, String unsupported) {
        }

        private record Company(long id, String name, Long currency, boolean otherMarket) {
        }

        private final HistoricalStore store;
        private final Map<Long, String> corrections;
        private final Map<Long, Seat> seats;
        private final Map<String, List<String>> columns = new HashMap<>();
        private final Map<Long, Long> currencies = new HashMap<>();
        private final Map<Long, String> exchanges = new HashMap<>();
        private final Map<Long, ReferenceData.Provider> publications = new HashMap<>();
        private final Map<Long, String> quoteTypes = new HashMap<>();
        private final Map<Long, String> shareTypes = new HashMap<>();
        private final Map<Long, String> annexes = new HashMap<>();
        private final Map<Long, String> eventTypes = new HashMap<>();
        private final Map<Long, Long> sectors = new HashMap<>();
        private final Map<Long, Long> parents = new HashMap<>();
        private final Map<Long, Company> companies = new HashMap<>();
        private final Map<Long, Set<Long>> shareCurrencies = new HashMap<>();
        private final Map<Long, Share> shares = new HashMap<>();
        private final Set<String> shareNames = new HashSet<>();
        private Map<String, String> row;

        HistoryConverter(HistoricalStore store, Map<Long, String> corrections, Map<Long, Seat> seats) {
            this.store = store;
            this.corrections = corrections;
            this.seats = seats;
        }

        @Override
        public Outcome convert(RawRecord record) throws ConversionException, SQLException {
            String content = record.content();
            int end = content.indexOf('(');
            if (end < 0) {
                String[] parts = content.split(":", 2);
                columns.put(parts[0], List.of(parts[1].split(",")));
                return Outcome.NO_DATA;
            }
            String table = content.substring(0, end).trim();
            List<String> names = columns.get(table);
            List<String> cells = values(content.substring(end));
            if (cells.size() != names.size()) {
                throw new ConversionException("The row has " + cells.size() + " values, but the table has " + names.size());
            }
            row = new HashMap<>();
            for (int i = 0; i < cells.size(); i++) {
                row.put(names.get(i), cells.get(i));
            }
            return switch (table) {
                case "tblcurrencies" -> readCurrency();
                case "tblexchanges" -> remember(exchanges, "fldexchangeid", "fldexchangename");
                case "tblsources" -> readSource();
                case "tblquotetypes" -> remember(quoteTypes, "fldquotetypeid", "fldquotetype");
                case "tblsharetypes" -> remember(shareTypes, "fldsharetypeid", "fldsharetype");
                case "tblpriceannexes" -> remember(annexes, "fldannexid", "fldannexshort");
                case "tbleventtypes" -> remember(eventTypes, "fldeventtypeid", "fldevent");
                case "tblsectors" -> readSector();
                case "tblcompanies" -> readCompany(record);
                case "tblsharecurrencies" -> readShareCurrency();
                case "tblshares" -> readShare(record);
                case "tblprices" -> readPrice(record);
                case "tblevents" -> readEvent(record);
                default -> Outcome.skipped("Old events do not say to which share they belong");
            };
        }

        private Outcome remember(Map<Long, String> map, String id, String name) throws ConversionException {
            map.put(number(id), required(name));
            return Outcome.NO_DATA;
        }

        private Outcome readCurrency() throws ConversionException, SQLException {
            String key = required("fldcurrency");
            String name = text("flddescription");
            // 30 silver groschen since 1821 in Prussia
            currencies.put(number("fldcurrencyid"), store.currency(key, name == null ? key : name, key.equals("Thlr") ? 30 : null));
            return Outcome.NO_DATA;
        }

        private Outcome readSource() throws ConversionException {
            String name = required("fldsourceshort");
            if (name.equals("BBZ")) {
                publications.put(number("fldsourceid"), ReferenceData.Provider.BBZ);
            } else if (name.startsWith("Saling")) {
                publications.put(number("fldsourceid"), ReferenceData.Provider.SALING);
            } else {
                throw new ConversionException("Unknown publication " + name);
            }
            return Outcome.NO_DATA;
        }

        private Outcome readSector() throws ConversionException, SQLException {
            long key = number("fldsectorid");
            HistoricalStore.Saved sector = store.saveSector(key, required("fldsectorname"));
            sectors.put(key, sector.id());
            if (text("fldparentsectorid") != null) {
                parents.put(key, number("fldparentsectorid"));
            }
            return Outcome.changed(sector.changed());
        }

        private Outcome readCompany(RawRecord record) throws ConversionException, SQLException {
            // A parent can follow after its child, so this waits until all sectors are known
            for (Map.Entry<Long, Long> parent : parents.entrySet()) {
                Long id = sectors.get(parent.getValue());
                if (id != null) {
                    store.saveParent(sectors.get(parent.getKey()), id);
                }
            }
            parents.clear();
            long key = number("fldcompanyid");
            String name = required("fldcompanyname");
            Long sector = text("fldsectorid") == null ? null : number("fldsectorid");
            Long currency = text("flddefaultcurrencyid") == null ? null : currencies.get(number("flddefaultcurrencyid"));
            if (sector != null && OTHER_MARKETS.contains(sector)) {
                companies.put(key, new Company(0, name, currency, true));
                return Outcome.skipped("Commodities, exchange and interest rates are not supported yet");
            }
            LocalDate founded = date("fldfounded");
            HistoricalStore.Saved company = store.saveCompany(key, name, text("fldlongname"), founded,
                    text("fldcity"), sector == null ? null : sectors.get(sector), record.id());
            companies.put(key, new Company(company.id(), name, currency, false));
            Seat seat = seats.get(key);
            boolean moved = seat != null && store.saveSeat(company.id(), seat.place(), seat.basis(), founded, LAST_DAY, record.id());
            return Outcome.changed(company.changed() | moved);
        }

        private Outcome readShareCurrency() throws ConversionException {
            shareCurrencies.computeIfAbsent(number("fldshareid"), key -> new HashSet<>())
                    .add(currencies.get(number("fldcurrencyid")));
            return Outcome.NO_DATA;
        }

        private Outcome readShare(RawRecord record) throws ConversionException, SQLException {
            long key = number("fldshareid");
            Company company = companies.get(number("fldcompanyid"));
            if (company == null) {
                throw new ConversionException("Unknown company " + number("fldcompanyid"));
            }
            long type = number("fldsharetypeid");
            String unsupported = company.otherMarket() ? "Commodities, exchange and interest rates are not supported yet"
                    : type >= FIRST_FORWARD ? "Prices for a later delivery are not supported yet" : null;
            Set<Long> known = shareCurrencies.getOrDefault(key, Set.of());
            Long currency = known.size() == 1 ? known.iterator().next() : company.currency();
            boolean percent = switch (quoteTypes.getOrDefault(number("fldquotetypeid"), "")) {
                case "per cent" -> true;
                case "per share" -> false;
                default -> throw new ConversionException("Unknown quotation " + number("fldquotetypeid"));
            };
            if (unsupported != null) {
                shares.put(key, new Share(0, percent, currency, unsupported));
                return Outcome.skipped(unsupported);
            }
            String kind = shareTypes.get(type);
            String name = company.name() + (Set.of("regular share", "loco").contains(kind) ? "" : ", " + kind);
            if (!shareNames.add(name)) {
                name += " (" + key + ")";
            }
            HistoricalStore.Saved share = store.saveShare(key, name, company.id(), "regular preferred".equals(kind),
                    currency, record.id());
            shares.put(key, new Share(share.id(), percent, currency, null));
            return Outcome.changed(share.changed());
        }

        private Share share() throws ConversionException {
            Share share = shares.get(number("fldshareid"));
            if (share == null) {
                throw new ConversionException("Unknown share " + number("fldshareid"));
            }
            return share;
        }

        private Outcome readPrice(RawRecord record) throws ConversionException, SQLException {
            Share share = share();
            if (share.unsupported() != null) {
                return Outcome.skipped(share.unsupported());
            }
            LocalDate date = date("flddate");
            ReferenceData.Provider publication = publications.get(number("fldsourceid"));
            String exchange = exchanges.get(number("fldexchangeid"));
            if (date == null || publication == null || exchange == null) {
                throw new ConversionException("Date, source or exchange is missing");
            }
            Map<String, BigDecimal> prices = new LinkedHashMap<>();
            for (String measure : List.of("open", "high", "low", "close")) {
                BigDecimal price = decimal("fld" + measure);
                if (price != null) {
                    if (price.signum() <= 0) {
                        throw new ConversionException("The price must be greater than 0");
                    }
                    prices.put(measure, price);
                }
            }
            if (prices.isEmpty()) {
                throw new ConversionException("The price is missing");
            }
            BigDecimal high = prices.get("high");
            BigDecimal low = prices.get("low");
            if (high != null && low != null && high.compareTo(low) < 0) {
                throw new ConversionException("The highest price is below the lowest one");
            }
            // The free text is more exact, it belongs to the addition "special"
            String annex = text("fldannex") != null ? text("fldannex")
                    : text("fldannexid") == null ? null : annexes.get(number("fldannexid"));
            String correction = share.percent() || publication != ReferenceData.Provider.BBZ
                    || date.isBefore(CORRECTED_FROM) || date.isAfter(CORRECTED_TO) ? null : corrections.get(number("fldshareid"));
            HistoricalStore.Quotation quotation = new HistoricalStore.Quotation(publication, exchange, priceType(annex),
                    share.percent() || correction != null ? "percentOfNominal" : "perUnit", share.currency(), null,
                    correction);
            boolean changed = false;
            for (Map.Entry<String, BigDecimal> price : prices.entrySet()) {
                changed |= store.savePrice(share.id(), quotation, price.getKey(), date, price.getValue(), null, record.id());
            }
            return Outcome.changed(changed, correction);
        }

        private Outcome readEvent(RawRecord record) throws ConversionException, SQLException {
            Share share = share();
            if (share.unsupported() != null) {
                return Outcome.skipped(share.unsupported());
            }
            LocalDate date = date("fldeventdate");
            if (date == null) {
                throw new ConversionException("The date is missing");
            }
            BigDecimal amount = decimal("fldamount");
            BigDecimal percentage = decimal("fldpercentage");
            Row values;
            String type;
            switch (eventTypes.getOrDefault(number("fldeventtypeid"), "")) {
                case "dividend payment" -> {
                    type = "dividend";
                    if (percentage == null) {
                        throw new ConversionException("The dividend is not in percent");
                    }
                    LocalDate start = date("fldeventstartdate");
                    LocalDate end = date("fldeventenddate");
                    if (start != null && end != null && end.isBefore(start)) {
                        throw new ConversionException("The business year ends before it starts");
                    }
                    values = Row.of("fldPaymentDate", date).with("fldPeriodStart", start).with("fldPeriodEnd", end)
                            .with("fldValue", percentage).with("fldValueUnit", "percentOfNominal");
                }
                case "share issue" -> {
                    type = "capitalChange";
                    if (amount == null || share.currency() == null) {
                        throw new ConversionException("The amount or its currency is missing");
                    }
                    values = Row.of("fldValue", amount).with("fkCurrencyID", share.currency())
                            .with("fldPaidUp", decimal("fldfactor")).with("fldIssuePrice", percentage);
                }
                case "accrued interest" -> {
                    type = "accruedInterest";
                    if (percentage == null) {
                        throw new ConversionException("The rate is missing");
                    }
                    values = Row.of("fldValue", percentage).with("fldValueUnit", "percentOfNominal");
                }
                default -> throw new ConversionException("Unknown event " + number("fldeventtypeid"));
            }
            BigDecimal value = (BigDecimal)values.get("fldValue");
            if (value.signum() < 0 && !type.equals("capitalChange")) {
                throw new ConversionException("The value must not be negative");
            }
            return Outcome.changed(store.saveEvent(share.id(), type, date, values, record.id()));
        }

        /** Returns a text, or null if it is empty. */
        private String text(String column) {
            String value = row.get(column);
            return value == null || value.isBlank() ? null : value.trim();
        }

        private String required(String column) throws ConversionException {
            String value = text(column);
            if (value == null) {
                throw new ConversionException(column + " is empty");
            }
            return value;
        }

        private long number(String column) throws ConversionException {
            return Values.number(required(column)).longValue();
        }

        private BigDecimal decimal(String column) throws ConversionException {
            String value = text(column);
            return value == null ? null : Values.number(value);
        }

        /** Returns a date, or null if it is empty or 0000-00-00. */
        private LocalDate date(String column) throws ConversionException {
            String value = text(column);
            return value == null || value.startsWith("0000") ? null : Values.date(value.substring(0, 10));
        }

        @Override
        public void finish() throws ConversionException {
            if (shares.isEmpty()) {
                throw new ConversionException("The file has no shares");
            }
        }
    }
}
