import { expect, type Page, test } from './helpers/coverage';
import { readFileSync } from 'node:fs';

// Phase TEST3 — editor behaviour of the full app page: completion, hover docs,
// syntax classes, Ctrl/Cmd+K S, comment toggle and Alt+Enter.
//
// Hover docs are generated from app/src/repulse/content/builtin_meta.edn into
// app/src/repulse/lisp-lang/builtins.generated.js (npm run gen:ai-docs); hover.js reads them.

declare global {
  interface Window {
    __REPULSE_EDITOR__: any;
    __REPULSE_APP__: any;
  }
}

async function load(page: Page, text = '') {
  await page.addInitScript(() => {
    try { localStorage.clear(); } catch {}
  });
  await page.setViewportSize({ width: 1280, height: 800 });
  await page.goto('/');
  await page.waitForFunction(() => !!window.__REPULSE_EDITOR__ && !!window.__REPULSE_APP__);
  await setText(page, text);
}

async function setText(page: Page, text: string, anchor = 0, head = anchor) {
  await page.evaluate(
    ([t, a, h]) => {
      const v = window.__REPULSE_EDITOR__;
      v.dispatch({
        changes: { from: 0, to: v.state.doc.length, insert: t },
        selection: { anchor: a, head: h },
      });
      v.focus();
    },
    [text, anchor, head] as const,
  );
}

const doc = (page: Page) => page.evaluate(() => window.__REPULSE_EDITOR__.state.doc.toString());

test('E1: typing (slid and (mas offers slider and master with their detail text', { tag: '@cross' }, async ({ page }) => {
  await load(page);
  await page.locator('#editor-container .cm-content').click();
  await page.keyboard.type('(slid');
  const popup = page.locator('.cm-tooltip-autocomplete');
  await expect(popup).toBeVisible();
  const item = popup.locator('li', { has: page.locator('.cm-completionLabel', { hasText: /^slider$/ }) });
  await expect(item).toHaveCount(1);
  await expect(item.locator('.cm-completionDetail')).toContainText(
    '(slider value min max [:log|:lin]) — a number drawn as a draggable slider in the editor',
  );

  await setText(page, '');
  await page.keyboard.type('(mas');
  await expect(popup).toBeVisible();
  const master = popup.locator('li', { has: page.locator('.cm-completionLabel', { hasText: /^master$/ }) });
  await expect(master).toHaveCount(1);
  await expect(master.locator('.cm-completionDetail')).toContainText(
    '(master [:gain dB] [:limiter false] (fx …) …) — output gain + global effect chain; at most one per buffer',
  );
});

test('E2: hovering master and slider shows the signature line', { tag: '@cross' }, async ({ page }) => {
  const text = '(master (fx :reverb 0.3))\n(amp (slider 0.7 0 1) (seq :c4))';
  // the cursor sits inside the slider form: otherwise it is drawn as a widget
  await load(page);
  await setText(page, text, text.indexOf('slider') + 2);
  const hover = async (needle: string) => {
    const { x, y } = await page.evaluate((n) => {
      const v = window.__REPULSE_EDITOR__;
      const r = v.coordsAtPos(v.state.doc.toString().indexOf(n) + 2);
      return { x: r.left + 1, y: (r.top + r.bottom) / 2 };
    }, needle);
    await page.mouse.move(0, 0);
    await page.mouse.move(x, y, { steps: 4 });
  };
  await hover('master');
  await expect(page.locator('.cm-tooltip-hover .repulse-hover-sig')).toHaveText('(master [:gain dB] [:limiter true|false] (fx :name …) …)');
  await hover('slider');
  await expect(page.locator('.cm-tooltip-hover .repulse-hover-sig')).toHaveText(
    '(slider value min max) or (slider value min max :log)',
  );
});

test('E3: master is highlighted like fx, slider like amp', { tag: '@cross' }, async ({ page }) => {
  const text = '(fx :reverb 0.3)\n(master (fx :delay 0.2))\n(amp (slider 0.7 0 1) (seq :c4))\n(def kick 1)';
  await load(page);
  // the cursor sits inside the slider form: otherwise it is drawn as a widget
  await setText(page, text, text.indexOf('slider') + 2);
  const classes = await page.evaluate(() => {
    const out: Record<string, string> = {};
    for (const s of Array.from(document.querySelectorAll('#editor-container .cm-line span'))) {
      const t = s.textContent ?? '';
      if (['fx', 'master', 'amp', 'slider', 'kick'].includes(t) && !(t in out)) out[t] = s.className;
    }
    return out;
  });
  expect(classes.fx).toBeTruthy();
  expect(classes.master).toBe(classes.fx);
  expect(classes.slider).toBe(classes.amp);
  expect(classes.master).toBe(classes.slider); // all four are BuiltinName tokens
  expect(classes.kick).not.toBe(classes.fx); // a user symbol is styled differently
});

