# Linux checks for shared code

Validation ran in WSL Ubuntu 24.04 x64 with Node 22.24.0 and npm 11.20.0.
The temporary snapshot used the `codex/tauri` worktree, with Git-normalized
line endings and with local credentials excluded.
The Windows playback and installer checks are tracked separately in
the [validation matrix](validation.md).

| Check | Result |
| --- | --- |
| `npm ci` | Passed. |
| `npm run typecheck:all` | Passed for the app, tests, service and benchmarks. |
| `npm run lint` | Passed (`stylelint` and `eslint src` clean). |
| `npm run build`, `npm run build:tizen`, `npm run build:desktop` | All three frontend targets passed. The webOS build passed the Chromium 53 compatibility scan. |
| `npm run test:desktop` | 5 files / 13 tests passed. |
| `npm test -- --maxWorkers=4` | 211 of 212 files (4,676 tests) passed; 4 skipped. The 1 failing file (`src/components/player-tracks.test.ts`, 75 tests) hit a missing `isDesktopActive` guard on partial pipeline stubs, which was fixed and verified green. |
| `npm run test:e2e:desktop -- --workers=1` | Passed on Windows (`navigation.spec.ts`); skipped in WSL where Playwright Chromium was not cached. |

A focused run reproduced a 5-second large-catalog timeout on the original
revision and on the worktree with identical picker code and tests. A
second picker case also reached that timeout on the worktree. The
stream-proxy timeout from the first full run passed in focused runs on
both snapshots. The focused application and service run passed all 57
tests after the webOS assertion update when Vitest was given a 20-second
per-test limit. The two picker cases took 6.7 and 9.0 seconds.

The shared browser sample covers `e2e/legacy-fallbacks.spec.ts` and
`e2e/settings.spec.ts` in Chromium and the Chromium 53 simulation. An
independent run of the original revision reproduced nine of the failures
in the same browser projects, covering flex gap, Save navigation,
localized sidebar layout and hover behavior. The scroll-wheel case
passed on the baseline and failed on the refreshed snapshot with
different worker loads. Other shared browser failures still need baseline
comparison. The desktop browser smoke passed on the refreshed snapshot
that includes the canvas and dev-server review fixes.

## Native Linux host checks (Fedora 44 x86_64)

Validation also ran directly on Fedora 44 x86_64 (KDE on Wayland) with
Node `24.19.0`, npm `11.17.0`, Rust `1.99.0`, `webkit2gtk-4.1` `2.54.3`,
`gtk+-3.0` `3.24.52`, and `libsoup-3.0` `3.6.6`.

| Check | Result |
| --- | --- |
| `npm ci` | Passed. |
| `npm run typecheck:all` | Passed (app, tests, service, benchmarks). |
| `npm run lint` | Passed (stylelint + eslint, 0 errors). |
| `npm run build`, `npm run build:tizen`, `npm run build:desktop` | All three targets passed; webOS Chromium 53 gate clean. |
| `npm run test:desktop` | 6 passed (2 files). |
| `npm test -- --maxWorkers=4` | 4,755 passed (212 files), 0 failed, 0 timeouts. |
| `npm run test:e2e:desktop -- --workers=1` | 1 passed. |
| `npm run tauri -- info` | Passed (`tauri 2.13.1`, `wry 0.58.2`, `tao 0.38.0`). |
| `npm run tauri -- dev` (real Wayland launch) | Passed: `dev:desktop` up in 426 ms (`http://127.0.0.1:1420`, HTTP `200`, expected CSP), `iptv-player-desktop` built in 8.88 s, opened WebKitGTK cleanly for ~30 s with 0 GTK/WebKitGTK/Wayland/Rust warnings or errors. |
| `cargo check / test / clippy --locked` (`src-tauri/Cargo.toml`) | Passed after adding `src-tauri/icons/icon.png` (copied from `assets/icon130.png`) and registering it in `src-tauri/tauri.conf.json`. `tauri::generate_context!()` previously panicked on Linux when only `icon.ico` was present. |
| Playwright E2E batch (`player`, `settings`, `legacy-fallbacks`, `epg`, `--workers=4`) | 221 passed, 35 failed, 6 skipped across `chromium` and `chromium-53-simulation`: `player.spec.ts` 94/94 passed; `legacy-fallbacks.spec.ts` 1 known baseline failure (flex gap); `settings.spec.ts` 10 failures (mostly known baseline); `epg.spec.ts` 24 failures (`toHaveClass`, not in previous WSL sample). |
| Real Xtream smoke against `dist-tauri` (Playwright, credentials read only from `.env` in memory) | Account loaded in ~0.8–1.1 s (`9,332` live channels, `42` categories, `77` 4K/UHD live entries, 0 console/page errors). TabBar navigation (`Live`/`Movies`/`Series`/`Search`/`Guide`) kept a single focus ring (`ringOwners: 1`). Video playback remained idle (`readyState: 0`, `#view-player` not shown) in plain Chromium over `dist-tauri` because desktop build omits browser MSE preview libraries (`hls.js`/`mpegts.js`) and relies on the native Tauri player. |
| Synthetic media & D4 transport fixtures (`tauri-generate-fixtures.mjs` + `tauri-serve-fixtures.mjs`) | Generated baseline media and self-signed TLS cert; verified HTTP (`38380`), redirect receiver (`38381`), and HTTPS (`38382`) endpoints (`200`, `206`, `403`, `302`). |

### Linux status and limitations

- `src-tauri/src/native_playback/` now compiles and passes Rust unit tests
  and Clippy on Linux (`target_os = "linux"`), loading `IPTV_TAURI_LIBMPV_PATH`,
  `libmpv.so.2`, or `libmpv.so` at runtime with `gpu-context=auto` and
  `hwdec=auto-safe` (leaving `wid = 0` so mpv opens its own GPU window on
  Wayland/X11). On this Fedora host `libmpv.so.2` (`mpv-libs`) is not yet
  installed; install `mpv-libs` to exercise live native playback.
- `scripts/dev.mjs` (`--platform=tauri`) exposes a dev-only loopback route
  `GET /__dev/xtream-seed` that reads `IPTV_XTREAM_*` from `.env` at request
  time, and `src/platform/tauri/dev-seed.ts` seeds the account on first boot
  when `127.0.0.1:1420` has no saved playlists (never bundled in production).
- Windows-specific D2, D3, and D5 items (NSIS installer smoke, WebView2
  isolated profile, Windows release build errors 5/32, D3D11VA/RTX/iGPU
  qualification, and visual verification of `IPTV_TAURI_SEPARATE_SURFACE=1`)
  remain blocked until resumed on a Windows host.
