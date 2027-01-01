import { expect, type Page, test } from './helpers/coverage';
import {
  assertFinitePcm,
  countOnsets,
  estimatePitch,
  goertzel,
  mixMono,
  rms,
  rmsStereo,
  tailRms,
  toDb,
} from './helpers/audio-analysis';

type RenderResult = {
  sampleRate: number;
  channels: number;
  length: number;
  duration: number;
  backend: string;
  left: number[];
  right: number[];
};

declare global {
  interface Window {
    __REPULSE_TEST_READY__?: boolean;
    __REPULSE_TEST__?: {
      backend(): string;
      reset(): boolean;
      renderOffline(code: string, cycles?: number, options?: unknown): Promise<RenderResult>;
    };
  }
}

const NON_SILENT_RMS = 0.001;
const SILENCE_RMS = 0.0002;

async function render(page: Page, code: string, cycles = 1): Promise<RenderResult> {
  return test.step(`render ${code}`, async () =>
    page.evaluate(
      async ({ src, n }) => window.__REPULSE_TEST__!.renderOffline(src, n),
      { src: code, n: cycles },
    ));
}

test.beforeEach(async ({ page }) => {
  await page.goto('/test-harness.html');
  await expect
    .poll(() => page.evaluate(() => Boolean(window.__REPULSE_TEST_READY__)))
    .toBe(true);
  await page.evaluate(() => window.__REPULSE_TEST__!.reset());
});

test('harness reports offline-js backend', { tag: '@cross' }, async ({ page }) => {
  const backend = await page.evaluate(() => window.__REPULSE_TEST__!.backend());
  expect(backend).toBe('offline-js');
});

test('pure kick renders non-silent finite audio', { tag: '@cross' }, async ({ page }) => {
  const result = await render(page, '(pure :bd)');
  const mono = mixMono(result.left, result.right);
  assertFinitePcm(result.left);
  assertFinitePcm(result.right);
  expect(result.backend).toBe('offline-js');
  expect(rms(mono)).toBeGreaterThan(NON_SILENT_RMS);
});

test('basic sequence has four onsets', { tag: '@cross' }, async ({ page }) => {
  const result = await render(page, '(seq :bd :sd :hh :sd)');
  const mono = mixMono(result.left, result.right);
  expect(countOnsets(mono, result.sampleRate)).toBe(4);
});

test('fast doubles a two-step sequence to four onsets', { tag: '@cross' }, async ({ page }) => {
  const result = await render(page, '(fast 2 (seq :bd :sd))');
  const mono = mixMono(result.left, result.right);
  expect(countOnsets(mono, result.sampleRate)).toBe(4);
});

test('amp lowers rendered RMS', { tag: '@cross' }, async ({ page }) => {
  const full = await render(page, '(pure :c4)');
  const half = await render(page, '(amp 0.5 (pure :c4))');
  expect(rms(mixMono(half.left, half.right))).toBeLessThan(
    rms(mixMono(full.left, full.right)) * 0.75,
  );
});

test('right pan is right-heavy', { tag: '@cross' }, async ({ page }) => {
  const result = await render(page, '(pan 1.0 (pure :c4))');
  const stereo = rmsStereo(result.left, result.right);
  expect(stereo.right).toBeGreaterThan(stereo.left * 5);
});

test('left pan is left-heavy', { tag: '@cross' }, async ({ page }) => {
  const result = await render(page, '(pan -1.0 (pure :c4))');
  const stereo = rmsStereo(result.left, result.right);
  expect(stereo.left).toBeGreaterThan(stereo.right * 5);
});

test('stack renders mixed non-silent audio', { tag: '@cross' }, async ({ page }) => {
  const result = await render(page, '(stack (pure :bd) (pure :c4))');
  expect(rms(mixMono(result.left, result.right))).toBeGreaterThan(NON_SILENT_RMS);
});

test('short decay returns to silence', { tag: '@cross' }, async ({ page }) => {
  const result = await render(page, '(decay 0.1 (pure :c4))');
  const mono = mixMono(result.left, result.right);
  expect(tailRms(mono, result.sampleRate, 0.25)).toBeLessThan(SILENCE_RMS);
});

