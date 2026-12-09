import { enterTab, expect, liveLoaded, test } from './helpers';
import { seedXtream } from './fixtures/xtream';

test('shows the catalog rating, requests IMDb on open and remembers it after reload', async ({ page }) => {
  await seedXtream(page);
  await page.addInitScript(() => localStorage.setItem('iptv_omdb_api_key', JSON.stringify('key')));
  await page.route('**/player_api.php*', async route => {
    const action = new URL(route.request().url()).searchParams.get('action');
    if (action === 'get_vod_streams') {
      await route.fulfill({ json: [{ stream_id: 10, name: 'Movie One', rating: '7.3',
        category_id: '1', container_extension: 'mp4' }] });
    } else if (action === 'get_vod_info') {
      await route.fulfill({ json: { info: { plot: 'A plot.', imdb_id: 'tt0001234' } } });
    } else {
      await route.fallback();
    }
  });
  let requests = 0;
  await page.route(url => url.searchParams.get('apikey') === 'key', route => {
    requests++;
    return route.fulfill({ json: {
      Response: 'True', Type: 'movie', imdbID: 'tt0001234', imdbRating: '6.6',
    } });
  });
  await page.goto('/');
  await liveLoaded(page);
  await enterTab(page, 'movies');
  const card = page.locator('#view-movies [data-rail-key="cat:1"] [data-item-id="10"]');
  await expect(card.locator('.catalog-rating-badge')).toHaveText('7.3');
  expect(requests).toBe(0);

  await card.click();
  await expect(page.locator('#view-movies .detail-meta .catalog-rating-badge')).toHaveText('IMDb 6.6');
  expect(requests).toBe(1);

  await page.reload();
  await liveLoaded(page);
  await enterTab(page, 'movies');
  await expect(card.locator('.catalog-rating-badge')).toHaveText('IMDb 6.6');
  await card.click();
  await expect(page.locator('#view-movies .detail-meta .catalog-rating-badge')).toHaveText('IMDb 6.6');
  expect(requests).toBe(1);
});
