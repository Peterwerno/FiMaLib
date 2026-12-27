-- Rights of the role fimalib_app on the tables that are new in schema 1.16.0.
-- Run after schema-1.16.0.sql.

GRANT SELECT, INSERT, UPDATE, DELETE ON fimalib_static.tblCountrySuccessors TO fimalib_app;
GRANT SELECT, INSERT, UPDATE, DELETE ON fimalib_static.tblPlaces TO fimalib_app;
GRANT SELECT, INSERT, UPDATE, DELETE ON fimalib_static.tblPlaceCountries TO fimalib_app;
GRANT SELECT, INSERT, UPDATE, DELETE ON fimalib_static.tblEntitySeats TO fimalib_app;
GRANT SELECT ON fimalib_static.vwEntityCountries TO fimalib_app;
