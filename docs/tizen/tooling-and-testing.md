# Tizen tooling and testing
> **Port notes.** Written while the repository still had an LG webOS target.
> "webOS" here means the original project this app was ported from; that
> target and its code are gone. Commands and paths in [README.md](../../README.md)
> and [AGENTS.md](../../AGENTS.md) are current; this page may describe the plan
> as it was.

## Device scripts: `scripts/tizen.sh`

A sibling of `scripts/tv.sh` with the subcommands that make sense on
Tizen. Device selection: `TIZEN_DEVICE=<ip:port or sdb serial>`.

| Subcommand | Implementation |
|---|---|
| `install <wgt>` | `tizen install -n <wgt> -t <device>` |
| `launch` / `restart` | Close if running, then `tizen run -p <app id> -t <device>` |
| `inspect` | `sdb shell 0 debug <app id>` prints a debug port. Then `sdb forward tcp:<port> tcp:<port>` **(verify)**. Prints the local CDP URL. |
| `logs` | Reuses `scripts/cdp-logs.mjs` against the forwarded port |
| `eval '<js>'` | Reuses `scripts/tv-eval.mjs` logic against the forwarded port |
| `diag` | Reuses `scripts/tv-diag.mjs` (redaction included) |
| `capt` | CDP `Page.captureScreenshot`. Note: an AVPlay plane may not appear in it **(verify)**. |
| `key <name>` | `sdb shell` key injection if the TV allows it **(verify)**, otherwise CDP `Input.dispatchKeyEvent` |

`scripts/cdp-client.mjs` today resolves the TV from `ares-setup-device`
and falls back to `ares-inspect`. `TZ-501` adds an explicit
`--port`/`--host` mode, so the Tizen script can hand it the forwarded
port without the ares lookup.

Spike `TZ-007` checks this flow by hand first and records the exact
commands in [device-notes.md](device-notes.md).

## Skill: `tizen-device`

`TZ-505` adds `.agents/skills/tizen-device/SKILL.md` (frontmatter `name`
and `description` with a "Use when…" trigger, like `webos-device`). It
covers Developer Mode, the certificate profile, `build-tizen.sh --install`,
`scripts/tizen.sh`, and when a TV is required. It also adds the skill to
the AGENTS.md skills table.

## Unit tests (vitest)

- `src/platform/tizen/*.test.ts` use jsdom and install fake `tizen` and
  `webapis` globals from one shared helper,
  `src/test/fake-tizen.ts`:
  - `tizen.tvinputdevice` records `registerKey`/`registerKeyBatch` and
    serves `getSupportedKeys()` from a fixture.
  - `tizen.application.getCurrentApplication()` returns `exit`/`hide`
    spies and a configurable `getRequestedAppControl()`.
  - `webapis.appcommon.setScreenSaver` is a spy.
  - `webapis.avplay` (phase 7) is a scripted fake: it records calls,
    enforces the state machine, throws `InvalidStateError` on a wrong
    state, and lets the test fire listener callbacks.
- Platform-layer refactors (phase 1) keep the existing webOS tests green.
  They are the proof that webOS behavior didn't change.
- Tests import `src/platform/tizen/*` directly. The default alias stays webOS.
- Follow the repo rules: `// @vitest-environment jsdom` first line, typed
  `vi.fn<...>()`, synthetic identifiers.

## E2E (Playwright)

- New project `tizen-sim` in `playwright.config.ts`. It serves a
  `preview:tizen` build (`--platform=tizen --preview`), injects the fake
  `tizen`/`webapis` globals through `addInitScript` (the same pattern as
  the inline `FakePalmServiceBridge` in `e2e/luna-playback.spec.ts` and
  `e2e/startup.spec.ts`), and dispatches Tizen key codes (Back 10009).
- Start small: boot, section navigation, Back-at-root exit (asserts
  `exit()` was called), Settings with the service blocks hidden, and MSE
  playback start with `neuterVideo`.
- The shared fixture in `e2e/helpers.ts` keeps its focus-ring audit. The
  two-rings rule applies to Tizen too.
- Don't run the whole suite on the new project. Tag the Tizen specs and
  run them with `-g`, per CLAUDE.md's testing scope.

## Lint and compat gates

- Shared code: unchanged Chromium 53 gates ([D-004](decisions.md#d-004)).
- `src/platform/tizen/**` and `src/components/avplay/**`: an ESLint
  override with `browserslist` `chrome 94` for `compat/compat`, and
  globals for `tizen`/`webapis`. Their types live in
  `src/platform/tizen/tizen.d.ts`, hand-written and limited to the calls
  used.
- Stylelint: no change. Tizen CSS lives in the same files, and the legacy
  fallbacks stay inert.

## CI (`.github/workflows/build.yml`)

`TZ-504` adds a `package-tizen` job after `check` and `e2e`:

1. `node esbuild.config.mjs --platform=tizen`.
2. Zip `dist-tizen/` as an **unsigned** artifact. CI has no Samsung
   certificate ([D-005](decisions.md#d-005)).
3. On `v*` tags, attach the zip to the GitHub release next to the `.ipk`.

The `check` job also runs `typecheck` for the Tizen alias, either with a
second tsconfig or a `--platform=tizen` typecheck step, so a broken Tizen
implementation fails CI.

## Revision log

- 2026-11-28 · C · created
- 2026-11-30 · C · `tizen-sim` serves `dist-tizen/` on :3001 via `PREVIEW_DIR`; the fakes are `src/test/fake-tizen.ts` (unit) and `e2e/tizen/fake-tizen.ts` (E2E)
