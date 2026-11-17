// Desktop dev loop: rebuild the preview on every source change and refresh
// the browser. A CSS-only change swaps the stylesheets in place, so the screen
// keeps its state; anything else reloads the page. Dev-only: nothing here
// ships in the IPK, and it skips the typecheck (`npm run typecheck` does that).
import { spawn } from 'node:child_process';
import { createServer } from 'node:http';
import { watch } from 'node:fs';
import { readFile } from 'node:fs/promises';
import { join, extname } from 'node:path';
import { LEGACY_HEADER, readLegacyAsset } from './chromium-53-simulation.mjs';

const PORT = Number(process.env.PREVIEW_PORT) || 3000;
const DIR = 'dist';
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

const RELOAD_CLIENT = `<script>(function () {
  var source = new EventSource('/__dev/events');
  source.onmessage = function (event) {
    if (event.data !== 'css') { location.reload(); return; }
    var links = document.querySelectorAll('link[rel="stylesheet"]');
    for (var i = 0; i < links.length; i++) {
      links[i].href = links[i].href.replace(/\\?.*$/, '') + '?t=' + Date.now();
    }
  };
})();</script>`;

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
    const child = spawn(process.execPath, ['esbuild.config.mjs', '--preview'], {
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
      resolve();
    });
  });
}

console.log('Building preview...');
await build('full');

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

createServer(async (req, res) => {
  const pathname = new URL(req.url || '/', 'http://localhost').pathname;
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
  try {
    const ext = extname(file);
    // Like serve.mjs, so E2E runs that reuse this server still get the
    // webOS 4 simulation; those pages skip the reload client.
    const legacy = req.headers[LEGACY_HEADER] === '1';
    let data = legacy ? await readLegacyAsset(file, pathname) : await readFile(file);
    if (ext === '.html' && !legacy) data = data.toString('utf8').replace('</body>', `${RELOAD_CLIENT}</body>`);
    res.writeHead(200, {
      'Content-Type': MIME[ext] || 'application/octet-stream',
      'Cache-Control': 'no-store',
      Vary: LEGACY_HEADER,
    });
    res.end(data);
  } catch {
    res.writeHead(404);
    res.end('Not found');
  }
}).listen(PORT, () => {
  console.log(`Dev server: http://localhost:${PORT} (rebuilds and reloads on save)`);
});
