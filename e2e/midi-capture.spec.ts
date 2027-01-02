import { expect, type Page, test } from './helpers/coverage';
import { captureLive, evalEditor, loadLive, setEditor, stopPlayback } from './helpers/live';
import { installMidiMock } from './helpers/midi-mock';

// Phase SK3 — MIDI capture (record to code) through the mocked Web MIDI input.
// A take runs at 240 BPM (1 bar = 1 s). All notes of a take are sent at once,
// stamped startPerf + onset, as soon as the take's timing is known.

/** [onset ms, duration ms, MIDI note, velocity] */
type Note = [number, number, number, number];

const E1_NOTES: Note[] = [
  [5, 60, 48, 114],
  [130, 50, 51, 64],
  [1000, 180, 55, 127],
];
const E1 = [
  '(->> (slow 2 (~ "0 ~ 2 ~ ~ ~ ~ ~ ~ ~ ~ ~ ~ ~ ~ ~ 4@3 ~ ~ ~ ~ ~ ~ ~ ~ ~ ~ ~ ~ ~"))',
  '     (scale :minor :c3)',
  '     (velocity (slow 2 (~ "0.9 ~ 0.5 ~ ~ ~ ~ ~ ~ ~ ~ ~ ~ ~ ~ ~ 1.0@3 ~ ~ ~ ~ ~ ~ ~ ~ ~ ~ ~ ~ ~"))))',
].join('\n');
const E1_COMMAND = '(capture! :bars 2 :grid 16 :bpm 240 :scale [:minor :c3])';

/** One bar at 240 BPM: C4 and E4 on beats 1 and 3. */
const SHORT_NOTES: Note[] = [
  [0, 50, 60, 100],
  [500, 50, 64, 100],
];
const SHORT_CODE = '(~ "c4 ~ ~ ~ ~ ~ ~ ~ e4 ~ ~ ~ ~ ~ ~ ~")';
const SHORT_COMMAND = '(capture! :bars 1 :grid 16 :count-in 0 :bpm 240 :scale :none)';

const NO_NOTES = 'no notes were played — nothing to insert';

const dialog = (page: Page) => page.locator('#capture-overlay');
const command = (page: Page, code: string) =>
  page.evaluate((c) => window.__REPULSE_APP__.evaluate(c), code);
const snapshot = (page: Page) => page.evaluate(() => (window.__REPULSE_APP__ as any).midiCapture());
const phase = async (page: Page) => (await snapshot(page)).phase as string;
const cycleDur = (page: Page) => page.evaluate(() => window.__REPULSE_APP__.cycleDur() as number);
const tracks = (page: Page) => page.evaluate(() => window.__REPULSE_APP__.tracks() as string[]);
const playing = (page: Page) => page.evaluate(() => window.__REPULSE_APP__.playing() as boolean);
const doc = (page: Page) => page.evaluate(() => window.__REPULSE_EDITOR__.state.doc.toString() as string);

/** Put text in the editor with the cursor at "¦". */
async function editorWithCursor(page: Page, marked: string) {
  await page.evaluate((m) => {
    const pos = m.indexOf('¦');
    const text = m.replace('¦', '');
    const v = window.__REPULSE_EDITOR__;
    v.dispatch({ changes: { from: 0, to: v.state.doc.length, insert: text }, selection: { anchor: pos } });
  }, marked);
}

async function load(page: Page, options?: { inputs?: number }) {
  await installMidiMock(page, options);
  await loadLive(page);
  // a first visit loads a random demo with its own tempo
  await command(page, '(bpm 120)');
}

/** Wait until the take's timing is known, then send its notes. */
async function playNotes(page: Page, notes: Note[]) {
  await page.waitForFunction(() => (window.__REPULSE_APP__ as any).midiCapture().startPerf != null);
  await page.evaluate((ns) => {
    const t0 = (window.__REPULSE_APP__ as any).midiCapture().startPerf as number;
    for (const [on, dur, note, vel] of ns) {
      window.__MIDI_MOCK__.receive([0x90, note, vel], t0 + on);
      window.__MIDI_MOCK__.receive([0x80, note, 0], t0 + on + dur);
    }
  }, notes);
}

