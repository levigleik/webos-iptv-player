// @vitest-environment jsdom
import { describe, it, expect, beforeEach, afterEach, vi, type Mock } from 'vitest';
import type { Action, PlaylistEntry } from '../types';
import { TabBar, SEARCH_INPUT_MAX_WIDTH } from './tab-bar';
import { Focus, Tier } from '../navigation/focus-scope';

type Handlers = ConstructorParameters<typeof TabBar>[0];

let onSwitch: Mock<Handlers['onSwitch']>;
let onEnter: Mock<Handlers['onEnter']>;
let onSearchQuery: Mock<Handlers['onSearchQuery']>;
let onSearchLeave: Mock<Handlers['onSearchLeave']>;
let onSearchClose: Mock<Handlers['onSearchClose']>;
let onSelectAccount: Mock<Handlers['onSelectAccount']>;
let onAccountMenuOpen: Mock<Handlers['onAccountMenuOpen']>;
let onAccountMenuClose: Mock<Handlers['onAccountMenuClose']>;
let onLockNow: Mock<Handlers['onLockNow']>;
let onBack: Mock<Handlers['onBack']>;
let bar: TabBar;

beforeEach(() => {
  document.body.innerHTML = '';
  document.body.className = '';
  onSwitch = vi.fn<Handlers['onSwitch']>();
  onEnter = vi.fn<Handlers['onEnter']>();
  onSearchQuery = vi.fn<Handlers['onSearchQuery']>();
  onSearchLeave = vi.fn<Handlers['onSearchLeave']>(() => true);
  onSearchClose = vi.fn<Handlers['onSearchClose']>();
  onSelectAccount = vi.fn<Handlers['onSelectAccount']>();
  onAccountMenuOpen = vi.fn<Handlers['onAccountMenuOpen']>();
  onAccountMenuClose = vi.fn<Handlers['onAccountMenuClose']>();
  onLockNow = vi.fn<Handlers['onLockNow']>();
  onBack = vi.fn<Handlers['onBack']>();
  bar = new TabBar({
    onSwitch, onEnter, onSearchQuery, onSearchLeave, onSearchClose, onSelectAccount, onAccountMenuOpen, onAccountMenuClose,
    onLockNow, onBack,
  });
  bar.setSections(true); // Xtream by default
  bar.setShown(true);
});

// Close any menu a test left open, so the document listeners each bar's
// switcher leaves behind stay inert in later tests.
afterEach(() => { bar.setShown(false); Focus.uninstall(); });

// Keys reach whichever scope owns them, as App routes them.
const press = (action: Action) => Focus.owner()?.handle(action) ?? false;
const items = () => Array.from(document.querySelectorAll('.tab-bar-item')).map((b) => b.textContent || b.getAttribute('aria-label'));
const focusedLabel = () => {
  Focus.flush();
  return document.querySelector('.tab-bar-item.focused')?.textContent ?? null;
};
const isOpen = () => !!document.querySelector('.tab-bar.tab-bar--open');

