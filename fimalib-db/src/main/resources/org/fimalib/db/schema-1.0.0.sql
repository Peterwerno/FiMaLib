-- FiMaLib database schema 1.0.0 for MariaDB 10.11 or later.
--
-- First stage: government bonds, prices, time series, curves, licences, data
-- quality, runs and users. ESG, portfolios and further products follow.
--
-- Creates four databases. Fails without changing anything if fimalib_raw exists.
--
-- Naming: tbl = table, pk = primary key, fk = reference, fld = field.
-- Rates are decimal numbers (0.05 = 5 %), bond prices are per 100 nominal.
-- Points in time are UTC, dates are local dates of the market.
--
-- Rules, see README.md:
-- * No ON DELETE or ON UPDATE actions, they would bypass the audit triggers.
-- * References to users and groups have no foreign key.
-- * Partitioned tables cannot have foreign keys. The import checks them.

CREATE DATABASE fimalib_raw CHARACTER SET utf8mb4 COLLATE utf8mb4_uca1400_ai_ci COMMENT 'bronze: raw data as delivered';
CREATE DATABASE fimalib_static CHARACTER SET utf8mb4 COLLATE utf8mb4_uca1400_ai_ci COMMENT 'silver and gold: static data';
CREATE DATABASE fimalib_data CHARACTER SET utf8mb4 COLLATE utf8mb4_uca1400_ai_ci COMMENT 'silver and gold: market data and runs';
CREATE DATABASE fimalib_user CHARACTER SET utf8mb4 COLLATE utf8mb4_uca1400_ai_ci COMMENT 'users and rights';

-- Tables refer to each other in both directions, the checks are back on at the end.
SET FOREIGN_KEY_CHECKS = 0;

-- Sources and licences

USE fimalib_static;

CREATE TABLE tblDataSources (
    pkDataSourceID BIGINT NOT NULL AUTO_INCREMENT,
    fldUUID UUID NOT NULL DEFAULT UUID() COMMENT 'global identifier for synchronisation',
    fldSourceName VARCHAR(256) NOT NULL,
    fkProviderID BIGINT NULL,
    fldSourceKind VARCHAR(32) COLLATE utf8mb4_bin NOT NULL,
    fldURL TEXT NULL,
    fldTermsURL TEXT NULL,
    fldTermsChecked DATE NULL,
    fldActive BOOLEAN NOT NULL,
    PRIMARY KEY (pkDataSourceID),
    UNIQUE KEY uqDataSources_UUID (fldUUID),
    CONSTRAINT fkDataSources_ProviderID FOREIGN KEY (fkProviderID) REFERENCES tblInstruments (pkInstrumentID),
    CONSTRAINT ckDataSources_SourceKind CHECK (fldSourceKind IN ('public', 'own', 'licensed', 'calculated'))
) COMMENT = 'Data sources: providers, own input, own calculations';

CREATE TABLE tblSourcePriorities (
    pkDataDomain VARCHAR(32) COLLATE utf8mb4_bin NOT NULL COMMENT 'static, price, rate, curve, rating, esg',
    pkfkDataSourceID BIGINT NOT NULL,
    pkStartDate DATE NOT NULL,
    fldEndDate DATE NULL,
    fldRank INT NOT NULL COMMENT '1 = first',
    PRIMARY KEY (pkDataDomain, pkfkDataSourceID, pkStartDate),
    CONSTRAINT fkSourcePriorities_DataSourceID FOREIGN KEY (pkfkDataSourceID) REFERENCES tblDataSources (pkDataSourceID),
    CONSTRAINT ckSourcePriorities_Period CHECK (fldEndDate >= pkStartDate)
) COMMENT = 'Ranking of the sources per data domain';

CREATE TABLE tblLicences (
    pkLicenceID BIGINT NOT NULL AUTO_INCREMENT,
    fldLicenceName VARCHAR(256) NOT NULL,
    fldContractNumber VARCHAR(256) NULL,
    fldStartDate DATE NOT NULL,
    fldEndDate DATE NULL,
    fldMaxUsers INT NULL,
    fldAllGroups BOOLEAN NOT NULL COMMENT 'valid for all users, otherwise only for tblLicenceGroups',
    fldDerivedRule VARCHAR(32) COLLATE utf8mb4_bin NOT NULL COMMENT 'rule for values derived from the data',
    fldAttribution TEXT NULL COMMENT 'prescribed credit line',
    fldEndAction VARCHAR(32) COLLATE utf8mb4_bin NOT NULL COMMENT 'what happens to the data when the licence ends',
    fldNotes TEXT NULL,
    PRIMARY KEY (pkLicenceID),
    CONSTRAINT ckLicences_DerivedRule CHECK (fldDerivedRule IN ('free', 'internal', 'forbidden')),
    CONSTRAINT ckLicences_EndAction CHECK (fldEndAction IN ('block', 'delete')),
    CONSTRAINT ckLicences_Period CHECK (fldEndDate >= fldStartDate)
) COMMENT = 'Licence terms, also for public sources. A source without a valid licence is not accessible';

CREATE TABLE tblLicenceSources (
    pkfkLicenceID BIGINT NOT NULL,
    pkfkDataSourceID BIGINT NOT NULL,
    PRIMARY KEY (pkfkLicenceID, pkfkDataSourceID),
    CONSTRAINT fkLicenceSources_LicenceID FOREIGN KEY (pkfkLicenceID) REFERENCES tblLicences (pkLicenceID),
    CONSTRAINT fkLicenceSources_DataSourceID FOREIGN KEY (pkfkDataSourceID) REFERENCES tblDataSources (pkDataSourceID)
) COMMENT = 'Which licence covers which source';

CREATE TABLE tblLicenceUsages (
    pkfkLicenceID BIGINT NOT NULL,
    pkUsage VARCHAR(32) COLLATE utf8mb4_bin NOT NULL,
    PRIMARY KEY (pkfkLicenceID, pkUsage),
    CONSTRAINT fkLicenceUsages_LicenceID FOREIGN KEY (pkfkLicenceID) REFERENCES tblLicences (pkLicenceID),
    CONSTRAINT ckLicenceUsages_Usage CHECK (pkUsage IN ('display', 'calculate', 'export', 'redistribute', 'website'))
) COMMENT = 'Permitted usages. No row means forbidden';

CREATE TABLE tblLicenceGroups (
    pkfkLicenceID BIGINT NOT NULL,
    pkGroupID BIGINT NOT NULL COMMENT 'fimalib_user.tblGroups, no foreign key',
    PRIMARY KEY (pkfkLicenceID, pkGroupID),
    CONSTRAINT fkLicenceGroups_LicenceID FOREIGN KEY (pkfkLicenceID) REFERENCES tblLicences (pkLicenceID)
) COMMENT = 'User groups covered by a licence';

CREATE TABLE tblDocuments (
    pkDocumentID BIGINT NOT NULL AUTO_INCREMENT,
    fldUUID UUID NOT NULL DEFAULT UUID() COMMENT 'global identifier for synchronisation',
    fkDataSourceID BIGINT NOT NULL,
    fldDocumentKind VARCHAR(32) COLLATE utf8mb4_bin NOT NULL COMMENT 'prospectus, report, newspaper, website, law',
    fldTitle VARCHAR(256) NOT NULL,
    fldPublisher VARCHAR(256) NULL,
    fldPublicationDate DATE NULL,
    fldReference TEXT NULL,
    fldURL TEXT NULL,
    fldRetrieved DATETIME(6) NULL,
    fldChecksum VARCHAR(256) COLLATE utf8mb4_bin NULL,
    PRIMARY KEY (pkDocumentID),
    UNIQUE KEY uqDocuments_UUID (fldUUID),
    CONSTRAINT fkDocuments_DataSourceID FOREIGN KEY (fkDataSourceID) REFERENCES tblDataSources (pkDataSourceID)
) COMMENT = 'Evidence: prospectuses, reports, newspaper pages, web pages';

-- Raw data (bronze)

USE fimalib_raw;

CREATE TABLE tblRawDeliveries (
    pkDeliveryID UUID NOT NULL,
    fkDataSourceID BIGINT NOT NULL,
    fkRunID BIGINT NOT NULL,
    fldReceived DATETIME(6) NOT NULL COMMENT 'UTC',
    fldOrigin TEXT NOT NULL,
    fldFormat VARCHAR(32) COLLATE utf8mb4_bin NOT NULL COMMENT 'csv, xml, json, xlsx, pdf, text',
    fldEncoding VARCHAR(32) COLLATE utf8mb4_bin NULL,
    fldChecksum VARCHAR(256) COLLATE utf8mb4_bin NOT NULL COMMENT 'detects repeated deliveries',
    fldSize BIGINT NOT NULL COMMENT 'bytes',
    fldStorage TEXT NULL COMMENT 'location of the original file outside the database',
    PRIMARY KEY (pkDeliveryID),
    UNIQUE KEY uqRawDeliveries (fkDataSourceID, fldChecksum),
    CONSTRAINT fkRawDeliveries_DataSourceID FOREIGN KEY (fkDataSourceID) REFERENCES fimalib_static.tblDataSources (pkDataSourceID),
    CONSTRAINT fkRawDeliveries_RunID FOREIGN KEY (fkRunID) REFERENCES fimalib_data.tblRuns (pkRunID)
) COMMENT = 'Every delivery of a source, unchanged';

