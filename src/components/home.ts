import type { Action, PlaylistEntry, ResumeEntry, SeriesItem, VodItem } from '../types';
import { SpatialNav, isFocusMove } from '../navigation/spatial-nav';
import { Focus, type FocusScope, type Via } from '../navigation/focus-scope';
import { FocusRing, ringShown } from '../navigation/focus-ring';
import { InputMode } from '../navigation/input-mode';
import { html, raw, Safe, withInstantScroll } from '../utils/dom';
import { morph } from '../utils/morph';
import { StorageService } from '../services/storage-service';
import {
  loadSeries, loadSeriesCategories, loadVodCategories, loadVodStreams,
} from '../services/xtream-catalog';
import {
  catalogParentalRequest, isResumeConcealed, ParentalControlService,
} from '../services/parental-control';
import { sortCatalogItems } from '../utils/catalog-sort';
import { lockBadge } from './parental-badge';
import { CONFIG } from '../config';
import { getLocale, t } from '../i18n';
import { createLogger } from '../utils/logger';

const log = createLogger('Home');

// Category rails loaded ahead of the focused one.
const RAILS_AHEAD = 3;
// Matches the rail track's padding in catalog-view.css.
const RAIL_EDGE_GUTTER = 12;
const PLACEHOLDER_TILES = 8;

type HomeKind = 'vod' | 'series';
type RailState = 'pending' | 'loading' | 'loaded' | 'failed';

interface HomeTile {
  id: string;
  categoryId: string;
  name: string;
  poster: string;
  progress?: { position: number; duration: number };
  open: () => void;
}

interface HomeRail {
  key: string;
  kind: HomeKind;
  title: string;
  categoryId: string | null;
  state: RailState;
  tiles: HomeTile[];
}

export interface HomeHandlers {
  onRevealTabBar: () => void;
  onBack: () => void;
  onOpenMovie: (account: PlaylistEntry, vod: VodItem) => void;
  onOpenSeries: (account: PlaylistEntry, series: SeriesItem) => void;
}

// The Home section: Continue Watching movies, then series, then the Movies
// and Series category rails taken in turn. A title opens its detail in the
// Movies or Series section, as a Search result does.
export class Home {
  readonly focusScope: FocusScope;
  private readonly nav: SpatialNav;
  private account: PlaylistEntry | null = null;
  private rails: HomeRail[] = [];
  private categoriesLoaded = false;
  private controller: AbortController | null = null;
  private generation = 0;
  private hero: HomeTile | null = null;
  private pickVia: Via | null = null;
  private lastRevealAt = 0;

  constructor(private readonly container: HTMLElement, private readonly handlers: HomeHandlers) {
    this.focusScope = Focus.register({
      id: 'home.catalog',
      root: container,
      leaveFor: { left: 'tabbar' },
      defaultKey: () => this.firstTile()?.getAttribute('data-key') ?? null,
      reveal: key => this.reveal(key),
      concealOnLeave: true,
    });
    this.nav = new SpatialNav(container, el => this.onFocusChanged(el), { follow: false });
    this.container.addEventListener('nav:hover', (e: Event) => {
      const target = e.target as HTMLElement;
      if (target.hasAttribute('data-focusable')) this.place(target, 'pointer');
    });
    this.container.addEventListener('nav:unhover', (e: Event) => {
      if (e.target === this.current()) this.focusScope.conceal();
    });
  }

