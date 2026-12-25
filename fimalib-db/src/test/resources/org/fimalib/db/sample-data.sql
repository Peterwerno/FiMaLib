-- Invented sample data for SchemaTest. No real prices, issuers or licences.

INSERT INTO fimalib_static.tblInstruments (pkInstrumentID,fkInstrumentTypeID,fldDescription,fldOrigin,fldStatus) VALUES
    (1,2,'Deutschland','public','active'),
    (2,11,'Euro','public','active'),
    (3,11,'Vereinsthaler','public','active'),
    (4,11,'Goldmark','public','active');
INSERT INTO fimalib_static.tblCountries (pkfkInstrumentID,fldISOCode) VALUES
    (1,'DE');
INSERT INTO fimalib_static.tblCurrencies (pkfkInstrumentID,fldISOCode,fldDecimals,fldSubunits) VALUES
    (2,'EUR',2,100);
INSERT INTO fimalib_static.tblCurrencies (pkfkInstrumentID,fldSubunits) VALUES
    (4,100);
INSERT INTO fimalib_static.tblCurrencies (pkfkInstrumentID,fldSubunits,fkSuccessorID,fldSuccessorRate) VALUES
    (3,30,4,3);
INSERT INTO fimalib_static.tblDataSources (pkDataSourceID,fldSourceName,fldSourceKind,fldActive) VALUES
    (1,'Amtlich','public',1),
    (2,'Vendor A','licensed',1),
    (3,'Vendor B','licensed',1),
    (4,'Eigen','own',1),
    (5,'FiMaLib berechnet','calculated',1),
    (6,'Berliner Börsen-Zeitung','public',1);
INSERT INTO fimalib_static.tblSourcePriorities (pkDataDomain,pkfkDataSourceID,pkStartDate,fldRank) VALUES
    ('static',4,'2020-01-01',1),
    ('static',2,'2020-01-01',2),
    ('static',1,'2020-01-01',3);
INSERT INTO fimalib_static.tblLicences (pkLicenceID,fldLicenceName,fldStartDate,fldAllGroups,fldDerivedRule,fldEndAction) VALUES
    (1,'offen','2020-01-01',1,'free','block');
INSERT INTO fimalib_static.tblLicences (pkLicenceID,fldLicenceName,fldStartDate,fldEndDate,fldAllGroups,fldDerivedRule,fldEndAction) VALUES
    (2,'A','2026-01-01','2027-12-31',0,'internal','delete'),
    (3,'B','2024-01-01','2025-12-31',0,'forbidden','block');
INSERT INTO fimalib_static.tblLicenceSources (pkfkLicenceID,pkfkDataSourceID) VALUES
    (1,1),
    (1,4),
    (1,6),
    (2,2),
    (3,3);
INSERT INTO fimalib_static.tblLicenceUsages (pkfkLicenceID,pkUsage) VALUES
    (1,'display'),
    (1,'calculate'),
    (1,'export'),
    (2,'display'),
    (2,'calculate'),
    (3,'display');
INSERT INTO fimalib_user.tblUsers (pkUserID,fldUserKind,fldCreated) VALUES
    (1,'person','2026-12-01 08:00:00'),
    (2,'person','2026-12-01 08:00:00');
INSERT INTO fimalib_user.tblGroups (pkGroupID,fldGroupName) VALUES
    (1,'Handel');
INSERT INTO fimalib_user.tblUserGroups (pkfkUserID,pkfkGroupID) VALUES
    (1,1);
INSERT INTO fimalib_static.tblLicenceGroups (pkfkLicenceID,pkGroupID) VALUES
    (2,1),
    (3,1);
INSERT INTO fimalib_static.tblProcedures (pkProcedureID,fldProcedureName,fldKind,fldPurpose) VALUES
    (1,'Import','import','import'),
    (2,'Tagespreis','script','price');
INSERT INTO fimalib_static.tblProcedureVersions (pkProcedureVersionID,fkProcedureID,fldVersion,fldChecksum) VALUES
    (1,1,1,'x'),
    (2,2,1,'x');
INSERT INTO fimalib_data.tblRuns (pkRunID,fkProcedureVersionID,fldUserID,fldStatus,fldSoftwareVersion,fldStarted) VALUES
    (1,1,1,'ok','2.0','2026-12-01 08:00:00'),
    (2,2,1,'ok','2.0','2026-12-01 08:00:00');