// Phase QA4 — hover docs and highlighting come from builtin_meta.edn (via docs/ai/builtins.json,
// generated from the same file), including names that had no hover text before.
test('E2b: hover shows the :signature from builtin_meta.edn for defn, legato and slice', { tag: '@cross' }, async ({ page }) => {
  const meta = JSON.parse(readFileSync('docs/ai/builtins.json', 'utf8')) as Record<string, { signature: string }>;
  const text = '(defn twice [p] (fast 2 p))\n(legato 0.5 (seq :bd))\n(slice 4 "0 2" (seq :bd))\n(play :x 1)';
  await load(page);
  await setText(page, text, text.length);
  const hover = async (needle: string, offset = 2) => {
    const { x, y } = await page.evaluate(([n, o]) => {
      const v = window.__REPULSE_EDITOR__;
      const r = v.coordsAtPos(v.state.doc.toString().indexOf(n as string) + (o as number));
      return { x: r.left + 1, y: (r.top + r.bottom) / 2 };
    }, [needle, offset] as const);
    await page.mouse.move(0, 0);
    await page.mouse.move(x, y, { steps: 4 });
  };
  for (const name of ['defn', 'legato', 'slice']) {
    await hover(`(${name} `, 2);
    await expect(page.locator('.cm-tooltip-hover .repulse-hover-sig')).toHaveText(meta[name].signature);
  }
  expect(meta.play).toBeUndefined();
  await hover('(play ', 2);
  await page.waitForTimeout(600);
  await expect(page.locator('.cm-tooltip-hover .repulse-hover-sig')).toHaveCount(0);
});

test('E3b: samples!, + and not= are BuiltinName tokens like amp', { tag: '@cross' }, async ({ page }) => {
  const text = '(samples! "x")\n(+ 1 2)\n(not= a b)\n(keys m)\n(amp 1 (seq :c4))\n(def kick 1)';
  await load(page);
  // the cursor sits at the end, outside every form, so no widget replaces a token
  await setText(page, text, text.length);
  const classes = await page.evaluate(() => {
    const out: Record<string, string> = {};
    for (const s of Array.from(document.querySelectorAll('#editor-container .cm-line span'))) {
      const t = s.textContent ?? '';
      if (['samples!', '+', 'not=', 'keys', 'amp', 'kick'].includes(t) && !(t in out)) out[t] = s.className;
    }
    return out;
  });
  expect(classes.amp).toBeTruthy();
  for (const n of ['samples!', '+', 'not=', 'keys']) expect(classes[n]).toBe(classes.amp);
  expect(classes.kick).not.toBe(classes.amp); // a user symbol is styled differently
});

test('E4: Ctrl/Cmd+K S wraps numbers in (slider …) and unwraps again', { tag: '@cross' }, async ({ page }) => {
  await load(page);
  const wrap = async (text: string, needle: string) => {
    const pos = text.indexOf(needle) + 1;
    await setText(page, text, pos);
    await page.keyboard.press('ControlOrMeta+k');
    await page.keyboard.press('s');
  };

  await wrap('(fx :filter :freq 800)', '800');
  expect(await doc(page)).toBe('(fx :filter :freq (slider 800 20 20000))');

  await wrap('(fx :filter 800)', '800');
  expect(await doc(page)).toBe('(fx :filter (slider 800 20 20000))');

  await wrap('(amp 1.5 (seq :c4))', '1.5');
  expect(await doc(page)).toBe('(amp (slider 1.5 0 1.5) (seq :c4))');

  // the cursor is on the literal inside the slider: the same chord unwraps it
  await page.keyboard.press('ControlOrMeta+k');
  await page.keyboard.press('s');
  expect(await doc(page)).toBe('(amp 1.5 (seq :c4))');
});

const THREE = '(seq :bd :sd)\n(fast 2 (seq :hh))\n(rev (seq :cp))';

