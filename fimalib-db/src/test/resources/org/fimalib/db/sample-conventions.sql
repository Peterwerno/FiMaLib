-- Invented bond that uses the tables of schema 1.1.0. Daycount and frequency are
-- left to the convention, the settlement days are its own.

INSERT INTO fimalib_static.tblInstruments (pkInstrumentID,fkInstrumentTypeID,fldDescription,fldOrigin,fldStatus) VALUES
    (70,21,'Wie US Treasury, aber T+4','local','active');
INSERT INTO fimalib_static.tblBonds (pkfkInstrumentID,pkfkDataSourceID,fkIssuerID,fkCurrencyID,fldMaturityDate,fldQuotation,fldSettlementDays,fkConventionID)
SELECT 70,4,10,2,'2030-02-15','cleanPercent',4,pkConventionID FROM fimalib_static.tblConventions WHERE fldConventionCode = 'US_GOVT';
INSERT INTO fimalib_static.tblLegs (pkfkInstrumentID,pkfkDataSourceID,pkLegNumber,fldDirection,fkCurrencyID,fldNotional,fldInterestStart,fldEndDate,fldBusinessDayRule,fldAdjustInterest,fldEndOfMonth) VALUES
    (70,4,1,1,2,100,'2020-02-15','2030-02-15','following',0,0);
INSERT INTO fimalib_static.tblLegPeriods (pkfkInstrumentID,pkfkDataSourceID,pkfkLegNumber,pkStartDate,fldRateKind,fldRate) VALUES
    (70,4,1,'2020-02-15','fixed',0.04);

-- Long last coupon
INSERT INTO fimalib_static.tblInstruments (pkInstrumentID,fkInstrumentTypeID,fldDescription,fldOrigin,fldStatus) VALUES
    (71,21,'Langer letzter Kupon','local','active');
INSERT INTO fimalib_static.tblBonds (pkfkInstrumentID,pkfkDataSourceID,fkIssuerID,fkCurrencyID,fldMaturityDate,fldQuotation,fkConventionID)
SELECT 71,4,10,2,'2030-04-15','cleanPercent',pkConventionID FROM fimalib_static.tblConventions WHERE fldConventionCode = 'DE_GOVT';
INSERT INTO fimalib_static.tblLegs (pkfkInstrumentID,pkfkDataSourceID,pkLegNumber,fldDirection,fkCurrencyID,fldNotional,fldInterestStart,fldLastRegularPayment,fldEndDate,fldBusinessDayRule,fldAdjustInterest,fldEndOfMonth) VALUES
    (71,4,1,1,2,100,'2025-02-15','2029-02-15','2030-04-15','following',0,0);
INSERT INTO fimalib_static.tblLegPeriods (pkfkInstrumentID,pkfkDataSourceID,pkfkLegNumber,pkStartDate,fldRateKind,fldRate) VALUES
    (71,4,1,'2025-02-15','fixed',0.03);

-- Business days in Brazil
INSERT INTO fimalib_static.tblInstruments (pkInstrumentID,fkInstrumentTypeID,fldDescription,fldOrigin,fldStatus) VALUES
    (72,21,'Zinstage Bus/252','local','active');
INSERT INTO fimalib_static.tblBonds (pkfkInstrumentID,pkfkDataSourceID,fkIssuerID,fkCurrencyID,fldMaturityDate,fldQuotation) VALUES
    (72,4,10,2,'2014-01-01','cleanPercent');
INSERT INTO fimalib_static.tblLegs (pkfkInstrumentID,pkfkDataSourceID,pkLegNumber,fldDirection,fkCurrencyID,fldNotional,fldInterestStart,fldEndDate,fldFrequency,fldDaycount,fldBusinessDayRule,fldAdjustInterest,fldEndOfMonth,fkPaymentCalendarID)
SELECT 72,4,1,1,2,100,'2008-01-01','2014-01-01',2,'BUS_252','following',0,0,pkCalendarID FROM fimalib_static.tblCalendars WHERE fldCalendarCode = 'BR_ANBIMA';
INSERT INTO fimalib_static.tblLegPeriods (pkfkInstrumentID,pkfkDataSourceID,pkfkLegNumber,pkStartDate,fldRateKind,fldRate) VALUES
    (72,4,1,'2008-01-01','fixed',0.10);
