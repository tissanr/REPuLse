import { expect, type Page, test } from './helpers/coverage';

// Phase TEST4 C — the AI agent's tools (app/src/repulse/ai/tools.cljs) and the
// OpenAI / Google request and response formats (app/src/repulse/ai/client.cljs),
// against a mocked /api/ai-stream proxy. The mock plays the model: it answers with
// tool calls, and the next request must carry each tool's result back. Freesound
// and Brave search are mocked too; nothing leaves the machine.

declare global {
  interface Window {
    __REPULSE_EDITOR__: any;
    __REPULSE_APP__: any;
  }
}

const CODE = '(track :drums (seq :bd :sd))\n(track :bass (seq :c2 :eb2))';

type Env = { url: string; body: any };
let envs: Env[] = [];

async function setup(page: Page, provider: string, responses: object[], extra: Record<string, string> = {}) {
  envs = [];
  await page.setViewportSize({ width: 1280, height: 800 });
  await page.addInitScript(([p, x]) => {
    try {
      if (!sessionStorage.getItem('ai-tools-init')) {
        localStorage.clear();
        localStorage.setItem('repulse:ai:enabled', 'true');
        localStorage.setItem('repulse:ai:provider', p as string);
        localStorage.setItem(`repulse:ai:key:${p}`, 'test-key');
        for (const [k, v] of Object.entries(x as Record<string, string>)) localStorage.setItem(k, v);
        sessionStorage.setItem('ai-tools-init', '1');
      }
    } catch {}
  }, [provider, extra] as const);
  await page.route('**/api/ai-models', (r) => r.fulfill({
    status: 200, contentType: 'application/json', body: JSON.stringify({ data: [] }),
  }));
  await page.route('**/api/ai-stream', async (r) => {
    const env = r.request().postDataJSON();
    envs.push({ url: env.url, body: JSON.parse(env.body) });
    const next = responses[Math.min(envs.length - 1, responses.length - 1)];
    await r.fulfill({ status: 200, contentType: 'application/json', body: JSON.stringify(next) });
  });
  await page.goto('/');
  await page.waitForFunction(() => !!window.__REPULSE_EDITOR__ && !!window.__REPULSE_APP__);
  await page.evaluate((c) => {
    const v = window.__REPULSE_EDITOR__;
    v.dispatch({ changes: { from: 0, to: v.state.doc.length, insert: c } });
    v.focus();
  }, CODE);
  await page.keyboard.press('Alt+Enter');
  await expect.poll(() => page.evaluate(() => window.__REPULSE_APP__.tracks())).toEqual(['bass', 'drums']);
  const models = page.waitForResponse('**/api/ai-models');
  await page.locator('#ai-rail').click();
  await models;
  await page.waitForTimeout(150);
}

async function ask(page: Page, text: string) {
  await page.locator('#ai-input').fill(text);
  await page.locator('#ai-send-btn').click();
}

const usage = { input_tokens: 10, output_tokens: 5 };
const toolUse = (calls: [string, string, object][]) => ({
  content: calls.map(([id, name, input]) => ({ type: 'tool_use', id, name, input })), usage,
});
const anthropicText = (text: string) => ({ content: [{ type: 'text', text }], usage });

/** The injection guard (ai/injection_guard.cljs) wraps text from outside the app. */
const untrusted = (s: string) => `<untrusted>\n${s}\n</untrusted>`;
/** A guarded JSON value back to data. */
const guarded = (s: string) => JSON.parse(s.replace(/^<untrusted>\n/, '').replace(/\n<\/untrusted>$/, ''));

/** tool_use_id → parsed tool_result content of an Anthropic request's last message. */
function anthropicResults(body: any): Record<string, any> {
  const last = body.messages[body.messages.length - 1];
  const out: Record<string, any> = {};
  for (const c of last.content) {
    if (c.type === 'tool_result') {
      try { out[c.tool_use_id] = JSON.parse(c.content); } catch { out[c.tool_use_id] = c.content; }
    }
  }
  return out;
}

