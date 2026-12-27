# FiMaLib DB

The database schema of FiMaLib for MariaDB 10.11 or later, `BondReader`, which reads bonds with their market conventions, and `SwapConventionReader` for the conventions of swaps.

| File | Contents |
| --- | --- |
| [`schema-1.0.0.sql`](src/main/resources/org/fimalib/db/schema-1.0.0.sql) | Databases, tables and the reference data shipped with FiMaLib |
| [`roles-1.0.0.sql`](src/main/resources/org/fimalib/db/roles-1.0.0.sql) | Role `fimalib_app` with the rights of the application |
| [`schema-1.1.0.sql`](src/main/resources/org/fimalib/db/schema-1.1.0.sql) | Upgrade: market conventions and the calendars they need |
| [`roles-1.1.0.sql`](src/main/resources/org/fimalib/db/roles-1.1.0.sql) | Rights of the role on the new tables |
| [`schema-1.2.0.sql`](src/main/resources/org/fimalib/db/schema-1.2.0.sql) | Upgrade: further daycount conventions and the calendar of Brazil |
| [`schema-1.3.0.sql`](src/main/resources/org/fimalib/db/schema-1.3.0.sql) | Upgrade: yield formula of auctions |
| [`schema-1.4.0.sql`](src/main/resources/org/fimalib/db/schema-1.4.0.sql) | Upgrade: source of the first interest payment |
| [`schema-1.5.0.sql`](src/main/resources/org/fimalib/db/schema-1.5.0.sql) | Upgrade: shares, dividends and splits |
| [`roles-1.5.0.sql`](src/main/resources/org/fimalib/db/roles-1.5.0.sql) | Rights of the role on the new tables |
| [`schema-1.6.0.sql`](src/main/resources/org/fimalib/db/schema-1.6.0.sql) | Upgrade: reference rates in euro and conventions of swaps |
| [`roles-1.6.0.sql`](src/main/resources/org/fimalib/db/roles-1.6.0.sql) | Rights of the role on the new table |
| [`schema-1.7.0.sql`](src/main/resources/org/fimalib/db/schema-1.7.0.sql) | Upgrade: portfolios with access rights, contracts and bookings |
| [`roles-1.7.0.sql`](src/main/resources/org/fimalib/db/roles-1.7.0.sql) | Rights of the role on the new tables |
| [`schema-1.8.0.sql`](src/main/resources/org/fimalib/db/schema-1.8.0.sql) | Upgrade: options, caps, floors and swaptions in portfolios |
| [`schema-1.9.0.sql`](src/main/resources/org/fimalib/db/schema-1.9.0.sql) | Upgrade: all countries, groups of countries, supranational issuers |
| [`roles-1.9.0.sql`](src/main/resources/org/fimalib/db/roles-1.9.0.sql) | Rights of the role on the new tables |
| [`schema-1.10.0.sql`](src/main/resources/org/fimalib/db/schema-1.10.0.sql) | Upgrade: economic indicators of countries |
| [`roles-1.10.0.sql`](src/main/resources/org/fimalib/db/roles-1.10.0.sql) | Rights of the role on the new tables |
| [`schema-1.11.0.sql`](src/main/resources/org/fimalib/db/schema-1.11.0.sql) | Upgrade: Maastricht debt and deficit, monthly consumer prices |
| [`schema-1.12.0.sql`](src/main/resources/org/fimalib/db/schema-1.12.0.sql) | Upgrade: consumer prices without tobacco |
| [`schema-1.13.0.sql`](src/main/resources/org/fimalib/db/schema-1.13.0.sql) | Upgrade: right to approve own data |
| [`schema-1.14.0.sql`](src/main/resources/org/fimalib/db/schema-1.14.0.sql) | Upgrade: valuation of inflation linked bonds |
| [`schema-1.15.0.sql`](src/main/resources/org/fimalib/db/schema-1.15.0.sql) | Upgrade: historical shares, sectors |
| [`roles-1.15.0.sql`](src/main/resources/org/fimalib/db/roles-1.15.0.sql) | Rights of the role on the new tables |
| [`schema-1.16.0.sql`](src/main/resources/org/fimalib/db/schema-1.16.0.sql) | Upgrade: former countries, places, seats of companies |
| [`roles-1.16.0.sql`](src/main/resources/org/fimalib/db/roles-1.16.0.sql) | Rights of the role on the new tables |

