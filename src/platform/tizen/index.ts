import type { Platform } from '../types';
import { keys } from './keys';
import { lifecycle } from './lifecycle';
import { reminders } from './reminders';
import { service } from './service';
import { system } from './system';

export const platform: Platform = {
  id: 'tizen',
  capabilities: {
    nativeMediaService: false,
    bundledService: false,
    nativeStreaming: false,
    avplay: false,
    systemAspectRatio: false,
    pointerRemote: true,
    desktopPlayback: false,
  },
  keys,
  lifecycle,
  service,
  reminders,
  system,
};
