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

export interface PlatformLifecycle {
  /** Launch data at cold start. */
  coldLaunchParams(): unknown;
  /** Launch data delivered while the app is already running. */
  onRelaunch(cb: (params: unknown) => void): void;
  exit(): void;
}

export type ServiceEvent = 'setup-changed' | 'uploads-changed';

/** The bundled LAN service. Every method is inert without the capability. */
export interface PlatformService {
  /** Starts it and resolves true once it answers (false after 3s). */
  start(onLateStart: () => void): Promise<boolean>;
  /** Cancels the event subscription, stops the service, forgets its port. */
  stop(): void;
  /** Resolves true once the service answered, with the dev-mode flag. */
  queryDevMode(onAnswer: (devMode: boolean, late: boolean) => void): Promise<boolean>;
  subscribeEvents(onEvent: (event: ServiceEvent) => void): void;
  readonly starting: boolean;
}

// Each Phase 1 task adds its facet here (reminders, system).
export interface Platform {
  id: 'webos' | 'tizen';
  capabilities: PlatformCapabilities;
  keys: PlatformKeys;
  lifecycle: PlatformLifecycle;
  service: PlatformService;
}