## Databases

| Database | Contents |
| --- | --- |
| `fimalib_raw` | Bronze: every delivery of a source, unchanged |
| `fimalib_static` | Instruments, bonds, shares, contracts, portfolios, calendars, sources, licences, procedures, reviews |
| `fimalib_data` | Prices, time series, curves, bookings of portfolios, runs |
| `fimalib_user` | Users, groups, rights, access log |

Version 1.0.0 covers government bonds, prices, time series, curves, licences, data quality, runs and users. ESG, results, ratings and further products follow in later versions.

## Installation

    cd fimalib-db/src/main/resources/org/fimalib/db
    mariadb --default-character-set=utf8mb4 -u root -p < schema-1.0.0.sql
    mariadb --default-character-set=utf8mb4 -u root -p < roles-1.0.0.sql
    mariadb --default-character-set=utf8mb4 -u root -p < schema-1.1.0.sql
    mariadb --default-character-set=utf8mb4 -u root -p < roles-1.1.0.sql
    mariadb --default-character-set=utf8mb4 -u root -p < schema-1.2.0.sql
    mariadb --default-character-set=utf8mb4 -u root -p < schema-1.3.0.sql
    mariadb --default-character-set=utf8mb4 -u root -p < schema-1.4.0.sql
    mariadb --default-character-set=utf8mb4 -u root -p < schema-1.5.0.sql
    mariadb --default-character-set=utf8mb4 -u root -p < roles-1.5.0.sql
    mariadb --default-character-set=utf8mb4 -u root -p < schema-1.6.0.sql
    mariadb --default-character-set=utf8mb4 -u root -p < roles-1.6.0.sql
    mariadb --default-character-set=utf8mb4 -u root -p < schema-1.7.0.sql
    mariadb --default-character-set=utf8mb4 -u root -p < roles-1.7.0.sql
    mariadb --default-character-set=utf8mb4 -u root -p < schema-1.8.0.sql
    mariadb --default-character-set=utf8mb4 -u root -p < schema-1.9.0.sql
    mariadb --default-character-set=utf8mb4 -u root -p < roles-1.9.0.sql
    mariadb --default-character-set=utf8mb4 -u root -p < schema-1.10.0.sql
    mariadb --default-character-set=utf8mb4 -u root -p < roles-1.10.0.sql
    mariadb --default-character-set=utf8mb4 -u root -p < schema-1.11.0.sql
    mariadb --default-character-set=utf8mb4 -u root -p < schema-1.12.0.sql
    mariadb --default-character-set=utf8mb4 -u root -p < schema-1.13.0.sql
    mariadb --default-character-set=utf8mb4 -u root -p < schema-1.14.0.sql
    mariadb --default-character-set=utf8mb4 -u root -p < schema-1.15.0.sql
    mariadb --default-character-set=utf8mb4 -u root -p < roles-1.15.0.sql
    mariadb --default-character-set=utf8mb4 -u root -p < schema-1.16.0.sql
    mariadb --default-character-set=utf8mb4 -u root -p < roles-1.16.0.sql

To upgrade an older installation, make a backup and run only the scripts after its version. The import and scripts with market data need version 1.4.0, those with shares 1.5.0, those with swaps 1.6.0. The import `shares` and every script with market data need 1.7.0, portfolios 1.8.0, `<bonds>` in scripts 1.9.0, the import `indicators` 1.10.0, the import `eurostat` 1.12.0, reviews 1.13.0, the imports of bonds and scripts with inflation linked bonds 1.14.0, the import `historydb` 1.16.0. `BondReader` needs 1.3.0 or later, for inflation linked bonds 1.14.0.

The first script never drops or overwrites anything. It stops at once if `fimalib_raw` already exists. Check that it was completed:

    SELECT * FROM fimalib_static.tblVersions;

