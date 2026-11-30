import type { PlatformLifecycle } from '../types';

export const lifecycle: PlatformLifecycle = {
  coldLaunchParams() {
    const w = window as unknown as { PalmSystem?: { launchParams?: string } };
    return w.PalmSystem?.launchParams;
  },
  // "Watch now" on a dev-mode reminder alert relaunches us with a channel key.
  onRelaunch(cb) {
    document.addEventListener('webOSRelaunch', (e) => cb((e as CustomEvent).detail));
  },
  exit() {
    window.close();
  },
};
