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
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Reads the parameters of the term structure of interest rates on listed German
 * government securities, which the Bundesbank estimates each business day. The
 * rates are zero rates with annual compounding.
 */
class BundCurve implements Source {

    private static final String KEY = "D.I.ZST.%s.EUR.S1311.B.A604._Z.R.A.A._Z._Z.A";

    /** Names in the database by the codes of the Bundesbank. */
    private static final Map<String, String> PARAMETERS = Map.of("B0", "beta0", "B1", "beta1", "B2", "beta2",
            "B3", "beta3", "T1", "tau1", "T2", "tau2");

    /** Returns the address of all parameters from a date on. */
    static List<String> addresses(LocalDate from) {
        return List.of("https://api.statistiken.bundesbank.de/rest/data/BBSIS/" + KEY.formatted("B0+B1+B2+B3+T1+T2")
                + "?format=csv&lang=en&startPeriod=" + from);
    }

    @Override
    public String name() {
        return "Bundesbank zero curve of German government securities";
    }

    @Override
    public ReferenceData.Provider provider() {
        return ReferenceData.Provider.BUNDESBANK_STATISTICS;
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

            /** Column of each parameter, null before the heading. */
            private Map<String, Integer> columns;

            @Override
            public Outcome convert(RawRecord record) throws ConversionException, SQLException {
                List<String> cells = Values.csv(record.content());
                if (columns == null) {
                    readHeading(cells);
                    return Outcome.NO_DATA;
                }
                if (!cells.get(0).matches("\\d{4}-.*")) {
                    return Outcome.NO_DATA;
                }
                LocalDate date = Values.date(cells.get(0));
                Map<String, BigDecimal> parameters = new TreeMap<>();
                for (Map.Entry<String, Integer> column : columns.entrySet()) {
                    String text = column.getValue() < cells.size() ? cells.get(column.getValue()) : "";
                    if (!text.isEmpty() && !text.equals(".")) {
                        parameters.put(column.getKey(), Values.number(text));
                    }
                }
                return saveSvensson(store, ReferenceData.CURVE_BUND, date, parameters, record);
            }

            private void readHeading(List<String> cells) throws ConversionException {
                Map<String, Integer> found = new TreeMap<>();
                for (Map.Entry<String, String> parameter : PARAMETERS.entrySet()) {
                    int column = cells.indexOf("BBSIS." + KEY.formatted(parameter.getKey()));
                    if (column < 0) {
                        throw new ConversionException("The column " + parameter.getValue() + " is missing");
                    }
                    found.put(parameter.getValue(), column);
                }
                columns = found;
            }

            @Override
            public void finish() throws ConversionException {
                if (columns == null) {
                    throw new ConversionException("The heading was not found, the format has changed");
                }
            }
        };
    }

    /**
     * Saves a curve with the formula of Svensson.
     *
     * @param published the parameters as published: beta in percent, tau in years
     */
    static Outcome saveSvensson(Store store, String curve, LocalDate date, Map<String, BigDecimal> published,
            RawRecord record) throws ConversionException, SQLException {
        if (published.isEmpty()) {
            return Outcome.skipped("No value");
        }
        if (published.size() < PARAMETERS.size()) {
            throw new ConversionException("Parameters are missing, only " + published.keySet());
        }
        Map<String, BigDecimal> parameters = new TreeMap<>();
        for (Map.Entry<String, BigDecimal> parameter : published.entrySet()) {
            boolean decay = parameter.getKey().startsWith("tau");
            if (decay && parameter.getValue().signum() <= 0) {
                throw new ConversionException(parameter.getKey() + " must be positive");
            }
            parameters.put(parameter.getKey(),
                    decay ? parameter.getValue() : Values.percent(parameter.getValue()));
        }
        return Outcome.changed(store.saveCurve(curve, date, parameters, List.of(), record.id()));
    }
}
