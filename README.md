# FiMaLib

Financial Mathematics Library – the open source financial maths library and market data database system.

## Modules

| Module | Contents |
| --- | --- |
| `fimalib-calc` | Numbers, matrices, formula parser, calendars and holiday rules, daycount conventions |
| `fimalib-instrument` | Yield curves (linear, cubic splines, Svensson) and valuation of fixed rate bonds and bills with a yield or a zero curve, market conventions, volatility, correlation, beta and alpha of shares |
| `fimalib-script` | [XML based script language](fimalib-script/README.md) with formulas, lists, loops, procedures and error handling |
| `fimalib-simulation` | Monte Carlo simulation as a building block of the script language |
| `fimalib-db` | [Database schema](fimalib-db/README.md) for MariaDB, reading bonds with their market conventions |
| `fimalib-import` | [Import](fimalib-import/README.md) of German and US government bonds from official sources, and of own share prices |
| `fimalib-marketdata` | [Bonds, shares and prices](fimalib-marketdata/README.md) from the database as a building block of the script language, and a program that runs scripts |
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

Rates and yields are decimal numbers (0.022 = 2.2%), prices are per 100 nominal.

Market conventions choose the settlement date and the yield formula from the trade date, see [fimalib-db](fimalib-db/README.md#market-conventions).

## Conventions

- Dates are `java.time.LocalDate`. Months count from 1 to 12, weekdays from 1 (Monday) to 7 (Sunday).
- Yields are ICMA yields, compounded with the coupon frequency, unless a `YieldMethod` or a market convention is given.
- Z-spreads are added to the zero rates, in the compounding of the curve.
- A bootstrapped curve has a zero rate for the maturity of each par rate, and a bond with the par rate as its coupon is worth 100. Between the maturities the zero rates are interpolated. Where many maturities are missing, e.g. between 10 and 20 years, the result depends on the interpolation. In a test with a smooth curve and the maturities of the US Treasury, the zero rates were off by up to 5.5 basis points with linear interpolation and 0.6 with cubic splines.

## Known issues

- The formula parser in `fimalib-calc` does not support scientific notation: `1e-3` is evaluated as -2 instead of 0.001. The script language has a parser of its own without this error.

## License

LGPL 2.1 or later, see [LICENSE](LICENSE).