describe('TabBar', () => {
  it('renders the app title and the full section set for an Xtream account', () => {
    expect(bar.shown).toBe(true);
    expect(document.querySelector('.tab-bar-title')?.textContent).toBe('webOS IPTV Player');
    expect(items()).toEqual(['Search', 'Home', 'Movies', 'Series', 'Live', 'Guide', 'Settings']);
    expect(focusedLabel()).toBe(null); // shown but not focused → no ring
    expect(isOpen()).toBe(false);
    expect(document.body.classList.contains('tabbar-docked')).toBe(true);
  });

  it('reorders tabs from a stored order, keeping Search at the top', () => {
    bar.setTabOrder(['live', 'home', 'settings']);
    // Listed ids lead in that order; the rest keep their default places.
    expect(items()).toEqual(['Search', 'Live', 'Home', 'Settings', 'Movies', 'Series', 'Guide']);
  });

  it('marks the Guide and Search items with a color-key dot', () => {
    expect(document.querySelector('.tab-bar-item[data-section="epg"] .tab-bar-key-dot--red')).not.toBeNull();
    expect(document.querySelector('.tab-bar-item[data-section="search"] .tab-bar-key-dot--green')).not.toBeNull();
  });

  it('openSearch expands the inline search box like the magnifier', () => {
    bar.openSearch();
    Focus.flush();
    expect(bar.searchOpen).toBe(true);
    expect(onEnter).toHaveBeenCalledWith('search', 'key');
  });

  it('narrows the box to one section and gives the keys back to it on close', () => {
    const input = () => document.querySelector<HTMLInputElement>('.tab-bar-search-input')!;
    bar.openSearch('vod');
    expect(bar.searchScope).toBe('vod');
    expect(input().placeholder).toBe('Search movies…');
    expect(isOpen()).toBe(false); // the box alone, over the section
    input().dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape', bubbles: true }));
    expect(onSearchClose).toHaveBeenCalledTimes(1);
    expect(bar.focused).toBe(false);
    expect(isOpen()).toBe(false);

    bar.openSearch('catalog');
    expect(input().placeholder).toBe('Search movies and series…');
    input().dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape', bubbles: true }));
    bar.openSearch('series');
    expect(input().placeholder).toBe('Search series…');
    input().dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape', bubbles: true }));

    bar.openSearch('live');
    expect(input().placeholder).toBe('Search channels…');
    input().dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape', bubbles: true }));
    expect(bar.focused).toBe(false);

    // The menu's own search looks through movies and series and keeps the menu.
    bar.openSearch();
    expect(bar.searchScope).toBe('all');
    expect(input().placeholder).toBe('Search movies and series…');
    input().dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape', bubbles: true }));
    expect(bar.focused).toBe(true);
    expect(isOpen()).toBe(true);
  });

  it('renders only Live/Guide/Settings for an M3U-only account', () => {
    bar.setSections(false);
    expect(items()).toEqual(['Live', 'Guide', 'Settings']);
  });

  // Without a catalog, Search is Live's own channel search.
  it('opens Live\'s channel search for an M3U-only account without a Search tab', () => {
    bar.setSections(false);
    const input = () => document.querySelector<HTMLInputElement>('.tab-bar-search-input')!;
    bar.openSearch('live');
    Focus.flush();
    expect(bar.searchOpen).toBe(true);
    expect(onEnter).toHaveBeenCalledWith('search', 'key');
    expect(input().placeholder).toBe('Search channels…');
    input().dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape', bubbles: true }));
    expect(onSearchClose).toHaveBeenCalledTimes(1);
    expect(bar.focused).toBe(false);
    expect(items()).toEqual(['Live', 'Guide', 'Settings']);
  });

  it('hides the Guide tab when it is turned off, for Xtream and M3U-only alike', () => {
    bar.setGuideTab(false);
    expect(items()).toEqual(['Search', 'Home', 'Movies', 'Series', 'Live', 'Settings']);
    bar.setSections(false);
    expect(items()).toEqual(['Live', 'Settings']);
    bar.setGuideTab(true);
    expect(items()).toEqual(['Live', 'Guide', 'Settings']);
  });

  it('moves Down from Live straight to Settings while the Guide tab is hidden', () => {
    bar.setGuideTab(false);
    bar.focus();
    press('down');
    expect(focusedLabel()).toBe('Settings');
    expect(onSwitch).toHaveBeenLastCalledWith('settings');
  });

  it('keeps the Guide as the open section, with no tab marked, when the Red button opens it with its tab hidden', () => {
    bar.setGuideTab(false);
    bar.setActive('epg');
    expect(bar.activeSection).toBe('epg');
    expect(document.querySelector('.tab-bar-item.active')).toBeNull();
  });

  it('focus() opens the menu with the ring on the active section', () => {
    bar.focus();
    expect(bar.focused).toBe(true);
    expect(isOpen()).toBe(true);
    expect(focusedLabel()).toBe('Live');
    bar.blur();
    expect(isOpen()).toBe(false);
  });

  it('blur() gives up focus so later input is no longer captured', () => {
    bar.focus();
    expect(bar.focused).toBe(true);
    bar.blur();
    expect(bar.focused).toBe(false);
    // A subsequent action is inert (handleAction returns early when not focused).
    press('select');
    expect(onEnter).not.toHaveBeenCalled();
  });

  it('down/up switch the active section live and call onSwitch, staying focused', () => {
    bar.focus();
    press('down');
    expect(focusedLabel()).toBe('Guide');
    expect(bar.focused).toBe(true);
    expect(onSwitch).toHaveBeenLastCalledWith('epg');
    press('down');
    expect(onSwitch).toHaveBeenLastCalledWith('settings');
    press('up');
    expect(onSwitch).toHaveBeenLastCalledWith('epg');
    expect(bar.focused).toBe(true);
  });

  it('down from Live on an M3U account steps to Guide then Settings (no Movies/Series)', () => {
    bar.setSections(false);
    bar.focus();
    press('down');
    expect(onSwitch).toHaveBeenLastCalledWith('epg');
    press('down');
    expect(onSwitch).toHaveBeenLastCalledWith('settings');
  });

  it('select enters the active section and closes the menu', () => {
    bar.focus();
    press('down');   // → guide (live switch)
    press('select');
    expect(onEnter).toHaveBeenCalledWith('epg', 'key');
    expect(bar.focused).toBe(false);
    expect(isOpen()).toBe(false);
    expect(focusedLabel()).toBe(null);
  });

  it('back asks the host to step toward leaving, keeping the menu open', () => {
    bar.focus();
    press('back');
    expect(onBack).toHaveBeenCalledTimes(1);
    expect(onEnter).not.toHaveBeenCalled();
    expect(bar.focused).toBe(true);
    expect(isOpen()).toBe(true);
  });

  it('Right enters the shown section by key, whether or not the menu switched away and back', () => {
    bar.focus();
    press('right');
    expect(onEnter).toHaveBeenLastCalledWith('live', 'key');

    bar.focus();
    press('down');
    press('up');
    press('right');
    expect(onEnter).toHaveBeenLastCalledWith('live', 'key');
  });

  it('Up stops at Search, the top item, and Left does nothing', () => {
    bar.setActive('home');
    bar.focus();
    press('up');
    expect(focusedLabel()).toBe('Search');
    press('up');
    press('left');
    expect(bar.focused).toBe(true);
    expect(focusedLabel()).toBe('Search');
    expect(onSwitch).toHaveBeenCalledTimes(1);
    expect(onEnter).not.toHaveBeenCalled();
  });

  it('Right on Search expands the search box', () => {
    bar.setActive('home');
    bar.focus();
    press('up');
    press('right');
    expect(bar.searchOpen).toBe(true);
    expect(onEnter).toHaveBeenCalledWith('search', 'key');
  });

  it('ignores key input while not focused', () => {
    press('right');
    press('select');
    expect(onSwitch).not.toHaveBeenCalled();
    expect(onEnter).not.toHaveBeenCalled();
  });

  it('setShown(false) hides the bar, clears focus, and undocks', () => {
    bar.focus();
    bar.setShown(false);
    expect(bar.shown).toBe(false);
    expect(bar.focused).toBe(false);
    expect(document.body.classList.contains('tabbar-docked')).toBe(false);
    expect(document.querySelector('.tab-bar')?.classList.contains('tab-bar--hidden')).toBe(true);
  });

  it('clamps the active section to Live when switching to a set that lacks it', () => {
    bar.setActive('movies');
    bar.setSections(false); // M3U has no Movies
    bar.focus();
    expect(focusedLabel()).toBe('Live');
  });

  it('enters a tab on a pointer click by coordinate hit-test', () => {
    bar.init();
    const seriesBtn = document.querySelector('.tab-bar-item[data-section="series"]') as HTMLElement;
    seriesBtn.getBoundingClientRect = () =>
      ({ left: 200, top: 0, width: 100, height: 40, right: 300, bottom: 40, x: 200, y: 0, toJSON() {} }) as DOMRect;
    const origFromPoint = document.elementFromPoint;
    document.elementFromPoint = () => seriesBtn;
    document.dispatchEvent(new MouseEvent('click', { clientX: 250, clientY: 20, bubbles: true }));
    document.elementFromPoint = origFromPoint;
    expect(onEnter).toHaveBeenCalledWith('series', 'pointer');
    expect(bar.focused).toBe(false);
  });

  it('takes the keys when a content scope leaves to the left, and only while shown', () => {
    const view = document.createElement('div');
    document.body.appendChild(view);
    const content = Focus.register({ id: 'view.test', root: view, leaveFor: { left: 'tabbar' } });
    Focus.setBase(() => content);
    bar.setActive('settings');

    expect(content.leave('left')).toBe(true);
    expect(bar.focused).toBe(true);
    expect(Focus.owner()?.id).toBe('tabbar');
    expect(focusedLabel()).toBe('Settings');

    press('right');
    expect(Focus.owner()).toBe(content);
    bar.setShown(false);
    expect(content.leave('left')).toBe(false);
    expect(bar.focused).toBe(false);
  });

  describe('pointer at the left edge', () => {
    const moveTo = (clientX: number) => document.dispatchEvent(
      new CustomEvent('nav:pointermove', { detail: { clientX, clientY: 500 } }));
    let content: ReturnType<typeof Focus.register>;
    beforeEach(() => {
      bar.init();
      const view = document.createElement('div');
      document.body.appendChild(view);
      content = Focus.register({ id: 'view.test', root: view });
      Focus.setBase(() => content);
    });

    it('opens the menu on the active section', () => {
      moveTo(200);
      expect(bar.focused).toBe(false);
      moveTo(4);
      expect(bar.focused).toBe(true);
      expect(isOpen()).toBe(true);
      expect(focusedLabel()).toBe('Live');
    });

    it('leaves a prompt that holds the keys alone', () => {
      const prompt = document.createElement('div');
      document.body.appendChild(prompt);
      const scope = Focus.register({ id: 'prompt.test', root: prompt, restrict: 'self-only', tier: Tier.prompt });
      Focus.push(scope);
      moveTo(0);
      expect(bar.focused).toBe(false);
      expect(Focus.owner()).toBe(scope);
      Focus.pop(scope);
    });
  });

  describe('pointer hover on content', () => {
    const hover = (el: Element) => el.dispatchEvent(new CustomEvent('nav:hover', { bubbles: true }));
    let row: HTMLElement;
    let contentHover: Mock<(e: Event) => void>;
    beforeEach(() => {
      bar.init();
      const view = document.createElement('div');
      row = document.createElement('div');
      row.setAttribute('data-focusable', '');
      view.appendChild(row);
      document.body.appendChild(view);
      contentHover = vi.fn<(e: Event) => void>();
      view.addEventListener('nav:hover', contentHover);
      const content = Focus.register({ id: 'view.test', root: view });
      Focus.setBase(() => content);
    });

    it('releases the bar so the next key acts in the content', () => {
      const spy = vi.spyOn(console, 'log').mockImplementation(() => {});
      bar.focus();
      hover(row);
      const lines = spy.mock.calls.map((args) => args.join(' '));
      spy.mockRestore();
      expect(bar.focused).toBe(false);
      expect(focusedLabel()).toBe(null);
      expect(lines.find((l) => l.includes('event=tab_bar.blur'))).toContain('reason=hover');
      press('right');
      expect(onSwitch).not.toHaveBeenCalled();
    });

    it('releases the bar when a rail below starts edge scrolling from a gutter', () => {
      bar.focus();
      row.parentElement!.dispatchEvent(new CustomEvent('nav:edge-scroll', { bubbles: true }));
      expect(bar.focused).toBe(false);
      expect(contentHover).not.toHaveBeenCalled();
      press('right');
      expect(onSwitch).not.toHaveBeenCalled();
    });

    it('keeps the keys while the pointer moves on the bar', () => {
      bar.focus();
      hover(document.querySelector('.tab-bar-item')!);
      expect(bar.focused).toBe(true);
    });

    it('keeps the keys while the pointer moves on a prompt above the bar', () => {
      const prompt = document.createElement('div');
      const button = document.createElement('button');
      prompt.appendChild(button);
      document.body.appendChild(prompt);
      const scope = Focus.register({ id: 'prompt.test', root: prompt, restrict: 'self-only', tier: Tier.prompt });
      bar.focus();
      Focus.push(scope);
      hover(button);
      expect(bar.focused).toBe(true);
      expect(Focus.owner()).toBe(scope);
      Focus.pop(scope);
      expect(Focus.owner()?.id).toBe('tabbar');
    });

    it('hands the keys to a menu under the bar when the pointer moves on the view', () => {
      const menu = document.createElement('div');
      menu.appendChild(document.createElement('div'));
      document.body.appendChild(menu);
      const scope = Focus.register({ id: 'menu.test', root: menu, restrict: 'self-only', tier: Tier.overlay });
      Focus.push(scope);
      bar.focus();
      expect(Focus.owner()?.id).toBe('tabbar');
      hover(row);
      expect(bar.focused).toBe(false);
      expect(Focus.owner()).toBe(scope);
      // The hover outside the self-only scope must not reach the content.
      expect(contentHover).not.toHaveBeenCalled();
      press('right');
      expect(onSwitch).not.toHaveBeenCalled();
    });

    it('hands the keys to a scope under the bar when the pointer moves on it', () => {
      const menu = document.createElement('div');
      const item = document.createElement('div');
      menu.appendChild(item);
      document.body.appendChild(menu);
      const scope = Focus.register({ id: 'menu.test', root: menu, restrict: 'self-only', tier: Tier.overlay });
      Focus.push(scope);
      bar.focus();
      expect(Focus.owner()?.id).toBe('tabbar');
      hover(item);
      expect(bar.focused).toBe(false);
      expect(Focus.owner()).toBe(scope);
      press('right');
      expect(onSwitch).not.toHaveBeenCalled();

      bar.focus();
      hover(row);
      expect(bar.focused).toBe(false);
      expect(Focus.owner()).toBe(scope);
      expect(contentHover).not.toHaveBeenCalled();
    });

    it('keeps the keys in the open search box', () => {
      bar.setActive('search');
      bar.focus();
      press('select');
      hover(row);
      expect(bar.focused).toBe(true);
      expect(bar.searchOpen).toBe(true);
    });

    it('keeps the keys in the open account menu', () => {
      bar.setAccounts([{ id: 'a1', name: 'Alpha', url: 'http://host/a', source: 'xtream',
        xtream: { username: 'u', password: 'p' } }], 'a1');
      bar.setActive('settings');
      bar.focus();
      press('down');
      press('select');
      expect(bar.accountMenuOpen).toBe(true);
      hover(row);
      expect(bar.focused).toBe(true);
      expect(bar.accountMenuOpen).toBe(true);
    });
  });

  it('hands the keys back to the bar when the open account menu loses its accounts', () => {
    bar.setAccounts([
      { id: 'a1', name: 'Alpha', url: 'http://host/a', source: 'xtream', xtream: { username: 'u', password: 'p' } },
      { id: 'a2', name: 'Bravo', url: 'http://host/a', source: 'xtream', xtream: { username: 'u', password: 'p' } },
    ], 'a1');
    bar.setActive('settings');
    bar.focus();
    press('down');
    press('select');
    expect(bar.accountMenuOpen).toBe(true);
    expect(Focus.owner()?.id).toBe('tabbar.accounts');
    bar.setAccounts([], '');
    expect(bar.accountMenuOpen).toBe(false);
    expect(Focus.owner()?.id).toBe('tabbar');
    expect(onAccountMenuClose).toHaveBeenCalledWith('host', undefined);
    press('up');
    expect(onSwitch).toHaveBeenLastCalledWith('epg');
  });
});