INSERT INTO fimalib_data.tblRunInputs (pkfkRunID,pkfkDataSourceID,pkObject,fldLowestQuality) VALUES
    (2,1,'',2),
    (2,2,'',2);
INSERT INTO fimalib_static.tblInstruments (pkInstrumentID,fkInstrumentTypeID,fldDescription,fldOrigin,fldStatus) VALUES
    (10,3,'Mutter AG','public','active'),
    (11,3,'Finance BV','public','active'),
    (20,12,'ESTR','public','active'),
    (21,12,'HVPI','public','active');
INSERT INTO fimalib_static.tblLegalEntities (pkfkInstrumentID,pkfkDataSourceID,fldEntityKind,fkCountryID) VALUES
    (10,1,'company',1),
    (11,1,'company',1);
INSERT INTO fimalib_static.tblReferenceRates (pkfkInstrumentID,fldRateKind,fldUnit) VALUES
    (20,'overnight','rate'),
    (21,'inflation','index');
INSERT INTO fimalib_static.tblInstrumentRelations (pkRelationID,fkFromInstrumentID,fkToInstrumentID,fldRelationType,fkDataSourceID) VALUES
    (1,11,10,'ultimateParent',1);
INSERT INTO fimalib_static.tblInstruments (pkInstrumentID,fkInstrumentTypeID,fldDescription,fldOrigin,fldStatus) VALUES
    (30,21,'Fest, dann variabel, kündbar','public','active'),
    (31,21,'Inflationsgebunden','public','active'),
    (32,23,'Zinsswap','public','active');
INSERT INTO fimalib_static.tblBonds (pkfkInstrumentID,pkfkDataSourceID,fkIssuerID,fkCurrencyID,fldMaturityDate,fldSeniority,fldQuotation) VALUES
    (30,1,11,2,'2035-03-01','senior','cleanPercent'),
    (30,4,11,2,'2035-03-15','subordinated','cleanPercent');
INSERT INTO fimalib_static.tblLegs (pkfkInstrumentID,pkfkDataSourceID,pkLegNumber,fldDirection,fkCurrencyID,fldNotional,fldInterestStart,fldEndDate,fldFrequency,fldDaycount,fldBusinessDayRule,fldAdjustInterest,fldEndOfMonth) VALUES
    (30,1,1,1,2,100,'2025-03-01','2035-03-01',1,'ACT_ACT_ICMA','following',0,0);
INSERT INTO fimalib_static.tblLegPeriods (pkfkInstrumentID,pkfkDataSourceID,pkfkLegNumber,pkStartDate,fldRateKind,fldRate) VALUES
    (30,1,1,'2025-03-01','fixed',0.03),
    (30,1,1,'2028-03-01','fixed',0.035);
INSERT INTO fimalib_static.tblLegPeriods (pkfkInstrumentID,pkfkDataSourceID,pkfkLegNumber,pkStartDate,fldRateKind,fkReferenceID,fldSpread,fldFloor,fldFixingMethod) VALUES
    (30,1,1,'2030-03-01','floating',20,0.0125,0,'compounded');
INSERT INTO fimalib_static.tblExerciseRights (pkRightID,fkInstrumentID,fkDataSourceID,fldKind,fldHolder,fldStyle,fldFirstDate,fldPrice,fldNoticeDays) VALUES
    (1,30,1,'call','issuer','european','2030-03-01',100,30);
INSERT INTO fimalib_static.tblLegNotionals (pkfkInstrumentID,pkfkDataSourceID,pkfkLegNumber,pkDate,fldKind,fldAmount,fldPrice,fldIndexed) VALUES
    (30,1,1,'2035-03-01','redemption',100,100,0);
INSERT INTO fimalib_static.tblBonds (pkfkInstrumentID,pkfkDataSourceID,fkIssuerID,fkCurrencyID,fldMaturityDate,fldSeniority,fldQuotation) VALUES
    (31,1,11,2,'2033-04-15','senior','cleanPercent');
