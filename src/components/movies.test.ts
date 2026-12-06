// @vitest-environment jsdom
import { describe, it, expect, beforeEach, afterEach, vi } from 'vitest';
import type { Action, PlaylistEntry, ResumeEntry, VodItem, WatchlistEntry, WatchlistKind } from '../types';
import type { CatalogSortPreference } from '../utils/catalog-sort';

const { catalogMock, storageMock, watchlistState, toastMock, tmdbMock, mp4Mock } = vi.hoisted(() => {
  const watchlistState = {
    entries: [] as WatchlistEntry[],
    marks: {} as Record<string, { watched?: boolean; hidden?: boolean }>,
  };
  return {
    catalogMock: {
      loadVodCategories: vi.fn(), loadVodStreams: vi.fn(), loadVodInfo: vi.fn(),
      loadRelatedMovies: vi.fn(async (): Promise<VodItem[] | null> => null),
      loadMovieNamesakes: vi.fn(async (): Promise<VodItem[] | null> => null),
    },
    mp4Mock: { vodMayStutter: vi.fn(async (_accountId: string, _itemId: string, _url: string): Promise<boolean | null> => null) },
    tmdbMock: {
      isConfigured: vi.fn(() => false),
      similarMovies: vi.fn(async (_id: string, _lookup?: unknown) => [] as unknown[]),
      movieCast: vi.fn(async (_id: string, _lookup?: unknown) => [] as unknown[]),
      overview: vi.fn(async (_kind: 'movie' | 'tv', _id: string) => ''),
    },
    watchlistState,
    storageMock: {
      getCatalogSort: vi.fn((): CatalogSortPreference => ({ by: 'default', direction: 'asc' })),
      getHideArabic: vi.fn(() => false),
      setCatalogSort: vi.fn((_kind: 'vod' | 'series', _sort: CatalogSortPreference) => true),
      getResumeList: vi.fn(() => [] as unknown[]),
      catalogMarkIds: vi.fn((_accountId: string, kind: string, flag: 'watched' | 'hidden') =>
        new Set(Object.keys(watchlistState.marks)
          .filter(key => key.split('|')[0] === kind && watchlistState.marks[key][flag])
          .map(key => key.split('|')[1]))),
      setCatalogMark: vi.fn((_accountId: string, kind: string, itemId: string,
        flags: { watched?: boolean; hidden?: boolean }) => {
        watchlistState.marks[`${kind}|${itemId}`] = { ...watchlistState.marks[`${kind}|${itemId}`], ...flags };
      }),
      setCatalogMarks: vi.fn((_accountId: string, kind: string, itemIds: string[],
        flags: { watched?: boolean; hidden?: boolean }) => {
        for (const itemId of itemIds) {
          watchlistState.marks[`${kind}|${itemId}`] = { ...watchlistState.marks[`${kind}|${itemId}`], ...flags };
        }
      }),
      isWatched: vi.fn(() => false),
      getResume: vi.fn((): ResumeEntry | null => null),
      clearResume: vi.fn(),
      getWatchlist: vi.fn(() => watchlistState.entries),
      removeWatchlist: vi.fn((_accountId: string, _kind: WatchlistKind, itemId: string) => {
        watchlistState.entries = watchlistState.entries.filter(entry => entry.itemId !== itemId);
      }),
      isWatchlisted: vi.fn((_accountId: string, _kind: WatchlistKind, itemId: string) =>
        watchlistState.entries.some((entry) => entry.itemId === itemId)),
      toggleWatchlist: vi.fn((entry: WatchlistEntry) => {
        const index = watchlistState.entries.findIndex((item) => item.itemId === entry.itemId);
        if (index >= 0) {
          watchlistState.entries.splice(index, 1);
          return 'removed' as const;
        }
        watchlistState.entries.unshift(entry);
        return 'added' as const;
      }),
    },
    toastMock: { showToast: vi.fn() },
  };
});
vi.mock('../services/xtream-catalog', () => catalogMock);
vi.mock('../services/storage-service', () => ({ StorageService: storageMock }));
vi.mock('./toast', () => ({ showToast: toastMock.showToast }));
vi.mock('../services/tmdb', () => ({ Tmdb: tmdbMock }));
vi.mock('../services/mp4-check', () => mp4Mock);

import { Movies } from './movies';
import { Focus, Tier } from '../navigation/focus-scope';
import { FocusRing } from '../navigation/focus-ring';
import { VirtualGrid } from '../utils/virtual-grid';
import { ParentalControlService } from '../services/parental-control';

const account: PlaylistEntry = {
  id: 'x1', name: 'X', url: 'http://host:8080', source: 'xtream', xtream: { username: 'u', password: 'p' },
};
const vod = (id: string, name: string, categoryId = '1'): VodItem => ({
  accountId: 'x1', streamId: id, name, poster: '', rating: '', categoryId, containerExtension: 'mp4',
});

let container: HTMLElement;
function eventLines(spy: { mock: { calls: unknown[][] } }, code: string): string[] {
  return spy.mock.calls.map((args) => args.join(' ')).filter((l) => l.includes(`event=${code} `));
}

// A key as the app routes it: the view acts, then the focus scope reconciles.
function pressKey(view: { handleAction(action: Action): void }, action: Action): void {
  document.documentElement.classList.add('keyboard-nav');
  view.handleAction(action);
  Focus.input();
  Focus.flush();
}

// Lays browse out as on the TV: the rails scroller is one screen tall, and
// each rail sits one stride below the last, moved by `scroll`. A tall screen
// shows every rail at once.
const RAIL_TOP = 500;
const RAIL_STRIDE = 485;
const layout = { on: false, height: 1080, scroll: 0 };
const nativeRect = Element.prototype.getBoundingClientRect;
function box(top: number, height: number): DOMRect {
  return { top, bottom: top + height, left: 0, right: 1920, width: 1920, height, x: 0, y: top, toJSON: () => ({}) };
}
Element.prototype.getBoundingClientRect = function (this: Element): DOMRect {
  if (layout.on && this.classList.contains('catalog-rails')) return box(0, layout.height);
  if (layout.on && this.classList.contains('catalog-rail') && this.parentElement) {
    const rails = Array.from(this.parentElement.children).filter(el => el.classList.contains('catalog-rail'));
    return box(RAIL_TOP + rails.indexOf(this) * RAIL_STRIDE - layout.scroll, RAIL_STRIDE);
  }
  return nativeRect.call(this);
};
function tallScreen(): void {
  Object.assign(layout, { on: true, height: 100000, scroll: 0 });
}

beforeEach(() => {
  Object.assign(layout, { on: false, height: 1080, scroll: 0 });
  document.documentElement.classList.remove('keyboard-nav');
  Focus.uninstall();
  Element.prototype.scrollIntoView = vi.fn();
  vi.clearAllMocks();
  // clearAllMocks clears calls but not implementations; re-establish the default
  // return so a prior test's mockReturnValue override doesn't leak (order-safety).
  storageMock.getResumeList.mockReturnValue([]);
  storageMock.getResume.mockReturnValue(null);
  storageMock.getCatalogSort.mockReturnValue({ by: 'default', direction: 'asc' });
  storageMock.setCatalogSort.mockReturnValue(true);
  catalogMock.loadMovieNamesakes.mockImplementation(async () => null);
  mp4Mock.vodMayStutter.mockImplementation(async () => null);
  tmdbMock.isConfigured.mockImplementation(() => false);
  tmdbMock.movieCast.mockImplementation(async () => []);
  tmdbMock.overview.mockImplementation(async () => '');
  watchlistState.entries = [];
  watchlistState.marks = {};
  container = document.createElement('div');
  document.body.appendChild(container);
});

async function openWith(cats = [{ id: '1', name: 'Cat A' }], streams = [vod('10', 'Movie One')]) {
  catalogMock.loadVodCategories.mockResolvedValue(cats);
  catalogMock.loadVodStreams.mockResolvedValue(streams);
  const handlers = { onRevealTabBar: vi.fn(), onBack: vi.fn(), onPlayVod: vi.fn(), onSearch: vi.fn() };
  const view = new Movies(container, handlers);
  Focus.setBase(() => view.focusScope);
  await view.open(account);
  return { view, handlers };
}

