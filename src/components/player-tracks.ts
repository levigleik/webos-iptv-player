import type {
  Action,
  AudioOption,
  AudioPref,
  AudioTrackOption,
  Channel,
  SidecarSubtitle,
  SubtitleOption,
  SubtitlePref,
  SubtitleTrackOption,
  VodPlayback,
} from '../types';
import { StorageService } from '../services/storage-service';
import { VodSubtitles } from '../services/vod-subtitles';
import { AssSubtitles, isAssSidecar } from '../services/ass-subtitles';
import { getCachedSubtitle, setCachedSubtitle } from '../services/idb-cache';
import {
  audioLabel,
  chooseAudioIndex,
  isPrefMatch,
  nativeAudioOptions,
} from '../utils/audio-tracks';
import {
  chooseSubtitleIndex,
  clampSubtitleOffset,
  formatSubtitleOffset,
  isSubtitlePrefMatch,
  nativeSubtitleOptions,
  shiftForeignTrack,
  subtitleLabel,
} from '../utils/subtitle-tracks';
import { legacyPlaybackPreferenceKey, playbackPreferenceKey } from '../utils/channel';
import { createLogger } from '../utils/logger';
import { $ } from '../utils/dom';
import { t } from '../i18n';
import { showToast } from './toast';
import { subtitleSearchService } from '../services/subtitle-search/subtitle-search-service';
import { subtitleSearchTitle } from '../services/subtitle-search/search-title';
import { SubtitleSearchOverlay } from './subtitle-search-overlay';
import { SubtitleOffsetOverlay } from './subtitle-offset-overlay';
import type {
  OnlineSubtitleResult,
  SubtitleQuery,
} from '../services/subtitle-search/types';
import type { PlayerPipeline } from './player-pipeline';

const log = createLogger('Player');

// Base for the synthetic picker indices of ASS/SSA sidecars, which can't surface
// as native <track>s (assjs draws them). Kept high so it never collides with a
// real textTracks index or the -1 Off / -2 CC sentinels; the i-th ASS sidecar is
// ASS_SUBTITLE_BASE + i.
export const ASS_SUBTITLE_BASE = 1000;
export const VOD_SUBTITLE_BASE = 2000;

interface PlayerTracksOptions {
  getVideoElement: () => HTMLVideoElement | null;
  getChannel: () => Channel | null;
  getVod: () => VodPlayback | null;
  playbackLabel: () => string;
  // The pick changed without a user action, e.g. a reset to Off.
  onChanged?: () => void;
}

export class PlayerTracks {
  private subtitleOffsetS = 0; // per-stream subtitle timing offset (seconds; + = later)
  private offsetOverlay: SubtitleOffsetOverlay | null = null;
  private subsOverlay: SubtitleSearchOverlay | null = null; // online subtitle search overlay
  private vodSubs = new VodSubtitles(); // sidecar SRT/WebVTT tracks for VOD (Xtream)
  private assSubs = new AssSubtitles(); // sidecar ASS/SSA subtitles for VOD, drawn by assjs
  private vodTextSidecars: SidecarSubtitle[] = []; // SRT/WebVTT sidecars of the current VOD item
  private vodAssSidecars: SidecarSubtitle[] = []; // the ASS/SSA sidecars of the current VOD item
  private activeAssIndex = -1; // index into vodAssSidecars currently shown (-1 = none)

  constructor(
    private pipeline: PlayerPipeline,
    private options: PlayerTracksOptions,
  ) {}

  resetForLoad(): void {
    this.clearVodSubtitles();
  }

  attachVod(vod: VodPlayback): void {
    const video = this.options.getVideoElement();
    if (!video) return;
    // Split sidecars: SRT/WebVTT use a reusable application TextTrack; ASS/SSA
    // are drawn by assjs. Both attach after loadStream resets the video.
    this.activeAssIndex = -1;
    this.vodTextSidecars = vod.subtitles.filter((s) => !isAssSidecar(s.url));
    this.vodAssSidecars = vod.subtitles.filter((s) => isAssSidecar(s.url));
    this.vodSubs.attach(video, this.vodTextSidecars);
    this.assSubs.attach(video, video.parentElement ?? document.body, this.vodAssSidecars);
    void this.restoreOnlineSubtitle(vod);
  }