INSERT INTO fimalib_static.tblLegs (pkfkInstrumentID,pkfkDataSourceID,pkLegNumber,fldDirection,fkCurrencyID,fldNotional,fldInterestStart,fldEndDate,fldFrequency,fldDaycount,fldBusinessDayRule,fldAdjustInterest,fldEndOfMonth) VALUES
    (31,1,1,1,2,100,'2023-04-15','2033-04-15',1,'ACT_ACT_ICMA','following',0,0);
INSERT INTO fimalib_static.tblLegPeriods (pkfkInstrumentID,pkfkDataSourceID,pkfkLegNumber,pkStartDate,fldRateKind,fldRate,fkReferenceID,fldIndexBase,fldIndexLag) VALUES
    (31,1,1,'2023-04-15','inflation',0.001,21,104.5,3);
INSERT INTO fimalib_static.tblLegNotionals (pkfkInstrumentID,pkfkDataSourceID,pkfkLegNumber,pkDate,fldKind,fldAmount,fldPrice,fldIndexed) VALUES
    (31,1,1,'2033-04-15','redemption',100,100,1);
INSERT INTO fimalib_static.tblLegs (pkfkInstrumentID,pkfkDataSourceID,pkLegNumber,fldDirection,fkCurrencyID,fldNotional,fldInterestStart,fldEndDate,fldFrequency,fldDaycount,fldBusinessDayRule,fldAdjustInterest,fldEndOfMonth) VALUES
    (32,4,1,-1,2,10000000.0,'2026-01-02','2031-01-02',1,'30E_360','following',0,0),
    (32,4,2,1,2,10000000.0,'2026-01-02','2031-01-02',1,'ACT_360','following',0,0);
INSERT INTO fimalib_static.tblLegPeriods (pkfkInstrumentID,pkfkDataSourceID,pkfkLegNumber,pkStartDate,fldRateKind,fldRate) VALUES
    (32,4,1,'2026-01-02','fixed',0.025);
INSERT INTO fimalib_static.tblLegPeriods (pkfkInstrumentID,pkfkDataSourceID,pkfkLegNumber,pkStartDate,fldRateKind,fkReferenceID,fldFixingMethod) VALUES
    (32,4,2,'2026-01-02','floating',20,'compounded');
INSERT INTO fimalib_static.tblIssuances (pkIssuanceID,fkInstrumentID,fkDataSourceID,fldKind,fldTradeDate,fldAmount) VALUES
    (1,30,1,'syndication','2025-03-01',500000000.0),
    (2,30,1,'tap','2026-02-01',250000000.0),
    (3,30,1,'buyback','2026-09-01',-100000000.0);
INSERT INTO fimalib_data.tblPriceObservations (pkTradeDate,fkInstrumentID,fldExternalID,fldVersion,fldStatus,fldValue,fldAmount,fldRecorded,fkRunID,fldPriceType,fldQuotation,fkCurrencyID,fkDataSourceID,pkObservationID) VALUES
    ('2026-12-21',30,'T1',1,'new',99.0,1000000.0,'2026-12-21 10:00',1,'trade','cleanPercent',2,1,'00000000-0000-0000-0000-000000000001'),
    ('2026-12-21',30,'T2',1,'new',98.0,3000000.0,'2026-12-21 11:00',1,'trade','cleanPercent',2,1,'00000000-0000-0000-0000-000000000002'),
    ('2026-12-21',30,'T2',2,'amended',99.5,3000000.0,'2026-12-22 09:00',1,'trade','cleanPercent',2,1,'00000000-0000-0000-0000-000000000003'),
    ('2026-12-21',30,'T3',1,'new',80.0,5000000.0,'2026-12-21 12:00',1,'trade','cleanPercent',2,1,'00000000-0000-0000-0000-000000000004'),
    ('2026-12-21',30,'T3',2,'cancelled',NULL,NULL,'2026-12-22 09:30',1,'trade','cleanPercent',2,1,'00000000-0000-0000-0000-000000000005');
INSERT INTO fimalib_data.tblPriceObservations (pkTradeDate,fkInstrumentID,fldExternalID,fldVersion,fldStatus,fldValue,fldAmount,fldRecorded,fkRunID,fldMissingReason,fldAmountRule,fldPriceType,fldQuotation,fkCurrencyID,fkDataSourceID,pkObservationID) VALUES
    ('2026-12-21',30,'T4',1,'new',NULL,NULL,'2026-12-21 13:00',1,'PNDG','omitted','trade','cleanPercent',2,1,'00000000-0000-0000-0000-000000000006');