const waitForPhase = (page: Page, p: string) =>
  expect.poll(() => phase(page), { timeout: 10_000 }).toBe(p);

/** Run a capture command, play the notes and wait for the review. */
async function take(page: Page, cmd: string, notes: Note[]) {
  await command(page, cmd);
  await playNotes(page, notes);
  await waitForPhase(page, 'review');
}

test.afterEach(async ({ page }) => {
  if (!page.isClosed()) await stopPlayback(page).catch(() => {});
});

test('C1: a take has 12 clicks from one bar before the start, ends by itself and shows the code', async ({ page }) => {
  await load(page);
  await setEditor(page, '(seq :bd)');
  expect(await cycleDur(page)).toBeCloseTo(2, 6);
  // typed into the command bar, like a user
  await page.locator('#cmd-container .cm-content').click();
  await page.keyboard.insertText(E1_COMMAND);
  await page.keyboard.press('Enter');
  await waitForPhase(page, 'recording');

  // follow the take inside the page: its timing, its clicks and when it ends
  const watched = page.evaluate(
    () =>
      new Promise<{ start: number; startPerf: number; barDur: number; clicks: any[]; endedAt: number }>((resolve) => {
        let last: any;
        const id = setInterval(() => {
          const s = (window.__REPULSE_APP__ as any).midiCapture();
          if (s.phase === 'recording') last = s;
          else {
            clearInterval(id);
            resolve({
              start: last.start,
              startPerf: last.startPerf,
              barDur: last.barDur,
              clicks: last.clicks,
              endedAt: performance.now(),
            });
          }
        }, 10);
      }),
  );
  await playNotes(page, E1_NOTES);
  const countIn = await captureLive(page, 0.8);
  expect(Math.max(...countIn.left.map(Math.abs)), 'the count-in is audible').toBeGreaterThan(0.05);

  const t = await watched;
  expect(t.barDur).toBeCloseTo(1, 9);
  expect(t.clicks).toHaveLength(12);
  t.clicks.forEach((click, k) => {
    expect(click.t - t.start, `click ${k}`).toBeCloseTo(-1 + k * 0.25, 6);
    expect(click['accent?'], `accent ${k}`).toBe(k % 4 === 0);
  });
  expect(t.endedAt - t.startPerf).toBeGreaterThan(1950);
  expect(t.endedAt - t.startPerf).toBeLessThan(2600);

  await waitForPhase(page, 'review');
  await expect(page.locator('#mcap-code')).toHaveText(E1, { useInnerText: true });
  expect((await snapshot(page)).code).toBe(E1);
  await expect(page.locator('#mcap-status')).toHaveText('3 notes · 2 bars');
  await expect(page.locator('#mcap-insert')).toBeFocused();
  expect(await cycleDur(page)).toBeCloseTo(1, 9);
  expect(await doc(page), 'nothing is inserted without pressing insert').toBe('(seq :bd)');
});

test('C2: insert puts the code at the cursor, the track plays, one undo removes it', async ({ page }) => {
  await load(page);
  const before = '(track :lead (->>  (synth :saw)))';
  await editorWithCursor(page, '(track :lead (->> ¦ (synth :saw)))');
  await take(page, E1_COMMAND, E1_NOTES);
  await page.locator('#mcap-insert').click();

  await expect(dialog(page)).toBeHidden();
  const column = '(track :lead (->> '.length;
  const indented = E1.split('\n').join('\n' + ' '.repeat(column));
  expect(await doc(page)).toBe(`(track :lead (->> ${indented} (synth :saw)))`);
  await expect(page.locator('#output')).toHaveText(
    'captured 2 bars at 240 BPM — 3 notes · the tempo is now 240; add (bpm 240) to your code to keep it',
  );
  expect(await cycleDur(page), 'the new tempo stays').toBeCloseTo(1, 9);
  await expect(page.locator('#editor-container .cm-content')).toBeFocused();

  await page.keyboard.press('Alt+Enter');
  await expect(page.locator('#output')).toHaveText('track :lead playing');
  await expect.poll(() => page.evaluate(() => window.__REPULSE_APP__.onsetCount('lead'))).toBeGreaterThan(0);

  await page.keyboard.press('ControlOrMeta+z');
  expect(await doc(page)).toBe(before);
});

