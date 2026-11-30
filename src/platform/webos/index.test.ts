import { describe, expect, it } from 'vitest';
import { platform as viaAlias } from '../index';
import { platform } from './index';

const key = (keyCode: number) => ({ keyCode }) as KeyboardEvent;

describe('webOS platform', () => {
  it('is what the default build links', () => {
    expect(viaAlias).toBe(platform);
    expect(platform.id).toBe('webos');
  });

  it('declares the webOS capabilities', () => {
    expect(platform.capabilities).toEqual({
      nativeMediaService: true,
      bundledService: true,
      nativeStreaming: true,
      avplay: false,
      systemAspectRatio: true,
      pointerRemote: true,
    });
  });

  it('recognizes the webOS Back and cursor keys', () => {
    expect(platform.keys.isBack(key(461))).toBe(true);
    expect(platform.keys.isBack(key(10009))).toBe(false);
    expect(platform.keys.isCursorShow(key(1536))).toBe(true);
    expect(platform.keys.isCursorHide(key(1537))).toBe(true);
  });
});
