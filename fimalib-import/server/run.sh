#!/bin/bash
# Runs a group of imports. Prints only problems, so that cron sends a mail only if there is one.
#   run.sh daily | prices | weekly | monthly | charts
set -uo pipefail
umask 077
BASE=$(cd "$(dirname "$0")" && pwd)
GROUP=${1:-}
RETRIES=${RETRIES:-3}
PAUSE=${PAUSE:-600}
LOG=$BASE/log/$(date +%Y-%m).log
FAILED=$BASE/log/failed
mkdir -p "$BASE/log" "$FAILED" "$BASE/tmp"

set -a
. "$BASE/database.conf"
set +a
export FIMALIB_ARCHIVE=$BASE/archive

problem() { echo "$*"; echo "$(date '+%F %T') PROBLEM $*" >> "$LOG"; }

# Runs one import. A server that is not available for a moment is asked again.
import() {
  local command=$1 output code try count before
  for ((try = 1; try <= RETRIES; try++)); do
    output=$(cd "$BASE" && timeout 30m "$BASE/java/current/bin/java" -Xmx512m -Djava.awt.headless=true \
      -Djava.io.tmpdir="$BASE/tmp" -Dpdfbox.fontcache="$BASE/tmp" -cp "$BASE/lib/*" \
      org.fimalib.imports.Main "$@" 2>&1)
    code=$?
    printf '%s %s, try %s, exit code %s\n%s\n' "$(date '+%F %T')" "$*" "$try" "$code" "$output" >> "$LOG"
    [ "$code" = 0 ] && break
    [ "$try" -lt "$RETRIES" ] && sleep "$PAUSE"
  done
  if [ "$code" != 0 ]; then
    problem "$command failed $RETRIES times:"
    grep -vE '^[[:space:]]+(at|\.\.\.) ' <<< "$output" | tail -n 5 | cut -c1-500
    return
  fi
  # Single records can fail for good, so only a higher number than last time is reported.
  count=$(grep -oE 'failed=[0-9]+' <<< "$output" | awk -F= '{n += $2} END {print n + 0}')
  before=$(cat "$FAILED/$command" 2> /dev/null || echo 0)
  if [ "$count" -gt "$before" ]; then
    problem "$command: $count records were not imported, last time $before. The reasons are in fimalib_raw.tblRawResults."
  fi
  echo "$count" > "$FAILED/$command"
}

# Writes the values of the charts for the website, if 'setup.sh charts' has created the directory.
# If this fails, the last file stays and the website shows its values.
charts() {
  local directory=$BASE/../public_html/data output
  [ -d "$directory" ] || return 0
  if output=$(cd "$BASE" && timeout 10m "$BASE/java/current/bin/java" -Xmx512m -Djava.io.tmpdir="$BASE/tmp" \
      -cp "$BASE/lib/*" org.fimalib.marketdata.ChartExport "$directory/charts.json" 2>&1); then
    printf '%s charts\n%s\n' "$(date '+%F %T')" "$output" >> "$LOG"
  else
    printf '%s\n' "$output" >> "$LOG"
    problem "The charts of the website were not updated:"
    grep -vE '^[[:space:]]+(at|\.\.\.) ' <<< "$output" | tail -n 5 | cut -c1-500
  fi
}

query() { MYSQL_PWD=$FIMALIB_DB_PASSWORD mariadb -u "$FIMALIB_DB_USER" -N -B -e "$1"; }

LATEST_CURVES="SELECT i.fldDescription, max(s.fldCurveDate) FROM fimalib_data.tblCurveSnapshots s
  JOIN fimalib_static.tblInstruments i ON i.pkInstrumentID = s.fkCurveID GROUP BY s.fkCurveID"
LATEST_PRICES="SELECT d.fldSourceName, max(v.pkValueDate) FROM fimalib_data.tblSeriesValues v
  JOIN fimalib_data.tblSeries s USING (pkSeriesID)
  JOIN fimalib_static.tblDataSources d ON d.pkDataSourceID = s.fkDataSourceID
  WHERE d.fldSourceName = 'Deutsche Bundesbank, prices of German government securities' GROUP BY d.pkDataSourceID"
LATEST_AUCTIONS="SELECT 'US auctions', max(i.fldTradeDate) FROM fimalib_static.tblIssuances i
  JOIN fimalib_static.tblDataSources d ON d.pkDataSourceID = i.fkDataSourceID
  WHERE d.fldSourceName = 'U.S. Treasury Fiscal Data'"

# A source can stop publishing without any error. The import then still succeeds, but finds nothing new.
fresh() {
  local days=$1 rows name date
  if ! rows=$(query "$2" 2>&1); then
    problem "The database cannot be read: $rows"
    return
  fi
  while IFS=$'\t' read -r name date; do
    if [ "$date" = NULL ] || [ "$(date -d "$date" +%s)" -lt "$(date -d "$days days ago" +%s)" ]; then
      problem "$name: the latest data is of $date, older than $days days. Has the source changed?"
    fi
  done <<< "$rows"
}

exec 9> "$BASE/log/lock"
flock -w 7200 9 || { problem "$GROUP: another import is still running after two hours"; exit 1; }

case $GROUP in
  daily)
    # Auctions first: prices of a new bond need the bond.
    import bund-auctions
    import bund-prices
    import bund-curve
    import ecb-curves
    import us-curve
    charts
    fresh 7 "$LATEST_CURVES"
    fresh 7 "$LATEST_PRICES"
    ;;
  prices)
    # The file has one day only, a missed day is not published there again.
    import bund-prices
    ;;
  weekly)
    import bunds
    import us-auctions "$(date -d '200 days ago' +%F)"
    fresh 21 "$LATEST_AUCTIONS"
    ;;
  monthly)
    import bund-index
    import eurostat
    charts
    import indicators
    bash "$BASE/fetch-java.sh" >> "$LOG" 2>&1 || problem "Java was not updated, the present version stays in use"
    # Once a month a mail without a problem, so that a missing mail is noticed.
    echo "FiMaLib, monthly report. Latest data in the database:"
    query "$LATEST_CURVES; $LATEST_PRICES; $LATEST_AUCTIONS" 2>&1
    echo "Problems in the log this month: $(grep -c PROBLEM "$LOG")"
    "$BASE/java/current/bin/java" -version 2>&1 | head -1
    du -sh "$BASE/archive" | cut -f1 | sed 's/^/Size of the archive: /'
    ;;
  charts)
    charts
    ;;
  *)
    echo "Usage: run.sh daily | prices | weekly | monthly | charts"
    exit 2
    ;;
esac
