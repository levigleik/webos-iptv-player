import { invoke, isTauri } from '@tauri-apps/api/core';
import { getCurrentWindow } from '@tauri-apps/api/window';
import { createLogger } from '../../utils/logger';
import type { PlatformLifecycle } from '../types';

const log = createLogger('DesktopWindow');

export const lifecycle: PlatformLifecycle = {
  coldLaunchParams: () => undefined,
  onRelaunch() {},
  async onCloseRequested(close) {
    if (!isTauri()) return;
    await getCurrentWindow().onCloseRequested((event) => {
      event.preventDefault();
      return close();
    });
  },
  async exit() {
    if (!isTauri()) {
      window.close();
      return;
    }
    try {
      await invoke('media_shutdown');
    } catch {
      log.warn('Desktop media shutdown failed during exit');
    }
    await getCurrentWindow().destroy();
  },
};

export function registerWindowKeys(): void {
  if (!isTauri()) return;
  const host = getCurrentWindow();
  let requestedFullscreen = false;
  let confirmedFullscreen = false;
  let leavingFullscreen = false;
  let transition = Promise.resolve();

  function setFullscreen(fullscreen: boolean): void {
    requestedFullscreen = fullscreen;
    const operation = transition.then(async () => {
      await host.setFullscreen(fullscreen);
      confirmedFullscreen = fullscreen;
    }).catch(() => {
      if (transition === operation) requestedFullscreen = confirmedFullscreen;
      log.warn('Desktop full screen change failed');
    });
    transition = operation;
  }

  // The window starts windowed. F11 and Escape are the only fullscreen controls.
  window.addEventListener('keydown', (event) => {
    if (event.key === 'F11' && !event.altKey && !event.ctrlKey && !event.metaKey) {
      event.preventDefault();
      event.stopImmediatePropagation();
      if (!event.repeat) setFullscreen(!requestedFullscreen);
    } else if (event.key === 'Escape') {
      if (!event.repeat) leavingFullscreen = requestedFullscreen || confirmedFullscreen;
      if (!leavingFullscreen) return;
      event.preventDefault();
      event.stopImmediatePropagation();
      if (requestedFullscreen) setFullscreen(false);
    }
  }, true);
}
