import {
  test,
  expect,
  type Page,
  PLAYLIST_URL,
  SAMPLE_M3U,
  enterTab,
} from './helpers';

async function ageCachedPlaylist(page: Page): Promise<void> {
  await expect.poll(() => page.evaluate(() => new Promise<boolean>((resolve, reject) => {
    const open = indexedDB.open('iptv');
    open.onerror = () => reject(open.error);
    open.onsuccess = () => {
      const db = open.result;
      const tx = db.transaction('playlist-cache', 'readwrite');
      const store = tx.objectStore('playlist-cache');
      let aged = false;
      const cursor = store.openCursor();
      cursor.onsuccess = () => {
        const entry = cursor.result;
        if (!entry) return;
        const value = entry.value as { timestamp: number };
        entry.update({ ...value, timestamp: value.timestamp - 7 * 24 * 60 * 60 * 1000 });
        aged = true;
        entry.continue();
      };
      tx.oncomplete = () => {
        db.close();
        resolve(aged);
      };
      tx.onerror = () => reject(tx.error);
    };
  }))).toBe(true);
}

test('an expired playlist cache boots at once and refreshes in the background', async ({ page }) => {
  const freshM3U = SAMPLE_M3U.replace('Channel Two', 'Channel Three');
  let playlistRequests = 0;
  let releaseRefresh!: () => void;
  const refreshGate = new Promise<void>(resolve => { releaseRefresh = resolve; });
  // Seed once: re-seeding on reload would assign a new source id and change
  // the cache's source signature, turning the reload into a cache miss.
  await page.addInitScript((url) => {
    if (!localStorage.getItem('iptv_playlists')) {
      localStorage.setItem('iptv_playlists', JSON.stringify([{ name: 'Test', url }]));
    }
  }, PLAYLIST_URL);
  await page.route('**/playlist.m3u', async (route) => {
    playlistRequests++;
    if (playlistRequests > 1) await refreshGate;
    await route.fulfill({
      status: 200,
      contentType: 'application/x-mpegurl',
      body: playlistRequests === 1 ? SAMPLE_M3U : freshM3U,
    });
  });

  try {
    await page.goto('/');
    const names = page.locator('.channel-main .channel-name');
    await expect(names).toHaveText(['Channel One', 'Channel Two']);

    await ageCachedPlaylist(page);

    await page.reload();
    await expect(names).toHaveText(['Channel One', 'Channel Two']);
    await expect.poll(() => playlistRequests).toBe(2);

    releaseRefresh();
    await expect(names).toHaveText(['Channel One', 'Channel Three']);
  } finally {
    releaseRefresh();
  }
});

test('a reload asked for during a background refresh shows its progress at once', async ({ page }) => {
  let playlistRequests = 0;
  let releaseRefresh!: () => void;
  const refreshGate = new Promise<void>(resolve => { releaseRefresh = resolve; });
  await page.addInitScript((url) => {
    if (!localStorage.getItem('iptv_playlists')) {
      localStorage.setItem('iptv_playlists', JSON.stringify([{ name: 'Test', url }]));
    }
  }, PLAYLIST_URL);
  await page.route('**/playlist.m3u', async (route) => {
    playlistRequests++;
    if (playlistRequests === 2) await refreshGate;
    await route.fulfill({ status: 200, contentType: 'application/x-mpegurl', body: SAMPLE_M3U });
  });

  try {
    await page.goto('/');
    const names = page.locator('.channel-main .channel-name');
    await expect(names).toHaveText(['Channel One', 'Channel Two']);
    await ageCachedPlaylist(page);
    await page.reload();
    await expect(names).toHaveText(['Channel One', 'Channel Two']);
    await expect.poll(() => playlistRequests).toBe(2);
    await expect(page.locator('.tab-bar-progress.active')).toHaveCount(0);

    await enterTab(page, 'settings');
    await page.locator('#refresh-data').click();
    await expect(page.locator('.tab-bar-progress.active')).toHaveCount(1);
  } finally {
    releaseRefresh();
  }
});