test('C3: "new buffer" creates take-1 with its own track, which (use :take-1) plays', async ({ page }) => {
  await load(page);
  await setEditor(page, '');
  await take(page, E1_COMMAND, E1_NOTES);
  await page.locator('#mcap-to').selectOption('new-buffer');
  await page.locator('#mcap-insert').click();

  await expect(dialog(page)).toBeHidden();
  await expect(page.locator('#output')).toHaveText(
    'captured 2 bars at 240 BPM — 3 notes, in buffer take-1; add (use :take-1) to main to play it' +
      ' · the tempo is now 240; add (bpm 240) to your code to keep it',
  );
  const project = await page.evaluate(() => window.__REPULSE_BUFFERS__.project());
  expect(project.active).toBe('take-1');
  expect(project.buffers.map((b: any) => b.name)).toEqual(['main', 'take-1']);
  expect(project.buffers[0].code).toBe('');
  expect(project.buffers[1].code).toBe(`(track :take-1\n  ${E1.split('\n').join('\n  ')})\n`);

  await page.evaluate(() => window.__REPULSE_BUFFERS__.switchTo('main'));
  await evalEditor(page, '(use :take-1)');
  await expect.poll(() => tracks(page)).toEqual(['take-1']);
  await expect.poll(() => page.evaluate(() => window.__REPULSE_APP__.onsetCount('take-1'))).toBeGreaterThan(0);
});

test('C4: the scale of the track at the cursor is preselected and can be changed in review', async ({ page }) => {
  await load(page);
  await editorWithCursor(page, '(track :lead (scale :dorian :d4 (seq 0¦ 1 2)))');
  await page.locator('#capture-btn').click();
  await expect(page.locator('#mcap-scale')).toHaveValue('dorian');
  await expect(page.locator('#mcap-root')).toHaveValue('d4');

  await page.locator('#mcap-bpm').fill('240');
  await page.locator('#mcap-bars').fill('1');
  await page.locator('#mcap-count-in').selectOption('0');
  await page.locator('#mcap-start').click();
  await playNotes(page, [
    [0, 50, 62, 100],
    [250, 50, 64, 100],
    [500, 50, 65, 100],
  ]);
  await waitForPhase(page, 'review');
  const code = page.locator('#mcap-code');
  await expect(code).toHaveText('(->> (~ "0 ~ ~ ~ 1 ~ ~ ~ 2 ~ ~ ~ ~ ~ ~ ~")\n     (scale :dorian :d4))', {
    useInnerText: true,
  });

  await page.locator('#mcap-scale').selectOption('none');
  await expect(code).toHaveText('(~ "d4 ~ ~ ~ e4 ~ ~ ~ f4 ~ ~ ~ ~ ~ ~ ~")');
  await expect(page.locator('#mcap-root')).toBeDisabled();

  // a scale that doesn't fit: note names, and the status says why
  await page.locator('#mcap-scale').selectOption('minor');
  await page.locator('#mcap-root').fill('c3');
  await expect(code).toHaveText('(~ "d4 ~ ~ ~ e4 ~ ~ ~ f4 ~ ~ ~ ~ ~ ~ ~")');
  await expect(page.locator('#mcap-status')).toHaveText(
    '3 notes · 1 bar · outside :minor :c3: e4 — written as note names',
  );

  // an invalid root keeps the code and disables insert
  await page.locator('#mcap-root').fill('h2');
  await expect(page.locator('#mcap-error')).toHaveText(
    ':scale must be :none or a scale and root like [:minor :c3], got [:minor :h2]',
  );
  await expect(page.locator('#mcap-insert')).toBeDisabled();
  await expect(code).toHaveText('(~ "d4 ~ ~ ~ e4 ~ ~ ~ f4 ~ ~ ~ ~ ~ ~ ~")');

  // the grid is applied to the same notes
  await page.locator('#mcap-scale').selectOption('none');
  await page.locator('#mcap-grid').selectOption('8');
  await expect(code).toHaveText('(~ "d4 ~ e4 ~ f4 ~ ~ ~")');
  await expect(page.locator('#mcap-insert')).toBeEnabled();
});

