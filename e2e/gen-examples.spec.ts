import { readFileSync } from 'node:fs';
import { expect, type Page, saveCoverage, startCoverage, test } from './helpers/coverage';
import { assertFinitePcm } from './helpers/audio-analysis';
import { installMidiMock } from './helpers/midi-mock';

// Phase TEST4 A1 — every example in builtin_meta.edn (via docs/ai/builtins.json)
// evaluates. One test per documented name, titled "<category> › <name>"; the test
// loops over that name's examples and names the failing one.
//
// Routes:
//  - ugen:   inside (defsynth …) on the harness, rendered offline (finite PCM).
//  - other:  harness evalToEvents first (pattern-only env). A pattern must have
//            finite event bounds and at least one event in 4 cycles; a non-pattern
//            value is fine. Categories audio/synth/param/effect also render one
//            cycle offline at 22 050 Hz and must give finite PCM.
//  - app:    if the harness reports an undefined *app* built-in, the full app
//            evaluates it like the command bar (`__REPULSE_APP__.evaluate`), with a
//            context of tracks and a song in the editor where the example needs one.
//            #output must not be an error, and no page error may fire.
// Network (gists, plugins, Freesound, AI) is mocked. Web MIDI is mocked too (TEST2,
// e2e/helpers/midi-mock.ts: one fake input and output), so MIDI examples run the real
// access path and must not produce an "Error: " or "MIDI error: " line.
//
// A failing example is a doc bug (fix it in builtin_meta.edn and run
// `npm run gen:ai-docs`) or an app bug (fix it, or list it below with a reason).

/** name#index → reason. At most 25 entries in total; a stale entry fails the spec. */
const ALLOW = {
  /** runs, but yields no events by design */
  SILENT_BY_DESIGN: {} as Record<string, string>,
  /** fails because of an app bug that is not fixed yet */
  KNOWN_BROKEN: {} as Record<string, string>,
  /** not run here */
  SKIP: {
    // Phase SMP1: (rec …) needs a microphone; e2e/rec.spec.ts covers it with a fake one
    'rec#0': 'needs a microphone (covered by e2e/rec.spec.ts)',
    'rec#2': 'needs a microphone (covered by e2e/rec.spec.ts)',
    // forgetting a bank that does not exist is an error by design; covered with a stored bank
    'forget-samples#0': 'needs a stored local bank (covered by e2e/local-samples.spec.ts, e2e/rec.spec.ts)',
  } as Record<string, string>,
};

type Meta = Record<string, { category: string; signature: string; examples: string[]; 'side-effects': string[] }>;
const meta = JSON.parse(readFileSync('docs/ai/builtins.json', 'utf8')) as Meta;

/** Conventional free names used by examples (`(not= x 0)`, `(get m :key)`, …). */
const PRELUDE =
  '(def x 1) (def n 2) (def val :bd) (def pat (seq :bd :sd)) (def p pat) (def m {:key 1 :k 2}) ' +
  '(def a :bd) (def b :sd) (def patterns [(seq :bd) (seq :hh :hh)]) (def degrees [0 2 4])\n';

/** Tracks and a short song for examples that act on them (mute!, export, play-from …). */
const CONTEXT_TRACKS = `(bpm 480)
(track :kick (seq :bd :_ :bd :_))
(track :snare (seq :_ :sd))
(track :hats (seq :hh :hh :hh :hh))
(track :bass (seq :c2 :eb2))
(track :drums (seq :bd :sd))
`;
const CONTEXT_SONG = '(song (section :intro 1 [:kick :hats]) (section :verse 1 :all) (section :chorus 1 :all))\n';
/** play-from's examples jump to bar 12, so it gets the song shape of the `song` docs. */
const CONTEXT_SONG_LONG = '(song (section :intro 4 [:kick :hats]) (section :verse 8 :all) (section :chorus 8 :all))\n';
/** Evaluated in the editor before the example (command bar) … */
const NEEDS_CONTEXT = new Set(['mute!', 'unmute!', 'solo!', 'export', 'midi-export', 'play-from', 'restore!']);
/** … or evaluated together with the example as the editor buffer (project eval). */
const PROJECT_EVAL = new Set(['song', 'use']);
/** A snapshot "take A" must exist first. */
const NEEDS_SNAPSHOT = new Set(['rename-snapshot!', 'delete-snapshot!', 'restore!']);
const AUDIO_CATEGORIES = new Set(['audio', 'synth', 'param', 'effect']);

