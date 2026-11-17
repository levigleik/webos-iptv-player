import { test, expect } from './helpers';
import { seedXtream } from './fixtures/xtream';

test('Down walks Home rail by rail, each focused title on screen', async ({ page }) => {
  await seedXtream(page, { catalog: 'large' });
  await page.goto('/');
  const home = page.locator('#view-home');
  await expect(home.locator('[data-rail-key="vod:1"] .catalog-tile[data-focusable]').first()).toBeVisible();
  await expect(page.locator('.tab-bar-progress.active')).toHaveCount(0);

  const focusedRail = () => home.locator('.catalog-tile.focused')
    .evaluate(el => el.closest<HTMLElement>('[data-rail-key]')?.dataset.railKey ?? '');
  const rails = await home.locator('[data-rail-key]').evaluateAll(els =>
    els.map(el => (el as HTMLElement).dataset.railKey ?? ''));
  expect(rails.slice(0, 4)).toEqual(['vod:1', 'series:2', 'vod:2', 'vod:3']);

  await page.keyboard.press('ArrowDown');
  await expect(home.locator('.catalog-tile.focused')).toHaveCount(1);
  const start = rails.indexOf(await focusedRail());
  for (let step = 1; step <= 4; step++) {
    await page.keyboard.press('ArrowDown');
    await expect.poll(focusedRail).toBe(rails[start + step]);
    // The rails scroll the focused title fully into view.
    await expect.poll(() => home.locator('.catalog-tile.focused').evaluate((el) => {
      const r = el.getBoundingClientRect();
      const view = el.closest('.catalog-rails')!.getBoundingClientRect();
      return r.top >= view.top - 1 && r.bottom <= view.bottom + 1;
    })).toBe(true);
  }
  // Back up to the first rail, the hero shows again above it.
  for (let step = start + 3; step >= 0; step--) await page.keyboard.press('ArrowUp');
  await expect.poll(focusedRail).toBe(rails[0]);
  await expect.poll(() => home.locator('.catalog-rails').evaluate(el => el.scrollTop)).toBe(0);
});

test('stepping along the tab bar shows a loading screen and loads only the tab it rests on', async ({ page }) => {
  await seedXtream(page);
  await page.goto('/');
  await expect(page.locator('#view-home')).toBeVisible();
  await expect(page.locator('.tab-bar-progress.active')).toHaveCount(0);
  // Record every section view that gets shown while the focus passes.
  await page.evaluate(() => {
    const seen: string[] = [];
    (window as unknown as { __shown__: string[] }).__shown__ = seen;
    new MutationObserver(() => {
      document.querySelectorAll<HTMLElement>('.view:not(.hidden)').forEach(el => {
        if (seen.indexOf(el.id) < 0) seen.push(el.id);
      });
    }).observe(document.body, { subtree: true, attributes: true, attributeFilter: ['class'] });
  });

  for (let i = 0; i < 4 && !(await page.locator('.tab-bar-item.focused').count()); i++) {
    await page.keyboard.press('ArrowUp');
  }
  await expect(page.locator('.tab-bar-item[data-section="home"].focused')).toHaveCount(1);
  await page.keyboard.press('ArrowRight'); // Live
  await page.keyboard.press('ArrowRight'); // Guide
  await page.keyboard.press('ArrowRight'); // Movies
  await expect(page.locator('#section-loading')).toBeVisible();
  await expect(page.locator('#section-loading')).toContainText('Loading');

  await expect(page.locator('#view-movies')).toBeVisible();
  await expect(page.locator('#section-loading')).toBeHidden();
  const shown = await page.evaluate(() => (window as unknown as { __shown__: string[] }).__shown__);
  expect(shown).not.toContain('view-channels');
  expect(shown).not.toContain('view-epg');
});

test('Back from Home lands on a channel, not the Live edit button', async ({ page }) => {
  await seedXtream(page);
  await page.goto('/');
  await expect(page.locator('#view-home')).toBeVisible();
  // The channel list loads behind Home, while Live is hidden.
  await expect(page.locator('.tab-bar-progress.active')).toHaveCount(0);
  await page.keyboard.press('Escape');
  await expect(page.locator('#view-channels')).toBeVisible();
  await expect(page.locator('#view-channels .channel-main [data-channel-index].focused')).toHaveCount(1);
  await expect(page.locator('#view-channels .channel-edit-btn.focused')).toHaveCount(0);
});
