# Tizen port task board
> **Port notes.** Written while the repository still had an LG webOS target.
> "webOS" here means the original project this app was ported from; that
> target and its code are gone. Commands and paths in [README.md](../../README.md)
> and [AGENTS.md](../../AGENTS.md) are current; this page may describe the plan
> as it was.

- **Status:** `todo`, `wip:X YYYY-MM-DD`, `done:X`, or `blocked`, where
  `X` is C (Claude), G (Gemini), O (OpenAI), D (DeepSeek), or a human's
  initials. Status lives **only** in the phase tables. The detail
  sections below them never repeat it.
- **TV:** ✓ means the task needs a Samsung TV in Developer Mode.
- **Deps:** tasks that must be `done` first.
- Every task also has to pass the repo's "Done" gates (typecheck, lint,
  scoped tests) and leave the webOS build unaffected.

The MVP is phases 0–6. Phase 7 (AVPlay) and phase 8 come after the MVP
release (`TZ-603`).

## Phase 0 – Device spikes

Throwaway experiments on the TV that turn **(verify)** items into facts.
They produce notes in [device-notes.md](device-notes.md) and doc fixes,
not product code. Run `TZ-002` first, then `TZ-003`, which can block the
MVP.

| ID | Task | Status | Deps | TV |
|---|---|---|---|---|
| TZ-001 | Record the test TV's facts | done:C | — | ✓ |
| TZ-002 | Sideload a hello-world `.wgt` | done:C | — | ✓ |
| TZ-003 | CORS behavior of a packaged app | done:C | TZ-002 | ✓ |
| TZ-004 | Remote key names and codes | todo | TZ-002 | ✓ |
| TZ-005 | MSE capability and engine playback | todo | TZ-002 | ✓ |
| TZ-006 | AVPlay with the web UI on top | todo | TZ-002 | ✓ |
| TZ-007 | Remote debugging over CDP | done:C | TZ-002 | ✓ |
| TZ-008 | Lifecycle: Home, relaunch, exit | todo | TZ-002 | ✓ |

