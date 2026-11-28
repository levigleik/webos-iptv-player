import type { Action, PlaylistEntry, SearchScope } from '../types';
import { html, raw } from '../utils/dom';
import { morph } from '../utils/morph';
import { CONFIG } from '../config';
import { UNLOCK_ICON } from './icons';
import { AccountSwitcher, type AccountMenuCloseReason } from './account-switcher';

// `outside` is narrowed to a click on focusable content, which takes input and
// releases the bar's focus; `bar` is a click on the bar outside the avatar
// slot, `blank` one on nothing focusable.
export type TabBarAccountMenuCloseReason = AccountMenuCloseReason | 'bar' | 'blank';
import { t } from '../i18n';
import { createLogger } from '../utils/logger';
import { Focus, Tier, type FocusScope } from '../navigation/focus-scope';

// Cap for the expanded inline search box.
export const SEARCH_INPUT_MAX_WIDTH = 600;
// The pointer this close to the screen's left edge slides the menu out.
const EDGE_REVEAL_PX = 12;
// A little past the box's 260 ms width transition, in case transitionend never fires.
const SEARCH_EXPAND_FALLBACK_MS = 320;

const log = createLogger('TabBar');

type SearchCollapseReason = 'toggle' | 'back' | 'escape' | 'dismiss' | 'hidden' | 'section-change';

// The single source of truth for the sections: order, label, the view each maps
// to, and whether it needs an Xtream account.
export const SECTIONS = [
  { id: 'home', labelKey: 'nav.home', view: 'home', xtreamOnly: true },
  { id: 'movies', labelKey: 'nav.movies', view: 'movies', xtreamOnly: true },
  { id: 'series', labelKey: 'nav.series', view: 'series', xtreamOnly: true },
  { id: 'live', labelKey: 'nav.live', view: 'channels', xtreamOnly: false },
  { id: 'epg', labelKey: 'nav.epg', view: 'epg', xtreamOnly: false },
  { id: 'settings', labelKey: 'nav.settings', view: 'settings', xtreamOnly: false },
  { id: 'search', labelKey: 'nav.search', view: 'search', xtreamOnly: true },
] as const;

export type Section = typeof SECTIONS[number]['id'];
type SectionDef = typeof SECTIONS[number];

// Xtream accounts get the full set; M3U-only accounts have no VOD/series catalog
// for Search to look through, so they see Live, Guide and Settings only.
const FULL_SECTIONS: readonly SectionDef[] = SECTIONS;
const LITE_SECTIONS: readonly SectionDef[] = SECTIONS.filter((s) => !s.xtreamOnly);

// The tabs a viewer may reorder; Search stays at the top of the menu.
export const ORDERABLE_SECTIONS: readonly SectionDef[] = SECTIONS.filter((s) => s.id !== 'search');

// A stored order, repaired: unknown and repeated ids drop out, and a tab it
// lacks (one added since it was saved) keeps its default place at the end.
export function orderSections(order: readonly string[]): Section[] {
  const ids = ORDERABLE_SECTIONS.map((s) => s.id);
  const out: Section[] = [];
  for (const id of order) {
    const index = ids.indexOf(id as Section);
    if (index >= 0 && out.indexOf(ids[index]) < 0) out.push(ids[index]);
  }
  for (const id of ids) if (out.indexOf(id) < 0) out.push(id);
  return out;
}

// The section a view belongs to (null for the chromeless player / loading
// views, which own no tab).
export function sectionForView(view: string): Section | null {
  return SECTIONS.find((s) => s.view === view)?.id ?? null;
}