describe('TabBar inline search', () => {
  const input = () => document.querySelector<HTMLInputElement>('.tab-bar-search-input');
  const expanded = () => !!document.querySelector('.tab-bar-search.expanded');

  it('Right after closing the box resumes the view it was opened over', () => {
    onSearchClose.mockImplementation(() => bar.setActive('movies'));
    bar.setActive('search');
    bar.focus();
    press('select');
    press('back');
    expect(bar.focused).toBe(true);
    expect(isOpen()).toBe(true);
    press('right');
    expect(onEnter).toHaveBeenLastCalledWith('movies', 'key');
  });

  it('slides the menu away while the box takes the typing', () => {
    bar.setActive('search');
    bar.focus();
    press('select');
    expect(bar.focused).toBe(true);
    expect(isOpen()).toBe(false);
  });

  it('Select on the Search tab expands the inline box (without switching views yet)', () => {
    bar.setActive('search');
    bar.focus();
    press('select');
    expect(expanded()).toBe(true);
    expect(onEnter).toHaveBeenCalledWith('search', 'key');
    expect(bar.focused).toBe(true);
  });

  it('typing in the box reports the query', () => {
    bar.setActive('search');
    bar.focus();
    press('select');
    const box = input()!;
    box.value = 'abc';
    box.dispatchEvent(new Event('input', { bubbles: true }));
    expect(onSearchQuery).toHaveBeenLastCalledWith('abc');
  });

  it('ArrowDown / Enter in the box hands off to the results and releases the bar', () => {
    bar.setActive('search');
    bar.focus();
    press('select');
    input()!.dispatchEvent(new KeyboardEvent('keydown', { key: 'ArrowDown', bubbles: true }));
    expect(onSearchLeave).toHaveBeenCalled();
    expect(bar.focused).toBe(false);
  });

  it('keeps the box focused when nothing below can take the handoff', () => {
    onSearchLeave.mockReturnValue(false);
    bar.setActive('search');
    bar.focus();
    press('select');
    input()!.dispatchEvent(new KeyboardEvent('keydown', { key: 'Enter', bubbles: true }));
    expect(onSearchLeave).toHaveBeenCalled();
    expect(bar.focused).toBe(true);
    expect(document.activeElement).toBe(input());
  });

  it('takes D-pad keys back into the box after its input lost DOM focus', () => {
    bar.setActive('search');
    bar.focus();
    press('select');
    input()!.blur();
    press('left');
    expect(document.activeElement).toBe(input());
    input()!.blur();
    press('down');
    expect(onSearchLeave).toHaveBeenCalled();
    expect(bar.focused).toBe(false);
  });

  it('Escape collapses the box and notifies close', () => {
    bar.setActive('search');
    bar.focus();
    press('select');
    const box = input()!;
    box.value = 'abc';
    box.dispatchEvent(new Event('input', { bubbles: true }));
    box.dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape', bubbles: true }));
    expect(expanded()).toBe(false);
    expect(onSearchClose).toHaveBeenCalled();
  });

  it('Back collapses the expanded box and notifies close, keeping the bar focused', () => {
    bar.setActive('search');
    bar.focus();
    press('select');
    expect(expanded()).toBe(true);
    press('back');
    expect(expanded()).toBe(false);
    expect(onSearchClose).toHaveBeenCalled();
    expect(bar.focused).toBe(true);
  });

  it('closeSearch() collapses the box from outside and notifies close', () => {
    bar.setActive('search');
    bar.focus();
    press('select');
    bar.closeSearch();
    expect(expanded()).toBe(false);
    expect(onSearchClose).toHaveBeenCalledTimes(1);
    bar.closeSearch();
    expect(onSearchClose).toHaveBeenCalledTimes(1);
  });

  describe('afterSearchExpanded()', () => {
    const transitionEnd = (propertyName: string) =>
      input()!.dispatchEvent(Object.assign(new Event('transitionend'), { propertyName }));

    beforeEach(() => {
      vi.useFakeTimers();
      bar.setActive('search');
      bar.focus();
      press('select');
    });
    afterEach(() => vi.useRealTimers());

    it('waits for the width slide to finish, once', () => {
      const done = vi.fn();
      bar.afterSearchExpanded(done);
      transitionEnd('opacity');
      expect(done).not.toHaveBeenCalled();
      transitionEnd('width');
      expect(done).toHaveBeenCalledTimes(1);
      vi.runAllTimers();
      expect(done).toHaveBeenCalledTimes(1);
    });

    it('falls back to a timer when no transition ends', () => {
      const done = vi.fn();
      bar.afterSearchExpanded(done);
      vi.advanceTimersByTime(319);
      expect(done).not.toHaveBeenCalled();
      vi.advanceTimersByTime(1);
      expect(done).toHaveBeenCalledTimes(1);
    });

    it('skips a box that closed, or one superseded by a later expand', () => {
      const first = vi.fn();
      bar.afterSearchExpanded(first);
      const second = vi.fn();
      bar.afterSearchExpanded(second);
      vi.runAllTimers();
      expect(first).not.toHaveBeenCalled();
      expect(second).toHaveBeenCalledTimes(1);

      const closed = vi.fn();
      bar.afterSearchExpanded(closed);
      bar.closeSearch();
      vi.runAllTimers();
      expect(closed).not.toHaveBeenCalled();
    });

    it('logs how each slide settled for tv.sh diag', () => {
      const spy = vi.spyOn(console, 'log').mockImplementation(() => {});
      bar.afterSearchExpanded(vi.fn());
      transitionEnd('width');
      bar.afterSearchExpanded(vi.fn());
      bar.closeSearch();
      vi.runAllTimers();
      const lines = spy.mock.calls.map((args) => args.join(' '));
      spy.mockRestore();
      expect(lines.find((l) => l.includes('event=search.box.expand.settled') && l.includes('source=transitionend')))
        .toContain('reason=run');
      expect(lines.find((l) => l.includes('event=search.box.collapsed'))).toContain('reason=dismiss');
      expect(lines.find((l) => l.includes('event=search.box.expand.settled') && l.includes('source=timeout')))
        .toContain('reason=stale');
    });
  });

  it('a second click on the magnifier collapses the box (toggle)', () => {
    bar.init();
    const icon = document.querySelector('.tab-bar-item[data-section="search"]') as HTMLElement;
    icon.getBoundingClientRect = () =>
      ({ left: 900, top: 0, width: 44, height: 44, right: 944, bottom: 44, x: 900, y: 0, toJSON() {} }) as DOMRect;
    const orig = document.elementFromPoint;
    document.elementFromPoint = () => icon;
    document.dispatchEvent(new MouseEvent('click', { clientX: 920, clientY: 20, bubbles: true }));
    expect(expanded()).toBe(true);
    document.dispatchEvent(new MouseEvent('click', { clientX: 920, clientY: 20, bubbles: true }));
    expect(expanded()).toBe(false);
    document.elementFromPoint = orig;
  });

  it('opens the box to its fixed width and hangs dropdowns from its settled edge', () => {
    bar.setActive('search');
    bar.focus();
    press('select'); // expands
    const box = document.querySelector<HTMLInputElement>('.tab-bar-search-input')!;
    expect(parseInt(box.style.width, 10)).toBe(SEARCH_INPUT_MAX_WIDTH);
    // Still sliding open: the anchor reads the target width, not the current one.
    box.getBoundingClientRect = () =>
      ({ left: 80, right: 200, top: 32, bottom: 92, width: 120, height: 60, x: 80, y: 32, toJSON() {} }) as DOMRect;
    expect(bar.searchAnchor()).toEqual({ right: 80 + SEARCH_INPUT_MAX_WIDTH, bottom: 92, width: SEARCH_INPUT_MAX_WIDTH });
  });
});

