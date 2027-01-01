import { test as base, type Page } from '@playwright/test';
import { mkdirSync, writeFileSync } from 'node:fs';
import { join } from 'node:path';

// Phase TEST4 B1 — e2e coverage collection.
//
// Every spec imports `test` / `expect` from here instead of '@playwright/test'.
// With REPULSE_E2E_COVERAGE=1 on Chromium, the `page` fixture records V8 JS
// coverage (functions plus block ranges) for the whole test and writes the
// REPuLse namespaces of it to coverage/e2e/raw/<worker>-<testId>.json, which
// scripts/e2e-coverage-report.mjs merges. Without the env var the fixture only
// passes the page through, so normal runs cost nothing.
//
// Pages a spec opens itself (browser.newPage() in a beforeAll) are not the
// fixture's page: call startCoverage(page) after opening and saveCoverage(page,
// id) before closing them.

export * from '@playwright/test';

export const coverageEnabled = () => process.env.REPULSE_E2E_COVERAGE === '1';

const RAW_DIR = join('coverage', 'e2e', 'raw');
// app, core and lisp namespaces of the dev builds (one script per namespace):
// the app (/js/) and the TEST1 harness (/test-js/)
const KEEP = /\/(test-)?js\/cljs-runtime\/repulse\./;

function supported(page: Page) {
  return coverageEnabled() && page.context().browser()?.browserType().name() === 'chromium';
}

/** Start JS coverage on a page the spec opened itself (no-op unless enabled). */
export async function startCoverage(page: Page) {
  if (supported(page)) await page.coverage.startJSCoverage({ resetOnNavigation: false });
}

/** Stop coverage on page and write the REPuLse scripts of it under id. */
export async function saveCoverage(page: Page, id: string) {
  if (!supported(page) || page.isClosed()) return;
  const entries = await page.coverage.stopJSCoverage();
  const kept = entries
    .filter((e) => KEEP.test(e.url))
    .map((e) => ({ url: e.url, length: e.source?.length ?? 0, functions: e.functions }));
  mkdirSync(RAW_DIR, { recursive: true });
  writeFileSync(join(RAW_DIR, `${id.replace(/[^\w.-]+/g, '_')}.json`), JSON.stringify(kept));
}

export const test = base.extend({
  page: async ({ page }, use, testInfo) => {
    const on = supported(page);
    if (on) await startCoverage(page);
    await use(page);
    if (on) await saveCoverage(page, `${testInfo.workerIndex}-${testInfo.testId}-${testInfo.repeatEachIndex}`);
  },
});