INSERT INTO fimalib_data.tblPriceObservations (pkTradeDate,fkInstrumentID,fldExternalID,fldVersion,fldStatus,fldValue,fldAmount,fldRecorded,fkRunID,fldAmountRule,fldPriceType,fldQuotation,fkCurrencyID,fkDataSourceID,pkObservationID) VALUES
    ('2026-12-21',30,'T4',2,'amended',99.25,4000000.0,'2026-12-23 09:00',1,'exact','trade','cleanPercent',2,1,'00000000-0000-0000-0000-000000000007');
INSERT INTO fimalib_static.tblInstruments (pkInstrumentID,fkInstrumentTypeID,fldDescription,fldOrigin,fldStatus) VALUES
    (40,21,'Preußische Staatsanleihe','public','active');
INSERT INTO fimalib_static.tblDocuments (pkDocumentID,fkDataSourceID,fldDocumentKind,fldTitle) VALUES
    (1,6,'newspaper','Kurszettel');
INSERT INTO fimalib_data.tblPriceObservations (pkTradeDate,fkInstrumentID,fldExternalID,fldVersion,fldStatus,fldValue,fldAmount,fldRecorded,fkRunID,fldQuotation,fkCurrencyID,fkDataSourceID,fkDocumentID,fldPriceType,pkObservationID) VALUES
    ('1857-04-28',40,'x',1,'new',90.5,NULL,'2026-12-24',1,'percentOfNominal',3,6,1,'trade','00000000-0000-0000-0000-000000000008');
INSERT INTO fimalib_data.tblSeries (pkSeriesID,fkInstrumentID,fldSeriesName,fkDataSourceID,fldMeasure,fldFrequency,fldUnit) VALUES
    (1,20,'ESTR',1,'fixing','daily','rate');
INSERT INTO fimalib_data.tblSeriesValues (pkSeriesID,pkValueDate,pkVersion,fldValue,fldRecorded,fldStatus,fkRunID) VALUES
    (1,'2026-12-21',1,0.0193,'2026-12-22 07:00','final',1),
    (1,'2026-12-21',2,0.0191,'2026-12-22 09:00','final',1);
INSERT INTO fimalib_static.tblInstruments (pkInstrumentID,fkInstrumentTypeID,fldDescription,fldOrigin,fldStatus) VALUES
    (50,13,'Svensson','public','active');
INSERT INTO fimalib_static.tblCurves (pkfkInstrumentID,fldCurveKind,fldCompounding,fldDaycount,fldInterpolation,fldExtrapolation) VALUES
    (50,'zero','continuous','ACT_365','svensson','none');
INSERT INTO fimalib_data.tblCurveSnapshots (pkSnapshotID,fkCurveID,fldCurveDate,fkDataSourceID,fldVersion,fkRunID,fldRecorded) VALUES
    ('00000000-0000-0000-0000-000000000009',50,'2026-12-21',1,1,1,'2026-12-01 08:00:00');
INSERT INTO fimalib_data.tblCurveParameters (pkfkSnapshotID,pkParameter,fldValue) VALUES
    ('00000000-0000-0000-0000-000000000009','beta0',3.2),
    ('00000000-0000-0000-0000-000000000009','beta1',-1.2),
    ('00000000-0000-0000-0000-000000000009','beta2',-1.0),
    ('00000000-0000-0000-0000-000000000009','beta3',1.5),
    ('00000000-0000-0000-0000-000000000009','tau1',1.8),
    ('00000000-0000-0000-0000-000000000009','tau2',9);
INSERT INTO fimalib_raw.tblRawDeliveries (pkDeliveryID,fkDataSourceID,fkRunID,fldOrigin,fldFormat,fldChecksum,fldSize,fldReceived) VALUES
    ('00000000-0000-0000-0000-00000000000a',2,1,'kurse.csv','csv','abc',60,'2026-12-01 08:00:00');
