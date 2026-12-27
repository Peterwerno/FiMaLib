-- FiMaLib database schema 1.16.0: upgrade from 1.15.0 (static 1.15.0 to 1.16.0).
--
-- States and borders over time: places with the country they belonged to, seats
-- of companies, former countries such as the German Reich, and nationalisations.
-- Run roles-1.16.0.sql afterwards, there are new tables. Fails without changing
-- anything if the installed version is not 1.15.0.

USE fimalib_static;

-- Fails with "Duplicate entry 'static'" if the version is not 1.15.
INSERT INTO tblVersions
SELECT * FROM tblVersions WHERE pkSchemaName = 'static' AND (fldMajorVersion <> 1 OR fldMinorVersion <> 15);

ALTER TABLE tblCountries
    MODIFY fldCountryCode VARCHAR(32) COLLATE utf8mb4_bin NULL COMMENT 'ISO code, else XK, four letters of ISO 3166-3 for historical countries, SNAT, or a longer code of FiMaLib for countries before ISO 3166 such as GERMAN_REICH',
    MODIFY fkSuccessorID BIGINT NULL COMMENT 'empty if there are several, all are in tblCountrySuccessors';

ALTER TABLE tblInstrumentRelations
    MODIFY fldRelationType VARCHAR(32) COLLATE utf8mb4_bin NOT NULL COMMENT 'directParent, ultimateParent, guarantor, fundManager, tapOf, stripOf, convertsInto, sameAs. From the old to the new company: successor, assetsTo (only the assets, for example after an expropriation), refoundedAs';

ALTER TABLE tblInstrumentEvents
    DROP CONSTRAINT ckInstrumentEvents_EventType,
    ADD CONSTRAINT ckInstrumentEvents_EventType CHECK (fldEventType IN ('called', 'putExercised', 'defaulted', 'restructured', 'exchanged', 'dividend', 'split', 'capitalChange', 'accruedInterest', 'expropriated', 'nationalised'));

CREATE TABLE tblCountrySuccessors (
    pkfkCountryID BIGINT NOT NULL,
    pkfkSuccessorID BIGINT NOT NULL,
    fldKind VARCHAR(32) COLLATE utf8mb4_bin NOT NULL DEFAULT 'successor' COMMENT 'continued: the same state under another name or constitution, successor: a later country on a part of the territory',
    PRIMARY KEY (pkfkCountryID, pkfkSuccessorID),
    CONSTRAINT fkCountrySuccessors_CountryID FOREIGN KEY (pkfkCountryID) REFERENCES tblCountries (pkfkInstrumentID),
    CONSTRAINT fkCountrySuccessors_SuccessorID FOREIGN KEY (pkfkSuccessorID) REFERENCES tblCountries (pkfkInstrumentID),
    CONSTRAINT ckCountrySuccessors_Kind CHECK (fldKind IN ('successor', 'continued')),
    CONSTRAINT ckCountrySuccessors_Other CHECK (pkfkCountryID <> pkfkSuccessorID)
) COMMENT = 'Countries that followed a former country, usually several';

CREATE TABLE tblPlaces (
    pkfkInstrumentID BIGINT NOT NULL COMMENT 'other names of the place are in tblInstrumentNames',
    fldPlaceCode VARCHAR(32) COLLATE utf8mb4_bin NOT NULL,
    PRIMARY KEY (pkfkInstrumentID),
    UNIQUE KEY uqPlaces_PlaceCode (fldPlaceCode),
    CONSTRAINT fkPlaces_InstrumentID FOREIGN KEY (pkfkInstrumentID) REFERENCES tblInstruments (pkInstrumentID)
) COMMENT = 'Cities and other places where companies have their seat';

