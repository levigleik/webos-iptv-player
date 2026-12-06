import { getLocale } from '../i18n';
import { fetchWithTimeout } from '../utils/fetch-helper';
import { createLogger } from '../utils/logger';
import { cleanMovieTitle, extractTitleYear, relatedTitleKey, type RelatedPick } from '../utils/related-titles';
import { StorageService } from './storage-service';

const log = createLogger('TMDB');

const API = 'https://api.themoviedb.org/3';
const PROFILE_IMAGE_BASE = 'https://image.tmdb.org/t/p/w185';
const PROFILE_PATH_RE = /^\/[A-Za-z0-9._-]+$/;
const TIMEOUT_MS = 8000;
const POSITIVE_INT = /^[1-9]\d*$/;
const MAX_KEYWORDS = 6;
const MAX_DIRECTOR_MOVIES = 6;
const MAX_CAST = 30;
const SIMILAR_MIN_VOTES = 100;
const DIRECTOR_MIN_VOTES = 150;

const cache = new Map<string, RelatedPick[]>();
const castCache = new Map<string, TmdbCastMember[]>();
const overviews = new Map<string, string>();
const resolvedIds = new Map<string, string>();
const pendingDetails = new Map<string, Promise<TmdbDetailResponse>>();
const pendingResolutions = new Map<string, Promise<string>>();

export interface TmdbMovieLookup {
  imdbId?: string;
  title?: string;
  year?: number;
}

export interface TmdbCastMember {
  id: number;
  name: string;
  character: string;
  photo: string;
}

interface TmdbMovie {
  id?: unknown;
  title?: unknown;
  original_title?: unknown;
  release_date?: unknown;
  genre_ids?: unknown;
  vote_count?: unknown;
  vote_average?: unknown;
  adult?: unknown;
}

interface TmdbCrewMovie extends TmdbMovie {
  job?: unknown;
}

interface TmdbDetailResponse {
  overview?: unknown;
  release_date?: unknown;
  genres?: unknown;
  belongs_to_collection?: unknown;
  recommendations?: { results?: unknown; total_pages?: unknown };
  similar?: { results?: unknown };
  keywords?: { keywords?: unknown };
  credits?: { cast?: unknown; crew?: unknown };
}

interface ScoredCandidate {
  id: number;
  title: string;
  originalTitle: string;
  year: number;
  voteCount: number;
  voteAverage: number;
  sharedGenres: number;
  inCollection: boolean;
  score: number;
  sources: Set<string>;
}

function parseYear(releaseDate: unknown): number {
  return Number(String(releaseDate ?? '').slice(0, 4)) || 0;
}

function positiveId(value: unknown): number {
  const num = Number(value);
  return Number.isInteger(num) && num > 0 ? num : 0;
}

function asMovies(value: unknown): TmdbMovie[] {
  return Array.isArray(value) ? value as TmdbMovie[] : [];
}

function extractIds(value: unknown, limit?: number): number[] {
  if (!Array.isArray(value)) return [];
  const ids: number[] = [];
  for (const entry of value) {
    const id = positiveId(entry && typeof entry === 'object' ? (entry as { id?: unknown }).id : entry);
    if (id && ids.indexOf(id) < 0) {
      ids.push(id);
      if (limit && ids.length >= limit) break;
    }
  }
  return ids;
}

function findDirectorId(crew: unknown): number {
  if (!Array.isArray(crew)) return 0;
  for (const member of crew) {
    if (!member || typeof member !== 'object') continue;
    const entry = member as { job?: unknown; id?: unknown };
    if (entry.job === 'Director') {
      const id = positiveId(entry.id);
      if (id) return id;
    }
  }
  return 0;
}

