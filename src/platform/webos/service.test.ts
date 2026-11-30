// @vitest-environment jsdom
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import type { LunaRequestOptions } from '../../services/luna';

const lunaRequest = vi.hoisted(() => vi.fn());
const isLunaAvailable = vi.hoisted(() => vi.fn());
const setServicePort = vi.hoisted(() => vi.fn());

vi.mock('../../services/luna', () => ({ lunaRequest, isLunaAvailable }));
vi.mock('../../services/service-http', () => ({ setServicePort }));

import { service } from './service';

const calls = (method: string): LunaRequestOptions[] =>
  lunaRequest.mock.calls.map((c) => c[1] as LunaRequestOptions).filter((o) => o.method === method);

describe('webOS bundled service', () => {
  beforeEach(() => {
    vi.useFakeTimers();
    lunaRequest.mockReset();
    setServicePort.mockReset();
    isLunaAvailable.mockReturnValue(true);
    lunaRequest.mockReturnValue({ cancel: vi.fn() });
  });

  afterEach(() => {
    vi.useRealTimers();
  });

  it('does not call Luna when the bus is missing', async () => {
    isLunaAvailable.mockReturnValue(false);
    expect(await service.start(vi.fn())).toBe(false);
    expect(await service.queryDevMode(vi.fn())).toBe(false);
    service.subscribeEvents(vi.fn());
    service.stop();
    expect(lunaRequest).not.toHaveBeenCalled();
    expect(setServicePort).toHaveBeenCalledWith(null);
  });

  it('starts, records the port, and reports started', async () => {
    const started = service.start(vi.fn());
    expect(service.starting).toBe(true);
    calls('start')[0].onSuccess?.({ port: 4321 } as never);
    expect(await started).toBe(true);
    expect(setServicePort).toHaveBeenCalledWith(4321);
    expect(service.starting).toBe(false);
  });

  it('reports a late start after the 3s timeout', async () => {
    const onLate = vi.fn();
    const started = service.start(onLate);
    await vi.advanceTimersByTimeAsync(3000);
    expect(await started).toBe(false);
    calls('start')[0].onSuccess?.({ port: 4321 } as never);
    expect(onLate).toHaveBeenCalledOnce();
  });

  it('answers the dev-mode query', async () => {
    const onAnswer = vi.fn();
    const asked = service.queryDevMode(onAnswer);
    calls('getDevMode')[0].onSuccess?.({ devmode: true } as never);
    expect(await asked).toBe(true);
    expect(onAnswer).toHaveBeenCalledWith(true, false);
  });

  it('maps service events and cancels the old subscription', () => {
    const handles = [{ cancel: vi.fn() }, { cancel: vi.fn() }];
    lunaRequest.mockReturnValueOnce(handles[0]).mockReturnValueOnce(handles[1]);
    const onEvent = vi.fn();
    service.subscribeEvents(onEvent);
    service.subscribeEvents(onEvent);
    expect(handles[0].cancel).toHaveBeenCalledOnce();
    const sub = calls('serviceEvents')[1];
    sub.onSuccess?.({ subscribed: true } as never);
    sub.onSuccess?.({ event: 'setup-changed' } as never);
    sub.onSuccess?.({ event: 'upload-added' } as never);
    expect(onEvent.mock.calls).toEqual([['setup-changed'], ['uploads-changed']]);
  });
});