CREATE TABLE tblPlaceCountries (
    pkfkPlaceID BIGINT NOT NULL,
    pkStartDate DATE NOT NULL COMMENT 'first day, 1000-01-01 = always',
    fldEndDate DATE NULL COMMENT 'last day, empty = until today',
    fkCountryID BIGINT NOT NULL COMMENT 'country that actually governed the place',
    fldStatus VARCHAR(32) COLLATE utf8mb4_bin NOT NULL DEFAULT 'regular' COMMENT 'regular, occupied, disputed, laterTerritory = the country did not exist yet, the place was in its later territory',
    fldEvidence TEXT NULL COMMENT 'treaty, law or source',
    PRIMARY KEY (pkfkPlaceID, pkStartDate),
    CONSTRAINT fkPlaceCountries_PlaceID FOREIGN KEY (pkfkPlaceID) REFERENCES tblPlaces (pkfkInstrumentID),
    CONSTRAINT fkPlaceCountries_CountryID FOREIGN KEY (fkCountryID) REFERENCES tblCountries (pkfkInstrumentID),
    CONSTRAINT ckPlaceCountries_Status CHECK (fldStatus IN ('regular', 'occupied', 'disputed', 'laterTerritory')),
    CONSTRAINT ckPlaceCountries_Period CHECK (fldEndDate >= pkStartDate)
) COMMENT = 'Country of a place over time. A gap means that it is not recorded';

CREATE TABLE tblEntitySeats (
    pkfkEntityID BIGINT NOT NULL COMMENT 'a row of tblLegalEntities',
    pkfkDataSourceID BIGINT NOT NULL,
    pkSeatKind VARCHAR(32) COLLATE utf8mb4_bin NOT NULL DEFAULT 'main' COMMENT 'main, second',
    pkStartDate DATE NOT NULL COMMENT 'first day, 1000-01-01 = always or unknown',
    fldEndDate DATE NULL COMMENT 'last day, or the last day for which the source is valid, empty = until today',
    fkPlaceID BIGINT NOT NULL,
    fldBasis VARCHAR(32) COLLATE utf8mb4_bin NOT NULL DEFAULT 'stated' COMMENT 'stated by the source, or derived from the name of the company',
    fkRawRecordID UUID NULL COMMENT 'raw record this row was made from',
    PRIMARY KEY (pkfkEntityID, pkfkDataSourceID, pkSeatKind, pkStartDate),
    CONSTRAINT fkEntitySeats_Entity FOREIGN KEY (pkfkEntityID, pkfkDataSourceID) REFERENCES tblLegalEntities (pkfkInstrumentID, pkfkDataSourceID),
    CONSTRAINT fkEntitySeats_PlaceID FOREIGN KEY (fkPlaceID) REFERENCES tblPlaces (pkfkInstrumentID),
    CONSTRAINT fkEntitySeats_RawRecordID FOREIGN KEY (fkRawRecordID) REFERENCES fimalib_raw.tblRawRecords (pkRawRecordID),
    CONSTRAINT ckEntitySeats_SeatKind CHECK (pkSeatKind IN ('main', 'second')),
    CONSTRAINT ckEntitySeats_Basis CHECK (fldBasis IN ('stated', 'name')),
    CONSTRAINT ckEntitySeats_Period CHECK (fldEndDate >= pkStartDate)
) COMMENT = 'Seats of companies and governments with validity';

CREATE SQL SECURITY INVOKER VIEW vwEntityCountries AS
SELECT s.pkfkEntityID AS fkEntityID, s.pkfkDataSourceID AS fkDataSourceID, s.pkSeatKind AS fldSeatKind,
    s.fkPlaceID, p.fkCountryID, p.fldStatus, s.fldBasis,
    greatest(s.pkStartDate, p.pkStartDate) AS fldStartDate,
    nullif(least(ifnull(s.fldEndDate, '9999-12-31'), ifnull(p.fldEndDate, '9999-12-31')), '9999-12-31') AS fldEndDate
FROM tblEntitySeats s
JOIN tblPlaceCountries p ON p.pkfkPlaceID = s.fkPlaceID
    AND p.pkStartDate <= ifnull(s.fldEndDate, '9999-12-31')
    AND s.pkStartDate <= ifnull(p.fldEndDate, '9999-12-31');

