# AVPlay API notes

Working notes on Samsung's `webapis.avplay` for the AVPlay engine
([playback-avplay.md](playback-avplay.md)). The official reference is
<https://developer.samsung.com/smarttv/develop/api-references/samsung-product-api-references/avplay-api.html>.
Read it for exact signatures. This page records how the app uses AVPlay
and what to watch out for. Everything is **(verify)** until spike `TZ-006`
and the phase-7 device checks confirm it. Record confirmations in
[device-notes.md](device-notes.md).

## Setup

- Load `$WEBAPIS/webapis/webapis.js` (Tizen `index.html`).
- Put `<object id="avplay" type="application/avplayer"></object>` in the
  DOM before calling `open()`. Its CSS box doesn't decide where the video
  shows; `setDisplayRect` does.
- `webapis.avplay` is a singleton: one stream at a time.

## State machine

```text
NONE --open()--> IDLE --prepareAsync()--> READY --play()--> PLAYING
                  ^                          ^                 | pause()
                  |                          |                 v
                  +------- stop() -----------+------------- PAUSED
any --close()--> NONE
```

- `getState()` returns `'NONE' | 'IDLE' | 'READY' | 'PLAYING' | 'PAUSED'`.
- Most setters are valid only in specific states. Configure in **IDLE**
  (after `open`, before `prepareAsync`): `setListener`, `setDisplayRect`,
  `setStreamingProperty`, `setDrm`, `setBufferingParam`,
  `setTimeoutForBuffering`.
- A call in the wrong state throws `InvalidStateError`. Wrap every call
  and turn a throw into a fallback, never an uncaught error.

## Calls the engine uses

| Call | When | Notes |
|---|---|---|
| `open(url)` | Start | Goes to IDLE |
| `setListener(listener)` | IDLE | See the events below |
| `setDisplayRect(x, y, w, h)` | IDLE and any time the layout changes | 1920×1080 canvas coordinates |
| `setDisplayMethod(mode)` | After open | `PLAYER_DISPLAY_MODE_LETTER_BOX` / `FULL_SCREEN` / `AUTO_ASPECT_RATIO` |
| `setStreamingProperty(name, value)` | IDLE | `USER_AGENT`, `COOKIE`, `ADAPTIVE_INFO` (start bitrate, limits), `SET_MODE_4K`, `PREBUFFER_MODE` |
| `getStreamingProperty(name)` | READY+ | `IS_LIVE`, `AVAILABLE_BITRATE`, `CURRENT_BANDWIDTH` |
| `setDrm(type, operation, json)` | IDLE | `PLAYREADY` + `SetProperties`. Widevine names to verify. |
| `setBufferingParam(...)` / `setTimeoutForBuffering(s)` | IDLE | Start-up buffer and timeout |
| `prepareAsync(ok, err)` | IDLE → READY | Async. `err` gets the error. Prefer it over the blocking `prepare()`. |
| `play()` / `pause()` | READY/PAUSED ↔ PLAYING | |
| `seekTo(ms, ok, err)` | READY / PLAYING / PAUSED | Async. Queue a second seek until the first settles. |
| `jumpForward(ms)` / `jumpBackward(ms)` | PLAYING | Optional for the OSD skip |
| `setSpeed(n)` | PLAYING | Limited integer speeds. Check VOD only. |
| `getDuration()` / `getCurrentTime()` | READY+ | Milliseconds |
| `getTotalTrackInfo()` | READY+ | `[{ index, type: 'VIDEO'/'AUDIO'/'TEXT', extra_info: '<json>' }]` |
| `setSelectTrack(type, index)` | READY+ | `'AUDIO'` / `'TEXT'` |
| `getCurrentStreamInfo()` | READY+ | The selected tracks, with `extra_info` (codec, language, channels, resolution) |
| `setSilentSubtitle(bool)` | READY+ | Turns subtitle callbacks off and on |
| `setExternalSubtitlePath(path)` | IDLE | Local file path only |
| `suspend()` / `restore(url?, resumeMs?, prepare?)` | Hide / show | See below |
| `stop()` / `close()` | Teardown | Always `close()` before a new `open()` |

## Listener events

| AVPlay callback | Emitted as | Notes |
|---|---|---|
| `onbufferingstart()` | `waiting` | |
| `onbufferingprogress(percent)` | `progress` | |
| `onbufferingcomplete()` | `canplay`, then `playing` if playing | |
| `oncurrentplaytime(ms)` | `timeupdate` | Updates `clockTime()` and `currentTime` |
| `onstreamcompleted()` | `ended` | |
| `onevent(type, data)` | Depends on the type | Resolution changes → `resize`. Log other types at debug. |
| `onerror(type)` | `error` + fallback decision | String types such as `PLAYER_ERROR_CONNECTION_FAILED` |
| `onsubtitlechange(duration, text, type, attrs)` | App subtitle overlay | Text only; AVPlay doesn't draw it |
| `ondrmevent(drmType, data)` | DRM state / error | |

At start: `loadstart` on `open`, `durationchange` + `loadedmetadata` +
`loadeddata` + `canplay` when `prepareAsync` succeeds, and `play` +
`playing` on `play()`.

## Lifecycle

- `visibilitychange` → hidden: `suspend()`. Visible: `restore()`.
- If `restore()` throws or the state is wrong afterwards, `close()` and
  start again at the saved position.
- On app exit: `stop()` + `close()`.

## Gotchas to confirm

- The page must be transparent over the video plane, or the video is
  invisible behind an opaque background.
- `setDisplayRect` must be set again after leaving and re-entering full
  screen.
- `getDuration()` for live HLS may be 0 or a huge number. Use `IS_LIVE`.
- HTTPS with an untrusted certificate fails without a clear error.
- The `TEXT` tracks of some HLS manifests duplicate the renditions the
  app already parses. Pick one source (prefer the app's manifest parse
  for labels).
- `extra_info` is a JSON **string**. Parse it defensively.
- Calls throw synchronously on bad state. Guard every call.

## Device checklist

A phase-7 TV task is done only when its rows pass on the TV and are logged:

- [ ] HLS live 1080p plays, with the web UI and OSD visible over the video.
- [ ] MPEG-TS live plays, and its audio tracks list and switch.
- [ ] DASH clear plays, and its audio and text tracks switch.
- [ ] VOD MP4 and MKV seek forward and back, with resume position kept.
- [ ] Catch-up seek (URL reload) and DVR seek within the window.
- [ ] In-stream subtitles render in the app overlay, and offset applies.
- [ ] A `User-Agent` header channel plays.
- [ ] PlayReady test stream plays (if a test stream exists).
- [ ] 4K HDR source plays, and stream info shows the range.
- [ ] Home → back to the app restores playback.
- [ ] An AVPlay failure falls back to MSE, and the next attempt goes
  straight to the winner.
- [ ] No two focus rings, no blank video behind opaque layers.

## Revision log

- 2026-11-28 · C · created