const allowKind = (id: string) =>
  (Object.keys(ALLOW) as (keyof typeof ALLOW)[]).find((k) => id in ALLOW[k]);

declare global {
  interface Window {
    __REPULSE_TEST__: any;
    __REPULSE_TEST_READY__: boolean;
    __REPULSE_APP__: any;
    __REPULSE_EDITOR__: any;
    __REPULSE_BUFFERS__: any;
  }
}

let harness: Page;
let browserRef: import('@playwright/test').Browser;
/** Firefox/WebKit (@cross, opt-in) run the harness route only. */
let appRoute = true;
let app: Page;
let appNames: Set<string>;
const pageErrors: string[] = [];

async function openApp(page: Page) {
  await page.waitForFunction(() => !!window.__REPULSE_APP__ && !!window.__REPULSE_EDITOR__);
}

async function mockNetwork(page: Page) {
  await page.addInitScript(() => {
    try {
      localStorage.setItem('repulse:ai:enabled', 'true');
      localStorage.setItem('repulse:ai:provider', 'anthropic');
      localStorage.setItem('repulse:ai:key:anthropic', 'test-key');
    } catch {}
  });
  const json = (body: unknown) => ({
    status: 200, contentType: 'application/json', body: JSON.stringify(body),
    headers: { 'Access-Control-Allow-Origin': '*' },
  });
  await page.route('**/api/ai-models', (r) => r.fulfill(json({ data: [] })));
  await page.route('**/api/ai-stream', (r) => r.fulfill(json({
    content: [{ type: 'text', text: 'Try (fast 2 kick).' }], usage: { input_tokens: 1, output_tokens: 1 },
  })));
  await page.route('https://api.github.com/gists/**', (r) =>
    r.fulfill(json({ files: { 'a.rpl': { content: '(seq :bd :sd)' } } })));
  await page.route('https://gist.githubusercontent.com/**', (r) =>
    r.fulfill({ status: 200, contentType: 'text/plain', body: '(seq :bd :sd)',
                headers: { 'Access-Control-Allow-Origin': '*' } }));
  await page.route('https://freesound.org/**', (r) => r.fulfill(json({ count: 0, results: [] })));
  await page.route('https://raw.githubusercontent.com/owner/**', (r) => r.fulfill(json({})));
  const chorus = readFileSync('app/public/plugins/chorus.js', 'utf8');
  await page.route('https://example.com/**', (r) =>
    r.fulfill({ status: 200, contentType: 'text/javascript', body: chorus,
                headers: { 'Access-Control-Allow-Origin': '*' } }));
}

test.describe.configure({ mode: 'parallel' });

test.beforeAll(async ({ browser, browserName }, info) => {
  appRoute = browserName === 'chromium';
  browserRef = browser;
  harness = await browser.newPage();
  harness.on('pageerror', (e) => pageErrors.push(`harness: ${e.message}`));
  await startCoverage(harness);
  await harness.goto('/test-harness.html');
  await harness.waitForFunction(() => window.__REPULSE_TEST_READY__ === true);

  app = await browser.newPage();
  app.on('pageerror', (e) => pageErrors.push(`app: ${e.message}`));
  app.on('dialog', (d) => d.dismiss().catch(() => {}));
  await app.setViewportSize({ width: 1280, height: 800 });
  await mockNetwork(app);
  await installMidiMock(app);
  await startCoverage(app);
  await app.goto('/');
  await openApp(app);
  appNames = new Set(await app.evaluate(() => window.__REPULSE_APP__.builtinNames()));
  void info;
});

test.afterAll(async ({}, info) => {
  const id = `gen-examples-${info.workerIndex}-${Date.now()}`;
  await saveCoverage(harness, `${id}-harness`);
  await saveCoverage(app, `${id}-app`);
  await harness?.close();
  await app?.close();
});

type Outcome = { ok: true; events?: number; pcm?: boolean } | { ok: false; error: string };

async function harnessEval(code: string): Promise<Outcome & { pattern?: boolean }> {
  return harness.evaluate((c) => {
    try {
      const evs = window.__REPULSE_TEST__.evalToEvents(c, 4) as any[];
      const bad = evs.find((e) => e.wholeStart != null &&
        !(Number.isFinite(e.wholeStart) && Number.isFinite(e.wholeEnd)));
      if (bad) return { ok: false, error: `non-finite event bounds ${JSON.stringify(bad)}` } as const;
      return { ok: true, pattern: true, events: evs.length } as const;
    } catch (e: any) {
      const msg = String(e?.message ?? e);
      if (msg.startsWith('Expected pattern, got')) return { ok: true, pattern: false } as const;
      return { ok: false, error: msg } as const;
    }
  }, code);
}

