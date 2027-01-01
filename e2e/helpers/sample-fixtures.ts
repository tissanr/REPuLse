import { readFileSync } from 'node:fs';
import type { Page, Route } from '@playwright/test';

// Phase TEST2 C — a local stand-in for a GitHub sample repo, so
// (samples! "github:test/repo") runs end to end without the network.
//
// e2e/fixtures/samples/tree.json is the git-trees API answer (two folders,
// kick/ and snare/, two WAVs each, plus a README the loader must skip). The WAVs
// are generated here: 16-bit mono, 22 050 Hz, 0.08 s (3 572 bytes) — a decaying
// sine (kick 70 Hz / 90 Hz) or decaying noise (snare). No third-party audio.

export const FIXTURE_TREE = JSON.parse(readFileSync('e2e/fixtures/samples/tree.json', 'utf8'));

const SR = 22050;
const FRAMES = Math.round(0.08 * SR);

/** A 16-bit mono PCM RIFF/WAVE file of samples in [-1, 1]. */
export function wav16Mono(samples: number[], sampleRate = SR): Buffer {
  const data = samples.length * 2;
  const b = Buffer.alloc(44 + data);
  b.write('RIFF', 0, 'ascii');
  b.writeUInt32LE(36 + data, 4);
  b.write('WAVE', 8, 'ascii');
  b.write('fmt ', 12, 'ascii');
  b.writeUInt32LE(16, 16);
  b.writeUInt16LE(1, 20); // PCM
  b.writeUInt16LE(1, 22); // mono
  b.writeUInt32LE(sampleRate, 24);
  b.writeUInt32LE(sampleRate * 2, 28);
  b.writeUInt16LE(2, 32);
  b.writeUInt16LE(16, 34);
  b.write('data', 36, 'ascii');
  b.writeUInt32LE(data, 40);
  samples.forEach((s, i) => b.writeInt16LE(Math.round(Math.max(-1, Math.min(1, s)) * 32767), 44 + i * 2));
  return b;
}

function fixtureWav(path: string): Buffer {
  const env = (i: number) => Math.exp((-i / SR) * 40);
  if (path.startsWith('kick/')) {
    const hz = path.endsWith('1.wav') ? 70 : 90;
    return wav16Mono(Array.from({ length: FRAMES }, (_, i) => 0.9 * env(i) * Math.sin((2 * Math.PI * hz * i) / SR)));
  }
  // deterministic noise (LCG), so every run serves the same bytes
  let seed = path.endsWith('1.wav') ? 1 : 2;
  const rnd = () => ((seed = (seed * 1664525 + 1013904223) >>> 0) / 2 ** 32) * 2 - 1;
  return wav16Mono(Array.from({ length: FRAMES }, (_, i) => 0.8 * env(i) * rnd()));
}

const CORS = { 'Access-Control-Allow-Origin': '*' };

export type FixtureOptions = {
  /** Branches whose tree request answers 404 (e.g. ['main'] to force the master fallback). */
  missingBranches?: string[];
  /** Extra files under raw.githubusercontent.com/test/repo/<branch>/ (path → body). */
  files?: Record<string, string>;
};

/**
 * Serve the fixture repo `test/repo` from api.github.com and
 * raw.githubusercontent.com; every other external request is aborted (as
 * `loadApp` does for the default manifests). Call after `loadApp` — the
 * routes registered last are tried first. Returns the URLs requested.
 */
export async function routeFixtureRepo(page: Page, opts: FixtureOptions = {}) {
  const missing = new Set(opts.missingBranches ?? []);
  const requested: string[] = [];
  await page.route('https://api.github.com/**', (r) => r.abort());
  await page.route('https://raw.githubusercontent.com/**', (r) => r.abort());
  await page.route(/^https:\/\/api\.github\.com\/repos\/test\/repo\/git\/trees\/([^?]+)/, (r: Route) => {
    const url = r.request().url();
    requested.push(url);
    const branch = decodeURIComponent(/trees\/([^?]+)/.exec(url)![1]);
    if (missing.has(branch)) {
      return r.fulfill({ status: 404, contentType: 'application/json', headers: CORS,
                         body: JSON.stringify({ message: 'Not Found' }) });
    }
    return r.fulfill({ status: 200, contentType: 'application/json', headers: CORS,
                       body: JSON.stringify({ ...FIXTURE_TREE, url }) });
  });
  await page.route(/^https:\/\/raw\.githubusercontent\.com\/test\/repo\//, (r: Route) => {
    const url = r.request().url();
    requested.push(url);
    const m = /^https:\/\/raw\.githubusercontent\.com\/test\/repo\/([^/]+)\/(.+)$/.exec(url);
    const path = m ? decodeURIComponent(m[2]) : '';
    if (m && !missing.has(m[1]) && opts.files && path in opts.files) {
      return r.fulfill({ status: 200, contentType: 'text/plain', headers: CORS, body: opts.files[path] });
    }
    const known = FIXTURE_TREE.tree.some((t: { path: string; type: string }) => t.type === 'blob' && t.path === path);
    if (!m || missing.has(m[1]) || !known || !path.endsWith('.wav')) {
      return r.fulfill({ status: 404, headers: CORS, body: 'Not Found' });
    }
    return r.fulfill({ status: 200, contentType: 'audio/wav', headers: CORS, body: fixtureWav(path) });
  });
  return requested;
}
