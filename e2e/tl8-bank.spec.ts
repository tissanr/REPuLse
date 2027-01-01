import { expect, type Page, test } from './helpers/coverage';
import { assertFinitePcm, goertzel, mixMono, rms } from './helpers/audio-analysis';

// Phase TL8 — per-event (bank prefix pat): the event's bank wins over the global
// prefix, patternable per cycle. Test samples: tr909_bd = 1 s of 440 Hz,
// tr808_bd = 1 s of noise. Concrete spectral assertions only (Goertzel).

type RenderResult = { sampleRate: number; left: number[]; right: number[] };

declare global {
  interface Window {
    __REPULSE_TEST_READY__?: boolean;
    __REPULSE_TEST__?: {
      reset(): boolean;
      registerTestSample(bank: string, kind: string): string;
      setBankPrefix(p: string | null): boolean;
      renderOffline(code: string, cycles?: number, options?: unknown): Promise<RenderResult>;
    };
  }
}

const CYCLE = 2; // harness cycle duration in seconds

async function render(page: Page, code: string, cycles: number) {
  const r = await test.step(`render ${code}`, async () =>
    page.evaluate(
      async ({ src, n }) => window.__REPULSE_TEST__!.renderOffline(src, n),
      { src: code, n: cycles },
    ));
  assertFinitePcm(r.left);
  assertFinitePcm(r.right);
  return { sr: r.sampleRate, mono: mixMono(r.left, r.right) };
}

function cycleSlice(mono: number[], sr: number, cycle: number): number[] {
  return mono.slice(Math.round(cycle * CYCLE * sr), Math.round((cycle * CYCLE + 0.5) * sr));
}

test.beforeEach(async ({ page }) => {
  await page.goto('/test-harness.html');
  await expect
    .poll(() => page.evaluate(() => Boolean(window.__REPULSE_TEST_READY__)))
    .toBe(true);
  await page.evaluate(() => {
    window.__REPULSE_TEST__!.reset();
    window.__REPULSE_TEST__!.registerTestSample('tr909_bd', 'tone');
    window.__REPULSE_TEST__!.registerTestSample('tr808_bd', 'noise');
    window.__REPULSE_TEST__!.setBankPrefix(null);
  });
});

test('TL8 (bank "<tr909 tr808>" pat) routes cycle 0 to tr909 and cycle 1 to tr808', async ({ page }) => {
  const { sr, mono } = await render(page, '(bank "<tr909 tr808>" (pure :bd))', 2);
  const c0 = cycleSlice(mono, sr, 0);
  const c1 = cycleSlice(mono, sr, 1);
  const tone0 = goertzel(c0, sr, 440);
  const tone1 = goertzel(c1, sr, 440);
  console.log('440 Hz power cycle 0 (tr909 tone)', tone0, 'cycle 1 (tr808 noise)', tone1,
    'rms', rms(c0), rms(c1));
  expect(rms(c0)).toBeGreaterThan(0.001);
  expect(rms(c1)).toBeGreaterThan(0.001);
  expect(tone0).toBeGreaterThan(tone1 * 10);
});

test('TL8 the event bank wins over the global prefix', async ({ page }) => {
  await page.evaluate(() => window.__REPULSE_TEST__!.setBankPrefix('tr808'));
  const { sr, mono } = await render(page, '(bank :tr909 (pure :bd))', 1);
  const w = cycleSlice(mono, sr, 0);
  const global = await render(page, '(pure :bd)', 1);
  const g = cycleSlice(global.mono, global.sr, 0);
  console.log('440 Hz: per-event tr909', goertzel(w, sr, 440), 'global tr808 noise', goertzel(g, sr, 440));
  expect(goertzel(w, sr, 440)).toBeGreaterThan(goertzel(g, sr, 440) * 10);
});

test('TL8 one-argument (bank :prefix) still sets the global prefix', async ({ page }) => {
  // (bank …) with one argument returns a string, not a pattern, so the harness
  // render rejects it — but the global prefix is set by then.
  await page.evaluate(async () => {
    try { await window.__REPULSE_TEST__!.renderOffline('(bank :tr909)', 1); } catch { /* not a pattern */ }
  });
  const { sr, mono } = await render(page, '(pure :bd)', 1);
  const w = cycleSlice(mono, sr, 0);
  console.log('bare :bd under (bank :tr909): 440 Hz power', goertzel(w, sr, 440));
  expect(goertzel(w, sr, 440)).toBeGreaterThan(0.1);
});
