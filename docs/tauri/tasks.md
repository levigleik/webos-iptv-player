# Tauri v2 task board

All tasks are open. Follow the [architecture](architecture.md) and attach
results from the [validation matrix](validation.md) when closing a task.
The first decision point is D3. Resolve playback feasibility before
investing in desktop integrations.

| Done | ID | Depends on | Work and acceptance criteria |
| --- | --- | --- | --- |
| [ ] | D0 | — | Record baseline build, test and preview results for the current revision. Prepare synthetic sources and record expected tracks, durations and guide entries. |
| [ ] | D1 | D0 | Add the desktop esbuild target, platform adapter and test configuration. Verify isolated output, the desktop platform ID and no startup wait for TV services. |
| [ ] | D2 | D1 | Set up Rust, Windows build tools, WebView2 and Tauri v2. Open the same UI in development and in a packaged build with the server stopped. Verify the local window permissions. |
| [ ] | D3 | D2 | Run M1–M4 in the installed app. Record first frame, audio, seek and failures. Decide which transport or decoder work is required. Block release on baseline failures. |
| [ ] | D4 | D3 | Exercise M5–M6. Implement only the transport changes justified by the results. Verify cancellation, request limits, redirect handling and cleanup. Record unsupported cases. |
| [ ] | D5 | D2 | Integrate keyboard, mouse, resize, full screen and shutdown. Pass U1–U2 with a single focus owner and no residual playback. |
| [ ] | D6 | D3 | Add local M3U selection, remote sources and account persistence. Review secret handling, cache separation and recovery. Pass S1–S3. |
| [ ] | D7 | D4, D5, D6 | Verify guide, catalog, search, parental controls and resume end to end. Hide unavailable TV features. Pass U3 and repeat the media matrix after integration. |
| [ ] | D8 | D7 | Add a Windows CI job, build an internal installer, test upgrade and recovery, and rerun TV gates. Record artifact version, checksum and support limits. |
| [ ] | D9 | D8 | Verify signing and release procedure, publish support notes and enable desktop distribution separately. Require a successful clean install and upgrade on a second machine. |

## After the first release

Repeat D2–D8 per additional OS. Prioritize based on the measured gaps.
Track native decoding, background reminders, TV data transfer and automatic
updates as independent proposals with their own acceptance tests.
