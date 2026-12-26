-- FiMaLib database schema 1.10.0: upgrade from 1.9.0 (static 1.9.0 to 1.10.0,
-- data 1.2.0 to 1.3.0).
--
-- Economic indicators of countries, such as GDP and inflation. Run
-- roles-1.10.0.sql afterwards, there are new tables. Fails without changing
-- anything if the installed version is not 1.9.0.

USE fimalib_static;

-- Fails with "Duplicate entry 'static'" if the version is not 1.9.
INSERT INTO tblVersions
SELECT * FROM tblVersions WHERE pkSchemaName = 'static' AND (fldMajorVersion <> 1 OR fldMinorVersion <> 9);

CREATE TABLE tblIndicators (
    pkIndicatorID BIGINT NOT NULL AUTO_INCREMENT COMMENT 'below 1000: shipped with FiMaLib, the same in every installation',
    fldIndicatorCode VARCHAR(32) COLLATE utf8mb4_bin NOT NULL COMMENT 'e.g. GDP_USD, independent of the source',
    fldIndicatorName VARCHAR(256) NOT NULL,
    fldCategory VARCHAR(32) COLLATE utf8mb4_bin NOT NULL,
    fldUnit VARCHAR(32) COLLATE utf8mb4_bin NOT NULL COMMENT 'like tblSeries, rate: 0.05 = 5 %',
    fldCurrencyCode VARCHAR(32) COLLATE utf8mb4_bin NULL COMMENT 'ISO 4217, only for amounts',
    fldDefinition TEXT NOT NULL,
    PRIMARY KEY (pkIndicatorID),
    UNIQUE KEY uqIndicators_IndicatorCode (fldIndicatorCode),
    CONSTRAINT ckIndicators_Category CHECK (fldCategory IN ('nationalAccounts', 'prices', 'labour', 'population', 'government', 'external', 'money')),
    CONSTRAINT ckIndicators_Unit CHECK (fldUnit IN ('rate', 'amount', 'index', 'count', 'internationalDollar', 'localPerUSD', 'years')),
    CONSTRAINT ckIndicators_Currency CHECK ((fldUnit = 'amount') = (fldCurrencyCode IS NOT NULL))
) AUTO_INCREMENT = 1000 COMMENT = 'Economic indicators, independent of the source and the country';

CREATE TABLE tblIndicatorSources (
    pkfkIndicatorID BIGINT NOT NULL,
    pkfkDataSourceID BIGINT NOT NULL,
    fldSourceKey VARCHAR(256) COLLATE utf8mb4_bin NOT NULL COMMENT 'key of the indicator at the source',
    fldSourceName TEXT NOT NULL COMMENT 'name of the indicator at the source',
    fldDefinition TEXT NULL COMMENT 'definition of the source',
    fldOriginalSource TEXT NULL COMMENT 'who collected the data, belongs to the credit line',
    fkRawRecordID UUID NULL COMMENT 'raw record this row was made from',
    PRIMARY KEY (pkfkIndicatorID, pkfkDataSourceID),
    CONSTRAINT fkIndicatorSources_IndicatorID FOREIGN KEY (pkfkIndicatorID) REFERENCES tblIndicators (pkIndicatorID),
    CONSTRAINT fkIndicatorSources_DataSourceID FOREIGN KEY (pkfkDataSourceID) REFERENCES tblDataSources (pkDataSourceID),
    CONSTRAINT fkIndicatorSources_RawRecordID FOREIGN KEY (fkRawRecordID) REFERENCES fimalib_raw.tblRawRecords (pkRawRecordID)
) COMMENT = 'Definition and origin of an indicator at each source';