describe('TabBar account switcher', () => {
  const acct = (id: string, name: string): PlaylistEntry =>
    ({ id, name, url: 'http://host/a', source: 'xtream', xtream: { username: 'u', password: 'p' } });
  const A = [acct('a1', 'Alpha'), acct('a2', 'Bravo')];
  const avatar = () => { Focus.flush(); return document.querySelector<HTMLElement>('.account-avatar'); };

  it('shows the avatar at the foot of the menu when ≥1 Xtream account exists', () => {
    bar.setAccounts(A, 'a1');
    expect(avatar()?.textContent).toBe('A');
  });

  it('renders no avatar when there are no Xtream accounts', () => {
    bar.setAccounts([], '');
    expect(avatar()).toBe(null);
  });

  it('Down past Settings focuses the avatar without switching sections', () => {
    bar.setAccounts(A, 'a1');
    bar.setActive('settings');
    bar.focus();
    onSwitch.mockClear();
    press('down'); // Settings -> account
    expect(avatar()?.classList.contains('focused')).toBe(true);
    expect(onSwitch).not.toHaveBeenCalled();
  });

  it('Up off the avatar onto the shown section neither switches nor forgets it', () => {
    bar.setAccounts(A, 'a1');
    bar.setActive('settings');
    bar.focus();
    onSwitch.mockClear();
    press('down'); // Settings -> account
    expect(avatar()?.classList.contains('focused')).toBe(true);
    press('up'); // back onto Settings
    expect(focusedLabel()).toBe('Settings');
    expect(onSwitch).not.toHaveBeenCalled();
    press('right');
    expect(onEnter).toHaveBeenLastCalledWith('settings', 'key');
  });

  it('Down stops at the avatar, the last item', () => {
    bar.setAccounts(A, 'a1');
    bar.setActive('settings');
    bar.focus();
    onSwitch.mockClear();
    press('down'); // -> account
    press('down');
    expect(avatar()?.classList.contains('focused')).toBe(true);
    expect(onSwitch).not.toHaveBeenCalled();
  });

  it('Select on the avatar opens the menu; Select on a row fires onSelectAccount', () => {
    bar.setAccounts(A, 'a1');
    bar.setActive('settings');
    bar.focus();
    press('down'); // -> account
    press('select'); // open menu
    expect(document.querySelector('.account-menu')).not.toBe(null);
    press('down');   // highlight Bravo
    press('select'); // choose
    expect(onSelectAccount).toHaveBeenCalledWith('a2');
    expect(document.querySelector('.account-menu')).toBe(null);
  });

  describe('opened by pointer', () => {
    const realElementFromPoint = document.elementFromPoint;
    afterEach(() => { document.elementFromPoint = realElementFromPoint; });

    const clickOn = (el: HTMLElement) => {
      document.elementFromPoint = vi.fn(() => el);
      el.dispatchEvent(new MouseEvent('click', { bubbles: true }));
    };
    const logLines = (fn: () => void): string[] => {
      const spy = vi.spyOn(console, 'log').mockImplementation(() => {});
      fn();
      const lines = spy.mock.calls.map((args) => args.join(' '));
      spy.mockRestore();
      return lines;
    };

    it('a pointer click on the avatar takes input focus so D-pad drives the menu', () => {
      bar.setAccounts(A, 'a1');
      const lines = logLines(() => clickOn(avatar()!));
      expect(bar.accountMenuOpen).toBe(true);
      expect(bar.focused).toBe(true);
      // The open menu holds the ring; the avatar gets it back on close.
      expect(avatar()?.classList.contains('focused')).toBe(false);
      expect(document.querySelectorAll('.account-menu-item.focused')).toHaveLength(1);
      expect(lines.filter((l) => l.includes('event=account.menu.opened')).pop()).toContain('mode=pointer');
      press('down');   // highlight Bravo
      press('select'); // choose
      expect(onSelectAccount).toHaveBeenCalledWith('a2');
      expect(avatar()?.classList.contains('focused')).toBe(true);
    });

    it('Back after a pointer-opened menu closes it, then steps toward leaving', () => {
      bar.setAccounts(A, 'a1');
      bar.setActive('settings');
      clickOn(avatar()!);
      press('back'); // closes the menu; the bar stays on the avatar
      expect(bar.accountMenuOpen).toBe(false);
      expect(bar.focused).toBe(true);
      expect(onBack).not.toHaveBeenCalled();
      press('back');
      expect(onBack).toHaveBeenCalledTimes(1);
    });

    it('logs mode=pointer even when the D-pad already rests on the avatar', () => {
      bar.setAccounts(A, 'a1');
      bar.setActive('settings');
      bar.focus();
      press('down'); // -> account
      const lines = logLines(() => clickOn(avatar()!));
      expect(lines.filter((l) => l.includes('event=account.menu.opened')).pop()).toContain('mode=pointer');
    });

    it('a click on the content closes the menu and releases the bar, so its select is not swallowed', () => {
      bar.setAccounts(A, 'a1');
      clickOn(avatar()!);
      const poster = document.createElement('div');
      poster.setAttribute('data-focusable', '');
      document.body.appendChild(poster);
      const lines = logLines(() => clickOn(poster));
      expect(bar.accountMenuOpen).toBe(false);
      expect(bar.focused).toBe(false);
      expect(onAccountMenuClose).toHaveBeenCalledWith('outside', poster);
      expect(lines.filter((l) => l.includes('event=account.menu.closed')).pop()).toContain('reason=outside');
      // The global click handler's deferred select must not reopen the menu.
      press('select');
      expect(bar.accountMenuOpen).toBe(false);
    });

    it('a click on a spot that fires no select closes the menu but keeps the bar focused', () => {
      bar.setAccounts(A, 'a1');
      clickOn(avatar()!);
      const blank = document.createElement('div');
      document.body.appendChild(blank);
      const lines = logLines(() => clickOn(blank));
      expect(bar.accountMenuOpen).toBe(false);
      expect(bar.focused).toBe(true);
      expect(onAccountMenuClose).toHaveBeenCalledWith('blank', blank);
      expect(lines.filter((l) => l.includes('event=account.menu.closed')).pop()).toContain('reason=blank');
    });

    it('a click on a self-activating view\'s item releases the bar too', () => {
      bar.setAccounts(A, 'a1');
      clickOn(avatar()!);
      const list = document.createElement('div');
      list.setAttribute('data-self-activate', '');
      const row = document.createElement('div');
      row.setAttribute('data-focusable', '');
      list.appendChild(row);
      document.body.appendChild(list);
      clickOn(row);
      expect(bar.accountMenuOpen).toBe(false);
      expect(bar.focused).toBe(false);
      expect(onAccountMenuClose).toHaveBeenCalledWith('outside', row);
    });

    it('a click elsewhere on the bar closes the menu but keeps the bar focused', () => {
      bar.setAccounts(A, 'a1');
      clickOn(avatar()!);
      const title = document.querySelector<HTMLElement>('.tab-bar-title')!;
      const lines = logLines(() => clickOn(title));
      expect(bar.accountMenuOpen).toBe(false);
      expect(bar.focused).toBe(true);
      expect(onAccountMenuClose).toHaveBeenCalledWith('bar', title);
      expect(lines.filter((l) => l.includes('event=account.menu.closed')).pop()).toContain('reason=bar');
    });

    it('a magnifier click that collapses search keeps the bar focused', () => {
      // Like App: the bar's click listener registers before the switcher's.
      bar.setShown(false);
      Focus.uninstall();
      document.body.innerHTML = '';
      bar = new TabBar({
        onSwitch, onEnter, onSearchQuery, onSearchLeave, onSearchClose, onSelectAccount, onAccountMenuOpen,
        onAccountMenuClose, onLockNow, onBack,
      });
      bar.init();
      bar.setSections(true);
      bar.setShown(true);
      bar.setAccounts(A, 'a1');
      bar.setActive('search');
      bar.focus();
      press('select'); // expand search
      clickOn(avatar()!);
      clickOn(document.querySelector<HTMLElement>('.tab-bar-item[data-section="search"]')!);
      expect(bar.searchOpen).toBe(false);
      expect(bar.accountMenuOpen).toBe(false);
      expect(bar.focused).toBe(true);
    });

    it('a second click on the avatar closes the menu but keeps the bar focused', () => {
      bar.setAccounts(A, 'a1');
      clickOn(avatar()!);
      const lines = logLines(() => clickOn(avatar()!));
      expect(bar.accountMenuOpen).toBe(false);
      expect(bar.focused).toBe(true);
      expect(lines.filter((l) => l.includes('event=account.menu.closed')).pop()).toContain('reason=toggle');
    });
  });

  it('logs a D-pad open of the account menu as mode=key', () => {
    bar.setAccounts(A, 'a1');
    bar.setActive('settings');
    bar.focus();
    press('down');
    const spy = vi.spyOn(console, 'log').mockImplementation(() => {});
    press('select');
    const lines = spy.mock.calls.map((args) => args.join(' '));
    spy.mockRestore();
    expect(lines.filter((l) => l.includes('event=account.menu.opened')).pop()).toContain('mode=key');
  });

  it('hiding the bar drops search before its account menu closes', () => {
    bar.setAccounts(A, 'a1');
    bar.setActive('search');
    bar.focus();
    press('select');
    const avatar = document.querySelector<HTMLElement>('.account-avatar')!;
    document.elementFromPoint = vi.fn(() => avatar);
    avatar.dispatchEvent(new MouseEvent('click', { bubbles: true }));
    expect(bar.accountMenuOpen).toBe(true);
    let openAtClose: boolean | null = null;
    onAccountMenuClose.mockImplementation(() => { openAtClose = bar.searchOpen; });
    bar.setShown(false);
    expect(onAccountMenuClose).toHaveBeenCalledTimes(1);
    expect(openAtClose).toBe(false);
  });

  it('hiding the bar closes an open account menu', () => {
    bar.setAccounts(A, 'a1');
    bar.setActive('settings');
    bar.focus();
    press('down');
    press('select');
    expect(document.querySelector('.account-menu')).not.toBe(null);
    bar.setShown(false);
    bar.setShown(true);
    expect(document.querySelector('.account-menu')).toBe(null);
  });
});

describe('TabBar parental lock', () => {
  const lock = () => { Focus.flush(); return document.querySelector<HTMLElement>('[data-lock-now]'); };

  it('shows Lock now only during an unlock session, between Settings and the avatar', () => {
    expect(lock()).toBe(null);
    bar.setAccounts([{ id: 'a1', name: 'Alpha', url: 'http://host/a', source: 'xtream',
      xtream: { username: 'u', password: 'p' } }], 'a1');
    bar.setParentalSession(true);
    expect(lock()?.textContent).toBe('Lock now');

    bar.setActive('settings');
    bar.focus();
    onSwitch.mockClear();
    press('down');
    expect(lock()?.classList.contains('focused')).toBe(true);
    expect(onSwitch).not.toHaveBeenCalled();
    press('select');
    expect(onLockNow).toHaveBeenCalledTimes(1);

    press('down');
    Focus.flush();
    expect(document.querySelector('.account-avatar')?.classList.contains('focused')).toBe(true);

    bar.setParentalSession(false);
    expect(lock()).toBe(null);
  });
});
