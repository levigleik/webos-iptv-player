// @vitest-environment jsdom
import { describe, expect, it, vi } from 'vitest';
import { CONFIG } from '../../config';
import { isBackKey } from '../../navigation/keys';
import { platform } from '../index';

describe('desktop platform', () => {
  it('resolves the Tauri adapter and keeps TV capabilities disabled', () => {
    expect(__PLATFORM__).toBe('tauri');
    expect(CONFIG.APP_ID).toBe('com.lennylxx.iptv.desktop');
    expect(__SERVICE_ID__).toBe('');
    expect(platform.id).toBe('tauri');
    expect(platform.capabilities).toEqual({
      nativeMediaService: false,
      bundledService: false,
      nativeStreaming: false,
      avplay: false,
      systemAspectRatio: false,
      pointerRemote: false,
      desktopPlayback: true,
    });
  });

  it('settles service startup without any wait or callbacks', async () => {
    const onLateStart = vi.fn();
    const onAnswer = vi.fn();
    expect(platform.service.starting).toBe(false);
    const immediate = Promise.resolve('deferred');
    expect(await Promise.race([platform.service.start(onLateStart), immediate])).toBe(false);
    expect(await Promise.race([platform.service.queryDevMode(onAnswer), immediate])).toBe(false);
    expect(onLateStart).not.toHaveBeenCalled();
    expect(onAnswer).not.toHaveBeenCalled();
  });

  it('uses the shared keyboard Back action and has no remote cursor events', () => {
    expect(isBackKey(new KeyboardEvent('keydown', { key: 'Escape' }))).toBe(true);
    const ordinary = new KeyboardEvent('keydown', { key: 'ArrowLeft' });
    expect(isBackKey(ordinary)).toBe(false);
    expect(platform.keys.isCursorShow(ordinary)).toBe(false);
    expect(platform.keys.isCursorHide(ordinary)).toBe(false);
    expect(platform.keys.actionFor(new KeyboardEvent('keydown', { key: 'MediaPlayPause' }))).toBe('play_pause');
  });
});
