// @vitest-environment jsdom
import { afterEach, describe, expect, it, vi } from 'vitest';
import { keys } from './keys';

const key = (keyCode: number) => ({ keyCode }) as KeyboardEvent;

afterEach(() => {
  delete window.tizen;
});

describe('Tizen keys', () => {
  it('knows Back and its extra remote keys', () => {
    expect(keys.isBack(key(10009))).toBe(true);
    expect(keys.isBack(key(461))).toBe(false);
    expect(keys.actionFor(key(10252))).toBe('play_pause');
    expect(keys.actionFor(key(427))).toBe('channel_up');
    expect(keys.actionFor(key(428))).toBe('channel_down');
    expect(keys.actionFor(key(415))).toBeUndefined();
  });

  it('has no pointer keys', () => {
    expect(keys.isCursorShow(key(1536))).toBe(false);
    expect(keys.isCursorHide(key(1537))).toBe(false);
  });

  it('registers every key in one batch', () => {
    const registerKeyBatch = vi.fn();
    const registerKey = vi.fn();
    window.tizen = { tvinputdevice: { registerKeyBatch, registerKey } };
    keys.register();
    expect(registerKeyBatch).toHaveBeenCalledOnce();
    expect(registerKeyBatch.mock.calls[0][0]).toEqual(expect.arrayContaining([
      'ColorF0Red', 'MediaPlayPause', 'ChannelUp', '0', '9',
    ]));
    expect(registerKey).not.toHaveBeenCalled();
  });

  it('falls back to one key at a time when the batch throws', () => {
    const registerKeyBatch = vi.fn(() => { throw new Error('bad name'); });
    const registerKey = vi.fn((name: string) => {
      if (name === 'ChannelUp') throw new Error('unsupported');
    });
    window.tizen = { tvinputdevice: { registerKeyBatch, registerKey } };
    expect(() => keys.register()).not.toThrow();
    const names = registerKeyBatch.mock.calls.length === 1 ? registerKey.mock.calls.map(c => c[0]) : [];
    expect(names).toContain('ChannelDown');
    expect(names).toContain('9');
    expect(names.length).toBe(22);
  });

  it('does nothing without the Tizen API', () => {
    expect(() => keys.register()).not.toThrow();
  });
});
