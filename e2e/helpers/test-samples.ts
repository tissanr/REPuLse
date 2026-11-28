import type { Page } from '@playwright/test';

// Phase TEST4 — route the default sample manifests (raw.githubusercontent.com) to a
// local fixture: every bank in `banks` holds one synthetic WAV (0.25 s of 440 Hz),
// served from https://samples.test/. No network, and sample voices still decode and
// play, so the scheduler counts their onsets.

/** 16-bit mono PCM WAV of `secs` seconds of a 440 Hz sine at half scale. */
export function testWav(secs = 0.25, sampleRate = 22050): Buffer {
  const n = Math.round(secs * sampleRate);
  const buf = Buffer.alloc(44 + n * 2);
  buf.write('RIFF', 0);
  buf.writeUInt32LE(36 + n * 2, 4);
  buf.write('WAVE', 8);
  buf.write('fmt ', 12);
  buf.writeUInt32LE(16, 16);
  buf.writeUInt16LE(1, 20); // PCM
  buf.writeUInt16LE(1, 22); // mono
  buf.writeUInt32LE(sampleRate, 24);
  buf.writeUInt32LE(sampleRate * 2, 28);
  buf.writeUInt16LE(2, 32);
  buf.writeUInt16LE(16, 34);
  buf.write('data', 36);
  buf.writeUInt32LE(n * 2, 40);
  for (let i = 0; i < n; i++) {
    buf.writeInt16LE(Math.round(16383 * Math.sin((2 * Math.PI * 440 * i) / sampleRate)), 44 + i * 2);
  }
  return buf;
}

export async function routeTestSamples(page: Page, banks: string[] = ['amencutup']) {
  const manifest = { _base: 'https://samples.test/' } as Record<string, unknown>;
  for (const b of banks) manifest[b] = ['test.wav', 'test.wav', 'test.wav', 'test.wav'];
  const cors = { 'Access-Control-Allow-Origin': '*' };
  await page.route('https://raw.githubusercontent.com/**', (r) =>
    r.fulfill({ contentType: 'application/json', body: JSON.stringify(manifest), headers: cors }));
  const wav = testWav();
  await page.route('https://samples.test/**', (r) =>
    r.fulfill({ status: 200, contentType: 'audio/wav', body: wav, headers: cors }));
}
