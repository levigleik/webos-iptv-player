import type { AudioOption, AudioPref } from '../types';
import { t } from '../i18n';
import { languageKey } from './subtitle-tracks';

// The hls.js audio-track fields we read, structural to avoid an hls.js type dep.
export interface HlsAudioTrackLike {
  name?: string;
  lang?: string;
  default?: boolean;
}

/** Display label for a rendition: its name, then language, then a positional fallback. */
export function audioLabel(opt: AudioOption): string {
  return opt.name || opt.lang || t('player.audioFallback', { number: opt.index + 1 });
}

/** Normalize hls.js renditions. `currentIdx` is hls.audioTrack (the active one). */
export function hlsAudioOptions(tracks: readonly HlsAudioTrackLike[], currentIdx: number): AudioOption[] {
  return tracks.map((t, index) => ({
    index,
    name: t.name || '',
    lang: t.lang || '',
    isDefault: !!t.default, // hls.js parses the manifest DEFAULT flag
    active: index === currentIdx,
  }));
}

/** Normalize the native HTMLMediaElement.audioTracks list. */
export function nativeAudioOptions(list: AudioTrackList): AudioOption[] {
  return Array.from({ length: list.length }, (_, i) => {
    const t = list[i];
    const lang = t.language && t.language !== 'und' ? t.language : '';
    // The native API exposes no manifest DEFAULT; the UA's pick stands in.
    return { index: i, name: t.label || '', lang, isDefault: t.enabled, active: t.enabled };
  });
}

/** Pick a track index for `options`, preferring `pref` (name then language), else the default. */
export function chooseAudioIndex(options: AudioOption[], pref: AudioPref | null): number {
  if (!options.length) return -1;
  if (pref) {
    const byName = pref.name && options.find(o => o.name.toLowerCase() === pref.name.toLowerCase());
    if (byName) return byName.index;
    const byLang = pref.lang && (options.find(o => o.lang.toLowerCase() === pref.lang.toLowerCase())
      ?? options.find(o => sameLanguageCode(o.lang, pref.lang)));
    if (byLang) return byLang.index;
  }
  return (options.find(o => o.isDefault) ?? options[0]).index;
}

/** Whether `pref` actually matched `opt` (vs. falling back to the stream default). */
export function isPrefMatch(opt: AudioOption | undefined, pref: AudioPref | null): boolean {
  return !!pref && !!opt
    && ((!!pref.name && opt.name.toLowerCase() === pref.name.toLowerCase())
      || (!!pref.lang && (opt.lang.toLowerCase() === pref.lang.toLowerCase()
        || sameLanguageCode(opt.lang, pref.lang))));
}

// A track may report an ISO 639-2 code (ger/deu) where the stream says de; a
// regional code still needs an exact match.
function sameLanguageCode(a: string, b: string): boolean {
  if (/[-_]/.test(a) || /[-_]/.test(b)) return false;
  const key = languageKey(a);
  return !!key && key === languageKey(b);
}
