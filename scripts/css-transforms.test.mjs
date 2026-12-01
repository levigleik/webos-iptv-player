import { describe, expect, it } from 'vitest';
import { scaleFontSizes } from './css-transforms.mjs';

describe('scaleFontSizes', () => {
  it('scales pixel font sizes while preserving other units', () => {
    const out = scaleFontSizes('.title { font-size: 24px; } .meta { font-size: 1.2rem; }');
    expect(out).toContain('font-size: calc(24px * var(--font-scale))');
    expect(out).toContain('font-size: 1.2rem');
  });

  it('does not scale video cue text', () => {
    const css = 'video::cue { font-size: 30px; }';
    expect(scaleFontSizes(css)).toBe(css);
  });
});
