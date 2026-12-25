-- FiMaLib database schema 1.4.0: upgrade from 1.3.0 (static 1.3.0 to 1.4.0).
--
-- The first interest payment of a leg can come from another source than the
-- leg. No new tables, so there are no new rights. Fails without changing
-- anything if the installed version is not 1.3.0.

USE fimalib_static;

-- Fails with "Duplicate entry 'static'" if the version is not 1.3.
INSERT INTO tblVersions
SELECT * FROM tblVersions WHERE pkSchemaName = 'static' AND (fldMajorVersion <> 1 OR fldMinorVersion <> 3);

ALTER TABLE tblLegs
    ADD COLUMN fkFirstPaymentSourceID BIGINT NULL COMMENT 'source of fldFirstPayment, only if it is not the source of the leg' AFTER fldFirstPayment,
    ADD COLUMN fkFirstPaymentRawRecordID UUID NULL COMMENT 'raw record fldFirstPayment was made from, only with fkFirstPaymentSourceID' AFTER fkFirstPaymentSourceID,
    ADD CONSTRAINT fkLegs_FirstPaymentSourceID FOREIGN KEY (fkFirstPaymentSourceID) REFERENCES tblDataSources (pkDataSourceID),
    ADD CONSTRAINT fkLegs_FirstPaymentRawRecordID FOREIGN KEY (fkFirstPaymentRawRecordID) REFERENCES fimalib_raw.tblRawRecords (pkRawRecordID),
    ADD CONSTRAINT ckLegs_FirstPaymentSource CHECK (fkFirstPaymentSourceID IS NULL OR fldFirstPayment IS NOT NULL),
    ADD CONSTRAINT ckLegs_FirstPaymentRawRecord CHECK (fkFirstPaymentRawRecordID IS NULL OR fkFirstPaymentSourceID IS NOT NULL);

-- The lists of the Finanzagentur have no first payment. Until now, the import
-- derived it from the prices of the Bundesbank. The next import of these prices
-- adds the raw record.
UPDATE tblLegs l
JOIN tblDataSources o ON o.pkDataSourceID = l.pkfkDataSourceID
    AND o.fldSourceName = 'Bundesrepublik Deutschland - Finanzagentur GmbH'
JOIN fimalib_data.tblSeries s ON s.fkInstrumentID = l.pkfkInstrumentID
JOIN tblDataSources p ON p.pkDataSourceID = s.fkDataSourceID
    AND p.fldSourceName = 'Deutsche Bundesbank, prices of German government securities'
SET l.fkFirstPaymentSourceID = p.pkDataSourceID
WHERE l.fldFirstPayment IS NOT NULL;

-- Last statement: any other version means that the upgrade was not completed.
UPDATE tblVersions SET fldMinorVersion = 4 WHERE pkSchemaName = 'static';
