# FiMaLib Market Data

A building block of the [script language](../fimalib-script/README.md) that reads bonds and prices from the [FiMaLib database](../fimalib-db/README.md), and a program that runs scripts from the command line. It never writes to the database.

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

## Running a script

[bund-yields.xml](examples/bund-yields.xml) calculates the yields of all German government securities and compares them with those of the Bundesbank. It needs the imports `bunds` and `bund-prices`, see [fimalib-import](../fimalib-import/README.md).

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

Settlement date and yield formula follow from the [market convention](../fimalib-db/README.md#market-conventions) on the trade date. Numbers of instruments are valid in one installation only.

### Choosing a time series

An instrument can have several time series at once. `quote` and `quotes` choose one with these attributes:

| Attribute | Example | Default |
| --- | --- | --- |
| `source` | `'Deutsche Bundesbank, prices of German government securities'` | any |
| `priceType` | `'bid'`, `'mid'`, `'reference'` | any |
| `closing` | `'COB_EU'` | any |
| `quality` | `'silver'`, `'gold'` | `'silver'` |
| `measure` | `'close'`, `'yield'`, `'fixing'` | `'close'` |
| `quotation` | `'cleanPercent'`, `'dirtyPercent'` | `'cleanPercent'` for `close`, otherwise any |
| `frequency` | `'daily'`, `'monthly'` | `'daily'` |
| `venue` | `'XFRA'` | any |

- **The choice must be unique.** If several series match, the script fails and lists them.
- **`selection`** names a ranking in `tblSeriesSelections` and replaces the first four attributes. The first series with a suitable value is used.
- **Gold** is a value that was reviewed after it was recorded. If it is corrected later, the reviewed version counts until the correction has been reviewed. A withdrawn value is missing in any case.

### Repeating a calculation

- The trade date is always given by the script. There is no function for the current date.
- `knownAt` uses only prices and reviews that were recorded up to this time. Without it, the start of the run counts. Pass it if a result has to be repeated later.
- The terms of bonds, codes, conventions, rankings and licences have no history. If they are changed, results can change.

## Access

- A script sees only sources with a licence that is valid today, covers the user and permits both `calculate` and `display`. Whoever passes results on has to check the rights to export and redistribute.
- If the best series of a selection is not licensed for the user, the next one is used.
- ISIN and other codes can be used to find an instrument, but scripts cannot read them, because their licence has not been clarified.
- Each run uses one connection and one read only transaction, so all commands see the same state of the database.

## Known gaps

- Zero curves, single trades (`tblPriceObservations`) and results of auctions cannot be read yet.
- Reading licensed data is not recorded in `tblAccessLog`, and runs are not recorded in `tblRuns`.
- Floating rate, inflation linked and callable bonds have prices, but no terms and yields.

## Tests

The tests with a database need the same setup as those of [fimalib-db](../fimalib-db/README.md#tests).
