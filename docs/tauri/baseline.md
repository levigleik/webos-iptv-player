# Desktop migration baseline and fixtures

The branch started at `d649f20bbbf6fd5fa709089f6fdd0126dfec2a8e`.
The baseline used a separate export of that revision on Windows x64.

| Check | Result |
| --- | --- |
| `npm ci` | Passed with npm 12.2.2. |
| `npm run typecheck:all` | Passed. |
| `npm run lint` | Passed. |
| `npm run build` | Passed, including the Chromium 53 bundle gate. |
| `npm run build:tizen` | Passed. |
| `npm test` | With Node 22.21.1 and four workers, 4,747 passed, 4 skipped and 4 failed. With Node 26.13.1 and four workers, 4,748 passed, 4 skipped and 3 failed. |
| Browser preview | Playwright reached both baseline servers with PowerShell environment variables set before launch. The Tizen preview command in the Playwright configuration uses POSIX environment assignment and fails when Playwright starts it through Windows Command Prompt. |
| `npm run test:e2e` | The Windows run reached case 1015 of 1196 before its processes stopped. It had reported 188 failures by case 971. Chromium 156.0.8078.4. Partial log: `%TEMP%/iptv-tauri-baseline-d649f20/baseline-e2e.log`. |

Three unit failures repeated on both runtimes. They came from `scripts/eslint-focus-rules.test.mjs`
(a suppression line with trailing CR), `scripts/tv-diag.test.mjs`
(the native preview test uses POSIX shell executables as stubs), and
`scripts/tv-input.test.mjs` (Windows exposed mode `0666` where the test
expected POSIX mode `0600`). The live category picker case "toggles an
off-window row and Select all covers every category" timed out after
five seconds in the Node 22 run and in an isolated repeat. It passed
in isolation with a 15-second timeout override.

Two browser failures repeated twice in each of the Chromium and
Chromium 53 simulation projects with a single worker. The collection
management remove icon exceeded its 1 px alignment tolerance. The
channel customization test could not find the edit hints after the
Yellow key. Both were reproduced on the starting revision.

To reproduce the Windows preview setup, run each server from the
baseline revision in its own PowerShell session.

```powershell
node esbuild.config.mjs --preview
$env:PREVIEW_PORT = '38381'
node scripts/serve.mjs
```

```powershell
node esbuild.config.mjs --platform=tizen
$env:PREVIEW_DIR = 'dist-tizen'
$env:PREVIEW_PORT = '3001'
node scripts/serve.mjs
```

Run Playwright in a third shell with `$env:PREVIEW_PORT = '38381'`.
The local Playwright configuration reuses the running preview servers.
The active baseline run kept its log at
`%TEMP%/iptv-tauri-baseline-d649f20/baseline-e2e.log`.

## Run the loopback fixtures

Put FFmpeg with libx264 and libx265 on PATH or set `FFMPEG` to the
executable path. These scripts use only generated audio, video and
account data. The generated files live under the ignored `test-output`
directory.

```powershell
node scripts/tauri-generate-fixtures.mjs
node scripts/tauri-serve-fixtures.mjs
```

Both scripts accept a generated media directory as their first argument.
The server also accepts a base port as its second argument. The default
base port is 38380. Use `http://127.0.0.1:38380` as the fixture origin.
The receiver for cross-origin redirects listens one port higher.

For the local M3U test, save `/sources.m3u` to a file, then select it
from the native dialog. For a remote source, use its full URL. Configure
`/guide.xml` on the same origin if a guide URL is needed. The guide has
five matching channel IDs from `ch1` through `ch5`. Each has a
`Current` entry for the current UTC hour and a `Next` entry for the
following hour. Use the fixture origin as the Xtream server URL with
synthetic credentials `u1` / `p1` or `u2` / `p2`. Both accounts
have the same live lineup, distinct `Movie 1` / `Movie 2` and
`Series 1` / `Series 2` catalog names, and one episode.

