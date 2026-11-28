import type { VodItem } from '../types';

// Providers list one movie once per copy, telling copies apart by tags in the
// name: "Title", "Title [L]", "Title 4K", "Title 4K [HDR]". Only the tags
// below are read; any other bracket ("[REC]", "[Cinema]") stays in the title.

export type VersionTag = 'subtitled' | '4k' | 'hdr' | 'dv' | 'hybrid';

const BRACKET_TAGS: Record<string, VersionTag | null> = {
  l: 'subtitled',
  '4k': '4k',
  hdr: 'hdr',
  hdrr: 'hdr',
  dv: 'dv',
  hybrid: 'hybrid',
  hybird: 'hybrid',
  // SDR names the plain copy, which the absence of a dynamic-range tag already says.
  sdr: null,
};

const BRACKET = /\s*\[([^\]]*)\]/g;
const TRAILING_4K = /\s+4K\s*$/i;

export interface MovieVersionName {
  title: string;
  tags: VersionTag[];
}

export function movieVersionName(name: string): MovieVersionName {
  const tags: VersionTag[] = [];
  const add = (tag: VersionTag | null): void => {
    if (tag && tags.indexOf(tag) < 0) tags.push(tag);
  };
  let title = name.replace(BRACKET, (whole, inner: string) => {
    const key = inner.trim().toLowerCase();
    if (!Object.prototype.hasOwnProperty.call(BRACKET_TAGS, key)) return whole;
    add(BRACKET_TAGS[key]);
    return '';
  });
  let trailing = TRAILING_4K.exec(title);
  while (trailing) {
    add('4k');
    title = title.slice(0, trailing.index);
    trailing = TRAILING_4K.exec(title);
  }
  title = title.replace(/\s+/g, ' ').trim();
  // A name that is all tags ("[L]") is a title of its own.
  return title ? { title, tags } : { title: name.trim(), tags: [] };
}

export interface VersionLabel {
  /** "4K", "4K HDR", "4K Dolby Vision", "4K Hybrid"; empty without one. */
  video: string;
  subtitled: boolean;
}

// Dolby Vision copies carry an HDR10 layer too, so DV names the copy alone.
export function versionLabel(tags: readonly VersionTag[]): VersionLabel {
  const has = (tag: VersionTag): boolean => tags.indexOf(tag) >= 0;
  const range = has('hybrid') ? 'Hybrid' : has('dv') ? 'Dolby Vision' : has('hdr') ? 'HDR' : '';
  return {
    video: [has('4k') ? '4K' : '', range].filter(Boolean).join(' '),
    subtitled: has('subtitled'),
  };
}

function rank(label: VersionLabel): number {
  const video = ['', 'HDR', 'Dolby Vision', 'Hybrid', '4K', '4K HDR', '4K Dolby Vision', '4K Hybrid']
    .indexOf(label.video);
  return (video < 0 ? 8 : video) * 2 + (label.subtitled ? 1 : 0);
}

function labelKey(label: VersionLabel): string {
  return `${label.video}|${label.subtitled ? 'subtitled' : ''}`;
}

export interface MovieVersion {
  item: VodItem;
  label: VersionLabel;
}

function newer(a: VodItem, b: VodItem): boolean {
  const added = (a.addedAt ?? 0) - (b.addedAt ?? 0);
  if (added) return added > 0;
  return (Number(a.streamId) || 0) > (Number(b.streamId) || 0);
}

/**
 * The copies of `target` among `candidates`: the same title once the version
 * tags are gone, and the same year when the catalog says it. One copy per
 * label, the newest unless it is `target`'s own, in a fixed order. Empty
 * when `target` has no other version.
 */
export function movieVersions(target: VodItem, candidates: readonly VodItem[]): MovieVersion[] {
  const title = movieVersionName(target.name).title;
  const same: Array<{ item: VodItem; tags: VersionTag[] }> = [];
  let self: VodItem = target;
  for (const item of candidates) {
    const parsed = movieVersionName(item.name);
    if (parsed.title !== title) continue;
    same.push({ item, tags: parsed.tags });
    if (item.streamId === target.streamId) self = { ...item, ...target, year: target.year ?? item.year };
  }
  if (!same.some(entry => entry.item.streamId === target.streamId)) {
    same.push({ item: target, tags: movieVersionName(target.name).tags });
  }
  const years = new Set<number>();
  for (const entry of same) if (entry.item.year) years.add(entry.item.year);
  // A copy without a year joins only when the title names a single film.
  const sameFilm = (item: VodItem): boolean => {
    if (item.streamId === target.streamId) return true;
    if (!self.year) return !item.year || years.size <= 1;
    return item.year ? item.year === self.year : years.size <= 1;
  };
  const byLabel = new Map<string, MovieVersion>();
  for (const entry of same) {
    if (!sameFilm(entry.item)) continue;
    const label = versionLabel(entry.tags);
    const key = labelKey(label);
    const kept = byLabel.get(key);
    const item = entry.item.streamId === target.streamId ? self : entry.item;
    if (!kept || item === self || (kept.item !== self && newer(item, kept.item))) {
      byLabel.set(key, { item, label });
    }
  }
  if (byLabel.size < 2) return [];
  const versions: MovieVersion[] = [];
  byLabel.forEach(version => versions.push(version));
  return versions.sort((a, b) => rank(a.label) - rank(b.label));
}