CREATE TABLE tblRawRecords (
    pkRawRecordID UUID NOT NULL,
    fkDeliveryID UUID NOT NULL,
    fldRecordNumber INT NOT NULL,
    fldSourceKey VARCHAR(256) COLLATE utf8mb4_bin NULL COMMENT 'key at the source, e.g. ISIN and date',
    fldContent LONGTEXT NOT NULL,
    PRIMARY KEY (pkRawRecordID),
    UNIQUE KEY uqRawRecords (fkDeliveryID, fldRecordNumber),
    CONSTRAINT fkRawRecords_DeliveryID FOREIGN KEY (fkDeliveryID) REFERENCES tblRawDeliveries (pkDeliveryID)
) COMMENT = 'Single records of a delivery, verbatim';

CREATE TABLE tblRawResults (
    pkfkRawRecordID UUID NOT NULL,
    pkfkRunID BIGINT NOT NULL,
    fldStatus VARCHAR(32) COLLATE utf8mb4_bin NOT NULL,
    fldMessage TEXT NULL COMMENT 'reason of a failure',
    PRIMARY KEY (pkfkRawRecordID, pkfkRunID),
    CONSTRAINT fkRawResults_RawRecordID FOREIGN KEY (pkfkRawRecordID) REFERENCES tblRawRecords (pkRawRecordID),
    CONSTRAINT fkRawResults_RunID FOREIGN KEY (pkfkRunID) REFERENCES fimalib_data.tblRuns (pkRunID),
    CONSTRAINT ckRawResults_Status CHECK (fldStatus IN ('converted', 'unchanged', 'skipped', 'failed'))
) COMMENT = 'Outcome of converting a raw record from bronze to silver';

-- Instruments and identifiers

USE fimalib_static;

CREATE TABLE tblInstrumentTypes (
    pkInstrumentTypeID BIGINT NOT NULL,
    fkParentInstrumentTypeID BIGINT NULL,
    fldInstrumentTypeName VARCHAR(256) NOT NULL,
    fldFamily VARCHAR(32) COLLATE utf8mb4_bin NOT NULL,
    fldTableName VARCHAR(256) NULL,
    fldClassName VARCHAR(256) COLLATE utf8mb4_bin NULL,
    fldSinceVersion VARCHAR(32) COLLATE utf8mb4_bin NOT NULL,
    PRIMARY KEY (pkInstrumentTypeID),
    CONSTRAINT fkInstrumentTypes_ParentInstrumentTypeID FOREIGN KEY (fkParentInstrumentTypeID) REFERENCES tblInstrumentTypes (pkInstrumentTypeID),
    CONSTRAINT ckInstrumentTypes_Family CHECK (fldFamily IN ('party', 'instrument', 'market', 'portfolio'))
) COMMENT = 'Type tree, shipped with FiMaLib';

CREATE TABLE tblInstruments (
    pkInstrumentID BIGINT NOT NULL AUTO_INCREMENT,
    fldUUID UUID NOT NULL DEFAULT UUID() COMMENT 'global identifier for synchronisation',
    fkInstrumentTypeID BIGINT NOT NULL,
    fldDescription VARCHAR(256) NOT NULL,
    fldOrigin VARCHAR(32) COLLATE utf8mb4_bin NOT NULL COMMENT 'public = synchronised, read only',
    fldStatus VARCHAR(32) COLLATE utf8mb4_bin NOT NULL,
    PRIMARY KEY (pkInstrumentID),
    UNIQUE KEY uqInstruments_UUID (fldUUID),
    CONSTRAINT fkInstruments_InstrumentTypeID FOREIGN KEY (fkInstrumentTypeID) REFERENCES tblInstrumentTypes (pkInstrumentTypeID),
    CONSTRAINT ckInstruments_Origin CHECK (fldOrigin IN ('public', 'local')),
    CONSTRAINT ckInstruments_Status CHECK (fldStatus IN ('active', 'matured', 'defaulted', 'withdrawn', 'merged'))
) COMMENT = 'Common base object of everything that data can refer to';

CREATE TABLE tblInstrumentNames (
    pkNameID BIGINT NOT NULL AUTO_INCREMENT,
    fkInstrumentID BIGINT NOT NULL,
    fkDataSourceID BIGINT NOT NULL,
    fldLanguage VARCHAR(32) COLLATE utf8mb4_bin NOT NULL,
    fldNameKind VARCHAR(32) COLLATE utf8mb4_bin NOT NULL COMMENT 'legal, short, former, translated',
    fldStartDate DATE NULL,
    fldEndDate DATE NULL,
    fldName VARCHAR(256) NOT NULL,
    PRIMARY KEY (pkNameID),
    CONSTRAINT fkInstrumentNames_InstrumentID FOREIGN KEY (fkInstrumentID) REFERENCES tblInstruments (pkInstrumentID),
    CONSTRAINT fkInstrumentNames_DataSourceID FOREIGN KEY (fkDataSourceID) REFERENCES tblDataSources (pkDataSourceID),
    CONSTRAINT ckInstrumentNames_Period CHECK (fldEndDate >= fldStartDate)
) COMMENT = 'Names by language and period, including former names';

CREATE TABLE tblInstrumentCodeTypes (
    pkInstrumentCodeTypeID BIGINT NOT NULL AUTO_INCREMENT,
    fldInstrumentCodeTypeName VARCHAR(256) NOT NULL,
    fldMinLength INT NULL,
    fldMaxLength INT NULL,
    fkDataSourceID BIGINT NOT NULL COMMENT 'decides on the licence of the identifiers',
    PRIMARY KEY (pkInstrumentCodeTypeID),
    CONSTRAINT fkInstrumentCodeTypes_DataSourceID FOREIGN KEY (fkDataSourceID) REFERENCES tblDataSources (pkDataSourceID)
) COMMENT = 'Kinds of identifiers: LEI, FIGI, ISIN, WKN, source keys';

CREATE TABLE tblInstrumentCodes (
    pkCodeID BIGINT NOT NULL AUTO_INCREMENT,
    fkInstrumentID BIGINT NOT NULL,
    fkInstrumentCodeTypeID BIGINT NOT NULL,
    fkVenueID BIGINT NULL COMMENT 'only if the code is specific to a venue',
    fldStartDate DATE NULL,
    fldEndDate DATE NULL,
    fldCode VARCHAR(256) COLLATE utf8mb4_bin NOT NULL,
    fldRank INT NULL COMMENT '1 = preferred',
    fkRawRecordID UUID NULL COMMENT 'raw record this row was made from',
    PRIMARY KEY (pkCodeID),
    INDEX ixInstrumentCodes_Code (fldCode, fkInstrumentCodeTypeID),
    CONSTRAINT fkInstrumentCodes_InstrumentID FOREIGN KEY (fkInstrumentID) REFERENCES tblInstruments (pkInstrumentID),
    CONSTRAINT fkInstrumentCodes_InstrumentCodeTypeID FOREIGN KEY (fkInstrumentCodeTypeID) REFERENCES tblInstrumentCodeTypes (pkInstrumentCodeTypeID),
    CONSTRAINT fkInstrumentCodes_VenueID FOREIGN KEY (fkVenueID) REFERENCES tblVenues (pkVenueID),
    CONSTRAINT fkInstrumentCodes_RawRecordID FOREIGN KEY (fkRawRecordID) REFERENCES fimalib_raw.tblRawRecords (pkRawRecordID),
    CONSTRAINT ckInstrumentCodes_Period CHECK (fldEndDate >= fldStartDate)
) COMMENT = 'Identifiers of an instrument with validity';

CREATE TABLE tblInstrumentRelations (
    pkRelationID BIGINT NOT NULL AUTO_INCREMENT,
    fkFromInstrumentID BIGINT NOT NULL,
    fkToInstrumentID BIGINT NOT NULL,
    fldRelationType VARCHAR(32) COLLATE utf8mb4_bin NOT NULL COMMENT 'directParent, ultimateParent, guarantor, fundManager, tapOf, stripOf, convertsInto, successor, sameAs',
    fkDataSourceID BIGINT NOT NULL,
    fldStartDate DATE NULL,
    fldEndDate DATE NULL,
    fldShare DECIMAL(30,12) NULL COMMENT '1 = 100 %',
    PRIMARY KEY (pkRelationID),
    CONSTRAINT fkInstrumentRelations_FromInstrumentID FOREIGN KEY (fkFromInstrumentID) REFERENCES tblInstruments (pkInstrumentID),
    CONSTRAINT fkInstrumentRelations_ToInstrumentID FOREIGN KEY (fkToInstrumentID) REFERENCES tblInstruments (pkInstrumentID),
    CONSTRAINT fkInstrumentRelations_DataSourceID FOREIGN KEY (fkDataSourceID) REFERENCES tblDataSources (pkDataSourceID),
    CONSTRAINT ckInstrumentRelations_Period CHECK (fldEndDate >= fldStartDate)
) COMMENT = 'Relations between two instruments with validity';

-- Legal entities, countries, currencies, venues

CREATE TABLE tblCountries (
    pkfkInstrumentID BIGINT NOT NULL,
    fldISOCode VARCHAR(32) COLLATE utf8mb4_bin NULL COMMENT 'ISO 3166, empty for historical countries',
    fldExistsFrom DATE NULL,
    fldExistsTo DATE NULL,
    fkSuccessorID BIGINT NULL,
    PRIMARY KEY (pkfkInstrumentID),
    CONSTRAINT fkCountries_InstrumentID FOREIGN KEY (pkfkInstrumentID) REFERENCES tblInstruments (pkInstrumentID),
    CONSTRAINT fkCountries_SuccessorID FOREIGN KEY (fkSuccessorID) REFERENCES tblCountries (pkfkInstrumentID)
) COMMENT = 'Countries, including historical ones';