function parseCast(rawCast: unknown): TmdbCastMember[] {
  if (!Array.isArray(rawCast)) return [];
  const entries: Array<{ member: TmdbCastMember; order: number; index: number }> = [];
  const seen = new Set<number>();
  for (let i = 0; i < rawCast.length; i++) {
    const raw = rawCast[i];
    if (!raw || typeof raw !== 'object') continue;
    const item = raw as {
      id?: unknown;
      name?: unknown;
      character?: unknown;
      profile_path?: unknown;
      order?: unknown;
    };
    const id = positiveId(item.id);
    const name = typeof item.name === 'string' ? item.name.trim() : '';
    if (!id || !name || seen.has(id)) continue;
    seen.add(id);
    const character = typeof item.character === 'string' ? item.character.trim() : '';
    const profilePath = typeof item.profile_path === 'string' ? item.profile_path.trim() : '';
    const photo = PROFILE_PATH_RE.test(profilePath) ? `${PROFILE_IMAGE_BASE}${profilePath}` : '';
    const order = typeof item.order === 'number' && Number.isFinite(item.order) ? item.order : Infinity;
    entries.push({ member: { id, name, character, photo }, order, index: i });
  }
  entries.sort((a, b) => (a.order - b.order) || (a.index - b.index));
  return entries.slice(0, MAX_CAST).map((entry) => entry.member);
}

// A v4 read access token is a JWT; anything else is a v3 API key.
function request(path: string, key: string, extraParams = ''): Promise<Response> {
  const language = getLocale() === 'en' ? 'en-US' : getLocale();
  const bearer = key.indexOf('eyJ') === 0;
  const query = `language=${encodeURIComponent(language)}${extraParams ? `&${extraParams}` : ''}${
    bearer ? '' : `&api_key=${encodeURIComponent(key)}`
  }`;
  return fetchWithTimeout(`${API}${path}?${query}`, bearer
    ? { headers: { Authorization: `Bearer ${key}` } }
    : {}, TIMEOUT_MS);
}

async function fetchJson<T>(path: string, key: string, extraParams = ''): Promise<T> {
  const response = await request(path, key, extraParams);
  return await response.json() as T;
}

function fetchOptional<T>(path: string, key: string, extraParams = ''): Promise<T | null> {
  return fetchJson<T>(path, key, extraParams).catch(() => null);
}

function resolveMovieId(
  tmdbId: string,
  key: string,
  lookup?: TmdbMovieLookup,
): Promise<string> {
  const direct = tmdbId.trim();
  if (POSITIVE_INT.test(direct)) return Promise.resolve(direct);
  if (!lookup) return Promise.resolve('');

  const keyStr = `${getLocale()}|${(lookup.imdbId ?? '').trim()}|${(lookup.title ?? '').trim()}|${lookup.year ?? 0}`;
  const inFlight = pendingResolutions.get(keyStr);
  if (inFlight) return inFlight;

  const task = (async (): Promise<string> => {
    try {
      return await resolveMovieIdUncached(key, lookup);
    } finally {
      pendingResolutions.delete(keyStr);
    }
  })();
  pendingResolutions.set(keyStr, task);
  return task;
}

async function resolveMovieIdUncached(
  key: string,
  lookup: TmdbMovieLookup,
): Promise<string> {
  const imdb = (lookup.imdbId ?? '').trim().replace(/^tt/i, '');
  if (/^0*[1-9]\d*$/.test(imdb)) {
    const imdbKey = `imdb|${imdb}`;
    const cached = resolvedIds.get(imdbKey);
    if (cached) return cached;
    if (cached === undefined) {
      const found = await fetchOptional<{ movie_results?: unknown }>(
        `/find/tt${imdb}`, key, 'external_source=imdb_id',
      );
      if (found) {
        const first = asMovies(found.movie_results)[0];
        const id = first ? positiveId(first.id) : 0;
        const result = id ? String(id) : '';
        resolvedIds.set(imdbKey, result);
        if (result) return result;
      }
    }
  }

  const rawTitle = (lookup.title ?? '').trim();
  if (!rawTitle) return '';
  const cleaned = cleanMovieTitle(rawTitle);
  const targetKey = relatedTitleKey(cleaned);
  if (!targetKey) return '';
  const targetYear = (lookup.year && lookup.year > 0 ? lookup.year : 0) || extractTitleYear(rawTitle);
  const titleCacheKey = `${getLocale()}|title|${targetKey}|${targetYear}`;
  const cached = resolvedIds.get(titleCacheKey);
  if (cached !== undefined) return cached;

  const searched = await fetchOptional<{ results?: unknown }>(
    '/search/movie', key, `query=${encodeURIComponent(cleaned)}&include_adult=false&page=1`,
  );
  if (!searched) return '';

  let bestId = 0;
  let bestGap = Infinity;
  let bestVotes = -1;
  for (const movie of asMovies(searched.results)) {
    const id = positiveId(movie.id);
    if (!id || movie.adult === true) continue;
    const title = typeof movie.title === 'string' ? movie.title : '';
    const original = typeof movie.original_title === 'string' ? movie.original_title : '';
    if (relatedTitleKey(title) !== targetKey && relatedTitleKey(original) !== targetKey) continue;
    const year = parseYear(movie.release_date);
    if (targetYear > 0 && (year === 0 || Math.abs(targetYear - year) > 2)) continue;
    const gap = targetYear > 0 ? Math.abs(targetYear - year) : 0;
    const votes = Number(movie.vote_count) || 0;
    if (gap < bestGap || (gap === bestGap && votes > bestVotes)) {
      bestGap = gap;
      bestVotes = votes;
      bestId = id;
    }
  }
  const result = bestId ? String(bestId) : '';
  resolvedIds.set(titleCacheKey, result);
  return result;
}

