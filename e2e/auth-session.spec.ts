import { expect, type Page, test } from './helpers/coverage';

// Phase TEST4 C — the signed-in side of the app: repulse.auth, ui/auth_button and
// the authenticated repulse.api calls (my ratings, star, report, delete) behind the
// snippet library. There is no real OAuth: /api/env points the Supabase client at
// a mocked host, and a session is seeded into localStorage under the key
// supabase-js reads (sb-<host>-auth-token). Every /api/* call is mocked.

declare global {
  interface Window {
    __REPULSE_EDITOR__: any;
    __REPULSE_APP__: any;
  }
}

const SB = 'https://repulse-test.supabase.test';
const USER = { id: '11111111-1111-4111-8111-111111111111', email: 'ada@example.test',
               aud: 'authenticated', role: 'authenticated',
               user_metadata: { full_name: 'Ada Test', user_name: 'ada' } };
const MINE = 'aaaaaaaa-0000-4000-8000-000000000001';
const THEIRS = 'bbbbbbbb-0000-4000-8000-000000000002';
const COMMUNITY = [
  { id: MINE, title: 'My Groove', author: 'ada', author_id: USER.id, tags: ['house'],
    description: 'mine', code: '(seq :bd :sd)', star_count: 0, avg_rating: 0 },
  { id: THEIRS, title: 'Their Loop', author: 'bob', author_id: 'someone-else', tags: ['techno'],
    description: 'theirs', code: '(seq :hh :hh)', star_count: 2, avg_rating: 4.5 },
];

type Call = { method: string; url: string; auth: string | null; body: any };
let calls: Call[] = [];

async function load(page: Page, signedIn = true) {
  calls = [];
  await page.setViewportSize({ width: 1280, height: 800 });
  await page.addInitScript(([s, user]) => {
    try {
      if (sessionStorage.getItem('auth-init')) return;
      sessionStorage.setItem('auth-init', '1');
      localStorage.clear();
      if (!s) return;
      const now = Math.floor(Date.now() / 1000);
      localStorage.setItem('sb-repulse-test-auth-token', JSON.stringify({
        access_token: 'test-access-token', token_type: 'bearer', expires_in: 3600,
        expires_at: now + 3600, refresh_token: 'test-refresh', user,
      }));
    } catch {}
  }, [signedIn, USER] as const);
  await page.route('**/api/env', (r) =>
    r.fulfill({ contentType: 'application/json', body: JSON.stringify({ url: SB, key: 'anon-key' }) }));
  await page.route(`${SB}/**`, (r) =>
    r.fulfill({ status: r.request().url().includes('/logout') ? 204 : 200,
                contentType: 'application/json', body: r.request().url().includes('/logout') ? '' : JSON.stringify(USER),
                headers: { 'Access-Control-Allow-Origin': '*', 'Access-Control-Allow-Headers': '*' } }));
  const record = (r: import('@playwright/test').Route) => {
    const req = r.request();
    calls.push({ method: req.method(), url: new URL(req.url()).pathname + new URL(req.url()).search,
                 auth: req.headers()['authorization'] ?? null, body: req.postDataJSON?.() ?? null });
  };
  await page.route('**/api/my-stars', (r) => {
    record(r);
    return r.fulfill({ contentType: 'application/json', body: JSON.stringify([{ snippet_id: THEIRS, rating: 3 }]) });
  });
  await page.route('**/api/snippets**', (r) => {
    record(r);
    const req = r.request();
    if (req.method() === 'GET') {
      return r.fulfill({ contentType: 'application/json', body: JSON.stringify(COMMUNITY) });
    }
    return r.fulfill({ contentType: 'application/json', body: JSON.stringify({ ok: true }) });
  });
  await page.goto('/');
  await page.waitForFunction(() => !!window.__REPULSE_EDITOR__ && !!window.__REPULSE_APP__);
}

const authBtn = (page: Page) => page.locator('#auth-btn');
/** The in-page dialog (ui/dialog.cljs): role dialog for prompts, alertdialog for alerts/confirms. */
const dlg = (page: Page) => page.locator('.rp-dialog');
const card = (page: Page, title: string) => page.locator('.snippet-card', { hasText: title });

test('signed out: the button offers GitHub sign-in and the library is the static one', async ({ page }) => {
  await load(page, false);
  await expect(authBtn(page)).toHaveText('sign in');
  await expect(authBtn(page)).toHaveAttribute('title', 'Sign in with GitHub');
  await page.locator('#snippet-toggle-btn').click();
  await expect(page.locator('.snippet-card').first()).toBeVisible();
  // the static library: no community snippet, stars disabled
  await expect(card(page, 'My Groove')).toHaveCount(0);
  await expect(page.locator('.snippet-star').first()).toBeDisabled();
  expect(calls.filter((c) => c.url.startsWith('/api/my-stars'))).toEqual([]);
});

test('signed in: name in the header, community library with my rating, star / report / delete', async ({ page }) => {
  await load(page);
  await expect(authBtn(page)).toHaveText('Ada Test');
  await expect(authBtn(page)).toHaveAttribute('title', 'Sign out');

  await page.locator('#snippet-toggle-btn').click();
  await expect(card(page, 'My Groove')).toBeVisible();
  await expect(card(page, 'Their Loop')).toBeVisible();
  const get = calls.find((c) => c.method === 'GET' && c.url.startsWith('/api/snippets'))!;
  expect(get.auth).toBe('Bearer test-access-token');
  // my rating of 3 from /api/my-stars
  await expect(card(page, 'Their Loop').locator('.snippet-star--filled')).toHaveCount(3);
  await expect(card(page, 'Their Loop')).toContainText('4.5 avg (2)');

  // rate 5
  await card(page, 'Their Loop').locator('.snippet-star[data-rating="5"]').click();
  await expect(card(page, 'Their Loop').locator('.snippet-star--filled')).toHaveCount(5);
  await expect.poll(() => calls.find((c) => c.url === `/api/snippets/${THEIRS}/star`)?.body).toEqual({ rating: 5 });
  expect(calls.find((c) => c.url === `/api/snippets/${THEIRS}/star`)!.auth).toBe('Bearer test-access-token');

  // report with a reason
  await card(page, 'Their Loop').locator('.snippet-report-btn').click();
  await dlg(page).getByRole('textbox').fill('spam');
  await dlg(page).getByRole('button', { name: 'OK' }).click();
  await expect(dlg(page)).toContainText('Thank you — the snippet has been flagged for review.');
  expect(calls.find((c) => c.url === `/api/snippets/${THEIRS}/report`)!.body).toEqual({ reason: 'spam' });
  await dlg(page).getByRole('button', { name: 'OK' }).click();
  await expect(dlg(page)).toHaveCount(0);

  // only my own snippet can be deleted
  await expect(card(page, 'Their Loop').locator('.snippet-delete-btn')).toHaveCount(0);
  await card(page, 'My Groove').locator('.snippet-delete-btn').click();
  await expect(dlg(page)).toContainText('Delete this snippet? This cannot be undone.');
  await dlg(page).getByRole('button', { name: 'Delete' }).click();
  await expect.poll(() => calls.some((c) => c.method === 'DELETE' && c.url === `/api/snippets/${MINE}`)).toBe(true);
});

test('signing out returns the button to "sign in"', async ({ page }) => {
  await load(page);
  await expect(authBtn(page)).toHaveText('Ada Test');
  await authBtn(page).click();
  await expect(authBtn(page)).toHaveText('sign in');
  await expect(authBtn(page)).toHaveAttribute('title', 'Sign in with GitHub');
});
