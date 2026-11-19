import { describe, expect, it } from 'vitest';
import { cssUrlValue } from './css-url';

describe('cssUrlValue', () => {
  it('encodes the characters that could break out of url(\'…\')', () => {
    expect(cssUrlValue("http://host/a');top:0;(b)\"\\ c"))
      .toBe('http://host/a%27%29;top:0;%28b%29%22%5C%20c');
  });

  it('leaves an ordinary URL alone', () => {
    expect(cssUrlValue('http://host/a.jpg?w=1&h=2')).toBe('http://host/a.jpg?w=1&h=2');
  });
});
