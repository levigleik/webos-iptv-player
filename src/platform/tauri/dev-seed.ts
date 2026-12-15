import { StorageService } from '../../services/storage-service';
import type { PlaylistEntry } from '../../types';
import { genPlaylistId } from '../../utils/playlist';
import { normalizeXtreamBaseUrl, normalizeXtreamLiveOutputPreference } from '../../utils/xtream-url';

interface DevXtreamSeed {
  url?: unknown;
  username?: unknown;
  password?: unknown;
}

export async function seedDevXtreamAccount(): Promise<boolean> {
  if (typeof window === 'undefined') return false;
  if (window.location.hostname !== '127.0.0.1' || window.location.port !== '1420') return false;
  if (StorageService.getPlaylists().length > 0) return false;

  try {
    const res = await fetch('/__dev/xtream-seed', { cache: 'no-store' });
    if (res.status !== 200) return false;
    const data = await res.json() as DevXtreamSeed;
    const url = typeof data?.url === 'string' ? data.url.trim() : '';
    const username = typeof data?.username === 'string' ? data.username.trim() : '';
    const password = typeof data?.password === 'string' ? data.password.trim() : '';
    if (!url || !username || !password) return false;

    const base = normalizeXtreamBaseUrl(url);
    const entry: PlaylistEntry = {
      id: genPlaylistId(),
      name: base.replace(/^https?:\/\//i, ''),
      url: base,
      source: 'xtream',
      xtream: {
        username,
        password,
        liveOutput: normalizeXtreamLiveOutputPreference(undefined),
      },
    };
    return StorageService.setPlaylists([entry]);
  } catch {
    return false;
  }
}
