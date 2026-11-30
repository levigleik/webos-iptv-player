// @vitest-environment jsdom
import { describe, expect, it, vi } from 'vitest';

const lunaRequest = vi.hoisted(() => vi.fn());
vi.mock('../../services/luna', () => ({ lunaRequest, isLunaAvailable: () => true }));

import { lifecycle } from './lifecycle';
import { reminders } from './reminders';
import { service } from './service';

describe('Tizen platform', () => {
  it('never touches the bundled service', async () => {
    expect(await service.start(vi.fn())).toBe(false);
    expect(await service.queryDevMode(vi.fn())).toBe(false);
    service.subscribeEvents(vi.fn());
    service.stop();
    expect(service.starting).toBe(false);
    expect(lunaRequest).not.toHaveBeenCalled();
  });

  it('schedules no system reminders', () => {
    reminders.schedule({
      name: 'r1', startMs: 1, channelKey: 'ch1', concealed: false, devMode: false,
      title: 'Show', channelName: 'Alpha',
    });
    reminders.cancel('r1');
    expect(lunaRequest).not.toHaveBeenCalled();
  });

  it('exits through the Tizen application when present', () => {
    const exit = vi.fn();
    (window as unknown as { tizen: object }).tizen = {
      application: { getCurrentApplication: () => ({ exit }) },
    };
    lifecycle.exit();
    expect(exit).toHaveBeenCalledOnce();
    delete (window as unknown as { tizen?: object }).tizen;
  });

  it('falls back to closing the window', () => {
    const close = vi.spyOn(window, 'close').mockImplementation(() => {});
    lifecycle.exit();
    expect(close).toHaveBeenCalledOnce();
  });
});
