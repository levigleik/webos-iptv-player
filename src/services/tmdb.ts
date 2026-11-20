import { getLocale } from '../i18n';
import { fetchWithTimeout } from '../utils/fetch-helper';
import { createLogger } from '../utils/logger';
import type { RelatedPick } from '../utils/related-titles';
import { StorageService } from './storage-service';

const log = createLogger('TMDB');

const API = 'https://api.themoviedb.org/3';
const TIMEOUT_MS = 8000;
// Recommendations alone can come back short for a little-known title.
const ENOUGH_PICKS = 10;

const cache = new Map<string, RelatedPick[]>();

interface TmdbMovie {
  title?: unknown;
  original_title?: unknown;
  release_date?: unknown;
}

function pick(movie: TmdbMovie): RelatedPick | null {
  const title = typeof movie.title === 'string' ? movie.title : '';
  const originalTitle = typeof movie.original_title === 'string' ? movie.original_title : '';
  if (!title && !originalTitle) return null;
  const year = Number(String(movie.release_date ?? '').slice(0, 4)) || 0;
  return { title, originalTitle, year };
}

// A v4 read access token is a JWT; anything else is a v3 API key.
function request(path: string, key: string): Promise<Response> {
  const language = getLocale() === 'en' ? 'en-US' : getLocale();
  const bearer = key.indexOf('eyJ') === 0;
  const query = `language=${encodeURIComponent(language)}&page=1${bearer ? '' : `&api_key=${encodeURIComponent(key)}`}`;
  return fetchWithTimeout(`${API}${path}?${query}`, bearer
    ? { headers: { Authorization: `Bearer ${key}` } }
    : {}, TIMEOUT_MS);
}

async function movies(path: string, key: string): Promise<RelatedPick[]> {
  const response = await request(path, key);
  const body = await response.json() as { results?: unknown };
  const results = Array.isArray(body.results) ? body.results as TmdbMovie[] : [];
  return results.map(pick).filter((item): item is RelatedPick => item !== null);
}

export const Tmdb = {
  isConfigured(): boolean {
    return StorageService.getTmdbApiKey().trim() !== '';
  },

  /** TMDB's recommendations for a movie, topped up with its similar titles;
   *  empty without a key or when TMDB can't be reached. */
  async similarMovies(tmdbId: string): Promise<RelatedPick[]> {
    const key = StorageService.getTmdbApiKey().trim();
    const id = tmdbId.trim();
    if (!key || !/^\d+$/.test(id)) return [];
    const cacheKey = `${getLocale()}|${id}`;
    const cached = cache.get(cacheKey);
    if (cached) return cached;
    try {
      let picks = await movies(`/movie/${id}/recommendations`, key);
      if (picks.length < ENOUGH_PICKS) picks = picks.concat(await movies(`/movie/${id}/similar`, key));
      cache.set(cacheKey, picks);
      return picks;
    } catch (error) {
      const status = /HTTP (\d+)/.exec(String(error));
      log.warn('TMDB similar titles unavailable', 'event=tmdb.similar.failed',
        `reason=${status ? `http_${status[1]}` : 'network'}`);
      return [];
    }
  },

  clearCache(): void {
    cache.clear();
  },
};
