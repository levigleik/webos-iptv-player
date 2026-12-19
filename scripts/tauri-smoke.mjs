import assert from 'node:assert/strict';
import { once } from 'node:events';
import { createServer } from 'node:http';
import { setTimeout as delay } from 'node:timers/promises';
import { parseArgs } from 'node:util';
import { chromium } from '@playwright/test';

const { values } = parseArgs({
  options: {
    mode: { type: 'string', default: 'installed' },
    port: { type: 'string', default: '9229' },
    media: { type: 'boolean' },
    extended: { type: 'boolean' },
    fullscreen: { type: 'boolean' },
    inspect: { type: 'boolean' },
    transport: { type: 'boolean' },
  },
});
const port = Number(values.port);
assert(Number.isInteger(port) && port > 0 && port <= 65_535);
assert(['dev', 'installed'].includes(values.mode));
const origin = values.mode === 'dev' ? 'http://127.0.0.1:1420' : 'https://tauri.localhost';
const browser = await chromium.connectOverCDP(`http://127.0.0.1:${port}`);

try {
  const [context] = browser.contexts();
  const page = context.pages().find((candidate) => new URL(candidate.url()).origin === origin);
  assert(page, `Desktop page missing at ${origin}`);
  await page.waitForFunction(() => Boolean(window.__TAURI_INTERNALS__));
  await page.waitForFunction(() => document.querySelectorAll('[data-focus-scope]').length > 0);
  assert.equal(await page.title(), 'IPTV Player');
  assert.equal(await page.evaluate(() => Boolean(window.Hls || window.mpegts || window.shaka)), false);

  await smokeNavigation(page);
  await smokeCsp(page);
  console.log(`Desktop UI and local navigation policy passed (${values.mode}).`);

  if (values.fullscreen) await smokeFullscreen(page);
  if (values.transport) await smokeTransport(page);
  if (values.media || values.extended || values.inspect) await smokeMedia(page, values);
} finally {
  await browser.close();
}

async function smokeNavigation(page) {
  let crossOriginCommit = false;
  const server = createServer((_request, response) => {
    response.writeHead(200, { 'Content-Type': 'text/html' });
    response.end('<title>Fixture</title>');
  });
  function onFrame(frame) {
    if (frame === page.mainFrame() && new URL(frame.url()).origin !== origin) crossOriginCommit = true;
  }
  server.listen(0, '127.0.0.1');
  await once(server, 'listening');
  page.on('framenavigated', onFrame);
  try {
    const target = `http://127.0.0.1:${server.address().port}/fixture`;
    const response = await fetch(target);
    assert.equal(await response.text(), '<title>Fixture</title>');
    await page.evaluate((url) => { window.location.assign(url); }, target);
    await delay(500);
    assert.equal(crossOriginCommit, false, 'WebView committed a cross-origin navigation');
    assert.equal(new URL(await page.evaluate(() => location.href)).origin, origin);
  } finally {
    page.off('framenavigated', onFrame);
    server.close();
  }
}

async function smokeCsp(page) {
  const blocked = await page.evaluate(() => new Promise((resolve) => {
    const script = document.createElement('script');
    const timer = setTimeout(() => resolve(false), 1_000);
    document.addEventListener('securitypolicyviolation', (event) => {
      if (event.blockedURI !== 'inline' || !event.effectiveDirective.startsWith('script-src')) return;
      clearTimeout(timer);
      resolve(true);
    }, { once: true });
    script.textContent = 'void 0;';
    document.head.appendChild(script);
    script.remove();
  }));
  assert.equal(blocked, true, 'WebView CSP allowed an injected inline script');
}

async function smokeTransport(page) {
  const result = await page.evaluate(async () => {
    const { invoke } = window.__TAURI_INTERNALS__;
    const cfg = await invoke('transport_config');
    const proxy = (url) => `${cfg.baseUrl}/proxy/${cfg.token}?url=${encodeURIComponent(url)}`;

    // 1. No-CORS M3U succeeds through scoped Rust transport.
    const noCorsRes = await fetch(proxy('http://127.0.0.1:38380/transport/no-cors.m3u'));
    const noCorsText = await noCorsRes.text();

    // 2. Cross-origin redirect strips X-Fixture-Token so receiver returns 200 instead of 400.
    const crossRes = await fetch(proxy('http://127.0.0.1:38380/transport/cross-origin.mp4'), {
      method: 'HEAD',
      headers: { 'X-Fixture-Token': 'test-token' },
    });

    // 3. Oversized declared response is rejected with 413 when X-Max-Bytes is set.
    const overRes = await fetch(proxy('http://127.0.0.1:38380/transport/oversized.m3u'), {
      headers: { 'X-Max-Bytes': '1048576' },
    });

    // 4. Slow response aborts cleanly via AbortController.
    const controller = new AbortController();
    const timer = setTimeout(() => controller.abort(), 400);
    let aborted = false;
    try {
      await fetch(proxy('http://127.0.0.1:38380/transport/slow.m3u'), { signal: controller.signal });
    } catch {
      aborted = true;
    } finally {
      clearTimeout(timer);
    }

    // 5. Disallowed origin is rejected with 403.
    const blockedRes = await fetch(proxy('http://127.0.0.1:1/forbidden'));

    return {
      noCorsStatus: noCorsRes.status,
      noCorsValid: noCorsText.includes('#EXTM3U'),
      crossOriginStatus: crossRes.status,
      oversizedStatus: overRes.status,
      aborted,
      blockedStatus: blockedRes.status,
    };
  });
  assert.equal(result.noCorsStatus, 200);
  assert.equal(result.noCorsValid, true);
  assert.equal(result.crossOriginStatus, 200);
  assert.equal(result.oversizedStatus, 413);
  assert.equal(result.aborted, true);
  assert.equal(result.blockedStatus, 403);
  console.log('Desktop Rust transport (no-CORS, cross-origin redirect header strip, oversize 413, abort, origin block) passed.');
}

