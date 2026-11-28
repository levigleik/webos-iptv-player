# Tizen build and packaging

How the repository produces, signs, installs, and distributes the Tizen
`.wgt`. Phase 2 in [tasks.md](tasks.md#phase-2--build-and-packaging)
implements it. Phase 0 spike `TZ-002` checks the manual steps on a real TV
first.

## Output layout

`node esbuild.config.mjs --platform=tizen` builds into `dist-tizen/`. The
webOS `dist/` stays untouched.

```text
dist-tizen/
  config.xml              # generated from tizen/config.xml, version synced
  index.html              # $WEBAPIS script added, preview-libs marker removed
  icon.png                # Tizen icon (size: verify, see below)
  css/ resources/ assets/ # same as webOS
  js/app.js               # target chrome94, @platform/impl -> tizen
  js/app-worker.js
  js/mse-libs.js          # hls.js + mpegts.js, exposing __Hls / __mpegts
  js/shaka-player.dash.js # same copy and validation as webOS
```

Differences from the webOS build in `esbuild.config.mjs`:

- **Target:** `chrome94`, not `chrome53` ([D-004](decisions.md#d-004)).
  Keep `LEGACY_JS_BANNER`; it is harmless.
- **MSE libraries ship in production.** Today `src/preview-libs.ts` is
  built only with `--preview`. The Tizen build emits the same globals
  (`window.__Hls`, `window.__mpegts`) into `js/mse-libs.js` and loads it
  from `index.html`, or lazily from the pipeline (decided in `TZ-401`).
- **No `appinfo.json` and no bundled service.** The Tizen build doesn't
  rewrite `appinfo.json` or copy `build/bundled-service`.
- **`__APP_ID__`** comes from the Tizen application ID in
  `tizen/config.xml`. **`__SERVICE_ID__`** is an empty string and is never
  called, because `capabilities.bundledService` is false.
- **Compat gate:** `scanBundle()` runs against the webOS bundle as today.
  For the Tizen bundle it runs with a `minChrome` of 94, or is skipped
  with a logged reason (decided in `TZ-204`).
- **Version sync:** `package.json` stays the single source of truth. The
  build writes `version="x.y.z"` into `dist-tizen/config.xml` from the
  template and never edits `tizen/config.xml` in place.

## `tizen/config.xml` template

A sketch. `TZ-201` settles the IDs and `TZ-002` validates the file on a TV.

```xml
<?xml version="1.0" encoding="UTF-8"?>
<widget xmlns="http://www.w3.org/ns/widgets"
        xmlns:tizen="http://tizen.org/ns/widgets"
        id="http://example.invalid/iptv" version="0.0.0" viewmodes="maximized">
  <tizen:application id="IptvPlay01.Iptv" package="IptvPlay01" required_version="7.0"/>
  <tizen:profile name="tv-samsung"/>
  <content src="index.html"/>
  <icon src="icon.png"/>
  <name>IPTV</name>
  <access origin="*" subdomains="true"/>
  <tizen:privilege name="http://tizen.org/privilege/internet"/>
  <tizen:privilege name="http://tizen.org/privilege/tv.inputdevice"/>
  <tizen:privilege name="http://developer.samsung.com/privilege/productinfo"/>
  <tizen:setting screen-orientation="landscape" context-menu="disable"
                 background-support="disable" encryption="disable"
                 install-location="auto" hwkey-event="enable"/>
  <feature name="http://tizen.org/feature/screen.size.all"/>
</widget>
```

- The package ID is exactly 10 alphanumeric characters. The application
  ID is `<package>.<name>`. `IptvPlay01` is a placeholder for `TZ-201`.
- `background-support="disable"` lets the system suspend the app when
  hidden. Verify that it doesn't kill playback state the app expects to
  restore (`TZ-008`).
- Leave the AVPlay and alarm privileges out until the phase that needs them.

## Icons

Samsung asks for specific icon sizes (a 512×423 launcher image is
commonly cited) **(verify)**. `TZ-205` checks the current requirement and
adds the assets under `assets/tizen/`.

## Certificates

A sideloaded `.wgt` installs only if it is signed by a **Samsung
certificate** whose distributor certificate lists the TV's **DUID**.

1. Install the Tizen tooling. The VS Code Tizen extension the user already
   has, or Tizen Studio, ships the Certificate Manager and the `tizen`/`sdb`
   CLIs.
2. Put the TV in Developer Mode: open Apps, type `12345` on the remote,
   turn Developer Mode on, enter the development PC's IP address, and
   reboot the TV.
3. Connect: `sdb connect <tv-ip>`, then `sdb devices`.
4. In Certificate Manager, create a **Samsung** certificate profile for
   **TV**. Sign in with a Samsung account, create the author certificate,
   then create the distributor certificate with privilege level `Public`
   and the connected TV's DUID added.
5. Sign and package with that profile:
   `tizen package -t wgt -s <profile> -- dist-tizen`.

Never commit certificate files, passwords, or a DUID. The profile lives in
the user's Tizen data directory, outside the repo.

## `build-tizen.sh`

It mirrors `build.sh`:

1. `npm run lint`, then `node esbuild.config.mjs --platform=tizen` (with
   typecheck, as `npm run build` does today).
2. `tizen package -t wgt -s "${TIZEN_PROFILE:-iptv}" -- dist-tizen` →
   `IptvPlay01.wgt` (or a versioned name).
3. With `--install [device]`: `tizen install -n <wgt> -t <device>`, then
   a cold restart. Kill the running app if possible **(verify the
   command)**, then `tizen run -p <app id> -t <device>`. The webOS lesson
   applies here too: a plain relaunch may resume a stale instance.

npm scripts: `build:tizen`, `preview:tizen`, `package:tizen`. Add each
to the AGENTS.md command list when it lands.

## Distribution ([D-005](decisions.md#d-005))

- **Personal sideload:** `./build-tizen.sh --install` with your own profile.
- **GitHub release:** CI uploads the unsigned `dist-tizen/` as a zip
  (CI has no Samsung certificate). Users sign and install it with their
  own certificate. The README's Tizen section (`TZ-601`) walks through it.
- **TizenBrew:** TizenBrew is a community launcher that installs once
  with the user's certificate and then loads app "modules" published as
  npm packages or GitHub repos. A module describes its app in
  `package.json` (package type, app path, keys to register) **(verify the
  current module format in the TizenBrew docs)**. `TZ-602` builds the
  module, documents publishing it, and records what differs inside
  TizenBrew (origin, CORS, `webapis` availability).

## Revision log

- 2026-11-28 · C · created