async function renderPcm(code: string): Promise<string | null> {
  try {
    const r = await harness.evaluate(
      (c) => window.__REPULSE_TEST__.renderOffline(c, 1, { sampleRate: 22050, cycleDur: 1 }), code);
    assertFinitePcm(r.left);
    assertFinitePcm(r.right);
    return null;
  } catch (e: any) {
    return `offline render: ${String(e?.message ?? e).split('\n')[0]}`;
  }
}

async function setEditor(text: string) {
  await app.evaluate((t) => {
    const v = window.__REPULSE_EDITOR__;
    v.dispatch({ changes: { from: 0, to: v.state.doc.length, insert: t }, selection: { anchor: 0 } });
    v.focus();
  }, text);
}

const OUTPUT_SENTINEL = '⟨gen-examples⟩';

async function output() {
  return app.evaluate(() => {
    const e = document.getElementById('output')!;
    return { text: e.textContent ?? '', cls: e.className };
  });
}

/** Wait (up to 1 s) until the output no longer reports work in progress ("loading …").
 *  Some outputs stay in progress by design: "tap again…", a sample source that loads. */
async function settledOutput(timeout = 1_000) {
  const t0 = Date.now();
  await app.waitForTimeout(120);
  for (;;) {
    const o = await output();
    const busy = /…\s*$/.test(o.text) && !/waiting for permission/.test(o.text);
    if (!busy || Date.now() - t0 > timeout) return o;
    await app.waitForTimeout(150);
  }
}

async function ensureBuffers() {
  await app.evaluate(() => {
    const B = window.__REPULSE_BUFFERS__;
    const names = (B.project().buffers as any[]).map((b) => b.name);
    const main = B.project().active;
    if (!names.includes('drums')) B.create('drums', '(track :drums (seq :bd :sd))');
    if (!names.includes('bass')) B.create('bass', '(track :bass (seq :c2 :eb2))');
    B.switchTo(main);
  });
}

async function appEval(name: string, code: string): Promise<Outcome> {
  // (stop) after the previous example cancels its export asynchronously; until the
  // cancel lands, a new export is refused. That is the guard working, not the example
  // failing, so wait and try again.
  const t0 = Date.now();
  for (;;) {
    const r = await appEvalOnce(name, code);
    if (r.ok || !/an export is already running/.test(r.error) || Date.now() - t0 > 30_000) return r;
    await app.waitForTimeout(500);
  }
}

async function appEvalOnce(name: string, code: string): Promise<Outcome> {
  await app.evaluate(() => window.__REPULSE_APP__.evaluate('(stop)'));
  if (NEEDS_SNAPSHOT.has(name)) {
    await app.evaluate(() => window.__REPULSE_APP__.evaluate('(snapshot! "take A")'));
  }
  if (NEEDS_CONTEXT.has(name)) {
    await app.evaluate((s) => { document.getElementById('output')!.textContent = s; }, OUTPUT_SENTINEL);
    await setEditor(CONTEXT_TRACKS + (name === 'play-from' ? CONTEXT_SONG_LONG : CONTEXT_SONG));
    await app.keyboard.press('Alt+Enter');
    await expect.poll(async () => (await output()).text).not.toBe(OUTPUT_SENTINEL);
    expect((await output()).text, 'context evaluates').not.toMatch(/^Error/);
  }
  if (name === 'use') await ensureBuffers();
  await app.evaluate((s) => { document.getElementById('output')!.textContent = s; }, OUTPUT_SENTINEL);

  if (PROJECT_EVAL.has(name)) {
    // `use` pulls in the drums/bass buffers, whose tracks must stay unique
    await setEditor((name === 'use' ? '' : CONTEXT_TRACKS) + PRELUDE + code);
    await app.keyboard.press('Alt+Enter');
  } else if (name === 'reset!') {
    // reset! wipes the session and reloads the page: run it on a page of its own, so
    // the shared page (and the coverage it collects) survives
    const p = await browserRef.newPage();
    const errs: string[] = [];
    p.on('pageerror', (e) => errs.push(e.message));
    await startCoverage(p);
    await p.goto('/');
    await openApp(p);
    await Promise.all([p.waitForEvent('load'), p.evaluate((c) => window.__REPULSE_APP__.evaluate(c), code)]);
    await openApp(p);
    const text = await p.locator('#output').textContent();
    await saveCoverage(p, `gen-examples-reset-${Date.now()}`);
    await p.close();
    if (errs.length) return { ok: false, error: `page error: ${errs.join(' | ')}` };
    return text?.startsWith('Error: ') ? { ok: false, error: text } : { ok: true };
  } else {
    const thrown = await app.evaluate((c) => {
      try { window.__REPULSE_APP__.evaluate(c); return null; } catch (e: any) { return String(e?.message ?? e); }
    }, PRELUDE + code);
    if (thrown) return { ok: false, error: `evaluate threw: ${thrown}` };
  }

  if (name === 'load-plugin') {
    // first plugin from an origin asks in an in-page dialog
    const ok = app.getByRole('button', { name: 'Load plugin' });
    if (await ok.isVisible({ timeout: 2000 }).catch(() => false)) await ok.click();
    await expect.poll(async () => (await output()).text, { timeout: 10_000 }).toMatch(/^plugin loaded: /);
  }
  if (name === 'export') {
    // a WAV export renders asynchronously; the next one is refused while it runs.
    // A :realtime song export plays the song, whose end may overwrite the message.
    await expect.poll(async () => (await output()).text, { timeout: 30_000 })
      .toMatch(/^(exported |Error|song finished)/);
  }
  const o = await settledOutput();
  await app.evaluate(() => window.__REPULSE_APP__.evaluate('(stop)'));
  // TEST2: Web MIDI is mocked, so a MIDI built-in gets access and must not fail
  if (o.text.startsWith('Error: ') || o.text.startsWith('MIDI error: ') || o.cls.split(/\s+/).includes('error')) {
    return { ok: false, error: o.text };
  }
  return { ok: true };
}

