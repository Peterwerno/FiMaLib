-- FiMaLib database schema 1.7.0: upgrade from 1.6.0 (static 1.6.0 to 1.7.0,
-- data 1.0.0 to 1.1.0).
--
-- Portfolios with their owners, access rights and bookings, and the contracts
-- in them (swaps, FRAs, floating rate notes, futures). Run roles-1.7.0.sql
-- afterwards, there are new tables. Fails without changing anything if the
-- installed version is not 1.6.0.

USE fimalib_static;

-- Fails with "Duplicate entry 'static'" if the version is not 1.6.
INSERT INTO tblVersions
SELECT * FROM tblVersions WHERE pkSchemaName = 'static' AND (fldMajorVersion <> 1 OR fldMinorVersion <> 6);

CREATE TABLE tblPortfolios (
    pkfkInstrumentID BIGINT NOT NULL,
    fldPortfolioName VARCHAR(256) NOT NULL COMMENT 'not in tblInstruments, because everybody can read that',
    fldOwnerUserID BIGINT NOT NULL COMMENT 'fimalib_user.tblUsers, no foreign key',
    fldPortfolioKind VARCHAR(32) COLLATE utf8mb4_bin NOT NULL,
    fkBaseCurrencyID BIGINT NOT NULL,
    fkSelectionID BIGINT NULL COMMENT 'prices for the valuation, empty = chosen by the script',
    fldCreated DATETIME(6) NOT NULL COMMENT 'UTC',
    PRIMARY KEY (pkfkInstrumentID),
    UNIQUE KEY uqPortfolios_Name (fldOwnerUserID, fldPortfolioName),
    CONSTRAINT fkPortfolios_InstrumentID FOREIGN KEY (pkfkInstrumentID) REFERENCES tblInstruments (pkInstrumentID),
    CONSTRAINT fkPortfolios_BaseCurrencyID FOREIGN KEY (fkBaseCurrencyID) REFERENCES tblCurrencies (pkfkInstrumentID),
    CONSTRAINT fkPortfolios_SelectionID FOREIGN KEY (fkSelectionID) REFERENCES tblSeriesSelections (pkSelectionID),
    CONSTRAINT ckPortfolios_PortfolioKind CHECK (fldPortfolioKind IN ('real', 'model'))
) COMMENT = 'Portfolios. Only the owner and the users in tblPortfolioRights have access';

CREATE TABLE tblPortfolioRights (
    pkRightID BIGINT NOT NULL AUTO_INCREMENT,
    fkPortfolioID BIGINT NOT NULL,
    fldUserID BIGINT NULL COMMENT 'fimalib_user.tblUsers, no foreign key',
    fldGroupID BIGINT NULL COMMENT 'fimalib_user.tblGroups, no foreign key',
    fldAction VARCHAR(32) COLLATE utf8mb4_bin NOT NULL COMMENT 'write includes read',
    PRIMARY KEY (pkRightID),
    UNIQUE KEY uqPortfolioRights_User (fkPortfolioID, fldUserID),
    UNIQUE KEY uqPortfolioRights_Group (fkPortfolioID, fldGroupID),
    CONSTRAINT fkPortfolioRights_PortfolioID FOREIGN KEY (fkPortfolioID) REFERENCES tblPortfolios (pkfkInstrumentID),
    CONSTRAINT ckPortfolioRights_Action CHECK (fldAction IN ('read', 'write')),
    CONSTRAINT ckPortfolioRights_Holder CHECK ((fldUserID IS NULL) <> (fldGroupID IS NULL))
) COMMENT = 'Access to a portfolio for one user or one group, besides its owner';

