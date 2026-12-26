-- Rights of the role fimalib_app on the tables that are new in schema 1.5.0.
-- Run after roles-1.1.0.sql and schema-1.5.0.sql.

GRANT SELECT, INSERT, UPDATE, DELETE ON fimalib_static.tblShares TO fimalib_app;
GRANT SELECT, INSERT, UPDATE, DELETE ON fimalib_static.tblInstrumentEvents TO fimalib_app;
