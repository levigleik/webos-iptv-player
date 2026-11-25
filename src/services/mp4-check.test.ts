// @vitest-environment jsdom
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';

const cache = vi.hoisted(() => {
  const store = new Map<string, unknown>();
  return {
    store,
    getCachedCatalog: vi.fn(async (key: string) => (store.has(key) ? { key, data: store.get(key), timestamp: Date.now() } : null)),
    setCachedCatalog: vi.fn(async (key: string, data: unknown) => { store.set(key, data); return 1; }),
  };
});
vi.mock('./idb-cache', () => cache);

import { vodMayStutter } from './mp4-check';
import { CONFIG } from '../config';

const MOVIE = 'http://host/movie/u/p/10.mp4';

interface BridgeCall {
  uri: string;
  payload: Record<string, unknown>;
  reply: (response: Record<string, unknown>) => void;
}

function installBridge(): { calls: BridgeCall[] } {
  const calls: BridgeCall[] = [];
  class FakePalmServiceBridge {
    onservicecallback: ((message: string) => void) | null = null;
    call(uri: string, payload: string): void {
      calls.push({
        uri,
        payload: JSON.parse(payload) as Record<string, unknown>,
        reply: response => this.onservicecallback?.(JSON.stringify(response)),
      });
    }
    cancel(): void {
      // Nothing to cancel in the fake.
    }
  }
  Object.defineProperty(window, 'PalmServiceBridge', { configurable: true, value: FakePalmServiceBridge });
  return { calls };
}

const lines = (spy: { mock: { calls: unknown[][] } }) => spy.mock.calls.map(c => c.join(' ')).join('\n');

beforeEach(() => {
  cache.store.clear();
  vi.clearAllMocks();
});

afterEach(() => {
  vi.useRealTimers();
  vi.restoreAllMocks();
  Reflect.deleteProperty(window, 'PalmServiceBridge');
});

describe('vodMayStutter', () => {
  it('flags a copy whose tracks start a second apart, once, and keeps the answer', async () => {
    const info = vi.spyOn(console, 'log').mockImplementation(() => {});
    const bridge = installBridge();

    const first = vodMayStutter('x1', '10', MOVIE);
    const again = vodMayStutter('x1', '10', MOVIE);
    await vi.waitFor(() => expect(bridge.calls).toHaveLength(1));
    expect(bridge.calls[0].uri).toBe(`luna://${__SERVICE_ID__}/checkMp4`);
    expect(bridge.calls[0].payload).toEqual({ url: MOVIE });
    bridge.calls[0].reply({ returnValue: true, delayMs: 1057 });

    await expect(first).resolves.toBe(true);
    await expect(again).resolves.toBe(true);
    expect(cache.setCachedCatalog).toHaveBeenCalledWith('x1|mp4_gap|vod|10', { delayMs: 1057 },
      CONFIG.XTREAM.MP4_CHECK_TTL);
    expect(lines(info)).toMatch(/event=vod\.mp4\.gap item=10 outcome=apart delayMs=1057 elapsedMs=\d+/);
    await expect(vodMayStutter('x1', '10', MOVIE)).resolves.toBe(true);
    expect(bridge.calls).toHaveLength(1);
  });

  it('passes a copy whose tracks start together, without logging it', async () => {
    const info = vi.spyOn(console, 'log').mockImplementation(() => {});
    const bridge = installBridge();

    const result = vodMayStutter('x1', '11', MOVIE);
    await vi.waitFor(() => expect(bridge.calls).toHaveLength(1));
    bridge.calls[0].reply({ returnValue: true, delayMs: 62 });

    await expect(result).resolves.toBe(false);
    expect(lines(info)).not.toContain('event=vod.mp4.gap');
  });

  it('cannot tell when the read fails, and asks again next time', async () => {
    const warn = vi.spyOn(console, 'warn').mockImplementation(() => {});
    const bridge = installBridge();

    const result = vodMayStutter('x1', '12', MOVIE);
    await vi.waitFor(() => expect(bridge.calls).toHaveLength(1));
    bridge.calls[0].reply({ returnValue: false, errorCode: 'http_403' });

    await expect(result).resolves.toBeNull();
    expect(lines(warn)).toMatch(/event=vod\.mp4\.gap item=12 outcome=failed reason=http_403/);
    expect(cache.setCachedCatalog).not.toHaveBeenCalled();
    void vodMayStutter('x1', '12', MOVIE);
    await vi.waitFor(() => expect(bridge.calls).toHaveLength(2));
  });

  it('stops waiting on a slow check, yet keeps its late answer without asking twice', async () => {
    vi.spyOn(console, 'log').mockImplementation(() => {});
    vi.useFakeTimers();
    const bridge = installBridge();

    const result = vodMayStutter('x1', '13', MOVIE);
    await vi.advanceTimersByTimeAsync(CONFIG.XTREAM.MP4_CHECK_TIMEOUT);
    await expect(result).resolves.toBeNull();
    const reopened = vodMayStutter('x1', '13', MOVIE);
    await vi.advanceTimersByTimeAsync(0);
    expect(bridge.calls).toHaveLength(1);

    bridge.calls[0].reply({ returnValue: true, delayMs: 1057 });
    await expect(reopened).resolves.toBe(true);
    expect(cache.store.get('x1|mp4_gap|vod|13')).toEqual({ delayMs: 1057 });
  });

  it('asks again once a kept answer is older than its lifetime', async () => {
    const bridge = installBridge();
    cache.store.set('x1|mp4_gap|vod|16', { delayMs: 62 });
    cache.getCachedCatalog.mockImplementationOnce(async (key: string) =>
      ({ key, data: { delayMs: 62 }, timestamp: Date.now() - CONFIG.XTREAM.MP4_CHECK_TTL - 1 }));

    const result = vodMayStutter('x1', '16', MOVIE);
    await vi.waitFor(() => expect(bridge.calls).toHaveLength(1));
    bridge.calls[0].reply({ returnValue: true, delayMs: 1057 });

    await expect(result).resolves.toBe(true);
  });

  it('does not check off webOS or a copy that is not an MP4', async () => {
    await expect(vodMayStutter('x1', '14', MOVIE)).resolves.toBeNull();
    const bridge = installBridge();
    await expect(vodMayStutter('x1', '15', 'http://host/movie/u/p/15.mkv')).resolves.toBeNull();
    expect(bridge.calls).toHaveLength(0);
  });
});