test('rests render silence', { tag: '@cross' }, async ({ page }) => {
  const result = await render(page, '(seq :_ :_ :_ :_)');
  const mono = mixMono(result.left, result.right);
  assertFinitePcm(mono);
  expect(rms(mono)).toBeLessThan(SILENCE_RMS);
});

// TL1: only event onsets trigger sound. A whole that crosses a cycle boundary is
// returned as two fragments; before TL1 both fragments were played.
test('slow 4 triggers each step once, not once per cycle', { tag: '@cross' }, async ({ page }) => {
  const result = await render(page, '(slow 4 (seq :bd :sd))', 4);
  const mono = mixMono(result.left, result.right);
  expect(countOnsets(mono, result.sampleRate)).toBe(2);
});

test('late 1/2 of a pure kick triggers once per cycle', { tag: '@cross' }, async ({ page }) => {
  const result = await render(page, '(late 1/2 (pure :bd))', 2);
  const mono = mixMono(result.left, result.right);
  expect(countOnsets(mono, result.sampleRate)).toBe(2);
});

// TL2: a bare continuous signal has no onsets, so it renders silence without error.
test('bare sine signal renders silence without throwing', { tag: '@cross' }, async ({ page }) => {
  const result = await render(page, 'sine');
  const mono = mixMono(result.left, result.right);
  assertFinitePcm(mono);
  expect(rms(mono)).toBeLessThan(SILENCE_RMS);
});

test('pan sine2 over eight hats has eight onsets', { tag: '@cross' }, async ({ page }) => {
  const result = await render(page, '(pan sine2 (fast 8 (seq :hh)))');
  const mono = mixMono(result.left, result.right);
  expect(rms(mono)).toBeGreaterThan(NON_SILENT_RMS);
  expect(countOnsets(mono, result.sampleRate)).toBe(8);
});

// TL3: structure combinators
test('struct "t ~ t t" over a pure kick has three onsets', { tag: '@cross' }, async ({ page }) => {
  const result = await render(page, '(struct "t ~ t t" (pure :bd))');
  const mono = mixMono(result.left, result.right);
  expect(countOnsets(mono, result.sampleRate)).toBe(3);
});

test('euclidean 3 8 has three onsets', { tag: '@cross' }, async ({ page }) => {
  const result = await render(page, '(euclidean 3 8 :bd)');
  const mono = mixMono(result.left, result.right);
  expect(countOnsets(mono, result.sampleRate)).toBe(3);
});

test('ply 2 doubles a two-step sequence to four onsets', { tag: '@cross' }, async ({ page }) => {
  const result = await render(page, '(ply 2 (seq :bd :sd))');
  const mono = mixMono(result.left, result.right);
  expect(countOnsets(mono, result.sampleRate)).toBe(4);
});

// TL3b: zoom, compress & structure extras
test('compress 1/4 3/4 over a two-step sequence has two onsets', { tag: '@cross' }, async ({ page }) => {
  const result = await render(page, '(compress 1/4 3/4 (seq :bd :sd))');
  const mono = mixMono(result.left, result.right);
  expect(countOnsets(mono, result.sampleRate)).toBe(2);
});

test('hurry 2 over a two-step sequence has four onsets', { tag: '@cross' }, async ({ page }) => {
  const result = await render(page, '(hurry 2 (seq :bd :sd))');
  const mono = mixMono(result.left, result.right);
  expect(countOnsets(mono, result.sampleRate)).toBe(4);
});

test('stitch "t f t t" over bd/sd has four onsets', { tag: '@cross' }, async ({ page }) => {
  const result = await render(page, '(stitch "t f t t" (pure :bd) (pure :sd))');
  const mono = mixMono(result.left, result.right);
  expect(countOnsets(mono, result.sampleRate)).toBe(4);
});

