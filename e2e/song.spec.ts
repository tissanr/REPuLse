import { readFileSync } from 'node:fs';
import { expect, type Page, test } from './helpers/coverage';
import { assertFinitePcm, goertzel, mixMono, parseWav16, rms } from './helpers/audio-analysis';
import { loadApp, mixdownMessage } from './helpers/app-export';

// Phase SONG1 — song form at event level (TEST1 harness, pure) and the
// real-time (export :song) capture against a real AudioContext + WASM worklet.

type SongEvent = { track: string; value: unknown; wholeStart: number; wholeEnd: number };

type CaptureResult = {
  sampleRate: number;
  length: number;
  left: number[];
  right: number[];
  backend: string;
  expectedFrames: number;
  late: boolean;
};

type SongHarness = {
  reset(): boolean;
  songEvents(code: string, fromBar: number, toBar: number, opts?: { muted?: string[] }): SongEvent[];
  audioReady(): Promise<string>;
  captureSong(code: string, opts?: { tail?: number }): Promise<CaptureResult>;
};

const S = `
(track :kick  (seq :bd :_ :bd :_))
(track :snare (seq :_ :sd :_ :sd))
(track :hats  (fast 2 (seq :hh :_)))
(track :bass  (synth :saw (seq :c2 :_ :g2 :_)))
(song (section :intro  4 [:kick :hats])
      (section :verse  8 [:kick :snare :bass])
      (section :chorus 8 :all)
      (section :outro  4 [:hats]))`;

const M = `
(track :kick (seq :bd :_ :bd :_))
(track :hats (fast 2 (seq :hh :_)))
(song (section :a 1 [:kick :hats]) (section :b 1 [:hats]))`;

const M_LOOP = M.replace('(section :b 1 [:hats]))', '(section :b 1 [:hats]) :end :loop)');

const GOAL = `
(track :kick  (seq :bd :bd :bd :bd))
(track :hats  (fast 2 (seq :hh :hh :hh :hh)))
(track :snare (seq :_ :sd :_ :sd))
(track :bass  (->> (seq :c2 :_ :c2 :_) (synth :saw)))
(song
  (section :intro 2 [:kick])
  (section :build 4 [:kick :hats :bass]
    (automate :hats :amp (ramp :linear 0 1))
    (fill :snare 1 (fast 4 (seq :sd :sd)))
    (fill :kick 1 :_))
  (section :drop 4 :all))`;

const C = `
(bpm 480)
(track :lead (synth :saw (seq :a3 :a3)))
(song (section :a 2 [:lead]))`;

function harness(page: Page) {
  return {
    songEvents: (code: string, from: number, to: number, opts?: { muted?: string[] }) =>
      page.evaluate(
        ({ c, f, t, o }) =>
          (window as unknown as { __REPULSE_TEST__: SongHarness }).__REPULSE_TEST__.songEvents(c, f, t, o),
        { c: code, f: from, t: to, o: opts },
      ),
  };
}

const summary = (evs: SongEvent[]) =>
  evs.map((e) => [e.track, e.value, e.wholeStart, e.wholeEnd]);

test.beforeEach(async ({ page }) => {
  await page.goto('/test-harness.html');
  await expect
    .poll(() => page.evaluate(() => Boolean((window as { __REPULSE_TEST_READY__?: boolean }).__REPULSE_TEST_READY__)))
    .toBe(true);
  await page.evaluate(() => (window as unknown as { __REPULSE_TEST__: SongHarness }).__REPULSE_TEST__.reset());
});

test('song plays sections in order and stops after the last bar', async ({ page }) => {
  const evs = await harness(page).songEvents(M, 0, 3);
  expect(summary(evs)).toEqual([
    [':hats', ':hh', 0, 0.25],
    [':kick', ':bd', 0, 0.25],
    [':hats', ':hh', 0.5, 0.75],
    [':kick', ':bd', 0.5, 0.75],
    [':hats', ':hh', 1, 1.25],
    [':hats', ':hh', 1.5, 1.75],
  ]);
});

