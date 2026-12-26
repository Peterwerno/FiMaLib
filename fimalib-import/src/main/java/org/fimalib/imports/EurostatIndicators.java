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
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * Government debt, government balance and consumer prices of the European
 * countries from Eurostat. The files are tables in the format TSV with one line
 * for each country and one column for each period. The first cell of a line has
 * the codes of all dimensions, the country is the last one:
 *
 * <pre>
 * freq,unit,sector,na_item,geo\TIME_PERIOD	2023 	2024
 * A,PC_GDP,S13,GD,DE	62.3 	62.2 p
 * </pre>
 */
class EurostatIndicators implements Source {

    private static final String ADDRESS = "https://ec.europa.eu/eurostat/api/dissemination/sdmx/2.1/data/";

    /**
     * An indicator of FiMaLib (tblIndicators) at Eurostat.
     *
     * @param dimensions the codes that identify its lines
     * @param groups the country groups of FiMaLib by their codes in these datasets
     */
    private record Definition(String indicator, String datasets, String name, String text,
            Map<String, String> dimensions, Map<String, String> groups) {
    }

    /** Debt and balance have aggregates of today's members only, also for the past. */
    private static final Map<String, String> CURRENT_MEMBERS = Map.of("EU27_2020", "EU", "EA21", "EURO_AREA");

    /** The aggregates of the consumer prices have the members of each period. */
    private static final Map<String, String> CHANGING_MEMBERS = Map.of("EU", "EU", "EA", "EURO_AREA");

    private static final List<Definition> DEFINITIONS = List.of(
            new Definition("GOVERNMENT_DEBT", "gov_10dd_edpt1, gov_10q_ggdebt",
                    "Government consolidated gross debt, percentage of GDP",
                    "Debt of the general government (S13) as defined for the excessive deficit procedure.",
                    Map.of("unit", "PC_GDP", "sector", "S13", "na_item", "GD"), CURRENT_MEMBERS),
            new Definition("GOVERNMENT_BALANCE", "gov_10dd_edpt1",
                    "Net lending (+) / net borrowing (-), percentage of GDP",
                    "Balance of the general government (S13) as defined for the excessive deficit procedure.",
                    Map.of("unit", "PC_GDP", "sector", "S13", "na_item", "B9"), CURRENT_MEMBERS),
            new Definition("HICP_INFLATION", "prc_hicp_minr", "HICP, all items, annual rate of change",
                    "Percentage change m/m-12 of the harmonised index of consumer prices.",
                    Map.of("unit", "RCH_A", "coicop18", "TOTAL"), CHANGING_MEMBERS),
            new Definition("HICP", "prc_hicp_minr", "HICP, all items, index, 2025=100",
                    "Monthly harmonised index of consumer prices.",
                    Map.of("unit", "I25", "coicop18", "TOTAL"), CHANGING_MEMBERS),
            new Definition("HICP_X_TOBACCO_INFLATION", "prc_hicp_minr",
                    "HICP, overall index excluding tobacco, annual rate of change",
                    "Percentage change m/m-12 of the harmonised index of consumer prices excluding tobacco.",
                    Map.of("unit", "RCH_A", "coicop18", "TOT_X_TBC"), CHANGING_MEMBERS),
            new Definition("HICP_X_TOBACCO", "prc_hicp_minr", "HICP, overall index excluding tobacco, index, 2025=100",
                    "Monthly harmonised index of consumer prices excluding tobacco.",
                    Map.of("unit", "I25", "coicop18", "TOT_X_TBC"), CHANGING_MEMBERS));

    /**
     * Members of the EU and of EFTA and the candidate countries. The data of all
     * other countries must not be used commercially, see README.md.
     */
    private static final Set<String> COUNTRIES = Set.of(
            "AT", "BE", "BG", "CY", "CZ", "DE", "DK", "EE", "EL", "ES", "FI", "FR", "HR", "HU", "IE", "IT", "LT", "LU",
            "LV", "MT", "NL", "PL", "PT", "RO", "SE", "SI", "SK",
            "CH", "IS", "LI", "NO",
            "AL", "BA", "GE", "MD", "ME", "MK", "RS", "TR", "UA");

    static final List<String> ADDRESSES = List.of(
            ADDRESS + "gov_10dd_edpt1/A.PC_GDP.S13.GD+B9.?format=TSV",
            ADDRESS + "gov_10q_ggdebt/Q.GD.S13.PC_GDP.?format=TSV",
            ADDRESS + "prc_hicp_minr/M.RCH_A+I25.TOTAL+TOT_X_TBC.?format=TSV");

