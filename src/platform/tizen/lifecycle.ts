import type { PlatformLifecycle } from '../types';

// App control launch data arrives with TZ-305.
export const lifecycle: PlatformLifecycle = {
  coldLaunchParams: () => undefined,
  onRelaunch() {},
  exit() {
    const app = window.tizen?.application;
    if (app) app.getCurrentApplication().exit();
    else window.close();
  },
};
