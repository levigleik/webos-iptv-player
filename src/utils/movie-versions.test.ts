import { describe, expect, it } from 'vitest';
import type { VodItem } from '../types';
import {
  alternativeVersions,
  collapseMovieVersions,
  latestMovieVersions,
  movieVersionName,
  movieVersions,
  versionLabel,
  type MovieVersion,
} from './movie-versions';

function vod(streamId: string, name: string, extra: Partial<VodItem> = {}): VodItem {
  return {
    accountId: 'a',
    streamId,
    name,
    poster: '',
    rating: '',
    categoryId: 'c1',
    containerExtension: 'mp4',
    ...extra,
  };
}

function labels(target: VodItem, candidates: VodItem[]): string[] {
  return movieVersions(target, candidates).map(({ item, label }) =>
    `${item.streamId}:${[label.video, label.subtitled ? 'sub' : ''].filter(Boolean).join(' ') || 'standard'}`);
}

describe('movieVersionName', () => {
  it('strips the version tags from a name', () => {
    expect(movieVersionName('Alpha: Part 2')).toEqual({ title: 'Alpha: Part 2', tags: [] });
    expect(movieVersionName('Alpha: Part 2 [L]')).toEqual({ title: 'Alpha: Part 2', tags: ['subtitled'] });
    expect(movieVersionName('Alpha: Part 2 4K')).toEqual({ title: 'Alpha: Part 2', tags: ['4k'] });
    expect(movieVersionName('Alpha: Part 2 4K [HDR]')).toEqual({ title: 'Alpha: Part 2', tags: ['hdr', '4k'] });
    expect(movieVersionName('Alpha 4K [DV][HDR]').tags).toEqual(['dv', 'hdr', '4k']);
    expect(movieVersionName('Alpha [4K] [hybrid]').tags).toEqual(['4k', 'hybrid']);
    expect(movieVersionName('Alpha 4k [SDR]')).toEqual({ title: 'Alpha', tags: ['4k'] });
  });

  it('keeps unknown brackets and a name that is all tags as the title', () => {
    expect(movieVersionName('Alpha [Cinema]')).toEqual({ title: 'Alpha [Cinema]', tags: [] });
    expect(movieVersionName('[REC]')).toEqual({ title: '[REC]', tags: [] });
    expect(movieVersionName('[L]')).toEqual({ title: '[L]', tags: [] });
    expect(movieVersionName('4K')).toEqual({ title: '4K', tags: [] });
  });

  it('keeps a 4K that is not at the end of the name', () => {
    expect(movieVersionName('4K Alpha')).toEqual({ title: '4K Alpha', tags: [] });
  });
});

describe('versionLabel', () => {
  it('names Dolby Vision over the HDR layer it carries', () => {
    expect(versionLabel(['4k', 'dv', 'hdr'])).toEqual({ video: '4K Dolby Vision', subtitled: false });
    expect(versionLabel(['4k', 'hybrid'])).toEqual({ video: '4K Hybrid', subtitled: false });
    expect(versionLabel(['subtitled'])).toEqual({ video: '', subtitled: true });
  });
});

describe('movieVersions', () => {
  const alpha = [
    vod('10', 'Alpha 4K', { year: 2025 }),
    vod('11', 'Alpha 4K [HDR]', { year: 2025 }),
    vod('12', 'Alpha', { year: 2025 }),
    vod('13', 'Alpha [L]', { year: 2025 }),
    vod('14', 'Alpha Returns', { year: 2025 }),
  ];

  it('lists each version of a movie in a fixed order', () => {
    expect(labels(alpha[3], alpha)).toEqual(['12:standard', '13:sub', '10:4K', '11:4K HDR']);
  });

  it('is empty for a movie with a single version', () => {
    expect(movieVersions(alpha[4], alpha)).toEqual([]);
  });

  it('keeps films of the same title but another year apart', () => {
    const items = [
      vod('1', 'Bravo', { year: 2007 }),
      vod('2', 'Bravo [L]', { year: 2007 }),
      vod('3', 'Bravo', { year: 2016 }),
      vod('4', 'Bravo [L]', { year: 2016 }),
      vod('5', 'Bravo [L]'),
    ];
    expect(labels(items[2], items)).toEqual(['3:standard', '4:sub']);
    // A yearless copy of an ambiguous title shows only yearless copies.
    expect(movieVersions(items[4], items)).toEqual([]);
  });

  it('joins a yearless copy when the title names one film', () => {
    const items = [vod('1', 'Bravo', { year: 2019 }), vod('2', 'Bravo [L]')];
    expect(labels(items[0], items)).toEqual(['1:standard', '2:sub']);
    expect(labels(items[1], items)).toEqual(['1:standard', '2:sub']);
  });

  it('keeps the newest of repeated copies, but always the one on screen', () => {
    const items = [
      vod('1', 'Charlie', { addedAt: 100 }),
      vod('2', 'Charlie', { addedAt: 300 }),
      vod('3', 'Charlie', { addedAt: 200 }),
      vod('4', 'Charlie [L]'),
      vod('5', 'Charlie [L]'),
      vod('6', 'Charlie 4K [DV][HDR]'),
      vod('7', 'Charlie 4K [DV]'),
    ];
    expect(labels(items[5], items)).toEqual(['2:standard', '5:sub', '6:4K Dolby Vision']);
    expect(labels(items[0], items)).toEqual(['1:standard', '5:sub', '7:4K Dolby Vision']);
  });

  it('takes the year of a synthesized item from its catalog entry', () => {
    const items = [
      vod('1', 'Delta', { year: 2001 }),
      vod('2', 'Delta [L]', { year: 2001 }),
      vod('3', 'Delta', { year: 2020 }),
    ];
    const fromWatchlist = vod('2', 'Delta [L]', { poster: 'http://host/p' });
    const versions = movieVersions(fromWatchlist, items);
    expect(versions.map(v => v.item.streamId)).toEqual(['1', '2']);
    expect(versions[1].item.poster).toBe('http://host/p');
  });

  it('lists a target missing from the catalog among its versions', () => {
    const items = [vod('1', 'Echo')];
    expect(labels(vod('2', 'Echo [L]'), items)).toEqual(['1:standard', '2:sub']);
  });
});

