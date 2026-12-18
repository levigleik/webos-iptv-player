import { ESLint } from 'eslint';
import { describe, expect, it } from 'vitest';

const eslint = new ESLint({ overrideConfigFile: 'eslint.config.mjs' });

async function messages(filePath, code) {
  const [result] = await eslint.lintText(code, { filePath });
  return result.messages.map((m) => m.ruleId);
}

// Promise.allSettled shipped in Chromium 76: fine on Tizen 6.5, absent on webOS 4.
const MODERN = 'export const all = (p: Promise<unknown>[]) => Promise.allSettled(p);\n';

describe('per-target compat gate', () => {
  it('rejects a modern API in shared code', async () => {
    expect(await messages('src/utils/modern-api.ts', MODERN)).toContain('compat/compat');
  });

  it('accepts it in Tizen platform code', async () => {
    expect(await messages('src/platform/tizen/modern-api.ts', MODERN)).not.toContain('compat/compat');
  });

  it('accepts it in the AVPlay engine', async () => {
    expect(await messages('src/components/avplay/modern-api.ts', MODERN)).not.toContain('compat/compat');
  });

  it('still bans an API newer than Chromium 85 in Tizen code', async () => {
    const code = 'export const own = (o: object) => Object.hasOwn(o, "a");\n';
    expect(await messages('src/platform/tizen/own.ts', code)).toContain('compat/compat');
  });
});