This must return four rows, with version 1.16.0 for `static`, 1.3.0 for `data`, 1.1.0 for `user` and 1.0.0 for `raw`. The comment in `roles-1.0.0.sql` shows how to create the account for the application.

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
- **Auctions** can have their own formula in `fldAuctionYieldMethod`. If it is empty, `fldYieldMethod` applies. `US_GOVT` uses `simpleFirstPeriod`, because the US Treasury calculates the price from the yield with simple interest until the next coupon date (31 CFR 356, appendix B). `bond.getYieldOfAuction` and `bond.getCleanPriceOfAuction` need the auction date and the date of payment, which the issuer announces. `<bondYield>` and `<bondPrice>` in scripts always use the formula for trades.
- **A change of the market is a new row** with its first trade date. It can be entered in advance. Existing rows are only changed if they were wrong, because this changes past results.
- **Terms of a bond do not follow the market.** Daycount convention and frequency are in `tblLegs`. If they are empty, the rule at the start of interest provides them, and they stay the same for the life of the bond.
- **Irregular coupons:** `fldFirstPayment` in `tblLegs` is needed for a long first coupon, `fldLastRegularPayment` (the coupon date before the last coupon) for a short or long last coupon. A bond that only pays at maturity has its interest start there.
- **Exceptions:** `fldSettlementDays` and `fkSettlementCalendarID` in `tblBonds` take precedence at all times. Leave them empty unless the bond always differs. If the difference changes over time, create a convention for it.
- **A date before the first rule is an error.** FiMaLib does not guess.

Limits of the rules shipped with FiMaLib: `DE_GOVT` describes OTC trading, trades on German exchanges were already settled in T+2 before October 2014. New issues bought in a syndicate or before the issue date have their own settlement date. When T+1 was introduced for US Treasuries has not been researched. `US_FED` has the holidays of the Federal Reserve Banks. On Good Friday and some other days they are open while SIFMA recommends that the market closes.

## Inflation linked bonds

`BondReader` returns an `InflationLinkedBond` if the coupons are linked to a price index. Its terms are in these columns:

| Column | Contents |
| --- | --- |
| `tblLegPeriods.fkReferenceID`, `fldIndexLag` | Price index and its lag in months, 3 for Germany |
| `tblLegPeriods.fldIndexBase` | Reference index at the start, converted to the base year of the index and not rounded |
| `tblLegNotionals.fldIndexed`, `fldMinimumPrice` | Redemption with the index ratio, and its minimum: 100 means never below par |
| `tblReferenceRates.fkFormerID` | The same index with the former base year. Both have a value for the last month of the old one, which gives the factor |

Settlement dates that only need the former index are calculated with it, as the issuer did at the time. A bond without a base index is not valued.

## Countries and groups of countries

`tblCountries` has the 249 countries and territories of ISO 3166-1. `fldCountryCode` identifies every row:

| Rows | `fldCountryCode` | `fldISOCode` |
| --- | --- | --- |
| ISO 3166-1 | `DE` | `DE` |
| Kosovo, not in ISO 3166 | `XK`, in common use | empty |
| Seven historical countries, such as the GDR | four letters of ISO 3166-3, `DDDE` | empty |
| Seven countries before ISO 3166, such as the German Reich | a longer code of FiMaLib, `GERMAN_REICH` | empty |
| Supranational | `SNAT`, a code of FiMaLib | empty |

`fldCountryCode3` has the code with three letters (`DEU`, `XKX`). `fldExistsFrom` is only filled for historical countries and Germany, `fkSuccessorID` only if there is one main successor. All successors are in `tblCountrySuccessors`, with the kind `continued` if it is the same state under another name.

**Supranational issuers** such as the EIB or the World Bank are rows in `tblLegalEntities` with `fldEntityKind` `supranational`. Their `fkCountryID` is the entry `SNAT` and not the country of their head office, so that they form a group of their own in every breakdown by country. FiMaLib does not ship any issuers of this kind. `SNAT` is in no continent and no region.

**Groups** are in `tblCountryGroups`, their members with periods of validity in `tblCountryGroupMembers`. A country can be in any number of groups. FiMaLib ships:

- **Continents and regions** of UN M49, such as `EUROPE` and `WESTERN_EUROPE`. A country is in exactly one continent and at most one region. In M49, Cyprus and Turkey are in Asia, and Russia is in Europe. Mexico is in `CENTRAL_AMERICA`.
- **`EU`, `EURO_AREA` and `G7`** with all changes until December 2026. They only list the member states. Territories with a code of their own, such as French Guiana, are not listed, even if they are part of the EU.

