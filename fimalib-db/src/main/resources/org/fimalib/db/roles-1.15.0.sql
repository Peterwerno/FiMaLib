-- Rights of the role fimalib_app on the tables that are new in schema 1.15.0.
-- Run after schema-1.15.0.sql.

GRANT SELECT, INSERT, UPDATE, DELETE ON fimalib_static.tblSectors TO fimalib_app;
GRANT SELECT, INSERT, UPDATE, DELETE ON fimalib_static.tblSectorMembers TO fimalib_app;