INSERT INTO fimalib_raw.tblRawRecords (pkRawRecordID,fkDeliveryID,fldRecordNumber,fldContent) VALUES
    ('00000000-0000-0000-0000-00000000000b','00000000-0000-0000-0000-00000000000a',1,'S11;21.12.26;101,25'),
    ('00000000-0000-0000-0000-00000000000c','00000000-0000-0000-0000-00000000000a',2,'???;21.12.26;55,00');
INSERT INTO fimalib_raw.tblRawResults (pkfkRawRecordID,pkfkRunID,fldStatus) VALUES
    ('00000000-0000-0000-0000-00000000000b',1,'converted');
INSERT INTO fimalib_raw.tblRawResults (pkfkRawRecordID,pkfkRunID,fldStatus,fldMessage) VALUES
    ('00000000-0000-0000-0000-00000000000c',1,'failed','Kennung unbekannt');
INSERT INTO fimalib_data.tblSeries (pkSeriesID,fkInstrumentID,fldSeriesName,fkDataSourceID,fldPriceType,fldQuotation,fldMeasure,fldFrequency,fldUnit) VALUES
    (20,31,'A',2,'mid','cleanPercent','close','daily','percentOfNominal');
INSERT INTO fimalib_data.tblSeriesValues (pkSeriesID,pkValueDate,pkVersion,fldValue,fldRecorded,fldStatus,fkRunID,fkRawRecordID) VALUES
    (20,'2026-12-21',1,101.25,'2026-12-21 20:00','final',1,'00000000-0000-0000-0000-00000000000b');
INSERT INTO fimalib_static.tblSnapTimes (pkSnapTimeID,fldSnapCode,fldSnapName,fldLocalTime,fldTimeZone) VALUES
    (1,'COB_EU','COB_EU','17:30','Europe/Berlin'),
    (2,'COB_US','COB_US','17:00','America/New_York');
INSERT INTO fimalib_data.tblSeries (pkSeriesID,fkInstrumentID,fldSeriesName,fkDataSourceID,fldPriceType,fldQuotation,fkSnapTimeID,fldMeasure,fldFrequency,fldUnit) VALUES
    (10,30,'S10',4,'mid','cleanPercent',1,'close','daily','percentOfNominal');
INSERT INTO fimalib_data.tblSeriesValues (pkSeriesID,pkValueDate,pkVersion,fldValue,fldRecorded,fldStatus,fkRunID) VALUES
    (10,'2026-12-21',1,99.1,'2026-12-21 20:00','final',1);
INSERT INTO fimalib_data.tblSeries (pkSeriesID,fkInstrumentID,fldSeriesName,fkDataSourceID,fldPriceType,fldQuotation,fkSnapTimeID,fldMeasure,fldFrequency,fldUnit) VALUES
    (11,30,'S11',4,'mid','cleanPercent',2,'close','daily','percentOfNominal');
INSERT INTO fimalib_data.tblSeriesValues (pkSeriesID,pkValueDate,pkVersion,fldValue,fldRecorded,fldStatus,fkRunID) VALUES
    (11,'2026-12-21',1,99.4,'2026-12-21 20:00','final',1);
INSERT INTO fimalib_data.tblSeries (pkSeriesID,fkInstrumentID,fldSeriesName,fkDataSourceID,fldPriceType,fldQuotation,fkSnapTimeID,fldMeasure,fldFrequency,fldUnit) VALUES
    (12,30,'S12',1,'mid','cleanPercent',1,'close','daily','percentOfNominal');
INSERT INTO fimalib_data.tblSeriesValues (pkSeriesID,pkValueDate,pkVersion,fldValue,fldRecorded,fldStatus,fkRunID) VALUES
    (12,'2026-12-21',1,99.2,'2026-12-21 20:00','final',1);
INSERT INTO fimalib_data.tblSeries (pkSeriesID,fkInstrumentID,fldSeriesName,fkDataSourceID,fldPriceType,fldQuotation,fkSnapTimeID,fldMeasure,fldFrequency,fldUnit) VALUES
    (13,30,'S13',2,'mid','cleanPercent',1,'close','daily','percentOfNominal');
INSERT INTO fimalib_data.tblSeriesValues (pkSeriesID,pkValueDate,pkVersion,fldValue,fldRecorded,fldStatus,fkRunID) VALUES
    (13,'2026-12-21',1,99.3,'2026-12-21 20:00','final',1),
    (12,'2026-12-22',1,99.5,'2026-12-22 20:00','final',1),
    (12,'2026-12-22',2,99.6,'2026-12-24 09:00','final',1);
