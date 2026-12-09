import { CONFIG } from '../config';
import { getLocale } from '../i18n';
import type { SeriesInfo, SeriesItem, VodInfo, VodItem } from '../types';
import { ratingScore } from '../utils/catalog-sort';
import { fetchWithTimeout } from '../utils/fetch-helper';

const KEY = CONFIG.STORAGE_PREFIX + 'omdb_api_key';
const TMDB_KEY = CONFIG.STORAGE_PREFIX + 'tmdb_api_key';
const CACHE = CONFIG.STORAGE_PREFIX + 'imdb_ratings';
const LIMIT = 1024;
const TIMEOUT = 6000;
const OMDB = 'https://www.omdbapi.com/';
const TMDB = 'https://api.themoviedb.org/3';

type CatalogItem = VodItem | SeriesItem;
type CatalogInfo = VodInfo | SeriesInfo;
type Kind = 'movie' | 'series';
interface Metadata { overview: string; imdbId: string }
interface RatingUpdate { overview: string; rated: boolean }

const emptyUpdate: RatingUpdate = { overview: '', rated: false };
const pending = new Map<string, Promise<RatingUpdate>>();
let ratings: Map<string, string> | undefined;

function read(key: string): string {
  try {
    const value: unknown = JSON.parse(localStorage.getItem(key) ?? 'null');
    return typeof value === 'string' ? value : '';
  } catch {
    return '';
  }
}

function write(key: string, value: unknown): void {
  try {
    localStorage.setItem(key, JSON.stringify(value));
  } catch {
    // A full or unavailable store leaves the session cache usable.
  }
}

export function getOmdbApiKey(): string { return read(KEY); }
export function setOmdbApiKey(key: string): void { write(KEY, key.trim()); }
export function getRatingTmdbKey(): string { return read(TMDB_KEY); }
export function setRatingTmdbKey(key: string): void { write(TMDB_KEY, key.trim()); }

function cache(): Map<string, string> {
  if (ratings) return ratings;
  ratings = new Map();
  try {
    const entries: unknown = JSON.parse(localStorage.getItem(CACHE) ?? 'null');
    if (Array.isArray(entries)) {
      for (const entry of entries.slice(-LIMIT)) {
        if (!Array.isArray(entry) || typeof entry[0] !== 'string') continue;
        const score = ratingScore(entry[1]);
        if (score) ratings.set(entry[0], score);
      }
    }
  } catch {
    // Older or unavailable storage can be treated as an empty cache.
  }
  return ratings;
}

function kindOf(item: CatalogItem): Kind { return 'streamId' in item ? 'movie' : 'series'; }

function itemKey(item: CatalogItem): string {
  return JSON.stringify([item.accountId, kindOf(item), 'streamId' in item ? item.streamId : item.seriesId]);
}

export function imdbRating(item: CatalogItem): string { return cache().get(itemKey(item)) ?? ''; }