CREATE TABLE tblCurrencies (
    pkfkInstrumentID BIGINT NOT NULL,
    fldISOCode VARCHAR(32) COLLATE utf8mb4_bin NULL COMMENT 'ISO 4217, empty for historical currencies',
    fldDecimals INT NULL,
    fldSubunits INT NULL COMMENT 'e.g. 100 cents, 30 Silbergroschen',
    fldValidFrom DATE NULL,
    fldValidTo DATE NULL,
    fkSuccessorID BIGINT NULL,
    fldSuccessorRate DECIMAL(30,12) NULL COMMENT 'units of the successor currency per unit of this currency',
    PRIMARY KEY (pkfkInstrumentID),
    CONSTRAINT fkCurrencies_InstrumentID FOREIGN KEY (pkfkInstrumentID) REFERENCES tblInstruments (pkInstrumentID),
    CONSTRAINT fkCurrencies_SuccessorID FOREIGN KEY (fkSuccessorID) REFERENCES tblCurrencies (pkfkInstrumentID)
) COMMENT = 'Currencies, including historical ones';

CREATE TABLE tblLegalEntities (
    pkfkInstrumentID BIGINT NOT NULL,
    pkfkDataSourceID BIGINT NOT NULL,
    fldEntityKind VARCHAR(32) COLLATE utf8mb4_bin NOT NULL COMMENT 'company, government, subnational, supranational, fund, person',
    fkCountryID BIGINT NULL,
    fkEconomicCountryID BIGINT NULL,
    fldLegalForm VARCHAR(256) NULL,
    fldCity VARCHAR(256) NULL,
    fldFounded DATE NULL,
    fldDissolved DATE NULL,
    fkRawRecordID UUID NULL COMMENT 'raw record this row was made from',
    PRIMARY KEY (pkfkInstrumentID, pkfkDataSourceID),
    CONSTRAINT fkLegalEntities_InstrumentID FOREIGN KEY (pkfkInstrumentID) REFERENCES tblInstruments (pkInstrumentID),
    CONSTRAINT fkLegalEntities_DataSourceID FOREIGN KEY (pkfkDataSourceID) REFERENCES tblDataSources (pkDataSourceID),
    CONSTRAINT fkLegalEntities_CountryID FOREIGN KEY (fkCountryID) REFERENCES tblCountries (pkfkInstrumentID),
    CONSTRAINT fkLegalEntities_EconomicCountryID FOREIGN KEY (fkEconomicCountryID) REFERENCES tblCountries (pkfkInstrumentID),
    CONSTRAINT fkLegalEntities_RawRecordID FOREIGN KEY (fkRawRecordID) REFERENCES fimalib_raw.tblRawRecords (pkRawRecordID)
) COMMENT = 'Issuers, guarantors, banks, providers, governments';

CREATE TABLE tblVenues (
    pkVenueID BIGINT NOT NULL AUTO_INCREMENT,
    fldMIC VARCHAR(32) COLLATE utf8mb4_bin NULL COMMENT 'ISO 10383',
    fldVenueName VARCHAR(256) NOT NULL,
    fldVenueKind VARCHAR(32) COLLATE utf8mb4_bin NOT NULL COMMENT 'exchange, otc, internaliser, publication',
    fkOperatorID BIGINT NULL,
    fkCountryID BIGINT NULL,
    PRIMARY KEY (pkVenueID),
    CONSTRAINT fkVenues_OperatorID FOREIGN KEY (fkOperatorID) REFERENCES tblInstruments (pkInstrumentID),
    CONSTRAINT fkVenues_CountryID FOREIGN KEY (fkCountryID) REFERENCES tblCountries (pkfkInstrumentID)
) COMMENT = 'Trading venues and publication arrangements';

-- Calendars and conventions

CREATE TABLE tblCalendars (
    pkCalendarID BIGINT NOT NULL AUTO_INCREMENT,
    fldUUID UUID NOT NULL DEFAULT UUID() COMMENT 'global identifier for synchronisation',
    fldCalendarCode VARCHAR(32) COLLATE utf8mb4_bin NOT NULL,
    fldCalendarName VARCHAR(256) NOT NULL,
    fkCountryID BIGINT NULL,
    fldWeekendDays VARCHAR(32) COLLATE utf8mb4_bin NOT NULL COMMENT '1 = Monday, e.g. 6,7',
    PRIMARY KEY (pkCalendarID),
    UNIQUE KEY uqCalendars_UUID (fldUUID),
    UNIQUE KEY uqCalendars_CalendarCode (fldCalendarCode),
    CONSTRAINT fkCalendars_CountryID FOREIGN KEY (fkCountryID) REFERENCES tblCountries (pkfkInstrumentID)
) COMMENT = 'Holiday calendars of countries, venues and payment systems';

CREATE TABLE tblHolidayRules (
    pkHolidayRuleID BIGINT NOT NULL AUTO_INCREMENT,
    fkCalendarID BIGINT NOT NULL,
    fldDescription VARCHAR(256) NOT NULL,
    fldRuleKind VARCHAR(32) COLLATE utf8mb4_bin NOT NULL COMMENT 'cron, dayOfWeek, easter, single',
    fldChronology VARCHAR(32) COLLATE utf8mb4_bin NOT NULL COMMENT 'gregorian, julian, islamic',
    fldYears VARCHAR(256) NULL,
    fldMonths VARCHAR(32) COLLATE utf8mb4_bin NULL,
    fldDaysOfMonth VARCHAR(32) COLLATE utf8mb4_bin NULL,
    fldWeekday INT NULL COMMENT '1 = Monday',
    fldCountInMonth INT NULL COMMENT 'negative counts from the end',
    fldOffset INT NULL,
    fldOffsetBusinessDays INT NULL,
    fldObservation VARCHAR(32) COLLATE utf8mb4_bin NOT NULL COMMENT 'none, forward, nearest, christmas',
    fldStartDate DATE NULL,
    fldEndDate DATE NULL,
    PRIMARY KEY (pkHolidayRuleID),
    CONSTRAINT fkHolidayRules_CalendarID FOREIGN KEY (fkCalendarID) REFERENCES tblCalendars (pkCalendarID),
    CONSTRAINT ckHolidayRules_Period CHECK (fldEndDate >= fldStartDate)
) COMMENT = 'Holiday rules, matching the Java classes in fimalib-calc';

CREATE TABLE tblCalendarExceptions (
    pkfkCalendarID BIGINT NOT NULL,
    pkDate DATE NOT NULL,
    fldBusinessDay BOOLEAN NOT NULL COMMENT '1 = business day in spite of the rules',
    fldReason VARCHAR(256) NULL,
    PRIMARY KEY (pkfkCalendarID, pkDate),
    CONSTRAINT fkCalendarExceptions_CalendarID FOREIGN KEY (pkfkCalendarID) REFERENCES tblCalendars (pkCalendarID)
) COMMENT = 'Single deviations from the rules';

CREATE TABLE tblCodeValues (
    pkCodeList VARCHAR(32) COLLATE utf8mb4_bin NOT NULL,
    pkCode VARCHAR(32) COLLATE utf8mb4_bin NOT NULL,
    pkLanguage VARCHAR(32) COLLATE utf8mb4_bin NOT NULL,
    fldLabel VARCHAR(256) NOT NULL,
    fldClassName VARCHAR(256) COLLATE utf8mb4_bin NULL,
    PRIMARY KEY (pkCodeList, pkCode, pkLanguage)
) COMMENT = 'Code lists with display texts, shipped with FiMaLib';

-- Bonds and other products

CREATE TABLE tblBonds (
    pkfkInstrumentID BIGINT NOT NULL,
    pkfkDataSourceID BIGINT NOT NULL,
    fkIssuerID BIGINT NULL,
    fkCurrencyID BIGINT NOT NULL,
    fldIssueDate DATE NULL,
    fldMaturityDate DATE NULL COMMENT 'empty for perpetual bonds',
    fldSeniority VARCHAR(32) COLLATE utf8mb4_bin NULL,
    fldSecured VARCHAR(32) COLLATE utf8mb4_bin NULL COMMENT 'unsecured, secured, covered',
    fldForm VARCHAR(32) COLLATE utf8mb4_bin NULL COMMENT 'bearer, registered, bookEntry',
    fkCountryOfLawID BIGINT NULL,
    fldDenomination DECIMAL(30,12) NULL,
    fldMinimumAmount DECIMAL(30,12) NULL,
    fldQuotation VARCHAR(32) COLLATE utf8mb4_bin NOT NULL COMMENT 'cleanPercent, dirtyPercent, yield, perUnit',
    fldSettlementDays INT NULL,
    fldExDays INT NULL,
    fkSettlementCalendarID BIGINT NULL,
    fldUseOfProceeds VARCHAR(32) COLLATE utf8mb4_bin NULL COMMENT 'none, green, social, sustainability, linked',
    fkRawRecordID UUID NULL COMMENT 'raw record this row was made from',
    PRIMARY KEY (pkfkInstrumentID, pkfkDataSourceID),
    CONSTRAINT fkBonds_InstrumentID FOREIGN KEY (pkfkInstrumentID) REFERENCES tblInstruments (pkInstrumentID),
    CONSTRAINT fkBonds_DataSourceID FOREIGN KEY (pkfkDataSourceID) REFERENCES tblDataSources (pkDataSourceID),
    CONSTRAINT fkBonds_IssuerID FOREIGN KEY (fkIssuerID) REFERENCES tblInstruments (pkInstrumentID),
    CONSTRAINT fkBonds_CurrencyID FOREIGN KEY (fkCurrencyID) REFERENCES tblCurrencies (pkfkInstrumentID),
    CONSTRAINT fkBonds_CountryOfLawID FOREIGN KEY (fkCountryOfLawID) REFERENCES tblCountries (pkfkInstrumentID),
    CONSTRAINT fkBonds_SettlementCalendarID FOREIGN KEY (fkSettlementCalendarID) REFERENCES tblCalendars (pkCalendarID),
    CONSTRAINT fkBonds_RawRecordID FOREIGN KEY (fkRawRecordID) REFERENCES fimalib_raw.tblRawRecords (pkRawRecordID)
) COMMENT = 'Bonds: issuer, seniority, maturity, trading conventions';

