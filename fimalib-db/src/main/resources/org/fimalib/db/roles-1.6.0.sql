-- Rights of the role fimalib_app on the table that is new in schema 1.6.0.
-- Run after roles-1.5.0.sql and schema-1.6.0.sql.

GRANT SELECT, INSERT, UPDATE, DELETE ON fimalib_static.tblSwapRules TO fimalib_app;
