import { movieVersionName } from '../../utils/movie-versions';

// Provider names carry copy tags ("Title 4K [DV][HDR]", "Title (2019) [L]",
// "|BR| Title 1080p Dublado") that subtitle sites don't know, so the search
// runs on the bare title. An episode searches by its series name; its season
// and episode travel as their own fields.

const EPISODE_LABEL = /^(.*?) — S\d+E\d+(?: — |$)/;
const COUNTRY_PREFIX = /^\s*\|[^|]{1,6}\|\s*/;
const BRACKETS = /\s*\[[^\]]*\]/g;
const QUALITY = new RegExp('\\s*\\b(?:4K|UHD|FHD|HD|SD|2160p|1080p|720p|480p|HDR10\\+?|HDR|DV|HEVC|'
  + 'H\\.?26[45]|x26[45]|REMUX|BluRay|WEB-?DL|WEBRip|Dual(?: Audio)?|Dublado|Legendado|Nacional)\\b', 'gi');
const TRAILING_YEAR = /\s*\((\d{4})\)\s*$/;
const EMPTY_PARENS = /\s*\(\s*\)/g;

export interface SubtitleSearchTitle {
  title: string;
  /** A year the name carried in parentheses, or 0. */
  year: number;
}

export function subtitleSearchTitle(name: string, kind: 'vod' | 'episode'): SubtitleSearchTitle {
  const series = kind === 'episode' ? EPISODE_LABEL.exec(name) : null;
  let title = movieVersionName(series ? series[1] : name).title
    .replace(COUNTRY_PREFIX, '')
    .replace(BRACKETS, '')
    .replace(QUALITY, '')
    .replace(EMPTY_PARENS, '');
  let year = 0;
  const yearMatch = TRAILING_YEAR.exec(title);
  if (yearMatch) {
    year = Number(yearMatch[1]);
    title = title.slice(0, yearMatch.index);
  }
  title = title.replace(/\s*[-–—:|]\s*$/, '').replace(/\s+/g, ' ').trim();
  // A name made only of tags is a title of its own.
  return { title: title || name.trim(), year };
}
