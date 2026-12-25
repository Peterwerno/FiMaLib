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
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

/**
 * Reads the parameters of the euro area yield curves, which the ECB estimates
 * each business day. The rates are zero rates with continuous compounding.
 */
class EcbCurves implements Source {

    private static final String HEADING =
            "KEY,FREQ,REF_AREA,CURRENCY,PROVIDER_FM,INSTRUMENT_FM,PROVIDER_FM_ID,DATA_TYPE_FM,TIME_PERIOD,OBS_VALUE";
    private static final int INSTRUMENT = 5;
    private static final int DATA_TYPE = 7;
    private static final int DATE = 8;
    private static final int VALUE = 9;

    private static final Map<String, String> CURVES = Map.of(
            "G_N_A", ReferenceData.CURVE_EURO_AAA, "G_N_C", ReferenceData.CURVE_EURO_ALL);

    /** Returns the address of all parameters of both curves from a date on. */
    static List<String> addresses(LocalDate from) {
        return List.of("https://data-api.ecb.europa.eu/service/data/YC/B.U2.EUR.4F.G_N_A+G_N_C.SV_C_YM."
                + "BETA0+BETA1+BETA2+BETA3+TAU1+TAU2?format=csvdata&detail=dataonly&startPeriod=" + from);
    }

    @Override
    public String name() {
        return "ECB zero curves of euro area governments";
    }

    @Override
    public ReferenceData.Provider provider() {
        return ReferenceData.Provider.ECB;
    }

    @Override
    public String format() {
        return "csv";
    }

    /** The file has one line for each parameter. A record consists of all lines of a curve on a day. */
    @Override
    public List<String> split(byte[] file) throws IOException {
        Map<String, List<String>> records = new LinkedHashMap<>();
        for (String line : Values.lines(file)) {
            List<String> cells = Values.csv(line);
            String key = cells.size() > VALUE ? cells.get(INSTRUMENT) + "/" + cells.get(DATE) : line;
            records.computeIfAbsent(key, k -> new ArrayList<>()).add(line);
        }
        return records.values().stream().map(lines -> String.join("\n", lines)).toList();
    }

    @Override
    public Converter converter(Store store) {
        return new Converter() {

            private boolean heading;

            @Override
            public Outcome convert(RawRecord record) throws ConversionException, SQLException {
                if (!heading) {
                    if (!record.content().equals(HEADING)) {
                        throw new ConversionException("Unknown heading");
                    }
                    heading = true;
                    return Outcome.NO_DATA;
                }
                String curve = null;
                LocalDate date = null;
                Map<String, BigDecimal> parameters = new TreeMap<>();
                for (String line : record.content().lines().toList()) {
                    List<String> cells = Values.csv(line);
                    if (cells.size() <= VALUE || !cells.get(6).equals("SV_C_YM")
                            || !cells.get(DATA_TYPE).matches("BETA[0-3]|TAU[12]")) {
                        throw new ConversionException("Unknown structure of the line");
                    }
                    curve = CURVES.get(cells.get(INSTRUMENT));
                    date = Values.date(cells.get(DATE));
                    if (!cells.get(VALUE).isEmpty() && !cells.get(VALUE).equals("NaN")) {
                        parameters.put(cells.get(DATA_TYPE).toLowerCase(Locale.ROOT), Values.number(cells.get(VALUE)));
                    }
                }
                if (curve == null) {
                    throw new ConversionException("Unknown curve");
                }
                return BundCurve.saveSvensson(store, curve, date, parameters, record);
            }

            @Override
            public void finish() throws ConversionException {
                if (!heading) {
                    throw new ConversionException("The heading was not found, the format has changed");
                }
            }
        };
    }
}
