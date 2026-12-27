import { expect, type Page, saveCoverage, startCoverage, test } from './helpers/coverage';
import {
  assertFinitePcm,
  countOnsets,
  estimatePitch,
  maxJump,
  mixMono,
  peakDb,
  rms,
  rmsStereo,
  spectralCentroid,
  type Wav16,
} from './helpers/audio-analysis';
import { exportBuffer } from './helpers/app-export';
import {
  captureLive,
  engineStats,
  evalEditor,
  loadLive,
  playAndCapture,
  stopPlayback,
  waitForIdleEngine,
} from './helpers/live';

// Phase TEST2 A — the live audio path: the scheduler posts trigger_v2 /
// trigger_v3 to the `repulse-processor` AudioWorklet in a real AudioContext,
// and `captureLive` records the master output (the recorder worklet that
// (export :song :realtime) uses) while the pattern keeps playing.
//
// Property assertions only — no PCM goldens: start phase and block timing vary
// between runs (QA2's golden_render_matches guards exact engine output).
// Thresholds come from measured values with at least a 2× margin, written
// next to each assertion as `// measured: …`. Each pair of captures runs in the
// same page, so machine, sample rate and Chromium version match.
//
// Periodic patterns are captured over whole cycles once in steady state;
// `circularOnsets` reads their onsets without a seam at the capture edges.
// Tail measurements capture one cycle more than they read and start at a note
// with enough real capture after it (`fromStrongestOnset`).
//
// All tests share one app page (and one harness page for evalToEvents) and
// run in file order in one worker; afterEach evaluates (stop).

const mono = (w: Wav16) => mixMono(w.left, w.right);
const idx = (sr: number, s: number) => Math.round(s * sr);

/** Sample indices where |x| rises above threshold after at least minGap seconds below it. */
function onsetIndices(x: number[], sr: number, threshold = 0.02, minGap = 0.15): number[] {
  const gap = idx(sr, minGap);
  const out: number[] = [];
  let lastLoud = -Infinity;
  for (let i = 0; i < x.length; i++) {
    if (Math.abs(x[i]) >= threshold) {
      if (i - lastLoud > gap) out.push(i);
      lastLoud = i;
    }
  }
  return out;
}

/**
 * Onsets of a capture of whole cycles of a periodic pattern, taken circularly
 * (the capture is doubled and read in its second copy), so a note cut by the
 * start or end of the capture is counted once and in the right place. Seconds.
 */
function circularOnsets(x: number[], sr: number, threshold = 0.05, minGap = 0.2): number[] {
  return onsetIndices(x.concat(x), sr, threshold, minGap)
    .filter((i) => i >= x.length)
    .map((i) => (i - x.length) / sr);
}

/**
 * The capture from its strongest onset on: the 128-frame block with the
 * largest energy rise over the four blocks before it, searched only where at
 * least `need` seconds of real capture follow it, so the capture must be at
 * least one pattern period longer than `need`. No rotation: on a slow runner
 * the first note of a run can land late in the capture with silence before
 * it, and a rotated capture would read that silence as the tail. Works under
 * a reverb tail, where a threshold never sees silence.
 */
function fromStrongestOnset(x: number[], sr: number, need: number): number[] {
  const B = 128;
  const nb = Math.floor(x.length / B);
  const e = new Float64Array(nb);
  for (let b = 0; b < nb; b++) {
    let acc = 0;
    for (let i = b * B; i < (b + 1) * B; i++) acc += x[i] * x[i];
    e[b] = acc / B;
  }
  const last = Math.floor((x.length - need * sr) / B);
  let best = 4;
  let bestScore = -Infinity;
  for (let b = 4; b <= Math.min(last, nb - 4); b++) {
    const after = e[b] + e[b + 1] + e[b + 2] + e[b + 3];
    const before = e[b - 1] + e[b - 2] + e[b - 3] + e[b - 4];
    if (after - before > bestScore) {
      bestScore = after - before;
      best = b;
    }
  }
  return x.slice(best * B);
}

