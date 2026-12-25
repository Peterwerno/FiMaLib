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
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;

/**
 * Daily reference prices and yields of German government securities by the
 * Bundesbank. Both the file of the day and the monthly files are supported.
 * The prices of inflation linked bonds are quoted without the index ratio and
 * their yields are real yields.
 */
class BundPrices implements Source {

    private static final Pattern HEADING =
            Pattern.compile("Kurse/Renditen börsennotierter Bundeswertpapiere vom (\\d{2}\\.\\d{2}\\.\\d{4})");

    /** ISIN, coupon, name, maturity, remaining term, volume, price, yield, price with accrued interest. */
    private static final Pattern LINE = Pattern.compile("(DE[A-Z0-9]{10})\\s+(\\d+,\\d+)\\s+(.+?)\\s+"
            + "(\\d{2}\\.\\d{2}\\.\\d{4})\\s+(\\d+/\\d+)\\s+([\\d.]+,\\d+)\\s+([\\d.]+,\\d+)\\s+(-?\\d+,\\d+)\\s+"
            + "([\\d.]+,\\d+)");

    @Override
    public String name() {
        return "Bundesbank prices of German government securities";
    }

    @Override
    public ReferenceData.Provider provider() {
        return ReferenceData.Provider.BUNDESBANK;
    }

    @Override
    public String format() {
        return "pdf";
    }

    @Override
    public List<String> split(byte[] file) throws IOException {
        try (PDDocument document = Loader.loadPDF(file)) {
            PDFTextStripper stripper = new PDFTextStripper();
            stripper.setSortByPosition(true);
            return stripper.getText(document).lines().map(String::strip).filter(line -> !line.isEmpty()).toList();
        }
    }

    @Override
    public Converter converter(Store store) {
        return new Converter() {

            private LocalDate date;

            @Override
            public Outcome convert(RawRecord record) throws ConversionException, SQLException {
                Matcher heading = HEADING.matcher(record.content());
                if (heading.find()) {
                    date = Values.germanDate(heading.group(1));
                    return Outcome.NO_DATA;
                }
                if (!record.content().matches("DE[A-Z0-9]{10}\\b.*")) {
                    return Outcome.NO_DATA;
                }
                Matcher line = LINE.matcher(record.content());
                if (!line.matches()) {
                    throw new ConversionException("Unknown structure of the line");
                }
                if (date == null) {
                    throw new ConversionException("The date of the price is missing");
                }
                LocalDate maturity = Values.germanDate(line.group(4));
                BigDecimal coupon = Values.germanNumber(line.group(2));
                Long bond = store.findBond(ReferenceData.Provider.ISIN, line.group(1));
                if (bond == null) {
                    throw new ConversionException("Unknown security, import the list of securities first");
                }
                store.checkTerms(bond, maturity, Values.percent(coupon));
                BigDecimal price = Values.germanNumber(line.group(7));
                BigDecimal yield = Values.percent(Values.germanNumber(line.group(8)));
                boolean changed = store.saveDailyValue(bond, "close", date, price, record.id());
                changed |= store.saveDailyValue(bond, "yield", date, yield, record.id());
                LocalDate firstPayment = line.group(3).endsWith("I/L") ? null : longFirstCoupon(date, maturity,
                        coupon, Values.germanNumber(line.group(9)).subtract(price));
                if (firstPayment != null) {
                    changed |= store.saveFirstPayment(bond, firstPayment, record.id());
                }
                return Outcome.changed(changed);
            }

            @Override
            public void finish() throws ConversionException {
                if (date == null) {
                    throw new ConversionException("The date of the prices was not found, the format has changed");
                }
            }
        };
    }

    /**
     * Many German bonds have a long first coupon, but the list of the Finanzagentur
     * does not show it. It is recognised by more accrued interest than a regular
     * coupon period can have on this day.
     *
     * @return the date of the first payment, or null if the coupon period is regular
     */
    static LocalDate longFirstCoupon(LocalDate date, LocalDate maturity, BigDecimal coupon, BigDecimal accrued) {
        int years = maturity.getYear() - date.getYear();
        LocalDate next = maturity.minusYears(years);
        if (!next.isAfter(date)) {
            next = maturity.minusYears(years - 1L);
        }
        // Settlement is a few days after the date of the price.
        long days = ChronoUnit.DAYS.between(next.minusYears(1), date) + 10;
        double regular = coupon.doubleValue() * days / 365;
        return accrued.doubleValue() > regular + 0.01 ? next : null;
    }
}