interface TabBarHandlers {
  onSwitch: (section: Section) => void;
  // `pointer`: a click on the tab, which the pointer still rests on.
  onEnter: (section: Section, via: 'key' | 'pointer') => void;
  // The search query changed (typed / cleared); the host shows the results view
  // over the current one only while the query is non-empty.
  onSearchQuery: (query: string) => void;
  // Enter / Down in the search box: hand focus to the results or recent
  // searches below; false when there is nothing to take it.
  onSearchLeave: () => boolean;
  // The search box was closed (Back / Escape / toggle): restore the view the
  // search was opened from.
  onSearchClose: () => void;
  // A different Xtream account was chosen in the avatar dropdown.
  onSelectAccount: (accountId: string) => void;
  // The avatar dropdown opened; overlays above the tab bar must give way.
  onAccountMenuOpen: () => void;
  // The avatar dropdown closed (picked, dismissed, or toggled).
  // `hit` is the element under a pointer click that closed it.
  onAccountMenuClose: (reason: TabBarAccountMenuCloseReason, hit?: Element) => void;
  // End a parental unlock session before it times out.
  onLockNow: () => void;
  // Back while the menu holds the keys: the step toward leaving the app.
  onBack: () => void;
}

const SECTION_ICONS: Record<Section, string> = {
  home: '<path d="M3 11l9-7 9 7v9a1 1 0 0 1-1 1h-5v-6H9v6H4a1 1 0 0 1-1-1z"/>',
  movies: '<rect x="3" y="3" width="18" height="18" rx="2"/><path d="M7 3v18M17 3v18M3 8h4M3 16h4M17 8h4M17 16h4"/>',
  series: '<rect x="2" y="7" width="20" height="14" rx="2"/><path d="M6 3h12"/>',
  live: '<rect x="3" y="7" width="18" height="13" rx="2"/><path d="M8 3l4 4 4-4"/>',
  epg: '<rect x="3" y="5" width="18" height="16" rx="2"/><path d="M3 10h18M8 3v4M16 3v4"/>',
  settings: '<path d="M4 7h10M18 7h2M4 17h2M10 17h10"/><circle cx="16" cy="7" r="2"/><circle cx="8" cy="17" r="2"/>',
  search: '<circle cx="11" cy="11" r="7"/><path d="M20 20l-4-4"/>',
};

function sectionIcon(id: Section): string {
  return `<svg viewBox="0 0 24 24" aria-hidden="true">${SECTION_ICONS[id]}</svg>`;
}

// Hidden side menu, docked on every section view (never on the player).
// Content owns focus by default; Left off a view's left edge, or Back at a
// section's root, opens the menu on the active section. Up/Down switch
// section live, Right/Select hand the keys back into the content, and Back
// in the menu is the step toward leaving the app. Search expands an input
// over the top of the content instead of switching.
export class TabBar {
  private el: HTMLElement | null = null;
  private handlers: TabBarHandlers;
  private sections: readonly SectionDef[] = FULL_SECTIONS;
  private hasXtream = true;
  private guideTab = true;
  private order: Section[] = orderSections([]);
  private _shown = false;   // docked & visible on the current view
  private _focused = false; // holds input focus (ring + key capture)
  private active: Section = 'live';
  private focusIndex = 0;
  private searchExpanded = false;
  private searchFor: SearchScope = 'all';
  private expandGeneration = 0;
  private expandStartedAt = 0;
  private searchBound = false;
  private switcher: AccountSwitcher | null = null;
  private accounts: PlaylistEntry[] = [];
  private selectedAccountId = '';
  private lockShown = false;
  // Playlist load progress, 0..1; null when no load is under way.
  private loadFraction: number | null = null;
  private readonly scope: FocusScope;

  constructor(handlers: TabBarHandlers) {
    this.handlers = handlers;
    this.scope = Focus.register({
      id: 'tabbar',
      root: () => this.el,
      restrict: 'self-first',
      tier: Tier.bar,
      when: () => this._shown,
      defaultKey: () => this.focusKey(),
      enterTo: 'default',
      onEnter: () => this.focus(),
      onAction: (action) => this.handleAction(action),
    });
  }

  get focused(): boolean { return this._focused; }
  get shown(): boolean { return this._shown; }
  // True while the inline search box is expanded (it overlays other views but
  // keeps Search active, so the host shouldn't re-sync the active tab then).
  get searchOpen(): boolean { return this.searchExpanded; }
  get accountMenuOpen(): boolean { return !!this.switcher?.menuOpen; }
  get activeSection(): Section { return this.active; }
  get searchScope(): SearchScope { return this.searchFor; }