INSERT INTO tblIndicators (pkIndicatorID, fldIndicatorCode, fldIndicatorName, fldCategory, fldUnit, fldCurrencyCode, fldDefinition) VALUES
    (1, 'GDP_USD', 'Gross domestic product', 'nationalAccounts', 'amount', 'USD', 'GDP at current market prices, converted with the official exchange rate'),
    (2, 'GDP_PPP', 'Gross domestic product, purchasing power parity', 'nationalAccounts', 'internationalDollar', NULL, 'GDP at current prices, converted with purchasing power parities'),
    (3, 'GDP_GROWTH', 'Growth of the gross domestic product', 'nationalAccounts', 'rate', NULL, 'Change of the real GDP against the previous year'),
    (4, 'GDP_PER_CAPITA_USD', 'Gross domestic product per capita', 'nationalAccounts', 'amount', 'USD', 'GDP at current market prices, converted with the official exchange rate, per inhabitant'),
    (5, 'GDP_PER_CAPITA_PPP', 'Gross domestic product per capita, purchasing power parity', 'nationalAccounts', 'internationalDollar', NULL, 'GDP at current prices, converted with purchasing power parities, per inhabitant'),
    (6, 'GDP_PER_CAPITA_GROWTH', 'Growth of the gross domestic product per capita', 'nationalAccounts', 'rate', NULL, 'Change of the real GDP per inhabitant against the previous year'),
    (7, 'INVESTMENT', 'Investment', 'nationalAccounts', 'rate', NULL, 'Gross capital formation as a share of GDP'),
    (8, 'GROSS_SAVINGS', 'Gross savings', 'nationalAccounts', 'rate', NULL, 'Gross savings as a share of GDP'),
    (9, 'AGRICULTURE_SHARE', 'Agriculture', 'nationalAccounts', 'rate', NULL, 'Value added of agriculture, forestry and fishing as a share of GDP'),
    (10, 'INDUSTRY_SHARE', 'Industry', 'nationalAccounts', 'rate', NULL, 'Value added of industry including construction as a share of GDP'),
    (11, 'SERVICES_SHARE', 'Services', 'nationalAccounts', 'rate', NULL, 'Value added of services as a share of GDP'),
    (12, 'INFLATION', 'Inflation, consumer prices', 'prices', 'rate', NULL, 'Change of the consumer price index against the previous year, annual averages'),
    (13, 'CPI', 'Consumer price index', 'prices', 'index', NULL, 'Annual average of the consumer price index. The base year is defined by the source'),
    (14, 'GDP_DEFLATOR_GROWTH', 'Inflation, GDP deflator', 'prices', 'rate', NULL, 'Change of the GDP deflator against the previous year'),
    (15, 'UNEMPLOYMENT', 'Unemployment', 'labour', 'rate', NULL, 'Unemployed as a share of the labour force'),
    (16, 'YOUTH_UNEMPLOYMENT', 'Youth unemployment', 'labour', 'rate', NULL, 'Unemployed as a share of the labour force aged 15 to 24'),
    (17, 'LABOUR_PARTICIPATION', 'Labour force participation', 'labour', 'rate', NULL, 'Labour force as a share of the population aged 15 and older'),
    (18, 'POPULATION', 'Population', 'population', 'count', NULL, 'Number of inhabitants in the middle of the year'),
    (19, 'POPULATION_GROWTH', 'Growth of the population', 'population', 'rate', NULL, 'Change of the population against the previous year'),
    (20, 'POPULATION_65_PLUS', 'Population aged 65 and older', 'population', 'rate', NULL, 'Inhabitants aged 65 and older as a share of the population'),
    (21, 'LIFE_EXPECTANCY', 'Life expectancy at birth', 'population', 'years', NULL, 'Expected years of life of a newborn at the mortality of the year'),
    (22, 'CENTRAL_GOVERNMENT_DEBT', 'Debt of the central government', 'government', 'rate', NULL, 'Debt of the central government as a share of GDP, without states, municipalities and social security'),
    (23, 'CENTRAL_GOVERNMENT_BALANCE', 'Balance of the central government', 'government', 'rate', NULL, 'Net lending (+) or net borrowing (-) as a share of GDP'),
    (24, 'CENTRAL_GOVERNMENT_REVENUE', 'Revenue of the central government', 'government', 'rate', NULL, 'Revenue without grants as a share of GDP'),
    (25, 'CENTRAL_GOVERNMENT_TAXES', 'Tax revenue of the central government', 'government', 'rate', NULL, 'Tax revenue as a share of GDP'),
    (26, 'GOVERNMENT_CONSUMPTION', 'Government consumption', 'government', 'rate', NULL, 'Final consumption expenditure of the general government as a share of GDP'),
    (27, 'CURRENT_ACCOUNT', 'Current account balance', 'external', 'rate', NULL, 'Current account balance as a share of GDP'),
    (28, 'EXPORTS', 'Exports', 'external', 'rate', NULL, 'Exports of goods and services as a share of GDP'),
    (29, 'IMPORTS', 'Imports', 'external', 'rate', NULL, 'Imports of goods and services as a share of GDP'),
    (30, 'FDI_INFLOWS', 'Foreign direct investment, net inflows', 'external', 'rate', NULL, 'Net inflows of foreign direct investment as a share of GDP'),
    (31, 'RESERVES_USD', 'International reserves', 'external', 'amount', 'USD', 'Reserves of the monetary authorities including gold'),
    (32, 'EXTERNAL_DEBT', 'External debt', 'external', 'rate', NULL, 'External debt as a share of the gross national income'),
    (33, 'EXCHANGE_RATE_USD', 'Exchange rate to the US dollar', 'money', 'localPerUSD', NULL, 'Units of the local currency for one US dollar, annual average of the official rate'),
    (34, 'LENDING_RATE', 'Lending rate', 'money', 'rate', NULL, 'Interest rate of banks for loans to the private sector'),
    (35, 'REAL_INTEREST_RATE', 'Real interest rate', 'money', 'rate', NULL, 'Lending rate adjusted for the change of the GDP deflator'),
    (36, 'BROAD_MONEY', 'Broad money', 'money', 'rate', NULL, 'Broad money as a share of GDP'),
    (37, 'PRIVATE_CREDIT', 'Credit to the private sector', 'money', 'rate', NULL, 'Domestic credit to the private sector as a share of GDP');

ALTER TABLE fimalib_data.tblSeries
    ADD fkIndicatorID BIGINT NULL COMMENT 'economic indicators: which one, fkInstrumentID is the country or group' AFTER fldMeasure,
    ADD UNIQUE KEY uqSeries_Indicator (fkIndicatorID, fkInstrumentID, fkDataSourceID, fldFrequency),
    ADD CONSTRAINT fkSeries_IndicatorID FOREIGN KEY (fkIndicatorID) REFERENCES fimalib_static.tblIndicators (pkIndicatorID),
    ADD CONSTRAINT ckSeries_Indicator CHECK ((fldMeasure = 'indicator') = (fkIndicatorID IS NOT NULL)),
    DROP CONSTRAINT ckSeries_Unit,
    ADD CONSTRAINT ckSeries_Unit CHECK (fldUnit IN ('rate', 'percentOfNominal', 'perUnit', 'amount', 'index', 'count',
        'internationalDollar', 'localPerUSD', 'years'));

-- Last statement: any other version means that the upgrade was not completed.
UPDATE tblVersions SET fldMinorVersion = if(pkSchemaName = 'static', 10, 3) WHERE pkSchemaName IN ('static', 'data');