describe('alternativeVersions', () => {
  const copy = (id: string, video: string, subtitled = false): MovieVersion => ({
    item: { accountId: 'x1', streamId: id, name: 'Alpha', poster: '', rating: '', categoryId: '1', containerExtension: 'mp4' },
    label: { video, subtitled },
  });
  const ids = (list: MovieVersion[]) => list.map(v => v.item.streamId);

  it('offers the copy closest to the current one first, then the better picture', () => {
    const standard = copy('1', '');
    const subtitled = copy('2', '', true);
    const uhd = copy('3', '4K');
    const dolby = copy('4', '4K Dolby Vision');
    const all = [standard, subtitled, uhd, dolby];

    expect(ids(alternativeVersions(uhd, all))).toEqual(['4', '1', '2']);
    expect(ids(alternativeVersions(standard, all))).toEqual(['4', '3', '2']);
    expect(ids(alternativeVersions(subtitled, all))).toEqual(['1', '4', '3']);
  });
});

describe('collapseMovieVersions', () => {
  const names = (items: VodItem[]): string[] => items.map(item => `${item.streamId}:${item.name}`);

  it('lists each movie once, at its first copy, as the copy without a tag', () => {
    const list = [
      vod('1', 'Alpha 4K'), vod('2', 'Bravo'), vod('3', 'Alpha [L]'), vod('4', 'Alpha'), vod('5', 'Charlie'),
    ];
    const { items, copies } = collapseMovieVersions(list);
    expect(names(items)).toEqual(['4:Alpha', '2:Bravo', '5:Charlie']);
    expect(items[0]).toBe(list[3]);
    // Any copy's id finds the whole movie.
    expect(copies.get('4')).toEqual(['1', '3', '4']);
    expect(copies.get('1')).toEqual(['1', '3', '4']);
    expect(copies.has('2')).toBe(false);
  });

  it('falls back to the subtitled copy, then 4K, named by the bare title', () => {
    expect(names(collapseMovieVersions([vod('1', 'Alpha 4K'), vod('2', 'Alpha [L]')]).items))
      .toEqual(['2:Alpha']);
    expect(names(collapseMovieVersions([vod('1', 'Alpha 4K [HDR]'), vod('2', 'Alpha 4K')]).items))
      .toEqual(['2:Alpha']);
  });

  it('keeps the name of a movie with a single copy', () => {
    const only = vod('1', 'Alpha [L]');
    expect(collapseMovieVersions([only]).items).toEqual([only]);
  });

  // The detail's Versions row offers no other copy for these, so none collapses.
  it('keeps films of another year apart, and a copy whose year is unknown', () => {
    expect(names(collapseMovieVersions([
      vod('1', 'Alpha', { year: 1990 }), vod('2', 'Alpha [L]', { year: 2020 }),
    ]).items)).toEqual(['1:Alpha', '2:Alpha [L]']);
    expect(names(collapseMovieVersions([
      vod('1', 'Alpha 4K', { year: 2020 }), vod('2', 'Alpha'),
    ]).items)).toEqual(['1:Alpha 4K', '2:Alpha']);
  });

  it('collapses one copy per label, the newest, and lists the other repeats apart', () => {
    const list = [
      vod('1', 'Alpha'), vod('2', 'Alpha', { addedAt: 5 }), vod('3', 'Alpha [L]'), vod('4', 'Bravo'), vod('5', 'Bravo'),
    ];
    const { items, copies } = collapseMovieVersions(list);
    expect(names(items)).toEqual(['1:Alpha', '2:Alpha', '4:Bravo', '5:Bravo']);
    expect(copies.get('2')).toEqual(['2', '3']);
    expect(copies.has('1')).toBe(false);
  });

  it('collapses a list once and shares the result', () => {
    const list = [vod('1', 'Alpha 4K'), vod('2', 'Alpha')];
    expect(collapseMovieVersions(list)).toBe(collapseMovieVersions(list));
    expect(collapseMovieVersions(list.slice())).not.toBe(collapseMovieVersions(list));
  });
});

describe('latestMovieVersions', () => {
  it('keeps the first entry of each movie, newest first', () => {
    expect(latestMovieVersions([
      { name: 'Alpha [L]', id: 1 }, { name: 'Bravo', id: 2 }, { name: 'Alpha', id: 3 },
    ]).map(entry => entry.id)).toEqual([1, 2]);
  });
});
