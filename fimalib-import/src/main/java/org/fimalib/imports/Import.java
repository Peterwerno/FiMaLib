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
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Imports a file: stores it unchanged (bronze) and converts it into the tables of
 * FiMaLib (silver). If the same file is imported again, the stored records are
 * converted once more. This repeats a conversion after a correction of the
 * program.
 */
class Import {

    private static final String SOFTWARE_VERSION = "0.1.0";

    private final Database database;
    private final ReferenceData references;
    private final Path archive;
    private final long userId;

    /**
     * @param database the database, transactions are controlled by this class
     * @param archive directory for the original files, or null to keep none
     * @param personId number of the person who provides the files, or null if they come from the address of the
     *     source. Nobody can approve values that the same person has provided.
     */
    Import(Database database, Path archive, Long personId) throws SQLException {
        this.database = database;
        this.archive = archive;
        if (personId != null && database.row("SELECT pkUserID FROM fimalib_user.tblUsers WHERE pkUserID = ? "
                + "AND fldUserKind = 'person' AND fldDeleted IS NULL", personId) == null) {
            throw new IllegalArgumentException("There is no person with the number " + personId + " in tblUsers");
        }
        this.references = new ReferenceData(database);
        this.userId = personId == null ? references.userId() : personId;
        database.commit();
    }

    /**
     * Imports a file.
     *
     * @param source the format of the file
     * @param origin the address or name of the file
     * @param file the content of the file
     * @return the number of records by status
     */
    Map<String, Integer> run(Source source, String origin, byte[] file) throws IOException, SQLException {
        long runId = database.insert("fimalib_data.tblRuns", Row
                .of("fkProcedureVersionID", findProcedure(source)).with("fldUserID", userId)
                .with("fldStarted", now()).with("fldStatus", "running").with("fldParameters", origin)
                .with("fldSoftwareVersion", SOFTWARE_VERSION));
        database.commit();
        try {
            List<RawRecord> records = store(source, origin, file, runId);
            database.commit();
            Map<String, Integer> counts = convert(source, records, runId);
            finish(runId, "ok", records.size(), counts.getOrDefault("converted", 0), counts.toString());
            database.commit();
            return counts;
        } catch (ConversionException e) {
            fail(runId, e);
            throw new IOException(origin + ": " + e.getMessage(), e);
        } catch (IOException | SQLException | RuntimeException e) {
            fail(runId, e);
            throw e;
        }
    }

    private void fail(long runId, Exception e) throws SQLException {
        database.rollback();
        finish(runId, "failed", null, null, e.toString());
        database.commit();
    }

    private List<RawRecord> store(Source source, String origin, byte[] file, long runId)
            throws IOException, SQLException {
        String checksum = checksum(file);
        long sourceId = references.id(source.provider());
        Map<String, Object> delivery = database.row("SELECT pkDeliveryID FROM fimalib_raw.tblRawDeliveries "
                + "WHERE fkDataSourceID = ? AND fldChecksum = ?", sourceId, checksum);
        if (delivery != null) {
            List<RawRecord> records = new ArrayList<>();
            for (Map<String, Object> row : database.rows("SELECT pkRawRecordID, fldContent "
                    + "FROM fimalib_raw.tblRawRecords WHERE fkDeliveryID = ? ORDER BY fldRecordNumber",
                    delivery.get("pkDeliveryID"))) {
                records.add(new RawRecord(UUID.fromString(row.get("pkRawRecordID").toString()),
                        row.get("fldContent").toString()));
            }
            return records;
        }
        List<RawRecord> records = new ArrayList<>();
        for (String content : source.split(file)) {
            records.add(new RawRecord(newId(), content));
        }
        UUID deliveryId = newId();
        database.insert("fimalib_raw.tblRawDeliveries", Row.of("pkDeliveryID", deliveryId)
                .with("fkDataSourceID", sourceId).with("fkRunID", runId).with("fldReceived", now())
                .with("fldOrigin", origin).with("fldFormat", source.format()).with("fldChecksum", checksum)
                .with("fldSize", file.length).with("fldStorage", archive(source, checksum, file)));
        List<Map<String, ?>> rows = new ArrayList<>();
        for (RawRecord record : records) {
            rows.add(Row.of("pkRawRecordID", record.id()).with("fkDeliveryID", deliveryId)
                    .with("fldRecordNumber", rows.size() + 1).with("fldContent", record.content()));
        }
        database.insertAll("fimalib_raw.tblRawRecords", rows);
        return records;
    }

