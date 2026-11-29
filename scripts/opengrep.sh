#!/usr/bin/env bash
# Runs OpenGrep over the repo the way CI does, with the pinned binary and
# community rules plus the repo's own rules in .opengrep/rules.
#
#   scripts/opengrep.sh                 # human-readable findings
#   scripts/opengrep.sh --sarif-output=reports/opengrep.sarif --json-output=reports/opengrep.json
#
# Suppress a finding that isn't a problem with a comment on its line, or the
# line before, giving the rule and a reason:
#   // nosemgrep: <rule-id> — why this is fine
set -euo pipefail

OPENGREP_VERSION=v2.1.0
# opengrep/opengrep-rules, main as of 2025-01-26
RULES_COMMIT=f1d2b562b414783763fd02a6ed2736eaed622efa

# Community rule sets to run
RULESETS=(kotlin java typescript javascript yaml dockerfile generic/secrets)

# Community rules that don't apply here
EXCLUDED_RULES=(
  # The web UI is English-only and doesn't use i18next
  opengrep.community.typescript.react.portability.i18next.jsx-not-internationalized
)

cd "$(dirname "$0")/.."

case "$(uname -s)-$(uname -m)" in
  Linux-x86_64)  asset=opengrep_linux_x86     sha=d6a68a84c01a3d8ee933f60847decf1b4d0fd7791a26833b32b95922baf28974 ;;
  Linux-aarch64) asset=opengrep_linux_aarch64 sha=3abfc87d66f208efd143a1b408d489af934cea7d9968ab1f37dca001f9886092 ;;
  Darwin-arm64)  asset=opengrep_osx_arm64     sha=0beb60121c3f1702c0aee34c0a7ca02599902f16676f54e4a95f317838f19bdd ;;
  Darwin-x86_64) asset=opengrep_osx_x86       sha=4009b6fa5c45e027835b54837eedf7aa5ea7d778c77a9f98f27cfbc463b2a0da ;;
  *) echo "No pinned OpenGrep build for $(uname -s)-$(uname -m)" >&2; exit 1 ;;
esac

sha256() { if command -v sha256sum >/dev/null; then sha256sum "$1"; else shasum -a 256 "$1"; fi | cut -d' ' -f1; }

cache="${XDG_CACHE_HOME:-$HOME/.cache}/anthias-opengrep/$OPENGREP_VERSION"
bin="$cache/$asset"
if [ ! -x "$bin" ] || [ "$(sha256 "$bin")" != "$sha" ]; then
  mkdir -p "$cache"
  curl -fsSL -o "$bin.tmp" "https://github.com/opengrep/opengrep/releases/download/$OPENGREP_VERSION/$asset"
  if [ "$(sha256 "$bin.tmp")" != "$sha" ]; then
    echo "Checksum mismatch for $asset $OPENGREP_VERSION" >&2
    rm -f "$bin.tmp"
    exit 1
  fi
  chmod +x "$bin.tmp" && mv "$bin.tmp" "$bin"
fi

# The rules live inside the repo (gitignored) so their ids don't depend on
# where they were checked out, e.g. opengrep.community.kotlin.lang.security...
rules=.opengrep/community
if [ "$(git -C "$rules" rev-parse HEAD 2>/dev/null)" != "$RULES_COMMIT" ]; then
  rm -rf "$rules"
  git init -q "$rules"
  git -C "$rules" fetch -q --depth 1 https://github.com/opengrep/opengrep-rules.git "$RULES_COMMIT"
  git -C "$rules" checkout -q FETCH_HEAD
fi

args=(scan --config .opengrep/rules)
for set in "${RULESETS[@]}"; do args+=(--config "$rules/$set"); done
for rule in "${EXCLUDED_RULES[@]}"; do args+=(--exclude-rule "$rule"); done

exec "$bin" "${args[@]}" "$@" .