async function runExample(name: string, category: string, code: string): Promise<Outcome> {
  if (category === 'ugen') {
    const err = await renderPcm(`(defsynth t4ugen [freq] ${code})\n(->> (seq :c4 :e4) (synth :t4ugen))`);
    return err ? { ok: false, error: err } : { ok: true, pcm: true };
  }
  const h = await harnessEval(PRELUDE + code);
  if (h.ok) {
    if (h.pattern && AUDIO_CATEGORIES.has(category)) {
      const err = await renderPcm(PRELUDE + code);
      if (err) return { ok: false, error: err };
    }
    return { ok: true, events: h.pattern ? h.events : undefined };
  }
  const undef = /^Undefined symbol: (\S+)/.exec(h.error);
  if (undef && appNames.has(undef[1])) return appRoute ? appEval(name, code) : { ok: true };
  return h;
}

const describe = (src: string) => (src.length > 120 ? `${src.slice(0, 117)}…` : src);

for (const [name, m] of Object.entries(meta)) {
  test(`${m.category} › ${name}`, { tag: '@cross' }, async () => {
    pageErrors.length = 0;
    await harness.evaluate(() => window.__REPULSE_TEST__.reset());
    for (let i = 0; i < m.examples.length; i++) {
      const id = `${name}#${i}`;
      const src = m.examples[i];
      const kind = allowKind(id);
      if (kind === 'SKIP') continue;
      const r = await runExample(name, m.category, src);
      const label = `example ${id} \`${describe(src)}\``;
      if (kind === 'KNOWN_BROKEN') {
        expect(r.ok, `${label} is listed KNOWN_BROKEN but passes — remove the stale entry`).toBe(false);
        continue;
      }
      expect(r.ok ? '' : (r as { error: string }).error, `${label} fails`).toBe('');
      const events = (r as { events?: number }).events;
      if (kind === 'SILENT_BY_DESIGN') {
        expect(events, `${label} is listed SILENT_BY_DESIGN but has events — remove the stale entry`).toBe(0);
      } else if (events !== undefined && (m.category === 'source' || m.category === 'transform')) {
        expect(events, `${label} has no event in 4 cycles`).toBeGreaterThan(0);
      }
      expect(pageErrors, `${label} raised a page error`).toEqual([]);
    }
  });
}

test('allow-lists: at most 25 entries, each with a reason and a real example', () => {
  const entries = Object.values(ALLOW).flatMap((o) => Object.entries(o));
  expect(entries.length).toBeLessThanOrEqual(25);
  for (const [id, reason] of entries) {
    const [name, idx] = id.split('#');
    expect(meta[name]?.examples[Number(idx)], `${id} is not an example in builtins.json`).toBeTruthy();
    expect(reason.trim().length, `${id} needs a reason`).toBeGreaterThan(10);
  }
});