test('read-only tools return the buffer, session, track, snippets, banks and a preview', async ({ page }) => {
  await setup(page, 'anthropic', [
    toolUse([
      ['t1', 'read_buffer', {}],
      ['t2', 'query_session', {}],
      ['t3', 'query_track', { name: 'drums' }],
      ['t4', 'find_snippet', { q: 'house', limit: 2 }],
      ['t5', 'list_banks', {}],
      ['t6', 'list_samples_in_bank', { bank: 'no-such-bank' }],
      ['t7', 'eval_preview', { code: '(seq :bd :sd :hh)' }],
    ]),
    anthropicText('All tools answered.'),
  ]);
  await ask(page, 'tell me about my session');
  await expect(page.locator('#ai-panel')).toContainText('All tools answered.');
  expect(envs).toHaveLength(2);
  expect(envs[0].url).toBe('https://api.anthropic.com/v1/messages');
  const names = envs[0].body.tools.map((t: any) => t.name);
  for (const n of ['read_buffer', 'query_session', 'query_track', 'find_snippet', 'list_banks',
                   'list_samples_in_bank', 'eval_preview', 'propose_edit', 'set_bpm_proposal']) {
    expect(names).toContain(n);
  }
  expect(names).not.toContain('web_search'); // no search key set

  const r = anthropicResults(envs[1].body);
  expect(r.t1.text).toBe(untrusted(CODE));
  const session = guarded(r.t2.session);
  expect(session.tracks.sort()).toEqual(['bass', 'drums']);
  expect(session['playing?']).toBe(true);
  expect(session.bpm).toBeGreaterThan(0);
  expect(guarded(r.t3.track)).toEqual({ name: 'drums', 'active?': true, 'muted?': false, 'fx-chain': [] });
  expect(r.t4.ok).toBe(true);
  expect(Array.isArray(r.t4.results)).toBe(true);
  expect(r.t4.results.length).toBeGreaterThan(0);
  expect(r.t4.results.length).toBeLessThanOrEqual(2);
  expect(r.t4.results[0].id).toBe('four-on-the-floor');
  expect(r.t4.results[0].title).toBe(untrusted('Four on the Floor'));
  expect(r.t5.banks).toMatch(/^<untrusted>\n\d+ sample banks/);
  expect(r.t6.error).toBe('Unknown bank: no-such-bank');
  expect(r.t7.ok).toBe(true);
  // the preview does not change what plays
  expect(await page.evaluate(() => window.__REPULSE_APP__.tracks())).toEqual(['bass', 'drums']);
});

// Regression (review, December 2026): the preview ran in the live environment,
// so a previewed (def …) stayed in the session, (bpm …) changed the tempo and
// (reset!) wiped the session and reloaded the page.
test('eval_preview leaves the live session alone', async ({ page }) => {
  await setup(page, 'anthropic', [
    toolUse([
      ['p1', 'eval_preview', { code: '(def preview-only (seq :bd :sd))' }],
      ['p2', 'eval_preview', { code: 'preview-only' }],
      ['p3', 'eval_preview', { code: '(bpm 200)' }],
      ['p4', 'eval_preview', { code: '(stop)' }],
      ['p5', 'eval_preview', { code: '(reset!)' }],
      ['p6', 'eval_preview', { code: '(track :ghost (seq :cp :cp))' }],
      ['p7', 'eval_preview', { code: '(do (def kick (seq :bd :bd)) (fast 2 kick))' }],
    ]),
    anthropicText('Previews done.'),
  ]);
  const before = await page.evaluate(() => window.__REPULSE_APP__.cycleDur());
  await page.evaluate(() => { (window as any).__notReloaded = true; });
  await ask(page, 'try a few things');
  await expect(page.locator('#ai-panel')).toContainText('Previews done.');

  const r = anthropicResults(envs[1].body);
  expect(r.p1.ok).toBe(true);
  expect(r.p2).toEqual({ ok: false, error: 'Undefined symbol: preview-only' });
  expect(r.p3.ok).toBe(true);
  expect(r.p4.ok).toBe(true);
  expect(r.p5).toEqual({ ok: false, error: 'reset! is not available in a preview' });
  expect(r.p6.ok).toBe(true);
  expect(r.p7).toEqual({ ok: true, 'event-count': 4, 'duration-bars': 1 });

  expect(await page.evaluate(() => (window as any).__notReloaded)).toBe(true);
  expect(await page.evaluate(() => window.__REPULSE_APP__.cycleDur())).toBe(before);
  expect(await page.evaluate(() => window.__REPULSE_APP__.playing())).toBe(true);
  expect(await page.evaluate(() => window.__REPULSE_APP__.tracks())).toEqual(['bass', 'drums']);
});

