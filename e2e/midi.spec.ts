import { expect, type Page, test } from './helpers/coverage';
import { loadApp } from './helpers/app-export';
import { evalEditor, stopPlayback } from './helpers/live';
import { installMidiMock, midiReceive, midiSent } from './helpers/midi-mock';

// Phase TEST2 B — Web MIDI through a mocked navigator.requestMIDIAccess
// (e2e/helpers/midi-mock.ts): note and clock output are recorded from the fake
// output's send(), clock and CC input are fired through __MIDI_MOCK__.receive.
//
// Phase QA6: repulse.midi has one input dispatcher (the onmidimessage of every
// input) that fans each message out to registered handlers — :cc (CC mapping)
// and :clock (midi-sync!) — so sync and CC work together (D6, D8) and sync off
// removes the clock handler at once (D7, D9). Every MIDI built-in, midi-out
// included (D1b), goes through one shared access request. Clock out sends
// timestamped pulses on the audio clock's tempo grid (D3, D3b); clock in
// averages event timestamps over one beat (D4, D4b).

const command = (page: Page, code: string) =>
  page.evaluate((c) => window.__REPULSE_APP__.evaluate(c), code);
const bpm = (page: Page) => page.evaluate(() => 240 / window.__REPULSE_APP__.cycleDur());
const output = (page: Page) => page.locator('#output').textContent();

async function load(page: Page) {
  await installMidiMock(page);
  await loadApp(page);
}

/** Fire `n` clock pulses (0xF8) at `tempo` bpm (24 per beat) from inside the page. */
const sendClock = (page: Page, tempo: number, n: number) =>
  page.evaluate(
    ({ tempo, n }) =>
      new Promise<void>((resolve) => {
        const ms = 60000 / tempo / 24;
        const t0 = performance.now();
        let i = 0;
        const tick = () => {
          while (i < n && performance.now() - t0 >= i * ms) {
            window.__MIDI_MOCK__.receive([0xf8]);
            i++;
          }
          if (i < n) setTimeout(tick, 1);
          else resolve();
        };
        tick();
      }),
    { tempo, n },
  );

test.afterEach(async ({ page }) => {
  if (!page.isClosed()) await stopPlayback(page).catch(() => {});
});

test('D1: midi-out sends note-on / note-off for C4 and E4 on channel 1, in order', async ({ page }) => {
  await load(page);
  // An earlier midi-map grants access; midi-out reuses it (alone: D1b).
  await command(page, '(midi-map :cc 1 :bpm)');
  await expect.poll(() => page.evaluate(() => window.__MIDI_MOCK__.requests)).toBeGreaterThan(0);
  await evalEditor(page, '(bpm 240)\n(midi-out 1 (seq :c4 :e4))');
  await expect.poll(async () => (await midiSent(page)).length, { timeout: 5000 }).toBeGreaterThanOrEqual(6);
  await stopPlayback(page);
  const notes = (await midiSent(page)).filter((m) => (m.data[0] & 0xf0) === 0x90 || (m.data[0] & 0xf0) === 0x80);
  console.log('D1', JSON.stringify(notes.slice(0, 6)));
  // playback starts mid-cycle, so the first note sent may be the E4: start at the first C4
  const c4 = notes.findIndex((m) => m.data[0] === 0x90 && m.data[1] === 60);
  expect(c4).toBeGreaterThanOrEqual(0);
  const sent = notes.slice(c4);
  const first = sent.slice(0, 4).map((m) => m.data);
  // note-on and note-off of one event are sent together; the off carries the later timestamp
  expect(first).toEqual([
    [0x90, 60, 127],
    [0x80, 60, 0],
    [0x90, 64, 127],
    [0x80, 64, 0],
  ]);
  const [on1, off1, on2] = sent;
  expect(off1.timestamp!).toBeGreaterThan(on1.timestamp!);
  expect(on2.timestamp!).toBeGreaterThan(on1.timestamp!);
});

test('D1b: midi-out alone requests MIDI access', async ({ page }) => {
  await load(page);
  await evalEditor(page, '(bpm 240)\n(midi-out 1 (seq :c4 :e4))');
  await expect.poll(async () => (await midiSent(page)).length, { timeout: 3000 }).toBeGreaterThan(0);
});

