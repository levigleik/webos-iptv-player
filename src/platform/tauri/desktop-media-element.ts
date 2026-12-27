import { invoke, isTauri } from '@tauri-apps/api/core';
import { listen, type UnlistenFn } from '@tauri-apps/api/event';
import type { AudioOption, SubtitleOption } from '../../types';
import type { AspectRatio } from '../../services/aspect-ratio';
import type { DesktopDisplayRect, DesktopMediaOptions, DesktopMediaSession } from '../types';
import { createLogger } from '../../utils/logger';

const log = createLogger('DesktopMedia');

interface NativeTrack {
  id: number;
  kind: 'audio' | 'subtitle';
  selected: boolean;
  title?: string | null;
  lang?: string | null;
  default?: boolean;
  forced?: boolean;
  codec?: string | null;
}

interface NativeStatus {
  loadId: number;
  state: 'loading' | 'playing' | 'paused' | 'buffering' | 'ended' | 'stopped' | 'failed' | 'controlFailed';
  error?: string | null;
  paused?: boolean;
  seeking?: boolean;
  position?: number | null;
  duration?: number | null;
  bufferedEnd?: number | null;
  videoWidth?: number | null;
  videoHeight?: number | null;
  hardwareDecoder?: string | null;
  tracks?: NativeTrack[];
}

const OVERRIDDEN = [
  'currentTime', 'duration', 'paused', 'seeking', 'ended', 'readyState',
  'networkState', 'buffered', 'seekable', 'videoWidth', 'videoHeight',
  'error', 'muted', 'volume', 'playbackRate', 'play', 'pause',
] as const;

const HAVE_NOTHING = 0;
const HAVE_METADATA = 1;
const HAVE_CURRENT_DATA = 2;
const HAVE_ENOUGH_DATA = 4;
const NETWORK_EMPTY = 0;
const NETWORK_LOADING = 2;
const MEDIA_ERR_NETWORK = 2;

function timeRanges(start: number, end: number): TimeRanges {
  const valid = Number.isFinite(start) && Number.isFinite(end) && end > start;
  const ranges = valid ? [{ start, end }] : [];
  return {
    length: ranges.length,
    start(index: number): number {
      if (!ranges[index]) throw new RangeError('Index out of range');
      return ranges[index].start;
    },
    end(index: number): number {
      if (!ranges[index]) throw new RangeError('Index out of range');
      return ranges[index].end;
    },
  } as TimeRanges;
}

function mapAspect(mode: AspectRatio): 'original' | 'wide' | 'standard' | 'zoom' {
  switch (mode) {
    case '16x9': return 'wide';
    case '4x3': return 'standard';
    case 'zoom': return 'zoom';
    default: return 'original';
  }
}

function toPhysicalSurfaceRect(rect: DesktopDisplayRect): { x: number; y: number; width: number; height: number } | null {
  const dpr = typeof window !== 'undefined' && Number.isFinite(window.devicePixelRatio) && window.devicePixelRatio > 0
    ? window.devicePixelRatio
    : 1;
  const x = Math.round(rect.left * dpr);
  const y = Math.round(rect.top * dpr);
  const width = Math.round(rect.width * dpr);
  const height = Math.round(rect.height * dpr);
  if (width <= 0 || height <= 0) return null;
  return { x, y, width, height };
}

export class DesktopMediaElement implements DesktopMediaSession {
  private loadId = 0;
  private destroyed = false;
  private unlisten: UnlistenFn | null = null;
  private currentTimeVal = 0;
  private durationVal = NaN;
  private bufferedEndVal = 0;
  private pausedVal = false;
  private reportedPaused = false;
  private resumePending = false;
  private seekingVal = false;
  private endedVal = false;
  private readyStateVal = HAVE_NOTHING;
  private networkStateVal = NETWORK_LOADING;
  private videoWidthVal = 0;
  private videoHeightVal = 0;
  private errorVal: MediaError | null = null;
  private mutedVal: boolean;
  private volumeVal: number;
  private playbackRateVal: number;
  private metadataFired = false;
  private playedOnce = false;
  private audioList: AudioOption[] = [];
  private subtitleList: SubtitleOption[] = [];
  private lastTracksSig = '';
  private lastDisplayMode: 'fullscreen' | 'preview' = 'fullscreen';
  private pendingControls: Array<Record<string, unknown>> = [];
  private earlyEvents: NativeStatus[] = [];

