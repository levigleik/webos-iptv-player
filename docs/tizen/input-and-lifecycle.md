# Input and lifecycle on Tizen
> **Port notes.** Written while the repository still had an LG webOS target.
> "webOS" here means the original project this app was ported from; that
> target and its code are gone. Commands and paths in [README.md](../../README.md)
> and [AGENTS.md](../../AGENTS.md) are current; this page may describe the plan
> as it was.

## Remote keys

- **Registration.** Arrows, OK (13), and Back (10009) always arrive.
  Everything else must be registered once at boot, in
  `platform.keys.register()`, called from `KeyHandler` setup:

  ```ts
  tizen.tvinputdevice.registerKeyBatch([
    'ColorF0Red', 'ColorF1Green', 'ColorF2Yellow', 'ColorF3Blue',
    'MediaPlay', 'MediaPause', 'MediaPlayPause', 'MediaStop',
    'MediaRewind', 'MediaFastForward', 'ChannelUp', 'ChannelDown',
    '0', '1', '2', '3', '4', '5', '6', '7', '8', '9', 'Info',
  ]);
  ```

  Register only keys the TV reports in `getSupportedKeys()`. One unknown
  name can make the whole batch fail **(verify)**, so fall back to
  registering keys one at a time, each in its own `try`.
- **Codes.** Match the codes `getSupportedKeys()` returns, not hard-coded
  guesses ([platform-reference.md](platform-reference.md#remote-key-codes)).
  Map them onto the existing `Action` union in `src/types.ts`. The color and
  basic media codes already match `CONFIG.KEYS`. Channel up/down and
  `MediaPlayPause` need new mappings. Play-pause maps to the toggle the
  player already uses for OK.
- **Back.** Only `platform.keys.isBack(e)` knows the code (461 on webOS,
  10009 on Tizen, Esc in the preview). Every direct
  `e.keyCode === CONFIG.KEYS.BACK` comparison in components moves to one
  `isBackKey(e)` helper ([architecture.md](architecture.md#webos-coupling-points-to-move)).
  Add Back to `INPUT_PASSTHROUGH_KEYS` the same way.
- **Exit key (10182).** The system handles it. Never register or
  intercept it.
- **No pointer.** Recent Samsung remotes have no pointer. Keycodes 1536/1537
  never fire, and `InputMode` stays in keys mode unless a USB mouse moves.
  Nothing to build. Just confirm in `TZ-306` that no hover-only path is
  left without a key path.

## Back at the root and exiting

`App` already shows an "exit?" toast on the first Back at a section root
and exits on the second Back within 3 s. On Tizen, `exitApp()` keeps
flushing user data and then calls `platform.lifecycle.exit()`, which runs
`tizen.application.getCurrentApplication().exit()`. `window.close()`
does not close a Tizen app.

## Visibility, suspend, and resume

- `visibilitychange` fires when the user presses Home or switches apps
  **(verify)**. The app's existing handlers in `src/app.ts` (parental
  lock, preview suspend, `flushUserData('background')`) and in
  `src/components/player.ts` work unchanged.
- The webOS-only parts of those handlers (stop or start the bundled service,
  Luna teardown and `lunaRestore`) are skipped by capability.
- MSE playback (measured, `TZ-303`): the TV pauses the element before
  `visibilitychange` hidden, but mpegts.js keeps buffering, so a live
  stream would resume far behind its edge. `Player.suspend()` treats an
  MSE live stream the user did not pause as playing, which destroys the
  pipeline, and `resume()` reloads it at the live edge. A movie on the
  native element resumes in place.
- AVPlay (post-MVP) needs `avplay.suspend()` on hidden and
  `avplay.restore()` on visible ([avplay-api.md](avplay-api.md#lifecycle)).
- IndexedDB: `idb-database.ts` already reconnects on `db.onclose`. Verify
  that Tizen keeps the connection across suspend.

## Launch and relaunch data

On webOS, reminders relaunch the app with
`{ reminderChannelKey }` in `PalmSystem.launchParams` (cold start) or in
the `webOSRelaunch` event detail. On Tizen:

- **Cold start:** read
  `tizen.application.getCurrentApplication().getRequestedAppControl()`.
  Its `appControl.data` is an array of `{ key, value: string[] }`.
  `platform.lifecycle.coldLaunchParams()` converts it into the object shape
  `ReminderService.parseReminderChannelKey()` already accepts.
- **Relaunch while running:** Tizen re-delivers the app control when the
  app is launched again. Whether it arrives as an `appcontrol` window
  event or only through `visibilitychange` plus a fresh
  `getRequestedAppControl()` is spike `TZ-008` **(verify)**.
  `platform.lifecycle.onRelaunch()` hides that difference.
- In the MVP nothing relaunches the app with data, because reminders are
  in-app only. Build the conversion now anyway, so `TZ-803` (`tizen.alarm`)
  just works.

## Screen saver

During playback, call
`webapis.appcommon.setScreenSaver(webapis.appcommon.AppCommonScreenSaverState.SCREEN_SAVER_OFF)`,
and turn it back `ON` when playback stops, pauses, or the app hides. Expose
it as `platform.system.setScreenSaverAllowed(allowed)` and call it from
the player's play, pause, and stop transitions. It is a no-op on webOS,
which handles this itself.

## Revision log

- 2026-11-28 · C · created
- 2026-12-01 · C · measured MSE suspend and resume on the TV
