// @vitest-environment jsdom
import { describe, it, expect, vi, afterEach } from 'vitest';
import type { PlaylistEntry, ResumeEntry } from '../types';

const { catalogMock, storageMock } = vi.hoisted(() => ({
  catalogMock: {
    loadVodCategories: vi.fn(),
    loadVodStreams: vi.fn(),
    loadSeriesCategories: vi.fn(),
    loadSeries: vi.fn(),
  },
  storageMock: {
    getResumeList: vi.fn((): ResumeEntry[] => []),
    getCatalogSort: vi.fn(() => ({ by: 'default' as const, direction: 'asc' as const })),
  },
}));
vi.mock('../services/xtream-catalog', () => catalogMock);
vi.mock('../services/storage-service', () => ({ StorageService: storageMock }));

import { Home } from './home';
import { Focus } from '../navigation/focus-scope';

const account: PlaylistEntry = {
  id: 'x1', name: 'X', url: 'http://host:8080', source: 'xtream', xtream: { username: 'u', password: 'p' },
};

const resume = (kind: ResumeEntry['kind'], itemId: string, owner?: string): ResumeEntry => ({
  accountId: 'x1', kind, itemId, name: `Title ${itemId}`, poster: '', ext: 'mp4',
  position: 60, duration: 600, updatedAt: 1,
  watchlistOwner: owner ? { kind: 'series', itemId: owner, name: `Show ${owner}`, poster: '' } : undefined,
});

async function openHome() {
  storageMock.getResumeList.mockReturnValue([
    resume('episode', 'e1', 's9'), resume('vod', 'm9'), resume('episode', 'e2', 's9'),
  ]);
  catalogMock.loadVodCategories.mockResolvedValue([{ id: 'm1', name: 'Alpha' }, { id: 'm2', name: 'Bravo' }]);
  catalogMock.loadSeriesCategories.mockResolvedValue([{ id: 's1', name: 'Charlie' }]);
  catalogMock.loadVodStreams.mockImplementation((_a: PlaylistEntry, categoryId: string) => Promise.resolve([{
    accountId: 'x1', streamId: `v-${categoryId}`, name: 'Movie', poster: '', rating: '',
    categoryId, containerExtension: 'mp4',
  }]));
  catalogMock.loadSeries.mockImplementation((_a: PlaylistEntry, categoryId: string) => Promise.resolve([{
    accountId: 'x1', seriesId: `t-${categoryId}`, name: 'Show', poster: '', rating: '', categoryId,
  }]));
  const container = document.createElement('div');
  document.body.appendChild(container);
  const handlers = {
    onRevealTabBar: vi.fn(), onBack: vi.fn(), onOpenMovie: vi.fn(), onOpenSeries: vi.fn(),
    onOpenCategory: vi.fn(), onSearch: vi.fn(),
  };
  const home = new Home(container, handlers);
  await home.open(account);
  await new Promise(resolve => setTimeout(resolve, 0));
  const rails = () => Array.from(container.querySelectorAll<HTMLElement>('[data-rail-key]'))
    .map(rail => rail.dataset.railKey);
  const hover = (el: Element | null) => el!.dispatchEvent(new CustomEvent('nav:hover', { bubbles: true }));
  return { container, home, handlers, rails, hover };
}

afterEach(() => {
  Focus.uninstall();
  document.documentElement.classList.remove('keyboard-nav');
  delete document.documentElement.dataset.animation;
  document.body.innerHTML = '';
  vi.restoreAllMocks();
});

