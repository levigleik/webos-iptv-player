import { loadCatalogRating } from '../services/catalog-ratings';
import { catalogRatingBadge } from './catalog-rating-badge';
import type { Action, PlaylistEntry, VodCategory, VodItem, VodInfo, ResumeEntry, ResumeKind, WatchlistEntry, VodQueueItem } from '../types';
import { Focus } from '../navigation/focus-scope';
import { InputMode } from '../navigation/input-mode';
import { html, raw, Safe } from '../utils/dom';
import { morph } from '../utils/morph';
import { StorageService } from '../services/storage-service';
import {
  loadVodCategories, loadVodStreams, loadVodInfo, loadMovieNamesakes, loadRelatedMovies,
} from '../services/xtream-catalog';
import { Tmdb, type TmdbCastMember } from '../services/tmdb';
import { firstLetter } from '../utils/avatar';
import { lostAccents, repairGenres } from '../utils/lost-accents';
import { relatedTitleKey } from '../utils/related-titles';
import { CONFIG } from '../config';
import { isVodConcealed, ParentalControlService } from '../services/parental-control';
import { hiddenAsArabic } from '../utils/arabic-script';
import {
  alternativeVersions,
  collapseMovieVersions,
  latestMovieVersions,
  movieVersionName,
  movieVersions,
  type MovieVersion,
  type VersionLabel,
} from '../utils/movie-versions';
import { vodMayStutter } from '../services/mp4-check';
import { xtreamVodUrl } from '../utils/xtream-url';
import { CatalogView, type CollectionKind, type CollectionEntry } from './catalog-view';
import { CastOverlay } from './cast-overlay';
import { CHECK_ICON, CHEVRON_RIGHT_ICON, HIDE_ICON, PLAY_ICON, REMOVE_ICON, SHOW_ICON, WARNING_ICON, watchlistIcon } from './icons';
import { showToast } from './toast';
import { t, tp } from '../i18n';
import { createLogger } from '../utils/logger';

const log = createLogger('Movies');
// Enough skeleton posters to fill the "More like this" rail while it loads.
const RELATED_PLACEHOLDER_TILES = 8;
const VERSION_PLACEHOLDER_WIDTHS = [116, 152, 132];
const PREVIEW_CAST_AVATARS = 5;
const PREVIEW_CAST_NAMES = 2;

// The Movies section: browse (Continue rail + per-category rails + an "all
// categories" drill-in) → per-category poster grid → a detail screen with
// Play / Resume. The browse/grid/nav machinery lives in CatalogView.
export class Movies extends CatalogView<VodCategory, VodItem> {
  protected get kicker(): string { return t('common.movies'); }
  protected readonly resumeKind: ResumeKind = 'vod';
  protected readonly parentalKind = 'vod' as const;
  protected scopeName(): string { return 'movies'; }
  protected get emptyMessage(): string { return t('catalog.noMovies'); }
  protected get gridEmptyMessage(): string { return t('catalog.noMoviesCategory'); }
  protected itemCount(count: number): string { return tp('catalog.movieCount', count); }

  private currentVod: VodItem | null = null;
  private currentInfo: VodInfo | null = null;
  private openedFromWatchlist = false;
  private detailController: AbortController | null = null;
  private versions: MovieVersion[] = [];
  // Every listed copy of a movie, by the copy that stands for it.
  private readonly copies = new Map<string, string[]>();
  private versionsController: AbortController | null = null;
  // Copies of the movie on screen that the TV plays with stuttering video,
  // by stream id: null when the check could not tell, missing until it ends.
  private stutters: Record<string, boolean | null> = {};
  // The versions row is still loading, so whether the movie has one copy is unknown.
  private versionsPending = false;
  // Marks set on the detail before its Versions row loaded, for the copies it brings.
  private pendingMarks: Partial<Record<'watched' | 'hidden', boolean>> = {};
  private stutterToken = 0;
  // The viewer chose a copy, or one was already chosen for them.
  private versionSettled = false;
  // A copy started playing: no further copy is read from the provider while it streams.
  private copyChecksHalted = false;
  // "More like this": one list per movie, kept while its versions switch.
  private related: VodItem[] = [];
  private relatedFor: string | null = null;
  private relatedLoading = false;
  private relatedController: AbortController | null = null;
  // TMDB cast with photos: one list per movie, kept while its versions switch.
  private cast: TmdbCastMember[] = [];
  private castFor: string | null = null;
  private castLoading = false;
  private castController: AbortController | null = null;
  private readonly castOverlay = new CastOverlay('overlay.movies.cast');

