import { expect, type Page, saveCoverage, startCoverage, test } from './helpers/coverage';
import { routeTestSamples } from './helpers/test-samples';

// Phase TEST4 A2 — every demo and every tutorial chapter loads the way a user loads
// it (the command bar), plays with Alt+Enter and schedules onsets. The content comes
// from the app through __REPULSE_APP__.demos() / tutorialChapters(), so this spec
// needs no CLJS parser. Sample manifests are routed to a local fixture.

// Phase DEMO1: the ten song demos join the nine sketches; :sunrise is a project
// (its main buffer goes into the editor, the other buffers into tabs).
const DEMOS = ['ambient', 'anthem', 'aurora', 'blues', 'bossa', 'canon', 'cinema', 'dnb', 'dub',
  'experimental', 'house', 'lofi', 'minimal', 'modular', 'nocturne', 'odyssey', 'rock', 'sunrise',
  'techno'];
type Demo = { bpm: number; code?: string; buffers?: [string, string][] };
const mainCode = (d: Demo) => d.code ?? d.buffers![0][1];
const CHAPTERS = 8;

declare global {
  interface Window {
    __REPULSE_APP__: any;
    __REPULSE_EDITOR__: any;
  }
}

test.describe.configure({ mode: 'parallel' });

// One app page per worker, reused by its tests: (demo …) stops the previous demo's
// tracks itself, and every test ends with (stop).
let shared: Page;
const errors: string[] = [];

test.beforeAll(async ({ browser }) => {
  shared = await browser.newPage();
  shared.on('pageerror', (e) => errors.push(e.message));
  await shared.addInitScript(() => {
    try { localStorage.clear(); } catch {}
  });
  await shared.setViewportSize({ width: 1280, height: 800 });
  await routeTestSamples(shared, ['amencutup', 'breaks125', 'hh']);
  await startCoverage(shared);
  await shared.goto('/');
  await shared.waitForFunction(() => !!window.__REPULSE_APP__ && !!window.__REPULSE_EDITOR__);
});

test.afterAll(async ({}, info) => {
  await saveCoverage(shared, `gen-content-${info.workerIndex}-${Date.now()}`);
  await shared?.close();
});

async function load(): Promise<Page> {
  errors.length = 0;
  await shared.evaluate(() => window.__REPULSE_APP__.evaluate('(stop)'));
  return shared;
}

/** Type a form into the real command bar and press Enter. */
async function command(page: Page, code: string) {
  await page.locator('#cmd-container .cm-content').click();
  await page.keyboard.type(code);
  await page.keyboard.press('Enter');
}

const output = (page: Page) => page.locator('#output');
const app = <T>(page: Page, fn: string, ...args: unknown[]) =>
  page.evaluate(([f, a]) => window.__REPULSE_APP__[f as string](...(a as unknown[])), [fn, args] as const) as Promise<T>;

async function totalOnsets(page: Page) {
  return page.evaluate(() =>
    (window.__REPULSE_APP__.tracks() as string[])
      .reduce((n, t) => n + window.__REPULSE_APP__.onsetCount(t), 0));
}

/** Alt+Enter in the editor, then: no error, playing, tracks, onsets within 4 s. */
async function playEditor(page: Page, what: string, opts: { tracks: boolean }) {
  await page.locator('#editor-container .cm-content').click();
  await page.keyboard.press('Alt+Enter');
  await expect.poll(() => app<boolean>(page, 'playing'), { message: `${what} plays` }).toBe(true);
  await app(page, 'evaluate', '(bpm 240)');
  await expect(output(page)).not.toHaveText(/^Error: /);
  if (opts.tracks) expect(await app<string[]>(page, 'tracks'), `${what} has tracks`).not.toEqual([]);
  const before = await totalOnsets(page);
  await expect.poll(() => totalOnsets(page), { timeout: 4000, message: `${what} schedules onsets` })
    .toBeGreaterThan(before);
  expect(errors, `${what}: page errors`).toEqual([]);
}

test('the demo and tutorial lists match the content', async () => {
  const page = await load();
  const demos = await app<Record<string, Demo>>(page, 'demos');
  expect(Object.keys(demos).sort()).toEqual(DEMOS);
  for (const d of Object.values(demos)) expect(mainCode(d)).toContain(`(bpm ${d.bpm})`);
  expect((await app<string[]>(page, 'tutorialChapters')).length).toBe(CHAPTERS);
});

for (const name of DEMOS) {
  test(`demo :${name} loads from the command bar and plays`, async () => {
    const page = await load();
    const code = mainCode((await app<Record<string, Demo>>(page, 'demos'))[name]);
    await command(page, `(demo :${name})`);
    await expect.poll(() => page.evaluate(() => window.__REPULSE_EDITOR__.state.doc.toString())).toBe(code);
    await playEditor(page, `demo :${name}`, { tracks: true });
    await app(page, 'evaluate', '(stop)');
    await expect.poll(() => app<boolean>(page, 'playing')).toBe(false);
  });
}

for (let n = 1; n <= CHAPTERS; n++) {
  test(`tutorial chapter ${n} loads from the command bar and plays`, async () => {
    const page = await load();
    const code = (await app<string[]>(page, 'tutorialChapters'))[n - 1];
    await command(page, `(tutorial ${n})`);
    await expect(output(page)).toHaveText(`tutorial chapter ${n}/${CHAPTERS} — press Alt+Enter to play`);
    expect(await page.evaluate(() => window.__REPULSE_EDITOR__.state.doc.toString())).toBe(code);
    await playEditor(page, `tutorial ${n}`, { tracks: true });
    if (n === 5) {
      // chapter 5 binds kick, snare and hat with def
      await app(page, 'evaluate', 'kick');
      await expect(output(page)).not.toHaveText(/^Error: /);
    }
    await app(page, 'evaluate', '(stop)');
    await expect.poll(() => app<boolean>(page, 'playing')).toBe(false);
  });
}