test('C5: over a playing track the take starts on a bar line; another :bpm is an error', async ({ page }) => {
  await load(page);
  await evalEditor(page, '(bpm 240)\n(track :drums (seq :bd :bd))');
  await expect.poll(() => playing(page)).toBe(true);

  await command(page, '(capture! :bars 2 :grid 16)');
  await waitForPhase(page, 'recording');
  await expect(page.locator('#mcap-bpm')).toBeDisabled();
  await expect(page.locator('#mcap-bpm')).toHaveValue('240');
  const t = await page.evaluate(() => {
    const s = (window.__REPULSE_APP__ as any).midiCapture();
    return {
      start: s.start as number,
      barDur: s.barDur as number,
      next: window.__REPULSE_APP__.nextCycleTime() as number,
      cycleDur: window.__REPULSE_APP__.cycleDur() as number,
    };
  });
  expect(t.barDur).toBeCloseTo(t.cycleDur, 9);
  const bars = (t.next - t.start) / t.cycleDur;
  expect(Math.abs(bars - Math.round(bars)), `bars from the next cycle to the start: ${bars}`).toBeLessThan(0.01);

  await playNotes(page, SHORT_NOTES);
  const onsets = await page.evaluate(() => window.__REPULSE_APP__.onsetCount('drums') as number);
  await waitForPhase(page, 'review');
  expect(await playing(page)).toBe(true);
  expect(await tracks(page)).toEqual(['drums']);
  expect(await page.evaluate(() => window.__REPULSE_APP__.onsetCount('drums') as number)).toBeGreaterThan(onsets);

  await command(page, '(capture! :bpm 100)');
  await expect(page.locator('#output')).toHaveText(
    'Error: capture!: :bpm 100 differs from the playing tempo (240) — leave :bpm out, or stop playback first',
  );
  expect(await cycleDur(page)).toBeCloseTo(1, 9);
});

