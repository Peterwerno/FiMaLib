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

/**
 * Auction results of German government securities since 1999 by the Finanzagentur.
 * Import {@link BundList} first: only Treasury discount paper (Bubills) that never
 * appeared in a list is created from its auction.
 */
class BundAuctions implements Source {

    private static final BigDecimal MILLION = new BigDecimal(1_000_000);

    @Override
    public String name() {
        return "German government auctions";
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

            @Override
            public Outcome convert(RawRecord record) throws ConversionException, SQLException {
                String[] cells = record.content().split("\t", -1);
                if (!heading) {
                    heading = cells.length > 17 && cells[1].trim().equals("Termin")
                            && cells[3].trim().startsWith("Anleihe") && cells[5].trim().equals("Laufzeit")
                            && cells[9].trim().startsWith("Emissions") && cells[13].trim().equals("lungs-")
                            && cells[17].trim().equals("pflege-");
                    return Outcome.NO_DATA;
                }
                if (cells.length < 10 || !cells[2].trim().matches("[A-Z]{2}[A-Z0-9]{9}[0-9]")) {
                    return Outcome.NO_DATA;
                }
                return convertAuction(cells, record, store);
            }

            @Override
            public void finish() throws ConversionException {
                if (!heading) {
                    throw new ConversionException("The heading of the results was not found, the format has changed");
                }
            }
        };
    }

    private static Outcome convertAuction(String[] cells, RawRecord record, Store store)
            throws ConversionException, SQLException {
        String isin = cells[2].trim();
        String type = cells[3].trim();
        if (type.equals("USD-Bond")) {
            return Outcome.skipped("Not supported: " + type);
        }
        LocalDate date = Values.excelDate(cells[1]);
        LocalDate maturity = Values.excelDate(cells[5]);
        String kind = switch (cells[9].trim()) {
            case "Auk", "M-A" -> "auction";
            case "Syn" -> "syndication";
            case "EB" -> null; // retained by the issuer completely
            default -> throw new ConversionException("Unknown procedure: " + cells[9]);
        };
        BigDecimal allotted = amount(cells, 13);
        BigDecimal retained = amount(cells, 17);
        if (kind != null && allotted == null) {
            return Outcome.skipped("The result is not published yet");
        }
        BigDecimal price = number(cells, 15);
        BigDecimal lowestPrice = number(cells, 14);
        BigDecimal yield = number(cells, 16);
        BigDecimal bids = amount(cells, 10);
        BigDecimal coupon = number(cells, 4);

        boolean changed = false;
        Long bond = store.findBond(ReferenceData.Provider.ISIN, isin);
        if (bond == null) {
            if (!type.equals("Bubill")) {
                throw new ConversionException("Unknown security, import the list of securities first");
            }
            Bond bill = BundList.german(isin, type, maturity);
            bill.issueDate = null; // the file has the auction date only
            bill.interestStart = date;
            changed = store.saveBond(bill, record.id());
            bond = store.findBond(ReferenceData.Provider.ISIN, isin);
        } else {
            store.checkTerms(bond, maturity, coupon);
        }
        if (kind != null) {
            changed |= store.saveIssuance(bond, kind, date, null, allotted, price, lowestPrice,
                    yield == null ? null : Values.percent(yield), bids, record.id());
        }
        if (retained != null && retained.signum() != 0) {
            changed |= store.saveIssuance(bond, "retained", date, null, retained, null, null, null, null,
                    record.id());
        }
        return Outcome.changed(changed);
    }

    private static BigDecimal number(String[] cells, int column) throws ConversionException {
        return column >= cells.length || cells[column].isBlank() ? null : Values.excelNumber(cells[column]);
    }

    /** Returns an amount, which the file gives in millions. */
    private static BigDecimal amount(String[] cells, int column) throws ConversionException {
        BigDecimal value = number(cells, column);
        return value == null ? null : value.multiply(MILLION);
    }
}
