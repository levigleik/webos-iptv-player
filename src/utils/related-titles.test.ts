import { describe, expect, it } from 'vitest';
import type { VodItem } from '../types';
import { relatedMovies, relatedTitleKey } from './related-titles';

const vod = (streamId: string, name: string, extra: Partial<VodItem> = {}): VodItem => ({
  accountId: 'a', streamId, name, poster: '', rating: '', categoryId: 'c1', containerExtension: 'mp4', ...extra,
});

const names = (items: VodItem[]): string[] => items.map(item => item.name);

describe('relatedTitleKey', () => {
  it('folds copy tags, accents, and punctuation into one key', () => {
    expect(relatedTitleKey('Café Alpha 4K [DV][HDR]')).toBe(relatedTitleKey('Cafe alpha'));
    expect(relatedTitleKey('Alpha: Bravo (2019) [L]')).toBe('alpha bravo');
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
});