  refresh(): void { this.render(); }

  private get accountShown(): boolean { return this.accounts.length > 0; }
  // Focus targets = the sections, then "Lock now" and the account avatar when present.
  private ringLength(): number {
    return this.sections.length + (this.lockShown ? 1 : 0) + (this.accountShown ? 1 : 0);
  }
  private onLock(): boolean { return this.lockShown && this.focusIndex === this.sections.length; }
  private onAccount(): boolean {
    return this.accountShown
      && this.focusIndex === this.sections.length + (this.lockShown ? 1 : 0);
  }
  private focusKey(): string {
    if (this.onLock()) return 'lock-now';
    if (this.onAccount()) return 'account-avatar';
    return this.sections[this.focusIndex]?.id ?? this.active;
  }

  // The bar owns the keys exactly while its scope is on the stack.
  private setFocused(focused: boolean): void {
    if (focused === this._focused) return;
    this._focused = focused;
    if (focused) Focus.push(this.scope);
    else Focus.pop(this.scope);
    this.syncOpen();
  }

  // The panel shows only while it holds the keys; typing in the search box
  // keeps them but slides the panel away from the box and its results.
  private syncOpen(): void {
    this.el?.classList.toggle('tab-bar--open', this._focused && !this.searchExpanded);
  }

  get open(): boolean { return this._focused && !this.searchExpanded; }

  // Shown while a parental PIN entry keeps locked content open.
  setParentalSession(active: boolean): void {
    if (this.lockShown === active) return;
    this.lockShown = active;
    if (this.focusIndex >= this.sections.length) {
      this.focusIndex = Math.max(0, this.sections.findIndex((s) => s.id === this.active));
    }
    if (this._shown) this.render();
  }

  setSections(hasXtream: boolean): void {
    this.hasXtream = hasXtream;
    this.applySections();
  }

  // The Red button still opens the Guide while its tab is hidden.
  setGuideTab(shown: boolean): void {
    if (shown === this.guideTab) return;
    this.guideTab = shown;
    this.applySections();
  }

  get hasGuideTab(): boolean { return this.guideTab; }

  // Whether the menu lists the section (Movies and Series need an Xtream source).
  hasSection(section: Section): boolean {
    return this.sections.some((s) => s.id === section);
  }

  setTabOrder(order: readonly string[]): void {
    const next = orderSections(order);
    if (next.join() === this.order.join()) return;
    this.order = next;
    this.applySections();
  }

  // The Green button's shortcut opens the box the magnifier opens; a
  // section's own search icon narrows it to that section, and closing it
  // hands the keys back there rather than to the menu.
  openSearch(scope: SearchScope = 'all'): void {
    if (!this._shown || this.searchExpanded) return;
    this.expandSearch('key', scope);
  }

  private applySections(): void {
    const base = this.hasXtream ? FULL_SECTIONS : LITE_SECTIONS;
    const rank = (s: SectionDef): number => s.id === 'search' ? -1 : this.order.indexOf(s.id);
    this.sections = (this.guideTab ? base : base.filter((s) => s.id !== 'epg'))
      .slice().sort((a, b) => rank(a) - rank(b));
    if (!this.sections.some((s) => s.id === this.active) && this.active !== 'epg') this.active = 'live';
    this.focusIndex = Math.max(0, this.sections.findIndex((s) => s.id === this.active));
    if (this._shown) this.render();
  }

  setAccounts(accounts: PlaylistEntry[], selectedId: string): void {
    this.accounts = accounts;
    this.selectedAccountId = selectedId;
    // If the avatar just disappeared while focused on it, park focus on the active tab.
    if (!this.accountShown && this.focusIndex >= this.sections.length + (this.lockShown ? 1 : 0)) {
      this.focusIndex = Math.max(0, this.sections.findIndex((s) => s.id === this.active));
    }
    this.switcher?.setAccounts(accounts, selectedId);
    if (this._shown) this.render();
  }

