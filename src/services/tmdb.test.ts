import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';

const storage = vi.hoisted(() => ({ key: '' }));
vi.mock('./storage-service', () => ({
  StorageService: { getTmdbApiKey: () => storage.key },
}));
vi.mock('../i18n', () => ({ getLocale: () => 'pt-BR' }));

import { Tmdb } from './tmdb';

const ok = (results: unknown[]) => ({ ok: true, status: 200, json: async () => ({ results }) });
const movie = (title: string, original: string, date: string) =>
  ({ title, original_title: original, release_date: date });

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

  it('asks nothing without a key or a numeric id', async () => {
    storage.key = '';
    expect(await Tmdb.similarMovies('10')).toEqual([]);
    storage.key = 'k1';
    expect(await Tmdb.similarMovies('tt10')).toEqual([]);
    expect(fetchMock).not.toHaveBeenCalled();
  });

  it('reads recommendations in the app language, topped up with similar titles, once', async () => {
    fetchMock
      .mockResolvedValueOnce(ok([movie('Título 1', 'Title 1', '2019-05-01')]))
      .mockResolvedValueOnce(ok([movie('Título 2', 'Title 2', '')]));
    const expected = [
      { title: 'Título 1', originalTitle: 'Title 1', year: 2019 },
      { title: 'Título 2', originalTitle: 'Title 2', year: 0 },
    ];
    expect(await Tmdb.similarMovies('10')).toEqual(expected);
    expect(String(fetchMock.mock.calls[0][0]))
      .toBe('https://api.themoviedb.org/3/movie/10/recommendations?language=pt-BR&page=1&api_key=k1');
    expect(String(fetchMock.mock.calls[1][0])).toContain('/movie/10/similar?');
    expect(await Tmdb.similarMovies('10')).toEqual(expected);
    expect(fetchMock).toHaveBeenCalledTimes(2);
  });

  it('sends a read access token as a bearer header', async () => {
    storage.key = 'eyJtoken';
    fetchMock.mockResolvedValue(ok([]));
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
