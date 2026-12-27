import { expect, type Page, test } from './helpers/coverage';

// Regressions for the language bugs found in the December 2026 review, through
// the outermost interfaces: the offline harness (pattern events) and the app
// (Alt+Enter). The unit tests are in packages/core/src/repulse/core_test.cljs,
// packages/lisp/src/repulse/lisp/mini_test.cljs and eval_test.cljs.

declare global {
  interface Window {
    __REPULSE_TEST__: any;
    __REPULSE_EDITOR__: any;
    __REPULSE_APP__: any;
  }
}

async function harness(page: Page) {
  await page.goto('/test-harness.html');
  await page.waitForFunction(() => !!window.__REPULSE_TEST__);
}

/** The event values of `code`, one array per cycle. */
async function cycles(page: Page, code: string, n: number): Promise<any[][]> {
  return page.evaluate(([c, k]) => {
    const evs = window.__REPULSE_TEST__.evalToEvents(c, k) as any[];
    const out: any[][] = Array.from({ length: k as number }, () => []);
    for (const ev of evs) out[Math.floor(ev.start)].push(ev.value);
    return out;
  }, [code, n] as const);
}

test('nested alternation plays every element', async ({ page }) => {
  await harness(page);
  // was :a :c :a :c — :b never played
  expect(await cycles(page, '(~ "<a <b c>>")', 4)).toEqual([[':a'], [':b'], [':a'], [':c']]);
  expect(await cycles(page, '(cat (seq :a) (cat (seq :b) (seq :c)))', 4))
    .toEqual([[':a'], [':b'], [':a'], [':c']]);
  // a slowed child plays both halves instead of repeating the first
  expect(await cycles(page, '(cat (slow 2 (seq :a :b)) (seq :c))', 4))
    .toEqual([[':a'], [':c'], [':b'], [':c']]);
  // unchanged: a flat alternation, also inside a sequence
  expect(await cycles(page, '(~ "<a b c>")', 4)).toEqual([[':a'], [':b'], [':c'], [':a']]);
  expect(await cycles(page, '(~ "x <a b>")', 2)).toEqual([[':x', ':a'], [':x', ':b']]);
});

test('amp, pan, attack and the other basic parameters take mini-notation', async ({ page }) => {
  await harness(page);
  const vals = async (code: string, key: string) =>
    (await cycles(page, code, 1))[0].map((v: any) => v[key]);
  expect(await vals('(amp "0.8 0.4" (seq :a :b))', 'amp')).toEqual([0.8, 0.4]);
  expect(await vals('(attack "0.01 0.2" (seq :a :b))', 'attack')).toEqual([0.01, 0.2]);
  expect(await vals('(decay "0.1 0.5" (seq :a :b))', 'decay')).toEqual([0.1, 0.5]);
  expect(await vals('(release "0.3 1" (seq :a :b))', 'release')).toEqual([0.3, 1]);
  expect(await vals('(->> (seq :a :b) (pan "-1 1"))', 'pan')).toEqual([-1, 1]);
  expect(await vals('(rate "1 2" (seq :a :b))', 'rate')).toEqual([1, 2]);
  expect(await vals('(begin "0 0.5" (seq :a :b))', 'begin')).toEqual([0, 0.5]);
  expect(await vals('(end "0.5 1" (seq :a :b))', 'end')).toEqual([0.5, 1]);
  // unchanged: a number and a pattern
  expect(await vals('(amp 0.7 (seq :a :b))', 'amp')).toEqual([0.7, 0.7]);
  expect(await vals('(amp (seq 0.9 0.5) (seq :a :b))', 'amp')).toEqual([0.9, 0.5]);
});

test('a def shadows a built-in of the same name', async ({ page }) => {
  await harness(page);
  // the manual's example: pluck and pad are built-in voices
  const code = `(def pluck (comp (amp 0.8) (attack 0.003) (decay 0.15)))
(def pad (comp (amp 0.4) (attack 0.3) (decay 1.5)))
(stack (pluck (seq :c4)) (pad (seq :e3)))`;
  const evs = (await cycles(page, code, 1))[0];
  expect(evs.map((v: any) => [v.note, v.amp, v.attack]).sort()).toEqual([
    [':c4', 0.8, 0.003],
    [':e3', 0.4, 0.3],
  ]);
  // a local still wins over a def, and other built-ins are untouched
  const amps = (await cycles(page, '(def gain 0.2) (let [gain 0.6] (amp gain (seq :a :b)))', 1))[0];
  expect(amps.map((v: any) => v.amp)).toEqual([0.6, 0.6]);
  const msg = await page.evaluate(() => {
    try {
      window.__REPULSE_TEST__.evalToEvents('(def gain 0.8) (gain 0.5 (seq :a))', 1);
      return 'no error';
    } catch (e: any) {
      return e.message as string;
    }
  });
  expect(msg).toBe(
    'gain is not a function: (def gain …) replaced the built-in gain in this session. ' +
      'Use another name for your value; reload to get the built-in back',
  );
});

test('in the app, a def named like a built-in is what a track plays', async ({ page }) => {
  await page.addInitScript(() => {
    try { localStorage.clear(); } catch {}
  });
  await page.setViewportSize({ width: 1280, height: 800 });
  await page.goto('/');
  await page.waitForFunction(() => !!window.__REPULSE_EDITOR__ && !!window.__REPULSE_APP__);
  // bus is a built-in the app adds to the language, pad one of the language itself
  await page.evaluate((t) => {
    const v = window.__REPULSE_EDITOR__;
    v.dispatch({ changes: { from: 0, to: v.state.doc.length, insert: t }, selection: { anchor: 0 } });
    v.focus();
  }, `(def pad (comp (amp 0.4) (attack 0.3)))
(def bus (comp (amp 0.9) (decay 0.2)))
(track :keys (pad (seq :c3 :e3)))
(track :low (bus (seq :c2 :g2)))`);
  await page.keyboard.press('Alt+Enter');
  await expect
    .poll(() => page.evaluate(() => window.__REPULSE_APP__.trackParam('keys', 'amp')), { timeout: 15_000 })
    .toBe(0.4);
  expect(await page.evaluate(() => window.__REPULSE_APP__.trackParam('keys', 'attack'))).toBe(0.3);
  expect(await page.evaluate(() => window.__REPULSE_APP__.trackParam('low', 'amp'))).toBe(0.9);
  expect(await page.evaluate(() => window.__REPULSE_APP__.trackParam('low', 'decay'))).toBe(0.2);
  expect(await page.evaluate(() => window.__REPULSE_APP__.tracks())).toEqual(['keys', 'low']);
});
