import type { AudioOption, SubtitleOption } from '../types';
import { CONFIG } from '../config';
import {
  parseDrmConfig,
  isShakaDrmConfig,
  type ShakaDrmConfig,
} from '../services/drm-config';
import { loadShaka, type ShakaNamespaceLike } from '../services/shaka-loader';
import { getLenientLoaders } from '../utils/hls-stable-loader';
import { createLogger } from '../utils/logger';
import { createHlsEngine } from './mse/hls-engine';
import type { MseEngine, PipelineStreamInfo } from './mse/engine';
import { createShakaEngine, type ShakaPlayerLike } from './mse/shaka-engine';
import { sniffStreamContentType, streamUrlMime } from '../utils/url';

const log = createLogger('Player');


// The HLS and MPEG-TS libraries are globals from mse-libs.js. Shaka loads as
// its own bundle, only for DASH.
const win = window as unknown as Record<string, unknown>;

type HlsType = typeof import('hls.js').default;
type MpegtsType = typeof import('mpegts.js').default;

interface ShakaError {
  category?: number;
  code?: number;
  data?: unknown[];
  severity?: number;
}

interface ShakaRequest {
  headers: Record<string, string>;
}

interface ShakaPlayerRuntime extends ShakaPlayerLike {
  addEventListener(type: string, listener: (event: Event) => void): void;
  attach(video: HTMLVideoElement): Promise<void>;
  configure(config: Record<string, unknown>): boolean;
  getNetworkingEngine(): {
    registerRequestFilter(filter: (type: number, request: ShakaRequest) => void): void;
  } | null;
  load(url: string): Promise<void>;
  getDrmInfo?(): { keySystem: string } | null;
}

function shakaErrorDetail(error: unknown): string {
  if (!error || typeof error !== 'object') return 'code=unknown';
  const detail = error as ShakaError;
  return `category=${typeof detail.category === 'number' ? detail.category : 'unknown'}`
    + ` code=${typeof detail.code === 'number' ? detail.code : 'unknown'}`;
}

interface ShakaNamespace extends ShakaNamespaceLike {
  Player: {
    new(): ShakaPlayerRuntime;
    isBrowserSupported?: () => boolean;
  };
  net?: {
    NetworkingEngine?: {
      RequestType?: {
        LICENSE?: number;
      };
    };
  };
  util: {
    Error: {
      Severity: {
        CRITICAL: number;
      };
      Code?: {
        BAD_HTTP_STATUS?: number;
        LICENSE_REQUEST_FAILED?: number;
        LICENSE_RESPONSE_REJECTED?: number;
      };
    };
  };
}

function isPermanentShakaLicenseError(error: unknown, shaka: ShakaNamespace): boolean {
  const detail = error as ShakaError | null;
  const codes = shaka.util.Error.Code;
  if (!detail || !codes) return false;
  const responseRejected = codes.LICENSE_RESPONSE_REJECTED;
  const requestFailed = codes.LICENSE_REQUEST_FAILED;
  const badHttpStatus = codes.BAD_HTTP_STATUS;
  if (typeof responseRejected === 'number' && detail.code === responseRejected) return true;
  if (typeof requestFailed !== 'number' || detail.code !== requestFailed ||
      typeof badHttpStatus !== 'number') return false;
  const networkError = detail.data?.[0] as ShakaError | undefined;
  if (!networkError || networkError.code !== badHttpStatus) return false;
  const status = networkError.data?.[1];
  return status === 401 || status === 403;
}

export interface PipelineLoadOptions {
  direct?: boolean;
}

export interface PlayerPipelineOptions {
  playbackLabel: (loadToken: number) => string;
  mediaState: (video: HTMLVideoElement) => string;
  isCatchup: () => boolean;
  onError: (reason?: 'unsupported') => void;
  onAudioTracksUpdated: () => void;
  onSubtitleTracksUpdated: () => void;
}

export class PlayerPipeline {
  private videoEl: HTMLVideoElement | null = null;
  private hls: InstanceType<HlsType> | null = null;
  private mpegtsPlayer: { destroy(): void } | null = null;
  private engine: MseEngine | null = null;
  private engineTeardown: { promise: Promise<void>; label: string } | null = null;
  private msePending = false;
  private loadToken = 0;
  private hlsRecoveries = 0;
  private videoLoadLabels = new WeakMap<HTMLVideoElement, string>();
  private activeDrm = '';

  constructor(private callbacks: PlayerPipelineOptions) {}

