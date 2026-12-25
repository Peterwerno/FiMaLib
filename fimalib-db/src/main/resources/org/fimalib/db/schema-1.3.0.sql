-- FiMaLib database schema 1.3.0: upgrade from 1.2.0 (static 1.2.0 to 1.3.0).
--
-- Auctions can use another formula for yields than trades. No new tables, so
-- there are no new rights. Fails without changing anything if the installed
-- version is not 1.2.0.

USE fimalib_static;

-- Fails with "Duplicate entry 'static'" if the version is not 1.2.
INSERT INTO tblVersions
SELECT * FROM tblVersions WHERE pkSchemaName = 'static' AND (fldMajorVersion <> 1 OR fldMinorVersion <> 2);

ALTER TABLE tblConventionRules
    ADD COLUMN fldAuctionYieldMethod VARCHAR(32) COLLATE utf8mb4_bin NULL COMMENT 'tblCodeValues, list yieldMethod, only if auctions differ from fldYieldMethod' AFTER fldYieldMethod,
    DROP CONSTRAINT ckConventionRules_YieldMethod,
    ADD CONSTRAINT ckConventionRules_YieldMethod CHECK (fldYieldMethod IN ('compounded', 'simpleLastPeriod', 'simpleFirstPeriod', 'moneyMarket', 'bondEquivalent')),
    ADD CONSTRAINT ckConventionRules_AuctionYieldMethod CHECK (fldAuctionYieldMethod IN ('compounded', 'simpleLastPeriod', 'simpleFirstPeriod', 'moneyMarket', 'bondEquivalent'));

INSERT INTO tblCodeValues (pkCodeList, pkCode, pkLanguage, fldLabel) VALUES
    ('yieldMethod', 'simpleFirstPeriod', 'en', 'Compounded, simple interest until the next coupon date (auctions of the US Treasury)');

-- 31 CFR 356, appendix B
UPDATE tblConventionRules r
JOIN tblConventions c ON c.pkConventionID = r.pkfkConventionID
SET r.fldAuctionYieldMethod = 'simpleFirstPeriod'
WHERE c.fldConventionCode = 'US_GOVT';

-- Last statement: any other version means that the upgrade was not completed.
UPDATE tblVersions SET fldMinorVersion = 3 WHERE pkSchemaName = 'static';
