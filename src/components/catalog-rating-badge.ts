import type { SeriesItem, VodItem } from '../types';
import { imdbRating } from '../services/catalog-ratings';
import { ratingScore } from '../utils/catalog-sort';
import { html, type Safe } from '../utils/dom';

export function catalogRatingBadge(item: VodItem | SeriesItem, provider = item.rating): Safe | '' {
  const imdb = imdbRating(item);
  const score = imdb || ratingScore(provider) || ratingScore(item.rating);
  if (!score) return '';
  return html`<span class="catalog-rating-badge">
    <svg viewBox="0 0 24 24" aria-hidden="true"><path d="M12 2l3.1 6.3 6.9 1-5 4.9 1.2 6.8-6.2-3.2L5.8 21 7 14.2 2 9.3l6.9-1z"></path></svg>
    <span>${imdb ? 'IMDb ' + score : score}</span>
  </span>`;
}
