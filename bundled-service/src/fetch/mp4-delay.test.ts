import { afterAll, beforeAll, describe, expect, it, vi } from 'vitest';
import * as http from 'http';
import type { AddressInfo } from 'net';
import { checkMp4Delay } from './mp4-delay';
import { registerManifestFetchService, type LunaMsg } from './service';

const APP_ID = 'com.example.app';

function u32(value: number): Buffer {
  const out = Buffer.alloc(4);
  out.writeUInt32BE(value >>> 0);
  return out;
}

function u64(value: number): Buffer {
  const out = Buffer.alloc(8);
  if (value === -1) out.fill(0xff);
  else out.writeBigUInt64BE(BigInt(value));
  return out;
}

function box(type: string, ...parts: Buffer[]): Buffer {
  const body = Buffer.concat(parts);
  const head = Buffer.alloc(8);
  head.writeUInt32BE(8 + body.length);
  head.write(type, 4, 'latin1');
  return Buffer.concat([head, body]);
}

function fullBox(type: string, version: number, ...parts: Buffer[]): Buffer {
  return box(type, Buffer.from([version, 0, 0, 0]), ...parts);
}

type EditSpec = [duration: number, mediaTime: number];

function elst(version: number, edits: EditSpec[]): Buffer {
  const entries = edits.map(([duration, mediaTime]) => {
    const rate = Buffer.from([0, 1, 0, 0]);
    if (version === 1) return Buffer.concat([u64(duration), u64(mediaTime), rate]);
    const time = Buffer.alloc(4);
    time.writeInt32BE(mediaTime);
    return Buffer.concat([u32(duration), time, rate]);
  });
  return fullBox('elst', version, u32(edits.length), ...entries);
}

interface TrackSpec {
  handler: 'vide' | 'soun';
  timescale: number;
  edits: EditSpec[] | null;
  /** Bytes standing in for the sample tables, which the check never reads. */
  tables?: number;
}

function trak(spec: TrackSpec, version: number): Buffer {
  const mdhd = fullBox('mdhd', 0, u32(0), u32(0), u32(spec.timescale), u32(0), Buffer.alloc(4));
  const hdlr = fullBox('hdlr', 0, u32(0), Buffer.from(spec.handler, 'latin1'), Buffer.alloc(13));
  return box('trak',
    box('tkhd', Buffer.alloc(84)),
    spec.edits ? box('edts', elst(version, spec.edits)) : Buffer.alloc(0),
    box('mdia', mdhd, hdlr, box('minf', Buffer.alloc(spec.tables ?? 0, 5))));
}

// The video starts 83 ms into its media (7507 at 90 kHz), the usual B-frame offset.
const VIDEO: TrackSpec = { handler: 'vide', timescale: 90000, edits: [[10_000_000, 7507]], tables: 100 * 1024 };
const DELAYED_AUDIO: TrackSpec = { handler: 'soun', timescale: 48000, edits: [[974, -1], [9_999_026, 0]] };
// Skips the 21 ms AAC priming, as a copy whose tracks start together does.
const PLAIN_AUDIO: TrackSpec = { handler: 'soun', timescale: 48000, edits: [[10_000_000, 1024]] };

function mp4(tracks: TrackSpec[], options: { version?: number; moovLast?: boolean } = {}): Buffer {
  const version = options.version ?? 0;
  const ftyp = box('ftyp', Buffer.from('isom', 'latin1'), u32(512), Buffer.from('isomiso2', 'latin1'));
  const mvhd = fullBox('mvhd', 0, u32(0), u32(0), u32(1000), u32(10_000_000), Buffer.alloc(80));
  const moov = box('moov', mvhd, ...tracks.map(t => trak(t, version)));
  const mdat = box('mdat', Buffer.alloc(options.moovLast ? 200 * 1024 : 2048, 9));
  return options.moovLast ? Buffer.concat([ftyp, mdat, moov]) : Buffer.concat([ftyp, moov, mdat]);
}

const files: Record<string, Buffer> = {};
let server: http.Server;
let base = '';

