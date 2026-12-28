# FiMaLib Import

Imports German and US government bonds, yield curves and economic indicators of all countries from official sources into the [FiMaLib database](../fimalib-db/README.md), and own files with share prices.

| Command | Source | Contents |
| --- | --- | --- |
| `bunds` | Finanzagentur | Outstanding German government securities at the end of last month |
| `bunds-history` | Finanzagentur | The same for each year since 1995 |
| `bund-auctions` | Finanzagentur | German auctions of the current year |
| `bund-auctions-history` | Finanzagentur | German auctions since 1999 |
| `bund-prices` | Bundesbank | Reference prices and yields of the last business day |
| `bund-index` | Finanzagentur | [Price index of the German inflation linked bonds](#index-of-inflation-linked-bonds), monthly since December 2015, and the base index of each bond |
| `us-auctions [date]` | US Treasury, Fiscal Data API | US auctions and securities from a date on, default: the last 60 days |
| `bund-curve [date]` | Bundesbank | Zero curve of German government securities, daily since 1997-08-07 |
| `ecb-curves [date]` | ECB | Zero curves of euro area governments, AAA and all ratings, daily since 2004-09-06 |
| `us-curve [date]` | US Treasury | Par curve, daily since 1990. Always whole years |
| `indicators` | World Bank | [GDP, inflation and 35 other indicators](#economic-indicators) of all countries, yearly since 1960 |
| `eurostat` | Eurostat | [Government debt, deficit and monthly inflation](#debt-and-inflation-in-europe) of European countries |
| `historydb <file>` | Own file | [Historical prices](#historical-prices) of the Berlin exchange from 1857 to 1872 |
| `exchange-lists <file>` | Own file | [Prices of 1872](#price-lists-read-from-scans) that were read from scans |
| `shares <file>` | Own file | List, prices, or dividends and splits of [shares, indices and futures](#own-share-data) |

## Usage

Install the database schema first. The account needs the role `fimalib_app`.

    mvn package
    export FIMALIB_DB_URL=jdbc:mariadb://localhost/ FIMALIB_DB_USER=fimalib FIMALIB_DB_PASSWORD=...
    cd fimalib-import/target
    java -cp "fimalib-import-0.1.0-SNAPSHOT.jar:lib/*" org.fimalib.imports.Main bunds

First import, in this order: `bunds`, `bunds-history`, `bund-auctions-history`, `bund-prices`, `us-auctions 1979-01-01`. After that `bund-prices` daily, `bund-auctions` and `us-auctions` weekly, `bunds` monthly.

The curves do not depend on the other imports. For the whole history use `bund-curve 1997-08-07`, `ecb-curves 2004-09-06` and `us-curve 1990-01-01`, after that all three daily without a date.

The indicators need schema 1.10.0 and do not depend on the other imports either. The World Bank updates them a few times a year, so once a month is enough. Every import stores all files again as raw data, because each file of the World Bank is different, even if no value has changed.

`eurostat` needs schema 1.12.0. Once a month is enough: consumer prices are published around the middle of the month, quarterly debt in January, April, July and October, yearly debt in April and October. `bund-index` is also run once a month, after the consumer prices were published. It needs schema 1.14.0 and completes the bonds of `bunds` and `bunds-history`, so run it after them.

All commands except `us-auctions`, `shares`, `historydb` and `exchange-lists` accept a file or an address instead of the default. `bund-prices` also reads the monthly files of the Bundesbank ("Kurse und Renditen börsennotierter Bundeswertpapiere"), which contain all days of a month.

For a file or address of your own, also set `FIMALIB_USER_ID` to your number in `tblUsers`. FiMaLib records who provided the values, because another person has to [approve](../fimalib-review/README.md) them, unless you have the right to do this alone.

If `FIMALIB_ARCHIVE` is set to a directory, the original files are kept there.

## Regular imports on a server

The scripts in [`server`](server) install the imports on a Linux server with MariaDB for a single user, `fimalib`. Everything is in the directory `import` of this user, which nobody else can read, including Java. Nothing is installed for other users.

    mvn package
    fimalib-import/server/package.sh /tmp        # creates fimalib-import.tar.gz, copy it to the server

Then as root on the server, in the unpacked directory:

| Step | What it does |
| --- | --- |
| `bash setup.sh check` | Shows what is in place, changes nothing |
| `bash setup.sh program` | Copies the program, downloads the latest Java 21 (Eclipse Temurin) and compares its checksum. Also for updates |
| `bash setup.sh database` | Backs up the databases to `/root` and creates the account `fimalib_import` with the role `fimalib_app`. Its password is only in `import/database.conf` |
| `bash setup.sh test` | Runs the daily imports once |
| `bash setup.sh schedule <mail>` | Adds the times to the crontab of the user and sends a test mail |
| `bash setup.sh charts` | Writes `public_html/data/charts.json` with the values of the charts on the website, from then on after each daily import and after `eurostat` |
| `bash setup.sh stop` | Ends the regular imports, deletes nothing |

| When | Imports |
| --- | --- |
| Daily, 7:30 | `bund-auctions`, `bund-prices`, `bund-curve`, `ecb-curves`, `us-curve` |
| Daily, 19:30 | `bund-prices` again, because the file has the last business day only |
| Saturday, 9:00 | `bunds`, `us-auctions` of the last 200 days |
| 25th of the month, 10:00 | `bund-index`, `eurostat`, `indicators`, update of Java, report by mail |

- **Mails** are sent if an import has failed three times within 20 minutes, if more records could not be imported than last time, or if a source has nothing new for 7 days (US auctions: 21 days). The monthly report always comes. If it is missing, mails or imports do not work.
- **Charts:** The website reads the file and has no access to the database. It contains only sources that everybody may publish on a website according to `tblLicenceUsages`. If the update fails, the last file stays and a mail is sent. `ChartExport` in `fimalib-marketdata` writes it.
- **Logs** are in `import/log`, one file for each month. The original files are in `import/archive`.
- **Missed days:** Only `bund-prices` cannot be repeated later. Import the monthly file of the Bundesbank instead.
- The databases are not backed up regularly.

## How it works

1. **Bronze:** The file is split into records, which are stored unchanged in `fimalib_raw`.
2. **Silver:** The records are converted. `tblRawResults` has the outcome of each record: `converted`, `unchanged`, `skipped` or `failed` with the reason.

- Every import can be repeated. Importing the same file again converts the stored records again and writes only what is new.
- A different price for a known date becomes a new version. A different auction result replaces the old one.
- The terms of a bond never change. If a file contradicts the stored maturity or coupon, the record fails and needs a person to look at it.
- If the structure of a file has changed, the whole import fails and nothing is converted.

Find the records that need attention:

    SELECT x.fldMessage, r.fldContent FROM fimalib_raw.tblRawResults x
    JOIN fimalib_raw.tblRawRecords r ON r.pkRawRecordID = x.pkfkRawRecordID
    WHERE x.pkfkRunID = ? AND x.fldStatus = 'failed';

Imported values are silver. [fimalib-review](../fimalib-review/README.md) shows conspicuous ones and approves the others as gold.

## Curves

| Curve | Kind | Compounding | Stored as |
| --- | --- | --- | --- |
| `German government zero curve, Bundesbank` | zero | annual | Svensson parameters |
| `Euro area AAA government zero curve, ECB` | zero | continuous | Svensson parameters |
| `Euro area government zero curve, all ratings, ECB` | zero | continuous | Svensson parameters |
| `US Treasury par curve` | par | semiannual | points from 1 month to 30 years |

- **Par rates are not zero rates.** The rates of the US Treasury are yields of bonds at par with semiannual coupons and must not be used for discounting. Scripts derive [zero rates](../fimalib-marketdata/README.md#zero-rates-from-par-rates) from them. The Bundesbank and the ECB publish par rates too, they are not imported.
- **Compounding:** The ECB states continuous compounding. The Bundesbank does not state it with the data. Annual compounding follows from its own par rates, which match the zero rates only with annual compounding. For 10 years, the difference is within the rounding on 99% of the days from 1997 to August 2026 and at most 0.016 percentage points, but up to 0.17 with continuous compounding.
- **Units:** Rates and beta are stored as decimal numbers with 12 decimals, tau in years. Terms are converted to dates with Act/365.
- **Range:** The formula of Svensson gives a rate for every term. The Bundesbank uses securities with at least 3 months to maturity, the ECB publishes 3 months to 30 years. Rates outside of this range have no basis in the market.
- **Before 1999** the zero curve of the Bundesbank is based on securities in Deutsche Mark, but it is stored as a curve in euro.
- A different value for a known date becomes a new version of the whole curve.

## Economic indicators

`indicators` loads one file for each of the 37 indicators from the [World Development Indicators](https://databank.worldbank.org/source/world-development-indicators):

| Topic | Indicators in `tblIndicators` |
| --- | --- |
| National accounts | `GDP_USD`, `GDP_PPP`, `GDP_GROWTH`, `GDP_PER_CAPITA_USD`, `GDP_PER_CAPITA_PPP`, `GDP_PER_CAPITA_GROWTH`, `INVESTMENT`, `GROSS_SAVINGS`, `AGRICULTURE_SHARE`, `INDUSTRY_SHARE`, `SERVICES_SHARE` |
| Prices | `INFLATION`, `CPI`, `GDP_DEFLATOR_GROWTH` |
| Labour | `UNEMPLOYMENT`, `YOUTH_UNEMPLOYMENT`, `LABOUR_PARTICIPATION` |
| Population | `POPULATION`, `POPULATION_GROWTH`, `POPULATION_65_PLUS`, `LIFE_EXPECTANCY` |
| Government | `CENTRAL_GOVERNMENT_DEBT`, `CENTRAL_GOVERNMENT_BALANCE`, `CENTRAL_GOVERNMENT_REVENUE`, `CENTRAL_GOVERNMENT_TAXES`, `GOVERNMENT_CONSUMPTION` |
| External | `CURRENT_ACCOUNT`, `EXPORTS`, `IMPORTS`, `FDI_INFLOWS`, `RESERVES_USD`, `EXTERNAL_DEBT` |
| Money | `EXCHANGE_RATE_USD`, `LENDING_RATE`, `REAL_INTEREST_RATE`, `BROAD_MONEY`, `PRIVATE_CREDIT` |

- **Countries** are found by their code with three letters. A country that is missing in `tblCountries` fails.
- **Groups:** Only the values of the European Union and the euro area are imported. The other aggregates of the World Bank have a different composition than the groups of FiMaLib. The aggregates are calculated by the World Bank and can differ from those of Eurostat.
- **Government debt** is that of the central government only. It is lower than the general government debt of the Maastricht criteria, and many countries do not report it: the only value for Germany is that of 1990.
- **Implausible values** of the source are kept. In the version of 16 December 2026, these are above all the government figures of Somalia (a debt of 1,220,000% of GDP), single early years of Spain and Sudan, and money and credit of Sierra Leone, Somalia and Syria. Check extreme values before using them.
- **Unemployment** and labour force participation are modelled estimates of the ILO, so that countries can be compared. They differ from national figures.
- **Revisions** become a new version. A value that the World Bank removes is withdrawn.
- **Another indicator** needs a row in `tblIndicators` and its code in `WorldBankIndicators`. Check its licence first: `https://api.worldbank.org/v2/sources/2/series/<code>/metadata` names it.

## Debt and inflation in Europe

`eurostat` loads three files with the whole history:

| Indicator | Frequency | Since | Dataset |
| --- | --- | --- | --- |
| `GOVERNMENT_DEBT` | yearly, quarterly | 1995 | `gov_10dd_edpt1`, `gov_10q_ggdebt` |
| `GOVERNMENT_BALANCE` | yearly | 1995 | `gov_10dd_edpt1` |
| `HICP_INFLATION`, `HICP` | monthly | 1997, 1996 | `prc_hicp_minr` |
| `HICP_X_TOBACCO_INFLATION`, `HICP_X_TOBACCO` | monthly | 1997, 1996 | `prc_hicp_minr` |

- **Debt and balance** are those of the general government according to the Maastricht criteria, as a share of GDP. They cover the 27 EU countries, quarterly debt also Norway. Yearly and quarterly debt are two series, so filter by `fldFrequency`.
- **Inflation** is the change against the same month of the previous year. It covers the EU, Switzerland, Iceland, Norway, Albania, Georgia, Montenegro, North Macedonia, Serbia and Turkey. `INFLATION` of the World Bank is a yearly average of national indices and therefore differs.
- **Without tobacco**, the index of the euro area starts in December 1999 and its inflation in December 2000. For German inflation linked bonds use [`bund-index`](#index-of-inflation-linked-bonds) instead.
- **Groups:** Consumer prices of `EU` and `EURO_AREA` have the members of each period. Debt and balance have today's members for all years, because Eurostat does not publish them in any other way. If a country joins the euro, change the code `EA21` in `EurostatIndicators`.
- **Countries** outside the EU, EFTA and the candidate countries are left out, because their data must not be used commercially. These are the United Kingdom, the United States and Kosovo.
- **Status:** `fldStatus` is `provisional` or `estimated` if Eurostat has marked the value. If only the status changes, there is a new version with the same value. Other marks, such as a break in the series or a different definition, are only in the raw data.
- **Before 2026** the consumer prices were calculated with an older classification. Eurostat has converted them.

## Index of inflation linked bonds

German inflation linked bonds depend on the **unrevised** consumer prices of the euro area without tobacco. `HICP_X_TOBACCO` of Eurostat must not be used for them: it contains later revisions. In December 2025, for example, it is 128.91 with the base year 2015, but the bonds use 128.89. The first released data of Eurostat (`prc_hicp_fpd`, `prc_hicp_fp`) differs from the index of the bonds in single months, too.

`bund-index` therefore takes the index from the Finanzagentur, which publishes a daily reference index. That of the first day of a month is the index of the third month before. Only these monthly values are stored, with the last day of their own month:

| Reference rate | Base | Months |
| --- | --- | --- |
| `HICP excluding tobacco, euro area, unrevised, 2015 = 100` | 2015 | December 2015 to December 2025 |
| `HICP excluding tobacco, euro area, unrevised` | 2025 | since December 2025 |

- **Settlement until 1 March 2026** uses the old base, later settlement the new one. The index at the start of a bond is converted with 100.61 / 128.89, the values of December 2025.
- **Reference index of a day:** the index of the third month before, interpolated by days to that of the second month before.
- **Base index of a bond:** The Finanzagentur publishes daily index ratios, but not the base index in these files. `bund-index` takes the number with five decimals that agrees with all published ratios of the bond, and stores it converted to the current base year. If there is no such number, the import reports an error and leaves the bond unchanged. Bonds that matured before 2016 have no ratios in the files and no base index.
- **First interest payment:** The files name it for each bond, and it is stored if it was missing.
- **Checked** on 27 December 2026: FiMaLib reproduces all 18,795 published ratios of eight bonds from 2016 to February 2027.
- The Finanzagentur provides the values without guarantee.

## Own share data

`shares` imports CSV files. The heading decides what a file contains, the columns can have any order. Import the list first.

    code,name,currency,kind          code,date,close             code,date,event,value,currency
    ACME,Acme Corp.,EUR,share        ACME,2026-05-11,412.50      ACME,2026-05-12,dividend,1.25,EUR
    IDX,Example index,EUR,index      IDX,2026-05-11,20123.4      ACME,2026-06-08,split,4,

- **Prices must be the traded ones.** Many websites offer prices that are already adjusted. If they are adjusted for splits, do not import these splits, and divide earlier dividends by the ratio. Do not use prices that are adjusted for dividends too together with dividends, otherwise they count twice.
- **Missing splits are not noticed.** Without its event, a 4:1 split looks like a loss of 75%.
- **Codes** are an ISIN or any code of your own. An ISIN is recognised by its form and its check digit is tested.
- **`kind`** is `share`, `index` or `future` and can be left out for shares. Only shares have events.
- **Futures** need two more columns: `multiplier` is the value of one price point of one contract (1000 for the Euro-Bund future), `expiry` the last trading day. Every delivery month needs its own code. These terms cannot be changed later.

      code,name,currency,kind,multiplier,expiry
      FGBL-2027-03,Euro-Bund future March 2027,EUR,future,1000,2027-03-08

- **`date`** of an event is the ex date. The `value` of a dividend is the gross amount for one share after a split on the same day. Add up several dividends of one day. The `value` of a split is the number of new shares for each old one: 4 for 4:1, 0.1 for a reverse split of ten into one. The currency of a dividend can be left out if it is that of the share.
- **Currencies** are ISO codes. Prices in pence have to be converted to pounds first.
- **German files** with semicolons need a decimal comma. Dates are `2026-05-11` or `11.05.2026`. In a file with semicolons, `1.234` is rejected, because it is not clear what it means.
- **Corrections:** Import the line again with the new value. A price becomes a new version, an event is replaced. An empty `close` withdraws a price, a dividend of 0 or a split of 1 has no effect. If a file has two different lines for the same day, the second one fails.
- **Access:** Nobody has access until an administrator adds a group to the licence `Own share data, internal use` in `tblLicenceGroups`. Check first what the provider of the prices permits.

```sql
INSERT INTO fimalib_static.tblLicenceGroups (pkfkLicenceID, pkGroupID)
SELECT pkLicenceID, 1 FROM fimalib_static.tblLicences WHERE fldLicenceName = 'Own share data, internal use'; -- 1 = number of the group
```

## Historical prices

`historydb` reads a dump of the database of historydb.werno.com: prices from 1857 to 1872 that were transcribed by hand from the Berliner Börsen-Zeitung and from Saling, *Die Börsen-Papiere* (1870/71). It needs schema 1.16.0.

The dump must not contain the accounts of the website, otherwise the import refuses it. Create it without them, or remove them from an existing dump:

    mariadb-dump --single-transaction --ignore-table=historydb.tblusers historydb > historydb.sql
    sed '/^INSERT INTO `tblusers`/,/;$/d' old.sql > historydb.sql

- **Percent of the nominal value:** Most shares were quoted this way. Their series have the quotation `percentOfNominal`, the others `perUnit` in the currency of the time. The nominal value is not in the source, so amounts per share cannot be calculated. In scripts, `quote` needs `quotation="'percentOfNominal'"` for them.
- **Corrected quotations:** For 147 shares, historydb has the prices of 1871 and 1872 as amounts per share, but they are in percent. [`historydb-percent.csv`](src/main/resources/org/fimalib/imports/historydb-percent.csv) lists them with the evidence from the newspaper: `printed` if a list of 1872 states it, `assumed` if no unit is printed. The import stores these prices as percent and notes the reason in `tblSeries.fldParameters` and `tblRawResults.fldMessage`. The raw data keeps the original.
- **Price types:** *bezahlt* (bez) is `trade`, also with an addition such as *bez G*. *Brief* (B) is `ask`, *Geld* (G) is `bid`. A share has a series for each. Where the addition is missing or not clear, the series has no price type. The complete addition is in the raw data.
- **Close** is the price as it was transcribed. For an addition such as *a 141 a 142 bez*, this seems to be the first price of the day, and the later ones are in the raw data only.
- **Sources:** Every series has the publication as its source, and its exchange as the venue. Companies, shares and events have `historydb.werno.com, transcribed by hand`, because historydb has no publication for them.
- **Dividends** are in percent of the nominal value. The date is that of the payment, the ex date is unknown. Interest for the current year, mostly 4%, was often paid on top of the price. Total returns can therefore not be calculated, use `returns="'price'"`.
- **Currencies** were never checked at the source. Without one of its own, a share gets the default currency of its company.
- **Countries** follow from the seat of a company, see "Countries over time" in the README of `fimalib-db`. [`historydb-seats.csv`](src/main/resources/org/fimalib/imports/historydb-seats.csv) has the seats of 248 companies: 150 are `stated` by historydb, 98 were derived from a city in the name (`name`). The others, among them most railways, have no seat and therefore no country. A seat ends with the last prices on 31 December 1872, because later ones are not in the source. [`places.csv`](src/main/resources/org/fimalib/imports/places.csv) and [`place-histories.csv`](src/main/resources/org/fimalib/imports/place-histories.csv) have the countries of these places. They were compiled by hand from generally known dates and not compared with a source. Berlin after 4 June 1945, and most foreign places after July 1914, are not recorded. A place that already exists in the database is not changed.
- **Not converted:** commodities, precious metals, exchange and interest rates, and prices for a later delivery. They are in the raw data and `skipped`.
- **Access:** Nobody has access until an administrator adds a group to the licences, whose names end with `transcribed by hand, internal use`:

```sql
INSERT INTO fimalib_static.tblLicenceGroups (pkfkLicenceID, pkGroupID)
SELECT pkLicenceID, 1 FROM fimalib_static.tblLicences WHERE fldLicenceName LIKE '%transcribed by hand, internal use'; -- 1 = number of the group
```

### Price lists read from scans

`exchange-lists` reads two CSV files with prices of 1872 that Claude read from the scans of the Berliner Börsen-Zeitung in ZEFYS, the newspaper portal of the Staatsbibliothek zu Berlin: the list of Berlin and the lists of other exchanges. Import `historydb` first. The heading decides which of the two a file is. Every raw record has the edition, the page, the printed text and the address of the scan.

- **Source:** `Berliner Börsen-Zeitung, read from scans of the Staatsbibliothek zu Berlin (ZEFYS)`, so these prices never mix with those transcribed by hand.
- **Shares** with a number of historydb get their prices at the same share. All others are new securities without issuer. The names of other exchanges are short, e.g. *Lombarden*, so a security of another exchange is a separate one, even if its name is the same.
- **Bonds** have a name and prices only, no row in `tblBonds`. They cannot be valued.
- **Close** is the last printed price of the day.
- **Other times:** Only prices marked *Schluss* are `close`, those marked *Eröffnung* are `open`. All others have the measure `price`, and `tblSeries.fldSourceKey` has the time in the words of the newspaper, e.g. `Vorbörse` or `ohne Angabe`.
- **Hard to read:** The value has the status `provisional`. If a later file has it as certain, there is a new version with the status `final`.
- **Unit:** Most lists of other exchanges do not state one. Their series have no quotation, and `fldUnit` is `amount`. Scripts do not find them as prices of shares. Where the unit in Berlin was assumed, `tblRawResults.fldMessage` says so.
- **Not converted:** prices for a later delivery. They are `skipped`.
- **Access:** As above, but the name of the licence contains `read from scans`.

## Licences

The first import creates the sources and their licences. Check them before the data is published:

- **US Treasury, Finanzagentur:** Accessible for everybody, with the credit line in `tblLicences`. The Finanzagentur asks for a copy of publications that use its content.
- **Curves:** Accessible for everybody, with the credit line. The Bundesbank permits storing and passing on for private and business use and the ECB free reuse, both only unaltered and with the source. The Treasury has no terms for its rates, but works of the US government have no copyright in the US.
- **World Bank:** Accessible for everybody under CC BY 4.0, with the credit line and the original source in `tblIndicatorSources`. The World Bank states this licence for each of the 37 indicators (checked on 26 December 2026).
- **Eurostat:** Accessible for everybody, also for commercial use, with the credit line (checked on 26 December 2026). Changes to the data have to be stated.
- **Bundesbank prices:** Not accessible for anybody until an administrator adds a group to `tblLicenceGroups`. The prices are determined at the Frankfurt Stock Exchange. The Bundesbank should confirm that they may be published.
- **ISIN and CUSIP:** Stored to recognise the securities, but without a licence, so FiMaLib must not show or export them. The raw data contains them too. Their use has to be clarified first.

## Known gaps

- Not imported: strips, retail securities (Bundesschatzbriefe, Finanzierungsschätze, Tagesanleihe), bonds in US dollars, floating rate bonds and the joint bond with the federal states.
- 95 German securities that matured before June 1999 fail, because the list has no coupon for them.
- Bonds have the first interest payment only if the source provides it. For German bonds with a long first coupon it is taken from the accrued interest in the prices of the Bundesbank, so `bund-prices` completes it and stores the Bundesbank as the source of this date.
- German inflation linked bonds that matured before 2016 have no base index. There is no import of US inflation linked bonds that includes their index.
- Own share prices have one source, `Own share data`, whoever they come from. Other parallel series of the same share (venues, closing times) cannot be imported yet.
- Indicators have no forecasts. Those of the World Bank are yearly only. Taiwan has no values, because the World Bank does not publish any.
- Prices of US securities are auction prices only. The sources used here have no daily prices.
