import { catalogRatingBadge } from './catalog-rating-badge';
import { cssUrlValue } from '../utils/css-url';
import { setHeroBackground } from '../utils/hero-transition';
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
import { collapseMovieVersions, latestMovieVersions } from '../utils/movie-versions';
import { lockBadge } from './parental-badge';
import { SEARCH_ICON, SEE_ALL_ICON } from './icons';
import { CONFIG } from '../config';
import { getLocale, t, tp } from '../i18n';
import { createLogger } from '../utils/logger';

const log = createLogger('Home');

// Category rails loaded ahead of the focused one.
const RAILS_AHEAD = 3;
// Rails drawn before the focus reaches them; more appear as it moves down.
const RAILS_DRAWN_MIN = 4;
// Matches the rail track's padding in catalog-view.css.
const RAIL_EDGE_GUTTER = 12;
const PLACEHOLDER_TILES = 8;

type HomeKind = 'vod' | 'series';
type RailState = 'pending' | 'loading' | 'loaded' | 'failed';

interface HomeTile {
  item: VodItem | SeriesItem;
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
  // Every title in the category, of which the rail shows the first few.
  total: number;
}

export interface HomeHandlers {
  onRevealTabBar: () => void;
  onBack: () => void;
  onOpenMovie: (account: PlaylistEntry, vod: VodItem) => void;
  onOpenSeries: (account: PlaylistEntry, series: SeriesItem) => void;
  // "See all" at a rail's end: the whole category in its own section.
  onOpenCategory: (account: PlaylistEntry, kind: HomeKind, categoryId: string) => void;
  // The search icon ahead of the tabs: movies and series only.
  onSearch: () => void;
}

export type { HomeKind };

