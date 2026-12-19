// @vitest-environment jsdom
import { afterEach, describe, expect, it, vi } from 'vitest';
import { DesktopMediaElement } from './desktop-media-element';

const mocks = vi.hoisted(() => {
  let listener: ((event: { payload: unknown }) => void) | null = null;
  const unlisten = vi.fn<() => void>();
  const invoke = vi.fn<(command: string, args?: unknown) => Promise<unknown>>();
  const listen = vi.fn<(event: string, cb: (event: { payload: unknown }) => void) => Promise<() => void>>(
    async (_event, cb) => {
      listener = cb;
      return unlisten;
    },
  );
  return {
    invoke,
    listen,
    unlisten,
    emit(payload: unknown) {
      listener?.({ payload });
    },
    reset() {
      listener = null;
      invoke.mockReset();
      listen.mockClear();
      unlisten.mockClear();
    },
  };
});

vi.mock('@tauri-apps/api/core', () => ({ isTauri: () => true, invoke: mocks.invoke }));
vi.mock('@tauri-apps/api/event', () => ({ listen: mocks.listen }));

afterEach(() => {
  mocks.reset();
  delete document.documentElement.dataset.desktopVideo;
});

describe('DesktopMediaElement', () => {
  it('syncs native status, discards stale load IDs, switches tracks, and restores element on destroy', async () => {
    mocks.invoke.mockImplementation(async (command: string) => {
      if (command === 'media_open') return 7;
      return undefined;
    });

    const video = document.createElement('video');
    const events: string[] = [];
    for (const name of ['loadedmetadata', 'playing', 'timeupdate', 'pause', 'ended']) {
      video.addEventListener(name, () => events.push(name));
    }

    const onAudio = vi.fn<() => void>();
    const onSub = vi.fn<() => void>();
    const session = new DesktopMediaElement(video, {
      url: 'http://host/hls.m3u8',
      onAudioTracksUpdated: onAudio,
      onSubtitleTracksUpdated: onSub,
    });

    expect(document.documentElement.dataset.desktopVideo).toBe('fullscreen');
    await vi.waitFor(() => {
      expect(mocks.invoke).toHaveBeenCalledWith('media_open', expect.objectContaining({
        url: 'http://host/hls.m3u8',
      }));
    });

    // Stale loadId is ignored.
    mocks.emit({ loadId: 6, state: 'playing', position: 99, duration: 120, tracks: [] });
    expect(video.currentTime).toBe(0);

    // Matching loadId updates properties, tracks, and events.
    mocks.emit({
      loadId: 7,
      state: 'playing',
      position: 12.5,
      duration: 120,
      videoWidth: 1920,
      videoHeight: 1080,
      tracks: [
        { id: 1, kind: 'audio', selected: true, title: 'Track 1', lang: 'en', default: true },
        { id: 2, kind: 'audio', selected: false, title: 'Track 2', lang: 'es', default: false },
        { id: 3, kind: 'subtitle', selected: false, title: 'Track 3', lang: 'en', forced: false },
      ],
    });
    expect(video.currentTime).toBe(12.5);
    expect(video.duration).toBe(120);
    expect(video.videoWidth).toBe(1920);
    expect(video.videoHeight).toBe(1080);
    expect(events).toContain('loadedmetadata');
    expect(events).toContain('playing');
    expect(onAudio).toHaveBeenCalledOnce();
    expect(onSub).toHaveBeenCalledOnce();

    expect(session.setAudioTrack(2)).toBe(true);
    expect(mocks.invoke).toHaveBeenCalledWith('media_control', {
      loadId: 7,
      action: { type: 'audio', value: 2 },
    });

    expect(session.setSubtitleTrack(3)).toBe(true);
    expect(mocks.invoke).toHaveBeenCalledWith('media_control', {
      loadId: 7,
      action: { type: 'subtitle', value: 3 },
    });

    session.setSubtitleOffset(1.5);
    expect(mocks.invoke).toHaveBeenCalledWith('media_control', {
      loadId: 7,
      action: { type: 'subtitleDelay', value: 1.5 },
    });

    session.setDisplayRect({ left: 100, top: 50, width: 640, height: 360 });
    expect(document.documentElement.dataset.desktopVideo).toBe('preview');
    expect(mocks.invoke).toHaveBeenCalledWith('media_set_layout', {
      rect: { x: 100, y: 50, width: 640, height: 360 },
    });

    // Zero-sized preview rect must not reset layout to fullscreen (null).
    mocks.invoke.mockClear();
    session.setDisplayRect({ left: 0, top: 0, width: 0, height: 0 });
    expect(mocks.invoke).not.toHaveBeenCalledWith('media_set_layout', { rect: null });

    // play() and pause() dispatch DOM events cleanly.
    video.pause();
    expect(events).toContain('pause');
    await video.play();
    mocks.emit({ loadId: 7, state: 'playing', position: 13, duration: 120, tracks: [] });
    expect(events.filter((e) => e === 'playing').length).toBeGreaterThanOrEqual(2);

    session.destroy();
    expect(document.documentElement.dataset.desktopVideo).toBeUndefined();
    expect(mocks.unlisten).toHaveBeenCalledOnce();
    expect(mocks.invoke).toHaveBeenCalledWith('media_control', {
      loadId: 7,
      action: { type: 'stop' },
    });
  });

  it('buffers early media-state events received before media_open resolves and fires error once', async () => {
    let resolveOpen!: (id: number) => void;
    mocks.invoke.mockImplementation((command: string) => {
      if (command === 'media_open') {
        return new Promise<number>((resolve) => { resolveOpen = resolve; });
      }
      return Promise.resolve(undefined);
    });

    const video = document.createElement('video');
    let errors = 0;
    video.addEventListener('error', () => { errors++; });
    const onError = vi.fn<() => void>();

    const session = new DesktopMediaElement(video, {
      url: 'http://host/fail.m3u8',
      onError,
    });
    await vi.waitFor(() => expect(mocks.listen).toHaveBeenCalledOnce());

    // Emit failure before media_open returns loadId 9.
    mocks.emit({ loadId: 9, state: 'failed', error: 'player-playback', tracks: [] });
    expect(errors).toBe(0);

    resolveOpen(9);
    await vi.waitFor(() => expect(errors).toBe(1));
    expect(onError).not.toHaveBeenCalled();
    session.destroy();
  });
});
