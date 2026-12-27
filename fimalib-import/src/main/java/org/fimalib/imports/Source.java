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
import java.util.List;

/**
 * A file format of a source. The import first stores the records unchanged and
 * then converts them, so that a conversion can be repeated without the source.
 */
interface Source {

    /** Name of the procedure in tblProcedures. */
    String name();

    /** The data source the files belong to. */
    ReferenceData.Provider provider();

    /** File format for tblRawDeliveries, e.g. xlsx. */
    String format();

    /** Splits a file into its records, including headings. */
    List<String> split(byte[] file) throws IOException;

    /** Creates a converter for one delivery. */
    Converter converter(Store store);

    /** Converts the records of one delivery in their original order. */
    interface Converter {

        Outcome convert(RawRecord record) throws ConversionException, SQLException;

        /** Checks after the last record that the file had the expected structure, and saves what follows from all records. */
        void finish() throws ConversionException, SQLException;
    }
}
