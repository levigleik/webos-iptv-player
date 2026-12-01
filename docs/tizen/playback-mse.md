# MVP playback through MSE

For the MVP, Tizen plays every stream through the page's MSE engines,
the same ones the desktop preview uses ([D-002](decisions.md#d-002)). This
is **MVP only**: AVPlay replaces it as the default afterwards
([playback-avplay.md](playback-avplay.md)), and MSE stays as AVPlay's
fallback. Phase 4 in [tasks.md](tasks.md#phase-4--mvp-playback-through-mse)
implements it.

## Why this is mostly routing

`PlayerPipeline.loadSource()` (`src/components/player-pipeline.ts`)
already has a non-webOS branch, which the desktop preview runs:

- `opts.direct` (VOD files): `videoEl.src = url`.
- Otherwise a content-type probe picks the engine:
  - TS/FLV → `loadWithMpegts()` (`window.__mpegts`);
  - DASH → `loadWithShaka()` (`loadShaka()` in `src/services/shaka-loader.ts`);
  - `video/*` / `audio/*` → `src`;
  - anything else → `loadWithHls()` (`window.__Hls`).

On a Tizen UA `isWebOS()` is false, so this branch would already run.
Two things are missing:

1. **The libraries.** hls.js and mpegts.js are only bundled with
   `--preview` (`src/preview-libs.ts`). Without them, `loadWithHls()` falls
   back to `videoEl.src` and `loadWithMpegts()` falls back to direct
   playback. The Tizen build ships them ([build-and-packaging.md](build-and-packaging.md#output-layout)).
   Shaka is already copied into every build.
2. **Explicit routing.** Phase 1 replaces `isWebOS()` with
   `capabilities.nativeStreaming`. Tizen sets it to `false`, so the branch
   is chosen on purpose, not by accident.

## Engines and what they cover

| Content | Engine | Tracks | Notes |
|---|---|---|---|
| HLS live / catch-up / VOD | hls.js → `createHlsEngine` | Audio + subtitles via `MseEngine` | `maxBufferLength: CONFIG.PLAYER.BUFFER_LENGTH`, `enableWorker: false`, lenient loaders |
| MPEG-TS / FLV live | mpegts.js | **None**: mpegts.js creates no `MseEngine` | Single audio program. Multi-audio TS waits for AVPlay. |
| DASH (clear) | Shaka → `createShakaEngine` | Audio + text | |
| DASH Widevine / ClearKey | Shaka EME | Same | Unchanged |
| DASH PlayReady | Shaka EME `com.microsoft.playready` | Same | On webOS this goes native through Luna DRM. Verify PlayReady EME on Tizen (`TZ-407`). |
| MP4 / MKV VOD (`direct`) | Samsung `<video src>` | Whatever `audioTracks`/`textTracks` exposes | **(verify)**: Chromium has no `audioTracks` by default. MKV support depends on Samsung's pipeline. |

## Tracks and subtitles

- `PlayerTracks` (`src/components/player-tracks.ts`) already picks the MSE
  engine first, then Luna, then the element. No change is needed for
  hls.js and Shaka.
- The app's own renderers are platform-neutral and keep working: in-manifest
  WebVTT (`HlsSubtitles`, `DashSubtitles`), sidecar files (`vod-subtitles`),
  and ASS (`ass-subtitles`). hls.js's own subtitle display is used where
  the desktop preview uses it today.
- CEA-608/708 closed captions: webOS uses Luna `setSubtitleEnable`, and
  `ccAvailable()` returns false without it. hls.js can render 608 through
  its `CaptionsController` (`enableCEA708Captions`/`renderTextTracksNatively`).
  `TZ-404` decides whether the MVP wires it up or hides the CC row.

## Aspect ratio

`player-presentation.ts` already emulates aspect modes with CSS
`object-fit` when `emulateAspect` is true (today `!isWebOS()`, after
phase 1 `!capabilities.systemAspectRatio`). Tizen MSE uses it unchanged.
`TvAspectRatio` (the bundled-service call) is not created.

## Playback rate

`src/services/playback-rate.ts` falls back to `video.playbackRate` off
webOS. Under MSE that works for VOD, and also for HLS/DASH, unlike the
webOS native pipelines. `getPlaybackRateState` currently hides speed for
HLS/DASH everywhere. `TZ-406` lets Tizen MSE offer it for VOD and
catch-up, but not live.

## Header channels

Without the media service or the bundled proxy, a header channel has only
what the page can send:

- hls.js already sets `User-Agent` through `xhrSetup` when the channel has
  `http-user-agent`. In a normal browser that header is forbidden and
  silently dropped. Spike `TZ-003` checks whether the Tizen web runtime
  honors it, and also `Referer` / `Cookie` / `Authorization` set through
  `xhrSetup` and through Shaka request filters.
- Measured on the TV (`TZ-408`, 2026-12-01): the Chromium refuses
  `User-Agent` and `Referer` from `xhrSetup` and logs "Refused to set
  unsafe header"; the request carries the TV's own agent. mpegts.js sends
  no custom headers. A server that requires them answers 403 and the
  player fails the channel after three retries and advances.
- The header chain (`planChain()`) sees `nativeMediaService=false` and
  `bundledService=false`, so it plans only the `video` step. That is the
  same as today's desktop preview with no dev proxy.
- The Settings "HTTP headers" mode is hidden on Tizen ([D-007](decisions.md#d-007)).
- Channels that need headers the runtime won't send fail in the MVP. They
  get AVPlay `setStreamingProperty` later
  ([playback-avplay.md](playback-avplay.md#http-headers)).

## Watchdogs

`StallWatchdog` (`src/utils/stall-watchdog.ts`) runs only on webOS,
because the native pipeline stalls without erroring. hls.js and mpegts.js
raise their own errors, and the pipeline already recovers from hls.js errors
(`hlsRecoveries`). `TZ-409` measures on the TV whether live MSE streams
freeze silently. If they do, it enables the watchdog per engine, not per
platform. `StartupWatchdog` is generic and stays.

## Memory and buffer tuning

TV MSE buffers have tight quotas. Long live sessions can hit
`QuotaExceededError` or slow down from garbage collection. `TZ-410`:

- sets hls.js `backBufferLength` (for example 30 s) and
  `maxMaxBufferLength`, and mpegts.js `autoCleanupSourceBuffer`;
- runs a two-hour live session on the TV and records memory and dropped
  frames in [device-notes.md](device-notes.md);
- tunes `CONFIG.PLAYER.BUFFER_LENGTH` per platform only if the
  measurement shows it's needed.

## Known MVP limits (documented, accepted)

- No multi-audio on MPEG-TS live.
- 4K HDR / Dolby Vision may not decode through MSE **(verify)**. AVPlay
  is the route.
- Header channels beyond what the runtime sends are unsupported.
- CC/608 only if `TZ-404` wires the hls.js renderer.

## Revision log

- 2026-11-28 · C · created
- 2026-12-01 · C · measured header support on the TV
