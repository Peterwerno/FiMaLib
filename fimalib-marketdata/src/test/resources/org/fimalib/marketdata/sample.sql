-- Invented data for MarketDataTest. No real sources or licences.

INSERT INTO fimalib_static.tblInstruments (pkInstrumentID,fkInstrumentTypeID,fldDescription,fldOrigin,fldStatus) VALUES
    (1,2,'Germany','local','active'),
    (2,11,'Euro','local','active'),
    (3,3,'Issuer','local','active'),
    (4,12,'Overnight rate','local','active'),
    (10,21,'Bond 2035','local','active'),
    (11,21,'Bill 2027','local','active'),
    (12,21,'Callable','local','active'),
    (13,21,'Two descriptions','local','active'),
    (14,21,'Vendor only','local','active'),
    (15,21,'Two descriptions','local','active');
INSERT INTO fimalib_static.tblCountries (pkfkInstrumentID,fldISOCode) VALUES (1,'DE');
INSERT INTO fimalib_static.tblCurrencies (pkfkInstrumentID,fldISOCode,fldDecimals,fldSubunits) VALUES (2,'EUR',2,100);
INSERT INTO fimalib_static.tblDataSources (pkDataSourceID,fldSourceName,fldSourceKind,fldActive) VALUES
    (1,'Public','public',1),
    (2,'Vendor','licensed',1),
    (3,'Expired','licensed',1),
    (4,'Display only','licensed',1);
INSERT INTO fimalib_static.tblSourcePriorities (pkDataDomain,pkfkDataSourceID,pkStartDate,fldEndDate,fldRank) VALUES
    ('static',1,'2026-01-01','2026-12-22',1),
    ('static',2,'2026-01-01','2026-12-22',2),
    ('static',2,'2026-12-23',NULL,1);
INSERT INTO fimalib_static.tblLegalEntities (pkfkInstrumentID,pkfkDataSourceID,fldEntityKind,fkCountryID) VALUES (3,1,'government',1);
INSERT INTO fimalib_static.tblLicences (pkLicenceID,fldLicenceName,fldStartDate,fldEndDate,fldAllGroups,fldDerivedRule,fldEndAction) VALUES
    (1,'Public','2020-01-01',NULL,1,'free','block'),
    (2,'Vendor','2020-01-01',NULL,0,'internal','block'),
    (3,'Expired','2020-01-01','2020-12-31',1,'internal','block'),
    (4,'Display only','2020-01-01',NULL,1,'internal','block');
INSERT INTO fimalib_static.tblLicenceSources (pkfkLicenceID,pkfkDataSourceID) VALUES (1,1),(2,2),(3,3),(4,4);
INSERT INTO fimalib_static.tblLicenceUsages (pkfkLicenceID,pkUsage) VALUES
    (1,'display'),(1,'calculate'),(2,'display'),(2,'calculate'),(3,'display'),(3,'calculate'),(4,'display');
INSERT INTO fimalib_user.tblUsers (pkUserID,fldUserKind,fldCreated,fldDeleted) VALUES
    (1,'person','2026-01-01',NULL),
    (2,'person','2026-01-01',NULL),
    (3,'person','2026-01-01','2026-06-01');
INSERT INTO fimalib_user.tblGroups (pkGroupID,fldGroupName) VALUES (1,'Trading');
INSERT INTO fimalib_user.tblUserGroups (pkfkUserID,pkfkGroupID) VALUES (1,1);
INSERT INTO fimalib_static.tblLicenceGroups (pkfkLicenceID,pkGroupID) VALUES (2,1);

INSERT INTO fimalib_static.tblInstrumentCodeTypes (pkInstrumentCodeTypeID,fldInstrumentCodeTypeName,fkDataSourceID) VALUES (1,'Code',1);
INSERT INTO fimalib_static.tblInstrumentCodes (fkInstrumentID,fkInstrumentCodeTypeID,fldCode,fldStartDate,fldEndDate) VALUES
    (10,1,'B10',NULL,NULL),
    (11,1,'MOVED','2020-01-01','2026-06-30'),
    (13,1,'MOVED','2026-07-01',NULL);

INSERT INTO fimalib_static.tblBonds (pkfkInstrumentID,pkfkDataSourceID,fkIssuerID,fkCurrencyID,fldMaturityDate,fldQuotation,fkConventionID)
SELECT i.pkInstrumentID, s.pkDataSourceID, 3, 2, NULL, 'cleanPercent', c.pkConventionID
FROM fimalib_static.tblInstruments i JOIN fimalib_static.tblDataSources s JOIN fimalib_static.tblConventions c
WHERE c.fldConventionCode = if(i.pkInstrumentID = 11, 'DE_BILL', 'DE_GOVT')
  AND (i.pkInstrumentID, s.pkDataSourceID) IN ((10,1),(11,1),(12,1),(13,1),(13,2),(14,2));
INSERT INTO fimalib_static.tblLegs (pkfkInstrumentID,pkfkDataSourceID,pkLegNumber,fldDirection,fkCurrencyID,fldNotional,fldInterestStart,fldEndDate,fldFrequency,fldDaycount,fldBusinessDayRule,fldAdjustInterest,fldEndOfMonth) VALUES
    (10,1,1,1,2,100,'2025-02-15','2035-02-15',1,'ACT_ACT_ICMA','following',0,0),
    (11,1,1,1,2,100,'2026-03-18','2027-03-17',0,'ACT_360','following',0,0),
    (12,1,1,1,2,100,'2025-02-15','2035-02-15',1,'ACT_ACT_ICMA','following',0,0),
    (13,1,1,1,2,100,'2025-02-15','2030-02-15',1,'ACT_ACT_ICMA','following',0,0),
    (13,2,1,1,2,100,'2025-02-15','2030-02-15',1,'ACT_ACT_ICMA','following',0,0),
    (14,2,1,1,2,100,'2025-02-15','2031-02-15',1,'ACT_ACT_ICMA','following',0,0);
