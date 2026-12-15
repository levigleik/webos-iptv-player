# Desktop validation and release

Run each case with synthetic data. Compare the browser preview, Tauri dev
and the installed application. Use the installed result for release
decisions. Record the revision, OS, WebView version, fixture ID, selected
engine, expected and observed behavior, and any sanitized error code.
These are planned checks. No desktop results have been collected.

## Acceptance matrix

| ID | Exercise | Pass condition |
| --- | --- | --- |
| M1 | HLS live with alternate audio and WebVTT | First frame and sound, switch tracks, disable subtitles, change channels repeatedly without overlapping audio. |
| M2 | Live MPEG-TS with a simulated disconnect | Playback starts, interruption recovers or reports a bounded error, another channel starts cleanly. |
| M3 | Clear DASH VOD | Lazy player loads from packaged assets, seeks and resumes after restart. |
| M4 | Direct MP4 with byte ranges | Start, pause, seek near the end and replay. Record time to first frame for M1–M4 on the same machine. |
| M5 | Separate HTTP and HTTPS fixtures, missing CORS headers, redirects and required request headers | Record metadata and media outcomes separately. Supported cases play. Unsupported cases end with a clear error and no retry loop. |
| M6 | Slow responses, oversized input, malformed manifests and cross-origin redirects | Cancellation releases resources, stale requests cannot replace the active stream and credentials stay with the configured origin. |
| U1 | Keyboard and mouse across menu, search, modal and player | One focus owner, editable text, correct Back behavior and no double activation. |
| U2 | Resize, full screen, minimize, restore and close during playback | Controls remain reachable, Escape unwinds one layer at a time, progress survives and no process holds the stream open. |
| U3 | Two accounts, guide, search, restricted content, movies and series | Listings match fixtures, parental controls apply, account switches isolate progress and TV-only setup is absent. |
| S1 | Pick, cancel, reopen and delete a local playlist | Cancel preserves prior state. Reopening works after moving the original file. Deletion removes the app copy. |
| S2 | Refresh remote M3U, XMLTV and Xtream, clear cache, then restart offline | Credentials stay out of logs. Favorites, settings and watch history remain intact. Network failures allow retry. |
| S3 | Upgrade an installed profile, interrupt migration and test recovery | Restore a consistent profile, reopen the same account and verify favorites and playback position. |

## Automation

- Keep the repository checks green with `npm run typecheck:all`,
  `npm run lint`, `npm test`, `npm run test:e2e`, `npm run build` and
  `npm run build:tizen`. Keep the existing TV packaging jobs independent.
- Add Vitest coverage for desktop adapter behavior and failure paths.
  Run browser navigation tests against the desktop frontend as well.
  Verify packaged media and native dialogs in an installed application.
- Add Rust formatting, Clippy and unit tests for command validation,
  timeouts, redaction and cleanup. Run the Windows build from a clean
  checkout using locked dependencies. Inspect packaged assets for TV
  files, development endpoints and embedded credentials.

## Release and recovery

1. Build an internal [Windows NSIS installer](https://v2.tauri.app/distribute/windows-installer/).
   Decide how to provision WebView2 based on clean-machine tests with
   and without network access. Document the prerequisites and failure path.
2. Install as a standard user, launch without a dev server, run the matrix,
   upgrade from the previous test installer and verify uninstall behavior.
   Preserve a pre-upgrade synthetic profile for the recovery drill.
3. Sign release artifacts in a protected job, verify the signature and
   checksum, then distribute through a separate desktop release step.
4. If a regression reaches users, pause desktop distribution. Restore
   the last compatible installer only after verifying schema compatibility.
   For incompatible data, ship a forward repair or restore a verified
   backup with user consent. Leave TV releases untouched.
