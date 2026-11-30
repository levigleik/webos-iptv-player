# Platform layer architecture

This page shows how one codebase builds both the webOS `.ipk` and the
Tizen `.wgt`. It covers the build-time platform split, the
`src/platform/` interfaces, and every place the app touches webOS today.
Phase 1 in [tasks.md](tasks.md#phase-1--platform-layer) implements it
without changing webOS behavior.

## Principles

- **Capabilities, not user-agent checks.** Shared code asks "does this
  platform have a native media service / bundled service / native
  tracks?" and never "is this webOS?". `isWebOS()`
  (`src/utils/platform.ts`) survives only inside `src/platform/webos/`
  and in diagnostics.
- **One implementation per build.** Each build links exactly one platform
  implementation, chosen at build time, so the webOS bundle carries no
  Tizen code and the reverse is also true. Nothing is chosen at runtime.
- **Thin interfaces.** An interface exists only where both platforms
  need to differ. Everything else stays shared.
- **Shared code keeps its Chromium 53 gates** ([D-004](decisions.md#d-004)).
  Only `src/platform/tizen/` and `src/components/avplay/` may use newer
  APIs.

## Build-time split

- `esbuild.config.mjs` gains a `--platform=webos|tizen` flag (default
  `webos`). It sets:
  - `define.__PLATFORM__` to `"webos"` or `"tizen"`. Keep it in lockstep
    with `vitest.config.ts` and `src/globals.d.ts`, like the other build
    constants.
  - `alias['@platform/impl']` to `./src/platform/webos/index.ts` or
    `./src/platform/tizen/index.ts`.
- `tsconfig.json` `paths` maps `@platform/impl` to the webOS
  implementation for typechecking. The Tizen implementation still
  typechecks, because it lives under `src/`, which `tsc` includes.
- `vitest.config.ts` aliases `@platform/impl` to webOS by default. Tizen
  unit tests import `src/platform/tizen/*` directly.
- The desktop preview (`npm run preview`) is the webOS build with
  `--preview`. A `preview:tizen` script builds the Tizen platform for the
  browser, with fake `tizen`/`webapis` globals (see
  [tooling-and-testing.md](tooling-and-testing.md)).

Use an alias rather than `if (__PLATFORM__ === 'tizen')` branches.
esbuild drops dead branches, but an import made under a dead branch can
still drag modules in, and the compat gate scans the whole bundle.

## `src/platform/` layout

```text
src/platform/
  types.ts            # the interfaces below; no platform code
  index.ts            # re-exports `platform` from '@platform/impl'
  webos/
    index.ts          # assembles the webOS Platform object
    keys.ts           # 461 Back, cursor keys 1536/1537
    lifecycle.ts      # PalmSystem.launchParams, webOSRelaunch, window.close
    reminders.ts      # Activity Manager scheduling (moved from reminder-service)
    service.ts        # bundled-service start/stop/port/events (moved from app.ts)
  tizen/
    index.ts
    keys.ts           # registerKeyBatch, 10009 Back
    lifecycle.ts      # app control, application.exit()
    reminders.ts      # in-app only (MVP), tizen.alarm (post-MVP)
    system.ts         # screen saver, product info
```

## Interfaces (`src/platform/types.ts`)

These are a sketch. The phase-1 tasks settle the exact shape against the
code they move.

```ts
export interface PlatformCapabilities {
  /** webOS Luna `com.webos.media` (UMS) is available. */
  nativeMediaService: boolean;
  /** The bundled Node.js service (LAN setup, uploads, proxy, aspect, mp4 check). */
  bundledService: boolean;
  /** Native `<video>` HLS/DASH with element audioTracks/textTracks (webOS). */
  nativeStreaming: boolean;
  /** Samsung AVPlay is available (Tizen, post-MVP). */
  avplay: boolean;
  /** The TV sets the per-app aspect ratio (webOS service) instead of CSS. */
  systemAspectRatio: boolean;
  /** A Magic Remote style pointer can appear. */
  pointerRemote: boolean;
}

export interface PlatformKeys {
  /** Register the media, color, channel, and digit keys the app uses (Tizen). */
  register(): void;
  isBack(e: KeyboardEvent): boolean;
  isCursorShow(e: KeyboardEvent): boolean;
  isCursorHide(e: KeyboardEvent): boolean;
}

export interface PlatformLifecycle {
  /** Launch data at cold start (webOS launchParams / Tizen app control). */
  coldLaunchParams(): unknown;
  /** Relaunch while running (webOSRelaunch / Tizen app control event). */
  onRelaunch(cb: (params: unknown) => void): void;
  exit(): void;
}

export interface PlatformReminders {
  schedule(entry: ReminderSchedule): void;
  cancel(name: string): void;
  /** False means reminders fire only in-app (scanReminders). */
  readonly systemScheduling: boolean;
}

export interface PlatformSystem {
  /** Keep the TV screen saver off while video plays. */
  setScreenSaverAllowed(allowed: boolean): void;
  /** For logEnvironment(): OS name/version and model, never a DUID. */
  describe(): { os: string; osVersion: string; model?: string };
}

export interface Platform {
  id: 'webos' | 'tizen';
  capabilities: PlatformCapabilities;
  keys: PlatformKeys;
  lifecycle: PlatformLifecycle;
  reminders: PlatformReminders;
  system: PlatformSystem;
}
```

## webOS coupling points to move

Every row is a task in phase 1 (or a later phase where noted). Line
numbers were taken on 2026-11-28 and will drift; search for the symbol.

| Where | Today | Moves to |
|---|---|---|
| `src/app.ts` `coldLaunchParams()` | `window.PalmSystem.launchParams` | `platform.lifecycle.coldLaunchParams()` |
| `src/app.ts` `bindReminderLifecycle()` | `document` `webOSRelaunch` listener | `platform.lifecycle.onRelaunch()` |
| `src/app.ts` `exitApp()` | `window.close()` (needs `disableBackHistoryAPI`) | `platform.lifecycle.exit()` |
| `src/app.ts` `startBundledService()` / `stopBundledService()` / `finishBundledServiceInit()` | Luna `start`/`stop`/`getDevMode`/`serviceEvents` | `src/platform/webos/service.ts`, skipped when `!capabilities.bundledService` |
| `src/config.ts` `KEYS.BACK` (461), `CURSOR_SHOW/HIDE` (1536/1537) | Raw key codes | `platform.keys.isBack()` / `isCursorShow()` / `isCursorHide()` |
| `channel-list-editor.ts`, `sidebar.ts`, `epg-grid.ts`, `catalog-view.ts`, `settings.ts` | `e.keyCode === CONFIG.KEYS.BACK` | One `isBackKey(e)` helper that calls `platform.keys.isBack(e)` |
| `src/navigation/key-handler.ts` | Back/Esc mapping, cursor keys | Uses `platform.keys`; calls `platform.keys.register()` at boot |
| `src/services/reminder-service.ts` | Activity Manager create/cancel, toast/alert callback | `platform.reminders`. The in-app `scanReminders()` path stays shared. |
| `src/components/player-pipeline.ts` `loadSource()` (`isWebOS()` at the native branch) | Native `<video src>`, Luna, Luna DASH | `capabilities.nativeStreaming` / `nativeMediaService` (and later `avplay`) |
| `player-pipeline.ts` `planChain()`, `lunaPossible()`, `lunaHeaders()`, `noteLunaSkip()` | `isWebOS()` | `capabilities.nativeMediaService` |
| `src/components/player.ts` `tvAspect` | `isWebOS() ? new TvAspectRatio(...)` | `capabilities.systemAspectRatio` |
| `player.ts` `stallWatchdog` (`start`, `resume`, `recoverFromError`) | `isWebOS()` | Per-engine flag; see [playback-mse.md](playback-mse.md#watchdogs) |
| `src/components/player-tracks.ts` `ccAvailable()`, `setNativeCC()` | `isWebOS()` + Luna `setSubtitleEnable` | `capabilities.nativeMediaService` |
| `src/components/player-presentation.ts` `emulateAspect` | `!isWebOS()` | `!capabilities.systemAspectRatio` |
| `src/services/playback-rate.ts` | `isWebOS()` → Luna `setPlayRate` | `capabilities.nativeMediaService` |
| `src/services/aspect-ratio.ts`, `mp4-check.ts`, `proxy-service.ts`, `manifest-service.ts` | Bundled service through Luna | Already guarded by `isLunaAvailable()`. Callers also gate on `capabilities.bundledService`. |
| `src/components/settings.ts` | HTTP header modes, LAN setup QR, uploads list | Hidden when `!capabilities.bundledService` / `!nativeMediaService` ([D-007](decisions.md#d-007)) |
| `src/utils/logger.ts` `logEnvironment()` | Parses webOS version from the UA | `platform.system.describe()` |
| `index.html` | `<video id="video-player">`, preview-libs marker | Tizen build adds the `$WEBAPIS` script and, post-MVP, the AVPlay `<object>` |

## Already platform-neutral

These need no change, and the docs point to them so no one rewrites them:

- `src/services/luna.ts`: every caller already checks `isLunaAvailable()`
  and degrades without the bridge.
- `src/services/service-http.ts`: setup reports itself unavailable when no
  service port exists.
- `src/engine-quirks.ts` and `src/polyfills.ts` measure features and
  detect them before patching, so they are inert on Chromium 94.
- `css/legacy-*.css` and `html.q-*`: inert when the quirks measure false.
- Parsers, Xtream, EPG, storage (`idb-*`, `storage-service`), i18n, and
  all view components.

## Revision log

- 2026-11-30 · C · TZ-107: webOS capabilities are lazy getters over
  `isWebOS()` (the preview runs the webOS build in a desktop browser);
  the stall watchdog follows `nativeStreaming` until TZ-409 makes it
  per engine
- 2026-11-28 · C · TZ-102: `Platform` starts with `id`, `capabilities`, and
  `keys`; each later phase-1 task adds its facet instead of stubbing it
- 2026-11-28 · C · created
