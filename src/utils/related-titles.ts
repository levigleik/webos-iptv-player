import type { VodItem } from '../types';
import { repairGenres } from './lost-accents';
import { movieVersionName } from './movie-versions';
import { splitLetterNumberTokens } from './unicode-text';

// "More like this" for a movie, from the account's whole catalog. Picks from
// an online recommender (TMDB) come first, matched to the titles the account
// actually carries; the rest is scored from what the catalog list knows: the
// franchise (shared title stem), category, genre, year, and rating. Every
// copy of one movie counts once, and the movie on screen never appears.

export interface RelatedPick {
  title: string;
  originalTitle: string;
  year: number;
  tmdbId?: string;
}

export interface RelatedTarget {
  name: string;
  categoryId: string;
  genre?: string;
  year?: number;
  tmdbId?: string;
}

const BRACKETS = /\[[^\]]*\]|\([^)]*\)/g;
const TRAILING_TAGS = /\s+(?:4k|uhd|fhd|hd|sd|hdr|dv|hybrid|dub|dublado|leg|legendado|dual|cam|ts|3d|60fps)$/i;
const LEADING_ARTICLE = /^(?:o|a|os|as|um|uma|the|el|la|los|las|le|les|der|die|das)\s+/;
const CONJUNCTION = /\s+(?:&|and|e|y|et|und)\s+/g;
const PART_WORD = /\b(?:parte|part)\s+(i|um|one|dois|two|tres|three|\d+)\b/g;
const ROMAN_MID = /\b(ii|iii|iv|vii|viii|ix)\b/g;
const ROMAN_END = /\s+(v|vi|x)$/;
const SUBTITLE_SPLIT = /\s*:\s+|\s+[-–—]\s+/;
const SEQUEL = /\s+(?:\d{1,2}|i{1,3}|iv|v|vi{0,3}|part \d+|parte \d+)$/;
const YEAR_IN_NAME = /\((\d{4})\)/;

const PART_NUMS: Record<string, string> = {
  i: '1', um: '1', one: '1', dois: '2', two: '2', tres: '3', three: '3',
};
const ROMAN_NUMS: Record<string, string> = {
  ii: '2', iii: '3', iv: '4', v: '5', vi: '6', vii: '7', viii: '8', ix: '9', x: '10',
};

const FRANCHISE_SCORE = 100;
const CATEGORY_SCORE = 30;
const GENRE_SCORE = 15;
const MIN_LOCAL_SCORE = CATEGORY_SCORE;

/** Strips version tags, bracketed qualifiers, and trailing release tags. */
export function cleanMovieTitle(name: string): string {
  let title = movieVersionName(name).title.replace(BRACKETS, ' ').replace(/\s+/g, ' ').trim();
  let match = TRAILING_TAGS.exec(title);
  while (match && match.index > 0) {
    title = title.slice(0, match.index).trim();
    match = TRAILING_TAGS.exec(title);
  }
  return title || name.trim();
}

/** Extracts a 4-digit year from parenthesized title text like "Title (2021)". */
export function extractTitleYear(name: string): number {
  const match = YEAR_IN_NAME.exec(name);
  return match ? Number(match[1]) : 0;
}

// Accents, punctuation, conjunctions, and numerals differ between a provider and TMDB.
function fold(text: string): string {
  const plain = typeof text.normalize === 'function'
    ? text.normalize('NFD').replace(/[\u0300-\u036f]/g, '')
    : text;
  const withConj = plain
    .toLowerCase()
    .replace(CONJUNCTION, ' and ')
    .replace(/&/g, ' and ');
  return splitLetterNumberTokens(withConj)
    .join(' ')
    .replace(ROMAN_MID, (m) => ROMAN_NUMS[m] ?? m)
    .replace(ROMAN_END, (_whole, m: string) => ` ${ROMAN_NUMS[m] ?? m}`)
    .replace(PART_WORD, (_whole, num: string) => `part ${PART_NUMS[num] ?? num}`);
}

function stripLeadingArticle(key: string): string {
  const stripped = key.replace(LEADING_ARTICLE, '');
  return stripped !== key && stripped.length >= 4 ? stripped : '';
}

/** One key per movie, shared by all its copies ("Title 4K [L]" and "Title"). */
export function relatedTitleKey(name: string): string {
  return fold(cleanMovieTitle(name));
}

// "Title 2", "Title: Part Two", "Title - Subtitle" share the stem "title".
function franchiseKey(name: string): string {
  const title = cleanMovieTitle(name);
  const head = title.split(SUBTITLE_SPLIT)[0];
  return fold(head).replace(SEQUEL, '');
}