  // A playlist still arriving shows its progress along the bar's lower edge.
  setLoadProgress(fraction: number): void {
    const starting = this.loadFraction === null;
    this.loadFraction = Math.max(starting ? 0 : this.loadFraction!, Math.min(1, fraction));
    if (starting) this.render();
    this.paintLoadProgress(starting);
  }

  endLoadProgress(): void {
    if (this.loadFraction === null) return;
    this.loadFraction = null;
    this.render();
  }

  setShown(v: boolean): void {
    this._shown = v;
    if (!v) {
      this.setFocused(false);
      // Search first: closing the menu must not reopen recent searches.
      if (this.searchExpanded) this.dropSearch('hidden');
      this.switcher?.closeMenu();
    }
    document.body.classList.toggle('tabbar-docked', v);
    if (v) { this.ensureEl(); this.render(); }
    this.el?.classList.toggle('tab-bar--hidden', !v);
  }

  setActive(section: Section): void {
    if (section !== 'search' && this.searchExpanded) this.dropSearch('section-change');
    this.active = section;
    this.focusIndex = Math.max(0, this.sections.findIndex((s) => s.id === section));
    if (this._shown) this.render();
  }

  // Collapse the inline box's DOM back to width 0 when search is left via a route
  // other than collapseSearch() (switching section, hiding the bar), so the next
  // expand animates from 0 again instead of popping open.
  private dropSearch(reason: SearchCollapseReason): void {
    log.debug('Search box collapsed', 'event=search.box.collapsed', `reason=${reason}`);
    this.searchExpanded = false;
    this.resetSearchInput();
  }

  private resetSearchInput(): void {
    const input = this.el?.querySelector<HTMLInputElement>('.tab-bar-search-input');
    if (input) { input.style.width = ''; input.value = ''; input.blur(); }
  }

  // Fill the expanded search box from outside (a recent search was picked).
  setSearchQuery(query: string): void {
    const input = this.el?.querySelector<HTMLInputElement>('.tab-bar-search-input');
    if (input) input.value = query;
  }

  // Where a dropdown hangs from the expanded search box. Read from the target
  // width, since the box may still be sliding open from its left edge.
  searchAnchor(): { right: number; bottom: number; width: number } | null {
    const input = this.el?.querySelector<HTMLInputElement>('.tab-bar-search-input');
    if (!this.searchExpanded || !input) return null;
    const rect = input.getBoundingClientRect();
    const inputWidth = parseFloat(input.style.width) || rect.width;
    return { right: rect.left + inputWidth, bottom: rect.bottom, width: inputWidth };
  }

  // Move input focus onto the bar (D-pad Up from a view's top row).
  focus(): void {
    if (!this._shown) return;
    this.setFocused(true);
    this.focusIndex = Math.max(0, this.sections.findIndex((s) => s.id === this.active));
    this.render();
    if (this.active === 'search' && this.searchExpanded) {
      this.el?.querySelector<HTMLInputElement>('.tab-bar-search-input')?.focus();
    }
  }

  private dropFocus(): void {
    this.setFocused(false);
    this.render();
  }

  // Give up input focus from outside (e.g. the host navigated into content via
  // the pointer, which doesn't route through the bar). Without this, a stale
  // `_focused` makes handleKey route later input into the bar and swallow it.
  blur(): void {
    this.el?.querySelector<HTMLInputElement>('.tab-bar-search-input')?.blur();
    if (this._focused) this.dropFocus();
  }

