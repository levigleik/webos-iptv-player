---
name: tizen-device
description: Build, install, run, and test the Samsung Tizen port on the SDK's TV emulator or a real Samsung TV — signing, the build-tizen.sh quirks, driving the emulator by key, and screenshots. Use when deploying the Tizen build or investigating what only reproduces on a Tizen device. Read docs/tizen/README.md first for any Tizen task.
---

# Tizen device

The plan, task board, and device notes are in `docs/tizen/`. This skill is
the day-to-day loop on top of them.

## Build, sign, install

```bash
npm run build:tizen                  # typecheck + dist-tizen/ (chrome94)
./build-tizen.sh                     # lint, build, sign with the active profile, make iptv-tizen-<version>.wgt
./build-tizen.sh --install [target]  # also close, install, and launch it
./build-tizen.sh --install --seed-playlist <m3u url>   # pre-fill one playlist (emulator aid)
```

- `tz` is `~/.tizen-extension-platform/server/sdktools/data/tools/tizen-core/tz`
  and `sdb` is `.../data/tools/sdb`. Override with `TZ_BIN` / `SDB_BIN`.
- Signing needs a **Samsung** certificate profile made in the VS Code
  extension's Certificate Manager. The SDK's test certificate is rejected,
  even by the emulator. Never commit certificates, passwords, or a DUID.
- `tz run -p` takes the **package ID** (`LennyIptv1`), not the app ID.
- `tz install` derives an app ID from the `.wgt` file name and uninstalls
  it first, which fails when the name changed. The script keeps one name
  (`iptv-tizen.wgt`) and falls back to `tz uninstall` (app data is lost), except when the TV refuses the signature.
- `sdb shell` is denied on the TV image; `sdb shell 0 was_kill <app id>`
  closes an app and `sdb shell 0 applist` lists them.

## Emulator

```bash
tz emul launch -n T-samsung-10.0-x86_64    # then wait for `sdb devices`
```

The emulator dies when the launching session ends. Its x86 QEMU uses KVM
and host GL; on Fedora it needs `sdl12-compat`. It has no TV decoders, so
playback and performance there are not TV results.

Without CDP (no inspector port came back on the emulator), drive it by key
and look at screenshots:

- `ydotoold --socket-path=<sock> --socket-own=<uid>:<gid>` (root), then
  `YDOTOOL_SOCKET=<sock> ydotool key <code>:1 <code>:0`. Codes: Down 108,
  Enter 28, Esc 1 (Back); Alt+Tab `56:1 15:1 15:0 56:0` raises the window.
- **Raising the window.** A KWin script can activate the emulator by
  caption or class (`org.kde.kwin.Scripting.loadScript` then `run` over
  `gdbus`). It can silently fail, and then the keys land in the user's
  browser or editor. That happened once (keys reached a Chrome window with
  a private mailbox open), so don't automate while the user is at the PC,
  keep bursts short, and stop `ydotoold` when done.
- **Keys go to whatever has focus.** `ydotool` types into the user's
  editor or chat if the emulator window is not in front. Screenshot first,
  send keys only when the emulator is visibly focused, and stop when the
  user is typing.
- `spectacle -b -n -f -o <png>` captures the screen on KDE Wayland; crop to
  the emulator window and read the PNG.
- Serve synthetic media from the host (`python3 -m http.server`) and reach
  it at `http://10.0.2.2:<port>` with no CORS headers, which is the
  realistic case. `ffmpeg` testsrc makes HLS, TS, and DASH.

## Rules

- Record device facts in `docs/tizen/device-notes.md`, signed and dated,
  and label emulator results as such. Never record a DUID, serial, IP,
  account, or certificate detail.
- Tests and docs use synthetic identifiers only.
- Shared code keeps its Chromium 53 gates; only `src/platform/tizen/**`
  and `src/components/avplay/**` may use Chromium 94 APIs.
- After a change to the Tizen build, reinstall it and look at the emulator
  instead of relying on desktop tests alone.
