import { readFileSync } from 'node:fs';
import { expect, type Page, test } from './helpers/coverage';

// Phase TEST4 D3 — the accessible structure of the main layout states as ARIA
// snapshots (platform-independent, unlike pixel screenshots), plus geometric
// invariants at 1280×800 and 1024×700: the editor stays ≥ 500 px wide, nothing
// overflows horizontally and the status head stays visible.
//
// The templates below are partial matches (Playwright's default): they list the
// landmarks, buttons and labels each state must expose. Dynamic text (cycle
// counter, times, counts) is matched by regex.

declare global {
  interface Window {
    __REPULSE_EDITOR__: any;
    __REPULSE_APP__: any;
    __REPULSE_BUFFERS__: any;
  }
}

const LIBRARY = JSON.parse(readFileSync('app/public/snippets/library.json', 'utf8'));

async function load(page: Page) {
  await page.addInitScript(() => {
    try { localStorage.clear(); } catch {}
  });
  await page.route('**/snippets/library.json', (r) =>
    r.fulfill({ contentType: 'application/json', body: JSON.stringify(LIBRARY) }));
  await page.route('**/api/snippets*', (r) =>
    r.fulfill({ contentType: 'application/json', body: JSON.stringify(LIBRARY.snippets) }));
  await page.route('**/api/ai-models', (r) =>
    r.fulfill({ contentType: 'application/json', body: JSON.stringify({ data: [] }) }));
  await page.goto('/');
  await page.waitForFunction(() => !!window.__REPULSE_EDITOR__ && !!window.__REPULSE_APP__);
}

async function altEnter(page: Page, text: string) {
  await page.evaluate((t) => {
    const v = window.__REPULSE_EDITOR__;
    v.dispatch({ changes: { from: 0, to: v.state.doc.length, insert: t }, selection: { anchor: 0 } });
    v.focus();
  }, text);
  await page.keyboard.press('Alt+Enter');
}

const TWO_TRACKS = '(track :a (seq :bd))\n(track :b (seq :hh :hh))';

/** The header every state shows; play/stop and the status dot depend on playback. */
const header = (playing: boolean) => `
- banner:
  - heading "REPuLse" [level=1]
  - button "tap tempo"
  - button "snippet library"
  - button "evaluation history"
  - button "capture MIDI notes"
  - button "share"
  - button ${playing ? '"■ stop"' : '"▶ play"'}
  - img ${playing ? '"playing"' : '"stopped"'}
- spinbutton /click to edit/: /\\d+/
- text: /BPM/`;

/** Buffer tabs, editor, command bar, footer and the AI rail. */
const editor = (tabs = '- button "main"') => `
${tabs}
- button "+"
- button "export"
- button "import"
- textbox`;
const footer = (ai = '- button "Toggle AI assistant"') => `
- contentinfo: Alt+Enter to eval
${ai}`;