test(':end :loop loops the whole song', async ({ page }) => {
  const evs = await harness(page).songEvents(M_LOOP, 0, 3);
  expect(evs).toHaveLength(10);
  const bar0 = summary(evs.filter((e) => e.wholeStart < 1));
  const bar2 = summary(evs.filter((e) => e.wholeStart >= 2))
    .map(([t, v, s, e]) => [t, v, (s as number) - 2, (e as number) - 2]);
  expect(bar2).toEqual(bar0);
});

test('outro plays only hats', async ({ page }) => {
  const evs = await harness(page).songEvents(S, 20, 24);
  expect(evs.some((e) => e.track === ':kick')).toBe(false);
  expect(evs.every((e) => e.track === ':hats' && e.value === ':hh')).toBe(true);
  expect(evs).toHaveLength(8);
});

test('a muted track stays silent in a section that lists it', async ({ page }) => {
  const evs = await harness(page).songEvents(M, 0, 1, { muted: [':kick'] });
  expect(summary(evs)).toEqual([
    [':hats', ':hh', 0, 0.25],
    [':hats', ':hh', 0.5, 0.75],
  ]);
});

test('SONG2: automation lane and fills resolve per event in song time (R17)', async ({ page }) => {
  const evs = await harness(page).songEvents(GOAL, 2, 6);
  const hats = evs.filter((e) => e.track === ':hats');
  expect(hats).toHaveLength(32);
  hats.forEach((e, i) => {
    const v = e.value as { note: string; amp: number };
    expect(v.note).toBe(':hh');
    expect(v.amp).toBeCloseTo(i / 32, 10);
  });
  // bar 5 (last build bar): kick gone, snare roll of 8
  expect(evs.filter((e) => e.track === ':kick' && e.wholeStart >= 5)).toHaveLength(0);
  expect(evs.filter((e) => e.track === ':snare' && e.wholeStart >= 5 && e.wholeStart < 6)).toHaveLength(8);
  // seek: the same events when asked for bar 4 alone
  const seek = await harness(page).songEvents(GOAL, 4, 5);
  const seekHats = seek.filter((e) => e.track === ':hats').map((e) => (e.value as { amp: number }).amp);
  expect(seekHats).toEqual(hats.slice(16, 24).map((e) => (e.value as { amp: number }).amp));
});

test('(export :song) captures one pass of WASM output in real time', async ({ page }) => {
  test.setTimeout(60_000);
  const backend = await page.evaluate(() =>
    (window as unknown as { __REPULSE_TEST__: SongHarness }).__REPULSE_TEST__.audioReady());
  expect(backend).toBe('audioworklet+wasm');

  const result = await page.evaluate(
    (code) =>
      (window as unknown as { __REPULSE_TEST__: SongHarness }).__REPULSE_TEST__.captureSong(code, { tail: 0.5 }),
    C,
  );

  // 2 bars at 480 BPM = 1.0 s, plus a 0.5 s tail
  expect(Math.abs(result.length - Math.round(1.5 * result.sampleRate))).toBeLessThanOrEqual(128);
  expect(result.length).toBe(result.expectedFrames);
  expect(result.left).toHaveLength(result.length);
  expect(result.right).toHaveLength(result.length);
  expect(result.late).toBe(false);
  expect(result.backend).toBe('audioworklet+wasm');
  assertFinitePcm(result.left);
  assertFinitePcm(result.right);

  const mono = mixMono(result.left, result.right);
  expect(rms(mono)).toBeGreaterThan(0.001);

  // A3 saw from the WASM voice: strong harmonics at 440 and 660 Hz (a sine
  // fallback would have ~0 energy there).
  const voiced = mono.slice(0, Math.round(1.0 * result.sampleRate));
  const f220 = goertzel(voiced, result.sampleRate, 220);
  const f440 = goertzel(voiced, result.sampleRate, 440);
  const f660 = goertzel(voiced, result.sampleRate, 660);
  expect(f220).toBeGreaterThan(0);
  expect(f440).toBeGreaterThanOrEqual(0.1 * f220);
  expect(f660).toBeGreaterThanOrEqual(0.1 * f220);
});

