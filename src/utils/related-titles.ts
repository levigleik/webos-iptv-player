import type { VodItem } from '../types';
import { movieVersionName } from './movie-versions';

// "More like this" for a movie, from the account's whole catalog. Picks from
// an online recommender (TMDB) come first, matched to the titles the account
// actually carries; the rest is scored from what the catalog list knows: the
// franchise (shared title stem), category, genre, year, and rating. Every
// copy of one movie counts once, and the movie on screen never appears.

export interface RelatedPick {
  title: string;
  originalTitle: string;
  year: number;
}

export interface RelatedTarget {
  name: string;
  categoryId: string;
  genre?: string;
  year?: number;
}

const BRACKETS = /\[[^\]]*\]|\([^)]*\)/g;
const SEQUEL = /\s+(?:\d{1,2}|i{1,3}|iv|v|vi{0,3}|part \d+|parte \d+)$/;
const YEAR_IN_NAME = /\((\d{4})\)/;

const FRANCHISE_SCORE = 100;
const CATEGORY_SCORE = 30;
const GENRE_SCORE = 15;
const MIN_LOCAL_SCORE = CATEGORY_SCORE;

// Accents and punctuation differ between a provider's name and TMDB's.
function fold(text: string): string {
  const plain = typeof text.normalize === 'function'
    ? text.normalize('NFD').replace(/[̀-ͯ]/g, '')
    : text;
  return plain.toLowerCase().replace(/&/g, ' and ').replace(/[^a-z0-9À-￿]+/g, ' ').trim();
}

/** One key per movie, shared by all its copies ("Title 4K [L]" and "Title"). */
export function relatedTitleKey(name: string): string {
  return fold(movieVersionName(name).title.replace(BRACKETS, ' '));
}

// "Title 2", "Title: Part Two", "Title - Subtitle" share the stem "title".
function franchiseKey(name: string): string {
  const title = movieVersionName(name).title.replace(BRACKETS, ' ');
  const head = title.split(/\s*:\s+|\s+[-–—]\s+/)[0];
  return fold(head).replace(SEQUEL, '');
}

function genres(genre: string | undefined): string[] {
  return (genre ?? '').split(/[,/|&]/).map(fold).filter(Boolean);
}

function yearOf(item: { name: string; year?: number }): number {
  if (item.year) return item.year;
  const match = YEAR_IN_NAME.exec(item.name);
  return match ? Number(match[1]) : 0;
}

function localScore(target: RelatedTarget, targetStem: string, targetGenres: string[], item: VodItem): number {
  let score = 0;
  const stem = franchiseKey(item.name);
  if (stem && stem.length > 2 && stem === targetStem) score += FRANCHISE_SCORE;
  if (item.categoryId && item.categoryId === target.categoryId) score += CATEGORY_SCORE;
  const shared = genres(item.genre).filter(g => targetGenres.indexOf(g) >= 0).length;
  score += Math.min(shared, 2) * GENRE_SCORE;
  if (score < MIN_LOCAL_SCORE) return 0;
  const targetYear = target.year ?? 0;
  const year = yearOf(item);
  if (targetYear && year) {
    const gap = Math.abs(targetYear - year);
    if (gap <= 2) score += 10;
    else if (gap <= 5) score += 5;
  }
  const rating = parseFloat(item.rating);
  if (rating > 0) score += Math.min(rating, 10) / 2;
  return score;
}

export function relatedMovies(
  target: RelatedTarget,
  catalog: readonly VodItem[],
  picks: readonly RelatedPick[],
  limit: number,
): VodItem[] {
  const targetKey = relatedTitleKey(target.name);
  // The first copy of each other movie stands for all of them.
  const byKey = new Map<string, VodItem>();
  for (const item of catalog) {
    const key = relatedTitleKey(String(item.name ?? ''));
    if (!key || key === targetKey || byKey.has(key)) continue;
    byKey.set(key, item);
  }

  const result: VodItem[] = [];
  const taken = new Set<string>();
  const take = (key: string, item: VodItem): void => {
    if (taken.has(key) || result.length >= limit) return;
    taken.add(key);
    result.push(item);
  };

  for (const pick of picks) {
    for (const key of [relatedTitleKey(pick.title), relatedTitleKey(pick.originalTitle)]) {
      const item = key ? byKey.get(key) : undefined;
      if (!item) continue;
      const year = yearOf(item);
      if (pick.year && year && Math.abs(pick.year - year) > 1) continue;
      take(key, item);
      break;
    }
  }

  if (result.length < limit) {
    const targetStem = franchiseKey(target.name);
    const targetGenres = genres(target.genre);
    const scored: Array<{ key: string; item: VodItem; score: number }> = [];
    byKey.forEach((item, key) => {
      if (taken.has(key)) return;
      const score = localScore(target, targetStem, targetGenres, item);
      if (score > 0) scored.push({ key, item, score });
    });
    scored.sort((a, b) => b.score - a.score);
    for (const entry of scored) {
      if (result.length >= limit) break;
      take(entry.key, entry.item);
    }
  }
  return result;
}
