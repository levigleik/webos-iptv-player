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
    // A cold launch reads the app control a spec stored for the next page load.
    const stored = sessionStorage.getItem('tizenLaunch');
    if (stored) w.__tizenLaunch = JSON.parse(stored);
    w.tizen = {
      application: {
        getCurrentApplication: () => ({
          exit: () => { record.exits++; },
          getRequestedAppControl: () => ({ appControl: { data: w.__tizenLaunch ?? [] } }),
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

type LaunchParams = Record<string, string>;

function toAppControlData(params: LaunchParams): { key: string; value: string[] }[] {
  return Object.keys(params).map((key) => ({ key, value: [params[key]] }));
}

/** The app was already running and the TV launched it again with these params. */
export function relaunchTizen(page: Page, params: LaunchParams): Promise<void> {
  return page.evaluate((data) => {
    (window as unknown as Record<string, unknown>).__tizenLaunch = data;
    window.dispatchEvent(new Event('appcontrol'));
  }, toAppControlData(params));
}

/** The next page load starts with these launch params, as a cold launch does. */
export function launchTizenWith(page: Page, params: LaunchParams): Promise<void> {
  return page.evaluate((data) => sessionStorage.setItem('tizenLaunch', JSON.stringify(data)),
    toAppControlData(params));
}