test('D2: midi-out on channel 10 uses status bytes 0x99 / 0x89; amp sets the velocity', async ({ page }) => {
  await load(page);
  await command(page, '(midi-map :cc 1 :bpm)');
  await expect.poll(() => page.evaluate(() => window.__MIDI_MOCK__.requests)).toBeGreaterThan(0);
  // velocity = clamp(round(amp × 127), 0, 127): amp 0.5 → 64 (release item #133)
  await evalEditor(page, '(bpm 240)\n(->> (seq :c4) (midi-out 10) (amp 0.5))');
  await expect.poll(async () => (await midiSent(page)).length, { timeout: 5000 }).toBeGreaterThanOrEqual(2);
  const sent = await midiSent(page);
  expect(sent[0].data).toEqual([0x99, 60, 64]);
  expect(sent[1].data).toEqual([0x89, 60, 0]);
});

test('D3: (midi-clock-out! true) sends exactly 24 timestamped pulses per beat; false stops them', async ({ page }) => {
  await load(page);
  await command(page, '(bpm 120)');
  await command(page, '(midi-clock-out! true)');
  await expect.poll(async () => (await midiSent(page)).length).toBeGreaterThan(0);
  await page.waitForTimeout(2000);
  await command(page, '(midi-clock-out! false)');
  const sent = await midiSent(page);
  expect(sent[0].data).toEqual([0xfa]); // Start
  expect(sent[sent.length - 1].data).toEqual([0xfc]); // Stop
  const pulses = sent.filter((m) => m.data[0] === 0xf8);
  const ts = pulses.map((m) => m.timestamp!);
  expect(ts.every((t) => typeof t === 'number')).toBe(true);
  const gaps = ts.slice(1).map((t, i) => t - ts[i]);
  const spanBeats = (ts[ts.length - 1] - ts[0]) / 500; // 120 bpm → 500 ms per beat
  const perBeat = (pulses.length - 1) / spanBeats;
  console.log('D3 pulses', pulses.length, 'per beat', perBeat, 'gaps', Math.min(...gaps), Math.max(...gaps));
  // QA6: measured on the timestamps the pulses are sent with (not arrival):
  // every interval 60000 / 120 / 24 = 20.833 ms.
  for (const g of gaps) expect(Math.abs(g - 20.8333)).toBeLessThanOrEqual(1);
  // The timestamps carry the smoothed audio→performance offset
  // (repulse.midi-clock/smooth-offset): it may move up to 20 ms (its re-sync
  // threshold) in ≤ 1 ms steps, e.g. when a CI runner's latency estimate
  // jumps; spread over the span that bends the rate by at most 20 ms / span.
  // measured: 24.0000–24.0009 locally, 24.068 on a CI runner (bound ≈ 0.23;
  // a wrong pulse count per beat is ≥ 1 off).
  const spanMs = ts[ts.length - 1] - ts[0];
  expect(Math.abs(perBeat - 24)).toBeLessThanOrEqual((24 * 20) / spanMs);
  const n = (await midiSent(page)).length;
  await page.waitForTimeout(300);
  expect((await midiSent(page)).length).toBe(n);
});

test('D3b: clock out follows a tempo change at the next bar', async ({ page }) => {
  await load(page);
  await command(page, '(bpm 120)');
  await command(page, '(midi-clock-out! true)');
  await expect.poll(async () => (await midiSent(page)).length).toBeGreaterThan(0);
  await page.waitForTimeout(500);
  await command(page, '(bpm 150)');
  // the stopped transport re-anchors at the next whole bar (≤ 2 s away)
  await page.waitForTimeout(3000);
  await command(page, '(midi-clock-out! false)');
  const ts = (await midiSent(page)).filter((m) => m.data[0] === 0xf8).map((m) => m.timestamp!);
  const gaps = ts.slice(1).map((t, i) => t - ts[i]);
  const last20 = gaps.slice(-20);
  console.log('D3b', ts.length, 'pulses; last gaps', Math.min(...last20), Math.max(...last20));
  expect(last20.length).toBe(20);
  for (const g of last20) expect(Math.abs(g - 60000 / 150 / 24)).toBeLessThanOrEqual(1);
  // and before the change the pulses were on the 120 bpm grid
  expect(Math.abs(gaps[0] - 20.8333)).toBeLessThanOrEqual(1);
});

test('D4: 24 clock pulses per beat at 100 bpm with (midi-sync! true) set the tempo to 100', async ({ page }) => {
  await load(page);
  await command(page, '(bpm 120)');
  await command(page, '(midi-sync! true)');
  await expect.poll(() => page.evaluate(() => window.__MIDI_MOCK__.requests)).toBeGreaterThan(0);
  await sendClock(page, 100, 60);
  const b = await bpm(page);
  console.log('D4 bpm', b);
  expect(Math.abs(b - 100)).toBeLessThanOrEqual(2);
});

