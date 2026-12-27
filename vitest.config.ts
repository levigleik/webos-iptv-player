import { readFileSync } from 'fs';
import { fileURLToPath } from 'url';
import { configDefaults, defineConfig } from 'vitest/config';

const appinfo = JSON.parse(readFileSync('appinfo.json', 'utf8'));
const serviceId = JSON.parse(readFileSync('bundled-service/src/services.json', 'utf8')).id;

// Unit/integration tests run under Vitest. The app bundle normally has these
// build-time constants injected by esbuild (see esbuild.config.mjs); Vitest has
// no esbuild define step, so we replace them here too.
export default defineConfig({
  define: {
    __APP_ID__: JSON.stringify(appinfo.id),
    __APP_VERSION__: JSON.stringify('0.0.0-test'),
    __SUBDL_API_KEY__: JSON.stringify(''),
    __ASSRT_API_KEY__: JSON.stringify(''),
    __OPENSUBTITLES_API_KEY__: JSON.stringify(''),
    __OPENSUBTITLES_USERNAME__: JSON.stringify(''),
    __OPENSUBTITLES_PASSWORD__: JSON.stringify(''),
    __TAURI_XTREAM_SEED__: 'null',
    __TAURI_METADATA_KEYS__: 'null',
    __TAURI_ENV_BUILD_ID__: JSON.stringify(''),
    __SERVICE_ID__: JSON.stringify(serviceId),
    __ENABLE_PSEUDO_LOCALE__: JSON.stringify(true),
    __PLATFORM__: JSON.stringify('webos'),
  },
  resolve: {
    alias: {
      // Tizen unit tests import src/platform/tizen/* directly.
      '@platform/impl': fileURLToPath(new URL('./src/platform/webos/index.ts', import.meta.url)),
    },
  },
  test: {
    // Default to Node. DOM-dependent tests opt in per-file with:
    //   // @vitest-environment jsdom
    environment: 'node',
    setupFiles: ['src/test/setup.ts'],
    include: ['src/**/*.test.ts', 'bundled-service/src/**/*.test.ts', 'scripts/**/*.test.mjs', 'benchmarks/**/*.test.mjs'],
    exclude: [...configDefaults.exclude, 'src/**/*.desktop.test.ts'],
    // Keep coverage output under the shared test-output/ folder.
    coverage: {
      reportsDirectory: 'test-output/coverage',
    },
  },
});
