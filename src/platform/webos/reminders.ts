import { CONFIG } from '../../config';
import { t } from '../../i18n';
import { isLunaAvailable, lunaRequest } from '../../services/luna';
import { createLogger } from '../../utils/logger';
import type { PlatformReminders, ReminderSchedule } from '../types';

const log = createLogger('Reminder');
const ACTIVITY_MANAGER = 'luna://com.webos.service.activitymanager';

function localTimeString(ms: number): string {
  const d = new Date(ms);
  const p = (n: number) => String(n).padStart(2, '0');
  return `${d.getFullYear()}-${p(d.getMonth() + 1)}-${p(d.getDate())} `
    + `${p(d.getHours())}:${p(d.getMinutes())}:${p(d.getSeconds())}`;
}

function callbackFor(entry: ReminderSchedule): { method: string; params: Record<string, unknown> } {
  const { title, channelName: channel, concealed } = entry;
  // Dev mode: fire an interactive system alert (app open or closed) via the
  // bundled service. Retail: a passive toast (the actionable prompt is in-app).
  if (entry.devMode) {
    return {
      method: `luna://${CONFIG.SERVICE_ID}/fireReminderAlert`,
      params: {
        copyVersion: 1,
        title,
        channelName: channel,
        channelKey: entry.channelKey,
        appId: CONFIG.APP_ID,
        alertTitle: t('reminder.title'),
        alertMessage: concealed
          ? t('reminder.lockedMessage')
          : t('reminder.message', { channel, title }),
        watchLabel: t('reminder.watchNow'),
        cancelLabel: t('common.cancel'),
      },
    };
  }
  return {
    method: 'luna://com.webos.notification/createToast',
    params: {
      sourceId: CONFIG.APP_ID,
      message: concealed
        ? t('reminder.lockedToast')
        : t('reminder.toast', { channel, title }),
    },
  };
}

export const reminders: PlatformReminders = {
  schedule(entry) {
    if (!isLunaAvailable()) {
      log.debug('Luna unavailable — reminder is in-app only');
      return;
    }
    try {
      lunaRequest(ACTIVITY_MANAGER, {
        method: 'create',
        parameters: {
          activity: {
            name: entry.name,
            description: t('reminder.title'),
            type: { foreground: true, persist: true },
            schedule: { start: localTimeString(entry.startMs), local: true },
            callback: callbackFor(entry),
          },
          start: true,
          replace: true,
        },
        onSuccess: () => log.info(
          'Reminder activity scheduled',
          'event=reminder.schedule.completed',
        ),
        onFailure: () => log.warn(
          'Reminder activity schedule failed',
          'event=reminder.schedule.failed',
          'reason=request_failed',
        ),
      });
    } catch (e) {
      log.warn(
        'Reminder activity schedule threw',
        'event=reminder.schedule.failed',
        'reason=exception',
        e,
      );
    }
  },

  cancel(name) {
    if (!isLunaAvailable()) return;
    try {
      lunaRequest(ACTIVITY_MANAGER, {
        method: 'cancel',
        parameters: { activityName: name },
        onSuccess: () => log.debug(
          'Reminder activity cancelled',
          'event=reminder.cancel.completed',
        ),
        onFailure: () => log.debug(
          'Reminder activity cancel failed',
          'event=reminder.cancel.failed',
          'reason=request_failed',
        ),
      });
    } catch (e) {
      log.warn(
        'Reminder activity cancel threw',
        'event=reminder.cancel.failed',
        'reason=exception',
        e,
      );
    }
  },
};