CREATE TABLE tblIssuances (
    pkIssuanceID BIGINT NOT NULL AUTO_INCREMENT,
    fkInstrumentID BIGINT NOT NULL,
    fkDataSourceID BIGINT NOT NULL,
    fldKind VARCHAR(32) COLLATE utf8mb4_bin NOT NULL,
    fldTradeDate DATE NOT NULL,
    fldSettlementDate DATE NULL,
    fldAmount DECIMAL(30,12) NOT NULL COMMENT 'nominal, negative for buybacks',
    fldPrice DECIMAL(30,12) NULL COMMENT 'average price per 100',
    fldYield DECIMAL(30,12) NULL COMMENT 'average yield, 0.05 = 5 %',
    fldLowestPrice DECIMAL(30,12) NULL,
    fldBids DECIMAL(30,12) NULL,
    fkDocumentID BIGINT NULL,
    fkRawRecordID UUID NULL COMMENT 'raw record this row was made from',
    PRIMARY KEY (pkIssuanceID),
    CONSTRAINT fkIssuances_InstrumentID FOREIGN KEY (fkInstrumentID) REFERENCES tblInstruments (pkInstrumentID),
    CONSTRAINT fkIssuances_DataSourceID FOREIGN KEY (fkDataSourceID) REFERENCES tblDataSources (pkDataSourceID),
    CONSTRAINT fkIssuances_DocumentID FOREIGN KEY (fkDocumentID) REFERENCES tblDocuments (pkDocumentID),
    CONSTRAINT fkIssuances_RawRecordID FOREIGN KEY (fkRawRecordID) REFERENCES fimalib_raw.tblRawRecords (pkRawRecordID),
    CONSTRAINT ckIssuances_Kind CHECK (fldKind IN ('auction', 'syndication', 'tap', 'buyback', 'retained'))
) COMMENT = 'Auctions, taps and buybacks. The sum is the outstanding amount';

CREATE TABLE tblLegs (
    pkfkInstrumentID BIGINT NOT NULL,
    pkfkDataSourceID BIGINT NOT NULL,
    pkLegNumber INT NOT NULL,
    fldDirection INT NOT NULL COMMENT '1 = received by the holder, -1 = paid by the holder',
    fkCurrencyID BIGINT NOT NULL,
    fldNotional DECIMAL(30,12) NOT NULL COMMENT '100 for bonds',
    fldInterestStart DATE NOT NULL,
    fldFirstPayment DATE NULL,
    fldLastRegularPayment DATE NULL,
    fldEndDate DATE NULL,
    fldFrequency INT NOT NULL COMMENT 'payments per year, 0 = none',
    fldDaycount VARCHAR(32) COLLATE utf8mb4_bin NOT NULL COMMENT 'tblCodeValues, list daycount',
    fldBusinessDayRule VARCHAR(32) COLLATE utf8mb4_bin NOT NULL,
    fldAdjustInterest BOOLEAN NOT NULL,
    fldEndOfMonth BOOLEAN NOT NULL,
    fkPaymentCalendarID BIGINT NULL,
    PRIMARY KEY (pkfkInstrumentID, pkfkDataSourceID, pkLegNumber),
    CONSTRAINT fkLegs_InstrumentID FOREIGN KEY (pkfkInstrumentID) REFERENCES tblInstruments (pkInstrumentID),
    CONSTRAINT fkLegs_DataSourceID FOREIGN KEY (pkfkDataSourceID) REFERENCES tblDataSources (pkDataSourceID),
    CONSTRAINT fkLegs_CurrencyID FOREIGN KEY (fkCurrencyID) REFERENCES tblCurrencies (pkfkInstrumentID),
    CONSTRAINT fkLegs_PaymentCalendarID FOREIGN KEY (fkPaymentCalendarID) REFERENCES tblCalendars (pkCalendarID),
    CONSTRAINT ckLegs_Direction CHECK (fldDirection IN (-1, 1)),
    CONSTRAINT ckLegs_Frequency CHECK (fldFrequency >= 0),
    CONSTRAINT ckLegs_BusinessDayRule CHECK (fldBusinessDayRule IN ('none', 'following', 'modifiedFollowing', 'preceding'))
) COMMENT = 'Payment legs: one for bonds and loans, two for swaps';

CREATE TABLE tblLegPeriods (
    pkfkInstrumentID BIGINT NOT NULL,
    pkfkDataSourceID BIGINT NOT NULL,
    pkfkLegNumber INT NOT NULL,
    pkStartDate DATE NOT NULL,
    fldRateKind VARCHAR(32) COLLATE utf8mb4_bin NOT NULL,
    fldRate DECIMAL(30,12) NULL COMMENT '0.05 = 5 %',
    fkReferenceID BIGINT NULL,
    fldSpread DECIMAL(30,12) NULL,
    fldMultiplier DECIMAL(30,12) NULL,
    fldFloor DECIMAL(30,12) NULL,
    fldCap DECIMAL(30,12) NULL,
    fldFixingMethod VARCHAR(32) COLLATE utf8mb4_bin NULL,
    fldFixingLag INT NULL COMMENT 'days between fixing and start of interest',
    fkFixingCalendarID BIGINT NULL,
    fldIndexBase DECIMAL(30,12) NULL,
    fldIndexLag INT NULL COMMENT 'months',
    fldFormula TEXT NULL,
    PRIMARY KEY (pkfkInstrumentID, pkfkDataSourceID, pkfkLegNumber, pkStartDate),
    CONSTRAINT fkLegPeriods_ReferenceID FOREIGN KEY (fkReferenceID) REFERENCES tblInstruments (pkInstrumentID),
    CONSTRAINT fkLegPeriods_FixingCalendarID FOREIGN KEY (fkFixingCalendarID) REFERENCES tblCalendars (pkCalendarID),
    CONSTRAINT fkLegPeriods_Legs FOREIGN KEY (pkfkInstrumentID, pkfkDataSourceID, pkfkLegNumber) REFERENCES tblLegs (pkfkInstrumentID, pkfkDataSourceID, pkLegNumber),
    CONSTRAINT ckLegPeriods_RateKind CHECK (fldRateKind IN ('fixed', 'floating', 'zero', 'inflation', 'formula')),
    CONSTRAINT ckLegPeriods_FixingMethod CHECK (fldFixingMethod IN ('advance', 'arrears', 'compounded', 'average'))
) COMMENT = 'Interest rule from a date on: fixed, floating, step, inflation linked';

CREATE TABLE tblLegNotionals (
    pkfkInstrumentID BIGINT NOT NULL,
    pkfkDataSourceID BIGINT NOT NULL,
    pkfkLegNumber INT NOT NULL,
    pkDate DATE NOT NULL,
    fldKind VARCHAR(32) COLLATE utf8mb4_bin NOT NULL,
    fldAmount DECIMAL(30,12) NOT NULL COMMENT 'per 100 of the notional',
    fldPrice DECIMAL(30,12) NOT NULL COMMENT 'redemption price, 100 = par',
    fldIndexed BOOLEAN NOT NULL COMMENT 'linked to the index, e.g. inflation linked bonds',
    PRIMARY KEY (pkfkInstrumentID, pkfkDataSourceID, pkfkLegNumber, pkDate),
    CONSTRAINT fkLegNotionals_Legs FOREIGN KEY (pkfkInstrumentID, pkfkDataSourceID, pkfkLegNumber) REFERENCES tblLegs (pkfkInstrumentID, pkfkDataSourceID, pkLegNumber),
    CONSTRAINT ckLegNotionals_Kind CHECK (fldKind IN ('redemption', 'amortisation', 'increase', 'capitalisation'))
) COMMENT = 'Scheduled redemptions and changes of the notional';

CREATE TABLE tblExerciseRights (
    pkRightID BIGINT NOT NULL AUTO_INCREMENT,
    fkInstrumentID BIGINT NOT NULL,
    fkDataSourceID BIGINT NOT NULL,
    fldKind VARCHAR(32) COLLATE utf8mb4_bin NOT NULL,
    fldHolder VARCHAR(32) COLLATE utf8mb4_bin NOT NULL,
    fldStyle VARCHAR(32) COLLATE utf8mb4_bin NOT NULL,
    fldFirstDate DATE NOT NULL,
    fldLastDate DATE NULL,
    fldPrice DECIMAL(30,12) NULL COMMENT 'per 100',
    fldSpread DECIMAL(30,12) NULL,
    fldRatio DECIMAL(30,12) NULL,
    fkUnderlyingID BIGINT NULL,
    fldNoticeDays INT NULL,
    PRIMARY KEY (pkRightID),
    CONSTRAINT fkExerciseRights_InstrumentID FOREIGN KEY (fkInstrumentID) REFERENCES tblInstruments (pkInstrumentID),
    CONSTRAINT fkExerciseRights_DataSourceID FOREIGN KEY (fkDataSourceID) REFERENCES tblDataSources (pkDataSourceID),
    CONSTRAINT fkExerciseRights_UnderlyingID FOREIGN KEY (fkUnderlyingID) REFERENCES tblInstruments (pkInstrumentID),
    CONSTRAINT ckExerciseRights_Kind CHECK (fldKind IN ('call', 'put', 'makeWhole', 'conversion', 'extension')),
    CONSTRAINT ckExerciseRights_Holder CHECK (fldHolder IN ('issuer', 'investor')),
    CONSTRAINT ckExerciseRights_Style CHECK (fldStyle IN ('european', 'american', 'bermudan'))
) COMMENT = 'Call, put and conversion rights';

