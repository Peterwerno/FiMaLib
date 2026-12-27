#!/bin/bash
# Installs the latest Java 21 (Eclipse Temurin, runtime only) below this directory, for this user only.
# Run again to update. The present version is replaced only after the new one has started.
set -euo pipefail
umask 077
BASE=$(cd "$(dirname "$0")" && pwd)
case $(uname -m) in
  x86_64) ARCH=x64 ;;
  aarch64) ARCH=aarch64 ;;
  *) echo "No Java for $(uname -m)"; exit 1 ;;
esac
LATEST=${JAVA_URL:-https://api.adoptium.net/v3/binary/latest/21/ga/linux/$ARCH/jre/hotspot/normal/eclipse}
mkdir -p "$BASE/java"
cd "$BASE/java"

URL=$(curl -fsS -m 60 -o /dev/null -w '%{redirect_url}' "$LATEST")
FILE=${URL##*/}
NAME=${FILE%.tar.gz}
[[ $NAME =~ ^OpenJDK21U-jre_[A-Za-z0-9._-]+$ ]] || { echo "Unexpected address of Java: $URL"; exit 1; }
if [ "$(readlink current || true)" = "$NAME" ]; then
  echo "Java is up to date: $NAME"
  exit 0
fi

NEW=$(mktemp -d new.XXXXXX)
trap 'rm -rf -- "$BASE/java/$NEW"' EXIT
curl -fsSL -m 900 -o "$NEW/$FILE" "$URL"
SUM=$(curl -fsSL -m 60 "$URL.sha256.txt" | awk 'NR == 1 {print $1}')
echo "$SUM  $NEW/$FILE" | sha256sum -c -
mkdir "$NEW/jre"
tar xzf "$NEW/$FILE" -C "$NEW/jre" --strip-components=1
"$NEW/jre/bin/java" -version
rm -rf -- "./$NAME"
mv "$NEW/jre" "$NAME"
OLD=$(readlink current || true)
ln -sfn "$NAME" current
if [[ $OLD =~ ^OpenJDK21U-jre_[A-Za-z0-9._-]+$ ]]; then
  rm -rf -- "./$OLD"
fi
echo "Installed: $NAME"
