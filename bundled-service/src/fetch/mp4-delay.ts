/**
 * How far apart a progressive MP4's audio and video start, read from box
 * headers alone through ranged requests. webOS drops video frames all
 * through a file whose tracks start about a second apart (an audio track
 * that opens with an empty edit, as some providers' copies do), while the
 * sound plays on; the app uses this to steer the viewer to another copy.
 */

import * as http from 'http';
import * as nodeUrl from 'url';
import { lunaFailure, type LunaFailure } from '../luna-reply';
import { httpUrl, isRedirect, nextHop, requestHeaders, transport, upstreamOptions } from '../upstream';

// Box headers need a few hundred bytes; a window this small arrives in one round trip.
export const MP4_DELAY_WINDOW_BYTES = 4 * 1024;
export const MP4_DELAY_MAX_REQUESTS = 8;
export const MP4_DELAY_TIMEOUT_MS = 6000;
const MAX_EDITS = 8;
const MAX_TRACKS = 8;
const MAX_TOP_BOXES = 16;
const TWO_32 = 4294967296;

export interface Mp4DelaySuccess {
  returnValue: true;
  /** How much later one of the audio and video tracks starts than the other; 0 when together. */
  delayMs: number;
  requests: number;
}

/** errorCode: bad_url, timeout, network, too_many_requests, too_many_redirects, http_NNN, no_moov, or parse. */
export type Mp4DelayResult = Mp4DelaySuccess | LunaFailure;

export interface Mp4DelayOptions {
  timeoutMs?: number;
  maxRequests?: number;
}

interface Box {
  type: string;
  start: number;
  header: number;
  size: number;
}

interface Track {
  handler: string;
  timescale: number;
  /** The leading empty edit, in movie timescale units. */
  lead: number;
  /** Where in the media the first real edit starts, in the track's timescale. */
  mediaTime: number;
}

type ReadError = Error & { mp4Reason: string };

// A tagged Error rather than a subclass: ES5 output breaks instanceof on Error subclasses.
function readError(reason: string): ReadError {
  const error = new Error(reason) as ReadError;
  error.mp4Reason = reason;
  return error;
}

function readReason(error: unknown): string {
  const reason = error && (error as Partial<ReadError>).mp4Reason;
  return typeof reason === 'string' ? reason : 'parse';
}

function readUint64(buf: Buffer, at: number): number {
  return buf.readUInt32BE(at) * TWO_32 + buf.readUInt32BE(at + 4);
}

// A signed 64-bit media time: -1 marks an empty edit; any other negative is malformed.
function readMediaTime64(buf: Buffer, at: number): number {
  const high = buf.readUInt32BE(at);
  const low = buf.readUInt32BE(at + 4);
  if (high === 0xffffffff && low === 0xffffffff) return -1;
  if (high >= 0x80000000) throw readError('parse');
  return high * TWO_32 + low;
}

interface Window {
  start: number;
  data: Buffer;
}

