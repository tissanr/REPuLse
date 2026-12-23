import { mkdirSync, mkdtempSync, writeFileSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { expect, type Page, test } from './helpers/coverage';
import { exportBuffer, loadApp, monoOf } from './helpers/app-export';
import { estimatePitch, rms } from './helpers/audio-analysis';
import { wav16Mono } from './helpers/sample-fixtures';

// Phase SMP1 — local sample banks: a folder imported through "+ add samples…"
// (the hidden <input webkitdirectory>) and through a drop on the window, stored
// in IndexedDB, registered as local://bank/i, played by the offline export,
// forgotten again; the remote-name collision rule, the 200 MB quota and the
// share-link warning.
//
// The kit is generated per run: four 0.3 s sines whose pitch tells the index —
// natural order is hat2 (220 Hz), hat10 (330 Hz), kick (440 Hz), snare (660 Hz);
// a plain string sort would put hat10 first.

const SR = 22050;
const KIT: Record<string, number> = { 'hat2.wav': 220, 'hat10.wav': 330, 'kick.wav': 440, 'snare.wav': 660 };
const ORDER = [220, 330, 440, 660];

function tone(hz: number): Buffer {
  return wav16Mono(Array.from({ length: Math.round(0.3 * SR) }, (_, i) => 0.6 * Math.sin((2 * Math.PI * hz * i) / SR)), SR);
}

/** A temp folder <name>/ with the kit (plus a README the import must skip). */
function kitDir(name = 'my-kit', files: Record<string, number> = KIT): string {
  const root = mkdtempSync(join(tmpdir(), 'repulse-kit-'));
  const dir = join(root, name);
  mkdirSync(dir);
  for (const [f, hz] of Object.entries(files)) writeFileSync(join(dir, f), tone(hz));
  writeFileSync(join(dir, 'README.txt'), 'not a sample');
  return dir;
}

const output = (page: Page) => page.locator('#output');

async function run(page: Page, code: string) {
  await page.evaluate((c) => window.__REPULSE_APP__.evaluate(c), code);
}

async function openSession(page: Page) {
  const head = page.locator('#outline-panel .ol-session-head');
  await expect(head).toBeVisible();
  if ((await head.getAttribute('aria-expanded')) !== 'true') await head.click();
  await expect(page.locator('#outline-panel .ol-add-samples')).toBeVisible();
}

async function importWithButton(page: Page, dir: string) {
  await openSession(page);
  const [chooser] = await Promise.all([
    page.waitForEvent('filechooser'),
    page.locator('#outline-panel .ol-add-samples').click(),
  ]);
  await chooser.setFiles(dir);
}

/**
 * Dispatch a drop of folder `folder` on the window. The dataTransfer is a
 * stand-in exposing what the handler reads (types, items[].webkitGetAsEntry,
 * files) with FileSystemEntry-like objects, because a synthetic DataTransfer
 * gives no directory entries. sizeMb > 0 adds one file of that size (quota).
 */
async function dropFolder(page: Page, folder: string, files: Record<string, number>, sizeMb = 0) {
  const payload = Object.fromEntries(Object.entries(files).map(([f, hz]) => [f, tone(hz).toString('base64')]));
  await page.evaluate(
    ({ folder, payload, sizeMb }) => {
      const fileEntry = (name: string, file: File) => ({
        isFile: true, isDirectory: false, name, fullPath: `/${folder}/${name}`,
        file: (ok: (f: File) => void) => ok(file),
      });
      const children: unknown[] = Object.entries(payload).map(([name, b64]) => {
        const bin = Uint8Array.from(atob(b64 as string), (c) => c.charCodeAt(0));
        return fileEntry(name, new File([bin], name, { type: 'audio/wav' }));
      });
      if (sizeMb > 0) {
        const mb = new Uint8Array(1024 * 1024);
        children.push(fileEntry('big.wav', new File(Array(sizeMb).fill(mb), 'big.wav', { type: 'audio/wav' })));
      }
      let served = false;
      const dir = {
        isFile: false, isDirectory: true, name: folder, fullPath: `/${folder}`,
        createReader: () => ({
          // async, like the real API (batches until an empty one)
          readEntries: (ok: (es: unknown[]) => void) => {
            const batch = served ? [] : children;
            served = true;
            setTimeout(() => ok(batch), 0);
          },
        }),
      };
      const dt = { types: ['Files'], files: [], items: [{ kind: 'file', webkitGetAsEntry: () => dir }] };
      const ev = new Event('drop', { bubbles: true, cancelable: true });
      Object.defineProperty(ev, 'dataTransfer', { value: dt });
      document.body.dispatchEvent(ev);
    },
    { folder, payload, sizeMb },
  );
}

async function storedPitches(page: Page, bank: string, n: number): Promise<number[]> {
  const out: number[] = [];
  for (let i = 0; i < n; i++) {
    const s = await page.evaluate(
      ({ b, i }) => window.__REPULSE_APP__.localSample(b, i) as Promise<{ sampleRate: number; left: number[] }>,
      { b: bank, i },
    );
    out.push(estimatePitch(s.left, s.sampleRate, 100, 1000));
  }
  return out;
}

const localBanks = (page: Page) =>
  page.evaluate(() => window.__REPULSE_APP__.localBanks() as Promise<Record<string, { count: number; source: string }>>);

test.beforeEach(async ({ page }) => {
  await loadApp(page);
});

test('"+ add samples…" imports a folder as a bank in natural order; it survives a reload and plays', async ({ page }) => {
  test.setTimeout(90_000);
  await importWithButton(page, kitDir());
  await expect(output(page)).toHaveText('Loaded 4 samples into :my-kit', { timeout: 15_000 });
  await run(page, '(local-samples)');
  await expect(output(page)).toHaveText('("my-kit")');
  await expect(page.locator('#outline-panel .ol-session-src', { hasText: 'local: my-kit (4)' })).toBeVisible();

  const pitches = await storedPitches(page, 'my-kit', 4);
  pitches.forEach((p, i) => expect(Math.abs(p - ORDER[i])).toBeLessThan(ORDER[i] * 0.03));

  // a reload registers the stored bank again without re-importing
  await page.reload();
  await page.waitForFunction(() => !!window.__REPULSE_APP__ && !!window.__REPULSE_EDITOR__);
  await expect.poll(() => page.evaluate(() => window.__REPULSE_APP__.audioBackend()), { timeout: 15_000 })
    .toBe('audioworklet+wasm');
  await expect.poll(async () => { await run(page, '(local-samples)'); return output(page).textContent(); })
    .toBe('("my-kit")');
  const wav = await exportBuffer(page, '(track :a (seq (sound :my-kit 1)))\n(export 1)');
  const mono = monoOf(wav);
  expect(rms(mono)).toBeGreaterThan(0.01);
  const voiced = mono.slice(0, Math.round(0.25 * wav.sampleRate));
  expect(Math.abs(estimatePitch(voiced, wav.sampleRate, 100, 1000) - 330)).toBeLessThan(10);

  await run(page, '(forget-samples :my-kit)');
  await expect(output(page)).toHaveText('forgot :my-kit');
  await run(page, '(local-samples)');
  await expect(output(page)).toHaveText('()');
  await expect.poll(async () => Object.keys(await localBanks(page))).toEqual([]);
});

test('a folder dropped on the window gives the same bank', async ({ page }) => {
  await dropFolder(page, 'my-kit', KIT);
  await expect(output(page)).toHaveText('Loaded 4 samples into :my-kit', { timeout: 15_000 });
  await run(page, '(local-samples)');
  await expect(output(page)).toHaveText('("my-kit")');
  expect(await localBanks(page)).toEqual({ 'my-kit': expect.objectContaining({ count: 4, source: 'files' }) });
  const pitches = await storedPitches(page, 'my-kit', 4);
  pitches.forEach((p, i) => expect(Math.abs(p - ORDER[i])).toBeLessThan(ORDER[i] * 0.03));
});

test('a folder named like a remote bank becomes <name>-local', async ({ page }) => {
  await page.route('https://samples.test/**', (r) =>
    r.fulfill({ status: 200, contentType: 'application/json', headers: { 'Access-Control-Allow-Origin': '*' },
                body: JSON.stringify({ _base: 'https://samples.test/', dirt: ['dirt/a.wav'] }) }));
  await run(page, '(samples! "https://samples.test/manifest.json")');
  await expect.poll(async () => { await run(page, '(sample-banks "dirt")'); return output(page).textContent(); })
    .toContain('dirt');
  await importWithButton(page, kitDir('dirt', { 'one.wav': 440 }));
  await expect(output(page)).toHaveText('Loaded 1 sample into :dirt-local (a remote bank :dirt exists)', { timeout: 15_000 });
  await run(page, '(local-samples)');
  await expect(output(page)).toHaveText('("dirt-local")');
});

test('an import over the 200 MB quota is refused and nothing is stored', async ({ page }) => {
  test.setTimeout(90_000);
  await dropFolder(page, 'huge', { 'a.wav': 440 }, 201);
  await expect(output(page)).toHaveText(
    /^Import refused: 201\.0 MB would exceed the 200 MB limit for local samples \(0\.0 MB in use\)/,
    { timeout: 30_000 });
  expect(await localBanks(page)).toEqual({});
  await run(page, '(local-samples)');
  await expect(output(page)).toHaveText('()');
});

test('a share link of a project that uses a local bank warns that it is not included', async ({ page, context }) => {
  await context.grantPermissions(['clipboard-read', 'clipboard-write']);
  await dropFolder(page, 'my-kit', KIT);
  await expect(output(page)).toHaveText('Loaded 4 samples into :my-kit', { timeout: 15_000 });
  await page.evaluate(() => {
    const v = window.__REPULSE_EDITOR__;
    v.dispatch({ changes: { from: 0, to: v.state.doc.length, insert: '(track :a (seq (sound :my-kit 0)))' } });
  });
  await page.locator('#share-btn').click();
  await expect(output(page)).toHaveText(
    'URL copied to clipboard. Note: :my-kit is a local sample bank and is not included in the link');
});