    /** Returns the codes of all indicators. */
    static List<String> indicators() {
        return DEFINITIONS.stream().map(Definition::indicator).toList();
    }

    @Override
    public String name() {
        return "Eurostat economic indicators";
    }

    @Override
    public ReferenceData.Provider provider() {
        return ReferenceData.Provider.EUROSTAT;
    }

    @Override
    public String format() {
        return "tsv";
    }

    @Override
    public List<String> split(byte[] file) {
        return Values.lines(file);
    }

    @Override
    public Converter converter(Store store) {
        return new Converter() {

            private List<String> dimensions;
            private String[] periods;
            private int valueLines;

            @Override
            public Outcome convert(RawRecord record) throws ConversionException, SQLException {
                String[] cells = record.content().split("\t");
                if (cells[0].contains("\\TIME_PERIOD")) {
                    dimensions = List.of(cells[0].substring(0, cells[0].indexOf('\\')).split(","));
                    periods = cells;
                    return Outcome.NO_DATA;
                }
                if (dimensions == null) {
                    throw new ConversionException("Line before the heading");
                }
                String[] codes = cells[0].trim().split(",");
                if (codes.length != dimensions.size() || cells.length > periods.length) {
                    throw new ConversionException("The line does not match the heading");
                }
                Map<String, String> key = new TreeMap<>();
                for (int i = 0; i < codes.length; i++) {
                    key.put(dimensions.get(i), codes[i]);
                }
                Definition definition = DEFINITIONS.stream()
                        .filter(d -> key.entrySet().containsAll(d.dimensions().entrySet())).findFirst()
                        .orElseThrow(() -> new ConversionException("Unknown indicator " + cells[0]));
                valueLines++;
                String geo = key.getOrDefault("geo", "");
                String group = definition.groups().get(geo);
                if (group == null && !COUNTRIES.contains(geo)) {
                    return Outcome.skipped("Not imported: another aggregate or a country without a free licence");
                }
                Store.Indicator indicator = store.findIndicator(definition.indicator());
                Map<LocalDate, Store.Observation> values = new TreeMap<>();
                for (int i = 1; i < cells.length; i++) {
                    values.put(endOfPeriod(periods[i].trim()), observation(cells[i].trim(), indicator.unit()));
                }
                store.saveIndicatorSource(indicator, definition.datasets(), definition.name(), definition.text(),
                        "National statistical institutes", record.id());
                long area = group != null ? store.findCountryGroup(group)
                        : store.findCountryByShortCode(geo.equals("EL") ? "GR" : geo);
                boolean empty = values.values().stream().allMatch(v -> v.value() == null);
                boolean changed = store.saveIndicator(indicator, area, String.join(".", codes),
                        frequency(key.get("freq")), values, record.id());
                return empty && !changed ? Outcome.skipped("No value") : Outcome.changed(changed);
            }

            @Override
            public void finish() throws ConversionException {
                if (valueLines == 0) {
                    throw new ConversionException("Heading or values were not found, the format has changed");
                }
            }
        };
    }

    private static String frequency(String code) throws ConversionException {
        return switch (code == null ? "" : code) {
            case "A" -> "yearly";
            case "Q" -> "quarterly";
            case "M" -> "monthly";
            default -> throw new ConversionException("Unknown frequency " + code);
        };
    }

    /** Returns the last day of a period like 2024, 2024-Q1 or 2024-01. */
    private static LocalDate endOfPeriod(String period) throws ConversionException {
        if (period.matches("\\d{4}")) {
            return LocalDate.of(Integer.parseInt(period), 12, 31);
        }
        if (period.matches("\\d{4}-Q[1-4]")) {
            return YearMonth.of(Integer.parseInt(period.substring(0, 4)), 3 * (period.charAt(6) - '0')).atEndOfMonth();
        }
        if (period.matches("\\d{4}-(0[1-9]|1[0-2])")) {
            return YearMonth.parse(period).atEndOfMonth();
        }
        throw new ConversionException("Not a period: " + period);
    }

    /** Converts a value with its flags. A colon stands for a missing value. */
    private static Store.Observation observation(String text, String unit) throws ConversionException {
        String[] parts = text.split("\\s+");
        if (text.isEmpty() || parts[0].equals(":")) {
            return new Store.Observation(null, "withdrawn");
        }
        String flags = parts.length > 1 ? parts[1] : "";
        BigDecimal value = Values.number(parts[0]);
        return new Store.Observation(unit.equals("rate") ? Values.percent(value) : value,
                flags.contains("p") ? "provisional" : flags.contains("e") || flags.contains("s") ? "estimated" : "final");
    }
}
