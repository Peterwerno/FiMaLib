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

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * Economic indicators of all countries from the World Development Indicators of
 * the World Bank. There is one ZIP file for each indicator with three tables:
 * the definition of the indicator, the countries, and the values with one line
 * for each country and one column for each year.
 */
class WorldBankIndicators implements Source {

    /** The indicators of FiMaLib (tblIndicators) by their codes at the World Bank. */
    static final Map<String, String> INDICATORS = Map.ofEntries(
            Map.entry("NY.GDP.MKTP.CD", "GDP_USD"),
            Map.entry("NY.GDP.MKTP.PP.CD", "GDP_PPP"),
            Map.entry("NY.GDP.MKTP.KD.ZG", "GDP_GROWTH"),
            Map.entry("NY.GDP.PCAP.CD", "GDP_PER_CAPITA_USD"),
            Map.entry("NY.GDP.PCAP.PP.CD", "GDP_PER_CAPITA_PPP"),
            Map.entry("NY.GDP.PCAP.KD.ZG", "GDP_PER_CAPITA_GROWTH"),
            Map.entry("NE.GDI.TOTL.ZS", "INVESTMENT"),
            Map.entry("NY.GNS.ICTR.ZS", "GROSS_SAVINGS"),
            Map.entry("NV.AGR.TOTL.ZS", "AGRICULTURE_SHARE"),
            Map.entry("NV.IND.TOTL.ZS", "INDUSTRY_SHARE"),
            Map.entry("NV.SRV.TOTL.ZS", "SERVICES_SHARE"),
            Map.entry("FP.CPI.TOTL.ZG", "INFLATION"),
            Map.entry("FP.CPI.TOTL", "CPI"),
            Map.entry("NY.GDP.DEFL.KD.ZG", "GDP_DEFLATOR_GROWTH"),
            Map.entry("SL.UEM.TOTL.ZS", "UNEMPLOYMENT"),
            Map.entry("SL.UEM.1524.ZS", "YOUTH_UNEMPLOYMENT"),
            Map.entry("SL.TLF.CACT.ZS", "LABOUR_PARTICIPATION"),
            Map.entry("SP.POP.TOTL", "POPULATION"),
            Map.entry("SP.POP.GROW", "POPULATION_GROWTH"),
            Map.entry("SP.POP.65UP.TO.ZS", "POPULATION_65_PLUS"),
            Map.entry("SP.DYN.LE00.IN", "LIFE_EXPECTANCY"),
            Map.entry("GC.DOD.TOTL.GD.ZS", "CENTRAL_GOVERNMENT_DEBT"),
            Map.entry("GC.NLD.TOTL.GD.ZS", "CENTRAL_GOVERNMENT_BALANCE"),
            Map.entry("GC.REV.XGRT.GD.ZS", "CENTRAL_GOVERNMENT_REVENUE"),
            Map.entry("GC.TAX.TOTL.GD.ZS", "CENTRAL_GOVERNMENT_TAXES"),
            Map.entry("NE.CON.GOVT.ZS", "GOVERNMENT_CONSUMPTION"),
            Map.entry("BN.CAB.XOKA.GD.ZS", "CURRENT_ACCOUNT"),
            Map.entry("NE.EXP.GNFS.ZS", "EXPORTS"),
            Map.entry("NE.IMP.GNFS.ZS", "IMPORTS"),
            Map.entry("BX.KLT.DINV.WD.GD.ZS", "FDI_INFLOWS"),
            Map.entry("FI.RES.TOTL.CD", "RESERVES_USD"),
            Map.entry("DT.DOD.DECT.GN.ZS", "EXTERNAL_DEBT"),
            Map.entry("PA.NUS.FCRF", "EXCHANGE_RATE_USD"),
            Map.entry("FR.INR.LEND", "LENDING_RATE"),
            Map.entry("FR.INR.RINR", "REAL_INTEREST_RATE"),
            Map.entry("FM.LBL.BMNY.GD.ZS", "BROAD_MONEY"),
            Map.entry("FS.AST.PRVT.GD.ZS", "PRIVATE_CREDIT"));

    /** The values of these aggregates belong to country groups, all others are left out. */
    private static final Map<String, String> GROUPS = Map.of("EUU", "EU", "EMU", "EURO_AREA");

    /** Channel Islands (Jersey and Guernsey in ISO 3166) and "Not classified". */
    private static final Set<String> NO_COUNTRIES = Set.of("CHI", "INX");

    /** Returns the addresses of all indicators. */
    static List<String> addresses() {
        return INDICATORS.keySet().stream().sorted().map(code -> "https://api.worldbank.org/v2/country/all/indicator/"
                + code + "?source=2&downloadformat=csv").toList();
    }

    @Override
    public String name() {
        return "World Bank economic indicators";
    }

    @Override
    public ReferenceData.Provider provider() {
        return ReferenceData.Provider.WORLD_BANK;
    }

    @Override
    public String format() {
        return "zip";
    }