async function smokeFullscreen(page) {
  const windowed = await page.evaluate(() => [innerWidth, innerHeight]);
  await page.keyboard.press('F11');
  await page.waitForFunction(([width, height]) => innerWidth !== width || innerHeight !== height, windowed);
  await page.keyboard.press('Escape');
  await page.waitForFunction(([width, height]) => innerWidth === width && innerHeight === height, windowed);
  console.log('F11 entered fullscreen and Escape restored the window.');
}

async function smokeMedia(page, { extended, inspect }) {
  await page.evaluate(async () => {
    const { invoke, transformCallback } = window.__TAURI_INTERNALS__;
    window.prototypeSmokeState = null;
    await invoke('plugin:event|listen', {
      event: 'prototype-media-state',
      target: { kind: 'Any' },
      handler: transformCallback(({ payload }) => { window.prototypeSmokeState = payload; }),
    });
  });

  const control = (loadId, action) => page.evaluate(
    (payload) => window.__TAURI_INTERNALS__.invoke('prototype_control', payload),
    { loadId, action },
  );
  let loadId;
  if (inspect) {
    await page.evaluate(() => {
      document.documentElement.dataset.prototypeVideo = '';
      for (const view of document.querySelectorAll('body > .view, #section-loading')) {
        view.style.visibility = 'hidden';
      }
      const overlay = document.getElementById('fixture-overlay') ?? document.createElement('div');
      overlay.id = 'fixture-overlay';
      Object.assign(overlay.style, {
        position: 'absolute', top: '100px', left: '100px', width: '300px', height: '100px',
        background: 'rgba(0, 220, 220, 0.75)', zIndex: '9999', pointerEvents: 'none',
      });
      document.body.append(overlay);
    });
    await open('hls');
    const status = await waitForState(loadId, ['playing']);
    const subtitle = status.tracks.find((track) => track.kind === 'subtitle');
    if (subtitle) await control(loadId, { type: 'subtitle', value: subtitle.id });
    console.log('The HLS fixture is playing with the desktop canvas background cleared.');
    return;
  }
  for (const source of ['mp4', 'hls', 'ts', 'dash']) {
    const started = performance.now();
    await open(source);
    const result = await waitForState(loadId, ['playing']);
    console.log(JSON.stringify({ source, firstPositionMs: Math.round(performance.now() - started), ...result }));
    if (source === 'mp4') {
      await control(loadId, { type: 'pause', value: true });
      await waitForState(loadId, ['paused']);
      await control(loadId, { type: 'seek', value: 18 });
      await page.waitForFunction(() => window.prototypeSmokeState?.position >= 17);
    }
    if (source === 'hls') {
      const alternate = result.tracks.find((track) => track.kind === 'audio' && !track.selected);
      const subtitle = result.tracks.find((track) => track.kind === 'subtitle');
      assert(alternate && subtitle, 'HLS alternate audio or subtitle track is missing');
      for (const [type, value] of [['audio', alternate.id], ['subtitle', subtitle.id], ['subtitle', null]]) {
        await control(loadId, { type, value });
        await page.waitForFunction(({ type, value }) => {
          const active = window.prototypeSmokeState?.tracks.find((track) => track.kind === type && track.selected);
          return (active?.id ?? null) === value;
        }, { type, value });
      }
      console.log('HLS alternate audio, subtitle selection and subtitle off passed.');
    }
  }
  if (extended) {
    await open('disconnectTs');
    const terminal = await waitForState(loadId, ['ended', 'failed']);
    console.log(`TS interruption reached ${terminal.state} (${terminal.error ?? 'no error code'}).`);
    await open('mp4', false);
    const software = await waitForState(loadId, ['playing']);
    assert([null, 'no'].includes(software.hardwareDecoder), 'Software load reported a hardware decoder');
    await open('mp4');
    const recovered = await waitForState(loadId, ['playing']);
    assert.equal(recovered.hardwareDecoder, 'd3d11va');
    console.log('Software playback and D3D11VA recovery passed.');

    for (let index = 0; index < 50; index += 1) {
      await open(index % 2 === 0 ? 'hls' : 'mp4');
    }
    await waitForState(loadId, ['playing']);
    console.log('50 rapid loads reached the final media ID.');
  }
  await control(loadId, { type: 'stop' });
  await waitForState(loadId, ['stopped']);

  async function open(source, hardware = true) {
    for (let retry = 0; ; retry += 1) {
      const result = await page.evaluate(async (payload) => {
        try {
          return { id: await window.__TAURI_INTERNALS__.invoke('prototype_open', payload) };
        } catch (error) {
          return { error: String(error) };
        }
      }, { source, hardware });
      if (result.id) {
        loadId = result.id;
        return;
      }
      if (result.error !== 'prototype-busy' || retry === 50) throw new Error(result.error);
      await delay(40);
    }
  }

  async function waitForState(id, states) {
    const handle = await page.waitForFunction(({ id, states }) => {
      const value = window.prototypeSmokeState;
      if (value?.loadId !== id) return false;
      if (value.state === 'failed' || value.state === 'controlFailed') return value;
      if (!states.includes(value.state)) return false;
      return value.state === 'playing' && !(value.position > 0) ? false : value;
    }, { id, states }, { timeout: 25_000 });
    const state = await handle.jsonValue();
    assert(states.includes(state.state), `Native fixture load ${id} failed with ${state.error}`);
    return state;
  }
}
