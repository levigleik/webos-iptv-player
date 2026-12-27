#!/bin/bash
# Usage: tizen-install.sh <tz> <wgt> <package id> [-e <target>]
# Installs the signed .wgt over the previous one, keeping its data.
TZ="$1"; WGT="$2"; PACKAGE="$3"; shift 3

LOG=$(mktemp)
trap 'rm -f "$LOG"' EXIT

"$TZ" install -p "$WGT" "$@" 2>&1 | tee "$LOG"
[ "${PIPESTATUS[0]}" -eq 0 ] && exit 0

# A retry signs nothing anew, so removing the old install would only lose its data.
if grep -qiE 'certificate|signature' "$LOG"; then
  echo "The TV refused the signature. Sign with a profile whose distributor certificate lists this TV's DUID. Not retrying, since that would remove the installed app." >&2
  exit 1
fi

echo "Install failed; removing the old install and retrying (app data is lost)." >&2
"$TZ" uninstall -p "$PACKAGE.iptv-tizen" "$@" || true
"$TZ" install -p "$WGT" "$@"
