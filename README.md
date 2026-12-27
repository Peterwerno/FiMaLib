# FiMaLib

Financial Mathematics Library – the open source financial maths library and market data database system.

## Modules

| Module | Contents |
| --- | --- |
| `fimalib-calc` | Numbers, matrices, formula parser, calendars and holiday rules, daycount conventions |
| `fimalib-instrument` | Yield curves (linear, cubic splines, Svensson) and valuation of fixed rate bonds and bills with a yield or a zero curve, inflation linked bonds, forward rates, swaps, FRAs and floating rate notes with separate curves for discounting and forward rates, bond futures, options on shares and futures, caps, floors and swaptions with their Greeks, market conventions, volatility, correlation, beta and alpha of shares |
| `fimalib-script` | [XML based script language](fimalib-script/README.md) with formulas, lists, loops, procedures and error handling |
| `fimalib-simulation` | Monte Carlo simulation as a building block of the script language |
| `fimalib-db` | [Database schema](fimalib-db/README.md) for MariaDB, reading bonds and swaps with their market conventions |
| `fimalib-portfolio` | [Portfolios](fimalib-portfolio/README.md) of users with access rights, contracts and bookings |
| `fimalib-import` | [Import](fimalib-import/README.md) of German and US government bonds from official sources, and of own prices of shares and futures |
| `fimalib-review` | [Review](fimalib-review/README.md) of imported values: finds conspicuous ones and approves the others as gold |
| `fimalib-marketdata` | [Bonds, shares, prices and the valuation of portfolios](fimalib-marketdata/README.md) from the database as a building block of the script language, and a program that runs scripts |
| `FiMaLibDB` | Old database layer (NetBeans project), not part of the Maven build, to be replaced |

The calculation modules must not depend on a database. `fimalib-db` depends on them, never the other way round.

## Build

Requires Java 17 or later and Maven.

    mvn verify

## Example

```java
FixedRateBond bond = new FixedRateBond(
        Currency.getInstance("EUR"),
        LocalDate.of(2024, 2, 15), LocalDate.of(2034, 2, 15),
        0.022, 1, new DAct_Act_ICMA());

LocalDate settlement = LocalDate.of(2026, 6, 1);

double yield = bond.getYield(settlement, 97.50);
double accrued = bond.getAccruedInterest(settlement);
double duration = bond.getModifiedDuration(settlement, yield);
```

With a zero curve, e.g. from published zero rates, and a market price:

```java
ZeroCurve curve = new ZeroCurve(zeroRates, tradeDate,
        new CubicSplinesInterpolator(new DAct_365(), LinearCurveInterpolatorExtrapolator.EXTRAPOLATE_CONSTANT),
        new DAct_365(), Compounding.CONTINUOUS);

double price = bond.getCleanPrice(settlement, curve, 0.0);
double spread = bond.getZSpread(settlement, curve, 97.50);
```

Par yields and swap rates cannot be used for discounting directly. A `ZeroCurveBootstrapper` derives the zero curve from them:

```java
ZeroCurve curve = new ZeroCurveBootstrapper(tradeDate,
        new CubicSplinesInterpolator(new DAct_365(), LinearCurveInterpolatorExtrapolator.EXTRAPOLATE_CONSTANT),
        new DAct_365(), Compounding.CONTINUOUS)
        .addParRates(parRates, 2, new DAct_Act_ICMA())
        .build();
```

Shares, with prices as they were traded (package `org.fimalib.instrument.equity`):

```java
PriceHistory share = new PriceHistory(prices).adjust(List.of(
        CorporateAction.split(LocalDate.of(2026, 6, 8), 4),
        CorporateAction.dividend(LocalDate.of(2026, 5, 12), 1.25)));
ReturnAnalysis weekly = new ReturnAnalysis(ReturnPeriod.WEEKLY, LocalDate.of(2026, 12, 23));

double volatility = weekly.getVolatility(share).value();
ReturnAnalysis.MarketModel model = weekly.getMarketModel(share, index, date -> 0.02);
double beta = model.beta();
```

### Forward rates, swaps and floating rate notes