    private String archive(Source source, String checksum, byte[] file) throws IOException {
        if (archive == null) {
            return null;
        }
        Files.createDirectories(archive);
        Path target = archive.resolve(checksum + "." + source.format()).toAbsolutePath();
        Path temporary = Files.createTempFile(archive, "import", null);
        Files.write(temporary, file);
        Files.move(temporary, target, StandardCopyOption.REPLACE_EXISTING);
        return target.toString();
    }

    private Map<String, Integer> convert(Source source, List<RawRecord> records, long runId)
            throws SQLException, ConversionException {
        Source.Converter converter = source.converter(new Store(database, references, source.provider(), runId));
        Map<String, Integer> counts = new TreeMap<>();
        List<Map<String, ?>> results = new ArrayList<>();
        for (RawRecord record : records) {
            Outcome outcome;
            try {
                outcome = converter.convert(record);
            } catch (ConversionException e) {
                outcome = Outcome.failed(e.getMessage());
            }
            counts.merge(outcome.status(), 1, Integer::sum);
            results.add(Row.of("pkfkRawRecordID", record.id()).with("pkfkRunID", runId)
                    .with("fldStatus", outcome.status()).with("fldMessage", outcome.message()));
        }
        converter.finish();
        database.insertAll("fimalib_raw.tblRawResults", results);
        return counts;
    }

    private void finish(long runId, String status, Integer read, Integer written, String message)
            throws SQLException {
        database.update("fimalib_data.tblRuns", Row.of("fldFinished", now()).with("fldStatus", status)
                .with("fldRowsRead", read).with("fldRowsWritten", written).with("fldMessage", message),
                Row.of("pkRunID", runId));
    }

    /** Every change of the program becomes a new version, recognised by the checksum of the class. */
    private long findProcedure(Source source) throws IOException, SQLException {
        Long id = database.number("SELECT min(pkProcedureID) FROM fimalib_static.tblProcedures "
                + "WHERE fldProcedureName = ? AND fldKind = 'import'", source.name());
        if (id == null) {
            id = database.insert("fimalib_static.tblProcedures", Row
                    .of("fldUUID", ReferenceData.uuid("procedure/" + source.name()))
                    .with("fldProcedureName", source.name()).with("fldKind", "import")
                    .with("fldPurpose", "import"));
        }
        String checksum;
        Class<?> type = source.getClass();
        try (InputStream in = type.getResourceAsStream(type.getSimpleName() + ".class")) {
            checksum = checksum(in.readAllBytes());
        }
        Long version = database.number("SELECT min(pkProcedureVersionID) FROM fimalib_static.tblProcedureVersions "
                + "WHERE fkProcedureID = ? AND fldChecksum = ?", id, checksum);
        if (version != null) {
            return version;
        }
        Long latest = database.number("SELECT max(fldVersion) FROM fimalib_static.tblProcedureVersions "
                + "WHERE fkProcedureID = ?", id);
        return database.insert("fimalib_static.tblProcedureVersions", Row.of("fkProcedureID", id)
                .with("fldVersion", latest == null ? 1 : latest + 1).with("fldClassName", type.getName())
                .with("fldChecksum", checksum).with("fldReleased", now()).with("fldReleasedBy", references.userId()));
    }

    /** The current time in UTC with the precision of the database. */
    static LocalDateTime now() {
        return LocalDateTime.now(ZoneOffset.UTC).truncatedTo(ChronoUnit.MICROS);
    }

    /** Creates a time ordered UUID (version 7), so that new rows are added at the end of the table. */
    static UUID newId() {
        ThreadLocalRandom random = ThreadLocalRandom.current();
        long high = System.currentTimeMillis() << 16 | 0x7000 | random.nextInt(0x1000);
        long low = random.nextLong() & 0x3FFFFFFFFFFFFFFFL | 0x8000000000000000L;
        return new UUID(high, low);
    }

    private static String checksum(byte[] data) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(data));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