describe('Movies browse + grid', () => {
  describe('collection management', () => {
    function savedTitles(count: number): void {
      watchlistState.entries = Array.from({ length: count }, (_, i) => ({
        accountId: 'x1', kind: 'vod', itemId: `m${i}`, name: `Title ${i}`,
        poster: '', rating: '', categoryId: '1', containerExtension: 'mp4', addedAt: count - i,
      }));
    }

    it('returns from detail to the same resume title after it moves to the front', async () => {
      const entries = ['10', '11', '12'].map((itemId, i) => ({
        accountId: 'x1', kind: 'vod', itemId, name: `Title ${i}`, poster: '', ext: 'mp4',
        position: 100, duration: 600, updatedAt: 3 - i,
      }));
      storageMock.getResumeList.mockReturnValue(entries);
      catalogMock.loadVodInfo.mockResolvedValue(null);
      const { view } = await openWith();
      container.querySelector<HTMLElement>('[data-collection-manage="continue"]')!.click();
      pressKey(view, 'back');
      const title = container.querySelector<HTMLElement>('.catalog-layer-grid [data-item-id="11"]')!;
      title.dispatchEvent(new CustomEvent('nav:hover', { bubbles: true }));
      pressKey(view, 'select');
      await Promise.resolve();
      storageMock.getResumeList.mockReturnValue([entries[1], entries[0], entries[2]]);
      pressKey(view, 'back');
      expect(container.querySelector('.catalog-layer-grid .focused')?.getAttribute('data-item-id')).toBe('11');
    });

    it('leaves a managed collection grid where the wheel stops it', async () => {
      savedTitles(80);
      const { view } = await openWith();
      container.querySelector<HTMLElement>('[data-collection-manage="watchlist"]')!.click();
      vi.useFakeTimers();
      try {
        const grid = container.querySelector<HTMLElement>('.catalog-layer-grid .catalog-grid.catalog-managing')!;
        const track = grid.querySelector<HTMLElement>('.catalog-grid-track')!;
        let top = 0;
        Object.defineProperty(grid, 'scrollTop', {
          configurable: true, get: () => top, set: (value: number) => { top = value; },
        });
        Object.defineProperty(grid, 'clientHeight', { value: 900, configurable: true });
        grid.getBoundingClientRect = () => ({ top: 0 } as DOMRect);
        track.getBoundingClientRect = () => ({ top: 180 - top } as DOMRect);
        const reveal = vi.mocked(Element.prototype.scrollIntoView);
        // Wheel steps shorter than half a row, each settling before the next,
        // from above the first row, mid-grid, both ways, and near the end.
        const stops = [80, 160, 240, 320, 240, 400, 700, 620, 1000, 920, 1000, 4300, 4380, 4300];
        for (const stop of stops) {
          top = stop;
          grid.dispatchEvent(new Event('scroll', { bubbles: true }));
          vi.advanceTimersByTime(250);
          expect(top).toBe(stop);
          // The pointer at rest hovers what slid under it; that never scrolls.
          const remove = grid.querySelector<HTMLElement>('[data-collection-action="remove"]')!;
          remove.dispatchEvent(new CustomEvent('nav:hover', { bubbles: true }));
          Focus.flush();
          vi.advanceTimersByTime(250);
          expect(top).toBe(stop);
        }
        expect(reveal).not.toHaveBeenCalled();
        expect(grid.querySelectorAll('.focused')).toHaveLength(1);

        // The D-pad still brings its pick into view.
        top = 80;
        grid.dispatchEvent(new Event('scroll', { bubbles: true }));
        vi.advanceTimersByTime(250);
        grid.querySelector<HTMLElement>('[data-grid-index="0"] [data-collection-action="remove"]')!
          .dispatchEvent(new CustomEvent('nav:hover', { bubbles: true }));
        for (let row = 0; row < 3; row++) pressKey(view, 'down');
        expect(top).toBeGreaterThan(180 + 395);
        expect(grid.querySelectorAll('.focused')).toHaveLength(1);
      } finally {
        vi.useRealTimers();
      }
    });

    it('caps collection previews and opens a counted virtual grid without sorting controls', async () => {
      savedTitles(200);
      const { view } = await openWith();
      const rail = container.querySelector('[data-rail-key="watchlist"]')!;
      expect(rail.querySelectorAll('.catalog-tile:not(.catalog-see-all)')).toHaveLength(20);
      const seeAll = rail.querySelector<HTMLElement>('[data-collection-see-all]')!;
      expect(seeAll.textContent).toContain('200 movies');
      seeAll.dispatchEvent(new CustomEvent('nav:hover', { bubbles: true }));
      view.handleAction('select');
      const grid = container.querySelector('.catalog-layer-grid')!;
      expect(grid.querySelector('.catalog-grid-title')?.textContent).toContain('200 movies');
      expect(grid.querySelector('.catalog-sort')).toBeNull();
      expect(grid.querySelectorAll('.catalog-tile').length).toBeLessThan(50);
    });

    it('makes only removal buttons actionable and keeps focus on the surviving neighbor', async () => {
      savedTitles(3);
      const { view } = await openWith();
      const manage = container.querySelector<HTMLElement>('[data-collection-manage="watchlist"]')!;
      expect(manage).not.toBeNull();
      manage.dispatchEvent(new CustomEvent('nav:hover', { bubbles: true }));
      pressKey(view, 'select');
      const grid = container.querySelector('.catalog-layer-grid')!;
      expect(grid.querySelector('.catalog-tile')?.hasAttribute('data-focusable')).toBe(false);
      const buttons = grid.querySelectorAll<HTMLElement>('[data-collection-action="remove"]');
      expect(buttons).toHaveLength(3);
      buttons[1].dispatchEvent(new CustomEvent('nav:hover', { bubbles: true }));
      pressKey(view, 'select');
      expect(storageMock.removeWatchlist).toHaveBeenCalledExactlyOnceWith('x1', 'vod', 'm1');
      expect(grid.querySelector('.catalog-remove-mark.focused')?.getAttribute('data-key')).toBe('w:m2');
      pressKey(view, 'back');
      expect(grid.querySelector('.catalog-managing')).toBeNull();
      expect(grid.querySelector('.catalog-sort')).toBeNull();
      pressKey(view, 'back');
      expect(container.querySelector('.catalog-layer-browse')?.classList.contains('catalog-layer-hidden')).toBe(false);
      expect(view.focusScope.focusKey).toBe(JSON.stringify(['browse', 'watchlist', 'manage:watchlist']));
    });

    it('returns to browse with a valid focus after removing the final title', async () => {
      savedTitles(1);
      const { view } = await openWith();
      const manage = container.querySelector<HTMLElement>('[data-collection-manage="watchlist"]')!;
      expect(manage).not.toBeNull();
      manage.dispatchEvent(new CustomEvent('nav:hover', { bubbles: true }));
      pressKey(view, 'select');
      const remove = container.querySelector<HTMLElement>('[data-collection-action="remove"]')!;
      remove.dispatchEvent(new CustomEvent('nav:hover', { bubbles: true }));
      pressKey(view, 'select');
      expect(container.querySelector('[data-rail-key="watchlist"]')).toBeNull();
      expect(container.querySelector('.catalog-layer-grid')?.textContent).toBe('');
      expect(container.querySelector('.catalog-layer-browse .focused')).not.toBeNull();
    });

    it.each(['continue', 'watchlist'] as const)(
      'leaves the %s collection after its final title is removed from detail',
      async (kind) => {
        const entry: ResumeEntry = {
          accountId: 'x1', kind: 'vod', itemId: 'm0', name: 'Title 0', poster: '', ext: 'mp4',
          position: 100, duration: 600, updatedAt: 1,
        };
        if (kind === 'watchlist') savedTitles(1);
        else {
          storageMock.getResumeList.mockReturnValue([entry]);
          storageMock.getResume.mockReturnValue(entry);
          storageMock.clearResume.mockImplementationOnce(() => {
            storageMock.getResumeList.mockReturnValue([]);
            storageMock.getResume.mockReturnValue(null);
          });
        }
        catalogMock.loadVodInfo.mockResolvedValue(null);
        const { view } = await openWith();
        container.querySelector<HTMLElement>(`[data-collection-manage="${kind}"]`)!.click();
        pressKey(view, 'back');
        const tile = container.querySelector<HTMLElement>('.catalog-layer-grid .catalog-tile[data-focusable]')!;
        tile.dispatchEvent(new CustomEvent('nav:hover', { bubbles: true }));
        pressKey(view, 'select');
        await Promise.resolve();
        const remove = container.querySelector<HTMLElement>(
          `[data-action="${kind === 'continue' ? 'remove-resume' : 'watchlist'}"]`,
        )!;
        remove.dispatchEvent(new CustomEvent('nav:hover', { bubbles: true }));
        pressKey(view, 'select');
        if (kind === 'continue') expect(storageMock.clearResume).toHaveBeenCalledWith('x1', 'vod', 'm0');
        else expect(watchlistState.entries).toHaveLength(0);
        pressKey(view, 'back');
        expect(container.querySelector('.catalog-layer-grid')?.textContent).toBe('');
        expect(container.querySelector(`[data-rail-key="${kind}"]`)).toBeNull();
        expect(container.querySelector('.catalog-layer-browse .focused')).not.toBeNull();
      },
    );

    it('counts and clears only visible titles, without revealing or deleting concealed ones', async () => {
      savedTitles(22);
      const concealed = vi.spyOn(ParentalControlService, 'isConcealed').mockImplementation(
        request => request.target.kind === 'vod-item' && request.target.itemId === 'm0');
      try {
        await openWith();
        const rail = container.querySelector('[data-rail-key="watchlist"]')!;
        expect(rail.querySelector('.catalog-see-all-count')?.textContent).toBe('21 movies');
        rail.querySelector<HTMLElement>('[data-collection-manage]')!.click();
        container.querySelector<HTMLElement>('[data-collection-action="clear"]')!.click();
        document.querySelector<HTMLElement>('.confirmation-prompt:not(.hidden) [data-confirm-action="confirm"]')!.click();
        expect(watchlistState.entries.map(entry => entry.itemId)).toEqual(['m0']);
        expect(container.querySelector('[data-rail-key="watchlist"]')).toBeNull();
      } finally {
        concealed.mockRestore();
      }
    });
  });

  describe('catalog sorting', () => {
    const streams = () => [
      { ...vod('10', 'Title 10'), rating: '5', addedAt: 1000, year: 2001 },
      { ...vod('2', 'Title 2'), rating: '9', addedAt: 3000, year: 2003 },
      { ...vod('1', 'Title 1'), rating: '7', addedAt: 2000, year: 2002 },
    ];
    const browse = () => container.querySelector<HTMLElement>('.catalog-layer-browse')!;
    const order = (root = browse()) => Array.from(
      root.querySelectorAll<HTMLElement>('[data-rail-key="cat:1"] .catalog-tile[data-item-id]'),
    ).map(el => el.dataset.itemId);
    // The sort control waits in the filter panel its icon opens.
    function choose(by: string, root = browse()): void {
      if (!root.querySelector('.catalog-filters')) root.querySelector<HTMLElement>('[data-catalog-tool="filters"]')!.click();
      root.querySelector<HTMLElement>('.catalog-filters .dropdown-trigger')!.click();
      root.querySelector<HTMLElement>(`[data-dropdown-value="${by}"]`)!.click();
    }

    it('keeps server order and hides directions until a field is selected', async () => {
      await openWith(undefined, streams());
      expect(order()).toEqual(['10', '2', '1']);
      expect(browse().querySelector('[role="radiogroup"]')).toBeNull();
    });

    it('sorts the complete category before slicing the preview and restores server order', async () => {
      const items = Array.from({ length: 30 }, (_, i) => vod(String(30 - i), `Title ${30 - i}`));
      const original = items.slice();
      await openWith(undefined, items);
      choose('name');
      expect(order()).toEqual(Array.from({ length: 20 }, (_, i) => String(i + 1)));
      expect(items).toEqual(original);
      expect(storageMock.setCatalogSort).toHaveBeenLastCalledWith('vod', { by: 'name', direction: 'asc' });
      choose('default');
      expect(order()).toEqual(original.slice(0, 20).map(item => item.streamId));
      expect(browse().querySelector('[role="radiogroup"]')).toBeNull();
    });

    it('keeps direction selection separate from focus', async () => {
      const { view } = await openWith(undefined, streams());
      choose('name');
      const desc = browse().querySelector<HTMLElement>('[data-sort-direction="desc"]')!;
      const asc = browse().querySelector<HTMLElement>('[data-sort-direction="asc"]')!;
      expect(asc.getAttribute('role')).toBe('radio');
      expect(asc.getAttribute('aria-checked')).toBe('true');
      expect(desc.getAttribute('aria-checked')).toBe('false');
      desc.dispatchEvent(new CustomEvent('nav:hover', { bubbles: true }));
      expect(asc.classList.contains('active')).toBe(true);
      expect(desc.classList.contains('active')).toBe(false);
      expect(order()).toEqual(['1', '2', '10']);
      view.handleAction('select');
      expect(order()).toEqual(['10', '2', '1']);
      expect(browse().querySelector('[data-sort-direction="desc"]')?.getAttribute('aria-checked')).toBe('true');
      expect(view.focusScope.focusKey).toBe(JSON.stringify(['browse', '', 'sort-direction:name:desc']));
    });

    it('rebuilds the direction buttons when the field changes so no highlight fades out', async () => {
      await openWith(undefined, streams());
      choose('name');
      const nameAsc = browse().querySelector<HTMLElement>('[data-sort-direction="asc"]')!;
      expect(nameAsc.classList.contains('active')).toBe(true);
      choose('added');
      const addedAsc = browse().querySelector<HTMLElement>('[data-sort-direction="asc"]')!;
      expect(addedAsc).not.toBe(nameAsc);
      expect(addedAsc.classList.contains('active')).toBe(false);
      expect(browse().querySelector('[data-sort-direction="desc"]')?.classList.contains('active')).toBe(true);
    });

    it('selecting the same field or direction never silently reverses it', async () => {
      await openWith(undefined, streams());
      choose('name');
      browse().querySelector<HTMLElement>('[data-sort-direction="desc"]')!.click();
      storageMock.setCatalogSort.mockClear();
      choose('name');
      browse().querySelector<HTMLElement>('[data-sort-direction="desc"]')!.click();
      expect(order()).toEqual(['10', '2', '1']);
      expect(storageMock.setCatalogSort).not.toHaveBeenCalled();
    });

    it.each(['added', 'rating', 'year'])('starts %s descending and permits ascending', async by => {
      await openWith(undefined, streams());
      choose(by);
      expect(order()).toEqual(['2', '1', '10']);
      expect(storageMock.setCatalogSort).toHaveBeenLastCalledWith('vod', { by, direction: 'desc' });
      browse().querySelector<HTMLElement>('[data-sort-direction="asc"]')!.click();
      expect(order()).toEqual(['10', '1', '2']);
      expect(storageMock.setCatalogSort).toHaveBeenLastCalledWith('vod', { by, direction: 'asc' });
    });

    it('leaves Continue Watching and Watchlist in their own order', async () => {
      storageMock.getResumeList.mockReturnValue([
        { accountId: 'x1', kind: 'vod', itemId: '10', name: 'Title 10', poster: '', ext: 'mp4', position: 100, duration: 600, updatedAt: 3 },
        { accountId: 'x1', kind: 'vod', itemId: '1', name: 'Title 1', poster: '', ext: 'mp4', position: 100, duration: 600, updatedAt: 2 },
      ]);
      watchlistState.entries = ['10', '1'].map(itemId => ({
        accountId: 'x1', kind: 'vod', itemId, name: `Title ${itemId}`,
        poster: '', rating: '', categoryId: '1', containerExtension: 'mp4', addedAt: 1,
      }));
      const { view } = await openWith(undefined, streams());
      const rows = Array.from(browse().querySelector('.catalog-rails-body')!.children);
      expect(rows.map(row => row.getAttribute('data-rail-key'))).toEqual(['continue', 'watchlist', 'cat:1']);
      const special = () => ['continue', 'watchlist'].map(key =>
        browse().querySelector(`[data-rail-key="${key}"]`)!.textContent);
      const before = special();
      choose('name');
      expect(order()).toEqual(['1', '2', '10']);
      expect(special()).toEqual(before);
      // Back closes the panel onto its icon; Down from there reaches the categories.
      pressKey(view, 'back');
      expect(browse().querySelector('.catalog-filters')).toBeNull();
      expect(view.focusScope.focusKey).toBe(JSON.stringify(['browse', '', 'tool:filters']));
      pressKey(view, 'down');
      expect(browse().querySelector('.focused')?.closest('[data-rail-key]')?.getAttribute('data-rail-key'))
        .toBe('cat:1');
    });

    it('does not show category sorting when only a saved collection is available', async () => {
      storageMock.getResumeList.mockReturnValue([
        { accountId: 'x1', kind: 'vod', itemId: '10', name: 'Title 10', poster: '', ext: 'mp4',
          position: 100, duration: 600, updatedAt: 3 },
      ]);
      await openWith([], []);
      expect(browse().querySelector('[data-rail-key="continue"]')).not.toBeNull();
      expect(browse().querySelector('.catalog-sort')).toBeNull();
    });

    it('keeps the old order, label, and scroll offset if saving the preference fails', async () => {
      await openWith(undefined, streams());
      const track = browse().querySelector<HTMLElement>('[data-rail-key="cat:1"] .catalog-rail-track')!;
      track.scrollLeft = 230;
      storageMock.setCatalogSort.mockReturnValue(false);
      choose('name');
      expect(order()).toEqual(['10', '2', '1']);
      expect(browse().querySelector('.dropdown-current')?.textContent).toBe('Default');
      expect(browse().querySelector('[role="radiogroup"]')).toBeNull();
      expect(track.scrollLeft).toBe(230);
    });

    it.each([true, false])('resets other browse rails after a grid sort only when saving succeeds: %s', async saved => {
      const items = Array.from({ length: 30 }, (_, i) => vod(String(30 - i), `Title ${30 - i}`));
      const { view } = await openWith([
        { id: '1', name: 'Cat A' }, { id: '2', name: 'Cat B' },
      ], items);
      const track = browse().querySelector<HTMLElement>('[data-rail-key="cat:2"] .catalog-rail-track')!;
      track.scrollLeft = 230;
      const seeAll = browse().querySelector<HTMLElement>('.catalog-see-all[data-category-id="1"]')!;
      seeAll.dispatchEvent(new CustomEvent('nav:hover', { bubbles: true }));
      pressKey(view, 'select');
      await Promise.resolve();
      storageMock.setCatalogSort.mockReturnValue(saved);
      choose('name', container.querySelector<HTMLElement>('.catalog-layer-grid')!);
      pressKey(view, 'back'); // closes the filter panel
      pressKey(view, 'back');
      expect(track.scrollLeft).toBe(saved ? 0 : 230);
      expect(order()[0]).toBe(saved ? '1' : '30');
      expect(view.focusScope.focusKey).toBe(JSON.stringify(['browse', 'cat:1', 'all:1']));
    });

    it('applies the current order to newly loaded categories and keeps it back on Featured', async () => {
      const cats = Array.from({ length: 7 }, (_, i) => ({ id: String(i + 1), name: `Cat ${i + 1}` }));
      await openWith(cats, streams());
      choose('name');
      browse().querySelector<HTMLElement>('[data-sort-direction="desc"]')!.click();
      catalogMock.loadVodStreams.mockResolvedValue([
        vod('1', 'Title 1', '7'), vod('10', 'Title 10', '7'), vod('2', 'Title 2', '7'),
      ]);
      container.querySelector<HTMLElement>('[data-column-id="c:7"]')!.click();
      await Promise.resolve(); await Promise.resolve();
      const grid = container.querySelector<HTMLElement>('.catalog-layer-grid')!;
      expect(Array.from(grid.querySelectorAll<HTMLElement>('.catalog-tile'))
        .map(el => el.dataset.itemId)).toEqual(['10', '2', '1']);
      choose('name', grid);
      expect(grid.querySelector('[data-sort-direction="desc"]')?.getAttribute('aria-checked')).toBe('true');
      container.querySelector<HTMLElement>('[data-column-id="featured"]')!.click();
      expect(order()).toEqual(['10', '2', '1']);
      browse().querySelector<HTMLElement>('[data-catalog-tool="filters"]')!.click();
      expect(browse().querySelector('[data-sort-direction="desc"]')?.getAttribute('aria-checked')).toBe('true');
    });

    it('restores the persisted movie preference when reopening', async () => {
      storageMock.getCatalogSort.mockReturnValue({ by: 'rating', direction: 'asc' });
      await openWith(undefined, streams());
      expect(storageMock.getCatalogSort).toHaveBeenCalledWith('vod');
      expect(order()).toEqual(['10', '1', '2']);
      // The filter icon marks a sort in effect while its panel is closed.
      expect(browse().querySelector('[data-catalog-tool="filters"] .catalog-tool-dot')).not.toBeNull();
      browse().querySelector<HTMLElement>('[data-catalog-tool="filters"]')!.click();
      expect(browse().querySelector('.dropdown-current')?.textContent).toBe('Rating');
      expect(browse().querySelector('[data-sort-direction="asc"]')?.getAttribute('aria-checked')).toBe('true');
    });
  });

  it('renders a rail per preloaded category with poster tiles', async () => {
    await openWith([{ id: '1', name: 'Cat A' }], [vod('10', 'Movie One')]);
    expect(container.querySelector('.catalog-rail-title')?.textContent).toContain('Cat A');
    expect(container.querySelector('.catalog-tile[data-item-id="10"]')?.textContent).toContain('Movie One');
  });

  it('hides Arabic-named categories and titles while the setting is on', async () => {
    storageMock.getHideArabic.mockReturnValue(true);
    try {
      await openWith(
        [{ id: '1', name: 'Cat A' }, { id: '2', name: 'أفلام' }],
        [vod('10', 'Movie One'), vod('11', 'فيلم')],
      );
      const titles = Array.from(container.querySelectorAll('.catalog-rail-title')).map(el => el.textContent);
      expect(titles.join('|')).toContain('Cat A');
      expect(titles.join('|')).not.toContain('أفلام');
      expect(container.querySelector('.catalog-tile[data-item-id="10"]')).not.toBeNull();
      expect(container.querySelector('.catalog-tile[data-item-id="11"]')).toBeNull();
      expect(catalogMock.loadVodStreams.mock.calls.map(call => call[1])).toEqual(['1']);
    } finally {
      storageMock.getHideArabic.mockReturnValue(false);
    }
  });

  it('updates the hero title and backdrop to the focused movie', async () => {
    const m1 = { accountId: 'x1', streamId: '10', name: 'Movie One', poster: 'http://host/p1.jpg', rating: '', categoryId: '1', containerExtension: 'mp4' };
    const m2 = { accountId: 'x1', streamId: '11', name: 'Movie Two', poster: 'http://host/p2.jpg', rating: '', categoryId: '1', containerExtension: 'mp4' };
    await openWith([{ id: '1', name: 'Cat A' }], [m1, m2]);
    const hero = container.querySelector<HTMLElement>('.catalog-hero')!;
    const title = () => container.querySelector('.catalog-hero-title')?.textContent;

    container.querySelector('.catalog-tile[data-item-id="11"]')!
      .dispatchEvent(new CustomEvent('nav:hover', { bubbles: true }));
    expect(title()).toBe('Movie Two');
    expect(hero.style.backgroundImage).toContain('p2.jpg');

    container.querySelector('.catalog-tile[data-item-id="10"]')!
      .dispatchEvent(new CustomEvent('nav:hover', { bubbles: true }));
    expect(title()).toBe('Movie One');
    expect(hero.style.backgroundImage).toContain('p1.jpg');
  });

  it('lists a movie\'s copies once, as the copy without a tag under its bare title', async () => {
    await openWith([{ id: '1', name: 'Cat A' }], [
      vod('10', 'Alpha 4K'), vod('11', 'Bravo'), vod('12', 'Alpha [L]'), vod('13', 'Alpha'),
      vod('20', 'Charlie 4K'), vod('21', 'Charlie [L]'),
    ]);
    const tiles = Array.from(container.querySelectorAll<HTMLElement>('[data-rail-key="cat:1"] .catalog-tile'))
      .map(el => `${el.dataset.itemId ?? ''}:${el.querySelector('.catalog-tile-name')?.textContent ?? ''}`);
    expect(tiles).toEqual(['13:Alpha', '11:Bravo', '21:Charlie']);
  });

  it('shows one Continue tile per movie: the copy watched last, with its own progress', async () => {
    storageMock.getResumeList.mockReturnValue([
      { accountId: 'x1', kind: 'vod', itemId: '12', name: 'Alpha [L]', poster: '', ext: 'mp4', position: 300, duration: 6000, updatedAt: 3 },
      { accountId: 'x1', kind: 'vod', itemId: '13', name: 'Alpha', poster: '', ext: 'mp4', position: 100, duration: 6000, updatedAt: 2 },
      { accountId: 'x1', kind: 'vod', itemId: '11', name: 'Bravo', poster: '', ext: 'mp4', position: 100, duration: 6000, updatedAt: 1 },
    ]);
    await openWith();
    const tiles = Array.from(container.querySelectorAll<HTMLElement>('[data-rail-key="continue"] .catalog-tile'));
    expect(tiles.map(el => el.querySelector('.catalog-tile-name')?.textContent)).toEqual(['Alpha [L]', 'Bravo']);
  });

  it('shows a Continue rail from the resume list', async () => {
    const { StorageService } = await import('../services/storage-service');
    (StorageService.getResumeList as ReturnType<typeof vi.fn>).mockReturnValue([
      { accountId: 'x1', kind: 'vod', itemId: '10', name: 'Movie One', poster: '', ext: 'mp4', position: 100, duration: 6000, updatedAt: 1 },
    ]);
    await openWith();
    expect(container.textContent).toContain('Continue Watching');
  });

  it('shows a Watchlist rail from stored movie snapshots', async () => {
    watchlistState.entries = [{
      accountId: 'x1', kind: 'vod', itemId: '42', name: 'Saved Movie', poster: '',
      rating: '', categoryId: '9', containerExtension: 'mkv', addedAt: 2,
    }];
    catalogMock.loadVodInfo.mockResolvedValue({
      plot: '', cast: '', director: '', genre: '', releaseDate: '', durationSecs: 0,
      poster: '', imdbId: '', tmdbId: '', year: 0,
    });
    const { view } = await openWith();
    expect(container.textContent).toContain('Watchlist');
    const tile = container.querySelector('.catalog-tile[data-item-id="42"]') as HTMLElement;
    expect(tile.textContent).toContain('Saved Movie');
    tile.dispatchEvent(new CustomEvent('nav:hover', { bubbles: true }));
    view.handleAction('select');
    await Promise.resolve(); await Promise.resolve();
    expect(container.querySelector('.movies-detail')?.textContent).toContain('Saved Movie');
  });

  it('queues only the movies after one launched from the Watchlist rail', async () => {
    watchlistState.entries = [
      {
        accountId: 'x1', kind: 'vod', itemId: '42', name: 'Saved Movie One', poster: '',
        rating: '', categoryId: '9', containerExtension: 'mp4', addedAt: 2,
      },
      {
        accountId: 'x1', kind: 'vod', itemId: '43', name: 'Saved Movie Two', poster: '',
        rating: '', categoryId: '9', containerExtension: 'mkv', addedAt: 1,
      },
    ];
    catalogMock.loadVodInfo.mockResolvedValue({
      plot: '', cast: '', director: '', genre: '', releaseDate: '', durationSecs: 0,
      poster: '', imdbId: '', tmdbId: '', year: 0,
    });
    const { view, handlers } = await openWith();
    const tile = container.querySelector('[data-watchlist-item="42"]') as HTMLElement;
    tile.dispatchEvent(new CustomEvent('nav:hover', { bubbles: true }));
    view.handleAction('select');
    await Promise.resolve(); await Promise.resolve();
    const play = container.querySelector('[data-action="play"]') as HTMLElement;
    play.dispatchEvent(new CustomEvent('nav:hover', { bubbles: true }));
    view.handleAction('select');
    expect(handlers.onPlayVod).toHaveBeenCalledWith(expect.objectContaining({
      itemId: '42',
      watchlistQueue: [
        expect.objectContaining({
          itemId: '43',
          title: 'Saved Movie Two',
          url: 'http://host:8080/movie/u/p/43.mkv',
        }),
      ],
    }));
  });

  describe('detail info landing late', () => {
    async function openSlowDetail() {
      let resolveInfo: (info: unknown) => void = () => undefined;
      catalogMock.loadVodInfo.mockReturnValue(new Promise((resolve) => { resolveInfo = resolve; }));
      const { view, handlers } = await openWith();
      container.querySelector('.catalog-tile[data-item-id="10"]')!
        .dispatchEvent(new CustomEvent('nav:hover', { bubbles: true }));
      view.handleAction('select');
      const detail = () => container.querySelector('.catalog-layer:not(.catalog-layer-hidden)')!;
      expect(detail().querySelector('.focused')).not.toBeNull();
      const land = async () => {
        resolveInfo({
          plot: '', cast: '', director: '', genre: '', releaseDate: '', durationSecs: 0,
          poster: '', backdrop: '', rating: '', subtitles: [],
        });
        await Promise.resolve(); await Promise.resolve();
      };
      return { view, handlers, detail, land };
    }

    it('leaves the ring off a button the pointer left, for the next key to reveal', async () => {
      const { view, detail, land } = await openSlowDetail();
      const button = detail().querySelector<HTMLElement>('.focused')!;
      button.dispatchEvent(new CustomEvent('nav:unhover', { bubbles: true }));
      await land();
      expect(detail().querySelector('.focused')).toBeNull();
      view.handleAction('down');
      expect(detail().querySelector('.focused')?.getAttribute('data-key'))
        .toBe(button.getAttribute('data-key'));
    });
  });

  describe('category filters and marks', () => {
    const titles = [
      { ...vod('10', 'Alpha One'), genre: 'g1, g2' },
      { ...vod('11', 'Bravo'), genre: 'g2' },
      { ...vod('12', 'Charlie One'), genre: 'g3' },
    ];
    const names = () => Array.from(container.querySelectorAll('.catalog-grid .catalog-tile-name'))
      .map(el => el.textContent);
    async function openGrid() {
      catalogMock.loadVodInfo.mockResolvedValue(null);
      const opened = await openWith([{ id: '1', name: 'Cat A' }], titles);
      container.querySelector<HTMLElement>('.catalog-see-all[data-category-id="1"], .catalog-cat[data-category-id="1"]')
        ?.dispatchEvent(new CustomEvent('nav:hover', { bubbles: true }));
      opened.view.focusScope.track(JSON.stringify(['browse', 'cat:1', 'all:1']));
      (opened.view as unknown as { openGrid(id: string): Promise<void> }).openGrid('1');
      for (let i = 0; i < 4; i++) await Promise.resolve();
      // The filters wait in the panel their icon opens.
      container.querySelector<HTMLElement>('.catalog-layer-grid [data-catalog-tool="filters"]')!.click();
      return opened;
    }
    function pickOption(view: Movies, dropdownId: string, value: string) {
      // jsdom's selector engine misreads an attribute value of "hidden".
      const option = Array.from(container.querySelectorAll<HTMLElement>(`#${dropdownId} [data-dropdown-value]`))
        .find(el => el.dataset.dropdownValue === value)!;
      view.focusScope.track(JSON.stringify(['grid', '', option.getAttribute('data-key')]));
      view.handleAction('select');
    }

    it('filters a category by genre, by watched state, and by a search in it', async () => {
      watchlistState.marks['vod|11'] = { watched: true };
      const { view } = await openGrid();
      expect(names()).toEqual(['Alpha One', 'Bravo', 'Charlie One']);
      expect(container.querySelector('.catalog-tile[data-item-id="11"] .catalog-watched-badge')).not.toBeNull();
      const genres = Array.from(container.querySelectorAll('#movies-grid-genre .dropdown-option'))
        .map(el => el.textContent);
      expect(genres).toEqual(['All genres', 'g1', 'g2', 'g3']);

      // Options carry the genre's index: g1 is the second genre, "g2".
      pickOption(view, 'movies-grid-genre', 'g1');
      expect(names()).toEqual(['Alpha One', 'Bravo']);
      pickOption(view, 'movies-grid-show', 'unwatched');
      expect(names()).toEqual(['Alpha One']);
      pickOption(view, 'movies-grid-genre', 'all');
      pickOption(view, 'movies-grid-show', 'all');

      vi.useFakeTimers();
      try {
        const input = container.querySelector<HTMLInputElement>('.catalog-filter-input')!;
        input.value = 'one';
        input.dispatchEvent(new Event('input', { bubbles: true }));
        vi.advanceTimersByTime(300);
      } finally {
        vi.useRealTimers();
      }
      expect(names()).toEqual(['Alpha One', 'Charlie One']);
      const input = container.querySelector<HTMLInputElement>('.catalog-filter-input')!;
      input.value = 'zz';
      input.dispatchEvent(new Event('input', { bubbles: true }));
      // Enter applies the search at once, without waiting out the typing delay.
      input.dispatchEvent(new KeyboardEvent('keydown', { key: 'Enter', bubbles: true }));
      expect(names()).toEqual([]);
      expect(container.querySelector('.catalog-grid .catalog-hint')?.textContent).toBe('No titles match these filters.');
    });

    it('hides a title from its category until it is shown again from Hidden', async () => {
      const { view } = await openGrid();
      await view.openItem(account, titles[1], vi.fn());
      view.focusScope.track(JSON.stringify(['detail', '', 'hide']));
      view.handleAction('select');
      expect(storageMock.setCatalogMarks).toHaveBeenCalledWith('x1', 'vod', ['11'], { hidden: true });
      expect(container.querySelector('.movies-detail [data-action="hide"]')?.textContent).toContain('Unhide');

      await view.open(account);
      expect(Array.from(container.querySelectorAll('[data-rail-key="cat:1"] .catalog-tile-name'))
        .map(el => el.textContent)).toEqual(['Alpha One', 'Charlie One']);
      await (view as unknown as { openGrid(id: string): Promise<void> }).openGrid('1');
      container.querySelector<HTMLElement>('.catalog-layer-grid [data-catalog-tool="filters"]')!.click();
      pickOption(view, 'movies-grid-show', 'hidden');
      expect(names()).toEqual(['Bravo']);
    });

    it('hides and marks every copy of a movie from its detail', async () => {
      catalogMock.loadVodInfo.mockResolvedValue(null);
      const { view } = await openWith([{ id: '1', name: 'Cat A' }], [
        vod('10', 'Alpha 4K'), vod('13', 'Alpha'), vod('11', 'Bravo'),
      ]);
      await view.openItem(account, vod('13', 'Alpha'), vi.fn());
      view.focusScope.track(JSON.stringify(['detail', '', 'watched']));
      view.handleAction('select');
      expect(watchlistState.marks['vod|10']).toMatchObject({ watched: true });
      expect(watchlistState.marks['vod|13']).toMatchObject({ watched: true });
      view.focusScope.track(JSON.stringify(['detail', '', 'hide']));
      view.handleAction('select');
      expect(storageMock.setCatalogMarks).toHaveBeenLastCalledWith('x1', 'vod', ['13', '10'], { hidden: true });

      await view.open(account);
      expect(Array.from(container.querySelectorAll('[data-rail-key="cat:1"] .catalog-tile-name'))
        .map(el => el.textContent)).toEqual(['Bravo']);
    });

    it('keeps the ring on the search box while it has the caret, then follows the pointer', async () => {
      await openGrid();
      const input = container.querySelector<HTMLInputElement>('.catalog-filter-input')!;
      input.focus();
      const show = container.querySelector<HTMLElement>('[data-key="movies-grid-show:trigger"]')!;
      show.dispatchEvent(new CustomEvent('nav:hover', { bubbles: true }));
      Focus.flush();
      expect(show.classList.contains('focused')).toBe(false);
      input.blur();
      Focus.flush();
      expect(show.classList.contains('focused')).toBe(true);
    });

    it('keeps the pointer off the titles under the open filter panel', async () => {
      const { view } = await openGrid();
      const tile = container.querySelector<HTMLElement>('.catalog-grid .catalog-tile[data-item-id="12"]')!;
      tile.dispatchEvent(new CustomEvent('nav:hover', { bubbles: true }));
      Focus.flush();
      expect(tile.classList.contains('focused')).toBe(false);
      expect(view.focusScope.focusKey).toContain('movies-grid-sort');
      container.querySelector<HTMLElement>('[data-catalog-filter-scrim]')!.click();
      expect(container.querySelector('.catalog-filters')).toBeNull();
      expect(view.focusScope.focusKey).toBe(JSON.stringify(['grid', '', 'tool:filters']));
    });

    it('keeps the ring where it was when something above takes the keys from the search box', async () => {
      const { view } = await openGrid();
      const input = container.querySelector<HTMLInputElement>('.catalog-filter-input')!;
      view.focusScope.track(JSON.stringify(['grid', '', 'filter-query']));
      view.handleAction('select');
      expect(document.activeElement).toBe(input);
      container.querySelector<HTMLElement>('.catalog-grid .catalog-tile[data-item-id="12"]')!
        .dispatchEvent(new CustomEvent('nav:hover', { bubbles: true }));
      const before = view.focusScope.focusKey;
      const elsewhere = Focus.register({ id: 'test.elsewhere', root: document.body });
      Focus.push(elsewhere);
      Focus.flush();
      expect(document.activeElement).not.toBe(input);
      expect(view.focusScope.focusKey).toBe(before);
      Focus.pop(elsewhere);
    });

    it('forgets a control the pointer left while the search box had the caret, which keeps its ring', async () => {
      await openGrid();
      const input = container.querySelector<HTMLInputElement>('.catalog-filter-input')!;
      input.focus();
      input.dispatchEvent(new CustomEvent('nav:hover', { bubbles: true }));
      Focus.flush();
      const tile = container.querySelector<HTMLElement>('.catalog-grid .catalog-tile[data-item-id="12"]')!;
      tile.dispatchEvent(new CustomEvent('nav:hover', { bubbles: true }));
      tile.dispatchEvent(new CustomEvent('nav:unhover', { bubbles: true }));
      input.dispatchEvent(new CustomEvent('nav:unhover', { bubbles: true }));
      Focus.flush();
      expect(input.classList.contains('focused')).toBe(true);
      input.blur();
      Focus.flush();
      expect(tile.classList.contains('focused')).toBe(false);
    });

    it('applies a search the pointer left before it settled, even from a detail it opened', async () => {
      const { view } = await openGrid();
      vi.useFakeTimers();
      try {
        const input = container.querySelector<HTMLInputElement>('.catalog-filter-input')!;
        input.focus();
        input.value = 'one';
        input.dispatchEvent(new Event('input', { bubbles: true }));
        input.blur();
        expect(names()).toEqual(['Alpha One', 'Charlie One']);
        input.focus();
        input.value = 'alpha';
        input.dispatchEvent(new Event('input', { bubbles: true }));
        void view.openItem(account, titles[1], vi.fn());
        vi.advanceTimersByTime(300);
      } finally {
        vi.useRealTimers();
      }
      view.handleAction('back');
      expect(names()).toEqual(['Alpha One']);
      container.querySelector<HTMLElement>('.catalog-layer-grid [data-catalog-tool="filters"]')!.click();
      expect(container.querySelector<HTMLInputElement>('.catalog-filter-input')!.value).toBe('alpha');
    });

    it('offers the genres of hidden titles while Show lists them', async () => {
      watchlistState.marks['vod|11'] = { hidden: true };
      watchlistState.marks['vod|12'] = { hidden: true };
      const { view } = await openGrid();
      const genres = () => Array.from(container.querySelectorAll('#movies-grid-genre .dropdown-option'))
        .map(el => el.textContent);
      expect(genres()).toEqual(['All genres', 'g1', 'g2']);
      pickOption(view, 'movies-grid-show', 'hidden');
      expect(genres()).toEqual(['All genres', 'g2', 'g3']);
    });

    it('keeps See all on a rail whose hidden titles would otherwise leave no grid', async () => {
      watchlistState.marks['vod|12'] = { hidden: true };
      await openWith([{ id: '1', name: 'Cat A' }], titles);
      expect(container.querySelector('[data-rail-key="cat:1"] .catalog-see-all')).not.toBeNull();
      for (const title of titles) watchlistState.marks[`vod|${title.streamId}`] = { hidden: true };
      container.innerHTML = '';
      Focus.uninstall();
      await openWith([{ id: '1', name: 'Cat A' }], titles);
      expect(container.querySelector('[data-rail-key="cat:1"] .catalog-see-all')).not.toBeNull();
    });

    it('keeps the genre dropdown while its genre still filters the grid', async () => {
      const { view } = await openGrid();
      pickOption(view, 'movies-grid-genre', 'g2');
      expect(names()).toEqual(['Charlie One']);
      watchlistState.marks['vod|10'] = { hidden: true };
      watchlistState.marks['vod|11'] = { hidden: true };
      view.refreshPlaybackState();
      expect(names()).toEqual(['Charlie One']);
      expect(container.querySelector('#movies-grid-genre')).not.toBeNull();
    });

    it('keeps a ring on the filters when clearing the genre drops its dropdown', async () => {
      watchlistState.marks['vod|11'] = { hidden: true };
      const { view } = await openGrid();
      pickOption(view, 'movies-grid-genre', 'g1');
      pickOption(view, 'movies-grid-show', 'hidden');
      expect(names()).toEqual(['Bravo']);
      const all = Array.from(container.querySelectorAll<HTMLElement>('#movies-grid-genre [data-dropdown-value]'))
        .find(el => el.dataset.dropdownValue === 'all')!;
      view.focusScope.track(JSON.stringify(['grid', '', all.getAttribute('data-key')]));
      pressKey(view, 'select');
      expect(container.querySelector('#movies-grid-genre')).toBeNull();
      expect(view.focusScope.focusKey).toContain('movies-grid-show');
    });

    it('moves the hero past a first rail whose titles are all hidden', async () => {
      watchlistState.marks['vod|10'] = { hidden: true };
      catalogMock.loadVodCategories.mockResolvedValue([{ id: '1', name: 'Cat A' }, { id: '2', name: 'Cat B' }]);
      catalogMock.loadVodStreams.mockImplementation((_a: unknown, categoryId: string) =>
        Promise.resolve([vod(`${categoryId}0`, `Movie ${categoryId}`, categoryId)]));
      tallScreen();
      const view = new Movies(container, { onRevealTabBar: vi.fn(), onBack: vi.fn(), onPlayVod: vi.fn(), onSearch: vi.fn() });
      Focus.setBase(() => view.focusScope);
      await view.open(account);
      expect(container.querySelector('.catalog-hero-title')?.textContent).toBe('Movie 2');
    });

    it('keeps a hidden title out of Continue Watching and the Watchlist', async () => {
      storageMock.getResumeList.mockReturnValue([{
        accountId: 'x1', kind: 'vod', itemId: '10', name: 'Alpha One', poster: '', ext: 'mp4',
        position: 100, duration: 600, updatedAt: 1,
      }]);
      watchlistState.entries = [{
        accountId: 'x1', kind: 'vod', itemId: '10', name: 'Alpha One',
        poster: '', rating: '', categoryId: '1', containerExtension: 'mp4', addedAt: 1,
      }];
      catalogMock.loadVodInfo.mockResolvedValue(null);
      const { view } = await openWith([{ id: '1', name: 'Cat A' }], titles);
      expect(container.querySelector('[data-collection-manage="continue"]')).not.toBeNull();
      const tile = container.querySelector<HTMLElement>('.catalog-tile[data-item-id="10"]')!;
      tile.dispatchEvent(new CustomEvent('nav:hover', { bubbles: true }));
      view.handleAction('select');
      await Promise.resolve();
      view.focusScope.track(JSON.stringify(['detail', '', 'hide']));
      view.handleAction('select');
      view.handleAction('back');
      expect(container.querySelector('[data-collection-manage="continue"]')).toBeNull();
      expect(container.querySelector('[data-collection-manage="watchlist"]')).toBeNull();
      expect(container.querySelector('.catalog-tile[data-item-id="10"]')).toBeNull();
    });

    it('drops a genre filter whose last title was hidden', async () => {
      const { view } = await openGrid();
      pickOption(view, 'movies-grid-genre', 'g0');
      expect(names()).toEqual(['Alpha One']);
      watchlistState.marks['vod|10'] = { hidden: true };
      view.refreshPlaybackState();
      expect(names()).toEqual(['Bravo', 'Charlie One']);
    });

    it('says when every title of a category is hidden', async () => {
      for (const title of titles) watchlistState.marks[`vod|${title.streamId}`] = { hidden: true };
      await openGrid();
      expect(container.querySelector('.catalog-grid .catalog-hint')?.textContent)
        .toBe('Every title here is hidden. Choose Show: Hidden to see them.');
    });

    it('drops a search still being typed when another category opens', async () => {
      const { view } = await openGrid();
      vi.useFakeTimers();
      try {
        const input = container.querySelector<HTMLInputElement>('.catalog-filter-input')!;
        input.value = 'one';
        input.dispatchEvent(new Event('input', { bubbles: true }));
        void (view as unknown as { openGrid(id: string): Promise<void> }).openGrid('1');
        vi.advanceTimersByTime(300);
      } finally {
        vi.useRealTimers();
      }
      expect(names()).toEqual(['Alpha One', 'Bravo', 'Charlie One']);
    });

    it('marks a movie watched from its detail', async () => {
      const { view } = await openGrid();
      await view.openItem(account, titles[0], vi.fn());
      view.focusScope.track(JSON.stringify(['detail', '', 'watched']));
      view.handleAction('select');
      expect(storageMock.setCatalogMarks).toHaveBeenCalledWith('x1', 'vod', ['10'], { watched: true });
      expect(storageMock.clearResume).toHaveBeenCalledWith('x1', 'vod', '10');
      expect(container.querySelector('.movies-detail [data-action="watched"]')?.textContent)
        .toContain('Mark as not watched');
    });
  });

  it('reveals the tab bar when Up cannot move within the view', async () => {
    const { view, handlers } = await openWith();
    // Up from the filters at the top has nowhere left to go in the view.
    container.querySelector<HTMLElement>('[data-catalog-tool="filters"]')!
      .dispatchEvent(new CustomEvent('nav:hover', { bubbles: true }));
    view.handleAction('up');
    expect(handlers.onRevealTabBar).toHaveBeenCalled();
  });

  // One failing rail category must not blank every other rail.
  it('drops only the failed rail when one category load rejects', async () => {
    const cats = Array.from({ length: 6 }, (_, i) => ({ id: String(i + 1), name: `Cat ${i + 1}` }));
    catalogMock.loadVodCategories.mockResolvedValue(cats);
    catalogMock.loadVodStreams.mockImplementation((_a: unknown, categoryId: string) =>
      categoryId === '3'
        ? Promise.reject(new Error('timeout'))
        : Promise.resolve([vod(`${categoryId}0`, `Movie ${categoryId}`, categoryId)]));
    tallScreen();
    const warns = vi.spyOn(console, 'warn').mockImplementation(() => undefined);
    const errors = vi.spyOn(console, 'error').mockImplementation(() => undefined);
    const view = new Movies(container, { onRevealTabBar: vi.fn(), onBack: vi.fn(), onPlayVod: vi.fn(), onSearch: vi.fn() });
    Focus.setBase(() => view.focusScope);
    await view.open(account);

    for (const id of ['1', '2', '4', '5', '6']) {
      expect(container.querySelector(`.catalog-tile[data-item-id="${id}0"]`)).not.toBeNull();
    }
    expect(container.querySelector('.catalog-see-all[data-category-id="3"]')).toBeNull();
    expect(eventLines(errors, 'xtream.view.load.failed').join('\n')).toContain('operation=rail mode=vod');
    expect(eventLines(warns, 'xtream.view.rails.partial')[0]).toContain('kept=5 failed=1 empty=0 total=6');
    errors.mockRestore();
    warns.mockRestore();

    // The failed category stays reachable from the column and retries.
    const cat = container.querySelector<HTMLElement>('[data-column-id="c:3"]')!;
    expect(cat).not.toBeNull();
    catalogMock.loadVodStreams.mockResolvedValue([vod('30', 'Movie 3', '3')]);
    cat.click();
    await Promise.resolve(); await Promise.resolve();
    expect(container.querySelector('.catalog-grid .catalog-tile[data-item-id="30"]')).not.toBeNull();
  });

  it('retries a category grid whose load failed when it is opened again', async () => {
    const cats = Array.from({ length: 7 }, (_, i) => ({ id: String(i + 1), name: `Cat ${i + 1}` }));
    const { view } = await openWith(cats, [vod('10', 'Movie One')]);
    const errors = vi.spyOn(console, 'error').mockImplementation(() => undefined);
    const openCategory = async () => {
      container.querySelector<HTMLElement>('[data-column-id="c:7"]')!.click();
      await Promise.resolve(); await Promise.resolve();
    };
    catalogMock.loadVodStreams.mockRejectedValue(new Error('timeout'));
    await openCategory();
    expect(container.querySelector('.catalog-grid .catalog-tile[data-item-id]')).toBeNull();
    expect(eventLines(errors, 'xtream.view.load.failed').join('\n')).toContain('operation=category mode=vod');
    errors.mockRestore();
    container.querySelector<HTMLElement>('[data-column-id="featured"]')!.click();
    void view;

    catalogMock.loadVodStreams.mockResolvedValue([vod('20', 'Movie Two', '7')]);
    await openCategory();
    expect(container.querySelector('.catalog-grid .catalog-tile[data-item-id="20"]')).not.toBeNull();
  });

  it('opens a category from the column, and Back there steps to the column, then the menu', async () => {
    // 7 categories: the first RAIL_CATEGORIES (6) become poster rails; the 7th
    // has none, so only the column reaches it.
    const cats = Array.from({ length: 7 }, (_, i) => ({ id: String(i + 1), name: `Cat ${i + 1}` }));
    const { view, handlers } = await openWith(cats, [vod('10', 'Movie One')]);
    expect(container.querySelector('[data-rail-key="cat:7"]')).toBeNull();
    catalogMock.loadVodStreams.mockResolvedValue([vod('20', 'Movie Two', '7')]);
    container.querySelector<HTMLElement>('[data-column-id="c:7"]')!.click();
    await Promise.resolve(); await Promise.resolve();
    expect(container.querySelector('.catalog-grid')).not.toBeNull();
    expect(container.querySelector('.catalog-tile[data-item-id="20"]')).not.toBeNull();
    expect(container.querySelector('.catalog-column-item.selected')?.getAttribute('data-column-id')).toBe('c:7');
    view.handleAction('back');
    Focus.flush();
    expect(Focus.owner()?.id).toBe('movies.column');
    expect(container.querySelector('.catalog-column-item.focused')?.getAttribute('data-column-id')).toBe('c:7');
    expect(handlers.onBack).not.toHaveBeenCalled();
    Focus.owner()!.handle('back');
    expect(handlers.onBack).toHaveBeenCalledTimes(1);
  });

  it('keeps browse resident under a grid and returns to the same tile', async () => {
    const cats = Array.from({ length: 7 }, (_, i) => ({ id: String(i + 1), name: `Cat ${i + 1}` }));
    const items = Array.from({ length: 30 }, (_, i) => vod(String(10 + i), `Movie ${String(10 + i)}`));
    const { view } = await openWith(cats, items);
    const browse = container.querySelector('.catalog-browse');
    const cat = container.querySelector('.catalog-see-all[data-category-id="1"]') as HTMLElement;
    cat.dispatchEvent(new CustomEvent('nav:hover', { bubbles: true }));
    view.handleAction('select');
    await Promise.resolve(); await Promise.resolve();

    expect(container.querySelector('.catalog-browse')).toBe(browse);
    expect(container.querySelector('.catalog-layer-browse')!.classList)
      .toContain('catalog-layer-hidden');
    expect(container.querySelector('.catalog-layer-grid .focused')?.getAttribute('data-item-id'))
      .toBe('10');
    view.handleAction('back');
    expect(container.querySelector('.catalog-browse')).toBe(browse);
    expect(cat.isConnected).toBe(true);
    expect(cat.classList).toContain('focused');
    expect(container.querySelector('.catalog-grid')).toBeNull();
  });

  it('lands on the next Watchlist tile after removing the opened one', async () => {
    const saved = (id: string, addedAt: number): WatchlistEntry => ({
      accountId: 'x1', kind: 'vod', itemId: id, name: `Saved ${id}`, poster: '',
      rating: '', categoryId: '9', containerExtension: 'mp4', addedAt,
    });
    watchlistState.entries = [saved('41', 3), saved('42', 2), saved('43', 1)];
    catalogMock.loadVodInfo.mockResolvedValue({
      plot: '', cast: '', director: '', genre: '', releaseDate: '', durationSecs: 0,
      poster: '', imdbId: '', tmdbId: '', year: 0,
    });
    const { view } = await openWith();
    container.querySelector('[data-watchlist-item="42"]')!
      .dispatchEvent(new CustomEvent('nav:hover', { bubbles: true }));
    view.handleAction('select');
    await Promise.resolve(); await Promise.resolve();
    container.querySelector('[data-action="watchlist"]')!
      .dispatchEvent(new CustomEvent('nav:hover', { bubbles: true }));
    view.handleAction('select');
    view.handleAction('back');

    expect(container.querySelector('[data-watchlist-item="42"]')).toBeNull();
    expect(container.querySelector('.catalog-browse .focused')?.getAttribute('data-watchlist-item'))
      .toBe('43');
  });

  it('shows browse again after Back from a Search deep link', async () => {
    catalogMock.loadVodInfo.mockResolvedValue({
      plot: '', cast: '', director: '', genre: '', releaseDate: '', durationSecs: 0,
      poster: '', imdbId: '', tmdbId: '', year: 0,
    });
    const { view } = await openWith([{ id: '1', name: 'Cat A' }], [vod('10', 'Movie One'), vod('11', 'Movie Two')]);
    const tile = container.querySelector('.catalog-tile[data-item-id="11"]') as HTMLElement;
    tile.dispatchEvent(new CustomEvent('nav:hover', { bubbles: true }));
    const back = vi.fn();
    await view.openItem(account, vod('99', 'Found Movie'), back);
    expect(container.querySelector('.movies-detail')).not.toBeNull();
    const logs = vi.spyOn(console, 'log');
    view.handleAction('back');
    Focus.flush();
    expect(eventLines(logs, 'nav.focus.repaired')).toEqual([]);
    logs.mockRestore();

    expect(back).toHaveBeenCalled();
    expect(container.querySelector('.catalog-layer-browse')!.classList)
      .not.toContain('catalog-layer-hidden');
    expect(container.querySelector('.movies-detail')).toBeNull();
    expect(tile.classList).toContain('focused');
  });

  it('reloads a browse a Search deep link interrupted once it is shown again', async () => {
    catalogMock.loadVodInfo.mockResolvedValue({
      plot: '', cast: '', director: '', genre: '', releaseDate: '', durationSecs: 0,
      poster: '', imdbId: '', tmdbId: '', year: 0,
    });
    catalogMock.loadVodCategories.mockReturnValueOnce(new Promise(() => {}));
    catalogMock.loadVodStreams.mockResolvedValue([vod('10', 'Movie One')]);
    const view = new Movies(container, { onRevealTabBar: vi.fn(), onBack: vi.fn(), onPlayVod: vi.fn(), onSearch: vi.fn() });
    Focus.setBase(() => view.focusScope);
    void view.open(account);
    await view.openItem(account, vod('99', 'Found Movie'), vi.fn());
    catalogMock.loadVodCategories.mockResolvedValue([{ id: '1', name: 'Cat A' }]);
    const backLogs = vi.spyOn(console, 'log');
    view.handleAction('back');
    Focus.flush();
    expect(eventLines(backLogs, 'nav.focus.repaired')).toEqual([]);
    backLogs.mockRestore();
    await Promise.resolve(); await Promise.resolve();
    // Not behind Search: only once the section is shown again.
    expect(catalogMock.loadVodCategories).toHaveBeenCalledTimes(1);
    const logs = vi.spyOn(console, 'log');
    view.ensureLoaded(account);
    expect(eventLines(logs, 'xtream.view.reload')).toEqual([
      expect.stringMatching(/operation=browse mode=vod reason=stale$/),
    ]);
    logs.mockRestore();
    await vi.waitFor(() => expect(container.querySelector('.catalog-browse')).not.toBeNull());
    expect(catalogMock.loadVodCategories).toHaveBeenCalledTimes(2);
    expect(container.querySelector('.catalog-tile[data-item-id="10"]')).not.toBeNull();
  });

  // A bar above the catalog that holds the keys while it is open.
  function openBar(): { close(): void } {
    const bar = document.createElement('div');
    bar.innerHTML = '<button data-focusable data-key="b1"></button>';
    document.body.appendChild(bar);
    let open = true;
    Focus.push(Focus.register({ id: 'bar', root: bar, tier: Tier.bar, when: () => open }));
    Focus.flush();
    return { close: () => { open = false; Focus.flush(); } };
  }

  it('keeps a tile dark once the pointer left it under an open bar', async () => {
    await openWith([{ id: '1', name: 'Cat A' }], [vod('10', 'Movie One'), vod('11', 'Movie Two')]);
    FocusRing.install(() => ({ root: Focus.owner()?.root() ?? null }));
    Focus.install();
    try {
      const bar = openBar();
      const tile = container.querySelector<HTMLElement>('.catalog-tile[data-item-id="11"]')!;
      tile.dispatchEvent(new CustomEvent('nav:hover', { bubbles: true }));
      Focus.flush();
      expect(tile.classList.contains('focused')).toBe(true);
      tile.dispatchEvent(new CustomEvent('nav:unhover', { bubbles: true }));

      bar.close();
      expect(container.querySelectorAll('.focused')).toHaveLength(0);
    } finally {
      FocusRing.uninstall();
    }
  });

  it('brings the remembered tile back in view when the section resumes', async () => {
    const { view } = await openWith([{ id: '1', name: 'Cat A' }], [vod('10', 'Movie One'), vod('11', 'Movie Two')]);
    const tile = container.querySelector<HTMLElement>('.catalog-tile[data-item-id="11"]')!;
    tile.dispatchEvent(new CustomEvent('nav:hover', { bubbles: true }));
    Focus.flush();
    const key = view.focusScope.focusKey;
    expect(tile.classList.contains('focused')).toBe(true);
    tile.dispatchEvent(new CustomEvent('nav:unhover', { bubbles: true }));
    Focus.flush();
    expect(tile.classList.contains('focused')).toBe(false);

    const reveal = vi.spyOn(view as unknown as { revealKey(k: string): boolean | null }, 'revealKey');
    view.resumeFocus();
    Focus.flush();
    expect(view.focusScope.focusKey).toBe(key);
    expect(reveal).toHaveBeenCalledWith(key);
    expect(tile.classList.contains('focused')).toBe(true);
  });

  it('lands on the first shown detail button when the focused one is gone', async () => {
    catalogMock.loadVodInfo.mockResolvedValue({
      plot: '', cast: '', director: '', genre: '', releaseDate: '', durationSecs: 0,
      poster: '', imdbId: '', tmdbId: '', year: 0,
    });
    storageMock.getResume.mockReturnValue({ position: 60, duration: 600 } as never);
    const { view } = await openWith();
    await view.openItem(account, vod('99', 'Found Movie'), vi.fn());
    const button = (key: string) =>
      container.querySelector<HTMLElement>(`.movies-detail [data-key="${key}"]`)!;
    button('resume').style.display = 'none';
    const rect = vi.spyOn(Element.prototype, 'getBoundingClientRect').mockImplementation(function (this: Element) {
      const shown = !(this as HTMLElement).closest('[style*="display: none"], .catalog-layer-hidden');
      return { x: 0, y: 0, top: 0, left: 0, right: shown ? 100 : 0, bottom: shown ? 40 : 0,
        width: shown ? 100 : 0, height: shown ? 40 : 0, toJSON: () => ({}) } as DOMRect;
    });
    try {
      document.documentElement.classList.add('keyboard-nav');
      view.focusScope.track(JSON.stringify(['detail', '', 'gone']));
      Focus.flush();
      expect(button('play').classList.contains('focused')).toBe(true);

      view.focusScope.track(null);
      view.focusScope.enter('key');
      Focus.flush();
      expect(button('play').classList.contains('focused')).toBe(true);
      expect(button('resume').classList.contains('focused')).toBe(false);
    } finally {
      rect.mockRestore();
    }
  });

  it('rings a detail opened from Search after the pointer left the last one', async () => {
    catalogMock.loadVodInfo.mockResolvedValue({
      plot: '', cast: '', director: '', genre: '', releaseDate: '', durationSecs: 0,
      poster: '', imdbId: '', tmdbId: '', year: 0,
    });
    const { view } = await openWith();
    await view.openItem(account, vod('98', 'First Find'), vi.fn());
    container.querySelector('.movies-detail .focused')!
      .dispatchEvent(new CustomEvent('nav:unhover', { bubbles: true }));
    Focus.flush();
    expect(container.querySelector('.movies-detail .focused')).toBeNull();

    await view.openItem(account, vod('99', 'Second Find'), vi.fn());
    expect(container.querySelector('.movies-detail')?.textContent).toContain('Second Find');
    Focus.flush();
    expect(container.querySelector('.movies-detail .focused')).not.toBeNull();
  });

  it('keeps the ring hidden when the detail it was hidden on loses that button', async () => {
    let resolveInfo!: (info: unknown) => void;
    catalogMock.loadVodInfo.mockReturnValueOnce(new Promise((r) => { resolveInfo = r; }));
    storageMock.getResume.mockReturnValue({ position: 60, duration: 600 } as never);
    const { view } = await openWith();
    void view.openItem(account, vod('99', 'Found Movie'), vi.fn());
    const resume = container.querySelector('.movies-detail [data-key="resume"]') as HTMLElement;
    resume.dispatchEvent(new CustomEvent('nav:hover', { bubbles: true }));
    resume.dispatchEvent(new CustomEvent('nav:unhover', { bubbles: true }));
    Focus.flush();
    expect(container.querySelector('.movies-detail .focused')).toBeNull();

    storageMock.getResume.mockReturnValue(null);
    resolveInfo({
      plot: '', cast: '', director: '', genre: '', releaseDate: '', durationSecs: 0,
      poster: '', imdbId: '', tmdbId: '', year: 0,
    });
    await vi.waitFor(() =>
      expect(container.querySelector('.movies-detail [data-key="resume"]')).toBeNull());
    Focus.flush();
    expect(container.querySelector('.movies-detail .focused')).toBeNull();
  });

  it('keeps a second deep-linked detail when the section is shown again', async () => {
    catalogMock.loadVodInfo.mockResolvedValue({
      plot: '', cast: '', director: '', genre: '', releaseDate: '', durationSecs: 0,
      poster: '', imdbId: '', tmdbId: '', year: 0,
    });
    catalogMock.loadVodCategories.mockReturnValueOnce(new Promise(() => {}));
    const view = new Movies(container, { onRevealTabBar: vi.fn(), onBack: vi.fn(), onPlayVod: vi.fn(), onSearch: vi.fn() });
    Focus.setBase(() => view.focusScope);
    void view.open(account);
    await view.openItem(account, vod('98', 'First Find'), vi.fn());
    view.handleAction('back');
    await view.openItem(account, vod('99', 'Second Find'), vi.fn());
    view.ensureLoaded(account);

    expect(catalogMock.loadVodCategories).toHaveBeenCalledTimes(1);
    expect(container.querySelector('.movies-detail')?.textContent).toContain('Second Find');
  });

  it('reopens browse on the active account when the section is shown again', async () => {
    const { view } = await openWith();
    const logs = vi.spyOn(console, 'log');
    view.ensureLoaded(account);
    expect(catalogMock.loadVodCategories).toHaveBeenCalledTimes(1);
    expect(eventLines(logs, 'xtream.view.reload')).toEqual([]);

    const other: PlaylistEntry = { ...account, id: 'x2' };
    view.ensureLoaded(other);
    expect(eventLines(logs, 'xtream.view.reload')).toEqual([
      expect.stringMatching(/operation=browse mode=vod reason=account$/),
    ]);
    logs.mockRestore();
    await vi.waitFor(() => expect(catalogMock.loadVodCategories).toHaveBeenCalledTimes(2));
    expect(catalogMock.loadVodCategories).toHaveBeenLastCalledWith(other, expect.anything());
  });

  it('stays in browse when Featured replaces a category grid that is still loading', async () => {
    const cats = Array.from({ length: 7 }, (_, i) => ({ id: String(i + 1), name: `Cat ${i + 1}` }));
    const { view } = await openWith(cats, [vod('10', 'Movie One')]);
    let resolve!: (items: unknown[]) => void;
    catalogMock.loadVodStreams.mockReturnValueOnce(new Promise((r) => { resolve = r; }));
    container.querySelector<HTMLElement>('[data-column-id="c:7"]')!.click();
    expect(container.querySelector('.catalog-layer-grid .catalog-loading')).not.toBeNull();
    // The hidden browse no longer takes OK while the grid loads.
    expect(container.querySelector('.catalog-layer-browse .focused')).toBeNull();
    const loads = catalogMock.loadVodStreams.mock.calls.length;
    view.handleAction('select');
    expect(catalogMock.loadVodStreams).toHaveBeenCalledTimes(loads);
    container.querySelector<HTMLElement>('[data-column-id="featured"]')!.click();
    const logs = vi.spyOn(console, 'log');
    resolve([vod('20', 'Movie Two', '7')]);
    await Promise.resolve(); await Promise.resolve(); await Promise.resolve();
    expect(eventLines(logs, 'xtream.view.load.superseded')).toEqual([
      expect.stringMatching(/operation=category mode=vod reason=left$/),
    ]);
    logs.mockRestore();

    expect(container.querySelector('.catalog-grid')).toBeNull();
    expect(container.querySelector('.catalog-layer-browse')!.classList)
      .not.toContain('catalog-layer-hidden');
  });

  it('finds the origin rail of a category id that needs selector escaping', async () => {
    catalogMock.loadVodInfo.mockResolvedValue({
      plot: '', cast: '', director: '', genre: '', releaseDate: '', durationSecs: 0,
      poster: '', imdbId: '', tmdbId: '', year: 0,
    });
    const id = 'q"1\\';
    const { view } = await openWith([{ id, name: 'Cat Q' }], [vod('10', 'Movie One', id), vod('11', 'Movie Two', id)]);
    const tile = container.querySelector('.catalog-tile[data-item-id="11"]') as HTMLElement;
    tile.dispatchEvent(new CustomEvent('nav:hover', { bubbles: true }));
    view.handleAction('select');
    await Promise.resolve(); await Promise.resolve();
    // Browse rebuilds the tile as a new node, so focus must find it by rail.
    tile.remove();
    expect(() => view.handleAction('back')).not.toThrow();
    expect(container.querySelector('.catalog-browse .focused')?.getAttribute('data-item-id'))
      .toBe('11');
  });

  // Issue 77: rails stop at RAIL_ITEMS, so every category's full grid must stay
  // reachable — through See all on a rail and through the category column.
  const eightFullCategories = async () => {
    const cats = Array.from({ length: 8 }, (_, i) => ({ id: String(i + 1), name: `Cat ${String(i + 1)}` }));
    catalogMock.loadVodCategories.mockResolvedValue(cats);
    catalogMock.loadVodStreams.mockImplementation((_account: PlaylistEntry, categoryId: string) =>
      Promise.resolve(Array.from({ length: 50 }, (_, i) => vod(`${categoryId}-${String(i)}`, `Movie ${String(i)}`, categoryId))));
    tallScreen();
    const view = new Movies(container, { onRevealTabBar: vi.fn(), onBack: vi.fn(), onPlayVod: vi.fn(), onSearch: vi.fn() });
    Focus.setBase(() => view.focusScope);
    await view.open(account);
    return view;
  };
  const selectAndSettle = async (view: Movies, el: HTMLElement) => {
    el.dispatchEvent(new CustomEvent('nav:hover', { bubbles: true }));
    view.handleAction('select');
    await Promise.resolve();
    await Promise.resolve();
  };

  it('opens the full grid of every category from browse', async () => {
    const view = await eightFullCategories();
    // The grid shares the screen with the category column.
    const fullHeight = new VirtualGrid({
      columnStride: 244, rowStride: 395, overscanRows: 0, fallbackViewportWidth: 1352, fallbackViewportHeight: 900,
    })
      .getTotalSize(50, 1352);

    for (let id = 1; id <= 6; id++) {
      const rail = container.querySelector<HTMLElement>(`.catalog-see-all[data-category-id="${String(id)}"]`)!
        .closest<HTMLElement>('.catalog-rail')!;
      expect(rail.querySelectorAll('.catalog-tile[data-item-id]').length).toBe(20);
      const seeAll = rail.querySelector<HTMLElement>('.catalog-see-all')!;
      expect(seeAll.textContent).toContain('See all');
      expect(seeAll.textContent).toContain('50 movies');
      await selectAndSettle(view, seeAll);
      expect(container.querySelector('.catalog-grid-title')?.textContent).toBe(`Cat ${String(id)}`);
      expect(container.querySelector<HTMLElement>('.catalog-grid-track')?.style.height)
        .toBe(`${String(fullHeight)}px`);
      view.handleAction('back');
    }

    const entries = Array.from(container.querySelectorAll<HTMLElement>('.catalog-column-item'))
      .map((el) => el.dataset.columnId);
    expect(entries).toEqual(['featured', 'c:1', 'c:2', 'c:3', 'c:4', 'c:5', 'c:6', 'c:7', 'c:8']);
    container.querySelector<HTMLElement>('[data-column-id="c:2"]')!.click();
    await Promise.resolve(); await Promise.resolve();
    expect(container.querySelector('.catalog-grid-title')?.textContent).toBe('Cat 2');
  });

  it('returns focus to See all when backing out of its grid', async () => {
    const view = await eightFullCategories();
    await selectAndSettle(view, container.querySelector<HTMLElement>('.catalog-see-all[data-category-id="3"]')!);
    view.handleAction('back');
    const focused = container.querySelector<HTMLElement>('.focused');
    expect(focused?.classList.contains('catalog-see-all')).toBe(true);
    expect(focused?.dataset.categoryId).toBe('3');
  });

  const noInfo = { plot: '', cast: '', director: '', genre: '', releaseDate: '', durationSecs: 0, poster: '', imdbId: '', tmdbId: '', year: 0 };
  const focusedKey = () => container.querySelector<HTMLElement>('.focused')?.dataset.key;

  it('returns focus to See all after detail, grid, and back to browse', async () => {
    catalogMock.loadVodInfo.mockResolvedValue(noInfo);
    const view = await eightFullCategories();
    await selectAndSettle(view, container.querySelector<HTMLElement>('.catalog-see-all[data-category-id="4"]')!);
    await selectAndSettle(view, container.querySelector<HTMLElement>('.catalog-grid .catalog-tile[data-item-id="4-30"]')!);
    expect(container.querySelector('.movies-detail')).not.toBeNull();
    view.handleAction('back');
    expect(container.querySelector('.catalog-grid')).not.toBeNull();
    view.handleAction('back');
    expect(focusedKey()).toBe('all:4');
  });

  it('shows a locked category as locked on its See all tile too', async () => {
    const lockState = vi.spyOn(ParentalControlService, 'groupLockState').mockImplementation(
      (targets) => (targets.some((target) => 'categoryId' in target && target.categoryId === '2') ? 'locked' : null));
    try {
      await eightFullCategories();
      expect(container.querySelector('.catalog-see-all[data-category-id="2"] .lock-badge.is-locked')).not.toBeNull();
      expect(container.querySelector('.catalog-see-all[data-category-id="1"] .lock-badge')).toBeNull();
    } finally {
      lockState.mockRestore();
    }
  });

  it('keeps focus in the Watchlist rail after the origin title is removed', async () => {
    catalogMock.loadVodInfo.mockResolvedValue(noInfo);
    storageMock.getResumeList.mockReturnValue([
      { accountId: 'x1', kind: 'vod', itemId: '1-5', categoryId: '1', name: 'Movie 5', poster: '', ext: 'mp4', position: 100, duration: 6000, updatedAt: 1 },
    ]);
    watchlistState.entries = ['42', '43'].map((itemId, i) => ({
      accountId: 'x1', kind: 'vod' as const, itemId, name: `Saved ${itemId}`, poster: '',
      rating: '', categoryId: '1', containerExtension: 'mp4', addedAt: 2 - i,
    }));
    const view = await eightFullCategories();
    await selectAndSettle(view, container.querySelector<HTMLElement>('[data-watchlist-item="42"]')!);
    await selectAndSettle(view, container.querySelector<HTMLElement>('[data-action="watchlist"]')!);
    view.handleAction('back');
    expect(container.querySelector('[data-watchlist-item="42"]')).toBeNull();
    expect(focusedKey()).toBe('w:43');
  });

  it('returns focus to the rail tile a detail was opened from', async () => {
    catalogMock.loadVodInfo.mockResolvedValue(noInfo);
    const view = await eightFullCategories();
    await selectAndSettle(view, container.querySelector<HTMLElement>('.catalog-tile[data-item-id="2-14"]')!);
    expect(container.querySelector('.movies-detail')).not.toBeNull();
    view.handleAction('back');
    expect(focusedKey()).toBe('i:2:2-14');
  });

  it('returns focus to the Continue tile, not its twin in a category rail', async () => {
    catalogMock.loadVodInfo.mockResolvedValue(noInfo);
    storageMock.getResumeList.mockReturnValue([
      { accountId: 'x1', kind: 'vod', itemId: '1-5', categoryId: '1', name: 'Movie 5', poster: '', ext: 'mp4', position: 100, duration: 6000, updatedAt: 1 },
    ]);
    const view = await eightFullCategories();
    const twin = container.querySelector<HTMLElement>('[data-rail-key="continue"] .catalog-tile')!;
    expect(container.querySelectorAll(`[data-key="${twin.dataset.key!}"]`).length).toBe(2);
    await selectAndSettle(view, twin);
    view.handleAction('back');
    expect(container.querySelector('.focused')?.closest<HTMLElement>('[data-rail-key]')?.dataset.railKey)
      .toBe('continue');
  });

  it('returns the keys to a column entry beyond the first rendered window', async () => {
    const cats = Array.from({ length: 60 }, (_, i) => ({ id: String(i + 1), name: `Cat ${String(i + 1)}` }));
    catalogMock.loadVodCategories.mockResolvedValue(cats);
    catalogMock.loadVodStreams.mockResolvedValue([]);
    const view = new Movies(container, { onRevealTabBar: vi.fn(), onBack: vi.fn(), onPlayVod: vi.fn(), onSearch: vi.fn() });
    Focus.setBase(() => view.focusScope);
    await view.open(account);
    view.handleAction('back'); // the column takes the keys
    const column = Focus.owner()!;
    expect(column.id).toBe('movies.column');
    for (let i = 0; i < 41; i++) column.handle('down');
    Focus.flush();
    expect(focusedKey()).toBe('col:c:41');
    // Only the rows around the focus render.
    expect(container.querySelector('[data-column-id="c:1"]')).toBeNull();
    column.handle('right');
    await Promise.resolve();
    await Promise.resolve();
    expect(container.querySelector('.catalog-grid-title')?.textContent).toBe('Cat 41');
    view.handleAction('back');
    Focus.flush();
    expect(focusedKey()).toBe('col:c:41');
  });

  describe('rail edge gutter', () => {
    // A 1000px scrollport scrolled to 500, holding 220px tiles.
    const stubRail = (tileStart: number) => {
      const track = container.querySelector<HTMLElement>('[data-rail-key="cat:1"] .catalog-rail-track')!;
      const tile = track.querySelector<HTMLElement>('.catalog-tile[data-item-id="1-3"]')!;
      let scrollLeft = 500;
      const writes: { value: number; behavior: string }[] = [];
      Object.defineProperty(track, 'scrollLeft', {
        configurable: true,
        get: () => scrollLeft,
        set: (value: number) => { writes.push({ value, behavior: track.style.scrollBehavior }); scrollLeft = value; },
      });
      Object.defineProperty(track, 'clientWidth', { configurable: true, value: 1000 });
      Object.defineProperty(tile, 'offsetWidth', { configurable: true, value: 220 });
      track.getBoundingClientRect = () => ({ left: 0 } as DOMRect);
      tile.getBoundingClientRect = () => ({ left: tileStart - scrollLeft } as DOMRect);
      track.style.scrollBehavior = 'smooth';
      return { track, tile, writes };
    };
    const keyboard = (on: boolean) => document.documentElement.classList.toggle('keyboard-nav', on);
    // The pointer rests on the tile and leaves; the first key only shows
    // the ring there, and brings the tile into view.
    const keyOnto = (view: Movies, tile: HTMLElement) => {
      tile.dispatchEvent(new CustomEvent('nav:hover', { bubbles: true }));
      tile.dispatchEvent(new CustomEvent('nav:unhover', { bubbles: true }));
      Focus.flush();
      pressKey(view, 'right');
      keyboard(false);
    };

    it('nudges a flush, fully visible tile instantly', async () => {
      const view = await eightFullCategories();
      const { track, tile, writes } = stubRail(1280); // ends exactly at 1500
      keyOnto(view, tile);
      expect(writes).toEqual([{ value: 1512 - 1000, behavior: 'auto' }]);
      expect(track.style.scrollBehavior).toBe('smooth');
      expect(focusedKey()).toBe(tile.dataset.key);
    });

    it('retargets the smooth scroll for a tile still out of view', async () => {
      const view = await eightFullCategories();
      const { tile, writes } = stubRail(1400);
      keyOnto(view, tile);
      expect(writes).toEqual([{ value: 1632 - 1000, behavior: 'smooth' }]);
    });

    it('leaves the rail alone when a pointer focuses an edge tile', async () => {
      await eightFullCategories();
      keyboard(false);
      const { tile, writes } = stubRail(1280);
      tile.dispatchEvent(new CustomEvent('nav:hover', { bubbles: true }));
      expect(writes).toEqual([]);
    });
  });

  it('omits See all when a rail already shows the whole category', async () => {
    await openWith([{ id: '1', name: 'Cat A' }], Array.from({ length: 20 }, (_, i) => vod(String(i), `Movie ${String(i)}`)));
    expect(container.querySelectorAll('.catalog-tile[data-item-id]').length).toBe(20);
    expect(container.querySelector('.catalog-see-all')).toBeNull();
  });

  it('virtualizes 50,000 categories and a 50,000-item grid', async () => {
    const cats = Array.from(
      { length: 50_000 },
      (_, i) => ({ id: String(i + 1), name: `Category ${String(i + 1)}` }),
    );
    const streams = Array.from(
      { length: 50_000 },
      (_, i) => vod(String(i), `Movie ${String(i)}`, '7'),
    );
    const { view } = await openWith(cats, streams);

    // Featured, then every category under its divider, one 64px row each.
    expect(container.querySelectorAll('.catalog-column-item').length).toBeLessThan(40);
    expect(container.querySelector<HTMLElement>('.catalog-column-track')?.style.height)
      .toBe(`${String(50_001 * 64 + 25)}px`);

    container.querySelector<HTMLElement>('[data-column-id="c:7"]')!.click();
    await Promise.resolve();
    await Promise.resolve();
    void view;

    expect(container.querySelectorAll('.catalog-grid-cell').length).toBeLessThan(60);
    // Five columns beside the category column.
    expect(container.querySelector<HTMLElement>('.catalog-grid-track')?.style.height)
      .toBe(`${String(50_000 / 5 * 395)}px`);
  });

  it('re-renders a scrolled category column only when its window changes', async () => {
    const cats = Array.from({ length: 200 }, (_, i) => ({ id: String(i + 1), name: `Category ${String(i + 1)}` }));
    const { view } = await openWith(cats, [vod('1', 'Movie 1', '1')]);
    const column = (view as unknown as { column: { render(): void } }).column;
    const list = container.querySelector<HTMLElement>('.catalog-column-list')!;
    const render = vi.spyOn(column, 'render');
    const scrollTo = (top: number): void => {
      list.scrollTop = top;
      list.dispatchEvent(new Event('scroll'));
    };
    // A wheel moves a few pixels at a time; the same rows stay.
    for (const top of [10, 20, 30]) scrollTo(top);
    expect(render).not.toHaveBeenCalled();
    scrollTo(64 * 100);
    expect(render).toHaveBeenCalledTimes(1);
    expect(container.querySelector('[data-column-id="c:100"]')).not.toBeNull();
  });

  // The grid virtualizer is only measured while rendering, so a call to
  // getTotalSize is the observable trace of a full grid render.
  const openGrid = async () => {
    const streams = Array.from(
      { length: 50 },
      (_, index) => vod(String(index), `Movie ${String(index)}`, '7'),
    );
    const cats = Array.from(
      { length: 7 },
      (_, index) => ({ id: String(index + 1), name: `Cat ${String(index + 1)}` }),
    );
    const { view } = await openWith(cats, streams);
    container.querySelector<HTMLElement>('[data-column-id="c:7"]')!.click();
    await Promise.resolve();
    await Promise.resolve();
    // The keys go to the grid the column opened.
    Focus.owner()!.handle('right');
    return view;
  };

  it('leaves the scope key alone when a hidden layer reports a hover', async () => {
    const view = await openGrid();
    const key = view.focusScope.focusKey;
    expect(key).not.toBeNull();
    container.querySelector<HTMLElement>('.catalog-layer-hidden .catalog-tile[data-item-id]')!
      .dispatchEvent(new CustomEvent('nav:hover', { bubbles: true }));
    expect(view.focusScope.focusKey).toBe(key);
  });

  it('moves focus inside the window without re-rendering the grid', async () => {
    const view = await openGrid();
    const rendered = vi.spyOn(VirtualGrid.prototype, 'getTotalSize');
    view.handleAction('right');
    expect(rendered).not.toHaveBeenCalled();
    expect(container.querySelector(
      '[data-grid-index="1"] [data-focusable].focused',
    )).not.toBeNull();
    expect(container.querySelector(
      '[data-grid-index="0"] [data-focusable].focused',
    )).toBeNull();
    rendered.mockRestore();
  });

  it('re-renders the grid once a focus move scrolls the window', async () => {
    const view = await openGrid();
    const rendered = vi.spyOn(VirtualGrid.prototype, 'getTotalSize');
    view.handleAction('down');
    expect(rendered).not.toHaveBeenCalled();
    view.handleAction('down');
    expect(rendered).toHaveBeenCalled();
    // Five columns beside the category column.
    expect(container.querySelector(
      '[data-grid-index="10"] [data-focusable].focused',
    )).not.toBeNull();
    rendered.mockRestore();
  });

  it('renders the window once per step while Down is held, keeping one ring', async () => {
    const view = await openGrid();
    const grid = container.querySelector<HTMLElement>('.catalog-grid')!;
    const track = container.querySelector<HTMLElement>('.catalog-grid-track')!;
    // A smooth scroll still on its way: the live offset trails each write
    // by one step.
    let writes = 0;
    let live = 0;
    let target = 0;
    Object.defineProperty(grid, 'scrollTop', {
      configurable: true,
      get: () => live,
      set: (value: number) => { writes++; live = target; target = value; },
    });
    grid.getBoundingClientRect = () => ({ top: 0 } as DOMRect);
    track.getBoundingClientRect = () => ({ top: 126 - grid.scrollTop } as DOMRect);
    const rendered = vi.spyOn(VirtualGrid.prototype, 'getTotalSize');
    pressKey(view, 'down');
    pressKey(view, 'down');
    const perRender = rendered.mock.calls.length;
    expect(perRender).toBeGreaterThan(0);
    for (let step = 0; step < 4; step++) {
      rendered.mockClear();
      writes = 0;
      pressKey(view, 'down');
      expect(rendered.mock.calls.length).toBeLessThanOrEqual(perRender);
      expect(writes).toBeLessThanOrEqual(1);
      expect(container.querySelectorAll('.catalog-grid .focused')).toHaveLength(1);
    }
    expect(live).toBeLessThan(target);

    // The row in view by the window's own offset needs no scroll, however
    // far the live offset trails.
    rendered.mockClear();
    writes = 0;
    pressKey(view, 'right');
    expect(rendered).not.toHaveBeenCalled();
    expect(writes).toBe(0);
    expect(container.querySelectorAll('.catalog-grid .focused')).toHaveLength(1);
    rendered.mockRestore();
  });

  it('leaves free grid scrolling where it stops', async () => {
    const cats = Array.from(
      { length: 7 },
      (_, index) => ({ id: String(index + 1), name: `Cat ${String(index + 1)}` }),
    );
    const streams = Array.from(
      { length: 50 },
      (_, index) => vod(String(index), `Movie ${String(index)}`, '7'),
    );
    const { view } = await openWith(cats, streams);
    container.querySelector<HTMLElement>('[data-column-id="c:7"]')!.click();
    await Promise.resolve();
    await Promise.resolve();
    void view;

    vi.useFakeTimers();
    try {
      const grid = container.querySelector<HTMLElement>('.catalog-grid')!;
      const track = container.querySelector<HTMLElement>('.catalog-grid-track')!;
      Object.defineProperty(grid, 'clientHeight', { value: 900, configurable: true });
      grid.getBoundingClientRect = () => ({ top: 0 } as DOMRect);
      track.getBoundingClientRect = () => ({ top: 126 - grid.scrollTop } as DOMRect);
      grid.scrollTop = 577;
      grid.dispatchEvent(new Event('scroll', { bubbles: true }));
      vi.advanceTimersByTime(1000);

      expect(grid.scrollTop).toBe(577);
    } finally {
      vi.useRealTimers();
    }
  });

  it('steps Back from browse to the column, then toward the menu', async () => {
    const { view, handlers } = await openWith();
    view.handleAction('back');
    expect(handlers.onBack).not.toHaveBeenCalled();
    expect(Focus.owner()?.id).toBe('movies.column');
    Focus.owner()!.handle('back');
    expect(handlers.onBack).toHaveBeenCalledTimes(1);
  });

  it('refreshes the Continue rail from storage on each browse render', async () => {
    const { StorageService } = await import('../services/storage-service');
    const getResumeList = StorageService.getResumeList as ReturnType<typeof vi.fn>;
    getResumeList.mockReturnValue([]);
    catalogMock.loadVodInfo.mockResolvedValue({
      plot: '', cast: '', director: '', genre: '', releaseDate: '', durationSecs: 0, poster: '', imdbId: '', tmdbId: '', year: 0,
    });
    const { view } = await openWith();
    expect(container.textContent).not.toContain('Continue Watching');

    // A movie is watched, so a resume entry now exists; walking detail -> browse
    // should surface it without re-entering the section.
    getResumeList.mockReturnValue([
      { accountId: 'x1', kind: 'vod', itemId: '10', name: 'Movie One', poster: '', ext: 'mp4', position: 100, duration: 6000, updatedAt: 1 },
    ]);
    const tile = container.querySelector('.catalog-tile[data-item-id="10"]') as HTMLElement;
    tile.dispatchEvent(new CustomEvent('nav:hover', { bubbles: true }));
    view.handleAction('select');
    await Promise.resolve(); await Promise.resolve();
    view.handleAction('back'); // detail -> browse re-render
    expect(container.textContent).toContain('Continue Watching');
  });
});

