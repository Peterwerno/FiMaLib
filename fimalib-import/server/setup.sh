#!/bin/bash
# Installs the regular imports on a server with MariaDB, for one user only. Run as root, one step after the other:
#   setup.sh check             shows whether everything is in place, changes nothing
#   setup.sh program           copies the program and fetches Java, both below the home directory of the user
#   setup.sh database          backs up the databases, creates the account for the imports
#   setup.sh test              runs the daily imports once
#   setup.sh schedule <mail>   runs them regularly and sends problems to this address
#   setup.sh charts            writes the values of the charts for the website after each import
#   setup.sh stop              ends the regular imports, nothing is deleted
set -euo pipefail
cd "$(dirname "$0")"
HERE=$PWD
OWNER=${OWNER:-fimalib}
ACCOUNT=fimalib_import
end() { echo "STOPPED: $*"; exit 1; }
[ "$(id -u)" = 0 ] || end "Please run as root."
HOME_DIR=$(getent passwd "$OWNER" | cut -d: -f6) || end "There is no user $OWNER."
[ -d "$HOME_DIR" ] || end "$OWNER has no home directory."
GROUP=$(id -gn "$OWNER")
BASE=$HOME_DIR/import
as_owner() { (cd / && runuser -u "$OWNER" -- env HOME="$HOME_DIR" "$@"); }
sql() { mariadb --default-character-set=utf8mb4 -N -B "$@"; }
installed() { [ -x "$BASE/java/current/bin/java" ] && [ -f "$BASE/run.sh" ] || end "Run the step 'program' first."; }
connected() { [ -f "$BASE/database.conf" ] || end "Run the step 'database' first."; }
schema() { sql -e "SELECT concat(fldMajorVersion, '.', fldMinorVersion) FROM fimalib_static.tblVersions WHERE pkSchemaName = 'static'"; }

case ${1:-} in
check)
  echo "System:      $(. /etc/os-release; echo "$PRETTY_NAME"), $(uname -m)"
  echo "User:        $OWNER, $HOME_DIR"
  echo "Java:        $(command -v java || echo 'none for all users')"
  echo "Memory:      $(free -m | awk '/^Mem/ {print $7 " MB available"}')"
  echo "Disk:        $(df -h --output=avail "$HOME_DIR" | tail -1 | tr -d ' ') available"
  echo "Quota:       $(quota -u "$OWNER" 2> /dev/null | tail -n +3 | tr -s ' ' | grep . || echo none)"
  echo "MariaDB:     $(sql -e 'SELECT version(), @@port, @@skip_networking')"
  echo "Schema:      $(schema)"
  echo "Role:        $(sql -e "SELECT if(count(*), 'fimalib_app exists', 'fimalib_app is missing, will be created') FROM mysql.global_priv WHERE User = 'fimalib_app'")"
  echo "Mail:        $([ -x /usr/sbin/sendmail ] && echo available || echo MISSING)"
  echo "Cron:        $(command -v crontab > /dev/null && systemctl is-active cron || echo MISSING)"
  echo "Time:        $(date '+%F %T %Z')"
  for host in api.adoptium.net github.com www.deutsche-finanzagentur.de api.statistiken.bundesbank.de \
      data-api.ecb.europa.eu home.treasury.gov api.fiscaldata.treasury.gov ec.europa.eu api.worldbank.org; do
    curl -s -o /dev/null -m 20 "https://$host/" && echo "Reachable:   $host" || echo "NOT REACHABLE: $host"
  done
  ;;
