# Tizen hello spike

A throwaway app for the phase-0 spikes in
[docs/tizen/tasks.md](../../docs/tizen/tasks.md): `TZ-001` (device facts),
`TZ-002` (sideload), and `TZ-004` (key codes). It shows the user agent,
the Tizen version, the model, MSE and AVPlay availability, and the
supported keys. It logs every key press and `visibilitychange`. Back
twice exits.

It is not the IPTV app. The real Tizen build comes from
`esbuild.config.mjs --platform=tizen` (`TZ-202`).

## Package

```bash
TZ=~/.tizen-extension-platform/server/sdktools/data/tools/tizen-core/tz
cd tizen/hello && $TZ pack      # -> Debug/hello.wgt
```

Without a Samsung signing profile, `tz pack` signs with the SDK's
default test certificate. That installs on an emulator, but not on a real
TV. For a TV, create a Samsung certificate with the TV's DUID first (see
[build-and-packaging.md](../../docs/tizen/build-and-packaging.md#certificates)),
make it the active profile (`$TZ security-profiles set-active`), and pack
again.

## Install and run

With the TV in Developer Mode and connected (`sdb connect <tv-ip>`):

```bash
$TZ install -p Debug/hello.wgt
$TZ run -p IptvHello1.Hello
```
