import { expect, enterTab, routePlaylist, seedPlaylist, test } from '../helpers';
import { installFakeTizen, readTizen } from './fake-tizen';

const BACK = 10009;

test.beforeEach(async ({ page }) => {
  await installFakeTizen(page);
  await seedPlaylist(page);
  await routePlaylist(page);
});

test('registers the remote keys at boot', async ({ page }) => {
  await page.goto('/');
  await expect(page.locator('#view-channels')).toBeVisible();
  const { registeredKeys } = await readTizen(page);
  expect(registeredKeys).toEqual(expect.arrayContaining([
    'ColorF0Red', 'MediaPlayPause', 'ChannelUp', 'ChannelDown', '0', '9',
  ]));
});

test('names the app without webOS branding', async ({ page }) => {
  await page.goto('/');
  await expect(page).toHaveTitle('IPTV Player');
  await expect(page.locator('.tab-bar-title')).toHaveText('IPTV Player');
});

test('Settings hides the blocks that need the bundled service', async ({ page }) => {
  await page.goto('/');
  await expect(page.locator('#view-channels')).toBeVisible();
  await enterTab(page, 'settings');
  await expect(page.locator('#view-settings')).toBeVisible();
  await expect(page.locator('#add-playlist')).toHaveCount(1);
  await expect(page.locator('#setup-info')).toHaveCount(0);
  await expect(page.locator('#upload-entries')).toHaveCount(0);
  await expect(page.locator('#header-playback')).toHaveCount(0);
});

test('Back (10009) at the root asks first, then exits through Tizen', async ({ page }) => {
  await page.goto('/');
  await expect(page.locator('#view-channels')).toBeVisible();
  // First Back opens the menu, the second warns, the third exits.
  for (let i = 0; i < 3; i++) {
    await page.evaluate((code) => document.dispatchEvent(
      new KeyboardEvent('keydown', { keyCode: code, bubbles: true, cancelable: true } as KeyboardEventInit)), BACK);
  }
  await expect.poll(async () => (await readTizen(page)).exits).toBe(1);
});
