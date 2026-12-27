# Tauri v2 task board

Follow the [architecture](architecture.md) and attach results from the
[validation matrix](validation.md) when closing a task. D3 qualifies the
Windows stack and window composition before D4 and D6 start.

| Done | ID | Depends on | Work and acceptance criteria |
| --- | --- | --- | --- |
| [ ] | D0 | — | Record baseline build, test and preview results for the current revision. Prepare synthetic sources and record expected tracks, durations and guide entries. |
| [x] | D1 | D0 | Add the desktop esbuild target, platform adapter and test configuration. Verify isolated output, the desktop platform ID and no startup wait for TV services. |
| [ ] | D2 | D1 | Set up Rust, Windows build tools, WebView2 and Tauri v2. Open the same UI in development and in a packaged build with the server stopped. Verify window permissions and load a pinned libmpv build with its dependencies. |
| [ ] | D3 | D2 | Integrate [libmpv with Rust](native-playback.md) in Tauri v2. Pass M1–M4 and N1–N3 on the reference iGPU. Verify active D3D11VA decoding during N1 and record frame timing and overlay behavior. |
| [ ] | D4 | D3 | Exercise M5–M6 and N4 with the native engine. Implement only the transport changes justified by the results. Verify cancellation, request limits, redirect handling and cleanup. Record unsupported cases. |
| [ ] | D5 | D2 | Integrate keyboard, mouse, resize, full screen and shutdown. Pass U1–U2 with a single focus owner and no residual playback. |
| [ ] | D6 | D3 | Add local M3U selection, remote sources and account persistence. Review secret handling, cache separation and recovery. Pass S1–S3. |
| [ ] | D7 | D4, D5, D6 | Verify guide, catalog, search, parental controls and resume end to end. Hide unavailable TV features. Pass U3 and repeat the media matrix after integration. |
| [ ] | D8 | D7 | Add a Windows CI job, build an internal installer, test upgrade and recovery, and rerun TV gates. Verify native library provenance, distribution licenses, notices and clean-machine loading. Record version, checksum and support limits. |
| [ ] | D9 | D8 | Verify signing and release procedure, publish support notes and enable desktop distribution separately. Require a successful clean install and upgrade on a second machine. |

## Handoff

Work in progress on `codex/tauri` from `d649f20`.

| Task | Current state |
| --- | --- |
| D0 | [Baseline results and fixture instructions](baseline.md) cover shared build, lint, typechecking, unit tests, preview and synthetic media. The full Windows E2E run stopped during case 1015 of 1196. |
| D1 | WebOS → Tizen → desktop and the reverse produced identical output hashes for each target. The desktop output excludes TV manifests, preview media libraries and subtitle build credentials. Desktop adapter tests pass. |
| D2 | Verified debug NSIS installer SHA-256 and caught a packaged-origin navigation bug (`cfg!(feature = "custom-protocol")` vs `!cfg!(dev)` in `src-tauri/src/main.rs`) that left debug-bundled builds on `about:blank`. Fixed with `!cfg!(dev)` and verified the packaged binary (`--features custom-protocol`) loads `https://tauri.localhost` cleanly with port 1420 stopped. Release-build OS errors 5 and 32 were resolved by `CARGO_BUILD_JOBS=1` (`cargo build --release --locked` succeeded in 3m 18s without altering Windows security settings). On Linux (Fedora 44), adding `src-tauri/icons/icon.png` fixed `tauri::generate_context!()` so `cargo check/test/clippy` pass. Clean-machine NSIS install remains open for D8. |
| D3 | Wired `separate_surface.rs` as the default Windows composition surface (`IPTV_TAURI_SURFACE_MODE=child` fallback), aligning and activating the surface synchronously before `libmpv` initializes its D3D11 swapchain, and integrated `DesktopMediaElement` into `PlayerPipeline`, `PlayerTracks`, `Player`, and `PlayerPresentation`. Packaged smoke on RTX 4060 Ti passed M1–M4, N3, and N4 with `hwdec-current=d3d11va` and 0 drops. Unobstructed Windows DWM capture (`--mode installed --inspect`) visually confirmed decoded HLS video, native WebVTT subtitles (`Caption 5`), and the translucent cyan HTML overlay compositing together cleanly. Reference-iGPU N1–N2 qualification remains open (host exposes only RTX 4060 Ti). |
| D4 | Implemented scoped Rust WinHTTP loopback transport (`src-tauri/src/transport.rs`, zero new crates in `Cargo.lock`) with per-launch token, origin allowlist, manual cross-origin redirect header stripping, byte limits, timeout, abort cancellation, and `Accept-Encoding` stripping (with regression test). Packaged smoke verified no-CORS M3U (200), cross-origin redirect header strip (200), oversize reject (413), slow abort, and disallowed origin block (403). |
| D5 | Desktop Vitest and Playwright E2E passed. Packaged WebView2 verified F11/Escape fullscreen, CSP/navigation guards, and `media_shutdown` close interception. Installed close-during-playback VOD progress recovery drill remains to be repeated on a clean NSIS build. |
| D6 | Implemented Win32 local M3U picker (`src-tauri/src/local_playlists.rs`, 64 MiB cap, app-owned copy, hex ID validation, deletion cleanup on playlist removal) wired into Settings and the loopback transport (`/local-playlist/<token>/<id>`). Rust and Vitest unit tests pass; interactive OS-protected secret storage audit remains open. |
| D7 | Verified end-to-end live-provider integration (Xtream auth, live channel loading, native `libmpv` + `d3d11va` playback and channel switching via `DesktopMediaElement` + Rust transport) using isolated test profiles with credentials kept strictly out of logs and docs. Full U3 multi-account/parental/guide matrix and D8–D9 packaging/signing remain open. |
| D8–D9 | Waiting on reference-iGPU N1/N2 sign-off and D7 matrix completion. Distribution stays disabled in the standard build. |

The worktree has local changes based on `d649f20`. Resume from this same
worktree. The root `.env` is ignored and fixture tests use synthetic
inputs. Restart the fixture and development servers before running smoke
tests. See [Windows results](validation.md) and [shared checks on
Linux](linux-validation.md) for test outcomes.

## After the first release

Repeat D2–D8 per additional OS. Prioritize based on the measured gaps.
Track additional native backends, background reminders, TV data transfer and automatic
updates as independent proposals with their own acceptance tests.
