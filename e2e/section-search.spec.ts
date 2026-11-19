import { test, expect } from './helpers';
import { seedXtream } from './fixtures/xtream';

// Where Settings returns to, and the Movies/Series category column.

async function homeLoaded(page: import('@playwright/test').Page): Promise<void> {
  await seedXtream(page);
  await page.goto('/');
  await expect(page.locator('#view-home .catalog-tile[data-focusable]').first()).toBeVisible();
  await expect(page.locator('.tab-bar-progress.active')).toHaveCount(0);
}

test.describe('Leaving Settings', () => {
  for (const [from, steps] of [['home', 5], ['movies', 4]] as const) {
    test(`Save returns to ${from}, the section Settings opened from`, async ({ page }) => {
      await homeLoaded(page);
      await page.keyboard.press('Escape');
      if (from === 'movies') {
        await page.keyboard.press('ArrowDown');
        await expect(page.locator('#view-movies')).toBeVisible();
      }
      for (let i = 0; i < steps; i++) await page.keyboard.press('ArrowDown');
      await expect(page.locator('#view-settings')).toBeVisible();
      await page.keyboard.press('ArrowRight');
      await expect(page.locator('.tab-bar--open')).toHaveCount(0);
      await page.locator('#save-settings').click();
      await expect(page.locator(`#view-${from}`)).toBeVisible();
      await expect(page.locator('#view-channels')).toBeHidden();
    });
  }
});

test('a long category list leaves the column title whole', async ({ page }) => {
  await seedXtream(page);
  await page.route('**/player_api.php*', (route) => {
    if (!route.request().url().includes('get_vod_categories')) return route.fallback();
    const categories = Array.from({ length: 200 }, (_, i) => ({ category_id: String(i + 1), category_name: `Cat ${String(i + 1)}` }));
    return route.fulfill({ status: 200, contentType: 'application/json', body: JSON.stringify(categories) });
  });
  await page.goto('/');
  await expect(page.locator('.tab-bar-progress.active')).toHaveCount(0);
  await page.keyboard.press('Escape');
  await page.keyboard.press('ArrowDown');
  const title = page.locator('#view-movies .catalog-column-title');
  await expect(title).toHaveText('Movies');
  await expect(page.locator('#view-movies [data-column-id="c:1"]')).toBeVisible();
  const fit = await title.evaluate((el) => ({ need: el.scrollHeight, have: el.clientHeight }));
  expect(fit.have).toBeGreaterThanOrEqual(fit.need);
});
