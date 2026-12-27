# Tizen device notes

Facts measured on a real Samsung TV. Every entry is signed and dated.
When a note confirms or corrects a **(verify)** item elsewhere, update that
doc too and say so here.

Use synthetic identifiers. Never record a DUID, serial number, IP address,
account, or certificate detail. The model year and Tizen version are
enough.

## Test TV

| Field | Value | By |
|---|---|---|
| Model year | 2024 (a Q-series 4K model) | C |
| Tizen version | 9.0 | C |
| `navigator.userAgent` (Chromium version) | `... Tizen 9.0 ... 120.0.6099.5/9.0 TV Safari/537.36`, so Chromium 120 | C |
| Panel resolution / app viewport | 1920x1080, devicePixelRatio 1 | C |
| Remote model (pointer or not) | not checked yet | |
| CPU / memory as the page sees it | 4 cores, `deviceMemory` 1, JS heap limit about 347 MB, armv7 | C |

## Spike results

Add one section per spike, headed with its task ID:

```markdown
### TZ-003 · CORS · YYYY-MM-DD · X

- Setup: …
- Result: …
- Consequence for the plan: … (docs updated: …)
```

### TZ-001 / TZ-005 / TZ-007 · Real TV · 2026-11-30 · C

- Remote debugging works on the TV: `sdb connect <tv>`, then
  `sdb -s <tv> shell 0 debug <app id>` prints `port: N`, and
  `sdb -s <tv> forward tcp:9333 tcp:N` exposes the inspector at
  `http://localhost:9333/json` (a normal CDP page target, title and
  `file:///index.html`). Runtime evaluation, console capture, synthetic
  keys (`Input.dispatchKeyEvent` with `windowsVirtualKeyCode`), and
  `Page.captureScreenshot` all work. Screenshots show the UI but **not the
  video plane** (a playing video is white). The emulator never returned a
  port; the TV does.
- The app installs and launches with a Samsung developer certificate
  profile. The Xtream account loaded 9,344 live channels (an 82 MB list,
  about 19 s) and 39,188 EPG programmes with no CORS problem.
- `MediaSource.isTypeSupported`: true for H.264, HEVC (`hvc1` and `hev1`),
  AV1, VP9 (mp4 and webm), AAC, AC-3, E-AC-3, Opus (mp4 and webm), and
  MP3; false only for `video/mp2t`. `canPlayType` for HLS is `maybe`.
  `navigator.requestMediaKeySystemAccess` and `webapis.avplay` exist.
- HLS through hls.js plays. A 1.5 MB-per-4 s test stream starved on the
  Wi-Fi link to the PC (5 to 15 s per segment); the same pattern at 700
  kbps played steadily with a growing buffer, so that was the test
  network, not the app.
- Movies and series play as a direct `video.src` (1920x800 and
  1920x1080 files), seek with Left/Right, and pause, play, and play-pause
  keys (19, 415, 10252) behave. Back (10009) opens the menu, and the
  Yellow key (405) opens the player menu.
- Playback speed: at 2x the position advanced 2.0x of wall time.
  **The user reported the audio stops at 2x**; `webkitAudioDecodedByteCount`
  stays 0 on this TV, so the audio check needs a listener (open question,
  which rates lose audio).
- Series: the detail page lists seasons and episodes, an episode plays at
  1920x1080, resume continues from the saved position, and a seek near the
  end moves on to the next episode by itself (the duration changed from
  2,611 s to 2,574 s). Menu search for a title returned ranked movies.
- Pressing OK on the player menu's "Settings" row opens the app Settings
  view and stops playback.
- The log line for direct playback said "desktop direct VOD" on Tizen;
  it now says "direct VOD".

### Install · Real TV (2022, Tizen 6.5) · 2026-12-18 · C

- `sdb capability`: `platform_version:6.5`, `cpu_arch:armv7`.
- With `required_version="7.0"` the install fails with
  `install failed[118, -4] … Load archive info fail`; with `6.5` it gets
  past that check (D-003 lowered the floor).
- A distributor certificate that does not list the TV's DUID fails with
  `install failed[118, -12] … Invalid format of certificate in signature`.

## Emulator (not a TV)

Measured on the SDK's TV emulator, so it never replaces a TV result.

