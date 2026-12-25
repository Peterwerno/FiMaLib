-- FiMaLib database schema 1.1.0: upgrade from 1.0.0 (static 1.0.0 to 1.1.0).
--
-- Market conventions with a period of validity, and the calendars they need.
-- Fails without changing anything if tblConventions exists. Naming and rules
-- as in schema-1.0.0.sql.

USE fimalib_static;

CREATE TABLE tblConventions (
    pkConventionID BIGINT NOT NULL AUTO_INCREMENT,
    fldUUID UUID NOT NULL DEFAULT UUID() COMMENT 'global identifier for synchronisation',
    fldConventionCode VARCHAR(32) COLLATE utf8mb4_bin NOT NULL,
    fldConventionName VARCHAR(256) NOT NULL,
    PRIMARY KEY (pkConventionID),
    UNIQUE KEY uqConventions_UUID (fldUUID),
    UNIQUE KEY uqConventions_ConventionCode (fldConventionCode)
) COMMENT = 'Market conventions that instruments refer to';

CREATE TABLE tblConventionRules (
    pkfkConventionID BIGINT NOT NULL,
    pkStartDate DATE NOT NULL COMMENT 'first trade date, valid until the next rule starts',
    fldSettlementDays INT NOT NULL COMMENT 'business days from trade to settlement, 2 = T+2',
    fkSettlementCalendarID BIGINT NOT NULL,
    fldYieldMethod VARCHAR(32) COLLATE utf8mb4_bin NOT NULL COMMENT 'tblCodeValues, list yieldMethod',
    fldDaycount VARCHAR(32) COLLATE utf8mb4_bin NOT NULL COMMENT 'tblCodeValues, list daycount, for bonds whose interest starts in this period',
    fldFrequency INT NOT NULL COMMENT 'payments per year, 0 = none, for bonds whose interest starts in this period',
    fldReason VARCHAR(256) NULL COMMENT 'why the rule starts on this date, with its source',
    PRIMARY KEY (pkfkConventionID, pkStartDate),
    CONSTRAINT fkConventionRules_ConventionID FOREIGN KEY (pkfkConventionID) REFERENCES tblConventions (pkConventionID),
    CONSTRAINT fkConventionRules_SettlementCalendarID FOREIGN KEY (fkSettlementCalendarID) REFERENCES tblCalendars (pkCalendarID),
    CONSTRAINT ckConventionRules_SettlementDays CHECK (fldSettlementDays >= 0),
    CONSTRAINT ckConventionRules_Frequency CHECK (fldFrequency >= 0),
    CONSTRAINT ckConventionRules_YieldMethod CHECK (fldYieldMethod IN ('compounded', 'simpleLastPeriod', 'moneyMarket', 'bondEquivalent'))
) COMMENT = 'Rules of a convention from a trade date on. A change is a new row';

ALTER TABLE tblBonds
    ADD COLUMN fkConventionID BIGINT NULL COMMENT 'market convention, provides everything that is empty here' AFTER fldQuotation,
    MODIFY COLUMN fldSettlementDays INT NULL COMMENT 'only if this bond always differs from its convention',
    MODIFY COLUMN fkSettlementCalendarID BIGINT NULL COMMENT 'only if this bond always differs from its convention',
    ADD CONSTRAINT fkBonds_ConventionID FOREIGN KEY (fkConventionID) REFERENCES tblConventions (pkConventionID);

ALTER TABLE tblLegs
    MODIFY COLUMN fldFrequency INT NULL COMMENT 'payments per year, 0 = none, empty = from the convention at the interest start',
    MODIFY COLUMN fldDaycount VARCHAR(32) COLLATE utf8mb4_bin NULL COMMENT 'tblCodeValues, list daycount, empty = from the convention at the interest start';

INSERT INTO tblCodeValues (pkCodeList, pkCode, pkLanguage, fldLabel) VALUES
    ('yieldMethod', 'compounded', 'en', 'Compounded until maturity (ICMA)'),
    ('yieldMethod', 'simpleLastPeriod', 'en', 'Compounded, simple interest in the last coupon period'),
    ('yieldMethod', 'moneyMarket', 'en', 'Simple interest (money market)'),
    ('yieldMethod', 'bondEquivalent', 'en', 'Bond equivalent yield of US Treasury bills (investment rate)');

-- Calendars

INSERT INTO tblCalendars (fldUUID, fldCalendarCode, fldCalendarName, fldWeekendDays) VALUES
    ('3a0c6f0e-6c0b-4c39-9b7e-0f1f7d1b1a01', 'TARGET', 'TARGET, payment system of the euro', '6,7'),
    ('3a0c6f0e-6c0b-4c39-9b7e-0f1f7d1b1a02', 'US_FED', 'Federal Reserve Banks (Fedwire)', '6,7');

