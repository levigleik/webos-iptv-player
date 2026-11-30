// The Tizen and Samsung WebAPIs the app uses, declared as they are needed.
// Both globals are absent in a desktop browser, so reads must be guarded.
interface TizenApplication {
  exit(): void;
}

interface TizenGlobal {
  application?: { getCurrentApplication(): TizenApplication };
}

interface Window {
  tizen?: TizenGlobal;
}
