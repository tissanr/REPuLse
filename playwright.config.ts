import { defineConfig, type PlaywrightTestProject } from '@playwright/test';
import { mkdirSync, writeFileSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join } from 'node:path';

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

// Phase SMP1 — e2e/rec.spec.ts records from a fake microphone. Chromium's
// default fake device only beeps briefly, so it plays this 440 Hz sine instead
// (16-bit mono, 48 kHz, 2 s, looped by Chromium).
function fakeMicWav(): string {
  const sr = 48000;
  const n = sr * 2;
  const b = Buffer.alloc(44 + n * 2);
  b.write('RIFF', 0, 'ascii');
  b.writeUInt32LE(36 + n * 2, 4);
  b.write('WAVEfmt ', 8, 'ascii');
  b.writeUInt32LE(16, 16);
  b.writeUInt16LE(1, 20);
  b.writeUInt16LE(1, 22);
  b.writeUInt32LE(sr, 24);
  b.writeUInt32LE(sr * 2, 28);
  b.writeUInt16LE(2, 32);
  b.writeUInt16LE(16, 34);
  b.write('data', 36, 'ascii');
  b.writeUInt32LE(n * 2, 40);
  for (let i = 0; i < n; i++) b.writeInt16LE(Math.round(0.5 * 32767 * Math.sin((2 * Math.PI * 440 * i) / sr)), 44 + i * 2);
  const dir = join(tmpdir(), 'repulse-e2e');
  mkdirSync(dir, { recursive: true });
  const file = join(dir, 'fake-mic-440.wav');
  writeFileSync(file, b);
  return file;
}

const recSpec = /(^|[\\/])rec\.spec\.ts$/;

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
      testIgnore: recSpec,
      use: {
        browserName: 'chromium',
        launchOptions: {
          args: ['--autoplay-policy=no-user-gesture-required'],
        },
      },
    },
    // Phase SMP1: (rec …) needs a microphone — a fake one that always grants
    // permission and plays a 440 Hz sine (e2e/rec.spec.ts only).
    {
      name: 'chromium-media',
      testMatch: recSpec,
      use: {
        browserName: 'chromium',
        launchOptions: {
          args: [
            '--autoplay-policy=no-user-gesture-required',
            '--use-fake-ui-for-media-stream',
            '--use-fake-device-for-media-stream',
            `--use-file-for-fake-audio-capture=${fakeMicWav()}`,
            // fake audio output: the AudioContext clock runs on a timer even
            // where the machine's audio device stalls it (the takes are read
            // from the graph, nothing needs to be heard)
            '--disable-audio-output',
          ],
        },
      },
    },
    ...crossBrowser,
  ],
});