| Case | Channel and path | Expected media |
| --- | --- | --- |
| M1 | Alpha, `/hls.m3u8` | Live 640 × 360 H.264 with AAC Track 1 at 440 Hz, AAC Track 2 at 660 Hz, and WebVTT Track 3 with numbered captions. |
| M2 | Bravo, `/stream.ts`, then Charlie, `/disconnect.ts` | Paced 640 × 360 H.264 and AAC. Charlie's connection closes after 8 seconds. |
| M3 | Delta, `/dash.mpd` | 24-second clear DASH VOD with 640 × 360 and 320 × 180 H.264 representations plus AAC. |
| M4 | Echo, `/direct.mp4` | 24-second 640 × 360 H.264 and AAC. Byte-range requests return HTTP 206. |

FFmpeg 9.1 generated the baseline assets. FFprobe verified the tracks,
resolutions and durations over HTTP. A separate HTTP smoke check
verified a 100-byte MP4 range, the playlist, the guide, the two Xtream
catalogs, rejected unauthenticated Xtream access, the expected live
TS disconnect and a clean subsequent request. The app's native
playback and installed-build checks are tracked in the
[validation matrix](validation.md).

## Transport fixtures

Import `/transport/sources.m3u` for a playlist with the seeded header,
cross-origin redirect, no-CORS video and malformed manifest channels.
Test metadata against the M3U paths directly.

| Path | Expected fixture behavior |
| --- | --- |
| `/transport/no-cors.m3u`, `/transport/no-cors.mp4` | Valid HTTP metadata and media responses without CORS headers. |
| `/transport/required-header.m3u8` | The HLS master, renditions and segments require `X-Fixture-Token: test-token`. Missing headers return HTTP 403. |
| `/transport/redirect.mp4` | Same-origin HTTP 302 to the baseline MP4. |
| `/transport/cross-origin.mp4` | HTTP 302 to the receiver on the next port. The target returns HTTP 400 if it receives `Authorization`, `Cookie` or `X-Fixture-Token`. Otherwise it serves the baseline MP4. |
| `/transport/https.mp4` | HTTP 302 to the optional HTTPS server two ports above the base port. |
| `/transport/slow.m3u` | Waits 30 seconds before sending the playlist. |
| `/transport/oversized.m3u`, `/transport/oversized-chunked.m3u` | Synthetic 512 MiB responses with and without a declared length. |
| `/transport/malformed.m3u8` | HLS response with invalid duration fields. |

To start HTTPS on the same loopback interface, generate a one-day
synthetic certificate with OpenSSL and use the existing fixture
directory. Set the environment variables in the shell that starts the
server.

```powershell
$fixtureDirectory = Join-Path $PWD 'test-output/tauri-fixtures'
$env:TAURI_FIXTURE_TLS_KEY = Join-Path $fixtureDirectory 'fixture-key.pem'
$env:TAURI_FIXTURE_TLS_CERT = Join-Path $fixtureDirectory 'fixture-cert.pem'
openssl req -x509 -newkey rsa:2048 -nodes -days 1 -subj '/CN=127.0.0.1' -addext 'subjectAltName=IP:127.0.0.1' -keyout $env:TAURI_FIXTURE_TLS_KEY -out $env:TAURI_FIXTURE_TLS_CERT
node scripts/tauri-serve-fixtures.mjs
```

The HTTPS server uses the certificate only for the fixture. For a
client-only trust check, run
`curl.exe --cacert $env:TAURI_FIXTURE_TLS_CERT --head https://127.0.0.1:38382/direct.mp4`.
The HTTPS listener leaves OS trust unchanged. Record the build's behavior
with the synthetic certificate separately from a test with trusted TLS.

HTTP smoke checks covered MIME and range responses, missing headers,
header propagation through HLS children, credential detection by the
redirect receiver, cancellation of the slow and chunked responses,
declared oversize and the malformed manifest response. HTTPS returned
HTTP 200 when verified with the fixture certificate.

## 4K qualification inputs

Generate one 612-second SDR clip per run. Choose `h264`, `hevc` or
`hevc10` and `30` or `60` fps. Set aside enough disk space for the
clips before encoding the matrix. Each clip targets 35 Mb/s and takes
several minutes to encode, depending on the machine.

```powershell
node scripts/tauri-generate-fixtures.mjs test-output/tauri-fixtures hevc10-60
```

Use `/hevc10-60.mp4` on the fixture origin for this example. Run the
default generation first to create the baseline media used by the
server. Hardware decoding, frame drops and input latency require the
installed-build runs in the [native playback plan](native-playback.md).