// One /movie/{id} call feeds similar titles, cast photos, and overview cache.
function fetchMovieDetail(locale: string, id: string, key: string): Promise<TmdbDetailResponse> {
  const cacheKey = `${locale}|${id}`;
  const inFlight = pendingDetails.get(cacheKey);
  if (inFlight) return inFlight;

  const task = (async (): Promise<TmdbDetailResponse> => {
    try {
      const detail = await fetchJson<TmdbDetailResponse>(
        `/movie/${id}`, key, 'append_to_response=recommendations,similar,keywords,credits',
      );
      if (typeof detail.overview === 'string' && detail.overview.trim()) {
        overviews.set(`${locale}|movie|${id}`, detail.overview.trim());
      }
      castCache.set(cacheKey, parseCast(detail.credits?.cast));
      return detail;
    } finally {
      pendingDetails.delete(cacheKey);
    }
  })();
  pendingDetails.set(cacheKey, task);
  return task;
}

function rankRelated(
  movieId: number,
  targetGenres: Set<number>,
  targetYear: number,
  sources: {
    collection: TmdbMovie[];
    rec1: TmdbMovie[];
    rec2: TmdbMovie[];
    discover: TmdbMovie[];
    director: TmdbMovie[];
    similar: TmdbMovie[];
  },
): RelatedPick[] {
  const candidates = new Map<number, ScoredCandidate>();

  const countSharedGenres = (genreIds: number[]): number => {
    let shared = 0;
    for (const gid of genreIds) {
      if (targetGenres.has(gid)) shared++;
    }
    return shared;
  };

  const add = (
    movie: TmdbMovie,
    bonus: number,
    source: string,
    requireGenre = false,
    minVotes = 0,
  ): void => {
    const id = positiveId(movie.id);
    if (!id || id === movieId || movie.adult === true) return;
    const title = typeof movie.title === 'string' ? movie.title.trim() : '';
    const originalTitle = typeof movie.original_title === 'string' ? movie.original_title.trim() : '';
    if (!title && !originalTitle) return;

    const voteCount = Number(movie.vote_count) || 0;
    if (voteCount < minVotes) return;

    const sharedGenres = countSharedGenres(extractIds(movie.genre_ids));
    if (requireGenre && targetGenres.size > 0 && sharedGenres === 0) return;

    let entry = candidates.get(id);
    if (!entry) {
      entry = {
        id,
        title,
        originalTitle,
        year: parseYear(movie.release_date),
        voteCount,
        voteAverage: Number(movie.vote_average) || 0,
        sharedGenres,
        inCollection: false,
        score: 0,
        sources: new Set<string>(),
      };
      candidates.set(id, entry);
    } else {
      if (sharedGenres > entry.sharedGenres) entry.sharedGenres = sharedGenres;
      if (voteCount > entry.voteCount) {
        entry.voteCount = voteCount;
        entry.voteAverage = Number(movie.vote_average) || entry.voteAverage;
      }
    }

    if (source === 'col') {
      entry.inCollection = true;
      if (!entry.sources.has('col')) {
        entry.sources.add('col');
        entry.score = bonus;
      }
      return;
    }
    if (entry.inCollection || entry.sources.has(source)) return;
    entry.sources.add(source);
    entry.score += bonus;
  };

  // Same-franchise films always lead, ordered chronologically.
  const collectionParts = sources.collection.slice().sort((a, b) => {
    const da = typeof a.release_date === 'string' && a.release_date ? a.release_date : '9999-99-99';
    const db = typeof b.release_date === 'string' && b.release_date ? b.release_date : '9999-99-99';
    return da < db ? -1 : da > db ? 1 : 0;
  });
  for (let i = 0; i < collectionParts.length; i++) {
    add(collectionParts[i], 1000 - i * 2, 'col');
  }

  for (let i = 0; i < sources.rec1.length; i++) add(sources.rec1[i], 68 - i * 1.2, 'rec');
  for (let i = 0; i < sources.rec2.length; i++) add(sources.rec2[i], 44 - i * 0.8, 'rec');
  for (let i = 0; i < sources.discover.length; i++) add(sources.discover[i], 48 - i * 1.0, 'disc');

  const dirSeen = new Set<number>();
  const dirMovies = sources.director
    .filter((m) => {
      const id = positiveId(m.id);
      if (!id || id === movieId || m.adult === true || dirSeen.has(id)) return false;
      if (candidates.get(id)?.inCollection) return false;
      dirSeen.add(id);
      if ((Number(m.vote_count) || 0) < DIRECTOR_MIN_VOTES) return false;
      if (targetGenres.size > 0 && countSharedGenres(extractIds(m.genre_ids)) === 0) return false;
      return true;
    })
    .sort((a, b) =>
      ((Number(b.vote_count) || 0) * (Number(b.vote_average) || 0))
      - ((Number(a.vote_count) || 0) * (Number(a.vote_average) || 0)),
    )
    .slice(0, MAX_DIRECTOR_MOVIES);
  for (let i = 0; i < dirMovies.length; i++) {
    add(dirMovies[i], 60 - i * 2.5, 'dir', true, DIRECTOR_MIN_VOTES);
  }

  for (let i = 0; i < sources.similar.length; i++) {
    add(sources.similar[i], 28 - i * 0.7, 'sim', true, SIMILAR_MIN_VOTES);
  }

  const ranked: ScoredCandidate[] = [];
  candidates.forEach((entry) => {
    if (!entry.inCollection) {
      entry.score += Math.min(entry.sharedGenres, 3) * 8;
      if (targetGenres.size > 0 && entry.sharedGenres === 0) entry.score -= 20;

      if (entry.voteCount >= 2000) entry.score += 10;
      else if (entry.voteCount >= 500) entry.score += 6;
      else if (entry.voteCount >= 150) entry.score += 2;
      else if (entry.voteCount < 80) entry.score -= 14;

      if (entry.voteCount >= 50) {
        entry.score += Math.max(-8, Math.min(10, (entry.voteAverage - 6.2) * 4));
      }

      if (targetYear > 0 && entry.year > 0) {
        const gap = Math.abs(targetYear - entry.year);
        if (gap <= 12) entry.score += 4;
        else if (gap > 25 && entry.voteCount < 1000) entry.score -= 8;
      }
    }
    ranked.push(entry);
  });

  ranked.sort((a, b) => (b.score - a.score) || (b.voteCount - a.voteCount));
  return ranked.map((entry) => ({
    title: entry.title,
    originalTitle: entry.originalTitle,
    year: entry.year,
    tmdbId: String(entry.id),
  }));
}

