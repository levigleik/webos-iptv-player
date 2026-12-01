export const PLAYBACK_RATES = [0.5, 0.75, 1, 1.25, 1.5, 2] as const;
export type PlaybackRate = typeof PLAYBACK_RATES[number];

export interface PlaybackRateState {
  available: boolean;
  rate: PlaybackRate;
}

export type PlaybackRateResult = 'applied' | 'failed' | 'superseded';

export type PlaybackRateFailureStage = 'html' | 'stale';

// Why the last change failed, for diagnostics.
export interface PlaybackRateFailure {
  stage: PlaybackRateFailureStage;
  attempt: number;
}

interface PlaybackRateControllerOptions {
  // An applied rate was lost later (the element stopped honoring it).
  onFallback?: (rate: PlaybackRate) => void;
  onVerified?: (rate: PlaybackRate) => void;
}

export class PlaybackRateController {
  private rate: PlaybackRate = 1;
  // Latest requested rate; pipeline events reapply this.
  private target: PlaybackRate = 1;
  private failure: PlaybackRateFailure | null = null;
  private readonly onFallback: (rate: PlaybackRate) => void;
  private readonly onVerified: (rate: PlaybackRate) => void;

  constructor(
    private getVideoElement: () => HTMLVideoElement | null,
    options: PlaybackRateControllerOptions = {},
  ) {
    this.onFallback = options.onFallback ?? (() => {});
    this.onVerified = options.onVerified ?? (() => {});
  }

  lastFailure(): PlaybackRateFailure | null {
    return this.failure;
  }

  currentRate(): PlaybackRate {
    return this.rate;
  }

  reset(): void {
    this.rate = 1;
    this.target = 1;
    this.failure = null;
    const video = this.getVideoElement();
    if (video) video.playbackRate = 1;
  }

  async setRate(rate: PlaybackRate): Promise<PlaybackRateResult> {
    if (this.rate === rate) return 'applied';
    this.failure = null;
    const video = this.getVideoElement();
    if (!video) {
      this.failure = { stage: 'stale', attempt: 0 };
      return 'failed';
    }
    this.target = rate;
    if (this.applyHtml(video, rate)) {
      this.rate = rate;
      return 'applied';
    }
    this.rate = 1;
    this.target = 1;
    video.playbackRate = 1;
    return 'failed';
  }

  // A new source or a seek can reset the element's rate; put the target back.
  reapply(): void {
    const video = this.getVideoElement();
    const rate = this.target;
    if (!video || rate === 1) return;
    if (this.applyHtml(video, rate)) {
      if (this.rate === rate) this.onVerified(rate);
      return;
    }
    this.rate = 1;
    this.target = 1;
    video.playbackRate = 1;
    this.onFallback(rate);
  }

  private applyHtml(video: HTMLVideoElement, rate: PlaybackRate): boolean {
    try {
      video.playbackRate = rate;
      if (Math.abs(video.playbackRate - rate) < 0.01) return true;
    } catch {
      // The element refused the rate.
    }
    this.failure = { stage: 'html', attempt: 0 };
    return false;
  }
}