INSERT INTO tblHolidayRules (fkCalendarID, fldDescription, fldRuleKind, fldChronology, fldMonths, fldDaysOfMonth, fldOffset, fldObservation, fldStartDate)
SELECT c.pkCalendarID, r.* FROM tblCalendars c JOIN (
    SELECT 'New Year''s Day' AS fldDescription, 'cron' AS fldRuleKind, 'gregorian' AS fldChronology, '1' AS fldMonths, '1' AS fldDaysOfMonth, NULL AS fldOffset, 'none' AS fldObservation, NULL AS fldStartDate
    UNION ALL SELECT 'Good Friday', 'easter', 'gregorian', NULL, NULL, -2, 'none', '2000-01-01'
    UNION ALL SELECT 'Easter Monday', 'easter', 'gregorian', NULL, NULL, 1, 'none', '2000-01-01'
    UNION ALL SELECT 'Labour Day', 'cron', 'gregorian', '5', '1', NULL, 'none', '2000-01-01'
    UNION ALL SELECT 'Christmas Day', 'cron', 'gregorian', '12', '25', NULL, 'none', NULL
    UNION ALL SELECT '26 December', 'cron', 'gregorian', '12', '26', NULL, 'none', '2000-01-01'
) r WHERE c.fldCalendarCode = 'TARGET';

INSERT INTO tblCalendarExceptions (pkfkCalendarID, pkDate, fldBusinessDay, fldReason)
SELECT c.pkCalendarID, r.* FROM tblCalendars c JOIN (
    SELECT '1999-12-31' AS pkDate, 0 AS fldBusinessDay, 'Change of the millennium' AS fldReason
    UNION ALL SELECT '2001-12-31', 0, 'Introduction of euro banknotes'
) r WHERE c.fldCalendarCode = 'TARGET';

-- A holiday on a Sunday is observed on Monday, one on a Saturday is not moved.
INSERT INTO tblHolidayRules (fkCalendarID, fldDescription, fldRuleKind, fldChronology, fldMonths, fldDaysOfMonth, fldWeekday, fldCountInMonth, fldObservation, fldStartDate)
SELECT c.pkCalendarID, r.* FROM tblCalendars c JOIN (
    SELECT 'New Year''s Day' AS fldDescription, 'cron' AS fldRuleKind, 'gregorian' AS fldChronology, '1' AS fldMonths, '1' AS fldDaysOfMonth, NULL AS fldWeekday, NULL AS fldCountInMonth, 'none' AS fldObservation, NULL AS fldStartDate
    UNION ALL SELECT 'New Year''s Day, observed on Monday', 'cron', 'gregorian', '1', '2', 1, NULL, 'none', NULL
    UNION ALL SELECT 'Birthday of Martin Luther King, Jr.', 'dayOfWeek', 'gregorian', '1', NULL, 1, 3, 'none', '1986-01-01'
    UNION ALL SELECT 'Washington''s Birthday', 'dayOfWeek', 'gregorian', '2', NULL, 1, 3, 'none', NULL
    UNION ALL SELECT 'Memorial Day', 'dayOfWeek', 'gregorian', '5', NULL, 1, -1, 'none', NULL
    UNION ALL SELECT 'Juneteenth', 'cron', 'gregorian', '6', '19', NULL, NULL, 'none', '2022-01-01'
    UNION ALL SELECT 'Juneteenth, observed on Monday', 'cron', 'gregorian', '6', '20', 1, NULL, 'none', '2022-01-01'
    UNION ALL SELECT 'Independence Day', 'cron', 'gregorian', '7', '4', NULL, NULL, 'none', NULL
    UNION ALL SELECT 'Independence Day, observed on Monday', 'cron', 'gregorian', '7', '5', 1, NULL, 'none', NULL
    UNION ALL SELECT 'Labor Day', 'dayOfWeek', 'gregorian', '9', NULL, 1, 1, 'none', NULL
    UNION ALL SELECT 'Columbus Day', 'dayOfWeek', 'gregorian', '10', NULL, 1, 2, 'none', NULL
    UNION ALL SELECT 'Veterans Day', 'cron', 'gregorian', '11', '11', NULL, NULL, 'none', NULL
    UNION ALL SELECT 'Veterans Day, observed on Monday', 'cron', 'gregorian', '11', '12', 1, NULL, 'none', NULL
    UNION ALL SELECT 'Thanksgiving Day', 'dayOfWeek', 'gregorian', '11', NULL, 4, 4, 'none', NULL
    UNION ALL SELECT 'Christmas Day', 'cron', 'gregorian', '12', '25', NULL, NULL, 'none', NULL
    UNION ALL SELECT 'Christmas Day, observed on Monday', 'cron', 'gregorian', '12', '26', 1, NULL, 'none', NULL
) r WHERE c.fldCalendarCode = 'US_FED';