  init(): void {
    // The hidden menu slides out under a pointer that reaches the left edge,
    // unless a prompt or dropdown holds the keys.
    document.addEventListener('nav:pointermove', (e: Event) => {
      const at = (e as CustomEvent<{ clientX: number }>).detail;
      if (!at || at.clientX > EDGE_REVEAL_PX || !this._shown || this._focused) return;
      if (Focus.owner() !== Focus.base()) return;
      log.debug('Menu opened at the edge', 'event=tab_bar.open', 'via=pointer');
      this.focus();
    });
    // Enter a tab (or expand search) by hit-testing the item under the pointer.
    document.addEventListener('click', (e: MouseEvent) => {
      if (!this._shown) return;
      const hit = document.elementFromPoint(e.clientX, e.clientY);
      if (hit?.closest('[data-lock-now]')) {
        this.dropFocus();
        this.handlers.onLockNow();
        // The click took focus from the open box; give the remote back to it.
        if (this.searchExpanded) this.focus();
        return;
      }
      const item = hit?.closest<HTMLElement>('.tab-bar-item');
      if (!item || !item.dataset.section) return;
      const section = item.dataset.section as Section;
      if (section === 'search') {
        // Toggle: a second click on the magnifier slides the box back in.
        if (this.searchExpanded) this.collapseSearch('toggle');
        else this.expandSearch('pointer');
        return;
      }
      this.active = section;
      this.focusIndex = Math.max(0, this.sections.findIndex((s) => s.id === section));
      this.dropFocus();
      this.handlers.onEnter(section, 'pointer');
    });
    // The pointer on the scope below or on the shown view hands the keys
    // below; left with the bar, the next key would switch section from under
    // it. The open search box keeps them, so typing is not cut off, and so
    // does anything above the bar. KeyHandler sends no hover for content
    // moving under a resting pointer.
    document.addEventListener('nav:hover', (e: Event) => {
      if (this.hoverReleasesTo(e)) this.releaseOnHover();
    });
    // Edge scrolling a rail below works the content as a hover would, even
    // from a gutter that has nothing to hover.
    document.addEventListener('nav:edge-scroll', (e: Event) => {
      if (this.hoverReleasesTo(e)) this.releaseOnHover();
    });
    // A self-only scope below, such as the Guide's open group menu, still
    // takes the keys, but a hover outside it stays out of the content, as
    // that scope's own hover gate would keep it. The capture phase runs
    // this before the content's listeners (and, registered first,
    // FocusRing's hover mark). The open account menu keeps the keys over
    // that scope too, and is not modal itself, so it keeps the same gate.
    document.addEventListener('nav:hover', (e: Event) => {
      if (this.blocksHoverUnderMenu(e)) {
        e.stopImmediatePropagation();
        return;
      }
      const under = this.hoverReleasesTo(e);
      if (!under?.modal || under.root()?.contains(e.target as Node)) return;
      e.stopImmediatePropagation();
      this.releaseOnHover();
    }, true);
  }

  // The scope a hover on `e.target` hands the bar's keys to, if any.
  private hoverReleasesTo(e: Event): FocusScope | null {
    if (!this._focused || this.searchExpanded || Focus.owner() !== this.scope) return null;
    const target = e.target;
    if (!(target instanceof Node) || this.el?.contains(target)) return null;
    const under = Focus.ownerWithout(this.scope);
    if (!under?.root()?.contains(target) && !Focus.base()?.root()?.contains(target)) return null;
    return under;
  }

  private blocksHoverUnderMenu(e: Event): boolean {
    const menu = this.switcher?.menuScope;
    if (!menu || Focus.owner() !== menu) return false;
    const target = e.target;
    if (!(target instanceof Node) || this.el?.contains(target)) return false;
    const under = Focus.ownerWithout(menu, this.scope);
    return !!under?.modal && !under.root()?.contains(target);
  }

  private releaseOnHover(): void {
    log.debug('Tab bar released', 'event=tab_bar.blur', 'reason=hover');
    this.blur();
  }