CREATE TABLE tblContracts (
    pkfkInstrumentID BIGINT NOT NULL,
    fkPortfolioID BIGINT NULL COMMENT 'only visible with this portfolio, empty = listed future, visible for everybody',
    fldContractName VARCHAR(256) NULL COMMENT 'unique in its portfolio, empty = listed future',
    fldContractKind VARCHAR(32) COLLATE utf8mb4_bin NOT NULL,
    fkCurrencyID BIGINT NOT NULL,
    fkConventionID BIGINT NULL COMMENT 'tblSwapRules on the start date provide all other terms, empty = future',
    fldStartDate DATE NULL,
    fldEndDate DATE NULL COMMENT 'end, maturity or last trading day, empty for FRAs',
    fldRate DECIMAL(30,12) NULL COMMENT 'fixed rate of swaps and FRAs, 0.05 = 5 %',
    fldSpread DECIMAL(30,12) NULL COMMENT 'on the reference rate',
    fldPayFixed BOOLEAN NULL COMMENT '1 = a positive quantity pays the fixed rate',
    fldMultiplier DECIMAL(30,12) NULL COMMENT 'futures: value of one price point of one contract, 1000 for Bund futures',
    fkRawRecordID UUID NULL COMMENT 'raw record this row was made from',
    PRIMARY KEY (pkfkInstrumentID),
    UNIQUE KEY uqContracts_Name (fkPortfolioID, fldContractName),
    CONSTRAINT fkContracts_InstrumentID FOREIGN KEY (pkfkInstrumentID) REFERENCES tblInstruments (pkInstrumentID),
    CONSTRAINT fkContracts_PortfolioID FOREIGN KEY (fkPortfolioID) REFERENCES tblPortfolios (pkfkInstrumentID),
    CONSTRAINT fkContracts_CurrencyID FOREIGN KEY (fkCurrencyID) REFERENCES tblCurrencies (pkfkInstrumentID),
    CONSTRAINT fkContracts_ConventionID FOREIGN KEY (fkConventionID) REFERENCES tblConventions (pkConventionID),
    CONSTRAINT fkContracts_RawRecordID FOREIGN KEY (fkRawRecordID) REFERENCES fimalib_raw.tblRawRecords (pkRawRecordID),
    CONSTRAINT ckContracts_ContractKind CHECK (fldContractKind IN ('swap', 'fra', 'floater', 'future')),
    CONSTRAINT ckContracts_Period CHECK (fldEndDate > fldStartDate),
    CONSTRAINT ckContracts_Future CHECK (fldContractKind <> 'future'
        OR (fldMultiplier IS NOT NULL AND fldMultiplier > 0 AND fkPortfolioID IS NULL)),
    CONSTRAINT ckContracts_OTC CHECK (fldContractKind = 'future' OR (fkPortfolioID IS NOT NULL
        AND fldContractName IS NOT NULL AND fkConventionID IS NOT NULL AND fldStartDate IS NOT NULL)),
    CONSTRAINT ckContracts_End CHECK (fldContractKind NOT IN ('swap', 'floater') OR fldEndDate IS NOT NULL),
    CONSTRAINT ckContracts_Fixed CHECK (fldContractKind NOT IN ('swap', 'fra')
        OR (fldRate IS NOT NULL AND fldPayFixed IS NOT NULL))
) COMMENT = 'Contracts of a portfolio and listed futures';

UPDATE tblInstrumentTypes SET fldTableName = 'tblContracts' WHERE pkInstrumentTypeID = 23;
INSERT INTO tblInstrumentTypes (pkInstrumentTypeID, fkParentInstrumentTypeID, fldInstrumentTypeName, fldFamily, fldTableName, fldSinceVersion) VALUES
    (25, 20, 'Future', 'instrument', 'tblContracts', '1.7.0'),
    (26, 20, 'Forward rate agreement', 'instrument', 'tblContracts', '1.7.0'),
    (27, 20, 'Floating rate note', 'instrument', 'tblContracts', '1.7.0'),
    (30, NULL, 'Portfolio', 'portfolio', 'tblPortfolios', '1.7.0');

USE fimalib_data;

