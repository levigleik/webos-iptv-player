import type { PlatformService } from '../types';

// Tizen has no bundled service; every call is a no-op.
export const service: PlatformService = {
  start: () => Promise.resolve(false),
  stop() {},
  queryDevMode: () => Promise.resolve(false),
  subscribeEvents() {},
  starting: false,
};
