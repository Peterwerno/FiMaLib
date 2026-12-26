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
import java.math.BigDecimal;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Own data of shares, equity indices and futures as CSV files. The heading
 * decides what a file contains: a list (code, name, currency, kind, multiplier,
 * expiry), prices (code, date, close) or events (code, date, event, value,
 * currency). The columns can have any order. See README.md.
 */
class Shares implements Source {

    private enum Content {
        LIST("code", "name", "currency", "kind", "multiplier", "expiry"),
        PRICES("code", "date", "close"),
        EVENTS("code", "date", "event", "value", "currency");

        final List<String> columns;

        Content(String... columns) {
            this.columns = List.of(columns);
        }

        /** The kind of a share, the terms of futures and the currency of an event can be missing. */
        boolean matches(List<String> heading) {
            return columns.containsAll(heading) && new HashSet<>(heading).size() == heading.size()
                    && columns.stream().allMatch(name -> heading.contains(name)
                            || Set.of("kind", "multiplier", "expiry").contains(name)
                            || this == EVENTS && name.equals("currency"));
        }
    }

    @Override
    public String name() {
        return "Own share data";
    }

    @Override
    public ReferenceData.Provider provider() {
        return ReferenceData.Provider.OWN;
    }

    @Override
    public String format() {
        return "csv";
    }

    @Override
    public List<String> split(byte[] file) throws IOException {
        return Values.lines(file);
    }

