import { reminders, service } from '../inert';
import type { Platform } from '../types';
import { lifecycle, registerWindowKeys } from './window';

export const platform: Platform = {
  id: 'tauri',
  capabilities: {
    nativeMediaService: false,
    bundledService: false,
    nativeStreaming: false,
    avplay: false,
    systemAspectRatio: false,
    pointerRemote: false,
    desktopPlayback: true,
  },
  keys: {
    register: registerWindowKeys,
    isBack: () => false,
    actionFor: (e) => e.key === 'MediaPlayPause' || e.code === 'MediaPlayPause' ? 'play_pause' : undefined,
    isCursorShow: () => false,
    isCursorHide: () => false,
  },
  lifecycle,
  service,
  reminders,
  system: {
    setScreenSaverAllowed() {},
    describe: () => ({ os: 'Windows', osVersion: 'unknown' }),
  },
};
