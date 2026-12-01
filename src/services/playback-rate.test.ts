// @vitest-environment jsdom
import { describe, expect, it, vi } from 'vitest';
import { PlaybackRateController } from './playback-rate';

function video(): HTMLVideoElement {
  return { playbackRate: 1 } as HTMLVideoElement;
}

describe('PlaybackRateController', () => {
  it('sets the element playbackRate', async () => {
    const el = video();
    const controller = new PlaybackRateController(() => el);

    await expect(controller.setRate(1.5)).resolves.toBe('applied');

    expect(el.playbackRate).toBe(1.5);
    expect(controller.currentRate()).toBe(1.5);
  });

  it('answers a repeated rate without touching the element', async () => {
    const el = video();
    const controller = new PlaybackRateController(() => el);
    await controller.setRate(2);
    el.playbackRate = 1;

    await expect(controller.setRate(2)).resolves.toBe('applied');

    expect(el.playbackRate).toBe(1);
  });

  it('fails without a video element', async () => {
    const controller = new PlaybackRateController(() => null);

    await expect(controller.setRate(2)).resolves.toBe('failed');

    expect(controller.lastFailure()).toEqual({ stage: 'stale', attempt: 0 });
    expect(controller.currentRate()).toBe(1);
  });

  it('returns to 1x when the element refuses the rate', async () => {
    let value = 1;
    const el = {
      get playbackRate() { return value; },
      set playbackRate(next: number) { value = next === 1 ? 1 : 1; },
    } as HTMLVideoElement;
    const controller = new PlaybackRateController(() => el);

    await expect(controller.setRate(2)).resolves.toBe('failed');

    expect(controller.lastFailure()).toMatchObject({ stage: 'html' });
    expect(controller.currentRate()).toBe(1);
    expect(el.playbackRate).toBe(1);
  });

  it('reapplies the target after the element lost it', async () => {
    const el = video();
    const controller = new PlaybackRateController(() => el);
    await controller.setRate(1.25);
    el.playbackRate = 1;

    controller.reapply();

    expect(el.playbackRate).toBe(1.25);
  });

  it('does nothing on reapply at normal speed', () => {
    const el = video();
    const controller = new PlaybackRateController(() => el);

    controller.reapply();

    expect(el.playbackRate).toBe(1);
  });

  it('falls back to 1x and reports it when a reapply is refused', async () => {
    let accept = true;
    let value = 1;
    const el = {
      get playbackRate() { return value; },
      set playbackRate(next: number) { value = accept || next === 1 ? next : value; },
    } as HTMLVideoElement;
    const onFallback = vi.fn();
    const controller = new PlaybackRateController(() => el, { onFallback });
    await controller.setRate(2);
    value = 1;
    accept = false;

    controller.reapply();

    expect(onFallback).toHaveBeenCalledWith(2);
    expect(controller.currentRate()).toBe(1);
  });

  it('reset puts the element and the controller back to 1x', async () => {
    const el = video();
    const controller = new PlaybackRateController(() => el);
    await controller.setRate(2);

    controller.reset();

    expect(el.playbackRate).toBe(1);
    expect(controller.currentRate()).toBe(1);
    expect(controller.lastFailure()).toBeNull();
  });
});
