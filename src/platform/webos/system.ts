import type { PlatformSystem } from '../types';

export const system: PlatformSystem = {
  setScreenSaverAllowed() {},
  describe() {
    const match = navigator.userAgent.match(/Web0?S\/?([\d.]+)?/i);
    return { os: 'webOS', osVersion: match && match[1] ? match[1] : (match ? 'detected' : 'no') };
  },
};
