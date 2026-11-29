#!/usr/bin/env bash
# Runs detekt, with its ktlint-based formatting rules, the way CI does.
# Findings already in config/detekt/baseline.xml are not reported.
#
#   scripts/detekt.sh                              # check
#   scripts/detekt.sh --auto-correct               # also fix what ktlint can
#   scripts/detekt.sh --create-baseline            # accept every current finding (think twice)
#   scripts/detekt.sh --report sarif:reports/detekt.sarif
#
# It runs the standalone CLI rather than the Gradle plugin, so it doesn't
# depend on the project's AGP, Kotlin or Gradle versions. Needs Java 17+.
set -euo pipefail

DETEKT_VERSION=1.23.8
CLI_SHA=2ce2ff952e150baf28a29cda70a363b0340b3e81a55f43e51ec5edffc3d066c1
FORMATTING_SHA=a18a3f680d232ad746ccec3d5a251776ce39131b395c455b92e1bb0a9e8fb6ba

cd "$(dirname "$0")/.."

sha256() { if command -v sha256sum >/dev/null; then sha256sum "$1"; else shasum -a 256 "$1"; fi | cut -d' ' -f1; }

cache="${XDG_CACHE_HOME:-$HOME/.cache}/anthias-detekt/$DETEKT_VERSION"
fetch() { # name sha
  local jar="$cache/$1"
  if [ ! -f "$jar" ] || [ "$(sha256 "$jar")" != "$2" ]; then
    mkdir -p "$cache"
    curl -fsSL -o "$jar.tmp" "https://github.com/detekt/detekt/releases/download/v$DETEKT_VERSION/$1"
    if [ "$(sha256 "$jar.tmp")" != "$2" ]; then
      echo "Checksum mismatch for $1" >&2
      rm -f "$jar.tmp"
      exit 1
    fi
    mv "$jar.tmp" "$jar"
  fi
  echo "$jar"
}
cli="$(fetch "detekt-cli-$DETEKT_VERSION-all.jar" "$CLI_SHA")"
formatting="$(fetch "detekt-formatting-$DETEKT_VERSION.jar" "$FORMATTING_SHA")"

exec java -jar "$cli" \
  --input app/src \
  --config config/detekt/detekt.yml \
  --build-upon-default-config \
  --baseline config/detekt/baseline.xml \
  --plugins "$formatting" \
  --base-path "$PWD" \
  "$@"
