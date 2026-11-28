# AVPlay engine (post-MVP)

After the MVP ships on MSE, Tizen gets a native playback engine built on
Samsung's AVPlay (`webapis.avplay`). It becomes the default on Tizen, and
MSE becomes its fallback ([D-002](decisions.md#d-002)). This page is the
design. [avplay-api.md](avplay-api.md) is the API reference it relies on.
Phase 7 in [tasks.md](tasks.md#phase-7--avplay-engine) implements it.

## Why AVPlay

| Need | MSE (MVP) | AVPlay |
|---|---|---|
| 4K HDR10 / HLG / Dolby Vision | Depends on MSE capability **(verify)** | Hardware pipeline |
| Multi-audio MPEG-TS | No (mpegts.js) | `getTotalTrackInfo` / `setSelectTrack` |
| User-Agent / Cookie headers | Only if the runtime sends them | `setStreamingProperty('USER_AGENT' / 'COOKIE')` |
| PlayReady | EME if available | `setDrm('PLAYREADY', ...)` |
| Memory on long live sessions | JS demux and buffers in the page | Native buffers |
| Aspect / display modes | CSS `object-fit` | `setDisplayMethod` |

## Shape: an element that pretends to be `<video>`

The app already has this pattern. `LunaMediaElement`
(`src/components/luna-media-element.ts`) drives an out-of-page player
(webOS UMS) while overriding the properties of the real `<video>` with
`Object.defineProperty`, and re-dispatching standard media events on it.
`Player`, `PlayerTracks`, the OSD, seek, catch-up, and the subtitle
renderers keep talking to "the video element" and never learn that a
different engine is behind it.

`AvplayMediaElement` (`src/components/avplay/avplay-media-element.ts`)
does the same over `webapis.avplay`:

- **Overrides:** `currentTime` (its setter calls `seekTo`), `duration`,
  `paused`, `seeking`, `ended`, `readyState`, `networkState`, `buffered`,
  `seekable` (synthetic `TimeRanges`), `videoWidth`, `videoHeight`,
  `error`, `muted`, `volume`, `play()`, `pause()`. `uninstall()` restores
  them, as in `LunaMediaElement`.
- **Events it dispatches:** `loadstart`, `durationchange`,
  `loadedmetadata`, `loadeddata`, `canplay`, `play`, `playing`, `pause`,
  `waiting`, `timeupdate`, `progress`, `seeking`, `seeked`, `ended`,
  `resize`, `volumechange`, `error`. They are derived from the AVPlay
  listener (see the [event mapping](avplay-api.md#listener-events)).
- **Options**, the same shape as `LunaMediaElementOptions`: `uri`,
  `headers`, `transport`, DRM config, `label`, `onFallback(reason, stage)`,
  `onStarted`, `onPlaybackError`, `onAudioTracks`.
- **Public API:** `start()`, `destroy()`, `isLoaded()`, `isStarting()`,
  `audioTracks()`, `selectAudio(i)`, `textTracks()`, `selectText(i)`,
  `setDisplay(rect | 'full')`, `clockTime()`.

Share the emulation code instead of copying it. `TZ-701` extracts the
generic "override and re-dispatch" core of `LunaMediaElement` into
`src/components/emulated-media-element.ts`, which both engines use. The
extraction must keep the webOS tests green.

## Display plane

- AVPlay renders on a hardware plane **behind** the web page. The page
  must be transparent where video shows. Add
  `<object id="avplay" type="application/avplayer">` to the Tizen
  `index.html`, positioned like `#video-player`.
- While AVPlay plays, the real `<video>` element stays empty and hidden
  (no placeholder clip is needed, unlike Luna). The page background under
  the player view must be `transparent` (`TZ-702`). Check every overlay's
  opacity and the theme tokens.
- `setDisplayRect(x, y, w, h)` uses the 1920×1080 app canvas. The
  existing `player-presentation.ts` `onLayout(rect)` hook (which drives
  Luna's `setDisplayWindow` today) calls it for full screen, the live
  preview, and picture-in-panel layouts.

## Pipeline integration

- `capabilities.avplay = true` on Tizen once phase 7 lands. Behind a
  setting during development (`TZ-703`).
- `PlayerPipeline.planChain()` gets an `'avplay'` step. The Tizen policy:
  1. `avplay` for HLS, MPEG-TS, DASH, and direct VOD files;
  2. on an AVPlay failure that is not the stream's fault (unsupported
     container, init error), fall back to the MSE step for the same URL,
     the way Luna falls back to `<video>` today (`onFallback`), and
     remember the winner per channel (`chainWinners`).
- Tracks: an `AvplayEngine` adapter implements the track half of
  `MseEngine` (`audioOptions`, `setAudioTrack`, `subtitleOptions`,
  `setSubtitleTrack`, `streamInfo`, `destroy`) on top of
  `getTotalTrackInfo` / `setSelectTrack` / `getCurrentStreamInfo`, so
  `PlayerTracks` treats it like any MSE engine. Rename `MseEngine` to
  `PlaybackEngine` only if it stops being misleading.

## Subtitles

- In-stream text tracks (`TEXT` in `getTotalTrackInfo`) arrive as text
  through `onsubtitlechange(duration, text, ...)`. AVPlay does not draw
  them. Render them in the app's existing subtitle overlay. The `::cue`
  styling and the subtitle offset setting must apply.
- Manifest WebVTT (`HlsSubtitles`/`DashSubtitles`), sidecar files, and
  ASS keep using the app renderers. They need a clock: `clockTime()`
  from `oncurrentplaytime`, the same role `lunaClock()` plays now.
- `setExternalSubtitlePath` accepts only local files **(verify)**, so
  downloaded subtitles stay on the app renderer.

## HTTP headers

`setStreamingProperty('USER_AGENT', ua)` and
`setStreamingProperty('COOKIE', cookie)` are set between `open()` and
`prepareAsync()`. `Referer`, `Origin`, and `Authorization` are not
documented properties **(verify)**. For those the chain keeps the MSE
step, plus a proxy if phase 8 delivers one. Update the header table in
[features-and-services.md](features-and-services.md#header-channels).

## DRM

`parseDrmConfig()` (`src/services/drm-config.ts`) already returns
PlayReady, Widevine, or ClearKey configs.

- PlayReady: `setDrm('PLAYREADY', 'SetProperties', JSON.stringify({ LicenseServer, CustomData }))`
  before `prepareAsync`.
- Widevine: AVPlay's Widevine path (`WIDEVINE_CDM`) **(verify the
  property names)**. If it is unreliable, keep Shaka EME.
- ClearKey stays on Shaka.

## 4K, HDR, and stream info

- `setStreamingProperty('SET_MODE_4K', 'TRUE')` for UHD sources, decided
  from the manifest variants (`pickVariant`) **(verify)**.
- `streamInfo()` (codecs, range, frame rate, channels, Atmos) comes from
  `getCurrentStreamInfo()` / track `extra_info`. Feed the existing
  stream-info readout.

## Lifecycle

- Hidden: `avplay.suspend()`. Visible: `avplay.restore()`. If restore
  fails, reload at the saved position, the way `captureLunaResume`/`lunaRestore` do.
- Only one AVPlay instance exists. Live preview and full-screen playback
  must hand it over with `close()` before `open()`.
  (`webapis.avplaystore` for multiple instances is out of scope.)

## Aspect ratio

`setDisplayMethod('PLAYER_DISPLAY_MODE_LETTER_BOX' | 'PLAYER_DISPLAY_MODE_FULL_SCREEN' | 'PLAYER_DISPLAY_MODE_AUTO_ASPECT_RATIO')`.
Map the app's aspect modes onto these, and fall back to `setDisplayRect`
math for zoom/crop modes AVPlay lacks.

## Seek, DVR, and catch-up

- VOD: `seekTo(ms)`. `seekable` is `[0, duration]`.
- Live DVR: derive the window from `getStreamingProperty` (live
  duration) **(verify the property)**. If none exists, keep catch-up seeks
  on URL reload (`restartCatchupAt`), which is already
  platform-neutral.
- Keep `reconcilePendingSeek` semantics: a `seekTo` issued while one is
  in flight is queued, not dropped.

## Errors and diagnostics

- Map `onerror` types (`PLAYER_ERROR_CONNECTION_FAILED`,
  `PLAYER_ERROR_INVALID_URI`, `PLAYER_ERROR_NOT_SUPPORTED_FILE`, ...) onto
  the existing `MediaError` codes and the fallback reasons in
  `LunaFallbackReason` (`load_failed`, `error`, `timeout`).
- Diag events, following AGENTS.md rules: one `event=playback.avplay.fallback reason=… stage=…`
  per fallback and one `event=playback.avplay.error type=…` per fatal
  error. No URLs, no per-frame logs. Assert each event in a test.

## Testing

- Unit tests (`*.test.ts`, jsdom) with a fake `webapis.avplay` that
  records calls and lets the test fire listener callbacks: state
  transitions, event mapping, seek queueing, track mapping, fallback to
  MSE, suspend/restore.
- Model them on `src/components/luna-media-element.test.ts` and
  `player-pipeline-webos.test.ts`.
- The device checklist in [avplay-api.md](avplay-api.md#device-checklist)
  closes each phase-7 TV task.

## Revision log

- 2026-11-28 · C · created