  stop(): void {
    this.clearVodSubtitles();
  }

  private clearVodSubtitles(): void {
    this.vodSubs.clear();
    this.assSubs.destroy();
    this.vodTextSidecars = [];
    this.vodAssSidecars = [];
    this.activeAssIndex = -1;
  }

  handleAction(action: Action): boolean {
    if (!this.subsOverlay?.visible) return false;
    this.subsOverlay.handleAction(action);
    return true;
  }

  isSubtitleSearchOpen(): boolean {
    return !!this.subsOverlay?.visible;
  }

  // Whether one of the app's own subtitle renderers created this track.
  ownsTextTrack(track: TextTrack): boolean {
    return this.vodSubs.owns(track);
  }

  // In-container text tracks, without the app's own renderer tracks.
  nativeTextTrackCount(list: TextTrackList | undefined): number {
    let count = 0;
    for (let i = 0; list && i < list.length; i++) if (!this.ownsTextTrack(list[i])) count++;
    return count;
  }

  /** Dismiss the online subtitle-search overlay if it is open. Called on every
   *  view transition (App.showView) so it never lingers over another view or
   *  reappears when its player view is shown again. */
  closeSubtitleSearch(): void {
    this.subsOverlay?.close();
  }

  private ensureOffsetOverlay(): SubtitleOffsetOverlay | null {
    if (this.offsetOverlay) return this.offsetOverlay;
    const container = $('#subtitle-offset');
    if (!container) return null;
    this.offsetOverlay = new SubtitleOffsetOverlay(container, (s) => this.setSubtitleOffset(s));
    return this.offsetOverlay;
  }

  /** Open the subtitle-sync adjuster, seeded with the current offset. */
  openSubtitleOffset(): void {
    const overlay = this.ensureOffsetOverlay();
    if (overlay) overlay.open(this.subtitleOffsetS);
  }

  /** Dismiss the subtitle-sync adjuster (called on every view transition). */
  closeSubtitleOffset(): void {
    this.offsetOverlay?.close();
  }

  // Whether an offset-capable subtitle is currently active (a subtitle is on and it's a
  // path whose cues we can shift — not the native-compositor CC).
  private subtitleOffsetAvailable(): boolean {
    if (this.pipeline.isMseActive()) return this.pipeline.mseSubtitleOptions().some(o => o.active);
    if (this.options.getVod()) {
      if (this.vodSubs.activeIndex >= 0) return true;
      if (this.activeAssIndex >= 0) return true;
      const list = this.options.getVideoElement()?.textTracks;
      if (list) for (let i = 0; i < list.length; i++) {
        const track = list[i];
        if ((track.kind === 'subtitles' || track.kind === 'captions')
            && track.mode === 'showing') return true;
      }
      return false;
    }
    return false;
  }

  /** State for the menu's "Subtitle Sync" row. */
  subtitleOffsetState(): { available: boolean; label: string } {
    return {
      available: this.subtitleOffsetAvailable(),
      label: formatSubtitleOffset(this.subtitleOffsetS),
    };
  }

  /** Set the subtitle offset (clamped), persist it per stream, and apply it live. */
  setSubtitleOffset(seconds: number): void {
    this.subtitleOffsetS = clampSubtitleOffset(seconds);
    const key = this.preferenceKey();
    if (key) StorageService.setSubtitleOffset(key, this.subtitleOffsetS);
    this.applySubtitleOffset();
    log.debug('subtitle offset', formatSubtitleOffset(this.subtitleOffsetS),
      key ? '(persisted)' : '(not persisted)');
  }

  // Push the current offset to every engine. Owned tracks are shifted by their engine;
  // foreign native tracks (in-container VOD, hls.js preview) go through the idempotent
  // shifter. Safe to call anytime — inactive engines no-op.
  private applySubtitleOffset(): void {
    const seconds = this.subtitleOffsetS;
    this.vodSubs.setOffset(seconds);
    this.assSubs.setOffset(seconds);
    const list = this.options.getVideoElement()?.textTracks;
    if (list) for (let i = 0; i < list.length; i++) {
      const track = list[i];
      if (track.kind !== 'subtitles' && track.kind !== 'captions') continue;
      if (this.ownsTextTrack(track)) continue; // an engine already shifted these
      shiftForeignTrack(track, seconds);
    }
  }