/** Each state: how to reach it from a fresh page, and its ARIA template. */
const STATES: Record<string, { setup: (page: Page) => Promise<void>; aria: string }> = {
  'first visit': {
    setup: async () => {},
    aria: `${header(false)}
- button "‹"${editor()}
- text: /Welcome to REPuLse! Loaded :\\w+ — press Alt\\+Enter to play/
- textbox
- text: viz
- button "▦ punch"
- button "◐ level"${footer()}`,
  },
  'two tracks playing': {
    setup: async (page) => {
      await altEnter(page, TWO_TRACKS);
      await expect.poll(() => page.evaluate(() => window.__REPULSE_APP__.tracks())).toEqual(['a', 'b']);
    },
    aria: `${header(true)}${editor()}
- text: /track :b playing/
- textbox
- button ":a"
- button ":b"${footer()}`,
  },
  'eval error': {
    setup: async (page) => {
      await altEnter(page, '(sek :bd :sd)');
      await expect(page.locator('#output')).toHaveText(/^Error: /);
    },
    aria: `${header(false)}${editor()}
- text: "=> Error: Undefined symbol: sek — did you mean seq? >"${footer()}`,
  },
  'inspector open on a track': {
    setup: async (page) => {
      await altEnter(page, TWO_TRACKS);
      await page.locator('#outline-panel .ol-row[data-id="track::a"]').click();
      await expect(page.locator('#inspector')).toBeVisible();
    },
    aria: `${header(true)}
- button /track :a L1/
- button /track :b L2/
- text: /track :a/
- button "↗ L1"
- button "close inspector"
- button "M"
- button "S"
- text: live${editor()}${footer()}`,
  },
  'history panel open': {
    setup: async (page) => {
      await altEnter(page, TWO_TRACKS);
      await page.locator('#history-toggle-btn').click();
    },
    aria: `${header(true)}${editor()}
- text: history
- button "clear history"
- button "×"
- text: evaluations
- button /^#1 .* \\+2 -0$/${footer()}`,
  },
  'snippet panel open': {
    setup: async (page) => {
      await page.locator('#snippet-toggle-btn').click();
      await expect(page.locator('.snippet-card').first()).toBeVisible();
    },
    aria: `${header(false)}${editor()}
- text: Snippets
- textbox "search snippets"
- combobox "filter by tag":
  - option "all tags" [selected]
- combobox "sort order"
- textbox "filter by author"
- button "close snippet library"
- text: /Four on the Floor/
- button "▶ solo"
- button "⊕ mix"
- button "↓ insert"${footer()}`,
  },
  'assistant rail open': {
    setup: async (page) => {
      await page.locator('#ai-rail').click();
      await expect(page.locator('#ai-rail')).toHaveAttribute('aria-expanded', 'true');
    },
    aria: `${header(false)}${editor()}${footer(`- paragraph: AI assistant is disabled.
- paragraph: /Enable it to chat with an AI/
- button "Enable AI assistant"
- button "Toggle AI assistant" [expanded]`)}`,
  },
  'two buffers': {
    setup: async (page) => {
      await page.evaluate(() => window.__REPULSE_BUFFERS__.create('drums', '(track :kick (seq :bd))'));
    },
    aria: `${header(false)}
- button "track :kick L1"${editor(`- button "main"
- button "drums"
- button "delete buffer drums"`)}${footer()}`,
  },
};

test.describe.configure({ mode: 'parallel' });

for (const [name, { setup, aria }] of Object.entries(STATES)) {
  test(`aria: ${name}`, async ({ page }) => {
    await page.setViewportSize({ width: 1280, height: 800 });
    await load(page);
    await setup(page);
    if (process.env.REPULSE_DUMP_ARIA) {
      console.log(`=== ${name}\n${await page.locator('#app').ariaSnapshot({ depth: Number(process.env.REPULSE_DUMP_ARIA) })}`);
      return;
    }
    await expect(page.locator('#app')).toMatchAriaSnapshot(aria);
    await page.evaluate(() => window.__REPULSE_APP__.evaluate('(stop)'));
  });

  test(`geometry at 1280×800 and 1024×700: ${name}`, async ({ page }) => {
    await page.setViewportSize({ width: 1280, height: 800 });
    await load(page);
    await setup(page);
    for (const [w, h] of [[1280, 800], [1024, 700]] as const) {
      await page.setViewportSize({ width: w, height: h });
      await page.waitForTimeout(100); // let the layout settle after the resize
      const g = await page.evaluate(() => {
        const ed = document.getElementById('editor-container')!.getBoundingClientRect();
        const sh = document.getElementById('status-head');
        const r = sh?.getBoundingClientRect();
        return {
          editor: ed.width,
          scrollWidth: document.documentElement.scrollWidth,
          innerWidth: window.innerWidth,
          statusHead: !!r && r.width > 0 && r.height > 0 && r.bottom > 0 && r.top < window.innerHeight
            && getComputedStyle(sh!).visibility !== 'hidden',
        };
      });
      expect(g.editor, `editor width at ${w}×${h}`).toBeGreaterThanOrEqual(500);
      expect(g.scrollWidth, `no horizontal overflow at ${w}×${h}`).toBeLessThanOrEqual(g.innerWidth);
      expect(g.statusHead, `status head visible at ${w}×${h}`).toBe(true);
    }
    await page.evaluate(() => window.__REPULSE_APP__.evaluate('(stop)'));
  });
}
