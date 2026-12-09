// @vitest-environment jsdom
import { afterEach, describe, expect, it } from 'vitest';
import { installFakeTizen, type FakeTizen } from '../../test/fake-tizen';
import { keys } from './keys';

const key = (keyCode: number) => ({ keyCode }) as KeyboardEvent;

let fake: FakeTizen | null = null;

afterEach(() => {
  fake?.uninstall();
  fake = null;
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
    fake = installFakeTizen();
    keys.register();
    expect(fake.registerKeyBatch).toHaveBeenCalledOnce();
    expect(fake.registerKeyBatch.mock.calls[0][0]).toEqual(expect.arrayContaining([
      'ColorF0Red', 'MediaPlayPause', 'ChannelUp', '0', '9',
    ]));
    expect(fake.registerKey).not.toHaveBeenCalled();
  });

  it('falls back to one key at a time when the batch throws', () => {
    fake = installFakeTizen();
    fake.registerKeyBatch.mockImplementation(() => { throw new Error('bad name'); });
    fake.registerKey.mockImplementation((name: string) => {
      if (name === 'ChannelUp') throw new Error('unsupported');
    });
    expect(() => keys.register()).not.toThrow();
    const names = fake.registerKey.mock.calls.map(c => c[0]);
    expect(names).toContain('ChannelDown');
    expect(names).toContain('9');
    expect(names.length).toBe(22);
  });

  it('does nothing without the Tizen API', () => {
    expect(() => keys.register()).not.toThrow();
  });
});
