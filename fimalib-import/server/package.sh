#!/bin/bash
# Packs the program for a server. Run 'mvn package' first.
#   package.sh <target directory>
set -euo pipefail
TARGET=$(cd "${1:?directory for the package}" && pwd)
cd "$(dirname "$0")"
WORK=$(mktemp -d)
trap 'rm -rf -- "$WORK"' EXIT
mkdir -p "$WORK/fimalib-import/lib"
cp ../target/fimalib-import-*.jar ../target/lib/*.jar "$WORK/fimalib-import/lib/"
cp ../../fimalib-marketdata/target/fimalib-marketdata-*.jar ../../fimalib-marketdata/target/lib/*.jar "$WORK/fimalib-import/lib/"
cp setup.sh run.sh fetch-java.sh "$WORK/fimalib-import/"
for file in $(ls ../../fimalib-db/src/main/resources/org/fimalib/db/roles-*.sql | sort -V); do
  sed 's/^CREATE ROLE fimalib_app;/CREATE ROLE IF NOT EXISTS fimalib_app;/' "$file"
done > "$WORK/fimalib-import/roles.sql"
tar czf "$TARGET/fimalib-import.tar.gz" --owner=root:0 --group=root:0 -C "$WORK" fimalib-import
sha256sum "$TARGET/fimalib-import.tar.gz"
