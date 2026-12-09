import { createLogger } from '../../utils/logger';
import type { Action } from '../../types';
import type { PlatformKeys } from '../types';

const log = createLogger('Keys');

const BACK = 10009;
// Keys beyond arrows, OK, and Back only fire once registered by name.
const KEY_NAMES = [
  'ColorF0Red', 'ColorF1Green', 'ColorF2Yellow', 'ColorF3Blue',
  'MediaPlay', 'MediaPause', 'MediaPlayPause', 'MediaStop',
  'MediaRewind', 'MediaFastForward', 'ChannelUp', 'ChannelDown',
  '0', '1', '2', '3', '4', '5', '6', '7', '8', '9',
];

// Codes the shared CONFIG.KEYS table lacks.
const EXTRA_ACTIONS: Record<number, Action> = {
  10252: 'play_pause',
  427: 'channel_up',
  428: 'channel_down',
};

// One unknown name can fail a whole batch, so fall back to one key at a time.
function register(): void {
  const input = window.tizen?.tvinputdevice;
  if (!input) {
    log.debug('tvinputdevice unavailable — skipping key registration');
    return;
  }
  try {
    input.registerKeyBatch(KEY_NAMES);
    return;
  } catch (e) {
    log.warn('Key batch registration failed', 'event=keys.register.batch_failed', e);
  }
  let failed = 0;
  for (const name of KEY_NAMES) {
    try {
      input.registerKey(name);
    } catch {
      failed++;
    }
  }
  log.info('Keys registered one by one', 'event=keys.register.fallback',
    `failed=${failed}`, `total=${KEY_NAMES.length}`);
}

export const keys: PlatformKeys = {
  register,
  isBack: (e) => e.keyCode === BACK,
  actionFor: (e) => EXTRA_ACTIONS[e.keyCode],
  isCursorShow: () => false,
  isCursorHide: () => false,
};
