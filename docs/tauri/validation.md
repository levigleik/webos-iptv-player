# Desktop validation and release

Use synthetic data and the [native playback criteria](native-playback.md).
Run media cases in Tauri dev and the installed application. Use the
browser preview for shared UI checks. Base release decisions on the
installed build. Record the revision, OS, WebView version, fixture ID, selected
engine, expected and observed behavior, and any sanitized error code.
The [task board](tasks.md) records progress and hardware blockers.

## Acceptance matrix

| ID | Exercise | Pass condition |
| --- | --- | --- |
| M1 | HLS live with alternate audio and WebVTT | First frame and sound, switch tracks, disable subtitles, change channels repeatedly without overlapping audio. |
| M2 | Live MPEG-TS with a simulated disconnect | Playback starts, interruption recovers or reports a bounded error, another channel starts cleanly. |
| M3 | Clear DASH VOD | The native engine selects the requested representation, seeks and resumes after restart. |
| M4 | Direct MP4 with byte ranges | Start, pause, seek near the end and replay. Record time to first frame for M1–M4 on the same machine. |
| M5 | Separate HTTP and HTTPS fixtures, missing CORS headers, redirects and required request headers | Record metadata and media outcomes separately. Supported cases play. Unsupported cases end with a clear error and no retry loop. |
| M6 | Slow responses, oversized input, malformed manifests and cross-origin redirects | Cancellation releases resources, stale requests cannot replace the active stream and credentials stay with the configured origin. |
| N1 | Play the 4K matrix on an integrated GPU with a matching display refresh rate | Meet the sustained playback thresholds and verify that libmpv reports `d3d11va` through `hwdec-current` for each profile. |
| N2 | Open the guide, controls and subtitles during 4K60, resize and switch displays | Meet input timing targets. Verify stacking, alignment, focus, scaling and full screen. |
| N3 | Force software decoding, then restore hardware mode | Report actual decoder changes, recover cleanly and keep software results separate from hardware qualification. |
| N4 | Switch channels rapidly, close during buffering and reopen | Discard old events, release native resources and play only the latest source. |
| U1 | Keyboard and mouse across menu, search, modal and player | One focus owner, editable text, correct Back behavior and no double activation. |
| U2 | Resize, full screen, minimize, restore and close during playback | Controls remain reachable, Escape unwinds one layer at a time, progress survives and no process holds the stream open. |
| U3 | Two accounts, guide, search, restricted content, movies and series | Listings match fixtures, parental controls apply, account switches isolate progress and TV-only setup is absent. |
| S1 | Pick, cancel, reopen and delete a local playlist | Cancel preserves prior state. Reopening works after moving the original file. Deletion removes the app copy. |
| S2 | Refresh remote M3U, XMLTV and Xtream, clear cache, then restart offline | Credentials stay out of logs. Favorites, settings and watch history remain intact. Network failures allow retry. |
| S3 | Upgrade an installed profile, interrupt migration and test recovery | Restore a consistent profile, reopen the same account and verify favorites and playback position. |

## Automation

- Keep the repository checks green with `npm run typecheck:all`,
  `npm run lint`, `npm test`, `npm run test:e2e`, `npm run build` and
  `npm run build:tizen`. Keep the existing TV packaging jobs independent.
- Add Vitest coverage for desktop adapter behavior and failure paths.
  Run browser navigation tests against the desktop frontend as well.
  Verify packaged media and native dialogs in an installed application.
- Add Rust formatting, Clippy and unit tests for media session races, command validation,
  timeouts, redaction and cleanup. Run the Windows build from a clean
  checkout using locked dependencies. Inspect packaged assets for TV
  files, development endpoints and embedded credentials.

## Running the Windows prototype

Install the Windows C++ build tools, Rust MSVC toolchain, WebView2,
PowerShell 7 and the repository's npm dependencies. `npm run tauri -- info` reports which
prerequisites are available. `npm run tauri -- dev` runs the shared UI in
WebView2 with the desktop watcher on `127.0.0.1:1420`.

For the fixture-only native prototype, start the synthetic fixture
server and point `IPTV_TAURI_FIXTURE_DIR` at its generated media directory.
In PowerShell, prepare and run the development build:

```powershell
pwsh -NoProfile -File scripts/stage-tauri-mpv.ps1
npm run tauri -- dev --config src-tauri/tauri.prototype.conf.json
```

The prototype smoke script exercises fixture playback through typed IPC.
Shared guide and player controls are outside that smoke path. To build an
internal NSIS installer, use the explicit prototype config:

```powershell
npm run tauri -- build --config src-tauri/tauri.prototype.conf.json -- --locked
```

Before an automated smoke run, launch the desktop process in a test
profile with WebView2's loopback debugging port enabled. Set
`WEBVIEW2_ADDITIONAL_BROWSER_ARGUMENTS` to
`--remote-debugging-port=9229 --remote-debugging-address=127.0.0.1` in the
launching PowerShell. Run `node scripts/tauri-smoke.mjs --mode dev` or
`node scripts/tauri-smoke.mjs --mode installed` in another shell. Add
`--media` for native fixture playback. Close the app and remove the
debugging variable after the smoke run. Use `--fullscreen` to check F11
and Escape. `--extended` adds the simulated TS disconnect, software
decoder recovery and 50 rapid loads. `--inspect` leaves an HLS fixture
playing with a translucent marker over the transparent canvas so a
window capture can show how the two surfaces stack. Close the test window
after inspection. Run audio and hardware timing checks separately
according to the acceptance matrix.

## Observations on the Windows build host

The development build on Windows 11 Pro build 26300 and WebView2
158.0.4370.61 loaded the shared frontend, blocked external navigation
and blocked an injected inline script. F11 entered Windows fullscreen,
and Escape restored the previous window size. The Chromium desktop
smoke also verified single-ring navigation, text editing, and clickable
Settings controls at 1280 × 720 and 800 × 450.

On the RTX 4060 Ti, all four 360p fixtures advanced playback with
`hwdec-current=d3d11va`. Times below measure the first positive playback
position reported through IPC during one development run. They include
session startup and event sampling, so visible first-frame timing is
still pending.

| Fixture | First positive position | Additional observations |
| --- | --- | --- |
| MP4 | 3807 ms | Paused and sought to 18 s. |
| HLS | 1174 ms | Switched between audio tracks, enabled the WebVTT track, then disabled subtitles. |
| MPEG-TS | 2416 ms | The disconnected variant ended and a new source played afterward. |
| DASH | 1317 ms | The 24 s VOD advanced and reported an audio track. |

Software decoding played the MP4 and the next load restored D3D11VA.
50 rapid opens ended on the latest load ID and Stop returned a stopped
event. Audio overlap, resource use, sustained 4K60, and reference-iGPU
performance still need measurement.

The same-window composition experiment showed the translucent HTML
marker over a black area while libmpv's child window was behind WebView2.
Raising the child showed the decoded test pattern and hid the marker.
This was reproduced with the page background cleared. Compositing both
surfaces is a separate D3 requirement from successful decoding.
`src-tauri/src/native_playback/separate_surface.rs` is now wired behind
the opt-in `IPTV_TAURI_SEPARATE_SURFACE=1` environment variable (enabling
a transparent main window, `Moved`/`Focused`/`Resized`/`ScaleFactorChanged`
alignment, and main-thread teardown after worker join). Visual
confirmation on Windows with `--inspect` and M1–M4 / N1–N3 qualification
remain open.

An unsigned debug NSIS installer was generated locally at
`%LOCALAPPDATA%/iptv-tauri-nsis/debug/bundle/nsis/IPTV Player_1.18.0_x64-setup.exe`.
Its SHA-256 is
`4CF87758B334848F89192EEBB81243268AC929457C7057FEF1EE723C503F19F0`.
Test that installer with the development server stopped and with an
isolated WebView2 profile. Same-host success closes only the installed
smoke checks. Clean-machine and upgrade qualification come later.
Release attempts stopped when Windows refused access to the generated
`tauri-runtime` build-script executable, with OS errors 5 and 32. The
cause remains unverified.

## Release and recovery

1. Build an internal [Windows NSIS installer](https://v2.tauri.app/distribute/windows-installer/).
   Decide how to provision WebView2 based on clean-machine tests with
   and without network access. Document the prerequisites and failure path.
2. Install as a standard user, launch without a dev server, run the matrix,
   upgrade from the previous test installer and verify uninstall behavior.
   Preserve a pre-upgrade synthetic profile for the recovery drill.
3. Sign release artifacts in a protected job, verify the signature and
   checksum, then distribute through a separate desktop release step.
4. If a regression reaches users, pause desktop distribution. Restore
   the last compatible installer only after verifying schema compatibility.
   For incompatible data, ship a forward repair or restore a verified
   backup with user consent. Leave TV releases untouched.
