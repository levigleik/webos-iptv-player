import { CONFIG } from '../config';
import { getCachedCatalog, setCachedCatalog } from './idb-cache';
import { isLunaAvailable, lunaRequest, type LunaResponse } from './luna';
import { extFromUrl } from '../utils/url';
import { createLogger } from '../utils/logger';

const log = createLogger('Mp4Check');

interface CheckMp4Response extends LunaResponse {
  delayMs?: unknown;
}

interface CachedGap {
  delayMs: number;
}

type Measure = { delayMs: number } | { reason: string };

// Past the service's own worst case (8 reads of 6 s, after a redirect), a
// check that never answered stops holding its copy's place.
const SERVICE_DEADLINE_MS = 60000;

// One read per copy at a time, however many screens ask, held until the
// service answers even when the screen stopped waiting for it.
const pending = new Map<string, Promise<boolean | null>>();

function measure(url: string): Promise<Measure> {
  return new Promise<Measure>(resolve => {
    const timer = setTimeout(() => resolve({ reason: 'timeout' }), SERVICE_DEADLINE_MS);
    const answer = (result: Measure): void => {
      clearTimeout(timer);
      resolve(result);
    };
    try {
      lunaRequest<CheckMp4Response>(`luna://${CONFIG.SERVICE_ID}`, {
        method: 'checkMp4',
        parameters: { url },
        onSuccess: response => answer(typeof response.delayMs === 'number' && response.delayMs >= 0
          ? { delayMs: response.delayMs } : { reason: 'invalid' }),
        onFailure: response => answer({
          reason: typeof response.errorCode === 'string' && /^[a-z0-9_]{1,32}$/.test(response.errorCode)
            ? response.errorCode : 'unavailable',
        }),
      });
    } catch {
      answer({ reason: 'unavailable' });
    }
  });
}

async function check(cacheKey: string, itemId: string, url: string): Promise<boolean | null> {
  const cached = await getCachedCatalog<CachedGap>(cacheKey).catch(() => null);
  if (cached && typeof cached.data?.delayMs === 'number'
      && Date.now() - cached.timestamp < CONFIG.XTREAM.MP4_CHECK_TTL) {
    return cached.data.delayMs >= CONFIG.XTREAM.MP4_TRACK_GAP_MS;
  }
  const started = Date.now();
  const result = await measure(url);
  const elapsed = `elapsedMs=${String(Date.now() - started)}`;
  if (!('delayMs' in result)) {
    log.warn('MP4 copy check failed', 'event=vod.mp4.gap', `item=${itemId}`, 'outcome=failed',
      `reason=${result.reason}`, elapsed);
    return null;
  }
  void setCachedCatalog(cacheKey, { delayMs: result.delayMs }, CONFIG.XTREAM.MP4_CHECK_TTL).catch(() => undefined);
  const stutters = result.delayMs >= CONFIG.XTREAM.MP4_TRACK_GAP_MS;
  if (stutters) {
    log.info('MP4 copy starts its tracks apart', 'event=vod.mp4.gap', `item=${itemId}`, 'outcome=apart',
      `delayMs=${String(result.delayMs)}`, elapsed);
  }
  return stutters;
}

/**
 * Whether a movie copy's MP4 starts its audio and video so far apart that
 * the TV drops video frames all through it while the sound plays on. The
 * bundled service reads the file's headers; the answer is kept per copy.
 * null: it cannot tell (off webOS, not an MP4, or the read failed).
 */
export function vodMayStutter(accountId: string, itemId: string, url: string): Promise<boolean | null> {
  const ext = extFromUrl(url);
  if (!isLunaAvailable() || (ext !== 'mp4' && ext !== 'm4v')) return Promise.resolve(null);
  const cacheKey = `${accountId}|mp4_gap|vod|${itemId}`;
  let running = pending.get(cacheKey);
  if (!running) {
    running = check(cacheKey, itemId, url).then(result => {
      pending.delete(cacheKey);
      return result;
    }, () => {
      pending.delete(cacheKey);
      return null;
    });
    pending.set(cacheKey, running);
  }
  // The screen waits this long; a later answer still lands in the cache.
  return new Promise<boolean | null>(resolve => {
    const timer = setTimeout(() => resolve(null), CONFIG.XTREAM.MP4_CHECK_TIMEOUT);
    void running.then(result => {
      clearTimeout(timer);
      resolve(result);
    });
  });
}