  protected loadCategories(
    account: PlaylistEntry,
    signal: AbortSignal,
  ): Promise<VodCategory[]> {
    return loadVodCategories(account, signal);
  }
  protected loadItems(
    account: PlaylistEntry,
    categoryId: string,
    signal: AbortSignal,
  ): Promise<VodItem[]> {
    return loadVodStreams(account, categoryId, signal);
  }
  protected collapseItems(items: VodItem[]): VodItem[] {
    const { items: collapsed, copies } = collapseMovieVersions(items);
    copies.forEach((ids, id) => {
      const known = this.copies.get(id) ?? [];
      this.copies.set(id, known.concat(ids.filter(copy => known.indexOf(copy) < 0)));
    });
    return collapsed;
  }
  // A mark on a movie covers all its copies: the listed ones and those on its detail.
  protected markIds(id: string): string[] {
    const ids = [id];
    const add = (copy: string): void => { if (ids.indexOf(copy) < 0) ids.push(copy); };
    (this.copies.get(id) ?? []).forEach(add);
    if (this.versions.some(v => v.item.streamId === id)) this.versions.forEach(v => add(v.item.streamId));
    return ids;
  }
  protected collapseResume(entries: ResumeEntry[]): ResumeEntry[] {
    return latestMovieVersions(entries);
  }
  protected itemId(v: VodItem): string { return v.streamId; }
  protected itemName(v: VodItem): string { return v.name; }
  protected itemPoster(v: VodItem): string { return v.poster; }
  protected itemCategoryId(v: VodItem): string { return v.categoryId; }
  protected itemGenre(v: VodItem): string { return v.genre ?? ''; }
  override dismissPrompt(): void {
    super.dismissPrompt();
    this.castOverlay.hide();
  }
  protected clearDetail(): void {
    this.detailController?.abort();
    this.detailController = null;
    this.resetVersions();
    this.resetRelated();
    this.resetCast();
    this.currentVod = null;
    this.openedFromWatchlist = false;
  }
  protected onRequestSessionReset(): void {
    this.detailController?.abort();
    this.detailController = null;
    this.resetVersions();
    this.resetRelated();
    this.resetCast();
  }

  // Continue and Watchlist tiles may not be in a preloaded category, so
  // synthesize the minimal item needed to open their detail screen.
  protected fallbackItem(streamId: string): VodItem | null {
    return this.resumeToVod(streamId) ?? this.watchlistToVod(streamId);
  }
  protected heroFallback(): VodItem | null {
    return this.resumeToVod(this.resume[0]?.itemId ?? '')
      ?? this.watchlistToVod(this.visibleWatchlist('vod')[0]?.itemId ?? '');
  }

  private resumeToVod(streamId: string): VodItem | null {
    const r = this.resume.find((e) => e.itemId === streamId);
    if (!r) return null;
    return { accountId: r.accountId, streamId: r.itemId, name: r.name, poster: r.poster, rating: '', categoryId: r.categoryId ?? '', containerExtension: r.ext };
  }

  protected collectionEntries(kind: CollectionKind): CollectionEntry[] {
    if (kind === 'continue') {
      return this.resume.map(entry => {
        const vod = this.resumeToVod(entry.itemId)!;
        const key = `i:${vod.categoryId}:${vod.streamId}`;
        return {
          id: entry.itemId, key,
          tile: managing => this.tile(vod, html`
            ${this.progressBar(entry.position, entry.duration)}${this.removeMark(managing, key)}
          `, managing),
        };
      });
    }
    return latestMovieVersions(this.visibleWatchlist('vod')).map(entry => ({
      id: entry.itemId, key: `w:${entry.itemId}`,
      tile: managing => this.watchlistTile(entry, managing),
    }));
  }

  private watchlistTile(entry: WatchlistEntry, managing = false): Safe {
    const vod = this.watchlistEntryToVod(entry);
    return html`
      <div class="catalog-tile" ${raw(managing ? '' : 'data-focusable')} data-key="w:${vod.streamId}"
           data-item-id="${vod.streamId}" data-category-id="${vod.categoryId}"
           data-watchlist-item="${vod.streamId}">
        <div class="catalog-poster-wrap">${this.posterCell(vod.name, vod.poster)}${catalogRatingBadge(vod)}${
          this.itemLockBadge(vod.categoryId, vod.streamId)}${this.watchedBadge(vod.streamId)}${
          this.removeMark(managing, `w:${vod.streamId}`)}</div>
        <div class="catalog-tile-name">${vod.name}</div>
      </div>
    `;
  }

