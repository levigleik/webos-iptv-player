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
  document.body.innerHTML = '';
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
});
