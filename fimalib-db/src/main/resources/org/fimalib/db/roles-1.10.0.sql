-- Rights of the role fimalib_app on the tables that are new in schema 1.10.0.
-- Run after schema-1.10.0.sql.

GRANT SELECT, INSERT, UPDATE ON fimalib_static.tblIndicators TO fimalib_app;
GRANT SELECT, INSERT, UPDATE ON fimalib_static.tblIndicatorSources TO fimalib_app;
