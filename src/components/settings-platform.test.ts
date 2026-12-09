// @vitest-environment jsdom
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';

const caps = vi.hoisted(() => ({
  nativeMediaService: false,
  bundledService: false,
  nativeStreaming: false,
  avplay: false,
  systemAspectRatio: false,
  pointerRemote: true,
}));
const setupInfo = vi.hoisted(() => vi.fn(async () => null));
const reconcile = vi.hoisted(() => vi.fn(async () => undefined));

vi.mock('../platform', () => ({
  platform: { id: 'tizen', capabilities: caps },
}));
vi.mock('../services/setup-client', () => ({ SetupClient: { getInfo: setupInfo } }));
vi.mock('../services/upload-client', () => ({
  UploadClient: { remove: vi.fn(), reconcile },
  uploadIdFromUrl: () => '',
}));

import { Focus } from '../navigation/focus-scope';
import { Settings } from './settings';

let container: HTMLElement;

beforeEach(() => {
  localStorage.clear();
  vi.clearAllMocks();
  Element.prototype.scrollIntoView = vi.fn();
  document.body.innerHTML = '';
  container = document.createElement('div');
  document.body.appendChild(container);
});

afterEach(() => Focus.uninstall());

describe('Settings without the bundled service', () => {
  it('hides the LAN setup, uploads, and header mode blocks', async () => {
    const settings = new Settings(container, vi.fn());
    settings.render();
    await settings.refreshSetupInfo();
    await settings.refreshUploads();
    expect(container.querySelector('#setup-info')).toBeNull();
    expect(container.querySelector('#upload-entries')).toBeNull();
    expect(container.querySelector('#header-playback')).toBeNull();
    expect(setupInfo).not.toHaveBeenCalled();
    expect(reconcile).not.toHaveBeenCalled();
    // The rest of Settings still renders.
    expect(container.querySelector('#add-playlist')).not.toBeNull();
  });

  it('shows the header mode once the media service is there', () => {
    caps.nativeMediaService = true;
    const settings = new Settings(container, vi.fn());
    settings.render();
    caps.nativeMediaService = false;
    expect(container.querySelector('#header-playback')).not.toBeNull();
    expect(container.querySelector('#setup-info')).toBeNull();
  });
});