Every zero curve gives forward rates, e.g. the rate for one year in five years, and the whole curve as it is implied for a later date:

```java
double forward = curve.getForwardRate(tradeDate.plusYears(5), tradeDate.plusYears(6), Compounding.ANNUAL);
ZeroCurve inFiveYears = curve.getForwardCurve(tradeDate.plusYears(5));
```

Swaps are discounted with one curve (OIS) and their floating interest is projected with another one for each reference rate. A `SwapCurveBootstrapper` derives both from quoted swaps:

```java
RateIndex estr = RateIndex.overnight("ESTR", target, new DAct_360());
RateIndex euribor = RateIndex.term("Euribor 6M", 2, target, new DAct_360());

// Overnight index swaps are discounted with their own curve
ZeroCurve oisCurve = new SwapCurveBootstrapper(estr, tradeDate, null, interpolator1, new DAct_365(), Compounding.CONTINUOUS)
        .addSwap(ois1Year).addSwap(ois5Years).addSwap(ois10Years)
        .build();
ZeroCurve euriborCurve = new SwapCurveBootstrapper(euribor, tradeDate, oisCurve, interpolator2, new DAct_365(), Compounding.CONTINUOUS)
        .addRate(spot, spot.plusMonths(6), euriborFixing).addSwap(swap2Years).addSwap(swap10Years)
        .build();

RateMarket market = new RateMarket(oisCurve)
        .setForwardCurve(estr, oisCurve)
        .setForwardCurve(euribor, euriborCurve)
        .addFixing(euribor, lastFixingDate, 0.0207);

InterestRateSwap payer = new InterestRateSwap(
        new FixedLeg(eur, 10_000_000, 0.025, new PaymentSchedule(start, end, 1, target, BusinessDayRule.MODIFIED_FOLLOWING), new D30_360_ISDA()),
        new FloatingLeg(eur, 10_000_000, euribor, 0.0, new PaymentSchedule(start, end, 2, target, BusinessDayRule.MODIFIED_FOLLOWING)));

double value = payer.getPresentValue(market);
double parRate = payer.getParRate(market);
```

`FloatingRateNote` and `ForwardRateAgreement` use the same `RateMarket`. `target` is a calendar with the weekend and the holidays of TARGET; a new `GregorianCalendar` has no weekend until `setWeekend` is called.