test('D4b: clock in uses the event timestamps, not the arrival time', async ({ page }) => {
  await load(page);
  await command(page, '(bpm 120)');
  await command(page, '(midi-sync! true)');
  await expect.poll(() => page.evaluate(() => window.__MIDI_MOCK__.requests)).toBe(1);
  await page.waitForTimeout(100);
  // 49 pulses stamped 25 ms ± 2 ms apart (100 bpm), all delivered within ~1 ms
  await page.evaluate(() => {
    // only the differences matter; keep every stamp positive (a stamp ≤ 0 falls
    // back to performance.now(), and the page may be younger than 1.2 s)
    const t0 = performance.now();
    for (let k = 0; k < 49; k++) window.__MIDI_MOCK__.receive([0xf8], t0 + 25 * k + (k % 2 ? -2 : 2));
  });
  const b = await bpm(page);
  console.log('D4b bpm', b);
  expect(Math.abs(b - 100)).toBeLessThanOrEqual(0.01);
});

// D5 maps to :bpm, not :filter: map-cc! scales CC to 0–1 and the :filter target
// writes that straight into the filter's Hz parameter, which clamps it to 20 Hz
// for every CC value (N1 replaces the mapping), so there is no range to observe.
test('D5: (midi-map :cc 74 :bpm) moves the tempo to the top and bottom of its range', async ({ page }) => {
  await load(page);
  await command(page, '(midi-map :cc 74 :bpm)');
  await expect.poll(() => page.evaluate(() => window.__MIDI_MOCK__.requests)).toBeGreaterThan(0);
  await expect.poll(() => output(page)).toContain('mapping MIDI CC');
  await midiReceive(page, [0xb0, 74, 127]);
  await expect.poll(() => bpm(page)).toBeCloseTo(240, 3);
  await midiReceive(page, [0xb0, 74, 0]);
  await expect.poll(() => bpm(page)).toBeCloseTo(60, 3);
});

test('D6: CC mapping keeps working after (midi-sync! true)', async ({ page }) => {
  await load(page);
  await command(page, '(midi-map :cc 74 :bpm)');
  await expect.poll(() => page.evaluate(() => window.__MIDI_MOCK__.requests)).toBeGreaterThan(0);
  await command(page, '(midi-sync! true)');
  await page.waitForTimeout(100);
  // QA6: sync reuses the access midi-map was granted (one request per page)
  expect(await page.evaluate(() => window.__MIDI_MOCK__.requests)).toBe(1);
  await midiReceive(page, [0xb0, 74, 127]);
  await expect.poll(() => bpm(page), { timeout: 2000 }).toBeCloseTo(240, 3);
});

test('D7: after (midi-sync! false) clock pulses leave the tempo alone', async ({ page }) => {
  await load(page);
  await command(page, '(bpm 120)');
  await command(page, '(midi-sync! true)');
  await expect.poll(() => page.evaluate(() => window.__MIDI_MOCK__.requests)).toBeGreaterThan(0);
  await page.waitForTimeout(100);
  await command(page, '(midi-sync! false)');
  await sendClock(page, 60, 60);
  const b = await bpm(page);
  console.log('D7 bpm', b);
  expect(b).toBeCloseTo(120, 3);
});

test('D8: clock sync and a CC mapping work together', async ({ page }) => {
  await load(page);
  await command(page, '(midi-map :cc 74 :bpm)');
  await command(page, '(midi-sync! true)');
  await expect.poll(() => page.evaluate(() => window.__MIDI_MOCK__.requests)).toBe(1);
  await page.waitForTimeout(100);
  await sendClock(page, 100, 60);
  const b = await bpm(page);
  console.log('D8 bpm after clock', b);
  expect(Math.abs(b - 100)).toBeLessThanOrEqual(2);
  await midiReceive(page, [0xb0, 74, 127]);
  await expect.poll(() => bpm(page), { timeout: 2000 }).toBeCloseTo(240, 3);
});

test('D9: (midi-sync! false) stops following the clock immediately', async ({ page }) => {
  await load(page);
  await command(page, '(bpm 120)');
  await command(page, '(midi-sync! true)');
  await expect.poll(() => page.evaluate(() => window.__MIDI_MOCK__.requests)).toBe(1);
  await page.waitForTimeout(100);
  await sendClock(page, 100, 60);
  const b1 = await bpm(page);
  expect(Math.abs(b1 - 100)).toBeLessThanOrEqual(2);
  await command(page, '(midi-sync! false)');
  await sendClock(page, 60, 60);
  const b2 = await bpm(page);
  console.log('D9 bpm', b1, b2);
  expect(Math.abs(b2 - 100)).toBeLessThanOrEqual(2);
});
