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
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.List;

/**
 * List of the outstanding German government securities by the Finanzagentur. The
 * monthly list and the yearly list since 1995 have the same structure.
 */
class BundList implements Source {

    private static final LocalDate EURO = LocalDate.of(1999, 1, 1);

    @Override
    public String name() {
        return "German government securities";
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
            private String category = "";

            @Override
            public Outcome convert(RawRecord record) throws ConversionException, SQLException {
                String[] cells = record.content().split("\t", -1);
                if (!heading) {
                    heading = cells.length > 4 && cells[1].trim().equals("ISIN") && cells[2].trim().equals("KUPON")
                            && cells[3].trim().equals("LAUFZEIT AB") && cells[4].trim().equals("FÄLLIGKEIT");
                    return Outcome.NO_DATA;
                }
                if (!cells[0].isBlank()) {
                    category = cells[0].trim(); // written in the first row of a category only
                }
                if (cells.length < 5 || cells[4].isBlank()) {
                    return Outcome.NO_DATA; // sums and loans without identifier
                }
                String type = type(category);
                if (type == null) {
                    return Outcome.skipped("Not supported: " + category);
                }
                return Outcome.changed(store.saveBond(createBond(type, cells), record.id()));
            }

            @Override
            public void finish() throws ConversionException {
                if (!heading) {
                    throw new ConversionException("The heading of the list was not found, the format has changed");
                }
            }

            private Bond createBond(String type, String[] cells) throws ConversionException {
                Bond bond = german(cells[1].trim(), type, Values.germanDate(cells[4]));
                bond.interestStart = Values.germanDate(cells[3]);
                bond.issueDate = bond.interestStart;
                if (category.startsWith("Grüne") || category.contains(" Grüne ")) {
                    bond.useOfProceeds = "green";
                    type = "Green " + type;
                }
                if (type.equals("Bubill")) {
                    return bond;
                }
                if (cells[2].isBlank()) {
                    throw new ConversionException("The list has no coupon for this security");
                }
                bond.rate = Values.percent(Values.germanNumber(cells[2]));
                bond.frequency = 1;
                bond.kind = Bond.Kind.FIXED;
                bond.daycount = bond.currency.equals("DEM") ? "30E_360" : "ACT_ACT_ICMA";
                if (type.equals("Bund ILB") || type.equals("Bobl ILB")) {
                    bond.kind = Bond.Kind.INFLATION;
                    bond.reference = "HICP excluding tobacco, euro area, unrevised";
                    bond.indexLag = 3;
                }
                bond.description = type + " " + Values.plain(bond.rate.movePointRight(2)) + "% " + bond.maturity;
                return bond;
            }
        };
    }

    /** Creates a bond with everything German government securities have in common, as a zero bond. */
    static Bond german(String isin, String type, LocalDate maturity) {
        Bond bond = new Bond();
        bond.codeType = ReferenceData.Provider.ISIN;
        bond.code = isin;
        bond.description = type + " " + maturity;
        bond.issuer = "Federal Republic of Germany";
        bond.country = "DE";
        bond.currency = maturity.isBefore(EURO) ? "DEM" : "EUR";
        bond.maturity = maturity;
        bond.kind = Bond.Kind.ZERO;
        bond.daycount = "ACT_360";
        bond.convention = type.equals("Bubill") ? "DE_BILL" : "DE_GOVT";
        bond.useOfProceeds = "none";
        return bond;
    }

    /** Returns the short name of a category, or null if its securities are not imported. */
    private static String type(String category) {
        if (category.contains("strips")) {
            return null;
        } else if (category.endsWith("inflationsindexierte Anleihen des Bundes")) {
            return "Bund ILB";
        } else if (category.equals("Inflationsindexierte Obligationen des Bundes")) {
            return "Bobl ILB";
        } else if (category.endsWith("Bundesanleihen")) {
            return "Bund";
        } else if (category.endsWith("Bundesobligationen")) {
            return "Bobl";
        } else if (category.equals("Bundesschatzanweisungen")) {
            return "Schatz";
        } else if (category.startsWith("Unverzinsliche Schatzanweisungen (")) {
            return "Bubill";
        }
        return null;
    }
}
