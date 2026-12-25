-- FiMaLib database schema 1.2.0: upgrade from 1.1.0 (static 1.1.0 to 1.2.0).
--
-- Further daycount conventions, and the Brazilian calendar for Bus/252. No new
-- tables, so there are no new rights. Fails without changing anything if
-- schema 1.1.0 is missing or the conventions already exist.

USE fimalib_static;

-- Fails if schema 1.1.0 is missing.
DO (SELECT count(*) FROM tblConventions);

INSERT INTO tblCodeValues (pkCodeList, pkCode, pkLanguage, fldLabel, fldClassName) VALUES
    ('daycount', 'ACT_ACT_ISDA', 'en', 'Act/Act (ISDA)', 'org.fimalib.calc.cal.daycount.DAct_Act_ISDA'),
    ('daycount', 'ACT_ACT_AFB', 'en', 'Act/Act (AFB)', 'org.fimalib.calc.cal.daycount.DAct_Act_AFB'),
    ('daycount', '30E_360_ISDA', 'en', '30E/360 (ISDA)', 'org.fimalib.calc.cal.daycount.D30E_360_ISDA'),
    ('daycount', 'ACT_365L', 'en', 'Act/365L', 'org.fimalib.calc.cal.daycount.DAct_365L'),
    ('daycount', 'NL_365', 'en', 'NL/365', 'org.fimalib.calc.cal.daycount.DNL_365'),
    ('daycount', 'BUS_252', 'en', 'Bus/252', 'org.fimalib.calc.cal.daycount.DBus_252');

-- Calendar

INSERT INTO tblCalendars (fldUUID, fldCalendarCode, fldCalendarName, fldWeekendDays) VALUES
    ('3a0c6f0e-6c0b-4c39-9b7e-0f1f7d1b1a03', 'BR_ANBIMA', 'Brazil, national bank holidays (ANBIMA)', '6,7');

-- The list of ANBIMA starts in 2001, earlier years have not been researched.
INSERT INTO tblHolidayRules (fkCalendarID, fldDescription, fldRuleKind, fldChronology, fldMonths, fldDaysOfMonth, fldOffset, fldObservation, fldStartDate)
SELECT c.pkCalendarID, r.* FROM tblCalendars c JOIN (
    SELECT 'New Year''s Day' AS fldDescription, 'cron' AS fldRuleKind, 'gregorian' AS fldChronology, '1' AS fldMonths, '1' AS fldDaysOfMonth, NULL AS fldOffset, 'none' AS fldObservation, NULL AS fldStartDate
    UNION ALL SELECT 'Carnival Monday', 'easter', 'gregorian', NULL, NULL, -48, 'none', NULL
    UNION ALL SELECT 'Carnival Tuesday', 'easter', 'gregorian', NULL, NULL, -47, 'none', NULL
    UNION ALL SELECT 'Good Friday', 'easter', 'gregorian', NULL, NULL, -2, 'none', NULL
    UNION ALL SELECT 'Tiradentes', 'cron', 'gregorian', '4', '21', NULL, 'none', NULL
    UNION ALL SELECT 'Labour Day', 'cron', 'gregorian', '5', '1', NULL, 'none', NULL
    UNION ALL SELECT 'Corpus Christi', 'easter', 'gregorian', NULL, NULL, 60, 'none', NULL
    UNION ALL SELECT 'Independence Day', 'cron', 'gregorian', '9', '7', NULL, 'none', NULL
    UNION ALL SELECT 'Our Lady of Aparecida', 'cron', 'gregorian', '10', '12', NULL, 'none', NULL
    UNION ALL SELECT 'All Souls'' Day', 'cron', 'gregorian', '11', '2', NULL, 'none', NULL
    UNION ALL SELECT 'Republic Day', 'cron', 'gregorian', '11', '15', NULL, 'none', NULL
    UNION ALL SELECT 'Black Consciousness Day', 'cron', 'gregorian', '11', '20', NULL, 'none', '2024-01-01'
    UNION ALL SELECT 'Christmas Day', 'cron', 'gregorian', '12', '25', NULL, 'none', NULL
) r WHERE c.fldCalendarCode = 'BR_ANBIMA';

-- Last statement: any other version means that the upgrade was not completed.
UPDATE tblVersions SET fldMinorVersion = 2 WHERE pkSchemaName = 'static';
