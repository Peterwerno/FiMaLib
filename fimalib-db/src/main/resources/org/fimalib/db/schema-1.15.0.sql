-- FiMaLib database schema 1.15.0: upgrade from 1.14.0 (static 1.14.0 to 1.15.0).
--
-- Historical shares: dividends in percent of the nominal value, changes of the
-- capital, accrued interest of shares, and sectors. Run roles-1.15.0.sql
-- afterwards, there are new tables. Fails without changing anything if the
-- installed version is not 1.14.0.

USE fimalib_static;

-- Fails with "Duplicate entry 'static'" if the version is not 1.14.
INSERT INTO tblVersions
SELECT * FROM tblVersions WHERE pkSchemaName = 'static' AND (fldMajorVersion <> 1 OR fldMinorVersion <> 14);

ALTER TABLE tblInstrumentEvents
    MODIFY fldEffective DATE NOT NULL COMMENT 'dividend and split: ex date. Dividend in percent of the nominal value: payment date, if the ex date is unknown',
    ADD fldPeriodStart DATE NULL COMMENT 'dividend: first day of the business year' AFTER fldPaymentDate,
    ADD fldPeriodEnd DATE NULL COMMENT 'dividend: end of the business year, as stated by the source' AFTER fldPeriodStart,
    MODIFY fldValue DECIMAL(30,12) NULL COMMENT 'dividend: gross amount per share after a split on the same day, or percent of the nominal value, split: new shares per old share, capitalChange: nominal amount, negative for a reduction, accruedInterest: percent of the nominal value per year',
    ADD fldValueUnit VARCHAR(32) COLLATE utf8mb4_bin NULL COMMENT 'perUnit, percentOfNominal, NULL = perUnit' AFTER fldValue,
    ADD fldPaidUp DECIMAL(30,12) NULL COMMENT 'capitalChange: part that was paid up, 0.4 = 40 %' AFTER fldValueUnit,
    ADD fldIssuePrice DECIMAL(30,12) NULL COMMENT 'capitalChange: issue price in percent of the nominal value' AFTER fldPaidUp,
    DROP CONSTRAINT ckInstrumentEvents_EventType,
    DROP CONSTRAINT ckInstrumentEvents_Dividend,
    ADD CONSTRAINT ckInstrumentEvents_EventType CHECK (fldEventType IN ('called', 'putExercised', 'defaulted', 'restructured', 'exchanged', 'dividend', 'split', 'capitalChange', 'accruedInterest')),
    ADD CONSTRAINT ckInstrumentEvents_ValueUnit CHECK (fldValueUnit IN ('perUnit', 'percentOfNominal')),
    -- A percentage has no currency. Programs that expect an amount recognise it by this.
    ADD CONSTRAINT ckInstrumentEvents_Dividend CHECK (fldEventType <> 'dividend' OR (fldValue IS NOT NULL AND fldValue >= 0
        AND (fkCurrencyID IS NULL) = (ifnull(fldValueUnit, 'perUnit') = 'percentOfNominal'))),
    ADD CONSTRAINT ckInstrumentEvents_CapitalChange CHECK (fldEventType <> 'capitalChange' OR (fldValue IS NOT NULL AND fkCurrencyID IS NOT NULL)),
    ADD CONSTRAINT ckInstrumentEvents_AccruedInterest CHECK (fldEventType <> 'accruedInterest' OR (fldValue IS NOT NULL AND fldValue >= 0 AND fldValueUnit <=> 'percentOfNominal')),
    ADD CONSTRAINT ckInstrumentEvents_Period CHECK (fldPeriodEnd >= fldPeriodStart);

CREATE TABLE tblSectors (
    pkSectorID BIGINT NOT NULL AUTO_INCREMENT,
    fkDataSourceID BIGINT NOT NULL COMMENT 'every source has its own classification',
    fldSourceKey VARCHAR(256) COLLATE utf8mb4_bin NOT NULL COMMENT 'key of the sector at the source',
    fkParentSectorID BIGINT NULL,
    fldSectorName VARCHAR(256) NOT NULL,
    PRIMARY KEY (pkSectorID),
    UNIQUE KEY uqSectors (fkDataSourceID, fldSourceKey),
    CONSTRAINT fkSectors_DataSourceID FOREIGN KEY (fkDataSourceID) REFERENCES tblDataSources (pkDataSourceID),
    CONSTRAINT fkSectors_ParentSectorID FOREIGN KEY (fkParentSectorID) REFERENCES tblSectors (pkSectorID)
) COMMENT = 'Sectors as a tree, one or more classifications';

CREATE TABLE tblSectorMembers (
    pkfkInstrumentID BIGINT NOT NULL COMMENT 'usually a legal entity',
    pkfkSectorID BIGINT NOT NULL,
    pkStartDate DATE NOT NULL COMMENT 'first day, 1000-01-01 = always',
    fldEndDate DATE NULL,
    fkRawRecordID UUID NULL COMMENT 'raw record this row was made from',
    PRIMARY KEY (pkfkInstrumentID, pkfkSectorID, pkStartDate),
    CONSTRAINT fkSectorMembers_InstrumentID FOREIGN KEY (pkfkInstrumentID) REFERENCES tblInstruments (pkInstrumentID),
    CONSTRAINT fkSectorMembers_SectorID FOREIGN KEY (pkfkSectorID) REFERENCES tblSectors (pkSectorID),
    CONSTRAINT fkSectorMembers_RawRecordID FOREIGN KEY (fkRawRecordID) REFERENCES fimalib_raw.tblRawRecords (pkRawRecordID),
    CONSTRAINT ckSectorMembers_Period CHECK (fldEndDate >= pkStartDate)
) COMMENT = 'Sectors of companies with periods of validity';

-- Last statement: any other version means that the upgrade was not completed.
UPDATE tblVersions SET fldMinorVersion = 15 WHERE pkSchemaName = 'static';
