import { expect, type Page, test } from './helpers/coverage';
import { routeTestSamples } from './helpers/test-samples';

// Phase DEMO1 — the ten song demos.
//  D-H1–D-H8: music-theory assertions on the events the code really produces
//             (TEST1 harness, songEvents — no audio).
//  D-H9:      every song has events in its last section and none after its end;
//             loaded in the app, no demo reports an unknown sound or voice.
//  D-L1:      levels of one representative 8-bar window per song, rendered through
//             the EXP1 offline export path (WASM voices, per-track and master fx):
//             no clipping, no NaN, RMS within ±4 dB of the median of all ten.
//             No network: sample manifests come from the local test fixture, so the
//             sampled break of :lofi is a stand-in tone there. Re-run (and
//             re-balance) when MST1 changes the master stage.
//  D-L2:      (demo :sunrise) opens a four-buffer project; (demo :blues) after it
//             leaves only main.

type SongEvent = { track: string; value: unknown; wholeStart: number; wholeEnd: number };
type Template = { kind: string; bpm: number; code?: string; buffers?: [string, string][] };

declare global {
  interface Window {
    __REPULSE_TEST__: any;
    __REPULSE_TEST_READY__?: boolean;
    __REPULSE_APP__: any;
    __REPULSE_EDITOR__: any;
    __REPULSE_BUFFERS__: any;
  }
}

const SONGS: Record<string, { bars: number; loop?: true; window: [number, number] }> = {
  nocturne: { bars: 40, window: [12, 20] },  // second A
  anthem:   { bars: 68, window: [56, 64] },  // last chorus, in A
  canon:    { bars: 44, window: [12, 20] },  // all three voices
  bossa:    { bars: 60, window: [36, 44] },  // second A
  blues:    { bars: 50, window: [36, 44] },  // last head
  cinema:   { bars: 40, window: [24, 32] },  // climax
  aurora:   { bars: 385, loop: true, window: [16, 24] },
  lofi:     { bars: 36, window: [24, 32] },  // loop B
  odyssey:  { bars: 60, window: [36, 44] },  // A′ in 7/8
  sunrise:  { bars: 96, window: [56, 64] },  // the drop
};

// ── Pitch helpers ──────────────────────────────────────────────────────────────
const LETTER: Record<string, number> = { c: 0, d: 2, e: 4, f: 5, g: 7, a: 9, b: 11 };

/** MIDI number of a note value (":cs4", {note: ":eb5"} …), or null for drums/rests. */
function midi(v: unknown): number | null {
  const s = typeof v === 'string' ? v : (v as { note?: unknown } | null)?.note;
  if (typeof s !== 'string') return null;
  const m = /^:([a-g])(s|b)?(-?\d+)$/.exec(s);
  if (!m) return null;
  return 12 * (Number(m[3]) + 1) + LETTER[m[1]] + (m[2] === 's' ? 1 : m[2] === 'b' ? -1 : 0);
}
const pc = (v: unknown) => { const n = midi(v); return n === null ? null : ((n % 12) + 12) % 12; };
const pitched = (evs: SongEvent[]) => evs.filter((e) => midi(e.value) !== null);
const inBar = (evs: SongEvent[], bar: number) =>
  evs.filter((e) => e.wholeStart >= bar - 1e-9 && e.wholeStart < bar + 1 - 1e-9);
const ofTrack = (evs: SongEvent[], ...tracks: string[]) => evs.filter((e) => tracks.includes(e.track));
const ROOT: Record<string, number> = { C: 0, D: 2, E: 4, F: 5, G: 7, A: 9, B: 11 };
function chordRoot(sym: string) {
  return (ROOT[sym[0]] + (sym[1] === '#' ? 1 : sym[1] === 'b' ? -1 : 0) + 12) % 12;
}

// ── Harness (TEST1) ────────────────────────────────────────────────────────────
async function harness(page: Page) {
  await page.goto('/test-harness.html');
  await expect.poll(() => page.evaluate(() => Boolean(window.__REPULSE_TEST_READY__))).toBe(true);
  await page.evaluate(() => window.__REPULSE_TEST__.reset());
}

/** The demo's code for the harness: a project's used buffers first, then main
 *  (the harness has no buffers; its (use …) does nothing). */