test('Freesound, web search and a BPM proposal the user applies', async ({ page }) => {
  await page.route('https://freesound.org/apiv2/search/text/**', (r) => r.fulfill({
    contentType: 'application/json', headers: { 'Access-Control-Allow-Origin': '*' },
    body: JSON.stringify({ results: [{ id: 123, name: 'kick.wav', duration: 0.4, tags: ['kick'] }] }),
  }));
  await page.route('https://freesound.org/apiv2/sounds/**', (r) => r.fulfill({
    contentType: 'application/json', headers: { 'Access-Control-Allow-Origin': '*' },
    body: JSON.stringify({ id: 123, name: 'kick.wav', previews: { 'preview-hq-mp3': 'https://cdn.freesound.test/123.mp3' } }),
  }));
  await page.route('https://api.search.brave.com/**', (r) => r.fulfill({
    contentType: 'application/json', headers: { 'Access-Control-Allow-Origin': '*' },
    body: JSON.stringify({ web: { results: [{ title: 'Tidal', url: 'https://tidalcycles.org', description: 'live coding', extra: 1 }] } }),
  }));
  await setup(page, 'anthropic', [
    toolUse([
      ['f1', 'freesound_search', { query: 'kick' }],
      ['f2', 'freesound_load', { id: 123 }],
      ['w1', 'web_search', { query: 'tidal cycles' }],
      ['b1', 'set_bpm_proposal', { bpm: 100 }],
    ]),
    anthropicText('Done.'),
  ], { 'repulse:ai:freesound-key': 'fs-key', 'repulse:ai:search-key': 'brave-key' });
  await ask(page, 'find me a kick and slow down');
  // set_bpm_proposal asks first
  const apply = page.getByRole('button', { name: 'Apply' });
  await expect(apply).toBeVisible();
  await apply.click();
  await expect(page.locator('#ai-panel')).toContainText('Done.');
  expect(envs[0].body.tools.map((t: any) => t.name)).toContain('web_search');
  const r = anthropicResults(envs[1].body);
  expect(r.f1.results).toEqual([{ id: 123, name: untrusted('kick.wav'), duration: 0.4, tags: untrusted('["kick"]') }]);
  expect(r.f2.ok).toBe(true);
  expect(r.f2.keyword).toBe(':freesound-123');
  // only title, url and description reach the model, each guarded
  expect(r.w1.results).toEqual([{ title: untrusted('Tidal'), url: untrusted('https://tidalcycles.org'),
                                  description: untrusted('live coding') }]);
  expect(r.b1).toEqual({ ok: true, applied: true });
  await expect.poll(() => page.evaluate(() => Math.round(240 / window.__REPULSE_APP__.cycleDur()))).toBe(100);
});

test('OpenAI format: system message first, function tools, tool results by call id', async ({ page }) => {
  await setup(page, 'openai', [
    { choices: [{ message: { role: 'assistant', content: null, tool_calls: [
      { id: 'c1', type: 'function', function: { name: 'query_track', arguments: JSON.stringify({ name: 'bass' }) } },
    ] } }], usage: { total_tokens: 20 } },
    { choices: [{ message: { role: 'assistant', content: 'The bass plays c2 and eb2.' } }], usage: { total_tokens: 30 } },
  ]);
  await ask(page, 'what does the bass do');
  await expect(page.locator('#ai-panel')).toContainText('The bass plays c2 and eb2.');
  expect(envs).toHaveLength(2);
  expect(envs[0].url).toBe('https://api.openai.com/v1/chat/completions');
  expect(envs[0].body.messages[0].role).toBe('system');
  expect(envs[0].body.tool_choice).toBe('auto');
  expect(envs[0].body.tools[0].type).toBe('function');
  expect(envs[0].body.tools.map((t: any) => t.function.name)).toContain('query_track');
  const msgs = envs[1].body.messages;
  const call = msgs.find((m: any) => m.role === 'assistant' && m.tool_calls);
  expect(call.tool_calls[0].function.name).toBe('query_track');
  const result = msgs.find((m: any) => m.role === 'tool');
  expect(result.tool_call_id).toBe('c1');
  expect(result.content).toContain('bass');
});

test('Google format: contents with parts, functionDeclarations, functionResponse', async ({ page }) => {
  await setup(page, 'google', [
    { candidates: [{ content: { role: 'model', parts: [{ functionCall: { name: 'query_session', args: {} } }] } }],
      usageMetadata: { totalTokenCount: 20 } },
    { candidates: [{ content: { role: 'model', parts: [{ text: 'Two tracks are playing.' }] } }],
      usageMetadata: { totalTokenCount: 30 } },
  ]);
  await ask(page, 'how many tracks');
  await expect(page.locator('#ai-panel')).toContainText('Two tracks are playing.');
  expect(envs).toHaveLength(2);
  expect(envs[0].url).toMatch(/^https:\/\/generativelanguage\.googleapis\.com\/v1beta\/models\/[^:]+:generateContent\?key=test-key$/);
  expect(envs[0].body.systemInstruction.parts[0].text.length).toBeGreaterThan(0);
  expect(envs[0].body.contents[0]).toEqual({ role: 'user', parts: [expect.objectContaining({ text: expect.stringContaining('how many tracks') })] });
  expect(envs[0].body.tools[0].functionDeclarations.map((f: any) => f.name)).toContain('query_session');
  const contents = envs[1].body.contents;
  expect(contents.some((c: any) => c.role === 'model' && c.parts[0].functionCall?.name === 'query_session')).toBe(true);
  const resp = contents.find((c: any) => c.parts?.[0]?.functionResponse);
  expect(resp.role).toBe('user');
  expect(resp.parts[0].functionResponse.name).toBe('query_session');
  expect(JSON.stringify(resp.parts[0].functionResponse.response)).toContain('drums');
});
