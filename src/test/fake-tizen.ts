import { vi, type Mock } from 'vitest';

type AppControlData = { key: string; value: string[] }[] | undefined;

export interface FakeTizen {
  registerKey: Mock<(name: string) => void>;
  registerKeyBatch: Mock<(names: string[]) => void>;
  exit: Mock<() => void>;
  setScreenSaver: Mock<(state: number) => void>;
  /** The app control the next read of getRequestedAppControl() returns. */
  launchWith(data: AppControlData): void;
  uninstall(): void;
}

// One shared stand-in for the Samsung `tizen` and `webapis` globals, for the
// Tizen platform unit tests. jsdom environment only.
export function installFakeTizen(): FakeTizen {
  let appControlData: AppControlData;
  const fake: FakeTizen = {
    registerKey: vi.fn<(name: string) => void>(),
    registerKeyBatch: vi.fn<(names: string[]) => void>(),
    exit: vi.fn<() => void>(),
    setScreenSaver: vi.fn<(state: number) => void>(),
    launchWith(data) { appControlData = data; },
    uninstall() {
      delete window.tizen;
      delete window.webapis;
    },
  };
  window.tizen = {
    application: {
      getCurrentApplication: () => ({
        exit: fake.exit,
        getRequestedAppControl: () => ({ appControl: { data: appControlData } }),
      }),
    },
    tvinputdevice: { registerKey: fake.registerKey, registerKeyBatch: fake.registerKeyBatch },
  };
  window.webapis = {
    appcommon: {
      AppCommonScreenSaverState: { SCREEN_SAVER_ON: 1, SCREEN_SAVER_OFF: 2 },
      setScreenSaver: fake.setScreenSaver,
    },
  };
  return fake;
}
