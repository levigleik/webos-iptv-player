import type { Platform } from '../types';
import { keys } from './keys';
import { lifecycle } from './lifecycle';
import { reminders } from './reminders';
import { system } from './system';

export const platform: Platform = {
  keys,
  lifecycle,
  reminders,
  system,
};
