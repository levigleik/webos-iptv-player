import { describe, expect, it } from 'vitest';
import { subtitleSearchTitle } from './search-title';

describe('subtitleSearchTitle', () => {
  it('drops copy tags from a movie name', () => {
    expect(subtitleSearchTitle('Movie One 4K [DV][HDR]', 'vod')).toEqual({ title: 'Movie One', year: 0 });
    expect(subtitleSearchTitle('Movie One [L]', 'vod')).toEqual({ title: 'Movie One', year: 0 });
    expect(subtitleSearchTitle('|L1| Movie One 1080p Dublado', 'vod')).toEqual({ title: 'Movie One', year: 0 });
    expect(subtitleSearchTitle('Movie One HEVC [Extra]', 'vod')).toEqual({ title: 'Movie One', year: 0 });
  });

  it('takes a trailing year in parentheses as the year', () => {
    expect(subtitleSearchTitle('Movie One (2019) [L]', 'vod')).toEqual({ title: 'Movie One', year: 2019 });
    expect(subtitleSearchTitle('Movie One (Legendado)', 'vod')).toEqual({ title: 'Movie One', year: 0 });
  });

  it('searches an episode by its series name', () => {
    expect(subtitleSearchTitle('Series One 4K — S1E3 — Chapter 3', 'episode'))
      .toEqual({ title: 'Series One', year: 0 });
    expect(subtitleSearchTitle('Series One — S2E1', 'episode')).toEqual({ title: 'Series One', year: 0 });
  });

  it('keeps a name made only of tags', () => {
    expect(subtitleSearchTitle('[Alpha]', 'vod')).toEqual({ title: '[Alpha]', year: 0 });
  });
});