INSERT INTO fimalib_static.tblLegPeriods (pkfkInstrumentID,pkfkDataSourceID,pkfkLegNumber,pkStartDate,fldRateKind,fldRate) VALUES
    (10,1,1,'2025-02-15','fixed',0.025),
    (11,1,1,'2026-03-18','zero',NULL),
    (12,1,1,'2025-02-15','fixed',0.025),
    (13,1,1,'2025-02-15','fixed',0.01),
    (13,2,1,'2025-02-15','fixed',0.02),
    (14,2,1,'2025-02-15','fixed',0.03);
INSERT INTO fimalib_static.tblExerciseRights (fkInstrumentID,fkDataSourceID,fldKind,fldHolder,fldStyle,fldFirstDate,fldPrice) VALUES
    (12,1,'call','issuer','european','2030-02-15',100);

INSERT INTO fimalib_static.tblSnapTimes (pkSnapTimeID,fldSnapCode,fldSnapName,fldLocalTime,fldTimeZone) VALUES
    (1,'COB_EU','COB Europe','17:30','Europe/Berlin'),
    (2,'COB_US','COB US','17:00','America/New_York');
INSERT INTO fimalib_data.tblSeries (pkSeriesID,fkInstrumentID,fldSeriesName,fkDataSourceID,fldPriceType,fldQuotation,fkSnapTimeID,fldMeasure,fldFrequency,fldUnit) VALUES
    (1,10,'Public Europe',1,'reference','cleanPercent',1,'close','daily','percentOfNominal'),
    (2,10,'Public US',1,'reference','cleanPercent',2,'close','daily','percentOfNominal'),
    (3,10,'Vendor',2,'mid','cleanPercent',1,'close','daily','percentOfNominal'),
    (4,10,'Expired',3,'mid','cleanPercent',1,'close','daily','percentOfNominal'),
    (5,10,'Display only',4,'bid','cleanPercent',1,'close','daily','percentOfNominal'),
    (6,10,'Dirty',1,'reference','dirtyPercent',1,'close','daily','percentOfNominal'),
    (7,10,'Yield',1,'reference','yield',1,'yield','daily','rate'),
    (8,4,'Fixing',1,NULL,NULL,NULL,'fixing','daily','rate'),
    (9,14,'Vendor only',2,'mid','cleanPercent',1,'close','daily','percentOfNominal');
-- Series 1: corrected on 21 December, corrected after the review on the 22nd, withdrawn on the 23rd
INSERT INTO fimalib_data.tblSeriesValues (pkSeriesID,pkValueDate,pkVersion,fldValue,fldRecorded,fldStatus,fkRunID) VALUES
    (1,'2026-12-18',1,94.0,'2026-12-18 18:00','final',1),
    (1,'2026-12-21',1,95.0,'2026-12-21 18:00','final',1),
    (1,'2026-12-21',2,95.5,'2026-12-22 09:00','final',1),
    (1,'2026-12-22',1,96.0,'2026-12-22 18:00','final',1),
    (1,'2026-12-22',2,96.5,'2026-12-24 09:00','final',1),
    (1,'2026-12-23',1,97.0,'2026-12-23 18:00','final',1),
    (1,'2026-12-23',2,NULL,'2026-12-24 09:00','withdrawn',1),
    (2,'2026-12-21',1,95.1,'2026-12-21 23:00','final',1),
    (2,'2026-12-23',1,97.1,'2026-12-23 23:00','final',1),
    (3,'2026-12-21',1,95.2,'2026-12-21 18:00','final',1),
    (4,'2026-12-21',1,95.3,'2026-12-21 18:00','final',1),
    (5,'2026-12-21',1,95.4,'2026-12-21 18:00','final',1),
    (6,'2026-12-21',1,97.6,'2026-12-21 18:00','final',1),
    (7,'2026-12-21',1,0.0315,'2026-12-21 18:00','final',1),
    (8,'2026-12-21',1,0.0193,'2026-12-21 18:00','final',1),
    (9,'2026-12-21',1,99.0,'2026-12-21 18:00','final',1);
INSERT INTO fimalib_static.tblQualityReviews (fldDataArea,fkSeriesID,fldFromDate,fldToDate,fldLevel,fldReviewed,fldReviewUserID) VALUES
    ('series',1,'2026-12-01','2026-12-23',3,'2026-12-23 20:00',2);
INSERT INTO fimalib_static.tblSeriesSelections (pkSelectionID,fldSelectionName,fldOwnerGroupID) VALUES
    (1,'House',NULL),
    (2,'Trading',1),
    (3,'Unclear',NULL);
INSERT INTO fimalib_static.tblSeriesSelectionRules (pkfkSelectionID,pkRank,fkDataSourceID,fkSnapTimeID,fldPriceType,fldMinQuality,fldMaxAgeDays) VALUES
    (1,1,2,1,NULL,2,NULL),
    (1,2,1,1,'reference',3,3),
    (2,1,2,NULL,NULL,2,NULL),
    (3,1,1,NULL,NULL,2,NULL);