function genres(genre: string | undefined): string[] {
  return repairGenres(genre ?? '').split(/[,/|&]/).map(fold).filter(Boolean);
}

function yearOf(item: { name: string; year?: number }): number {
  return item.year || extractTitleYear(item.name);
}

// Prefer the plain main copy over a subtitled or heavily tagged duplicate.
function copyPenalty(name: string): number {
  const tags = movieVersionName(name).tags;
  return (tags.indexOf('subtitled') >= 0 ? 10 : 0) + tags.length;
}

interface CatalogFilm {
  id: string;
  key: string;
  canonicalKey: string;
  year: number;
  tmdbId: string;
  item: VodItem;
  penalty: number;
}

function addToBucket(map: Map<string, CatalogFilm[]>, key: string, film: CatalogFilm): void {
  if (!key) return;
  const list = map.get(key);
  if (list) list.push(film);
  else map.set(key, [film]);
}

function bestByYear(
  candidates: CatalogFilm[] | undefined,
  pickYear: number,
  maxGap: number,
  pickTmdbId = '',
  requireItemYear = false,
): CatalogFilm | null {
  if (!candidates || !candidates.length) return null;
  let best: CatalogFilm | null = null;
  let bestRank = Infinity;
  for (const film of candidates) {
    if (pickTmdbId && film.tmdbId && film.tmdbId !== pickTmdbId) continue;
    let rank: number;
    if (pickYear > 0) {
      if (film.year > 0) {
        const gap = Math.abs(pickYear - film.year);
        if (gap > maxGap) continue;
        rank = gap;
      } else {
        if (requireItemYear) continue;
        rank = maxGap + 1;
      }
    } else {
      if (requireItemYear) continue;
      rank = 0;
    }
    if (rank < bestRank || (rank === bestRank && best !== null && film.penalty < best.penalty)) {
      bestRank = rank;
      best = film;
    }
  }
  return best;
}

function subtitleParts(raw: string): string[] {
  const cleaned = cleanMovieTitle(raw);
  const split = SUBTITLE_SPLIT.exec(cleaned);
  if (!split) return [];
  const head = fold(cleaned.slice(0, split.index));
  const tail = fold(cleaned.slice(split.index + split[0].length));
  const parts: string[] = [];
  if (head.length >= 4) parts.push(head);
  if (tail.length >= 5 && tail !== head) parts.push(tail);
  return parts;
}

