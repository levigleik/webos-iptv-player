import { getOmdbApiKey, setOmdbApiKey } from '../../services/catalog-ratings';
import { StorageService } from '../../services/storage-service';
import type { PlaylistEntry } from '../../types';
import { genPlaylistId } from '../../utils/playlist';
import { normalizeXtreamBaseUrl, normalizeXtreamLiveOutputPreference } from '../../utils/xtream-url';

interface XtreamSeed {
  url?: unknown;
  username?: unknown;
  password?: unknown;
}

interface MetadataKeys {
  omdb?: unknown;
  tmdb?: unknown;
}

// Fills only empty keys, so a key typed in Settings survives a newer build.
export function seedDesktopMetadataKeys(
  keys: MetadataKeys | null = __TAURI_METADATA_KEYS__,
): void {
  const omdb = typeof keys?.omdb === 'string' ? keys.omdb.trim() : '';
  const tmdb = typeof keys?.tmdb === 'string' ? keys.tmdb.trim() : '';
  if (omdb && !getOmdbApiKey()) setOmdbApiKey(omdb);
  if (tmdb && !StorageService.getTmdbApiKey().trim()) StorageService.setTmdbApiKey(tmdb);
}

export async function seedDesktopXtreamAccount(
  buildSeed: XtreamSeed | null = __TAURI_XTREAM_SEED__,
): Promise<boolean> {
  if (typeof window === 'undefined') return false;
  if (!buildSeed && StorageService.getPlaylists().length > 0) return false;

  try {
    let data = buildSeed;
    if (!data) {
      if (window.location.hostname !== '127.0.0.1' || window.location.port !== '1420') return false;
      const res = await fetch('/__dev/xtream-seed', { cache: 'no-store' });
      if (res.status !== 200) return false;
      data = await res.json() as XtreamSeed;
    }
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
    if (buildSeed) return StorageService.seedPackagedPlaylist(entry);
    return StorageService.getPlaylists().length === 0 && StorageService.setPlaylists([entry]);
  } catch {
    return false;
  }
}
