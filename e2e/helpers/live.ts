import { expect, type Page } from '@playwright/test';
import { assertFinitePcm, type Wav16 } from './audio-analysis';
import { loadApp } from './app-export';

// Phase TEST2 A — helpers for the live audio path: the scheduler sending
// trigger_v2 / trigger_v3 to the `repulse-processor` AudioWorklet in a real
// AudioContext, captured from the master output by the recorder worklet
// (`__REPULSE_APP__.captureLive`, the same recorder (export :song :realtime) uses).

export type EngineStats = {
  voices: number;
  pending: number;
  queueCapDrops: number;
  voiceCapDrops: number;
  nonfiniteKills: number;
  /** Phase QA6: voices stolen (5 ms fade) at the 256-voice cap. */
  voicesStolen: number;
};

/** `loadApp` (WASM worklet backend up, GitHub manifests aborted) + a running AudioContext. */
export async function loadLive(page: Page) {
  await loadApp(page);
  // The config passes --autoplay-policy=no-user-gesture-required, so the
  // AudioContext runs without a gesture: wait until its clock advances.
  await expect
    .poll(() =>
      page.evaluate(async () => {
        const a = window.__REPULSE_APP__;
        const t0 = a.audioTime();
        await new Promise((r) => setTimeout(r, 50));
        return a.audioTime() > t0;
      }),
    )
    .toBe(true);
}

/** Put text in the editor (no evaluation). */
export async function setEditor(page: Page, code: string) {
  await page.evaluate((t) => {
    const v = window.__REPULSE_EDITOR__;
    v.dispatch({ changes: { from: 0, to: v.state.doc.length, insert: t }, selection: { anchor: 0 } });
    v.focus();
  }, code);
}

/** Put code in the editor and evaluate it with Alt+Enter. */
export async function evalEditor(page: Page, code: string) {
  await setEditor(page, code);
  await page.keyboard.press('Alt+Enter');
}

/** Record `seconds` of the live master output while playback goes on. */
export async function captureLive(page: Page, seconds: number): Promise<Wav16> {
  const r = await page.evaluate(
    (s) => window.__REPULSE_APP__.captureLive(s) as Promise<{ sampleRate: number; left: number[]; right: number[] }>,
    seconds,
  );
  assertFinitePcm(r.left);
  assertFinitePcm(r.right);
  return { sampleRate: r.sampleRate, frames: r.left.length, left: r.left, right: r.right };
}

/**
 * Evaluate code (Alt+Enter), wait `warmup` seconds, capture `seconds` of the live
 * output, then (stop). Both channels are checked for finite samples.
 */
export async function playAndCapture(
  page: Page,
  code: string,
  { warmup = 0.5, seconds = 2 }: { warmup?: number; seconds?: number } = {},
): Promise<Wav16> {
  await evalEditor(page, code);
  await expect.poll(() => page.evaluate(() => window.__REPULSE_APP__.playing())).toBe(true);
  await page.waitForTimeout(warmup * 1000);
  try {
    return await captureLive(page, seconds);
  } finally {
    await stopPlayback(page);
  }
}

/** (stop), like the command bar. */
export async function stopPlayback(page: Page) {
  await page.evaluate(() => window.__REPULSE_APP__.evaluate('(stop)'));
}

/** The live WASM engine's counters (null while the worklet is not ready). */
export async function engineStats(page: Page): Promise<EngineStats> {
  const s = await page.evaluate(() => window.__REPULSE_APP__.engineStats() as Promise<EngineStats | null>);
  if (!s) throw new Error('engine stats unavailable: the WASM worklet is not ready');
  return s;
}

/** Poll until the engine has no sounding and no pending voice. Returns the last stats. */
export async function waitForIdleEngine(page: Page, timeout = 2000): Promise<EngineStats> {
  let last: EngineStats | undefined;
  await expect
    .poll(
      async () => {
        last = await engineStats(page);
        return last.voices === 0 && last.pending === 0;
      },
      { timeout, intervals: [50, 100] },
    )
    .toBe(true);
  return last!;
}
