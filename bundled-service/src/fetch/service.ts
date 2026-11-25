/**
 * Read-only upstream checks — webOS service integration. Registers
 * fetchManifest and checkMp4, which only the app itself may call; the reads
 * live in manifest-fetch.ts and mp4-delay.ts.
 */

import { fetchManifest, type ManifestFetchRequest } from './manifest-fetch';
import { checkMp4Delay } from './mp4-delay';
import { appMethod, type AppMsg, type LunaRegistry } from '../luna-reply';
import { createLogger } from '../logger';

const log = createLogger('fetch');

export type LunaMsg = AppMsg<ManifestFetchRequest>;

export function registerManifestFetchService(service: LunaRegistry<LunaMsg>, appId: string): void {
  appMethod(service, appId, 'fetchManifest', log, (payload, respond) => {
    fetchManifest(payload, (result) => {
      // No URL, header, or body in the log.
      if (result.returnValue) log.info('fetchManifest outcome=ok status=' + String(result.status));
      else log.info('fetchManifest outcome=failed reason=' + result.errorCode);
      respond(result);
    });
  });

  appMethod(service, appId, 'checkMp4', log, (payload, respond) => {
    const started = Date.now();
    void checkMp4Delay(payload.url).then((result) => {
      const elapsed = ' elapsedMs=' + String(Date.now() - started);
      // No URL in the log.
      if (result.returnValue) log.info('checkMp4 outcome=ok delayMs=' + String(result.delayMs) + elapsed);
      else log.info('checkMp4 outcome=failed reason=' + result.errorCode + elapsed);
      respond(result);
    });
  });
}