CREATE TABLE tblPortfolioTransactions (
    pkTransactionID BIGINT NOT NULL AUTO_INCREMENT,
    fkPortfolioID BIGINT NOT NULL,
    fkInstrumentID BIGINT NOT NULL COMMENT 'the currency if only money is moved',
    fldKind VARCHAR(32) COLLATE utf8mb4_bin NOT NULL,
    fldTradeDate DATE NOT NULL COMMENT 'dividend and split: ex date',
    fldSettlementDate DATE NOT NULL,
    fldQuantity DECIMAL(30,12) NOT NULL COMMENT 'change of the nominal or number, negative for sales, 0 for money',
    fldPrice DECIMAL(30,12) NULL COMMENT 'clean, per 100 for bonds',
    fldAccrued DECIMAL(30,12) NULL COMMENT 'accrued interest as an amount',
    fldFees DECIMAL(30,12) NULL,
    fldCashAmount DECIMAL(30,12) NOT NULL COMMENT 'change of the cash balance including accrued interest and fees',
    fkCurrencyID BIGINT NOT NULL COMMENT 'of the cash amount',
    fkCounterpartyID BIGINT NULL,
    fldReference VARCHAR(256) COLLATE utf8mb4_bin NULL COMMENT 'given by the user, prevents double bookings, empty for reversals',
    fldComment TEXT NULL,
    fkReversesID BIGINT NULL COMMENT 'the booking that is cancelled by this one',
    fldUserID BIGINT NOT NULL COMMENT 'who booked it, fimalib_user.tblUsers, no foreign key',
    fldRecorded DATETIME(6) NOT NULL COMMENT 'time of recording in FiMaLib (UTC)',
    PRIMARY KEY (pkTransactionID),
    UNIQUE KEY uqPortfolioTransactions_Reference (fkPortfolioID, fldReference),
    UNIQUE KEY uqPortfolioTransactions_ReversesID (fkReversesID),
    INDEX ixPortfolioTransactions_TradeDate (fkPortfolioID, fldTradeDate),
    CONSTRAINT fkPortfolioTransactions_PortfolioID FOREIGN KEY (fkPortfolioID) REFERENCES fimalib_static.tblPortfolios (pkfkInstrumentID),
    CONSTRAINT fkPortfolioTransactions_InstrumentID FOREIGN KEY (fkInstrumentID) REFERENCES fimalib_static.tblInstruments (pkInstrumentID),
    CONSTRAINT fkPortfolioTransactions_CurrencyID FOREIGN KEY (fkCurrencyID) REFERENCES fimalib_static.tblCurrencies (pkfkInstrumentID),
    CONSTRAINT fkPortfolioTransactions_CounterpartyID FOREIGN KEY (fkCounterpartyID) REFERENCES fimalib_static.tblInstruments (pkInstrumentID),
    CONSTRAINT fkPortfolioTransactions_ReversesID FOREIGN KEY (fkReversesID) REFERENCES tblPortfolioTransactions (pkTransactionID),
    CONSTRAINT ckPortfolioTransactions_Kind CHECK (fldKind IN ('buy', 'sell', 'coupon', 'dividend', 'interest', 'redemption',
        'margin', 'split', 'deposit', 'withdrawal', 'fee', 'exchange', 'reversal')),
    CONSTRAINT ckPortfolioTransactions_Dates CHECK (fldSettlementDate >= fldTradeDate),
    CONSTRAINT ckPortfolioTransactions_Reversal CHECK ((fldKind = 'reversal') = (fkReversesID IS NOT NULL)),
    CONSTRAINT ckPortfolioTransactions_Reference CHECK (fldKind = 'reversal' OR fldReference IS NOT NULL)
) COMMENT = 'Bookings of the portfolios. Append only, a mistake is reversed and booked again';

-- Last statement: any other version means that the upgrade was not completed.
UPDATE fimalib_static.tblVersions SET fldMinorVersion = if(pkSchemaName = 'static', 7, 1) WHERE pkSchemaName IN ('static', 'data');