describe('Movies detail', () => {
  it('removes only the movie progress and moves focus off the disappearing detail action', async () => {
    storageMock.getResume.mockReturnValue({
      accountId: 'x1', kind: 'vod', itemId: '10', name: 'Title 1', poster: '', ext: 'mp4',
      position: 100, duration: 600, updatedAt: 1,
    });
    catalogMock.loadVodInfo.mockResolvedValue(null);
    const { view } = await openWith();
    const tile = container.querySelector<HTMLElement>('.catalog-tile[data-item-id="10"]')!;
    tile.dispatchEvent(new CustomEvent('nav:hover', { bubbles: true }));
    pressKey(view, 'select');
    await Promise.resolve();
    const remove = container.querySelector<HTMLElement>('[data-action="remove-resume"]')!;
    remove.dispatchEvent(new CustomEvent('nav:hover', { bubbles: true }));
    storageMock.clearResume.mockImplementationOnce(() => { storageMock.getResume.mockReturnValue(null); });
    pressKey(view, 'select');
    expect(storageMock.clearResume).toHaveBeenCalledExactlyOnceWith('x1', 'vod', '10');
    expect(storageMock.removeWatchlist).not.toHaveBeenCalled();
    expect(container.querySelector('[data-action="remove-resume"]')).toBeNull();
    expect(container.querySelector('.movies-detail .focused')?.getAttribute('data-key')).toBe('play');
    expect(toastMock.showToast).toHaveBeenCalledWith('Removed from Continue Watching');
  });

  it('adds and removes the movie from Watchlist without losing button focus', async () => {
    catalogMock.loadVodInfo.mockResolvedValue({
      plot: '', cast: '', director: '', genre: '', releaseDate: '', durationSecs: 0,
      poster: '', imdbId: '', tmdbId: '', year: 0,
    });
    const { view } = await openWith();
    const tile = container.querySelector('.catalog-tile[data-item-id="10"]') as HTMLElement;
    tile.dispatchEvent(new CustomEvent('nav:hover', { bubbles: true }));
    view.handleAction('select');
    await Promise.resolve(); await Promise.resolve();

    const button = container.querySelector('[data-action="watchlist"]') as HTMLElement;
    button.dispatchEvent(new CustomEvent('nav:hover', { bubbles: true }));
    view.handleAction('select');
    expect(storageMock.toggleWatchlist).toHaveBeenCalledWith(expect.objectContaining({
      accountId: 'x1', kind: 'vod', itemId: '10', name: 'Movie One',
    }));
    expect(container.querySelector('[data-action="watchlist"]')?.textContent).toContain('Remove from Watchlist');
    Focus.flush();
    expect(container.querySelector('.focused')?.getAttribute('data-key')).toBe('watchlist');
    expect(toastMock.showToast).toHaveBeenLastCalledWith('Added to Watchlist');

    view.handleAction('select');
    expect(container.querySelector('[data-action="watchlist"]')?.textContent).toContain('Add to Watchlist');
    expect(toastMock.showToast).toHaveBeenLastCalledWith('Removed from Watchlist');
  });

  it('renders plot/meta and a Play button, and plays from the start', async () => {
    catalogMock.loadVodInfo.mockResolvedValue({
      plot: 'A plot.', cast: 'Actor A', director: 'Dir A', genre: 'Drama',
      releaseDate: '2020-05-01', durationSecs: 3600, poster: 'http://host:8080/p.jpg',
      imdbId: '', tmdbId: '', year: 0,
    });
    const { view, handlers } = await openWith([{ id: '1', name: 'Cat A' }], [vod('10', 'Movie One')]);
    const tile = container.querySelector('.catalog-tile[data-item-id="10"]') as HTMLElement;
    tile.dispatchEvent(new CustomEvent('nav:hover', { bubbles: true }));
    view.handleAction('select');
    await Promise.resolve(); await Promise.resolve();

    expect(container.querySelector('.detail-plot')?.textContent).toContain('A plot.');
    expect(container.textContent).toContain('Drama');
    expect(container.textContent).toContain('2020');

    const play = container.querySelector('[data-action="play"]') as HTMLElement;
    play.dispatchEvent(new CustomEvent('nav:hover', { bubbles: true }));
    view.handleAction('select');
    expect(handlers.onPlayVod).toHaveBeenCalledWith(expect.objectContaining({
      itemId: '10', accountId: 'x1', kind: 'vod', resumeSecs: 0,
      url: 'http://host:8080/movie/u/p/10.mp4',
      watchlistQueue: undefined,
    }));
  });

  it('offers Resume when a resume point exists and passes its position', async () => {
    const { StorageService } = await import('../services/storage-service');
    (StorageService.getResume as ReturnType<typeof vi.fn>).mockReturnValue(
      { accountId: 'x1', kind: 'vod', itemId: '10', name: 'Movie One', poster: '', position: 900, duration: 3600, updatedAt: 1 },
    );
    catalogMock.loadVodInfo.mockResolvedValue({
      plot: '', cast: '', director: '', genre: '', releaseDate: '', durationSecs: 3600, poster: '', imdbId: '', tmdbId: '', year: 0,
    });
    const { view, handlers } = await openWith([{ id: '1', name: 'Cat A' }], [vod('10', 'Movie One')]);
    const tile = container.querySelector('.catalog-tile[data-item-id="10"]') as HTMLElement;
    tile.dispatchEvent(new CustomEvent('nav:hover', { bubbles: true }));
    view.handleAction('select');
    await Promise.resolve(); await Promise.resolve();

    const resume = container.querySelector('[data-action="resume"]') as HTMLElement;
    expect(resume).not.toBeNull();
    resume.dispatchEvent(new CustomEvent('nav:hover', { bubbles: true }));
    view.handleAction('select');
    expect(handlers.onPlayVod).toHaveBeenCalledWith(expect.objectContaining({ resumeSecs: 900 }));
  });

  it('swaps the poster for the backdrop once it loads, and keeps it when the backdrop fails', async () => {
    const loads: { url: string; onload: (() => void) | null; onerror: (() => void) | null }[] = [];
    vi.stubGlobal('Image', class {
      url = '';
      onload: (() => void) | null = null;
      onerror: (() => void) | null = null;
      set src(value: string) { this.url = value; loads.push(this); }
    });
    const info = (backdrop: string) => ({
      plot: '', cast: '', director: '', genre: '', releaseDate: '', durationSecs: 0,
      poster: 'http://host/p.jpg', backdrop, imdbId: '', tmdbId: '', year: 0,
    });
    catalogMock.loadVodInfo.mockResolvedValue(info('http://host/b.jpg'));
    const { view } = await openWith();
    const tile = container.querySelector('.catalog-tile[data-item-id="10"]') as HTMLElement;
    tile.dispatchEvent(new CustomEvent('nav:hover', { bubbles: true }));
    view.handleAction('select');
    await Promise.resolve(); await Promise.resolve();
    const hero = () => container.querySelector<HTMLElement>('.movies-detail .detail-hero')!;
    expect(hero().getAttribute('style')).toContain('http://host/p.jpg');
    expect(hero().classList.contains('detail-hero-poster')).toBe(true);

    loads.find(l => l.url === 'http://host/b.jpg')!.onload!();
    expect(hero().style.backgroundImage).toContain('http://host/b.jpg');
    expect(hero().classList.contains('detail-hero-poster')).toBe(false);

    view.handleAction('back');
    catalogMock.loadVodInfo.mockResolvedValue(info('http://host/missing.jpg'));
    tile.dispatchEvent(new CustomEvent('nav:hover', { bubbles: true }));
    view.handleAction('select');
    await Promise.resolve(); await Promise.resolve();
    loads.find(l => l.url === 'http://host/missing.jpg')!.onerror!();
    view.refreshPlaybackState();
    expect(hero().getAttribute('style')).toContain('http://host/p.jpg');
    vi.unstubAllGlobals();
  });

  it('shows More like this from TMDB picks and the catalog, and opens a title from it', async () => {
    const info = (tmdbId: string) => ({
      plot: '', cast: '', director: '', genre: 'Drama', releaseDate: '', durationSecs: 0,
      poster: '', imdbId: '', tmdbId, year: 2020,
    });
    catalogMock.loadVodInfo.mockResolvedValue(info('7'));
    const pick = { title: 'Movie Two', originalTitle: 'Movie Two', year: 2019 };
    tmdbMock.similarMovies.mockResolvedValueOnce([pick]);
    const related = (id: string, name: string): VodItem => ({
      accountId: 'x1', streamId: id, name, poster: '', rating: '', categoryId: '1', containerExtension: 'mp4',
    });
    watchlistState.marks['vod|31'] = { hidden: true };
    catalogMock.loadRelatedMovies.mockResolvedValueOnce([related('30', 'Movie Two'), related('31', 'Movie Three')]);
    const { view } = await openWith();
    const tile = container.querySelector('.catalog-tile[data-item-id="10"]') as HTMLElement;
    tile.dispatchEvent(new CustomEvent('nav:hover', { bubbles: true }));
    view.handleAction('select');
    await vi.waitFor(() => expect(container.querySelector('[data-related-item]')).not.toBeNull());

    expect(tmdbMock.similarMovies).toHaveBeenCalledWith('7', { imdbId: '', title: 'Movie One', year: 2020 });
    expect(catalogMock.loadRelatedMovies).toHaveBeenCalledWith(
      expect.anything(),
      expect.objectContaining({ genre: 'Drama', year: 2020, categoryId: '1', tmdbId: '7' }),
      [pick], expect.any(Number), expect.anything(),
    );
    expect(container.querySelector('.detail-related .catalog-rail-title')?.textContent).toBe('More like this');
    // A title the viewer hid stays out.
    expect(Array.from(container.querySelectorAll<HTMLElement>('[data-related-item]'))
      .map(el => el.dataset.relatedItem)).toEqual(['30']);

    catalogMock.loadVodInfo.mockClear();
    const next = container.querySelector('[data-related-item="30"]') as HTMLElement;
    next.dispatchEvent(new CustomEvent('nav:hover', { bubbles: true }));
    view.handleAction('select');
    await vi.waitFor(() => expect(container.querySelector('.detail-title')?.textContent).toBe('Movie Two'));
    expect(catalogMock.loadVodInfo).toHaveBeenCalledWith(expect.anything(), '30', expect.anything());
    delete watchlistState.marks['vod|31'];
  });

  it('clears the previous More like this rail when opening a related remake with no related titles', async () => {
    const info = (tmdbId: string, year: number) => ({
      plot: '', cast: '', director: '', genre: 'Drama', releaseDate: `${year}-01-01`, durationSecs: 0,
      poster: '', imdbId: '', tmdbId, year,
    });
    const remake = { ...vod('30', 'Movie One'), year: 1984, tmdbId: '88' };
    catalogMock.loadVodInfo
      .mockResolvedValueOnce(info('7', 2020))
      .mockResolvedValueOnce(info('0', 1984));
    catalogMock.loadRelatedMovies
      .mockResolvedValueOnce([remake])
      .mockResolvedValueOnce([]);
    const { view } = await openWith();
    const tile = container.querySelector('.catalog-tile[data-item-id="10"]') as HTMLElement;
    tile.dispatchEvent(new CustomEvent('nav:hover', { bubbles: true }));
    view.handleAction('select');
    await vi.waitFor(() => expect(container.querySelector('[data-related-item]')).not.toBeNull());

    const next = container.querySelector('[data-related-item="30"]') as HTMLElement;
    next.dispatchEvent(new CustomEvent('nav:hover', { bubbles: true }));
    view.handleAction('select');
    await vi.waitFor(() => expect(tmdbMock.similarMovies).toHaveBeenCalledWith('88', {
      imdbId: '', title: 'Movie One', year: 1984,
    }));
    await vi.waitFor(() => expect(container.querySelector('.detail-related')).toBeNull());
  });

  it('shows More like this with skeleton tiles while loading, then replaces or removes them', async () => {
    let resolveRelated: (items: VodItem[] | null) => void = () => {};
    catalogMock.loadRelatedMovies.mockImplementationOnce(
      () => new Promise<VodItem[] | null>(resolve => { resolveRelated = resolve; }),
    );
    const { view } = await openWith();
    const tile = container.querySelector('.catalog-tile[data-item-id="10"]') as HTMLElement;
    tile.dispatchEvent(new CustomEvent('nav:hover', { bubbles: true }));
    view.handleAction('select');

    const rail = container.querySelector('.detail-related');
    expect(rail).not.toBeNull();
    expect(rail?.getAttribute('aria-busy')).toBe('true');
    expect(rail?.querySelector('.catalog-rail-title')?.textContent).toBe('More like this');
    const placeholders = rail?.querySelectorAll('.catalog-tile-placeholder') ?? [];
    expect(placeholders).toHaveLength(8);
    expect(rail?.querySelector('[data-focusable]')).toBeNull();

    await vi.waitFor(() => expect(catalogMock.loadRelatedMovies).toHaveBeenCalled());
    resolveRelated([vod('30', 'Movie Two')]);
    await vi.waitFor(() => expect(container.querySelector('[data-related-item="30"]')).not.toBeNull());
    expect(container.querySelector('.detail-related')?.getAttribute('aria-busy')).toBeNull();
    expect(container.querySelectorAll('.detail-related .catalog-tile-placeholder')).toHaveLength(0);

    // When a subsequent movie's related load fails, the skeleton rail disappears.
    catalogMock.loadRelatedMovies.mockRejectedValueOnce(new Error('offline'));
    const next = container.querySelector('[data-related-item="30"]') as HTMLElement;
    next.dispatchEvent(new CustomEvent('nav:hover', { bubbles: true }));
    view.handleAction('select');
    expect(container.querySelectorAll('.detail-related .catalog-tile-placeholder')).toHaveLength(8);
    await vi.waitFor(() => expect(container.querySelector('.detail-related')).toBeNull());
  });

  it('shows Versions with skeleton pills while loading, then replaces or removes them', async () => {
    let resolveNamesakes: (items: VodItem[] | null) => void = () => {};
    catalogMock.loadMovieNamesakes.mockImplementationOnce(
      () => new Promise<VodItem[] | null>(resolve => { resolveNamesakes = resolve; }),
    );
    const copies = [vod('10', 'Movie One'), vod('11', 'Movie One 4K')];
    const { view } = await openWith([{ id: '1', name: 'Cat A' }], copies);
    const tile = container.querySelector('.catalog-tile[data-item-id="10"]') as HTMLElement;
    tile.dispatchEvent(new CustomEvent('nav:hover', { bubbles: true }));
    view.handleAction('select');

    const row = container.querySelector('.detail-versions');
    expect(row).not.toBeNull();
    expect(row?.getAttribute('aria-busy')).toBe('true');
    expect(row?.querySelector('.detail-versions-label')?.textContent).toBe('Versions');
    expect(row?.querySelectorAll('.detail-version-placeholder')).toHaveLength(3);
    expect(row?.querySelector('[data-focusable]')).toBeNull();

    resolveNamesakes(copies);
    await vi.waitFor(() => expect(container.querySelectorAll('.detail-versions [data-version]')).toHaveLength(2));
    expect(container.querySelector('.detail-versions')?.getAttribute('aria-busy')).toBeNull();
    expect(container.querySelectorAll('.detail-version-placeholder')).toHaveLength(0);

    // When a movie has only one copy, the skeleton row disappears once loading settles.
    catalogMock.loadMovieNamesakes.mockResolvedValueOnce([vod('10', 'Movie One')]);
    view.handleAction('back');
    tile.dispatchEvent(new CustomEvent('nav:hover', { bubbles: true }));
    view.handleAction('select');
    await vi.waitFor(() => expect(container.querySelector('.detail-versions')).toBeNull());
  });

  it('repairs damaged genres and replaces a damaged plot from TMDB', async () => {
    catalogMock.loadVodInfo.mockResolvedValue({
      plot: 'Uma hist?ria sobre a popula??o e sua ?ltima miss?o.',
      cast: '', director: '', genre: 'A??o, Fic??o cient?fica', releaseDate: '2020-01-01',
      durationSecs: 6000, poster: '', imdbId: '', tmdbId: '77', year: 2020,
    });
    tmdbMock.overview.mockResolvedValueOnce('Uma história sobre a população e sua última missão.');
    const { view } = await openWith();
    const tile = container.querySelector('.catalog-tile[data-item-id="10"]') as HTMLElement;
    tile.dispatchEvent(new CustomEvent('nav:hover', { bubbles: true }));
    view.handleAction('select');
    await vi.waitFor(() =>
      expect(container.querySelector('.detail-plot')?.textContent)
        .toBe('Uma história sobre a população e sua última missão.'),
    );
    expect(tmdbMock.overview).toHaveBeenCalledWith('movie', '77');
    expect(container.querySelector('.detail-meta')?.textContent).toContain('Ação, Ficção científica');
  });

  it('does not query TMDB for a plot whose accents are intact', async () => {
    catalogMock.loadVodInfo.mockResolvedValue({
      plot: 'Quem abriu a porta? O mistério segue aberto.',
      cast: '', director: '', genre: 'Drama', releaseDate: '', durationSecs: 0,
      poster: '', imdbId: '', tmdbId: '77', year: 2020,
    });
    const { view } = await openWith();
    const tile = container.querySelector('.catalog-tile[data-item-id="10"]') as HTMLElement;
    tile.dispatchEvent(new CustomEvent('nav:hover', { bubbles: true }));
    view.handleAction('select');
    await vi.waitFor(() =>
      expect(container.querySelector('.detail-plot')?.textContent)
        .toBe('Quem abriu a porta? O mistério segue aberto.'),
    );
    expect(tmdbMock.overview).not.toHaveBeenCalled();
  });

  it('does not query TMDB for a damaged plot if the viewer already left detail', async () => {
    let resolveInfo!: (value: unknown) => void;
    catalogMock.loadVodInfo.mockImplementationOnce(() => new Promise(res => { resolveInfo = res; }));
    const { view } = await openWith();
    const tile = container.querySelector('.catalog-tile[data-item-id="10"]') as HTMLElement;
    tile.dispatchEvent(new CustomEvent('nav:hover', { bubbles: true }));
    view.handleAction('select');
    view.handleAction('back');
    resolveInfo({
      plot: 'Uma hist?ria sobre a popula??o e sua ?ltima miss?o.',
      cast: '', director: '', genre: 'A??o', releaseDate: '', durationSecs: 0,
      poster: '', imdbId: '', tmdbId: '77', year: 2020,
    });
    await Promise.resolve();
    await Promise.resolve();
    expect(tmdbMock.overview).not.toHaveBeenCalled();
  });

  it('deduplicates damaged and clean genres in the category filter', async () => {
    const { view } = await openWith(
      [{ id: '1', name: 'Cat A' }],
      [
        { ...vod('10', 'Movie One'), genre: 'Fic??o cient?fica, Aventura' },
        { ...vod('11', 'Movie Two'), genre: 'Ficção científica, Drama' },
      ],
    );
    await (view as unknown as { openGrid(id: string): Promise<void> }).openGrid('1');
    container.querySelector<HTMLElement>('.catalog-layer-grid [data-catalog-tool="filters"]')!.click();
    const options = Array.from(container.querySelectorAll('#movies-grid-genre .dropdown-option'))
      .map(el => el.textContent?.trim());
    expect(options).toEqual(['All genres', 'Aventura', 'Drama', 'Ficção científica']);

    const scifi = Array.from(container.querySelectorAll<HTMLElement>('#movies-grid-genre [data-dropdown-value]'))
      .find(el => el.textContent?.trim() === 'Ficção científica')!;
    view.focusScope.track(JSON.stringify(['grid', '', scifi.getAttribute('data-key')]));
    view.handleAction('select');
    const visible = Array.from(container.querySelectorAll('.catalog-grid .catalog-tile-name'))
      .map(el => el.textContent);
    expect(visible).toEqual(['Movie One', 'Movie Two']);
  });

  it('refreshes the detail actions when playback creates a resume point', async () => {
    catalogMock.loadVodInfo.mockResolvedValue({
      plot: '', cast: '', director: '', genre: '', releaseDate: '', durationSecs: 3600,
      poster: '', imdbId: '', tmdbId: '', year: 0,
    });
    const { view } = await openWith();
    const tile = container.querySelector('.catalog-tile[data-item-id="10"]') as HTMLElement;
    tile.dispatchEvent(new CustomEvent('nav:hover', { bubbles: true }));
    view.handleAction('select');
    await Promise.resolve(); await Promise.resolve();
    expect(container.querySelector('[data-action="resume"]')).toBeNull();

    storageMock.getResume.mockReturnValue({
      accountId: 'x1', kind: 'vod', itemId: '10', name: 'Movie One', poster: '',
      ext: 'mp4', position: 20, duration: 3600, updatedAt: 1,
    });
    view.refreshPlaybackState();
    expect(container.querySelector('[data-action="resume"]')).not.toBeNull();
  });

  it('backs out of detail to the browse view', async () => {
    catalogMock.loadVodInfo.mockResolvedValue({ plot: '', cast: '', director: '', genre: '', releaseDate: '', durationSecs: 0, poster: '', imdbId: '', tmdbId: '', year: 0 });
    const { view, handlers } = await openWith();
    const tile = container.querySelector('.catalog-tile[data-item-id="10"]') as HTMLElement;
    tile.dispatchEvent(new CustomEvent('nav:hover', { bubbles: true }));
    view.handleAction('select');
    await Promise.resolve(); await Promise.resolve();
    view.handleAction('back');
    expect(container.querySelector('.catalog-browse')).not.toBeNull();
    expect(handlers.onBack).not.toHaveBeenCalled();
  });

  it('forwards searchMeta.tmdbId to onPlayVod when currentInfo has it', async () => {
    catalogMock.loadVodInfo.mockResolvedValue({
      plot: 'p', cast: '', director: '', genre: '', releaseDate: '', durationSecs: 0, poster: '',
      imdbId: '1375666', tmdbId: '27205', year: 2010,
    });
    const { view, handlers } = await openWith([{ id: '1', name: 'Cat A' }], [vod('10', 'Movie One')]);
    const tile = container.querySelector('.catalog-tile[data-item-id="10"]') as HTMLElement;
    tile.dispatchEvent(new CustomEvent('nav:hover', { bubbles: true }));
    view.handleAction('select');
    await Promise.resolve(); await Promise.resolve();
    const play = container.querySelector('[data-action="play"]') as HTMLElement;
    play.dispatchEvent(new CustomEvent('nav:hover', { bubbles: true }));
    view.handleAction('select');
    expect(handlers.onPlayVod).toHaveBeenCalledWith(expect.objectContaining({
      searchMeta: { imdbId: '1375666', tmdbId: '27205', year: 2010 },
    }));
  });

  it('preserves detail focus across the info re-render instead of snapping to the first button', async () => {
    const { StorageService } = await import('../services/storage-service');
    (StorageService.getResume as ReturnType<typeof vi.fn>).mockReturnValue(
      { accountId: 'x1', kind: 'vod', itemId: '10', name: 'Movie One', poster: '', position: 900, duration: 3600, updatedAt: 1 },
    );
    let resolveInfo!: (v: unknown) => void;
    catalogMock.loadVodInfo.mockReturnValue(new Promise((r) => { resolveInfo = r; }));
    const { view } = await openWith([{ id: '1', name: 'Cat A' }], [vod('10', 'Movie One')]);
    const tile = container.querySelector('.catalog-tile[data-item-id="10"]') as HTMLElement;
    tile.dispatchEvent(new CustomEvent('nav:hover', { bubbles: true }));
    view.handleAction('select');
    await Promise.resolve(); // info-less render committed; focus lands on the first button (Resume)
    const play = container.querySelector('[data-action="play"]') as HTMLElement;
    play.dispatchEvent(new CustomEvent('nav:hover', { bubbles: true })); // move focus to Play
    expect(container.querySelector('.focused')?.getAttribute('data-key')).toBe('play');
    resolveInfo({ plot: 'x', cast: '', director: '', genre: '', releaseDate: '', durationSecs: 0, poster: '', imdbId: '', tmdbId: '', year: 0 });
    await Promise.resolve(); await Promise.resolve(); // info re-render
    expect(container.querySelector('.focused')?.getAttribute('data-key')).toBe('play');
  });
});

