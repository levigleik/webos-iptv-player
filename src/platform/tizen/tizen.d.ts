// The Tizen and Samsung WebAPIs the app uses, declared as they are needed.
// Both globals are absent in a desktop browser, so reads must be guarded.
interface TizenAppControlData {
  key: string;
  value: string[];
}

interface TizenApplication {
  exit(): void;
  getRequestedAppControl?(): { appControl: { data?: TizenAppControlData[] } } | null;
}

interface TizenTvInputDevice {
  registerKey(keyName: string): void;
  registerKeyBatch(keyNames: string[], onSuccess?: () => void, onError?: (e: unknown) => void): void;
}

interface TizenGlobal {
  application?: { getCurrentApplication(): TizenApplication };
  tvinputdevice?: TizenTvInputDevice;
}

interface WebApisAppCommon {
  AppCommonScreenSaverState: { SCREEN_SAVER_ON: number; SCREEN_SAVER_OFF: number };
  setScreenSaver(state: number, onSuccess?: () => void, onError?: (e: unknown) => void): void;
}

interface Window {
  tizen?: TizenGlobal;
  webapis?: { appcommon?: WebApisAppCommon };
}
