# FiMaLib Import

Imports German and US government bonds and yield curves from official sources into the [FiMaLib database](../fimalib-db/README.md).

| Command | Source | Contents |
| --- | --- | --- |
| `bunds` | Finanzagentur | Outstanding German government securities at the end of last month |
| `bunds-history` | Finanzagentur | The same for each year since 1995 |
| `bund-auctions` | Finanzagentur | German auctions of the current year |
| `bund-auctions-history` | Finanzagentur | German auctions since 1999 |
| `bund-prices` | Bundesbank | Reference prices and yields of the last business day |
| `us-auctions [date]` | US Treasury, Fiscal Data API | US auctions and securities from a date on, default: the last 60 days |
| `bund-curve [date]` | Bundesbank | Zero curve of German government securities, daily since 1997-08-07 |
| `ecb-curves [date]` | ECB | Zero curves of euro area governments, AAA and all ratings, daily since 2004-09-06 |
| `us-curve [date]` | US Treasury | Par curve, daily since 1990. Always whole years |

## Usage

Install the database schema first. The account needs the role `fimalib_app`.

    mvn package
    export FIMALIB_DB_URL=jdbc:mariadb://localhost/ FIMALIB_DB_USER=fimalib FIMALIB_DB_PASSWORD=...
    cd fimalib-import/target
    java -cp "fimalib-import-0.1.0-SNAPSHOT.jar:lib/*" org.fimalib.imports.Main bunds

First import, in this order: `bunds`, `bunds-history`, `bund-auctions-history`, `bund-prices`, `us-auctions 1979-01-01`. After that `bund-prices` daily, `bund-auctions` and `us-auctions` weekly, `bunds` monthly.

The curves do not depend on the other imports. For the whole history use `bund-curve 1997-08-07`, `ecb-curves 2004-09-06` and `us-curve 1990-01-01`, after that all three daily without a date.

All commands except `us-auctions` accept a file or an address instead of the default. `bund-prices` also reads the monthly files of the Bundesbank ("Kurse und Renditen börsennotierter Bundeswertpapiere"), which contain all days of a month.

If `FIMALIB_ARCHIVE` is set to a directory, the original files are kept there.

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

## Licences

The first import creates the sources and their licences. Check them before the data is published:

- **US Treasury, Finanzagentur:** Accessible for everybody, with the credit line in `tblLicences`. The Finanzagentur asks for a copy of publications that use its content.
- **Curves:** Accessible for everybody, with the credit line. The Bundesbank permits storing and passing on for private and business use and the ECB free reuse, both only unaltered and with the source. The Treasury has no terms for its rates, but works of the US government have no copyright in the US.
- **Bundesbank prices:** Not accessible for anybody until an administrator adds a group to `tblLicenceGroups`. The prices are determined at the Frankfurt Stock Exchange. The Bundesbank should confirm that they may be published.
- **ISIN and CUSIP:** Stored to recognise the securities, but without a licence, so FiMaLib must not show or export them. The raw data contains them too. Their use has to be clarified first.

## Known gaps

- Not imported: strips, retail securities (Bundesschatzbriefe, Finanzierungsschätze, Tagesanleihe), bonds in US dollars, floating rate bonds and the joint bond with the federal states.
- 95 German securities that matured before June 1999 fail, because the list has no coupon for them.
- Bonds have the first interest payment only if the source provides it. For German bonds with a long first coupon it is taken from the accrued interest in the prices of the Bundesbank, so `bund-prices` completes it.
- The first interest payment that is derived from the Bundesbank prices is stored in the row of the Finanzagentur. The database does not show that this one date comes from another source.
- The base value of the index is missing for German inflation linked bonds.
- Prices of US securities are auction prices only. The sources used here have no daily prices.
