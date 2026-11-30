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

`assets/tizen/icon.png` (117×117, resized from the webOS icon) is copied to
`dist-tizen/icon.png`, which `config.xml` references. Samsung's TV design
Q&A calls 117×117 the icon shown for test (sideloaded) apps. The 512×512
store icon only matters for a Store submission, which D-005 rules out.
Whether the launcher uses a larger file is **(verify)** on a real TV.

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
5. Make it the active profile (`tz security-profiles set-active`) and
   package with `tz pack` (see "SDK CLI" below).

## SDK CLI

The current VS Code Tizen extension (SDK 10) installs its tools under
`~/.tizen-extension-platform/server/sdktools/data/tools/`: `sdb` in
`tools/`, and the `tz` CLI in `tools/tizen-core/`. `tz` replaces the old
Tizen Studio `tizen` CLI. In the steps here, `tizen package`/`install`/`run`
mean `tz pack`/`install`/`run`.

- Install **10.0 TV** in the Package Manager's Advanced SDK Installation
  tab. It adds the `tv-samsung` web profiles (7.0 and up).
- `tz new -T web_app` fails because the SDK lacks the web template files
  under `tizen-core/templates/web*/`. Build the project by hand instead: a
  `config.xml` plus `.project`/`.tproject` copied from
  `tizen-core/templates/web/`. `tz pack` then writes
  `tizen_web_project.yaml` and `Debug/<name>.wgt`. `tizen/hello/` is the
  working example.
- With no active profile, `tz pack` signs with the SDK's test
  certificate, which a real TV rejects.
- **Emulator.** The extension can create a TV emulator VM
  (`T-samsung-10.0-x86_64`, x86 QEMU with KVM and host GL). On Fedora its
  binary needs `sdl12-compat` (`libSDL-1.2.so.0`). Then
  `tz emul list-vm`, `tz emul launch -n <vm>`, and `sdb devices` shows
  `emulator-26101`. `sdb shell` is denied on the TV image.
- **The default signing fails on the emulator too.** `tz pack` without a
  profile signs with the SDK's test distributor, which expired in 2022.
  The newer `tizen-distributor-signer-new.p12` (valid to 2032) with a
  `tz cert` author certificate still ends in `install failed[118, -12]`,
  `Invalid certificate chain`. The TV image wants a **Samsung**
  certificate, which only the extension's Certificate Manager can create
  (Samsung account sign-in). The emulator needs no real DUID **(verify)**.
- With a Samsung certificate profile active (made in the extension's
  Certificate Manager), the emulator accepts the `.wgt`. `tz run -p`
  takes the package ID.
- `tz security-profiles remove <name>` takes the name as an argument.
- The Java `package-manager-cli.bin` does not work with this SDK layout
  (no `.info/repository.info`), so install packages from the extension's
  Package Manager.
- The extension expects Ubuntu packages. On Fedora its `apt-get` prompt
  can be ignored once `webkit2gtk4.1`, `libsoup3`, and `gtk3` are
  installed.

Never commit certificate files, passwords, or a DUID. The profile lives in
the user's Tizen data directory, outside the repo.

## `build-tizen.sh`

It mirrors `build.sh`:

1. `npm run lint`, then `npm run build:tizen` (typecheck plus
   `node esbuild.config.mjs --platform=tizen`).
2. Copies `dist-tizen/` to `build/tizen/iptv-tizen/` and runs `tz pack`
   there with the active signing profile, because `tz pack` writes
   `Debug/` and a project yaml beside the sources. The result is copied
   to `iptv-tizen-<version>.wgt`.
3. With `--install [target]`: `sdb shell 0 was_kill <app id>`, then
   `tz install -p build/tizen/iptv-tizen/Debug/iptv-tizen.wgt`, then
   `tz run -p <package id>`.

`tz install` quirk: it derives an app ID from the **file name** and
uninstalls it first, which fails when the name differs from the previous
install. Installing the same `iptv-tizen.wgt` name every time updates the
app in place and keeps its data. The script falls back to
`tz uninstall` and a retry after a different name (app data is lost).

`--seed-playlist <m3u url>` pre-fills one playlist on first launch (it edits
only the packaged copy), so the emulator opens with channels. An Xtream
account seeds the same way from the environment (`SEED_XTREAM_URL`,
`SEED_XTREAM_USER`, `SEED_XTREAM_PASS`), never from the command line or the
repository; the packaged `.wgt` then holds the credentials, so don't share it. Run
`tz uninstall` first to clear old app data. Set `TZ_BIN` or `SDB_BIN` to
override the tool paths. npm scripts:
`build:tizen` and `package:tizen` (`./build-tizen.sh`). `preview:tizen`
waits for the fake `tizen`/`webapis` globals (`TZ-502`/`TZ-503`).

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

  **Module format (research, 2026-11-30, still to verify against the
  current TizenBrew repo):** TizenBrew's `docs/MODULES.md` describes an
  *app module* as an unmodified web page, whose `package.json` sets
  `packageType: "app"`, `appName`, and `appPath` (the index file, such as
  `app/index.html`). A *service module* adds `serviceFile` and a `keys`
  list of keys to register through the TVInputDevice API. The shape of
  `keys` and the valid names are not documented in what was found. This
  app would be an app module over `dist-tizen/`, but without the Samsung
  signing step its `webapis` access, origin, and CORS behavior can differ,
  which is what `TZ-602` has to measure.

## Revision log

- 2026-11-28 · C · created
- 2026-11-28 · C · SDK CLI section: `tz` replaces `tizen`, hand-built
  project workaround, `tizen/hello/` spike app
- 2026-11-30 · C · SDK CLI: emulator launch on Fedora, and why the test
  certificate fails (expired distributor, Samsung certificate needed)
- 2026-11-30 · C · a Samsung certificate profile installs on the emulator;
  `tz run` takes the package ID
- 2026-11-30 · C · `build-tizen.sh` as built, with the `tz install` file-name quirk
- 2026-11-30 · C · compat gate: Tizen platform code lints at `browserslist.tizen`
  (chrome 94); the Tizen bundle scan is skipped
- 2026-11-30 · C · icons: `assets/tizen/icon.png` at 117x117
- 2026-11-30 · C · TizenBrew module format notes (research only)