  private watchlistToVod(streamId: string): VodItem | null {
    const entry = this.visibleWatchlist('vod')
      .find((item) => item.itemId === streamId);
    return entry ? this.watchlistEntryToVod(entry) : null;
  }

  private watchlistEntryToVod(entry: WatchlistEntry): VodItem {
    return {
      accountId: entry.accountId,
      streamId: entry.itemId,
      name: entry.name,
      poster: entry.poster,
      rating: entry.rating,
      categoryId: entry.categoryId,
      containerExtension: entry.containerExtension ?? 'mp4',
    };
  }

  protected selectExtra(el: HTMLElement): boolean {
    if (el.dataset.action === 'remove-resume' && this.account && this.currentVod) {
      StorageService.clearResume(this.account.id, 'vod', this.currentVod.streamId);
      showToast(t('catalog.continueWatchingRemoved'));
      this.renderDetail();
      return true;
    }
    if (el.dataset.watchlistItem !== undefined) {
      const vod = this.watchlistToVod(el.dataset.watchlistItem);
      if (vod) void this.openDetail(vod, true);
      return true;
    }
    if (el.dataset.version !== undefined) {
      this.selectVersion(el.dataset.version);
      return true;
    }
    if (el.dataset.action === 'cast' && this.cast.length) {
      this.castOverlay.show(this.currentVod?.name ?? '', this.cast, () => {
        if (InputMode.current === 'keys') {
          this.focusScope.focus(this.focusScope.focusKey, 'back');
          Focus.flush();
        }
      });
      return true;
    }
    if (el.dataset.relatedItem !== undefined) {
      const vod = this.related.find(item => item.streamId === el.dataset.relatedItem);
      if (vod) this.openRelated(vod);
      return true;
    }
    if (el.dataset.action === 'play' || el.dataset.action === 'resume') {
      this.play(el.dataset.action === 'resume');
      return true;
    }
    if (el.dataset.action === 'watchlist') {
      this.toggleWatchlist();
      return true;
    }
    if ((el.dataset.action === 'watched' || el.dataset.action === 'hide') && this.currentVod) {
      const flag = el.dataset.action === 'watched' ? 'watched' : 'hidden';
      const on = this.toggleMark(flag, this.currentVod);
      if (this.versionsPending) this.pendingMarks[flag] = on;
      // A title marked watched leaves Continue Watching, as one played to the end does.
      if (flag === 'watched' && on && this.account) {
        const accountId = this.account.id;
        this.markIds(this.currentVod.streamId).forEach(id => StorageService.clearResume(accountId, 'vod', id));
        this.refreshResume();
      }
      showToast(t(flag === 'watched'
        ? on ? 'catalog.markedWatched' : 'catalog.markedNotWatched'
        : on ? 'catalog.titleHidden' : 'catalog.titleUnhidden'));
      this.renderDetail();
      return true;
    }
    return false;
  }

  // Left/Right on the Versions + Cast strip stays on the strip instead of
  // jumping vertically into the actions above or More like this below.
  protected override moveExtraFocus(action: Action): boolean {
    if (this.mode !== 'detail' || (action !== 'left' && action !== 'right')) return false;
    const strip = this.current()?.closest<HTMLElement>('.detail-strip');
    if (!strip) return false;
    this.nav.setRestrict(strip);
    this.nav.move(action);
    this.nav.setRestrict(this.layer('detail'));
    return true;
  }

  // The movie is on the Watchlist when any copy is; the list shows it once.
  private watchlistedCopies(accountId: string, streamId: string): string[] {
    return this.markIds(streamId).filter(id => StorageService.isWatchlisted(accountId, 'vod', id));
  }

  protected removeWatchlistEntry(accountId: string, id: string): void {
    const entry = this.visibleWatchlist('vod').find(e => e.itemId === id);
    const title = entry ? movieVersionName(entry.name).title : '';
    const ids = this.markIds(id);
    for (const other of this.visibleWatchlist('vod')) {
      if (ids.indexOf(other.itemId) < 0 && title && movieVersionName(other.name).title === title) {
        ids.push(other.itemId);
      }
    }
    ids.forEach(copy => StorageService.removeWatchlist(accountId, 'vod', copy));
  }