  setVideoElement(videoEl: HTMLVideoElement): void {
    if (this.videoEl !== videoEl) this.engineTeardown = null;
    this.videoEl = videoEl;
  }

  currentLoadToken(): number {
    return this.loadToken;
  }

  videoLabel(el: HTMLVideoElement): string {
    return this.videoLoadLabels.get(el) ?? this.callbacks.playbackLabel(this.loadToken);
  }

  // "An MSE library owns the tracks" — hls.js in preview or Shaka on either path.
  isMseActive(): boolean {
    return this.engine !== null || this.msePending;
  }

  // Any MSE library feeds this element, mpegts.js included, which has no
  // track engine.
  holdsMseSession(): boolean {
    return this.isMseActive() || this.hls !== null || this.mpegtsPlayer !== null;
  }

  mseAudioOptions(): AudioOption[] {
    return this.engine?.audioOptions() ?? [];
  }

  setMseAudioTrack(index: number): boolean {
    return this.engine?.setAudioTrack(index) ?? false;
  }

  mseSubtitleOptions(): SubtitleOption[] {
    return this.engine?.subtitleOptions() ?? [];
  }

  setMseSubtitleTrack(index: number): boolean {
    return this.engine?.setSubtitleTrack(index) ?? false;
  }

  streamInfo(): PipelineStreamInfo | null {
    return this.engine?.streamInfo() ?? null;
  }

  drmLabel(): string {
    return this.activeDrm;
  }

  load(url: string, extras: Record<string, string> | null, opts?: PipelineLoadOptions): void {
    const videoEl = this.videoEl;
    if (!videoEl) return;
    const token = ++this.loadToken;
    const label = this.callbacks.playbackLabel(token);
    this.destroyLoaders();
    this.videoLoadLabels.set(videoEl, label);
    this.activeDrm = '';

    const teardown = this.engineTeardown;
    const queuedAt = Date.now();
    const isCurrent = () => {
      if (token === this.loadToken && videoEl === this.videoEl) return true;
      if (teardown) {
        log.info('Queued playback cancelled', 'event=playback.mse.teardown.cancelled',
          label, `owner=(${teardown.label})`, `elapsedMs=${Date.now() - queuedAt}`,
          `reason=${token !== this.loadToken ? 'superseded' : 'video_replaced'}`);
      }
      return false;
    };
    const start = () => {
      if (!isCurrent()) return;
      if (teardown) {
        log.info('Playback resuming after MSE teardown', 'event=playback.mse.teardown.resumed',
          label, `owner=(${teardown.label})`, `elapsedMs=${Date.now() - queuedAt}`);
      }
      this.msePending = false;
      this.loadSource(url, extras, token, opts);
    };
    if (teardown) {
      this.msePending = true;
      log.info('Playback waiting for MSE teardown', 'event=playback.mse.teardown.wait',
        label, `owner=(${teardown.label})`);
      void teardown.promise.then(start, error => {
        if (!isCurrent()) return;
        this.msePending = false;
        log.warn('Playback blocked by failed MSE teardown',
          'event=playback.mse.teardown.blocked', label, `owner=(${teardown.label})`,
          `elapsedMs=${Date.now() - queuedAt}`, shakaErrorDetail(error));
        this.callbacks.onError();
      });
    } else {
      start();
    }
  }

