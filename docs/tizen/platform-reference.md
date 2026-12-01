# Tizen platform reference
> **Port notes.** Written while the repository still had an LG webOS target.
> "webOS" here means the original project this app was ported from; that
> target and its code are gone. Commands and paths in [README.md](../../README.md)
> and [AGENTS.md](../../AGENTS.md) are current; this page may describe the plan
> as it was.

Primary sources: the Samsung Smart TV developer site
(<https://developer.samsung.com/smarttv/develop>) and its API references
(<https://developer.samsung.com/smarttv/develop/api-references.html>).

## Versions and engines

| TV year | Tizen | Chromium (web engine) | In scope |
|---|---|---|---|
| 2021 | 6.0 | 76 | No |
| 2022 | 6.5 | 85 | No |
| **2023** | **7.0** | **94** | **Yes (minimum)** |
| **2024** | **8.0** | **108** | **Yes** |
| 2025 | 9.0 | 120 **(verify)** | Yes |

Read the real engine version from `navigator.userAgent`, or with
`tizen.systeminfo.getCapability('http://tizen.org/feature/platform.version')`.

## Runtime surfaces

| Surface | Use in the app |
|---|---|
| `tizen.application` | `getCurrentApplication()`: `.exit()`, `.hide()`, `.getRequestedAppControl()` |
| `tizen.tvinputdevice` | `registerKey()` / `registerKeyBatch()` / `getSupportedKeys()` |
| `tizen.systeminfo` | Platform version, display resolution |
| `tizen.alarm` | Scheduled app launch for reminders, post-MVP **(verify on TV)** |
| `webapis.avplay` | Native player, post-MVP ([avplay-api.md](avplay-api.md)) |
| `webapis.appcommon` | `setScreenSaver(SCREEN_SAVER_OFF / ON)` |
| `webapis.productinfo` | Model and firmware for diagnostics. Never log the DUID. |
| `webapis.network` | Optional: connection state, IP |

`webapis` is loaded with `<script src="$WEBAPIS/webapis/webapis.js"></script>`
in `index.html`, Tizen build only. The runtime resolves `$WEBAPIS`.
`tizen` is a global the web runtime always provides.

## `config.xml` privileges

| Privilege | Why |
|---|---|
| `http://tizen.org/privilege/internet` | Network access (playlists, EPG, streams) |
| `http://tizen.org/privilege/tv.inputdevice` | `registerKey` for media, color, and digit keys |
| `http://tizen.org/privilege/application.launch` | App control and relaunch **(verify if needed)** |
| `http://developer.samsung.com/privilege/productinfo` | `webapis.productinfo` |
| `http://tizen.org/privilege/alarm` | Post-MVP reminders **(verify)** |
| `http://developer.samsung.com/privilege/avplay` | AVPlay **(verify: may not be required)** |

Also add `<access origin="*" subdomains="true"/>` for cross-origin
requests. Whether the web runtime then skips CORS checks the way the
webOS WebView does is spike `TZ-003`; see
[features-and-services.md](features-and-services.md#cors).

## Remote key codes

Keys other than arrows, Enter, and Back must be registered before they
fire. Register by name with `tizen.tvinputdevice.registerKeyBatch([...])`.
Read the real codes from `getSupportedKeys()` (spike `TZ-004`) instead of
trusting this table.

| Action | webOS code | Tizen name | Tizen code |
|---|---|---|---|
| Up / Down / Left / Right | 38 / 40 / 37 / 39 | (always on) | 38 / 40 / 37 / 39 |
| OK | 13 | (always on) | 13 |
| Back | 461 | (always on) | **10009** |
| Exit | n/a | `Exit` (system) | 10182, never handle it |
| Red / Green / Yellow / Blue | 403–406 | `ColorF0Red` … `ColorF3Blue` | 403–406 |
| Play / Pause / Stop | 415 / 19 / 413 | `MediaPlay` / `MediaPause` / `MediaStop` | 415 / 19 / 413 |
| Play-pause toggle | n/a | `MediaPlayPause` | 10252 |
| Rewind / Fast-forward | 412 / 417 | `MediaRewind` / `MediaFastForward` | 412 / 417 |
| Channel up / down | 33 / 34 | `ChannelUp` / `ChannelDown` | 427 / 428 **(verify)** |
| Digits | 48–57 | `0` … `9` | 48–57 |
| Info | n/a | `Info` | 457 **(verify)** |
| Cursor show / hide | 1536 / 1537 | n/a (no pointer) | n/a |

## webOS → Tizen equivalents

| webOS | Tizen | Notes |
|---|---|---|
| `appinfo.json` | `config.xml` | [build-and-packaging.md](build-and-packaging.md) |
| `.ipk`, `ares-package` / `ares-install` / `ares-launch` | `.wgt`, `tizen package` / `tizen install` / `tizen run`, `sdb` | |
| Developer Mode app + key file | TV Developer Mode (Apps → `12345`) + Samsung certificate with DUID | |
| Homebrew Channel | TizenBrew (community) | [D-005](decisions.md#d-005) |
| `PalmServiceBridge` / Luna | `tizen.*` / `webapis.*` | |
| `PalmSystem.launchParams` | `getRequestedAppControl().appControl.data` | |
| `webOSRelaunch` event | App control on relaunch **(verify the event)** | [input-and-lifecycle.md](input-and-lifecycle.md) |
| `window.close()` | `tizen.application.getCurrentApplication().exit()` | |
| `<video>` native HLS/DASH + UMS | AVPlay (post-MVP) or MSE | |
| `com.webos.media` audio/CC selection | `avplay.setSelectTrack` / MSE engine | |
| `com.webos.service.drm` PlayReady | EME through Shaka (MVP), `avplay.setDrm` (later) | |
| Activity Manager reminders | In-app only (MVP), `tizen.alarm` (later) | |
| Bundled Node.js service | None in the MVP. A Tizen service app is post-MVP research. | [features-and-services.md](features-and-services.md) |
| Per-app aspect ratio (settingsservice) | CSS `object-fit` (MSE), `avplay.setDisplayMethod` (AVPlay) | |
| Magic Remote pointer | Usually none. USB mice still send mouse events. | |
| `LG Smart UI` font coverage | Samsung system fonts; symbol coverage unknown **(verify)** | Keep using inline SVG icons. |

## Revision log

- 2026-11-28 · C · created