describe('Movies deep-link (openItem)', () => {
  it('opens a movie detail directly and Back returns to Search via the callback', async () => {
    catalogMock.loadVodInfo.mockResolvedValue({ plot: 'Deep plot.', cast: '', director: '', genre: '', releaseDate: '', durationSecs: 0, poster: '', imdbId: '', tmdbId: '', year: 0 });
    const handlers = { onRevealTabBar: vi.fn(), onBack: vi.fn(), onPlayVod: vi.fn(), onSearch: vi.fn() };
    const onDetailBack = vi.fn();
    const view = new Movies(container, handlers);
    Focus.setBase(() => view.focusScope);
    await view.openItem(account, vod('42', 'Deep Movie', '9'), onDetailBack);
    expect(container.querySelector('.movies-detail')).not.toBeNull();
    expect(container.textContent).toContain('Deep Movie');
    // No browse is loaded underneath; Back returns to Search via the callback.
    expect(container.querySelector('.catalog-browse')).toBeNull();
    const logs = vi.spyOn(console, 'log');
    view.handleAction('back');
    Focus.flush();
    expect(eventLines(logs, 'nav.focus.repaired')).toEqual([]);
    logs.mockRestore();
    expect(onDetailBack).toHaveBeenCalledTimes(1);
    expect(handlers.onBack).not.toHaveBeenCalled(); // did not fall through to Live
  });
});