  async open(account: PlaylistEntry): Promise<void> {
    this.controller?.abort();
    const controller = new AbortController();
    this.controller = controller;
    const signal = controller.signal;
    const generation = ++this.generation;
    this.account = account;
    this.categoriesLoaded = false;
    this.hero = null;
    this.rails = this.continueRails(account);
    this.nav.resetRecovery();
    this.focusScope.track(null);
    this.render();
    this.settleFocus();
    const [vodCategories, seriesCategories] = await Promise.all([
      loadVodCategories(account, signal).catch((err: unknown) => this.failed('vod_categories', err, signal)),
      loadSeriesCategories(account, signal).catch((err: unknown) => this.failed('series_categories', err, signal)),
    ]);
    if (signal.aborted || generation !== this.generation) return;
    const visible = (kind: HomeKind) => (c: { id: string }) => !ParentalControlService.isCategoryConcealed({
      kind: kind === 'vod' ? 'vod-category' : 'series-category', accountId: account.id, categoryId: c.id,
    });
    const movies = vodCategories.filter(visible('vod')).slice(0, CONFIG.XTREAM.RAIL_CATEGORIES);
    const series = seriesCategories.filter(visible('series')).slice(0, CONFIG.XTREAM.RAIL_CATEGORIES);
    for (let i = 0; i < Math.max(movies.length, series.length); i++) {
      if (movies[i]) this.rails.push(this.categoryRail('vod', movies[i]));
      if (series[i]) this.rails.push(this.categoryRail('series', series[i]));
    }
    this.categoriesLoaded = true;
    this.loadNearRails();
    this.render();
    this.settleFocus();
  }

  // Back from a detail or the player: Continue Watching may have changed.
  refresh(): void {
    const account = this.account;
    if (!account) return;
    const categories = this.rails.filter(rail => rail.categoryId !== null);
    this.rails = [...this.continueRails(account), ...categories];
    this.render();
    this.settleFocus();
  }

  // Leaving Home for another section: the next open rebuilds it.
  deactivate(): void {
    this.controller?.abort();
    this.controller = null;
    this.generation++;
    this.rails = [];
    this.hero = null;
    this.focusScope.track(null);
    morph(this.container, html``);
  }

  resumeFocus(): void {
    this.focusScope.focus(this.focusScope.focusKey, 'resume');
  }

  handleAction(action: Action): void {
    this.syncNav();
    if (isFocusMove(action) && this.ringHidden()) {
      this.request(this.focusScope.focusKey, 'key');
      return;
    }
    this.pickVia = 'key';
    try {
      this.route(action);
    } finally {
      this.pickVia = null;
    }
  }

  private route(action: Action): void {
    const current = this.current();
    switch (action) {
      case 'up':
        if (!this.nav.move('up')) this.handlers.onRevealTabBar();
        return;
      case 'down':
        this.nav.move('down');
        return;
      case 'left':
      case 'right': {
        // A rail's ends stop the focus rather than jump to another rail.
        const track = current?.closest<HTMLElement>('.catalog-rail-track') ?? null;
        this.nav.setRestrict(track);
        this.nav.move(action);
        this.nav.setRestrict(null);
        return;
      }
      case 'select':
        if (current) this.tileFor(current)?.open();
        return;
      case 'back':
        this.handlers.onBack();
        return;
      default:
        return;
    }
  }

  private continueRails(account: PlaylistEntry): HomeRail[] {
    const resume = StorageService.getResumeList(account.id).filter(entry => !isResumeConcealed(entry));
    const movies = resume.filter(entry => entry.kind === 'vod').map(entry => this.resumeMovie(account, entry));
    const seen: Record<string, true> = {};
    const series: HomeTile[] = [];
    for (const entry of resume) {
      const owner = entry.kind === 'episode' ? entry.watchlistOwner : undefined;
      if (!owner || seen[owner.itemId]) continue;
      seen[owner.itemId] = true;
      series.push(this.resumeSeries(account, entry));
    }
    const rail = (key: string, kind: HomeKind, title: string, tiles: HomeTile[]): HomeRail =>
      ({ key, kind, title, categoryId: null, state: 'loaded', tiles: tiles.slice(0, CONFIG.XTREAM.RAIL_ITEMS) });
    return [
      rail('continue:vod', 'vod', t('home.continueMovies'), movies),
      rail('continue:series', 'series', t('home.continueSeries'), series),
    ].filter(r => r.tiles.length > 0);
  }

  private resumeMovie(account: PlaylistEntry, entry: ResumeEntry): HomeTile {
    const vod: VodItem = {
      accountId: entry.accountId, streamId: entry.itemId, name: entry.name, poster: entry.poster,
      rating: '', categoryId: entry.categoryId ?? '', containerExtension: entry.ext,
    };
    return {
      ...this.movieTile(account, vod),
      progress: { position: entry.position, duration: entry.duration },
    };
  }