  private toggleWatchlist(): void {
    const vod = this.currentVod;
    const account = this.account;
    if (!vod || !account) return;
    const listed = this.watchlistedCopies(account.id, vod.streamId);
    if (listed.length) {
      listed.forEach(id => StorageService.removeWatchlist(account.id, 'vod', id));
      showToast(t('catalog.watchlistRemoved'));
      this.renderDetail();
      return;
    }
    const result = StorageService.toggleWatchlist({
      accountId: account.id,
      kind: 'vod',
      itemId: vod.streamId,
      name: vod.name,
      poster: this.currentInfo?.poster || vod.poster,
      rating: vod.rating,
      categoryId: vod.categoryId,
      containerExtension: vod.containerExtension,
      addedAt: Date.now(),
    });
    showToast(t(result === 'full' ? 'catalog.watchlistFull'
      : result === 'added' ? 'catalog.watchlistAdded' : 'catalog.watchlistRemoved'));
    this.renderDetail();
  }

  protected async openDetail(vod: VodItem, fromWatchlist = false): Promise<void> {
    const account = this.account;
    if (!account || !this.requestSignal) return;
    this.openedFromWatchlist = fromWatchlist;
    this.currentVod = vod;
    this.stutters = {};
    this.versionSettled = false;
    this.copyChecksHalted = false;
    this.resetRelated();
    this.relatedLoading = true;
    this.resetCast();
    this.castLoading = Tmdb.isConfigured();
    const token = ++this.stutterToken;
    this.enterDetail();
    void this.checkCopy(account, vod, token);
    void this.loadVersions(account, vod, token);
    await this.showVersion(account, vod);
  }

  // Another version of the movie on screen: the page and its focus stay.
  private selectVersion(streamId: string): void {
    const account = this.account;
    const version = this.versions.find(v => v.item.streamId === streamId);
    if (!account || !version || version.item.streamId === this.currentVod?.streamId) return;
    this.versionSettled = true;
    this.currentVod = version.item;
    void this.showVersion(account, version.item);
  }

  private async checkCopy(account: PlaylistEntry, vod: VodItem, token: number): Promise<void> {
    if (vod.streamId in this.stutters) return;
    const stutters = await vodMayStutter(account.id, vod.streamId, this.vodUrl(vod));
    if (token !== this.stutterToken) return;
    this.stutters[vod.streamId] = stutters;
    if (stutters && this.mode === 'detail') this.renderDetail();
    this.preferSmoothCopy(account);
  }

  // A copy that stutters gives way to the closest one that plays smoothly,
  // once that one is known and no closer copy is left unchecked. A copy the
  // viewer has started keeps its place.
  private preferSmoothCopy(account: PlaylistEntry): void {
    const vod = this.currentVod;
    if (this.versionSettled || !vod || this.stutters[vod.streamId] !== true) return;
    if (StorageService.getResume(account.id, 'vod', vod.streamId)) return;
    const current = this.versions.find(v => v.item.streamId === vod.streamId);
    if (!current) return;
    for (const option of alternativeVersions(current, this.versions)) {
      const stutters = this.stutters[option.item.streamId];
      if (stutters === undefined) return;
      if (stutters !== false) continue;
      this.versionSettled = true;
      log.info('Smooth copy preferred', 'event=vod.version.preferred', `from=${vod.streamId}`,
        `to=${option.item.streamId}`);
      this.currentVod = option.item;
      void this.showVersion(account, option.item);
      return;
    }
  }

  private async showVersion(account: PlaylistEntry, vod: VodItem): Promise<void> {
    this.detailController?.abort();
    this.detailController = new AbortController();
    const signal = this.detailController.signal;
    this.currentInfo = null;
    this.renderDetail();
    try {
      this.currentInfo = await loadVodInfo(account, vod.streamId, signal);
    } catch (err) {
      if (!this.requestFailed('Movie detail load', err, signal)) return;
      this.currentInfo = null;
    }
    const info = this.currentInfo;
    const tmdbId = this.validTmdbId(info?.tmdbId) || this.validTmdbId(vod.tmdbId);
    if (!signal.aborted && this.mode === 'detail' && this.currentVod === vod) {
      this.renderDetail();
      void loadCatalogRating(vod, info).then(({ overview, rated }) => {
        if (this.mode === 'detail' && this.currentVod === vod && !signal.aborted) {
          if (overview && info && this.currentInfo === info) this.currentInfo = { ...info, plot: overview };
          if (overview || rated) this.renderDetail();
        } else if (rated) this.refreshLocks();
      });
      if (info && lostAccents(info.plot) && tmdbId) {
        void this.repairPlot(vod, info, tmdbId, signal);
      }
    }
    if (!signal.aborted && this.currentVod === vod && this.relatedFor !== relatedTitleKey(vod.name)) {
      void this.loadRelated(account, vod, this.currentInfo);
    }
    if (!signal.aborted && this.currentVod === vod && this.castFor !== relatedTitleKey(vod.name)) {
      void this.loadCast(vod, this.currentInfo);
    }
  }