// TL4: randomness & conditionals (deterministic, so onset counts are exact)
for (const [name, code, expected] of [
  // :cp is a multi-burst clap that the simple onset detector counts as 2, so :bd :sd :hh :bd is used
  ['shuffle 4 plays all four steps once', '(shuffle 4 (seq :bd :sd :hh :bd))', 4],
  ['mini-notation ? is deterministic: bd*4? has one onset', '(~ "bd*4?")', 1],
  ['mini-notation | picks one alternative per cycle', '(~ "[bd bd] | sd")', 2],
  ['segment 4 (choose ...) samples four onsets', '(segment 4 (choose [:bd :sd]))', 4],
] as [string, string, number][]) {
  test(`TL4 ${name}`, { tag: '@cross' }, async ({ page }) => {
    const result = await render(page, code);
    const mono = mixMono(result.left, result.right);
    expect(countOnsets(mono, result.sampleRate)).toBe(expected);
  });
}

// TL4b: pick & fix (deterministic; :cp avoided, it counts as 2 onsets)
for (const [name, code, expected] of [
  ['pick-out gives one onset per index step', '(pick-out [:bd :sd :hh :sd] "0 1 2 3")', 4],
  ['inhabit squeezes a cycle into each step', '(inhabit {:a (seq :bd :sd) :b :hh} "a b")', 3],
  ['fix speeds up only the matching kick', '(fix (fast 2) {:s :bd} (seq :hh :bd))', 3],
  ['pick with plain values plays once per cycle (K7)', '(pick [:bd :sd] "0 1")', 1],
] as [string, string, number][]) {
  test(`TL4b ${name}`, { tag: '@cross' }, async ({ page }) => {
    const result = await render(page, code);
    const mono = mixMono(result.left, result.right);
    expect(countOnsets(mono, result.sampleRate)).toBe(expected);
  });
}

// TL5: layering, pitch & harmony — note keywords from scale/chord/voicing reach the audio path
for (const [name, code, expected] of [
  // Sine notes need a short decay so consecutive notes are separated by silence
  ['scale :minor :c4 (seq 0 2 4 7) has four onsets', '(decay 0.05 (scale :minor :c4 (seq 0 2 4 7)))', 4],
  ['arp :up (chord "Cm7") has four onsets', '(decay 0.05 (arp :up (chord "Cm7")))', 4],
  // :bd instead of :cp (a multi-burst clap the detector counts as 2)
  ['echo 3 1/8 0.6 (seq :bd) has three onsets', '(echo 3 1/8 0.6 (seq :bd))', 3],
  // the 4 simultaneous tones of each voiced chord are one onset to the detector (12 events, 3 onsets)
  ['voicing of Dm7 G7 C^7 has three chord onsets', '(decay 0.05 (voicing (seq "Dm7" "G7" "C^7")))', 3],
] as [string, string, number][]) {
  test(`TL5 ${name}`, { tag: '@cross' }, async ({ page }) => {
    const result = await render(page, code);
    const mono = mixMono(result.left, result.right);
    expect(countOnsets(mono, result.sampleRate)).toBe(expected);
  });
}

// Ratio of first-difference RMS to RMS — rises with high-frequency content.
function brightness(buffer: number[], sampleRate: number, from: number, to: number): number {
  const slice = buffer.slice(Math.floor(from * sampleRate), Math.floor(to * sampleRate));
  const diff = slice.slice(1).map((v, i) => v - slice[i]);
  return rms(diff) / rms(slice);
}

// Phase P bus example: a 1 Hz LFO on a control bus sweeps a lowpass cutoff
// between 2900 Hz (t = 0.25 s) and 100 Hz (t = 0.75 s).
const wobble = (cutoff: string) => `
(bus :lfo :control)
(defsynth lfo-sine [] (out :lfo (sin 1)))
(defsynth wobble [freq]
  (->> (saw freq)
       (lpf ${cutoff})
       (env-asr 0.01 1.0 0.5)))
(stack (seq :lfo-sine) (synth :wobble (pure 110)))`;

test('bus LFO modulates a defsynth filter cutoff', { tag: '@cross' }, async ({ page }) => {
  const result = await render(page, wobble('(+ 1500 (* 1400 (in :lfo)))'));
  const mono = mixMono(result.left, result.right);
  assertFinitePcm(mono);
  const open = brightness(mono, result.sampleRate, 0.15, 0.35);
  const closed = brightness(mono, result.sampleRate, 0.65, 0.85);
  expect(open).toBeGreaterThan(closed * 3);
});