const rmsAt = (x: number[], sr: number, from: number, to: number) =>
  rms(x.slice(idx(sr, from), idx(sr, to)));

let page: Page;
let harness: Page;

test.beforeAll(async ({ browser }) => {
  page = await browser.newPage();
  await startCoverage(page);
  await loadLive(page);
  harness = await browser.newPage();
  await harness.goto('/test-harness.html');
  await expect.poll(() => harness.evaluate(() => Boolean((window as any).__REPULSE_TEST_READY__))).toBe(true);
});

test.afterAll(async () => {
  await saveCoverage(page, 'live-audio');
  await page.close();
  await harness.close();
});

test.afterEach(async () => {
  await stopPlayback(page);
});

const eventsPerCycle = (code: string) =>
  harness.evaluate((c) => (window as any).__REPULSE_TEST__.evalToEvents(c, 1).length as number, code);

test('L1: backend is audioworklet+wasm; live onsets match the pattern', async () => {
  expect(await page.evaluate(() => window.__REPULSE_APP__.audioBackend())).toBe('audioworklet+wasm');
  const pat = '(seq :bd :sd :bd :sd)';
  const w = await playAndCapture(page, `(bpm 120)\n${pat}`, { warmup: 0.5, seconds: 2 });
  const cycleDur = await page.evaluate(() => window.__REPULSE_APP__.cycleDur());
  const expected = Math.round(((await eventsPerCycle(pat)) * 2) / cycleDur);
  const m = mono(w);
  const onsets = countOnsets(m, w.sampleRate, { threshold: 0.05, minGapSeconds: 0.2 });
  console.log('L1 rms', rms(m), 'onsets', onsets, 'expected', expected, 'cycleDur', cycleDur);
  // measured: rms 0.056 (floor 0.01, 5×); 4 onsets for 4 expected
  expect(rms(m)).toBeGreaterThan(0.01);
  expect(Math.abs(onsets - expected)).toBeLessThanOrEqual(1);
});

// The always-on master compressor (threshold −24 dB) would squash the ratio
// (measured with it: 0.45); it is switched off so the engine's linear amp shows.
// L2 runs on a page of its own (written when an eval with (fx :off :compressor)
// silenced every later (export N) on the page; fixed in MST1).
const AMP = (a: number) =>
  `(bpm 120)\n(fx :off :compressor)\n(->> (seq :c4 :e4 :g4 :c5) (synth :saw) (decay 0.3) (amp ${a}))`;

test('L2: (amp 0.25) is a quarter of (amp 1) on the live path', async ({ page: own }) => {
  await loadLive(own);
  const loud = await playAndCapture(own, AMP(1), { warmup: 2.2, seconds: 2 });
  const quiet = await playAndCapture(own, AMP(0.25), { warmup: 2.2, seconds: 2 });
  const ratio = rms(mono(quiet)) / rms(mono(loud));
  console.log('L2 loud', rms(mono(loud)), 'quiet', rms(mono(quiet)), 'ratio', ratio);
  // measured: 0.2500 (window [0.15, 0.4] from the spec: ≥ 1.6× either way)
  expect(ratio).toBeGreaterThan(0.15);
  expect(ratio).toBeLessThan(0.4);
});

const PAN = (p: number) => `(bpm 120)\n(->> (seq :c4 :e4 :g4 :c5) (synth :saw) (decay 0.3) (pan ${p}))`;

test('L3: (pan -1) / (pan 1) put the energy on one side', async () => {
  const l = await playAndCapture(page, PAN(-1), { warmup: 1, seconds: 2 });
  const r = await playAndCapture(page, PAN(1), { warmup: 1, seconds: 2 });
  const L = rmsStereo(l.left, l.right);
  const R = rmsStereo(r.left, r.right);
  console.log('L3 pan -1', L, 'pan 1', R);
  // measured: panned side 0.037, other side 0 / 1.6e-9 (bound 10×; margin unbounded)
  expect(L.left).toBeGreaterThan(10 * L.right);
  expect(R.right).toBeGreaterThan(10 * R.left);
});