function localScore(target: RelatedTarget, targetStem: string, targetGenres: string[], item: VodItem): number {
  let score = 0;
  const stem = franchiseKey(item.name);
  if (stem && stem.length > 2 && stem === targetStem) score += FRANCHISE_SCORE;
  if (item.categoryId && item.categoryId === target.categoryId) score += CATEGORY_SCORE;
  const shared = genres(item.genre).filter(g => targetGenres.indexOf(g) >= 0).length;
  score += Math.min(shared, 2) * GENRE_SCORE;
  if (score < MIN_LOCAL_SCORE) return 0;
  const targetYear = yearOf(target);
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
  const targetCanonical = stripLeadingArticle(targetKey) || targetKey;
  const targetYear = yearOf(target);
  const targetTmdbId = (target.tmdbId ?? '').trim();

  // Group copies of the same title first; distinct years stay distinct films
  // (remakes like 1984 vs 2021), while copies sharing one year collapse to one.
  const rawByKey = new Map<string, VodItem[]>();
  for (const item of catalog) {
    const name = String(item.name ?? '');
    const key = relatedTitleKey(name);
    if (!key && !item.tmdbId) continue;
    const itemYear = yearOf(item);
    if (targetTmdbId && item.tmdbId === targetTmdbId) continue;
    const canonical = stripLeadingArticle(key) || key;
    if (canonical && canonical === targetCanonical
      && (!targetYear || !itemYear || Math.abs(targetYear - itemYear) <= 2)) {
      continue;
    }
    const groupKey = key || `tmdb:${item.tmdbId}`;
    const list = rawByKey.get(groupKey);
    if (list) list.push(item);
    else rawByKey.set(groupKey, [item]);
  }

  const films: CatalogFilm[] = [];
  const byTmdbId = new Map<string, CatalogFilm>();
  const byKey = new Map<string, CatalogFilm[]>();
  const byBareKey = new Map<string, CatalogFilm[]>();

  rawByKey.forEach((items, groupKey) => {
    const key = groupKey.indexOf('tmdb:') === 0 ? '' : groupKey;
    const distinctYears = new Set<number>();
    for (const item of items) {
      const y = yearOf(item);
      if (y > 0) distinctYears.add(y);
    }
    const singleYear = distinctYears.size === 1 ? Array.from(distinctYears)[0] : 0;
    const byYearGroup = new Map<number, CatalogFilm>();
    const canonicalKey = key ? (stripLeadingArticle(key) || key) : groupKey;

    for (const item of items) {
      const y = distinctYears.size > 1 ? yearOf(item) : singleYear;
      const penalty = copyPenalty(String(item.name ?? ''));
      const existing = byYearGroup.get(y);
      if (!existing) {
        byYearGroup.set(y, {
          id: `${groupKey}|${y}`,
          key,
          canonicalKey,
          year: y,
          tmdbId: item.tmdbId ?? '',
          item,
          penalty,
        });
      } else {
        if (!existing.tmdbId && item.tmdbId) existing.tmdbId = item.tmdbId;
        if (penalty < existing.penalty) {
          existing.item = item;
          existing.penalty = penalty;
        }
      }
    }

    byYearGroup.forEach((film) => {
      films.push(film);
      if (film.tmdbId) {
        const prev = byTmdbId.get(film.tmdbId);
        if (!prev || film.penalty < prev.penalty) byTmdbId.set(film.tmdbId, film);
      }
      if (film.key) {
        addToBucket(byKey, film.key, film);
        addToBucket(byBareKey, film.canonicalKey, film);
      }
    });
  });

  const result: VodItem[] = [];
  const taken = new Set<string>();
  const takenTmdb = new Set<string>();
  const takenByCanonical = new Map<string, number[]>();

  const isTaken = (film: CatalogFilm): boolean => {
    if (taken.has(film.id)) return true;
    if (film.tmdbId && takenTmdb.has(film.tmdbId)) return true;
    const years = takenByCanonical.get(film.canonicalKey);
    if (!years) return false;
    for (const y of years) {
      if (!y || !film.year || Math.abs(y - film.year) <= 2) return true;
    }
    return false;
  };

  const take = (film: CatalogFilm): void => {
    if (result.length >= limit || isTaken(film)) return;
    taken.add(film.id);
    if (film.tmdbId) takenTmdb.add(film.tmdbId);
    const years = takenByCanonical.get(film.canonicalKey);
    if (years) years.push(film.year);
    else takenByCanonical.set(film.canonicalKey, [film.year]);
    result.push(film.item);
  };

  const matchPick = (pick: RelatedPick): CatalogFilm | null => {
    const pickTmdbId = (pick.tmdbId ?? '').trim();
    if (pickTmdbId) {
      const exactId = byTmdbId.get(pickTmdbId);
      if (exactId) return exactId;
    }
    const titleKey = relatedTitleKey(pick.title);
    const origKey = relatedTitleKey(pick.originalTitle);
    const keys = origKey && origKey !== titleKey ? [titleKey, origKey] : [titleKey];

    for (const key of keys) {
      if (!key) continue;
      const hit = bestByYear(byKey.get(key), pick.year, 2, pickTmdbId);
      if (hit) return hit;
    }
    for (const key of keys) {
      if (!key) continue;
      const bare = stripLeadingArticle(key) || key;
      const hit = bestByYear(byBareKey.get(bare), pick.year, 2, pickTmdbId);
      if (hit) return hit;
    }
    // Localized TMDB titles often append the original title ("Título: Original")
    // or prepend a series label ("A Série X: Y"); match a part only on exact year.
    if (pick.year > 0) {
      const raws = pick.originalTitle && pick.originalTitle !== pick.title
        ? [pick.title, pick.originalTitle] : [pick.title];
      for (const raw of raws) {
        for (const part of subtitleParts(raw)) {
          const hit = bestByYear(byKey.get(part), pick.year, 0, pickTmdbId, true)
            ?? bestByYear(byBareKey.get(stripLeadingArticle(part) || part), pick.year, 0, pickTmdbId, true);
          if (hit) return hit;
        }
      }
    }
    return null;
  };

  for (const pick of picks) {
    if (result.length >= limit) break;
    const hit = matchPick(pick);
    if (hit) take(hit);
  }

  if (result.length < limit) {
    const targetStem = franchiseKey(target.name);
    const targetGenres = genres(target.genre);
    const scored: Array<{ film: CatalogFilm; score: number }> = [];
    for (const film of films) {
      if (isTaken(film)) continue;
      const score = localScore(target, targetStem, targetGenres, film.item);
      if (score > 0) scored.push({ film, score });
    }
    scored.sort((a, b) => b.score - a.score);
    for (const entry of scored) {
      if (result.length >= limit) break;
      take(entry.film);
    }
  }

  return result;
}