  // Load the saved offset for the current stream and apply it (called on tune-in).
  private loadSubtitleOffset(): void {
    this.subtitleOffsetS = StorageService.getSubtitleOffset(
      this.preferenceKey(),
      this.legacyPreferenceKey(),
    );
    this.applySubtitleOffset();
  }

  private ensureSubsOverlay(): SubtitleSearchOverlay | null {
    if (this.subsOverlay) return this.subsOverlay;
    const container = $('#subtitle-search');
    if (!container) return null;
    this.subsOverlay = new SubtitleSearchOverlay(
      container,
      (result) => void this.applyOnlineSubtitle(result),
      () => { /* closed */ },
      (query) => void this.runSubtitleSearch(query),
    );
    return this.subsOverlay;
  }

  private buildSubtitleQuery(vod: VodPlayback): SubtitleQuery {
    const meta = vod.searchMeta ?? {};
    const name = subtitleSearchTitle(vod.title, vod.kind);
    return {
      type: vod.kind === 'episode' ? 'episode' : 'movie',
      title: name.title,
      imdbId: meta.imdbId,
      tmdbId: meta.tmdbId,
      year: meta.year || name.year || undefined,
      season: meta.season,
      episode: meta.episode,
    };
  }

  subtitleSearchAvailable(): boolean {
    return !!this.options.getVod() && subtitleSearchService.isAvailable();
  }

  async openSubtitleSearch(): Promise<void> {
    const overlay = this.ensureSubsOverlay();
    const vod = this.options.getVod();
    if (!overlay || !vod) return;
    // Prefill the box with the title the search runs on, its copy tags gone.
    overlay.setQuery(subtitleSearchTitle(vod.title, vod.kind).title);
    await this.runSubtitleSearch(null);
  }

  /** Run an online subtitle search and feed the overlay. `query === null` uses the
   *  structured keys (imdb/tmdb/title); a string is a manual free-form title that
   *  overrides them via `manualQuery`. Errors/empties stay on screen (no
   *  auto-close) so the persistent search box can be edited and retried. */
  private async runSubtitleSearch(query: string | null): Promise<void> {
    const overlay = this.ensureSubsOverlay();
    const vod = this.options.getVod();
    if (!overlay || !vod) return;
    if (query != null) overlay.setQuery(query);
    overlay.showStatus(t('subtitle.searching'));
    try {
      const base = this.buildSubtitleQuery(vod);
      const search = query != null ? { ...base, manualQuery: query } : base;
      const results = await subtitleSearchService.search(search);
      if (this.options.getVod() !== vod) return;
      if (!results.length) {
        overlay.showStatus(t('subtitle.noneFound'));
        return;
      }
      overlay.open(results, subtitleSearchService.preferredLanguage());
    } catch (e) {
      log.warn('subtitle search failed:', e);
      overlay.showStatus(t('subtitle.searchFailed'));
    }
  }

  private async applyOnlineSubtitle(result: OnlineSubtitleResult): Promise<void> {
    const overlay = this.subsOverlay;
    const vod = this.options.getVod();
    if (!vod) return;
    overlay?.showStatus(t('subtitle.downloading'));
    try {
      const download = await subtitleSearchService.download(result);
      if (this.options.getVod() !== vod) return; // the user switched items mid-download — don't apply/persist to the wrong VOD
      const cacheKey = `${result.providerId}:${result.id}`;
      void setCachedSubtitle(cacheKey, download.text);
      StorageService.setPickedOnlineSub(vod.accountId, vod.kind, vod.itemId, {
        providerId: result.providerId,
        id: result.id,
        name: result.releaseName || result.language,
        lang: result.language,
        format: download.format,
      });
      const subtitle = {
        id: cacheKey,
        name: result.releaseName || result.language,
        lang: result.language,
        url: '',
        text: download.text,
      };
      if (download.format === 'ass' || download.format === 'ssa') {
        this.vodAssSidecars.push(subtitle);
        this.applySubtitleChoice(ASS_SUBTITLE_BASE + this.vodAssSidecars.length - 1);
      } else {
        const video = this.options.getVideoElement();
        if (video) {
          this.vodTextSidecars.push(subtitle);
          const sidecarIndex = this.vodSubs.addOnline(video, subtitle);
          this.applySubtitleChoice(VOD_SUBTITLE_BASE + sidecarIndex);
        }
      }
      this.rememberSubtitle({
        off: false,
        name: result.releaseName || result.language,
        lang: result.language,
      });
      overlay?.close();
      showToast(t('player.subtitlesTrack', {
        name: result.releaseName || result.language,
      }));
    } catch (e) {
      log.warn('online subtitle download failed:', e);
      overlay?.showStatus(t('subtitle.downloadFailed'), true);
    }
  }

