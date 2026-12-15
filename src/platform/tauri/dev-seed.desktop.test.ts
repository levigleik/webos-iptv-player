// @vitest-environment jsdom
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { StorageService } from '../../services/storage-service';
import { seedDevXtreamAccount } from './dev-seed';

function setLocation(url: string): void {
  Object.defineProperty(window, 'location', {
    configurable: true,
    value: new URL(url),
  });
}

describe('seedDevXtreamAccount', () => {
  const originalLocation = window.location;

  beforeEach(() => {
    localStorage.clear();
    setLocation('http://127.0.0.1:1420/');
  });

  afterEach(() => {
    vi.restoreAllMocks();
    vi.unstubAllGlobals();
    Object.defineProperty(window, 'location', {
      configurable: true,
      value: originalLocation,
    });
  });

  it('skips when not on 127.0.0.1:1420', async () => {
    setLocation('http://localhost:3000/');
    const fetchMock = vi.fn<typeof fetch>();
    vi.stubGlobal('fetch', fetchMock);

    expect(await seedDevXtreamAccount()).toBe(false);
    expect(fetchMock).not.toHaveBeenCalled();
    expect(StorageService.getPlaylists()).toEqual([]);
  });

  it('skips when accounts already exist', async () => {
    StorageService.setPlaylists([{
      id: 'existing-1',
      name: 'Existing',
      url: 'http://host/existing.m3u',
    }]);
    const fetchMock = vi.fn<typeof fetch>();
    vi.stubGlobal('fetch', fetchMock);

    expect(await seedDevXtreamAccount()).toBe(false);
    expect(fetchMock).not.toHaveBeenCalled();
    expect(StorageService.getPlaylists()).toHaveLength(1);
  });

  it('seeds an Xtream account when /__dev/xtream-seed returns 200', async () => {
    const fetchMock = vi.fn<typeof fetch>().mockResolvedValue(
      new Response(JSON.stringify({
        url: 'http://host/a/',
        username: 'u1',
        password: 'p1',
      }), {
        status: 200,
        headers: { 'Content-Type': 'application/json' },
      }),
    );
    vi.stubGlobal('fetch', fetchMock);

    expect(await seedDevXtreamAccount()).toBe(true);
    expect(fetchMock).toHaveBeenCalledWith('/__dev/xtream-seed', { cache: 'no-store' });

    const saved = StorageService.getPlaylists();
    expect(saved).toHaveLength(1);
    expect(saved[0]).toMatchObject({
      name: 'host/a',
      url: 'http://host/a',
      source: 'xtream',
      xtream: {
        username: 'u1',
        password: 'p1',
        liveOutput: 'ts',
      },
    });
    expect(saved[0]!.id).toBeTruthy();
  });
});