test('C6: preview plays on __preview__; stopping, closing and inserting leave the session as it was', async ({ page }) => {
  await load(page);
  await setEditor(page, '');

  // stopped session: preview starts it, closing stops it and restores the tempo
  await take(page, SHORT_COMMAND, SHORT_NOTES);
  await expect(page.locator('#mcap-code')).toHaveText(SHORT_CODE);
  await page.locator('#mcap-preview').click();
  await expect(page.locator('#mcap-preview')).toHaveText('stop preview');
  await expect.poll(() => tracks(page)).toEqual(['__preview__']);
  await page.locator('#mcap-close').click();
  await expect(dialog(page)).toBeHidden();
  expect(await tracks(page)).toEqual([]);
  await expect.poll(() => playing(page)).toBe(false);
  expect(await cycleDur(page)).toBeCloseTo(2, 9);

  // playing session
  await evalEditor(page, '(bpm 240)\n(track :drums (seq :bd :bd))');
  await expect.poll(() => playing(page)).toBe(true);
  const takeCommand = '(capture! :bars 1 :grid 16 :count-in 0 :scale :none)';
  await take(page, takeCommand, SHORT_NOTES);
  await page.locator('#mcap-preview').click();
  await expect.poll(() => tracks(page)).toEqual(['__preview__', 'drums']);
  await page.locator('#mcap-preview').click();
  await expect(page.locator('#mcap-preview')).toHaveText('preview');
  expect(await tracks(page)).toEqual(['drums']);

  await page.locator('#mcap-preview').click();
  await expect.poll(() => tracks(page)).toEqual(['__preview__', 'drums']);
  await page.locator('#mcap-close').click();
  expect(await tracks(page)).toEqual(['drums']);
  expect(await playing(page)).toBe(true);

  await take(page, takeCommand, SHORT_NOTES);
  await page.locator('#mcap-preview').click();
  await expect.poll(() => tracks(page)).toEqual(['__preview__', 'drums']);
  await page.locator('#mcap-insert').click();
  await expect(dialog(page)).toBeHidden();
  expect(await tracks(page)).toEqual(['drums']);
  expect(await playing(page)).toBe(true);
  expect(await cycleDur(page)).toBeCloseTo(1, 9);
});

test('C7: Esc stops the take and its clicks, (stop) closes the dialog, the tempo comes back', async ({ page }) => {
  await load(page);
  await setEditor(page, '(seq :bd)');
  const long = '(capture! :bars 4 :count-in 4 :bpm 240)';

  await command(page, long);
  await waitForPhase(page, 'recording');
  await page.waitForTimeout(600); // clicks are sounding
  await page.keyboard.press('Escape');
  await expect(dialog(page)).toBeVisible();
  expect(await phase(page)).toBe('setup');
  await expect(page.locator('#mcap-start')).toBeFocused();
  await page.waitForTimeout(100);
  const after = await captureLive(page, 1.0);
  expect(Math.max(...after.left.map(Math.abs)), 'no clicks after the take is cancelled').toBeLessThan(0.001);

  const sendNotes = () =>
    page.evaluate(() => {
      window.__MIDI_MOCK__.receive([0x90, 60, 100]);
      window.__MIDI_MOCK__.receive([0x80, 60, 0]);
    });
  await sendNotes();
  expect(await snapshot(page)).toMatchObject({ phase: 'setup', start: null, notes: null, code: null });
  await expect(page.locator('#mcap-status')).toHaveText('');

  expect(await cycleDur(page), 'the take set the tempo').toBeCloseTo(1, 9);
  await page.keyboard.press('Escape');
  await expect(dialog(page)).toBeHidden();
  expect(await cycleDur(page), 'closing restores it').toBeCloseTo(2, 9);

  await command(page, long);
  await waitForPhase(page, 'recording');
  expect(await cycleDur(page)).toBeCloseTo(1, 9);
  await stopPlayback(page);
  await expect(dialog(page)).toBeHidden();
  expect(await cycleDur(page)).toBeCloseTo(2, 9);
  await sendNotes();
  expect(await snapshot(page)).toMatchObject({ phase: 'setup', start: null, notes: null, code: null });
  expect(await doc(page)).toBe('(seq :bd)');
});

test('C8: a take without notes says so and inserts nothing', async ({ page }) => {
  await load(page);
  await setEditor(page, '(seq :bd)');
  await command(page, SHORT_COMMAND);
  await waitForPhase(page, 'recording');
  await expect(page.locator('#mcap-error')).toHaveText(NO_NOTES);
  expect(await phase(page)).toBe('setup');
  await expect(page.locator('#mcap-insert')).toBeHidden();
  expect(await doc(page)).toBe('(seq :bd)');
});