export const Tmdb = {
  isConfigured(): boolean {
    return StorageService.getTmdbApiKey().trim() !== '';
  },

  /** Ranked related titles for a movie from TMDB: its franchise collection,
   *  multi-page recommendations, genre+keyword discovery, same-director films
   *  in the same genres, and quality-filtered similar titles. */
  async similarMovies(tmdbId: string, lookup?: TmdbMovieLookup): Promise<RelatedPick[]> {
    const key = StorageService.getTmdbApiKey().trim();
    if (!key) return [];
    const id = await resolveMovieId(tmdbId, key, lookup);
    if (!id) return [];

    const locale = getLocale();
    const cacheKey = `${locale}|${id}`;
    const cached = cache.get(cacheKey);
    if (cached) return cached;

    try {
      const detail = await fetchMovieDetail(locale, id, key);

      const genreIds = extractIds(detail.genres);
      const targetGenres = new Set<number>(genreIds);
      const targetYear = parseYear(detail.release_date);
      const collectionId = detail.belongs_to_collection && typeof detail.belongs_to_collection === 'object'
        ? positiveId((detail.belongs_to_collection as { id?: unknown }).id)
        : 0;
      const rec1 = asMovies(detail.recommendations?.results);
      const hasRec2 = (Number(detail.recommendations?.total_pages) || 0) >= 2;
      const similar = asMovies(detail.similar?.results);
      const keywordIds = extractIds(detail.keywords?.keywords, MAX_KEYWORDS);
      const directorId = findDirectorId(detail.credits?.crew);

      const [collectionRes, rec2Res, discoverRes, directorRes] = await Promise.all([
        collectionId
          ? fetchOptional<{ parts?: unknown }>(`/collection/${collectionId}`, key)
          : Promise.resolve(null),
        hasRec2
          ? fetchOptional<{ results?: unknown }>(`/movie/${id}/recommendations`, key, 'page=2')
          : Promise.resolve(null),
        genreIds.length > 0 && keywordIds.length > 0
          ? fetchOptional<{ results?: unknown }>(
            '/discover/movie',
            key,
            `with_genres=${genreIds.slice(0, 2).join(',')}&with_keywords=${keywordIds.join('|')}&vote_count.gte=150&include_adult=false&sort_by=popularity.desc&page=1`,
          )
          : Promise.resolve(null),
        directorId
          ? fetchOptional<{ crew?: unknown }>(`/person/${directorId}/movie_credits`, key)
          : Promise.resolve(null),
      ]);

      const directorCrew = Array.isArray(directorRes?.crew)
        ? (directorRes!.crew as TmdbCrewMovie[]).filter((m) => m && m.job === 'Director')
        : [];

      const picks = rankRelated(Number(id), targetGenres, targetYear, {
        collection: asMovies(collectionRes?.parts),
        rec1,
        rec2: asMovies(rec2Res?.results),
        discover: asMovies(discoverRes?.results),
        director: directorCrew,
        similar,
      });
      cache.set(cacheKey, picks);
      return picks;
    } catch (error) {
      const status = /HTTP (\d+)/.exec(String(error));
      log.warn('TMDB similar titles unavailable', 'event=tmdb.similar.failed',
        `reason=${status ? `http_${status[1]}` : 'network'}`);
      return [];
    }
  },

  /** Billed cast with TMDB profile photos for a movie; shares the /movie/{id}
   *  request with similarMovies so no extra call is made when both run. */
  async movieCast(tmdbId: string, lookup?: TmdbMovieLookup): Promise<TmdbCastMember[]> {
    const key = StorageService.getTmdbApiKey().trim();
    if (!key) return [];
    const id = await resolveMovieId(tmdbId, key, lookup);
    if (!id) return [];

    const locale = getLocale();
    const cacheKey = `${locale}|${id}`;
    const cached = castCache.get(cacheKey);
    if (cached) return cached;

    try {
      await fetchMovieDetail(locale, id, key);
      return castCache.get(cacheKey) ?? [];
    } catch (error) {
      const status = /HTTP (\d+)/.exec(String(error));
      log.warn('TMDB cast unavailable', 'event=tmdb.cast.failed',
        `reason=${status ? `http_${status[1]}` : 'network'}`);
      return [];
    }
  },

  /** A movie's or series' synopsis in the app's language; empty without a
   *  key, when TMDB has none, or when it can't be reached. */
  async overview(kind: 'movie' | 'tv', tmdbId: string): Promise<string> {
    const key = StorageService.getTmdbApiKey().trim();
    const id = tmdbId.trim();
    if (!key || !POSITIVE_INT.test(id)) return '';
    const cacheKey = `${getLocale()}|${kind}|${id}`;
    const cached = overviews.get(cacheKey);
    if (cached !== undefined) return cached;
    try {
      const body = await fetchJson<{ overview?: unknown }>(`/${kind}/${id}`, key);
      const text = typeof body.overview === 'string' ? body.overview.trim() : '';
      overviews.set(cacheKey, text);
      return text;
    } catch (error) {
      const status = /HTTP (\d+)/.exec(String(error));
      log.warn('TMDB synopsis unavailable', 'event=tmdb.overview.failed', `kind=${kind}`,
        `reason=${status ? `http_${status[1]}` : 'network'}`);
      return '';
    }
  },

  clearCache(): void {
    cache.clear();
    castCache.clear();
    overviews.clear();
    resolvedIds.clear();
    pendingDetails.clear();
    pendingResolutions.clear();
  },
};
