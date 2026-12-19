import assert from 'node:assert/strict';
import { execFileSync } from 'node:child_process';
import { existsSync, mkdirSync } from 'node:fs';
import { resolve } from 'node:path';
import { setTimeout as delay } from 'node:timers/promises';
import { parseArgs } from 'node:util';
import { chromium } from '@playwright/test';

if (existsSync('.env')) {
  process.loadEnvFile('.env');
}

const { values } = parseArgs({
  options: {
    mode: { type: 'string', default: 'installed' },
    port: { type: 'string', default: '9229' },
    'capture-dir': { type: 'string', default: '' },
  },
});

const port = Number(values.port);
assert(Number.isInteger(port) && port > 0 && port <= 65_535);
const origin = values.mode === 'dev' ? 'http://127.0.0.1:1420' : 'https://tauri.localhost';
const captureDir = values['capture-dir'] ? resolve(values['capture-dir']) : '';
if (captureDir) mkdirSync(captureDir, { recursive: true });

const xtreamUrl = (process.env.IPTV_XTREAM_URL || '').trim().replace(/\/+$/, '');
const xtreamUser = (process.env.IPTV_XTREAM_USERNAME || '').trim();
const xtreamPass = (process.env.IPTV_XTREAM_PASSWORD || '').trim();
assert(xtreamUrl && xtreamUser && xtreamPass, 'Missing IPTV_XTREAM_* variables in .env');

const subtitleConfig = {
  preferredLanguage: 'en',
  hideOtherLanguages: false,
  subdl: { apiKey: (process.env.IPTV_SUBDL_API_KEY || '').trim() },
  assrt: { apiKey: (process.env.IPTV_ASSRT_API_KEY || '').trim() },
  opensubtitles: {
    apiKey: (process.env.IPTV_OPENSUBTITLES_API_KEY || '').trim(),
    username: (process.env.IPTV_OPENSUBTITLES_USERNAME || '').trim(),
    password: (process.env.IPTV_OPENSUBTITLES_PASSWORD || '').trim(),
    token: '',
    tokenTs: 0,
  },
};

function captureDesktopWindow(filename) {
  if (!captureDir) return;
  const outPath = resolve(captureDir, filename);
  const ps = `
Add-Type -AssemblyName System.Drawing
Add-Type @"
using System;
using System.Runtime.InteropServices;
public struct RECT { public int Left; public int Top; public int Right; public int Bottom; }
public static class WinCap {
  [DllImport("user32.dll")] public static extern bool GetWindowRect(IntPtr hWnd, out RECT rect);
  [DllImport("user32.dll")] public static extern bool SetForegroundWindow(IntPtr hWnd);
  [DllImport("user32.dll")] public static extern bool ShowWindow(IntPtr hWnd, int nCmdShow);
  [DllImport("user32.dll")] public static extern bool SetWindowPos(IntPtr hWnd, IntPtr after, int x, int y, int cx, int cy, uint flags);
}
"@
$proc = Get-Process iptv-player-desktop -ErrorAction SilentlyContinue | Where-Object { $_.MainWindowHandle -ne [IntPtr]::Zero } | Select-Object -First 1
if (-not $proc) { throw 'iptv-player-desktop window not found' }
$hwnd = $proc.MainWindowHandle
[void][WinCap]::ShowWindow($hwnd, 9)
[void][WinCap]::SetForegroundWindow($hwnd)
Start-Sleep -Milliseconds 400
$r = New-Object RECT
if ([WinCap]::GetWindowRect($hwnd, [ref]$r)) {
  $w = $r.Right - $r.Left
  $h = $r.Bottom - $r.Top
  if ($w -gt 0 -and $h -gt 0) {
    $bmp = New-Object System.Drawing.Bitmap($w, $h)
    $g = [System.Drawing.Graphics]::FromImage($bmp)
    $g.CopyFromScreen($r.Left, $r.Top, 0, 0, $bmp.Size)
    $bmp.Save('${outPath.replace(/'/g, "''")}', [System.Drawing.Imaging.ImageFormat]::Png)
    $g.Dispose()
    $bmp.Dispose()
  }
}
`;
  execFileSync('powershell.exe', ['-NoProfile', '-Command', ps], { stdio: 'ignore' });
}

