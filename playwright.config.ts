import { defineConfig, devices } from '@playwright/test';

// The preview server (scripts/serve.mjs) listens on port 3000 unless PREVIEW_PORT is set.
const baseURL = `http://localhost:${process.env.PREVIEW_PORT || 3000}`;

// End-to-end tests drive the real app in headless Chromium, which is close to
// the Tizen 7 engine (Chromium 94). The preview harness builds the app and
// serves dist-preview/ on baseURL; specs under e2e/tizen/ add fake `tizen` and
// `webapis` globals.
export default defineConfig({
  testDir: './e2e',
  fullyParallel: true,
  forbidOnly: !!process.env.CI,
  retries: process.env.CI ? 2 : 0,
  reporter: process.env.CI ? 'list' : [['list'], ['html', { outputFolder: 'test-output/report', open: 'never' }]],
  // Per-test artifacts (traces, screenshots) — kept under the shared test-output/ folder.
  outputDir: 'test-output/results',
  use: {
    baseURL,
    trace: 'on-first-retry',
  },
  projects: [
    {
      name: 'chromium',
      use: {
        ...devices['Desktop Chrome'],
        viewport: { width: 1920, height: 1080 },
      },
    },
  ],
  webServer: {
    command: 'node esbuild.config.mjs --preview && PREVIEW_DIR=dist-preview node scripts/serve.mjs',
    url: baseURL,
    reuseExistingServer: !process.env.CI,
    timeout: 120_000,
  },
});