  handleAction(action: Action): void {
    if (!this._focused) return;
    if (this.searchExpanded) {
      // Reached only when the input lost DOM focus (e.g. to a pointer click),
      // since the global handler leaves keys typed into it alone.
      if (action === 'back') this.collapseSearch('back');
      else if (action === 'down' || action === 'select') this.leaveSearchInput();
      else this.el?.querySelector<HTMLInputElement>('.tab-bar-search-input')?.focus();
      return;
    }
    switch (action) {
      case 'up':
        if (this.focusIndex > 0) {
          this.focusIndex--;
          this.afterMove();
        }
        break;
      case 'down':
        if (this.focusIndex < this.ringLength() - 1) {
          this.focusIndex++;
          this.afterMove();
        }
        break;
      case 'select':
        if (this.onLock()) {
          this.handlers.onLockNow();
        } else if (this.onAccount()) {
          this.switcher?.openMenu('key');
        } else if (this.sections[this.focusIndex].id === 'search') {
          this.expandSearch('key');
        } else {
          this.enterActive();
        }
        break;
      case 'right':
        if (this.onAccount()) this.switcher?.openMenu('key');
        else if (!this.onLock() && this.sections[this.focusIndex].id === 'search') this.expandSearch('key');
        else this.enterActive();
        break;
      case 'back':
        this.handlers.onBack();
        break;
      default:
        break; // Left: the menu is the leftmost thing on screen.
    }
  }

  private enterActive(): void {
    this.dropFocus();
    this.handlers.onEnter(this.active, 'key');
  }

  // Moving onto a section switches it live; moving onto the avatar or the
  // lock only re-renders.
  private afterMove(): void {
    if (this.onAccount() || this.onLock()) this.render();
    else this.commitSwitch();
  }

  private commitSwitch(): void {
    // Back onto the shown section from the avatar or the lock: nothing to switch.
    if (this.sections[this.focusIndex].id === this.active) {
      this.render();
      return;
    }
    this.active = this.sections[this.focusIndex].id;
    this.render();
    this.handlers.onSwitch(this.active);
  }

  // Expand the inline search box: slide it out from the magnifier toward
  // Settings and focus it. The host keeps the current view; results only appear
  // (over it) once a query is typed.
  private expandSearch(mode: 'key' | 'pointer', scope: SearchScope = 'all'): void {
    log.debug('Search box expanded', 'event=search.box.expanded', `mode=${mode}`, `scope=${scope}`);
    this.searchFor = scope;
    this.active = 'search';
    // Live opens the box even where the menu lists no Search.
    this.focusIndex = Math.max(0, this.sections.findIndex((s) => s.id === 'search'));
    this.searchExpanded = true;
    this.setFocused(true);
    this.render();
    const input = this.el?.querySelector<HTMLInputElement>('.tab-bar-search-input');
    if (input) {
      input.value = '';
      this.setSearchWidth(input);
    }
    this.expandStartedAt = Date.now();
    // After sizing the box, so the host can hang recent searches from it.
    this.handlers.onEnter('search', mode); // host remembers the current view + preps results
    input?.focus();
  }

  closeSearch(): void {
    if (this.searchExpanded) this.collapseSearch('dismiss');
  }

  // Run once the box has finished sliding open, so nothing else competes with
  // the slide for frames; skipped if the box closed meanwhile.
  afterSearchExpanded(callback: () => void): void {
    const input = this.el?.querySelector<HTMLInputElement>('.tab-bar-search-input');
    const generation = ++this.expandGeneration;
    // Timed from the width change, so synchronous prep before this call counts.
    const startedAt = this.expandStartedAt || Date.now();
    const delayMs = Date.now() - startedAt;
    let done = false;
    const finish = (source: 'transitionend' | 'timeout'): void => {
      if (done) return;
      done = true;
      clearTimeout(timer);
      input?.removeEventListener('transitionend', onEnd);
      const current = generation === this.expandGeneration && this.searchExpanded;
      log.debug(
        'Search box slide settled',
        'event=search.box.expand.settled',
        `source=${source}`,
        `elapsedMs=${String(Date.now() - startedAt)}`,
        `delayMs=${String(delayMs)}`,
        `timeoutMs=${String(SEARCH_EXPAND_FALLBACK_MS)}`,
        `generation=${String(generation)}`,
        `reason=${current ? 'run' : 'stale'}`,
      );
      if (current) callback();
    };
    const onEnd = (e: TransitionEvent): void => {
      if (e.propertyName === 'width') finish('transitionend');
    };
    input?.addEventListener('transitionend', onEnd);
    const timer = window.setTimeout(() => finish('timeout'), Math.max(0, SEARCH_EXPAND_FALLBACK_MS - delayMs));
  }