    /** Returns the lines of the definition, then those of the countries and the values. */
    @Override
    public List<String> split(byte[] file) throws IOException {
        List<String> definition = new ArrayList<>();
        List<String> countries = new ArrayList<>();
        List<String> values = new ArrayList<>();
        try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(file))) {
            for (ZipEntry entry = zip.getNextEntry(); entry != null; entry = zip.getNextEntry()) {
                List<String> target = entry.getName().startsWith("Metadata_Indicator") ? definition
                        : entry.getName().startsWith("Metadata_Country") ? countries : values;
                target.addAll(records(zip.readAllBytes()));
            }
        }
        if (definition.isEmpty() || countries.isEmpty() || values.isEmpty()) {
            throw new IOException("Not a ZIP file of the World Bank with definition, countries and values");
        }
        definition.addAll(countries);
        definition.addAll(values);
        return definition;
    }

    /** Splits a CSV file into its records. Line breaks in quotes belong to the text. */
    private static List<String> records(byte[] file) {
        String text = new String(file, StandardCharsets.UTF_8);
        List<String> records = new ArrayList<>();
        StringBuilder record = new StringBuilder();
        boolean quoted = false;
        for (char c : (text.startsWith("\uFEFF") ? text.substring(1) : text).concat("\n").toCharArray()) {
            quoted ^= c == '"';
            if (c != '\n' || quoted) {
                record.append(c);
                continue;
            }
            if (!record.toString().isBlank()) {
                records.add(record.toString().strip());
            }
            record.setLength(0);
        }
        return records;
    }

    @Override
    public Converter converter(Store store) {
        return new Converter() {

            private List<String> heading;
            private Store.Indicator indicator;
            private final Set<String> aggregates = new HashSet<>();
            private int valueLines;

            @Override
            public Outcome convert(RawRecord record) throws ConversionException, SQLException {
                List<String> cells = Values.csv(record.content());
                if (Set.of("INDICATOR_CODE", "Country Code", "Country Name").contains(cells.get(0))) {
                    heading = cells;
                    return Outcome.NO_DATA;
                }
                if (cells.get(0).equals("Data Source") || cells.get(0).equals("Last Updated Date")) {
                    return Outcome.NO_DATA;
                }
                if (heading == null) {
                    throw new ConversionException("Line before the heading");
                }
                return switch (heading.get(0)) {
                    case "INDICATOR_CODE" -> convertDefinition(cells, record);
                    case "Country Code" -> convertCountry(cells);
                    default -> convertValues(cells, record);
                };
            }

            private Outcome convertDefinition(List<String> cells, RawRecord record)
                    throws ConversionException, SQLException {
                String key = cell(cells, "INDICATOR_CODE");
                String code = INDICATORS.get(key);
                if (code == null) {
                    throw new ConversionException("Unknown indicator " + key);
                }
                indicator = store.findIndicator(code);
                return Outcome.changed(store.saveIndicatorSource(indicator, key, cell(cells, "INDICATOR_NAME"),
                        cell(cells, "SOURCE_NOTE"), cell(cells, "SOURCE_ORGANIZATION"), record.id()));
            }

            /** Only aggregates have no region. */
            private Outcome convertCountry(List<String> cells) throws ConversionException {
                if (cell(cells, "Region").isBlank()) {
                    aggregates.add(cell(cells, "Country Code"));
                }
                return Outcome.NO_DATA;
            }

            private Outcome convertValues(List<String> cells, RawRecord record)
                    throws ConversionException, SQLException {
                String country = cell(cells, "Country Code");
                String key = cell(cells, "Indicator Code");
                if (indicator == null || !indicator.code().equals(INDICATORS.get(key))) {
                    throw new ConversionException("The definition of the indicator " + key + " is missing");
                }
                valueLines++;
                boolean group = GROUPS.containsKey(country);
                if (!group && aggregates.contains(country)) {
                    return Outcome.skipped("Aggregate, not a country");
                }
                if (NO_COUNTRIES.contains(country)) {
                    return Outcome.skipped("Not a country in ISO 3166");
                }
                Map<LocalDate, BigDecimal> values = new TreeMap<>();
                boolean empty = true;
                for (int i = 0; i < heading.size(); i++) {
                    if (heading.get(i).matches("\\d{4}")) {
                        String text = i < cells.size() ? cells.get(i) : "";
                        BigDecimal value = text.isBlank() ? null : Values.number(text);
                        if (value != null && indicator.unit().equals("rate")) {
                            value = Values.percent(value);
                        }
                        empty &= value == null;
                        values.put(LocalDate.of(Integer.parseInt(heading.get(i)), 12, 31), value);
                    }
                }
                if (values.isEmpty()) {
                    throw new ConversionException("The heading has no years");
                }
                long area = group ? store.findCountryGroup(GROUPS.get(country)) : store.findCountry(country);
                boolean changed = store.saveIndicator(indicator, area, key + "/" + country, values, record.id());
                return empty && !changed ? Outcome.skipped("No value") : Outcome.changed(changed);
            }

            private String cell(List<String> cells, String column) throws ConversionException {
                int index = heading.indexOf(column);
                if (index < 0 || index >= cells.size()) {
                    throw new ConversionException("The column " + column + " is missing");
                }
                return cells.get(index).trim();
            }

            @Override
            public void finish() throws ConversionException {
                if (indicator == null || aggregates.isEmpty() || valueLines == 0) {
                    throw new ConversionException("Definition, countries or values were not found, the format has changed");
                }
            }
        };
    }
}
