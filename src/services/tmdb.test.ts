import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';

const storage = vi.hoisted(() => ({ key: '' }));
vi.mock('./storage-service', () => ({
  StorageService: { getTmdbApiKey: () => storage.key },
}));
vi.mock('../i18n', () => ({ getLocale: () => 'pt-BR' }));

import { Tmdb } from './tmdb';

const json = (body: unknown) => ({ ok: true, status: 200, json: async () => body });
const movie = (
  id: number,
  title: string,
  original: string,
  date: string,
  extra: Record<string, unknown> = {},
) => ({
  id,
  title,
  original_title: original,
  release_date: date,
  genre_ids: [1, 2],
  vote_count: 1000,
  vote_average: 7.5,
  ...extra,
});

describe('Tmdb.similarMovies', () => {
  const fetchMock = vi.fn();
  let warn: ReturnType<typeof vi.spyOn>;

  beforeEach(() => {
    vi.stubGlobal('fetch', fetchMock);
    fetchMock.mockReset();
    Tmdb.clearCache();
    storage.key = 'k1';
    warn = vi.spyOn(console, 'warn').mockImplementation(() => {});
  });
  afterEach(() => {
    vi.unstubAllGlobals();
    warn.mockRestore();
  });

  it('asks nothing without a key or a valid lookup', async () => {
    storage.key = '';
    expect(await Tmdb.similarMovies('10')).toEqual([]);
    storage.key = 'k1';
    expect(await Tmdb.similarMovies('tt10')).toEqual([]);
    expect(await Tmdb.similarMovies('0')).toEqual([]);
    expect(fetchMock).not.toHaveBeenCalled();
  });

  it('fuses collection, multi-page recommendations, discovery, director, and filtered similar titles once', async () => {
    fetchMock.mockImplementation(async (rawUrl: string) => {
      const url = String(rawUrl);
      if (url.includes('/movie/10?')) {
        return json({
          overview: 'Sinopse em cache.',
          release_date: '2020-05-01',
          genres: [{ id: 1 }, { id: 2 }],
          belongs_to_collection: { id: 50 },
          recommendations: {
            total_pages: 2,
            results: [
              movie(20, 'Alpha Rec', 'Alpha Rec', '2021-01-01'),
              movie(21, 'Alpha Weak', 'Alpha Weak', '2021-01-01', { genre_ids: [9], vote_count: 15, vote_average: 5.0 }),
            ],
          },
          similar: {
            results: [
              movie(30, 'Noise Low Votes', 'Noise Low Votes', '2020-01-01', { vote_count: 5 }),
              movie(31, 'Noise Wrong Genre', 'Noise Wrong Genre', '2020-01-01', { genre_ids: [99], vote_count: 500 }),
              movie(20, 'Alpha Rec', 'Alpha Rec', '2021-01-01'),
            ],
          },
          keywords: { keywords: [{ id: 701 }, { id: 702 }] },
          credits: { crew: [{ id: 90, job: 'Director' }] },
        });
      }
      if (url.includes('/collection/50?')) {
        return json({
          parts: [
            movie(12, 'Alpha 3', 'Alpha 3', '2024-01-01'),
            movie(10, 'Alpha 1', 'Alpha 1', '2020-05-01'),
            movie(11, 'Alpha 2', 'Alpha 2', '2022-01-01'),
          ],
        });
      }
      if (url.includes('/movie/10/recommendations?') && url.includes('page=2')) {
        return json({ results: [movie(22, 'Bravo Rec2', 'Bravo Rec2', '2019-01-01')] });
      }
      if (url.includes('/discover/movie?')) {
        return json({
          results: [
            movie(20, 'Alpha Rec', 'Alpha Rec', '2021-01-01'),
            movie(23, 'Charlie Disc', 'Charlie Disc', '2020-06-01'),
          ],
        });
      }
      if (url.includes('/person/90/movie_credits?')) {
        return json({
          crew: [
            { ...movie(24, 'Delta Dir', 'Delta Dir', '2018-01-01', { vote_count: 3000, vote_average: 8.2 }), job: 'Director' },
            { ...movie(25, 'Off Genre Dir', 'Off Genre Dir', '2019-01-01', { genre_ids: [99], vote_count: 5000 }), job: 'Director' },
            { ...movie(26, 'Producer Only', 'Producer Only', '2019-01-01'), job: 'Producer' },
          ],
        });
      }
      throw new Error(`Unexpected URL: ${url}`);
    });

    const picks = await Tmdb.similarMovies('10');
    // Franchise parts lead in chronological order (excluding self), then consensus/high-signal picks.
    expect(picks.map((p) => p.title)).toEqual([
      'Alpha 2',
      'Alpha 3',
      'Alpha Rec',
      'Delta Dir',
      'Charlie Disc',
      'Bravo Rec2',
      'Alpha Weak',
    ]);
    expect(picks[0]).toEqual({ title: 'Alpha 2', originalTitle: 'Alpha 2', year: 2022, tmdbId: '11' });

    const callCount = fetchMock.mock.calls.length;
    expect(callCount).toBe(5);
    // Detail overview warms the overview cache without an extra fetch.
    expect(await Tmdb.overview('movie', '10')).toBe('Sinopse em cache.');
    expect(await Tmdb.similarMovies('10')).toEqual(picks);
    expect(fetchMock).toHaveBeenCalledTimes(callCount);
  });

  it('still returns primary recommendations when secondary TMDB calls fail', async () => {
    fetchMock.mockImplementation(async (rawUrl: string) => {
      const url = String(rawUrl);
      if (url.includes('/movie/10?')) {
        return json({
          release_date: '2020-01-01',
          genres: [{ id: 1 }],
          belongs_to_collection: { id: 50 },
          recommendations: { total_pages: 2, results: [movie(20, 'Alpha Rec', 'Alpha Rec', '2020-01-01')] },
          keywords: { keywords: [{ id: 701 }] },
          credits: { crew: [{ id: 90, job: 'Director' }] },
        });
      }
      return { ok: false, status: 500, statusText: 'Server Error' };
    });

    const picks = await Tmdb.similarMovies('10');
    expect(picks.map((p) => p.title)).toEqual(['Alpha Rec']);
  });

  it('resolves a missing tmdbId via imdbId or title+year lookup', async () => {
    fetchMock.mockImplementation(async (rawUrl: string) => {
      const url = String(rawUrl);
      if (url.includes('/find/tt123456?')) {
        return json({ movie_results: [{ id: 42 }] });
      }
      if (url.includes('/search/movie?')) {
        return json({
          results: [
            movie(99, 'Bravo', 'Bravo', '1990-01-01', { vote_count: 500 }),
            movie(43, 'Bravo', 'Bravo', '2021-03-01', { vote_count: 200 }),
          ],
        });
      }
      if (url.includes('/movie/42?')) {
        return json({ recommendations: { total_pages: 1, results: [movie(51, 'From Imdb', 'From Imdb', '2020-01-01')] } });
      }
      if (url.includes('/movie/43?')) {
        return json({ recommendations: { total_pages: 1, results: [movie(52, 'From Title', 'From Title', '2021-01-01')] } });
      }
      throw new Error(`Unexpected URL: ${url}`);
    });

    expect((await Tmdb.similarMovies('', { imdbId: '123456' })).map((p) => p.title)).toEqual(['From Imdb']);
    expect((await Tmdb.similarMovies('0', { title: 'Bravo 4K [L]', year: 2021 })).map((p) => p.title))
      .toEqual(['From Title']);
  });

  it('falls back to title+year across repeated calls when imdbId is 0 or unmapped, ignoring undated stubs', async () => {
    fetchMock.mockImplementation(async (rawUrl: string) => {
      const url = String(rawUrl);
      if (url.includes('/find/tt999999?')) return json({ movie_results: [] });
      if (url.includes('/search/movie?')) {
        return json({
          results: [
            movie(70, 'Delta', 'Delta', '', { vote_count: 50 }),
            movie(71, 'Delta', 'Delta', '1990-01-01', { vote_count: 900 }),
            movie(72, 'Delta', 'Delta', '2021-06-01', { vote_count: 200 }),
          ],
        });
      }
      if (url.includes('/movie/72?')) {
        return json({ recommendations: { total_pages: 1, results: [movie(80, 'Echo Pick', 'Echo Pick', '2021-01-01')] } });
      }
      throw new Error(`Unexpected URL: ${url}`);
    });

    // imdbId "0" never calls /find/tt0 and resolves via "(2021)" in the title.
    expect((await Tmdb.similarMovies('', { imdbId: '0', title: 'Delta (2021)' })).map((p) => p.title))
      .toEqual(['Echo Pick']);
    expect(fetchMock.mock.calls.some((call) => String(call[0]).includes('/find/tt0'))).toBe(false);

    // An unmapped imdbId caches negatively without blocking the title fallback on subsequent calls.
    Tmdb.clearCache();
    expect((await Tmdb.similarMovies('', { imdbId: '999999', title: 'Delta (2021)' })).map((p) => p.title))
      .toEqual(['Echo Pick']);
    // Second call with the same unmapped imdbId still reaches title resolution.
    expect((await Tmdb.similarMovies('', { imdbId: '999999', title: 'Delta (2021)' })).map((p) => p.title))
      .toEqual(['Echo Pick']);
    expect(fetchMock.mock.calls.filter((call) => String(call[0]).includes('/find/tt999999')).length).toBe(1);
  });

  it('filters director movies before capping at 6 and avoids double-scoring rec1/rec2 overlap', async () => {
    fetchMock.mockImplementation(async (rawUrl: string) => {
      const url = String(rawUrl);
      if (url.includes('/movie/10?')) {
        return json({
          release_date: '2020-01-01',
          genres: [{ id: 1 }],
          recommendations: {
            total_pages: 2,
            results: [
              movie(20, 'Top Rec', 'Top Rec', '2020-01-01', { genre_ids: [1], vote_count: 2000, vote_average: 7.5 }),
              movie(21, 'Overlap Rec', 'Overlap Rec', '2020-01-01', { genre_ids: [1], vote_count: 500, vote_average: 6.5 }),
            ],
          },
          credits: { crew: [{ id: 90, job: 'Director' }] },
        });
      }
      if (url.includes('/movie/10/recommendations?') && url.includes('page=2')) {
        return json({
          results: [
            movie(21, 'Overlap Rec', 'Overlap Rec', '2020-01-01', { genre_ids: [1], vote_count: 500, vote_average: 6.5 }),
          ],
        });
      }
      if (url.includes('/person/90/movie_credits?')) {
        const offGenre = [1, 2, 3, 4, 5, 6].map((n) => ({
          ...movie(100 + n, `Other ${n}`, `Other ${n}`, '2020-01-01', { genre_ids: [99], vote_count: 9000, vote_average: 8.5 }),
          job: 'Director',
        }));
        return json({
          crew: [
            ...offGenre,
            { ...movie(200, 'Same Genre Dir', 'Same Genre Dir', '2019-01-01', { genre_ids: [1], vote_count: 500, vote_average: 7.8 }), job: 'Director' },
          ],
        });
      }
      throw new Error(`Unexpected URL: ${url}`);
    });

    const picks = await Tmdb.similarMovies('10');
    // Top Rec stays ahead of Overlap Rec (no rec1+rec2 double bonus), and Same Genre Dir survives the 6-item cap.
    expect(picks.map((p) => p.title)).toEqual(['Top Rec', 'Overlap Rec', 'Same Genre Dir']);
  });

  it('sends a read access token as a bearer header', async () => {
    storage.key = 'eyJtoken';
    fetchMock.mockResolvedValue(json({ recommendations: { total_pages: 1, results: [] } }));
    await Tmdb.similarMovies('10');
    const [url, init] = fetchMock.mock.calls[0] as [string, RequestInit];
    expect(url).not.toContain('api_key');
    expect((init.headers as Record<string, string>).Authorization).toBe('Bearer eyJtoken');
  });

  it('logs the failure and recommends nothing when TMDB refuses the key', async () => {
    fetchMock.mockResolvedValue({ ok: false, status: 401, statusText: 'Unauthorized' });
    expect(await Tmdb.similarMovies('10')).toEqual([]);
    expect(warn.mock.calls.flat().join(' ')).toMatch(/event=tmdb\.similar\.failed reason=http_401/);
  });
});

