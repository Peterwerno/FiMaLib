-- FiMaLib database schema 1.6.0: upgrade from 1.5.0 (static 1.5.0 to 1.6.0).
--
-- Reference rates in euro and the conventions of swaps with them. Run
-- roles-1.6.0.sql afterwards, there is a new table. Fails without changing
-- anything if the installed version is not 1.5.0.

USE fimalib_static;

-- Fails with "Duplicate entry 'static'" if the version is not 1.5.
INSERT INTO tblVersions
SELECT * FROM tblVersions WHERE pkSchemaName = 'static' AND (fldMajorVersion <> 1 OR fldMinorVersion <> 5);

ALTER TABLE tblReferenceRates
    ADD COLUMN fldFixingDays INT NULL COMMENT 'term rates: business days from the fixing to the start of the period' AFTER fkCalendarID,
    ADD CONSTRAINT ckReferenceRates_FixingDays CHECK (fldFixingDays >= 0);

CREATE TABLE tblSwapRules (
    pkfkConventionID BIGINT NOT NULL,
    pkStartDate DATE NOT NULL COMMENT 'first trade date, valid until the next rule starts',
    fkReferenceRateID BIGINT NOT NULL COMMENT 'provides the daycount convention of the floating leg',
    fldSettlementDays INT NOT NULL COMMENT 'business days from trade to start, 2 = T+2',
    fkCalendarID BIGINT NOT NULL,
    fldFixedFrequency INT NOT NULL COMMENT 'payments per year',
    fldFixedDaycount VARCHAR(32) COLLATE utf8mb4_bin NOT NULL COMMENT 'tblCodeValues, list daycount',
    fldFloatingFrequency INT NOT NULL COMMENT 'payments per year',
    fldBusinessDayRule VARCHAR(32) COLLATE utf8mb4_bin NOT NULL,
    fldPaymentLag INT NOT NULL COMMENT 'business days from the end of a period to its payment',
    fldReason VARCHAR(256) NULL COMMENT 'why the rule starts on this date, with its source',
    PRIMARY KEY (pkfkConventionID, pkStartDate),
    CONSTRAINT fkSwapRules_ConventionID FOREIGN KEY (pkfkConventionID) REFERENCES tblConventions (pkConventionID),
    CONSTRAINT fkSwapRules_ReferenceRateID FOREIGN KEY (fkReferenceRateID) REFERENCES tblReferenceRates (pkfkInstrumentID),
    CONSTRAINT fkSwapRules_CalendarID FOREIGN KEY (fkCalendarID) REFERENCES tblCalendars (pkCalendarID),
    CONSTRAINT ckSwapRules_Days CHECK (fldSettlementDays >= 0 AND fldPaymentLag >= 0),
    CONSTRAINT ckSwapRules_Frequency CHECK (fldFixedFrequency IN (1, 2, 3, 4, 6, 12) AND fldFloatingFrequency IN (1, 2, 3, 4, 6, 12)),
    CONSTRAINT ckSwapRules_BusinessDayRule CHECK (fldBusinessDayRule IN ('none', 'following', 'modifiedFollowing', 'preceding'))
) COMMENT = 'Rules of swaps with a reference rate from a trade date on. A change is a new row';

-- The euro is missing if nothing has been imported yet. The import finds this
-- row by its UUID, which it derives from the ISO code.
INSERT INTO tblInstruments (fldUUID, fkInstrumentTypeID, fldDescription, fldOrigin, fldStatus)
SELECT '48f9a00c-be6f-363c-83b6-7750a78a4f85', 11, 'Euro', 'local', 'active'
FROM (SELECT count(*) AS n FROM tblCurrencies WHERE fldISOCode = 'EUR') e WHERE e.n = 0;

INSERT INTO tblCurrencies (pkfkInstrumentID, fldISOCode, fldDecimals, fldSubunits, fldValidFrom)
SELECT i.pkInstrumentID, 'EUR', 2, 100, '1999-01-01' FROM tblInstruments i
LEFT JOIN tblCurrencies c ON c.pkfkInstrumentID = i.pkInstrumentID
WHERE i.fldUUID = '48f9a00c-be6f-363c-83b6-7750a78a4f85' AND c.pkfkInstrumentID IS NULL;

