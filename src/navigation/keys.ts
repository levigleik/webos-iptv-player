import { CONFIG } from '../config';
import { platform } from '../platform';

// Desktop Escape and the platform's own Back button.
export function isBackKey(e: KeyboardEvent): boolean {
  return e.key === 'Escape' || e.keyCode === CONFIG.KEYS.ESC || platform.keys.isBack(e);
}
