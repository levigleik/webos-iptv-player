// @vitest-environment jsdom
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import type { SeriesInfo, SeriesItem, VodInfo, VodItem } from '../types';

const movie: VodItem = {
  accountId: 'a1', streamId: '1', categoryId: '1', name: 'Movie One',
  poster: '', rating: '7.3', containerExtension: 'mp4', year: 2020,
};
const series: SeriesItem = {
  accountId: 'a1', seriesId: '1', categoryId: '2', name: 'Series One', poster: '', rating: '', year: 2020,
};
const vodInfo: VodInfo = {
  plot: 'Plot', cast: '', director: '', genre: '', releaseDate: '', durationSecs: 0, poster: '',
  imdbId: '0001234', tmdbId: '', year: 2020, subtitles: [],
};
const seriesInfo: SeriesInfo = {
  plot: 'Plot', cast: '', director: '', genre: '', releaseDate: '', episodeRunTimeMins: 0, poster: '',
  rating: '', imdbId: '', tmdbId: '', year: 2020, seasons: [], episodesBySeason: {},
};

describe('catalog IMDb ratings', () => {
  beforeEach(() => {
    localStorage.clear();
    vi.resetModules();
  });
  afterEach(() => vi.unstubAllGlobals());

  it('keys a verified result by account and media type and loads it in a new session', async () => {
    const fetch = vi.fn<typeof globalThis.fetch>().mockResolvedValue(new Response(JSON.stringify({
      Response: 'True', Type: 'movie', imdbID: 'tt0001234', imdbRating: '6.6',
    })));
    vi.stubGlobal('fetch', fetch);
    const ratings = await import('./catalog-ratings');
    ratings.setOmdbApiKey('key');
    expect(ratings.imdbRating(movie)).toBe('');
    expect(fetch).not.toHaveBeenCalled();
    await Promise.all([ratings.loadCatalogRating(movie, vodInfo), ratings.loadCatalogRating(movie, vodInfo)]);
    expect(fetch).toHaveBeenCalledTimes(1);
    expect(new URL(String(fetch.mock.calls[0][0])).searchParams.get('i')).toBe('tt0001234');

    vi.resetModules();
    const next = await import('./catalog-ratings');
    expect(next.imdbRating(movie)).toBe('6.6');
    expect(next.imdbRating(series)).toBe('');
    expect(next.imdbRating({ ...movie, accountId: 'a2' })).toBe('');
    await next.loadCatalogRating(movie, vodInfo);
    expect(fetch).toHaveBeenCalledTimes(1);
  });

  it('finds a series through a matching TMDB ID and verifies OMDb response identity', async () => {
    const fetch = vi.fn<typeof globalThis.fetch>();
    for (const data of [
      { results: [{ id: 20, name: 'Series One', first_air_date: '2020-04-01' }] },
      { overview: 'Localized overview', external_ids: { imdb_id: 'tt0004321' } },
      { Response: 'True', Type: 'series', imdbID: 'tt0004321', imdbRating: '8.1' },
    ]) fetch.mockResolvedValueOnce(new Response(JSON.stringify(data)));
    vi.stubGlobal('fetch', fetch);
    const ratings = await import('./catalog-ratings');
    ratings.setOmdbApiKey('key');
    ratings.setRatingTmdbKey('key2');
    await ratings.loadCatalogRating(series, seriesInfo);
    expect(ratings.imdbRating(series)).toBe('8.1');
    expect(new URL(String(fetch.mock.calls[2][0])).searchParams.get('i')).toBe('tt0004321');
  });

  it('does not store a rating for a different release year', async () => {
    vi.stubGlobal('fetch', vi.fn<typeof globalThis.fetch>().mockResolvedValue(new Response(JSON.stringify({
      Response: 'True', Type: 'movie', Title: 'Movie One', Year: '2019', imdbRating: '6.6',
    }))));
    const ratings = await import('./catalog-ratings');
    ratings.setOmdbApiKey('key');
    await ratings.loadCatalogRating(movie, { ...vodInfo, imdbId: '' });
    expect(ratings.imdbRating(movie)).toBe('');
    expect(localStorage.getItem('iptv_imdb_ratings')).toBeNull();
  });
});
