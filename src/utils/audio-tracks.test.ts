import { describe, it, expect } from 'vitest';
import type { AudioOption } from '../types';
import {
  audioLabel,
  hlsAudioOptions,
  nativeAudioOptions,
  chooseAudioIndex,
  isPrefMatch,
} from './audio-tracks';

const opt = (over: Partial<AudioOption>): AudioOption => ({
  index: 0, name: '', lang: '', isDefault: false, active: false, ...over,
});

// Build a native AudioTrackList-like object (the DOM type is absent in node tests).
const nativeList = (tracks: Array<{ label?: string; language?: string; enabled?: boolean }>): AudioTrackList => {
  const list: Record<number | string, unknown> = { length: tracks.length };
  tracks.forEach((t, i) => {
    list[i] = { label: t.label ?? '', language: t.language ?? '', enabled: !!t.enabled, id: '', kind: '' };
  });
  return list as unknown as AudioTrackList;
};

describe('audioLabel', () => {
  it('prefers name, then language, then a positional fallback', () => {
    expect(audioLabel(opt({ index: 0, name: 'Track 1', lang: 'l1' }))).toBe('Track 1');
    expect(audioLabel(opt({ index: 1, name: '', lang: 'l2' }))).toBe('l2');
    expect(audioLabel(opt({ index: 2, name: '', lang: '' }))).toBe('Audio 3');
  });
});

describe('hlsAudioOptions', () => {
  it('normalizes name/lang/default and marks the current index active', () => {
    const opts = hlsAudioOptions(
      [{ name: 'Track 1', lang: 'l1', default: true }, { name: 'Track 2', lang: 'l2' }],
      1,
    );
    expect(opts).toEqual([
      { index: 0, name: 'Track 1', lang: 'l1', isDefault: true, active: false },
      { index: 1, name: 'Track 2', lang: 'l2', isDefault: false, active: true },
    ]);
  });

  it('coerces missing fields to empty strings / false', () => {
    expect(hlsAudioOptions([{}], -1)).toEqual([
      { index: 0, name: '', lang: '', isDefault: false, active: false },
    ]);
  });
});

describe('nativeAudioOptions', () => {
  it('maps label→name, language→lang, enabled→isDefault+active', () => {
    const opts = nativeAudioOptions(nativeList([
      { label: 'Track 1', language: 'l1', enabled: true },
      { label: 'Track 2', language: 'l2', enabled: false },
    ]));
    expect(opts).toEqual([
      { index: 0, name: 'Track 1', lang: 'l1', isDefault: true, active: true },
      { index: 1, name: 'Track 2', lang: 'l2', isDefault: false, active: false },
    ]);
  });

  it("treats 'und' language as empty", () => {
    expect(nativeAudioOptions(nativeList([{ label: 'Track 1', language: 'und' }]))[0].lang).toBe('');
  });
});

describe('chooseAudioIndex', () => {
  const opts = [
    opt({ index: 0, name: 'Track 1', lang: 'l1', isDefault: true }),
    opt({ index: 1, name: 'Track 2', lang: 'l2' }),
    opt({ index: 2, name: 'Track 3', lang: 'l3' }),
  ];

  it('returns -1 for no options', () => {
    expect(chooseAudioIndex([], null)).toBe(-1);
  });

  it('falls back to the default track when no pref is saved', () => {
    expect(chooseAudioIndex(opts, null)).toBe(0);
  });

  it('falls back to the first track when nothing is marked default', () => {
    const noDefault = opts.map(o => ({ ...o, isDefault: false }));
    expect(chooseAudioIndex(noDefault, null)).toBe(0);
  });

  it('matches a saved pref by name, case-insensitively', () => {
    expect(chooseAudioIndex(opts, { name: 'track 2', lang: '' })).toBe(1);
  });

  it('matches by language when the name does not match', () => {
    expect(chooseAudioIndex(opts, { name: 'gone', lang: 'l3' })).toBe(2);
  });

  it('prefers a name match over a language match', () => {
    const collide = [
      opt({ index: 0, name: 'Track 1', lang: 'shared' }),
      opt({ index: 1, name: 'Track 2', lang: 'shared' }),
    ];
    expect(chooseAudioIndex(collide, { name: 'Track 2', lang: 'shared' })).toBe(1);
  });

  it('falls back to the default when the pref matches nothing', () => {
    expect(chooseAudioIndex(opts, { name: 'gone', lang: 'gone' })).toBe(0);
  });

  // ISO 639 folding needs real codes; Luna saves ger/deu where a manifest says de.
  it('matches a 3-letter saved language against a 2-letter track, and back', () => {
    const two = [opt({ index: 0, lang: 'en', isDefault: true }), opt({ index: 1, lang: 'de' })];
    const three = [opt({ index: 0, lang: 'eng', isDefault: true }), opt({ index: 1, lang: 'ger' })];
    expect(chooseAudioIndex(two, { name: '', lang: 'ger' })).toBe(1);
    expect(chooseAudioIndex(three, { name: '', lang: 'de' })).toBe(1);
  });

  it('prefers an exact language over a folded one and keeps regional codes exact', () => {
    const both = [opt({ index: 0, lang: 'deu', isDefault: true }), opt({ index: 1, lang: 'de' })];
    expect(chooseAudioIndex(both, { name: '', lang: 'de' })).toBe(1);
    const regional = [opt({ index: 0, lang: 'en', isDefault: true }), opt({ index: 1, lang: 'de-AT' })];
    expect(chooseAudioIndex(regional, { name: '', lang: 'de' })).toBe(0);
  });
});

describe('isPrefMatch', () => {
  const o = opt({ index: 1, name: 'Track 2', lang: 'l2' });

  it('is false without a pref or option', () => {
    expect(isPrefMatch(o, null)).toBe(false);
    expect(isPrefMatch(undefined, { name: 'Track 2', lang: 'l2' })).toBe(false);
  });

  it('matches by name or language, case-insensitively', () => {
    expect(isPrefMatch(o, { name: 'track 2', lang: '' })).toBe(true);
    expect(isPrefMatch(o, { name: '', lang: 'L2' })).toBe(true);
  });

  it('matches a folded 3-letter language in either direction', () => {
    expect(isPrefMatch(opt({ index: 0, lang: 'de' }), { name: '', lang: 'ger' })).toBe(true);
    expect(isPrefMatch(opt({ index: 0, lang: 'deu' }), { name: '', lang: 'de' })).toBe(true);
    expect(isPrefMatch(opt({ index: 0, lang: 'en' }), { name: '', lang: 'ger' })).toBe(false);
  });

  it('does not count two empty fields as a match', () => {
    expect(isPrefMatch(opt({ index: 0, name: '', lang: '' }), { name: '', lang: '' })).toBe(false);
  });
});
