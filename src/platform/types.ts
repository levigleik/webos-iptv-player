import type { Action } from '../types';

export interface PlatformKeys {
  /** Register the keys the app uses with the OS, where it requires that. */
  register(): void;
  isBack(e: KeyboardEvent): boolean;
  /** Keys only this platform's remote has; the shared codes live in CONFIG. */
  actionFor(e: KeyboardEvent): Action | undefined;
}

export interface PlatformLifecycle {
  /** Launch data at cold start. */
  coldLaunchParams(): unknown;
  /** Launch data delivered while the app is already running. */
  onRelaunch(cb: (params: unknown) => void): void;
  exit(): void;
}

export interface ReminderSchedule {
  /** Stable per reminder; the same name cancels or replaces it. */
  name: string;
  startMs: number;
  channelKey: string;
  /** Parental lock hides the real title and channel. */
  concealed: boolean;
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


export interface Platform {
  keys: PlatformKeys;
  lifecycle: PlatformLifecycle;
  reminders: PlatformReminders;
  system: PlatformSystem;
}