  // Native HLS is unreliable on the engines we run on, so HLS and MPEG-TS
  // always go through hls.js/mpegts.js. URL extensions lie — some providers
  // serve HLS with no .m3u8 suffix — so classify by the server's
  // Content-Type, falling back to the URL and defaulting to HLS.
  private loadSource(
    url: string,
    extras: Record<string, string> | null,
    token: number,
    opts?: PipelineLoadOptions,
  ): void {
    const videoEl = this.videoEl;
    if (!videoEl) return;
    const urlMime = streamUrlMime(url);
    const isTsUrl = urlMime === 'video/mp2t';
    const isFlvUrl = urlMime === 'video/x-flv';
    const isDashUrl = urlMime === 'application/dash+xml';

    if (opts?.direct) {
      log.info('Selected direct playback', 'event=playback.path.direct',
        this.callbacks.playbackLabel(token),
        'reason=direct', '| direct VOD');
      videoEl.src = url;
      videoEl.play().catch(e => log.warn('Direct play() rejected',
        'event=playback.play.rejected',
        this.callbacks.playbackLabel(token), 'path=direct', e));
      return;
    }
    void this.detectContentType(url, token).then(ct => {
      if (token !== this.loadToken || !this.videoEl) return;
      const isFlv = isFlvUrl || ct.includes('flv');
      const isTs = isTsUrl || ct.includes('mp2t');
      const isDash = !isTs && !isFlv &&
        (isDashUrl || ct.includes('dash+xml') || ct.includes('dash.mpd'));
      const isDirect = !isTs && !isFlv && !isDash && /^(?:video|audio)\//.test(ct);
      const isHls = !isTs && !isFlv && !isDash && !isDirect;
      log.info('loadStream', this.callbacks.playbackLabel(token),
        '| content-type:', ct || '(none)', '| catchup:', this.callbacks.isCatchup(),
        '| isHls:', isHls, '| isTs:', isTs, '| isFlv:', isFlv, '| isDash:', isDash);
      if (isTs || isFlv) {
        log.info('Selected mpegts.js playback', 'event=playback.path.mpegts',
          this.callbacks.playbackLabel(token), 'reason=probe');
        this.loadWithMpegts(url, isFlv, token);
      } else if (isDash) {
        log.info('Selected Shaka playback', 'event=playback.path.dash',
          this.callbacks.playbackLabel(token), 'reason=probe');
        const configured = parseDrmConfig(extras);
        if (configured?.type === 'unsupported') {
          log.warn('Unsupported DASH DRM', 'event=playback.dash.drm.unsupported',
            this.callbacks.playbackLabel(token), `type=${configured.value}`);
          this.callbacks.onError('unsupported');
          return;
        }
        this.loadWithShaka(
          url,
          token,
          isShakaDrmConfig(configured) ? configured : null,
        );
      } else if (isDirect) {
        log.info('Selected direct playback', 'event=playback.path.direct',
          this.callbacks.playbackLabel(token), 'reason=probe');
        this.videoEl.src = url;
        this.videoEl.play().catch(e => log.warn('Direct play() rejected',
          'event=playback.play.rejected',
          this.callbacks.playbackLabel(token), 'path=direct', e));
      } else {
        log.info('Selected hls.js playback', 'event=playback.path.hls',
          this.callbacks.playbackLabel(token), 'reason=probe');
        this.loadWithHls(url, extras, token);
      }
    });
  }

  destroy(): void {
    // Invalidate an in-flight content-type probe before tearing down loaders.
    // Its fetch may not be abortable on every target, so the load token is the
    // final guard against restarting playback after stop/suspend.
    this.loadToken++;
    this.destroyLoaders();
    this.activeDrm = '';
  }

  private destroyLoaders(): void {
    this.msePending = false;
    // The engine owns its library instance, hls.js included.
    if (this.engine) {
      const engine = this.engine;
      const label = this.videoEl ? this.videoLabel(this.videoEl)
        : this.callbacks.playbackLabel(this.loadToken);
      const source = this.hls ? 'hls' : 'shaka';
      const startedAt = Date.now();
      log.info('Destroying MSE engine', 'event=playback.mse.destroy.started',
        label, `source=${source}`);
      this.engine = null;
      const teardown = engine.destroy();
      const completed = () => {
        log.info('MSE engine destroyed', 'event=playback.mse.destroy.completed',
          label, `source=${source}`, `elapsedMs=${Date.now() - startedAt}`);
      };
      if (teardown) {
        const pending = { promise: teardown, label };
        this.engineTeardown = pending;
        void teardown.then(() => {
          if (this.engineTeardown === pending) this.engineTeardown = null;
          completed();
        }, error => {
          // A failed teardown keeps this element blocked until it is replaced.
          log.warn('MSE engine teardown failed', 'event=playback.mse.destroy.failed',
            label, `source=${source}`, `elapsedMs=${Date.now() - startedAt}`,
            shakaErrorDetail(error));
        });
      } else {
        completed();
      }
    }
    this.hls = null;
    if (this.mpegtsPlayer) {
      this.mpegtsPlayer.destroy();
      this.mpegtsPlayer = null;
    }
  }

