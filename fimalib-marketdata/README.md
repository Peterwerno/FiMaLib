# FiMaLib Market Data

A building block of the [script language](../fimalib-script/README.md) that reads bonds, shares, prices, yield curves and portfolios from the [FiMaLib database](../fimalib-db/README.md), and a program that runs scripts from the command line. It never writes to the database.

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

[bund-yields.xml](examples/bund-yields.xml) calculates the yields of all German government securities and compares them with those of the Bundesbank. It needs the imports `bunds` and `bund-prices`. [bund-spreads.xml](examples/bund-spreads.xml) compares the prices with the zero curve and also needs `bund-curve`. [us-bund-curves.xml](examples/us-bund-curves.xml) compares the US and German yield curves for 1 to 10 years and only needs `us-curve` and `bund-curve`. [bund-inflation.xml](examples/bund-inflation.xml) values the German [inflation linked bonds](#inflation-linked-bonds) and names the sources in each row, it also needs `bunds-history`, `bund-index` and `bund-curve`. [bund-forwards.xml](examples/bund-forwards.xml) calculates the German one year forward rates and only needs `bund-curve`. [swap-values.xml](examples/swap-values.xml) derives swap curves from invented quotes and values a swap and a floating rate note, it needs no import. [options.xml](examples/options.xml) values an American option, a cap and a swaption with invented quotes, it needs no import either. [bund-future-option.xml](examples/bund-future-option.xml) derives the volatility and the Greeks of an option on the Bund future from its price, also without an import. [bund-future.xml](examples/bund-future.xml) finds the cheapest to deliver bond for the price of a future and needs `bunds` and `bund-prices`. [share-statistics.xml](examples/share-statistics.xml) calculates volatility, correlation, beta and alpha of a share from [own prices](../fimalib-import/README.md#own-share-data). [portfolio-value.xml](examples/portfolio-value.xml) values a [portfolio](../fimalib-portfolio/README.md), [portfolio-options.xml](examples/portfolio-options.xml) one with a cap and a swaption. See [fimalib-import](../fimalib-import/README.md).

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
| `<bonds country currency maturityFrom maturityTo source kind>` *into* | Finds bonds that are outstanding on the trade date, in the order of their maturity. All criteria are optional. `country` is the code of the issuer's country, or `'SNAT'` for supranational issuers. `kind` is `'nominal'` (default) or `'inflation'` for inflation linked bonds. Needs schema 1.9.0. Bonds that FiMaLib cannot value are left out |
| `<bond of source>` *name currency coupon start maturity* | Reads the terms of a bond |
| `<quote of maxAge ...>` *into date sourceName* | Reads the price for the trade date. With `maxAge`, the latest price of up to that many calendar days before is used, if there is none for the trade date |
| `<quotes of from to ...>` *dates values* | Reads the prices of a period into two lists. Without `to` it ends on the trade date |
| `<bondYield of price source>` *into settlement accrued* | Calculates the yield of a clean price |
| `<bondPrice of yield source>` *into settlement accrued* | Calculates the clean price of a yield |
| `<bondPrice of curve spread inflation source>` *into settlement accrued* | Calculates the clean price with a curve. The optional `spread` is added to all zero rates |
| `<bondSpread of price curve inflation source>` *into settlement accrued* | Calculates the spread over the zero rates of a curve (z-spread) of a clean price |
| `<indexRatio of date source>` *into referenceIndex sourceName* | Calculates the index ratio of an [inflation linked bond](#inflation-linked-bonds) for a settlement date, by default that of the trade date |
| `<breakevenInflation of price curve source>` *into lastMonth* | Calculates the inflation per year with which a nominal curve gives the price of an inflation linked bond. `lastMonth` is the end of the last month whose index was known |
| `<curve of>` *name currency kind compounding date sourceName* | Reads what a curve consists of, `kind` is `zero` or `par` |
| `<zeroRate of term compounding>` *into date* | Reads the zero rate for a term in years, or derives it from par rates. `compounding` converts it to `'annual'`, `'semiannual'` or `'continuous'`, otherwise it is that of the curve |
| `<forwardRate of start term compounding>` *into date* | Calculates the zero rate for a term in years that begins `start` years after the trade date, e.g. the rate for one year in five years with `start="5" term="1"`. `compounding` as in `zeroRate` |
| `<parRate of term>` *into date* | Reads the par rate for a term in years |
| `<discountFactor of to>` *into date* | Calculates the discount factor from the trade date to another date |
| `<adjustedQuotes of from to ...>` *dates values* | Reads the prices of a [share](#shares) without the jumps caused by splits and dividends |
| `<volatility of from to ...>` *into observations* | Calculates the volatility per year |
| `<correlation of with from to ...>` *into observations* | Calculates the correlation of the returns of two shares or indices |
| `<beta of market from to riskFree ...>` *into error alpha alphaError rSquared observations* | Calculates beta and, with `riskFree`, alpha per year of a share against an index. `error` and `alphaError` are the standard errors |
| `<swapCurve convention terms rates discountCurve fixing fraStarts fraRates>` *into* | Derives the curve of a reference rate from quoted [swaps](#swaps) |
| `<swapRate convention term end start discountCurve forwardCurve>` *into startDate endDate* | Calculates the fixed rate at which a swap is worth nothing, by default from the usual start date. Either `term` in years or `end` is needed |
| `<swapValue convention start end rate spread notional payFixed discountCurve forwardCurve>` *into parRate* | Calculates the present value of a swap for the party that pays (`payFixed="true"`) or receives the fixed rate, including accrued interest |
| `<fraValue convention start rate notional payFixed discountCurve forwardCurve>` *into parRate* | Calculates the present value of a forward rate agreement for one period of the reference rate. `parRate` is the forward rate |
| `<floaterPrice convention start maturity margin settlement spread discountCurve forwardCurve>` *into accrued* | Calculates the clean price of a floating rate note per 100 nominal. `spread` is the spread over the zero rates, by default 0 |
| `<floaterSpread convention start maturity margin settlement price discountCurve forwardCurve>` *into accrued* | Calculates the spread over the zero rates of a clean price |
| `<optionValue type style spot strike expiry volatility curve dividendYield dividendDates dividends>` *into delta gamma vega theta rho* | Calculates the value of an [option](#options) on one share |
| `<optionVolatility type style spot strike expiry price curve dividendYield dividendDates dividends>` *into* | Calculates the volatility of a price |
| `<futureOptionValue type style premium futurePrice strike expiry volatility curve>` *into delta gamma vega theta rho* | Calculates the value of an option on a future, in the unit of its price |
| `<futureOptionVolatility type style premium futurePrice strike expiry price curve>` *into* | Calculates the volatility of a price |
| `<capValue convention type start end strike notional volatility volatilityType shift discountCurve forwardCurve>` *into delta gamma vega theta rho* | Calculates the present value of a cap or floor |
| `<capVolatility convention type start end strike notional value volatilityType shift discountCurve forwardCurve>` *into* | Calculates the volatility of a present value, the same for all periods |
| `<swaptionValue convention expiry start term end strike notional payFixed volatility volatilityType shift discountCurve forwardCurve>` *into forwardRate delta gamma vega theta rho* | Calculates the present value of a European swaption. Either `term` in years or `end` of the swap is needed |
| `<swaptionVolatility convention expiry start term end strike notional payFixed value volatilityType shift discountCurve forwardCurve>` *into forwardRate* | Calculates the volatility of a present value |
| `<conversionFactor of delivery method notionalCoupon>` *into* | Calculates the conversion factor of a bond for a [future](#bond-futures) |
| `<cheapestToDeliver bonds prices delivery method notionalCoupon futurePrice repoRate>` *into factor impliedRepo grossBasis fairPrice* | Finds the cheapest to deliver bond of a future |
| `<portfolio name>` *into currency* | Finds a [portfolio](#portfolios) you may read by its name or its number as a text |
| `<positions of>` *instruments names kinds quantities currencies* | Reads the quantities of a portfolio on the trade date, without money. No licence for prices is needed |
| `<portfolioValue of maxAge ...>` *into instruments names kinds quantities prices priceDates accrued due values currencies baseValues deltas gammas vegas thetas rhos messages* | Values a portfolio on the trade date. `into` is the total in the currency of the portfolio, the lists have one entry for each position and cash balance |

Settlement date and yield formula follow from the [market convention](../fimalib-db/README.md#market-conventions) on the trade date. Numbers of instruments are valid in one installation only. `sourceName` is the name of the source of the value, so that a script can show it next to each value.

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
- **Gold** is a value that a person has [approved](../fimalib-review/README.md) after it was recorded. Imported values are silver. Values marked as suspicious or rejected are never used. If it is corrected later, the reviewed version counts until the correction has been reviewed. A withdrawn value is missing in any case.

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

### Inflation linked bonds

```xml
<bondYield of="id" price="price" into="realYield" accrued="accrued"/>
<indexRatio of="id" into="ratio"/>
<assign name="amount" value="(price + accrued) * ratio"/>
<breakevenInflation of="id" price="price" curve="curve" into="breakeven"/>
<bondPrice of="id" curve="curve" inflation="0.02" into="fair"/>
```

The German bonds need the imports `bunds`, `bunds-history` and then `bund-index`, and schema 1.14.0.

- **Prices, accrued interest and yields are real,** as they are quoted: without inflation. Only multiplied by the index ratio they are amounts of money.
- **Index ratio:** reference index of the settlement date divided by that of the start of the bond. The reference index is that of the third month before, interpolated by days, and both are rounded to five decimals.
- **Payments:** Coupons are multiplied by the index ratio of their date. The redemption is, too, but it is never below par.
- **`inflation`** is the expected inflation per year. It is needed for `bondPrice` and `bondSpread` with a curve, because the curve has nominal rates. It counts from the last known month and is the same for all months. The usual course of the prices within a year is not taken into account, which matters most for bonds with a short remaining life.
- **`breakevenInflation`** contains premiums for risk and liquidity. It is not a forecast.
- **The right to par** at redemption is only calculated for the given inflation, without the value of an option. This matters for new bonds and expected falling prices.
- **Known index values:** An index value counts from the 21st of the following month, that of January from 1 March, or when it was recorded if that is later. Values that the settlement date needs are always used.
- **Settlement until 1 March 2026** uses the index with the base year 2015, as the Finanzagentur did.
- **Checked** on 27 December 2026 with the three German bonds and the Bundesbank prices of 23 December 2026: real yields and amounts to pay agree with those of the Bundesbank in all published decimals.
- Futures cannot have these bonds as deliverable bonds.

### Swaps

```xml
<swapCurve convention="'EUR_ESTR_OIS'" terms="[0.5, 1, 2, 5, 10]" rates="oisRates" into="estr"/>
<swapCurve convention="'EUR_EURIBOR_6M'" fixing="0.0213" terms="[2, 5, 10]" rates="swapRates" discountCurve="estr" into="euribor"/>
<swapValue convention="'EUR_EURIBOR_6M'" start="start" end="end" rate="0.025" notional="1e7" payFixed="true"
           discountCurve="estr" forwardCurve="euribor" into="value"/>
```

- **`convention`** is a code from the [database](../fimalib-db/README.md#conventions-of-swaps) and provides the reference rate and all terms. New swaps follow the rule of the trade date, running contracts that of their start date. These commands need schema 1.6.0.
- **Curves:** `discountCurve` discounts the payments, `forwardCurve` projects the reference rate. For overnight rates, `forwardCurve` can be left out, then the discount curve is used. Any zero or par curve of the same currency is possible. `curveSource`, `curveQuality` and `curveMaxAge` apply to both curves if they come from the database.
- **`swapCurve`** stores a negative number, which can be used like the number of a curve in all commands, e.g. in `zeroRate` or `bondPrice`. It is valid for this run and this trade date only. `terms` are years in whole months, counted from the usual start date. `fixing` is the rate for the first period and `fraRates` are those for periods that begin `fraStarts` years after the usual start date.
- **Between the quotes** the zero rates (continuous, Act/365) are interpolated linearly. They are constant before the first quote, after the last one the script fails.
- **Fixings** are needed for each period that has begun. They are read from the time series `fixing` of the reference rate, `fixingSource` chooses the source. Instead, `fixingDates` and `fixings` can provide them. A missing fixing is an error and never replaced. For overnight rates, the date is the start of the night and not the day of publication.
- **Settlement of notes:** `settlement` has to be given, because it differs between markets.

### Options

```xml
<optionValue type="'put'" style="'american'" spot="price" strike="100.0" expiry="date('2027-12-17')" volatility="0.25" curve="curve"
             dividendDates="[date('2027-05-12')]" dividends="[2.0]" into="value" delta="delta"/>
<swaptionValue convention="'EUR_EURIBOR_6M'" expiry="date('2027-12-23')" term="5" strike="0.0275" payFixed="true" notional="1e7"
               volatility="0.0075" volatilityType="'normal'" discountCurve="estr" forwardCurve="euribor" into="value"/>
```

- **All values** are those of the holder. The sensitivities (Greeks) are derivatives: divide `vega` and `rho` by 100 for one percentage point and by 10,000 for one basis point. `theta` is the change of the value until the next calendar day.
- **Shares:** `type` is `'call'` or `'put'`, `style` is `'european'` or `'american'`. `spot` is the price on the trade date, e.g. from `quote`. `curve` must have the currency of the share, this is not checked. `volatility` can come from the command `volatility`, but the past only gives an estimate.
- **Dividends:** `dividendDates` are ex dates and `dividends` the expected amounts for one share. They are not read from the database. `dividendYield` is a continuous rate per year and fits better to an index. For an index that contains the dividends, such as the DAX, leave both out.
- **Futures:** `premium="'margined'"` is for options whose premium is settled every day like the future, as for the options on the Euro-Bund future at Eurex. They have no `curve`, and `rho` is 0. With `'upfront'`, the premium is paid at once and `curve` is needed. `volatility` is that of the price of the future, not of its yield. `expiry` is the last trading day of the option, which has to be looked up at the exchange. For euros per contract, multiply by the value of one point (1,000 for the Euro-Bund future).
- **Caps and floors:** `type` is `'cap'` or `'floor'`. All periods from `start` to `end` belong to the cap. For a new cap, `start` is usually the beginning of the second period, because the rate of the first one is already known.
- **Swaptions:** `payFixed="true"` is the right to pay the fixed rate `strike`. The swap begins at the usual time after `expiry`, unless `start` is given. `forwardRate` is the fixed rate at which the swap is worth nothing, `delta` and `gamma` refer to it.
- **`volatilityType`** has to be given for caps, floors and swaptions: `'normal'` for a volatility in units of the rate (0.0075 for 75 basis points), `'lognormal'` for a relative one (0.2 for 20%). `shift` is added to the rates in the lognormal model, so that they can be negative, e.g. 0.03.
- **Curves, conventions and fixings** work as for [swaps](#swaps). Swaptions follow the rule of their expiry date.

### Bond futures

- `delivery` is the delivery date. `method` is `'eurex'`, `'cbotQuarters'` for futures on US Treasuries of 10 years and more, or `'cbotMonths'` for those of 2, 3 and 5 years. `notionalCoupon` is 0.06 by default, Euro-Buxl futures need 0.04.
- `bonds` and `prices` are the deliverable bonds and their clean prices on the trade date, in the same order. The script has to choose the bonds, compare them with the list of the exchange. All must have the same settlement date.
- With `futurePrice`, the cheapest bond is the one with the highest implied repo rate. With `repoRate`, `fairPrice` is the price of the future at which delivering the cheapest bond gives no profit. Options of the seller, such as choosing the day or changing the bond, are not valued.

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
- **Percent of the nominal value:** [Historical shares](../fimalib-import/README.md#historical-prices) were quoted this way. Their dividends in percent cannot be reinvested, use `returns="'price'"`.
- **Alpha is uncertain.** Look at `alphaError` before using it.

### Portfolios

```xml
<portfolio name="'Bonds'" into="portfolio"/>
<portfolioValue of="portfolio" maxAge="3" into="total" names="names" values="values" messages="messages"/>
```

[fimalib-portfolio](../fimalib-portfolio/README.md) describes how to create, share and book portfolios. These commands need schema 1.8.0.

| Attribute | Meaning |
| --- | --- |
| `source`, `priceType`, `closing`, `quality`, `selection` | As for `quote`, for the prices of all bonds, shares and futures, also as underlyings of options. If all are missing, the selection of the portfolio applies. Use a selection if the prices come from several sources |
| `maxAge` | Greatest age of the prices in days, by default 0. `priceDates` has the dates |
| `eventSource` | Source of the dividends and splits |
| `exchangeCurrencies`, `exchangeRates` | Currencies and the value of one unit in the currency of the portfolio |
| `discountCurve` | Curve for swaps, FRAs, floating rate notes and options |
| `optionCurves` | Further curves for options on shares, indices and futures in other currencies |
| `volatilityOf`, `volatilities` | Names of the options, caps, floors and swaptions, and a volatility for each |
| `volatilityTypes`, `shifts` | For the same names, as in [options](#options): `'normal'` or `'lognormal'`. The types are needed for caps, floors and swaptions |
| `dividendInstruments`, `dividendDates`, `dividends` | Numbers of the shares, ex dates and expected dividends for options |
| `yieldInstruments`, `dividendYields` | Numbers of the shares or indices and their dividend yields for options |
| `conventions`, `forwardCurves` | Codes of conventions and the forward curve for each, needed for Euribor |
| `floaterSpread` | Spread over the zero rates for all floating rate notes, by default 0 |
| `fixingRates`, `fixingDates`, `fixings` | Names of the reference rates, dates and fixings. For rates that are not named, the database is used, with `fixingSource` |

- **Trades** count from their trade date, with their whole cash amount.
- **Bonds** are valued with the accrued interest of a trade on this day. A coupon that is paid before its settlement still belongs to the holder and is in `due`.
- **Payments that have not been booked** are calculated, included in `due` and in the value, and reported in `messages`. This also applies to dividends, splits, redemptions and payments of swaps. A payment counts as booked if the portfolio has a `coupon`, `dividend`, `split`, `redemption` or `interest` of this instrument up to 10 days after its date. The amount is not compared.
- **Inflation linked bonds** have their real price in `prices`, while `accrued`, `due` and the value include the index ratio.
- **Futures** are worth the profit since the trades minus the margins that have been booked. An open future after its last trading day is an error.
- **Swaps and FRAs** have their value per 100 notional in `prices`. **Floating rate notes** have a price from the curves, not a market price.
- **Options** need a volatility for every open position. `prices` are for one share or point, for caps, floors and swaptions per 100 notional. Sold options have a negative value. An open option after its expiry is an error, and so is one on a share that was split after the first booking.
- **Greeks** (`deltas`, `gammas`, `vegas`, `thetas`, `rhos`) are for the whole position in its currency, each for its own underlying, and only for options. They are 0 for everything else, although a share or a swap has a delta, too.
- **Dividends for options** are not read from the database. If none are given, `messages` says so. A dividend yield of 0 confirms that there are none.
- **Past payments of swaps, caps, floors and floating rate notes** need the old fixing. If it is missing, `messages` says that the payment is NOT included.
- **Everything else that is missing is an error:** prices, licences, curves, volatilities, current fixings or exchange rates. There is no total without a position, and the error names all positions concerned.
- **Always show `messages`** with the result.

### Repeating a calculation

- The trade date is always given by the script. There is no function for the current date.
- `knownAt` uses only prices, curves and reviews that were recorded up to this time. Without it, the start of the run counts. Pass it if a result has to be repeated later.
- Bookings of portfolios that were recorded or reversed after `knownAt` are not taken into account.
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
- Portfolios are visible for their owner and for users and groups they are [shared](../fimalib-portfolio/README.md#access) with. They and their contracts cannot be found with `instrument`.
- ISIN and other codes can be used to find an instrument, but scripts cannot read them, because their licence has not been clarified.
- Each run uses one connection and one read only transaction, so all commands see the same state of the database.

## Known gaps

- Curves with cubic splines and histories of curves are not supported yet.
- There is no source for swap rates, fixings of ESTR and Euribor, repo rates and exchange rates: scripts need them as inputs, or fixings as own time series in the database. Prices of futures have to be imported from own files.
- Swaps are limited to fixed against ESTR, Euribor 3M or Euribor 6M. Basis and currency swaps, amortising notionals, floating rate notes with ESTR or a floor, and curves with cubic splines from swap rates are missing in scripts.
- Volatilities have to be given, there is no source for them. Each option has one volatility, without a surface or a smile.
- The deliverable bonds of a future have to be chosen by the user.
- Shares cannot be chosen by venue or with a `selection`, and `quality` covers their prices only, not dividends and splits. The risk free rate cannot follow a curve over time.
- Single trades (`tblPriceObservations`) and results of auctions cannot be read yet.
- Reading licensed data is not recorded in `tblAccessLog`, and runs are not recorded in `tblRuns`.
- Floating rate and callable bonds in the database have prices, but no terms and yields. Inflation linked bonds of other countries can be valued if their terms and index are in the database, but there is no import and only the German rules have been checked.

## Tests

The tests with a database need the same setup as those of [fimalib-db](../fimalib-db/README.md#tests).
