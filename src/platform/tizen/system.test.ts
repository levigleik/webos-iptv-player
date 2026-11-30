// @vitest-environment jsdom
import { afterEach, describe, expect, it, vi } from 'vitest';
import { installFakeTizen, type FakeTizen } from '../../test/fake-tizen';
import { system } from './system';

const ON = 1;
const OFF = 2;

let fake: FakeTizen | null = null;

function fakeAppCommon(fail = false) {
  fake = installFakeTizen();
  if (fail) fake.setScreenSaver.mockImplementation(() => { throw new Error('denied'); });
  return fake.setScreenSaver;
}

afterEach(() => {
  system.setScreenSaverAllowed(true);
  fake?.uninstall();
  fake = null;
});

describe('Tizen screen saver', () => {
  it('turns it off for playback and back on, once per change', () => {
    const spy = fakeAppCommon();
    system.setScreenSaverAllowed(false);
    system.setScreenSaverAllowed(false);
    expect(spy).toHaveBeenCalledTimes(1);
    expect(spy).toHaveBeenLastCalledWith(OFF);
    system.setScreenSaverAllowed(true);
    expect(spy).toHaveBeenLastCalledWith(ON);
    expect(spy).toHaveBeenCalledTimes(2);
  });

  it('keeps trying after a failed change', () => {
    const spy = fakeAppCommon(true);
    system.setScreenSaverAllowed(false);
    system.setScreenSaverAllowed(false);
    expect(spy).toHaveBeenCalledTimes(2);
  });

  it('does nothing without the WebAPIs', () => {
    expect(() => system.setScreenSaverAllowed(false)).not.toThrow();
  });

  it('reports the Tizen version from the user agent', () => {
    vi.spyOn(navigator, 'userAgent', 'get').mockReturnValue('Mozilla/5.0 (SMART-TV; Tizen 7.0) Chrome/94');
    expect(system.describe()).toEqual({ os: 'Tizen', osVersion: '7.0' });
    vi.restoreAllMocks();
  });
});
