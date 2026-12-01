<div align="center">
  <img src="assets/icon.svg" alt="Tizen Open IPTV icon">
  <h1>Tizen Open IPTV</h1>
  <p>An IPTV player for Samsung Tizen TVs. Supports M3U playlists, Xtream Codes accounts, XMLTV program guides, and catch-up/timeshift playback.</p>
  <p><strong>A port with improvements of <a href="https://github.com/lennylxx/webos-iptv-player">webOS IPTV Player</a> by lennylxx, not a new project.</strong></p>
</div>

## Credits: this is a port

Tizen Open IPTV is a port, with improvements, of
[webOS IPTV Player](https://github.com/lennylxx/webos-iptv-player), written
by **lennylxx** for LG webOS TVs. The application, its architecture, and most
of its code come from that project, and all credit for the base belongs to its
author. This port moves it to Samsung Tizen, keeps the original's
[Apache-2.0](LICENSE) license and copyright notice, and adds the changes
listed in [NOTICE](NOTICE). The original author does not endorse or maintain
this port: report problems here, not there.

If you own an LG TV, use the original project.

## What this port changes

**Platform**

- Targets **Samsung Tizen 7.0 and newer** (2023 and later TVs, Chromium 94),
  and nothing else. The LG webOS target, its Node.js service, and its
  Chromium 53 compatibility layer were removed.
- Plays HLS, MPEG-TS, and DASH through the page's own engines (hls.js,
  mpegts.js, and Shaka) and plain files through the `<video>` element.
- Registers the Samsung remote's keys, keeps the screen saver off while a video
  plays, reads the launch data of the app, and resumes a live stream at its
  edge after the app was in the background.

**Features added to the original**

- A **Home** screen and a hidden left **section menu** (Search, Home, Movies,
  Series, Live, Guide, Settings).
- **Movies and Series** browsed by a category column with a filter panel,
  movie and series detail pages like a streaming app, **More like this**, the
  **Versions** row, and **Skip intro** for episodes.
- **Search** that works from the menu for movies and series, collapses copies
  of one movie, and stays fast on TVs with little memory: one request per
  catalog, read in the background and saved in a compact form.
- A per-account **Program Guide** switch, a **Hide Arabic titles** filter,
  per-channel **aspect ratio**, and an option to hide other online subtitle
  languages.
- M3U catch-up formats and XMLTV catch-up ids.

> **Some of these were built for one specific IPTV list** and may not work as
> expected on yours: movie versions, collapsed copies, More like this, repaired
> accents, Hide Arabic titles, and others. The full list, with what each one
> assumes, is in [docs/provider-tied-features.md](docs/provider-tied-features.md).

## Features

**Playlists & accounts**

- **M3U playlists** — load multiple M3U/M3U8 lists, auto-deduplicated, and temporarily disable a source without deleting its setup
- **Xtream Codes accounts** — add or temporarily disable accounts, or switch between accounts from the avatar in the menu; playlists and EPG data are derived from their credentials
- **Scheduled refresh** — refresh channel lists, program guides, and Xtream Movies/Series catalogs on separate schedules, turn channel-list or guide refresh off, or reload everything on demand with Refresh All Data

**Live TV & on-demand**

- **Program guide (EPG)** — three-pane guide with an auto-derived date range, per-source time correction, and caching for instant reopen
- **Channel health** — check live streams and mark them as healthy, suspect, or unavailable
- **Reminders** — flag an upcoming program and get a prompt at air time while the app is open
- **Recently Watched** — return to recent live channels or resume partially watched catch-up programs
- **Live preview** — keep live playback beside the channel list while browsing, with program info and quick controls
- **Movies & Series** — browse an Xtream account's VOD catalogs, with Continue Watching and account-scoped Watchlist rails
- **Catalog sorting, filters, watched & hidden marks** — sort by name, date added, rating, or year; narrow a category by genre; mark titles watched or hide them
- **Automatic VOD queues** — continue through series episodes or remaining Watchlist movies, with an Up Next card that counts down to the next title
- **Catch-up & Live DVR** — replay past programs, and pause / rewind / return to the live edge on live streams; M3U catch-up supports the `default`, `append`, `shift`, `archive`, `timeshift`, `vod` (XMLTV `catchup-id`), Flussonic, and Xtream (`xc`) formats ([details](docs/catchup-formats.md))
- **Seek-bar previews** — press or hold Left/Right to move a seek target in steps that grow while held, then seek once; the bubble shows a preview frame when the server publishes thumbnails ([details](docs/seek-preview.md))
- **Parental controls** — lock Live TV groups, movie and series categories, or individual titles with a PIN; locked content can stay listed with a lock or be hidden

**Playback**

