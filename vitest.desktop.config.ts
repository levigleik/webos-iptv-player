import { fileURLToPath } from 'url';
import { configDefaults, defineConfig } from 'vitest/config';
import base from './vitest.config';

export default defineConfig({
  ...base,
  define: {
    ...base.define,
    __APP_ID__: JSON.stringify('com.lennylxx.iptv.desktop'),
    __SERVICE_ID__: JSON.stringify(''),
    __PLATFORM__: JSON.stringify('tauri'),
  },
  resolve: {
    alias: {
      '@platform/impl': fileURLToPath(new URL('./src/platform/tauri/index.ts', import.meta.url)),
    },
  },
  test: {
    ...base.test,
    include: ['src/**/*.desktop.test.ts'],
    exclude: configDefaults.exclude,
  },
});
