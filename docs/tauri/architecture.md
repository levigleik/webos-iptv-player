# Desktop architecture

## Build boundary

Add a Tauri v2 project under `src-tauri/` with a local CLI, a locked Rust
dependency graph and a single main window. Follow the [frontend setup](https://v2.tauri.app/start/frontend/)
and [configuration reference](https://v2.tauri.app/reference/config/).
The names below are proposed interfaces for implementation.

| Entry point | Planned behavior |
| --- | --- |
| `npm run build:desktop` | Typecheck, then run `node esbuild.config.mjs --platform=tauri` into `dist-tauri/`. |
| `npm run dev:desktop` | Watch that target and serve only its output on a fixed loopback port. Fail if the port is occupied. |
| `npm run tauri dev` | Use `beforeDevCommand` to start the desktop watcher and `devUrl` to reach it. |
| `npm run tauri build` | Use `beforeBuildCommand` to build the frontend and embed `frontendDist` from `../dist-tauri`. No dev server at runtime. |
| `npm run build:desktop:with-env` | Build a private installer on Windows x64 (NSIS) or Linux (Debian and AppImage). Read Xtream credentials and optional subtitle provider settings from the root `.env`. Write packages to `src-tauri/target/with-env/release/bundle/`. |

The private package embeds those settings in the app bundle, where anyone with
the package can extract them. It imports the Xtream account into an empty profile
once. On Linux, the Debian package declares a dependency on `libmpv2`. The
AppImage uses the system libmpv installation.

In [esbuild.config.mjs](../../esbuild.config.mjs), audit every binary
Tizen/webOS branch, including cleanup of hard-coded `dist/` paths. Emit
only desktop assets. Package the pinned native player libraries and their runtime dependencies. Exclude
TV manifests, platform scripts, preview reload code and the Node service.
Build all three targets in both orders to catch cross-target writes.

Use `package.json` for the version, a stable desktop identifier for
`__APP_ID__`, an empty `__SERVICE_ID__` and `tauri` for `__PLATFORM__`.
Keep the webOS version sync exclusive to webOS. Extend
[globals.d.ts](../../src/globals.d.ts) and [Platform.id](../../src/platform/types.ts).
Review `src/config.ts` and the HTML title for the current webOS fallback.
Keep the TypeScript path mapping, Vitest alias and benchmark defines
consistent with their existing defaults. Add an explicit desktop test
configuration so desktop tests actually load the desktop adapter.

## Platform adapter

Resolve `@platform/impl` to `src/platform/tauri/index.ts`. Keep Tauri
imports behind this boundary. Keep parsing, rendering, focus, catalog
logic and user preferences in TypeScript. Rust owns the active media
session and publishes playback state to the UI.

| Platform member | Initial implementation |
| --- | --- |
| `capabilities` | Add a dedicated desktop playback capability. Keep the six TV flags false. Check mouse behavior independently of `pointerRemote`. |
| `keys` | Keep `KeyHandler` and the focus stack. Escape leaves full screen first, then follows Back. Test text editing separately. |
| `lifecycle` | Route window close and app exit through one shutdown path. Save progress, stop media, release pending work and close once. |
| `service` | Resolve unavailable immediately. Skip Luna startup, setup subscriptions, LAN uploads and TV diagnostics. |
| `reminders` | Preserve foreground reminders where supported. Hide options that require waking a closed app. |
| `system` | Report desktop environment. Defer sleep inhibition until pause, failure and close reliably release it. |

## Media and network

Route live streams and VOD through the [Rust integration with libmpv](native-playback.md).
Use D3D11VA for hardware decoding on Windows. Keep preview libraries
and the lazy Shaka asset out of the desktop build.
Verify the packaged app plays with the browser playback libraries absent.

Trace playlist, guide, catalog and artwork requests separately through
[fetch-helper.ts](../../src/utils/fetch-helper.ts) and direct fetches.
For metadata blocked by WebView origin policy, scope Rust requests to the
configured source. Preserve cancellation, byte limits, timeout, redirect
validation and sanitized error codes. Test HTTP and HTTPS in the installed
app. Native media requests follow the engine's own network policy.

## Native access and data

- Limit [Tauri capabilities](https://v2.tauri.app/security/capabilities/)
  to the local main window. Inventory each command and validate its inputs
  in Rust. Keep remote navigation outside the privileged window. Test a
  content security policy covering packaged scripts, media, workers,
  artwork and network requests without disabling WebView security.
- Let the user choose an M3U through a native dialog. Read only that
  selection with a size limit. Store an app-owned copy for reopening,
  associate it with the account and remove it when the source is deleted.
  Treat its contents as untrusted throughout parsing and rendering.
- Retain the [storage split](../storage-and-data.md) for nonsecret
  configuration, durable records and disposable caches. Audit credentials
  in account fields, URLs, playlists and caches. Design OS-protected
  storage for secrets and use opaque references in browser storage.
  Review synchronous boot reads before introducing asynchronous retrieval.
  Keep private keys out of bundled JavaScript, logs and test artifacts.
- Fix the production identifier and origin before the first upgrade test.
  Version schema changes and test recovery with a copy of a synthetic
  profile. Never reset user records to repair a cache failure.
