import { describe, expect, it } from 'vitest';
import type { VodItem } from '../types';
import { cleanMovieTitle, relatedMovies, relatedTitleKey } from './related-titles';

const vod = (streamId: string, name: string, extra: Partial<VodItem> = {}): VodItem => ({
  accountId: 'a', streamId, name, poster: '', rating: '', categoryId: 'c1', containerExtension: 'mp4', ...extra,
});

const names = (items: VodItem[]): string[] => items.map(item => item.name);

describe('relatedTitleKey', () => {
  it('folds copy tags, accents, punctuation, conjunctions, and numerals into one key', () => {
    expect(relatedTitleKey('Café Alpha 4K [DV][HDR]')).toBe(relatedTitleKey('Cafe alpha'));
    expect(relatedTitleKey('Alpha: Bravo (2019) [L]')).toBe('alpha bravo');
    expect(relatedTitleKey('Alpha & Bravo')).toBe(relatedTitleKey('Alpha e Bravo'));
    expect(relatedTitleKey('Alpha II')).toBe(relatedTitleKey('Alpha 2'));
    expect(relatedTitleKey('Alpha VI')).toBe(relatedTitleKey('Alpha 6'));
    expect(relatedTitleKey('Alpha: Parte Dois')).toBe(relatedTitleKey('Alpha: Parte 2'));
    expect(relatedTitleKey('Alpha: Parte II')).toBe(relatedTitleKey('Alpha: Parte 2'));
    expect(relatedTitleKey('Alpha: Parte I')).toBe(relatedTitleKey('Alpha: Parte 1'));
    expect(relatedTitleKey('Alpha FHD DUB')).toBe('alpha');
    expect(cleanMovieTitle('Alpha 4K [L] (2021) DUB')).toBe('Alpha');
    // Leading single-letter tokens like "X" or "E.T." stay untouched.
    expect(relatedTitleKey('X-Alpha')).toBe('x alpha');
    expect(relatedTitleKey('E.T. Alpha')).toBe('e t alpha');
    // Non-Latin scripts stay distinct instead of folding to empty or bare digits.
    expect(relatedTitleKey('Альфа 2')).not.toBe(relatedTitleKey('Бета 2'));
    expect(relatedTitleKey('Альфа')).not.toBe('');
  });
});

