import { expect, type Page, test } from './helpers/coverage';
import { loadApp } from './helpers/app-export';
import { evalEditor, stopPlayback } from './helpers/live';
import { installMidiMock, midiReceive, midiSent } from './helpers/midi-mock';

// Phase TEST2 B — Web MIDI through a mocked navigator.requestMIDIAccess
// (e2e/helpers/midi-mock.ts): note and clock output are recorded from the fake
// output's send(), clock and CC input are fired through __MIDI_MOCK__.receive.
//
// Known bugs pinned with test.fail() (QA6 fixes them and removes the markers;
// Playwright fails the suite as soon as one passes with the marker still on):
//  - D1b: midi-out never requests MIDI access itself, so it sends nothing until
//    another MIDI built-in (midi-map, midi-clock-out!) has granted it.
//  - D4:  (midi-sync! true) never installs its clock handler: set-midi-sync!
//    walks the inputs with (array-seq (.values inputs)), which is empty for a
//    Map iterator. Because of that, sync cannot overwrite the CC handler either,
//    so D6 (sync + CC) and D7 (sync off) pass today; they guard QA6's dispatcher.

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
  // midi-out has no access request of its own: an earlier MIDI built-in grants it (D1b).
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
  test.fail(); // QA6 fixes this (midi-out never calls ensure-access!); remove test.fail() there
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

test('D3: (midi-clock-out! true) sends 24 pulses per beat; false stops them', async ({ page }) => {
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
  const spanBeats = (pulses[pulses.length - 1].at - pulses[0].at) / 500; // 120 bpm → 500 ms per beat
  const perBeat = (pulses.length - 1) / spanBeats;
  console.log('D3 pulses', pulses.length, 'span beats', spanBeats, 'per beat', perBeat);
  // measured: 25.0 per beat — setInterval runs at whole milliseconds (20 ms instead of
  // 20.83 ms at 120 bpm), so the clock is 4 % fast; QA6 moves it to timestamped sends.
  // Bound 24 ± 2 from the spec.
  expect(Math.abs(perBeat - 24)).toBeLessThanOrEqual(2);
  const n = (await midiSent(page)).length;
  await page.waitForTimeout(300);
  expect((await midiSent(page)).length).toBe(n);
});

test('D4: 24 clock pulses per beat at 100 bpm with (midi-sync! true) set the tempo to 100', async ({ page }) => {
  test.fail(); // QA6 fixes this (sync handler never attached); remove test.fail() there
  await load(page);
  await command(page, '(bpm 120)');
  await command(page, '(midi-sync! true)');
  await expect.poll(() => page.evaluate(() => window.__MIDI_MOCK__.requests)).toBeGreaterThan(0);
  await sendClock(page, 100, 60);
  const b = await bpm(page);
  console.log('D4 bpm', b);
  expect(Math.abs(b - 100)).toBeLessThanOrEqual(2);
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
  await expect.poll(() => page.evaluate(() => window.__MIDI_MOCK__.requests)).toBeGreaterThan(1);
  await page.waitForTimeout(100);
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
