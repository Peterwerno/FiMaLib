-- Data for MarketDataTest, needs schema 1.14.0. The index is that of the German inflation linked bonds,
-- terms and prices are invented: 942 pays 1% real until 2033, 943 matured in October 2026.

INSERT INTO fimalib_static.tblInstruments (pkInstrumentID,fkInstrumentTypeID,fldDescription,fldOrigin,fldStatus) VALUES
    (940,12,'Prices 2025 = 100','local','active'),
    (941,12,'Prices 2015 = 100','local','active'),
    (942,21,'Linker 2033','local','active'),
    (943,21,'Linker 2026','local','active');
INSERT INTO fimalib_static.tblReferenceRates (pkfkInstrumentID,fldRateKind,fkCurrencyID,fldUnit) VALUES (941,'inflation',2,'index');
INSERT INTO fimalib_static.tblReferenceRates (pkfkInstrumentID,fldRateKind,fkCurrencyID,fldUnit,fkFormerID) VALUES (940,'inflation',2,'index',941);
INSERT INTO fimalib_static.tblInstrumentCodes (fkInstrumentID,fkInstrumentCodeTypeID,fldCode) VALUES (942,1,'LINKER'),(943,1,'OLDLINKER');
INSERT INTO fimalib_static.tblBonds (pkfkInstrumentID,pkfkDataSourceID,fkIssuerID,fkCurrencyID,fldMaturityDate,fldQuotation,fkConventionID)
SELECT i.pkInstrumentID, 1, 3, 2, NULL, 'cleanPercent', c.pkConventionID
FROM fimalib_static.tblInstruments i JOIN fimalib_static.tblConventions c
WHERE i.pkInstrumentID IN (942, 943) AND c.fldConventionCode = 'DE_GOVT';
INSERT INTO fimalib_static.tblLegs (pkfkInstrumentID,pkfkDataSourceID,pkLegNumber,fldDirection,fkCurrencyID,fldNotional,fldInterestStart,fldEndDate,fldFrequency,fldDaycount,fldBusinessDayRule,fldAdjustInterest,fldEndOfMonth) VALUES
    (942,1,1,1,2,100,'2021-04-15','2033-04-15',1,'ACT_ACT_ICMA','following',0,0),
    (943,1,1,1,2,100,'2025-10-15','2026-10-15',1,'ACT_ACT_ICMA','following',0,0);
INSERT INTO fimalib_static.tblLegPeriods (pkfkInstrumentID,pkfkDataSourceID,pkfkLegNumber,pkStartDate,fldRateKind,fldRate,fkReferenceID,fldIndexBase,fldIndexLag) VALUES
    (942,1,1,'2021-04-15','inflation',0.01,940,81.551941578090,3),
    (943,1,1,'2025-10-15','inflation',0.01,940,105,3);
INSERT INTO fimalib_static.tblLegNotionals (pkfkInstrumentID,pkfkDataSourceID,pkfkLegNumber,pkDate,fldKind,fldAmount,fldPrice,fldIndexed,fldMinimumPrice) VALUES
    (942,1,1,'2033-04-15','redemption',100,100,1,100),
    (943,1,1,'2026-10-15','redemption',100,100,1,100);
INSERT INTO fimalib_data.tblSeries (pkSeriesID,fkInstrumentID,fldSeriesName,fkDataSourceID,fldPriceType,fldQuotation,fkSnapTimeID,fldMeasure,fldFrequency,fldUnit) VALUES
    (940,940,'Prices',2,'reference',NULL,NULL,'indexLevel','monthly','index'),
    (941,941,'Prices',2,'reference',NULL,NULL,'indexLevel','monthly','index'),
    (942,942,'Linker',1,'reference','cleanPercent',1,'close','daily','percentOfNominal');
INSERT INTO fimalib_data.tblSeriesValues (pkSeriesID,pkValueDate,pkVersion,fldValue,fldRecorded,fldStatus,fkRunID) VALUES
    (941,'2025-09-30',1,128.8,'2026-01-31','final',1),
    (941,'2025-10-31',1,129.07,'2026-01-31','final',1),
    (941,'2025-11-30',1,128.68,'2026-01-31','final',1),
    (941,'2025-12-31',1,128.89,'2026-01-31','final',1),
    (940,'2025-12-31',1,100.61,'2026-02-28','final',1),
    (940,'2026-01-31',1,100.01,'2026-02-28','final',1),
    (940,'2026-02-28',1,100.66,'2026-03-31','final',1),
    (940,'2026-03-31',1,101.96,'2026-04-30','final',1),
    (940,'2026-04-30',1,103.02,'2026-05-31','final',1),
    (940,'2026-05-31',1,103.1,'2026-06-30','final',1),
    (940,'2026-06-30',1,102.98,'2026-07-31','final',1),
    (940,'2026-07-31',1,103.21,'2026-08-31','final',1),
    (940,'2026-08-31',1,103.66,'2026-09-30','final',1),
    (940,'2026-09-30',1,104.29,'2026-10-31','final',1),
    (940,'2026-10-31',1,104.78,'2026-11-30','final',1),
    (940,'2026-11-30',1,104.09,'2026-12-17','final',1),
    (942,'2026-12-21',1,98.5,'2026-12-21 18:00','final',1);
