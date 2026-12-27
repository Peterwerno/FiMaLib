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
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Price index of the German inflation linked bonds from the archive of the daily
 * reference index by the Finanzagentur. The daily index of the first day of a
 * month is the unrevised HICP excluding tobacco of the third month before, all
 * other days are interpolated. Only the monthly index is stored.
 *
 * The files also have the first payment and the daily index ratio of each bond.
 * From the ratios follows the base index, which is not published in any file: it
 * is the only number with 5 decimals that results in all ratios.
 */
class BundIndex implements Source {

    /** The day on which the base year changed from 2015 to 2025. Both files have it. */
    private static final LocalDate REBASING = LocalDate.of(2026, 3, 1);
    /** The index of December 2025 with both base years, by which the Finanzagentur has converted the base indices. */
    private static final BigDecimal OLD_LEVEL = new BigDecimal("128.89");
    private static final BigDecimal NEW_LEVEL = new BigDecimal("100.61");

    private static final Pattern FIRST_PAYMENT = Pattern.compile("1\\. Coupon: (\\d{2}\\.\\d{2}\\.\\d{4})");

    /** What the files say about a bond. */
    private static class Ratios {
        private static final double ROUNDING = 0.000005;
        private static final double DECIMALS = 1e5;

        private final String isin;
        private LocalDate firstPayment;
        private UUID firstPaymentRecord;
        /** Limits of the base index, given by the rounding of the ratios */
        private double low;
        private double high = Double.MAX_VALUE;

        Ratios(String isin) {
            this.isin = isin;
        }

        void add(double index, double ratio) throws ConversionException {
            double newLow = Math.max(low, index / (ratio + ROUNDING));
            double newHigh = Math.min(high, index / (ratio - ROUNDING));
            if (newLow > newHigh) {
                throw new ConversionException("The index ratio of " + isin + " contradicts those of the days before");
            }
            low = newLow;
            high = newHigh;
        }

        /** Returns the base index, or null if the days are not enough to determine it. */
        BigDecimal base() {
            long first = (long)Math.ceil(low * DECIMALS);
            return first == (long)Math.floor(high * DECIMALS) ? BigDecimal.valueOf(first, 5) : null;
        }
    }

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
            /** By the number of the column */
            private final Map<Integer, Ratios> bonds = new TreeMap<>();

            @Override
            public Outcome convert(RawRecord record) throws ConversionException, SQLException {
                String[] cells = record.content().split("\t", -1);
                if (cells.length < 3) {
                    return Outcome.NO_DATA;
                }
                if (!heading) {
                    heading = cells[2].trim().equalsIgnoreCase("Daily reference index");
                    for (int i = 3; heading && i < cells.length; i++) {
                        if (cells[i].trim().matches(".*\\bDE[A-Z0-9]{10}")) {
                            String text = cells[i].trim();
                            bonds.put(i, new Ratios(text.substring(text.length() - 12)));
                        }
                    }
                    return Outcome.NO_DATA;
                }
                if (!cells[1].matches("\\d+(\\.0+)?")) {
                    readTerms(cells, record.id()); // below the heading
                    return Outcome.NO_DATA;
                }
                LocalDate date = Values.excelDate(cells[1]);
                if (index == null) {
                    // The file does not say which base year it has.
                    index = date.isBefore(REBASING) ? ReferenceData.HICP_BUND_2015 : ReferenceData.HICP_BUND;
                }
                BigDecimal value = Values.excelNumber(cells[2]).setScale(5, RoundingMode.HALF_UP);
                boolean changed = date.getDayOfMonth() == 1 && store.savePriceIndex(index,
                        YearMonth.from(date).minusMonths(3).atEndOfMonth(), value, record.id());
                for (Map.Entry<Integer, Ratios> bond : bonds.entrySet()) {
                    // Empty before the start and after the maturity of the bond
                    if (bond.getKey() < cells.length && !cells[bond.getKey()].isBlank()) {
                        bond.getValue().add(value.doubleValue(), Values.excelNumber(cells[bond.getKey()]).doubleValue());
                    }
                }
                return date.getDayOfMonth() == 1 ? Outcome.changed(changed)
                        : Outcome.skipped("Interpolated between two months");
            }

            private void readTerms(String[] cells, UUID record) throws ConversionException {
                for (Map.Entry<Integer, Ratios> bond : bonds.entrySet()) {
                    Matcher terms = FIRST_PAYMENT.matcher(bond.getKey() < cells.length ? cells[bond.getKey()] : "");
                    if (terms.find()) {
                        bond.getValue().firstPayment = Values.germanDate(terms.group(1));
                        bond.getValue().firstPaymentRecord = record;
                    }
                }
            }

            @Override
            public void finish() throws ConversionException, SQLException {
                if (index == null) {
                    throw new ConversionException("Heading or values were not found, the format has changed");
                }
                for (Ratios ratios : bonds.values()) {
                    Long bond = store.findBond(ReferenceData.Provider.ISIN, ratios.isin);
                    if (bond == null) {
                        continue; // completed by the next import after that of the list of securities
                    }
                    if (ratios.firstPayment != null) {
                        store.saveFirstPayment(bond, ratios.firstPayment, ratios.firstPaymentRecord);
                    }
                    BigDecimal base = ratios.base();
                    if (base != null) {
                        store.saveIndexBase(bond, index.equals(ReferenceData.HICP_BUND) ? base
                                : base.multiply(NEW_LEVEL).divide(OLD_LEVEL, 12, RoundingMode.HALF_UP));
                    }
                }
            }
        };
    }
}