  private validTmdbId(id: string | undefined): string {
    const trimmed = (id ?? '').trim();
    return /^[1-9]\d*$/.test(trimmed) ? trimmed : '';
  }

  private async repairPlot(vod: VodItem, info: VodInfo, tmdbId: string, signal: AbortSignal): Promise<void> {
    const plot = await Tmdb.overview('movie', tmdbId);
    if (signal.aborted || !plot || this.currentVod !== vod || this.currentInfo !== info) return;
    this.currentInfo = { ...info, plot };
    if (this.mode === 'detail') this.renderDetail();
  }

  // A title from "More like this" replaces the page, from its top.
  private openRelated(vod: VodItem): void {
    const page = this.layer('detail').querySelector<HTMLElement>('.movies-detail');
    if (page) page.scrollTop = 0;
    void this.openDetail(vod);
  }

  private resetRelated(): void {
    this.relatedController?.abort();
    this.relatedController = null;
    this.related = [];
    this.relatedFor = null;
    this.relatedLoading = false;
  }

  // TMDB's picks for the movie lead when a key is set; the catalog fills the rest.
  private async loadRelated(account: PlaylistEntry, vod: VodItem, info: VodInfo | null): Promise<void> {
    this.resetRelated();
    const key = relatedTitleKey(vod.name);
    const controller = new AbortController();
    this.relatedController = controller;
    this.relatedFor = key;
    this.relatedLoading = true;
    const tmdbId = this.validTmdbId(info?.tmdbId) || this.validTmdbId(vod.tmdbId);
    const picks = await Tmdb.similarMovies(tmdbId, {
      imdbId: info?.imdbId,
      title: vod.name,
      year: info?.year || vod.year,
    });
    if (controller.signal.aborted) return;
    let items: VodItem[] | null;
    try {
      items = await loadRelatedMovies(account, {
        name: vod.name,
        categoryId: vod.categoryId,
        genre: info?.genre || vod.genre,
        year: info?.year || vod.year,
        tmdbId: tmdbId || undefined,
      }, picks, CONFIG.XTREAM.RAIL_ITEMS * 2, controller.signal);
    } catch {
      if (controller.signal.aborted || this.relatedFor !== key) return;
      this.relatedLoading = false;
      if (this.mode === 'detail') this.renderDetail();
      return;
    }
    if (controller.signal.aborted || this.relatedFor !== key) return;
    this.relatedLoading = false;
    const hideArabic = StorageService.getHideArabic();
    const concealing = ParentalControlService.concealing;
    this.related = items
      ? collapseMovieVersions(items.filter(item => !(hideArabic && hiddenAsArabic(item.name))
        && !(concealing && isVodConcealed(item)))).items
        .filter(item => !this.isHidden(item.streamId))
        .slice(0, CONFIG.XTREAM.RAIL_ITEMS)
      : [];
    if (this.mode === 'detail') this.renderDetail();
  }

  private relatedPlaceholders(): Safe[] {
    return Array.from({ length: RELATED_PLACEHOLDER_TILES }, (_, index) => html`
      <div class="catalog-tile catalog-tile-placeholder" data-key="pending:related:${String(index)}" aria-hidden="true">
        <div class="catalog-poster-wrap"></div>
        <div class="catalog-tile-name">${raw('&nbsp;')}</div>
      </div>
    `);
  }

  private relatedTile(vod: VodItem): Safe {
    return html`
      <div class="catalog-tile" data-focusable data-key="rel:${vod.streamId}" data-related-item="${vod.streamId}">
        <div class="catalog-poster-wrap">${this.posterCell(vod.name, vod.poster)}${catalogRatingBadge(vod)}${
          this.itemLockBadge(vod.categoryId, vod.streamId)}${this.watchedBadge(vod.streamId)}</div>
        <div class="catalog-tile-name">${vod.name}</div>
      </div>
    `;
  }