  private async restoreOnlineSubtitle(vod: VodPlayback): Promise<void> {
    const pick = StorageService.getPickedOnlineSub(vod.accountId, vod.kind, vod.itemId);
    if (!pick || this.options.getVod() !== vod) return;
    const cacheKey = `${pick.providerId}:${pick.id}`;
    let text = await getCachedSubtitle(cacheKey);
    if (this.options.getVod() !== vod) return;
    if (text == null) {
      try {
        const download = await subtitleSearchService.download({
          providerId: pick.providerId,
          id: pick.id,
          language: pick.lang,
          releaseName: pick.name,
          fileName: pick.name,
          format: pick.format,
          hearingImpaired: false,
          downloads: 0,
        });
        if (this.options.getVod() !== vod) return;
        text = download.text;
        void setCachedSubtitle(cacheKey, text);
      } catch (e) {
        log.warn('restore online subtitle failed:', e);
        return;
      }
    }
    const subtitle = {
      id: cacheKey,
      name: pick.name,
      lang: pick.lang,
      url: '',
      text,
    };
    if (pick.format === 'ass' || pick.format === 'ssa') {
      this.vodAssSidecars.push(subtitle);
    } else {
      const video = this.options.getVideoElement();
      if (video) {
        this.vodTextSidecars.push(subtitle);
        this.vodSubs.addOnline(video, subtitle);
      }
    }
    this.applyNativeSubtitleSelection();
  }

  // Normalized audio renditions of the active stream: the MSE engine's list,
  // or the element's own audioTracks for a direct VOD file.
  private audioOptions(): AudioOption[] {
    if (this.pipeline.isMseActive()) return this.pipeline.mseAudioOptions();
    const list = this.options.getVideoElement()?.audioTracks;
    return list ? nativeAudioOptions(list) : [];
  }

  /** Audio tracks for the picker. Labels prefer name, then language, then a position. */
  getAudioTracks(): AudioTrackOption[] {
    return this.audioOptions().map(option => ({
      index: option.index,
      label: audioLabel(option),
      active: option.active,
      available: true,
    }));
  }

  /** Switch the active audio track and remember it for this channel. */
  selectAudioTrack(index: number): void {
    const option = this.audioOptions().find(item => item.index === index);
    if (!option) return;
    if (this.pipeline.isMseActive()) {
      if (!this.pipeline.setMseAudioTrack(index)) return;
    } else {
      const list = this.options.getVideoElement()?.audioTracks;
      if (!list || index < 0 || index >= list.length) return;
      for (let i = 0; i < list.length; i++) list[i].enabled = (i === index);
    }
    this.rememberAudio(option);
    showToast(t('player.switchingAudio', { name: audioLabel(option) }));
  }

  private rememberAudio(option: AudioOption): void {
    const key = this.preferenceKey();
    if (key) StorageService.setAudioPref(key, { name: option.name, lang: option.lang });
    log.info('audio: user picked', option.index, audioLabel(option),
      key ? '— saved to storage' : '(no channel key, not saved)');
  }

  // Report the storage read and the resolved track on every tune-in — even when
  // no switch is needed (the chosen track is already active) — so the default
  // pick and the pref lookup are both visible in the log.
  private logAudioChoice(
    path: string,
    options: AudioOption[],
    pref: AudioPref | null,
    index: number,
  ): void {
    const option = options.find(item => item.index === index);
    const label = option
      ? audioLabel(option)
      : t('player.audioFallback', { number: index + 1 });
    log.info(`audio: ${path} | tracks:`, options.length,
      '| storage pref:', pref ? (pref.name || pref.lang || '(unnamed)') : 'none',
      '| using:', index, label,
      isPrefMatch(option, pref) ? '(saved pref)' : '(stream default)');
  }

