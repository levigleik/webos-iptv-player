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
  /** The desktop host owns the native playback session. */
  desktopPlayback: boolean;
}

import type { Action, AudioOption, PlaylistEntry, SubtitleOption } from '../types';
import type { AspectRatio } from '../services/aspect-ratio';

export interface PlatformKeys {
  /** Register the keys the app uses with the OS, where it requires that. */
  register(): void;
  isBack(e: KeyboardEvent): boolean;
  /** Keys only this platform's remote has; the shared codes live in CONFIG. */
  actionFor(e: KeyboardEvent): Action | undefined;
  isCursorShow(e: KeyboardEvent): boolean;
  isCursorHide(e: KeyboardEvent): boolean;
}

export interface PlatformLifecycle {
  /** Launch data at cold start. */
  coldLaunchParams(): unknown;
  /** Launch data delivered while the app is already running. */
  onRelaunch(cb: (params: unknown) => void): void;
  onCloseRequested?(close: () => Promise<void>): Promise<void>;
  exit(): void | Promise<void>;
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

export interface ReminderSchedule {
  /** Stable per reminder; the same name cancels or replaces it. */
  name: string;
  startMs: number;
  channelKey: string;
  /** Parental lock hides the real title and channel. */
  concealed: boolean;
  /** Developer Mode: an interactive alert instead of a passive toast. */
  devMode: boolean;
  /** Already truncated, and empty when concealed. */
  title: string;
  channelName: string;
}

/** System-level reminder delivery. The in-app scan always runs on top. */
export interface PlatformReminders {
  schedule(entry: ReminderSchedule): void;
  cancel(name: string): void;
}

export interface PlatformEnvironment {
  os: string;
  osVersion: string;
}

export interface PlatformSystem {
  /** Keep the TV screen saver off while video plays. A no-op where the OS does it. */
  setScreenSaverAllowed(allowed: boolean): void;
  /** For the startup log. Never a DUID, serial number, or account. */
  describe(): PlatformEnvironment;
}


export interface DesktopDisplayRect {
  left: number;
  top: number;
  width: number;
  height: number;
}

export interface DesktopMediaOptions {
  url: string;
  headers?: Record<string, string>;
  startSeconds?: number;
  volume?: number;
  muted?: boolean;
  rate?: number;
  onAudioTracksUpdated?: () => void;
  onSubtitleTracksUpdated?: () => void;
  onError?: () => void;
}

export interface DesktopMediaSession {
  audioOptions(): AudioOption[];
  setAudioTrack(index: number): boolean;
  subtitleOptions(): SubtitleOption[];
  setSubtitleTrack(index: number): boolean;
  setSubtitleOffset(seconds: number): void;
  addSubtitleUrl(url: string): void;
  addSubtitleText(content: string, format: string): void;
  setAspectRatio(mode: AspectRatio): void;
  setDisplayRect(rect: DesktopDisplayRect | null): void;
  destroy(): void;
}

export interface PlatformDesktop {
  isAvailable(): boolean;
  initTransport(): Promise<void>;
  syncTransportOrigins(extraOrigins?: readonly string[]): Promise<void>;
  pickLocalPlaylist(): Promise<{ id: string; name: string; url: string } | null>;
  deleteRemovedLocalPlaylists(previous: readonly PlaylistEntry[], next: readonly PlaylistEntry[]): void;
  createMediaElement(videoEl: HTMLVideoElement, options: DesktopMediaOptions): DesktopMediaSession | null;
}

export interface Platform {
  id: 'webos' | 'tizen' | 'tauri';
  capabilities: PlatformCapabilities;
  keys: PlatformKeys;
  lifecycle: PlatformLifecycle;
  service: PlatformService;
  reminders: PlatformReminders;
  system: PlatformSystem;
  desktop?: PlatformDesktop;
}
