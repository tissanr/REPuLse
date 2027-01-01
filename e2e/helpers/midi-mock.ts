import type { Page } from '@playwright/test';

// Phase TEST2 B — a fake Web MIDI API. `installMidiMock(page)` must run before
// page.goto: it replaces navigator.requestMIDIAccess with a function that
// resolves a fake MIDIAccess whose inputs and outputs are real Maps of fake
// ports (midi.cljs iterates them with .forEach, audio.cljs with .values()).
//
// window.__MIDI_MOCK__:
//   sent      every output send(data, timestamp) as {port, data, timestamp, at}
//   receive(bytes, timestamp?)  fires a `midimessage` on every input (both the
//             onmidimessage property and addEventListener listeners)
//   requests  number of requestMIDIAccess calls
//   clear()   empties `sent`

export type MidiSent = { port: string; data: number[]; timestamp: number | null; at: number };

declare global {
  interface Window {
    __MIDI_MOCK__: {
      sent: MidiSent[];
      requests: number;
      receive(bytes: number[], timestamp?: number): void;
      clear(): void;
    };
  }
}

export async function installMidiMock(page: Page, { inputs = 1, outputs = 1 } = {}) {
  await page.addInitScript(
    ({ nIn, nOut }) => {
      const sent: MidiSent[] = [];
      const inputPorts: any[] = [];

      const makeInput = (i: number) => {
        const listeners = new Set<(e: any) => void>();
        const port: any = {
          id: `mock-in-${i}`,
          name: `Mock MIDI In ${i + 1}`,
          manufacturer: 'REPuLse test',
          type: 'input',
          state: 'connected',
          connection: 'open',
          onmidimessage: null,
          onstatechange: null,
          addEventListener(type: string, fn: (e: any) => void) {
            if (type === 'midimessage') listeners.add(fn);
          },
          removeEventListener(type: string, fn: (e: any) => void) {
            if (type === 'midimessage') listeners.delete(fn);
          },
          open: () => Promise.resolve(port),
          close: () => Promise.resolve(port),
          _fire(bytes: number[], timeStamp: number) {
            const ev = { type: 'midimessage', data: new Uint8Array(bytes), timeStamp, target: port };
            if (typeof port.onmidimessage === 'function') port.onmidimessage(ev);
            listeners.forEach((fn) => fn(ev));
          },
        };
        return port;
      };

      const makeOutput = (i: number) => {
        const port: any = {
          id: `mock-out-${i}`,
          name: `Mock MIDI Out ${i + 1}`,
          manufacturer: 'REPuLse test',
          type: 'output',
          state: 'connected',
          connection: 'open',
          send(data: ArrayLike<number>, timestamp?: number) {
            sent.push({
              port: port.id,
              data: Array.from(data),
              timestamp: timestamp ?? null,
              at: performance.now(),
            });
          },
          clear() {},
          open: () => Promise.resolve(port),
          close: () => Promise.resolve(port),
        };
        return port;
      };

      const ins = new Map<string, any>();
      const outs = new Map<string, any>();
      for (let i = 0; i < nIn; i++) {
        const p = makeInput(i);
        ins.set(p.id, p);
        inputPorts.push(p);
      }
      for (let i = 0; i < nOut; i++) {
        const p = makeOutput(i);
        outs.set(p.id, p);
      }
      const access = { inputs: ins, outputs: outs, sysexEnabled: false, onstatechange: null };

      const mock = {
        sent,
        requests: 0,
        receive(bytes: number[], timestamp?: number) {
          const ts = timestamp ?? performance.now();
          inputPorts.forEach((p) => p._fire(bytes, ts));
        },
        clear() {
          sent.length = 0;
        },
      };
      (window as any).__MIDI_MOCK__ = mock;
      Object.defineProperty(Navigator.prototype, 'requestMIDIAccess', {
        configurable: true,
        writable: true,
        value: function requestMIDIAccess() {
          mock.requests += 1;
          return Promise.resolve(access);
        },
      });
    },
    { nIn: inputs, nOut: outputs },
  );
}

/** Bytes sent so far (copied out of the page). */
export const midiSent = (page: Page) => page.evaluate(() => window.__MIDI_MOCK__.sent.slice());

/** Fire one MIDI message on every mocked input. */
export const midiReceive = (page: Page, bytes: number[], timestamp?: number) =>
  page.evaluate(([b, t]) => window.__MIDI_MOCK__.receive(b as number[], t as number | undefined), [bytes, timestamp] as const);
