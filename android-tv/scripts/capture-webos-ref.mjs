#!/usr/bin/env node
// Captures the reference screens of the real webOS app (npm run preview) with
// a real account, so the Android TV port can be compared against them.
//
//   IPTV_REF_STORAGE=/path/ls.json node android-tv/scripts/capture-webos-ref.mjs [step...]
//
// IPTV_REF_STORAGE is a JSON object of `iptv_*` localStorage entries (the
// playlists, TMDB key, theme...) copied from a working preview. It holds
// credentials: keep it outside the repo. IPTV_REF_PROFILE keeps the browser
// profile (and the catalog cache) between runs.
import { mkdirSync, readFileSync } from 'node:fs';
import os from 'node:os';
import path from 'node:path';
import { chromium } from 'playwright';

const BASE_URL = process.env.WEBOS_URL || 'http://localhost:3000';
const OUT_DIR = path.resolve(process.env.IPTV_REF_OUT || 'android-tv/design-screenshots/webos');
const STORAGE = process.env.IPTV_REF_STORAGE;
const PROFILE = process.env.IPTV_REF_PROFILE || path.join(os.tmpdir(), 'iptv-ref-profile');
if (!STORAGE) {
  console.error('Set IPTV_REF_STORAGE to a JSON file of iptv_* localStorage entries.');
  process.exit(1);
}
const seed = JSON.parse(readFileSync(STORAGE, 'utf8'));
const only = new Set(process.argv.slice(2));
mkdirSync(OUT_DIR, { recursive: true });

const KEY = { BACK: 461, RED: 403, GREEN: 404, YELLOW: 405, BLUE: 406 };

// Chrome (not the bundled Chromium) so H.264/AAC VOD actually plays.
const context = await chromium.launchPersistentContext(PROFILE, {
  channel: 'chrome',
  headless: true,
  viewport: { width: 1920, height: 1080 },
  locale: 'pt-BR',
  args: ['--autoplay-policy=no-user-gesture-required'],
});
await context.addInitScript((entries) => {
  if (localStorage.getItem('iptv_playlists')) return;
  for (const [k, v] of Object.entries(entries)) localStorage.setItem(k, v);
}, seed);
const page = context.pages()[0] || (await context.newPage());
page.on('pageerror', (e) => console.log('[pageerror]', e.message));

const wait = (ms) => page.waitForTimeout(ms);
const press = async (k, n = 1) => {
  for (let i = 0; i < n; i++) {
    await page.keyboard.press(k);
    await wait(180);
  }
};
const remote = async (keyCode) => {
  await page.evaluate((kc) => document.dispatchEvent(new KeyboardEvent('keydown', { keyCode: kc, bubbles: true })), keyCode);
  await wait(250);
};
const back = () => remote(KEY.BACK);
const visible = (sel) => page.locator(sel).first().isVisible().catch(() => false);
const waitFor = (sel, timeout = 30_000) =>
  page.locator(sel).first().waitFor({ state: 'visible', timeout }).catch(() => console.log('[timeout]', sel));

async function shoot(name) {
  await wait(500);
  await page.evaluate(() => document.querySelectorAll('.toast').forEach((t) => t.remove()));
  const target = path.join(OUT_DIR, `${name}.png`);
  await page.screenshot({ path: target });
  console.log('captured', path.relative(process.cwd(), target));
}

// Opens a section through the menu like the remote does: Back at a
// section's root slides the menu in, then Up/Down and OK.
async function openSection(id) {
  for (let i = 0; i < 4 && !(await visible('.tab-bar--open')); i++) await back();
  const item = page.locator(`.tab-bar-item[data-section="${id}"]`).first();
  await item.click();
  await wait(800);
}

const steps = [];
const step = (name, fn) => steps.push({ name, fn });

step('home', async () => {
  await waitFor('#view-home:not(.hidden) .catalog-tile[data-focusable]:not(.catalog-tile-placeholder)', 90_000);
  await wait(2500);
  await shoot('01-home-top');
  await press('ArrowDown', 2);
  await press('ArrowRight', 2);
  await wait(1200);
  await shoot('02-home-scrolled');
});

step('menu', async () => {
  for (let i = 0; i < 3 && !(await visible('.tab-bar--open')); i++) await back();
  await shoot('03-tab-bar');
  const avatar = page.locator('.tab-bar .account-avatar, .tab-bar [data-section="account"], .tab-bar-account').first();
  if (await avatar.count()) {
    await avatar.click();
    await wait(600);
    await shoot('04-account-switcher');
    await back();
  }
});