test('static cutoff control: brightness stays level', { tag: '@cross' }, async ({ page }) => {
  const result = await render(page, wobble('1500'));
  const mono = mixMono(result.left, result.right);
  const open = brightness(mono, result.sampleRate, 0.15, 0.35);
  const closed = brightness(mono, result.sampleRate, 0.65, 0.85);
  expect(open / closed).toBeGreaterThan(0.8);
  expect(open / closed).toBeLessThan(1.25);
});

// Regression: the scheduler plans a whole cycle ahead, so a defsynth note can
// start a second or more after play-synth! is called. Its cleanup timer used to
// count from the call instead of the note start and disconnected the voice
// before it sounded (second note of (synth :dark (seq :c3 :g3)) missing).
// Offline rendering finishes before any wall-clock timer fires, so this needs
// a real-time AudioContext.
test('defsynth: a note scheduled 1 s ahead still sounds', { tag: '@cross' }, async ({ page }) => {
  await page.evaluate(() =>
    window.__REPULSE_TEST__!.renderOffline(
      '(defsynth dark [freq] (->> (saw freq) (lpf 800) (env-perc 0.01 0.4)))\n(pure :_)',
    ));
  const peak = await page.evaluate(async () => {
    const g = window as unknown as Record<string, any>;
    const cljs = g.cljs.core;
    const synth = g.repulse.synth;
    const ac = new AudioContext();
    await ac.resume();
    const analyser = ac.createAnalyser();
    analyser.fftSize = 2048;
    analyser.connect(ac.destination);
    const def = synth.lookup_synth(cljs.keyword('dark'));
    const params = cljs.PersistentArrayMap.fromArray([cljs.keyword('freq'), 196], true);
    const start = ac.currentTime + 1.0;
    synth.play_synth_BANG_(ac, start, def, params, analyser);
    const buf = new Float32Array(analyser.fftSize);
    let max = 0;
    while (ac.currentTime < start + 0.3) {
      await new Promise((r) => setTimeout(r, 20));
      if (ac.currentTime < start) continue;
      analyser.getFloatTimeDomainData(buf);
      for (const v of buf) max = Math.max(max, Math.abs(v));
    }
    await ac.close();
    return max;
  });
  expect(peak).toBeGreaterThan(0.05);
});

// ── Phase SYN6 (JS fallback: native oscillators and the kit fallback table) ──

const seg1 = (x: number[], rate: number, from: number, to: number) =>
  x.slice(Math.round(from * rate), Math.round(to * rate));

function correlation(l: number[], r: number[]): number {
  let lr = 0;
  let ll = 0;
  let rr = 0;
  for (let i = 0; i < l.length; i += 1) {
    lr += l[i] * r[i];
    ll += l[i] * l[i];
    rr += r[i] * r[i];
  }
  return lr / Math.sqrt(ll * rr);
}

test('SYN6 triangle voice: four onsets, 3rd harmonic 15–23 dB down', { tag: '@cross' }, async ({ page }) => {
  const res = await render(page, '(->> (seq :c4 :c4 :c4 :c4) (synth :tri) (decay 0.3))');
  const x = mixMono(res.left, res.right);
  expect(countOnsets(x, res.sampleRate, { minGapSeconds: 0.45 })).toBe(4);
  const w = seg1(x, res.sampleRate, 0.05, 0.45);
  const d = toDb(goertzel(w, res.sampleRate, 261.63) / goertzel(w, res.sampleRate, 784.88));
  console.log('tri 3rd harmonic dB below', d);
  expect(d).toBeGreaterThanOrEqual(15);
  expect(d).toBeLessThanOrEqual(23);
});

test('SYN6 supersaw is wide; spread 0 is mono', { tag: '@cross' }, async ({ page }) => {
  const wide = await render(page, '(->> (seq :a3) (synth :supersaw))');
  const cw = correlation(seg1(wide.left, wide.sampleRate, 0.05, 1), seg1(wide.right, wide.sampleRate, 0.05, 1));
  const mono = await render(page, '(->> (seq :a3) (synth :supersaw) (spread 0))');
  const cm = correlation(seg1(mono.left, mono.sampleRate, 0.05, 1), seg1(mono.right, mono.sampleRate, 0.05, 1));
  console.log('supersaw L/R correlation', cw, cm);
  expect(cw).toBeLessThan(0.95);
  expect(cm).toBeGreaterThan(0.999);
});