describe('Movies account-switch race', () => {
  it('a superseded a1 open() cannot clobber a2 rails (account-switch race)', async () => {
    const a1: PlaylistEntry = { id: 'a1', name: 'A1', url: 'http://host/a', source: 'xtream', xtream: { username: 'u1', password: 'p1' } };
    const a2: PlaylistEntry = { id: 'a2', name: 'A2', url: 'http://host/a', source: 'xtream', xtream: { username: 'u2', password: 'p2' } };

    let resolveA1Cats!: (v: unknown) => void;
    let resolveA2Cats!: (v: unknown) => void;
    let resolveA2Streams!: (v: unknown) => void;

    catalogMock.loadVodCategories
      .mockReturnValueOnce(new Promise((r) => { resolveA1Cats = r; }))
      .mockReturnValueOnce(new Promise((r) => { resolveA2Cats = r; }));
    // a1's categories guard fires before loadVodStreams is called for a1,
    // so only one stream load occurs (for a2).
    catalogMock.loadVodStreams
      .mockReturnValueOnce(new Promise((r) => { resolveA2Streams = r; }));

    const handlers = { onRevealTabBar: vi.fn(), onBack: vi.fn(), onPlayVod: vi.fn(), onSearch: vi.fn() };
    const view = new Movies(container, handlers);
    Focus.setBase(() => view.focusScope);

    // Start both opens concurrently; neither has resolved yet.
    const p1 = view.open(a1);
    const a1Signal = catalogMock.loadVodCategories.mock.calls[0][1] as AbortSignal;
    const p2 = view.open(a2);
    expect(a1Signal.aborted).toBe(true);
    expect(catalogMock.loadVodCategories.mock.calls[1][1]).toBeInstanceOf(AbortSignal);

    // Resolve a2's categories; wait for open(a2) to resume and call loadVodStreams.
    resolveA2Cats([{ id: 'c2', name: 'Cat Bravo' }]);
    await Promise.resolve(); await Promise.resolve();
    resolveA2Streams([vod('v2', 'Bravo Movie', 'c2')]);
    await p2;

    // Resolve a1's stale categories last — first guard discards them.
    resolveA1Cats([{ id: 'c1', name: 'Cat Alpha' }]);
    await p1;

    expect(container.textContent).toContain('Bravo Movie');
    expect(container.textContent).not.toContain('Alpha Movie');
    expect(container.textContent).toContain('Cat Bravo');
    expect(container.textContent).not.toContain('Cat Alpha');
  });
});