step('movies', async () => {
  await openSection('movies');
  await waitFor('#view-movies:not(.hidden) .catalog-tile[data-focusable]:not(.catalog-tile-placeholder)', 90_000);
  await wait(2500);
  await shoot('05-movies-browse');
  await press('ArrowDown');
  await wait(1200);
  await shoot('06-movies-rail-focus');
});

step('movie-detail', async () => {
  const query = process.env.IPTV_REF_MOVIE;
  if (query) {
    await openSection('search');
    await page.keyboard.type(query, { delay: 30 });
    await wait(2500);
    await shoot('14-search-results');
    await page.locator('#view-search .catalog-tile[data-focusable]').first().click();
  } else {
    await openSection('movies');
    await waitFor('#view-movies:not(.hidden) .catalog-tile[data-focusable]:not(.catalog-tile-placeholder)', 90_000);
    await press('ArrowDown');
    await press('Enter');
  }
  await waitFor('.detail-title, .catalog-detail-title');
  await wait(4000);
  await shoot('07-movie-detail');
  await press('ArrowDown', 1);
  await wait(800);
  await shoot('08-movie-detail-versions');
  await press('ArrowDown', 1);
  await wait(1200);
  await shoot('09-movie-detail-related');
  await page.locator('.detail-cast-trigger').first().click();
  await waitFor('.cast-overlay-dialog');
  await wait(3000);
  await shoot('10-cast-overlay');
  await back();
  await wait(600);
  // Play, then pause after a few seconds so the VOD OSD stays up.
  await page.locator('[data-action="play"], .detail-play').first().click();
  await waitFor('#view-player:not(.hidden)');
  await wait(9000);
  await press('Enter');
  await wait(800);
  await shoot('16-player-vod-osd');
  await remote(KEY.YELLOW);
  await wait(900);
  await shoot('17-player-vod-menu');
  await back();
  await back();
  await wait(800);
});

step('person', async () => {
  // Opened from the cast overlay of the current detail.
  await page.locator('.detail-cast-trigger').first().click();
  await waitFor('.cast-overlay-dialog');
  await wait(1500);
  await press('Enter');
  await wait(3500);
  await shoot('10b-cast-person');
  await back();
  await back();
});

step('series', async () => {
  await openSection('series');
  await waitFor('#view-series:not(.hidden) .catalog-tile[data-focusable]:not(.catalog-tile-placeholder)', 90_000);
  await wait(2500);
  await shoot('11-series-browse');
  await press('ArrowDown');
  await press('Enter');
  await wait(4500);
  await shoot('12-series-detail');
  await press('ArrowDown', 2);
  await wait(1000);
  await shoot('12b-series-episodes');
});

step('search', async () => {
  await openSection('search');
  await wait(1500);
  await shoot('15-search-empty');
});

step('live', async () => {
  await openSection('live');
  await waitFor('#view-channels:not(.hidden) .channel-main', 90_000);
  await wait(3000);
  await shoot('18-live-channels');
  await press('ArrowDown', 2);
  await press('Enter');
  await waitFor('#view-player:not(.hidden)');
  await wait(9000);
  await press('Enter');
  await wait(700);
  await shoot('21-player-live-osd');
  await press('ArrowLeft');
  await wait(1200);
  await shoot('22-player-live-sidebar');
  await back();
  await wait(500);
  await remote(KEY.YELLOW);
  await wait(900);
  await shoot('23-player-live-menu');
  await back();
  await back();
  await back();
});

step('guide', async () => {
  await openSection('epg');
  await waitFor('#view-epg:not(.hidden)', 60_000);
  await wait(4000);
  await shoot('24-epg-guide');
});

step('settings', async () => {
  await openSection('settings');
  await waitFor('#view-settings:not(.hidden)');
  await wait(1200);
  await shoot('25-settings');
});

await page.goto(BASE_URL + '/', { waitUntil: 'domcontentloaded' });
for (const s of steps) {
  if (only.size && !only.has(s.name)) continue;
  console.log('--', s.name);
  try {
    await s.fn();
  } catch (e) {
    console.log('[step failed]', s.name, e.message.split('\n')[0]);
    await shoot(`fail-${s.name}`).catch(() => {});
  }
}
await context.close();