CREATE TABLE tblReferenceRates (
    pkfkInstrumentID BIGINT NOT NULL,
    fldRateKind VARCHAR(32) COLLATE utf8mb4_bin NOT NULL COMMENT 'overnight, term, swap, fx, inflation, equityIndex, economic',
    fkCurrencyID BIGINT NULL,
    fkQuoteCurrencyID BIGINT NULL,
    fldTenor VARCHAR(32) COLLATE utf8mb4_bin NULL COMMENT 'e.g. 3M',
    fldDaycount VARCHAR(32) COLLATE utf8mb4_bin NULL COMMENT 'tblCodeValues, list daycount',
    fkCalendarID BIGINT NULL,
    fldUnit VARCHAR(32) COLLATE utf8mb4_bin NOT NULL COMMENT 'rate, index, perUnit',
    PRIMARY KEY (pkfkInstrumentID),
    CONSTRAINT fkReferenceRates_InstrumentID FOREIGN KEY (pkfkInstrumentID) REFERENCES tblInstruments (pkInstrumentID),
    CONSTRAINT fkReferenceRates_CurrencyID FOREIGN KEY (fkCurrencyID) REFERENCES tblCurrencies (pkfkInstrumentID),
    CONSTRAINT fkReferenceRates_QuoteCurrencyID FOREIGN KEY (fkQuoteCurrencyID) REFERENCES tblCurrencies (pkfkInstrumentID),
    CONSTRAINT fkReferenceRates_CalendarID FOREIGN KEY (fkCalendarID) REFERENCES tblCalendars (pkCalendarID)
) COMMENT = 'Reference rates, exchange rates and indices';

-- Market data

CREATE TABLE tblSnapTimes (
    pkSnapTimeID BIGINT NOT NULL AUTO_INCREMENT,
    fldUUID UUID NOT NULL DEFAULT UUID() COMMENT 'global identifier for synchronisation',
    fldSnapCode VARCHAR(32) COLLATE utf8mb4_bin NOT NULL COMMENT 'e.g. COB_EU',
    fldSnapName VARCHAR(256) NOT NULL,
    fldLocalTime VARCHAR(32) COLLATE utf8mb4_bin NOT NULL COMMENT 'e.g. 17:30',
    fldTimeZone VARCHAR(256) COLLATE utf8mb4_bin NOT NULL COMMENT 'e.g. Europe/Berlin',
    fkCalendarID BIGINT NULL,
    PRIMARY KEY (pkSnapTimeID),
    UNIQUE KEY uqSnapTimes_UUID (fldUUID),
    UNIQUE KEY uqSnapTimes_SnapCode (fldSnapCode),
    CONSTRAINT fkSnapTimes_CalendarID FOREIGN KEY (fkCalendarID) REFERENCES tblCalendars (pkCalendarID)
) COMMENT = 'Closing times such as COB Europe, COB US, noon';

USE fimalib_data;

CREATE TABLE tblPriceObservations (
    pkTradeDate DATE NOT NULL,
    pkObservationID UUID NOT NULL,
    fkInstrumentID BIGINT NOT NULL,
    fkDataSourceID BIGINT NOT NULL,
    fldExternalID VARCHAR(256) COLLATE utf8mb4_bin NOT NULL COMMENT 'trade number at the source',
    fldVersion INT NOT NULL COMMENT '1 = first report, corrections and cancellations count up',
    fldStatus VARCHAR(32) COLLATE utf8mb4_bin NOT NULL,
    fldPriceType VARCHAR(32) COLLATE utf8mb4_bin NOT NULL,
    fldQuotation VARCHAR(32) COLLATE utf8mb4_bin NOT NULL,
    fldValue DECIMAL(30,12) NULL COMMENT 'empty while not yet published',
    fldMissingReason VARCHAR(32) COLLATE utf8mb4_bin NULL COMMENT 'PNDG = follows later, NOAP = not applicable',
    fkCurrencyID BIGINT NULL,
    fkBenchmarkID BIGINT NULL COMMENT 'curve or bond a spread refers to',
    fldAmount DECIMAL(30,12) NULL,
    fkAmountCurrencyID BIGINT NULL,
    fldAmountRule VARCHAR(32) COLLATE utf8mb4_bin NULL COMMENT 'exact, atLeast, omitted',
    fldTradeCount INT NULL,
    fkVenueID BIGINT NULL,
    fkPublicationVenueID BIGINT NULL,
    fkCounterpartyID BIGINT NULL,
    fldTradingSystem VARCHAR(32) COLLATE utf8mb4_bin NULL,
    fldTradeTime DATETIME(6) NULL COMMENT 'UTC',
    fldPublicationTime DATETIME(6) NULL COMMENT 'UTC',
    fldValueDate DATE NULL,
    fldRecorded DATETIME(6) NOT NULL COMMENT 'time of recording in FiMaLib (UTC)',
    fkDocumentID BIGINT NULL,
    fkRawRecordID UUID NULL COMMENT 'raw record this row was made from',
    fkRunID BIGINT NOT NULL,
    PRIMARY KEY (pkTradeDate, pkObservationID),
    INDEX ixPriceObservations (fkInstrumentID, pkTradeDate),
    UNIQUE KEY uqPriceObservations (fkDataSourceID, fldExternalID, fldVersion, pkTradeDate),
    CONSTRAINT ckPriceObservations_Version CHECK (fldVersion >= 1),
    CONSTRAINT ckPriceObservations_Status CHECK (fldStatus IN ('new', 'amended', 'cancelled')),
    CONSTRAINT ckPriceObservations_PriceType CHECK (fldPriceType IN ('bid', 'ask', 'mid', 'trade', 'reference', 'indicative', 'model')),
    CONSTRAINT ckPriceObservations_Quotation CHECK (fldQuotation IN ('cleanPercent', 'dirtyPercent', 'yield', 'spread', 'percentOfNominal', 'perUnit'))
) COMMENT = 'Single prices and trades. Append only, corrections are new versions'
PARTITION BY RANGE COLUMNS (pkTradeDate) (
    PARTITION pBefore1900 VALUES LESS THAN ('1900-01-01'),
    PARTITION pBefore1950 VALUES LESS THAN ('1950-01-01'),
    PARTITION pBefore2000 VALUES LESS THAN ('2000-01-01'),
    PARTITION pBefore2010 VALUES LESS THAN ('2010-01-01'),
    PARTITION pBefore2020 VALUES LESS THAN ('2020-01-01'),
    PARTITION pBefore2021 VALUES LESS THAN ('2021-01-01'),
    PARTITION pBefore2022 VALUES LESS THAN ('2022-01-01'),
    PARTITION pBefore2023 VALUES LESS THAN ('2023-01-01'),
    PARTITION pBefore2024 VALUES LESS THAN ('2024-01-01'),
    PARTITION pBefore2025 VALUES LESS THAN ('2025-01-01'),
    PARTITION pBefore2026 VALUES LESS THAN ('2026-01-01'),
    PARTITION pBefore2027 VALUES LESS THAN ('2027-01-01'),
    PARTITION pBefore2028 VALUES LESS THAN ('2028-01-01'),
    PARTITION pBefore2029 VALUES LESS THAN ('2029-01-01'),
    PARTITION pBefore2030 VALUES LESS THAN ('2030-01-01'),
    PARTITION pBefore2031 VALUES LESS THAN ('2031-01-01'),
    PARTITION pMax VALUES LESS THAN (MAXVALUE)
);

CREATE TABLE tblObservationFlags (
    pkTradeDate DATE NOT NULL,
    pkObservationID UUID NOT NULL,
    pkFlag VARCHAR(32) COLLATE utf8mb4_bin NOT NULL COMMENT 'e.g. TPAC, PORT, exDividend, partlyFilled',
    PRIMARY KEY (pkTradeDate, pkObservationID, pkFlag)
) COMMENT = 'Flags of a trade, e.g. part of a package';

