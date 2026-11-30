import { CONFIG } from '../../config';
import type { Platform } from '../types';
import { lifecycle } from './lifecycle';
import { reminders } from './reminders';
import { service } from './service';

export const platform: Platform = {
  id: 'webos',
  capabilities: {
    nativeMediaService: true,
    bundledService: true,
    nativeStreaming: true,
    avplay: false,
    systemAspectRatio: true,
    pointerRemote: true,
  },
  keys: {
    register() {},
    isBack: (e) => e.keyCode === CONFIG.KEYS.BACK,
    isCursorShow: (e) => e.keyCode === CONFIG.KEYS.CURSOR_SHOW,
    isCursorHide: (e) => e.keyCode === CONFIG.KEYS.CURSOR_HIDE,
  },
  lifecycle,
  service,
  reminders,
};