INSERT INTO tblInstrumentTypes (pkInstrumentTypeID, fkParentInstrumentTypeID, fldInstrumentTypeName, fldFamily, fldTableName, fldSinceVersion) VALUES
    (5, 1, 'Place', 'party', 'tblPlaces', '1.16.0');

-- Former countries that ISO 3166 does not know. The UUIDs are derived from the
-- codes like those of the other countries. Before 1871, German places belong to
-- GERMAN_REICH with the status laterTerritory. The single states are issuers.

CREATE TEMPORARY TABLE tmpCountries (
    uuid UUID NOT NULL,
    code VARCHAR(32) COLLATE utf8mb4_bin NOT NULL PRIMARY KEY,
    name VARCHAR(256) NOT NULL,
    existsFrom DATE NULL,
    existsTo DATE NOT NULL
);

INSERT INTO tmpCountries (uuid, code, name, existsFrom, existsTo) VALUES
    ('d598f344-2c81-37e5-a54c-5ea800b4cfe4', 'GERMAN_REICH', 'German Reich', '1871-01-01', '1945-06-04'),
    ('0e55da8d-3d17-361d-a07b-21d6d3ae7e39', 'GERMANY_WEST_ZONES', 'Germany, western occupation zones', '1945-06-05', '1949-05-23'),
    ('2065007b-6944-382f-8b1d-d38b8a325504', 'GERMANY_SOVIET_ZONE', 'Germany, Soviet occupation zone', '1945-06-05', '1949-10-06'),
    ('db112e5d-87ea-3a66-a53c-60ca493a7b6c', 'AUSTRIA_HUNGARY', 'Austria-Hungary, until 1867 Austrian Empire', '1804-08-11', '1918-11-11'),
    ('c26770e5-844f-3324-b888-216f840a9c4d', 'RUSSIAN_EMPIRE', 'Russian Empire', '1721-11-02', '1917-09-13'),
    ('95c1c2d6-3e7c-3615-9ee6-8c59b88678cd', 'MOLDAVIA', 'Principality of Moldavia', NULL, '1862-02-04'),
    ('bc942f3d-f80c-3db8-94ae-4f9023fccaf4', 'DANZIG', 'Free City of Danzig', '1920-11-15', '1939-08-31');

INSERT INTO tblInstruments (fldUUID, fkInstrumentTypeID, fldDescription, fldOrigin, fldStatus)
SELECT uuid, 2, name, 'local', 'active' FROM tmpCountries ORDER BY code;

INSERT INTO tblCountries (pkfkInstrumentID, fldCountryCode, fldExistsFrom, fldExistsTo)
SELECT i.pkInstrumentID, t.code, t.existsFrom, t.existsTo FROM tmpCountries t JOIN tblInstruments i ON i.fldUUID = t.uuid;

INSERT INTO tblCountryGroupMembers (pkfkGroupID, pkfkCountryID, pkStartDate)
SELECT g.pkfkInstrumentID, c.pkfkInstrumentID, '1000-01-01' FROM tmpCountries t
JOIN tblCountries c ON c.fldCountryCode = t.code
JOIN tblCountryGroups g ON g.fldGroupCode = 'EUROPE';

DROP TEMPORARY TABLE tmpCountries;

UPDATE tblCountries SET fldExistsFrom = '1949-05-24' WHERE fldCountryCode = 'DE';

-- Successors. The lists have the main ones, small ceded territories are missing.

INSERT INTO tblCountrySuccessors (pkfkCountryID, pkfkSuccessorID)
SELECT pkfkInstrumentID, fkSuccessorID FROM tblCountries WHERE fkSuccessorID IS NOT NULL;

CREATE TEMPORARY TABLE tmpSuccessors (
    code VARCHAR(32) COLLATE utf8mb4_bin NOT NULL PRIMARY KEY,
    successors TEXT COLLATE utf8mb4_bin NOT NULL
);