const browser = await chromium.connectOverCDP(`http://127.0.0.1:${port}`);
try {
  const [context] = browser.contexts();
  const page = context.pages().find((candidate) => {
    try { return new URL(candidate.url()).origin === origin; } catch { return false; }
  });
  assert(page, `Desktop page missing at ${origin}`);
  await page.waitForFunction(() => Boolean(window.__TAURI_INTERNALS__));

  // Seed real credentials into the isolated profile without logging any secret or hostname.
  await page.evaluate(({ url, username, password, subs }) => {
    const playlist = [{
      id: 'live-env-xtream',
      name: 'LiveTestAccount',
      url,
      source: 'xtream',
      enabled: true,
      xtream: { username, password, liveOutput: 'ts' },
    }];
    localStorage.setItem('iptv_playlists', JSON.stringify(playlist));
    localStorage.setItem('iptv_online_subtitles', JSON.stringify(subs));
  }, { url: xtreamUrl, username: xtreamUser, password: xtreamPass, subs: subtitleConfig });

  await page.reload({ waitUntil: 'domcontentloaded' });
  await page.waitForFunction(() => Boolean(window.__TAURI_INTERNALS__));

  await page.evaluate(async () => {
    const { invoke, transformCallback } = window.__TAURI_INTERNALS__;
    window.__liveEnvMediaEvents = [];
    await invoke('plugin:event|listen', {
      event: 'media-state',
      target: { kind: 'Any' },
      handler: transformCallback(({ payload }) => {
        window.__liveEnvMediaEvents.push(payload);
        if (window.__liveEnvMediaEvents.length > 300) window.__liveEnvMediaEvents.shift();
      }),
    });
  });

  async function exitPlayer() {
    for (let i = 0; i < 5; i++) {
      const hidden = await page.locator('#view-player.hidden').count();
      if (hidden > 0) return;
      await page.keyboard.press('Escape');
      await delay(300);
    }
  }

  async function openSection(section) {
    await exitPlayer();
    for (let attempt = 0; attempt < 6; attempt++) {
      if (await page.locator('.tab-bar--open').count() > 0) break;
      await page.keyboard.press('Escape');
      await delay(250);
    }
    await page.waitForFunction(
      () => document.querySelectorAll('.tab-bar--open').length > 0,
      null,
      { timeout: 5_000 },
    );
    const nav = await page.evaluate((target) => {
      const items = Array.from(document.querySelectorAll('.tab-bar-item[data-section]'))
        .map((el) => el.getAttribute('data-section'));
      const focused = document.querySelector('.tab-bar-item.focused')?.getAttribute('data-section') ?? null;
      return {
        items,
        from: items.indexOf(focused),
        to: items.indexOf(target),
      };
    }, section);
    assert(nav.to >= 0, `Section ${section} not present in tab bar (${nav.items.join(',')})`);
    if (nav.from >= 0 && nav.from !== nav.to) {
      const key = nav.to > nav.from ? 'ArrowDown' : 'ArrowUp';
      for (let i = 0; i < Math.abs(nav.to - nav.from); i++) {
        await page.keyboard.press(key);
        await delay(80);
      }
    }
    await page.keyboard.press('Enter');
    await delay(250);
    if (await page.locator('.tab-bar--open').count() > 0) {
      await page.keyboard.press('ArrowRight');
      await delay(150);
    }
  }

  async function waitForPlayback(minLoadId, timeout = 30_000) {
    return page.waitForFunction((minId) => {
      const list = window.__liveEnvMediaEvents || [];
      for (let i = list.length - 1; i >= 0; i--) {
        const ev = list[i];
        if (ev.loadId > minId && ev.state === 'playing' && ev.position > 0) {
          return {
            loadId: ev.loadId,
            position: Number(ev.position.toFixed(2)),
            duration: typeof ev.duration === 'number' ? Number(ev.duration.toFixed(1)) : null,
            videoWidth: ev.videoWidth ?? 0,
            videoHeight: ev.videoHeight ?? 0,
            hardwareDecoder: ev.hardwareDecoder ?? null,
            trackCount: Array.isArray(ev.tracks) ? ev.tracks.length : 0,
            canvasMode: document.documentElement.dataset.desktopVideo ?? null,
          };
        }
      }
      return null;
    }, minLoadId, { timeout }).then((h) => h.jsonValue());
  }

  // 1. Verify Xtream auth via Rust scoped transport.
  const authCheck = await page.evaluate(async ({ url, username, password }) => {
    const { invoke } = window.__TAURI_INTERNALS__;
    const cfg = await invoke('transport_config');
    const api = `${url}/player_api.php?username=${encodeURIComponent(username)}&password=${encodeURIComponent(password)}`;
    const res = await fetch(`${cfg.baseUrl}/proxy/${cfg.token}?url=${encodeURIComponent(api)}`);
    const data = res.ok ? await res.json().catch(() => null) : null;
    return {
      httpStatus: res.status,
      auth: Number(data?.user_info?.auth ?? 0),
      accountStatus: typeof data?.user_info?.status === 'string' ? data.user_info.status : 'unknown',
    };
  }, { url: xtreamUrl, username: xtreamUser, password: xtreamPass });
  console.log(JSON.stringify({ step: 'xtream-auth', ...authCheck }));
  assert.equal(authCheck.httpStatus, 200);
  assert.equal(authCheck.auth, 1);

  // Wait for initial view (Home or Live).
  await page.waitForFunction(() => {
    const home = document.getElementById('view-home');
    const live = document.getElementById('view-channels');
    return (home && !home.classList.contains('hidden')) || (live && !live.classList.contains('hidden'));
  }, null, { timeout: 60_000 });

  // 2. Live TV + Live Preview mode.
  if (await page.locator('#view-channels.hidden').count() > 0) {
    await openSection('live');
  }
  await page.waitForFunction(
    () => document.querySelectorAll('#view-channels .channel-item').length > 0,
    null,
    { timeout: 45_000 },
  );
  const channelCount = await page.locator('#view-channels .channel-item').count();
  console.log(JSON.stringify({ step: 'live-catalog', ok: true, visibleRows: channelCount }));

  const firstChannel = page.locator('#view-channels .channel-item').first();
  await firstChannel.click();
  const previewPlay = await waitForPlayback(0);
  await delay(600);
  captureDesktopWindow('01-live-preview.png');
  console.log(JSON.stringify({ step: 'live-preview', ok: true, ...previewPlay }));

  // 3. Fullscreen Live TV + OSD composition (D3 visual proof).
  if (await page.locator('#view-player.hidden').count() > 0) {
    await firstChannel.click();
    await page.waitForFunction(
      () => !document.getElementById('view-player')?.classList.contains('hidden'),
      null,
      { timeout: 10_000 },
    );
  }
  await delay(500);
  await page.keyboard.press('ArrowUp');
  await delay(400);
  const osdVisible = await page.locator('#player-osd:not(.hidden)').count() > 0;
  const fsMode = await page.evaluate(() => document.documentElement.dataset.desktopVideo ?? null);
  captureDesktopWindow('02-fullscreen-osd.png');
  console.log(JSON.stringify({ step: 'fullscreen-osd', ok: true, osdVisible, canvasMode: fsMode }));

  // 4. Channel switch via PageUp.
  await page.keyboard.press('PageUp');
  const secondPlay = await waitForPlayback(previewPlay.loadId);
  console.log(JSON.stringify({ step: 'live-playback-2', ok: true, ...secondPlay }));

  // 5. EPG / Guide view (if present in tab bar).
  const hasGuide = await page.locator('.tab-bar-item[data-section="guide"], .tab-bar-item[data-section="epg"]').count() > 0;
  if (hasGuide) {
    const guideKey = await page.locator('.tab-bar-item[data-section="guide"]').count() > 0 ? 'guide' : 'epg';
    await openSection(guideKey);
    await page.waitForFunction(
      () => !document.getElementById('view-epg')?.classList.contains('hidden'),
      null,
      { timeout: 15_000 },
    );
    await delay(800);
    const guideRows = await page.locator('#view-epg .epg-row, #view-epg .epg-channel-row').count();
    captureDesktopWindow('03-guide.png');
    console.log(JSON.stringify({ step: 'guide', ok: true, visibleRows: guideRows }));
  } else {
    console.log(JSON.stringify({ step: 'guide', ok: true, skipped: 'no-epg-tab' }));
  }

  // 6. Movies catalog + real VOD playback + seek + pause + resume.
  await openSection('movies');
  await page.waitForFunction(
    () => document.querySelectorAll('#view-movies .catalog-tile').length > 0,
    null,
    { timeout: 60_000 },
  );
  const movieTiles = await page.locator('#view-movies .catalog-tile').count();
  captureDesktopWindow('04-movies.png');
  console.log(JSON.stringify({ step: 'movies-catalog', ok: true, visibleTiles: movieTiles }));

  await page.locator('#view-movies .catalog-tile').first().click();
  await page.waitForFunction(
    () => document.querySelectorAll('#view-movies .catalog-detail-play, #view-movies [data-action="play"]').length > 0,
    null,
    { timeout: 20_000 },
  );
  const playBtn = page.locator('#view-movies .catalog-detail-play, #view-movies [data-action="play"]').first();
  await playBtn.click();
  const vodPlay = await waitForPlayback(secondPlay.loadId, 45_000);
  await delay(1000);
  await page.keyboard.press('ArrowUp');
  await delay(400);
  captureDesktopWindow('05-vod-osd.png');
  // Seek forward and pause via media controls.
  const seekedTime = await page.evaluate(async () => {
    const video = document.getElementById('video-player');
    if (!video) return null;
    video.currentTime = 30;
    await new Promise((r) => setTimeout(r, 1500));
    video.pause();
    await new Promise((r) => setTimeout(r, 400));
    return { currentTime: Number(video.currentTime.toFixed(1)), paused: video.paused };
  });
  console.log(JSON.stringify({ step: 'vod-playback', ok: true, ...vodPlay, seeked: seekedTime }));

  // 7. Series catalog.
  await openSection('series');
  await page.waitForFunction(
    () => document.querySelectorAll('#view-series .catalog-tile').length > 0,
    null,
    { timeout: 60_000 },
  );
  const seriesTiles = await page.locator('#view-series .catalog-tile').count();
  console.log(JSON.stringify({ step: 'series-catalog', ok: true, visibleTiles: seriesTiles }));

  // 8. Settings view (verify desktop local M3U button present and TV LAN setup absent).
  await openSection('settings');
  await page.waitForFunction(
    () => !document.getElementById('view-settings')?.classList.contains('hidden'),
    null,
    { timeout: 10_000 },
  );
  await delay(400);
  const settingsCheck = await page.evaluate(() => ({
    hasLocalM3uButton: Boolean(document.getElementById('add-local-playlist')),
    hasTvSetupCard: Boolean(document.getElementById('setup-info')),
  }));
  captureDesktopWindow('06-settings.png');
  console.log(JSON.stringify({ step: 'settings', ok: true, ...settingsCheck }));
  assert.equal(settingsCheck.hasLocalM3uButton, true);
  assert.equal(settingsCheck.hasTvSetupCard, false);

  // 9. Online subtitle provider check via Rust transport.
  if (subtitleConfig.subdl.apiKey) {
    const subCheck = await page.evaluate(async (apiKey) => {
      const { invoke } = window.__TAURI_INTERNALS__;
      const cfg = await invoke('transport_config');
      const url = `https://api.subdl.com/api/v1/subtitles?api_key=${encodeURIComponent(apiKey)}&film_name=Sample&type=movie&languages=EN`;
      const res = await fetch(`${cfg.baseUrl}/proxy/${cfg.token}?url=${encodeURIComponent(url)}`);
      const data = res.ok ? await res.json().catch(() => null) : null;
      return {
        provider: 'subdl',
        httpStatus: res.status,
        results: Array.isArray(data?.subtitles) ? data.subtitles.length : 0,
      };
    }, subtitleConfig.subdl.apiKey);
    console.log(JSON.stringify({ step: 'online-subtitles', ...subCheck }));
  }

  console.log(JSON.stringify({ step: 'live-env-smoke', ok: true }));
} finally {
  await browser.close();
}
