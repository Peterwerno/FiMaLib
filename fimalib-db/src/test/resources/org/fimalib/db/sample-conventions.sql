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