async function demoCode(page: Page, name: string): Promise<string> {
  const t: Template = await page.evaluate((n) => window.__REPULSE_TEST__.demos()[n], name);
  if (t.code) return t.code;
  const bufs = t.buffers!;
  return [...bufs.slice(1), bufs[0]].map(([, c]) => c).join('\n');
}

async function songEvents(page: Page, name: string, from: number, to: number): Promise<SongEvent[]> {
  const code = await demoCode(page, name);
  return page.evaluate(([c, f, t]) => window.__REPULSE_TEST__.songEvents(c, f, t),
                       [code, from, to] as const);
}

test.describe('song demos — harmony and form (harness)', () => {
  test.beforeEach(async ({ page }) => harness(page));

  test('D-H1 :nocturne — bass follows the ii–V–I chart, every dominant has its 13th', async ({ page }) => {
    const intro = 'Dbmaj9 Bbm11 Ebm9 Ab13';
    const a = 'Ebm9 Ab13 Dbmaj9 Bbm11 Abm9 Db13 Gbmaj9 Bb13';
    const b = 'F#m9 B13 Emaj9 E6 Ebm9 D13 Dbmaj9 Bb13';
    const outro = 'Ebm9 D13 Dbmaj9 Dbmaj9';
    const chart = [intro, a, a, b, a, outro].join(' ').split(' ');
    expect(chart).toHaveLength(40);
    const evs = await songEvents(page, 'nocturne', 0, 40);
    // the first A (bars 5–12, 0-based 4–11): the bass plays each chord's root on beat 1
    for (let bar = 4; bar < 12; bar++) {
      const first = ofTrack(inBar(evs, bar), ':bass')[0];
      expect(first.wholeStart, `bar ${bar}`).toBeCloseTo(bar, 6);
      expect(pc(first.value), `bar ${bar} ${chart[bar]}`).toBe(chordRoot(chart[bar]));
    }
    // every 13 chord in the keys contains its 13th (root + 9 semitones)
    let dominants = 0;
    chart.forEach((sym, bar) => {
      if (!sym.endsWith('13')) return;
      dominants++;
      const pcs = new Set(ofTrack(inBar(evs, bar), ':keys').map((e) => pc(e.value)));
      expect(pcs.has((chordRoot(sym) + 9) % 12), `bar ${bar} ${sym} has its 13th`).toBe(true);
    });
    expect(dominants).toBeGreaterThanOrEqual(10);
    // the tritone sub: E♭ → D → D♭ in the bass of the B part (bars 24–26)
    expect([24, 25, 26].map((bar) => pc(ofTrack(inBar(evs, bar), ':bass')[0].value))).toEqual([3, 2, 1]);
  });

  test('D-H2 :anthem — last chorus = first chorus up a whole step; ♭VI and ♭VII in the pre', async ({ page }) => {
    const evs = await songEvents(page, 'anthem', 0, 68);
    const multiset = (from: number, shift: number) =>
      pitched(evs.filter((e) => e.wholeStart >= from && e.wholeStart < from + 8))
        .map((e) => ((pc(e.value)! + shift) % 12))
        .sort((x, y) => x - y);
    const first = multiset(16, 2);
    expect(first.length).toBeGreaterThan(300);
    expect(multiset(56, 0)).toEqual(first);
    // pre-chorus (bars 12–15: C D E♭ F): the pad plays an E♭ and an F major triad
    const padPcs = (bar: number) => new Set(ofTrack(inBar(evs, bar), ':pad').map((e) => pc(e.value)));
    expect(padPcs(14)).toEqual(new Set([3, 7, 10]));   // E♭ G B♭
    expect(padPcs(15)).toEqual(new Set([5, 9, 0]));    // F A C
    // the bridge ends on F – G, then the last chorus starts on A
    expect(pc(ofTrack(inBar(evs, 56), ':bass')[0].value)).toBe(9);
  });

  test('D-H3 :canon — voice 2 is voice 1 two bars later, voice 3 four bars later', async ({ page }) => {
    const evs = await songEvents(page, 'canon', 4, 24);
    const key = (e: SongEvent, shift = 0) => `${String(e.value)}@${(e.wholeStart - shift).toFixed(6)}`;
    const v1 = new Set(ofTrack(evs, ':v1').map((e) => key(e)));
    const canon = (t: string) => ofTrack(evs, t).filter((e) => e.wholeStart >= 8);
    expect(canon(':v2').length).toBeGreaterThan(50);
    expect(canon(':v3').length).toBeGreaterThan(50);
    for (const e of canon(':v2')) expect(v1.has(key(e, 2)), key(e)).toBe(true);
    for (const e of canon(':v3')) expect(v1.has(key(e, 4)), key(e)).toBe(true);
    // the voices enter one after the other
    expect(Math.min(...ofTrack(evs, ':v1').map((e) => e.wholeStart))).toBe(4);
    expect(Math.min(...ofTrack(evs, ':v2').map((e) => e.wholeStart))).toBe(6);
    expect(Math.min(...ofTrack(evs, ':v3').map((e) => e.wholeStart))).toBe(8);
  });

  test('D-H4 :blues — 12-bar roots with quick change and turnaround; solos in E blues', async ({ page }) => {
    const evs = await songEvents(page, 'blues', 0, 48);
    const roots = Array.from({ length: 12 }, (_, bar) => pc(ofTrack(inBar(evs, bar), ':bass')[0].value));
    const E = 4, A = 9, B = 11;
    expect(roots).toEqual([E, A, E, E, A, A, E, E, B, A, E, B]);
    const blues = new Set([4, 7, 9, 10, 11, 2]);   // E G A B♭ B D
    const solo = ofTrack(evs, ':sax-solo', ':trp-solo');
    expect(solo.length).toBeGreaterThan(80);
    for (const e of solo) expect(blues.has(pc(e.value)!), String(e.value)).toBe(true);
    expect(ofTrack(evs, ':sax-solo').every((e) => e.wholeStart >= 12 && e.wholeStart < 24)).toBe(true);
  });

  test('D-H5 :cinema — the final chord is D major (F♯), no F♮ in the last section', async ({ page }) => {
    const evs = pitched(await songEvents(page, 'cinema', 36, 40));
    expect(evs.length).toBeGreaterThan(10);
    expect(evs.some((e) => pc(e.value) === 5), 'no F natural').toBe(false);
    const lastBar = inBar(evs, 39);
    expect(new Set(lastBar.map((e) => pc(e.value)))).toEqual(new Set([2, 6, 9]));   // D F♯ A
  });

  test('D-H6 :odyssey — 7/8 grid (2+2+3) in A, 5/4 grid in B', async ({ page }) => {
    const evs = await songEvents(page, 'odyssey', 0, 60);
    const steps = (bar: number, n: number, tracks: string[]) =>
      ofTrack(inBar(evs, bar), ...tracks).map((e) => (e.wholeStart - bar) * n);
    for (const bar of [4, 10, 40]) {
      const s = steps(bar, 7, [':kick7', ':snare7', ':hats7']);
      expect(s.length).toBe(10);
      for (const x of s) expect(Math.abs(x - Math.round(x)), `bar ${bar} step ${x}`).toBeLessThan(1e-6);
      // accents of 2+2+3: kick on 0 and 2/7, snare on 4/7
      expect(steps(bar, 7, [':kick7', ':snare7']).map(Math.round).sort()).toEqual([0, 2, 4]);
    }
    for (const bar of [20, 28]) {
      const s = steps(bar, 5, [':kick5', ':snare5', ':hats5']);
      expect(s.length).toBe(9);
      for (const x of s) expect(Math.abs(x - Math.round(x)), `bar ${bar} step ${x}`).toBeLessThan(1e-6);
    }
  });

  test('D-H7 :aurora — no repeated 8-bar window in 64 bars, every note in D Lydian', async ({ page }) => {
    const evs = await songEvents(page, 'aurora', 0, 64);
    const lydian = new Set([2, 4, 6, 8, 9, 11, 1]);   // D E F♯ G♯ A B C♯
    const notes = pitched(evs);
    expect(notes.length).toBeGreaterThan(100);
    for (const e of notes) expect(lydian.has(pc(e.value)!), String(e.value)).toBe(true);
    const windows = new Set<string>();
    for (let w = 0; w + 8 <= 64; w++) {
      const sig = notes.filter((e) => e.wholeStart >= w && e.wholeStart < w + 8)
        .map((e) => `${e.track}${String(e.value)}@${(e.wholeStart - w).toFixed(4)}`).sort().join('|');
      expect(windows.has(sig), `window at bar ${w} repeats an earlier one`).toBe(false);
      windows.add(sig);
    }
  });

  test('D-H8 :sunrise — the project evaluates; drop roots A F C G; the build cutoff rises', async ({ page }) => {
    const evs = await songEvents(page, 'sunrise', 0, 96);
    const roots = [56, 58, 60, 62].map((bar) => pc(ofTrack(inBar(evs, bar), ':bass')[0].value));
    expect(roots).toEqual([9, 5, 0, 7]);   // A F C G
    // the builds: the bass is the E pedal
    expect(new Set(ofTrack(evs.filter((e) => e.wholeStart >= 8 && e.wholeStart < 24), ':pedal')
      .map((e) => pc(e.value)))).toEqual(new Set([4]));
    const lpf = ofTrack(evs.filter((e) => e.wholeStart >= 8 && e.wholeStart < 24), ':arp')
      .map((e) => (e.value as { lpf: number }).lpf);
    expect(lpf.length).toBeGreaterThan(200);
    for (let i = 1; i < lpf.length; i++) expect(lpf[i]).toBeGreaterThanOrEqual(lpf[i - 1]);
    expect(lpf[lpf.length - 1] / lpf[0]).toBeGreaterThan(10);
  });

  test('D-H9 every song demo: events in its last section, none after its end, 1:30–3:00', async ({ page }) => {
    for (const [name, { bars, loop }] of Object.entries(SONGS)) {
      const t: Template = await page.evaluate((n) => window.__REPULSE_TEST__.demos()[n], name);
      expect(t.kind, name).toBe('song');
      const secs = (bars * 240) / t.bpm;
      if (!loop) {
        expect(secs, `${name} lasts ${secs.toFixed(0)} s`).toBeGreaterThanOrEqual(90);
        expect(secs, `${name} lasts ${secs.toFixed(0)} s`).toBeLessThanOrEqual(180);
        const evs = await songEvents(page, name, bars - 4, bars + 4);
        expect(evs.some((e) => e.wholeStart >= bars - 4 && e.wholeStart < bars), `${name} last bars`).toBe(true);
        expect(evs.filter((e) => e.wholeStart >= bars - 1e-9), `${name} after the end`).toEqual([]);
      } else {
        // :aurora loops: its last bars sound, and bar `bars` is bar 0 again
        const evs = await songEvents(page, name, bars - 2, bars + 1);
        expect(evs.some((e) => e.wholeStart < bars)).toBe(true);
        expect(evs.some((e) => e.wholeStart >= bars)).toBe(true);
      }
    }
  });
});