describe('Home', () => {
  it('shows one type at a time: its Continue Watching and every category', async () => {
    const { container, home, handlers, rails, hover } = await openHome();
    expect(rails()).toEqual(['continue:vod', 'vod:m1', 'vod:m2']);

    hover(container.querySelector('[data-home-kind-tab="series"]'));
    expect(rails()).toEqual(['continue:series', 'series:s1']);
    // One tile per series, its latest episode, opening the series' detail.
    const seriesTiles = container.querySelectorAll<HTMLElement>('[data-rail-key="continue:series"] .catalog-tile');
    expect(seriesTiles).toHaveLength(1);
    hover(seriesTiles[0]);
    home.handleAction('select');
    expect(handlers.onOpenSeries).toHaveBeenCalledWith(account, expect.objectContaining({ seriesId: 's9', name: 'Show s9' }));
  });

  it('lists a movie\'s copies once, in Continue Watching and in its category', async () => {
    const { container, home } = await openHome();
    storageMock.getResumeList.mockReturnValue([
      { ...resume('vod', 'm2'), name: 'Alpha [L]', updatedAt: 3 },
      { ...resume('vod', 'm1'), name: 'Alpha', updatedAt: 2 },
    ]);
    catalogMock.loadVodStreams.mockImplementation((_a: PlaylistEntry, categoryId: string) => Promise.resolve(
      [['v1', 'Alpha 4K'], ['v2', 'Alpha'], ['v3', 'Bravo']].map(([streamId, name]) => ({
        accountId: 'x1', streamId, name, poster: '', rating: '', categoryId, containerExtension: 'mp4',
      }))));
    await home.open(account);
    await new Promise(resolve => setTimeout(resolve, 0));
    const tiles = (rail: string) => Array.from(container.querySelectorAll<HTMLElement>(
      `[data-rail-key="${rail}"] .catalog-tile[data-item-id]`,
    )).map(el => `${el.dataset.itemId ?? ''}:${el.querySelector('.catalog-tile-name')?.textContent ?? ''}`);
    expect(tiles('continue:vod')).toEqual(['m2:Alpha [L]']);
    expect(tiles('vod:m1')).toEqual(['v2:Alpha', 'v3:Bravo']);
  });

  it('opens a whole category from See all at the end of its rail', async () => {
    const { container, home, handlers, hover } = await openHome();
    hover(container.querySelector('[data-rail-key="vod:m2"] [data-see-all]'));
    home.handleAction('select');
    expect(handlers.onOpenCategory).toHaveBeenCalledWith(account, 'vod', 'm2');
  });

  it('opens Search for movies and series from the icon ahead of the tabs', async () => {
    const { container, home, handlers, hover } = await openHome();
    const icon = container.querySelector('.home-kind-tabs [data-home-search]');
    expect(icon?.getAttribute('aria-label')).toBe('Search');
    hover(icon);
    home.handleAction('select');
    expect(handlers.onSearch).toHaveBeenCalledTimes(1);
    expect(handlers.onOpenCategory).not.toHaveBeenCalled();
  });

  it('keeps rail scrolling smooth across the double reveal on a single keypress', async () => {
    storageMock.getResumeList.mockReturnValue([]);
    catalogMock.loadVodCategories.mockResolvedValue([{ id: 'm1', name: 'Alpha' }]);
    catalogMock.loadSeriesCategories.mockResolvedValue([]);
    catalogMock.loadVodStreams.mockResolvedValue([
      { accountId: 'x1', streamId: 'v1', name: 'Movie 1', poster: 'http://host/1.jpg', rating: '', categoryId: 'm1', containerExtension: 'mp4' },
      { accountId: 'x1', streamId: 'v2', name: 'Movie 2', poster: 'http://host/2.jpg', rating: '', categoryId: 'm1', containerExtension: 'mp4' },
      { accountId: 'x1', streamId: 'v3', name: 'Movie 3', poster: 'http://host/3.jpg', rating: '', categoryId: 'm1', containerExtension: 'mp4' },
    ]);
    catalogMock.loadSeries.mockResolvedValue([]);
    const container = document.createElement('div');
    document.body.appendChild(container);
    const home = new Home(container, {
      onRevealTabBar: vi.fn(), onBack: vi.fn(), onOpenMovie: vi.fn(), onOpenSeries: vi.fn(),
      onOpenCategory: vi.fn(), onSearch: vi.fn(),
    });
    Focus.setBase(() => home.focusScope);
    document.documentElement.classList.add('keyboard-nav');
    let now = 1000;
    vi.spyOn(Date, 'now').mockImplementation(() => now);
    await home.open(account);
    await new Promise(resolve => setTimeout(resolve, 0));

    const track = container.querySelector<HTMLElement>('[data-rail-key="vod:m1"] .catalog-rail-track')!;
    const tiles = Array.from(track.querySelectorAll<HTMLElement>('.catalog-tile[data-item-id]'));
    const writes: string[] = [];
    let scrollLeft = 0;
    Object.defineProperty(track, 'scrollLeft', {
      configurable: true,
      get: () => scrollLeft,
      set: (value: number) => {
        writes.push(track.style.getPropertyValue('scroll-behavior'));
        // Model Chromium smooth scrolling: scrollLeft stays at 0 until the next frame.
        if (track.style.getPropertyValue('scroll-behavior') === 'auto') scrollLeft = value;
      },
    });
    track.style.setProperty('scroll-behavior', 'smooth');
    track.getBoundingClientRect = () => ({ left: 0, right: 400, top: 400, bottom: 800, width: 400, height: 400 } as DOMRect);
    tiles.forEach((tile, i) => {
      tile.getBoundingClientRect = () => ({
        left: i * 240 - scrollLeft, right: i * 240 + 220 - scrollLeft,
        top: 420, bottom: 750, width: 220, height: 330,
      } as DOMRect);
    });

    home.focusScope.focus(tiles[0].dataset.key!, 'key');
    Focus.flush();
    writes.length = 0;

    // A single key press runs Focus.flush() inside Home.request() and then
    // Focus.input() in App on the same tick; the second reveal for the same
    // key must keep smooth scrolling instead of forcing an instant jump.
    now = 2000;
    home.handleAction('right');
    Focus.input();
    Focus.flush();
    expect(writes).toEqual(['smooth', 'smooth']);

    // Stepping to another key within the repeat window jumps instantly.
    writes.length = 0;
    now = 2050;
    home.handleAction('right');
    Focus.input();
    Focus.flush();
    expect(writes).toEqual(['auto']);
  });

  it('crossfades the hero background in full animation mode', async () => {
    document.documentElement.dataset.animation = 'full';
    const frames: FrameRequestCallback[] = [];
    vi.spyOn(window, 'requestAnimationFrame').mockImplementation((cb) => {
      frames.push(cb);
      return frames.length;
    });
    storageMock.getResumeList.mockReturnValue([]);
    catalogMock.loadVodCategories.mockResolvedValue([{ id: 'm1', name: 'Alpha' }]);
    catalogMock.loadSeriesCategories.mockResolvedValue([]);
    catalogMock.loadVodStreams.mockResolvedValue([
      { accountId: 'x1', streamId: 'v1', name: 'Movie 1', poster: 'http://host/1.jpg', rating: '', categoryId: 'm1', containerExtension: 'mp4' },
      { accountId: 'x1', streamId: 'v2', name: 'Movie 2', poster: 'http://host/2.jpg', rating: '', categoryId: 'm1', containerExtension: 'mp4' },
    ]);
    catalogMock.loadSeries.mockResolvedValue([]);
    const container = document.createElement('div');
    document.body.appendChild(container);
    const home = new Home(container, {
      onRevealTabBar: vi.fn(), onBack: vi.fn(), onOpenMovie: vi.fn(), onOpenSeries: vi.fn(),
      onOpenCategory: vi.fn(), onSearch: vi.fn(),
    });
    await home.open(account);
    await new Promise(resolve => setTimeout(resolve, 0));

    const hero = container.querySelector<HTMLElement>('.catalog-hero')!;
    const prev = hero.querySelector<HTMLElement>('.catalog-hero-prev')!;
    const second = container.querySelector<HTMLElement>('.catalog-tile[data-item-id="v2"]')!;
    second.dispatchEvent(new CustomEvent('nav:hover', { bubbles: true }));

    expect(hero.style.backgroundImage).toContain('http://host/2.jpg');
    expect(prev.classList.contains('catalog-hero-prev--active')).toBe(true);
    expect(prev.style.backgroundImage).toContain('http://host/1.jpg');
  });
});
