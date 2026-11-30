import type { Platform } from '../types';
import { lifecycle } from './lifecycle';
import { reminders } from './reminders';
import { service } from './service';
import { system } from './system';

// Back is 10009 on Samsung remotes. TZ-301 adds key registration and the
// remaining keys once TZ-004 has measured them on a TV.
export const platform: Platform = {
  id: 'tizen',
  capabilities: {
    nativeMediaService: false,
    bundledService: false,
    nativeStreaming: false,
    avplay: false,
    systemAspectRatio: false,
    pointerRemote: true,
  },
  keys: {
    register() {},
    isBack: (e) => e.keyCode === 10009,
    isCursorShow: () => false,
    isCursorHide: () => false,
  },
  lifecycle,
  service,
  reminders,
  system,
};
