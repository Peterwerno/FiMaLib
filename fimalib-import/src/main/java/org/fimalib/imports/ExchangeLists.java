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
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Price lists of 1872 that were read from the scans of the Berliner
 * Börsen-Zeitung: one file with the list of Berlin and one with the lists of
 * other exchanges. See README.md for the columns.
 */
class ExchangeLists implements Source {

    private static final List<String> BERLIN = List.of("datum", "papier_id", "papier", "gattung", "kursart", "kurs",
            "kurs_letzter_genannter", "einheit", "boerse", "bruch_unsicher", "einheit_beleg", "bemerkung");
    private static final List<String> OTHER = List.of("datum", "boerse", "papier", "art", "kurs", "kurs_weiterer",
            "kursart", "kursstand", "einheit", "unsicher");

    @Override
    public String name() {
        return "exchange-lists";
    }

    @Override
    public ReferenceData.Provider provider() {
        return ReferenceData.Provider.BBZ_SCANS;
    }

    @Override
    public String format() {
        return "csv";
    }

    @Override
    public List<String> split(byte[] file) throws IOException {
        List<String> lines = Values.lines(file);
        List<String> columns = lines.isEmpty() ? List.of() : Values.csv(lines.get(0));
        if (!columns.containsAll(BERLIN) && !columns.containsAll(OTHER)) {
            throw new IOException("The file has neither the columns " + BERLIN + " nor " + OTHER);
        }
        return lines;
    }

    @Override
    public Converter converter(Store store) {
        return new ListConverter(store.historical());
    }

    private static final class ListConverter implements Converter {

        private final HistoricalStore store;
        private List<String> columns;
        private Map<String, String> row;

        ListConverter(HistoricalStore store) {
            this.store = store;
        }

        @Override
        public Outcome convert(RawRecord record) throws ConversionException, SQLException {
            List<String> cells = Values.csv(record.content());
            if (columns == null) {
                columns = cells;
                return Outcome.NO_DATA;
            }
            if (cells.size() != columns.size()) {
                throw new ConversionException("The row has " + cells.size() + " values, but the file has "
                        + columns.size() + " columns");
            }
            row = new HashMap<>();
            for (int i = 0; i < cells.size(); i++) {
                row.put(columns.get(i), cells.get(i).trim());
            }
            return columns.contains("papier_id") ? readBerlin(record) : readOther(record);
        }

        private Outcome readBerlin(RawRecord record) throws ConversionException, SQLException {
            String remark = row.get("bemerkung");
            if (remark.contains("Termin")) {
                return forward();
            }
            String unit = switch (required("einheit")) {
                case "per cent" -> "percentOfNominal";
                case "per share" -> "perUnit";
                default -> throw new ConversionException("Unknown unit " + row.get("einheit"));
            };
            boolean bond = remark.startsWith("Obligation");
            HistoricalStore.Saved security;
            if (row.get("papier_id").isEmpty()) {
                String shareClass = row.get("gattung").equals("regular preferred") ? "preferred" : "common";
                security = store.saveSecurity("exchange-lists/" + required("boerse") + "/" + required("papier") + "/"
                        + row.get("gattung"), row.get("papier"), bond, shareClass, record.id());
            } else {
                Long share = store.findShare(Values.number(row.get("papier_id")).longValueExact());
                if (share == null) {
                    throw new ConversionException("Unknown share " + row.get("papier_id") + ", import historydb first");
                }
                security = new HistoricalStore.Saved(share, false);
            }
            List<String> notes = new ArrayList<>();
            boolean uncertain = isUncertain("bruch_unsicher", notes);
            if (!remark.isEmpty() && !bond) {
                notes.add(remark);
                uncertain = true;
            }
            if (row.get("einheit_beleg").startsWith("vermutet")) {
                notes.add("Unit assumed");
            }
            return save(record, security, unit, null, null, "close", "kurs_letzter_genannter", uncertain, notes);
        }

        private Outcome readOther(RawRecord record) throws ConversionException, SQLException {
            String name = required("papier");
            // "pr medio" and "pr September" are the dates of delivery, "pr 1882" is the maturity
            if (name.matches(".*\\bpr (medio|ultimo|[A-Z]).*")) {
                return forward();
            }
            String unit = switch (row.get("einheit")) {
                case "" -> null;
                case "Thaler je Stück" -> "perUnit";
                default -> throw new ConversionException("Unknown unit " + row.get("einheit"));
            };
            String kind = required("art");
            boolean bond = kind.startsWith("Anleihe");
            String shareClass = kind.equals("Aktie") ? "common" : kind.equals("Prioritätsaktie") ? "preferred" : null;
            String venue = required("boerse");
            // The names are short and differ between the exchanges, so the same name need not be the same security
            HistoricalStore.Saved security = store.saveSecurity("exchange-lists/" + venue + "/" + name + "/" + kind,
                    name + ", " + venue, bond, shareClass, record.id());
            List<String> notes = new ArrayList<>();
            boolean uncertain = isUncertain("unsicher", notes);
            if (unit == null) {
                notes.add("Unit not stated");
            }
            String time = required("kursstand");
            String measure = switch (time) {
                case "Schluss" -> "close";
                case "Eröffnung" -> "open";
                default -> "price";
            };
            return save(record, security, unit, unit == null ? null : store.currency("Thlr", "Taler", 30),
                    measure.equals("price") ? time : null, measure,
                    row.get("kurs_weiterer").isEmpty() ? "kurs" : "kurs_weiterer", uncertain, notes);
        }

        private Outcome save(RawRecord record, HistoricalStore.Saved security, String unit, Long currency, String time,
                String measure, String priceColumn, boolean uncertain, List<String> notes)
                throws ConversionException, SQLException {
            BigDecimal price = Values.number(required(priceColumn));
            if (price.signum() <= 0) {
                throw new ConversionException("The price is not positive");
            }
            LocalDate date = Values.date(required("datum"));
            HistoricalStore.Quotation quotation = new HistoricalStore.Quotation(ReferenceData.Provider.BBZ_SCANS,
                    required("boerse"), priceType(row.get("kursart")), unit, currency, time, null);
            boolean changed = store.savePrice(security.id(), quotation, measure, date, price,
                    uncertain ? "provisional" : "final", record.id());
            return Outcome.changed(changed | security.changed(), notes.isEmpty() ? null : String.join("; ", notes));
        }

        private static Outcome forward() {
            return Outcome.skipped("Prices for a later delivery are not supported");
        }

        /** Tells if the price was hard to read. */
        private boolean isUncertain(String column, List<String> notes) throws ConversionException {
            return switch (required(column)) {
                case "ja" -> {
                    notes.add("Hard to read");
                    yield true;
                }
                case "nein" -> false;
                default -> throw new ConversionException("Expected ja or nein in " + column);
            };
        }

        /** The rest of the orders, as in "bezahlt Geld", is in the raw data only. */
        private static String priceType(String text) throws ConversionException {
            if (text.isEmpty()) {
                return null;
            }
            if (text.contains("bezahlt")) {
                return "trade";
            }
            return switch (text) {
                case "Geld" -> "bid";
                case "Brief" -> "ask";
                default -> throw new ConversionException("Unknown type of price " + text);
            };
        }

        private String required(String column) throws ConversionException {
            String value = row.get(column);
            if (value.isEmpty()) {
                throw new ConversionException(column + " is missing");
            }
            return value;
        }

        @Override
        public void finish() {
            // Nothing follows from all records together
        }
    }
}
