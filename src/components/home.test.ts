// @vitest-environment jsdom
import { describe, it, expect, vi } from 'vitest';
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

const account: PlaylistEntry = {
  id: 'x1', name: 'X', url: 'http://host:8080', source: 'xtream', xtream: { username: 'u', password: 'p' },
};

describe('Home', () => {
  it('lists Continue Watching movies, then series, then alternates Movies and Series categories', async () => {
    const resume = (kind: ResumeEntry['kind'], itemId: string, owner?: string): ResumeEntry => ({
      accountId: 'x1', kind, itemId, name: `Title ${itemId}`, poster: '', ext: 'mp4',
      position: 60, duration: 600, updatedAt: 1,
      watchlistOwner: owner ? { kind: 'series', itemId: owner, name: `Show ${owner}`, poster: '' } : undefined,
    });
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
    const onOpenSeries = vi.fn();
    const home = new Home(container, {
      onRevealTabBar: vi.fn(), onBack: vi.fn(), onOpenMovie: vi.fn(), onOpenSeries,
    });

    await home.open(account);
    await new Promise(resolve => setTimeout(resolve, 0));

    const rails = Array.from(container.querySelectorAll<HTMLElement>('[data-rail-key]'))
      .map(rail => rail.dataset.railKey);
    expect(rails).toEqual(['continue:vod', 'continue:series', 'vod:m1', 'series:s1', 'vod:m2']);
    // One tile per series, its latest episode, opening the series' detail.
    const seriesTiles = container.querySelectorAll<HTMLElement>('[data-rail-key="continue:series"] .catalog-tile');
    expect(seriesTiles).toHaveLength(1);
    seriesTiles[0].dispatchEvent(new CustomEvent('nav:hover', { bubbles: true }));
    home.handleAction('select');
    expect(onOpenSeries).toHaveBeenCalledWith(account, expect.objectContaining({ seriesId: 's9', name: 'Show s9' }));
  });
});
