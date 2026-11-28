export const SKIP_INTRO_OPTIONS = [15, 30, 45, 60, 85, 90, 120] as const;
export const SKIP_INTRO_DEFAULT = 90;

export function isSkipIntroSeconds(value: unknown): value is number {
  return typeof value === 'number' && (SKIP_INTRO_OPTIONS as readonly number[]).indexOf(value) !== -1;
}

// 15s, 1m, 1m25s: unit letters read the same in every locale, like the speed's "1.5x".
export function formatSkipIntro(seconds: number): string {
  const m = Math.floor(seconds / 60);
  const s = seconds % 60;
  if (m === 0) return `${s}s`;
  return s === 0 ? `${m}m` : `${m}m${s}s`;
}