  // Classify a stream by the server's Content-Type — URL extensions are
  // unreliable for proxied/extension-less streams, so the response header is the
  // real signal. Headers are enough, so cancel the body. Returns '' on a
  // CORS/network failure, leaving the caller on its URL heuristic (default HLS).
  private async detectContentType(url: string, loadToken: number): Promise<string> {
    const controller = new AbortController();
    const timer = setTimeout(() => controller.abort(), CONFIG.PLAYER.MANIFEST_TIMEOUT);
    let reader: ReadableStreamDefaultReader<Uint8Array> | null = null;
    try {
      const res = await fetch(url, { signal: controller.signal });
      // An error page's type says nothing about the stream.
      if (!res.ok) {
        res.body?.cancel().catch(() => {});
        return '';
      }
      const ct = (res.headers.get('content-type') || '').toLowerCase();
      const baseType = ct.split(';')[0].trim();
      const sniffBody = baseType === 'application/octet-stream'
        || baseType === 'application/xml'
        || baseType === 'text/xml';
      if (!sniffBody) {
        res.body?.cancel().catch(() => {});
        return ct;
      }
      reader = res.body?.getReader() ?? null;
      if (!reader) return ct;
      const chunks: Uint8Array[] = [];
      let length = 0;
      while (length < 4096) {
        const { done, value } = await reader.read();
        if (done) break;
        if (!value?.length) continue;
        chunks.push(value);
        length += value.length;
      }
      const prefix = new Uint8Array(length);
      let offset = 0;
      for (const chunk of chunks) {
        prefix.set(chunk, offset);
        offset += chunk.length;
      }
      return sniffStreamContentType(ct, prefix);
    } catch (error) {
      log.warn('Content-type classification failed', 'event=playback.classify.failed',
        this.callbacks.playbackLabel(loadToken),
        error instanceof Error ? error.name : 'Error');
      return '';
    } finally {
      if (reader) void reader.cancel().catch(() => {});
      clearTimeout(timer);
    }
  }

  private loadWithHls(
    url: string,
    extras: Record<string, string> | null,
    loadToken: number,
  ): void {
    if (!this.videoEl) return;
    const Hls = win.__Hls as HlsType | undefined;
    try {
      if (!Hls?.isSupported()) {
        log.warn('hls.js unsupported; using direct playback',
            'event=playback.path.direct', this.callbacks.playbackLabel(loadToken),
            'reason=hls-unsupported');
        this.videoEl.src = url;
        this.videoEl.play().catch(() => {});
        return;
      }
      const hlsConfig: Record<string, unknown> = {
        maxBufferLength: CONFIG.PLAYER.BUFFER_LENGTH,
        enableWorker: false,
      };

      // Stable-URI loaders so a rotating-URL live window doesn't trip hls.js.
      const loaders = getLenientLoaders(Hls);
      hlsConfig.pLoader = loaders.pLoader;
      hlsConfig.fLoader = loaders.fLoader;
      if (extras?.['http-user-agent']) {
        hlsConfig.xhrSetup = (xhr: XMLHttpRequest) => {
          xhr.setRequestHeader('User-Agent', extras['http-user-agent']);
        };
      }
      this.hlsRecoveries = 0;
      const hls = new Hls(hlsConfig);
      this.hls = hls;
      this.engine = createHlsEngine(hls);
      hls.loadSource(url);
      hls.attachMedia(this.videoEl);
      // The audio/subtitle track lists aren't ready at MANIFEST_PARSED — hls.js
      // fills them and fires their *_TRACKS_UPDATED events separately, so apply
      // the saved picks there.
      hls.on(Hls.Events.AUDIO_TRACKS_UPDATED, this.callbacks.onAudioTracksUpdated);
      hls.on(Hls.Events.SUBTITLE_TRACKS_UPDATED, this.callbacks.onSubtitleTracksUpdated);
      hls.on(Hls.Events.MANIFEST_PARSED, () => {
        log.info('hls.js manifest parsed; starting playback',
          'event=playback.manifest.parsed', this.callbacks.playbackLabel(loadToken),
          'path=hls');
        this.videoEl?.play().catch(e => log.warn('hls play() rejected:', e));
      });
      // A good fragment played: the stream recovered, so refill the retry budget.
      hls.on(Hls.Events.FRAG_BUFFERED, () => { this.hlsRecoveries = 0; });
      // Bounded recovery: retry transient network/media errors (and rotating-URL
      // re-fetches) a few times, but give up on a genuinely dead stream so it
      // zaps to the next channel instead of retrying forever.
      hls.on(Hls.Events.ERROR, (_event, data) => {
        if (loadToken !== this.loadToken) return;
        log.warn('hls.js error', 'event=playback.hls.error',
          this.callbacks.playbackLabel(loadToken),
          { type: data.type, details: data.details, fatal: data.fatal });
        if (!data.fatal) return;
        if (this.hlsRecoveries >= CONFIG.PLAYER.HLS_MAX_RECOVERIES) {
          this.callbacks.onError();
          return;
        }
        this.hlsRecoveries++;
        const n = `${this.hlsRecoveries}/${CONFIG.PLAYER.HLS_MAX_RECOVERIES}`;
        if (data.type === Hls.ErrorTypes.NETWORK_ERROR) {
          log.info('Restarting hls.js after a fatal network error',
            'event=playback.hls.recover.network',
            this.callbacks.playbackLabel(loadToken), n);
          this.hls?.startLoad();
        } else if (data.type === Hls.ErrorTypes.MEDIA_ERROR) {
          log.info('Recovering hls.js after a fatal media error',
            'event=playback.hls.recover.media',
            this.callbacks.playbackLabel(loadToken), n);
          this.hls?.recoverMediaError();
        } else {
          this.callbacks.onError();
        }
      });
    } catch (error) {
      log.warn('hls.js initialization failed; using direct playback',
        'event=playback.hls.init.failed', this.callbacks.playbackLabel(loadToken), error);
      this.videoEl.src = url;
      this.videoEl.play().catch(() => {});
    }
  }