INSERT INTO tblInstruments (fldUUID, fkInstrumentTypeID, fldDescription, fldOrigin, fldStatus) VALUES
    ('82089218-4486-34aa-bb3d-52cd2bdae521', 12, 'ESTR', 'local', 'active'),
    ('bec84839-5e93-3cff-b3cc-fff08939ef79', 12, 'Euribor 3M', 'local', 'active'),
    ('c3b04b87-85f7-39ab-a0d9-ce7d97af9aa1', 12, 'Euribor 6M', 'local', 'active');

INSERT INTO tblReferenceRates (pkfkInstrumentID, fldRateKind, fkCurrencyID, fldTenor, fldDaycount, fkCalendarID, fldFixingDays, fldUnit)
SELECT i.pkInstrumentID, r.fldRateKind, (SELECT min(pkfkInstrumentID) FROM tblCurrencies WHERE fldISOCode = 'EUR'),
    r.fldTenor, 'ACT_360', k.pkCalendarID, r.fldFixingDays, 'rate'
FROM (
    SELECT '82089218-4486-34aa-bb3d-52cd2bdae521' AS uuid, 'overnight' AS fldRateKind, NULL AS fldTenor, NULL AS fldFixingDays
    UNION ALL SELECT 'bec84839-5e93-3cff-b3cc-fff08939ef79', 'term', '3M', 2
    UNION ALL SELECT 'c3b04b87-85f7-39ab-a0d9-ce7d97af9aa1', 'term', '6M', 2
) r
JOIN tblInstruments i ON i.fldUUID = r.uuid
JOIN tblCalendars k ON k.fldCalendarCode = 'TARGET';

INSERT INTO tblConventions (fldUUID, fldConventionCode, fldConventionName) VALUES
    ('3a0c6f0e-6c0b-4c39-9b7e-0f1f7d1b1b11', 'EUR_ESTR_OIS', 'Overnight index swaps in euro with ESTR'),
    ('3a0c6f0e-6c0b-4c39-9b7e-0f1f7d1b1b12', 'EUR_EURIBOR_3M', 'Interest rate swaps in euro with Euribor 3M'),
    ('3a0c6f0e-6c0b-4c39-9b7e-0f1f7d1b1b13', 'EUR_EURIBOR_6M', 'Interest rate swaps in euro with Euribor 6M');

INSERT INTO tblSwapRules (pkfkConventionID, pkStartDate, fkReferenceRateID, fldSettlementDays, fkCalendarID, fldFixedFrequency, fldFixedDaycount, fldFloatingFrequency, fldBusinessDayRule, fldPaymentLag, fldReason)
SELECT c.pkConventionID, r.pkStartDate, i.pkInstrumentID, 2, k.pkCalendarID, 1, r.fldFixedDaycount, r.fldFloatingFrequency, 'modifiedFollowing', r.fldPaymentLag, r.fldReason
FROM (
    SELECT 'EUR_ESTR_OIS' AS code, '2019-10-02' AS pkStartDate, '82089218-4486-34aa-bb3d-52cd2bdae521' AS uuid, 'ACT_360' AS fldFixedDaycount, 1 AS fldFloatingFrequency, 1 AS fldPaymentLag, 'First publication of ESTR. Act/360 and payment lag as cleared by LCH, other terms are the usual ones, without a source' AS fldReason
    UNION ALL SELECT 'EUR_EURIBOR_3M', '1999-01-01', 'bec84839-5e93-3cff-b3cc-fff08939ef79', '30_360', 4, 0, 'Euro. Usual terms, without a source. Changes over time have not been researched'
    UNION ALL SELECT 'EUR_EURIBOR_6M', '1999-01-01', 'c3b04b87-85f7-39ab-a0d9-ce7d97af9aa1', '30_360', 2, 0, 'Euro. Usual terms, without a source. Changes over time have not been researched'
) r
JOIN tblConventions c ON c.fldConventionCode = r.code
JOIN tblInstruments i ON i.fldUUID = r.uuid
JOIN tblCalendars k ON k.fldCalendarCode = 'TARGET';

-- Last statement: any other version means that the upgrade was not completed.
UPDATE tblVersions SET fldMinorVersion = 6 WHERE pkSchemaName = 'static';