describe('Movies progressive rails', () => {
  const cats = (count: number) => Array.from({ length: count }, (_, i) => ({ id: String(i + 1), name: `Cat ${String(i + 1)}` }));
  const settle = async () => { for (let i = 0; i < 10; i++) await Promise.resolve(); };
  const requested = () => catalogMock.loadVodStreams.mock.calls.map((call) => call[1] as string);
  const railKeys = () => Array.from(container.querySelectorAll<HTMLElement>('.catalog-browse [data-rail-key^="cat:"]'))
    .map((rail) => rail.dataset.railKey);
  const hover = (el: HTMLElement) => el.dispatchEvent(new CustomEvent('nav:hover', { bubbles: true }));
  const frame = () => new Promise<void>(resolve => requestAnimationFrame(() => resolve()));
  // Category loads that resolve only when the test says so; the rest resolve at once.
  function deferLoads(deferred: string[]) {
    const pending: Record<string, (items: VodItem[]) => void> = {};
    catalogMock.loadVodStreams.mockImplementation((_a: PlaylistEntry, categoryId: string) =>
      deferred.includes(categoryId)
        ? new Promise<VodItem[]>((resolve) => { pending[categoryId] = resolve; })
        : Promise.resolve([vod(`${categoryId}0`, `Movie ${categoryId}`, categoryId)]));
    return (categoryId: string, items = [vod(`${categoryId}0`, `Movie ${categoryId}`, categoryId)]) =>
      pending[categoryId](items);
  }
  function newView() {
    const view = new Movies(container, { onRevealTabBar: vi.fn(), onBack: vi.fn(), onPlayVod: vi.fn(), onSearch: vi.fn() });
    Focus.setBase(() => view.focusScope);
    return view;
  }

  it('shows a fast rail without waiting for a slower one above it', async () => {
    tallScreen();
    catalogMock.loadVodCategories.mockResolvedValue(cats(3));
    const resolve = deferLoads(['1']);
    const view = newView();
    const opening = view.open(account);
    await settle();

    expect(railKeys()).toEqual(['cat:1', 'cat:2', 'cat:3']);
    expect(container.querySelector('.catalog-tile[data-item-id="20"]')).not.toBeNull();
    expect(container.querySelector('.catalog-tile[data-item-id="30"]')).not.toBeNull();
    const slow = container.querySelector<HTMLElement>('[data-rail-key="cat:1"]')!;
    expect(slow.hasAttribute('data-rail-pending')).toBe(true);
    expect(slow.querySelector('.catalog-tile[data-item-id]')).toBeNull();
    // The focus waits on the slow rail's skeleton, then moves to its first title.
    expect(view.focusScope.focusKey).toBe(JSON.stringify(['browse', 'cat:1', 'pending:1:0']));

    resolve('1');
    await opening;
    await settle();
    expect(slow.hasAttribute('data-rail-pending')).toBe(false);
    expect(view.focusScope.focusKey).toBe(JSON.stringify(['browse', 'cat:1', 'i:1:10']));
    expect(container.querySelector('.catalog-hero-title')?.textContent).toBe('Movie 1');
  });

  it('loads only the rails on screen and the next one, then more as browsing scrolls', async () => {
    Object.assign(layout, { on: true, height: 1080, scroll: 0 });
    catalogMock.loadVodCategories.mockResolvedValue(cats(7));
    deferLoads([]);
    const view = newView();
    await view.open(account);

    // Rails 1 and 2 reach the screen; rail 3 is the next one below.
    expect(requested().sort()).toEqual(['1', '2', '3']);
    expect(railKeys()).toEqual(['cat:1', 'cat:2', 'cat:3', 'cat:4', 'cat:5', 'cat:6']);
    expect(container.querySelector('[data-rail-key="cat:4"]')?.hasAttribute('data-rail-pending')).toBe(true);

    layout.scroll = 1000;
    container.querySelector('.catalog-rails')!.dispatchEvent(new Event('scroll'));
    await frame();
    await settle();
    expect(requested().sort()).toEqual(['1', '2', '3', '4', '5']);
    expect(container.querySelector('.catalog-tile[data-item-id="40"]')).not.toBeNull();
    expect(view.focusScope.focusKey).toBe(JSON.stringify(['browse', 'cat:1', 'i:1:10']));
  });

  it('loads the rail after the one the focus moves to', async () => {
    catalogMock.loadVodCategories.mockResolvedValue(cats(6));
    const resolve = deferLoads(['3']);
    const view = newView();
    await view.open(account);
    expect(requested().sort()).toEqual(['1', '2']);

    hover(container.querySelector<HTMLElement>('.catalog-tile[data-item-id="20"]')!);
    expect(requested().sort()).toEqual(['1', '2', '3']);

    // Focus resting on a loading rail's skeleton lands on its first title.
    hover(container.querySelector<HTMLElement>('[data-key="pending:3:0"]')!);
    expect(view.focusScope.focusKey).toBe(JSON.stringify(['browse', 'cat:3', 'pending:3:0']));
    expect(requested().sort()).toEqual(['1', '2', '3', '4']);
    resolve('3');
    await settle();
    expect(view.focusScope.focusKey).toBe(JSON.stringify(['browse', 'cat:3', 'i:3:30']));
    expect(requested()).not.toContain('5');
  });

  it('keeps the hero a title picked while focus waits on a skeleton and another rail lands', async () => {
    tallScreen();
    catalogMock.loadVodCategories.mockResolvedValue(cats(4));
    const resolve = deferLoads(['3', '4']);
    const view = newView();
    void view.open(account);
    await settle();
    const title = () => container.querySelector('.catalog-hero-title')?.textContent;
    hover(container.querySelector<HTMLElement>('.catalog-tile[data-item-id="20"]')!);
    expect(title()).toBe('Movie 2');
    hover(container.querySelector<HTMLElement>('[data-key="pending:3:0"]')!);

    resolve('4');
    await settle();
    expect(container.querySelector('.catalog-tile[data-item-id="40"]')).not.toBeNull();
    expect(title()).toBe('Movie 2');
  });

  it('keeps the leading hero a sort put up when a rail lands after it', async () => {
    tallScreen();
    catalogMock.loadVodCategories.mockResolvedValue(cats(3));
    const resolve = deferLoads(['3']);
    const view = newView();
    void view.open(account);
    await settle();
    const title = () => container.querySelector('.catalog-hero-title')?.textContent;
    hover(container.querySelector<HTMLElement>('.catalog-tile[data-item-id="20"]')!);
    expect(title()).toBe('Movie 2');
    container.querySelector<HTMLElement>('.catalog-layer-browse [data-catalog-tool="filters"]')!.click();
    container.querySelector<HTMLElement>('.catalog-filters .dropdown-trigger')!.click();
    container.querySelector<HTMLElement>('.catalog-filters [data-dropdown-value="name"]')!.click();
    expect(title()).toBe('Movie 1');

    resolve('3');
    await settle();
    expect(container.querySelector('.catalog-tile[data-item-id="30"]')).not.toBeNull();
    expect(title()).toBe('Movie 1');
    expect(view.focusScope.focusKey).not.toContain('i:');
  });

  it('loads a rail again after a Search deep link canceled it', async () => {
    tallScreen();
    catalogMock.loadVodCategories.mockResolvedValue(cats(2));
    catalogMock.loadVodInfo.mockResolvedValue({ plot: '', cast: '', director: '', genre: '', releaseDate: '', durationSecs: 0, poster: '', imdbId: '', tmdbId: '', year: 0 });
    const resolve = deferLoads(['1']);
    const view = newView();
    void view.open(account);
    await settle();
    await view.openItem(account, vod('99', 'Found Movie'), vi.fn());
    resolve('1');
    await settle();
    expect(container.querySelector('.catalog-browse .catalog-tile[data-item-id="10"]')).toBeNull();

    view.leaveDeepLink();
    view.ensureLoaded(account);
    await settle();
    expect(requested().filter(id => id === '1')).toHaveLength(2);
    resolve('1');
    await settle();
    expect(container.querySelector('.catalog-browse .catalog-tile[data-item-id="10"]')).not.toBeNull();
    expect(container.querySelector('[data-rail-key="cat:1"]')?.hasAttribute('data-rail-pending')).toBe(false);
  });

  it('loads the rails on screen when the section is shown again after loading hidden', async () => {
    catalogMock.loadVodCategories.mockResolvedValue(cats(6));
    deferLoads([]);
    const view = newView();
    // Browse renders while the section is hidden behind Search: nothing measures.
    await view.open(account);
    expect(requested().sort()).toEqual(['1', '2']);

    Object.assign(layout, { on: true, height: 1080, scroll: 0 });
    view.ensureLoaded(account);
    await settle();
    expect(requested().sort()).toEqual(['1', '2', '3']);
    expect(catalogMock.loadVodCategories).toHaveBeenCalledTimes(1);
  });

  it('keeps a grid open when a rail lands under it, and shows the rail back on Featured', async () => {
    tallScreen();
    catalogMock.loadVodCategories.mockResolvedValue(cats(7));
    const resolve = deferLoads(['2']);
    const view = newView();
    void view.open(account);
    await settle();
    catalogMock.loadVodStreams.mockResolvedValue([vod('70', 'Movie 7', '7')]);
    container.querySelector<HTMLElement>('[data-column-id="c:7"]')!.click();
    await settle();
    expect(container.querySelector('.catalog-layer-grid')?.classList.contains('catalog-layer-hidden')).toBe(false);

    resolve('2');
    await settle();
    expect(container.querySelector('.catalog-layer-grid')?.classList.contains('catalog-layer-hidden')).toBe(false);
    expect(container.querySelector('.catalog-layer-browse')?.classList.contains('catalog-layer-hidden')).toBe(true);
    expect(container.querySelectorAll('.catalog-grid .catalog-tile[data-item-id]').length).toBe(1);
    expect(container.querySelector('.catalog-grid .catalog-tile[data-item-id="70"]')).not.toBeNull();

    container.querySelector<HTMLElement>('[data-column-id="featured"]')!.click();
    expect(container.querySelector('.catalog-browse .catalog-tile[data-item-id="20"]')).not.toBeNull();
    expect(container.querySelector('[data-rail-pending]')).toBeNull();
  });

  it('moves the focus past a rail that landed empty to the next rail with titles', async () => {
    tallScreen();
    catalogMock.loadVodCategories.mockResolvedValue(cats(3));
    const resolve = deferLoads(['1']);
    const view = newView();
    const opening = view.open(account);
    await settle();
    expect(view.focusScope.focusKey).toBe(JSON.stringify(['browse', 'cat:1', 'pending:1:0']));

    resolve('1', []);
    await opening;
    await settle();
    expect(view.focusScope.focusKey).toBe(JSON.stringify(['browse', 'cat:2', 'i:2:20']));
  });

  it('moves the focus past a failed rail and an empty one after it', async () => {
    tallScreen();
    catalogMock.loadVodCategories.mockResolvedValue(cats(3));
    let fail: (err: Error) => void = () => {};
    catalogMock.loadVodStreams.mockImplementation((_a: PlaylistEntry, categoryId: string) => {
      if (categoryId === '1') return new Promise<VodItem[]>((_resolve, reject) => { fail = reject; });
      if (categoryId === '2') return Promise.resolve([]);
      return Promise.resolve([vod(`${categoryId}0`, `Movie ${categoryId}`, categoryId)]);
    });
    const view = newView();
    const opening = view.open(account);
    await settle();
    expect(view.focusScope.focusKey).toBe(JSON.stringify(['browse', 'cat:1', 'pending:1:0']));

    fail(new Error('network'));
    await opening;
    await settle();
    expect(view.focusScope.focusKey).toBe(JSON.stringify(['browse', 'cat:3', 'i:3:30']));
  });

  it('moves the focus to another rail when the last rail landed empty', async () => {
    tallScreen();
    catalogMock.loadVodCategories.mockResolvedValue(cats(2));
    const resolve = deferLoads(['2']);
    const view = newView();
    void view.open(account);
    await settle();
    hover(container.querySelector<HTMLElement>('[data-key="pending:2:0"]')!);

    resolve('2', []);
    await settle();
    expect(view.focusScope.focusKey).toBe(JSON.stringify(['browse', 'cat:1', 'i:1:10']));
  });

  it('drops a rail that landed empty, its category still in the column', async () => {
    tallScreen();
    catalogMock.loadVodCategories.mockResolvedValue(cats(3));
    const resolve = deferLoads(['2']);
    const view = newView();
    const opening = view.open(account);
    await settle();

    resolve('2', []);
    await opening;
    await settle();
    expect(railKeys()).toEqual(['cat:1', 'cat:3']);
    expect(container.querySelector('[data-column-id="c:2"]')).not.toBeNull();
  });

  it('measures the rails once a frame however often they scroll', async () => {
    Object.assign(layout, { on: true, height: 1080, scroll: 0 });
    catalogMock.loadVodCategories.mockResolvedValue(cats(7));
    deferLoads([]);
    const view = newView();
    await view.open(account);
    const near = vi.spyOn(view as unknown as { requestNearRails(): void }, 'requestNearRails')
      .mockImplementation(() => {});
    const rails = container.querySelector('.catalog-rails')!;
    for (let i = 0; i < 3; i++) rails.dispatchEvent(new Event('scroll'));
    expect(near).not.toHaveBeenCalled();
    await frame();
    expect(near).toHaveBeenCalledTimes(1);
  });

  it('keeps the column the focus held on a loading rail once its titles land', async () => {
    tallScreen();
    catalogMock.loadVodCategories.mockResolvedValue(cats(2));
    const resolve = deferLoads(['2']);
    const view = newView();
    void view.open(account);
    await settle();
    expect(container.querySelectorAll('[data-rail-key="cat:2"] [data-focusable]').length).toBeGreaterThan(4);
    hover(container.querySelector<HTMLElement>('[data-key="pending:2:4"]')!);

    resolve('2', Array.from({ length: 10 }, (_, i) => vod(`2${String(i)}`, `Movie 2-${String(i)}`, '2')));
    await settle();
    expect(view.focusScope.focusKey).toBe(JSON.stringify(['browse', 'cat:2', 'i:2:24']));
  });

  it('moves the focus to the filters when every rail fails', async () => {
    tallScreen();
    catalogMock.loadVodCategories.mockResolvedValue(cats(3));
    const failures: Array<(err: Error) => void> = [];
    catalogMock.loadVodStreams.mockImplementation(() =>
      new Promise<VodItem[]>((_resolve, reject) => { failures.push(reject); }));
    const view = newView();
    const opening = view.open(account);
    await settle();
    expect(view.focusScope.focusKey).toBe(JSON.stringify(['browse', 'cat:1', 'pending:1:0']));

    failures.forEach(fail => fail(new Error('network')));
    await opening;
    await settle();
    expect(railKeys()).toEqual([]);
    expect(view.focusScope.focusKey).toBe(JSON.stringify(['browse', '', 'tool:filters']));
  });

  it('opens a grid on the request of the rail still loading for its category', async () => {
    tallScreen();
    catalogMock.loadVodCategories.mockResolvedValue(cats(7));
    const resolve = deferLoads(['2']);
    const view = newView();
    void view.open(account);
    await settle();
    expect(requested().filter(id => id === '2')).toHaveLength(1);
    container.querySelector<HTMLElement>('[data-column-id="c:2"]')!.click();
    await settle();
    expect(container.querySelector('.catalog-layer-grid')?.classList.contains('catalog-layer-hidden')).toBe(false);

    resolve('2');
    await settle();
    expect(requested().filter(id => id === '2')).toHaveLength(1);
    expect(container.querySelector('.catalog-grid .catalog-tile[data-item-id="20"]')).not.toBeNull();
  });

  it('shows a rail that landed under the sort menu once a pointer click closes it', async () => {
    tallScreen();
    catalogMock.loadVodCategories.mockResolvedValue(cats(2));
    const resolve = deferLoads(['2']);
    const view = newView();
    const opening = view.open(account);
    await settle();
    const trigger = () => container.querySelector<HTMLElement>('.catalog-sort .dropdown-trigger')!;
    container.querySelector<HTMLElement>('[data-catalog-tool="filters"]')!.click();
    trigger().click();
    expect(container.querySelector('.catalog-sort .dropdown.open')).not.toBeNull();

    resolve('2');
    await opening;
    await settle();
    expect(container.querySelector('[data-rail-key="cat:2"]')?.hasAttribute('data-rail-pending')).toBe(true);
    trigger().click();
    expect(container.querySelector('.catalog-sort .dropdown.open')).toBeNull();
    expect(container.querySelector('[data-rail-pending]')).toBeNull();
    expect(container.querySelector('.catalog-tile[data-item-id="20"]')).not.toBeNull();
  });

  it('drops a rail that lands after the section closed or switched accounts', async () => {
    const a2: PlaylistEntry = { ...account, id: 'x2', name: 'Y' };
    catalogMock.loadVodCategories.mockResolvedValue(cats(2));
    const resolve = deferLoads(['1']);
    const view = newView();
    void view.open(account);
    await settle();
    view.deactivate();
    resolve('1');
    await settle();
    expect(container.querySelector('.catalog-tile[data-item-id="10"]')).toBeNull();
    expect(container.querySelector('[data-rail-key="cat:1"]')?.hasAttribute('data-rail-pending')).toBe(true);
    expect(requested().filter((id) => id === '1')).toHaveLength(1);

    const resolveAgain = deferLoads(['1']);
    void view.open(account);
    await settle();
    catalogMock.loadVodCategories.mockResolvedValue([{ id: 'b1', name: 'Cat Bravo' }]);
    catalogMock.loadVodStreams.mockResolvedValue([vod('b10', 'Bravo Movie', 'b1')]);
    await view.open(a2);
    resolveAgain('1', [vod('a10', 'Alpha Movie', '1')]);
    await settle();
    expect(container.textContent).toContain('Bravo Movie');
    expect(container.textContent).not.toContain('Alpha Movie');
    expect(container.textContent).not.toContain('Cat 1');
  });
});

