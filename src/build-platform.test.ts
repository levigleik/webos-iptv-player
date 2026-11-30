import { describe, expect, it } from 'vitest';

describe('build platform', () => {
  it('defaults the platform define to webos under test', () => {
    expect(__PLATFORM__).toBe('webos');
  });
});
