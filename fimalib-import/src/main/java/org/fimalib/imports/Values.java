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
import java.nio.charset.StandardCharsets;
import java.time.DateTimeException;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.ResolverStyle;
import java.util.ArrayList;
import java.util.List;

/**
 * Converts the texts of the sources into numbers and dates.
 */
final class Values {

    private static final DateTimeFormatter GERMAN_DATE =
            DateTimeFormatter.ofPattern("dd.MM.uuuu").withResolverStyle(ResolverStyle.STRICT);
    private static final LocalDate EXCEL_EPOCH = LocalDate.of(1899, 12, 30);

    private Values() {
    }

    /** Converts a number like 1.234,56. */
    static BigDecimal germanNumber(String text) throws ConversionException {
        return number(text.trim().replace(".", "").replace(',', '.'));
    }

    static BigDecimal number(String text) throws ConversionException {
        try {
            return new BigDecimal(text.trim());
        } catch (NumberFormatException e) {
            throw new ConversionException("Not a number: " + text);
        }
    }

    /** Converts a number of an Excel file, which may have digits beyond the precision of Excel. */
    static BigDecimal excelNumber(String text) throws ConversionException {
        try {
            return BigDecimal.valueOf(Double.parseDouble(text.trim()));
        } catch (NumberFormatException e) {
            throw new ConversionException("Not a number: " + text);
        }
    }

    static LocalDate excelDate(String text) throws ConversionException {
        return EXCEL_EPOCH.plusDays(excelNumber(text).longValue());
    }

    static LocalDate germanDate(String text) throws ConversionException {
        try {
            return LocalDate.parse(text.trim(), GERMAN_DATE);
        } catch (DateTimeException e) {
            throw new ConversionException("Not a date: " + text);
        }
    }

    static LocalDate date(String text) throws ConversionException {
        try {
            return LocalDate.parse(text.trim());
        } catch (DateTimeException e) {
            throw new ConversionException("Not a date: " + text);
        }
    }

    /** Splits a line of a CSV file. Quotes are removed. */
    static List<String> csv(String line) {
        return csv(line, ',');
    }

    static List<String> csv(String line, char separator) {
        List<String> cells = new ArrayList<>();
        StringBuilder cell = new StringBuilder();
        boolean quoted = false;
        for (char c : line.toCharArray()) {
            if (c == '"') {
                quoted = !quoted;
            } else if (c == separator && !quoted) {
                cells.add(cell.toString());
                cell.setLength(0);
            } else {
                cell.append(c);
            }
        }
        cells.add(cell.toString());
        return cells;
    }

    /** Returns the lines of a text file in UTF-8 without empty lines and byte order mark. */
    static List<String> lines(byte[] file) {
        String text = new String(file, StandardCharsets.UTF_8);
        return (text.startsWith("\uFEFF") ? text.substring(1) : text).lines().filter(line -> !line.isBlank()).toList();
    }

    /** Converts 5 % to 0.05. */
    static BigDecimal percent(BigDecimal number) {
        return number.movePointLeft(2);
    }

    /** Returns a number without trailing zeros for the description of a bond. */
    static String plain(BigDecimal number) {
        return number.signum() == 0 ? "0" : number.stripTrailingZeros().toPlainString();
    }
}