/** Ranged reads of one URL, a window at a time, over one kept-alive connection. */
function createReader(url: nodeUrl.Url, options: Mp4DelayOptions) {
  const timeoutMs = options.timeoutMs || MP4_DELAY_TIMEOUT_MS;
  const maxRequests = options.maxRequests || MP4_DELAY_MAX_REQUESTS;
  const windows: Window[] = [];
  let requests = 0;
  // The origin is often a long round trip away, after a redirect.
  const agent = new http.Agent({ keepAlive: true, maxSockets: 1 } as http.AgentOptions);
  // A redirect's target serves the next read directly.
  let current: { url: nodeUrl.Url; auth: string; carried: Record<string, string> } =
    { url: url, auth: url.auth || '', carried: {} };

  function fetchWindow(start: number, length: number): Promise<Buffer> {
    if (requests >= maxRequests) return Promise.reject(readError('too_many_requests'));
    requests++;
    return new Promise<Buffer>((resolve, reject) => {
      let settled = false;
      let upReq: http.ClientRequest | null = null;
      // complete: the response ended, so its socket goes back to the agent.
      const finish = (error: ReadError | null, data?: Buffer, complete?: boolean): void => {
        if (settled) return;
        settled = true;
        clearTimeout(timer);
        if (upReq && !complete) upReq.abort();
        if (error) reject(error);
        else resolve(data as Buffer);
      };
      const timer = setTimeout(() => finish(readError('timeout')), timeoutMs);
      const hop = (target: nodeUrl.Url, redirects: number, carried: Record<string, string>, auth: string): void => {
        const headers = requestHeaders(target.protocol || '', carried);
        headers['accept-encoding'] = 'identity';
        headers.range = 'bytes=' + String(start) + '-' + String(start + length - 1);
        let req: http.ClientRequest;
        try {
          const pooled = target.protocol === 'https:' ? false : agent;
          req = transport(target).request(upstreamOptions(target, 'GET', headers, auth, pooled));
        } catch {
          finish(readError('network'));
          return;
        }
        upReq = req;
        req.on('error', () => finish(readError('network')));
        req.on('response', (res: http.IncomingMessage) => {
          const status = res.statusCode || 0;
          if (isRedirect(status, res.headers.location)) {
            res.resume();
            const next = nextHop(target, res.headers.location as string, redirects, carried, auth);
            if (typeof next === 'string') {
              finish(readError(next));
              return;
            }
            hop(next.url, redirects + 1, next.carried, next.auth);
            return;
          }
          // A 200 ignored the range: its body is the file's front, usable only for a read there.
          if (status !== 206 && !(status === 200 && start === 0)) {
            res.resume();
            finish(readError('http_' + String(status)));
            return;
          }
          current = { url: target, auth: auth, carried: carried };
          const chunks: Buffer[] = [];
          let received = 0;
          res.on('data', (chunk: Buffer) => {
            if (settled) return;
            chunks.push(chunk);
            received += chunk.length;
            // Only a range-ignoring 200 runs past the window.
            if (received > length) finish(null, Buffer.concat(chunks, received).slice(0, length));
          });
          res.on('end', () => finish(null, Buffer.concat(chunks, received), true));
          res.on('error', () => finish(readError('network')));
        });
        req.end();
      };
      hop(current.url, 0, current.carried, current.auth);
    });
  }

  /** The bytes [start, start + length), or fewer at the end of the file. */
  function read(start: number, length: number): Promise<Buffer> {
    for (let i = 0; i < windows.length; i++) {
      const w = windows[i];
      if (start >= w.start && start + length <= w.start + w.data.length) {
        return Promise.resolve(w.data.slice(start - w.start, start - w.start + length));
      }
    }
    return fetchWindow(start, Math.max(length, MP4_DELAY_WINDOW_BYTES)).then((data) => {
      windows.push({ start: start, data: data });
      return data.slice(0, length);
    });
  }

  function close(): void {
    const destroy = (agent as unknown as { destroy?: () => void }).destroy;
    if (typeof destroy === 'function') destroy.call(agent);
  }

  return { read: read, requests: () => requests, close: close };
}

type Reader = ReturnType<typeof createReader>;

async function boxAt(reader: Reader, offset: number, end: number): Promise<Box | null> {
  if (end - offset < 8) return null;
  const head = await reader.read(offset, Math.min(16, end - offset));
  if (head.length < 8) return null;
  let size = head.readUInt32BE(0);
  const type = head.toString('binary', 4, 8);
  let header = 8;
  if (size === 1) {
    if (head.length < 16) return null;
    size = readUint64(head, 8);
    header = 16;
  } else if (size === 0) {
    size = end - offset;
  }
  if (size < header || offset + size > end) return null;
  return { type: type, start: offset, header: header, size: size };
}

async function children(reader: Reader, parent: Box, visit: (box: Box) => Promise<boolean>): Promise<void> {
  let offset = parent.start + parent.header;
  const end = parent.start + parent.size;
  for (;;) {
    const box = await boxAt(reader, offset, end);
    if (!box) return;
    if (!(await visit(box))) return;
    offset += box.size;
  }
}

