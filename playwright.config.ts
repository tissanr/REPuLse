import { defineConfig, type PlaywrightTestProject } from '@playwright/test';

const port = Number(process.env.REPULSE_E2E_PORT ?? 3100);
const baseURL = `http://127.0.0.1:${port}`;

// Phase TEST4 D2 — Firefox and WebKit run only on request
// (REPULSE_E2E_BROWSERS=all, `npm run test:e2e:browsers`) and only the tests
// tagged @cross. Install them first: npx playwright install firefox webkit.
const crossBrowser: PlaywrightTestProject[] =
  process.env.REPULSE_E2E_BROWSERS === 'all'
    ? [
        {
          name: 'firefox',
          grep: /@cross/,
          use: {
            browserName: 'firefox',
            launchOptions: { firefoxUserPrefs: { 'media.autoplay.default': 0 } },
          },
        },
        { name: 'webkit', grep: /@cross/, use: { browserName: 'webkit' } },
      ]
    : [];

export default defineConfig({
  testDir: './e2e',
  timeout: 60_000,
  retries: 0,
  use: {
    baseURL,
    headless: true,
  },
  webServer: {
    command:
      `npx shadow-cljs compile test-harness app embed-e2e && node scripts/serve-static.mjs app/public ${port} 127.0.0.1 --dev-eval`,
    url: `${baseURL}/test-harness.html`,
    reuseExistingServer: !process.env.CI,
    timeout: 120_000,
  },
  projects: [
    {
      name: 'chromium',
      use: {
        browserName: 'chromium',
        launchOptions: {
          args: ['--autoplay-policy=no-user-gesture-required'],
        },
      },
    },
    ...crossBrowser,
  ],
});
