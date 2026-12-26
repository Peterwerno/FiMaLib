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
import java.time.YearMonth;
import java.util.List;

/**
 * Price index of the German inflation linked bonds from the archive of the daily
 * reference index by the Finanzagentur. The daily index of the first day of a
 * month is the unrevised HICP excluding tobacco of the third month before, all
 * other days are interpolated. Only the monthly index is stored.
 */
class BundIndex implements Source {

    /** The day on which the base year changed from 2015 to 2025. Both files have it. */
    private static final LocalDate REBASING = LocalDate.of(2026, 3, 1);

    @Override
    public String name() {
        return "Price index of German inflation linked bonds";
    }

    @Override
    public ReferenceData.Provider provider() {
        return ReferenceData.Provider.FINANZAGENTUR;
    }

    @Override
    public String format() {
        return "xlsx";
    }

    @Override
    public List<String> split(byte[] file) throws IOException {
        return Workbook.rows(file);
    }

    @Override
    public Converter converter(Store store) {
        return new Converter() {

            private boolean heading;
            private String index;

            @Override
            public Outcome convert(RawRecord record) throws ConversionException, SQLException {
                String[] cells = record.content().split("\t", -1);
                if (cells.length < 3) {
                    return Outcome.NO_DATA;
                }
                if (!heading) {
                    heading = cells[2].trim().equalsIgnoreCase("Daily reference index");
                    return Outcome.NO_DATA;
                }
                if (!cells[1].matches("\\d+(\\.0+)?")) {
                    return Outcome.NO_DATA; // terms of the bonds below the heading
                }
                LocalDate date = Values.excelDate(cells[1]);
                if (index == null) {
                    // The file does not say which base year it has.
                    index = date.isBefore(REBASING) ? ReferenceData.HICP_BUND_2015 : ReferenceData.HICP_BUND;
                }
                if (date.getDayOfMonth() != 1) {
                    return Outcome.skipped("Interpolated between two months");
                }
                BigDecimal value = Values.excelNumber(cells[2]).setScale(5, RoundingMode.HALF_UP);
                return Outcome.changed(store.savePriceIndex(index, YearMonth.from(date).minusMonths(3).atEndOfMonth(),
                        value, record.id()));
            }

            @Override
            public void finish() throws ConversionException {
                if (index == null) {
                    throw new ConversionException("Heading or values were not found, the format has changed");
                }
            }
        };
    }
}
