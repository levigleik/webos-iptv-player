import { test, expect } from './helpers';
import { seedXtream } from './fixtures/xtream';

// Search from inside a section, the Movies/Series filter panel, and where
// Settings returns to.

async function homeLoaded(page: import('@playwright/test').Page): Promise<void> {
  await seedXtream(page);
  await page.goto('/');
  await expect(page.locator('#view-home .catalog-tile[data-focusable]').first()).toBeVisible();
  await expect(page.locator('.tab-bar-progress.active')).toHaveCount(0);
}

const focusedKey = (page: import('@playwright/test').Page) =>
  page.evaluate(() => document.querySelector('.focused')?.getAttribute('data-key') ?? null);

test.describe('Section search', () => {
  test('Home searches movies and series, and closing it keeps Home with the icon focused', async ({ page }) => {
    await homeLoaded(page);
    await page.keyboard.press('ArrowUp');
    await expect.poll(() => focusedKey(page)).toBe('kind:vod');
    await page.keyboard.press('ArrowLeft');
    await expect.poll(() => focusedKey(page)).toBe('search');
    await page.keyboard.press('Enter');
    const input = page.locator('.tab-bar-search-input');
    await expect(input).toHaveAttribute('placeholder', 'Search movies and series…');
    await page.keyboard.type('o');
    await expect(page.locator('#view-search .catalog-rail-title')).toHaveText(['Movies', 'Series']);

    await page.keyboard.press('Escape');
    // Home stayed alive under Search, and the menu stays closed.
    await expect(page.locator('#view-home .catalog-tile[data-focusable]').first()).toBeVisible();
    await expect(page.locator('.tab-bar--open')).toHaveCount(0);
    await expect.poll(() => focusedKey(page)).toBe('search');
  });

  test('the menu search looks through movies and series, not channels', async ({ page }) => {
    await homeLoaded(page);
    await page.keyboard.press('Escape');
    await page.keyboard.press('ArrowUp');
    await page.keyboard.press('Enter');
    await expect(page.locator('.tab-bar-search-input')).toHaveAttribute('placeholder', 'Search movies and series…');
    await page.keyboard.type('o');
    await expect(page.locator('#view-search .catalog-rail-title')).toHaveText(['Movies', 'Series']);
    await expect(page.locator('#view-search [data-channel-index]')).toHaveCount(0);
  });

  test('Live searches its channels from its header, and closing it keeps Live with the icon focused', async ({ page }) => {
    await homeLoaded(page);
    await page.keyboard.press('Escape');
    const focusedSection = () => page.locator('.tab-bar-item.focused').getAttribute('data-section');
    for (let i = 0; i < 8 && await focusedSection() !== 'live'; i++) await page.keyboard.press('ArrowDown');
    await page.keyboard.press('ArrowRight');
    await expect(page.locator('#view-channels')).toBeVisible();
    // Left reaches the groups, and Up from them the header's Search.
    await page.keyboard.press('ArrowLeft');
    for (let i = 0; i < 12 && await focusedKey(page) !== 'search-channels'; i++) {
      await page.keyboard.press('ArrowUp');
    }
    await expect.poll(() => focusedKey(page)).toBe('search-channels');
    await page.keyboard.press('Enter');
    await expect(page.locator('.tab-bar-search-input')).toHaveAttribute('placeholder', 'Search channels…');
    await page.keyboard.type('a');
    await expect(page.locator('#view-search .catalog-rail-title')).toHaveText(['Channels']);
    await expect(page.locator('#view-search .catalog-tile')).toHaveCount(0);

    await page.keyboard.press('Escape');
    await expect(page.locator('#view-channels')).toBeVisible();
    await expect(page.locator('.tab-bar--open')).toHaveCount(0);
    await expect.poll(() => focusedKey(page)).toBe('search-channels');
  });

  test('Movies keeps its filters in a panel beside its own search', async ({ page }) => {
    await homeLoaded(page);
    await page.keyboard.press('Escape');
    await page.keyboard.press('ArrowDown');
    await expect(page.locator('#view-movies .catalog-tile[data-focusable]').first()).toBeVisible();
    await page.keyboard.press('ArrowRight');
    await expect(page.locator('#view-movies .catalog-sort')).toHaveCount(0);
    await page.keyboard.press('ArrowUp');
    await expect.poll(() => focusedKey(page)).toBe('tool:filters');

    await page.keyboard.press('Enter');
    await expect(page.locator('#view-movies .catalog-filters .catalog-sort')).toBeVisible();
    await expect.poll(() => focusedKey(page)).toBe('movies-browse-sort:trigger');
    await page.keyboard.press('Escape');
    await expect(page.locator('#view-movies .catalog-filters')).toHaveCount(0);
    await expect.poll(() => focusedKey(page)).toBe('tool:filters');

    await page.keyboard.press('ArrowRight');
    await expect.poll(() => focusedKey(page)).toBe('tool:search');
    await page.keyboard.press('Enter');
    await expect(page.locator('.tab-bar-search-input')).toHaveAttribute('placeholder', 'Search movies…');
    await page.keyboard.type('o');
    await expect(page.locator('#view-search .catalog-rail-title')).toHaveText(['Movies']);
    await page.keyboard.press('Escape');
    await expect(page.locator('#view-movies')).toBeVisible();
    await expect.poll(() => focusedKey(page)).toBe('tool:search');
  });
});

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
