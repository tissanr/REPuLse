import { expect, type Page, test } from './helpers/coverage';
import { countOnsets, mixMono, rms } from './helpers/audio-analysis';
import { loadApp } from './helpers/app-export';
import { playAndCapture } from './helpers/live';
import { routeFixtureRepo } from './helpers/sample-fixtures';

// Phase TEST2 C — sample loading over a mocked network: the GitHub tree API and
// raw.githubusercontent.com answer from e2e/fixtures/samples (routeFixtureRepo);
// nothing reaches the real network.

const command = (page: Page, code: string) =>
  page.evaluate((c) => window.__REPULSE_APP__.evaluate(c), code);
const output = (page: Page) => page.locator('#output').textContent();

function watchConsole(page: Page) {
  const errors: string[] = [];
  const warnings: string[] = [];
  const logs: string[] = [];
  page.on('console', (m) => {
    if (m.type() === 'error') errors.push(m.text());
    else if (m.type() === 'warning') warnings.push(m.text());
    else logs.push(m.text());
  });
  page.on('pageerror', (e) => errors.push(`pageerror: ${e.message}`));
  return { errors, warnings, logs };
}

/** (sample-banks) text once the load has registered something. */
async function banksAfterLoad(page: Page) {
  await expect
    .poll(async () => {
      await command(page, '(sample-banks)');
      return output(page);
    }, { timeout: 10_000 })
    .toContain('kick');
  return (await output(page)) ?? '';
}

test('N1: (samples! "github:test/repo") registers the kick and snare banks', async ({ page }) => {
  await loadApp(page);
  const requested = await routeFixtureRepo(page);
  // from here on (the page load aborts the default GitHub manifests on purpose)
  const con = watchConsole(page);
  await command(page, '(samples! "github:test/repo")');
  expect(await output(page)).toBe('loading github:test/repo…');
  const banks = await banksAfterLoad(page);
  console.log('N1', JSON.stringify(banks));
  expect(banks).toMatch(/\bkick\b/);
  expect(banks).toMatch(/\bsnare\b/);
  expect(banks).not.toMatch(/README|test\/repo/);
  expect(requested[0]).toBe('https://api.github.com/repos/test/repo/git/trees/main?recursive=1');
  expect(con.logs).toContain('[REPuLse] loaded 2 banks from github:test/repo');
  expect(con.errors).toEqual([]);
});

test('N2: a fixture bank plays on the live path', async ({ page }) => {
  await loadApp(page);
  const requested = await routeFixtureRepo(page);
  await command(page, '(samples! "github:test/repo")');
  await banksAfterLoad(page);
  // 2 s cycles, 4 hits per cycle
  const w = await playAndCapture(page, '(bpm 120)\n(seq :kick :snare :kick :snare)', { warmup: 1, seconds: 2 });
  const m = mixMono(w.left, w.right);
  const onsets = countOnsets(m, w.sampleRate, { threshold: 0.05, minGapSeconds: 0.2 });
  console.log('N2 rms', rms(m), 'onsets', onsets, 'wav requests', requested.filter((u) => u.endsWith('.wav')));
  // measured: rms 0.043, 4 onsets (floor 5e-3, 8×; onsets 4 ± 1)
  expect(rms(m)).toBeGreaterThan(5e-3);
  expect(Math.abs(onsets - 4)).toBeLessThanOrEqual(1);
  expect(requested.some((u) => /\/main\/kick\/kick[12]\.wav$/.test(u))).toBe(true);
  expect(requested.some((u) => /\/main\/snare\/snare[12]\.wav$/.test(u))).toBe(true);
});

test('N3: a missing main branch falls back to master', async ({ page }) => {
  await loadApp(page);
  const requested = await routeFixtureRepo(page, { missingBranches: ['main', 'nope'] });
  const con = watchConsole(page);
  await command(page, '(samples! "github:test/repo")');
  await banksAfterLoad(page);
  expect(requested.slice(0, 2)).toEqual([
    'https://api.github.com/repos/test/repo/git/trees/main?recursive=1',
    'https://api.github.com/repos/test/repo/git/trees/master?recursive=1',
  ]);
  expect(con.logs).toContain('[REPuLse] loaded 2 banks from github:test/repo');
  // an explicit branch that does not exist has no fallback: load-external! warns
  await command(page, '(samples! "github:test/repo/nope")');
  await expect.poll(() => con.warnings.some((w) => w.startsWith('[REPuLse] GitHub load failed: test/repo'))).toBe(true);
});

test('N4: an .edn manifest that does not parse warns and changes nothing', async ({ page }) => {
  await loadApp(page);
  const con = watchConsole(page);
  await routeFixtureRepo(page, { files: { 'bad.edn': '{:kick ["kick/kick1.wav"' } });
  await command(page, '(samples! "https://raw.githubusercontent.com/test/repo/main/bad.edn")');
  await expect
    .poll(() => con.warnings.find((w) => w.startsWith('[REPuLse] Lisp manifest parse failed:')))
    .toBe('[REPuLse] Lisp manifest parse failed: https://raw.githubusercontent.com/test/repo/main/bad.edn');
  await command(page, '(sample-banks "kick")');
  expect(await output(page)).toBe('No sample banks match "kick".');
  // the app still evaluates
  await command(page, '(seq :bd)');
  await expect.poll(() => page.evaluate(() => window.__REPULSE_APP__.playing())).toBe(true);
  await command(page, '(stop)');
  expect(con.errors.filter((e) => e.startsWith('pageerror'))).toEqual([]);
});
