// @vitest-environment jsdom
import { afterEach, describe, expect, it, vi } from 'vitest';
import { deleteRemovedLocalPlaylists, localPlaylistIdFromUrl, pickLocalPlaylist } from './local-playlists';

const mocks = vi.hoisted(() => ({
  isTauri: vi.fn<() => boolean>(() => true),
  invoke: vi.fn<(command: string, args?: unknown) => Promise<unknown>>(),
}));

vi.mock('@tauri-apps/api/core', () => ({ isTauri: mocks.isTauri, invoke: mocks.invoke }));

afterEach(() => {
  mocks.invoke.mockReset();
  mocks.isTauri.mockReturnValue(true);
});

describe('desktop local playlists', () => {
  it('parses valid 32-char hex local-playlist URLs and rejects invalid ones', () => {
    const id = '0123456789abcdef0123456789abcdef';
    expect(localPlaylistIdFromUrl(`local-playlist://${id}`)).toBe(id);
    expect(localPlaylistIdFromUrl('local-playlist://../etc/passwd')).toBeNull();
    expect(localPlaylistIdFromUrl('http://host/list.m3u')).toBeNull();
  });

  it('returns null when the user cancels the native picker', async () => {
    mocks.invoke.mockResolvedValueOnce(null);
    await expect(pickLocalPlaylist()).resolves.toBeNull();
    expect(mocks.invoke).toHaveBeenCalledWith('local_playlist_pick');
  });

  it('deletes removed local playlist copies while preserving kept ones', () => {
    mocks.invoke.mockResolvedValue(undefined);
    const id1 = '0123456789abcdef0123456789abcdef';
    const id2 = 'fedcba9876543210fedcba9876543210';
    deleteRemovedLocalPlaylists(
      [
        { id: 'p1', name: 'One', url: `local-playlist://${id1}` },
        { id: 'p2', name: 'Two', url: `local-playlist://${id2}` },
      ],
      [{ id: 'p2', name: 'Two', url: `local-playlist://${id2}` }],
    );
    expect(mocks.invoke).toHaveBeenCalledTimes(1);
    expect(mocks.invoke).toHaveBeenCalledWith('local_playlist_delete', { id: id1 });
  });
});
