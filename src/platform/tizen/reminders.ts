import type { PlatformReminders } from '../types';

// In-app only for the MVP; tizen.alarm delivery is TZ-803.
export const reminders: PlatformReminders = {
  schedule() {},
  cancel() {},
};
