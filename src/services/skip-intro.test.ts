import { describe, expect, it } from 'vitest';
import { formatSkipIntro, isSkipIntroSeconds, SKIP_INTRO_OPTIONS } from './skip-intro';

describe('skip intro', () => {
  it('formats the offered lengths compactly', () => {
    expect(SKIP_INTRO_OPTIONS.map(formatSkipIntro))
      .toEqual(['15s', '30s', '45s', '1m', '1m25s', '1m30s', '2m']);
  });

  it('accepts only the offered lengths', () => {
    expect(isSkipIntroSeconds(85)).toBe(true);
    expect(isSkipIntroSeconds(80)).toBe(false);
    expect(isSkipIntroSeconds('90')).toBe(false);
  });
});
