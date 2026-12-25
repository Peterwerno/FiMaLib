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
import java.util.ArrayList;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import javax.xml.stream.XMLInputFactory;
import javax.xml.stream.XMLStreamConstants;
import javax.xml.stream.XMLStreamException;
import javax.xml.stream.XMLStreamReader;

/**
 * Reads the rows of the first sheet of an Excel file (xlsx). Cells are joined with
 * tabs. Numbers and dates are returned as they are stored, so a date is the number
 * of days since 1899-12-30.
 */
final class Workbook {

    private Workbook() {
    }

    static List<String> rows(byte[] file) throws IOException {
        byte[] sheet = null;
        byte[] strings = null;
        try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(file))) {
            for (ZipEntry entry = zip.getNextEntry(); entry != null; entry = zip.getNextEntry()) {
                if (entry.getName().equalsIgnoreCase("xl/worksheets/sheet1.xml")) {
                    sheet = zip.readAllBytes();
                } else if (entry.getName().equalsIgnoreCase("xl/sharedStrings.xml")) {
                    strings = zip.readAllBytes();
                }
            }
        }
        if (sheet == null) {
            throw new IOException("Not an Excel file: the first sheet is missing");
        }
        try {
            return readSheet(sheet, strings == null ? List.of() : readStrings(strings));
        } catch (XMLStreamException e) {
            throw new IOException("Invalid Excel file", e);
        }
    }

    private static List<String> readStrings(byte[] xml) throws XMLStreamException {
        List<String> strings = new ArrayList<>();
        XMLStreamReader reader = open(xml);
        StringBuilder text = new StringBuilder();
        boolean phonetic = false;
        while (reader.hasNext()) {
            int event = reader.next();
            if (event == XMLStreamConstants.START_ELEMENT) {
                switch (reader.getLocalName()) {
                    case "si" -> text.setLength(0);
                    case "rPh" -> phonetic = true;
                    case "t" -> {
                        String part = reader.getElementText();
                        if (!phonetic) {
                            text.append(part);
                        }
                    }
                    default -> { }
                }
            } else if (event == XMLStreamConstants.END_ELEMENT) {
                if (reader.getLocalName().equals("si")) {
                    strings.add(text.toString());
                } else if (reader.getLocalName().equals("rPh")) {
                    phonetic = false;
                }
            }
        }
        return strings;
    }

    private static List<String> readSheet(byte[] xml, List<String> strings) throws XMLStreamException {
        List<String> rows = new ArrayList<>();
        List<String> cells = new ArrayList<>();
        XMLStreamReader reader = open(xml);
        String type = null;
        while (reader.hasNext()) {
            int event = reader.next();
            if (event == XMLStreamConstants.START_ELEMENT) {
                switch (reader.getLocalName()) {
                    case "row" -> cells.clear();
                    case "c" -> {
                        type = reader.getAttributeValue(null, "t");
                        String reference = reader.getAttributeValue(null, "r");
                        int column = reference == null ? cells.size() : column(reference);
                        while (cells.size() <= column) {
                            cells.add("");
                        }
                    }
                    case "v", "t" -> {
                        String value = reader.getElementText();
                        if ("s".equals(type)) {
                            value = strings.get(Integer.parseInt(value.trim()));
                        }
                        int last = cells.size() - 1;
                        cells.set(last, cells.get(last) + value.replaceAll("[\\t\\r\\n]+", " "));
                    }
                    default -> { }
                }
            } else if (event == XMLStreamConstants.END_ELEMENT && reader.getLocalName().equals("row")) {
                String row = String.join("\t", cells).stripTrailing();
                if (!row.isBlank()) {
                    rows.add(row);
                }
            }
        }
        return rows;
    }

    /** Returns the column of a cell reference, 0 for A1. */
    private static int column(String reference) {
        int column = 0;
        for (int i = 0; i < reference.length() && Character.isLetter(reference.charAt(i)); i++) {
            column = column * 26 + reference.charAt(i) - 'A' + 1;
        }
        return column - 1;
    }

    private static XMLStreamReader open(byte[] xml) throws XMLStreamException {
        XMLInputFactory factory = XMLInputFactory.newFactory();
        factory.setProperty(XMLInputFactory.SUPPORT_DTD, false);
        factory.setProperty(XMLInputFactory.IS_SUPPORTING_EXTERNAL_ENTITIES, false);
        return factory.createXMLStreamReader(new ByteArrayInputStream(xml));
    }
}
