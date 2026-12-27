declare const __APP_ID__: string;
declare const __APP_VERSION__: string;
declare const __SUBDL_API_KEY__: string;
declare const __ASSRT_API_KEY__: string;
declare const __OPENSUBTITLES_API_KEY__: string;
declare const __OPENSUBTITLES_USERNAME__: string;
declare const __OPENSUBTITLES_PASSWORD__: string;
declare const __TAURI_XTREAM_SEED__: { url: string; username: string; password: string } | null;
declare const __TAURI_METADATA_KEYS__: { omdb: string; tmdb: string } | null;
declare const __TAURI_ENV_BUILD_ID__: string;
declare const __SERVICE_ID__: string;
declare const __ENABLE_PSEUDO_LOCALE__: boolean;
declare const __PLATFORM__: 'webos' | 'tizen' | 'tauri';

// TypeScript's DOM lib dropped the multi-track interfaces (they're disabled by
// default in most browsers), but LG's webOS WebView populates them from the
// native media pipeline — so declare the subset we use. See
// docs/audio-track-selection.md.
interface AudioTrack {
  enabled: boolean;
  readonly id: string;
  readonly kind: string;
  readonly label: string;
  readonly language: string;
}

interface AudioTrackList extends EventTarget {
  readonly length: number;
  getTrackById(id: string): AudioTrack | null;
  [index: number]: AudioTrack;
}

interface HTMLMediaElement {
  readonly audioTracks?: AudioTrackList;
}
