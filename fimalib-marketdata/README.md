# FiMaLib Market Data

A building block of the [script language](../fimalib-script/README.md) that reads bonds, shares, prices and yield curves from the [FiMaLib database](../fimalib-db/README.md), and a program that runs scripts from the command line. It never writes to the database.

```xml
<variable name="id" type="int" value="0"/>
<variable name="price" type="double" value="0"/>
<variable name="yield" type="double" value="0"/>

<marketdata tradeDate="date('2026-12-23')" knownAt="'2026-12-24T18:00:00Z'">
  <instrument name="'Bund 2.5% 2035-02-15'" into="id"/>
  <quote of="id" priceType="'reference'" into="price"/>
  <bondYield of="id" price="price" into="yield"/>
</marketdata>
```

With a curve instead of a yield:

```xml
<instrument name="'German government zero curve, Bundesbank'" into="curve"/>
<zeroRate of="curve" term="10.0" into="rate"/>
<bondPrice of="id" curve="curve" into="fair"/>
<bondSpread of="id" price="price" curve="curve" into="spread"/>
```

## Running a script

[bund-yields.xml](examples/bund-yields.xml) calculates the yields of all German government securities and compares them with those of the Bundesbank. It needs the imports `bunds` and `bund-prices`. [bund-spreads.xml](examples/bund-spreads.xml) compares the prices with the zero curve and also needs `bund-curve`. [us-bund-curves.xml](examples/us-bund-curves.xml) compares the US and German yield curves for 1 to 10 years and only needs `us-curve` and `bund-curve`. [bund-forwards.xml](examples/bund-forwards.xml) calculates the German one year forward rates and only needs `bund-curve`. [share-statistics.xml](examples/share-statistics.xml) calculates volatility, correlation, beta and alpha of a share from [own prices](../fimalib-import/README.md#own-share-data). See [fimalib-import](../fimalib-import/README.md).

    mvn package
    export FIMALIB_DB_URL=jdbc:mariadb://localhost/ FIMALIB_DB_USER=fimalib FIMALIB_DB_PASSWORD=... FIMALIB_USER_ID=...
    java -cp "fimalib-marketdata/target/fimalib-marketdata-0.1.0-SNAPSHOT.jar:fimalib-marketdata/target/lib/*" \
        org.fimalib.marketdata.Main fimalib-marketdata/examples/bund-yields.xml tradeDate=2026-12-23

`FIMALIB_USER_ID` is the number of a user in `tblUsers`, because licences are granted to users. An administrator creates the user once and gives it access to the prices of the Bundesbank. Use them internally only, their publication has not been clarified:

```sql
INSERT INTO fimalib_user.tblUsers (fldUserKind, fldDisplayName, fldCreated) VALUES ('person', 'Script user', UTC_TIMESTAMP(6));
SET @user = LAST_INSERT_ID();
INSERT INTO fimalib_user.tblGroups (fldGroupName) VALUES ('Internal use of Bundesbank prices');
SET @group = LAST_INSERT_ID();
INSERT INTO fimalib_user.tblUserGroups (pkfkUserID, pkfkGroupID) VALUES (@user, @group);
INSERT INTO fimalib_static.tblLicenceGroups (pkfkLicenceID, pkGroupID)
SELECT pkLicenceID, @group FROM fimalib_static.tblLicences WHERE fldLicenceName LIKE 'Bundesbank%';
SELECT @user AS FIMALIB_USER_ID;
```

In Java, add the block to an engine: `ScriptEngine.builder().add(new MarketDataBlock(dataSource, userId))`.

## Commands

`<marketdata tradeDate knownAt>` contains the commands below. They are not allowed anywhere else. A simulation can stand inside of `marketdata`, but its time steps cannot read market data.

Attributes in *italics* name variables that receive a result. They have to exist, and only `into` is required, as well as `dates` and `values`.

| Element | Meaning |
| --- | --- |
| `<instrument code>` or `<instrument name>` *into* | Finds the number of an instrument by one of its codes, such as the ISIN, or by its exact name |
| `<bonds country currency maturityFrom maturityTo source>` *into* | Finds bonds that are outstanding on the trade date, in the order of their maturity. All criteria are optional. Bonds that FiMaLib cannot value are left out |
| `<bond of source>` *name currency coupon start maturity* | Reads the terms of a bond |
| `<quote of maxAge ...>` *into date* | Reads the price for the trade date. With `maxAge`, the latest price of up to that many calendar days before is used, if there is none for the trade date |
| `<quotes of from to ...>` *dates values* | Reads the prices of a period into two lists. Without `to` it ends on the trade date |
| `<bondYield of price source>` *into settlement accrued* | Calculates the yield of a clean price |
| `<bondPrice of yield source>` *into settlement accrued* | Calculates the clean price of a yield |
| `<bondPrice of curve spread source>` *into settlement accrued* | Calculates the clean price with a curve. The optional `spread` is added to all zero rates |
| `<bondSpread of price curve source>` *into settlement accrued* | Calculates the spread over the zero rates of a curve (z-spread) of a clean price |
| `<curve of>` *name currency kind compounding date* | Reads what a curve consists of, `kind` is `zero` or `par` |
| `<zeroRate of term compounding>` *into date* | Reads the zero rate for a term in years, or derives it from par rates. `compounding` converts it to `'annual'`, `'semiannual'` or `'continuous'`, otherwise it is that of the curve |
| `<forwardRate of start term compounding>` *into date* | Calculates the zero rate for a term in years that begins `start` years after the trade date, e.g. the rate for one year in five years with `start="5" term="1"`. `compounding` as in `zeroRate` |
| `<parRate of term>` *into date* | Reads the par rate for a term in years |
| `<discountFactor of to>` *into date* | Calculates the discount factor from the trade date to another date |
| `<adjustedQuotes of from to ...>` *dates values* | Reads the prices of a [share](#shares) without the jumps caused by splits and dividends |
| `<volatility of from to ...>` *into observations* | Calculates the volatility per year |
| `<correlation of with from to ...>` *into observations* | Calculates the correlation of the returns of two shares or indices |
| `<beta of market from to riskFree ...>` *into error alpha alphaError rSquared observations* | Calculates beta and, with `riskFree`, alpha per year of a share against an index. `error` and `alphaError` are the standard errors |

Settlement date and yield formula follow from the [market convention](../fimalib-db/README.md#market-conventions) on the trade date. Numbers of instruments are valid in one installation only.

### Choosing a time series

An instrument can have several time series at once. `quote` and `quotes` choose one with these attributes:

| Attribute | Example | Default |
| --- | --- | --- |
| `source` | `'Deutsche Bundesbank, prices of German government securities'` | any |
| `priceType` | `'bid'`, `'mid'`, `'reference'` | any |
| `closing` | `'COB_EU'` | any |
| `quality` | `'silver'`, `'gold'` | `'silver'` |
| `measure` | `'close'`, `'yield'`, `'fixing'`, `'indexLevel'` | `'close'` |
| `quotation` | `'cleanPercent'`, `'dirtyPercent'` | `'cleanPercent'` (bonds) or `'perUnit'` (shares) for `close`, otherwise any |
| `frequency` | `'daily'`, `'monthly'` | `'daily'` |
| `venue` | `'XFRA'` | any |

- **The choice must be unique.** If several series match, the script fails and lists them.
- **`selection`** names a ranking in `tblSeriesSelections` and replaces the first four attributes. The first series with a suitable value is used.
- **Gold** is a value that was reviewed after it was recorded. If it is corrected later, the reviewed version counts until the correction has been reviewed. A withdrawn value is missing in any case.

### Curves

- Par rates are never used for discounting. With a par curve such as that of the US Treasury, `zeroRate`, `forwardRate`, `discountFactor`, `bondPrice` and `bondSpread` use the zero rates derived from it (see below). `parRate` returns the published par rate and fails with a zero curve.
- Curves with the parameters of Svensson have a rate for every term, but see the [range](../fimalib-import/README.md#curves) of the source. Between points the rates are interpolated linearly. Outside of the points the script fails, unless the definition of the curve says `flat`.
- `source`, `quality` and `maxAge` have the same meaning as for prices. In `bondPrice` and `bondSpread` they are called `curveSource`, `curveQuality` and `curveMaxAge`, because `source` is the source of the bond.
- If an older curve is used because of `maxAge`, its rates count from the trade date.
- A spread has the compounding of its curve. Spreads over curves with different compounding cannot be compared directly.
- The currencies of bond and curve must be the same.

#### Zero rates from par rates

- The zero rates are chosen so that bonds with the par rates as their coupons are worth 100 on the trade date. The coupons are annual or semiannual, as the compounding of the curve, with Act/Act ICMA.
- The zero rates have the same compounding as the par rates. This is also the compounding of a spread.
- Between the published terms, the zero rates are interpolated with cubic splines. Where many terms are missing, the result depends on this choice: with typical rates of the US Treasury, linear interpolation gives a zero rate for 25 years that differs by about 5 to 12 basis points. `parRate` interpolates the par rates linearly, as before.
- Before the first term, the zero rate is constant. After the last term, the script fails unless the definition of the curve says `flat`.
- The derived rates are not stored in the database and are not published by the source.

### Shares

```xml
<beta of="share" market="index" from="date('2023-12-29')" period="'weekly'" riskFree="0.02" into="beta" alpha="alpha"/>
```

| Attribute | Values | Default |
| --- | --- | --- |
| `from`, `to` | First and last day of the prices | `to`: trade date |
| `returns` | `'total'` with dividends, `'price'` without | `'total'` |
| `period` | `'daily'`, `'weekly'`, `'monthly'` | `'daily'` |
| `periodsPerYear` | Number for converting to a year | 252, 52 or 12 |
| `source`, `priceType`, `closing`, `quality` | As for `quote`. `source` is that of the prices of `of` | any, `'silver'` |
| `withSource`, `marketSource` | Source of the prices of the second instrument | any |
| `eventSource` | Source of the dividends and splits | the first one in `tblSourcePriorities` |

- **Splits** are always removed. **Dividends** are reinvested at the next price, before taxes. The last price stays as it is.
- **Volatility and correlation** use logarithmic returns, and the volatility divides by n - 1. **Beta and alpha** use simple returns.
- **Risk free rate:** one rate for the whole period, as simple interest with Act/365. It is subtracted from both returns. Alpha is multiplied by the periods per year, without compounding.
- **Two instruments** are compared on their common days only. If one market was closed, the return over the gap counts for both.
- **Weeks and months** end with their last price. The last one is left out if it is not over on `to`. A daily return after days without a price covers the whole gap.
- **Choose a suitable index.** A price index such as the EURO STOXX 50 contains no dividends. Compared with total returns, alpha is then too high by about the dividend yield of the index. The DAX contains them.
- **Closing times:** if the markets close at different times, daily correlation and beta are too low. Weekly returns reduce this.
- **Currencies** are not converted, each return is in the currency of its prices. The currency of the dividends must be that of the prices.
- **Alpha is uncertain.** Look at `alphaError` before using it.

### Repeating a calculation

- The trade date is always given by the script. There is no function for the current date.
- `knownAt` uses only prices, curves and reviews that were recorded up to this time. Without it, the start of the run counts. Pass it if a result has to be repeated later.
- The terms of bonds, dividends, splits, codes, conventions, definitions of curves, rankings and licences have no history. If they are changed, results can change.

## Sources

The result of a script names every source it got data from, each one once: `ScriptResult.sources()` in Java, a list at the end of the output on the command line. Whoever shows or passes on the results has to show the credit lines too.

    Sources of the data:
    - European Central Bank, ECB Data Portal, https://data.ecb.europa.eu/ (Source: ECB statistics)

- Bonds, prices and curves count as soon as a command has returned them, even if the script does not use them in a result.
- The credit line comes from the licence. If several licences cover a source, all their credit lines are named.
- Finding an instrument by its code or name is not listed.

## Access

- A script sees only sources with a licence that is valid today, covers the user and permits both `calculate` and `display`. Whoever passes results on has to check the rights to export and redistribute.
- The first interest payment of some German bonds comes from the prices of the Bundesbank. These bonds need a licence for both sources: without it `bonds` leaves them out and the other commands fail.
- If the best series of a selection is not licensed for the user, the next one is used.
- ISIN and other codes can be used to find an instrument, but scripts cannot read them, because their licence has not been clarified.
- Each run uses one connection and one read only transaction, so all commands see the same state of the database.

## Known gaps

- Curves with cubic splines and histories of curves are not supported yet.
- Swaps, forward rate agreements and floating rate notes can be valued in Java, but not in scripts yet, and there is no source for swap rates.
- Shares cannot be chosen by venue or with a `selection`, and `quality` covers their prices only, not dividends and splits. The risk free rate cannot follow a curve over time.
- Single trades (`tblPriceObservations`) and results of auctions cannot be read yet.
- Reading licensed data is not recorded in `tblAccessLog`, and runs are not recorded in `tblRuns`.
- Floating rate, inflation linked and callable bonds in the database have prices, but no terms and yields.

## Tests

The tests with a database need the same setup as those of [fimalib-db](../fimalib-db/README.md#tests).