  constructor(
    private readonly videoEl: HTMLVideoElement,
    private readonly options: DesktopMediaOptions,
  ) {
    this.mutedVal = options.muted ?? videoEl.muted;
    this.volumeVal = options.volume ?? (Number.isFinite(videoEl.volume) ? videoEl.volume : 1);
    this.playbackRateVal = options.rate ?? (Number.isFinite(videoEl.playbackRate) ? videoEl.playbackRate : 1);
    this.installOverrides();
    this.setCanvasMode('fullscreen');
    this.dispatch('loadstart');
    void this.start();
  }

  private setCanvasMode(mode: 'fullscreen' | 'preview' | null): void {
    if (typeof document === 'undefined') return;
    if (mode) {
      this.lastDisplayMode = mode;
      document.documentElement.dataset.desktopVideo = mode;
    } else {
      delete document.documentElement.dataset.desktopVideo;
    }
  }

  private dispatch(type: string): void {
    if (this.destroyed) return;
    this.videoEl.dispatchEvent(new Event(type));
  }

  private sendControl(action: Record<string, unknown>): void {
    if (this.destroyed) return;
    if (!this.loadId) {
      this.pendingControls.push(action);
      return;
    }
    void invoke('media_control', { loadId: this.loadId, action }).catch((err) => {
      log.warn('Desktop media control failed', err);
    });
  }

  private async start(): Promise<void> {
    try {
      this.unlisten = await listen<NativeStatus>('media-state', (event) => {
        this.onStatus(event.payload);
      });
      if (this.destroyed) {
        this.unlisten();
        this.unlisten = null;
        return;
      }
      const loadId = await invoke<number>('media_open', {
        url: this.options.url,
        headers: this.options.headers && Object.keys(this.options.headers).length > 0
          ? this.options.headers
          : null,
        options: {
          hardware: true,
          startSeconds: this.options.startSeconds && this.options.startSeconds > 0
            ? this.options.startSeconds
            : null,
          volume: Math.round(Math.max(0, Math.min(1, this.volumeVal)) * 100),
          mute: this.mutedVal,
          rate: this.playbackRateVal,
        },
      });
      if (this.destroyed) {
        void invoke('media_control', { loadId, action: { type: 'stop' } }).catch(() => {});
        return;
      }
      this.loadId = loadId;
      for (const action of this.pendingControls.splice(0)) {
        this.sendControl(action);
      }
      for (const queued of this.earlyEvents.splice(0)) {
        if (queued.loadId === loadId) this.onStatus(queued);
      }
    } catch (err) {
      if (this.destroyed) return;
      log.warn('Desktop media open failed', err);
      this.fail();
    }
  }

  private fail(): void {
    this.errorVal = { code: MEDIA_ERR_NETWORK, message: 'Desktop native playback failed' } as MediaError;
    this.networkStateVal = NETWORK_EMPTY;
    this.dispatch('error');
  }

