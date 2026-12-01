export const ASPECT_RATIOS = ['auto', '16x9', '4x3', 'zoom'] as const;
export type AspectRatio = typeof ASPECT_RATIOS[number];

export function isAspectRatio(value: unknown): value is AspectRatio {
  return typeof value === 'string' && (ASPECT_RATIOS as readonly string[]).indexOf(value) !== -1;
}