function titleKey(title: string): string {
  return title.normalize('NFD').replace(/[\u0300-\u036f]/g, '').toLowerCase()
    .replace(/['’]/g, '').replace(/\s*&\s*/g, ' and ').replace(/[^a-z0-9\u0080-\uffff]+/g, ' ').trim();
}

function cleanTitle(title: string): string {
  return title.replace(/\s+(?:(?:4k|uhd|fhd|hd|hdr|hybrid|dublado|legendado|dual)\s*)+$/i, '')
    .replace(/\s*[([](?:19|20)\d\d[)\]]\s*$/, '').trim();
}

function imdbIdFrom(value: unknown): string {
  if (typeof value !== 'string') return '';
  const digits = value.trim().replace(/^tt/i, '');
  return /^\d+$/.test(digits) && /[1-9]/.test(digits) ? 'tt' + ('0000000' + digits).slice(-Math.max(7, digits.length)) : '';
}

async function json(url: string, options: RequestInit = {}): Promise<Record<string, unknown> | null> {
  try {
    const response = await fetchWithTimeout(url, options, TIMEOUT);
    const data: unknown = await response.json();
    return data && typeof data === 'object' ? data as Record<string, unknown> : null;
  } catch {
    return null;
  }
}

async function tmdbJson(path: string, key: string, extra = ''): Promise<Record<string, unknown> | null> {
  const bearer = key.indexOf('eyJ') === 0;
  const language = getLocale() === 'en' ? 'en-US' : getLocale();
  return json(TMDB + path + '?language=' + encodeURIComponent(language) + extra +
    (bearer ? '' : '&api_key=' + encodeURIComponent(key)), bearer ? { headers: { Authorization: 'Bearer ' + key } } : {});
}

async function tmdbMetadata(
  kind: Kind, tmdbId: string | undefined, title: string, year: number, key: string,
): Promise<Metadata | null> {
  const media = kind === 'movie' ? 'movie' : 'tv';
  let id = tmdbId ?? '';
  if (!/^[1-9]\d*$/.test(id)) {
    if (!title || !year) return null;
    const result = await tmdbJson('/search/' + media, key,
      '&query=' + encodeURIComponent(title) + '&include_adult=false&' + (kind === 'movie' ? 'year=' : 'first_air_date_year=') + year);
    if (!Array.isArray(result?.results)) return null;
    const titleNames = kind === 'movie' ? ['title', 'original_title'] : ['name', 'original_name'];
    const dateKey = kind === 'movie' ? 'release_date' : 'first_air_date';
    const expected = titleKey(title);
    if (!expected) return null;
    const ids = new Set<string>();
    for (const candidate of result.results as unknown[]) {
      if (!candidate || typeof candidate !== 'object') continue;
      const row = candidate as Record<string, unknown>;
      const date = row[dateKey];
      if (row.adult === true || typeof date !== 'string' || Number(date.slice(0, 4)) !== year) continue;
      if (typeof row.id !== 'number' || !titleNames.some(name => typeof row[name] === 'string' &&
        titleKey(row[name] as string) === expected)) continue;
      ids.add(String(row.id));
    }
    if (ids.size !== 1) return null;
    id = Array.from(ids)[0];
  }
  const detail = await tmdbJson('/' + media + '/' + id, key, kind === 'series' ? '&append_to_response=external_ids' : '');
  if (!detail) return null;
  const external = detail.external_ids as { imdb_id?: unknown } | undefined;
  return {
    overview: typeof detail.overview === 'string' ? detail.overview : '',
    imdbId: imdbIdFrom(kind === 'movie' ? detail.imdb_id : external?.imdb_id),
  };
}

async function lookup(item: CatalogItem, info: CatalogInfo | null, repairOverview: boolean): Promise<RatingUpdate> {
  const apiKey = getOmdbApiKey();
  const key = itemKey(item);
  const wantsRating = apiKey && !cache().has(key);
  const plot = info?.plot ?? '';
  const wantsOverview = repairOverview && /\?[A-Za-z]|[A-Za-z]\?+[A-Za-z]/.test(plot) && !/[^\x00-\x7f]/.test(plot);
  if (!wantsRating && !wantsOverview) return emptyUpdate;
  const kind = kindOf(item);
  const title = cleanTitle(item.name);
  const match = /[([]((?:19|20)\d\d)[)\]]/.exec(item.name);
  const year = info?.year || item.year || Number(match?.[1]) || 0;
  const tmdbKey = getRatingTmdbKey();
  let id = imdbIdFrom(info?.imdbId);
  let overview = '';
  if (tmdbKey && (wantsOverview || (wantsRating && !id))) {
    const metadata = await tmdbMetadata(kind, info?.tmdbId || item.tmdbId, title, year, tmdbKey);
    if (wantsOverview) overview = metadata?.overview ?? '';
    id = id || (metadata?.imdbId ?? '');
  }
  const original = cleanTitle(info?.originalTitle || item.name);
  if (!wantsRating || (!id && (!original || !year))) return { overview, rated: false };

  const query = id ? 'i=' + id : 't=' + encodeURIComponent(original) + '&y=' + year + '&type=' + kind;
  const response = await json(OMDB + '?apikey=' + encodeURIComponent(apiKey) + '&' + query);
  if (response?.Response !== 'True' || response.Type !== kind) return { overview, rated: false };
  const matchTitle = typeof response.Title === 'string' && titleKey(response.Title) === titleKey(original);
  const matchYear = typeof response.Year === 'string' && Number(response.Year.slice(0, 4)) === year;
  if (id ? imdbIdFrom(response.imdbID) !== id : !matchTitle || !matchYear) return { overview, rated: false };
  const score = ratingScore(response.imdbRating);
  if (!score) return { overview, rated: false };

  const values = cache();
  values.set(key, score);
  if (values.size > LIMIT) {
    const oldest = values.keys().next().value;
    if (oldest !== undefined) values.delete(oldest);
  }
  write(CACHE, Array.from(values.entries()));
  return { overview, rated: true };
}

export function loadCatalogRating(item: CatalogItem, info: CatalogInfo | null, repairOverview = false): Promise<RatingUpdate> {
  const key = itemKey(item);
  const current = pending.get(key);
  if (current) return current;
  const task = lookup(item, info, repairOverview).then(
    result => { pending.delete(key); return result; },
    () => { pending.delete(key); return emptyUpdate; },
  );
  pending.set(key, task);
  return task;
}