- 2026-11-30 · C · `sdb capability`: `profile_name:tv`,
  `platform_version:10.0`, `cpu_arch:x86_64`, `secure_protocol:enabled`.
  Install of a test-signed `.wgt` fails with `Invalid certificate chain`;
  see [build-and-packaging.md](build-and-packaging.md#sdk-cli).

### TZ-002 · Sideload · 2026-11-30 · C (emulator)

Working commands on the TV emulator with a Samsung certificate profile
(`tz` is `~/.tizen-extension-platform/server/sdktools/data/tools/tizen-core/tz`):

```bash
tz emul launch -n T-samsung-10.0-x86_64    # then wait for `sdb devices`
cd dist-tizen && tz pack                   # signs with the active profile
tz install -p Debug/dist-tizen.wgt
tz run -p LennyIptv1                       # the PACKAGE id, not the app id
```

- Result: the hello app and the real `dist-tizen` build both install and
  launch. The IPTV app boots to Settings (no sources yet), with the LAN
  setup block hidden.
- `tz run -p` takes the package ID. `<package>.<name>` fails.
- `tz run -d` and `sdb shell 0 debug <app id>` returned no inspector port
  on the emulator (the latter hangs), so TZ-007 is still open.
- A screenshot of the emulator window works with `spectacle -b -n -f -o`
  on KDE Wayland.
- Still to confirm on a real TV: install with the TV's DUID certificate.

### TZ-003 / TZ-402 · CORS and MSE playback · 2026-11-30 · C (emulator)

- Setup: `build-tizen.sh --install --seed-playlist <url>` (a dev aid that
  seeds one playlist in the packaged copy), a host server from
  `python3 -m http.server` (no `Access-Control-Allow-Origin`) reached at
  `http://10.0.2.2:8000`, and `ffmpeg` test patterns: HLS, MPEG-TS, DASH.
- Result: the M3U and every HLS, TS, and DASH segment loaded cross-origin
  with no CORS header. HLS plays through hls.js, TS through mpegts.js,
  and DASH through Shaka (a running test pattern on screen each time).
- Driving the emulator without CDP: `ydotool` (needs `ydotoold` and
  `YDOTOOL_SOCKET`) sends keys. Alt+Tab raises the emulator window, then
  Down (108), Enter (28), and Esc (1) navigate. Screenshots with `spectacle`.
- Consequence: no CORS workaround is needed on the emulator. A real TV may
  differ, so TZ-003 still needs one run there (docs updated:
  features-and-services.md).

### Real provider, VOD, speed, and aspect · 2026-11-30 · C (emulator)

- A real Xtream account (seeded through the environment, see
  build-and-packaging.md) loads its Movies catalog with posters, and a
  movie detail page opens.
- A movie (H.264, AAC, 720p, 24 fps) plays from the provider on the
  emulator, seeks with Left/Right, and shows the OSD with codec pills.
- Playback speed: the player menu offers 0.5x to 2x for this VOD. At 2x
  the position advanced 48 s in 25 s of wall time (about 1.9x), so
  `playbackRate` works under MSE on the emulator (TZ-406).
- Aspect: the menu offers Auto, 16:9, 4:3, and Zoom. The picture change
  was not confirmed (the keyboard driving lost focus), so TZ-405 is open.
- Driving the emulator by key worked only while its window had focus;
  see the `tizen-device` skill for why that is risky.

### Live, formats, lifecycle, and headers · 2026-12-01 · C

Real TV, driven over CDP, with the build from this date.

- **Live from a real Xtream provider (MPEG-TS through mpegts.js).** 12 of
  12 channels zapped in a row played: H.264 at 480p, 720p, and 1080p, and
  HEVC (`hvc1`), each at about 2.6 s to the first frame, with 12 to 20 s of
  buffer and no dropped frames. `getVideoPlaybackQuality().totalVideoFrames`
  stays 0, so frame counts are not available. The channel-number keys jump
  to a channel. A 14 minute soak showed no stall, a steady 25 MB JS heap,
  and a back buffer the browser trims to about 75 s by itself.
  mpegts.js logs a "Large audio timestamp gap" warning once, which the
  library fills with silence.
- **Guide.** A 41 program grid for a live channel opens from the player's
  red key. The Xtream source had its guide off in Settings, which is not a
  bug; with it on, the cached guide loads at boot.
- **Aspect ratio (TZ-405).** On a live channel 4:3 draws a centered
  1440x1080 box (`object-fit: fill`), Zoom uses `object-fit: cover`, and
  Auto restores `contain`. 16:9 matches Auto on a 16:9 picture.
- **Other formats from a host server.** HLS live (hls.js, 720p, two audio
  renditions) plays; the audio menu lists both, picking the second applies
  and is remembered on return. A static TS file and a DASH manifest
  (Shaka) play. A non-fatal `bufferStalledError` shows once at the start of
  an HLS live stream and hls.js recovers.
- **Headers (TZ-408).** A channel with `http-user-agent` and
  `http-referrer` plays, but the TV's Chromium refuses the header
  ("Refused to set unsafe header \"User-Agent\"") and the server sees the
  TV's own User-Agent and no Referer. mpegts.js sends neither. A server
  that requires the agent answers 403, and the player retries three times,
  marks the channel unavailable, and advances, so it fails cleanly.
- **Movies on the TV.** A 3848x2080 title plays through `video.src`, resumes
  at its saved position, and seeks with Right. Pause (19), Play (415), and
  Play-Pause (10252) work. Rewind (412) and Fast-forward (417) only act on a
  live DVR window, as on webOS. A sidecar subtitle (47 cues) renders at
  the bottom of the picture.
- **Lifecycle (TZ-303).** Sending another app to the foreground fires
  `visibilitychange` hidden with the video already paused by the TV, then
  visible on return. A movie resumes in place. A live MSE stream did **not**
  stop: mpegts.js kept buffering (60 s) and playback resumed about 50 s
  behind live after 46 s in the background. Fixed: `suspend()` now treats
  an unpaused-by-user MSE live stream as playing, so `resume()` reloads
  it; after the fix the position restarts near 0 with 18 s of buffer.
- Installing a new build over the old one wipes the app's `localStorage`
  and IndexedDB (accounts, favorites, resume points); back them up first.

## Revision log

- 2026-11-28 · C · created (empty)
- 2026-11-30 · C · emulator section
- 2026-11-30 · C · TZ-002 emulator commands
- 2026-11-30 · C · CORS and MSE playback on the emulator
- 2026-11-30 · C · real provider, VOD, speed, and aspect on the emulator
- 2026-11-30 · C · real TV facts, remote debugging, MSE table, VOD checks, and the 2x audio report
- 2026-12-01 · C · live, formats, aspect, headers, and lifecycle results on the TV