const DECAY = (d: number) => `(bpm 240)\n(->> (seq :c3 :_) (synth :saw) (decay ${d}))`;

test('L4: a long decay rings on 0.2–0.4 s after the onset, a short one does not', async () => {
  // bpm 240 → 1 s cycles, one note per cycle; capture 2 cycles, read 0.4 s after a note
  const short = await playAndCapture(page, DECAY(0.05), { warmup: 1.2, seconds: 2 });
  const long = await playAndCapture(page, DECAY(0.8), { warmup: 1.2, seconds: 2 });
  const sr = short.sampleRate;
  const s = rmsAt(fromStrongestOnset(mono(short), sr, 0.4), sr, 0.2, 0.4);
  const l = rmsAt(fromStrongestOnset(mono(long), sr, 0.4), sr, 0.2, 0.4);
  console.log('L4 short', s, 'long', l, 'ratio', l / Math.max(s, 1e-9));
  // measured: short 0, long 3.8e-3 … 1.1e-2 (floor 1e-3, ≥ 3.8×; ratio bound 5× over a 1e-6 floor)
  expect(l).toBeGreaterThan(1e-3);
  expect(l).toBeGreaterThan(5 * Math.max(s, 1e-6));
});

test('L5: after (stop) the engine is idle and nothing was dropped', async () => {
  await evalEditor(page, '(bpm 120)\n(->> (seq :c4 :e4 :g4 :c5) (synth :saw))');
  await expect.poll(() => page.evaluate(() => window.__REPULSE_APP__.playing())).toBe(true);
  await page.waitForTimeout(1000);
  const busy = await engineStats(page);
  console.log('L5 playing', busy);
  // measured: voices 2, pending 1 while playing; 0 / 0 within 2 s of (stop); no drops
  expect(busy.voices + busy.pending).toBeGreaterThan(0);
  await stopPlayback(page);
  const idle = await waitForIdleEngine(page, 2000);
  console.log('L5 idle', idle);
  expect(idle.queueCapDrops).toBe(0);
  expect(idle.voiceCapDrops).toBe(0);
  expect(idle.nonfiniteKills).toBe(0);
});

test('L6: 512 long notes per cycle steal voices at the cap without breaking playback', async () => {
  // QA6: at the 256-voice cap a new note steals the oldest released voice, which
  // fades out over 5 ms (before QA6 the new note was dropped).
  await evalEditor(page, '(bpm 120)\n(->> (fast 512 (seq :c4)) (synth :sine) (amp 0.01) (decay 4))');
  await expect.poll(() => page.evaluate(() => window.__REPULSE_APP__.playing())).toBe(true);
  await page.waitForTimeout(1500);
  const w = await captureLive(page, 1);
  const st = await engineStats(page);
  const jump = Math.max(maxJump(w.left), maxJump(w.right));
  console.log('L6 stats', st, 'rms', rms(mono(w)), 'max jump', jump);
  // measured: voices 256, voicesStolen ~458, voiceCapDrops 0, rms 0.041 (floor 1e-3,
  // 41×), max jump 0.002 (bound 0.5)
  expect(st.voices).toBeLessThanOrEqual(256);
  expect(st.voicesStolen).toBeGreaterThan(0);
  expect(st.voiceCapDrops).toBe(0);
  expect(st.nonfiniteKills).toBe(0);
  assertFinitePcm(w.left);
  assertFinitePcm(w.right);
  expect(rms(mono(w))).toBeGreaterThan(1e-3);
  expect(jump).toBeLessThanOrEqual(0.5);
  await stopPlayback(page);
  await expect.poll(() => page.evaluate(() => window.__REPULSE_APP__.playing())).toBe(false);
  await evalEditor(page, '(seq :bd)');
  await expect.poll(() => page.evaluate(() => window.__REPULSE_APP__.playing())).toBe(true);
});

