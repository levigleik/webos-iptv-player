// @vitest-environment jsdom
import { afterEach, describe, expect, it, vi } from 'vitest';
import { lifecycle } from './lifecycle';
import { ReminderService } from '../../services/reminder-service';

function launchWith(data: { key: string; value: string[] }[] | undefined) {
  window.tizen = {
    application: {
      getCurrentApplication: () => ({
        exit: vi.fn(),
        getRequestedAppControl: () => ({ appControl: { data } }),
      }),
    },
  };
}

afterEach(() => {
  delete window.tizen;
});

describe('Tizen launch data', () => {
  it('turns the app control data into the reminder launch shape', () => {
    launchWith([{ key: 'reminderChannelKey', value: ['abc123'] }]);
    const params = lifecycle.coldLaunchParams();
    expect(params).toEqual({ reminderChannelKey: 'abc123' });
    expect(ReminderService.launchesChannel(params)).toBe(true);
  });

  it('has no params without app control data', () => {
    expect(lifecycle.coldLaunchParams()).toBeUndefined();
    launchWith(undefined);
    expect(lifecycle.coldLaunchParams()).toBeUndefined();
    launchWith([]);
    expect(lifecycle.coldLaunchParams()).toBeUndefined();
  });

  it('delivers a relaunch once, on the appcontrol event', () => {
    launchWith(undefined);
    lifecycle.coldLaunchParams();
    const cb = vi.fn();
    lifecycle.onRelaunch(cb);
    launchWith([{ key: 'reminderChannelKey', value: ['ch1'] }]);
    window.dispatchEvent(new Event('appcontrol'));
    window.dispatchEvent(new Event('appcontrol'));
    expect(cb).toHaveBeenCalledTimes(1);
    expect(cb).toHaveBeenCalledWith({ reminderChannelKey: 'ch1' });
  });

  it('does not replay the cold launch when the app comes to the front', () => {
    launchWith([{ key: 'reminderChannelKey', value: ['ch1'] }]);
    lifecycle.coldLaunchParams();
    const cb = vi.fn();
    lifecycle.onRelaunch(cb);
    document.dispatchEvent(new Event('visibilitychange'));
    expect(cb).not.toHaveBeenCalled();
    launchWith([{ key: 'reminderChannelKey', value: ['ch2'] }]);
    document.dispatchEvent(new Event('visibilitychange'));
    expect(cb).toHaveBeenCalledWith({ reminderChannelKey: 'ch2' });
  });
});