  private onStatus(status: NativeStatus): void {
    if (this.destroyed || !status) return;
    if (!this.loadId) {
      if (this.earlyEvents.length < 32) this.earlyEvents.push(status);
      return;
    }
    if (status.loadId !== this.loadId) return;

    if (status.state === 'failed') {
      this.fail();
      return;
    }
    if (status.state === 'ended') {
      this.endedVal = true;
      this.pausedVal = true;
      this.dispatch('ended');
      return;
    }
    if (status.state === 'stopped' || status.state === 'loading' || status.state === 'controlFailed') {
      return;
    }

    const prevDuration = this.durationVal;
    const prevWidth = this.videoWidthVal;
    const prevHeight = this.videoHeightVal;
    const prevReportedPaused = this.reportedPaused;
    const prevSeeking = this.seekingVal;

    if (typeof status.position === 'number' && Number.isFinite(status.position)) {
      this.currentTimeVal = Math.max(0, status.position);
    }
    if (typeof status.duration === 'number' && Number.isFinite(status.duration) && status.duration > 0) {
      this.durationVal = status.duration;
    }
    if (typeof status.bufferedEnd === 'number' && Number.isFinite(status.bufferedEnd)) {
      this.bufferedEndVal = Math.max(0, status.bufferedEnd);
    }
    if (typeof status.videoWidth === 'number' && status.videoWidth > 0) {
      this.videoWidthVal = status.videoWidth;
    }
    if (typeof status.videoHeight === 'number' && status.videoHeight > 0) {
      this.videoHeightVal = status.videoHeight;
    }
    const nextPaused = status.state === 'paused' || !!status.paused;
    this.pausedVal = nextPaused;
    this.reportedPaused = nextPaused;
    this.seekingVal = !!status.seeking;

    if (status.tracks) {
      this.updateTracks(status.tracks);
    }

    if (!this.metadataFired) {
      this.metadataFired = true;
      this.readyStateVal = HAVE_METADATA;
      this.dispatch('loadedmetadata');
    }
    if (this.durationVal !== prevDuration && Number.isFinite(this.durationVal)) {
      this.dispatch('durationchange');
    }
    if (this.videoWidthVal !== prevWidth || this.videoHeightVal !== prevHeight) {
      this.dispatch('resize');
    }

    if (status.state === 'buffering') {
      this.readyStateVal = HAVE_CURRENT_DATA;
      this.dispatch('waiting');
    } else if (status.state === 'playing') {
      const wasReady = this.readyStateVal >= HAVE_ENOUGH_DATA;
      this.readyStateVal = HAVE_ENOUGH_DATA;
      if (!this.playedOnce) {
        this.playedOnce = true;
        this.dispatch('loadeddata');
        this.dispatch('canplay');
        this.dispatch('play');
        this.dispatch('playing');
      } else if (prevReportedPaused || this.resumePending || !wasReady) {
        this.resumePending = false;
        this.dispatch('playing');
      }
    } else if (status.state === 'paused') {
      if (this.readyStateVal < HAVE_CURRENT_DATA) {
        this.readyStateVal = HAVE_CURRENT_DATA;
        this.dispatch('loadeddata');
        this.dispatch('canplay');
      }
      if (!prevReportedPaused) this.dispatch('pause');
    }

    if (prevSeeking && !this.seekingVal) {
      this.dispatch('seeked');
    }
    this.dispatch('timeupdate');
  }

  private updateTracks(tracks: NativeTrack[]): void {
    const audio: AudioOption[] = [];
    const subs: SubtitleOption[] = [];
    for (const track of tracks) {
      if (track.kind === 'audio') {
        audio.push({
          index: track.id,
          name: track.title || '',
          lang: track.lang || '',
          isDefault: !!track.default,
          active: track.selected,
        });
      } else if (track.kind === 'subtitle') {
        subs.push({
          index: track.id,
          name: track.title || '',
          lang: track.lang || '',
          isDefault: !!track.default,
          isForced: !!track.forced,
          active: track.selected,
        });
      }
    }
    const sig = JSON.stringify({ audio, subs });
    if (sig === this.lastTracksSig) return;
    const audioChanged = JSON.stringify(this.audioList) !== JSON.stringify(audio);
    const subsChanged = JSON.stringify(this.subtitleList) !== JSON.stringify(subs);
    this.lastTracksSig = sig;
    this.audioList = audio;
    this.subtitleList = subs;
    if (audioChanged) this.options.onAudioTracksUpdated?.();
    if (subsChanged) this.options.onSubtitleTracksUpdated?.();
  }

