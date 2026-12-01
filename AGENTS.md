# AGENTS.md

IPTV player for Samsung Tizen TVs (Tizen 7.0+, Chromium 94). Vanilla
TypeScript (no UI framework), bundled with esbuild and packaged as a Tizen
`.wgt`. It is a **port, with improvements, of
[webOS IPTV Player](https://github.com/lennylxx/webos-iptv-player) by
lennylxx**, not a new project: keep `LICENSE` (Apache-2.0, original
copyright) and `NOTICE` intact, and mention the original only to say where
this work comes from. The port's Tizen id is `TizenIptv1.Iptv`.

Several features were built for one specific IPTV list. A feature that reads
provider naming goes in `docs/provider-tied-features.md` the day it is added.

## Skills

Procedural workflows live in `.agents/skills/` (open Agent Skills format;
`.claude/skills` is a symlink to it). Load the matching skill before acting:

| Skill | Use when |
| --- | --- |
| `feature-review` | A feature is implemented and its tests pass — run it unasked. |
| `commit` | The user asks to commit. |
| `ui-design` | Building or restyling a view, overlay, or component, or reviewing a UI change. |
| `ui-copy` | Adding or changing any user-visible string, naming a feature, or translating. |
| `tizen-device` | Building, installing, or testing on the Tizen emulator or a Samsung TV. |
| `user-choice` | Asking the user to pick, approve, or confirm anything. |

## Key rules

- Modern *APIs* silently break older TVs. `npm run lint` and the build gate
  must pass; never change the esbuild `chrome94` target without reason.
- Render with `morph()` + the `html` template — never `innerHTML =`.
  Interpolate untrusted M3U/XMLTV text only through `html`.
- Every bug fix ships with a regression test that fails without the fix.
- Add a diagnostic event only when a bug report could not show the failure
  without it; no event beats a noisy one.
- Tests and docs use synthetic identifiers only.
- Never hand-edit the version in `tizen/config.xml` (the build writes it from
  `package.json`).
- Only the surface that owns the keys shows a focus ring. Every surface
  owns its focus through a scope on the `Focus` owner stack
  (`src/navigation/focus-scope.ts`): the scope tracks its focused
  `data-key`, and only the owner scope paints its ring, by key, after
  every key, pointer move, push/pop, and `morph()`, so a re-render or a
  virtualized list never loses it. A new modal or overlay registers a
  scope at the right `Tier`, which both routes keys and picks the ring: a
  prompt pushes itself while shown (as `ConfirmationPrompt` does). A
  pushed modal keeps the pointer's hover outside it from the surfaces below.
  A `SpatialNav` only picks and hands its pick to its scope; it never
  paints. ESLint keeps the class behind `setRing()`/`ringsIn()`; the only
  `focus/*` disable is the player OSD's activity listener. Every E2E test
  fails when a key press leaves two rings on screen. Hover never moves the
  keys, except that the tab bar releases them to hovered content; after a
  pointer tab click, `FocusRing.defer()` keeps the content's ring hidden and
  the first key only shows it.
- Never call `scrollIntoView` (ESLint enforces it); the focus scope reveals
  its key.
- Commit only when asked, and only through the `commit` skill.

## Commands

```bash
npm install                    # setup
npm run typecheck              # tsc --noEmit (strict)
npm run typecheck:tests        # unit and E2E tests (tsconfig.test.json)
npm run typecheck:all          # app + tests + benchmarks typecheck
npm run lint                   # stylelint + eslint Chromium 94 compat gate
npm run build                  # typecheck + esbuild bundle into dist/
npm run preview                # build + serve dist-preview/ at http://localhost:3000
npm run dev                    # preview that rebuilds and reloads on save (no typecheck)
npm test                       # vitest run (unit/integration)
npm run test:watch             # vitest watch
npm run test:e2e               # Playwright (desktop Chromium)
npm run test:all               # typecheck + lint + unit + e2e
./build-tizen.sh [--install [target]]  # sign and package the WGT (docs/tizen)
```

Run a single test by file or name:

```bash
npx vitest run src/parsers/m3u-parser.test.ts
npx vitest run -t "parses catchup-source"
```

There is no Prettier/autoformatter, but ESLint + stylelint (`npm run lint`)
and `tsc` strictness are real gates.

## CI

`.github/workflows/build.yml` runs a `check` job (`typecheck:all`,
`npm run lint`, `vitest run`) in parallel with Playwright E2E split across
four `e2e` shards; once both pass, `package` bundles `dist/` and uploads it as
an unsigned zip (CI has no Samsung certificate), attached to the release for
`v*` tags.

## Versioning

`package.json` `version` is the **single source of truth**. The build writes it
into the packaged `config.xml` and the `__APP_VERSION__` constant.

## Architecture

- **Entry `src/app.ts`** — the `App` class instantiates the top-level
  components, owns a `viewStack`, and routes remote-control input.
  `KeyHandler` (`src/navigation/key-handler.ts`) maps key codes
  (`CONFIG.KEYS` plus the platform's keys) to a small `Action` union
  (`up`/`down`/`select`/`red`/… in `src/types.ts`); `App.handleKey` dispatches
  to the active view's `handleAction`.
- **Platform layer** (`src/platform/`) — `platform` is the Tizen
  implementation of `Platform` (`types.ts`): the remote's keys and Back
  (10009), app lifecycle and launch data, the screen saver, and reminder
  delivery. Samsung globals (`window.tizen`, `window.webapis`) are declared in
  `tizen.d.ts` and always feature-detected, so the desktop preview runs
  without them.
- **Views** are plain `<div>`s in `index.html` (`channels`, `player`, `epg`,
  `settings`, `loading`, plus the Xtream `movies`/`series` catalogs and
  `search`) toggled with `show`/`hide` from `src/utils/dom.ts`.
- **Sections & Xtream catalog** — `TabBar` (`src/components/tab-bar.ts`)
  is a hidden left menu of the **Search / Home / Movies / Series / Live /
  Guide / Settings** sections that slides in only while it owns the keys
  (Left off a view's left edge, Back at a section's root, or the pointer
  at the screen's left edge; Back in it is the exit step). It hosts the
  multi-account avatar switcher (`account-switcher.ts`); `App` owns
  section switching. Movies/Series (`movies.ts`, `series.ts`) share the
  browse/grid/detail machinery in `CatalogView` (`catalog-view.ts`) over the
  per-account `xtream-catalog` cache, with a **Continue Watching** resume
  rail. `search.ts` ranks movies and series from the menu, and channels only
  from Live's own search. Movies/Series/Search require an Xtream account;
  M3U-only setups see Live/Guide/Settings.
- **Components** (`src/components/`) own a DOM subtree and re-render through
  `morph()` (`src/utils/morph.ts`), a keyed in-place reconciler fed by the
  `html` tagged template. Reused nodes keep listeners, focus, and scroll, so
  list items carry a stable `data-key`. Build a `Safe` with `` html`…` `` and
  pass it to `morph`; bind listeners once (delegated), not per render.
  `Player` delegates media loading to `PlayerPipeline` (`player-pipeline.ts`)
  and audio/subtitle state to `PlayerTracks` (`player-tracks.ts`). HLS,
  MPEG-TS, and DASH play through the `MseEngine` adapters in
  `src/components/mse/` (hls.js, mpegts.js, Shaka); a direct VOD file plays on
  the `<video>` element itself. `index.html` loads `js/mse-libs.js`, which
  exposes hls.js and mpegts.js as globals, and Shaka loads on demand for DASH.
- **Services** (`src/services/`) expose facades such as `PlaylistService`,
  `EpgService`, `StorageService`, and `ReminderService`. `StorageService`
  keeps boot-critical configuration under `iptv_` localStorage keys and fronts
  durable user records from `idb-user-data`; `idb-cache` owns disposable
  IndexedDB data and `idb-database` owns the shared schema/transactions. A
  localStorage quota error evicts parsed-playlist and stream-MIME caches
  before retrying. Xtream access goes through `createXtreamClient` and the
  IndexedDB-backed `xtream-catalog` cache; `media-probe`, `vod-subtitles`,
  and `ass-subtitles` back the stream-info readout and VOD subtitles.
- **Navigation** (`src/navigation/`) — `SpatialNav` does geometric D-pad
  focus among `[data-focusable]` elements (grouped by
  `[data-nav-container]`); `KeyHandler` also wires pointer and desktop
  mouse/wheel input. `Focus` scopes (`focus-scope.ts`) own the keys and paint
  the owner's ring by `data-key`, repainting it after every `morph()`;
  `FocusRing` (`focus-ring.ts`) shows only the owner's ring and marks the
  owner root `data-ring-owner` and `data-focus-scope` and the hover target
  `data-ring-hover`, which the E2E ring audit reads. `InputMode`
  (`input-mode.ts`) is the keys/pointer mode, written only by `KeyHandler`.
- **Parsers** (`src/parsers/`) — `parseM3U` / `parseXMLTV` are pure
  functions; keep them tolerant of messy real-world feeds.
- **Config** (`src/config.ts`) — `CONFIG` holds key codes, refresh
  intervals, and player/EPG/storage constants. Prefer it over magic numbers.

## Conventions

- **Build-time constants** `__APP_VERSION__`, `__APP_ID__`, and
  `__ENABLE_PSEUDO_LOCALE__` are injected via esbuild `define`. Keep them in
  lockstep across `esbuild.config.mjs`, `vitest.config.ts`,
  `src/globals.d.ts`, and `benchmarks/build-parser-bundle.mjs`.
- **XSS safety.** Channel names, program titles, group titles, and logo URLs
  come from untrusted M3U/XMLTV. Always interpolate them through `html`
  (auto-escapes); wrap only genuinely trusted markup in `raw(...)`. E2E tests
  guard this.
- **TS strictness.** `strict`, `noUnusedLocals`, `noUnusedParameters`,
  `noImplicitReturns` are on — unused symbols fail `typecheck`/CI.
- **Tests** are colocated as `*.test.ts`. Vitest defaults to `node`;
  DOM tests opt in with `// @vitest-environment jsdom` as the **first line**.
  Type a bare `vi.fn()` with its signature (`vi.fn<Options['onSelect']>()`).
- **Synthetic identifiers only — in tests _and_ `docs/`.** No real channel
  names, brands, domains, URLs, audio-track names, or locale-specific
  language codes, in fixtures, log samples, or doc examples. Use
  `http://host/a`, `ch1`/`ch2`, `Track 1/2/3`, `l1`/`l2` (existing
  Alpha/Bravo/Charlie are fine).
- **Logging** uses `createLogger('Tag')` (`src/utils/logger.ts`), giving
  `[Tag]`-prefixed output. Prefer it over bare `console`. Events read
  `event=<area>.<what>` plus `key=value` fields, never URLs, credentials, or
  M3U/XMLTV text, and a test asserts each event.
- **Comments** are sparse — a one-line `//` only for a non-obvious *why*. No
  JSDoc that restates a name. Match the surrounding file's density.
- **American English** in new code, comments, tests, docs, and English UI
  copy (`color`, `behavior`, `canceled`). A technical term keeps its
  standard form: API, protocol, and spec names and existing identifiers
  stay as written.

## Tizen platform gotchas

- **No exotic Unicode *symbols* in UI text.** Uncommon symbols (e.g. `↺`) can
  render as a blank box on the TV's fonts. Use an **inline SVG**
  (`fill: currentColor`), as the EPG replay indicator does.
- **Only registered keys fire.** Keys beyond the arrows, OK, and Back reach
  the page only after `tizen.tvinputdevice` registers them by name; the
  platform layer does this at boot (`src/platform/tizen/keys.ts`).
- **Back is key code 10009**, and the shared key table has no Back of its
  own; Escape stands in on the desktop.
- **The pointer remote fires normal mouse events.** Drive pointer activation
  from a `click` listener local to the component, not `mouseup`. Components
  that self-activate mark their root `data-self-activate` so the global click
  handler in `key-handler.ts` doesn't double-fire `select`.
- **Test on a real TV before announcing a behavior.** The emulator misses
  codec, memory, and key differences; `docs/tizen/device-notes.md` records
  what was measured where.

## Workflow

- Prefer small, surgical changes that fit the existing architecture over a
  new state container, UI framework, or ad hoc pattern.
- When changing UI behavior, preserve the remote-control and desktop-preview
  experience; keep key handling, focus navigation, and view transitions
  consistent with the `App`/`KeyHandler`/component flow.
- When changing parsers or services, add or update the colocated tests for
  the touched module.
- **Every bug fix ships with a regression test** — whether the bug came from
  a review, the user, or anywhere else. Add the narrowest test that covers
  it (unit where possible, E2E for UI or focus behavior), and confirm it
  fails without the fix and passes with it.
- **Done** means `npm run typecheck`, `npm run typecheck:tests`,
  `npm run lint`, and the relevant tests pass. Then run the
  `feature-review` skill for any finished feature.
- **Git:** commit directly to `main`, only when asked, via the `commit`
  skill — scoped tests first, user-approved message, lines ≤ 72, no trailers.
