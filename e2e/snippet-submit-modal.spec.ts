import { readFileSync } from 'node:fs';
import { expect, type Page, test } from './helpers/coverage';

// Phase TEST4 C — the "share as snippet" modal (app/src/repulse/ui/snippet_submit_modal.cljs)
// and its API call (repulse.api/create-snippet!), against a mocked /api/snippets.
// The share button needs a GitHub login, so the tests open the modal through the
// QA3 hook __REPULSE_APP__.openSubmitModal() and drive everything else by hand.

declare global {
  interface Window {
    __REPULSE_EDITOR__: any;
    __REPULSE_APP__: any;
  }
}

const LIBRARY = JSON.parse(readFileSync('app/public/snippets/library.json', 'utf8'));
const CODE = '(track :kick (seq :bd :_ :bd :_))';

let posted: any[] = [];

async function load(page: Page, reply: (body: any) => { status: number; body: unknown }) {
  posted = [];
  await page.addInitScript(() => {
    try { localStorage.clear(); } catch {}
  });
  await page.setViewportSize({ width: 1280, height: 800 });
  await page.route('**/snippets/library.json', (r) =>
    r.fulfill({ contentType: 'application/json', body: JSON.stringify(LIBRARY) }));
  await page.route('**/api/snippets*', async (r) => {
    if (r.request().method() === 'POST') {
      const body = r.request().postDataJSON();
      posted.push(body);
      const { status, body: out } = reply(body);
      return r.fulfill({ status, contentType: 'application/json', body: JSON.stringify(out) });
    }
    return r.fulfill({ contentType: 'application/json', body: JSON.stringify(LIBRARY.snippets) });
  });
  await page.goto('/');
  await page.waitForFunction(() => !!window.__REPULSE_EDITOR__ && !!window.__REPULSE_APP__);
  await page.evaluate((c) => {
    const v = window.__REPULSE_EDITOR__;
    v.dispatch({ changes: { from: 0, to: v.state.doc.length, insert: c } });
  }, CODE);
  await page.evaluate(() => window.__REPULSE_APP__.evaluate('(bpm 128)'));
}

const modal = (page: Page) => page.locator('#snippet-submit-overlay');

async function open(page: Page) {
  // the tag suggestions come from the library, which loads with the panel
  await page.locator('#snippet-toggle-btn').click();
  await expect(page.locator('.snippet-card').first()).toBeVisible();
  await page.evaluate(() => window.__REPULSE_APP__.openSubmitModal());
  await expect(modal(page)).toBeVisible();
}

test('the modal shows the editor code and BPM and requires a title', async ({ page }) => {
  await load(page, () => ({ status: 201, body: {} }));
  await open(page);
  await expect(page.locator('#ssm-code-preview')).toHaveText(CODE);
  await expect(page.locator('#ssm-bpm')).toHaveValue('128');
  await expect(page.locator('#ssm-title')).toBeFocused();
  await page.locator('#ssm-submit-btn').click();
  await expect(page.locator('#ssm-error')).toHaveText('Title is required.');
  expect(posted).toEqual([]);
  // cancel closes without a request
  await page.locator('#ssm-cancel-btn').click();
  await expect(modal(page)).toBeHidden();
});

test('submit posts title, description, tags (chips and typed) and BPM, then shows a toast', async ({ page }) => {
  await load(page, (b) => ({ status: 201, body: { id: 'new-1', ...b } }));
  await open(page);
  await page.locator('#ssm-title').fill('My Kick');
  await page.locator('#ssm-desc').fill('a test groove');
  // a suggestion chip from the library's tags, toggled on, off and on again
  const chip = page.locator('#ssm-tag-suggestions .ssm-tag-chip[data-tag="house"]');
  await chip.click();
  await expect(page.locator('#ssm-tag-suggestions .ssm-tag-chip[data-tag="house"]')).toHaveClass(/ssm-tag-chip--on/);
  await page.locator('#ssm-tag-suggestions .ssm-tag-chip[data-tag="house"]').click();
  await expect(page.locator('#ssm-tag-suggestions .ssm-tag-chip[data-tag="house"]')).not.toHaveClass(/ssm-tag-chip--on/);
  await page.locator('#ssm-tag-suggestions .ssm-tag-chip[data-tag="house"]').click();
  // custom tags: Enter adds (normalised), × removes, blur adds
  await page.locator('#ssm-tag-input').fill('  Garage ');
  await page.locator('#ssm-tag-input').press('Enter');
  await expect(page.locator('#ssm-tag-custom')).toContainText('garage');
  await page.locator('#ssm-tag-input').fill('tmp');
  await page.locator('#ssm-tag-input').press(',');
  await page.locator('.ssm-tag-remove[data-tag="tmp"]').click();
  await expect(page.locator('#ssm-tag-custom')).not.toContainText('tmp');
  await page.locator('#ssm-tag-input').fill('lofi');
  await page.locator('#ssm-bpm').click(); // blur adds the typed tag
  await expect(page.locator('#ssm-tag-custom')).toContainText('lofi');
  await page.locator('#ssm-bpm').fill('700'); // clamped to the (bpm …) range
  await page.locator('#ssm-submit-btn').click();

  await expect(page.locator('.snippet-toast-ok')).toHaveText('"My Kick" shared!');
  await expect(modal(page)).toBeHidden();
  expect(posted).toHaveLength(1);
  expect(posted[0].title).toBe('My Kick');
  expect(posted[0].description).toBe('a test groove');
  expect(posted[0].code).toBe(CODE);
  expect(posted[0].bpm).toBe(640);
  expect([...posted[0].tags].sort()).toEqual(['garage', 'house', 'lofi']);
});

test('a server error stays in the modal and the button is usable again', async ({ page }) => {
  await load(page, () => ({ status: 401, body: { error: 'sign in to share snippets' } }));
  await open(page);
  await page.locator('#ssm-title').fill('Nope');
  await page.locator('#ssm-submit-btn').click();
  await expect(page.locator('#ssm-error')).toHaveText('sign in to share snippets');
  await expect(page.locator('#ssm-submit-btn')).toBeEnabled();
  await expect(page.locator('#ssm-submit-btn')).toHaveText('submit');
  await expect(modal(page)).toBeVisible();
  // Escape closes it
  await page.locator('#ssm-title').press('Escape');
  await expect(modal(page)).toBeHidden();
});

test('an empty editor is refused before any request', async ({ page }) => {
  await load(page, () => ({ status: 201, body: {} }));
  await page.evaluate(() => {
    const v = window.__REPULSE_EDITOR__;
    v.dispatch({ changes: { from: 0, to: v.state.doc.length, insert: '' } });
  });
  await open(page);
  await page.locator('#ssm-title').fill('Empty');
  await page.locator('#ssm-submit-btn').click();
  await expect(page.locator('#ssm-error')).toHaveText('Editor is empty.');
  expect(posted).toEqual([]);
  // a click on the backdrop closes the modal
  await modal(page).click({ position: { x: 5, y: 5 } });
  await expect(modal(page)).toBeHidden();
});
