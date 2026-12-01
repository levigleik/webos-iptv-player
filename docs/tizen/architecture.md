# Architecture

Tizen is the only platform. Everything the TV's operating system owns sits
behind one interface, so the rest of `src/` never touches a Samsung global.

## The platform layer (`src/platform/`)

`platform` (`src/platform/index.ts`) is the Tizen implementation of
`Platform` (`src/platform/types.ts`):

| Part | Responsibility | File |
| --- | --- | --- |
| `keys` | Registers the remote's keys by name at boot, recognizes Back (10009), and maps the codes the shared table lacks (play/pause 10252, channel up/down 427 and 428). | `tizen/keys.ts` |
| `lifecycle` | Reads the launch data of the app control at a cold start, reports a new one when the app returns to the foreground, and exits the app. | `tizen/lifecycle.ts` |
| `system` | Keeps the TV screen saver off while a video plays, and describes the OS for the startup log. | `tizen/system.ts` |
| `reminders` | System-level reminder delivery. Today it does nothing: reminders fire from the in-app scan while the app is open. Delivery through `tizen.alarm` is open work. | `tizen/reminders.ts` |

The Samsung globals (`window.tizen`, `window.webapis`) are typed in
`tizen/tizen.d.ts` and always feature-detected. In the desktop preview and in
unit tests they are absent, so each call does nothing.

## Build

`esbuild.config.mjs` builds one target, `chrome94`:

- `dist/` is the package input: `index.html` loads the Samsung WebAPIs script
  (`$WEBAPIS/webapis/webapis.js`) and `js/mse-libs.js`, which exposes hls.js
  and mpegts.js as globals; Shaka loads on demand for DASH.
- `dist-preview/` (`--preview`) is the same app for the desktop: no WebAPIs
  script, and the pseudo-locale on. The E2E suite and `npm run preview` use it.
- `tizen/config.xml` is the template; the build writes the version from
  `package.json` into the copy under `dist/`.

`build-tizen.sh` signs and packages `dist/` with the active certificate
profile; see [build-and-packaging.md](build-and-packaging.md).

## Tests

- Unit tests run under Vitest and import the real `platform`; Samsung globals
  come from `src/test/fake-tizen.ts` where a test needs them.
- E2E runs in desktop Chromium against `dist-preview/`. `e2e/tizen/` installs
  fake `tizen` and `webapis` globals to drive the platform layer end to end.

## Revision log

- 2026-12-01 · C · rewritten for the Tizen-only app; the dual-platform plan is gone