// ── Phase SMP1: loop-region export (export :song :from … :to …) ────────────
// Full app (/), the real (export …) built-in. Song R: :a 4 bars (kick on every
// beat), :b 8 bars (snare on the 2nd quarter only), :c 4 bars (kick). At 480 BPM
// a bar is 0.5 s, so :b is 4.0 s; its first onset is 1/4 bar = 0.125 s in. A
// render that started at bar 0 would begin with a kick at 0 s.

const R = `(bpm 480)
(track :kick (seq :bd :bd :bd :bd))
(track :snare (seq :_ :sd :_ :_))
(song (section :a 4 [:kick]) (section :b 8 [:snare]) (section :c 4 [:kick]))
`;

async function exportNamed(page: Page, code: string, timeout = 45_000) {
  await page.evaluate((t) => {
    const v = window.__REPULSE_EDITOR__;
    v.dispatch({ changes: { from: 0, to: v.state.doc.length, insert: t }, selection: { anchor: 0 } });
    v.focus();
  }, code);
  const [download] = await Promise.all([
    page.waitForEvent('download', { timeout }),
    page.keyboard.press('Alt+Enter'),
  ]);
  const wav = parseWav16(readFileSync((await download.path())!));
  return { name: download.suggestedFilename(), wav, mono: mixMono(wav.left, wav.right) };
}

/** Seconds of the first sample above threshold. */
function firstOnset(mono: number[], sampleRate: number, threshold = 0.02): number {
  const i = mono.findIndex((x) => Math.abs(x) > threshold);
  return i < 0 ? Infinity : i / sampleRate;
}

test.describe('SMP1 loop-region export', () => {
  test('(export :song :from :b :to :b) renders only section :b plus the tail; :realtime of bars 4–12 matches', async ({ page }) => {
    test.setTimeout(120_000);
    await loadApp(page);
    const off = await exportNamed(page, `${R}(export :song :from :b :to :b :tail 0.5)`);
    expect(off.name).toBe('repulse-song-b-b.wav');
    const sr = off.wav.sampleRate;
    expect(Math.abs(off.wav.frames - Math.round(4.5 * sr))).toBeLessThanOrEqual(128);
    expect(firstOnset(off.mono, sr)).toBeGreaterThan(0.115);
    expect(firstOnset(off.mono, sr)).toBeLessThan(0.14);
    await expect(page.locator('#output')).toHaveText(mixdownMessage('exported song — bars 4–11 of 16, 4.5 s (offline)'));

    const live = await exportNamed(page, `${R}(export :song :from 4 :to 12 :tail 0.5 :realtime)`, 60_000);
    expect(live.name).toBe('repulse-song-bars4-12.wav');
    expect(Math.abs(live.wav.frames - off.wav.frames)).toBeLessThanOrEqual(128);
    expect(Math.abs(firstOnset(live.mono, sr) - firstOnset(off.mono, sr))).toBeLessThan(0.02);
    expect(rms(live.mono)).toBeGreaterThan(0.001);
  });

  test('range errors: unknown section with the typo hint, :to before :from', async ({ page }) => {
    await loadApp(page);
    const out = page.locator('#output');
    for (const [code, msg] of [
      ['(export :song :from :bb)', 'Error: Unknown section :bb — did you mean :b?'],
      ['(export :song :from :c :to :a)', 'Error: :to must come after :from'],
    ]) {
      await page.evaluate((t) => {
        const v = window.__REPULSE_EDITOR__;
        v.dispatch({ changes: { from: 0, to: v.state.doc.length, insert: t } });
        v.focus();
      }, `${R}${code}`);
      await page.keyboard.press('Alt+Enter');
      await expect(out).toHaveText(msg);
      await page.evaluate(() => window.__REPULSE_APP__.evaluate('(stop)'));
    }
  });
});
