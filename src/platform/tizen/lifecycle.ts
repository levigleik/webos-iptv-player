import type { PlatformLifecycle } from '../types';

interface TizenGlobal {
  application?: { getCurrentApplication(): { exit(): void } };
}

// App control launch data arrives with TZ-305.
export const lifecycle: PlatformLifecycle = {
  coldLaunchParams: () => undefined,
  onRelaunch() {},
  exit() {
    const tizen = (window as unknown as { tizen?: TizenGlobal }).tizen;
    if (tizen?.application) tizen.application.getCurrentApplication().exit();
    else window.close();
  },
};
