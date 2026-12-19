import { invoke, isTauri } from '@tauri-apps/api/core';
import type { PlaylistEntry } from '../../types';
import { createLogger } from '../../utils/logger';

const log = createLogger('DesktopLocalPlaylists');
const LOCAL_PLAYLIST_SCHEME = 'local-playlist://';

export interface PickedLocalPlaylist {
  id: string;
  name: string;
  url: string;
}

export function localPlaylistIdFromUrl(url: string | undefined | null): string | null {
  if (!url || typeof url !== 'string') return null;
  if (url.indexOf(LOCAL_PLAYLIST_SCHEME) !== 0) return null;
  const id = url.slice(LOCAL_PLAYLIST_SCHEME.length).trim();
  return /^[0-9a-f]{32}$/.test(id) ? id : null;
}

export async function pickLocalPlaylist(): Promise<PickedLocalPlaylist | null> {
  if (!isTauri()) return null;
  return await invoke<PickedLocalPlaylist | null>('local_playlist_pick');
}

export async function deleteLocalPlaylist(id: string): Promise<void> {
  if (!isTauri() || !/^[0-9a-f]{32}$/.test(id)) return;
  try {
    await invoke('local_playlist_delete', { id });
  } catch (err) {
    log.warn('Failed to delete local playlist copy', err);
  }
}

export function deleteRemovedLocalPlaylists(
  previous: readonly PlaylistEntry[],
  next: readonly PlaylistEntry[],
): void {
  if (!isTauri()) return;
  const kept = new Set<string>();
  for (const entry of next) {
    const id = localPlaylistIdFromUrl(entry.url);
    if (id) kept.add(id);
  }
  for (const entry of previous) {
    const id = localPlaylistIdFromUrl(entry.url);
    if (id && !kept.has(id)) {
      void deleteLocalPlaylist(id);
    }
  }
}
