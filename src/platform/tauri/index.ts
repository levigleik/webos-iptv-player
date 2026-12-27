import { isTauri } from '@tauri-apps/api/core';
import { reminders, service } from '../inert';
import type { Platform } from '../types';
import { createDesktopMediaElement } from './desktop-media-element';
import { deleteRemovedLocalPlaylists, pickLocalPlaylist } from './local-playlists';
import { initDesktopTransport, syncDesktopTransportOrigins } from './transport';
import { lifecycle, registerWindowKeys } from './window';

export const platform: Platform = {
  id: 'tauri',
  capabilities: {
    nativeMediaService: false,
    bundledService: false,
    nativeStreaming: false,
    avplay: false,
    systemAspectRatio: false,
    pointerRemote: false,
    desktopPlayback: true,
  },
  keys: {
    register: registerWindowKeys,
    isBack: () => false,
    actionFor: (e) => e.key === 'MediaPlayPause' || e.code === 'MediaPlayPause' ? 'play_pause' : undefined,
    isCursorShow: () => false,
    isCursorHide: () => false,
  },
  lifecycle,
  service,
  reminders,
  system: {
    setScreenSaverAllowed() {},
    describe: () => ({ os: 'Windows', osVersion: 'unknown' }),
  },
  desktop: {
    isAvailable: () => isTauri(),
    initTransport: async () => { await initDesktopTransport(); },
    syncTransportOrigins: (extraOrigins) => syncDesktopTransportOrigins(extraOrigins),
    pickLocalPlaylist,
    deleteRemovedLocalPlaylists,
    createMediaElement: createDesktopMediaElement,
  },
};
