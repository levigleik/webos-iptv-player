// @vitest-environment jsdom
import { afterEach, describe, expect, it, vi } from 'vitest';
import { platform as viaAlias } from '../index';
import { platform } from './index';

afterEach(() => vi.restoreAllMocks());

const key = (keyCode: number) => ({ keyCode }) as KeyboardEvent;

describe('webOS platform', () => {
  it('is what the default build links', () => {
    expect(viaAlias).toBe(platform);
    expect(platform.id).toBe('webos');
  });

  it('declares the webOS capabilities on a TV', () => {
    vi.spyOn(navigator, 'userAgent', 'get').mockReturnValue('Mozilla/5.0 Web0S; webOS.TV-2021');
    expect({ ...platform.capabilities }).toEqual({
      nativeMediaService: true,
      bundledService: true,
      nativeStreaming: true,
      avplay: false,
      systemAspectRatio: true,
      pointerRemote: true,
      desktopPlayback: false,
    });
  });

  it('drops the TV-only capabilities in a desktop browser', () => {
    expect({ ...platform.capabilities }).toMatchObject({
      nativeMediaService: false,
      nativeStreaming: false,
      systemAspectRatio: false,
      bundledService: true,
      desktopPlayback: false,
    });
  });

  it('recognizes the webOS Back and cursor keys', () => {
    expect(platform.keys.isBack(key(461))).toBe(true);
    expect(platform.keys.isBack(key(10009))).toBe(false);
    expect(platform.keys.isCursorShow(key(1536))).toBe(true);
    expect(platform.keys.isCursorHide(key(1537))).toBe(true);
  });
});
