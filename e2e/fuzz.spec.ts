import { mkdirSync, readFileSync, writeFileSync } from 'node:fs';
import { join } from 'node:path';
import { expect, type Page, test } from './helpers/coverage';
import { fuzzNames, generatePrograms } from './helpers/fuzz-gen';

// Phase TEST4 D1 — seeded fuzz of the evaluator and scheduler on the full app.
// Every generated program runs as (track :fz …) and must end in a result or a typed
// "Error: …" line: no page error, no "undefined", no "[object Object]", no JS stack
// text, and the eval returns within 2 s. After each batch the app must still play.
//
// Reproduce a failure: REPULSE_FUZZ_SEED=<seed from the test title> npx playwright
// test e2e/fuzz.spec.ts. The failing program is also written to
// test-results/fuzz-<seed>-<index>.lisp. A crash that cannot be fixed locally goes
// into e2e/fixtures/fuzz-known.txt (one program per line, then "  ;; reason"),
// where a test.fail keeps it visible.

const SEED = Number(process.env.REPULSE_FUZZ_SEED ?? 20261128);
const N = Number(process.env.REPULSE_FUZZ_N ?? 200);
const BATCH = 50;

const meta = JSON.parse(readFileSync('docs/ai/builtins.json', 'utf8'));
const programs = generatePrograms(SEED, N, fuzzNames(meta));
const known = readFileSync('e2e/fixtures/fuzz-known.txt', 'utf8')
  .split('\n')
  .filter((l) => l.trim() && !l.startsWith(';'))
  .map((l) => {
    const [program, reason = ''] = l.split(/\s+;;\s*/);
    return { program: program.trim(), reason: reason.trim() };
  });
const knownSet = new Set(known.map((k) => k.program));

declare global {
  interface Window {
    __REPULSE_APP__: any;
    __REPULSE_EDITOR__: any;
  }
}

test.describe.configure({ mode: 'parallel' });

async function load(page: Page, errors: string[]) {
  page.on('pageerror', (e) => errors.push(e.message));
  await page.addInitScript(() => {
    try { localStorage.clear(); } catch {}
  });
  await page.goto('/');
  await page.waitForFunction(() => !!window.__REPULSE_APP__ && !!window.__REPULSE_EDITOR__);
}

/** Evaluate in the page and read #output in the same task. */
async function run(page: Page, code: string) {
  return page.evaluate((c) => {
    const t0 = performance.now();
    let thrown: string | null = null;
    try { window.__REPULSE_APP__.evaluate(c); } catch (e: any) { thrown = String(e?.stack ?? e); }
    const ms = performance.now() - t0;
    return { ms, thrown, out: document.getElementById('output')!.textContent ?? '' };
  }, code);
}

/** Why an output line is not a result or a typed error, or null when it is fine. */
export function badOutput(out: string): string | null {
  if (/\bundefined\b/.test(out)) return 'contains "undefined"';
  if (out.includes('[object Object]')) return 'contains "[object Object]"';
  if (/\n\s+at |\.js:\d+/.test(out)) return 'contains JS stack text';
  if (/^(TypeError|ReferenceError|RangeError|SyntaxError|InternalError)\b/.test(out)) return 'raw JS error';
  return null;
}

function record(i: number, program: string, why: string, out: string) {
  mkdirSync('test-results', { recursive: true });
  writeFileSync(join('test-results', `fuzz-${SEED}-${i}.lisp`),
                `;; seed ${SEED}, program ${i}: ${why}\n;; output: ${out.replace(/\n/g, ' ')}\n${program}\n`);
}

for (let b = 0; b * BATCH < N; b++) {
  const from = b * BATCH;
  const batch = programs.slice(from, from + BATCH);
  test(`fuzz seed=${SEED} programs ${from}–${from + batch.length - 1}`, async ({ page }) => {
    test.setTimeout(120_000);
    const errors: string[] = [];
    await load(page, errors);
    await page.evaluate(() => window.__REPULSE_APP__.evaluate('(bpm 240)'));
    for (let k = 0; k < batch.length; k++) {
      const i = from + k;
      const program = batch[k];
      if (knownSet.has(program)) continue;
      errors.length = 0;
      const r = await run(page, `(track :fz ${program})`);
      await page.waitForTimeout(40); // let the scheduler query it
      const why = r.thrown ? `evaluate threw: ${r.thrown}`
        : errors.length ? `page error: ${errors.join(' | ')}`
        : r.ms > 2000 ? `eval took ${Math.round(r.ms)} ms`
        : badOutput(r.out);
      if (why) record(i, program, why, r.out);
      expect(why, `program ${i} (seed ${SEED}): ${program}\noutput: ${r.out}`).toBeNull();
    }
    // the app still plays afterwards
    await page.evaluate(() => window.__REPULSE_APP__.evaluate('(track :ok (seq :bd :sd))'));
    const before = await page.evaluate(() => window.__REPULSE_APP__.onsetCount('ok'));
    await expect.poll(() => page.evaluate(() => window.__REPULSE_APP__.onsetCount('ok')), {
      timeout: 3000, message: '(track :ok (seq :bd :sd)) schedules onsets after the batch',
    }).toBeGreaterThan(before);
    await page.evaluate(() => window.__REPULSE_APP__.evaluate('(stop)'));
    expect(errors).toEqual([]);
  });
}

test('the generator is deterministic for a seed', () => {
  const names = fuzzNames(meta);
  expect(names.length).toBeGreaterThan(200);
  expect(generatePrograms(SEED, 20, names)).toEqual(generatePrograms(SEED, 20, names));
  expect(generatePrograms(SEED + 1, 20, names)).not.toEqual(generatePrograms(SEED, 20, names));
  for (const p of programs) expect(p.startsWith('(')).toBe(true);
});

for (const { program, reason } of known) {
  test(`known fuzz failure: ${program.slice(0, 60)} — ${reason}`, async ({ page }) => {
    test.fail(true, reason);
    const errors: string[] = [];
    await load(page, errors);
    const r = await run(page, `(track :fz ${program})`);
    await page.waitForTimeout(200);
    await page.evaluate(() => window.__REPULSE_APP__.evaluate('(stop)'));
    expect(r.thrown).toBeNull();
    expect(errors).toEqual([]);
    expect(badOutput(r.out)).toBeNull();
  });
}
