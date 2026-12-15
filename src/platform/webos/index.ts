import { CONFIG } from '../../config';
import type { Platform } from '../types';
import { isWebOS } from '../../utils/platform';
import { lifecycle } from './lifecycle';
import { reminders } from './reminders';
import { service } from './service';
import { system } from './system';

export const platform: Platform = {
  id: 'webos',
  // The desktop preview and E2E run this build in a browser, so what the
  // TV provides is read from the user agent when asked, not once at load.
  capabilities: {
    get nativeMediaService() { return isWebOS(); },
    bundledService: true,
    get nativeStreaming() { return isWebOS(); },
    avplay: false,
    get systemAspectRatio() { return isWebOS(); },
    pointerRemote: true,
    desktopPlayback: false,
  },
  keys: {
    register() {},
    isBack: (e) => e.keyCode === CONFIG.KEYS.BACK,
    actionFor: (e) => e.key === 'MediaPlayPause' || e.code === 'MediaPlayPause' ? 'play_pause' : undefined,
    isCursorShow: (e) => e.keyCode === CONFIG.KEYS.CURSOR_SHOW,
    isCursorHide: (e) => e.keyCode === CONFIG.KEYS.CURSOR_HIDE,
  },
  lifecycle,
  service,
  reminders,
  system,
};