  // Re-apply the remembered choice on tune-in; with no saved pick the stream
  // default stands. hls.js drives its own rendition, so the two paths are split.
  applyHlsAudioSelection(): void {
    if (!this.pipeline.isMseActive()) return;
    const options = this.audioOptions();
    if (options.length < 2) return;
    const pref = StorageService.getAudioPref(
      this.preferenceKey(),
      this.legacyPreferenceKey(),
    );
    const index = chooseAudioIndex(options, pref);
    this.logAudioChoice('mse', options, pref, index);
    if (index >= 0) this.pipeline.setMseAudioTrack(index);
  }

  applyNativeAudioSelection(): void {
    if (this.pipeline.isMseActive()) return; // the engine owns the rendition; videoEl exposes only the active one
    const list = this.options.getVideoElement()?.audioTracks;
    if (!list || list.length < 2) return;
    const options = this.audioOptions();
    const pref = StorageService.getAudioPref(
      this.preferenceKey(),
      this.legacyPreferenceKey(),
    );
    const index = chooseAudioIndex(options, pref);
    this.logAudioChoice('native', options, pref, index);
    if (index < 0 || list[index].enabled) return; // already active — don't disturb playback
    for (let i = 0; i < list.length; i++) list[i].enabled = (i === index);
  }

  // Normalized subtitle renditions of the active stream: the MSE engine's list,
  // or a direct VOD file's own tracks and sidecars.
  private subtitleOptions(): SubtitleOption[] {
    if (this.pipeline.isMseActive()) return this.pipeline.mseSubtitleOptions();
    // VOD: keep in-container tracks native. Sidecars are synthetic picker
    // options because their reusable addTextTrack renderer must stay hidden.
    if (this.options.getVod()) {
      const list = this.options.getVideoElement()?.textTracks;
      const native = list
        ? nativeSubtitleOptions(list)
          .filter(option => !this.ownsTextTrack(list[option.index]))
        : [];
      const sidecars = this.vodTextSidecars.map((sidecar, index) => ({
        index: VOD_SUBTITLE_BASE + index,
        name: sidecar.name || sidecar.lang || t('player.subtitles'),
        lang: sidecar.lang,
        isDefault: false,
        isForced: false,
        active: this.vodSubs.activeIndex === index,
      }));
      const ass = this.vodAssSidecars.map((sidecar, index) => ({
        index: ASS_SUBTITLE_BASE + index,
        name: sidecar.name,
        lang: sidecar.lang,
        isDefault: false,
        isForced: false,
        active: this.activeAssIndex === index,
      }));
      return native.concat(sidecars, ass);
    }
    return [];
  }

  /** Subtitle tracks for the picker (the menu prepends its own "Off" row). */
  getSubtitleTracks(): SubtitleTrackOption[] {
    return this.subtitleOptions().map(option => ({
      index: option.index,
      label: subtitleLabel(option),
      active: option.active,
      available: true,
    }));
  }

  /** Switch the active subtitle (index -1 = off) and remember it for this channel. */
  selectSubtitleTrack(index: number): void {
    if (index === -1) {
      this.applySubtitleChoice(-1);
      this.rememberSubtitle({ off: true, name: '', lang: '' });
      showToast(t('player.subtitlesOff'));
      return;
    }
    const option = this.subtitleOptions().find(item => item.index === index);
    if (!option) return;
    this.applySubtitleChoice(index);
    this.rememberSubtitle({ off: false, name: option.name, lang: option.lang });
    showToast(t('player.subtitlesTrack', { name: subtitleLabel(option) }));
  }

  // Route a subtitle pick to the active engine (index -1 = off).
  private applySubtitleChoice(index: number): void {
    this.applySubtitleChoiceRaw(index);
    this.applySubtitleOffset();
  }