test('L7: WASM voices (FM preset, pluck, oscillator) are finite and non-silent', async () => {
  for (const voice of [':epiano', ':harp', ':tri']) {
    // one note per 2 s; 3 s so the onset search range (capture minus the
    // 0.25 s read after the note) is longer than a period at any phase
    const w = await playAndCapture(page, `(bpm 120)\n(->> (seq :a3 :_) (synth ${voice}))`, { warmup: 0.3, seconds: 3 });
    const m = mono(w);
    console.log('L7', voice, 'rms', rms(m));
    // measured: epiano 0.10–0.12, harp 0.022–0.039, tri 0.030–0.045 (floor 0.005, ≥ 4×)
    expect(rms(m), voice).toBeGreaterThan(0.005);
    if (voice === ':tri') {
      const loud = fromStrongestOnset(m, w.sampleRate, 0.25).slice(idx(w.sampleRate, 0.05), idx(w.sampleRate, 0.25));
      const f = estimatePitch(loud, w.sampleRate, 80, 1000);
      console.log('L7 tri pitch', f);
      // measured: 220.0–220.3 Hz for :a3 = 220 Hz (bound ±5 %, ≥ 30× the error)
      expect(Math.abs(f / 220 - 1)).toBeLessThan(0.05);
    }
  }
});

const EP = (fx: string) => `(bpm 120)${fx}\n(->> (seq :c4 :_ :_ :_) (synth :epiano))`;

test('L8: the FM e-piano with a master reverb has a tail > 10× the dry tail (release #108)', async () => {
  // 2 s cycles, one note per cycle; the dry note is silent from ~1.0 s on, so
  // 1.3–1.95 s after the onset is tail only
  const dry = await playAndCapture(page, EP(''), { warmup: 2.3, seconds: 4 });
  const wet = await playAndCapture(page, EP('\n(master (fx :reverb 0.4))'), { warmup: 2.3, seconds: 4 });
  const sr = dry.sampleRate;
  const d = fromStrongestOnset(mono(dry), sr, 1.95);
  const wm = fromStrongestOnset(mono(wet), sr, 1.95);
  for (let t = 0; t < 2; t += 0.25) console.log('L8 profile', t, rmsAt(d, sr, t, t + 0.25), rmsAt(wm, sr, t, t + 0.25));
  const tDry = rmsAt(d, sr, 1.3, 1.95);
  const tWet = rmsAt(wm, sr, 1.3, 1.95);
  console.log('L8 tail dry', tDry, 'wet', tWet);
  // measured: dry tail 0, wet tail 5.2e-3 (floor 2e-3, 2.6×; ratio bound 10× over a 1e-6 floor)
  expect(tWet).toBeGreaterThan(2e-3);
  expect(tWet).toBeGreaterThan(10 * Math.max(tDry, 1e-6));
});

const FILT = (fx: string) => `(bpm 120)\n(->> (seq :c3 :e3 :g3 :c4) (synth :saw)${fx})`;

test('L9: a track (fx :filter 800) halves the spectral centroid', async () => {
  const open = await playAndCapture(page, FILT(''), { warmup: 0.5, seconds: 2 });
  const closed = await playAndCapture(page, FILT(' (fx :filter 800)'), { warmup: 0.5, seconds: 2 });
  const a = spectralCentroid(mono(open), open.sampleRate);
  const b = spectralCentroid(mono(closed), closed.sampleRate);
  console.log('L9 centroid open', a, 'filtered', b, 'ratio', b / a);
  // measured: 3635 Hz → 580 Hz, ratio 0.16 (bound 0.5, 3×)
  expect(b / a).toBeLessThan(0.5);
});

const SEND = (r: number) => `(bpm 120)\n(->> (seq :c4 :_ :_ :_) (synth :saw) (decay 0.1) (room ${r}) (size 0.9))`;

