// Desktop dev loop: rebuild the preview on every source change and refresh
// the browser. A CSS-only change swaps the stylesheets in place, so the screen
// keeps its state; anything else reloads the page. Dev-only: nothing here
// ships in the IPK, and it skips the typecheck (`npm run typecheck` does that).
import { spawn } from 'node:child_process';
import { createServer } from 'node:http';
import { watch } from 'node:fs';
import { readFile } from 'node:fs/promises';
import { join, extname, resolve, sep } from 'node:path';
import { LEGACY_HEADER, readLegacyAsset } from './chromium-53-simulation.mjs';

const desktop = process.argv.includes('--platform=tauri');
const HOST = desktop ? '127.0.0.1' : undefined;
const PORT = desktop ? 1420 : Number(process.env.PREVIEW_PORT) || 3000;
const DIR = resolve(desktop ? 'dist-tauri' : 'dist');
const ENV_FILE = resolve('.env');
const desktopCsp = desktop
  ? JSON.parse(await readFile(new URL('../src-tauri/tauri.conf.json', import.meta.url), 'utf8')).app.security.devCsp
  : undefined;
const buildArgs = ['esbuild.config.mjs', desktop ? '--platform=tauri' : '--preview'];
const WATCHED = [
  { path: 'src', recursive: true },
  { path: 'css', recursive: true },
  { path: 'resources', recursive: true },
  { path: 'assets', recursive: true },
  { path: 'index.html', recursive: false },
];
// The build rewrites the legacy stylesheet itself; tests never reach the bundle.
const IGNORED = /(legacy-webos-base\.css|\.test\.ts)$/;

const MIME = {
  '.css': 'text/css',
  '.html': 'text/html',
  '.js': 'application/javascript',
  '.json': 'application/json',
  '.m3u': 'application/x-mpegurl',
  '.m3u8': 'application/vnd.apple.mpegurl',
  '.mp4': 'video/mp4',
  '.png': 'image/png',
  '.svg': 'image/svg+xml',
  '.ts': 'video/mp2t',
  '.ttml': 'application/ttml+xml',
  '.vtt': 'text/vtt',
  '.xml': 'application/xml',
};

const RELOAD_CLIENT = `(function () {
  var source = new EventSource('/__dev/events');
  source.onmessage = function (event) {
    if (event.data !== 'css') { location.reload(); return; }
    var links = document.querySelectorAll('link[rel="stylesheet"]');
    for (var i = 0; i < links.length; i++) {
      links[i].href = links[i].href.replace(/\\?.*$/, '') + '?t=' + Date.now();
    }
  };
})();`;

const clients = new Set();
const broadcast = (kind) => { for (const res of clients) res.write(`data: ${kind}\n\n`); };

let building = false;
let queued = null;

function build(kind) {
  if (building) {
    queued = queued === 'full' || kind === 'full' ? 'full' : 'css';
    return Promise.resolve();
  }
  building = true;
  const startedAt = Date.now();
  return new Promise((resolve) => {
    const child = spawn(process.execPath, buildArgs, {
      stdio: ['ignore', 'ignore', 'inherit'],
    });
    child.on('exit', (code) => {
      building = false;
      if (code === 0) {
        console.log(`Rebuilt (${kind}) in ${Date.now() - startedAt} ms`);
        broadcast(kind);
      } else {
        console.log('Build failed; fix the error above and save again.');
      }
      if (queued) {
        const next = queued;
        queued = null;
        void build(next);
      }
      resolve(code === 0);
    });
  });
}

console.log(desktop ? 'Building desktop frontend...' : 'Building preview...');
if (!await build('full') && desktop) process.exit(1);

let timer = null;
let pendingKind = 'css';
for (const { path, recursive } of WATCHED) {
  watch(path, { recursive }, (_event, file) => {
    const changed = file ? join(path, String(file)) : path;
    if (IGNORED.test(changed)) return;
    if (!changed.endsWith('.css')) pendingKind = 'full';
    clearTimeout(timer);
    timer = setTimeout(() => {
      const kind = pendingKind;
      pendingKind = 'css';
      void build(kind);
    }, 120);
  });
}

async function readDevXtreamSeed() {
  let raw;
  try {
    raw = await readFile(ENV_FILE, 'utf8');
  } catch {
    return null;
  }
  const values = {};
  for (const line of raw.split(/\r?\n/)) {
    const trimmed = line.trim();
    if (!trimmed || trimmed.startsWith('#')) continue;
    const eq = trimmed.indexOf('=');
    if (eq <= 0) continue;
    const key = trimmed.slice(0, eq).trim();
    let val = trimmed.slice(eq + 1).trim();
    if (
      (val.startsWith('"') && val.endsWith('"') && val.length >= 2)
      || (val.startsWith("'") && val.endsWith("'") && val.length >= 2)
    ) {
      val = val.slice(1, -1);
    }
    values[key] = val.trim();
  }
  const url = values.IPTV_XTREAM_URL || '';
  const username = values.IPTV_XTREAM_USERNAME || '';
  const password = values.IPTV_XTREAM_PASSWORD || '';
  if (!url || !username || !password) return null;
  return { url, username, password };
}

createServer(async (req, res) => {
  const pathname = new URL(req.url || '/', 'http://localhost').pathname;
  if (desktop && req.method === 'GET' && pathname === '/__dev/xtream-seed') {
    const seed = await readDevXtreamSeed();
    if (!seed) {
      res.writeHead(204, { 'Cache-Control': 'no-store' });
      res.end();
      return;
    }
    res.writeHead(200, {
      'Content-Type': MIME['.json'],
      'Cache-Control': 'no-store',
    });
    res.end(JSON.stringify(seed));
    return;
  }
  if (pathname === '/__dev/reload.js') {
    res.writeHead(200, { 'Content-Type': MIME['.js'], 'Cache-Control': 'no-store' });
    res.end(RELOAD_CLIENT);
    return;
  }
  if (pathname === '/__dev/events') {
    res.writeHead(200, {
      'Content-Type': 'text/event-stream',
      'Cache-Control': 'no-store',
      Connection: 'keep-alive',
    });
    res.write('retry: 1000\n\n');
    clients.add(res);
    req.on('close', () => clients.delete(res));
    return;
  }
  const file = join(DIR, pathname === '/' ? '/index.html' : pathname);
  if (!file.startsWith(DIR + sep)) {
    res.writeHead(404);
    res.end('Not found');
    return;
  }
  try {
    const ext = extname(file);
    // Like serve.mjs, so E2E runs that reuse this server still get the
    // webOS 4 simulation; those pages skip the reload client.
    const legacy = !desktop && req.headers[LEGACY_HEADER] === '1';
    let data = legacy ? await readLegacyAsset(file, pathname) : await readFile(file);
    if (ext === '.html' && !legacy) {
      data = data.toString('utf8').replace('</body>', '<script src="/__dev/reload.js"></script></body>');
    }
    const headers = {
      'Content-Type': MIME[ext] || 'application/octet-stream',
      'Cache-Control': 'no-store',
      Vary: LEGACY_HEADER,
    };
    if (desktopCsp && ext === '.html') headers['Content-Security-Policy'] = desktopCsp;
    res.writeHead(200, headers);
    res.end(data);
  } catch {
    res.writeHead(404);
    res.end('Not found');
  }
}).on('error', (err) => {
  console.error(`Dev server could not listen on ${HOST ?? 'localhost'}:${PORT}: ${err.message}`);
  process.exit(1);
}).listen(PORT, HOST, () => {
  console.log(`Dev server: http://${HOST ?? 'localhost'}:${PORT} (rebuilds and reloads on save)`);
});
