# FiMaLib DB

The database schema of FiMaLib for MariaDB 10.11 or later, and `BondReader`, which reads bonds with their market conventions.

| File | Contents |
| --- | --- |
| [`schema-1.0.0.sql`](src/main/resources/org/fimalib/db/schema-1.0.0.sql) | Databases, tables and the reference data shipped with FiMaLib |
| [`roles-1.0.0.sql`](src/main/resources/org/fimalib/db/roles-1.0.0.sql) | Role `fimalib_app` with the rights of the application |
| [`schema-1.1.0.sql`](src/main/resources/org/fimalib/db/schema-1.1.0.sql) | Upgrade: market conventions and the calendars they need |
| [`roles-1.1.0.sql`](src/main/resources/org/fimalib/db/roles-1.1.0.sql) | Rights of the role on the new tables |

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
    mariadb --default-character-set=utf8mb4 -u root -p < schema-1.1.0.sql
    mariadb --default-character-set=utf8mb4 -u root -p < roles-1.1.0.sql

To upgrade an installation of version 1.0.0, make a backup and run only the last two. The import needs version 1.1.0.

The first script never drops or overwrites anything. It stops at once if `fimalib_raw` already exists. Check that it was completed:

    SELECT * FROM fimalib_static.tblVersions;

This must return four rows, with version 1.1.0 for `static` and 1.0.0 for the others. The comment in `roles-1.0.0.sql` shows how to create the account for the application.

## Market conventions

A bond refers to a convention such as `DE_GOVT` with `tblBonds.fkConventionID`. `tblConventionRules` has its rules, each from a first trade date until the next rule starts:

| Convention | From | Settlement | Yield |
| --- | --- | --- | --- |
| `DE_GOVT` | 1999-01-01 | T+3 | compounded (ICMA) |
| | 2014-10-06 | T+2 | |
| | 2027-10-11 | T+1 | |
| `DE_BILL` | 2014-10-06 | T+2 | simple interest, Act/360 |
| | 2027-10-11 | T+1 | |
| `US_GOVT` | 1979-01-01 | T+1 | compounded, simple interest in the last coupon period |
| `US_BILL` | 1979-01-01 | T+1 | investment rate of the US Treasury |

    BondReader reader = new BondReader(connection);
    Bond bond = reader.readBond(instrumentId, sourceId);
    MarketConvention convention = reader.readConvention(instrumentId, sourceId);
    double yield = bond.getYieldOfTrade(LocalDate.of(2026, 12, 23), 95.18, convention);

- **The trade date decides**, not the date of the calculation. A trade of 23 December 2026 is settled in T+2 whenever it is calculated.
- **A change of the market is a new row** with its first trade date. It can be entered in advance. Existing rows are only changed if they were wrong, because this changes past results.
- **Terms of a bond do not follow the market.** Daycount convention and frequency are in `tblLegs`. If they are empty, the rule at the start of interest provides them, and they stay the same for the life of the bond.
- **Irregular coupons:** `fldFirstPayment` in `tblLegs` is needed for a long first coupon, `fldLastRegularPayment` (the coupon date before the last coupon) for a short or long last coupon. A bond that only pays at maturity has its interest start there.
- **Exceptions:** `fldSettlementDays` and `fkSettlementCalendarID` in `tblBonds` take precedence at all times. Leave them empty unless the bond always differs. If the difference changes over time, create a convention for it.
- **A date before the first rule is an error.** FiMaLib does not guess.

Limits of the rules shipped with FiMaLib: `DE_GOVT` describes OTC trading, trades on German exchanges were already settled in T+2 before October 2014. New issues bought in a syndicate or before the issue date have their own settlement date. When T+1 was introduced for US Treasuries has not been researched. `US_FED` has the holidays of the Federal Reserve Banks. On Good Friday and some other days they are open while SIFMA recommends that the market closes.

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
