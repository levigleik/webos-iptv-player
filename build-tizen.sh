#!/bin/bash
set -e

SCRIPT_DIR="$(cd "$(dirname "$0")" && pwd)"
cd "$SCRIPT_DIR"

GREEN='\033[0;32m'
YELLOW='\033[0;33m'
RED='\033[0;31m'
NC='\033[0m'

info()  { echo -e "${GREEN}[INFO]${NC} $1"; }
warn()  { echo -e "${YELLOW}[WARN]${NC} $1"; }
error() { echo -e "${RED}[ERROR]${NC} $1"; exit 1; }

# The `tz` CLI ships with the VS Code Tizen extension (docs/tizen/build-and-packaging.md).
SDK_TOOLS="$HOME/.tizen-extension-platform/server/sdktools/data/tools"
SDB="${SDB_BIN:-$(command -v sdb 2>/dev/null || echo "$SDK_TOOLS/sdb")}"
TZ="${TZ_BIN:-$(command -v tz 2>/dev/null || echo "$SDK_TOOLS/tizen-core/tz")}"
[ -x "$TZ" ] || error "tz not found. Install the Tizen extension, or set TZ_BIN."
command -v node >/dev/null 2>&1 || error "Node.js is required."

if [ ! -d node_modules ]; then
  info "Installing dependencies..."
  npm install
fi

info "Linting..."
npm run lint

info "Building app (type-check + esbuild bundle for Tizen)..."
npm run build:tizen

# Package from a copy: `tz pack` writes Debug/ and a project yaml beside the
# sources, and a second run would otherwise pack the first one's output.
STAGE="build/tizen/iptv-tizen"
rm -rf "$STAGE"
mkdir -p "$STAGE"
cp -r dist-tizen/. "$STAGE/"

info "Packaging WGT (signed with the active Tizen profile)..."
(cd "$STAGE" && "$TZ" pack) >/dev/null
VERSION=$(node -p "require('./package.json').version")
WGT="iptv-tizen-$VERSION.wgt"
cp "$STAGE/Debug/iptv-tizen.wgt" "$WGT"
info "Built: $WGT ($(du -h "$WGT" | cut -f1))"

if [ "$1" = "--install" ]; then
  TARGET_ARGS=()
  [ -n "$2" ] && TARGET_ARGS=(-t "$2")
  APP_PACKAGE=$(sed -n 's/.*<tizen:application[^>]* package="\([^"]*\)".*/\1/p' tizen/config.xml)
  [ -n "$APP_PACKAGE" ] || error "No package ID in tizen/config.xml."
  # `tz install` derives an app ID from the file name and uninstalls it first,
  # which fails when the name differs from the previous install. The same
  # "iptv-tizen.wgt" name each time updates the app in place and keeps its data;
  # after a different name, the fallback below removes the old install first.
  APP_ID=$(sed -n 's/.*<tizen:application id="\([^"]*\)".*/\1/p' tizen/config.xml)
  info "Closing a running instance..."
  "$SDB" ${2:+-s "$2"} shell 0 was_kill "$APP_ID" >/dev/null 2>&1 || true
  INSTALL_WGT="$STAGE/Debug/iptv-tizen.wgt"
  info "Installing on ${2:-the connected device}..."
  if ! "$TZ" install -p "$INSTALL_WGT" "${TARGET_ARGS[@]}"; then
    warn "Install failed; removing the old install and retrying (app data is lost)."
    "$TZ" uninstall -p "$APP_PACKAGE.iptv-tizen" "${TARGET_ARGS[@]}" || true
    "$TZ" install -p "$INSTALL_WGT" "${TARGET_ARGS[@]}" \
      || error "Install failed. Is a device connected and the signing profile a Samsung one?"
  fi
  info "Launching $APP_PACKAGE..."
  "$TZ" run -p "$APP_PACKAGE" "${TARGET_ARGS[@]}"
  info "Done! App is running."
fi