program)
  [ -d "$HERE/lib" ] || end "The directory lib is missing next to this script."
  install -d -m 700 -o "$OWNER" -g "$GROUP" "$BASE" "$BASE/lib" "$BASE/archive" "$BASE/log" "$BASE/tmp"
  find "$BASE/lib" -maxdepth 1 -name '*.jar' -delete
  install -m 600 -o "$OWNER" -g "$GROUP" "$HERE"/lib/*.jar "$BASE/lib/"
  install -m 700 -o "$OWNER" -g "$GROUP" "$HERE/run.sh" "$HERE/fetch-java.sh" "$BASE/"
  as_owner bash "$BASE/fetch-java.sh"
  echo "Java for all users: $(command -v java || echo none)"
  echo "DONE: program"
  ;;
database)
  installed
  VERSION=$(schema)
  [ "$(printf '%s\n' 1.16 "$VERSION" | sort -V | head -1)" = 1.16 ] || end "The schema is $VERSION, 1.16 is needed."
  BACKUP=/root/fimalib-before-imports-$(date +%Y%m%d-%H%M%S).sql.gz
  (umask 077; mariadb-dump --single-transaction --databases fimalib_static fimalib_user fimalib_raw fimalib_data | gzip > "$BACKUP")
  gzip -t "$BACKUP"
  echo "Backup: $BACKUP"
  PASSWORD=$(od -An -N24 -tx1 /dev/urandom | tr -d ' \n')
  sql < "$HERE/roles.sql"
  # Two hosts, because the server may not resolve 127.0.0.1 to localhost
  for host in localhost 127.0.0.1; do
    sql << SQL
CREATE USER IF NOT EXISTS $ACCOUNT@'$host';
ALTER USER $ACCOUNT@'$host' IDENTIFIED BY '$PASSWORD';
GRANT fimalib_app TO $ACCOUNT@'$host';
SET DEFAULT ROLE fimalib_app FOR $ACCOUNT@'$host';
SQL
  done
  NEW=$(mktemp)
  cat > "$NEW" << CONF
FIMALIB_DB_URL=jdbc:mariadb://127.0.0.1:$(sql -e 'SELECT @@port')/
FIMALIB_DB_USER=$ACCOUNT
FIMALIB_DB_PASSWORD=$PASSWORD
CONF
  install -m 600 -o "$OWNER" -g "$GROUP" "$NEW" "$BASE/database.conf"
  rm -f -- "$NEW"
  echo "Account $ACCOUNT created, the password is only in $BASE/database.conf"
  echo "DONE: database"
  ;;
test)
  installed; connected
  LAST=$(sql -e 'SELECT ifnull(max(pkRunID), 0) FROM fimalib_data.tblRuns')
  echo "Running the daily imports, this takes about a minute ..."
  as_owner env RETRIES=1 bash "$BASE/run.sh" daily
  mariadb -t -e "SELECT p.fldProcedureName AS import, r.fldStatus AS status, r.fldRowsRead AS 'read', r.fldRowsWritten AS new
    FROM fimalib_data.tblRuns r JOIN fimalib_static.tblProcedureVersions v ON v.pkProcedureVersionID = r.fkProcedureVersionID
    JOIN fimalib_static.tblProcedures p ON p.pkProcedureID = v.fkProcedureID
    WHERE r.pkRunID > $LAST ORDER BY r.pkRunID;
    SELECT i.fldDescription AS curve, max(s.fldCurveDate) AS latest FROM fimalib_data.tblCurveSnapshots s
    JOIN fimalib_static.tblInstruments i ON i.pkInstrumentID = s.fkCurveID GROUP BY s.fkCurveID"
  echo "DONE: test. Every import should have the status ok."
  ;;
schedule)
  installed; connected
  MAIL=${2:-}
  [[ $MAIL =~ ^[A-Za-z0-9._+-]+@[A-Za-z0-9.-]+$ ]] || end "Please add the mail address: setup.sh schedule name@example.com"
  { crontab -u "$OWNER" -l 2> /dev/null | sed '/^# FiMaLib imports begin/,/^# FiMaLib imports end/d' || true
    cat << CRON
# FiMaLib imports begin
MAILTO=$MAIL
30 7 * * * /bin/bash $BASE/run.sh daily
30 19 * * * /bin/bash $BASE/run.sh prices
0 9 * * 6 /bin/bash $BASE/run.sh weekly
0 10 25 * * /bin/bash $BASE/run.sh monthly
# FiMaLib imports end
CRON
  } | crontab -u "$OWNER" -
  crontab -u "$OWNER" -l
  printf 'To: %s\nSubject: FiMaLib imports: test\n\nMails about problems of the imports will arrive like this one.\n' "$MAIL" |
    as_owner /usr/sbin/sendmail -t
  echo "A test mail was sent to $MAIL. If it does not arrive, look at the spam folder."
  echo "DONE: schedule"
  ;;
charts)
  installed; connected
  [ -d "$HOME_DIR/public_html" ] || end "There is no directory $HOME_DIR/public_html."
  install -d -m 755 -o "$OWNER" -g "$GROUP" "$HOME_DIR/public_html/data"
  FILE=$HOME_DIR/public_html/data/charts.json
  LINES=$(cat "$BASE"/log/*.log 2> /dev/null | wc -l)
  as_owner bash "$BASE/run.sh" charts
  [ -s "$FILE" ] && [ -n "$(find "$FILE" -mmin -2)" ] || end "The file $FILE was not written."
  cat "$BASE"/log/*.log | tail -n +$((LINES + 1))
  echo "DONE: charts, $FILE"
  ;;
stop)
  { crontab -u "$OWNER" -l 2> /dev/null | sed '/^# FiMaLib imports begin/,/^# FiMaLib imports end/d' || true; } | crontab -u "$OWNER" -
  echo "DONE: no regular imports any more"
  ;;
*)
  sed -n '2,9p' "$HERE/setup.sh" | cut -c3-
  exit 2
  ;;
esac
