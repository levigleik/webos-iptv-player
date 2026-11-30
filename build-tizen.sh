#!/bin/bash
set -e

SCRIPT_DIR="$(cd "$(dirname "$0")" && pwd)"
cd "$SCRIPT_DIR"

# Dev aid for the emulator: --seed-playlist <m3u url> pre-fills one playlist
# on first launch. It only edits the packaged copy, never dist-tizen/.
INSTALL=""
INSTALL_TARGET=""
SEED_PLAYLIST=""
while [ $# -gt 0 ]; do
  case "$1" in
    --install)
      INSTALL=1
      if [ -n "$2" ] && [ "${2#--}" = "$2" ]; then INSTALL_TARGET="$2"; shift; fi ;;
    --seed-playlist) SEED_PLAYLIST="$2"; shift ;;
    *) echo "Unknown option: $1" >&2; exit 1 ;;
  esac
  shift
done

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

# Credentials come from the environment (SEED_XTREAM_URL, SEED_XTREAM_USER,
# SEED_XTREAM_PASS), never from the command line or the repository.
if [ -n "$SEED_PLAYLIST" ] || [ -n "$SEED_XTREAM_URL" ]; then
  info "Seeding test sources into the packaged copy only..."
  SEED_URL="$SEED_PLAYLIST" node -e '
    const fs = require("fs");
    const entries = [];
    if (process.env.SEED_URL) entries.push({ id: "seed-1", name: "Test", url: process.env.SEED_URL });
    if (process.env.SEED_XTREAM_URL) {
      entries.push({
        id: "seed-xtream", name: "Xtream", url: process.env.SEED_XTREAM_URL, source: "xtream",
        xtream: { username: process.env.SEED_XTREAM_USER || "", password: process.env.SEED_XTREAM_PASS || "" },
      });
    }
    const script = "<script>try{if(!localStorage.getItem(\"iptv_playlists\"))localStorage.setItem(\"iptv_playlists\",JSON.stringify(" + JSON.stringify(entries) + "))}catch(e){}</script>";
    const p = process.argv[1];
    const html = fs.readFileSync(p, "utf8");
    const marker = "<script src=\"js/app.js\">";
    if (!html.includes(marker)) process.exit(1);
    fs.writeFileSync(p, html.replace(marker, script + "\n" + marker));
  ' "$STAGE/index.html" || error "Could not inject the seed sources."
fi

info "Packaging WGT (signed with the active Tizen profile)..."
(cd "$STAGE" && "$TZ" pack) >/dev/null
VERSION=$(node -p "require('./package.json').version")
WGT="iptv-tizen-$VERSION.wgt"
cp "$STAGE/Debug/iptv-tizen.wgt" "$WGT"
info "Built: $WGT ($(du -h "$WGT" | cut -f1))"

if [ -n "$INSTALL" ]; then
  TARGET_ARGS=()
  [ -n "$INSTALL_TARGET" ] && TARGET_ARGS=(-t "$INSTALL_TARGET")
  APP_PACKAGE=$(sed -n 's/.*<tizen:application[^>]* package="\([^"]*\)".*/\1/p' tizen/config.xml)
  [ -n "$APP_PACKAGE" ] || error "No package ID in tizen/config.xml."
  # `tz install` derives an app ID from the file name and uninstalls it first,
  # which fails when the name differs from the previous install. The same
  # "iptv-tizen.wgt" name each time updates the app in place and keeps its data;
  # after a different name, the fallback below removes the old install first.
  APP_ID=$(sed -n 's/.*<tizen:application id="\([^"]*\)".*/\1/p' tizen/config.xml)
  info "Closing a running instance..."
  "$SDB" ${INSTALL_TARGET:+-s "$INSTALL_TARGET"} shell 0 was_kill "$APP_ID" >/dev/null 2>&1 || true
  INSTALL_WGT="$STAGE/Debug/iptv-tizen.wgt"
  info "Installing on ${INSTALL_TARGET:-the connected device}..."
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