/** Shift+Mod+7 without depending on the CI keyboard layout (German: / needs Shift). */
async function shiftMod7(page: Page) {
  await page.keyboard.down('Shift');
  await page.keyboard.press('ControlOrMeta+Digit7');
  await page.keyboard.up('Shift');
}

test('E5: comment toggle with Shift+Mod+7 and Mod+/', { tag: '@cross' }, async ({ page }) => {
  await load(page);

  // German layout: Shift+Ctrl/Cmd+7
  await setText(page, THREE, 0, THREE.length);
  await shiftMod7(page);
  const commented = await doc(page);
  expect(commented.split('\n').every((l) => l.startsWith(';'))).toBe(true);
  expect(commented.split('\n')).toHaveLength(3);
  await shiftMod7(page);
  expect(await doc(page)).toBe(THREE);

  // US layout: Ctrl/Cmd+/ (default keymap)
  await setText(page, THREE, 0, THREE.length);
  await page.keyboard.press('ControlOrMeta+/');
  expect((await doc(page)).split('\n').every((l) => l.startsWith(';'))).toBe(true);
  await page.keyboard.press('ControlOrMeta+/');
  expect(await doc(page)).toBe(THREE);
});

test('E6: Alt+Enter still evaluates after the comment-toggle binding', async ({ page }) => {
  await load(page);
  await setText(page, '(seq :bd :sd)', 0, 13);
  await shiftMod7(page);
  await shiftMod7(page);
  expect(await doc(page)).toBe('(seq :bd :sd)');
  await page.keyboard.press('Alt+Enter');
  await expect(page.locator('#output')).toHaveText(
    'playing pattern — Alt+Enter to re-evaluate, (stop) to stop',
  );
  await page.evaluate(() => window.__REPULSE_APP__.evaluate('(stop)'));
});

// Phase TEST4 A3 — highlight, hover and completion sweeps over every name. The
// names come from the app env (E7) and from builtin_meta.edn via
// docs/ai/builtins.json (E8, E9); operator names (+, ->>, not=, samples!, …) are
// the point of these tests, so none is skipped.

const META = JSON.parse(readFileSync('docs/ai/builtins.json', 'utf8')) as Record<string, { signature: string }>;
/** bound in the env but deliberately undocumented (see builtins-meta.spec.ts) */
const ENV_EXCLUDED = new Set(['play']);
const PER_LINE = 6;

/** "(a) (b) …" with PER_LINE forms per line, plus each name's offset in the text. */
function grid(names: string[]) {
  const lines: string[] = [];
  const at: Record<string, number> = {};
  let offset = 0;
  for (let i = 0; i < names.length; i += PER_LINE) {
    const parts: string[] = [];
    let col = 0;
    for (const n of names.slice(i, i + PER_LINE)) {
      at[n] = offset + col + 1;
      parts.push(`(${n})`);
      col += n.length + 3;
    }
    const line = parts.join(' ');
    lines.push(line);
    offset += line.length + 1;
  }
  return { text: `${lines.join('\n')}\n(amp 1 (seq :c4))\n`, at };
}

test('E7: every env name is highlighted as a BuiltinName, like amp', async ({ page }) => {
  await load(page);
  await page.setViewportSize({ width: 1280, height: 2400 });
  const names: string[] = (await page.evaluate(() => window.__REPULSE_APP__.builtinNames()))
    .filter((n: string) => !ENV_EXCLUDED.has(n));
  expect(names.length).toBeGreaterThan(350);
  const { text } = grid(names);
  // the cursor sits at the end, outside every form, so no widget replaces a token
  await setText(page, text, text.length);
  // The parser works through a long document in time slices; on a slow runner
  // the last line is not highlighted yet right after the dispatch. It parses in
  // document order, so once `amp` on the last line is a token, every line is.
  await expect
    .poll(() =>
      page.evaluate(() =>
        Array.from(document.querySelectorAll('#editor-container .cm-line span')).some(
          (s) => s.textContent === 'amp',
        ),
      ),
    )
    .toBe(true);
  const classes = await page.evaluate(() => {
    const out: Record<string, string> = {};
    for (const s of Array.from(document.querySelectorAll('#editor-container .cm-line span'))) {
      const t = s.textContent ?? '';
      if (!(t in out)) out[t] = s.className;
    }
    return out;
  });
  expect(classes.amp).toBeTruthy();
  const wrong = names.filter((n) => classes[n] !== classes.amp)
    .map((n) => `${n}: ${classes[n] ?? 'not rendered as one token'}`);
  expect(wrong, 'names not highlighted like amp').toEqual([]);
});