- **`GERMANY`**, Germany through the whole time: the German Reich with its later territory before 1871, the occupation zones, the GDR and the Federal Republic.

The members of a group on a day:

    SELECT c.fldCountryCode FROM fimalib_static.tblCountryGroupMembers m
    JOIN fimalib_static.tblCountryGroups g ON g.pkfkInstrumentID = m.pkfkGroupID
    JOIN fimalib_static.tblCountries c ON c.pkfkInstrumentID = m.pkfkCountryID
    WHERE g.fldGroupCode = 'EU' AND m.pkStartDate <= '2020-02-01' AND (m.fldEndDate IS NULL OR m.fldEndDate >= '2020-02-01');

A group of your own:

    INSERT INTO fimalib_static.tblInstruments (fkInstrumentTypeID, fldDescription, fldOrigin, fldStatus) VALUES (4, 'Benelux', 'local', 'active');
    SET @group = LAST_INSERT_ID();
    INSERT INTO fimalib_static.tblCountryGroups (pkfkInstrumentID, fldGroupCode, fldGroupKind) VALUES (@group, 'BENELUX', 'custom');
    INSERT INTO fimalib_static.tblCountryGroupMembers (pkfkGroupID, pkfkCountryID, pkStartDate)
    SELECT @group, pkfkInstrumentID, '1000-01-01' FROM fimalib_static.tblCountries WHERE fldCountryCode IN ('BE', 'NL', 'LU');

If a country leaves a group, set `fldEndDate` to its last day. If it comes back, add a row. The database does not check that the periods of a country in a group do not overlap.

## Countries over time

The country of a company is not stored at the company and never at a price, because borders move. It follows from two facts, each with its period:

- **`tblEntitySeats`:** where a company or government had its seat. `fldBasis` is `name` if the place was only derived from the name of the company.
- **`tblPlaceCountries`:** which country governed a place. `fldStatus` is `regular`, `occupied`, `disputed` or `laterTerritory`. The last one is for German places before 1871: the country is `GERMAN_REICH`, although it did not exist yet. Show this to users as "later territory of the Reich". A gap means that the country is not recorded.

The single German states are issuers and no countries. The Kingdom of Prussia is a row in `tblLegalEntities` with `fldEntityKind` `government` and its seat in Berlin, so that its country is the German Reich, before 1871 with the status `laterTerritory`. FiMaLib does not ship these issuers.

`vwEntityCountries` combines both. The country of all companies on a day:

    SELECT i.fldDescription, c.fldCountryCode, v.fldStatus, v.fldBasis FROM fimalib_static.vwEntityCountries v
    JOIN fimalib_static.tblInstruments i ON i.pkInstrumentID = v.fkEntityID
    JOIN fimalib_static.tblCountries c ON c.pkfkInstrumentID = v.fkCountryID
    WHERE v.fldSeatKind = 'main' AND v.fldStartDate <= '1857-04-01' AND (v.fldEndDate IS NULL OR v.fldEndDate >= '1857-04-01');

Add a place with its countries, here Strasbourg:

    INSERT INTO fimalib_static.tblInstruments (fkInstrumentTypeID, fldDescription, fldOrigin, fldStatus) VALUES (5, 'Straßburg', 'local', 'active');
    SET @place = LAST_INSERT_ID();
    INSERT INTO fimalib_static.tblPlaces (pkfkInstrumentID, fldPlaceCode) VALUES (@place, 'STRASSBURG');
    INSERT INTO fimalib_static.tblPlaceCountries (pkfkPlaceID, pkStartDate, fldEndDate, fkCountryID, fldStatus)
    SELECT @place, '1815-07-08', '1871-05-09', pkfkInstrumentID, 'regular' FROM fimalib_static.tblCountries WHERE fldCountryCode = 'FR'
    UNION ALL SELECT @place, '1871-05-10', '1918-11-21', pkfkInstrumentID, 'regular' FROM fimalib_static.tblCountries WHERE fldCountryCode = 'GERMAN_REICH'
    UNION ALL SELECT @place, '1918-11-22', '1940-06-18', pkfkInstrumentID, 'regular' FROM fimalib_static.tblCountries WHERE fldCountryCode = 'FR'
    UNION ALL SELECT @place, '1940-06-19', '1944-11-22', pkfkInstrumentID, 'occupied' FROM fimalib_static.tblCountries WHERE fldCountryCode = 'GERMAN_REICH'
    UNION ALL SELECT @place, '1944-11-23', NULL, pkfkInstrumentID, 'regular' FROM fimalib_static.tblCountries WHERE fldCountryCode = 'FR';

