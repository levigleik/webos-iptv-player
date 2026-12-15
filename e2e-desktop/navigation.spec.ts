import { enterLiveSearch, enterTab, expect, liveLoaded, routePlaylist, seedPlaylist, test } from '../e2e/helpers';

test('desktop starts without TV services and routes pointer and keyboard input across resize', async ({ page }) => {
  let serviceRequests = 0;
  page.on('request', (request) => {
    if (request.url().startsWith('http://127.0.0.1:8890/')) serviceRequests++;
  });
  const playlistUrl = 'http://host/playlist.m3u';
  await routePlaylist(page, '#EXTM3U\n#EXTINF:-1 group-title="Group",Alpha\nhttp://host/stream');
  await seedPlaylist(page, playlistUrl);
  await page.goto('/');
  await expect(page).toHaveTitle('IPTV Player');
  await liveLoaded(page);

  await enterLiveSearch(page);
  const input = page.locator('.tab-bar-search-input');
  await input.fill('Alpxha');
  await input.press('End');
  await input.press('ArrowLeft');
  await input.press('ArrowLeft');
  await input.press('Backspace');
  await expect(input).toHaveValue('Alpha');
  await expect(page.locator('#view-search .search-channel-row').first()).toContainText('Alpha');
  await page.setViewportSize({ width: 1280, height: 720 });
  await page.keyboard.press('Escape');
  await expect(input).toBeHidden();
  await enterTab(page, 'settings');
  await expect(page.locator('#view-settings')).toBeVisible();
  for (const size of [{ width: 1280, height: 720 }, { width: 800, height: 450 }]) {
    await page.setViewportSize(size);
    await expect(page.locator('#cancel-settings')).toBeInViewport({ ratio: 0.99 });
  }
  await page.locator('#cancel-settings').click();
  await expect(page.locator('#view-settings')).toBeHidden();
  expect(serviceRequests).toBe(0);
});