CREATE TABLE tblSeries (
    pkSeriesID BIGINT NOT NULL AUTO_INCREMENT,
    fldUUID UUID NOT NULL DEFAULT UUID() COMMENT 'global identifier for synchronisation',
    fkInstrumentID BIGINT NOT NULL,
    fkVenueID BIGINT NULL,
    fkSecondInstrumentID BIGINT NULL COMMENT 'e.g. for correlations',
    fldSeriesName VARCHAR(256) NOT NULL,
    fkDataSourceID BIGINT NOT NULL,
    fldPriceType VARCHAR(32) COLLATE utf8mb4_bin NULL,
    fldQuotation VARCHAR(32) COLLATE utf8mb4_bin NULL,
    fkSnapTimeID BIGINT NULL COMMENT 'empty = no defined closing time',
    fkProcedureID BIGINT NULL,
    fldMeasure VARCHAR(32) COLLATE utf8mb4_bin NOT NULL COMMENT 'open, high, low, close, volume, yield, fixing, fxRate, indexLevel, volatility, correlation, statistic',
    fldFrequency VARCHAR(32) COLLATE utf8mb4_bin NOT NULL,
    fldUnit VARCHAR(32) COLLATE utf8mb4_bin NOT NULL,
    fkCurrencyID BIGINT NULL,
    fldSourceKey VARCHAR(256) COLLATE utf8mb4_bin NULL COMMENT 'key of the series at the source',
    fldParameters TEXT NULL,
    PRIMARY KEY (pkSeriesID),
    UNIQUE KEY uqSeries_UUID (fldUUID),
    CONSTRAINT fkSeries_InstrumentID FOREIGN KEY (fkInstrumentID) REFERENCES fimalib_static.tblInstruments (pkInstrumentID),
    CONSTRAINT fkSeries_VenueID FOREIGN KEY (fkVenueID) REFERENCES fimalib_static.tblVenues (pkVenueID),
    CONSTRAINT fkSeries_SecondInstrumentID FOREIGN KEY (fkSecondInstrumentID) REFERENCES fimalib_static.tblInstruments (pkInstrumentID),
    CONSTRAINT fkSeries_DataSourceID FOREIGN KEY (fkDataSourceID) REFERENCES fimalib_static.tblDataSources (pkDataSourceID),
    CONSTRAINT fkSeries_SnapTimeID FOREIGN KEY (fkSnapTimeID) REFERENCES fimalib_static.tblSnapTimes (pkSnapTimeID),
    CONSTRAINT fkSeries_ProcedureID FOREIGN KEY (fkProcedureID) REFERENCES fimalib_static.tblProcedures (pkProcedureID),
    CONSTRAINT fkSeries_CurrencyID FOREIGN KEY (fkCurrencyID) REFERENCES fimalib_static.tblCurrencies (pkfkInstrumentID),
    CONSTRAINT ckSeries_PriceType CHECK (fldPriceType IN ('bid', 'ask', 'mid', 'trade', 'reference', 'indicative', 'model')),
    CONSTRAINT ckSeries_Quotation CHECK (fldQuotation IN ('cleanPercent', 'dirtyPercent', 'yield', 'spread', 'percentOfNominal', 'perUnit')),
    CONSTRAINT ckSeries_Frequency CHECK (fldFrequency IN ('daily', 'monthly', 'quarterly', 'yearly')),
    CONSTRAINT ckSeries_Unit CHECK (fldUnit IN ('rate', 'percentOfNominal', 'perUnit', 'amount', 'index', 'count'))
) COMMENT = 'Time series: which quantity, from whom, in which unit';

CREATE TABLE tblSeriesValues (
    pkSeriesID BIGINT NOT NULL,
    pkValueDate DATE NOT NULL COMMENT 'date or end of the period',
    pkVersion INT NOT NULL COMMENT '1 = first report',
    fldValue DECIMAL(30,12) NULL COMMENT 'empty = withdrawn',
    fldPublicationTime DATETIME(6) NULL COMMENT 'UTC',
    fldRecorded DATETIME(6) NOT NULL COMMENT 'time of recording in FiMaLib (UTC)',
    fldStatus VARCHAR(32) COLLATE utf8mb4_bin NOT NULL,
    fkDocumentID BIGINT NULL,
    fkRawRecordID UUID NULL COMMENT 'raw record this row was made from',
    fkRunID BIGINT NOT NULL,
    PRIMARY KEY (pkSeriesID, pkValueDate, pkVersion),
    CONSTRAINT ckSeriesValues_Version CHECK (pkVersion >= 1),
    CONSTRAINT ckSeriesValues_Status CHECK (fldStatus IN ('provisional', 'final', 'estimated', 'withdrawn'))
) COMMENT = 'Values of the time series. Append only, corrections are new versions'
PARTITION BY RANGE COLUMNS (pkValueDate) (
    PARTITION pBefore1900 VALUES LESS THAN ('1900-01-01'),
    PARTITION pBefore1950 VALUES LESS THAN ('1950-01-01'),
    PARTITION pBefore2000 VALUES LESS THAN ('2000-01-01'),
    PARTITION pBefore2010 VALUES LESS THAN ('2010-01-01'),
    PARTITION pBefore2020 VALUES LESS THAN ('2020-01-01'),
    PARTITION pBefore2021 VALUES LESS THAN ('2021-01-01'),
    PARTITION pBefore2022 VALUES LESS THAN ('2022-01-01'),
    PARTITION pBefore2023 VALUES LESS THAN ('2023-01-01'),
    PARTITION pBefore2024 VALUES LESS THAN ('2024-01-01'),
    PARTITION pBefore2025 VALUES LESS THAN ('2025-01-01'),
    PARTITION pBefore2026 VALUES LESS THAN ('2026-01-01'),
    PARTITION pBefore2027 VALUES LESS THAN ('2027-01-01'),
    PARTITION pBefore2028 VALUES LESS THAN ('2028-01-01'),
    PARTITION pBefore2029 VALUES LESS THAN ('2029-01-01'),
    PARTITION pBefore2030 VALUES LESS THAN ('2030-01-01'),
    PARTITION pBefore2031 VALUES LESS THAN ('2031-01-01'),
    PARTITION pMax VALUES LESS THAN (MAXVALUE)
);

USE fimalib_static;

CREATE TABLE tblSeriesSelections (
    pkSelectionID BIGINT NOT NULL AUTO_INCREMENT,
    fldSelectionName VARCHAR(256) NOT NULL,
    fldOwnerGroupID BIGINT NULL COMMENT 'fimalib_user.tblGroups, no foreign key',
    PRIMARY KEY (pkSelectionID)
) COMMENT = 'Named selection of the time series a valuation uses';

CREATE TABLE tblSeriesSelectionRules (
    pkfkSelectionID BIGINT NOT NULL,
    pkRank INT NOT NULL COMMENT '1 = first',
    fkDataSourceID BIGINT NULL COMMENT 'empty = any',
    fkSnapTimeID BIGINT NULL COMMENT 'empty = any',
    fldPriceType VARCHAR(32) COLLATE utf8mb4_bin NULL COMMENT 'empty = any',
    fldMinQuality INT NOT NULL COMMENT '2 = silver, 3 = gold',
    fldMaxAgeDays INT NULL,
    PRIMARY KEY (pkfkSelectionID, pkRank),
    CONSTRAINT fkSeriesSelectionRules_SelectionID FOREIGN KEY (pkfkSelectionID) REFERENCES tblSeriesSelections (pkSelectionID),
    CONSTRAINT fkSeriesSelectionRules_DataSourceID FOREIGN KEY (fkDataSourceID) REFERENCES tblDataSources (pkDataSourceID),
    CONSTRAINT fkSeriesSelectionRules_SnapTimeID FOREIGN KEY (fkSnapTimeID) REFERENCES tblSnapTimes (pkSnapTimeID),
    CONSTRAINT ckSeriesSelectionRules_PriceType CHECK (fldPriceType IN ('bid', 'ask', 'mid', 'trade', 'reference', 'indicative', 'model')),
    CONSTRAINT ckSeriesSelectionRules_MinQuality CHECK (fldMinQuality IN (2, 3))
) COMMENT = 'Ranking within a selection';

-- Curves

CREATE TABLE tblCurves (
    pkfkInstrumentID BIGINT NOT NULL,
    fldCurveKind VARCHAR(32) COLLATE utf8mb4_bin NOT NULL COMMENT 'zero, par, forward, swap, spread, inflation, volatility',
    fkCurrencyID BIGINT NULL,
    fkReferenceID BIGINT NULL,
    fldIssuerGroup VARCHAR(32) COLLATE utf8mb4_bin NULL COMMENT 'e.g. AAA governments',
    fldCompounding VARCHAR(32) COLLATE utf8mb4_bin NOT NULL,
    fldDaycount VARCHAR(32) COLLATE utf8mb4_bin NOT NULL COMMENT 'tblCodeValues, list daycount',
    fldInterpolation VARCHAR(32) COLLATE utf8mb4_bin NOT NULL COMMENT 'linear, cubicSpline, svensson',
    fldExtrapolation VARCHAR(32) COLLATE utf8mb4_bin NOT NULL COMMENT 'none, flat, linear',
    fkDiscountCurveID BIGINT NULL,
    PRIMARY KEY (pkfkInstrumentID),
    CONSTRAINT fkCurves_InstrumentID FOREIGN KEY (pkfkInstrumentID) REFERENCES tblInstruments (pkInstrumentID),
    CONSTRAINT fkCurves_CurrencyID FOREIGN KEY (fkCurrencyID) REFERENCES tblCurrencies (pkfkInstrumentID),
    CONSTRAINT fkCurves_ReferenceID FOREIGN KEY (fkReferenceID) REFERENCES tblInstruments (pkInstrumentID),
    CONSTRAINT fkCurves_DiscountCurveID FOREIGN KEY (fkDiscountCurveID) REFERENCES tblInstruments (pkInstrumentID),
    CONSTRAINT ckCurves_Compounding CHECK (fldCompounding IN ('annual', 'semiannual', 'continuous', 'simple'))
) COMMENT = 'Definition of a curve';

USE fimalib_data;

CREATE TABLE tblCurveSnapshots (
    pkSnapshotID UUID NOT NULL,
    fkCurveID BIGINT NOT NULL,
    fldCurveDate DATE NOT NULL,
    fkSnapTimeID BIGINT NULL,
    fkDataSourceID BIGINT NOT NULL,
    fldVersion INT NOT NULL,
    fldRecorded DATETIME(6) NOT NULL COMMENT 'time of recording in FiMaLib (UTC)',
    fkRunID BIGINT NOT NULL,
    fkRawRecordID UUID NULL COMMENT 'raw record this row was made from',
    PRIMARY KEY (pkSnapshotID),
    UNIQUE KEY uqCurveSnapshots (fkCurveID, fldCurveDate, fkDataSourceID, fldVersion),
    CONSTRAINT fkCurveSnapshots_CurveID FOREIGN KEY (fkCurveID) REFERENCES fimalib_static.tblCurves (pkfkInstrumentID),
    CONSTRAINT fkCurveSnapshots_SnapTimeID FOREIGN KEY (fkSnapTimeID) REFERENCES fimalib_static.tblSnapTimes (pkSnapTimeID),
    CONSTRAINT fkCurveSnapshots_DataSourceID FOREIGN KEY (fkDataSourceID) REFERENCES fimalib_static.tblDataSources (pkDataSourceID),
    CONSTRAINT fkCurveSnapshots_RunID FOREIGN KEY (fkRunID) REFERENCES tblRuns (pkRunID),
    CONSTRAINT fkCurveSnapshots_RawRecordID FOREIGN KEY (fkRawRecordID) REFERENCES fimalib_raw.tblRawRecords (pkRawRecordID),
    CONSTRAINT ckCurveSnapshots_Version CHECK (fldVersion >= 1)
) COMMENT = 'State of a curve on a date. Append only';

