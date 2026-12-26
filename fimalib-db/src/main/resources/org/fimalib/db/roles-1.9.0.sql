-- Rights of the role fimalib_app on the tables that are new in schema 1.9.0.
-- Run after roles-1.7.0.sql and schema-1.9.0.sql.

GRANT SELECT, INSERT, UPDATE, DELETE ON fimalib_static.tblCountryGroups TO fimalib_app;
GRANT SELECT, INSERT, UPDATE, DELETE ON fimalib_static.tblCountryGroupMembers TO fimalib_app;
