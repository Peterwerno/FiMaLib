# FiMaLib Review

Shows imported time series and curves, finds conspicuous values and approves the others as gold.

| Level | Meaning | Used by scripts |
| --- | --- | --- |
| bronze | Raw data in `fimalib_raw` | no |
| silver | Imported or entered, nobody has approved it | yes, unless they ask for `quality="'gold'"` |
| gold | Approved by a person who did not provide the value, or who has the right to decide alone | yes |
| suspicious | A person has doubts | no |
| rejected | A person has found that it is wrong | no |

It needs schema 1.13.0 or later.

## Usage

    mvn package
    export FIMALIB_DB_URL=jdbc:mariadb://localhost/ FIMALIB_DB_USER=fimalib FIMALIB_DB_PASSWORD=... FIMALIB_USER_ID=...
    cd fimalib-review/target
    java -cp "fimalib-review-0.1.0-SNAPSHOT.jar:lib/*" org.fimalib.review.Main overview

| Command | Effect |
| --- | --- |
| `overview [selection]` | Number of values by quality, for each indicator, each curve and the prices of each source |
| `list <selection>` | The same for each time series and curve, with its number |
| `flagged <selection> [from] [to]` | Values that need a decision of their own, with the reason |
| `show <selection> [from] [to]` | All values of one time series or curve, with their quality and who recorded them |
| `approve <selection> <state> [from] [to] [comment]` | Silver to gold. Conspicuous values are left out |
| `approve-flagged <selection> <state> <from> <to> <comment>` | Only the conspicuous values. The comment says why they are correct |
| `suspect <selection> <from> <to> <comment>` | Not to be used until somebody has clarified it |
| `reject <selection> <from> <to> <comment>` | Wrong, not to be used |
| `reset <selection> <from> <to> <comment>` | Back to silver |

A selection is `all`, `source:5`, `indicator:GDP_USD`, `indicator:GDP_USD/DE` (or a group such as `EU`), `series:12` or `curve:7`. If a curve has several sources, `curve:7/5` is that of source 5.

In `overview` and `list`, `open` values can be approved at once, `flagged` ones need a decision, and `blocked` ones need another person.

**The state** is the time that the first four commands print in their last line. Values that were stored after it are not approved, because you have not seen them:

    ... Main flagged indicator:CENTRAL_GOVERNMENT_DEBT
    ... Main approve indicator:CENTRAL_GOVERNMENT_DEBT 2026-12-26T18:46:01.190524

## Who may review

A reviewer is a person in `tblUsers` and needs the right `confirm` through a group, for `price` (time series, also indicators) and `curve`:

```sql
SET @user = 1; -- your number in tblUsers
INSERT INTO fimalib_user.tblGroups (fldGroupName) VALUES ('Reviewers');
SET @group = LAST_INSERT_ID();
INSERT INTO fimalib_user.tblUserGroups (pkfkUserID, pkfkGroupID) VALUES (@user, @group);
INSERT INTO fimalib_user.tblGroupRights (fkGroupID, fldArea, fldDataSourceID, fldAction, fldMinQuality) VALUES
    (@group, 'price', NULL, 'confirm', 2), (@group, 'curve', NULL, 'confirm', 2);
```

This covers all sources that are licensed for everybody. Every other source, such as the prices of the Bundesbank or own share prices, needs a row with its number in `fldDataSourceID` and a licence for a group of the reviewer.

**Four eyes:** Nobody can approve values they have provided themselves, except with the right to [decide alone](#deciding-alone).

- What the import gets from the address of the source has no person in between, so any reviewer can approve it.
- Values from a file or address given on the command line belong to the person in `FIMALIB_USER_ID` of the import. Only somebody else can approve them.
- Files imported before this rule have no person. Only a person with the right to decide alone can approve them. Otherwise withdraw the values with an empty `close` and import them again.
- Everybody with the right can mark values as suspicious or reject them, also their own. Taking this back for own values needs another person.

### Deciding alone

The right `confirmOwn` is for the person who is responsible for everything. It includes `confirm` and also permits:

- approving values this person has provided, and those of an unknown person,
- taking back own rejections,
- if `fldDataSourceID` is empty, reviewing every source that is licensed for a group of this person, not only those licensed for everybody.

Conspicuous values still need a decision of their own with a comment. Each decision without a second person has `fldSoleDecision` = 1 in `tblQualityReviews`, and `show` says `alone`. Nobody has this right after the installation. Give it to a group with one member:

```sql
SET @user = 1; -- your number in tblUsers
INSERT INTO fimalib_user.tblGroups (fldGroupName) VALUES ('Sole reviewer');
SET @group = LAST_INSERT_ID();
INSERT INTO fimalib_user.tblUserGroups (pkfkUserID, pkfkGroupID) VALUES (@user, @group);
INSERT INTO fimalib_user.tblGroupRights (fkGroupID, fldArea, fldDataSourceID, fldAction, fldMinQuality) VALUES
    (@group, 'price', NULL, 'confirmOwn', 2), (@group, 'curve', NULL, 'confirmOwn', 2);
-- Access to the sources that are not licensed for everybody. Check their terms first
INSERT INTO fimalib_static.tblLicenceGroups (pkfkLicenceID, pkGroupID)
SELECT pkLicenceID, @group FROM fimalib_static.tblLicences
WHERE fldLicenceName IN ('Bundesbank reference prices, publication not confirmed', 'Own share data, internal use');
```

A source is only visible while its licence is valid. This right does not replace a licence.

There is no login yet. Whoever has the password of the database can use the number of another user.

## Conspicuous values

These are found every time the values are read. A finding does not change the quality, and it is no proof of an error: the days after 11 September 2001 and hyperinflations are found too.

| Finding | Daily values | Other values |
| --- | --- | --- |
| Jump against the previous value | more than 10 times the median change, at least 0.25 percentage points or about 3% | more than 15 times the median change, at least 10 percentage points or a factor of 2 |
| Large correction of an approved value | the same limits | the same limits |
| Far from other countries | | rates only: more than 20 interquartile ranges and 100 percentage points from the median of all countries |
| Not positive | prices, amounts and indices | the same |

Percentage points are for rates, the other limit is for prices, amounts and indices. For curves, the term with the largest change counts, for those with parameters the terms 1, 2, 5, 10, 20 and 30 years. In December 2026, 1,749 of 382,108 values of the World Bank, Eurostat and the curves were conspicuous.

- **Not found:** small errors, missing days, prices that do not move, and errors that a series has from its beginning, unless other countries show them.
- **Splits** of shares look like a jump. Approve them with `approve-flagged`.

## What to know

- **Corrections** by the source are silver again. Until they are approved, scripts that ask for gold use the approved version, all others the correction.
- **A rejection counts for the day**, including an approved earlier version. If only a correction is wrong, do not approve it.
- **Nothing is overwritten.** Every decision is a new row in `tblQualityReviews` with person, time and comment, and scripts with `knownAt` still see the earlier state.
- **During an import** nothing can be approved, marked or reset, because its values cannot be seen yet. An aborted import blocks this for six hours, unless its `fldStatus` in `tblRuns` is set to `stopped`.
- **Not covered:** the terms of bonds, dividends and splits, single trades in `tblPriceObservations`, and ESG, which has no tables yet.

## Tests

The tests need the same setup as those of [fimalib-db](../fimalib-db/README.md#tests).
