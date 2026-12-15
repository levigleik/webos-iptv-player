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
| D2 | The Tauri shell starts the shared UI in WebView2 158.0.4370.61. The pinned DLL loads on Windows 11. A debug NSIS installer was generated. Installed startup and media smoke remain open. Release builds failed with Windows errors 5 and 32 on a Cargo build-script executable. On Linux (Fedora 44), adding `src-tauri/icons/icon.png` fixed `tauri::generate_context!()` so `cargo check/test/clippy` pass. |
| D3 | Development smoke passed four synthetic sources, HLS track changes, software-to-D3D11VA recovery and 50 rapid loads. The same-window composition test showed either the video or the HTML overlay, depending on z order. `separate_surface.rs` is now wired behind opt-in `IPTV_TAURI_SEPARATE_SURFACE=1` (with `Moved`/`Focused` alignment, transparent overlay window, main-thread teardown after worker join, and without the `GetForegroundWindow` hide gate); visual/Windows verification and reference-iGPU qualification remain open. |
| D4 | Synthetic HTTP and HTTPS transport cases are available in [baseline.md](baseline.md). Native transport implementation depends on D3. |
| D5 | Browser smoke passed keyboard, pointer, text editing, focus and clickable Settings controls at 800 × 450. In WebView2, F11 and Escape changed fullscreen state, and native window close exited the process. Installed playback shutdown and progress recovery remain open. |
| D6–D9 | Waiting on their dependencies in the task table. Distribution stays disabled in the standard build. |

The worktree has local changes based on `d649f20`. Resume from this same
worktree. The root `.env` is ignored and fixture tests use synthetic
inputs. Restart the fixture and development servers before running smoke
tests. See [Windows results](validation.md) and [shared checks on
Linux](linux-validation.md) for test outcomes.

## After the first release

Repeat D2–D8 per additional OS. Prioritize based on the measured gaps.
Track additional native backends, background reminders, TV data transfer and automatic
updates as independent proposals with their own acceptance tests.