test.describe('E8: hover shows the builtin_meta.edn signature for every documented name', () => {
  test.describe.configure({ mode: 'parallel' });
  const all = Object.keys(META).sort();
  const CHUNKS = 4;
  for (let c = 0; c < CHUNKS; c++) {
    const names = all.filter((_, i) => i % CHUNKS === c);
    test(`chunk ${c + 1}/${CHUNKS} (${names.length} names)`, async ({ page }) => {
      test.setTimeout(120_000);
      await load(page);
      await page.setViewportSize({ width: 1280, height: 1400 });
      const { text, at } = grid(names);
      await setText(page, text, text.length);
      // the middle of each token: on a one-character name its left edge is the
      // boundary to "(" and resolves to the list, not the name. The text does not
      // move, so all positions are read in one round trip.
      const coords: { x: number; y: number }[] = await page.evaluate((spans) => {
        const v = window.__REPULSE_EDITOR__;
        return spans.map(([pos, len]) => {
          const a = v.coordsAtPos(pos);
          const b = v.coordsAtPos(pos + len, -1);
          return { x: (a.left + b.right) / 2, y: (a.top + a.bottom) / 2 };
        });
      }, names.map((n) => [at[n], n.length] as [number, number]));
      // CodeMirror shows a hover tooltip after the pointer rests for its hover delay
      // (300 ms). A fake clock skips that wait: 436 real waits would add minutes.
      await page.clock.install();
      const readSig = () => page.evaluate(
        () => document.querySelector('.cm-tooltip-hover .repulse-hover-sig')?.textContent ?? null);
      for (let i = 0; i < names.length; i++) {
        const n = names[i];
        await page.mouse.move(0, 0);
        await page.clock.runFor(400); // the previous tooltip closes
        await page.mouse.move(coords[i].x, coords[i].y, { steps: 2 });
        await page.clock.runFor(400); // the hover delay passes, the tooltip renders
        let got = await readSig();
        for (let k = 0; got !== META[n].signature && k < 5; k++) {
          await page.clock.runFor(200);
          got = await readSig();
        }
        expect(got, `hover over ${n}`).toBe(META[n].signature);
      }
    });
  }
});

test('E9: typing the first 3 characters of every 11th name offers it', async ({ page }) => {
  await load(page);
  const sample = Object.keys(META).sort().filter((_, i) => i % 11 === 0);
  expect(sample.length).toBe(42); // ceil(names / 11); TL8 added 22 names
  const popup = page.locator('.cm-tooltip-autocomplete');
  const missing: string[] = [];
  for (const n of sample) {
    await setText(page, '');
    await page.keyboard.type(`(${n.slice(0, 3)}`);
    const item = popup.locator('.cm-completionLabel').filter({ hasText: new RegExp(`^${n.replace(/[.*+?^${}()|[\]\\/-]/g, '\\$&')}$`) });
    const shown = await item.first().waitFor({ timeout: 2000 }).then(() => true, () => false);
    if (!shown) missing.push(n);
    await page.keyboard.press('Escape');
  }
  expect(missing, 'names not offered after typing their first 3 characters').toEqual([]);
});

// Phase WS7 — argument hints above the cursor and rhythm names on hover.
async function typeInEditor(page: Page, text: string) {
  await load(page);
  await page.locator('#editor-container .cm-content').click();
  await page.keyboard.type(text);
}
const hintBox = (page: Page) => page.locator('.cm-tooltip.repulse-arg-hint');
const activeParam = (page: Page) => page.locator('.repulse-arg-hint .repulse-arg-hint-active');

test('WS7-1: (euclidean 5 8 shows the hint with val active, :bd moves it to rot', async ({ page }) => {
  await typeInEditor(page, '(euclidean 5 8 ');
  await expect(hintBox(page)).toHaveText('(euclidean k n val)');
  await expect(activeParam(page)).toHaveText('val');
  await page.keyboard.type(':bd ');
  await expect(hintBox(page)).toHaveText('(euclidean k n val rot)');
  await expect(activeParam(page)).toHaveText('rot');
});