INSERT INTO fimalib_static.tblQualityReviews (pkReviewID,fldDataArea,fkSeriesID,fldFromDate,fldToDate,fldLevel,fldReviewed,fldReviewUserID) VALUES
    (1,'series',12,'2026-12-01','2026-12-22',3,'2026-12-23 12:00',2),
    (2,'series',10,'2026-12-01','2026-12-22',2,'2026-12-23 12:00',2);
INSERT INTO fimalib_static.tblSeriesSelections (pkSelectionID,fldSelectionName) VALUES
    (1,'Haus'),
    (2,'Nur Gold');
INSERT INTO fimalib_static.tblSeriesSelectionRules (pkfkSelectionID,pkRank,fkDataSourceID,fkSnapTimeID,fldMinQuality) VALUES
    (1,1,4,1,2);
INSERT INTO fimalib_static.tblSeriesSelectionRules (pkfkSelectionID,pkRank,fkDataSourceID,fldMinQuality) VALUES
    (1,2,1,2);
INSERT INTO fimalib_static.tblSeriesSelectionRules (pkfkSelectionID,pkRank,fkDataSourceID,fkSnapTimeID,fldMinQuality) VALUES
    (2,1,4,1,3);
INSERT INTO fimalib_static.tblSeriesSelectionRules (pkfkSelectionID,pkRank,fkDataSourceID,fldMinQuality) VALUES
    (2,2,1,3);
-- Bonds as the import wrote them with schema 1.0.0, with fixed settlement days
INSERT INTO fimalib_static.tblDataSources (pkDataSourceID,fldSourceName,fldSourceKind,fldActive) VALUES
    (7,'Bundesrepublik Deutschland - Finanzagentur GmbH','public',1),
    (8,'U.S. Treasury Fiscal Data','public',1);
INSERT INTO fimalib_static.tblInstruments (pkInstrumentID,fkInstrumentTypeID,fldDescription,fldOrigin,fldStatus) VALUES
    (60,21,'Bund 2.5% 2035-02-15','local','active'),
    (61,21,'Bubill 2027-03-17','local','active'),
    (62,21,'US Treasury Note 4% 2030-02-15','local','active'),
    (63,21,'Von Hand erfasst, T+5','local','active');
INSERT INTO fimalib_static.tblBonds (pkfkInstrumentID,pkfkDataSourceID,fkIssuerID,fkCurrencyID,fldMaturityDate,fldQuotation,fldSettlementDays) VALUES
    (60,7,10,2,'2035-02-15','cleanPercent',2),
    (61,7,10,2,'2027-03-17','cleanPercent',2),
    (62,8,10,2,'2030-02-15','cleanPercent',1),
    (63,7,10,2,'2030-02-15','cleanPercent',5);
INSERT INTO fimalib_static.tblLegs (pkfkInstrumentID,pkfkDataSourceID,pkLegNumber,fldDirection,fkCurrencyID,fldNotional,fldInterestStart,fldEndDate,fldFrequency,fldDaycount,fldBusinessDayRule,fldAdjustInterest,fldEndOfMonth) VALUES
    (60,7,1,1,2,100,'2025-01-10','2035-02-15',1,'ACT_ACT_ICMA','following',0,0),
    (61,7,1,1,2,100,'2026-03-18','2027-03-17',0,'ACT_360','following',0,0),
    (62,8,1,1,2,100,'2020-02-15','2030-02-15',2,'ACT_ACT_ICMA','following',0,0),
    (63,7,1,1,2,100,'2020-02-15','2030-02-15',1,'ACT_ACT_ICMA','following',0,0);
INSERT INTO fimalib_static.tblLegPeriods (pkfkInstrumentID,pkfkDataSourceID,pkfkLegNumber,pkStartDate,fldRateKind,fldRate) VALUES
    (60,7,1,'2025-01-10','fixed',0.025),
    (61,7,1,'2026-03-18','zero',NULL),
    (62,8,1,'2020-02-15','fixed',0.04),
    (63,7,1,'2020-02-15','fixed',0.01);
