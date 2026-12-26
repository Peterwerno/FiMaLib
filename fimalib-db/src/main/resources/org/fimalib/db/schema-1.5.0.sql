-- FiMaLib database schema 1.5.0: upgrade from 1.4.0 (static 1.4.0 to 1.5.0).
--
-- Shares, and events such as dividends and splits. Run roles-1.5.0.sql
-- afterwards, there are new tables. Fails without changing anything if the
-- installed version is not 1.4.0.

USE fimalib_static;

-- Fails with "Duplicate entry 'static'" if the version is not 1.4.
INSERT INTO tblVersions
SELECT * FROM tblVersions WHERE pkSchemaName = 'static' AND (fldMajorVersion <> 1 OR fldMinorVersion <> 4);

CREATE TABLE tblShares (
    pkfkInstrumentID BIGINT NOT NULL,
    pkfkDataSourceID BIGINT NOT NULL,
    fkIssuerID BIGINT NULL,
    fldShareClass VARCHAR(32) COLLATE utf8mb4_bin NULL,
    fldNominal DECIMAL(30,12) NULL,
    fkCurrencyID BIGINT NULL,
    fldFirstTrading DATE NULL,
    fldLastTrading DATE NULL,
    fkRawRecordID UUID NULL COMMENT 'raw record this row was made from',
    PRIMARY KEY (pkfkInstrumentID, pkfkDataSourceID),
    CONSTRAINT fkShares_InstrumentID FOREIGN KEY (pkfkInstrumentID) REFERENCES tblInstruments (pkInstrumentID),
    CONSTRAINT fkShares_DataSourceID FOREIGN KEY (pkfkDataSourceID) REFERENCES tblDataSources (pkDataSourceID),
    CONSTRAINT fkShares_IssuerID FOREIGN KEY (fkIssuerID) REFERENCES tblInstruments (pkInstrumentID),
    CONSTRAINT fkShares_CurrencyID FOREIGN KEY (fkCurrencyID) REFERENCES tblCurrencies (pkfkInstrumentID),
    CONSTRAINT fkShares_RawRecordID FOREIGN KEY (fkRawRecordID) REFERENCES fimalib_raw.tblRawRecords (pkRawRecordID),
    CONSTRAINT ckShares_ShareClass CHECK (fldShareClass IN ('common', 'preferred', 'depositary')),
    CONSTRAINT ckShares_Period CHECK (fldLastTrading >= fldFirstTrading)
) COMMENT = 'Shares';

CREATE TABLE tblInstrumentEvents (
    pkEventID BIGINT NOT NULL AUTO_INCREMENT,
    fkInstrumentID BIGINT NOT NULL,
    fldEventType VARCHAR(32) COLLATE utf8mb4_bin NOT NULL,
    fldAnnounced DATE NULL,
    fldEffective DATE NOT NULL COMMENT 'dividend and split: ex date',
    fldPaymentDate DATE NULL,
    fldValue DECIMAL(30,12) NULL COMMENT 'dividend: gross amount per share after a split on the same day, split: new shares per old share',
    fkCurrencyID BIGINT NULL,
    fkOtherInstrumentID BIGINT NULL COMMENT 'e.g. the instrument received in an exchange',
    fkDataSourceID BIGINT NOT NULL,
    fkDocumentID BIGINT NULL,
    fkRawRecordID UUID NULL COMMENT 'raw record this row was made from',
    PRIMARY KEY (pkEventID),
    INDEX ixInstrumentEvents_Effective (fkInstrumentID, fldEffective),
    CONSTRAINT fkInstrumentEvents_InstrumentID FOREIGN KEY (fkInstrumentID) REFERENCES tblInstruments (pkInstrumentID),
    CONSTRAINT fkInstrumentEvents_CurrencyID FOREIGN KEY (fkCurrencyID) REFERENCES tblCurrencies (pkfkInstrumentID),
    CONSTRAINT fkInstrumentEvents_OtherInstrumentID FOREIGN KEY (fkOtherInstrumentID) REFERENCES tblInstruments (pkInstrumentID),
    CONSTRAINT fkInstrumentEvents_DataSourceID FOREIGN KEY (fkDataSourceID) REFERENCES tblDataSources (pkDataSourceID),
    CONSTRAINT fkInstrumentEvents_DocumentID FOREIGN KEY (fkDocumentID) REFERENCES tblDocuments (pkDocumentID),
    CONSTRAINT fkInstrumentEvents_RawRecordID FOREIGN KEY (fkRawRecordID) REFERENCES fimalib_raw.tblRawRecords (pkRawRecordID),
    CONSTRAINT ckInstrumentEvents_EventType CHECK (fldEventType IN ('called', 'putExercised', 'defaulted', 'restructured', 'exchanged', 'dividend', 'split')),
    CONSTRAINT ckInstrumentEvents_Dividend CHECK (fldEventType <> 'dividend' OR (fldValue IS NOT NULL AND fldValue >= 0 AND fkCurrencyID IS NOT NULL)),
    CONSTRAINT ckInstrumentEvents_Split CHECK (fldEventType <> 'split' OR (fldValue IS NOT NULL AND fldValue > 0))
) COMMENT = 'Events in the life of an instrument: call, default, exchange, dividend, split';

INSERT INTO tblInstrumentTypes (pkInstrumentTypeID, fkParentInstrumentTypeID, fldInstrumentTypeName, fldFamily, fldTableName, fldSinceVersion) VALUES
    (24, 20, 'Share', 'instrument', 'tblShares', '1.5.0');

-- Last statement: any other version means that the upgrade was not completed.
UPDATE tblVersions SET fldMinorVersion = 5 WHERE pkSchemaName = 'static';