test('C9a: without Web MIDI the dialog says so, and start works again afterwards', async ({ page }) => {
  await installMidiMock(page);
  await page.addInitScript(() => {
    (window as any).__origMidi = (Navigator.prototype as any).requestMIDIAccess;
    (Navigator.prototype as any).requestMIDIAccess = undefined;
  });
  await loadLive(page);
  await page.locator('#capture-btn').click();
  await page.locator('#mcap-start').click();
  await expect(page.locator('#mcap-error')).toHaveText('MIDI not supported in this browser — use Chrome or Edge');
  expect(await phase(page)).toBe('setup');

  await page.evaluate(() => {
    (Navigator.prototype as any).requestMIDIAccess = (window as any).__origMidi;
  });
  await page.locator('#mcap-start').click();
  await waitForPhase(page, 'recording');
  await expect(page.locator('#mcap-error')).toHaveText('');
});

test('C9b: a denied permission is explained, and start asks again', async ({ page }) => {
  await installMidiMock(page);
  await page.addInitScript(() => {
    const orig = (Navigator.prototype as any).requestMIDIAccess;
    let calls = 0;
    (Navigator.prototype as any).requestMIDIAccess = function (...args: unknown[]) {
      calls += 1;
      if (calls === 1) return Promise.reject(new DOMException('Permission denied', 'NotAllowedError'));
      return orig.apply(this, args);
    };
  });
  await loadLive(page);
  await page.locator('#capture-btn').click();
  await page.locator('#mcap-start').click();
  await expect(page.locator('#mcap-error')).toHaveText(
    "MIDI access was denied — allow MIDI for this site in the browser's settings and try again",
  );
  expect(await phase(page)).toBe('setup');
  await page.locator('#mcap-start').click();
  await waitForPhase(page, 'recording');
});

test('C9c: without an input the dialog says so, and start works once one is connected', async ({ page }) => {
  await load(page, { inputs: 0 });
  await page.locator('#capture-btn').click();
  await page.locator('#mcap-start').click();
  await expect(page.locator('#mcap-error')).toHaveText('no MIDI input found — connect a keyboard and try again');
  expect(await phase(page)).toBe('setup');

  await page.evaluate(async () => {
    const access: any = await navigator.requestMIDIAccess();
    access.inputs.set('late', { id: 'late', onmidimessage: null });
    access.onstatechange?.({});
  });
  await page.locator('#mcap-start').click();
  await waitForPhase(page, 'recording');
});

test('C10: keyboard only — focus on start, Tab stays inside, Enter starts, Esc returns the focus', async ({ page }) => {
  await load(page);
  await page.locator('#capture-btn').focus();
  await page.keyboard.press('Enter');
  await expect(dialog(page)).toBeVisible();
  await expect(page.locator('#mcap-start')).toBeFocused();

  const inside = () => page.evaluate(() => !!document.activeElement?.closest('#capture-modal'));
  for (const key of ['Tab', 'Shift+Tab']) {
    for (let i = 0; i < 16; i++) {
      await page.keyboard.press(key);
      expect(await inside(), `${key} ${i}`).toBe(true);
    }
  }

  await page.locator('#mcap-start').focus();
  await page.keyboard.press('Enter');
  await waitForPhase(page, 'recording');
  await expect(page.locator('#mcap-cancel')).toBeFocused();
  await page.keyboard.press('Escape');
  await expect(page.locator('#mcap-start')).toBeFocused();

  // Enter in a field presses the main button too
  await page.locator('#mcap-bars').focus();
  await page.keyboard.press('Enter');
  await waitForPhase(page, 'recording');
  await page.keyboard.press('Escape');

  await page.keyboard.press('Escape');
  await expect(dialog(page)).toBeHidden();
  await expect(page.locator('#capture-btn')).toBeFocused();
});

test('C11: (capture!) in the editor buffer is refused', async ({ page }) => {
  await load(page);
  await evalEditor(page, '(capture!)');
  await expect(page.locator('#output')).toHaveText(
    'Error: capture! is a command, not part of the code — run it in the command bar or press midi',
  );
  await expect(dialog(page)).toBeHidden();
});