  private applySubtitleChoiceRaw(index: number): void {
    if (this.pipeline.isMseActive()) {
      this.pipeline.setMseSubtitleTrack(index);
      return;
    }
    // VOD has three mutually exclusive paths: reusable SRT/WebVTT TextTrack,
    // ASS overlay, or native in-container track.
    if (this.options.getVod()) {
      const list = this.options.getVideoElement()?.textTracks;
      if (index >= VOD_SUBTITLE_BASE) {
        if (list) for (let i = 0; i < list.length; i++) {
          const track = list[i];
          if (track.kind === 'subtitles' || track.kind === 'captions') {
            track.mode = 'disabled';
          }
        }
        this.activeAssIndex = -1;
        this.assSubs.hide();
        void this.vodSubs.show(index - VOD_SUBTITLE_BASE);
        return;
      }
      if (index >= ASS_SUBTITLE_BASE) {
        this.vodSubs.hide();
        if (list) for (let i = 0; i < list.length; i++) {
          const track = list[i];
          if (track.kind === 'subtitles' || track.kind === 'captions') {
            track.mode = 'disabled';
          }
        }
        const sidecar = this.vodAssSidecars[index - ASS_SUBTITLE_BASE];
        this.activeAssIndex = sidecar ? index - ASS_SUBTITLE_BASE : -1;
        if (sidecar) void this.assSubs.show(index - ASS_SUBTITLE_BASE);
        return;
      }
      this.vodSubs.hide();
      this.activeAssIndex = -1;
      this.assSubs.hide();
      if (!list) return;
      for (let i = 0; i < list.length; i++) {
        const track = list[i];
        if (track.kind !== 'subtitles' && track.kind !== 'captions') continue;
        track.mode = i === index ? 'showing' : 'disabled';
      }
      return;
    }
  }

  private rememberSubtitle(pref: SubtitlePref): void {
    const key = this.preferenceKey();
    if (key) StorageService.setSubtitlePref(key, pref);
    log.info('subtitle: user picked',
      pref.off ? 'Off' : (pref.name || pref.lang || '(unnamed)'),
      key ? '— saved to storage' : '(no channel key, not saved)');
  }

  private logSubtitleChoice(
    path: string,
    options: SubtitleOption[],
    pref: SubtitlePref | null,
    index: number,
  ): void {
    const option = options.find(item => item.index === index);
    const label = index < 0
      ? t('common.off')
      : option
        ? subtitleLabel(option)
        : t('player.subtitleFallback', { number: index + 1 });
    const source = pref?.off
      ? '(off pref)'
      : isSubtitlePrefMatch(option, pref)
        ? '(saved pref)'
        : '(stream default)';
    log.info(`subtitle: ${path} | tracks:`, options.length,
      '| storage pref:',
      pref ? (pref.off ? 'off' : (pref.name || pref.lang || '(unnamed)')) : 'none',
      '| using:', index, label, source);
  }

  // Re-apply the remembered choice on tune-in. With no saved pick subtitles stay
  // off unless the stream marks one forced.
  applyHlsSubtitleSelection(): void {
    if (!this.pipeline.isMseActive()) return;
    const options = this.subtitleOptions();
    if (!options.length) return;
    const pref = StorageService.getSubtitlePref(
      this.preferenceKey(),
      this.legacyPreferenceKey(),
    );
    const index = chooseSubtitleIndex(options, pref);
    this.logSubtitleChoice('mse', options, pref, index);
    this.pipeline.setMseSubtitleTrack(index);
    this.loadSubtitleOffset();
  }

  // Re-apply a remembered subtitle choice for a direct VOD file once its tracks
  // exist (fires on loadedmetadata and on an addtrack event).
  applyNativeSubtitleSelection(): void {
    if (this.pipeline.isMseActive() || !this.options.getVod()) return;
    const pref = StorageService.getSubtitlePref(
      this.preferenceKey(),
      this.legacyPreferenceKey(),
    );
    // addTextTrack fires addtrack while the reusable sidecar renderer is being
    // created. Its selection is already authoritative; reapplying here can
    // mistake that internal track for an in-container option on older engines.
    if (this.vodSubs.activeIndex >= 0) return;
    const options = this.subtitleOptions();
    if (!options.length) return;
    const index = chooseSubtitleIndex(options, pref);
    this.logSubtitleChoice('vod-native', options, pref, index);
    this.applySubtitleChoice(index);
    this.loadSubtitleOffset();
  }

  private preferenceKey(): string {
    return playbackPreferenceKey(this.options.getChannel(), this.options.getVod());
  }

  private legacyPreferenceKey(): string {
    return legacyPlaybackPreferenceKey(this.options.getChannel(), this.options.getVod());
  }
}