test('WS7-2: hpq picks the two-argument form; seq keeps val; export :song :tail highlights secs', async ({ page }) => {
  await typeInEditor(page, '(hpq 0.5 ');
  await expect(hintBox(page)).toHaveText('(hpq q pat)');
  await expect(activeParam(page)).toHaveText('pat');
  await setText(page, '');
  await page.keyboard.type('(seq :bd :sd :hh ');
  await expect(hintBox(page)).toHaveText('(seq val ...)');
  await expect(activeParam(page)).toHaveText('val');
  await setText(page, '');
  await page.keyboard.type('(export :song :tail ');
  // SMP1 added [:from a] [:to b] to the :song form
  await expect(hintBox(page)).toContainText('(export :song [:tail secs] [:realtime] [:from a] [:to b])');
  await expect(activeParam(page)).toHaveText('secs');
});

test('WS7-3: nested lists use the innermost builtin, then the outer one after the )', async ({ page }) => {
  await load(page);
  const text = '(fast 2 (euclidean 3 8 :bd))';
  await setText(page, text, text.indexOf(':bd') + 4); // after ":bd "-slot, before the inner )
  await page.evaluate(() => {
    const v = window.__REPULSE_EDITOR__;
    v.dispatch({ changes: { from: v.state.doc.length - 2, insert: ' ' }, selection: { anchor: v.state.doc.length - 1 } });
  });
  await expect(hintBox(page)).toContainText('(euclidean k n val rot)');
  await expect(activeParam(page)).toHaveText('rot');
  await setText(page, text, text.length - 1); // right after the inner )
  await expect(hintBox(page)).toHaveText('(fast factor pat)');
  await expect(activeParam(page)).toHaveText('pat');
});

test('WS7-4: Escape, leaving the list and a selection hide the hint', async ({ page }) => {
  await load(page);
  const text = '(euclidean 5 8 ) :x';
  await setText(page, text, '(euclidean 5 8 '.length);
  await expect(hintBox(page)).toBeVisible();
  await page.keyboard.press('Escape');
  await expect(hintBox(page)).toHaveCount(0);
  await setText(page, text, text.length); // outside any list
  await expect(hintBox(page)).toHaveCount(0);
  await setText(page, text, '(euclidean 5 8 '.length);
  await expect(hintBox(page)).toBeVisible();
  await setText(page, text, 1, 5); // selection
  await expect(hintBox(page)).toHaveCount(0);
});

test('WS7-5: the hint and the completion popup are both visible and do not overlap', async ({ page }) => {
  await typeInEditor(page, '(euclidean 5 8 ');
  await expect(hintBox(page)).toBeVisible();
  await page.keyboard.type(':b');
  const popup = page.locator('.cm-tooltip-autocomplete');
  await expect(popup).toBeVisible();
  await expect(hintBox(page)).toBeVisible();
  const a = (await hintBox(page).boundingBox())!;
  const b = (await popup.boundingBox())!;
  const overlap = a.x < b.x + b.width && b.x < a.x + a.width && a.y < b.y + b.height && b.y < a.y + a.height;
  expect(overlap).toBe(false);
});

test('WS7-6: hovering euclidean / struct names the traditional rhythm', async ({ page }) => {
  await load(page);
  const hoverLine = async (text: string, needle: string) => {
    await setText(page, text, text.length);
    const { x, y } = await page.evaluate(([t, n]) => {
      const v = window.__REPULSE_EDITOR__;
      const r = v.coordsAtPos(v.state.doc.toString().indexOf(n) + 2);
      return { x: r.left + 1, y: (r.top + r.bottom) / 2 };
    }, [text, needle]);
    await page.mouse.move(0, 0);
    await page.mouse.move(x, y, { steps: 4 });
    await expect(page.locator('.cm-tooltip-hover .repulse-hover-sig')).toBeVisible();
    return page.locator('.cm-tooltip-hover .repulse-hover-rhythm');
  };
  await expect(await hoverLine('(euclidean 3 8 :bd)\n(seq :hh)', 'euclidean')).toHaveText('3 in 8 — tresillo (Cuba, West Africa)');
  await expect(await hoverLine('(euclidean 5 8 :bd)\n(seq :hh)', 'euclidean')).toContainText('cinquillo');
  await expect(await hoverLine('(euclidean 3 8 :bd 1)\n(seq :hh)', 'euclidean')).toContainText('rotation 1 of 3 in 8 — tresillo');
  await expect(await hoverLine('(struct "t ~ ~ t ~ ~ t ~" (pure :hh))\n(seq :hh)', 'struct')).toContainText('tresillo');
  await expect(await hoverLine('(euclidean 4 8 :bd)\n(seq :hh)', 'euclidean')).toHaveCount(0);
});
