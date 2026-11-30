import type { PlatformSystem } from '../types';

export const system: PlatformSystem = {
  describe() {
    const match = navigator.userAgent.match(/Tizen[\s/]?([\d.]+)?/i);
    return { os: 'Tizen', osVersion: match && match[1] ? match[1] : (match ? 'detected' : 'no') };
  },
};
