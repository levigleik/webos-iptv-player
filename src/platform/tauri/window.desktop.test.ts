// @vitest-environment jsdom
import { describe, expect, it, vi } from 'vitest';
import { lifecycle, registerWindowKeys } from './window';

const mocks = vi.hoisted(() => ({
  isTauri: vi.fn<() => boolean>(() => true),
  invoke: vi.fn<(command: string) => Promise<void>>().mockResolvedValue(undefined),
  setFullscreen: vi.fn<(fullscreen: boolean) => Promise<void>>().mockResolvedValue(undefined),
  onCloseRequested: vi.fn<(onClose: (event: { preventDefault(): void }) => Promise<void>) => Promise<void>>()
    .mockResolvedValue(undefined),
  destroy: vi.fn<() => Promise<void>>().mockResolvedValue(undefined),
}));

vi.mock('@tauri-apps/api/core', () => ({ isTauri: mocks.isTauri, invoke: mocks.invoke }));
vi.mock('@tauri-apps/api/window', () => ({ getCurrentWindow: () => mocks }));

function press(key: string, repeat = false): boolean {
  return document.body.dispatchEvent(new KeyboardEvent('keydown', { key, repeat, bubbles: true, cancelable: true }));
}

describe('desktop window lifecycle', () => {
  it('allows the browser preview to use the desktop build without host IPC', async () => {
    mocks.isTauri.mockReturnValueOnce(false).mockReturnValueOnce(false);
    registerWindowKeys();
    await lifecycle.onCloseRequested?.(vi.fn<() => Promise<void>>());
    expect(press('F11')).toBe(true);
    expect(press('Escape')).toBe(true);
    expect(mocks.setFullscreen).not.toHaveBeenCalled();
    expect(mocks.onCloseRequested).not.toHaveBeenCalled();
  });

  it('consumes Escape and its repeats while leaving full screen before routing another press', async () => {
    registerWindowKeys();
    expect(press('F11')).toBe(false);
    expect(press('F11', true)).toBe(false);
    expect(press('Escape')).toBe(false);
    expect(press('Escape', true)).toBe(false);
    await vi.waitFor(() => {
      expect(mocks.setFullscreen.mock.calls).toEqual([[true], [false]]);
      expect(press('Escape')).toBe(true);
    });
  });

  it('intercepts native close and keeps the window open until player shutdown finishes', async () => {
    let finishShutdown!: () => void;
    mocks.invoke.mockImplementationOnce(() => new Promise<void>((resolve) => { finishShutdown = resolve; }));
    const save = vi.fn<() => Promise<void>>().mockResolvedValue(undefined);
    await lifecycle.onCloseRequested?.(async () => {
      await save();
      await lifecycle.exit();
    });
    const [[closeRequested]] = mocks.onCloseRequested.mock.calls;
    const preventDefault = vi.fn<() => void>();
    const closing = closeRequested({ preventDefault });
    expect(preventDefault).toHaveBeenCalledOnce();
    expect(save).toHaveBeenCalledOnce();
    await Promise.resolve();
    expect(mocks.invoke).toHaveBeenCalledWith('prototype_shutdown');
    expect(mocks.destroy).not.toHaveBeenCalled();
    finishShutdown();
    await closing;
    expect(mocks.destroy).toHaveBeenCalledOnce();
  });
});
