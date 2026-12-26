-- FiMaLib database schema 1.12.0: upgrade from 1.11.0 (static 1.11.0 to 1.12.0).
--
-- Consumer prices without tobacco. No new tables, so there are no new rights.
-- Fails without changing anything if the installed version is not 1.11.0.

USE fimalib_static;

-- Fails with "Duplicate entry 'static'" if the version is not 1.11.
INSERT INTO tblVersions
SELECT * FROM tblVersions WHERE pkSchemaName = 'static' AND (fldMajorVersion <> 1 OR fldMinorVersion <> 11);

INSERT INTO tblIndicators (pkIndicatorID, fldIndicatorCode, fldIndicatorName, fldCategory, fldUnit, fldCurrencyCode, fldDefinition) VALUES
    (42, 'HICP_X_TOBACCO_INFLATION', 'Inflation, harmonised index of consumer prices excluding tobacco', 'prices', 'rate', NULL, 'Change of the harmonised index of consumer prices excluding tobacco against the same month of the previous year'),
    (43, 'HICP_X_TOBACCO', 'Harmonised index of consumer prices excluding tobacco', 'prices', 'index', NULL, 'Monthly harmonised index of consumer prices excluding tobacco, 2025 = 100, not seasonally adjusted, with later revisions. Not the index of inflation linked bonds');

-- Last statement: any other version means that the upgrade was not completed.
UPDATE tblVersions SET fldMinorVersion = 12 WHERE pkSchemaName = 'static';