describe('Movies copies that stutter on the TV', () => {
  const copies = [vod('20', 'Alpha'), vod('21', 'Alpha [L]'), vod('22', 'Alpha 4K'), vod('23', 'Alpha 4K [DV][HDR]')];
  const active = () => container.querySelector('.detail-versions .series-season-btn.active')?.getAttribute('data-version');
  const note = () => container.querySelector('.detail-versions-note')?.textContent?.trim();
  const marked = () => Array.from(container.querySelectorAll('.detail-versions .series-season-btn'))
    .filter(el => el.querySelector('.detail-version-warning')).map(el => el.getAttribute('data-version'));

  beforeEach(() => {
    catalogMock.loadVodInfo.mockResolvedValue(null);
    catalogMock.loadMovieNamesakes.mockImplementation(async () => copies);
    mp4Mock.vodMayStutter.mockImplementation(async (_account, itemId) => itemId === '22');
  });

  it('opens on the closest smooth copy when the chosen one stutters and has not been started', async () => {
    const info = vi.spyOn(console, 'log').mockImplementation(() => {});
    const { view } = await openWith([{ id: '1', name: 'Cat A' }], copies);

    await view.openItem(account, copies[2], vi.fn());

    await vi.waitFor(() => expect(active()).toBe('23'));
    expect(marked()).toEqual(['22']);
    expect(note()).toBe('Marked versions may not play smoothly on this TV');
    expect(eventLines(info, 'vod.version.preferred')).toEqual([expect.stringContaining('from=22 to=23')]);
    expect(mp4Mock.vodMayStutter).toHaveBeenCalledWith('x1', '22', 'http://host:8080/movie/u/p/22.mp4');
    info.mockRestore();
  });

  it('stays on a stuttering copy the viewer has started, and marks it', async () => {
    storageMock.getResume.mockImplementation((...args: unknown[]) =>
      (args[2] === '22' ? { position: 600, duration: 10000 } as unknown as ResumeEntry : null));
    const { view } = await openWith([{ id: '1', name: 'Cat A' }], copies);

    await view.openItem(account, copies[2], vi.fn());

    await vi.waitFor(() => expect(marked()).toEqual(['22']));
    await vi.waitFor(() => expect(mp4Mock.vodMayStutter).toHaveBeenCalledTimes(4));
    expect(active()).toBe('22');
    expect(note()).toBe('Marked versions may not play smoothly on this TV');
  });

  it('warns about a movie with one copy that stutters', async () => {
    catalogMock.loadMovieNamesakes.mockImplementation(async () => null);
    mp4Mock.vodMayStutter.mockImplementation(async () => true);
    const { view } = await openWith([{ id: '1', name: 'Cat A' }], [copies[2]]);

    await view.openItem(account, copies[2], vi.fn());

    await vi.waitFor(() => expect(note()).toBe('This movie may not play smoothly on this TV'));
    expect(container.querySelector('.detail-versions')).toBeNull();
  });

  it('keeps the copy the viewer started playing when its check lands afterwards', async () => {
    const info = vi.spyOn(console, 'log').mockImplementation(() => {});
    const answers: Record<string, (value: boolean | null) => void> = {};
    mp4Mock.vodMayStutter.mockImplementation((_account, itemId) =>
      new Promise(resolve => { answers[itemId] = resolve; }));
    const { view, handlers } = await openWith([{ id: '1', name: 'Cat A' }], copies);
    await view.openItem(account, copies[2], vi.fn());
    await vi.waitFor(() => expect(answers['22']).toBeDefined());

    view.focusScope.track(JSON.stringify(['detail', '', 'play']));
    view.handleAction('select');
    answers['22'](true);
    await vi.waitFor(() => expect(marked()).toEqual(['22']));
    answers['23']?.(false);
    await Promise.resolve();

    expect(handlers.onPlayVod).toHaveBeenCalledWith(expect.objectContaining({ itemId: '22' }));
    expect(active()).toBe('22');
    expect(eventLines(info, 'vod.version.preferred')).toEqual([]);
    info.mockRestore();
  });

  it('passes over a closer copy that could not be checked', async () => {
    // From 4K, Dolby Vision is the closest copy, then Standard.
    mp4Mock.vodMayStutter.mockImplementation(async (_account, itemId) =>
      (itemId === '22' ? true : itemId === '23' ? null : false));
    const { view } = await openWith([{ id: '1', name: 'Cat A' }], copies);

    await view.openItem(account, copies[2], vi.fn());

    await vi.waitFor(() => expect(active()).toBe('20'));
  });

  it('waits for the versions before warning that the movie has one copy', async () => {
    let resolveNamesakes: (items: VodItem[]) => void = () => {};
    catalogMock.loadMovieNamesakes.mockImplementation(() =>
      new Promise<VodItem[]>(resolve => { resolveNamesakes = resolve; }));
    storageMock.getResume.mockImplementation((...args: unknown[]) =>
      (args[2] === '22' ? { position: 600, duration: 10000 } as unknown as ResumeEntry : null));
    const { view } = await openWith([{ id: '1', name: 'Cat A' }], copies);

    await view.openItem(account, copies[2], vi.fn());
    await vi.waitFor(() => expect(mp4Mock.vodMayStutter).toHaveBeenCalledWith('x1', '22', expect.any(String)));
    await Promise.resolve();
    expect(note()).toBeUndefined();

    resolveNamesakes(copies);
    await vi.waitFor(() => expect(note()).toBe('Marked versions may not play smoothly on this TV'));
  });

  it('shows nothing while the TV cannot tell', async () => {
    mp4Mock.vodMayStutter.mockImplementation(async () => null);
    const { view } = await openWith([{ id: '1', name: 'Cat A' }], copies);

    await view.openItem(account, copies[2], vi.fn());

    await vi.waitFor(() => expect(mp4Mock.vodMayStutter).toHaveBeenCalledTimes(4));
    expect(active()).toBe('22');
    expect(note()).toBeUndefined();
  });
});

