import type { Page } from '@playwright/test';

export interface TizenRecord {
  registeredKeys: string[];
  exits: number;
  screenSaver: number[];
}

/**
 * Stand-ins for the Samsung `tizen` and `webapis` globals, installed before the
 * app loads. Calls are recorded on `window.__tizen`, which `readTizen` reads.
 */
export async function installFakeTizen(page: Page): Promise<void> {
  await page.addInitScript(() => {
    const record: TizenRecord = { registeredKeys: [], exits: 0, screenSaver: [] };
    const w = window as unknown as Record<string, unknown>;
    w.__tizen = record;
    w.tizen = {
      application: {
        getCurrentApplication: () => ({
          exit: () => { record.exits++; },
          getRequestedAppControl: () => ({ appControl: { data: [] } }),
        }),
      },
      tvinputdevice: {
        registerKey: (name: string) => { record.registeredKeys.push(name); },
        registerKeyBatch: (names: string[]) => { record.registeredKeys.push(...names); },
      },
    };
    w.webapis = {
      appcommon: {
        AppCommonScreenSaverState: { SCREEN_SAVER_ON: 1, SCREEN_SAVER_OFF: 2 },
        setScreenSaver: (state: number) => { record.screenSaver.push(state); },
      },
    };
  });
}

export function readTizen(page: Page): Promise<TizenRecord> {
  return page.evaluate(() => (window as unknown as { __tizen: TizenRecord }).__tizen);
}
