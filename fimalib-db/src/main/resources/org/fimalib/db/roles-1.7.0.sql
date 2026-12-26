-- Rights of the role fimalib_app on the tables that are new in schema 1.7.0.
-- Run after roles-1.6.0.sql and schema-1.7.0.sql.

GRANT SELECT, INSERT, UPDATE ON fimalib_static.tblPortfolios TO fimalib_app;
GRANT SELECT, INSERT, UPDATE, DELETE ON fimalib_static.tblPortfolioRights TO fimalib_app;
GRANT SELECT, INSERT, UPDATE ON fimalib_static.tblContracts TO fimalib_app;

-- Append only
GRANT SELECT, INSERT ON fimalib_data.tblPortfolioTransactions TO fimalib_app;
