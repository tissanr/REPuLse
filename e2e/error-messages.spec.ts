import { expect, type Page, test } from './helpers/coverage';

// Phase TEST4 A4 — the catalogue of user-facing error and hint messages, on the full
// app with Alt+Enter. Every expected text is copied from the code that produces it:
//   evaluator   packages/lisp/src/repulse/lisp/eval.cljs   (Undefined symbol … did you mean)
//   reader      packages/lisp/src/repulse/lisp/reader.cljs (Unterminated …)
//   track       app/src/repulse/tracks_model.cljs          (unknown track option)
//   sounds      app/src/repulse/sound_check.cljs           (unknown sound / synth voice)
//   snapshots   app/src/repulse/history.cljs               (unknown snapshot)

declare global {
  interface Window {
    __REPULSE_EDITOR__: any;
    __REPULSE_APP__: any;
  }
}

async function load(page: Page) {
  await page.addInitScript(() => {
    try { localStorage.clear(); } catch {}
  });
  await page.setViewportSize({ width: 1280, height: 800 });
  await page.goto('/');
  await page.waitForFunction(() => !!window.__REPULSE_EDITOR__ && !!window.__REPULSE_APP__);
}

/** Put text in the editor and press Alt+Enter, as the user does. */
async function altEnter(page: Page, text: string) {
  await page.evaluate((t) => {
    const v = window.__REPULSE_EDITOR__;
    v.dispatch({ changes: { from: 0, to: v.state.doc.length, insert: t }, selection: { anchor: 0 } });
    v.focus();
  }, text);
  await page.keyboard.press('Alt+Enter');
}

const output = (page: Page) => page.locator('#output');
const lint = (page: Page) => page.locator('#editor-container .cm-lintRange-error');

test.describe.configure({ mode: 'parallel' });

test.beforeEach(async ({ page }) => {
  await load(page);
});

test.afterEach(async ({ page }) => {
  await page.evaluate(() => window.__REPULSE_APP__.evaluate('(stop)'));
});

test('undefined symbol suggests the closest name and underlines it', { tag: '@cross' }, async ({ page }) => {
  await altEnter(page, '(sek :bd :sd)');
  await expect(output(page)).toHaveText('Error: Undefined symbol: sek — did you mean seq?');
  await expect(lint(page)).toHaveText('sek');
});

test('undefined symbol with nothing close has no hint', { tag: '@cross' }, async ({ page }) => {
  await altEnter(page, '(zzzzzzzz 1)');
  await expect(output(page)).toHaveText('Error: Undefined symbol: zzzzzzzz');
});

for (const [input, msg] of [
  ['(seq :bd :sd', 'Unterminated list — missing closing )'],
  ['(seq "0 1)', 'Unterminated string — missing closing "'],
  ['[1 2', 'Unterminated vector — missing closing ]'],
  ['{:a 1', 'Unterminated map — missing closing }'],
] as const) {
  test(`reader: ${input}`, { tag: '@cross' }, async ({ page }) => {
    await altEnter(page, input);
    await expect(output(page)).toHaveText(new RegExp(`^Error: ${msg.replace(/[.*+?^${}()|[\]\\]/g, '\\$&')}`));
    expect(await page.evaluate(() => window.__REPULSE_APP__.playing())).toBe(false);
  });
}

test('unknown track option suggests :mute', { tag: '@cross' }, async ({ page }) => {
  await altEnter(page, '(track :a (seq :bd) :mutee true)');
  await expect(output(page)).toHaveText('Error: unknown track option :mutee — did you mean :mute?');
  expect(await page.evaluate(() => window.__REPULSE_APP__.tracks())).toEqual([]);
});

test('unknown track option far from both options lists them', { tag: '@cross' }, async ({ page }) => {
  await altEnter(page, '(track :a (seq :bd) :loud)');
  await expect(output(page)).toHaveText('Error: unknown track option :loud — expected :mute or :solo');
});

test('unknown sound plays and hints at :bd', { tag: '@cross' }, async ({ page }) => {
  await altEnter(page, '(seq :bdd)');
  await expect(output(page)).toContainText('unknown sound :bdd — did you mean :bd?');
  await expect.poll(() => page.evaluate(() => window.__REPULSE_APP__.playing())).toBe(true);
});

test('unknown synth voice hints at :saw', { tag: '@cross' }, async ({ page }) => {
  await altEnter(page, '(->> (seq :c3) (synth :sawx))');
  await expect(output(page)).toContainText('unknown synth voice :sawx — did you mean :saw?');
});

test('unknown snapshot suggests the closest saved name', { tag: '@cross' }, async ({ page }) => {
  await page.evaluate(() => window.__REPULSE_APP__.evaluate('(snapshot! "drums")'));
  await expect(output(page)).toHaveText('snapshot "drums" saved');
  await page.evaluate(() => window.__REPULSE_APP__.evaluate('(restore! "drumz")'));
  await expect(output(page)).toHaveText('Error: unknown snapshot "drumz" — did you mean "drums"?');
  await page.evaluate(() => window.__REPULSE_APP__.evaluate('(restore! "zzzzzz")'));
  await expect(output(page)).toHaveText('Error: unknown snapshot "zzzzzz" — (snapshots) lists the saved names');
});

// Found by e2e/fuzz.spec.ts: wrong arguments used to print the host TypeError text
// "Cannot read properties of undefined (reading 'cljs$core$IFn$_invoke$arity$1')".
test('wrong arguments to a built-in name it and count them', { tag: '@cross' }, async ({ page }) => {
  await altEnter(page, '(off 11)');
  await expect(output(page)).toHaveText('Error: off: invalid arguments (1 argument given)');
  await expect(lint(page)).toHaveText('off');
  await altEnter(page, '(track :fz (signal 5))');
  await expect(output(page)).toHaveText(
    'Error: signal expects a function of time, e.g. (signal (fn [t] (* t 2)))');
});
