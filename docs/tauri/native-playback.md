# Native playback on Windows

Tauri v2 hosts the interface. Rust controls libmpv for live streams
and VOD. D3D11VA is the selected hardware decoder API on Windows.
Use D3 to qualify GPU support and verify window composition.
All performance numbers below are proposed acceptance targets.

## Ownership and rendering

1. Keep the TypeScript views, focus scopes and playback controls in
   WebView2. Extract the operations currently tied to the video element
   in [PlayerPipeline](../../src/components/player-pipeline.ts) and
   [PlayerTracks](../../src/components/player-tracks.ts) behind a typed
   playback interface. Preserve the existing TV and preview implementations.
2. Give Rust one native player instance with an event loop off the UI
   thread. Expose open, stop, pause, seek, volume, aspect ratio, audio and
   subtitle selection. Send state, track lists, buffering, position, end
   and sanitized failures back to the UI. Tag events with the load ID and
   discard stale events. Coalesce position updates to four per second.
   Keep video frames and audio samples entirely in the native pipeline.
3. Prototype a dedicated Win32 child window for libmpv using its window
   embedding option. Test a transparent WebView2 overlay above the video
   in the same app window. Check clipping, pointer input, DPI, full screen,
   subtitle placement and the transition between preview and full video.
   If window stacking obscures controls, prototype a native overlay or a
   shared compositor before accepting the design. Measure the cost of each.
4. Let libmpv render subtitles and report available tracks. Map saved
   preferences to each new track list. Test external subtitles, forced
   tracks, off, audio switching and resume after seeking.

## Decoder and performance

Configure libmpv with GPU video output, a D3D11 context and D3D11VA decoding.
Prefer keeping decoded surfaces on the same adapter through presentation.
Record the active adapter and `hwdec-current` after playback starts.
Compare software fallback and copy-back only as separate diagnostic runs.
On hybrid systems test both the integrated display and external output.
See the [mpv manual](https://mpv.io/manual/stable/) and
[Direct3D 11 video APIs](https://learn.microsoft.com/en-us/windows/win32/medfound/direct3d-11-video-apis).

| Case | Proposed qualification |
| --- | --- |
| N1 | Run 3840 × 2160 H.264 High 8-bit, HEVC Main and Main 10 at 30 and 60 fps. Use SDR fixtures, a matching refresh rate and a controlled local source. After 10 seconds of warm-up, measure 10 minutes per combination. Require hardware decode, fewer than 0.1% dropped frames and absolute A/V offset below 80 ms at p95. |
| N2 | During 4K60 playback, sample at least 100 navigation actions. Target p95 input-to-visible-response under 100 ms while meeting N1. Capture presentation timing with a system trace or high-speed recording. |
| N3 | Disable hardware decode for a controlled run. Verify software playback or a bounded error. Re-enable acceleration and verify hardware recovery on the next supported source. |
| N4 | Run 50 channel changes including cancellations. Verify a single active audio stream, stable resource usage after settling and complete shutdown. |

Record OS, GPU, driver, display refresh, codec profile, bitrate, engine
version, CPU and GPU utilization, first-frame latency and changes in
`frame-drop-count` and `decoder-frame-drop-count`. Report decoder and
presentation drops separately against expected frames. Repeat with live
HLS and TS, recording network stalls separately. Publish results per
tested combination. Qualify HDR separately from 10-bit SDR.

## Native input and packaging

Pass validated source IDs and typed options across IPC. Resolve credentials
in Rust. Disable external player configuration and automatic script loading.
Restrict protocols and keep local file access scoped to imported media.
Test redirects, nested manifests, keys and segments against the
[header playback cases](../http-header-playback.md). If the engine cannot
scope sensitive headers across origins, gate that case on a controlled
transport. Keep arbitrary player commands outside the frontend API.

Pin the library build, verify hashes, review the enabled dependencies
and redistribution terms, and test the installer without a system mpv
installation. Include runtime libraries and required notices.

## Prototype and Windows host results

The Windows native backend exposes both the opt-in fixture prototype
(`prototype_open` / `prototype_control` / `prototype_shutdown`, enabled when
`IPTV_TAURI_FIXTURE_DIR` is set) and the production playback API
(`media_open` / `media_control` / `media_set_layout` / `media_shutdown`) wired
through `DesktopMediaElement` into `PlayerPipeline`, `PlayerTracks`, `Player`,
and `PlayerPresentation`. `media_open` validates `http`/`https` URLs and
request headers in Rust and keeps external configuration, scripts, and
arbitrary commands disabled.

`SeparateSurface` (`separate_surface.rs`) is wired as the default video
composition surface behind the transparent WebView2 overlay window
(`IPTV_TAURI_SURFACE_MODE=child` remains available as a diagnostic fallback).
The surface stays hidden when no media session is active, aligns to either the
full client rect or the Live TV preview slot rect via `media_set_layout`, and
re-anchors on window move, resize, DPI change, and focus.

Rust hosts one session at a time on a worker thread and destroys the
old handle before it creates the next. Rust assigns load IDs on accepted
commands, so a webview reload can begin another session. Events carry
the load ID (`media-state` for production loads, `prototype-media-state` for
fixture loads), and the worker ignores controls for inactive sessions.
`DesktopMediaElement` discards events for any previous load and surfaces
tracks (title, language, default, forced, codec), dimensions, buffer end,
aspect ratio, subtitle delay, and external/online subtitle loading. The
shutdown command (`media_shutdown`) waits for worker teardown off the window
thread before the frontend closes the window. The eight-second network timeout
is an engine option. End-to-end cancellation latency still needs measurement.

`scripts/stage-tauri-mpv.ps1` stages the DLL and license notice from the
first-party [mpv v0.42.0 release](https://github.com/mpv-player/mpv/releases/tag/v0.42.0).
It checks both SHA-256 digests before copying:

| Artifact | SHA-256 |
| --- | --- |
| `libmpv-v0.42.0-x86_64-w64-mingw32-lgpl.zip` | `8e5f77430efc53ef175804ba6618527e3af0448a0dcabf04d3cc72659d1a6fce` |
| `libmpv-2.dll` | `94fb87247732c59915cd59808bc582e843a71c22214b7b6c1e5563aa8149cef4` |

The Windows loader uses the application's resource path and checks the
libmpv client ABI at runtime. On Windows 11 Pro build 26300, the pinned
library loaded and reported `mpv v0.42.0` with client ABI 2.6.
`cargo test --locked --manifest-path src-tauri/Cargo.toml -- --include-ignored`
passed five tests after staging, including player initialization.

The host exposes an NVIDIA GeForce RTX 4060 Ti with driver
`32.0.16.2147` at 143 Hz. Windows does not expose the integrated
graphics on the Ryzen 7 5700G here. The N1 and N2 reference iGPU runs
and the final installer redistribution review remain open.