  private resetCast(): void {
    this.castController?.abort();
    this.castController = null;
    this.cast = [];
    this.castFor = null;
    this.castLoading = false;
    this.castOverlay.hide();
  }

  private async loadCast(vod: VodItem, info: VodInfo | null): Promise<void> {
    this.resetCast();
    const key = relatedTitleKey(vod.name);
    this.castFor = key;
    if (!Tmdb.isConfigured()) return;
    const controller = new AbortController();
    this.castController = controller;
    this.castLoading = true;
    const tmdbId = this.validTmdbId(info?.tmdbId) || this.validTmdbId(vod.tmdbId);
    const members = await Tmdb.movieCast(tmdbId, {
      imdbId: info?.imdbId,
      title: vod.name,
      year: info?.year || vod.year,
    });
    if (controller.signal.aborted || this.castFor !== key) return;
    this.castLoading = false;
    this.cast = members;
    if (this.mode === 'detail') this.renderDetail();
  }

  private castPreview(): Safe {
    const avatars = this.cast.slice(0, PREVIEW_CAST_AVATARS);
    const names = this.cast.slice(0, PREVIEW_CAST_NAMES).map(member => member.name).join(', ');
    const more = this.cast.length - avatars.length;
    return html`
      <button class="detail-cast-trigger" data-focusable data-key="cast" data-action="cast">
        <span class="detail-cast-avatars" aria-hidden="true">
          ${avatars.map(member => html`
            <span class="detail-cast-avatar" data-key="av:${member.id}">
              <span class="detail-cast-avatar-fallback">${firstLetter(member.name)}</span>
              ${member.photo ? html`<img class="detail-cast-avatar-img" src="${member.photo}" alt="" onerror="this.style.display='none'">` : ''}
            </span>
          `)}
        </span>
        <span class="detail-cast-names">${names}</span>
        ${more > 0 ? html`<span class="detail-cast-more">+${more}</span>` : ''}
        <span class="detail-cast-chevron" aria-hidden="true">${raw(CHEVRON_RIGHT_ICON)}</span>
      </button>
    `;
  }

  private resetVersions(): void {
    this.versionsController?.abort();
    this.versionsController = null;
    this.versions = [];
    this.versionsPending = false;
    this.pendingMarks = {};
  }

  private async loadVersions(account: PlaylistEntry, vod: VodItem, token: number): Promise<void> {
    this.resetVersions();
    const controller = new AbortController();
    this.versionsController = controller;
    this.versionsPending = true;
    let namesakes: VodItem[] | null;
    try {
      namesakes = await loadMovieNamesakes(account, vod.name, controller.signal);
    } catch {
      namesakes = null;
    }
    if (controller.signal.aborted || this.currentVod !== vod) return;
    this.versionsPending = false;
    if (!namesakes) {
      if (this.mode === 'detail') this.renderDetail();
      return;
    }
    const hideArabic = StorageService.getHideArabic();
    const concealing = ParentalControlService.concealing;
    this.versions = movieVersions(vod, namesakes.filter(item =>
      !(hideArabic && hiddenAsArabic(item.name)) && !(concealing && isVodConcealed(item))));
    this.applyPendingMarks(account, vod);
    if (this.mode === 'detail') this.renderDetail();
    // The closest copies first, so a stuttering one gives way without waiting on the rest.
    const current = this.versions.find(v => v.item.streamId === vod.streamId);
    const order = current ? alternativeVersions(current, this.versions) : this.versions;
    for (const version of order) {
      if (token !== this.stutterToken || this.copyChecksHalted) return;
      await this.checkCopy(account, version.item, token);
    }
  }

  private applyPendingMarks(account: PlaylistEntry, vod: VodItem): void {
    const marks = this.pendingMarks;
    this.pendingMarks = {};
    if (!this.versions.length || (marks.watched === undefined && marks.hidden === undefined)) return;
    StorageService.setCatalogMarks(account.id, 'vod', this.markIds(vod.streamId), marks);
    if (marks.watched) {
      this.markIds(vod.streamId).forEach(id => StorageService.clearResume(account.id, 'vod', id));
    }
    this.refreshMarks();
    this.refreshResume();
  }