  private collapseSearch(reason: SearchCollapseReason): void {
    log.debug('Search box collapsed', 'event=search.box.collapsed', `reason=${reason}`);
    this.searchExpanded = false;
    const input = this.el?.querySelector<HTMLInputElement>('.tab-bar-search-input');
    if (input) { input.value = ''; input.style.width = ''; input.blur(); }
    // From the menu, the bar keeps the keys over the restored view, which
    // Down resumes; a section's own search gives them back to the section.
    this.setFocused(this.searchFor === 'all');
    this.render();
    this.handlers.onSearchClose();
  }

  // Slide the input open over the top of the content.
  private setSearchWidth(input: HTMLInputElement): void {
    input.style.width = `${SEARCH_INPUT_MAX_WIDTH}px`;
  }

  private searchPlaceholder(): string {
    if (this.searchExpanded && this.searchFor === 'catalog') return t('search.catalog');
    if (this.searchExpanded && this.searchFor === 'vod') return t('search.movies');
    if (this.searchExpanded && this.searchFor === 'series') return t('search.series');
    if (this.searchExpanded && this.searchFor === 'live') return t('search.channels');
    return t('search.catalog');
  }

  private ensureEl(): void {
    if (this.el) return;
    this.el = document.createElement('div');
    this.el.className = 'tab-bar';
    // Self-activates on click (its own handler is the "OK" action); mark so the
    // global click handler skips this subtree (covers the account switcher slot).
    this.el.setAttribute('data-self-activate', '');
    document.body.appendChild(this.el);
  }

  private render(): void {
    if (!this.el) return;
    this.syncOpen();
    morph(this.el, html`
      <div class="tab-bar-scrim" data-key="scrim" aria-hidden="true"></div>
      <div class="tab-bar-inner" data-key="panel" data-nav-container>
        <span class="tab-bar-title">${CONFIG.APP_NAME}</span>
        ${this.sections.map((s) => {
          const activeCls = s.id === this.active ? 'active' : '';
          // A remote color button opens the Guide (Red) or Search (Green) from anywhere.
          const dot = s.id === 'epg' ? 'red' : s.id === 'search' ? 'green' : '';
          return html`
          <button class="tab-bar-item tab-bar-tab ${activeCls}"
                  data-key="${s.id}" data-section="${s.id}" aria-label="${t(s.labelKey)}">${raw(sectionIcon(s.id))}<span class="tab-bar-label">${t(s.labelKey)}</span>${
            dot ? html`<span class="tab-bar-key-dot tab-bar-key-dot--${dot}" aria-hidden="true"></span>` : ''}</button>
        `;
        })}
        <div class="tab-bar-spacer"></div>
        ${this.lockShown ? html`
          <button class="tab-bar-item tab-bar-lock"
                  data-key="lock-now" data-lock-now>${raw(UNLOCK_ICON)}<span>${t('parental.lockNow')}</span></button>
        ` : ''}
        <div class="tab-bar-account" data-key="account-slot" data-morph-preserve></div>
      </div>
      <div class="tab-bar-search ${this.searchExpanded ? 'expanded' : ''}" data-key="search-slot" data-morph-preserve></div>
      <div class="tab-bar-progress ${this.loadFraction === null ? '' : 'active'}"
           data-key="load-progress" data-morph-preserve></div>
    `);
    this.mountSearch();
    this.mountAccount();
    this.paintLoadProgress(false);
    if (!this._focused) return;
    this.scope.focus(this.focusKey(), 'key');
    // The box's caret marks where the keys go.
    if (this.searchExpanded) this.scope.conceal();
  }

