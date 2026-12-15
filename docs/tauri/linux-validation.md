# Linux checks for shared code

Validation ran in WSL Ubuntu 24.04 x64 with Node 22.24.0 and npm 10.9.9.
The temporary snapshot used the `codex/tauri` worktree based on `d649f20`,
with Git-normalized line endings and with local credentials excluded.
The Windows playback and installer checks are tracked separately in
the [validation matrix](validation.md).

| Check | Result |
| --- | --- |
| `npm ci` | Passed. |
| `npm run typecheck:all` | Passed for the app, tests, service and benchmarks on both snapshots. |
| `npm run lint` | Passed on both snapshots. |
| `npm run build`, `npm run build:tizen`, `npm run build:desktop` | All three frontend targets passed. The webOS build passed the Chromium 53 compatibility scan. |
| `npm run test:desktop` | 6 passed. |
| `npm run test:e2e:desktop -- --workers=1` | 1 passed on the refreshed snapshot. |
| `npm test -- --maxWorkers=4` | After updating the webOS capability assertion, 4,749 passed, 4 skipped and 2 reached the 5-second timeout in the unchanged large-catalog picker. |
| Shared Settings and legacy CSS Playwright sample | 99 passed, 6 skipped and 17 failed. |

A focused run reproduced a 5-second large-catalog timeout on the original
revision and on the worktree with identical picker code and tests. A
second picker case also reached that timeout on the worktree. The
stream-proxy timeout from the first full run passed in focused runs on
both snapshots. The focused application and service run passed all 57
tests after the webOS assertion update when Vitest was given a 20-second
per-test limit. The two picker cases took 6.7 and 9.0 seconds.

The shared browser sample covers `e2e/legacy-fallbacks.spec.ts` and
`e2e/settings.spec.ts` in Chromium and the Chromium 53 simulation. An
independent run of the original revision reproduced nine of the failures
in the same browser projects, covering flex gap, Save navigation,
localized sidebar layout and hover behavior. The scroll-wheel case
passed on the baseline and failed on the refreshed snapshot with
different worker loads. Other shared browser failures still need baseline
comparison. The desktop browser smoke passed on the refreshed snapshot
that includes the canvas and dev-server review fixes.