  private versionPlaceholders(): Safe[] {
    return VERSION_PLACEHOLDER_WIDTHS.map((width, index) => html`
      <span class="detail-version-placeholder" data-key="pending:version:${String(index)}"
            style="width:${String(width)}px" aria-hidden="true"></span>
    `);
  }

  // Explains the marks on the copies, or warns about the one copy there is.
  private stutterNote(vod: VodItem): Safe | string {
    if (!this.versions.length && this.versionsPending) return '';
    const marked = this.versions.length
      ? this.versions.some(v => this.stutters[v.item.streamId])
      : this.stutters[vod.streamId] === true;
    if (!marked) return '';
    return html`
      <p class="detail-versions-note">
        <span class="detail-version-warning">${raw(WARNING_ICON)}</span>
        <span>${t(this.versions.length ? 'catalog.versionsMayStutter' : 'catalog.movieMayStutter')}</span>
      </p>
    `;
  }

  private versionText(label: VersionLabel): string {
    const parts = [label.video, label.subtitled ? t('catalog.versionSubtitled') : ''].filter(Boolean);
    return parts.length ? parts.join(' · ') : t('catalog.versionStandard');
  }

  private play(resume: boolean): void {
    const vod = this.currentVod;
    const a = this.account;
    if (!vod || !a) return;
    // The copy being played stays on the page, and the remaining checks stop
    // rather than read from the provider while it streams.
    this.versionSettled = true;
    this.copyChecksHalted = true;
    const saved = StorageService.getResume(a.id, 'vod', vod.streamId);
    this.handlers.onPlayVod({
      url: this.vodUrl(vod),
      title: vod.name,
      poster: this.currentInfo?.poster || vod.poster,
      accountId: a.id,
      itemId: vod.streamId,
      kind: 'vod',
      categoryId: vod.categoryId,
      resumeSecs: resume && saved ? saved.position : 0,
      subtitles: this.currentInfo?.subtitles ?? [],
      watchlistQueue: this.openedFromWatchlist ? this.movieWatchlistQueue(vod.streamId) : undefined,
      searchMeta: {
        imdbId: this.currentInfo?.imdbId || undefined,
        tmdbId: this.currentInfo?.tmdbId || undefined,
        year: this.currentInfo?.year || undefined,
      },
    });
  }

  private movieWatchlistQueue(streamId: string): VodQueueItem[] {
    // One copy per movie, as the Watchlist rail shows them.
    const entries = latestMovieVersions(this.visibleWatchlist('vod'));
    const index = entries.findIndex((entry) => entry.itemId === streamId);
    if (index < 0) return [];
    return entries.slice(index + 1).map((entry) => {
      const vod = this.watchlistEntryToVod(entry);
      return {
        url: this.vodUrl(vod),
        title: vod.name,
        poster: vod.poster,
        accountId: vod.accountId,
        itemId: vod.streamId,
        kind: 'vod',
        categoryId: vod.categoryId,
        subtitles: [],
      };
    });
  }

  private vodUrl(vod: VodItem): string {
    const a = this.account!;
    return xtreamVodUrl(
      { baseUrl: a.url, username: a.xtream!.username, password: a.xtream!.password },
      vod.streamId,
      vod.containerExtension || 'mp4',
    );
  }

