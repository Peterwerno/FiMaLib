-- FiMaLib database schema 1.11.0: upgrade from 1.10.0 (static 1.10.0 to 1.11.0).
--
-- Government debt and deficit of the Maastricht criteria and the monthly
-- harmonised index of consumer prices. No new tables, so there are no new
-- rights. Fails without changing anything if the installed version is not 1.10.0.

USE fimalib_static;

-- Fails with "Duplicate entry 'static'" if the version is not 1.10.
INSERT INTO tblVersions
SELECT * FROM tblVersions WHERE pkSchemaName = 'static' AND (fldMajorVersion <> 1 OR fldMinorVersion <> 10);

INSERT INTO tblIndicators (pkIndicatorID, fldIndicatorCode, fldIndicatorName, fldCategory, fldUnit, fldCurrencyCode, fldDefinition) VALUES
    (38, 'GOVERNMENT_DEBT', 'Debt of the general government', 'government', 'rate', NULL, 'Consolidated gross debt of the general government at nominal value at the end of the period as a share of GDP (Maastricht). Quarterly values refer to the GDP of the last four quarters'),
    (39, 'GOVERNMENT_BALANCE', 'Balance of the general government', 'government', 'rate', NULL, 'Net lending (+) or net borrowing (-) of the general government as a share of GDP (Maastricht)'),
    (40, 'HICP_INFLATION', 'Inflation, harmonised index of consumer prices', 'prices', 'rate', NULL, 'Change of the harmonised index of consumer prices against the same month of the previous year'),
    (41, 'HICP', 'Harmonised index of consumer prices', 'prices', 'index', NULL, 'Monthly harmonised index of consumer prices, all items, 2025 = 100, not seasonally adjusted');

-- Last statement: any other version means that the upgrade was not completed.
UPDATE tblVersions SET fldMinorVersion = 11 WHERE pkSchemaName = 'static';
