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
import java.math.RoundingMode;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.IntStream;

/**
 * Reads the daily par yield curve of the US Treasury (constant maturity rates).
 * The rates are yields of bonds at par with semiannual coupons. They are not
 * zero rates and must not be used for discounting.
 */
class TreasuryCurve implements Source {

    private static final Pattern TERM = Pattern.compile("(\\d+(?:\\.\\d+)?) (Mo|Month|Yr)");
    private static final Pattern DATE = Pattern.compile("(\\d{2})/(\\d{2})/(\\d{4})");

    /** Returns the addresses of the years from a date on, because there is one file for each year. */
    static List<String> addresses(LocalDate from) {
        return IntStream.rangeClosed(from.getYear(), LocalDate.now().getYear())
                .mapToObj(year -> "https://home.treasury.gov/resource-center/data-chart-center/interest-rates/"
                        + "daily-treasury-rates.csv/" + year + "/all?type=daily_treasury_yield_curve"
                        + "&field_tdr_date_value=" + year + "&_format=csv").toList();
    }

    @Override
    public String name() {
        return "US Treasury par yield curve";
    }

    @Override
    public ReferenceData.Provider provider() {
        return ReferenceData.Provider.TREASURY_RATES;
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

            /** The points of the heading without values, null before the heading. */
            private List<CurvePoint> terms;

            @Override
            public Outcome convert(RawRecord record) throws ConversionException, SQLException {
                List<String> cells = Values.csv(record.content());
                if (terms == null) {
                    terms = readHeading(cells);
                    return Outcome.NO_DATA;
                }
                Matcher day = DATE.matcher(cells.get(0));
                if (!day.matches() || cells.size() != terms.size() + 1) {
                    throw new ConversionException("Unknown structure of the line");
                }
                LocalDate date = Values.date(day.group(3) + "-" + day.group(1) + "-" + day.group(2));
                List<CurvePoint> points = new ArrayList<>();
                for (int i = 0; i < terms.size(); i++) {
                    CurvePoint term = terms.get(i);
                    String text = cells.get(i + 1).trim();
                    // Not every term was published at all times.
                    if (!text.isEmpty() && !text.equals("N/A")) {
                        points.add(new CurvePoint(term.kind(), term.tenor(), term.term(),
                                Values.percent(Values.number(text))));
                    }
                }
                if (points.isEmpty()) {
                    return Outcome.skipped("No value");
                }
                return Outcome.changed(store.saveCurve(ReferenceData.CURVE_TREASURY, date, Map.of(), points,
                        record.id()));
            }

            private List<CurvePoint> readHeading(List<String> cells) throws ConversionException {
                if (!cells.get(0).equals("Date") || cells.size() < 2) {
                    throw new ConversionException("Unknown heading");
                }
                List<CurvePoint> found = new ArrayList<>();
                for (String cell : cells.subList(1, cells.size())) {
                    Matcher term = TERM.matcher(cell.trim());
                    if (!term.matches()) {
                        throw new ConversionException("Unknown term " + cell);
                    }
                    boolean years = term.group(2).equals("Yr");
                    BigDecimal number = new BigDecimal(term.group(1));
                    found.add(new CurvePoint("par", term.group(1) + (years ? "Y" : "M"),
                            years ? number : number.divide(BigDecimal.valueOf(12), 12, RoundingMode.HALF_UP), null));
                }
                return found;
            }

            @Override
            public void finish() throws ConversionException {
                if (terms == null) {
                    throw new ConversionException("The heading was not found, the format has changed");
                }
            }
        };
    }
}
