# Tizen device notes

Facts measured on a real Samsung TV. Every entry is signed and dated.
When a note confirms or corrects a **(verify)** item elsewhere, update that
doc too and say so here.

Use synthetic identifiers. Never record a DUID, serial number, IP address,
account, or certificate detail. The model year and Tizen version are
enough.

## Test TV

| Field | Value | By |
|---|---|---|
| Model year | _2023 or 2024 (to confirm)_ | |
| Tizen version | | |
| `navigator.userAgent` (Chromium version) | | |
| Panel resolution / app viewport | | |
| Remote model (pointer or not) | | |

## Spike results

Add one section per spike, headed with its task ID:

```markdown
### TZ-003 · CORS · YYYY-MM-DD · X

- Setup: …
- Result: …
- Consequence for the plan: … (docs updated: …)
```

## Emulator (not a TV)

Measured on the SDK's TV emulator, so it never replaces a TV result.

- 2026-11-30 · C · `sdb capability`: `profile_name:tv`,
  `platform_version:10.0`, `cpu_arch:x86_64`, `secure_protocol:enabled`.
  Install of a test-signed `.wgt` fails with `Invalid certificate chain`;
  see [build-and-packaging.md](build-and-packaging.md#sdk-cli).

## Revision log

- 2026-11-28 · C · created (empty)
- 2026-11-30 · C · emulator section
