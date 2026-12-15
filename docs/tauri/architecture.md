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

In [esbuild.config.mjs](../../esbuild.config.mjs), audit every binary
Tizen/webOS branch, including cleanup of hard-coded `dist/` paths. Emit
only desktop assets. Load [preview-libs.ts](../../src/preview-libs.ts)
before the app bundle and keep the lazy Shaka asset available. Exclude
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
logic and playback state in TypeScript.

| Platform member | Initial implementation |
| --- | --- |
| `capabilities` | Start with all six flags false. Check mouse behavior independently of `pointerRemote`. |
| `keys` | Keep `KeyHandler` and the focus stack. Escape leaves full screen first, then follows Back. Test text editing separately. |
| `lifecycle` | Route window close and app exit through one shutdown path. Save progress, stop media, release pending work and close once. |
| `service` | Resolve unavailable immediately. Skip Luna startup, setup subscriptions, LAN uploads and TV diagnostics. |
| `reminders` | Preserve foreground reminders where supported. Hide options that require waking a closed app. |
| `system` | Report desktop environment. Defer sleep inhibition until pause, failure and close reliably release it. |

## Media and network

Start at [PlayerPipeline](../../src/components/player-pipeline.ts) and the
[MSE adapters](../../src/components/mse/). Exercise hls.js for HLS,
mpegts.js for MPEG-TS, Shaka for DASH and the video element for direct
files. Keep track selection and teardown in the existing player.

Trace data requests through [fetch-helper.ts](../../src/utils/fetch-helper.ts)
and audit direct fetches separately. Test the installed origin against
HTTP, HTTPS, CORS and redirects. A native playlist request does not
change the requests made by a media engine or the video element.

| Observed failure | Decision |
| --- | --- |
| Metadata blocked by origin policy | Prototype a scoped Rust request for the configured source. Preserve cancellation, byte limits, timeout and sanitized error codes. |
| Manifest loads but segments, keys, subtitles or byte ranges fail | Trace each request. Evaluate engine loaders first. Consider a session-bound loopback relay only if the element or engine needs it. |
| Bytes arrive but decoding fails | Record the codec and WebView version. Evaluate a native player separately against track selection, overlays, seek, licensing and package size. |

If a relay is needed, bind only to loopback, use expiring session tokens,
validate destinations on every redirect and child request, restrict
headers to the intended origin and close sessions on channel change or
exit. Reject arbitrary forwarding. Test explicitly configured LAN sources
separately from unexpected redirects into private networks. Reuse the
[header playback requirements](../http-header-playback.md) as test cases.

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
