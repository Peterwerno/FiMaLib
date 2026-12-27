-- FiMaLib database schema 1.13.0: upgrade from 1.12.0 (static 1.12.0 to 1.13.0,
-- user 1.0.0 to 1.1.0).
--
-- Right to approve own data without a second person. No new tables, so there
-- are no new grants. Nobody gets the right by this script. Fails without
-- changing anything if the installed version is not 1.12.0.

USE fimalib_static;

-- Fails with "Duplicate entry 'static'" if the version is not 1.12.
INSERT INTO tblVersions
SELECT * FROM tblVersions WHERE pkSchemaName = 'static' AND (fldMajorVersion <> 1 OR fldMinorVersion <> 12);

ALTER TABLE tblQualityReviews
    ADD fldSoleDecision BOOLEAN NOT NULL DEFAULT 0
        COMMENT '1 = no second person: the reviewer provided the values, or it is unknown who did' AFTER fldReviewUserID;

ALTER TABLE fimalib_user.tblGroupRights
    DROP CONSTRAINT ckGroupRights_Action,
    ADD CONSTRAINT ckGroupRights_Action CHECK (fldAction IN ('read', 'write', 'confirm', 'confirmOwn', 'run', 'manage'));

UPDATE tblVersions SET fldMinorVersion = 1 WHERE pkSchemaName = 'user';
-- Last statement: any other version means that the upgrade was not completed.
UPDATE tblVersions SET fldMinorVersion = 13 WHERE pkSchemaName = 'static';