describe('Tmdb.overview', () => {
  const fetchMock = vi.fn();
  let warn: ReturnType<typeof vi.spyOn>;

  beforeEach(() => {
    vi.stubGlobal('fetch', fetchMock);
    fetchMock.mockReset();
    Tmdb.clearCache();
    storage.key = 'k1';
    warn = vi.spyOn(console, 'warn').mockImplementation(() => {});
  });
  afterEach(() => {
    vi.unstubAllGlobals();
    warn.mockRestore();
  });

  it('asks nothing without a key or a numeric id', async () => {
    storage.key = '';
    expect(await Tmdb.overview('movie', '10')).toBe('');
    storage.key = 'k1';
    expect(await Tmdb.overview('tv', 'tt10')).toBe('');
    expect(await Tmdb.overview('movie', '0')).toBe('');
    expect(fetchMock).not.toHaveBeenCalled();
  });

  it('fetches and caches the synopsis in the app language for movie and tv', async () => {
    fetchMock
      .mockResolvedValueOnce(json({ overview: '  Sinopse do filme.  ' }))
      .mockResolvedValueOnce(json({ overview: 'Sinopse da série.' }));

    expect(await Tmdb.overview('movie', '10')).toBe('Sinopse do filme.');
    expect(String(fetchMock.mock.calls[0][0]))
      .toBe('https://api.themoviedb.org/3/movie/10?language=pt-BR&api_key=k1');
    expect(await Tmdb.overview('movie', '10')).toBe('Sinopse do filme.');

    expect(await Tmdb.overview('tv', '10')).toBe('Sinopse da série.');
    expect(String(fetchMock.mock.calls[1][0]))
      .toBe('https://api.themoviedb.org/3/tv/10?language=pt-BR&api_key=k1');
    expect(fetchMock).toHaveBeenCalledTimes(2);
  });

  it('logs the failure and returns empty when TMDB fails', async () => {
    fetchMock.mockResolvedValue({ ok: false, status: 404, statusText: 'Not Found' });
    expect(await Tmdb.overview('movie', '99')).toBe('');
    expect(warn.mock.calls.flat().join(' ')).toMatch(/event=tmdb\.overview\.failed kind=movie reason=http_404/);
  });
});

