# Tauri v2 desktop migration plan

**Architecture approved on December 14, 2026.** The Windows desktop app
will use **Tauri v2, Rust, libmpv and D3D11VA**. The frontend target and
native prototype are under validation on `codex/tauri`.

Start with the [task board](tasks.md). The [architecture plan](architecture.md)
maps the work to existing modules. The [validation plan](validation.md)
defines what must work in an installed build.

## First release

Start on Windows x64. Tauri hosts the TypeScript interface in WebView2.
Rust controls libmpv, which uses D3D11VA for hardware video decoding.
Target 4K60 on qualified integrated GPUs. See the
[native playback plan](native-playback.md) for the prototype and
performance targets. Keep the TV builds and browser
preview independent of Rust.

| Area | First desktop milestone | Later work |
| --- | --- | --- |
| Sources | Open a local M3U, load a remote M3U and XMLTV, sign in to a synthetic Xtream account | LAN uploads and setup from another device |
| Viewing | Live, guide, search, movies, series, resume, audio and subtitle selection on supported streams | DRM and additional codec profiles |
| Controls | Keyboard, mouse, window resize, full screen and graceful exit | Controller mappings and OS media keys |
| Data | Per-account preferences, favorites, parental controls and progress across restarts and upgrades | Transfer of an existing TV or browser profile |
| Distribution | One Windows installer tested on a clean system | macOS, Linux, automatic updates and store distribution |

Windows first is a planning assumption. The [system WebViews](https://v2.tauri.app/reference/webview-versions/)
differ across platforms. Qualify native decoding, composition and storage on each
additional OS before advertising support. Mobile is outside this plan.

## Decisions that affect scope

1. Prove native playback, overlay composition and sustained 4K performance
   together in an installed build before integrating the full catalog.
2. Require direct playback of the baseline fixtures. Record header-dependent
   and restricted-origin streams separately. Ship their support only after
   the transport tests pass. Document any remaining limitations.
3. Keep desktop data separate initially. No automatic import, deletion or
   modification of existing TV or preview data.
4. Keep desktop release publishing opt-in until the installer, upgrade,
   signing and recovery checks pass. A failed experiment should leave
   both TV release paths usable.
