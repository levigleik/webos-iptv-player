import { createLogger } from '../../utils/logger';
import type { PlatformSystem } from '../types';

const log = createLogger('System');

let allowed = true;

export const system: PlatformSystem = {
  setScreenSaverAllowed(next) {
    if (next === allowed) return;
    const appcommon = window.webapis?.appcommon;
    if (!appcommon) return;
    try {
      appcommon.setScreenSaver(next
        ? appcommon.AppCommonScreenSaverState.SCREEN_SAVER_ON
        : appcommon.AppCommonScreenSaverState.SCREEN_SAVER_OFF);
      allowed = next;
    } catch (e) {
      log.warn('Screen saver change failed', 'event=screensaver.failed', `allowed=${next}`, e);
    }
  },
  describe() {
    const match = navigator.userAgent.match(/Tizen[\s/]?([\d.]+)?/i);
    return { os: 'Tizen', osVersion: match && match[1] ? match[1] : (match ? 'detected' : 'no') };
  },
};