describe('Tmdb.movieCast', () => {
  const fetchMock = vi.fn();
  let warn: ReturnType<typeof vi.spyOn>;

  beforeEach(() => {
    vi.stubGlobal('fetch', fetchMock);
    fetchMock.mockReset();
    Tmdb.clearCache();
    storage.key = 'k1';
    warn = vi.spyOn(console, 'warn').mockImplementation(() => {});
  });
  afterEach(() => {
    vi.unstubAllGlobals();
    warn.mockRestore();
  });

  it('asks nothing without a key or a valid lookup', async () => {
    storage.key = '';
    expect(await Tmdb.movieCast('10')).toEqual([]);
    storage.key = 'k1';
    expect(await Tmdb.movieCast('tt10')).toEqual([]);
    expect(fetchMock).not.toHaveBeenCalled();
  });

  it('parses billed cast with w185 photos, deduplicates, filters unsafe paths, caps at 30, and shares /movie/{id} with similarMovies', async () => {
    const rawCast = [
      { id: 2, name: 'Actor Two', character: 'Role Two', profile_path: '/p2.jpg', order: 1 },
      { id: 1, name: 'Actor One', character: 'Role One', profile_path: '/p1.jpg', order: 0 },
      { id: 1, name: 'Actor One Duplicate', character: 'Dup', profile_path: '/dup.jpg', order: 2 },
      { id: 3, name: 'No Photo', character: 'Role Three', profile_path: null, order: 2 },
      { id: 4, name: 'Bad Path', character: 'Role Four', profile_path: '/../evil.jpg', order: 3 },
      ...Array.from({ length: 35 }, (_, i) => ({
        id: 100 + i,
        name: `Extra ${i}`,
        character: `Char ${i}`,
        profile_path: `/e${i}.jpg`,
        order: 10 + i,
      })),
    ];
    fetchMock.mockImplementation(async (rawUrl: string) => {
      const url = String(rawUrl);
      if (url.includes('/movie/10?')) {
        return json({
          recommendations: { total_pages: 1, results: [movie(20, 'Alpha Rec', 'Alpha Rec', '2021-01-01')] },
          credits: { cast: rawCast, crew: [] },
        });
      }
      throw new Error(`Unexpected URL: ${url}`);
    });

    const [picks, cast] = await Promise.all([
      Tmdb.similarMovies('10'),
      Tmdb.movieCast('10'),
    ]);

    expect(picks.map((p) => p.title)).toEqual(['Alpha Rec']);
    // Both concurrent calls shared the single /movie/10 request.
    expect(fetchMock).toHaveBeenCalledTimes(1);
    expect(cast).toHaveLength(30);
    expect(cast.slice(0, 4)).toEqual([
      { id: 1, name: 'Actor One', character: 'Role One', photo: 'https://image.tmdb.org/t/p/w185/p1.jpg' },
      { id: 2, name: 'Actor Two', character: 'Role Two', photo: 'https://image.tmdb.org/t/p/w185/p2.jpg' },
      { id: 3, name: 'No Photo', character: 'Role Three', photo: '' },
      { id: 4, name: 'Bad Path', character: 'Role Four', photo: '' },
    ]);

    // Subsequent call hits the cast cache with zero fetches.
    expect(await Tmdb.movieCast('10')).toEqual(cast);
    expect(fetchMock).toHaveBeenCalledTimes(1);
  });

  it('logs the failure and returns empty when TMDB fails', async () => {
    fetchMock.mockResolvedValue({ ok: false, status: 500, statusText: 'Server Error' });
    expect(await Tmdb.movieCast('99')).toEqual([]);
    expect(warn.mock.calls.flat().join(' ')).toMatch(/event=tmdb\.cast\.failed reason=http_500/);
  });
});
