-- Role for the FiMaLib application, for schema 1.0.0. Run after schema-1.0.0.sql.
--
-- Prices, values, raw data, reviews and the access log are append only: the
-- application can add rows but neither change nor delete them. No DROP and no
-- TRUNCATE anywhere, because both would bypass the audit triggers.
--
-- Deleting licensed data at the end of a contract needs an administrator.
--
-- Then create the account, with a password of your own:
--   CREATE USER fimalib@localhost IDENTIFIED BY '...';
--   GRANT fimalib_app TO fimalib@localhost;
--   SET DEFAULT ROLE fimalib_app FOR fimalib@localhost;

CREATE ROLE fimalib_app;

-- Append only
GRANT SELECT, INSERT ON fimalib_raw.tblRawDeliveries TO fimalib_app;
GRANT SELECT, INSERT ON fimalib_raw.tblRawRecords TO fimalib_app;
GRANT SELECT, INSERT ON fimalib_raw.tblRawResults TO fimalib_app;
GRANT SELECT, INSERT ON fimalib_data.tblPriceObservations TO fimalib_app;
GRANT SELECT, INSERT ON fimalib_data.tblObservationFlags TO fimalib_app;
GRANT SELECT, INSERT ON fimalib_data.tblSeriesValues TO fimalib_app;
GRANT SELECT, INSERT ON fimalib_data.tblCurveSnapshots TO fimalib_app;
GRANT SELECT, INSERT ON fimalib_data.tblCurvePoints TO fimalib_app;
GRANT SELECT, INSERT ON fimalib_data.tblCurveParameters TO fimalib_app;
GRANT SELECT, INSERT ON fimalib_data.tblRunInputs TO fimalib_app;
GRANT SELECT, INSERT ON fimalib_static.tblQualityReviews TO fimalib_app;
GRANT SELECT, INSERT ON fimalib_user.tblAccessLog TO fimalib_app;

-- A run is completed after it has started
GRANT SELECT, INSERT, UPDATE ON fimalib_data.tblRuns TO fimalib_app;

-- Shipped with FiMaLib, read only
GRANT SELECT ON fimalib_static.tblInstrumentTypes TO fimalib_app;
GRANT SELECT ON fimalib_static.tblCodeValues TO fimalib_app;
GRANT SELECT ON fimalib_static.tblVersions TO fimalib_app;

-- Maintained by the application
GRANT SELECT, INSERT, UPDATE, DELETE ON fimalib_static.tblDataSources TO fimalib_app;
GRANT SELECT, INSERT, UPDATE, DELETE ON fimalib_static.tblSourcePriorities TO fimalib_app;
GRANT SELECT, INSERT, UPDATE, DELETE ON fimalib_static.tblLicences TO fimalib_app;
GRANT SELECT, INSERT, UPDATE, DELETE ON fimalib_static.tblLicenceSources TO fimalib_app;
GRANT SELECT, INSERT, UPDATE, DELETE ON fimalib_static.tblLicenceUsages TO fimalib_app;
GRANT SELECT, INSERT, UPDATE, DELETE ON fimalib_static.tblLicenceGroups TO fimalib_app;
GRANT SELECT, INSERT, UPDATE, DELETE ON fimalib_static.tblDocuments TO fimalib_app;
GRANT SELECT, INSERT, UPDATE, DELETE ON fimalib_static.tblInstruments TO fimalib_app;
GRANT SELECT, INSERT, UPDATE, DELETE ON fimalib_static.tblInstrumentNames TO fimalib_app;
GRANT SELECT, INSERT, UPDATE, DELETE ON fimalib_static.tblInstrumentCodeTypes TO fimalib_app;
GRANT SELECT, INSERT, UPDATE, DELETE ON fimalib_static.tblInstrumentCodes TO fimalib_app;
GRANT SELECT, INSERT, UPDATE, DELETE ON fimalib_static.tblInstrumentRelations TO fimalib_app;
GRANT SELECT, INSERT, UPDATE, DELETE ON fimalib_static.tblCountries TO fimalib_app;
GRANT SELECT, INSERT, UPDATE, DELETE ON fimalib_static.tblCurrencies TO fimalib_app;
GRANT SELECT, INSERT, UPDATE, DELETE ON fimalib_static.tblLegalEntities TO fimalib_app;
GRANT SELECT, INSERT, UPDATE, DELETE ON fimalib_static.tblVenues TO fimalib_app;
GRANT SELECT, INSERT, UPDATE, DELETE ON fimalib_static.tblCalendars TO fimalib_app;
GRANT SELECT, INSERT, UPDATE, DELETE ON fimalib_static.tblHolidayRules TO fimalib_app;
GRANT SELECT, INSERT, UPDATE, DELETE ON fimalib_static.tblCalendarExceptions TO fimalib_app;
GRANT SELECT, INSERT, UPDATE, DELETE ON fimalib_static.tblBonds TO fimalib_app;
GRANT SELECT, INSERT, UPDATE, DELETE ON fimalib_static.tblIssuances TO fimalib_app;
GRANT SELECT, INSERT, UPDATE, DELETE ON fimalib_static.tblLegs TO fimalib_app;
GRANT SELECT, INSERT, UPDATE, DELETE ON fimalib_static.tblLegPeriods TO fimalib_app;
GRANT SELECT, INSERT, UPDATE, DELETE ON fimalib_static.tblLegNotionals TO fimalib_app;
GRANT SELECT, INSERT, UPDATE, DELETE ON fimalib_static.tblExerciseRights TO fimalib_app;
GRANT SELECT, INSERT, UPDATE, DELETE ON fimalib_static.tblReferenceRates TO fimalib_app;
GRANT SELECT, INSERT, UPDATE, DELETE ON fimalib_static.tblSnapTimes TO fimalib_app;
GRANT SELECT, INSERT, UPDATE, DELETE ON fimalib_data.tblSeries TO fimalib_app;
GRANT SELECT, INSERT, UPDATE, DELETE ON fimalib_static.tblSeriesSelections TO fimalib_app;
GRANT SELECT, INSERT, UPDATE, DELETE ON fimalib_static.tblSeriesSelectionRules TO fimalib_app;
GRANT SELECT, INSERT, UPDATE, DELETE ON fimalib_static.tblCurves TO fimalib_app;
GRANT SELECT, INSERT, UPDATE, DELETE ON fimalib_static.tblProcedures TO fimalib_app;
GRANT SELECT, INSERT, UPDATE, DELETE ON fimalib_static.tblProcedureVersions TO fimalib_app;
GRANT SELECT, INSERT, UPDATE, DELETE ON fimalib_static.tblJobs TO fimalib_app;
GRANT SELECT, INSERT, UPDATE, DELETE ON fimalib_user.tblUsers TO fimalib_app;
GRANT SELECT, INSERT, UPDATE, DELETE ON fimalib_user.tblUserIdentities TO fimalib_app;
GRANT SELECT, INSERT, UPDATE, DELETE ON fimalib_user.tblGroups TO fimalib_app;
GRANT SELECT, INSERT, UPDATE, DELETE ON fimalib_user.tblUserGroups TO fimalib_app;
GRANT SELECT, INSERT, UPDATE, DELETE ON fimalib_user.tblExternalGroups TO fimalib_app;
GRANT SELECT, INSERT, UPDATE, DELETE ON fimalib_user.tblGroupRights TO fimalib_app;