  private resumeSeries(account: PlaylistEntry, entry: ResumeEntry): HomeTile {
    const owner = entry.watchlistOwner!;
    const series: SeriesItem = {
      accountId: entry.accountId, seriesId: owner.itemId, name: owner.name || entry.name,
      poster: owner.poster || entry.poster, rating: '', categoryId: entry.categoryId ?? '',
    };
    return {
      ...this.seriesTile(account, series),
      progress: { position: entry.position, duration: entry.duration },
    };
  }

  private movieTile(account: PlaylistEntry, vod: VodItem): HomeTile {
    return {
      id: vod.streamId, categoryId: vod.categoryId, name: vod.name, poster: vod.poster,
      open: () => this.handlers.onOpenMovie(account, vod),
    };
  }

  private seriesTile(account: PlaylistEntry, series: SeriesItem): HomeTile {
    return {
      id: series.seriesId, categoryId: series.categoryId, name: series.name, poster: series.poster,
      open: () => this.handlers.onOpenSeries(account, series),
    };
  }

  private categoryRail(kind: HomeKind, category: { id: string; name: string }): HomeRail {
    return { key: `${kind}:${category.id}`, kind, title: category.name, categoryId: category.id, state: 'pending', tiles: [] };
  }

  private failed(operation: string, err: unknown, signal: AbortSignal): never[] {
    if (!signal.aborted) {
      log.error('Home load failed', 'event=xtream.view.load.failed', `operation=${operation}`, err);
    }
    return [];
  }

  // Loads the category rails up to a few past the focused one.
  private loadNearRails(): void {
    const focused = this.railIndexOf(this.current());
    const limit = Math.max(focused, 0) + RAILS_AHEAD;
    this.rails.slice(0, limit + 1).forEach(rail => {
      if (rail.state === 'pending') this.loadRail(rail);
    });
  }

  private loadRail(rail: HomeRail): void {
    const account = this.account;
    const signal = this.controller?.signal;
    if (!account || !signal || rail.categoryId === null) return;
    const generation = this.generation;
    const categoryId = rail.categoryId;
    rail.state = 'loading';
    const tiles: Promise<HomeTile[]> = rail.kind === 'vod'
      ? loadVodStreams(account, categoryId, signal).then(items => this.sorted('vod', items
        .filter(vod => this.itemVisible('vod', vod.categoryId || categoryId, vod.streamId, vod.name)))
        .map(vod => this.movieTile(account, vod)))
      : loadSeries(account, categoryId, signal).then(items => this.sorted('series', items
        .filter(series => this.itemVisible('series', series.categoryId || categoryId, series.seriesId, series.name)))
        .map(series => this.seriesTile(account, series)));
    tiles.then((loaded) => {
      if (generation !== this.generation) return;
      rail.tiles = loaded.slice(0, CONFIG.XTREAM.RAIL_ITEMS);
      rail.state = 'loaded';
      this.railSettled();
    }, (err: unknown) => {
      if (generation !== this.generation) return;
      if (signal.aborted) {
        rail.state = 'pending';
        return;
      }
      log.error('Home rail load failed', 'event=xtream.view.load.failed', 'operation=rail', `mode=${rail.kind}`, err);
      rail.state = 'failed';
      this.railSettled();
    });
  }

  private sorted<I extends VodItem | SeriesItem>(kind: HomeKind, items: I[]): I[] {
    const sort = StorageService.getCatalogSort(kind);
    return sortCatalogItems(items, sort.by, getLocale(), sort.direction);
  }

  private itemVisible(kind: HomeKind, categoryId: string, id: string, name: string): boolean {
    if (!ParentalControlService.concealing) return true;
    return !ParentalControlService.isConcealed(catalogParentalRequest(kind, {
      accountId: this.account?.id ?? '', categoryId, name, id,
    }));
  }

  private railSettled(): void {
    this.render();
    this.settleFocus();
  }

  // --- rendering ---

