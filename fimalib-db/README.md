# FiMaLib DB

The database schema of FiMaLib for MariaDB 10.11 or later.

| File | Contents |
| --- | --- |
| [`schema-1.0.0.sql`](src/main/resources/org/fimalib/db/schema-1.0.0.sql) | Databases, tables and the reference data shipped with FiMaLib |
| [`roles-1.0.0.sql`](src/main/resources/org/fimalib/db/roles-1.0.0.sql) | Role `fimalib_app` with the rights of the application |

## Databases

| Database | Contents |
| --- | --- |
| `fimalib_raw` | Bronze: every delivery of a source, unchanged |
| `fimalib_static` | Instruments, bonds, calendars, sources, licences, procedures, reviews |
| `fimalib_data` | Prices, time series, curves, runs |
| `fimalib_user` | Users, groups, rights, access log |

Version 1.0.0 covers government bonds, prices, time series, curves, licences, data quality, runs and users. ESG, portfolios, results, ratings and further products follow in later versions.

## Installation

    cd fimalib-db/src/main/resources/org/fimalib/db
    mariadb --default-character-set=utf8mb4 -u root -p < schema-1.0.0.sql
    mariadb --default-character-set=utf8mb4 -u root -p < roles-1.0.0.sql

The script never drops or overwrites anything. It stops at once if `fimalib_raw` already exists. Check that it was completed:

    SELECT * FROM fimalib_static.tblVersions;

This must return four rows. The comment in `roles-1.0.0.sql` shows how to create the account for the application.

## Rules for writing to the database

- **Append only:** Prices, values, curves, raw data and reviews are never changed. A correction is a new row with the next version and its own `fldRecorded`. The role `fimalib_app` enforces this.
- **Quality:** Bronze is the raw data in `fimalib_raw`. Rows in `fimalib_static` and `fimalib_data` are silver, or gold after a review with level 3 in `tblQualityReviews`. A review covers only what was recorded before it. FiMaLib has to check that the reviewer is a different person, the database does not.
- **Licences:** A source without a valid licence is not accessible, and a usage without a row is forbidden. The database stores these rules, FiMaLib has to apply them.
- **References without foreign key:** `tblPriceObservations`, `tblObservationFlags` and `tblSeriesValues` have none, because MariaDB does not support them on partitioned tables. References to users and groups have none either. The import has to check them.
- **Keys:** Numbers (`pk...ID`) are valid in one installation only. `fldUUID` identifies a row everywhere. UUIDs that are the key of large tables should be time ordered (version 7), so that new rows are added at the end.
- **Times** are UTC, dates are local dates of the market.
- **Partitions:** Prices and time series values have a partition for each year up to 2030. Add later years with `ALTER TABLE ... REORGANIZE PARTITION pMax` before they start.

## Tests

The tests install the schema on a real MariaDB server and need an account that may create databases and roles. They are skipped if `FIMALIB_TEST_DB_URL` is not set. They refuse to run on a server that already has a FiMaLib database, and delete what they created.

    docker run -d --name fimalib-test -e MARIADB_ROOT_PASSWORD=test -p 3307:3306 mariadb:11.8
    export FIMALIB_TEST_DB_URL='jdbc:mariadb://localhost:3307/?user=root&password=test'
    mvn verify