  private loadWithShaka(
    url: string,
    loadToken: number,
    drm: ShakaDrmConfig | null = null,
  ): void {
    if (!this.videoEl) return;
    this.msePending = true;
    const label = this.callbacks.playbackLabel(loadToken);
    const startedAt = Date.now();
    log.info('Initializing Shaka', 'event=playback.dash.init.started',
      label, `drm=${drm?.type || 'none'}`);
    void loadShaka().then(loaded => {
      if (loadToken !== this.loadToken || !this.videoEl) return;
      const shaka = loaded as ShakaNamespace;
      const videoEl = this.videoEl;
      const player = new shaka.Player();
      const engine = createShakaEngine(player);
      this.engine = engine;
      this.msePending = false;
      const config: Record<string, unknown> = {
        streaming: { bufferingGoal: CONFIG.PLAYER.BUFFER_LENGTH },
      };
      if (drm) {
        const keySystem = drm.type === 'clearkey' ? 'org.w3.clearkey' : 'com.widevine.alpha';
        config.drm = {
          preferredKeySystems: [keySystem],
          servers: drm.licenseUrl
            ? { [keySystem]: drm.licenseUrl }
            : {},
          ...(drm.type === 'clearkey' && Object.keys(drm.clearKeys).length
            ? { clearKeys: drm.clearKeys } : {}),
        };
        const licenseType =
          shaka.net?.NetworkingEngine?.RequestType?.LICENSE;
        const networking = player.getNetworkingEngine();
        if (Object.keys(drm.headers).length && (licenseType === undefined || !networking)) {
          throw new Error('Shaka license request filters are unavailable');
        }
        if (licenseType !== undefined && networking && Object.keys(drm.headers).length) {
          networking.registerRequestFilter((type, request) => {
            if (type !== licenseType) return;
            for (const name in drm.headers) {
              request.headers[name] = drm.headers[name];
            }
          });
        }
        if (drm.unsupportedOptions.length) {
          log.warn('Ignoring unsupported Shaka DRM options',
            'event=playback.dash.drm.options.unsupported',
            this.callbacks.playbackLabel(loadToken),
            `options=${drm.unsupportedOptions.join(',')}`);
        }
      }
      if (!player.configure(config)) {
        log.warn('Shaka rejected configuration', 'event=playback.dash.drm.failed',
          this.callbacks.playbackLabel(loadToken));
        throw new Error('Shaka configuration rejected');
      }
      const notifyAudioTracks = (event: Event) => {
        if (loadToken === this.loadToken && this.engine === engine) {
          const info = engine.streamInfo();
          log.info('Shaka variant changed', 'event=playback.dash.variant.changed',
            label, `reason=${event.type}`,
            `width=${videoEl.videoWidth} height=${videoEl.videoHeight}`,
            `videoCodec=${info?.videoCodec || 'unknown'}`,
            `audioCodec=${info?.audioCodec || 'unknown'}`,
            `videoRange=${info?.videoRange || 'unknown'}`,
            `frameRate=${info?.frameRate || 0}`,
            `audioChannels=${info?.audioChannels || 'unknown'}`,
            `audioAtmos=${info?.audioAtmos === true}`,
            this.callbacks.mediaState(videoEl));
          this.callbacks.onAudioTracksUpdated();
        }
      };
      player.addEventListener('adaptation', notifyAudioTracks);
      player.addEventListener('variantchanged', notifyAudioTracks);
      const notifyTextTracks = () => {
        if (loadToken === this.loadToken && this.engine === engine) {
          this.callbacks.onSubtitleTracksUpdated();
        }
      };
      player.addEventListener('textchanged', notifyTextTracks);
      player.addEventListener('texttrackvisibility', notifyTextTracks);

      let reportedCriticalError = false;
      const reportCriticalError = (error: unknown) => {
        if (reportedCriticalError || loadToken !== this.loadToken) return;
        reportedCriticalError = true;
        log.warn('Shaka critical error', 'event=playback.dash.error',
          this.callbacks.playbackLabel(loadToken), shakaErrorDetail(error));
        if (isPermanentShakaLicenseError(error, shaka)) {
          this.callbacks.onError('unsupported');
        } else {
          this.callbacks.onError();
        }
      };
      player.addEventListener('error', event => {
        const error = (event as CustomEvent<ShakaError>).detail;
        log.warn('Shaka error', 'event=playback.dash.error',
          this.callbacks.playbackLabel(loadToken), shakaErrorDetail(error));
        if (error?.severity === shaka.util.Error.Severity.CRITICAL) {
          reportCriticalError(error);
        }
      });

      void player.attach(videoEl).then(() => {
        if (loadToken !== this.loadToken || this.engine !== engine) return;
        log.info('Shaka attached; loading stream', 'event=playback.dash.load.started',
          label, `elapsedMs=${Date.now() - startedAt}`);
        return player.load(url);
      }).then(() => {
        if (loadToken !== this.loadToken || this.engine !== engine) return;
        const keySystem = player.getDrmInfo?.()?.keySystem;
        this.activeDrm = drm?.type === 'clearkey' || (!drm && keySystem === 'org.w3.clearkey')
          ? 'ClearKey'
          : drm?.type === 'widevine' || keySystem === 'com.widevine.alpha' ? 'Widevine' : '';
        log.info('Shaka stream loaded', 'event=playback.dash.load.completed',
          label, `elapsedMs=${Date.now() - startedAt}`,
          `keySystem=${keySystem || 'none'}`, `mediaKeys=${Boolean(videoEl.mediaKeys)}`,
          this.callbacks.mediaState(videoEl));
        if (this.activeDrm) {
          log.info('Shaka DRM ready', 'event=playback.dash.drm.ready',
            `drm=${this.activeDrm}`,
            this.callbacks.playbackLabel(loadToken));
        }
        this.callbacks.onAudioTracksUpdated();
        this.callbacks.onSubtitleTracksUpdated();
        videoEl.play().catch(error => log.warn('Shaka play() rejected',
          'event=playback.play.rejected',
          this.callbacks.playbackLabel(loadToken), 'path=dash', shakaErrorDetail(error)));
      }).catch(error => {
        if (loadToken !== this.loadToken || this.engine !== engine) return;
        this.destroyLoaders();
        reportCriticalError(error);
      });
    }).catch(error => {
      if (loadToken !== this.loadToken) return;
      this.msePending = false;
      this.destroyLoaders();
      log.warn('Shaka initialization failed',
        'event=playback.dash.init.failed', this.callbacks.playbackLabel(loadToken), shakaErrorDetail(error));
      this.callbacks.onError();
    });
  }

