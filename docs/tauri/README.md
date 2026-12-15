# Tauri v2 desktop migration plan

**Status — proposed, December 14, 2026.** This is a new desktop target
for the existing TypeScript player. The repository has a browser preview
and two TV builds. There is no Tauri v1 application to upgrade.

Start with the [task board](tasks.md). The [architecture plan](architecture.md)
maps the work to existing modules. The [validation plan](validation.md)
defines what must work in an installed build.

## First release

Start on Windows x64 with WebView2 to test one playback environment
end to end. Keep the webOS IPK, Tizen WGT and browser preview independent
of Rust. Preserve vanilla TypeScript, esbuild, the current navigation
model and the shared player. Keep the TV compatibility gates in place.

| Area | First desktop milestone | Later work |
| --- | --- | --- |
| Sources | Open a local M3U, load a remote M3U and XMLTV, sign in to a synthetic Xtream account | LAN uploads and setup from another device |
| Viewing | Live, guide, search, movies, series, resume, audio and subtitle selection on supported streams | DRM and formats requiring a different decoder |
| Controls | Keyboard, mouse, window resize, full screen and graceful exit | Controller mappings and OS media keys |
| Data | Per-account preferences, favorites, parental controls and progress across restarts and upgrades | Transfer of an existing TV or browser profile |
| Distribution | One Windows installer tested on a clean system | macOS, Linux, automatic updates and store distribution |

Windows first is a planning assumption. The [system WebViews](https://v2.tauri.app/reference/webview-versions/)
differ across platforms. Repeat the playback and storage checks on each
additional OS before advertising support. Mobile is outside this plan.

## Decisions that affect scope

1. Prove playback in a packaged application early. If a stream fails,
   distinguish transport, manifest handling and codec support before
   choosing a native solution.
2. Require direct playback of the baseline fixtures. Record header-dependent
   and restricted-origin streams separately. Ship their support only after
   the transport tests pass. Document any remaining limitations.
3. Keep desktop data separate initially. No automatic import, deletion or
   modification of existing TV or preview data.
4. Keep desktop release publishing opt-in until the installer, upgrade,
   signing and recovery checks pass. A failed experiment should leave
   both TV release paths usable.
