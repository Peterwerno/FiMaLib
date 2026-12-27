-- FiMaLib database schema 1.14.0: upgrade from 1.13.0 (static 1.13.0 to 1.14.0).
--
-- Valuation of inflation linked bonds: change of the base year of an index and
-- minimum redemption. No new tables, so there are no new rights. Run the
-- imports bunds-history and bund-index afterwards, they add the base index of
-- the bonds. Fails without changing anything if the installed version is not
-- 1.13.0.

USE fimalib_static;

-- Fails with "Duplicate entry 'static'" if the version is not 1.13.
INSERT INTO tblVersions
SELECT * FROM tblVersions WHERE pkSchemaName = 'static' AND (fldMajorVersion <> 1 OR fldMinorVersion <> 13);

ALTER TABLE tblReferenceRates
    ADD fkFormerID BIGINT NULL COMMENT 'the same index with the former base year. Both have a value for its last month' AFTER fldUnit,
    ADD CONSTRAINT fkReferenceRates_FormerID FOREIGN KEY (fkFormerID) REFERENCES tblReferenceRates (pkfkInstrumentID);

ALTER TABLE tblLegPeriods
    MODIFY fldIndexBase DECIMAL(30,12) NULL COMMENT 'reference index at the start, converted to the base year of fkReferenceID without rounding';

ALTER TABLE tblLegNotionals
    ADD fldMinimumPrice DECIMAL(30,12) NULL COMMENT 'least redemption price with indexation, 100 = never below par, NULL = no minimum' AFTER fldIndexed,
    ADD CONSTRAINT ckLegNotionals_MinimumPrice CHECK (fldMinimumPrice IS NULL OR (fldIndexed AND fldMinimumPrice >= 0));

-- Germany and the USA redeem their inflation linked bonds at par at least.
UPDATE tblLegNotionals n
JOIN tblBonds b ON b.pkfkInstrumentID = n.pkfkInstrumentID AND b.pkfkDataSourceID = n.pkfkDataSourceID
JOIN tblLegalEntities e ON e.pkfkInstrumentID = b.fkIssuerID AND e.fldEntityKind = 'government'
JOIN tblCountries c ON c.pkfkInstrumentID = e.fkCountryID AND c.fldCountryCode IN ('DE', 'US')
SET n.fldMinimumPrice = 100
WHERE n.fldKind = 'redemption' AND n.fldIndexed;

-- Last statement: any other version means that the upgrade was not completed.
UPDATE tblVersions SET fldMinorVersion = 14 WHERE pkSchemaName = 'static';