CREATE TABLE tblCurvePoints (
    pkfkSnapshotID UUID NOT NULL,
    pkPointKind VARCHAR(32) COLLATE utf8mb4_bin NOT NULL COMMENT 'zero, par, forward, discount, volatility',
    pkTerm DECIMAL(30,12) NOT NULL COMMENT 'years',
    pkSecondAxis DECIMAL(30,12) NOT NULL COMMENT 'strike or second term, otherwise 0',
    fldTenor VARCHAR(32) COLLATE utf8mb4_bin NULL,
    fldValue DECIMAL(30,12) NOT NULL,
    PRIMARY KEY (pkfkSnapshotID, pkPointKind, pkTerm, pkSecondAxis),
    CONSTRAINT fkCurvePoints_SnapshotID FOREIGN KEY (pkfkSnapshotID) REFERENCES tblCurveSnapshots (pkSnapshotID)
) COMMENT = 'Points of a curve or, with the second axis, of a volatility surface';

CREATE TABLE tblCurveParameters (
    pkfkSnapshotID UUID NOT NULL,
    pkParameter VARCHAR(32) COLLATE utf8mb4_bin NOT NULL COMMENT 'beta0 to beta3, tau1, tau2',
    fldValue DECIMAL(30,12) NOT NULL,
    PRIMARY KEY (pkfkSnapshotID, pkParameter),
    CONSTRAINT fkCurveParameters_SnapshotID FOREIGN KEY (pkfkSnapshotID) REFERENCES tblCurveSnapshots (pkSnapshotID)
) COMMENT = 'Published curve parameters, e.g. Svensson';

-- Procedures and runs

USE fimalib_static;

CREATE TABLE tblProcedures (
    pkProcedureID BIGINT NOT NULL AUTO_INCREMENT,
    fldUUID UUID NOT NULL DEFAULT UUID() COMMENT 'global identifier for synchronisation',
    fldProcedureName VARCHAR(256) NOT NULL,
    fldKind VARCHAR(32) COLLATE utf8mb4_bin NOT NULL,
    fldPurpose VARCHAR(32) COLLATE utf8mb4_bin NOT NULL COMMENT 'price, curve, simulation, import, portfolio, esg',
    fldOwnerGroupID BIGINT NULL COMMENT 'fimalib_user.tblGroups, no foreign key',
    PRIMARY KEY (pkProcedureID),
    UNIQUE KEY uqProcedures_UUID (fldUUID),
    CONSTRAINT ckProcedures_Kind CHECK (fldKind IN ('script', 'java', 'import'))
) COMMENT = 'Calculation rules, imports and scripts';

CREATE TABLE tblProcedureVersions (
    pkProcedureVersionID BIGINT NOT NULL AUTO_INCREMENT,
    fkProcedureID BIGINT NOT NULL,
    fldVersion INT NOT NULL,
    fldSource TEXT NULL COMMENT 'XML script',
    fldClassName VARCHAR(256) COLLATE utf8mb4_bin NULL,
    fldLanguageVersion VARCHAR(32) COLLATE utf8mb4_bin NULL,
    fldChecksum VARCHAR(256) COLLATE utf8mb4_bin NOT NULL,
    fldReleased DATETIME(6) NULL COMMENT 'UTC',
    fldReleasedBy BIGINT NULL COMMENT 'fimalib_user.tblUsers, no foreign key',
    PRIMARY KEY (pkProcedureVersionID),
    CONSTRAINT fkProcedureVersions_ProcedureID FOREIGN KEY (fkProcedureID) REFERENCES tblProcedures (pkProcedureID)
) COMMENT = 'Versions of a procedure. A released version never changes';

CREATE TABLE tblJobs (
    pkJobID BIGINT NOT NULL AUTO_INCREMENT,
    fkProcedureID BIGINT NOT NULL,
    fldSchedule VARCHAR(256) NOT NULL,
    fldTimeZone VARCHAR(256) COLLATE utf8mb4_bin NOT NULL,
    fkCalendarID BIGINT NULL,
    fldParameters TEXT NULL,
    fldTechnicalUserID BIGINT NOT NULL COMMENT 'fimalib_user.tblUsers, no foreign key',
    fldActive BOOLEAN NOT NULL,
    PRIMARY KEY (pkJobID),
    CONSTRAINT fkJobs_ProcedureID FOREIGN KEY (fkProcedureID) REFERENCES tblProcedures (pkProcedureID),
    CONSTRAINT fkJobs_CalendarID FOREIGN KEY (fkCalendarID) REFERENCES tblCalendars (pkCalendarID)
) COMMENT = 'Scheduled procedures';

USE fimalib_data;

CREATE TABLE tblRuns (
    pkRunID BIGINT NOT NULL AUTO_INCREMENT,
    fkProcedureVersionID BIGINT NOT NULL,
    fkJobID BIGINT NULL,
    fldUserID BIGINT NOT NULL COMMENT 'fimalib_user.tblUsers, no foreign key',
    fldStarted DATETIME(6) NOT NULL COMMENT 'UTC',
    fldFinished DATETIME(6) NULL COMMENT 'UTC',
    fldStatus VARCHAR(32) COLLATE utf8mb4_bin NOT NULL,
    fldValuationDate DATE NULL,
    fldKnowledgeTime DATETIME(6) NULL COMMENT 'the run used data recorded up to this time (UTC)',
    fldParameters TEXT NULL,
    fldSeed BIGINT NULL COMMENT 'seed of the random numbers',
    fldSoftwareVersion VARCHAR(32) COLLATE utf8mb4_bin NOT NULL,
    fldRowsRead INT NULL,
    fldRowsWritten INT NULL,
    fldMessage TEXT NULL,
    PRIMARY KEY (pkRunID),
    CONSTRAINT fkRuns_ProcedureVersionID FOREIGN KEY (fkProcedureVersionID) REFERENCES fimalib_static.tblProcedureVersions (pkProcedureVersionID),
    CONSTRAINT fkRuns_JobID FOREIGN KEY (fkJobID) REFERENCES fimalib_static.tblJobs (pkJobID),
    CONSTRAINT ckRuns_Status CHECK (fldStatus IN ('running', 'ok', 'failed', 'stopped'))
) COMMENT = 'Every import, calculation, simulation and synchronisation';

CREATE TABLE tblRunInputs (
    pkfkRunID BIGINT NOT NULL,
    pkfkDataSourceID BIGINT NOT NULL,
    pkObject VARCHAR(256) NOT NULL COMMENT 'time series or curve snapshot, may be empty',
    fldLowestQuality INT NOT NULL COMMENT '2 = silver, 3 = gold',
    PRIMARY KEY (pkfkRunID, pkfkDataSourceID, pkObject),
    CONSTRAINT fkRunInputs_RunID FOREIGN KEY (pkfkRunID) REFERENCES tblRuns (pkRunID),
    CONSTRAINT fkRunInputs_DataSourceID FOREIGN KEY (pkfkDataSourceID) REFERENCES fimalib_static.tblDataSources (pkDataSourceID),
    CONSTRAINT ckRunInputs_LowestQuality CHECK (fldLowestQuality IN (2, 3))
) COMMENT = 'Sources used by a run. The result inherits their licences';

-- Data quality

USE fimalib_static;

CREATE TABLE tblQualityReviews (
    pkReviewID BIGINT NOT NULL AUTO_INCREMENT,
    fldDataArea VARCHAR(32) COLLATE utf8mb4_bin NOT NULL,
    fkSeriesID BIGINT NULL,
    fkCurveID BIGINT NULL,
    fkInstrumentID BIGINT NULL,
    fkDataSourceID BIGINT NULL,
    fkESGFactID BIGINT NULL COMMENT 'foreign key follows with the ESG tables',
    fkESGAssessmentID BIGINT NULL COMMENT 'foreign key follows with the ESG tables',
    fldFromDate DATE NULL,
    fldToDate DATE NULL,
    fldLevel INT NOT NULL COMMENT '0 = rejected, 1 = suspicious, 2 = silver, 3 = gold (audited)',
    fldReviewed DATETIME(6) NOT NULL COMMENT 'UTC, later corrections are not covered',
    fldReviewUserID BIGINT NOT NULL COMMENT 'fimalib_user.tblUsers, no foreign key',
    fkRunID BIGINT NULL,
    fkDocumentID BIGINT NULL,
    fldComment TEXT NULL,
    PRIMARY KEY (pkReviewID),
    CONSTRAINT fkQualityReviews_SeriesID FOREIGN KEY (fkSeriesID) REFERENCES fimalib_data.tblSeries (pkSeriesID),
    CONSTRAINT fkQualityReviews_CurveID FOREIGN KEY (fkCurveID) REFERENCES tblCurves (pkfkInstrumentID),
    CONSTRAINT fkQualityReviews_InstrumentID FOREIGN KEY (fkInstrumentID) REFERENCES tblInstruments (pkInstrumentID),
    CONSTRAINT fkQualityReviews_DataSourceID FOREIGN KEY (fkDataSourceID) REFERENCES tblDataSources (pkDataSourceID),
    CONSTRAINT fkQualityReviews_RunID FOREIGN KEY (fkRunID) REFERENCES fimalib_data.tblRuns (pkRunID),
    CONSTRAINT fkQualityReviews_DocumentID FOREIGN KEY (fkDocumentID) REFERENCES tblDocuments (pkDocumentID),
    CONSTRAINT ckQualityReviews_DataArea CHECK (fldDataArea IN ('static', 'price', 'series', 'curve', 'esg')),
    CONSTRAINT ckQualityReviews_Level CHECK (fldLevel IN (0, 1, 2, 3)),
    CONSTRAINT ckQualityReviews_Period CHECK (fldToDate >= fldFromDate)
) COMMENT = 'Reviews of silver data. The latest review after fldRecorded counts';

