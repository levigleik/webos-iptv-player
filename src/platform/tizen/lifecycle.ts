import type { PlatformLifecycle } from '../types';

// Reminder alerts (TZ-803) launch the app with { reminderChannelKey }, the
// shape ReminderService already parses on webOS.
function requestedParams(): Record<string, string> | undefined {
  const data = window.tizen?.application?.getCurrentApplication()
    .getRequestedAppControl?.()?.appControl.data;
  if (!data) return undefined;
  const params: Record<string, string> = {};
  for (const { key, value } of data) {
    if (typeof key === 'string' && value && typeof value[0] === 'string') params[key] = value[0];
  }
  return Object.keys(params).length > 0 ? params : undefined;
}

// The requested app control stays readable after it was handled, so a
// foreground must only deliver one that is new.
let coldSignature = '';

function signatureOf(params: Record<string, string> | undefined): string {
  return params ? JSON.stringify(params) : '';
}

export const lifecycle: PlatformLifecycle = {
  coldLaunchParams() {
    const params = requestedParams();
    coldSignature = signatureOf(params);
    return params;
  },
  onRelaunch(cb) {
    let seen = coldSignature;
    const deliverIfNew = (): void => {
      const params = requestedParams();
      const signature = signatureOf(params);
      if (!params || signature === seen) return;
      seen = signature;
      cb(params);
    };
    window.addEventListener('appcontrol', deliverIfNew);
    document.addEventListener('visibilitychange', () => {
      if (document.visibilityState === 'visible') deliverIfNew();
    });
  },
  exit() {
    const app = window.tizen?.application;
    if (app) app.getCurrentApplication().exit();
    else window.close();
  },
};