  protected renderDetail(): void {
    const vod = this.currentVod;
    const a = this.account;
    if (!vod || !a) return;
    const info = this.currentInfo;
    const saved = StorageService.getResume(a.id, 'vod', vod.streamId);
    const poster = info?.poster || vod.poster;
    const year = info ? (info.releaseDate.match(/\d{4}/) || [''])[0] : '';
    const mins = info && info.durationSecs > 0
      ? t('catalog.minutes', { count: Math.floor(info.durationSecs / 60) })
      : '';
    const genre = info?.genre ? repairGenres(info.genre) : '';
    const rating = catalogRatingBadge(vod, info?.rating);
    const meta = [year, mins, genre].filter((s) => !!s);
    const watchlisted = this.watchlistedCopies(a.id, vod.streamId).length > 0;
    const watched = this.isWatched(vod.streamId);
    const hidden = this.isHidden(vod.streamId);

    morph(this.layer('detail'), html`
      <div class="catalog-view catalog-detail movies-detail" data-key="${this.detailKey}" data-nav-container>
        ${this.detailHero(info?.backdrop ?? '', poster)}
        <div class="detail-body">
          <h1 class="detail-title">${vod.name}</h1>
          ${meta.length || rating ? html`<div class="detail-meta">${meta.join('  ·  ')}${rating}</div>` : ''}
          ${info?.plot ? html`<p class="detail-plot">${info.plot}</p>` : ''}
          ${this.detailCredits(this.cast.length || this.castLoading ? '' : (info?.cast ?? ''), info?.director ?? '')}
          <div class="detail-actions">
            ${saved ? html`
              <button class="detail-btn detail-btn-primary" data-focusable data-key="resume" data-action="resume">
                <span class="detail-btn-icon">${raw(PLAY_ICON)}</span><span>${t('common.resume')}</span>
              </button>` : ''}
            <button class="detail-btn ${saved ? '' : 'detail-btn-primary'}" data-focusable data-key="play" data-action="play">
              <span class="detail-btn-icon">${raw(PLAY_ICON)}</span><span>${t(saved ? 'catalog.playFromStart' : 'catalog.play')}</span>
            </button>
            <button class="detail-btn" data-focusable data-key="watchlist" data-action="watchlist">
              <span class="detail-btn-icon">${raw(watchlistIcon(watchlisted))}</span>
              <span>${t(watchlisted ? 'catalog.removeWatchlist' : 'catalog.addWatchlist')}</span>
            </button>
            <button class="detail-btn" data-focusable data-key="watched" data-action="watched">
              <span class="detail-btn-icon">${raw(watched ? REMOVE_ICON : CHECK_ICON)}</span>
              <span>${t(watched ? 'catalog.markNotWatched' : 'catalog.markWatched')}</span>
            </button>
            <button class="detail-btn" data-focusable data-key="hide" data-action="hide">
              <span class="detail-btn-icon">${raw(hidden ? SHOW_ICON : HIDE_ICON)}</span>
              <span>${t(hidden ? 'catalog.unhide' : 'catalog.hide')}</span>
            </button>
            ${saved ? html`
              <button class="detail-btn" data-focusable data-key="remove-resume" data-action="remove-resume">
                <span class="detail-btn-icon">${raw(REMOVE_ICON)}</span>
                <span>${t('catalog.removeContinueWatching')}</span>
              </button>
            ` : ''}
          </div>
          ${this.versions.length || this.versionsPending || this.cast.length || this.castLoading ? html`
            <div class="detail-strip" data-nav-container>
              ${this.versions.length || this.versionsPending ? html`
                <div class="detail-strip-versions">
                  <div class="series-seasons detail-versions"
                       ${raw(this.versionsPending ? 'aria-busy="true"' : '')}>
                    <span class="detail-versions-label">${t('catalog.versions')}</span>
                    ${this.versions.length ? this.versions.map(({ item, label }) => html`
                      <button class="series-season-btn ${item.streamId === vod.streamId ? 'active' : ''}"
                              data-focusable data-key="version:${item.streamId}"
                              data-version="${item.streamId}">${this.versionText(label)}${
                        this.stutters[item.streamId] ? html`<span class="detail-version-warning">${raw(WARNING_ICON)}</span>` : ''
                      }</button>
                    `) : this.versionPlaceholders()}
                  </div>
                </div>
              ` : ''}
              ${this.cast.length || this.castLoading ? html`
                <div class="detail-cast-group" ${raw(this.castLoading ? 'aria-busy="true"' : '')}>
                  <span class="detail-cast-label">${t('catalog.cast')}</span>
                  ${this.cast.length ? this.castPreview() : html`
                    <span class="detail-cast-placeholder" data-key="pending:cast" aria-hidden="true"></span>
                  `}
                </div>
              ` : ''}
            </div>
          ` : ''}
          ${this.stutterNote(vod)}
          ${this.related.length || this.relatedLoading ? html`
            <div class="catalog-rail detail-related" data-rail-key="related" data-nav-container
                 data-nav-enter="last-focused" ${raw(this.relatedLoading ? 'aria-busy="true"' : '')}>
              <h2 class="catalog-rail-title">${t('catalog.moreLikeThis')}</h2>
              <div class="catalog-rail-track" data-edge-scroll>${this.related.length
                ? this.related.map(item => this.relatedTile(item))
                : this.relatedPlaceholders()}</div>
            </div>
          ` : ''}
        </div>
      </div>
    `);
    this.settleDetailFocus();
  }
}