- **HLS, MPEG-TS, and DASH** through hls.js, mpegts.js, and Shaka, with Widevine and ClearKey DRM for DASH (Kodi-style license URLs and request headers, or inline ClearKey keys)
- **Audio & subtitle tracks** — pick from the player menu, remembered per channel or VOD item; subtitles cover in-container and sidecar SRT/WebVTT/ASS for VOD and online search (SubDL, OpenSubtitles, and Assrt), and subtitle timing can be adjusted live ([details](docs/vod-subtitles.md))
- **Playback speed** — choose 0.5×–2× for movies and episodes
- **Aspect ratio** — choose Auto, 16:9, 4:3, or Zoom from the player menu, remembered per channel, movie, or series
- **On-screen display** — program title, progress, and a live stream-info readout (resolution, HDR, frame rate, codec, audio channels), with adjustable auto-hide and number-entry timeouts
- **Automatic playback recovery** — detect streams that fail to start or stall, reload transient failures, and advance to the next live channel after an adjustable number of reconnect attempts
- **Resync A/V** — one tap on the playback bar re-locks audio and video that drift apart during a long catch-up or on-demand stream

**Navigation**

- **Search** — movies and series from the menu, and channels from the Live tab's own search; recent searches drop down under the search box
- **Channel sidebar** — switch channels over the video with current-program info, organized by group
- **Channel customization** — reorder, hide, rename, regroup, manage favorites, and correct per-channel EPG matching or timing
- **Number-key channel entry** — press the remote's number keys to tune by channel number from the channel list or while watching
- **Remote and pointer** — spatial D-pad navigation and pointer control across every view
- **Color themes** — choose from light and dark app-wide themes with live previews, plus Dark or Frosted player overlays
- **Adjustable text size** — scale text from 80%–150% without resizing controls
- **Animation mode** — Essential turns off costly motion, Reduced keeps visual effects but scrolls instantly, and Full smooth-scrolls single navigation steps
- **Multilingual interface** — English, Deutsch, Español, Français, Italiano, Polski, Português (Brasil), Русский, Türkçe, Українська, and 简体中文; follows the TV language by default or can be selected in Settings

## Install on a Samsung TV

Samsung TVs only install apps signed with a certificate that lists the TV, so
the release ships an **unsigned** zip (`tizen-open-iptv-unsigned-<version>.zip`) and
you sign it with your own certificate. The app is not in the Samsung Store.

1. Put the TV in Developer Mode: open Apps, type `12345` on the remote, turn
   Developer Mode on, enter your computer's IP address, and restart the TV.
2. Install the Tizen tools (the VS Code Tizen extension, or Tizen Studio),
   connect with `sdb connect <tv-ip>`, and create a **Samsung** certificate
   profile for TV in the Certificate Manager. It lists your TV's DUID and
   needs a Samsung account.
3. Unzip the release into a folder named `iptv-tizen`, make that profile the
   active one, and package and install it:

   ```bash
   cd iptv-tizen
   tz pack                        # signs with the active profile
   tz install -p Debug/iptv-tizen.wgt
   tz run -p TizenIptv1
   ```

   (`tz` is the Tizen CLI. Older Tizen Studio installs use `tizen package`,
   `tizen install`, and `tizen run` instead.)

From a checkout, `./build-tizen.sh --install` does the same from source.
Known limits: there is no phone setup or upload page (add playlists and Xtream
accounts on the TV), channels that need custom HTTP headers play without them,
and reminders fire only while the app is open. More in
[docs/tizen/](docs/tizen/README.md).

## Development

Node.js 22 or newer.

```bash
npm install
npm run preview        # build + serve the desktop preview at http://localhost:3000
npm run dev            # the same, rebuilding and reloading on save
npm run build          # typecheck + bundle into dist/
./build-tizen.sh       # sign and package the .wgt (see docs/tizen/build-and-packaging.md)
npm run typecheck:all  # app, tests, and benchmarks
npm run lint           # stylelint + eslint, with the Chromium 94 compatibility gate
npm test               # unit tests
npm run test:e2e       # Playwright
```

The desktop preview plays through the same engines the TV uses. Fake `tizen`
and `webapis` globals for tests live in `e2e/tizen/`.

## Settings

Open with the **Blue** key or **Settings** in the menu. Sections:

- **Language** — follow the TV's system language when supported, or choose a language explicitly.
- **Parental controls** — set a PIN; lock Live TV groups, movie and series categories, or individual titles; show locked content with a lock or hide it; and choose when the PIN is asked again.
- **Xtream Accounts** — add, edit, remove, or temporarily disable accounts; check credentials, connection usage, and expiry; choose TS, HLS, or Auto for live streams; pick the **Live categories** to load; and turn the account's **Program Guide** off. The playlist and EPG are derived from the account credentials on Save.
- **Playlists** — add, edit, remove, or temporarily disable M3U URLs. Re-applied on Save.
- **Channels** — check live-stream health; reorder, hide, rename, regroup, manually map entries to XMLTV channels, or correct one channel's EPG time; **Hide Arabic titles**; show hidden channels or reset customizations.
- **Manual XMLTV sources** — add several program guide URLs, prioritized from top to bottom, and apply each to all playlists or to specific ones. Guide URLs are also discovered automatically from `url-tvg`, `x-tvg-url`, or `tvg-url` in M3U playlists.
- **EPG time zone and correction** — show guide times in the TV's time zone or the feed's, and adjust each source in 15-minute steps.
- **Program reminders** — open the date-grouped Reminder Manager to review or remove upcoming reminders.
- **Appearance** — preview an app-wide color theme, choose Dark or Frosted player overlays, and adjust text from 80% to 150%.
- **Playback** — toggle auto-play and Live preview, and choose whether Channel Up/Down cycles the global list or stays within the active group, Favorites, or playlist.
- **Online Subtitles** — choose a preferred subtitle language, optionally hide the others, and configure SubDL, OpenSubtitles, and Assrt credentials for online search.
- **Advanced** — customize advanced interface, playback, and background refresh behavior.
- **Data Management** — refresh data, clear caches or viewing lists, or reset the app.
- **Save Changes** applies preferences and reloads playlist and guide data when their sources change. **Cancel** discards edits.

## Remote Control Mapping

| Key | Player | Channel List | EPG |
|-----|--------|-------------|-----|
| Up/Down | Channel +/- (Up with the seek OSD up reaches its Skip intro and settings buttons) | Navigate | Navigate within pane |
| Left | Seek back on movies, episodes, and catch-up (live DVR: while the OSD shows); otherwise open sidebar, then groups | Move toward groups | Previous pane or day |
| Right | Seek forward on movies, episodes, and catch-up (live DVR: while the OSD shows); otherwise open menu | Move toward channels | Next pane, day, or Reminder Manager |
| OK/Enter | Toggle OSD; pause/resume; activate overlay | Select channel | Play channel/program or open Reminder Manager |
| Return | Back out of sidebar/menu, then hide a paused OSD; stop & return | Open the menu | Close guide |
| Red | Open EPG | Open EPG | — |
| Blue | Open settings | Open settings | Open settings |
| Yellow | Open or close the menu (also the OSD's settings button) | Edit channel list | Search guide |
| Green | Skip intro on a series episode; toggle favorite (in sidebar/menu) | Toggle favorite (on focused channel) | Jump to today |
| Play/Pause | Pause/resume playback | — | — |
| Rewind/Fast-Forward | To oldest / Go to live (live DVR) | — | — |
| Ch +/- | Channel +/- | Previous/next channel | Jump 10 channels/programs |
| 0-9 | Direct channel entry | Direct channel entry | — |

Movies, Series, Search, Settings, and Reminder Manager use standard D-pad
navigation; **Return** goes back to the previous view.

The section menu stays hidden while you browse. **Left** at a screen's left
edge or **Return** at a section's first level opens it; Up/Down pick a section
and Right or OK enters it. **Return** in the menu shows the exit hint, and
**Return** again leaves the app. With the pointer, move it to the screen's
left edge.

## Docs

- [`docs/provider-tied-features.md`](docs/provider-tied-features.md) — which features were built for one specific list, and what each assumes
- [`docs/tizen/`](docs/tizen/README.md) — how the Tizen port works: platform layer, build and packaging, input and lifecycle, playback, and the log of what was measured on a real TV
- [`docs/catchup-formats.md`](docs/catchup-formats.md) — the supported catch-up URL formats
- [`docs/seek-preview.md`](docs/seek-preview.md) — how the seek target and its acceleration work, and which servers' preview thumbnails are supported
- [`docs/vod-subtitles.md`](docs/vod-subtitles.md) — how VOD subtitles work: in-container tracks plus sidecar SRT/WebVTT/ASS, and online subtitle search
- [`docs/storage-and-data.md`](docs/storage-and-data.md) — what the app stores, where it lives, and how user data is separated from disposable caches

## License and third-party notices

This project is licensed under [Apache-2.0](LICENSE). The original copyright
notice (`Copyright 2026 lennylxx`) is kept, and [NOTICE](NOTICE) states what
this port changed. Third-party software and artwork retain their own licenses;
see [the attribution inventory](THIRD_PARTY_NOTICES.txt). Every build includes
`LICENSE`, `NOTICE`, `THIRD_PARTY_NOTICES.txt`, and a `licenses/` directory in
`dist/`, so the notices accompany the packaged app.
