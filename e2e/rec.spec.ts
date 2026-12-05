import { expect, type Page, test } from './helpers/coverage';
import { exportBuffer, monoOf } from './helpers/app-export';
import { estimatePitch, goertzel, rms } from './helpers/audio-analysis';
import { captureLive, evalEditor, loadLive, stopPlayback } from './helpers/live';

// Phase SMP1 — (rec name cycles) against the live AudioContext, with Chromium's
// fake microphone (project "chromium-media" in playwright.config.ts: permission
// granted automatically, a looped 440 Hz sine as input). Checks that the take is
// exactly `cycles` cycles long, starts on a cycle boundary, holds the input
// (pitch), is stored and plays back; that the input is not routed to the master
// output; and the denied-permission message.

type Take = { gridTime: number; cycle: number | null; frames: number; sampleRate: number; startFrame: number };

const output = (page: Page) => page.locator('#output');
const run = (page: Page, code: string) => page.evaluate((c) => window.__REPULSE_APP__.evaluate(c), code);

test('(rec :t 1) at 120 BPM stores a 2.0 s take from the next cycle boundary, at the input pitch', async ({ page }) => {
  test.setTimeout(90_000);
  await loadLive(page);
  await evalEditor(page, '(bpm 120)\n(track :k (seq :bd :_ :_ :_))');
  await expect.poll(() => page.evaluate(() => window.__REPULSE_APP__.playing())).toBe(true);

  await run(page, '(rec :t 1)');
  await expect(output(page)).toHaveText('rec :t — 1 cycle from the next cycle…');
  // the status head shows the take while it records
  await expect(page.locator('#status-head .sh-rec')).toHaveText('● REC t 1/1', { timeout: 10_000 });
  await expect(output(page)).toHaveText('recorded :t — 1 cycle, 2.00 s', { timeout: 15_000 });
  await expect(page.locator('#status-head .sh-rec')).toHaveCount(0);
  expect(await page.evaluate(() => window.__REPULSE_APP__.inputRec())).toBeNull();

  const take = (await page.evaluate(() => window.__REPULSE_APP__.lastTake())) as Take;
  expect(take.cycle).not.toBeNull();
  const boundary = await page.evaluate((c) => window.__REPULSE_APP__.cycleTime(c), take.cycle);
  expect(take.gridTime).toBeCloseTo(boundary, 9);
  expect(Math.abs(take.frames - 2.0 * take.sampleRate)).toBeLessThanOrEqual(128);

  const stored = await page.evaluate(
    () => window.__REPULSE_APP__.localSample('t', 0) as Promise<{ sampleRate: number; frames: number; left: number[] }>);
  expect(Math.abs(stored.frames - 2.0 * stored.sampleRate)).toBeLessThanOrEqual(128);
  const mid = stored.left.slice(Math.round(0.5 * stored.sampleRate), Math.round(1.5 * stored.sampleRate));
  expect(rms(mid)).toBeGreaterThan(0.05);
  expect(Math.abs(estimatePitch(mid, stored.sampleRate, 100, 1000) - 440)).toBeLessThan(5);

  await run(page, '(local-samples)');
  await expect(output(page)).toHaveText('("t (rec)")');
  await stopPlayback(page);

  // the take plays: offline export of (seq :t) and of (loop-at 2 (seq :t))
  for (const code of ['(track :a (seq :t))\n(export 1)', '(track :a (loop-at 2 (seq :t)))\n(export 2)']) {
    const wav = await exportBuffer(page, code);
    const mono = monoOf(wav);
    expect(rms(mono)).toBeGreaterThan(0.01);
    expect(Math.abs(estimatePitch(mono.slice(0, wav.sampleRate), wav.sampleRate, 100, 1000)
      - (code.includes('loop-at') ? 220 : 440))).toBeLessThan(10);
  }

  // forget-samples removes it from (local-samples) and from IndexedDB
  await run(page, '(forget-samples :t)');
  await expect(output(page)).toHaveText('forgot :t');
  await run(page, '(local-samples)');
  await expect(output(page)).toHaveText('()');
  await expect.poll(() => page.evaluate(async () => Object.keys(await window.__REPULSE_APP__.localBanks())))
    .toEqual([]);
});

test('recording does not route the microphone to the master output', async ({ page }) => {
  test.setTimeout(60_000);
  await loadLive(page);
  await run(page, '(bpm 120)');
  // stopped: starts now and runs 2 cycles = 4 s
  await run(page, '(rec :m 2)');
  await expect(output(page)).toHaveText('rec :m — 2 cycles from now…');
  await expect(page.locator('#status-head .sh-rec')).toHaveText(/● REC m [12]\/2/, { timeout: 10_000 });
  const cap = await captureLive(page, 1.0);
  const mono = cap.left.map((l, i) => 0.5 * (l + cap.right[i]));
  expect(rms(mono)).toBeLessThan(1e-4);
  expect(goertzel(mono, cap.sampleRate, 440)).toBeLessThan(1e-6);
  await expect(output(page)).toHaveText('recorded :m — 2 cycles, 4.00 s', { timeout: 15_000 });
  const stored = await page.evaluate(
    () => window.__REPULSE_APP__.localSample('m', 0) as Promise<{ sampleRate: number; left: number[] }>);
  expect(rms(stored.left.slice(stored.sampleRate, 2 * stored.sampleRate))).toBeGreaterThan(0.05);
});

test('denied microphone permission gives the error and no stuck REC status', async ({ page }) => {
  await page.addInitScript(() => {
    navigator.mediaDevices.getUserMedia = () =>
      Promise.reject(new DOMException('Permission denied', 'NotAllowedError'));
  });
  await loadLive(page);
  await run(page, '(rec :x 1)');
  await expect(output(page)).toHaveText('rec: microphone access was denied', { timeout: 10_000 });
  expect(await page.evaluate(() => window.__REPULSE_APP__.inputRec())).toBeNull();
  await expect(page.locator('#status-head .sh-rec')).toHaveCount(0);
  await run(page, '(local-samples)');
  await expect(output(page)).toHaveText('()');
});

test('rec argument errors', async ({ page }) => {
  await loadLive(page);
  await run(page, '(rec :x 0)');
  await expect(output(page)).toHaveText('Error: rec: cycles must be a whole number from 1 to 64, got 0');
  await run(page, '(rec :x 1 :offset 5)');
  await expect(output(page)).toHaveText('Error: rec: :offset must be a number of seconds between -1 and 1, e.g. :offset -0.01');
});