    @Override
    public Converter converter(Store store) {
        return new Converter() {

            private Content content;
            private List<String> heading;
            private char separator;
            /** What this file has already set, because a second value would silently replace the first. */
            private final Set<List<Object>> seen = new HashSet<>();
            private List<Object> current;

            @Override
            public Outcome convert(RawRecord record) throws ConversionException, SQLException {
                if (content == null) {
                    readHeading(record.content());
                    return Outcome.NO_DATA;
                }
                List<String> cells = Values.csv(record.content(), separator);
                if (cells.size() != heading.size()) {
                    throw new ConversionException("The line has " + cells.size() + " columns, but the heading has "
                            + heading.size());
                }
                String code = cell(cells, "code");
                if (code.isEmpty()) {
                    throw new ConversionException("The code is missing");
                }
                ReferenceData.Provider codeType = codeType(code);
                boolean changed = switch (content) {
                    case LIST -> saveShare(cells, codeType, code, record);
                    case PRICES -> savePrice(cells, store.findShare(codeType, code), record);
                    case EVENTS -> saveEvent(cells, store.findShare(codeType, code), record);
                };
                seen.add(current);
                return Outcome.changed(changed);
            }

            private void readHeading(String line) throws ConversionException {
                separator = line.contains(";") ? ';' : ',';
                heading = Values.csv(line, separator).stream().map(name -> name.trim().toLowerCase(Locale.ROOT)).toList();
                for (Content candidate : Content.values()) {
                    if (candidate.matches(heading)) {
                        content = candidate;
                        return;
                    }
                }
                throw new ConversionException("Unknown heading");
            }

            private boolean saveShare(List<String> cells, ReferenceData.Provider codeType, String code,
                    RawRecord record) throws ConversionException, SQLException {
                String name = cell(cells, "name");
                if (name.isEmpty() || name.length() > 256) {
                    throw new ConversionException("The name must have 1 to 256 characters");
                }
                String kind = cell(cells, "kind").toLowerCase(Locale.ROOT);
                if (!Set.of("", "share", "index", "future").contains(kind)) {
                    throw new ConversionException("Kind must be share, index or future, but is " + kind);
                }
                String multiplier = cell(cells, "multiplier");
                String expiry = cell(cells, "expiry");
                if (kind.equals("future")) {
                    if (multiplier.isEmpty() || expiry.isEmpty()) {
                        throw new ConversionException("A future needs a multiplier and an expiry");
                    }
                    BigDecimal value = number(multiplier);
                    if (value.signum() <= 0) {
                        throw new ConversionException("The multiplier must be greater than 0");
                    }
                    checkRepetition(code);
                    return store.saveFuture(codeType, code, name, cell(cells, "currency"), value, date(expiry), record.id());
                }
                if (!multiplier.isEmpty() || !expiry.isEmpty()) {
                    throw new ConversionException("Only futures have a multiplier and an expiry");
                }
                checkRepetition(code);
                return store.saveShare(codeType, code, name, cell(cells, "currency"), kind.equals("index"), record.id());
            }

            private boolean savePrice(List<String> cells, Store.Share share, RawRecord record)
                    throws ConversionException, SQLException {
                LocalDate date = date(cell(cells, "date"));
                String text = cell(cells, "close");
                BigDecimal price = text.isEmpty() ? null : number(text);
                if (price != null && price.signum() <= 0 && !share.future()) {
                    throw new ConversionException("The price must be greater than 0");
                }
                checkRepetition(share.id(), date);
                return store.saveSharePrice(share, date, price, record.id());
            }

            private boolean saveEvent(List<String> cells, Store.Share share, RawRecord record)
                    throws ConversionException, SQLException {
                if (share.index() || share.future()) {
                    throw new ConversionException("Only shares have dividends and splits");
                }
                String type = cell(cells, "event").toLowerCase(Locale.ROOT);
                LocalDate date = date(cell(cells, "date"));
                BigDecimal value = number(cell(cells, "value"));
                String code = cell(cells, "currency");
                Long currency = null;
                switch (type) {
                    case "dividend" -> {
                        if (value.signum() < 0) {
                            throw new ConversionException("The dividend must not be negative");
                        }
                        currency = code.isEmpty() ? (Long)share.currency() : (Long)store.currency(code);
                    }
                    case "split" -> {
                        if (value.signum() <= 0) {
                            throw new ConversionException("The ratio of a split must be greater than 0");
                        }
                    }
                    default -> throw new ConversionException("Event must be dividend or split, but is " + type);
                }
                checkRepetition(share.id(), date, type);
                return store.saveEvent(share, type, date, value, currency, record.id());
            }

            private void checkRepetition(Object... key) throws ConversionException {
                current = List.of(key);
                if (seen.contains(current)) {
                    throw new ConversionException("The file already has a line for this, the first one counts");
                }
            }

            /** Returns a cell, or an empty text if the column is missing. */
            private String cell(List<String> cells, String name) {
                int column = heading.indexOf(name);
                return column < 0 ? "" : cells.get(column).trim();
            }

            /** Files with semicolons come from German programs and have a decimal comma. */
            private BigDecimal number(String text) throws ConversionException {
                if (separator == ',') {
                    return Values.number(text);
                }
                if (!text.matches("-?(\\d+|\\d{1,3}(\\.\\d{3})+(?=,))(,\\d+)?")) {
                    throw new ConversionException("Not a number with a decimal comma: " + text);
                }
                return Values.germanNumber(text);
            }

            private LocalDate date(String text) throws ConversionException {
                return text.contains(".") ? Values.germanDate(text) : Values.date(text);
            }

            @Override
            public void finish() throws ConversionException {
                if (content == null) {
                    throw new ConversionException("The heading is unknown. It must be code, name, currency, kind, multiplier, expiry or "
                            + "code, date, close or code, date, event, value, currency");
                }
            }
        };
    }

    /** Recognises an ISIN by its form and its check digit, everything else is an own code. */
    private static ReferenceData.Provider codeType(String code) throws ConversionException {
        if (!code.matches("[A-Z]{2}[A-Z0-9]{9}\\d")) {
            return ReferenceData.Provider.OWN;
        }
        StringBuilder digits = new StringBuilder();
        code.chars().forEach(c -> digits.append(Character.digit(c, 36)));
        int sum = 0;
        for (int i = 0; i < digits.length(); i++) {
            int digit = digits.charAt(digits.length() - 1 - i) - '0';
            sum += i % 2 == 0 ? digit : digit * 2 / 10 + digit * 2 % 10;
        }
        if (sum % 10 != 0) {
            throw new ConversionException("The check digit of the ISIN " + code + " is wrong");
        }
        return ReferenceData.Provider.ISIN;
    }
}
