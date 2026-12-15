import { defineConfig, devices } from '@playwright/test';

const port = 1421;
const baseURL = `http://localhost:${port}`;

export default defineConfig({
  testDir: './e2e-desktop',
  forbidOnly: !!process.env.CI,
  outputDir: 'test-output/desktop-results',
  use: {
    ...devices['Desktop Chrome'],
    baseURL,
    viewport: { width: 1600, height: 900 },
    trace: 'retain-on-failure',
  },
  webServer: {
    command: 'node esbuild.config.mjs --platform=tauri && node scripts/serve.mjs',
    env: { PREVIEW_DIR: 'dist-tauri', PREVIEW_PORT: String(port) },
    url: baseURL,
    timeout: 120_000,
  },
});