  private render(): void {
    const shown = this.rails.filter(rail => rail.state !== 'failed' && !(rail.state === 'loaded' && !rail.tiles.length));
    const hero = this.hero ?? shown.find(rail => rail.tiles.length)?.tiles[0] ?? null;
    const heroBg = hero ? hero.poster.replace(/["'()\\\s]/g, encodeURIComponent) : '';
    const empty = this.categoriesLoaded && !shown.length;
    morph(this.container, html`
      <div class="catalog-view catalog-browse home-browse" data-nav-container>
        ${empty ? html`<p class="catalog-hint catalog-empty">${t('home.empty')}</p>` : html`
          <div class="catalog-hero" style="background-image: url('${heroBg}')">
            <div class="catalog-hero-scrim"></div>
          </div>
          <div class="catalog-hero-body">
            <div class="catalog-hero-kicker">${t('nav.home')}</div>
            <h1 class="catalog-hero-title">${hero ? hero.name : t('nav.home')}</h1>
          </div>
          <div class="catalog-rails">
            <div class="catalog-rails-spacer"></div>
            <div class="catalog-rails-body">
              ${shown.map(rail => this.railMarkup(rail))}
              ${this.categoriesLoaded ? '' : html`<p class="catalog-hint">${t('common.loading')}</p>`}
            </div>
          </div>
        `}
      </div>
    `);
  }

  private railMarkup(rail: HomeRail): Safe {
    const tiles = rail.state === 'loaded'
      ? rail.tiles.map(tile => this.tileMarkup(rail, tile))
      : Array.from({ length: PLACEHOLDER_TILES }, (_, index) => html`
        <div class="catalog-tile catalog-tile-placeholder" data-key="pending:${rail.key}:${String(index)}" aria-hidden="true">
          <div class="catalog-poster-wrap"></div>
          <div class="catalog-tile-name">${raw('&nbsp;')}</div>
        </div>
      `);
    return html`
      <div class="catalog-rail" data-key="rail:${rail.key}" data-rail-key="${rail.key}" data-home-kind="${rail.kind}">
        <h2 class="catalog-rail-title">
          <span class="home-rail-kind">${t(rail.kind === 'vod' ? 'common.movies' : 'common.series')}</span>${rail.title}
        </h2>
        <div class="catalog-rail-track" data-edge-scroll>${tiles}</div>
      </div>
    `;
  }

  private tileMarkup(rail: HomeRail, tile: HomeTile): Safe {
    const badge = lockBadge(ParentalControlService.lockState(catalogParentalRequest(rail.kind, {
      accountId: this.account?.id ?? '', categoryId: tile.categoryId, name: '', id: tile.id,
    })));
    const progress = tile.progress && tile.progress.duration > 0
      ? Math.max(2, Math.min(100, Math.round(tile.progress.position / tile.progress.duration * 100)))
      : 0;
    return html`
      <div class="catalog-tile" data-focusable data-key="${rail.key}|${tile.id}" data-item-id="${tile.id}">
        <div class="catalog-poster-wrap">${tile.poster
          ? html`<img class="catalog-poster" src="${tile.poster}" alt="" loading="lazy" onerror="this.style.display='none'">`
          : html`<div class="catalog-poster catalog-poster-empty">${tile.name.charAt(0)}</div>`}${raw(badge)}${progress
          ? html`<div class="catalog-progress"><div class="catalog-progress-fill" style="width:${progress}%"></div></div>`
          : ''}</div>
        <div class="catalog-tile-name">${tile.name}</div>
      </div>
    `;
  }

  // --- focus ---

  private firstTile(): HTMLElement | null {
    return this.container.querySelector<HTMLElement>('.catalog-tile[data-focusable]');
  }

  private current(): HTMLElement | null {
    const key = this.focusScope.focusKey;
    return key === null ? null : this.byKey(key);
  }

  // Keys embed provider ids, so compare rather than build a selector from them.
  private byKey(key: string): HTMLElement | null {
    return Array.from(this.container.querySelectorAll<HTMLElement>('[data-focusable][data-key]'))
      .find(el => el.getAttribute('data-key') === key) ?? null;
  }

  private railIndexOf(el: HTMLElement | null): number {
    const key = el?.closest<HTMLElement>('[data-rail-key]')?.dataset.railKey;
    return key === undefined ? -1 : this.rails.findIndex(rail => rail.key === key);
  }

  private tileFor(el: HTMLElement): HomeTile | null {
    const rail = this.rails[this.railIndexOf(el)];
    return rail?.tiles.find(tile => tile.id === el.dataset.itemId) ?? null;
  }

  // A focus that is gone (or never was) lands on the first title.
  private settleFocus(): void {
    if (this.current()) return;
    this.place(this.firstTile(), this.placementVia());
  }

  private placementVia(): Via | null {
    if (Focus.owner() !== this.focusScope) return null;
    return InputMode.current === 'keys' ? 'key' : 'pointer';
  }

  private place(el: HTMLElement | null, via: Via | null): void {
    const outer = this.pickVia;
    this.pickVia = via;
    try {
      this.nav.focus(el);
    } finally {
      this.pickVia = outer;
    }
  }

  private syncNav(): void {
    const el = this.current();
    if (el && el !== this.nav.focused) this.place(el, null);
  }

  private ringHidden(): boolean {
    const el = this.current();
    return !!el && Focus.owner() === this.focusScope && !FocusRing.deferred && !ringShown(el);
  }

  private request(key: string | null, via: Via | null): void {
    if (via === 'pointer' && Focus.owner() !== this.focusScope) {
      this.focusScope.focus(key, via);
      return;
    }
    if (via === null || Focus.owner() !== this.focusScope) {
      this.focusScope.track(key);
      return;
    }
    this.focusScope.focus(key, via);
    Focus.flush();
  }

  private onFocusChanged(el: HTMLElement | null): void {
    this.request(el?.getAttribute('data-key') ?? null, this.pickVia);
    if (!el) return;
    const tile = this.tileFor(el);
    if (tile) this.showHero(tile);
    this.loadNearRails();
  }

  // The focus scope's geometric reveal skips a title wholly below the
  // rails, so bring its rail (title included) and the title itself in.
  private reveal(key: string): boolean | null {
    const el = this.byKey(key);
    if (!el) return null;
    const now = Date.now();
    // A held key steps faster than a smooth scroll settles; each step jumps.
    const instant = now - this.lastRevealAt <= CONFIG.NAVIGATION.FOCUS_REPEAT_WINDOW_MS;
    this.lastRevealAt = now;
    const scroll = (node: HTMLElement, apply: () => void): void => {
      if (instant) withInstantScroll([node], apply);
      else apply();
    };
    let scrolled = false;
    const box = el.getBoundingClientRect();
    const track = el.parentElement;
    if (track?.classList.contains('catalog-rail-track')) {
      const view = track.getBoundingClientRect();
      const lead = Math.max(RAIL_EDGE_GUTTER, parseFloat(getComputedStyle(track).paddingLeft) || 0);
      let delta = 0;
      if (box.left < view.left + lead) delta = box.left - view.left - lead;
      else if (box.right + RAIL_EDGE_GUTTER > view.right) delta = box.right + RAIL_EDGE_GUTTER - view.right;
      if (Math.abs(delta) >= 1) {
        const target = track.scrollLeft + delta;
        scroll(track, () => { track.scrollLeft = target; });
        scrolled = true;
      }
    }
    const rails = el.closest<HTMLElement>('.catalog-rails');
    const rail = el.closest<HTMLElement>('.catalog-rail');
    if (rails && rail) {
      const view = rails.getBoundingClientRect();
      const r = rail.getBoundingClientRect();
      let delta = 0;
      // The first rail rests under the hero, as Home opens.
      if (rail === rails.querySelector('.catalog-rail')) delta = -rails.scrollTop;
      else if (r.top < view.top) delta = r.top - view.top;
      else if (r.bottom > view.bottom) delta = Math.min(r.bottom - view.bottom, r.top - view.top);
      if (Math.abs(delta) >= 1) {
        const target = rails.scrollTop + delta;
        scroll(rails, () => { rails.scrollTop = target; });
        scrolled = true;
      }
    }
    return scrolled ? true : null;
  }

  private showHero(tile: HomeTile): void {
    this.hero = tile;
    const hero = this.container.querySelector<HTMLElement>('.catalog-hero');
    const title = this.container.querySelector<HTMLElement>('.catalog-hero-title');
    if (title) title.textContent = tile.name;
    const bg = tile.poster ? tile.poster.replace(/["'()\\\s]/g, encodeURIComponent) : '';
    if (hero) hero.style.backgroundImage = bg ? `url('${bg}')` : 'none';
  }
}