  private loadWithMpegts(url: string, isFlv: boolean, loadToken: number): void {
    if (!this.videoEl) return;
    const mpegts = win.__mpegts as MpegtsType | undefined;
    try {
      if (!mpegts?.isSupported()) {
      log.warn('mpegts.js unsupported; using direct playback',
        'event=playback.path.direct', this.callbacks.playbackLabel(loadToken),
        'reason=mpegts-unsupported');
      this.videoEl.src = url;
        this.videoEl.play().catch(() => {});
        return;
      }
      const player = mpegts.createPlayer({
        type: isFlv ? 'flv' : 'mpegts',
        isLive: true,
        url,
      });
      this.mpegtsPlayer = player;
      player.attachMediaElement(this.videoEl);
      player.load();
      player.play();
      player.on(mpegts.Events.ERROR, () => {
        if (loadToken !== this.loadToken) return;
        log.error('mpegts.js playback error', 'event=playback.mpegts.error',
          this.callbacks.playbackLabel(loadToken));
        this.callbacks.onError();
      });
    } catch (error) {
      log.warn('mpegts.js initialization failed; using direct playback',
        'event=playback.mpegts.init.failed', this.callbacks.playbackLabel(loadToken), error);
      this.videoEl.src = url;
      this.videoEl.play().catch(() => {});
    }
  }}
