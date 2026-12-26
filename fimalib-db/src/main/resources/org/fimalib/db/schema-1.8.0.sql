-- FiMaLib database schema 1.8.0: upgrade from 1.7.0 (static 1.7.0 to 1.8.0,
-- data 1.1.0 to 1.2.0).
--
-- Options in portfolios: options on shares, indices and futures, caps, floors
-- and swaptions, and bookings for their exercise and expiry. There are no new
-- tables, so no rights have to be added. Fails without changing anything if the
-- installed version is not 1.7.0.

USE fimalib_static;

-- Fails with "Duplicate entry 'static'" if the version is not 1.7.
INSERT INTO tblVersions
SELECT * FROM tblVersions WHERE pkSchemaName = 'static' AND (fldMajorVersion <> 1 OR fldMinorVersion <> 7);

ALTER TABLE tblContracts
    MODIFY fldStartDate DATE NULL COMMENT 'swaptions: start of the swap',
    MODIFY fldEndDate DATE NULL COMMENT 'end, maturity or last trading day, empty for FRAs and options, swaptions: end of the swap',
    MODIFY fldPayFixed BOOLEAN NULL COMMENT '1 = a positive quantity pays the fixed rate, swaptions: has the right to pay it',
    MODIFY fldMultiplier DECIMAL(30,12) NULL COMMENT 'futures and options: value of one price point of one contract, 1000 for Bund futures',
    ADD fkUnderlyingID BIGINT NULL COMMENT 'options: share, equity index or future' AFTER fldMultiplier,
    ADD fldOptionType VARCHAR(32) COLLATE utf8mb4_bin NULL COMMENT 'options: call or put' AFTER fkUnderlyingID,
    ADD fldExerciseStyle VARCHAR(32) COLLATE utf8mb4_bin NULL AFTER fldOptionType,
    ADD fldPremiumStyle VARCHAR(32) COLLATE utf8mb4_bin NULL COMMENT 'margined = settled every day like a future' AFTER fldExerciseStyle,
    ADD fldStrike DECIMAL(30,12) NULL COMMENT 'price, or rate for caps, floors and swaptions, 0.05 = 5 %' AFTER fldPremiumStyle,
    ADD fldExpiryDate DATE NULL COMMENT 'last day for the exercise of options and swaptions' AFTER fldStrike,
    ADD CONSTRAINT fkContracts_UnderlyingID FOREIGN KEY (fkUnderlyingID) REFERENCES tblInstruments (pkInstrumentID),
    DROP CONSTRAINT ckContracts_ContractKind,
    DROP CONSTRAINT ckContracts_OTC,
    DROP CONSTRAINT ckContracts_End,
    ADD CONSTRAINT ckContracts_ContractKind CHECK (fldContractKind IN ('swap', 'fra', 'floater', 'future', 'option', 'cap', 'floor', 'swaption')),
    ADD CONSTRAINT ckContracts_Private CHECK (fldContractKind = 'future' OR (fkPortfolioID IS NOT NULL AND fldContractName IS NOT NULL)),
    ADD CONSTRAINT ckContracts_OTC CHECK (fldContractKind IN ('future', 'option')
        OR (fkConventionID IS NOT NULL AND fldStartDate IS NOT NULL)),
    ADD CONSTRAINT ckContracts_End CHECK (fldContractKind NOT IN ('swap', 'floater', 'cap', 'floor', 'swaption') OR fldEndDate IS NOT NULL),
    ADD CONSTRAINT ckContracts_OptionType CHECK (fldOptionType IN ('call', 'put')),
    ADD CONSTRAINT ckContracts_ExerciseStyle CHECK (fldExerciseStyle IN ('european', 'american')),
    ADD CONSTRAINT ckContracts_PremiumStyle CHECK (fldPremiumStyle IN ('upfront', 'margined')),
    ADD CONSTRAINT ckContracts_Option CHECK (fldContractKind <> 'option' OR (fkUnderlyingID IS NOT NULL AND fldOptionType IS NOT NULL
        AND fldExerciseStyle IS NOT NULL AND fldPremiumStyle IS NOT NULL AND fldMultiplier IS NOT NULL AND fldMultiplier > 0)),
    ADD CONSTRAINT ckContracts_Strike CHECK (fldContractKind NOT IN ('option', 'cap', 'floor', 'swaption') OR fldStrike IS NOT NULL),
    ADD CONSTRAINT ckContracts_Expiry CHECK (fldContractKind NOT IN ('option', 'swaption') OR fldExpiryDate IS NOT NULL),
    ADD CONSTRAINT ckContracts_Swaption CHECK (fldContractKind <> 'swaption' OR (fldPayFixed IS NOT NULL AND fldExpiryDate <= fldStartDate));

INSERT INTO tblInstrumentTypes (pkInstrumentTypeID, fkParentInstrumentTypeID, fldInstrumentTypeName, fldFamily, fldTableName, fldSinceVersion) VALUES
    (28, 20, 'Option', 'instrument', 'tblContracts', '1.8.0'),
    (29, 20, 'Cap, floor or swaption', 'instrument', 'tblContracts', '1.8.0');

ALTER TABLE fimalib_data.tblPortfolioTransactions
    DROP CONSTRAINT ckPortfolioTransactions_Kind,
    ADD CONSTRAINT ckPortfolioTransactions_Kind CHECK (fldKind IN ('buy', 'sell', 'coupon', 'dividend', 'interest', 'redemption',
        'margin', 'split', 'exercise', 'expiry', 'deposit', 'withdrawal', 'fee', 'exchange', 'reversal'));

-- Last statement: any other version means that the upgrade was not completed.
UPDATE tblVersions SET fldMinorVersion = if(pkSchemaName = 'static', 8, 2) WHERE pkSchemaName IN ('static', 'data');