beforeAll(async () => {
  files.delayed = mp4([VIDEO, DELAYED_AUDIO]);
  files.delayedV1 = mp4([VIDEO, DELAYED_AUDIO], { version: 1 });
  files.plain = mp4([VIDEO, PLAIN_AUDIO]);
  files.shiftedVideo = mp4([{ ...VIDEO, edits: [[10_000_000, 7507 + 87660]] }, { ...PLAIN_AUDIO, edits: [[10_000_000, 0]] }]);
  files.noEdits = mp4([{ ...VIDEO, edits: null }, { ...PLAIN_AUDIO, edits: null }]);
  files.moovLast = mp4([VIDEO, DELAYED_AUDIO], { moovLast: true });
  server = await new Promise<http.Server>((resolve) => {
    const created = http.createServer((req, res) => {
      const [, kind, name] = (req.url || '').split('/');
      const file = files[name];
      const range = /^bytes=(\d+)-(\d*)$/.exec(String(req.headers.range || ''));
      if (!file) {
        res.statusCode = 404;
        res.end();
      } else if (kind === 'redirect') {
        res.statusCode = 302;
        res.setHeader('Location', `/f/${name}`);
        res.end();
      } else if (kind === 'norange' || !range) {
        res.end(file);
      } else {
        const start = Number(range[1]);
        const end = range[2] ? Math.min(Number(range[2]), file.length - 1) : file.length - 1;
        res.statusCode = 206;
        res.setHeader('Content-Range', `bytes ${start}-${end}/${file.length}`);
        res.end(file.subarray(start, end + 1));
      }
    });
    created.listen(0, '127.0.0.1', () => resolve(created));
  });
  base = `http://127.0.0.1:${(server.address() as AddressInfo).port}`;
});

afterAll(() => {
  server.close();
});

describe('checkMp4Delay', () => {
  it('measures how much later the audio starts when it opens with an empty edit', async () => {
    // 974 ms of empty edit plus the video's 83 ms head start.
    expect(await checkMp4Delay(base + '/f/delayed')).toEqual({ returnValue: true, delayMs: 1057, requests: 2 });
  });

  it('reads version 1 edit lists the same way', async () => {
    expect(await checkMp4Delay(base + '/f/delayedV1')).toMatchObject({ returnValue: true, delayMs: 1057 });
  });

  it('reports only the usual codec offsets for tracks that start together', async () => {
    expect(await checkMp4Delay(base + '/f/plain')).toMatchObject({ returnValue: true, delayMs: 62 });
    expect(await checkMp4Delay(base + '/f/noEdits')).toMatchObject({ returnValue: true, delayMs: 0 });
  });

  it('counts a video that skips into its media as far ahead as an audio delay', async () => {
    expect(await checkMp4Delay(base + '/f/shiftedVideo')).toMatchObject({ returnValue: true, delayMs: 1057 });
  });

  it('finds a moov after the media data, through a redirect', async () => {
    expect(await checkMp4Delay(base + '/redirect/moovLast')).toMatchObject({ returnValue: true, delayMs: 1057 });
  });

  it('fails on a server that ignores ranges past the front of the file', async () => {
    expect(await checkMp4Delay(base + '/norange/delayed')).toMatchObject({ returnValue: false, errorCode: 'http_200' });
  });

  it('fails on a missing file and a URL that is not http', async () => {
    expect(await checkMp4Delay(base + '/f/missing')).toMatchObject({ returnValue: false, errorCode: 'http_404' });
    expect(await checkMp4Delay('file:///a.mp4')).toMatchObject({ returnValue: false, errorCode: 'bad_url' });
  });
});

describe('checkMp4 Luna method', () => {
  it('answers the app with the delay and logs it without the URL', async () => {
    const info = vi.spyOn(console, 'log').mockImplementation(() => undefined);
    const handlers: Record<string, (msg: LunaMsg) => void> = {};
    registerManifestFetchService({ register: (m, h) => { handlers[m] = h; } }, APP_ID);

    const result = await new Promise<Record<string, unknown>>(resolve => handlers.checkMp4({
      payload: { url: base + '/f/delayed' },
      sender: APP_ID,
      respond: (r: unknown) => resolve(r as Record<string, unknown>),
    }));

    expect(result).toMatchObject({ returnValue: true, delayMs: 1057 });
    const logged = info.mock.calls.map(c => c.join(' ')).join('\n');
    expect(logged).toMatch(/checkMp4 outcome=ok delayMs=1057 elapsedMs=\d+/);
    expect(logged).not.toContain(base);
    info.mockRestore();
  });
});