test('SYN6 (synth :noise pat) plays noise on notes, nothing on rests', { tag: '@cross' }, async ({ page }) => {
  const res = await render(page, '(->> (seq :c4 :_ :c4 :_) (synth :noise))');
  const x = mixMono(res.left, res.right);
  expect(countOnsets(x, res.sampleRate, { minGapSeconds: 0.45 })).toBe(2);
  const w = seg1(x, res.sampleRate, 0, 0.1);
  let diff = 0;
  let pow = 0;
  for (let i = 1; i < w.length; i += 1) {
    diff += (w[i] - w[i - 1]) ** 2;
    pow += w[i] ** 2;
  }
  console.log('noise diff ratio', diff / pow);
  expect(diff / pow).toBeGreaterThan(1);
});

test('SYN6 kit voices without samples: four non-silent onsets', { tag: '@cross' }, async ({ page }) => {
  const res = await render(page, '(seq :bd :cp :lt :hh)');
  const x = mixMono(res.left, res.right);
  // Steps are 0.5 s apart; the toms ring 0.55 s.
  expect(countOnsets(x, res.sampleRate, { minGapSeconds: 0.45 })).toBe(4);
  expect(rms(x)).toBeGreaterThan(NON_SILENT_RMS);
});

// Default-kit decision (2026-11-21): bare kit names play the synth kit even
// when a sample bank of that name exists; (bank :dirt) restores the sample.
test('SYN6 synth kit is the default; (bank :dirt) plays the bd sample', { tag: '@cross' }, async ({ page }) => {
  await page.evaluate(() =>
    (window.__REPULSE_TEST__ as unknown as { registerTestSample(b: string, k: string): string })
      .registerTestSample('bd', 'tone'));
  const setBank = (p: string | null) =>
    page.evaluate((x) =>
      (window.__REPULSE_TEST__ as unknown as { setBankPrefix(p: string | null): boolean }).setBankPrefix(x), p);
  const analyse = async (code: string) => {
    const res = await render(page, code);
    const w = seg1(mixMono(res.left, res.right), res.sampleRate, 0, 0.4);
    const lowPeak = Math.max(...[40, 50, 60, 80, 100, 150].map((f) => goertzel(w, res.sampleRate, f)));
    return { low: lowPeak, a440: goertzel(w, res.sampleRate, 440) };
  };
  await setBank('dirt');
  const sample = await analyse('(seq :bd)');
  const direct = await analyse('(seq :synth_bd)');
  await setBank(null);
  const kit = await analyse('(seq :bd)');
  await setBank('synth');
  const explicit = await analyse('(seq :bd)');
  await setBank(null);
  console.log('bd under (bank :dirt)', sample, 'default', kit, '(bank :synth)', explicit, ':synth_bd', direct);
  expect(sample.a440).toBeGreaterThan(sample.low);
  for (const r of [kit, explicit, direct]) {
    expect(r.low).toBeGreaterThan(r.a440);
    expect(toDb(sample.a440 / r.a440)).toBeGreaterThanOrEqual(20);
  }
});

test('SYN6 glide slides from the previous note', { tag: '@cross' }, async ({ page }) => {
  const pitchAt = async (code: string, from: number, to: number) => {
    const res = await render(page, code);
    return estimatePitch(seg1(mixMono(res.left, res.right), res.sampleRate, from, to), res.sampleRate, 100, 400);
  };
  const gl = await pitchAt('(->> (seq :c3 :c4) (synth :saw) (decay 0.3) (glide 0.1))', 1.04, 1.06);
  const none = await pitchAt('(->> (seq :c3 :c4) (synth :saw) (decay 0.3) (glide 0))', 1.04, 1.1);
  console.log('glide pitch 50 ms after onset', gl, 'without glide', none);
  expect(gl).toBeGreaterThan(131);
  expect(gl).toBeLessThan(262);
  expect(Math.abs(none / 261.63 - 1)).toBeLessThanOrEqual(0.01);
});
