import type { PlatformReminders, PlatformService } from './types';

export const service: PlatformService = {
  start: () => Promise.resolve(false),
  stop() {},
  queryDevMode: () => Promise.resolve(false),
  subscribeEvents() {},
  starting: false,
};

export const reminders: PlatformReminders = {
  schedule() {},
  cancel() {},
};
