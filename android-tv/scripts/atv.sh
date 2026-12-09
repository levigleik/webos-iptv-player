#!/usr/bin/env bash
set -euo pipefail

APP_ID="${ATV_APP_ID:-com.lennylxx.iptv.tv.debug}"
RELEASE_APP_ID="com.lennylxx.iptv.tv"
ADB_BIN="${ADB:-${ANDROID_HOME:-$HOME/Android/Sdk}/platform-tools/adb}"
SERIAL_ARGS=()
if [[ -n "${ATV_DEVICE:-}" ]]; then
  SERIAL_ARGS=(-s "$ATV_DEVICE")
fi

adb_cmd() {
  "$ADB_BIN" "${SERIAL_ARGS[@]}" "$@"
}

usage() {
  cat <<'EOF'
Usage: android-tv/scripts/atv.sh <command> [args...]

Commands:
  install [apk]        Build (if apk omitted) and install debug APK, then launch
  release              Build minified release APKs (armeabi-v7a, arm64-v8a, universal) and AAB
  profile [app_id]     Measure cold start (am start -W), PSS memory (dumpsys meminfo), and jank (gfxinfo)
  logs                 Stream filtered app and ExoPlayer logs
  mem [app_id]         Print dumpsys meminfo for the app
  gfx [app_id]         Print dumpsys gfxinfo framestats for the app
  key <name|code>      Send remote key (up, down, left, right, ok, back, menu, ch+, ch-, red, green, yellow, blue)
  screenshot [file]    Capture TV screenshot (default: atv-screen.png)
EOF
}

map_key() {
  case "$1" in
    up) echo "KEYCODE_DPAD_UP" ;;
    down) echo "KEYCODE_DPAD_DOWN" ;;
    left) echo "KEYCODE_DPAD_LEFT" ;;
    right) echo "KEYCODE_DPAD_RIGHT" ;;
    ok|enter|select) echo "KEYCODE_DPAD_CENTER" ;;
    back) echo "KEYCODE_BACK" ;;
    menu) echo "KEYCODE_MENU" ;;
    ch+|ch_up) echo "KEYCODE_CHANNEL_UP" ;;
    ch-|ch_down) echo "KEYCODE_CHANNEL_DOWN" ;;
    play|pause) echo "KEYCODE_MEDIA_PLAY_PAUSE" ;;
    red) echo "KEYCODE_PROG_RED" ;;
    green) echo "KEYCODE_PROG_GREEN" ;;
    yellow) echo "KEYCODE_PROG_YELLOW" ;;
    blue) echo "KEYCODE_PROG_BLUE" ;;
    *) echo "$1" ;;
  esac
}

cmd="${1:-}"
shift || true

case "$cmd" in
  install)
    apk="${1:-android-tv/app/build/outputs/apk/debug/app-debug.apk}"
    if [[ ! -f "$apk" ]]; then
      (cd android-tv && ./gradlew :app:assembleDebug)
    fi
    adb_cmd install -r "$apk"
    adb_cmd shell am force-stop "$APP_ID"
    adb_cmd shell monkey -p "$APP_ID" -c android.intent.category.LEANBACK_LAUNCHER 1 >/dev/null
    ;;
  release)
    (cd android-tv && ./gradlew :app:assembleRelease -PsplitAbis=true :app:bundleRelease)
    echo "Release APKs: android-tv/app/build/outputs/apk/release/"
    echo "Release AAB:  android-tv/app/build/outputs/bundle/release/"
    ;;
  profile)
    target="${1:-$RELEASE_APP_ID}"
    echo "=== Cold Start ($target) ==="
    adb_cmd shell am force-stop "$target"
    adb_cmd shell am start -W -n "$target/com.lennylxx.iptv.tv.MainActivity"
    sleep 3
    echo "=== Memory PSS ($target) ==="
    adb_cmd shell dumpsys meminfo "$target" | grep -E "TOTAL PSS|TOTAL|Native Heap|Dalvik Heap|Graphics" || true
    echo "=== Frame Stats ($target) ==="
    adb_cmd shell dumpsys gfxinfo "$target" | grep -E "Total frames rendered|Janky frames|50th percentile|90th percentile|95th percentile|99th percentile" || true
    ;;
  logs)
    adb_cmd logcat -v time -s IptvApp:V IptvPlayer:V ExoPlayerImpl:W AndroidRuntime:E
    ;;
  mem)
    adb_cmd shell dumpsys meminfo "${1:-$APP_ID}"
    ;;
  gfx)
    adb_cmd shell dumpsys gfxinfo "${1:-$APP_ID}" framestats
    ;;
  key)
    for k in "$@"; do
      adb_cmd shell input keyevent "$(map_key "$k")"
    done
    ;;
  screenshot)
    out="${1:-atv-screen.png}"
    adb_cmd exec-out screencap -p > "$out"
    echo "Saved $out"
    ;;
  *)
    usage
    exit 1
    ;;
esac