The [database](fimalib-db/README.md#conventions-of-swaps) has the usual conventions of swaps in euro, and [scripts](fimalib-marketdata/README.md#swaps) can use them to derive curves and to value swaps, FRAs, floating rate notes and bond futures.

### Bond futures

`BondFuture` calculates conversion factors, implied repo rates and the cheapest to deliver bond (CTD) for the futures of Eurex and CBOT:

```java
BondFuture bundFuture = new BondFuture(LocalDate.of(2027, 3, 10), 0.06, ConversionFactorMethod.EUREX_ANNUAL);

double factor = bundFuture.getConversionFactor(bond);
DeliverableBond cheapest = bundFuture.getCheapestToDeliver(deliverableBonds, settlement, futurePrice);
double impliedRepo = bundFuture.getImpliedRepoRate(cheapest, settlement, futurePrice);
double fairPrice = bundFuture.getFairPrice(deliverableBonds, settlement, repoRate);
```

The deliverable bonds have to be given with their prices. The notional coupon is 6%, for Euro-Buxl futures 4%. CBOT needs `CBOT_MONTHS` for the futures on notes of 2, 3 and 5 years and `CBOT_QUARTERS` for all longer ones.

### Options

Options on shares can be European or American, with dividends as amounts or as a yield (package `org.fimalib.instrument.option`):

```java
ShareMarket share = new ShareMarket(100.0, curve, 0.0, Map.of(LocalDate.of(2027, 5, 12), 2.0));
ShareOption put = new ShareOption(OptionType.PUT, ExerciseStyle.AMERICAN, 100.0, LocalDate.of(2027, 12, 17));

OptionValuation result = put.getValue(share, 0.25);
double delta = result.delta();
double implied = put.getImpliedVolatility(share, 10.0);
```

Options on futures differ in when the premium is paid. At Eurex, options on the Euro-Bund future are American and their premium is margined every day (`MARGINED`), so that no curve is needed. With `UPFRONT`, the premium is discounted:

```java
FutureOption call = new FutureOption(OptionType.CALL, ExerciseStyle.AMERICAN, PremiumStyle.MARGINED, 129.0, LocalDate.of(2027, 2, 19));
FutureMarket future = new FutureMarket(128.5, tradeDate);
double volatility = call.getImpliedVolatility(future, 1.02);
```

Caps, floors and swaptions use the same `RateMarket` as swaps. Their volatility always comes with its model, Black (`lognormal`, `shiftedLognormal`) or Bachelier (`normal`):

```java
CapFloor cap = new CapFloor(OptionType.CALL, new FloatingLeg(eur, 10_000_000, euribor, 0.0, schedule), 0.03);
double value = cap.getValue(market, Volatility.normal(0.0075)).value();

// The right to enter into the swap, here as the payer of the fixed rate
Swaption swaption = new Swaption(payer, expiry);
Volatility implied = swaption.getImpliedVolatility(market, 250_000, Volatility.shiftedLognormal(0.2, 0.03));
```

Rates and yields are decimal numbers (0.022 = 2.2%), prices are per 100 nominal.

Market conventions choose the settlement date and the yield formula from the trade date, see [fimalib-db](fimalib-db/README.md#market-conventions).

## Conventions

- Dates are `java.time.LocalDate`. Months count from 1 to 12, weekdays from 1 (Monday) to 7 (Sunday).
- Yields are ICMA yields, compounded with the coupon frequency, unless a `YieldMethod` or a market convention is given.
- Z-spreads are added to the zero rates, in the compounding of the curve.
- A bootstrapped curve has a zero rate for the maturity of each par rate, and a bond with the par rate as its coupon is worth 100. Between the maturities the zero rates are interpolated. Where many maturities are missing, e.g. between 10 and 20 years, the result depends on the interpolation. In a test with a smooth curve and the maturities of the US Treasury, the zero rates were off by up to 5.5 basis points with linear interpolation and 0.6 with cubic splines.
- Values of swaps and FRAs are present values in units of the currency on the date of the discount curve. Payments on this date are not included.
- A term rate is projected for the interest period itself. Rates that were fixed before the valuation date have to be given; a missing fixing or forward curve is an error and never replaced by another value.
- Swaps, FRAs and floating rate notes agree with QuantLib 1.44.1 to within 0.01 for a notional of 10 million, see `InterestRateSwapTest`.

- **Greeks** are for the holder. Delta, gamma, vega and rho are derivatives: divide vega and rho by 100 for one percentage point and by 10,000 for one basis point. Theta is the change of the value until the next calendar day, if rates develop as the forward rates. For caps, floors and swaptions, delta and gamma are for the forward rate and rho is for the discount curve only.
- **Dividends** given as amounts are subtracted from the price of the share with their present value, and the volatility applies to the rest (escrowed dividends). Volatilities of other programs with another dividend model differ a little.
- **Options agree with QuantLib 1.44.1:** European options, caps, floors and swaptions to within rounding, American options to within 0.0005 for a share price of 100, see `ShareOptionTest`, `FutureOptionTest` and `RateOptionTest`. The rho of American options is less accurate, to within 0.1.

## Known issues

- The formula parser in `fimalib-calc` does not support scientific notation: `1e-3` is evaluated as -2 instead of 0.001. The script language has a parser of its own without this error.
- The fair price of a bond future does not include the options of the seller, i.e. to choose another bond or, for CBOT, the day of delivery.
- Not supported yet: swaps in two currencies, changing notionals, the floor at 0% of many floating rate notes, and overnight rates with a lookback or a lockout, as in many notes with SOFR or €STR.

- Each option has one volatility. There are no volatility surfaces or smiles, and no source for volatilities.
- Not supported yet: caps and floors on overnight rates, Bermudan swaptions and swaptions settled with the par yield.

## License

LGPL 2.1 or later, see [LICENSE](LICENSE).