// The Home section, one content type at a time: Movies and Series tabs over
// the hero, then that type's Continue Watching and every category as a rail
// ending in "See all". A title opens its detail in the Movies or Series
// section, as a Search result does.
export class Home {
  readonly focusScope: FocusScope;
  private readonly nav: SpatialNav;
  private account: PlaylistEntry | null = null;
  private kind: HomeKind = 'vod';
  private railsByKind: Record<HomeKind, HomeRail[]> = { vod: [], series: [] };
  private categoriesLoaded = false;
  private controller: AbortController | null = null;
  private generation = 0;
  private hero: HomeTile | null = null;
  private pickVia: Via | null = null;
  private lastRevealKey: string | null = null;
  private lastRevealAt = 0;
  private lastRevealInstant = false;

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
    this.lastRevealKey = null;
    this.lastRevealAt = 0;
    this.lastRevealInstant = false;
    this.railsByKind = { vod: this.continueRails(account, 'vod'), series: this.continueRails(account, 'series') };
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
    vodCategories.filter(visible('vod')).forEach(c => this.railsByKind.vod.push(this.categoryRail('vod', c)));
    seriesCategories.filter(visible('series'))
      .forEach(c => this.railsByKind.series.push(this.categoryRail('series', c)));
    // An account with no movies opens on its series.
    if (!this.railsByKind[this.kind].length && this.railsByKind[this.other()].length) this.kind = this.other();
    this.categoriesLoaded = true;
    this.loadNearRails();
    this.render();
    this.settleFocus();
  }

  // Back from a detail or the player: Continue Watching may have changed.
  refresh(): void {
    const account = this.account;
    if (!account) return;
    (['vod', 'series'] as HomeKind[]).forEach((kind) => {
      const categories = this.railsByKind[kind].filter(rail => rail.categoryId !== null);
      this.railsByKind[kind] = [...this.continueRails(account, kind), ...categories];
    });
    this.render();
    this.settleFocus();
  }

  // Leaving Home for another section: the next open rebuilds it.
  deactivate(): void {
    this.controller?.abort();
    this.controller = null;
    this.generation++;
    this.railsByKind = { vod: [], series: [] };
    this.hero = null;
    this.lastRevealKey = null;
    this.lastRevealAt = 0;
    this.lastRevealInstant = false;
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
      case 'up': {
        if (!this.nav.move('up')) {
          this.handlers.onRevealTabBar();
          return;
        }
        // Up from the rails lands on the shown tab; the search icon is a Left away.
        const landed = this.current();
        const tab = this.container.querySelector<HTMLElement>(`[data-home-kind-tab="${this.kind}"]`);
        if (landed?.hasAttribute('data-home-search') && !current?.closest('.home-kind-tabs') && tab) {
          this.nav.focus(tab, 'key');
        }
        return;
      }
      case 'down':
        this.nav.move('down');
        return;
      case 'left':
      case 'right': {
        // A rail's ends stop the focus rather than jump to another rail.
        const row = current?.closest<HTMLElement>('.catalog-rail-track, .home-kind-tabs') ?? null;
        this.nav.setRestrict(row);
        this.nav.move(action);
        this.nav.setRestrict(null);
        return;
      }
      case 'select': {
        if (!current) return;
        if (current.hasAttribute('data-home-search')) {
          this.handlers.onSearch();
          return;
        }
        if (current.dataset.homeKindTab) {
          this.nav.move('down');
          return;
        }
        const rail = this.rails[this.railIndexOf(current)];
        if (current.hasAttribute('data-see-all') && rail?.categoryId && this.account) {
          this.handlers.onOpenCategory(this.account, rail.kind, rail.categoryId);
          return;
        }
        this.tileFor(current)?.open();
        return;
      }
      case 'back':
        this.handlers.onBack();
        return;
      default:
        return;
    }
  }

  private continueRails(account: PlaylistEntry, kind: HomeKind): HomeRail[] {
    const resume = StorageService.getResumeList(account.id).filter(entry => !isResumeConcealed(entry));
    const tiles: HomeTile[] = [];
    if (kind === 'vod') {
      // One tile per film: the copy watched last, with its own place.
      latestMovieVersions(resume.filter(entry => entry.kind === 'vod'))
        .forEach(entry => tiles.push(this.resumeMovie(account, entry)));
    } else {
      const seen: Record<string, true> = {};
      for (const entry of resume) {
        const owner = entry.kind === 'episode' ? entry.watchlistOwner : undefined;
        if (!owner || seen[owner.itemId]) continue;
        seen[owner.itemId] = true;
        tiles.push(this.resumeSeries(account, entry));
      }
    }
    if (!tiles.length) return [];
    return [{
      key: `continue:${kind}`, kind, title: t(kind === 'vod' ? 'home.continueMovies' : 'home.continueSeries'),
      categoryId: null, state: 'loaded', tiles: tiles.slice(0, CONFIG.XTREAM.RAIL_ITEMS), total: tiles.length,
    }];
  }

  private get rails(): HomeRail[] { return this.railsByKind[this.kind]; }

  private other(): HomeKind { return this.kind === 'vod' ? 'series' : 'vod'; }

  // A tab takes effect as the focus lands on it, as the section menu does.
  private switchKind(kind: HomeKind): void {
    if (kind === this.kind) return;
    log.debug('Home type switched', 'event=home.kind', `kind=${kind}`);
    this.kind = kind;
    this.hero = null;
    this.render();
    this.loadNearRails();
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
      item: vod,
      id: vod.streamId, categoryId: vod.categoryId, name: vod.name, poster: vod.poster,
      open: () => this.handlers.onOpenMovie(account, vod),
    };
  }

  private seriesTile(account: PlaylistEntry, series: SeriesItem): HomeTile {
    return {
      item: series,
      id: series.seriesId, categoryId: series.categoryId, name: series.name, poster: series.poster,
      open: () => this.handlers.onOpenSeries(account, series),
    };
  }

  private categoryRail(kind: HomeKind, category: { id: string; name: string }): HomeRail {
    return {
      key: `${kind}:${category.id}`, kind, title: category.name, categoryId: category.id,
      state: 'pending', tiles: [], total: 0,
    };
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
      ? loadVodStreams(account, categoryId, signal).then(items => this.sorted('vod', collapseMovieVersions(items
        .filter(vod => this.itemVisible('vod', vod.categoryId || categoryId, vod.streamId, vod.name))).items)
        .map(vod => this.movieTile(account, vod)))
      : loadSeries(account, categoryId, signal).then(items => this.sorted('series', items
        .filter(series => this.itemVisible('series', series.categoryId || categoryId, series.seriesId, series.name)))
        .map(series => this.seriesTile(account, series)));
    tiles.then((loaded) => {
      if (generation !== this.generation) return;
      rail.tiles = loaded.slice(0, CONFIG.XTREAM.RAIL_ITEMS);
      rail.total = loaded.length;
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
    const shown = this.drawnRails();
    const hero = this.hero ?? shown.find(rail => rail.tiles.length)?.tiles[0] ?? null;
    const heroBg = hero ? cssUrlValue(hero.poster) : '';
    const empty = this.categoriesLoaded && !this.railsByKind.vod.length && !this.railsByKind.series.length;
    morph(this.container, html`
      <div class="catalog-view catalog-browse home-browse" data-nav-container>
        ${empty ? html`<p class="catalog-hint catalog-empty">${t('home.empty')}</p>` : html`
          <div class="catalog-hero" style="background-image: url('${heroBg}')">
            <div class="catalog-hero-prev" aria-hidden="true"></div>
            <div class="catalog-hero-scrim"></div>
          </div>
          <div class="catalog-rails">
            <div class="catalog-rails-spacer">
              <div class="home-kind-tabs" role="tablist">
                <button class="home-kind-tab home-search" data-focusable data-key="search" data-home-search
                        aria-label="${t('common.search')}">${raw(SEARCH_ICON)}</button>
                ${(['vod', 'series'] as HomeKind[]).map(kind => html`
                  <button class="home-kind-tab${kind === this.kind ? ' active' : ''}" role="tab"
                          aria-selected="${kind === this.kind ? 'true' : 'false'}" data-focusable
                          data-key="kind:${kind}" data-home-kind-tab="${kind}">${t(kind === 'vod' ? 'common.movies' : 'common.series')}</button>
                `)}
              </div>
              <div class="catalog-hero-body">
                <div class="catalog-hero-kicker">${this.kicker(hero)}</div>
                <h1 class="catalog-hero-title">${hero ? hero.name : t(this.kind === 'vod' ? 'common.movies' : 'common.series')}</h1>
              </div>
            </div>
            <div class="catalog-rails-body">
              ${shown.map(rail => this.railMarkup(rail))}
              ${this.categoriesLoaded ? '' : html`<p class="catalog-hint">${t('common.loading')}</p>`}
              ${this.categoriesLoaded && !shown.length ? html`<p class="catalog-hint">${t(
                this.kind === 'vod' ? 'catalog.noMovies' : 'catalog.noSeries')}</p>` : ''}
            </div>
          </div>
        `}
      </div>
    `);
  }

  // The rails up to a few past the focused one; the rest draw as it nears them.
  private drawnRails(): HomeRail[] {
    const live = this.rails.filter(rail => rail.state !== 'failed' && !(rail.state === 'loaded' && !rail.tiles.length));
    const focused = live.indexOf(this.rails[this.railIndexOf(this.current())]);
    return live.slice(0, Math.max(RAILS_DRAWN_MIN, focused + RAILS_AHEAD + 1));
  }

  // The tab already names the type; the kicker only marks a title to resume.
  private kicker(hero: HomeTile | null): string {
    return hero?.progress ? t('catalog.continueWatching') : '';
  }

  private railMarkup(rail: HomeRail): Safe {
    const tiles = rail.state === 'loaded'
      ? [...rail.tiles.map(tile => this.tileMarkup(rail, tile)), ...this.seeAllMarkup(rail)]
      : Array.from({ length: PLACEHOLDER_TILES }, (_, index) => html`
        <div class="catalog-tile catalog-tile-placeholder" data-key="pending:${rail.key}:${String(index)}" aria-hidden="true">
          <div class="catalog-poster-wrap"></div>
          <div class="catalog-tile-name">${raw('&nbsp;')}</div>
        </div>
      `);
    return html`
      <div class="catalog-rail" data-key="rail:${rail.key}" data-rail-key="${rail.key}" data-home-kind="${rail.kind}">
        <h2 class="catalog-rail-title">${rail.title}${rail.categoryId !== null && rail.state === 'loaded'
          ? html`<span class="home-rail-count">${String(rail.total)}</span>` : ''}</h2>
        <div class="catalog-rail-track" data-edge-scroll>${tiles}</div>
      </div>
    `;
  }

  // Every category rail ends in a way to the whole category.
  private seeAllMarkup(rail: HomeRail): Safe[] {
    if (rail.categoryId === null) return [];
    const count = tp(rail.kind === 'vod' ? 'catalog.movieCount' : 'catalog.seriesCount', rail.total);
    return [html`
      <div class="catalog-tile catalog-see-all" data-focusable data-see-all data-key="${rail.key}|all">
        <div class="catalog-poster-wrap catalog-see-all-card">
          ${raw(SEE_ALL_ICON)}
          <div class="catalog-see-all-label">${t('catalog.seeAll')}</div>
          <div class="catalog-see-all-count">${count}</div>
        </div>
      </div>
    `];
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
          : html`<div class="catalog-poster catalog-poster-empty">${tile.name.charAt(0)}</div>`}${raw(badge)}${catalogRatingBadge(tile.item)}${progress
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
    const kind = el.dataset.homeKindTab as HomeKind | undefined;
    if (kind) {
      this.switchKind(kind);
      return;
    }
    const tile = this.tileFor(el);
    if (tile) this.showHero(tile);
    const drawn = this.container.querySelectorAll('.catalog-rail').length;
    this.loadNearRails();
    if (this.drawnRails().length > drawn) this.render();
  }

  // The focus scope's geometric reveal skips a title wholly below the
  // rails, so bring its rail (title included) and the title itself in.
  private reveal(key: string): boolean | null {
    const el = this.byKey(key);
    if (!el) return null;
    const now = Date.now();
    const elapsed = now - this.lastRevealAt;
    if (key !== this.lastRevealKey) {
      // A held key steps faster than a smooth scroll settles; each step jumps.
      this.lastRevealInstant = this.lastRevealAt !== 0
        && elapsed >= 0
        && elapsed <= CONFIG.NAVIGATION.FOCUS_REPEAT_WINDOW_MS;
      this.lastRevealKey = key;
      this.lastRevealAt = now;
    } else if (elapsed < 0 || elapsed > CONFIG.NAVIGATION.FOCUS_REPEAT_WINDOW_MS) {
      // A later input that only reveals the same key scrolls smoothly again.
      this.lastRevealInstant = false;
    }
    const instant = this.lastRevealInstant;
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
    if (rails && el.closest('.home-kind-tabs') && rails.scrollTop >= 1) {
      scroll(rails, () => { rails.scrollTop = 0; });
      scrolled = true;
    }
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
    const kicker = this.container.querySelector<HTMLElement>('.catalog-hero-kicker');
    if (kicker) kicker.textContent = this.kicker(tile);
    if (hero) setHeroBackground(hero, tile.poster);
  }
}