  // The search slot's input is owned here (preserved from morph): build it
  // once, then keep its placeholder in sync.
  private mountSearch(): void {
    const wrap = this.el?.querySelector<HTMLElement>('.tab-bar-search');
    if (!wrap) return;
    let input = wrap.querySelector<HTMLInputElement>('.tab-bar-search-input');
    if (!input) {
      input = document.createElement('input');
      input.type = 'text';
      input.className = 'tab-bar-search-input';
      input.setAttribute('aria-label', t('common.search'));
      wrap.appendChild(input);
      if (!this.searchBound) { this.bindSearchInput(input); this.searchBound = true; }
    }
    input.placeholder = this.searchPlaceholder();
  }

  // The fill keeps its last width while the bar fades out; a new load jumps
  // it back to the start instead of sliding there.
  private paintLoadProgress(jump: boolean): void {
    const track = this.el?.querySelector<HTMLElement>('.tab-bar-progress');
    if (!track || this.loadFraction === null) return;
    let fill = track.firstElementChild as HTMLElement | null;
    if (!fill) {
      fill = document.createElement('div');
      fill.className = 'tab-bar-progress-fill';
      track.appendChild(fill);
    }
    if (jump) {
      fill.style.transition = 'none';
      fill.style.transform = `scaleX(${this.loadFraction})`;
      void fill.offsetWidth;
      fill.style.transition = '';
      return;
    }
    fill.style.transform = `scaleX(${this.loadFraction})`;
  }

  // Release DOM focus so d-pad/OK reach what is below; stay in the box when
  // nothing there can take focus.
  private leaveSearchInput(): void {
    this.setFocused(false);
    this.el?.querySelector<HTMLInputElement>('.tab-bar-search-input')?.blur();
    if (!this.handlers.onSearchLeave()) this.focus();
  }

  private bindSearchInput(input: HTMLInputElement): void {
    input.addEventListener('input', () => {
      this.handlers.onSearchQuery(input.value);
    });
    // The global key handler ignores INPUT keydowns, so the box owns Enter/Down
    // (blur + hand off to the results) and Escape (collapse + clear).
    input.addEventListener('keydown', (e: KeyboardEvent) => {
      if (e.key === 'Enter' || e.key === 'ArrowDown') {
        e.preventDefault();
        this.leaveSearchInput();
      } else if (e.key === 'Escape') {
        e.preventDefault();
        this.collapseSearch('escape');
      }
    });
  }

  // The account slot's DOM is owned by the AccountSwitcher (preserved across
  // morph). Create it once, then keep its accounts in sync. The open menu is
  // a scope above the bar that keeps the keys but not the hover below it;
  // closing it hands the keys back below.
  private mountAccount(): void {
    const slot = this.el?.querySelector<HTMLElement>('.tab-bar-account');
    if (!slot) return;
    if (!this.switcher) {
      this.switcher = new AccountSwitcher(slot, {
        onSelect: (id) => this.handlers.onSelectAccount(id),
        onMenuOpen: (mode) => {
          log.debug('Account menu opened', 'event=account.menu.opened', `mode=${mode}`);
          // A pointer click opens the menu without routing through the bar:
          // its keys come back to the avatar when the menu closes.
          if (!this._focused || !this.onAccount()) {
            this.el?.querySelector<HTMLInputElement>('.tab-bar-search-input')?.blur();
            this.focusIndex = this.sections.length + (this.lockShown ? 1 : 0);
            this.setFocused(true);
            this.render();
          }
          this.handlers.onAccountMenuOpen();
        },
        onMenuClose: (reason, hit) => {
          // A click on focusable content moves the user there, so the bar lets
          // the keys go with it; any other click leaves them on the avatar.
          let effective: TabBarAccountMenuCloseReason = reason;
          if (reason === 'outside') {
            if (hit && this.el?.contains(hit)) effective = 'bar';
            else if (!hit || !hit.closest('[data-focusable]')) effective = 'blank';
          }
          log.debug('Account menu closed', 'event=account.menu.closed', `reason=${effective}`);
          if (effective === 'outside' && this._focused) this.dropFocus();
          this.handlers.onAccountMenuClose(effective, hit);
        },
      }, 'tabbar.accounts');
      this.switcher.init();
    }
    this.switcher.setAccounts(this.accounts, this.selectedAccountId);
  }
}