-- Users and rights

USE fimalib_user;

CREATE TABLE tblUsers (
    pkUserID BIGINT NOT NULL AUTO_INCREMENT,
    fldUserKind VARCHAR(32) COLLATE utf8mb4_bin NOT NULL,
    fldDisplayName VARCHAR(256) NULL,
    fldEMail VARCHAR(256) NULL,
    fldPasswordHash VARCHAR(256) COLLATE utf8mb4_bin NULL COMMENT 'local accounts only',
    fldCreated DATETIME(6) NOT NULL,
    fldConfirmed DATETIME(6) NULL,
    fldDeleted DATETIME(6) NULL COMMENT 'UTC, personal data is empty from then on',
    PRIMARY KEY (pkUserID),
    CONSTRAINT ckUsers_UserKind CHECK (fldUserKind IN ('person', 'technical', 'guest', 'emergency'))
) COMMENT = 'Persons and technical accounts';

CREATE TABLE tblUserIdentities (
    pkIdentityID BIGINT NOT NULL AUTO_INCREMENT,
    fkUserID BIGINT NOT NULL,
    fldIssuer VARCHAR(256) COLLATE utf8mb4_bin NOT NULL,
    fldSubject VARCHAR(256) COLLATE utf8mb4_bin NOT NULL COMMENT 'stable identifier at the issuer',
    fldLinked DATETIME(6) NOT NULL,
    PRIMARY KEY (pkIdentityID),
    UNIQUE KEY uqUserIdentities (fldIssuer, fldSubject),
    CONSTRAINT fkUserIdentities_UserID FOREIGN KEY (fkUserID) REFERENCES tblUsers (pkUserID)
) COMMENT = 'Logins of a user at AD, LDAP, Microsoft and others';

CREATE TABLE tblGroups (
    pkGroupID BIGINT NOT NULL AUTO_INCREMENT,
    fldGroupName VARCHAR(256) NOT NULL,
    PRIMARY KEY (pkGroupID)
) COMMENT = 'User groups';

CREATE TABLE tblUserGroups (
    pkfkUserID BIGINT NOT NULL,
    pkfkGroupID BIGINT NOT NULL,
    PRIMARY KEY (pkfkUserID, pkfkGroupID),
    CONSTRAINT fkUserGroups_UserID FOREIGN KEY (pkfkUserID) REFERENCES tblUsers (pkUserID),
    CONSTRAINT fkUserGroups_GroupID FOREIGN KEY (pkfkGroupID) REFERENCES tblGroups (pkGroupID)
) COMMENT = 'Members of the groups';

CREATE TABLE tblExternalGroups (
    pkExternalGroupID BIGINT NOT NULL AUTO_INCREMENT,
    fldIssuer VARCHAR(256) COLLATE utf8mb4_bin NOT NULL,
    fldExternalGroup VARCHAR(256) COLLATE utf8mb4_bin NOT NULL,
    fkGroupID BIGINT NOT NULL,
    PRIMARY KEY (pkExternalGroupID),
    CONSTRAINT fkExternalGroups_GroupID FOREIGN KEY (fkGroupID) REFERENCES tblGroups (pkGroupID)
) COMMENT = 'Maps groups of the customer to FiMaLib groups';

CREATE TABLE tblGroupRights (
    pkRightID BIGINT NOT NULL AUTO_INCREMENT,
    fkGroupID BIGINT NOT NULL,
    fldArea VARCHAR(32) COLLATE utf8mb4_bin NOT NULL,
    fldDataSourceID BIGINT NULL COMMENT 'only this source, empty = all sources without a licence of their own',
    fldAction VARCHAR(32) COLLATE utf8mb4_bin NOT NULL,
    fldMinQuality INT NOT NULL COMMENT '1 = bronze (raw data), 2 = silver, 3 = gold',
    PRIMARY KEY (pkRightID),
    CONSTRAINT fkGroupRights_GroupID FOREIGN KEY (fkGroupID) REFERENCES tblGroups (pkGroupID),
    CONSTRAINT ckGroupRights_Area CHECK (fldArea IN ('raw', 'static', 'price', 'curve', 'esg', 'portfolio', 'licence', 'script', 'user')),
    CONSTRAINT ckGroupRights_Action CHECK (fldAction IN ('read', 'write', 'confirm', 'run', 'manage')),
    CONSTRAINT ckGroupRights_MinQuality CHECK (fldMinQuality IN (1, 2, 3))
) COMMENT = 'Rights of a group. No row means no access';

CREATE TABLE tblAccessLog (
    pkAccessID BIGINT NOT NULL AUTO_INCREMENT,
    fldUserID BIGINT NOT NULL,
    fldTime DATETIME(6) NOT NULL COMMENT 'UTC',
    fldDataSourceID BIGINT NOT NULL,
    fldUsage VARCHAR(32) COLLATE utf8mb4_bin NOT NULL COMMENT 'display, calculate, export',
    fldRows INT NOT NULL,
    fldObject TEXT NULL,
    PRIMARY KEY (pkAccessID),
    INDEX ixAccessLog (fldDataSourceID, fldTime)
) COMMENT = 'Access to and export of licensed data';

USE fimalib_static;

CREATE TABLE tblVersions (
    pkSchemaName VARCHAR(32) COLLATE utf8mb4_bin NOT NULL,
    fldMajorVersion INT NOT NULL,
    fldMinorVersion INT NOT NULL,
    fldRelease INT NOT NULL,
    PRIMARY KEY (pkSchemaName),
    CONSTRAINT ckVersions_SchemaName CHECK (pkSchemaName IN ('raw', 'static', 'data', 'user'))
) COMMENT = 'Schema version of each database';

SET FOREIGN_KEY_CHECKS = 1;

-- Reference data shipped with FiMaLib

USE fimalib_static;

-- The numbers are the same in every installation and must never change.
INSERT INTO tblInstrumentTypes (pkInstrumentTypeID, fkParentInstrumentTypeID, fldInstrumentTypeName, fldFamily, fldTableName, fldSinceVersion) VALUES
    (1, NULL, 'Party', 'party', NULL, '1.0.0'),
    (2, 1, 'Country', 'party', 'tblCountries', '1.0.0'),
    (3, 1, 'Legal entity', 'party', 'tblLegalEntities', '1.0.0'),
    (10, NULL, 'Market quantity', 'market', NULL, '1.0.0'),
    (11, 10, 'Currency', 'market', 'tblCurrencies', '1.0.0'),
    (12, 10, 'Reference rate or index', 'market', 'tblReferenceRates', '1.0.0'),
    (13, 10, 'Curve', 'market', 'tblCurves', '1.0.0'),
    (20, NULL, 'Financial instrument', 'instrument', NULL, '1.0.0'),
    (21, 20, 'Bond', 'instrument', 'tblBonds', '1.0.0'),
    (22, 20, 'Loan', 'instrument', 'tblLegs', '1.0.0'),
    (23, 20, 'Swap', 'instrument', 'tblLegs', '1.0.0');

INSERT INTO tblCodeValues (pkCodeList, pkCode, pkLanguage, fldLabel, fldClassName) VALUES
    ('daycount', '30E_360', 'en', '30E/360 (ISMA)', 'org.fimalib.calc.cal.daycount.D30E_360_ISMA'),
    ('daycount', '30EP_360', 'en', '30E+/360', 'org.fimalib.calc.cal.daycount.D30EP_360'),
    ('daycount', '30U_360', 'en', '30U/360 (SIA)', 'org.fimalib.calc.cal.daycount.D30U_360_SIA'),
    ('daycount', '30_360', 'en', '30/360 (ISDA)', 'org.fimalib.calc.cal.daycount.D30_360_ISDA'),
    ('daycount', 'ACT_360', 'en', 'Act/360', 'org.fimalib.calc.cal.daycount.DAct_360'),
    ('daycount', 'ACT_364', 'en', 'Act/364', 'org.fimalib.calc.cal.daycount.DAct_364'),
    ('daycount', 'ACT_365', 'en', 'Act/365', 'org.fimalib.calc.cal.daycount.DAct_365'),
    ('daycount', 'ACT_ACT', 'en', 'Act/Act', 'org.fimalib.calc.cal.daycount.DAct_Act'),
    ('daycount', 'ACT_ACT_ICMA', 'en', 'Act/Act (ICMA)', 'org.fimalib.calc.cal.daycount.DAct_Act_ICMA');

-- Last statement: a missing row means that the installation was not completed.
INSERT INTO tblVersions (pkSchemaName, fldMajorVersion, fldMinorVersion, fldRelease) VALUES
    ('raw', 1, 0, 0),
    ('static', 1, 0, 0),
    ('data', 1, 0, 0),
    ('user', 1, 0, 0);