  private installOverrides(): void {
    const el = this.videoEl;
    const define = (prop: typeof OVERRIDDEN[number], desc: PropertyDescriptor) => {
      Object.defineProperty(el, prop, { configurable: true, ...desc });
    };
    define('currentTime', {
      get: () => this.currentTimeVal,
      set: (value: number) => {
        if (!Number.isFinite(value) || value < 0) return;
        this.currentTimeVal = value;
        this.seekingVal = true;
        this.dispatch('seeking');
        this.sendControl({ type: 'seek', value });
      },
    });
    define('duration', { get: () => this.durationVal });
    define('paused', { get: () => this.pausedVal });
    define('seeking', { get: () => this.seekingVal });
    define('ended', { get: () => this.endedVal });
    define('readyState', { get: () => this.readyStateVal });
    define('networkState', { get: () => this.networkStateVal });
    define('buffered', { get: () => timeRanges(0, this.bufferedEndVal) });
    define('seekable', { get: () => timeRanges(0, this.durationVal) });
    define('videoWidth', { get: () => this.videoWidthVal });
    define('videoHeight', { get: () => this.videoHeightVal });
    define('error', { get: () => this.errorVal });
    define('muted', {
      get: () => this.mutedVal,
      set: (value: boolean) => {
        const next = !!value;
        if (next === this.mutedVal) return;
        this.mutedVal = next;
        this.sendControl({ type: 'mute', value: next });
        this.dispatch('volumechange');
      },
    });
    define('volume', {
      get: () => this.volumeVal,
      set: (value: number) => {
        if (!Number.isFinite(value)) return;
        const clamped = Math.max(0, Math.min(1, value));
        this.volumeVal = clamped;
        this.sendControl({ type: 'volume', value: Math.round(clamped * 100) });
        this.dispatch('volumechange');
      },
    });
    define('playbackRate', {
      get: () => this.playbackRateVal,
      set: (value: number) => {
        if (!Number.isFinite(value) || value < 0.25 || value > 4) return;
        this.playbackRateVal = value;
        this.sendControl({ type: 'rate', value });
        this.dispatch('ratechange');
      },
    });
    define('play', {
      value: () => {
        const wasPaused = this.pausedVal;
        this.pausedVal = false;
        this.sendControl({ type: 'pause', value: false });
        if (wasPaused) {
          this.resumePending = true;
          this.dispatch('play');
        }
        return Promise.resolve();
      },
    });
    define('pause', {
      value: () => {
        const wasPaused = this.pausedVal;
        this.pausedVal = true;
        this.sendControl({ type: 'pause', value: true });
        if (!wasPaused) this.dispatch('pause');
      },
    });
  }

  private restoreOverrides(): void {
    const el = this.videoEl as unknown as Record<string, unknown>;
    for (const prop of OVERRIDDEN) {
      delete el[prop];
    }
  }

  audioOptions(): AudioOption[] {
    return this.audioList.slice();
  }

  setAudioTrack(index: number): boolean {
    const match = this.audioList.find((item) => item.index === index);
    if (!match) return false;
    this.audioList = this.audioList.map((item) => ({ ...item, active: item.index === index }));
    this.sendControl({ type: 'audio', value: index });
    return true;
  }

  subtitleOptions(): SubtitleOption[] {
    return this.subtitleList.slice();
  }

  setSubtitleTrack(index: number): boolean {
    if (index < 0) {
      this.subtitleList = this.subtitleList.map((item) => ({ ...item, active: false }));
      this.sendControl({ type: 'subtitle', value: null });
      return true;
    }
    const match = this.subtitleList.find((item) => item.index === index);
    if (!match) return false;
    this.subtitleList = this.subtitleList.map((item) => ({ ...item, active: item.index === index }));
    this.sendControl({ type: 'subtitle', value: index });
    return true;
  }

  setSubtitleOffset(seconds: number): void {
    if (!Number.isFinite(seconds)) return;
    this.sendControl({ type: 'subtitleDelay', value: Math.max(-60, Math.min(60, seconds)) });
  }

  addSubtitleUrl(url: string): void {
    if (!/^https?:\/\//i.test(url)) return;
    this.sendControl({ type: 'addSubtitleUrl', url });
  }

  addSubtitleText(content: string, format: string): void {
    if (!content) return;
    this.sendControl({ type: 'addSubtitleText', content, format });
  }

  setAspectRatio(mode: AspectRatio): void {
    this.sendControl({ type: 'aspect', value: mapAspect(mode) });
  }

  setDisplayRect(rect: DesktopDisplayRect | null): void {
    if (!rect) {
      this.setCanvasMode('fullscreen');
      void invoke('media_set_layout', { rect: null }).catch(() => {});
      return;
    }
    const physical = toPhysicalSurfaceRect(rect);
    if (!physical) return;
    this.setCanvasMode('preview');
    void invoke('media_set_layout', { rect: physical }).catch(() => {});
  }

  destroy(): void {
    if (this.destroyed) return;
    this.destroyed = true;
    if (this.unlisten) {
      this.unlisten();
      this.unlisten = null;
    }
    if (this.loadId) {
      void invoke('media_control', { loadId: this.loadId, action: { type: 'stop' } }).catch(() => {});
      this.loadId = 0;
    }
    if (this.lastDisplayMode) {
      this.setCanvasMode(null);
      void invoke('media_set_layout', { rect: null }).catch(() => {});
    }
    this.restoreOverrides();
  }
}

export function createDesktopMediaElement(
  videoEl: HTMLVideoElement,
  options: DesktopMediaOptions,
): DesktopMediaSession | null {
  if (!isTauri()) return null;
  return new DesktopMediaElement(videoEl, options);
}