The database does not check that the periods of a place or of a seat do not overlap.

A **nationalised company** gets an event `expropriated` or `nationalised` in `tblInstrumentEvents` and, if it ended, `fldDissolved` in `tblLegalEntities`. What followed is in `tblInstrumentRelations`, from the old to the new company: `successor`, `assetsTo` if only the assets went over, as to a state-owned company of the GDR, or `refoundedAs`, for example in the West. No import fills these yet.

## Conventions of swaps

`tblSwapRules` has the usual terms of swaps with a reference rate, with periods of validity like those of the bonds. FRAs and floating rate notes use them, too. The reference rate in `tblReferenceRates` provides the daycount convention of the floating leg, the fixing days and the calendar.

| Convention | From | Reference rate | Fixed leg | Floating leg | Payment |
| --- | --- | --- | --- | --- | --- |
| `EUR_ESTR_OIS` | 2019-10-02 | `ESTR` | annual, Act/360 | annual, Act/360 | one business day after the end of the period |
| `EUR_EURIBOR_3M` | 1999-01-01 | `Euribor 3M` | annual, 30/360 | quarterly, Act/360 | at the end of the period |
| `EUR_EURIBOR_6M` | 1999-01-01 | `Euribor 6M` | annual, 30/360 | semiannual, Act/360 | at the end of the period |

All start two TARGET business days after the trade, and dates are moved with the rule modified following. Euribor is fixed two TARGET days before the period.

    SwapConvention convention = new SwapConventionReader(connection, reader).readConvention("EUR_EURIBOR_6M");
    InterestRateSwap swap = convention.getRule(tradeDate).createSwap(start, end, 0.025, 0, 10_000_000, true);

**These rows are not fully documented.** Act/360 and the payment lag of `EUR_ESTR_OIS` and the fixing of Euribor follow the product description of LCH from 2019. The other terms are the usual ones, but no source has been checked yet, and neither have changes over time. Swaps in US dollars are missing, because SOFR has a calendar of its own.

## Daycount conventions

`fldDaycount` in `tblLegs`, `tblConventionRules` and `tblReferenceRates` and `fldFixedDaycount` in `tblSwapRules` is one of these codes:

| Code | Convention | Remark |
| --- | --- | --- |
| `30_360`, `30U_360`, `30E_360`, `30EP_360` | 30/360 ISDA, 30U/360 (SIA), 30E/360 (ISMA), 30E+/360 | |
| `30E_360_ISDA` | 30E/360 ISDA | Has a special rule if the maturity date is at the end of February |
| `ACT_360`, `ACT_364`, `ACT_365` | Act/360, Act/364, Act/365 (Fixed) | |
| `ACT_365L` | Act/365L | Depends on the coupon period and frequency |
| `NL_365` | NL/365 | |
| `ACT_ACT_ICMA` | Act/Act ICMA | Depends on the coupon period and frequency |
| `ACT_ACT_ISDA`, `ACT_ACT_AFB` | Act/Act ISDA, Act/Act AFB | |
| `ACT_ACT` | Days divided by the length of the year from the start date | None of the standard Act/Act conventions |
| `BUS_252` | Bus/252 | Needs a calendar |

- **Calendar of `BUS_252`:** `fkPaymentCalendarID` in `tblLegs`, for Brazil the calendar `BR_ANBIMA`. If the daycount comes from the market convention, its settlement calendar is used. Without a calendar, every calculation fails.
- **Regular coupons do not depend on the daycount convention.** A regular period pays the coupon divided by the frequency, only accrued interest and irregular periods are counted in days.
- **Brazilian government bonds are not supported yet.** Their yield is compounded over business days / 252, and the coupons of the NTN-F are compounded as well. This needs its own yield method.

## Economic indicators