INSERT INTO tmpSuccessors (code, successors) VALUES
    ('ANHH', 'BQ,CW,SX'),
    ('AUSTRIA_HUNGARY', 'AT,CSHH,HU,IT,PL,RO,YUCS'),
    ('CSHH', 'CZ,SK'),
    ('DANZIG', 'PL'),
    ('GERMAN_REICH', 'DE,GERMANY_SOVIET_ZONE,GERMANY_WEST_ZONES,PL,SUHH'),
    ('GERMANY_SOVIET_ZONE', 'DDDE'),
    ('GERMANY_WEST_ZONES', 'DE'),
    ('MOLDAVIA', 'RO'),
    ('RUSSIAN_EMPIRE', 'EE,FI,LT,LV,PL,SUHH'),
    ('SUHH', 'AM,AZ,BY,EE,GE,KG,KZ,LT,LV,MD,TJ,TM,UA,UZ'),
    ('YUCS', 'BA,HR,MK,SI');

INSERT INTO tblCountrySuccessors (pkfkCountryID, pkfkSuccessorID)
SELECT c.pkfkInstrumentID, s.pkfkInstrumentID FROM tmpSuccessors t
JOIN tblCountries c ON c.fldCountryCode = t.code
JOIN tblCountries s ON find_in_set(s.fldCountryCode, t.successors) > 0;

DROP TEMPORARY TABLE tmpSuccessors;

UPDATE tblCountrySuccessors x
JOIN tblCountries c ON c.pkfkInstrumentID = x.pkfkCountryID
JOIN tblCountries s ON s.pkfkInstrumentID = x.pkfkSuccessorID
SET x.fldKind = 'continued'
WHERE (c.fldCountryCode, s.fldCountryCode) IN (('GERMAN_REICH', 'DE'), ('SUHH', 'RU'), ('YUCS', 'CSXX'), ('CSXX', 'RS'));

UPDATE tblCountries c
JOIN (SELECT pkfkCountryID, min(pkfkSuccessorID) AS successor FROM tblCountrySuccessors
    GROUP BY pkfkCountryID HAVING count(*) = 1) x ON x.pkfkCountryID = c.pkfkInstrumentID
SET c.fkSuccessorID = x.successor
WHERE c.fkSuccessorID IS NULL;

-- Germany under all its names, to follow it through the whole time

INSERT INTO tblInstruments (fldUUID, fkInstrumentTypeID, fldDescription, fldOrigin, fldStatus) VALUES
    ('be3df8db-ec61-3832-a4db-a130afb5afb5', 4, 'Germany, continuous', 'local', 'active');

INSERT INTO tblCountryGroups (pkfkInstrumentID, fldGroupCode, fldGroupKind, fldDefinition)
SELECT pkInstrumentID, 'GERMANY', 'custom', 'German Reich with its later territory before 1871, occupation zones, GDR and Federal Republic'
FROM tblInstruments WHERE fldUUID = 'be3df8db-ec61-3832-a4db-a130afb5afb5';

INSERT INTO tblCountryGroupMembers (pkfkGroupID, pkfkCountryID, pkStartDate, fldEndDate)
SELECT g.pkfkInstrumentID, c.pkfkInstrumentID, if(c.fldCountryCode = 'GERMAN_REICH', '1000-01-01', c.fldExistsFrom), c.fldExistsTo
FROM tblCountryGroups g
JOIN tblCountries c ON c.fldCountryCode IN ('GERMAN_REICH', 'GERMANY_WEST_ZONES', 'GERMANY_SOVIET_ZONE', 'DDDE', 'DE')
WHERE g.fldGroupCode = 'GERMANY';

-- Last statement: any other version means that the upgrade was not completed.
UPDATE tblVersions SET fldMinorVersion = 16 WHERE pkSchemaName = 'static';