/** Whether `name` could be a copy of `title`: a cheap test before parsing it. */
export function mayBeVersionOf(name: string, title: string): boolean {
  return name.indexOf(title.slice(0, 12)) >= 0;
}

/**
 * The other copies to offer instead of `current`, best first: the same
 * subtitled choice, then the same 4K picture, then the higher quality.
 */
export function alternativeVersions(current: MovieVersion, versions: readonly MovieVersion[]): MovieVersion[] {
  const is4k = (label: VersionLabel): boolean => label.video.indexOf('4K') === 0;
  const closeness = (label: VersionLabel): number =>
    (label.subtitled === current.label.subtitled ? 2 : 0) + (is4k(label) === is4k(current.label) ? 1 : 0);
  return versions
    .filter(version => version.item.streamId !== current.item.streamId)
    .sort((a, b) => closeness(b.label) - closeness(a.label) || rank(b.label) - rank(a.label));
}

export interface CollapsedMovies {
  items: VodItem[];
  /** Every collapsed copy's stream id, by the stream id of each of them. */
  copies: Map<string, string[]>;
}

const NO_TAGS: VersionTag[] = [];
const UNEVEN_SPACE = /\s{2}|[^\S ]|^ | $/;

const collapsedLists = new WeakMap<readonly VodItem[], CollapsedMovies>();

interface CopyName {
  name: string;
  title: string;
  label: string;
  rank: number;
}

const PLAIN_LABEL = versionLabel(NO_TAGS);
const PLAIN_KEY = labelKey(PLAIN_LABEL);
const PLAIN_RANK = rank(PLAIN_LABEL);

// Lists and results hand the same catalog items around, so a tagged name is read once.
const copyNames = new WeakMap<VodItem, CopyName>();

function copyName(item: VodItem): CopyName {
  const name = item.name;
  if (name.indexOf('[') < 0 && !TRAILING_4K.test(name)) {
    const title = UNEVEN_SPACE.test(name) ? name.replace(/\s+/g, ' ').trim() : name;
    return { name, title: title || name.trim(), label: PLAIN_KEY, rank: PLAIN_RANK };
  }
  const known = copyNames.get(item);
  if (known && known.name === name) return known;
  const parsed = movieVersionName(name);
  const label = versionLabel(parsed.tags);
  const read = { name, title: parsed.title, label: labelKey(label), rank: rank(label) };
  copyNames.set(item, read);
  return read;
}

/**
 * One entry per film for a list or results: its copies collapse into the
 * preferred one (no tag, then [L], then the other pictures), named by the
 * bare title, at the place of the first copy in `items`. Only what the
 * detail's Versions row offers collapses: one copy per label, the newest,
 * and a copy without a year never joins one with a year. A list is
 * collapsed once; the result is shared, so callers must not change it.
 */
export function collapseMovieVersions(items: readonly VodItem[]): CollapsedMovies {
  const cached = collapsedLists.get(items);
  if (cached) return cached;
  const count = items.length;
  const titles: string[] = new Array(count);
  const labels: string[] = new Array(count);
  const ranks: number[] = new Array(count);
  // A film's first copy is held as its index; an array starts at its second.
  const groups = new Map<string, number | number[]>();
  for (let i = 0; i < count; i++) {
    const read = copyName(items[i]);
    titles[i] = read.title;
    labels[i] = read.label;
    ranks[i] = read.rank;
    const year = items[i].year;
    const key = year ? `${read.title}|${String(year)}` : read.title;
    const group = groups.get(key);
    if (group === undefined) groups.set(key, i);
    else if (typeof group === 'number') groups.set(key, [group, i]);
    else group.push(i);
  }
  const repOf = new Int32Array(count).fill(-1);
  const copies = new Map<string, string[]>();
  groups.forEach((members) => {
    if (typeof members === 'number') return;
    const byLabel = new Map<string, number>();
    for (const index of members) {
      const kept = byLabel.get(labels[index]);
      if (kept === undefined || newer(items[index], items[kept])) byLabel.set(labels[index], index);
    }
    if (byLabel.size < 2) return;
    const joined: number[] = [];
    let best = -1;
    byLabel.forEach((index) => {
      joined.push(index);
      if (best < 0 || ranks[index] < ranks[best]) best = index;
    });
    joined.sort((a, b) => a - b);
    const ids = joined.map(index => items[index].streamId);
    for (const index of joined) {
      repOf[index] = best;
      copies.set(items[index].streamId, ids);
    }
  });
  const collapsed: VodItem[] = [];
  const shown = new Set<number>();
  for (let i = 0; i < count; i++) {
    const rep = repOf[i];
    if (rep < 0) {
      collapsed.push(items[i]);
    } else if (!shown.has(rep)) {
      shown.add(rep);
      const item = items[rep];
      collapsed.push(item.name === titles[rep] ? item : { ...item, name: titles[rep] });
    }
  }
  const result = { items: collapsed, copies };
  collapsedLists.set(items, result);
  return result;
}

/** The most recent entry of each film, as `entries` come newest first. */
export function latestMovieVersions<T extends { name: string }>(entries: readonly T[]): T[] {
  const seen = new Set<string>();
  return entries.filter((entry) => {
    const title = movieVersionName(entry.name).title;
    if (seen.has(title)) return false;
    seen.add(title);
    return true;
  });
}
