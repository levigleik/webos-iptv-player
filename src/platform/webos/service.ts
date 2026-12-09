import { CONFIG } from '../../config';
import { isLunaAvailable, lunaRequest, type LunaRequestHandle } from '../../services/luna';
import { setServicePort } from '../../services/service-http';
import { createLogger } from '../../utils/logger';
import type { PlatformService } from '../types';

const log = createLogger('App');
const SERVICE_URI = (): string => `luna://${CONFIG.SERVICE_ID}`;

let starting = false;
let eventsSubscription: LunaRequestHandle | null = null;

function cancelEventsSubscription(): void {
  if (!eventsSubscription) return;
  try {
    eventsSubscription.cancel();
  } catch (e) {
    log.warn('serviceEvents cancellation threw:', e);
  }
  eventsSubscription = null;
}

/**
 * Fire-and-forget Luna call to gracefully shut down the bundled service.
 * The service closes its HTTP listener, releases its keepAlive activity,
 * and lets the Node process exit so neither the port nor the process
 * persists in the background.
 */
function stop(): void {
  cancelEventsSubscription();
  if (!isLunaAvailable()) {
    setServicePort(null);
    return;
  }
  try {
    lunaRequest(SERVICE_URI(), {
      method: 'stop',
      parameters: {},
      onSuccess: (resp: unknown) => log.info('Bundled service stop onSuccess:', JSON.stringify(resp)),
      onFailure: (err: unknown) => log.warn('Bundled service stop onFailure:', JSON.stringify(err)),
    });
  } catch (e) {
    log.warn('stopBundledService threw:', e);
  }
  // Forget the runtime port — next start will set it again via setServicePort.
  setServicePort(null);
}

/**
 * Ask the webOS Luna service bus to start the bundled webOS JS service
 * (see bundled-service/). On non-webOS environments (desktop preview, e2e)
 * this is a no-op — the bundled service is only available on device.
 *
 * We log onSuccess/onFailure explicitly so device logs (ares-inspect or
 * ares-monitor-log) show what happened, instead of guessing from silence.
 */
async function start(onLateStart: () => void): Promise<boolean> {
  if (starting) return false;
  starting = true;
  if (!isLunaAvailable()) {
    starting = false;
    log.debug('webOS Luna service bus not available — skipping bundled service start');
    return false;
  }
  log.info('Calling luna://' + CONFIG.SERVICE_ID + '/start ...');
  return new Promise<boolean>((resolve) => {
    let settled = false;
    const finish = (started: boolean, why: string): void => {
      if (settled) return;
      settled = true;
      starting = false;
      log.info('startBundledService settled:', why);
      resolve(started);
    };
    const timer = setTimeout(() => finish(false, 'timeout after 3s'), 3000);
    // NOTE: no trailing '/' on the URI — the Luna client appends '/' + method,
    // so a trailing slash here produces 'luna://.../service//start' (double
    // slash) which Luna treats as a missing method and returns onFailure.
    try {
      lunaRequest(SERVICE_URI(), {
        method: 'start',
        parameters: {},
        onSuccess: (resp: unknown) => {
          clearTimeout(timer);
          const lateSuccess = settled;
          if (document.visibilityState === 'hidden') {
            log.info('Bundled service started after app was hidden — stopping it');
            stop();
            finish(false, 'stopped after app hidden');
            return;
          }
          if (resp && typeof resp === 'object' && 'port' in resp) {
            const p = (resp as { port?: unknown }).port;
            if (typeof p === 'number') setServicePort(p);
          }
          log.info('Bundled service start onSuccess:', JSON.stringify(resp));
          finish(true, 'onSuccess');
          if (lateSuccess) onLateStart();
        },
        onFailure: (err: unknown) => {
          clearTimeout(timer);
          log.error('Bundled service start onFailure:', JSON.stringify(err));
          finish(false, 'onFailure');
        },
      });
    } catch (e) {
      clearTimeout(timer);
      log.error('Bundled service start threw:', e);
      finish(false, 'threw');
    }
  });
}

/**
 * Ask the bundled service whether Developer Mode is on. In dev mode reminders
 * fire an interactive system alert instead of the passive toast + in-app
 * prompt. Guarded: with no Luna bus (desktop/e2e) the answer never comes and
 * we keep the retail in-app path.
 */
function queryDevMode(onAnswer: (devMode: boolean, late: boolean) => void): Promise<boolean> {
  if (!isLunaAvailable()) {
    log.debug('Luna unavailable — dev-mode alert disabled, using in-app prompt');
    return Promise.resolve(false);
  }
  return new Promise<boolean>((resolve) => {
    let settled = false;
    const finish = (initialized: boolean): void => {
      if (!settled) {
        settled = true;
        resolve(initialized);
      }
    };
    const timer = setTimeout(() => finish(false), 3000);
    try {
      lunaRequest(SERVICE_URI(), {
        method: 'getDevMode',
        parameters: {},
        onSuccess: (resp: unknown) => {
          clearTimeout(timer);
          const lateSuccess = settled;
          if (document.visibilityState === 'hidden') {
            finish(false);
            return;
          }
          const dev = !!(resp && typeof resp === 'object' && (resp as { devmode?: unknown }).devmode);
          log.info('getDevMode:', dev);
          onAnswer(dev, lateSuccess);
          finish(true);
        },
        onFailure: (err: unknown) => {
          clearTimeout(timer);
          log.warn('getDevMode onFailure:', JSON.stringify(err));
          finish(false);
        },
      });
    } catch (e) {
      clearTimeout(timer);
      log.warn('getDevMode threw:', e);
      finish(false);
    }
  });
}

/**
 * Subscribe to the bundled service's `serviceEvents` push channel. Best
 * effort: if Luna isn't available (desktop/e2e) or the subscribe call fails,
 * the explicit refresh calls that bundled-service initialization runs on open
 * still apply. No polling.
 */
function subscribeEvents(onEvent: Parameters<PlatformService['subscribeEvents']>[0]): void {
  if (!isLunaAvailable()) {
    log.debug('Luna unavailable — service event subscription skipped');
    return;
  }
  cancelEventsSubscription();
  log.info('Subscribing to luna://' + CONFIG.SERVICE_ID + '/serviceEvents ...');
  try {
    eventsSubscription = lunaRequest(SERVICE_URI(), {
      method: 'serviceEvents',
      subscribe: true,
      parameters: {},
      onSuccess: (resp: unknown) => {
        log.info('serviceEvents push:', JSON.stringify(resp));
        if (resp && typeof resp === 'object' &&
            (resp as { subscribed?: unknown }).subscribed === true) return;
        if (resp && typeof resp === 'object' &&
            (resp as { event?: unknown }).event === 'setup-changed') {
          onEvent('setup-changed');
          return;
        }
        onEvent('uploads-changed');
      },
      onFailure: (err: unknown) => {
        log.warn('serviceEvents subscription failed:', JSON.stringify(err));
      },
    });
  } catch (e) {
    log.warn('serviceEvents subscribe threw:', e);
  }
}

export const service: PlatformService = {
  start,
  stop,
  queryDevMode,
  subscribeEvents,
  get starting() {
    return starting;
  },
};