test('L10: an orbit reverb send leaves a tail on the live path; send 0 does not', async () => {
  const dry = await playAndCapture(page, SEND(0), { warmup: 2.3, seconds: 4 });
  const wet = await playAndCapture(page, SEND(0.8), { warmup: 2.3, seconds: 4 });
  const sr = dry.sampleRate;
  const d = fromStrongestOnset(mono(dry), sr, 1.5);
  const wm = fromStrongestOnset(mono(wet), sr, 1.5);
  for (let t = 0; t < 2; t += 0.25) console.log('L10 profile', t, rmsAt(d, sr, t, t + 0.25), rmsAt(wm, sr, t, t + 0.25));
  const tDry = rmsAt(d, sr, 0.5, 1.5);
  const tWet = rmsAt(wm, sr, 0.5, 1.5);
  console.log('L10 tail dry', tDry, 'wet', tWet);
  // measured: send 0 → 0, send 0.8 → 5.9e-3 (floor 2e-3, ~3×; ratio bound 10× over a 1e-6 floor)
  expect(tWet).toBeGreaterThan(2e-3);
  expect(tWet).toBeGreaterThan(10 * Math.max(tDry, 1e-6));
});

const LIM = (fx: string) => `(bpm 120)${fx}\n(->> (chord :major :c3) (synth :saw) (amp 1))`;

test('L11: the limiter plugin worklet holds its ceiling on the live output', async () => {
  // MST1: without the output stage, whose make-up gain comes after the plugin
  const raw = await playAndCapture(page, LIM('\n(master :limiter false)'), { warmup: 0.5, seconds: 2 });
  const lim = await playAndCapture(page, LIM('\n(master :limiter false (fx :limiter -12))'), { warmup: 0.5, seconds: 2 });
  const pRaw = Math.max(peakDb(raw.left), peakDb(raw.right));
  const pLim = Math.max(peakDb(lim.left), peakDb(lim.right));
  console.log('L11 peak raw', pRaw, 'limited', pLim);
  // measured: raw peak −6.3 dBFS (must clear the ceiling: bound −9), limited −12.0 dBFS
  // (bound ceiling + 1 dB from the spec)
  expect(pRaw).toBeGreaterThan(-9);
  expect(pLim).toBeLessThanOrEqual(-12 + 1);
});

const PARITY = `(bpm 120)
(track :kick (seq :bd :_ :bd :_))
(track :lead (->> (seq :_ :c4 :_ :g4) (synth :saw) (decay 0.15)))`;

test('L12: live and offline export of the same 2 tracks align in time and level', async () => {
  // 2 s cycles; the live capture is 2 whole cycles in steady state, the export
  // cycles 0–1 from silence.
  const live = await playAndCapture(page, PARITY, { warmup: 0.5, seconds: 4 });
  const off = await exportBuffer(page, `${PARITY}\n(export 2)`);
  const lm = mono(live);
  const om = mono(off);
  const lOn = circularOnsets(lm, live.sampleRate);
  const oOn = onsetIndices(om, off.sampleRate, 0.05, 0.2).map((i) => i / off.sampleRate);
  const period = lm.length / live.sampleRate;
  // align the first offline onset with the live onset that matches best
  let worst = Infinity;
  for (const anchor of lOn) {
    let w = 0;
    for (const t of oOn) {
      const want = (anchor + t - oOn[0]) % period;
      const d = Math.min(...lOn.map((l) => Math.min(Math.abs(l - want), period - Math.abs(l - want))));
      w = Math.max(w, d);
    }
    worst = Math.min(worst, w);
  }
  const db = 20 * Math.log10(rms(lm) / rms(om));
  console.log('L12 live', lOn, 'offline', oOn, 'worst offset', worst, 'level diff dB', db);
  // measured: 8 = 8 onsets, worst offset 2e-5 s (bound 15 ms), level diff 0.03 dB (bound ±3 dB)
  expect(lOn.length).toBe(oOn.length);
  expect(worst).toBeLessThan(0.015);
  expect(Math.abs(db)).toBeLessThan(3);
});
