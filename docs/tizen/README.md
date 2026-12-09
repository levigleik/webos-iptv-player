# Samsung Tizen port

This folder plans the port of the IPTV player to Samsung TVs running
Tizen. It is written for any AI agent or human who picks up a task: read
this page, then [tasks.md](tasks.md), then the doc the task links to.

**Status (2026-11-30):** phases 1 and 2 are done, and most of phase 3 and
the build side of phase 4 are in place. The app builds as a `.wgt`, installs
and runs on the SDK's TV emulator, and plays HLS, TS, and DASH there through
the MSE engines. Nothing has run on a real TV yet, so every device result in
[device-notes.md](device-notes.md) that says "emulator" still needs one run
on a TV. The webOS app stays the primary target, and every change the port
makes must keep the webOS build, lint gate, and tests green.

## Goal

Ship the same app (UI, navigation, M3U/XMLTV/Xtream, EPG, Movies/Series,
search, parental controls, i18n) as a signed `.wgt` for Samsung TVs from
the repository the webOS app already lives in.

- **Minimum target:** Tizen 7.0 (2023 TVs, Chromium 94). Older Tizen
  versions are out of scope; see [decisions.md](decisions.md#d-003).
- **Distribution:** sideload with a Samsung certificate, plus a
  TizenBrew package. No Samsung Store submission.
- **Playback:** MSE (hls.js, mpegts.js, Shaka) for the MVP only. A native
  Samsung **AVPlay** engine follows the MVP and becomes the default
  engine on Tizen.

## Docs in this folder

| Doc | What it covers |
|---|---|
| [tasks.md](tasks.md) | The task board: every task, its status, owner signature, dependencies, and acceptance criteria. **Start here to pick work.** |
| [decisions.md](decisions.md) | Decision log. Read before proposing a different approach. |
| [architecture.md](architecture.md) | The platform layer (`src/platform/`), the `__PLATFORM__` build split, and every webOS coupling point that must move behind it. |
| [platform-reference.md](platform-reference.md) | Tizen facts: versions, APIs, privileges, remote key codes, and a webOS→Tizen equivalence table. |
| [build-and-packaging.md](build-and-packaging.md) | `config.xml`, the Tizen esbuild target, `build-tizen.sh`, certificates, Developer Mode, install, TizenBrew. |
| [input-and-lifecycle.md](input-and-lifecycle.md) | Remote keys, Back and exit, visibility, launch data, screen saver. |
| [playback-mse.md](playback-mse.md) | MVP playback through hls.js, mpegts.js, and Shaka. |
| [playback-avplay.md](playback-avplay.md) | The post-MVP AVPlay engine design. |
| [avplay-api.md](avplay-api.md) | AVPlay API notes, state machine, gotchas, and a device checklist. |
| [features-and-services.md](features-and-services.md) | Feature parity: what the MVP keeps, hides, or replaces, and the plan for each webOS-only feature. |
| [tooling-and-testing.md](tooling-and-testing.md) | Device scripts, debugging, unit and E2E test strategy, CI. |
| [device-notes.md](device-notes.md) | Log of facts measured on a real Samsung TV. |

Anything marked **(verify)** comes from Samsung documentation or general
knowledge and has not been confirmed on a TV. The phase-0 spikes in
[tasks.md](tasks.md#phase-0--device-spikes) confirm or correct those items
and record the results in [device-notes.md](device-notes.md).

## Agent protocol

Several AI agents work on this plan. Each one signs its work with a letter:

| Letter | Agent |
|---|---|
| **C** | Claude (Anthropic) |
| **G** | Gemini (Google) |
| **O** | OpenAI (ChatGPT / Codex) |
| **D** | DeepSeek |

A human contributor signs with their initials.

### Picking and finishing a task

1. Open [tasks.md](tasks.md) and pick a `todo` task whose dependencies
   are all `done`. Tasks flagged **TV** need a Samsung TV in Developer
   Mode. Without one, pick a task without that flag.
2. Claim it: set its status to `wip:X` (your letter) and the date in the
   phase table, for example `wip:G 2026-12-02`. Hold only one `wip` task
   at a time.
3. Read the doc the task links to and the files it lists. Follow
   [AGENTS.md](../../AGENTS.md) and the skills it names, which apply
   unchanged: `legacy-engine` for compat, `ui-copy` for strings,
   `ui-design` for UI, and so on.
4. Do the work. A task is done when:
   - its acceptance criteria hold;
   - the repo's "Done" gates pass (`npm run typecheck`,
     `npm run typecheck:tests`, `npm run lint`, and the scoped tests);
   - the webOS build is unaffected;
   - a **TV** task's on-device check passed and is logged in
     [device-notes.md](device-notes.md).
5. Close it: set the status to `done:X`, and append a line to the
   [progress log](tasks.md#progress-log):
   `YYYY-MM-DD · X · TZ-nnn · one-line summary`.
6. If you can't finish, set the status to `blocked` and log why, so the
   next agent knows where to start.

### Keeping the docs true

- When you learn something that contradicts a doc (an API behaves
  differently, a plan doesn't fit the code), fix the doc in the same
  change. Then add a line to that doc's **Revision log** at its bottom:
  `YYYY-MM-DD · X · what changed`.
- A new decision, or a reversal of one, goes into
  [decisions.md](decisions.md) as a signed entry. Don't silently rewrite an
  old entry; supersede it.
- A new task goes into [tasks.md](tasks.md) with the next free ID in its
  phase, and the signature of the agent who added it in the "Added by"
  note.

### Repo rules that still apply

- Commit only when the user asks, and only through the `commit` skill.
- Synthetic identifiers only in docs and tests (`http://host/a`,
  `ch1`/`ch2`, `Track 1`).
- Every bug fix ships with a regression test.
- American English in code, comments, and docs.

## Revision log

- 2026-11-28 · C · created
- 2026-11-30 · C · status paragraph: what is done and what still needs a real TV