-- Conventions

INSERT INTO tblConventions (fldUUID, fldConventionCode, fldConventionName) VALUES
    ('3a0c6f0e-6c0b-4c39-9b7e-0f1f7d1b1b01', 'DE_GOVT', 'German government bonds (Bund, Bobl, Schatz)'),
    ('3a0c6f0e-6c0b-4c39-9b7e-0f1f7d1b1b02', 'DE_BILL', 'German treasury bills (Bubill)'),
    ('3a0c6f0e-6c0b-4c39-9b7e-0f1f7d1b1b03', 'US_GOVT', 'US Treasury notes and bonds'),
    ('3a0c6f0e-6c0b-4c39-9b7e-0f1f7d1b1b04', 'US_BILL', 'US Treasury bills');

INSERT INTO tblConventionRules (pkfkConventionID, pkStartDate, fldSettlementDays, fkSettlementCalendarID, fldYieldMethod, fldDaycount, fldFrequency, fldReason)
SELECT c.pkConventionID, r.pkStartDate, r.fldSettlementDays, k.pkCalendarID, r.fldYieldMethod, r.fldDaycount, r.fldFrequency, r.fldReason
FROM (
    SELECT 'DE_GOVT' AS code, '1999-01-01' AS pkStartDate, 3 AS fldSettlementDays, 'TARGET' AS calendar, 'compounded' AS fldYieldMethod, 'ACT_ACT_ICMA' AS fldDaycount, 1 AS fldFrequency, 'Euro. T+3 in OTC trading, trades on German exchanges already settled in T+2' AS fldReason
    UNION ALL SELECT 'DE_GOVT', '2014-10-06', 2, 'TARGET', 'compounded', 'ACT_ACT_ICMA', 1, 'European bond markets move from T+3 to T+2 (ICMA)'
    UNION ALL SELECT 'DE_GOVT', '2027-10-11', 1, 'TARGET', 'compounded', 'ACT_ACT_ICMA', 1, 'T+1, Regulation (EU) 2025/2075 and Finanzagentur, press release 10 of 17 December 2026'
    UNION ALL SELECT 'DE_BILL', '2014-10-06', 2, 'TARGET', 'moneyMarket', 'ACT_360', 0, 'T+2. Earlier rules have not been researched'
    UNION ALL SELECT 'DE_BILL', '2027-10-11', 1, 'TARGET', 'moneyMarket', 'ACT_360', 0, 'T+1, Regulation (EU) 2025/2075 and Finanzagentur, press release 10 of 17 December 2026'
    UNION ALL SELECT 'US_GOVT', '1979-01-01', 1, 'US_FED', 'simpleLastPeriod', 'ACT_ACT_ICMA', 2, 'Start of the auction data. When T+1 was introduced has not been researched'
    UNION ALL SELECT 'US_BILL', '1979-01-01', 1, 'US_FED', 'bondEquivalent', 'ACT_360', 0, 'Start of the auction data. When T+1 was introduced has not been researched'
) r
JOIN tblConventions c ON c.fldConventionCode = r.code
JOIN tblCalendars k ON k.fldCalendarCode = r.calendar;

-- Bonds of the import: their fixed settlement days would hide every change of
-- the market, so they are replaced by the convention.
UPDATE tblBonds b
JOIN tblDataSources s ON s.pkDataSourceID = b.pkfkDataSourceID
JOIN tblLegs l ON l.pkfkInstrumentID = b.pkfkInstrumentID AND l.pkfkDataSourceID = b.pkfkDataSourceID AND l.pkLegNumber = 1
JOIN tblConventions c ON c.fldConventionCode = concat(if(s.fldSourceName LIKE 'U.S.%', 'US', 'DE'), if(l.fldFrequency = 0, '_BILL', '_GOVT'))
SET b.fkConventionID = c.pkConventionID, b.fldSettlementDays = NULL
WHERE s.fldSourceName = 'U.S. Treasury Fiscal Data' AND b.fldSettlementDays = 1
   OR s.fldSourceName = 'Bundesrepublik Deutschland - Finanzagentur GmbH' AND b.fldSettlementDays = 2;

-- Last statement: any other version means that the upgrade was not completed.
UPDATE tblVersions SET fldMinorVersion = 1 WHERE pkSchemaName = 'static';