**TZ-001 · Record the test TV's facts.** Fill the "Test TV" table in
[device-notes.md](device-notes.md): model year, Tizen version, UA and
Chromium version, viewport, remote type. Acceptance: the table is filled,
and [platform-reference.md](platform-reference.md#versions-and-engines) is
corrected if it was wrong.

**TZ-002 · Sideload a hello-world `.wgt`.** Developer Mode, `sdb connect`,
the Samsung certificate profile with the DUID, a minimal `config.xml` + `index.html`,
`tizen package`, install, run, and cold restart. Acceptance: the exact
working commands are in [device-notes.md](device-notes.md), and
[build-and-packaging.md](build-and-packaging.md#certificates) is corrected
where it differs.

**TZ-003 · CORS behavior of a packaged app.** Follow the procedure in
[features-and-services.md](features-and-services.md#cors). Acceptance:
the outcome is recorded. If cross-origin reads are blocked, a decision
entry and the follow-up tasks are added before phase 4 starts.

**TZ-004 · Remote key names and codes.** Log `getSupportedKeys()` and the
`keyCode` of every key after `registerKeyBatch`, including whether one bad
name fails the batch. Acceptance: the key table in
[platform-reference.md](platform-reference.md#remote-key-codes) holds
measured values.

**TZ-005 · MSE capability and engine playback.** `MediaSource.isTypeSupported`
for H.264/HEVC/AV1/AAC/AC-3/E-AC-3, then hls.js, mpegts.js, and Shaka
playing synthetic test streams (HLS, TS, DASH) from a local server.
Acceptance: a capability table and pass/fail per engine in
[device-notes.md](device-notes.md).

**TZ-006 · AVPlay with the web UI on top.** Play an HLS test stream
through `webapis.avplay` with a transparent page and an opaque panel
over part of it. Try `setDisplayRect` for full screen and a small rect.
Acceptance: notes that confirm or correct [avplay-api.md](avplay-api.md),
including whether CDP screenshots capture the video plane.

**TZ-007 · Remote debugging over CDP.** `sdb shell 0 debug <app id>`, port
forwarding, connect a CDP client, read console output, evaluate JS.
Acceptance: the exact commands are recorded. The
[tooling doc](tooling-and-testing.md#device-scripts-scriptstizensh) is
corrected.

**TZ-008 · Lifecycle: Home, relaunch, exit.** `visibilitychange` on Home
and return. Launch the app while it is running, with app control data,
and see how the data arrives. `application.exit()`.
`background-support="disable"` effects. Acceptance: findings recorded, and
[input-and-lifecycle.md](input-and-lifecycle.md) corrected.

## Phase 1 – Platform layer

Refactors in the shared code with **no webOS behavior change**. The
existing webOS tests are the proof. No TV is needed. Design:
[architecture.md](architecture.md).

| ID | Task | Status | Deps | TV |
|---|---|---|---|---|
| TZ-101 | `__PLATFORM__` define and `@platform/impl` alias | done:C | — | |
| TZ-102 | `src/platform/types.ts` and the webOS implementation skeleton | done:C | TZ-101 | |
| TZ-103 | Move app lifecycle and the bundled-service calls behind the platform | done:C | TZ-102 | |
| TZ-104 | `isBackKey()` and cursor keys through `platform.keys` | done:C | TZ-102 | |
| TZ-105 | Reminders behind `platform.reminders` | done:C | TZ-102 | |
| TZ-106 | Gate the Settings service blocks by capability | done:C | TZ-102 | |
| TZ-107 | Player paths by capability instead of `isWebOS()` | done:C | TZ-102 | |
| TZ-108 | `logEnvironment()` through `platform.system.describe()` | done:C | TZ-102 | |

**TZ-101 · Define and alias.** Add `--platform` to `esbuild.config.mjs`,
`__PLATFORM__` to the defines in `esbuild.config.mjs`, `vitest.config.ts`,
and `src/globals.d.ts`, plus the `@platform/impl` alias in esbuild, vitest,
and `tsconfig.json` `paths`. Acceptance: the webOS build output is
byte-identical apart from the new module wrapper, and every gate passes.

**TZ-102 · Types and webOS skeleton.** `src/platform/types.ts`,
`src/platform/index.ts`, `src/platform/webos/index.ts` with the
capabilities set to webOS values. Acceptance: unit test of the webOS
capability values.

**TZ-103 · Lifecycle and service.** Move `coldLaunchParams`, the
`webOSRelaunch` listener, `exitApp`'s `window.close`, and
`start/stop/finishBundledServiceInit` from `src/app.ts` into
`src/platform/webos/lifecycle.ts` and `service.ts`. `app.ts` skips service
work when `!capabilities.bundledService`. Acceptance: existing app and
startup tests pass. A new test proves no service call happens with the
capability off.

**TZ-104 · Back and cursor keys.** Add an `isBackKey(e)` helper and
replace `e.keyCode === CONFIG.KEYS.BACK` in `channel-list-editor.ts`,
`sidebar.ts`, `epg-grid.ts`, `catalog-view.ts`, `settings.ts`, and
`key-handler.ts` (including `INPUT_PASSTHROUGH_KEYS`). Cursor 1536/1537
goes through `platform.keys`. Acceptance: existing key tests pass. A test
shows a second platform's Back code routes to `back`.

**TZ-105 · Reminders.** Move the Activity Manager calls from
`src/services/reminder-service.ts` into `src/platform/webos/reminders.ts`.
`ReminderService` calls `platform.reminders`, and the `scanReminders()`
in-app path stays. Acceptance: the reminder-service tests pass unchanged
or are moved.

**TZ-106 · Settings gating.** Hide the LAN setup block, the uploads list,
and the HTTP header mode control per
[features-and-services.md](features-and-services.md#capability-gating-in-the-mvp).
Acceptance: a settings test with the capabilities off shows none of the
blocks and leaves no broken focus path. webOS rendering is unchanged.

**TZ-107 · Player capabilities.** Replace every `isWebOS()` in
`player-pipeline.ts`, `player.ts`, `player-tracks.ts`,
`player-presentation.ts`, and `playback-rate.ts` with the matching
capability (table in [architecture.md](architecture.md#webos-coupling-points-to-move)).
Acceptance: `player-pipeline-webos.test.ts`, `player.test.ts`, and the
track tests pass. A pipeline test with `nativeStreaming=false` takes the
MSE branch.

**TZ-108 · Environment logging.** `logEnvironment()` reads
`platform.system.describe()`. Acceptance: the logger test covers both
platforms. No DUID or serial is logged.

## Phase 2 – Build and packaging

Design: [build-and-packaging.md](build-and-packaging.md).

| ID | Task | Status | Deps | TV |
|---|---|---|---|---|
| TZ-201 | `tizen/config.xml` template, IDs, version sync | done:C | TZ-101 | |
| TZ-202 | Tizen esbuild output in `dist-tizen/` | done:C | TZ-101, TZ-201 | |
| TZ-203 | `build-tizen.sh [--install]` | done:C | TZ-202, TZ-002 | ✓ |
| TZ-204 | Per-target compat and lint gates | done:C | TZ-202 | |
| TZ-205 | Tizen icons and assets | done:C | TZ-201 | |
| TZ-206 | npm scripts and AGENTS.md commands | done:C | TZ-203 | |

**TZ-201 · config.xml.** Choose the package ID (10 alphanumerics) and
the application ID. Write `tizen/config.xml` with the privileges from
[platform-reference.md](platform-reference.md#configxml-privileges). The
build writes the version from `package.json` into the copy in `dist-tizen/`. Acceptance: a unit
test of the version-sync function. The template is never rewritten.

**TZ-202 · Tizen bundle.** `--platform=tizen` emits `dist-tizen/` per the
[output layout](build-and-packaging.md#output-layout): chrome94, MSE libs
in production, the `$WEBAPIS` script, no `appinfo.json`, no service.
Acceptance: `node esbuild.config.mjs --platform=tizen` succeeds, and
`dist/` (webOS) is unchanged.

**TZ-203 · Packaging script.** `build-tizen.sh` signs with
`$TIZEN_PROFILE`, installs, and cold-restarts. Acceptance: on the TV the
app boots to its first screen (empty state) after `--install`.

**TZ-204 · Gates.** An ESLint override for `src/platform/tizen/**` and
`src/components/avplay/**` (browserslist `chrome 94`, `tizen`/`webapis`
globals) and `src/platform/tizen/tizen.d.ts`. The compat gate for the
Tizen bundle runs at `minChrome 94`, or is skipped with a reason.
Acceptance: `npm run lint` passes. A modern API in shared code still
fails lint.

**TZ-205 · Icons.** Check Samsung's current icon requirements and add
`assets/tizen/`. Acceptance: the icon shows in the TV's app list.

**TZ-206 · Scripts.** Add `build:tizen`, `preview:tizen`, and
`package:tizen`, and list them in AGENTS.md. Acceptance: the scripts run.

## Phase 3 – Input and lifecycle

Design: [input-and-lifecycle.md](input-and-lifecycle.md).

| ID | Task | Status | Deps | TV |
|---|---|---|---|---|
| TZ-301 | Tizen `platform.keys` with key registration | done:C | TZ-104, TZ-004 | ✓ |
| TZ-302 | Exit through `application.exit()` | todo | TZ-103 | ✓ |
| TZ-303 | Visibility, suspend, and resume on Tizen | done:C | TZ-103, TZ-008 | ✓ |
| TZ-304 | Screen saver off during playback | done:C | TZ-102 | ✓ |
| TZ-305 | Launch data through app control | done:C | TZ-103, TZ-008 | |
| TZ-306 | Keys-only remote audit | todo | TZ-301 | ✓ |

**TZ-301 · Keys.** `src/platform/tizen/keys.ts`: register the supported
keys at boot (batch with a per-key fallback), Back 10009, and the new
channel and play-pause codes mapped onto `Action`. Acceptance: unit tests
with `fake-tizen`. On the TV every key in the README's remote mapping
works.

**TZ-302 · Exit.** `platform.lifecycle.exit()` runs
`getCurrentApplication().exit()` after the existing data flush.
Acceptance: a unit test asserts the flush happens before exit. The double
Back at root closes the app on the TV.

**TZ-303 · Visibility.** Confirm the existing handlers on Tizen, and
reload or resume MSE playback on return if the TV dropped it. Acceptance:
Home and back during live playback resumes it, and parental lock
re-engages.

**TZ-304 · Screen saver.** `platform.system.setScreenSaverAllowed()`,
wired to the player's play, pause, and stop. Acceptance: unit test of the
transitions. No screen saver during 15 minutes of playback on the TV.

**TZ-305 · App control.** `coldLaunchParams()` and `onRelaunch()` convert
`appControl.data` into the shape `ReminderService.parseReminderChannelKey()`
accepts. Acceptance: unit tests with a fake app control.

**TZ-306 · No-pointer audit.** Every screen and overlay can be reached
and dismissed by keys only. Acceptance: a walk through every view on the
TV, with findings fixed or filed as tasks.

## Phase 4 – MVP playback through MSE

Design: [playback-mse.md](playback-mse.md). Starts only after `TZ-003`
is resolved.

| ID | Task | Status | Deps | TV |
|---|---|---|---|---|
| TZ-401 | Ship hls.js and mpegts.js in the Tizen build | todo | TZ-202 | |
| TZ-402 | Tizen route through the MSE branch | done:C | TZ-107, TZ-401, TZ-003 | ✓ |
| TZ-403 | Audio tracks under MSE (and TS limits) | done:C | TZ-402 | ✓ |
| TZ-404 | Subtitles and CEA-608 under MSE | todo | TZ-402 | ✓ |
| TZ-405 | CSS aspect emulation on Tizen | done:C | TZ-107 | ✓ |
| TZ-406 | Playback speed for VOD and catch-up | done:C | TZ-402 | ✓ |
| TZ-407 | DRM through Shaka EME, PlayReady check | todo | TZ-402 | ✓ |
| TZ-408 | Header channels under MSE | done:C | TZ-402, TZ-003 | ✓ |
| TZ-409 | Stall watchdog per engine | todo | TZ-402 | ✓ |
| TZ-410 | Buffer and memory tuning | todo | TZ-402 | ✓ |

**TZ-401 · Libraries.** Emit `js/mse-libs.js` (`__Hls`, `__mpegts`).
Decide whether it loads eagerly or lazily, and record the startup cost.
Acceptance: the Tizen bundle loads it, and webOS doesn't.

**TZ-402 · Route.** With `nativeStreaming=false`, live, catch-up, VOD, and
DASH all take the MSE branch. Acceptance: pipeline unit tests for the Tizen
capability set. On the TV, an HLS live, a TS live, and a DASH VOD play.

**TZ-403 · Audio tracks.** hls.js and Shaka switching work through
`MseEngine`. TS shows no track menu, which is a documented limit.
Acceptance: on the TV, a multi-audio HLS stream switches and remembers
the choice.

**TZ-404 · Subtitles.** The app renderers work under MSE. Decide whether
hls.js renders CEA-608 or the CC row hides. Acceptance: WebVTT, sidecar,
and ASS render on the TV, and the decision is logged in
[decisions.md](decisions.md).

**TZ-405 · Aspect.** `emulateAspect` is on for Tizen. Every aspect mode
works. Acceptance: on the TV each mode renders as in the desktop preview.

**TZ-406 · Speed.** Enable `playbackRate` for VOD and catch-up on Tizen
MSE in `getPlaybackRateState`. Acceptance: a unit test of the state
matrix. 1.5× plays on the TV.

**TZ-407 · DRM.** Widevine and ClearKey through Shaka. Try PlayReady
through EME. Acceptance: results recorded, and unsupported DRM shows the
existing unsupported error.

**TZ-408 · Headers.** Measure which headers hls.js `xhrSetup` and Shaka
filters actually send on Tizen, and document the MVP header support in
[playback-mse.md](playback-mse.md#header-channels). Acceptance: the doc
holds measured results. A channel that can't play fails with the
existing error, not a hang.

**TZ-409 · Watchdog.** Measure silent live freezes. Enable
`StallWatchdog` per engine if they occur. Acceptance: a two-hour live
session either needs no watchdog (recorded), or the watchdog recovers a
freeze, and a unit test covers the enable rule.

**TZ-410 · Buffers.** `backBufferLength`, `maxMaxBufferLength`, and
mpegts.js `autoCleanupSourceBuffer`. Acceptance: a two-hour live session
on the TV without `QuotaExceededError`, with memory recorded.

## Phase 5 – Tooling and tests

Design: [tooling-and-testing.md](tooling-and-testing.md).

| ID | Task | Status | Deps | TV |
|---|---|---|---|---|
| TZ-501 | `scripts/tizen.sh` and the CDP client port mode | todo | TZ-007 | ✓ |
| TZ-502 | `src/test/fake-tizen.ts` shared fakes | done:C | TZ-102 | |
| TZ-503 | Playwright `tizen-sim` project | done:C | TZ-202, TZ-502 | |
| TZ-504 | CI `package-tizen` job and Tizen typecheck | done:C | TZ-202 | |
| TZ-505 | `tizen-device` skill and AGENTS.md section | done:C | TZ-203, TZ-501 | |

**TZ-501 · Device script.** The subcommands in the
[tooling table](tooling-and-testing.md#device-scripts-scriptstizensh).
`cdp-client.mjs` gains `--host`/`--port`. Acceptance: `logs`, `eval`, and
`diag` work against the TV, and the webOS `tv.sh` is unchanged.

**TZ-502 · Fakes.** One helper for `tizen` and `webapis`, used by every
Tizen unit test. Acceptance: phase-3 tests use it.

**TZ-503 · E2E project.** The `tizen-sim` project with the first specs
listed in [tooling-and-testing.md](tooling-and-testing.md#e2e-playwright).
Acceptance: the specs pass, and the focus-ring audit is active.

**TZ-504 · CI.** Build `dist-tizen/` and upload an unsigned zip, attached
on tags. Typecheck with the Tizen alias. Acceptance: green CI on a branch.

**TZ-505 · Skill.** `.agents/skills/tizen-device/SKILL.md`, plus the AGENTS.md
skill table and a short Tizen section. Acceptance: the skill follows the
existing skill format.

## Phase 6 – MVP release

| ID | Task | Status | Deps | TV |
|---|---|---|---|---|
| TZ-601 | README "Install on a Samsung TV" section | done:C | TZ-203, TZ-504 | |
| TZ-602 | TizenBrew module | todo | TZ-203 | ✓ |
| TZ-603 | MVP acceptance pass on the TV | todo | phases 1–5, TZ-601 | ✓ |

**TZ-601 · README.** Sideload steps with the user's own certificate, the
supported Tizen versions, and the known MVP limits
([playback-mse.md](playback-mse.md#known-mvp-limits-documented-accepted)).
Use the `ui-copy` skill's terminology. Acceptance: someone following the
steps from a release zip gets the app running.

**TZ-602 · TizenBrew.** Build and document the module, and record what
differs when the app runs inside TizenBrew. Acceptance: the app installs
and runs through TizenBrew on the TV, and the notes are recorded.

**TZ-603 · MVP acceptance.** On the TV: add an M3U and an Xtream
account, browse Live, Guide, Movies, Series, and Search, play live,
catch-up, and VOD, switch audio and subtitles, use parental controls,
use Continue Watching, and exit and relaunch. Two hours of live playback.
Acceptance: every item passes or has a filed task. Then the user decides
on a release tag.

## Phase 7 – AVPlay engine

After the MVP. Design: [playback-avplay.md](playback-avplay.md). API:
[avplay-api.md](avplay-api.md). Each TV task closes with its rows of the
[device checklist](avplay-api.md#device-checklist).

| ID | Task | Status | Deps | TV |
|---|---|---|---|---|
| TZ-701 | Extract the emulated media element core and build `AvplayMediaElement` | todo | TZ-603, TZ-006 | |
| TZ-702 | Display plane, transparency, `setDisplayRect` | todo | TZ-701 | ✓ |
| TZ-703 | Pipeline `avplay` step, MSE fallback, dev setting | todo | TZ-701 | ✓ |
| TZ-704 | `AvplayEngine` track adapter | todo | TZ-703 | ✓ |
| TZ-705 | In-stream subtitles and the subtitle clock | todo | TZ-703 | ✓ |
| TZ-706 | User-Agent and Cookie through streaming properties | todo | TZ-703 | ✓ |
| TZ-707 | DRM through `setDrm` | todo | TZ-703 | ✓ |
| TZ-708 | 4K / HDR and stream info | todo | TZ-704 | ✓ |
| TZ-709 | Suspend and restore | todo | TZ-703, TZ-303 | ✓ |
| TZ-710 | Aspect through `setDisplayMethod` | todo | TZ-702 | ✓ |
| TZ-711 | Seek, DVR, and catch-up | todo | TZ-703 | ✓ |
| TZ-712 | Error mapping and diag events | todo | TZ-703 | |
| TZ-713 | Make AVPlay the Tizen default, update the docs | todo | TZ-702 – TZ-712 | ✓ |

**TZ-701 · Element.** Move the generic override and re-dispatch code out
of `luna-media-element.ts` into `emulated-media-element.ts`. Build
`src/components/avplay/avplay-media-element.ts` on it, with the fake
`webapis.avplay`. Acceptance: the webOS Luna tests pass unchanged, and
new unit tests cover state transitions and event mapping.

**TZ-702 · Display.** The `<object>` element, a transparent player view,
and `onLayout` → `setDisplayRect` for full screen and preview.
Acceptance: video is visible under the OSD and panels on the TV.

**TZ-703 · Pipeline.** An `'avplay'` step in `planChain()`, the fallback
to MSE with `chainWinners`, and a temporary setting to toggle it.
Acceptance: unit tests for the plan and the fallback. On the TV a broken
AVPlay start falls back to MSE.

**TZ-704 · Tracks.** `AvplayEngine` implements the `MseEngine` track
methods over `getTotalTrackInfo`/`setSelectTrack`. Acceptance: a
multi-audio TS stream switches on the TV, and the choice is remembered.

**TZ-705 · Subtitles.** `onsubtitlechange` feeds the app overlay, and
`clockTime()` feeds the WebVTT, sidecar, and ASS renderers. Acceptance:
subtitles show with offset, on the TV.

**TZ-706 · Headers.** `USER_AGENT`/`COOKIE` before `prepareAsync`. Update
the Tizen header chain and [docs/http-header-playback.md](../http-header-playback.md).
Acceptance: a User-Agent header channel plays.

**TZ-707 · DRM.** `setDrm` for PlayReady (and Widevine if reliable),
with Shaka kept for the rest. Acceptance: result per DRM recorded.

**TZ-708 · 4K.** `SET_MODE_4K` for UHD variants, and the stream-info
readout from `getCurrentStreamInfo`. Acceptance: a 4K HDR source plays
and shows its range.

**TZ-709 · Lifecycle.** `suspend()`/`restore()`, with reload at the saved
position as the fallback. Acceptance: Home and back resumes playback.

**TZ-710 · Aspect.** Map the app's modes to `setDisplayMethod` and rect
math. Acceptance: each mode renders on the TV.

**TZ-711 · Seek.** `seekTo` with queueing, a DVR window if a property
exists, and catch-up on URL reload. Acceptance: the seek tests pass with
the fake, and the TV checklist rows pass.

**TZ-712 · Errors.** Map `onerror` to `MediaError` and the fallback
reasons. Add the two diag events. Acceptance: unit tests assert the
events.

**TZ-713 · Default.** Remove the dev toggle, make AVPlay the default, and
update [features-and-services.md](features-and-services.md), the README,
and [decisions.md](decisions.md). Acceptance: the full device checklist
passes.

## Phase 8 – Post-MVP features

Research first. Each task ends with a decision entry and, if positive,
new implementation tasks.

| ID | Task | Status | Deps | TV |
|---|---|---|---|---|
| TZ-801 | Research a LAN setup and upload replacement | todo | TZ-603 | ✓ |
| TZ-802 | Research a header proxy (Tizen service app) | todo | TZ-603 | ✓ |
| TZ-803 | Reminders through `tizen.alarm` and app control | todo | TZ-305 | ✓ |

**TZ-801 · LAN setup.** Evaluate the options in
[features-and-services.md](features-and-services.md#lan-setup-and-uploads-replacement-tz-801-research).
Acceptance: a decision entry, with the user's choice where it involves
hosting.

**TZ-802 · Header proxy.** Whether a Tizen service app can run a loopback
HTTP proxy, and under which privilege level. Acceptance: a decision entry.

**TZ-803 · Reminders.** `tizen.alarm.add()` with an app control carrying
the channel key, and `cancel` on removal. Acceptance: a reminder launches
the app on the right channel when it is closed, and the unit tests use
the fakes.

## Progress log

One line per finished or blocked task, newest last:
`YYYY-MM-DD · X · TZ-nnn · summary`.

- 2026-11-28 · C · — · plan created (docs/tizen)
- 2026-11-28 · C · TZ-002 · tizen/hello spike packs with `tz pack`;
  next: Samsung certificate with the TV's DUID, then install
- 2026-11-28 · C · TZ-002 · blocked: needs the user's Samsung certificate
  (TV DUID) and the TV in Developer Mode; resume at the install step
- 2026-11-30 · C · TZ-002 · TV emulator launches and `sdb` sees it; the
  hello `.wgt` is rejected (`Invalid certificate chain`) with every
  test certificate, so it still needs a Samsung certificate made in the
  extension's Certificate Manager (the emulator needs no real DUID)
- 2026-11-30 · C · TZ-201 · `tizen/config.xml` (`LennyIptv1.Iptv`) and
  `scripts/tizen-config.mjs` version sync and ID checks, with tests
- 2026-11-28 · C · TZ-101 · `--platform` flag, `__PLATFORM__` define, and
  `@platform/impl` alias (esbuild, vitest, tsconfig); webOS `dist/`
  byte-identical, `--platform=tizen` fails until TZ-202
- 2026-11-28 · C · TZ-102 · `src/platform/` types, index, and webOS
  skeleton with capabilities and keys; lifecycle, reminders, and system
  facets are added by TZ-103/105/108
- 2026-11-28 · C · TZ-104 · `isBackKey()` (`src/navigation/keys.ts`) and
  `platform.keys` for Back and cursor keys in the key handler and edge
  scroll; a mocked second platform's Back routes to `back`- 2026-11-30 · C · TZ-202 · `--platform=tizen` builds `dist-tizen/`
  (chrome94, `config.xml` with the synced version, `$WEBAPIS` script,
  `js/mse-libs.js`, no appinfo or service); a minimal
  `src/platform/tizen/index.ts` backs the alias until TZ-301; webOS
  `dist/` byte-identical
- 2026-11-30 · C · TZ-103 · `platform.lifecycle` and `platform.service`
  (webOS moves the Luna start/stop/dev-mode/events code out of `app.ts`;
  Tizen is inert); startup and relaunch E2E pass. The parental-controls
  "reminder launch for a hidden locked channel" E2E already fails on the
  pre-port commit, so it is not from this change
- 2026-11-30 · C · TZ-105 · `platform.reminders`: the Activity Manager
  calls moved to `src/platform/webos/reminders.ts`; Tizen schedules
  nothing and the in-app scan stays shared
- 2026-11-30 · C · TZ-106 · Settings hides the LAN setup, uploads, and
  HTTP header blocks by capability; `settings.spec.ts` has the same 10
  failures before and after (pre-existing)
- 2026-11-30 · C · TZ-107 · player, tracks, presentation, and playback
  rate read `platform.capabilities`. The webOS capabilities are getters
  over the user agent, because the desktop preview and E2E run the
  webOS build in a browser; a test shows `nativeStreaming=false` takes
  the MSE branch. Player, Luna, and DRM E2E pass (158)
- 2026-11-30 · C · TZ-002 · done on the TV emulator with the user's
  Samsung certificate profile: hello and the real `dist-tizen` install
  and run; the exact commands are in device-notes.md. The real-TV
  install (DUID certificate) is still to be checked
- 2026-11-30 · C · TZ-108 · `platform.system.describe()` feeds the
  startup log (OS name and version only); `logEnvironment` takes it as
  an argument, which avoids a logger/platform import cycle. Phase 1 is
  complete
- 2026-11-30 · C · TZ-203, TZ-206 · `build-tizen.sh [--install]`,
  `build:tizen`, and `package:tizen`; on the emulator the app boots to
  its first screen after `--install`. `preview:tizen` waits for the fake
  Tizen globals (TZ-502/503). The real-TV boot is still to be checked
- 2026-11-30 · C · TZ-204 · ESLint override for `src/platform/tizen/**`
  and `src/components/avplay/**` at Chromium 94 through
  `browserslist.tizen` (the plugin unions settings with package.json, so
  an explicit config file is needed); `tizen.d.ts` declares the globals;
  the Tizen bundle scan is skipped with a logged reason. A test shows
  `Object.hasOwn` fails in shared code and passes in Tizen code
- 2026-11-30 · C · TZ-205 · `assets/tizen/icon.png` (117x117) shipped in
  the Tizen build; how it looks in the TV's app list is still to be
  checked on a TV
- 2026-11-30 · C · TZ-301 · Tizen keys: `registerKeyBatch` with a
  one-by-one fallback, Back 10009, and `play_pause` / channel up and
  down (10252, 427, 428) through a new `PlatformKeys.actionFor`; the
  app boots on the emulator with registration on. No key has been
  pressed on a device yet, so the codes stay **(verify)** until TZ-004
- 2026-11-30 · C · TZ-003, TZ-402 · on the emulator, cross-origin reads
  work without CORS headers, and HLS (hls.js), TS (mpegts.js), and DASH
  (Shaka) all play; no workaround decision needed. Both results are to
  be repeated on a real TV. `build-tizen.sh --seed-playlist` added
- 2026-11-30 · C · — · Tizen drops the webOS branding: `CONFIG.APP_NAME`
  and the page title read `__PLATFORM__` (found on the emulator); TZ-302
  also checked there: Back twice leaves to the Smart Hub
- 2026-11-30 · C · TZ-406 · playback speed is offered for HLS and DASH
  VOD whenever an MSE engine plays them (`!nativeStreaming`), with a
  state-matrix test for both pipelines. Catch-up speed stays out, and the
  1.5x check on a device is still to do
- 2026-11-30 · C · TZ-304 · `platform.system.setScreenSaverAllowed()`
  (Tizen: `webapis.appcommon.setScreenSaver`, once per change) is wired
  to the video's playing, pause, ended, and emptied events, plus
  suspend and stop; tests cover the transitions. Playback still runs on
  the emulator. The 15-minute no-screen-saver check needs a real TV
- 2026-11-30 · C · TZ-305 · Tizen `coldLaunchParams()` and
  `onRelaunch()` turn `getRequestedAppControl().appControl.data` into
  `{ reminderChannelKey }`; relaunch arrives on the `appcontrol` event
  or a new value when the app comes to the front, and one value is
  delivered once. Unit tests use a fake app control; the real event is
  still **(verify)** for TZ-008
- 2026-11-30 · C · TZ-504 · CI `package-tizen` job builds `dist-tizen/`,
  zips it unsigned, uploads it, and attaches it on tags. The Tizen
  typecheck already runs in `typecheck:all` (the Tizen implementation
  lives under `src/`). Not run on GitHub yet, so the first green run is
  still to be seen
- 2026-11-30 · C · TZ-505 · `.agents/skills/tizen-device/SKILL.md` and
  its row in the AGENTS.md skill table (the build commands and CI notes
  were added with TZ-206 and TZ-504)
- 2026-11-30 · C · TZ-601 · README section "Install on a Samsung TV
  (preview)": Developer Mode, a Samsung certificate, then `tz pack`,
  `tz install`, `tz run` on the unzipped release. The steps were followed
  from a zip on the emulator; the Tizen build now clears `tz pack` leftovers
  from `dist-tizen/`. The Chinese README is not updated
- 2026-11-30 · C · TZ-502, TZ-503 · `src/test/fake-tizen.ts` serves the
  Tizen platform unit tests. The `tizen-sim` Playwright project serves
  `dist-tizen/` on port 3001 with fake `tizen`/`webapis` globals and runs
  only `e2e/tizen/`: key registration, branding, hidden Settings blocks,
  and Back (10009) leading to `exit()`. The ring audit stays on. MSE
  playback is not covered there yet
- 2026-11-30 · C · TZ-406, TZ-405 · emulator: speed 2x measured at about
  1.9x on a real VOD, so TZ-406 holds under MSE. The aspect menu shows
  Auto, 16:9, 4:3, and Zoom, but its visual effect is not confirmed, so
  TZ-405 stays `todo`. A real Xtream account loads Movies and plays VOD
- 2026-11-30 · C · TZ-001, TZ-007 · test TV recorded (2024, Tizen 9.0,
  Chromium 120) and remote debugging works over `sdb ... shell 0 debug`
  plus `sdb forward`; commands in device-notes.md. The remote type is
  still to note
- 2026-11-30 · C · TZ-005, TZ-203, TZ-301, TZ-406 · on the real TV: the MSE
  capability table is recorded; the app installs and boots with
  `build-tizen.sh --install`; Back, Yellow, and the media keys work from
  synthetic key events (a real remote is still to press); HLS, movies,
  and series play and seek; speed runs at 2.0x but the user reports the
  audio stops at 2x, so TZ-406 stays open until that is understood. TS and
  DASH (live) are left for last at the user's request

- 2026-12-01 · C · TZ-303, TZ-403, TZ-405, TZ-408 · on the real TV: live
  TS zapping, HLS with two audio renditions, DASH, aspect modes, and a
  header channel are measured. A live MSE stream resumed about 50 s behind
  after a background visit; `suspend()` now holds it, with unit tests.
  TZ-409 and TZ-410 have a 14 minute soak (no stall, trimmed buffer) but
  not the two hour run

## Revision log

- 2026-11-28 · C · created