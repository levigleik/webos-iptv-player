// @vitest-environment jsdom
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { StorageService } from '../../services/storage-service';
import { getOmdbApiKey, setOmdbApiKey } from '../../services/catalog-ratings';
import { seedDesktopMetadataKeys, seedDesktopXtreamAccount } from './xtream-seed';

function setLocation(url: string): void {
  Object.defineProperty(window, 'location', {
    configurable: true,
    value: new URL(url),
  });
}

describe('seedDesktopXtreamAccount', () => {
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

    expect(await seedDesktopXtreamAccount()).toBe(false);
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

    expect(await seedDesktopXtreamAccount()).toBe(false);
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

    expect(await seedDesktopXtreamAccount()).toBe(true);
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

  it('imports the packaged account once without calling the dev server', async () => {
    setLocation('https://tauri.localhost/');
    const fetchMock = vi.fn<typeof fetch>();
    vi.stubGlobal('fetch', fetchMock);
    const seed = { url: 'http://host/a', username: 'u1', password: 'p1' };

    expect(await seedDesktopXtreamAccount(seed)).toBe(true);
    expect(StorageService.getPlaylists()[0]?.xtream).toMatchObject({ username: 'u1', password: 'p1' });
    expect(await seedDesktopXtreamAccount({ ...seed, username: 'u2' })).toBe(false);
    expect(StorageService.getPlaylists()[0]?.xtream?.username).toBe('u1');
    expect(StorageService.setPlaylists([])).toBe(true);
    expect(await seedDesktopXtreamAccount(seed)).toBe(false);
    expect(fetchMock).not.toHaveBeenCalled();
  });

  it('keeps the private account out of a profile that already had playlists', async () => {
    setLocation('https://tauri.localhost/');
    StorageService.setPlaylists([{ id: 'existing-1', name: 'Existing', url: 'http://host/a.m3u' }]);
    const seed = { url: 'http://host/a', username: 'u1', password: 'p1' };

    expect(await seedDesktopXtreamAccount(seed)).toBe(false);
    expect(StorageService.getPlaylists()[0]?.id).toBe('existing-1');
    expect(StorageService.setPlaylists([])).toBe(true);
    expect(await seedDesktopXtreamAccount(seed)).toBe(false);
  });
});

describe('seedDesktopMetadataKeys', () => {
  beforeEach(() => localStorage.clear());

  it('stores the packaged OMDb and TMDB keys when none are set', () => {
    seedDesktopMetadataKeys({ omdb: ' k1 ', tmdb: 'k2' });
    expect(getOmdbApiKey()).toBe('k1');
    expect(StorageService.getTmdbApiKey()).toBe('k2');
  });

  it('keeps keys the user already entered', () => {
    setOmdbApiKey('mine1');
    StorageService.setTmdbApiKey('mine2');
    seedDesktopMetadataKeys({ omdb: 'k1', tmdb: 'k2' });
    expect(getOmdbApiKey()).toBe('mine1');
    expect(StorageService.getTmdbApiKey()).toBe('mine2');
  });

  it('does nothing without packaged keys', () => {
    seedDesktopMetadataKeys(null);
    expect(getOmdbApiKey()).toBe('');
    expect(StorageService.getTmdbApiKey()).toBe('');
  });
});
