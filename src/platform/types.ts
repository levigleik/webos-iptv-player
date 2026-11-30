export interface PlatformCapabilities {
  /** Luna `com.webos.media` (UMS) is available. */
  nativeMediaService: boolean;
  /** The bundled Node.js service (LAN setup, uploads, proxy, aspect, mp4 check). */
  bundledService: boolean;
  /** Native `<video>` HLS/DASH with element audioTracks/textTracks. */
  nativeStreaming: boolean;
  /** Samsung AVPlay is available. */
  avplay: boolean;
  /** The TV sets the per-app aspect ratio instead of CSS. */
  systemAspectRatio: boolean;
  /** A Magic Remote style pointer can appear. */
  pointerRemote: boolean;
}

export interface PlatformKeys {
  /** Register the keys the app uses with the OS, where it requires that. */
  register(): void;
  isBack(e: KeyboardEvent): boolean;
  isCursorShow(e: KeyboardEvent): boolean;
  isCursorHide(e: KeyboardEvent): boolean;
}

// Each Phase 1 task adds its facet here (lifecycle, reminders, system).
export interface Platform {
  id: 'webos' | 'tizen';
  capabilities: PlatformCapabilities;
  keys: PlatformKeys;
}
