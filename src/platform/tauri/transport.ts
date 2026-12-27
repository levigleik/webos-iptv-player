import { invoke, isTauri } from '@tauri-apps/api/core';
import { StorageService } from '../../services/storage-service';
import { setDesktopTransport, type DesktopTransportConfig } from '../../utils/fetch-helper';
import { runAppWorkerTask } from '../../workers/app-worker-client';
import { createLogger } from '../../utils/logger';

const log = createLogger('DesktopTransport');

const STATIC_API_ORIGINS = [
  'https://api.opensubtitles.com',
  'https://api.subdl.com',
  'https://dl.subdl.com',
  'https://api.assrt.net',
  'https://www.omdbapi.com',
  'https://api.themoviedb.org',
];

function extractOrigin(raw: string | undefined | null): string | null {
  if (!raw || typeof raw !== 'string') return null;
  const trimmed = raw.trim();
  if (!/^https?:\/\//i.test(trimmed)) return null;
  try {
    const parsed = new URL(trimmed);
    return parsed.origin;
  } catch {
    return null;
  }
}

export function collectAllowedOrigins(): string[] {
  const origins = new Set<string>(STATIC_API_ORIGINS);
  for (const pl of StorageService.getPlaylists()) {
    const fromUrl = extractOrigin(pl.url);
    if (fromUrl) origins.add(fromUrl);
  }
  for (const epg of StorageService.getManualEpgSources()) {
    const fromEpg = extractOrigin(epg.url);
    if (fromEpg) origins.add(fromEpg);
  }
  return Array.from(origins);
}

export async function syncDesktopTransportOrigins(extraOrigins: readonly string[] = []): Promise<void> {
  if (!isTauri()) return;
  const origins = new Set<string>(collectAllowedOrigins());
  for (const raw of extraOrigins) {
    const origin = extractOrigin(raw);
    if (origin) origins.add(origin);
  }
  try {
    await invoke('transport_allow_origins', { origins: Array.from(origins) });
  } catch (err) {
    log.warn('Desktop transport origin sync failed', err);
  }
}

export async function initDesktopTransport(): Promise<DesktopTransportConfig | null> {
  if (!isTauri()) return null;
  try {
    const config = await invoke<DesktopTransportConfig>('transport_config');
    setDesktopTransport(config);
    await syncDesktopTransportOrigins();
    void runAppWorkerTask('transport.configure', config).catch(() => {});
    return config;
  } catch (err) {
    log.warn('Desktop transport initialization failed', err);
    return null;
  }
}
