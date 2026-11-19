import { test, expect } from './helpers';
import { seedXtream } from './fixtures/xtream';

// Where Settings returns to.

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
