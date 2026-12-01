// @vitest-environment jsdom
import { afterEach, describe, expect, it, vi } from 'vitest';
import { platform as tizen } from '../platform/tizen';
import { logEnvironment } from './logger';

function logged(env: Parameters<typeof logEnvironment>[1]): string {
  const spy = vi.spyOn(console, 'log').mockImplementation(() => {});
  logEnvironment('1.0.0', env);
  const line = spy.mock.calls[0].join(' ');
  spy.mockRestore();
  return line;
}

afterEach(() => vi.restoreAllMocks());

describe('logEnvironment', () => {
  it('names Tizen and its version', () => {
    vi.spyOn(navigator, 'userAgent', 'get')
      .mockReturnValue('Mozilla/5.0 (SMART-TV; Linux; Tizen 7.0) Chrome/94.0 TV Safari/537.36');
    expect(tizen.system.describe()).toEqual({ os: 'Tizen', osVersion: '7.0' });
    expect(logged(tizen.system.describe())).toContain('| Tizen 7.0 |');
  });

  it('reports no platform in a plain browser', () => {
    expect(tizen.system.describe().osVersion).toBe('no');
  });
});
