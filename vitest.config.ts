import { readFileSync } from 'fs';
import { defineConfig } from 'vitest/config';

const appId = /<tizen:application\b[^>]*\sid="([^"]*)"/.exec(readFileSync('tizen/config.xml', 'utf8'))?.[1];

// Unit/integration tests run under Vitest. The app bundle normally has these
// build-time constants injected by esbuild (see esbuild.config.mjs); Vitest has
// no esbuild define step, so we replace them here too.
export default defineConfig({
  define: {
    __APP_ID__: JSON.stringify(appId),
    __APP_VERSION__: JSON.stringify('0.0.0-test'),
    __ENABLE_PSEUDO_LOCALE__: JSON.stringify(true),
  },
  test: {
    // Default to Node. DOM-dependent tests opt in per-file with:
    //   // @vitest-environment jsdom
    environment: 'node',
    setupFiles: ['src/test/setup.ts'],
    include: ['src/**/*.test.ts', 'scripts/**/*.test.mjs', 'benchmarks/**/*.test.mjs'],
    // Keep coverage output under the shared test-output/ folder.
    coverage: {
      reportsDirectory: 'test-output/coverage',
    },
  },
});