// ── App: loading, warnings, levels, projects ───────────────────────────────────
const output = (page: Page) => page.locator('#output');

/** The app with the sample manifests served by the local fixture (the banks :lofi
 *  uses) and the live WASM backend up. */
async function openApp(page: Page) {
  await routeTestSamples(page, ['breaks125', 'hh']);
  await page.addInitScript(() => { try { localStorage.clear(); } catch { /* ignore */ } });
  await page.setViewportSize({ width: 1280, height: 800 });
  await page.goto('/');
  await page.waitForFunction(() => !!window.__REPULSE_EDITOR__ && !!window.__REPULSE_APP__);
  await expect.poll(() => page.evaluate(() => window.__REPULSE_APP__.audioBackend()), { timeout: 15_000 })
    .toBe('audioworklet+wasm');
}

async function loadDemo(page: Page, name: string) {
  await page.evaluate((n) => window.__REPULSE_APP__.evaluate(`(demo :${n})`), name);
  await expect(output(page)).toContainText('song:', { timeout: 10_000 });
}

test('D-H9 every song demo loads in the app without an unknown sound, voice or error', async ({ page }) => {
  test.setTimeout(120_000);
  const errors: string[] = [];
  page.on('pageerror', (e) => errors.push(e.message));
  await openApp(page);
  for (const name of Object.keys(SONGS)) {
    await loadDemo(page, name);
    // the unknown-sound check waits for the sample manifests, then appends to the output
    await page.waitForTimeout(500);
    const text = (await output(page).textContent()) ?? '';
    expect(text, name).not.toMatch(/unknown sound|unknown synth voice|^Error/);
    await page.evaluate(() => window.__REPULSE_APP__.evaluate('(stop)'));
  }
  expect(errors).toEqual([]);
});