describe('relatedMovies', () => {
  const target = { name: 'Alpha 2 4K', categoryId: 'c1', genre: 'Drama', year: 2020 };

  it('puts recommender picks first, matched by title or original title and year', () => {
    const catalog = [
      vod('1', 'Alpha 2'), vod('2', 'Bravo [L]', { year: 2019 }), vod('3', 'Charlie', { year: 2001 }),
      vod('4', 'Delta', { categoryId: 'c2' }),
    ];
    const picks = [
      { title: 'Delta', originalTitle: 'Delta', year: 0 },
      { title: 'Título', originalTitle: 'Bravo', year: 2019 },
      { title: 'Charlie', originalTitle: 'Charlie', year: 2015 }, // a namesake from another year
    ];
    expect(names(relatedMovies(target, catalog, picks, 2))).toEqual(['Delta', 'Bravo [L]']);
  });

  it('matches by tmdbId, picks the right remake year, strips leading articles, and prefers clean copies', () => {
    const catalog = [
      vod('1', 'Remake One', { year: 1984 }),
      vod('2', 'Remake One [L]', { year: 2021 }),
      vod('3', 'Remake One', { year: 2021 }),
      vod('4', 'Poderoso Bravo', { year: 1995 }),
      vod('5', 'Os Heróis', { year: 2012 }),
      vod('6', 'Nome Diferente', { year: 2018, tmdbId: '555' }),
    ];
    const picks = [
      { title: 'Remake One', originalTitle: 'Remake One', year: 2021 },
      { title: 'O Poderoso Bravo', originalTitle: 'Mighty Bravo', year: 1995 },
      { title: 'Os Heróis: The Heroes', originalTitle: 'The Heroes', year: 2012 },
      { title: 'Outro Título', originalTitle: 'Other Title', year: 2018, tmdbId: '555' },
    ];
    expect(names(relatedMovies(target, catalog, picks, 4)))
      .toEqual(['Remake One', 'Poderoso Bravo', 'Os Heróis', 'Nome Diferente']);
    expect(relatedMovies(target, catalog, picks, 4)[0].streamId).toBe('3');
  });

  it('never lists the movie on screen or a second copy of one movie', () => {
    const catalog = [vod('1', 'Alpha 2'), vod('2', 'Alpha 2 [L]'), vod('3', 'Bravo'), vod('4', 'Bravo 4K')];
    expect(names(relatedMovies(target, catalog, [], 10))).toEqual(['Bravo']);
  });

  it('ranks the franchise, then category and genre, and skips unrelated titles', () => {
    const catalog = [
      vod('1', 'Echo', { categoryId: 'c9' }),
      vod('2', 'Foxtrot', { genre: 'Drama' }),
      vod('3', 'Alpha 3', { categoryId: 'c9' }),
      vod('4', 'Golf', { genre: 'Comedy' }),
      vod('5', 'Alpha: Origins', { categoryId: 'c9' }),
    ];
    expect(names(relatedMovies(target, catalog, [], 10)))
      .toEqual(['Alpha 3', 'Alpha: Origins', 'Foxtrot', 'Golf']);
  });

  it('prefers a nearer year and a higher rating within a category', () => {
    const catalog = [
      vod('1', 'Hotel', { year: 1990, rating: '9' }),
      vod('2', 'India', { year: 2021, rating: '5' }),
      vod('3', 'Juliet', { year: 2021, rating: '8' }),
    ];
    expect(names(relatedMovies(target, catalog, [], 10))).toEqual(['Juliet', 'India', 'Hotel']);
  });

  it('matches damaged genres against accented ones when scoring', () => {
    const catalog = [
      vod('1', 'Kilo', { genre: 'Drama' }),
      vod('2', 'Lima', { genre: 'Fic??o cient?fica' }),
    ];
    const scifi = { name: 'Alpha', categoryId: 'c1', genre: 'Ficção científica', year: 2020 };
    expect(names(relatedMovies(scifi, catalog, [], 10))).toEqual(['Lima', 'Kilo']);
  });

  it('rejects conflicting tmdbIds, prefers clean copies on ties, deduplicates near-year/article copies, and reads target (YYYY)', () => {
    const catalog = [
      vod('1', 'Remake One (1984)', { categoryId: 'c1' }),
      vod('2', 'O Bravo [L]', { year: 2020, tmdbId: '555' }),
      vod('3', 'Bravo', { year: 2020, tmdbId: '555' }),
      vod('4', 'Conflict Title', { year: 2015, tmdbId: '200' }),
      vod('5', 'O Duplo', { year: 2020, categoryId: 'c1' }),
      vod('6', 'Duplo [L]', { year: 2021, categoryId: 'c1' }),
    ];
    const picks = [
      { title: 'Conflict Title', originalTitle: 'Conflict Title', year: 2015, tmdbId: '100' },
      { title: 'O Bravo', originalTitle: 'O Bravo', year: 2020, tmdbId: '555' },
      { title: 'O Duplo', originalTitle: 'O Duplo', year: 2020 },
    ];
    const remakeTarget = { name: 'Remake One (2021)', categoryId: 'c1', genre: 'Drama' };
    const result = relatedMovies(remakeTarget, catalog, picks, 10);
    // Clean copy wins byTmdbId tie, conflicting tmdbId is skipped by pick, Duplo appears once, Remake (1984) stays.
    expect(result.map(item => item.streamId)).toEqual(['3', '5', '1', '4']);
  });
});