`tblIndicators` has the indicators, such as `GDP_USD`, `GDP_GROWTH` and `INFLATION`. Their codes, units and definitions do not depend on the source. Each combination of indicator, country and source is one row in `tblSeries` with `fldMeasure` = `indicator`, and its values are in `tblSeriesValues`. `fkInstrumentID` is the country or a country group.

    SELECT c.fldCountryCode, year(v.pkValueDate) AS fldYear, v.fldValue
    FROM fimalib_data.tblSeries s
    JOIN fimalib_static.tblIndicators i ON i.pkIndicatorID = s.fkIndicatorID
    JOIN fimalib_static.tblCountries c ON c.pkfkInstrumentID = s.fkInstrumentID
    JOIN fimalib_data.tblSeriesValues v ON v.pkSeriesID = s.pkSeriesID
    WHERE i.fldIndicatorCode = 'INFLATION' AND c.fldCountryCode IN ('DE', 'FR') AND v.pkValueDate >= '2015-12-31'
      AND v.fldValue IS NOT NULL
      AND v.pkVersion = (SELECT max(x.pkVersion) FROM fimalib_data.tblSeriesValues x
          WHERE x.pkSeriesID = v.pkSeriesID AND x.pkValueDate = v.pkValueDate)
    ORDER BY c.fldCountryCode, v.pkValueDate;

- **Frequency:** `fldFrequency` is `yearly`, `quarterly` or `monthly`. `GOVERNMENT_DEBT` has a yearly and a quarterly series for each country, so a query has to choose one.
- **Units:** `rate` is a decimal number, 0.05 = 5%. This includes shares of GDP, so a debt of 1.2 is 120% of GDP. `amount` has a currency, `internationalDollar` is an amount at purchasing power parity, `localPerUSD` are units of the local currency for one US dollar.
- **Dates:** `pkValueDate` is the last day of the period. Yearly values have 31 December, even if the fiscal year of a country ends earlier.
- **Revisions** are new versions with their time of recording, so an old calculation can be repeated with the values known at that time.
- **Definitions:** `tblIndicatorSources` has the key, name and definition of the indicator at each source, and who collected the data. This belongs to the credit line.
- **Own indicators** can be added to `tblIndicators`. Their numbers start at 1000.

## Portfolios

[fimalib-portfolio](../fimalib-portfolio/README.md) reads and writes these tables:

| Table | Contents |
| --- | --- |
| `tblPortfolios` | Name, owner, currency and selection of prices |
| `tblPortfolioRights` | Access of other users and groups, `read` or `write` |
| `tblContracts` | Swaps, FRAs, floating rate notes and options of one portfolio, and listed futures |
| `tblPortfolioTransactions` | Bookings, append only |

The names of portfolios and private contracts are not in `tblInstruments`, because every user can read that. Holdings are always calculated from the bookings and not stored.

## Rules for writing to the database

- **Append only:** Prices, values, curves, raw data, reviews and bookings are never changed. A booking is cancelled by a second one that refers to it. A correction is a new row with the next version and its own `fldRecorded`. The role `fimalib_app` enforces this.
- **Quality:** Bronze is the raw data in `fimalib_raw`. Rows in `fimalib_static` and `fimalib_data` are silver, or gold after a review with level 3 in `tblQualityReviews`. A review covers only what was recorded before it, and all versions of the days it names. [fimalib-review](../fimalib-review/README.md) writes the reviews and checks that nobody approves their own values without the right for it, the database does not. Use nothing else to write them.
- **Dividends and splits** in `tblInstrumentEvents` have no versions. Prices are stored as they were traded, and the events are applied when returns are calculated. A dividend is the gross amount for one share after a split on the same day, a split is the number of new shares for each old one. A dividend in percent of the nominal value has `fldValueUnit` `percentOfNominal` and no currency.
- **Sources:** Every price, series, curve state, issuance, bond and issuer refers to a row in `tblDataSources` with its ID, either directly (`fkDataSourceID`) or through its parent row. If the first interest payment of a leg comes from another source than the leg, `fkFirstPaymentSourceID` names it. If several sources describe the same instrument, each has its own row. The name, address and terms of a source are in `tblDataSources`, the credit line is in `tblLicences.fldAttribution`. Instruments, currencies, countries, places, reference rates and definitions of curves are shared by all sources and have none.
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