test('D-L1 song demos: no clipping, levels within ±4 dB of the median', async ({ page }) => {
  test.setTimeout(240_000);
  await openApp(page);
  const levels: Record<string, number> = {};
  for (const [name, { window: [a, b] }] of Object.entries(SONGS)) {
    await loadDemo(page, name);
    await page.evaluate(() => window.__REPULSE_APP__.evaluate('(stop)'));
    const r = await page.evaluate(([a, b]) => window.__REPULSE_APP__.renderSongWindow(a, b).then(
      (w: { left: number[]; right: number[] }) => {
        let peak = 0, sum = 0, n = 0, bad = 0;
        for (const ch of [w.left, w.right]) {
          for (const v of ch) {
            if (!Number.isFinite(v)) { bad++; continue; }
            peak = Math.max(peak, Math.abs(v)); sum += v * v; n++;
          }
        }
        return { peak, rms: Math.sqrt(sum / n), bad };
      }), [a, b] as const);
    const peakDb = 20 * Math.log10(r.peak);
    levels[name] = 20 * Math.log10(r.rms);
    console.log(`D-L1 ${name}: peak ${peakDb.toFixed(1)} dBFS, RMS ${levels[name].toFixed(1)} dBFS`);
    expect(r.bad, `${name}: NaN / Inf samples`).toBe(0);
    expect(peakDb, `${name} peak`).toBeLessThanOrEqual(-0.3);
  }
  const sorted = Object.values(levels).sort((x, y) => x - y);
  const median = (sorted[4] + sorted[5]) / 2;
  for (const [name, db] of Object.entries(levels)) {
    expect(Math.abs(db - median), `${name}: ${db.toFixed(1)} dB vs median ${median.toFixed(1)}`)
      .toBeLessThanOrEqual(4);
  }
});