describe('Movies detail animations', () => {
  const openTile = async (view: Movies, id: string) => {
    const tile = container.querySelector<HTMLElement>(`.catalog-tile[data-item-id="${id}"]`)!;
    tile.dispatchEvent(new CustomEvent('nav:hover', { bubbles: true }));
    view.handleAction('select');
    await Promise.resolve();
    await Promise.resolve();
  };

  afterEach(() => {
    delete document.documentElement.dataset.animation;
    vi.restoreAllMocks();
  });

  it('keeps the detail DOM while its leave transition runs and ignores child transitionend', async () => {
    document.documentElement.dataset.animation = 'full';
    const { view } = await openWith(
      [{ id: '1', name: 'Cat A' }],
      [vod('10', 'Movie One'), vod('11', 'Movie Two')],
    );
    await openTile(view, '10');
    const detailLayer = container.querySelector<HTMLElement>('.catalog-layer-detail')!;
    const realGetComputedStyle = window.getComputedStyle;
    vi.spyOn(window, 'getComputedStyle').mockImplementation((el, pseudo) => {
      const style = realGetComputedStyle.call(window, el, pseudo);
      if (el === detailLayer) {
        return new Proxy(style, {
          get(target, prop) {
            if (prop === 'transitionDuration') return '0.18s, 0.18s';
            const value = Reflect.get(target, prop);
            return typeof value === 'function' ? value.bind(target) : value;
          },
        });
      }
      return style;
    });

    view.handleAction('back');
    expect(detailLayer.classList.contains('catalog-layer-hidden')).toBe(true);
    expect(detailLayer.classList.contains('catalog-layer-leaving')).toBe(true);
    expect(container.querySelector('.movies-detail')).not.toBeNull();

    // A child button finishing its un-focus transition must not cut the leave short.
    const playBtn = container.querySelector<HTMLElement>('.movies-detail [data-key="play"]')!;
    playBtn.dispatchEvent(new Event('transitionend', { bubbles: true }));
    expect(detailLayer.classList.contains('catalog-layer-leaving')).toBe(true);
    expect(container.querySelector('.movies-detail')).not.toBeNull();

    detailLayer.dispatchEvent(new Event('transitionend'));
    expect(detailLayer.classList.contains('catalog-layer-leaving')).toBe(false);
    expect(container.querySelector('.movies-detail')).toBeNull();
  });

  it('clears the detail synchronously in essential animation mode', async () => {
    document.documentElement.dataset.animation = 'essential';
    const { view } = await openWith(
      [{ id: '1', name: 'Cat A' }],
      [vod('10', 'Movie One')],
    );
    await openTile(view, '10');
    const detailLayer = container.querySelector<HTMLElement>('.catalog-layer-detail')!;

    view.handleAction('back');
    expect(detailLayer.classList.contains('catalog-layer-leaving')).toBe(false);
    expect(container.querySelector('.movies-detail')).toBeNull();
  });

  it('keeps the same detail key across info updates and bumps it when opening another movie', async () => {
    const { view } = await openWith(
      [{ id: '1', name: 'Cat A' }],
      [vod('10', 'Movie One'), vod('11', 'Movie Two')],
    );
    await openTile(view, '10');
    const firstKey = container.querySelector<HTMLElement>('.movies-detail')?.dataset.key;
    expect(firstKey).toBeTruthy();

    // Toggling watchlist re-renders the detail without restarting its entry key.
    container.querySelector<HTMLElement>('.movies-detail [data-action="watchlist"]')!.dispatchEvent(
      new CustomEvent('nav:hover', { bubbles: true }),
    );
    view.handleAction('select');
    expect(container.querySelector<HTMLElement>('.movies-detail')?.dataset.key).toBe(firstKey);

    // Returning and opening another movie gets a fresh detail key.
    view.handleAction('back');
    await openTile(view, '11');
    expect(container.querySelector<HTMLElement>('.movies-detail')?.dataset.key).not.toBe(firstKey);
  });
});

describe('Movies copies as one movie', () => {
  const copies = [vod('30', 'Echo'), vod('31', 'Echo 4K'), vod('32', 'Foxtrot')];
  const detailAction = (action: string) => container.querySelector<HTMLElement>(`.movies-detail [data-action="${action}"]`);

  beforeEach(() => {
    catalogMock.loadVodInfo.mockResolvedValue(null);
  });

  it('counts a movie watched when any copy is, from any copy\'s tile', async () => {
    watchlistState.marks['vod|31'] = { watched: true };
    const { view } = await openWith([{ id: '1', name: 'Cat A' }], copies);
    expect(container.querySelector('[data-rail-key="cat:1"] .catalog-tile[data-item-id="30"] .catalog-watched-badge'))
      .not.toBeNull();
    // A Continue tile of the other copy finds the movie through its own id too.
    watchlistState.marks = { 'vod|30': { watched: true } };
    storageMock.getResumeList.mockReturnValue([
      { accountId: 'x1', kind: 'vod', itemId: '31', name: 'Echo 4K', poster: '', ext: 'mp4', position: 100, duration: 6000, updatedAt: 1 },
    ]);
    await view.open(account);
    expect(container.querySelector('[data-rail-key="continue"] .catalog-tile[data-item-id="31"] .catalog-watched-badge'))
      .not.toBeNull();
  });

  it('marks every copy a detail\'s Versions row brings, even when marked before it loaded', async () => {
    let resolveNamesakes: (items: VodItem[] | null) => void = () => {};
    catalogMock.loadMovieNamesakes.mockImplementationOnce(
      () => new Promise<VodItem[] | null>(resolve => { resolveNamesakes = resolve; }),
    );
    const { view } = await openWith([{ id: '2', name: 'Cat B' }], [vod('32', 'Foxtrot', '2')]);
    await view.openItem(account, vod('30', 'Echo'), vi.fn());
    view.focusScope.track(JSON.stringify(['detail', '', 'hide']));
    view.handleAction('select');
    expect(watchlistState.marks['vod|30']).toMatchObject({ hidden: true });
    expect(watchlistState.marks['vod|31']).toBeUndefined();

    resolveNamesakes([vod('30', 'Echo'), vod('31', 'Echo 4K')]);
    await vi.waitFor(() => expect(watchlistState.marks['vod|31']).toMatchObject({ hidden: true }));
  });

  it('keeps a movie on the Watchlist across its copies, and removes it whole', async () => {
    catalogMock.loadMovieNamesakes.mockImplementation(async () => copies.slice(0, 2));
    const { view } = await openWith([{ id: '1', name: 'Cat A' }], copies);
    await view.openItem(account, copies[0], vi.fn());
    await vi.waitFor(() => expect(container.querySelectorAll('.detail-versions [data-version]')).toHaveLength(2));
    const unlisted = detailAction('watchlist')?.textContent;
    view.focusScope.track(JSON.stringify(['detail', '', 'watchlist']));
    view.handleAction('select');
    expect(watchlistState.entries.map(entry => entry.itemId)).toEqual(['30']);
    const listed = detailAction('watchlist')?.textContent;
    expect(listed).not.toBe(unlisted);

    view.focusScope.track(JSON.stringify(['detail', '', 'version:31']));
    view.handleAction('select');
    await vi.waitFor(() => expect(container.querySelector('.detail-versions .active')?.getAttribute('data-version')).toBe('31'));
    expect(detailAction('watchlist')?.textContent).toBe(listed);
    view.focusScope.track(JSON.stringify(['detail', '', 'watchlist']));
    view.handleAction('select');
    expect(watchlistState.entries).toEqual([]);
  });

  it('removes every copy of a movie from the Watchlist rail and plays the next movie after it', async () => {
    watchlistState.entries = [
      { accountId: 'x1', kind: 'vod', itemId: '31', name: 'Echo 4K', poster: '', rating: '', categoryId: '1', containerExtension: 'mp4', addedAt: 3 },
      { accountId: 'x1', kind: 'vod', itemId: '30', name: 'Echo', poster: '', rating: '', categoryId: '1', containerExtension: 'mp4', addedAt: 2 },
      { accountId: 'x1', kind: 'vod', itemId: '32', name: 'Foxtrot', poster: '', rating: '', categoryId: '1', containerExtension: 'mp4', addedAt: 1 },
    ];
    const { view } = await openWith([{ id: '1', name: 'Cat A' }], copies);
    const listed = () => Array.from(container.querySelectorAll<HTMLElement>('[data-rail-key="watchlist"] .catalog-tile'))
      .map(el => el.dataset.itemId);
    expect(listed()).toEqual(['31', '32']);
    const internals = view as unknown as {
      movieWatchlistQueue(id: string): Array<{ itemId: string }>;
      removeWatchlistEntry(accountId: string, id: string): void;
    };
    expect(internals.movieWatchlistQueue('31').map(item => item.itemId)).toEqual(['32']);

    internals.removeWatchlistEntry('x1', '31');
    expect(watchlistState.entries.map(entry => entry.itemId)).toEqual(['32']);
  });
});

describe('Movie detail TMDB cast preview and overlay', () => {
  const sampleCast = Array.from({ length: 8 }, (_, i) => ({
    id: i + 1,
    name: `Actor ${i + 1}`,
    character: `Character ${i + 1}`,
    photo: i === 2 ? '' : `https://image.tmdb.org/t/p/w185/a${i + 1}.jpg`,
  }));

  beforeEach(() => {
    catalogMock.loadVodInfo.mockResolvedValue({
      plot: 'A plot.', cast: 'Plain Actor A, Plain Actor B', director: 'Director One',
      genre: 'Action', releaseDate: '2024', durationSecs: 7200,
      poster: '', backdrop: '', rating: '8.0', subtitles: [], tmdbId: '555', imdbId: '', year: 2024,
    });
  });

  afterEach(() => {
    document.querySelectorAll('.cast-overlay').forEach((el) => el.remove());
  });

  it('shows cast preview beside Versions, hides duplicate plain-text cast, opens full cast overlay, and keeps cast on version switch', async () => {
    tmdbMock.isConfigured.mockReturnValue(true);
    tmdbMock.movieCast.mockResolvedValue(sampleCast);
    catalogMock.loadMovieNamesakes.mockResolvedValue([vod('30', 'Echo'), vod('31', 'Echo 4K')]);

    const { view } = await openWith([{ id: '1', name: 'Cat A' }], [vod('30', 'Echo'), vod('31', 'Echo 4K')]);
    await view.openItem(account, vod('30', 'Echo'), vi.fn());

    await vi.waitFor(() => {
      expect(container.querySelector('.detail-cast-trigger')).not.toBeNull();
      expect(container.querySelectorAll('.detail-versions [data-version]')).toHaveLength(2);
    });

    // Both sit together inside .detail-strip.
    expect(container.querySelector('.detail-strip .detail-versions')).not.toBeNull();
    expect(container.querySelector('.detail-strip .detail-cast-group')).not.toBeNull();

    // Plain-text Cast is hidden while Director stays.
    const creditsText = container.querySelector('.detail-credits')?.textContent ?? '';
    expect(creditsText).not.toContain('Plain Actor A');
    expect(creditsText).toContain('Director One');

    // Preview shows 5 avatars, top 2 names, and +3 overflow count.
    const trigger = container.querySelector<HTMLElement>('.detail-cast-trigger')!;
    expect(trigger.querySelectorAll('.detail-cast-avatar')).toHaveLength(5);
    expect(trigger.querySelector('.detail-cast-names')?.textContent).toBe('Actor 1, Actor 2');
    expect(trigger.querySelector('.detail-cast-more')?.textContent).toBe('+3');

    // Selecting the cast preview opens the full cast overlay with all 8 actors.
    view.focusScope.track(JSON.stringify(['detail', '', 'cast']));
    view.handleAction('select');
    const overlay = document.querySelector<HTMLElement>('.cast-overlay')!;
    expect(overlay.classList.contains('hidden')).toBe(false);
    expect(overlay.querySelectorAll('.cast-card')).toHaveLength(8);
    expect(Focus.owner()?.id).toBe('overlay.movies.cast');

    // Back closes the overlay and returns focus to the cast preview.
    Focus.owner()?.handle('back');
    Focus.flush();
    expect(overlay.classList.contains('hidden')).toBe(true);
    expect(Focus.owner()).toBe(view.focusScope);

    // Switching versions keeps the loaded cast without calling TMDB again.
    tmdbMock.movieCast.mockClear();
    view.focusScope.track(JSON.stringify(['detail', '', 'version:31']));
    view.handleAction('select');
    await vi.waitFor(() => expect(container.querySelector('.detail-versions .active')?.getAttribute('data-version')).toBe('31'));
    expect(tmdbMock.movieCast).not.toHaveBeenCalled();
    expect(container.querySelector('.detail-cast-trigger')).not.toBeNull();
  });

  it('falls back to plain-text Cast when TMDB is not configured or returns no cast', async () => {
    tmdbMock.isConfigured.mockReturnValue(true);
    tmdbMock.movieCast.mockResolvedValue([]);
    const { view } = await openWith([{ id: '1', name: 'Cat A' }], [vod('30', 'Echo')]);
    await view.openItem(account, vod('30', 'Echo'), vi.fn());

    await vi.waitFor(() => {
      expect(container.querySelector('.detail-cast-group')).toBeNull();
    });
    expect(container.querySelector('.detail-credits')?.textContent).toContain('Plain Actor A');
  });

  it('closes the cast overlay when leaving detail', async () => {
    tmdbMock.isConfigured.mockReturnValue(true);
    tmdbMock.movieCast.mockResolvedValue(sampleCast);
    const { view } = await openWith([{ id: '1', name: 'Cat A' }], [vod('30', 'Echo')]);
    await view.openItem(account, vod('30', 'Echo'), vi.fn());
    await vi.waitFor(() => expect(container.querySelector('.detail-cast-trigger')).not.toBeNull());

    view.focusScope.track(JSON.stringify(['detail', '', 'cast']));
    view.handleAction('select');
    expect(document.querySelector('.cast-overlay:not(.hidden)')).not.toBeNull();

    view.deactivate();
    expect(document.querySelector('.cast-overlay:not(.hidden)')).toBeNull();
  });

  it('dismisses the cast overlay via dismissPrompt() and restores focus on Back after pointer-open + hover', async () => {
    tmdbMock.isConfigured.mockReturnValue(true);
    tmdbMock.movieCast.mockResolvedValue(sampleCast);
    const { view } = await openWith([{ id: '1', name: 'Cat A' }], [vod('30', 'Echo')]);
    await view.openItem(account, vod('30', 'Echo'), vi.fn());
    await vi.waitFor(() => expect(container.querySelector('.detail-cast-trigger')).not.toBeNull());

    // Pointer-open -> unhover on trigger conceals Movies scope -> Back in keys mode restores ring.
    const trigger = container.querySelector<HTMLElement>('.detail-cast-trigger')!;
    trigger.dispatchEvent(new CustomEvent('nav:hover', { bubbles: true }));
    view.handleAction('select');
    trigger.dispatchEvent(new CustomEvent('nav:unhover', { bubbles: true }));
    expect(view.focusScope.concealed).toBe(true);

    document.documentElement.classList.add('keyboard-nav');
    Focus.owner()?.handle('back');
    Focus.flush();
    expect(document.querySelector('.cast-overlay:not(.hidden)')).toBeNull();
    expect(view.focusScope.concealed).toBe(false);
    expect(container.querySelector('.detail-cast-trigger.focused')).not.toBeNull();

    // dismissPrompt() closes the overlay on view transitions (e.g. reminder -> player).
    view.handleAction('select');
    expect(document.querySelector('.cast-overlay:not(.hidden)')).not.toBeNull();
    view.dismissPrompt();
    expect(document.querySelector('.cast-overlay:not(.hidden)')).toBeNull();
    expect(Focus.owner()).toBe(view.focusScope);
  });
});