async function body(reader: Reader, box: Box, length: number): Promise<Buffer> {
  if (box.size - box.header < length) throw readError('parse');
  return reader.read(box.start + box.header, length);
}

// mvhd and mdhd share the layout up to the timescale.
async function timescaleOf(reader: Reader, box: Box): Promise<number> {
  const head = await body(reader, box, 24);
  return head[0] === 1 ? head.readUInt32BE(20) : head.readUInt32BE(12);
}

// The leading empty edit and the first real edit's media time.
async function editsOf(reader: Reader, box: Box, track: Track): Promise<void> {
  const head = await body(reader, box, 8);
  const version = head[0];
  const count = head.readUInt32BE(4);
  const entrySize = version === 1 ? 20 : 12;
  if (version > 1 || count > MAX_EDITS) throw readError('parse');
  const all = await body(reader, box, 8 + count * entrySize);
  for (let i = 0; i < count; i++) {
    const at = 8 + i * entrySize;
    const duration = version === 1 ? readUint64(all, at) : all.readUInt32BE(at);
    const mediaTime = version === 1 ? readMediaTime64(all, at + 8) : all.readInt32BE(at + 4);
    if (mediaTime === -1) {
      track.lead += duration;
      continue;
    }
    track.mediaTime = mediaTime;
    return;
  }
}

async function trackOf(reader: Reader, trak: Box): Promise<Track> {
  const track: Track = { handler: '', timescale: 0, lead: 0, mediaTime: 0 };
  await children(reader, trak, async (box) => {
    if (box.type === 'edts') {
      await children(reader, box, async (inner) => {
        if (inner.type !== 'elst') return true;
        await editsOf(reader, inner, track);
        return false;
      });
    } else if (box.type === 'mdia') {
      // Stops before minf, whose sample tables are the bulk of the box.
      await children(reader, box, async (inner) => {
        if (inner.type === 'mdhd') track.timescale = await timescaleOf(reader, inner);
        else if (inner.type === 'hdlr') track.handler = (await body(reader, inner, 12)).toString('binary', 8, 12);
        return !track.timescale || !track.handler;
      });
    }
    return true;
  });
  return track;
}

async function findMoov(reader: Reader): Promise<Box | null> {
  let offset = 0;
  for (let i = 0; i < MAX_TOP_BOXES; i++) {
    const box = await boxAt(reader, offset, Number.MAX_VALUE);
    if (!box) return null;
    if (box.type === 'moov') return box;
    offset += box.size;
  }
  return null;
}

/** When each audio and video track's media first plays, in seconds; the delay is their spread. */
function spreadMs(tracks: Track[], movieScale: number): number {
  let first = Infinity;
  let last = -Infinity;
  for (let i = 0; i < tracks.length; i++) {
    const track = tracks[i];
    if ((track.handler !== 'vide' && track.handler !== 'soun') || !track.timescale) continue;
    const start = track.lead / movieScale - track.mediaTime / track.timescale;
    first = Math.min(first, start);
    last = Math.max(last, start);
  }
  return last > first ? Math.round((last - first) * 1000) : 0;
}

export async function checkMp4Delay(url: unknown, options: Mp4DelayOptions = {}): Promise<Mp4DelayResult> {
  const target = httpUrl(url);
  if (!target) return lunaFailure('bad_url', 'Only http and https URLs are allowed');
  const reader = createReader(target, options);
  try {
    const moov = await findMoov(reader);
    if (!moov) return lunaFailure('no_moov', 'No movie header found');
    let movieScale = 0;
    const tracks: Track[] = [];
    await children(reader, moov, async (box) => {
      if (box.type === 'mvhd') movieScale = await timescaleOf(reader, box);
      else if (box.type === 'trak') tracks.push(await trackOf(reader, box));
      return tracks.length < MAX_TRACKS;
    });
    if (!movieScale) return lunaFailure('parse', 'No movie timescale');
    return { returnValue: true, delayMs: spreadMs(tracks, movieScale), requests: reader.requests() };
  } catch (error) {
    const reason = readReason(error);
    return lunaFailure(reason, 'MP4 header read failed');
  } finally {
    reader.close();
  }
}
