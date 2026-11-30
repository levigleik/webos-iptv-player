// @vitest-environment jsdom
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import type { PlayerPipelineOptions } from './player-pipeline';

function callbacks(): PlayerPipelineOptions {
  return {
    playbackLabel: token => `load=${String(token)}`,
    mediaState: () => '',
    isCatchup: () => false,
    headerPlayback: () => 'luna',
    onError: vi.fn(),
    onAudioTracksUpdated: vi.fn(),
    onSubtitleTracksUpdated: vi.fn(),
    onPlaybackPathChange: vi.fn(),
    onManifest: vi.fn(),
  };
}

function videoElement(): HTMLVideoElement {
  const video = document.createElement('video');
  vi.spyOn(video, 'play').mockResolvedValue();
  vi.spyOn(video, 'load').mockImplementation(() => {});
  return video;
}

describe('PlayerPipeline capabilities beat the user agent', () => {
  beforeEach(() => {
    vi.resetModules();
    Object.defineProperty(navigator, 'userAgent', { configurable: true, value: 'webOS' });
  });

  afterEach(() => {
    vi.restoreAllMocks();
  });

  it('plays natively with nativeStreaming', async () => {
    const { PlayerPipeline } = await import('./player-pipeline');
    const pipeline = new PlayerPipeline(callbacks());
    const video = videoElement();
    pipeline.setVideoElement(video);
    pipeline.load('http://host/movie/ch1.mkv', null, { direct: true });
    expect(video.querySelector('source')?.src).toBe('http://host/movie/ch1.mkv');
  });

  it('takes the MSE-side branch without nativeStreaming', async () => {
    const { platform } = await import('../platform');
    vi.spyOn(platform.capabilities, 'nativeStreaming', 'get').mockReturnValue(false);
    const { PlayerPipeline } = await import('./player-pipeline');
    const pipeline = new PlayerPipeline(callbacks());
    const video = videoElement();
    pipeline.setVideoElement(video);
    pipeline.load('http://host/movie/ch1.mkv', null, { direct: true });
    expect(video.querySelector('source')).toBeNull();
    expect(video.getAttribute('src')).toBe('http://host/movie/ch1.mkv');
  });
});
