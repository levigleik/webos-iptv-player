// @vitest-environment jsdom
import { beforeAll, beforeEach, describe, expect, it, vi } from 'vitest';
import type { Action, NumberEvent } from '../types';
import { isBackKey } from './keys';

// A second platform: Back is 10009 and 461 is just another key.
vi.mock('../platform', () => ({
  platform: {
    id: 'tizen',
    capabilities: {},
    keys: {
      register() {},
      isBack: (e: KeyboardEvent) => e.keyCode === 10009,
      actionFor: (e: KeyboardEvent) => (e.keyCode === 10252 ? 'play_pause' : undefined),
      isCursorShow: () => false,
      isCursorHide: () => false,
    },
  },
}));

function press(keyCode: number, target: EventTarget = document): KeyboardEvent {
  const event = new KeyboardEvent('keydown', { keyCode, bubbles: true, cancelable: true } as KeyboardEventInit);
  target.dispatchEvent(event);
  return event;
}

describe('KeyHandler with another platform', () => {
  let handler: ReturnType<typeof vi.fn>;

  beforeAll(async () => {
    const { KeyHandler } = await import('./key-handler');
    KeyHandler.init();
  });

  beforeEach(async () => {
    const { KeyHandler } = await import('./key-handler');
    document.body.innerHTML = '';
    handler = vi.fn();
    KeyHandler.setHandler(handler as (a: Action, e?: NumberEvent) => void);
  });

  it('routes the platform Back code to back', () => {
    press(10009);
    expect(handler).toHaveBeenCalledWith('back');
  });

  it('no longer treats the webOS Back code as back', () => {
    press(461);
    expect(handler).not.toHaveBeenCalled();
  });

  it('keeps Back reaching the app from a text input', () => {
    const input = document.createElement('input');
    document.body.appendChild(input);
    press(10009, input);
    expect(handler).toHaveBeenCalledWith('back');
  });

  it('maps a platform-only key and lets it through a text input', () => {
    press(10252);
    expect(handler).toHaveBeenCalledWith('play_pause');
    handler.mockClear();
    const input = document.createElement('input');
    document.body.appendChild(input);
    press(10252, input);
    expect(handler).toHaveBeenCalledWith('play_pause');
  });

  it('isBackKey accepts the platform code and desktop Escape only', () => {
    expect(isBackKey({ keyCode: 10009, key: '' } as KeyboardEvent)).toBe(true);
    expect(isBackKey({ keyCode: 27, key: 'Escape' } as KeyboardEvent)).toBe(true);
    expect(isBackKey({ keyCode: 461, key: '' } as KeyboardEvent)).toBe(false);
  });
});
