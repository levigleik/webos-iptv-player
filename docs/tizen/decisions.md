# Tizen port decisions

Each entry records one decision, why it was made, and who wrote it.
To change a decision, add a new entry that supersedes the old one and
mark the old one `Superseded by D-nnn`. Don't rewrite history.

## D-001

**Same repository, a second platform. Not a fork.** · 2026-11-28 · C

The Tizen app lives in this repository, behind a platform layer
(`src/platform/`, see [architecture.md](architecture.md)) and its own
build output (`dist-tizen/`, a `.wgt`).

Why: about 75k lines of app TypeScript are platform-neutral (UI, focus
navigation, parsers, Xtream, EPG, search, storage, i18n). The webOS
coupling is concentrated in Luna calls, the bundled service, a handful of
`isWebOS()` branches in the player, key codes, and app lifecycle. A fork
would mean fixing every shared bug twice.

## D-002

**MSE for the MVP, AVPlay afterwards.** · 2026-11-28 · C

The MVP plays everything through the page's MSE engines: hls.js for
HLS, mpegts.js for MPEG-TS/FLV, and Shaka for DASH and DRM. They already
run in the desktop preview through `PlayerPipeline` and the `MseEngine`
adapters. After the MVP ships, a native Samsung AVPlay engine
(`webapis.avplay`) is added and becomes Tizen's default, with MSE kept
as its fallback.

Why MSE first: the code exists and is tested, so the MVP's playback work
is mostly packaging and routing. Why AVPlay after: AVPlay is Samsung's
hardware pipeline, comparable to the native `<video>`/UMS path on webOS. It
is the route to 4K HDR / Dolby Vision, native track switching,
User-Agent and Cookie headers, PlayReady, and lower memory use on large
live streams. See [playback-mse.md](playback-mse.md) and
[playback-avplay.md](playback-avplay.md).

## D-003

**Minimum target is Tizen 6.5 (2022, Chromium 85).** · 2026-12-18 · C

Lowered from Tizen 7.0 (Chromium 94, 2026-11-28): a 2022 TV on Tizen 6.5
refused the package for its `required_version`.

The user's TV is a 2023 or 2024 model. Supporting Tizen 4–6 would add
another legacy-engine matrix for no current user. The floor can be lowered
later with a new entry, once a TV is available to test on.

## D-004

**The Tizen bundle targets `chrome85`. Shared code stays gated at Chromium 53.**
· 2026-11-28 · C

The shared `src/` code also ships to webOS 4 (Chromium 53), so its lint
and compat gates don't change. Only files under `src/platform/tizen/`
(and the AVPlay engine) may use APIs newer than Chromium 53, through an
ESLint override with a `chrome 85` browserslist. The Tizen bundle itself
is emitted with the esbuild target `chrome85` (`chrome94` until
2026-12-18, see D-003).

## D-005

**Distribution: personal sideload plus TizenBrew. No Samsung Store.**
· 2026-11-28 · C

Sideloading needs a Samsung certificate that lists each TV's DUID, so a
pre-signed `.wgt` won't install on someone else's TV. Releases publish an
unsigned (or author-only signed) `.wgt` and instructions to sign it with
your own certificate, plus a TizenBrew package. See
[build-and-packaging.md](build-and-packaging.md).

## D-006

**Planning docs are in English, signed C / G / O / D.** · 2026-11-28 · C

This follows AGENTS.md (American English in docs). Signatures name the
AI that did the work: C Claude, G Gemini, O OpenAI, D DeepSeek.

## D-007

**The MVP hides features that need the webOS bundled service.**
· 2026-11-28 · C

The bundled Node.js service provides LAN setup and uploads, the header
proxy, the manifest fetch, the per-app aspect ratio, the MP4 check, and
developer-mode reminder alerts. None of it exists on Tizen. The MVP gates
its Settings entries by platform capability instead of showing
"unavailable". Replacements are post-MVP research; see
[features-and-services.md](features-and-services.md).

## Revision log

- 2026-11-28 · C · created with D-001 to D-007
