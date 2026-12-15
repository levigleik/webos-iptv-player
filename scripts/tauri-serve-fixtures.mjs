import { createServer } from 'node:http';
import { createServer as createHttpsServer } from 'node:https';
import { spawn } from 'node:child_process';
import { createReadStream } from 'node:fs';
import { readFile, stat } from 'node:fs/promises';
import { extname, resolve } from 'node:path';
import { once } from 'node:events';

const directory = resolve(process.argv[2] || 'test-output/tauri-fixtures');
const port = Number(process.argv[3] || 38380);
if (!Number.isInteger(port) || port < 1024 || port > 65533) throw new Error('Choose a base port between 1024 and 65533.');
const origin = `http://127.0.0.1:${port}`;
const crossOrigin = `http://127.0.0.1:${port + 1}`;
const httpsOrigin = `https://127.0.0.1:${port + 2}`;
const cert = process.env.TAURI_FIXTURE_TLS_CERT;
const key = process.env.TAURI_FIXTURE_TLS_KEY;
if (Boolean(cert) !== Boolean(key)) throw new Error('Provide both fixture TLS file paths or neither.');
const mime = {
  '.m3u': 'application/x-mpegurl', '.m3u8': 'application/vnd.apple.mpegurl',
  '.ts': 'video/mp2t', '.mpd': 'application/dash+xml', '.mp4': 'video/mp4',
  '.m4s': 'video/iso.segment', '.vtt': 'text/vtt', '.xml': 'application/xml',
};
const hlsMaster = [
  '#EXTM3U', '#EXT-X-VERSION:3',
  '#EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID="audio",NAME="Track 1",DEFAULT=YES,AUTOSELECT=YES,URI="audio-1.m3u8"',
  '#EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID="audio",NAME="Track 2",DEFAULT=NO,AUTOSELECT=NO,URI="audio-2.m3u8"',
  '#EXT-X-MEDIA:TYPE=SUBTITLES,GROUP-ID="text",NAME="Track 3",DEFAULT=NO,AUTOSELECT=NO,URI="text.m3u8"',
  '#EXT-X-STREAM-INF:BANDWIDTH=1500000,RESOLUTION=640x360,CODECS="avc1.64001e,mp4a.40.2",AUDIO="audio",SUBTITLES="text"',
  'video.m3u8', '',
].join('\n');
const clockStart = Date.now();
const segmentTimes = new Map(await Promise.all(['video', 'audio-1', 'audio-2'].map(async track => {
  const manifest = await readFile(resolve(directory, `${track}.m3u8`), 'utf8');
  return [track, Array.from(manifest.matchAll(/^#EXTINF:([\d.]+),/gm), match => match[1]).slice(0, 12)];
})));

function hlsLive(track) {
  const sequence = Math.floor((Date.now() - clockStart) / 2000);
  const lines = [
    '#EXTM3U', '#EXT-X-VERSION:3', '#EXT-X-TARGETDURATION:3',
    `#EXT-X-MEDIA-SEQUENCE:${sequence}`,
    `#EXT-X-DISCONTINUITY-SEQUENCE:${Math.floor(Math.max(0, sequence - 1) / 12)}`,
  ];
  for (let offset = 0; offset < 4; offset += 1) {
    const index = sequence + offset;
    if (index && index % 12 === 0) lines.push('#EXT-X-DISCONTINUITY');
    const duration = segmentTimes.get(track)?.[index % 12] || '2.000';
    lines.push(`#EXTINF:${duration},`, `${track}-${index % 12}.${track === 'text' ? 'vtt' : 'ts'}`);
  }
  return lines.join('\n') + '\n';
}

const channels = [
  [101, 'ch1', 'Alpha', 'hls.m3u8', 1],
  [102, 'ch2', 'Bravo', 'stream.ts', 1],
  [103, 'ch3', 'Charlie', 'disconnect.ts', 2],
  [104, 'ch4', 'Delta', 'dash.mpd', 1],
  [105, 'ch5', 'Echo', 'direct.mp4', 1],
];
const groups = [{ category_id: '1', category_name: 'Group 1' }, { category_id: '2', category_name: 'Group 2' }];

function playlist(xtream) {
  const lines = channels.map(([id, channel, name, asset, group]) =>
    `#EXTINF:-1 tvg-id="${channel}" group-title="Group ${group}",${name}\n${origin}/${xtream ? `live/${xtream}/${id}.ts` : asset}`);
  return `#EXTM3U url-tvg="${origin}/guide.xml"\n${lines.join('\n')}\n`;
}

function guide() {
  const hour = Math.floor(Date.now() / 3600000) * 3600000;
  const timestamp = value => new Date(value).toISOString().replace(/[-T:]/g, '').slice(0, 14) + ' +0000';
  const entries = channels.map(([, id, name]) => [
    `<channel id="${id}"><display-name>${name}</display-name></channel>`,
    `<programme channel="${id}" start="${timestamp(hour)}" stop="${timestamp(hour + 3600000)}"><title>${name} Current</title></programme>`,
    `<programme channel="${id}" start="${timestamp(hour + 3600000)}" stop="${timestamp(hour + 7200000)}"><title>${name} Next</title></programme>`,
  ].join('\n'));
  return `<?xml version="1.0" encoding="UTF-8"?>\n<tv>\n${entries.join('\n')}\n</tv>\n`;
}

function xtreamAccount(username, password) {
  return username === 'u1' && password === 'p1' ? 1 : username === 'u2' && password === 'p2' ? 2 : 0;
}

function xtreamResponse(action, account, category) {
  const movie = { stream_id: 201, category_id: '1', name: `Movie ${account}`, container_extension: 'mp4' };
  const series = { series_id: 301, category_id: '1', name: `Series ${account}` };
  const categoryFilter = row => !category || row.category_id === category;
  switch (action) {
    case '': return { user_info: { auth: 1, status: 'Active', allowed_output_formats: ['ts', 'm3u8'] } };
    case 'get_live_categories': return groups;
    case 'get_live_streams': return channels.map(([id, channel, name, asset, group]) => ({
      stream_id: id, name, category_id: String(group), epg_channel_id: channel, direct_source: `${origin}/${asset}`,
    })).filter(categoryFilter);
    case 'get_vod_categories':
    case 'get_series_categories': return groups.slice(0, 1);
    case 'get_vod_streams': return [movie].filter(categoryFilter);
    case 'get_vod_info': return { movie_data: movie, info: { duration_secs: 24 } };
    case 'get_series': return [series].filter(categoryFilter);
    case 'get_series_info': return {
      info: series,
      episodes: { 1: [{ id: '302', title: 'Episode 1', season: 1, episode_num: 1, container_extension: 'mp4', info: { duration_secs: 24 } }] },
    };
    default: return [];
  }
}

function reply(request, response, body, status = 200, type = 'text/plain') {
  response.writeHead(status, { 'Content-Type': type });
  response.end(request.method === 'HEAD' ? undefined : body);
}

async function sendFile(request, response, asset) {
  const path = resolve(directory, asset);
  const { size } = await stat(path);
  const match = /^bytes=(\d*)-(\d*)$/.exec(request.headers.range || '');
  const start = match ? match[1] ? Number(match[1]) : Math.max(0, size - Number(match[2])) : 0;
  const end = match?.[1] && match[2] ? Math.min(size - 1, Number(match[2])) : size - 1;
  response.setHeader('Accept-Ranges', 'bytes');
  if (request.headers.range && (!match || start >= size || end < start)) {
    response.writeHead(416, { 'Content-Range': `bytes */${size}` });
    return response.end();
  }
  response.setHeader('Content-Length', end - start + 1);
  if (match) response.setHeader('Content-Range', `bytes ${start}-${end}/${size}`);
  response.writeHead(match ? 206 : 200, { 'Content-Type': mime[extname(asset)] });
  if (request.method === 'HEAD') return response.end();
  const stream = createReadStream(path, { start, end });
  response.once('close', () => stream.destroy());
  stream.once('error', () => response.destroy());
  stream.pipe(response);
}

function liveTs(request, response, disconnect) {
  response.writeHead(200, { 'Content-Type': mime['.ts'] });
  response.flushHeaders();
  if (request.method === 'HEAD') return response.end();
  const ffmpeg = spawn(process.env.FFMPEG || 'ffmpeg', [
    '-nostdin', '-hide_banner', '-loglevel', 'error', '-stream_loop', '-1', '-re',
    '-i', resolve(directory, 'live.ts'), '-c', 'copy', '-f', 'mpegts', 'pipe:1',
  ], { windowsHide: true, stdio: ['ignore', 'pipe', 'inherit'] });
  const timeout = disconnect ? setTimeout(() => response.destroy(), 8000) : undefined;
  ffmpeg.once('error', () => response.destroy());
  response.once('close', () => {
    clearTimeout(timeout);
    ffmpeg.kill();
  });
  ffmpeg.stdout.pipe(response);
}

async function oversized(request, response, declared) {
  const chunk = Buffer.alloc(64 * 1024, 'x');
  const count = 8192;
  if (declared) response.setHeader('Content-Length', chunk.length * count);
  response.writeHead(200, { 'Content-Type': mime['.m3u'] });
  if (request.method === 'HEAD') return response.end();
  const controller = new AbortController();
  response.once('close', () => controller.abort());
  for (let index = 0; index < count && !response.destroyed; index += 1) {
    if (!response.write(chunk)) await once(response, 'drain', { signal: controller.signal });
  }
  response.end();
}

function redirect(request, response, location) {
  response.setHeader('Location', location);
  return reply(request, response, '', 302);
}

async function transportFixture(pathname, request, response) {
  switch (pathname) {
    case '/transport/sources.m3u':
      return reply(request, response, [
        '#EXTM3U',
        '#EXTINF:-1,Header HLS',
        '#EXTHTTP:{"X-Fixture-Token":"test-token"}',
        `${origin}/transport/required-header.m3u8`,
        '#EXTINF:-1,Cross-Origin Redirect',
        '#EXTHTTP:{"Authorization":"Bearer test-token"}',
        `${origin}/transport/cross-origin.mp4`,
        '#EXTINF:-1,No CORS',
        `${origin}/transport/no-cors.mp4`,
        '#EXTINF:-1,Malformed Manifest',
        `${origin}/transport/malformed.m3u8`, '',
      ].join('\n'), 200, mime['.m3u']);
    case '/transport/no-cors.m3u': return reply(request, response, playlist(), 200, mime['.m3u']);
    case '/transport/no-cors.mp4': return sendFile(request, response, 'direct.mp4');
    case '/transport/required-header.m3u8':
      if (request.headers['x-fixture-token'] !== 'test-token') return reply(request, response, '', 403);
      return reply(request, response, hlsMaster, 200, mime['.m3u8']);
    case '/transport/video.m3u8':
    case '/transport/audio-1.m3u8':
    case '/transport/audio-2.m3u8':
    case '/transport/text.m3u8':
      if (request.headers['x-fixture-token'] !== 'test-token') return reply(request, response, '', 403);
      return reply(request, response, hlsLive(pathname.slice('/transport/'.length, -5)), 200, mime['.m3u8']);
    case '/transport/redirect.mp4': return redirect(request, response, '/direct.mp4');
    case '/transport/cross-origin.mp4': return redirect(request, response, `${crossOrigin}/transport/header-probe.mp4`);
    case '/transport/https.mp4':
      return cert ? redirect(request, response, `${httpsOrigin}/direct.mp4`) : reply(request, response, '', 404);
    case '/transport/header-probe.mp4':
      if (request.headers['x-fixture-token'] || request.headers.authorization || request.headers.cookie) {
        return reply(request, response, 'Synthetic credential reached redirect target', 400);
      }
      return sendFile(request, response, 'direct.mp4');
    case '/transport/slow.m3u': {
      const timer = setTimeout(() => reply(request, response, playlist(), 200, mime['.m3u']), 30000);
      response.once('close', () => clearTimeout(timer));
      return;
    }
    case '/transport/oversized.m3u': return oversized(request, response, true);
    case '/transport/oversized-chunked.m3u': return oversized(request, response, false);
    case '/transport/malformed.m3u8':
      return reply(request, response, '#EXTM3U\n#EXT-X-TARGETDURATION:bad\n#EXTINF:xyz,\n', 200, mime['.m3u8']);
    default: {
      const asset = pathname.slice('/transport/'.length);
      if (!/^(?:(?:video|audio-[12])-\d{1,2}\.ts|text-\d{1,2}\.vtt)$/.test(asset)) {
        return reply(request, response, '', 404);
      }
      if (request.headers['x-fixture-token'] !== 'test-token') return reply(request, response, '', 403);
      return sendFile(request, response, asset);
    }
  }
}

async function route(request, response) {
  const { pathname, searchParams } = new URL(request.url, origin);
  if (!pathname.startsWith('/transport/no-cors.')) response.setHeader('Access-Control-Allow-Origin', '*');
  response.setHeader('Cache-Control', 'no-store');
  if (request.method === 'OPTIONS' && !pathname.startsWith('/transport/no-cors.')) {
    response.setHeader('Access-Control-Allow-Headers', 'x-fixture-token, authorization, range');
    response.setHeader('Access-Control-Allow-Methods', 'GET, HEAD, OPTIONS');
    return reply(request, response, '', 204);
  }
  if (request.method !== 'GET' && request.method !== 'HEAD') return reply(request, response, '', 405);
  if (pathname.startsWith('/transport/')) return transportFixture(pathname, request, response);
  if (pathname === '/sources.m3u') return reply(request, response, playlist(), 200, mime['.m3u']);
  if (pathname === '/guide.xml') return reply(request, response, guide(), 200, mime['.xml']);
  if (['/get.php', '/xmltv.php', '/player_api.php'].includes(pathname)) {
    const user = searchParams.get('username');
    const password = searchParams.get('password');
    const account = xtreamAccount(user, password);
    if (!account) return reply(request, response, '', 401);
    if (pathname === '/get.php') return reply(request, response, playlist(`${user}/${password}`), 200, mime['.m3u']);
    if (pathname === '/xmltv.php') return reply(request, response, guide(), 200, mime['.xml']);
    const data = xtreamResponse(searchParams.get('action') || '', account, searchParams.get('category_id'));
    return reply(request, response, JSON.stringify(data), 200, 'application/json');
  }
  const xtream = /^\/(live|movie|series)\/([^/]+)\/([^/]+)\/(\d+)\.(?:ts|m3u8|mp4)$/.exec(pathname);
  let asset = pathname.slice(1);
  if (xtream) {
    const [, kind, user, password, id] = xtream;
    if (!xtreamAccount(user, password)) return reply(request, response, '', 401);
    asset = kind === 'live' ? channels.find(channel => channel[0] === Number(id))?.[3] : 'direct.mp4';
    if (!asset) return reply(request, response, '', 404);
    return redirect(request, response, `/${asset}`);
  }
  if (asset === 'hls.m3u8') return reply(request, response, hlsMaster, 200, mime['.m3u8']);
  if (/^(video|audio-[12]|text)\.m3u8$/.test(asset)) {
    return reply(request, response, hlsLive(asset.slice(0, -5)), 200, mime['.m3u8']);
  }
  if (asset === 'stream.ts' || asset === 'disconnect.ts') return liveTs(request, response, asset === 'disconnect.ts');
  if (/^(?:direct\.mp4|dash\.mpd|(?:h264|hevc|hevc10)-(?:30|60)\.mp4|(?:video|audio-[12])-\d{1,2}\.ts|text-\d{1,2}\.vtt|(?:init|chunk)-stream[012](?:-\d{5})?\.m4s)$/.test(asset)) {
    return sendFile(request, response, asset);
  }
  return reply(request, response, '', 404);
}

await stat(resolve(directory, 'direct.mp4'));
function handler(request, response) {
  route(request, response).catch(error => {
    if (response.headersSent) return response.destroy();
    reply(request, response, '', error.code === 'ENOENT' ? 404 : 500);
  });
}

createServer(handler).listen(port, '127.0.0.1', () => console.log(`Desktop fixtures: ${origin}/sources.m3u`));
createServer(handler).listen(port + 1, '127.0.0.1', () => console.log(`Redirect receiver: ${crossOrigin}`));
if (cert && key) {
  createHttpsServer({ cert: await readFile(cert), key: await readFile(key) }, handler)
    .listen(port + 2, '127.0.0.1', () => console.log(`Secure fixtures: ${httpsOrigin}/sources.m3u`));
}
