# FiMaLib Portfolio

Portfolios with their access rights, contracts and bookings in the [FiMaLib database](../fimalib-db/README.md) (schema 1.8.0), and a program to manage them from the command line. [Scripts](../fimalib-marketdata/README.md#portfolios) value them.

## Usage

    mvn package
    export FIMALIB_DB_URL=jdbc:mariadb://localhost/ FIMALIB_DB_USER=fimalib FIMALIB_DB_PASSWORD=... FIMALIB_USER_ID=...
    java -cp "fimalib-portfolio/target/fimalib-portfolio-0.1.0-SNAPSHOT.jar:fimalib-portfolio/target/lib/*" \
        org.fimalib.portfolio.Main create Bonds EUR

| Command | Meaning |
| --- | --- |
| `list` | All portfolios you may read |
| `create <name> <currency> [selection]` | New portfolio of your own. The currency is that of the total, `selection` chooses the prices for its valuation (`tblSeriesSelections`) |
| `create-model <name> <currency> [selection]` | The same for a model portfolio. The kind is only a label |
| `load <portfolio> <file>` | Adds [contracts](#contracts) or [bookings](#bookings) from a CSV file |
| `reverse <portfolio> <reference> [comment]` | Cancels a booking |
| `positions <portfolio> [date]` | Quantities and cash balances. `paid` is the part of the balance that has been settled |
| `bookings <portfolio> [date]` | All bookings up to a date |
| `access <portfolio>` | Who may use your portfolio |
| `share <portfolio> user\|group <number> read\|write` | Gives a user or a group access, or changes it |
| `unshare <portfolio> user\|group <number>` | Withdraws this access |

`<portfolio>` is a name or a number. `FIMALIB_USER_ID` is the number of the user in `tblUsers`, see [how to create one](../fimalib-marketdata/README.md#running-a-script).

In Java, `new PortfolioStore(connection, userId)` has the same functions.

## Access

- **Owner:** A portfolio belongs to one user and is only visible for this user at first. The owner may do everything.
- **Sharing:** The owner can share it with single users and with groups, each to `read` or to `write` (read, book, add contracts). If several rights apply, the highest counts. Only the owner can share it further.
- **Groups** are those of `tblGroups`, which also have the licences for sources of prices.
- **No access** looks the same as a portfolio that does not exist.
- **Prices have their own rights.** Who may see a portfolio but has no licence for a source sees the holdings, but cannot value them with these prices.
- **Deleted users** have no access. An administrator can enter another owner in `tblPortfolios.fldOwnerUserID`.

**FiMaLib checks these rights, the database does not, and there is no login yet.** The user is the one in `FIMALIB_USER_ID`. Whoever has the password of the database account can use the number of another user or read the tables directly. Until there is a login, give this password only to people who may see all portfolios.

## Contracts

Swaps, FRAs, floating rate notes and options belong to one portfolio and are not visible outside of it. Load them before their bookings, see [contracts.csv](examples/contracts.csv):

    name,kind,convention,start,end,rate,spread,payfixed
    Payer 2033,swap,EUR_EURIBOR_6M,2024-03-15,2033-03-15,0.025,0.001,true
    FRA 9x15,fra,EUR_EURIBOR_6M,2027-09-28,,0.02,,false
    Note 2033,floater,EUR_EURIBOR_6M,2024-03-15,2033-03-15,,0.004,

- `convention` is a code of the [conventions of swaps](../fimalib-db/README.md#conventions-of-swaps) and provides all other terms on the start date. Contracts with different terms are not supported.
- `rate` and `spread` are decimal numbers (0.025 = 2.5%). With `payfixed` = `true`, a positive quantity pays the fixed rate.
- The terms of a contract cannot be changed later.
### Options

Options are contracts with more columns. Those that are not needed can be left out:

    name,kind,convention,start,end,payfixed,underlying,type,style,premium,strike,expiry,multiplier
    ACME put,option,,,,,ACME,put,american,,45,2027-06-18,100
    Bund call,option,,,,,FGBL-2027-03,call,american,margined,129,2027-02-19,
    Cap 2031,cap,EUR_EURIBOR_6M,2027-06-28,2031-12-28,,,,,,0.03,,
    Payer 1y5y,swaption,EUR_EURIBOR_6M,,2032-12-28,true,,,,,0.0275,2027-12-23,

| Column | `option` | `cap`, `floor` | `swaption` |
| --- | --- | --- | --- |
| `underlying` | Code of a share, an equity index or a [future](../fimalib-import/README.md#own-share-data) | | |
| `type`, `style` | `call` or `put`, `european` or `american` | | |
| `premium` | Needed for futures: `margined` if it is settled every day, as for the options on the Euro-Bund future at Eurex, or `upfront` | | |
| `strike` | Price | Rate, 0.03 = 3% | Rate |
| `expiry` | Last day for the exercise | | Last day for the exercise |
| `multiplier` | Number of shares, or value of one index point, for one option. For futures that of the future | | |
| `convention` | | Reference rate and all other terms | The same, for the swap |
| `start`, `end` | | First and last period. For a new cap, the first period is usually left out | The swap. Without `start`, it begins at the usual time after the expiry |
| `payfixed` | | | `true` for the right to pay the fixed rate |

- Futures are listed and the same for everybody. They come from the [import](../fimalib-import/README.md#own-share-data) `shares`.

## Bookings

See [bookings.csv](examples/bookings.csv) and, for [these options](examples/options.csv), [option-bookings.csv](examples/option-bookings.csv). The columns can have any order, and those that are not needed can be left out:

| Column | Contents |
| --- | --- |
| `date` | Trade date, or the day of a payment. Ex date for dividends and splits |
| `settlement` | Settlement date, needed for trades in bonds, notes and shares |
| `kind` | See below |
| `instrument` | A code such as the ISIN, or the name of a contract. A currency or empty for money |
| `quantity` | Nominal, or number of shares or futures |
| `price` | Clean price per 100 for bonds and notes, price of one share, price of the future |
| `accrued` | Accrued interest of the trade as an amount. Enter 0 if there is none |
| `fees` | Fees as an amount |
| `amount` | Change of the cash balance, negative if you pay |
| `currency` | Needed for money without an instrument |
| `reference` | A text that identifies the booking in its portfolio, e.g. the number of the statement |
| `comment` | Any text |

| Kind | For | Enter |
| --- | --- | --- |
| `buy`, `sell` | Everything but money | Positive `quantity` and `price`. Swaps and FRAs have no price, only an `amount` if there is an upfront payment. Caps, floors and swaptions need the premium as `amount`, or 0 |
| `coupon`, `redemption` | Bonds, floating rate notes | Received `amount`; `quantity` and a `price` other than 100 |
| `interest` | Swaps, FRAs, caps, floors, money | Received or paid `amount` |
| `dividend` | Shares | Received `amount` |
| `split` | Shares | `quantity`: change of the number of shares |
| `margin` | Futures, options with a margined premium | Received or paid `amount` |
| `exercise`, `expiry` | Options, swaptions | `quantity`: change of the position, negative for bought and positive for sold options. An `exercise` can have an `amount` if it is settled in cash |
| `deposit`, `withdrawal` | Everything | Money: `amount`. Instruments: `quantity`, which moves them without money, e.g. for holdings you already have. Futures and options with a margined premium also need a `price` |
| `fee` | Everything | `amount`, usually negative |
| `exchange` | Money | One booking for each currency |

- **Inflation linked bonds:** Enter `price` and `accrued` with inflation, i.e. the quoted price multiplied by the index ratio, so that the cash amount is correct. The [valuation](../fimalib-marketdata/README.md#portfolios) shows the quoted price.
- **The price of an option** is that of one share or one point, the amount is quantity x multiplier x price. For a margined premium, only the fees are paid when it is bought.
- **Exercise:** `exercise` only closes the option. Book the delivery separately: buy or sell the shares or futures at the strike, or load the swap as a contract and book it as a `deposit`. For a margined premium, the whole premium is then paid with the last `margin`.
- **Splits:** The exchange changes the terms of options on a share that is split. Close the option with a `withdrawal`, and enter one with the new terms as a `deposit`.
- **The cash amount** of trades is calculated. If `amount` is given, it must match.
- **References** make it safe to load a file again: known bookings are skipped, and a different booking with the same reference is an error.
- **All or nothing:** If one line is wrong, nothing is booked and all errors are listed.
- **Nothing is deleted.** `reverse` cancels a booking. Book it again with a new reference. The earlier state remains visible for scripts with `knownAt`, and each booking has its user and time.
- **German files** with semicolons need a decimal comma, dates are `2026-12-01` or `01.12.2026`.

## Known gaps

- Coupons, dividends and other payments are not booked automatically. The valuation includes and reports those that are missing.
- No performance, profit and loss, tax or accounting.
- No benchmarks, no positions delivered without bookings, no funds as holdings, no short names for users and groups.
- A portfolio cannot be renamed, deleted or transferred with the program.

## Tests

The tests need the same setup as those of [fimalib-db](../fimalib-db/README.md#tests).