test('D-L2 (demo :sunrise) opens a four-buffer project; (demo :blues) leaves only main', async ({ page }) => {
  await openApp(page);
  const names = () => page.evaluate(() =>
    window.__REPULSE_BUFFERS__.project().buffers.map((b: { name: string }) => b.name));
  await page.evaluate(() => window.__REPULSE_APP__.evaluate('(demo :sunrise)'));
  await expect.poll(names).toEqual(['main', 'drums', 'harmony', 'lead']);
  await expect(page.locator('.buf-tab')).toHaveCount(4);
  await expect(page.locator('.buf-tab.main.active')).toHaveText('main');
  await expect(output(page)).toContainText('song: 6 sections · 96 bars', { timeout: 10_000 });
  await expect.poll(() => page.evaluate(() => window.__REPULSE_APP__.playing())).toBe(true);
  expect(await page.evaluate(() => window.__REPULSE_APP__.tracks())).toContain('lead');
  // Alt+Enter re-evaluates the whole project from main, also from another tab
  await page.locator('.buf-tab[data-buffer="drums"]').click();
  await page.evaluate(() => window.__REPULSE_EDITOR__.focus());
  await page.keyboard.press('Alt+Enter');
  await expect(output(page)).toContainText('song: 6 sections · 96 bars');
  // a one-buffer demo replaces the project
  await page.evaluate(() => window.__REPULSE_APP__.evaluate('(demo :blues)'));
  await expect.poll(names).toEqual(['main']);
  await expect(page.locator('.buf-tab')).toHaveCount(1);
  await expect(output(page)).toContainText('song: 5 sections · 50 bars', { timeout: 10_000 });
  expect(await page.evaluate(() => window.__REPULSE_APP__.tracks())).not.toContain('lead');
  await page.evaluate(() => window.__REPULSE_APP__.evaluate('(stop)'));
});

test('(demo) lists songs and sketches', async ({ page }) => {
  await openApp(page);
  await page.evaluate(() => window.__REPULSE_APP__.evaluate('(demo)'));
  await expect(output(page)).toHaveText(
    'songs: anthem aurora blues bossa canon cinema lofi nocturne odyssey sunrise'
    + ' · sketches: ambient dnb dub experimental house minimal modular rock techno');
});
