// @vitest-environment jsdom
import { afterEach, describe, expect, it, vi } from 'vitest';
import { lifecycle } from './lifecycle';

afterEach(() => {
  delete (window as unknown as { PalmSystem?: unknown }).PalmSystem;
  vi.restoreAllMocks();
});

describe('webOS lifecycle', () => {
  it('reads the cold launch params from PalmSystem', () => {
    expect(lifecycle.coldLaunchParams()).toBeUndefined();
    (window as unknown as { PalmSystem: object }).PalmSystem = { launchParams: '{"a":1}' };
    expect(lifecycle.coldLaunchParams()).toBe('{"a":1}');
  });

  it('delivers webOSRelaunch details', () => {
    const cb = vi.fn();
    lifecycle.onRelaunch(cb);
    document.dispatchEvent(new CustomEvent('webOSRelaunch', { detail: { key: 'ch1' } }));
    expect(cb).toHaveBeenCalledWith({ key: 'ch1' });
  });

  it('exits by closing the window', () => {
    const close = vi.spyOn(window, 'close').mockImplementation(() => {});
    lifecycle.exit();
    expect(close).toHaveBeenCalledOnce();
  });
});
