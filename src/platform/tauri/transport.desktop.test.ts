// @vitest-environment jsdom
import { afterEach, describe, expect, it, vi } from 'vitest';
import { resolveFetchUrl, setDesktopTransport } from '../../utils/fetch-helper';
import { StorageService } from '../../services/storage-service';
import { collectAllowedOrigins, initDesktopTransport, syncDesktopTransportOrigins } from './transport';

const mocks = vi.hoisted(() => ({
  isTauri: vi.fn<() => boolean>(() => true),
  invoke: vi.fn<(command: string, args?: unknown) => Promise<unknown>>(),
}));

vi.mock('@tauri-apps/api/core', () => ({ isTauri: mocks.isTauri, invoke: mocks.invoke }));
vi.mock('../../workers/app-worker-client', () => ({
  runAppWorkerTask: vi.fn<() => Promise<void>>().mockResolvedValue(undefined),
}));

afterEach(() => {
  setDesktopTransport(null);
  vi.restoreAllMocks();
  mocks.invoke.mockReset();
  mocks.isTauri.mockReturnValue(true);
});

describe('desktop transport', () => {
  it('rewrites remote HTTP/HTTPS and local-playlist URLs through the loopback proxy', async () => {
    mocks.invoke.mockImplementation(async (command: string) => {
      if (command === 'transport_config') {
        return { baseUrl: 'http://127.0.0.1:45123', token: '0123456789abcdef0123456789abcdef' };
      }
      return undefined;
    });
    vi.spyOn(StorageService, 'getPlaylists').mockReturnValue([
      { id: 'p1', name: 'P1', url: 'http://host/list.m3u' },
    ]);
    vi.spyOn(StorageService, 'getManualEpgSources').mockReturnValue([
      { url: 'https://epg.host/guide.xml', playlistIds: [] },
    ]);

    const config = await initDesktopTransport();
    expect(config).toEqual({
      baseUrl: 'http://127.0.0.1:45123',
      token: '0123456789abcdef0123456789abcdef',
    });
    expect(resolveFetchUrl('http://host/list.m3u')).toBe(
      'http://127.0.0.1:45123/proxy/0123456789abcdef0123456789abcdef?url=http%3A%2F%2Fhost%2Flist.m3u',
    );
    expect(resolveFetchUrl('local-playlist://0123456789abcdef0123456789abcdef')).toBe(
      'http://127.0.0.1:45123/local-playlist/0123456789abcdef0123456789abcdef/0123456789abcdef0123456789abcdef',
    );
    expect(resolveFetchUrl('http://127.0.0.1:45123/proxy/already')).toBe(
      'http://127.0.0.1:45123/proxy/already',
    );
    expect(collectAllowedOrigins()).toContain('http://host');
    expect(collectAllowedOrigins()).toContain('https://epg.host');
  });

  it('syncs extra origins to Rust via transport_allow_origins', async () => {
    mocks.invoke.mockResolvedValue(undefined);
    vi.spyOn(StorageService, 'getPlaylists').mockReturnValue([]);
    vi.spyOn(StorageService, 'getManualEpgSources').mockReturnValue([]);
    await syncDesktopTransportOrigins(['http://extra.host:8080/live']);
    expect(mocks.invoke).toHaveBeenCalledWith('transport_allow_origins', {
      origins: expect.arrayContaining(['http://extra.host:8080']),
    });
  });
});
