// @vitest-environment jsdom
import { afterEach, describe, expect, it, vi } from 'vitest';
import { platform as tizen } from '../platform/tizen';
import { platform as webos } from '../platform/webos';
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
  it('names webOS and its version', () => {
    vi.spyOn(navigator, 'userAgent', 'get')
      .mockReturnValue('Mozilla/5.0 (Web0S; Linux/SmartTV) Chrome/94.0 Safari/537.36 WebAppManager');
    expect(webos.system.describe()).toEqual({ os: 'webOS', osVersion: 'detected' });
    expect(logged(webos.system.describe())).toContain('| webOS detected |');
  });

  it('names Tizen and its version', () => {
    vi.spyOn(navigator, 'userAgent', 'get')
      .mockReturnValue('Mozilla/5.0 (SMART-TV; Linux; Tizen 7.0) Chrome/94.0 TV Safari/537.36');
    expect(tizen.system.describe()).toEqual({ os: 'Tizen', osVersion: '7.0' });
    expect(logged(tizen.system.describe())).toContain('| Tizen 7.0 |');
  });

  it('reports no platform in a plain browser', () => {
    expect(webos.system.describe().osVersion).toBe('no');
    expect(tizen.system.describe().osVersion).toBe('no');
  });
});
