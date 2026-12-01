# Feature parity on Tizen
> **Port notes.** Written while the repository still had an LG webOS target.
> "webOS" here means the original project this app was ported from; that
> target and its code are gone. Commands and paths in [README.md](../../README.md)
> and [AGENTS.md](../../AGENTS.md) are current; this page may describe the plan
> as it was.

## Parity table

| Feature | webOS today | Tizen MVP | Tizen later | Task |
|---|---|---|---|---|
| LAN setup (QR code, phone form, pairing code) | Bundled service HTTP server | **Hidden** | Research a replacement | TZ-801 |
| LAN playlist uploads | Bundled service | **Hidden** | Same as LAN setup | TZ-801 |
| Header channels: Media service | Luna UMS | **Unavailable**; setting hidden | AVPlay `USER_AGENT`/`COOKIE` | TZ-706 |
| Header channels: Local proxy | Bundled service loopback proxy | **Unavailable**; setting hidden | Proxy if a service app is possible | TZ-802 |
| Manifest fetch with headers | Bundled service | Page `fetch` only | Same as proxy | TZ-802 |
| Native HLS/DASH pipeline | `<video>` + GStreamer | MSE engines | AVPlay | TZ-4xx, TZ-7xx |
| Audio track switching | `audioTracks[i].enabled` / Luna | hls.js / Shaka engines; none for TS | AVPlay `setSelectTrack` | TZ-403, TZ-704 |
| CEA-608/708 captions | Luna `setSubtitleEnable` | hls.js renderer or hidden | AVPlay text tracks | TZ-404, TZ-705 |
| WebVTT / sidecar / ASS subtitles | App renderers | App renderers | App renderers + AVPlay clock | — |
| PlayReady DASH | Luna DRM + native | Shaka EME | AVPlay `setDrm` | TZ-407, TZ-707 |
| Widevine / ClearKey | Shaka EME | Shaka EME | Shaka (or AVPlay) | — |
| Aspect ratio | Bundled service → settingsservice | CSS `object-fit` | AVPlay `setDisplayMethod` | TZ-405, TZ-710 |
| Playback speed | Luna `setPlayRate` (files only) | `video.playbackRate` (VOD, catch-up) | AVPlay `setSpeed` | TZ-406 |
| MP4 stutter check (`checkMp4`) | Bundled service | **Skipped** (no warning badge) | Page-side probe if needed | — |
| Program reminders | Activity Manager + toast/alert | **In-app only** (`scanReminders` while running) | `tizen.alarm` + app control | TZ-803 |
| Developer-mode reminder alert | Bundled service `createAlert` | n/a | n/a | — |
| Magic Remote pointer | Cursor keys, hover | n/a (USB mouse still works) | n/a | TZ-306 |
| Screen saver during playback | System | `webapis.appcommon` | Same | TZ-304 |
| Diagnostics (`tv.sh diag`) | ares-inspect + CDP | `scripts/tizen.sh` + CDP | Same | TZ-501 |

## Capability gating in the MVP

`settings.ts` doesn't check the platform today. It shows
`settings.setupUnavailable` when the service has no port. Under
[D-007](decisions.md#d-007), the MVP hides these blocks entirely when the
capability is false, rather than showing a dead "unavailable" row on every
launch:

- `capabilities.bundledService === false` hides the LAN setup QR / URL /
  pairing code and the uploaded-playlists list.
- `capabilities.nativeMediaService === false && capabilities.bundledService === false`
  hides the HTTP header mode control. It reappears when AVPlay lands, as
  an on/off "send headers through the TV player" control.

Use the `ui-copy` skill for any new or changed string, and keep focus
navigation intact when a block disappears (no orphaned `data-key`).

## CORS

M3U, XMLTV, and Xtream loading (`src/utils/fetch-helper.ts`) use plain
cross-origin `fetch()`. That works on webOS because its WebView doesn't
enforce CORS for packaged apps. It is **the MVP's biggest unknown** on
Tizen, and spike `TZ-003` answers it first:

1. Package a test app with `<access origin="*" subdomains="true"/>`.
2. `fetch` a playlist from a test server that sends **no**
   `Access-Control-Allow-Origin`, and read the body.
3. Repeat with `XMLHttpRequest`, and with a request hls.js would make.

Outcomes:

- **Readable:** nothing to build. Record it in
  [device-notes.md](device-notes.md).
- **Blocked:** the MVP needs a way around CORS before anything else. The
  options, in order of preference, are a `config.xml` setting that relaxes
  web security, if one exists **(verify)**; a Tizen service app acting as a
  local proxy (same research as TZ-801/802); or documenting that providers
  must send CORS headers. Log a decision in [decisions.md](decisions.md).

**Emulator result (2026-11-30):** cross-origin reads of a playlist and of
HLS, TS, and DASH segments without CORS headers all worked. See
[device-notes.md](device-notes.md#tz-003--tz-402--cors-and-mse-playback--2026-11-30--c-emulator).
Repeat on a real TV before treating it as settled.

## Header channels

After the MVP, the header chain in `PlayerPipeline.planChain()` becomes,
on Tizen:

| Needs | Step order |
|---|---|
| Nothing | `avplay` → `video` (MSE) |
| User-Agent and/or Cookie | `avplay` (with streaming properties) → `video` |
| Referer / Origin / Authorization | `video` (MSE, if the runtime sends them) → proxy (only if TZ-802 delivers) |

Update [docs/http-header-playback.md](../http-header-playback.md) with a
Tizen section when TZ-706 lands.

## LAN setup and uploads replacement (TZ-801, research)

The webOS feature relies on a Node.js service that serves HTTP on the LAN.
On Tizen, options to evaluate, each recorded with its outcome:

1. **Tizen web service application**, packaged with the app. Check
   whether Samsung TVs allow third-party service apps with a network
   server, and under what privilege level.
2. **Phone pushes nothing; the TV pulls.** The TV shows a QR code with a
   short code. The phone enters the playlist URL on a page the user
   controls, and the TV polls for it. This needs a hosted relay, which
   contradicts the app's no-server design. Decide only with the user.
3. **Manual entry only.** Keep today's on-TV forms (already in Settings)
   and accept that phone setup is webOS-only.

## Revision log

- 2026-11-28 · C · created
