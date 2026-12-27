// Phase MST1 — worst-case signals through the output limiter worklet, run in
// Node with a stubbed AudioWorkletProcessor (the e2e specs cover real mixes).
import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';

const source = readFileSync(
  new URL('../app/public/worklets/output-limiter-processor.js', import.meta.url),
  'utf8',
);

function loadProcessor(sampleRate) {
  let Processor;
  new Function('AudioWorkletProcessor', 'registerProcessor', 'sampleRate', source)(
    class {},
    (_name, cls) => { Processor = cls; },
    sampleRate,
  );
  return new Processor();
}

function run(left, right, sampleRate) {
  const p = loadProcessor(sampleRate);
  const outL = new Float32Array(left.length);
  const outR = new Float32Array(left.length);
  for (let i = 0; i + 128 <= left.length; i += 128) {
    const keep = p.process(
      [[left.subarray(i, i + 128), right.subarray(i, i + 128)]],
      [[outL.subarray(i, i + 128), outR.subarray(i, i + 128)]],
    );
    assert.equal(keep, true);
  }
  return [outL, outR];
}

// BS.1770-4 Annex 2, as in e2e/helpers/audio-analysis.ts
const P0 = [0.001708984375, 0.010986328125, -0.0196533203125, 0.033203125, -0.0594482421875,
  0.1373291015625, 0.97216796875, -0.102294921875, 0.047607421875, -0.026611328125,
  0.014892578125, -0.00830078125];
const P1 = [-0.0291748046875, 0.029296875, -0.0517578125, 0.089111328125, -0.16650390625,
  0.465087890625, 0.77978515625, -0.2003173828125, 0.1015625, -0.0582275390625,
  0.0330810546875, -0.0189208984375];
const PHASES = [P0, P1, [...P1].reverse(), [...P0].reverse()];

function truePeakDb(x) {
  let peak = 0;
  for (let i = 11; i < x.length; i++) {
    peak = Math.max(peak, Math.abs(x[i]));
    for (const h of PHASES) {
      let s = 0;
      for (let k = 0; k < 12; k++) s += h[k] * x[i - k];
      peak = Math.max(peak, Math.abs(s));
    }
  }
  return 20 * Math.log10(peak);
}

let seed = 1;
const rand = () => { seed = (seed * 16807) % 2147483647; return (seed / 2147483647) * 2 - 1; };
const make = (n, f) => Float32Array.from({ length: n }, (_, i) => f(i));

const SIGNALS = {
  'full-scale 997 Hz sine +12 dB': (sr) => (i) => 4 * Math.sin((2 * Math.PI * 997 * i) / sr),
  'fs/4 sine at 45° (peaks between samples)': () => (i) => 1.4 * Math.sin((Math.PI / 2) * i + Math.PI / 4),
  'white noise +18 dB': () => () => 8 * rand(),
  'square wave 60 Hz ±8 (the engine bound)': (sr) => (i) => (Math.sin((2 * Math.PI * 60 * i) / sr) >= 0 ? 8 : -8),
  'single-sample clicks': () => (i) => (i % 3001 === 17 ? 6 : 0),
  'bursts out of silence': (sr) => (i) => (i % 9000 < 2000 ? 5 * Math.sin((2 * Math.PI * 7000 * i) / sr) : 0),
};

test('random level and pitch jumps up to ±8 never pass −1 dBTP', () => {
  const sampleRate = 48000;
  const shapes = [
    (a) => a * rand(),
    (a, ph) => a * Math.sin(ph),
    (a, ph) => a * Math.sign(Math.sin(ph)),
    (a) => (rand() > 0.98 ? a * Math.sign(rand()) : 0),
    (a, _ph, i) => (i % 2 ? a : -a),
  ];
  for (let run_ = 0; run_ < 100; run_++) {
    const shape = shapes[run_ % shapes.length];
    let hold = 0, amp = 0, hz = 0, phase = 0;
    const x = make(128 * 60, (i) => {
      if (hold-- <= 0) {
        hold = Math.floor(rand() ** 2 * 400);
        amp = 8 * Math.abs(rand()) ** 3 + 0.05;
        hz = Math.abs(rand()) * 24000;
      }
      phase += (2 * Math.PI * hz) / sampleRate;
      return shape(amp, phase, i);
    });
    const [l] = run(x, x, sampleRate);
    const tp = truePeakDb(l);
    assert.ok(tp <= -1.0, `run ${run_}: true peak ${tp.toFixed(3)} dBTP`);
  }
});

for (const sampleRate of [44100, 48000, 96000]) {
  for (const [name, signal] of Object.entries(SIGNALS)) {
    test(`${name} stays at or below −1 dBTP (${sampleRate} Hz)`, () => {
      const x = make(128 * 400, signal(sampleRate));
      const [l, r] = run(x, make(x.length, (i) => 0.5 * x[i]), sampleRate);
      const tp = truePeakDb(l);
      assert.ok(tp <= -1.0, `true peak ${tp.toFixed(3)} dBTP`);
      assert.ok(tp > -6, `the limiter keeps the level up: ${tp.toFixed(3)} dBTP`);
      // stereo-linked: both channels get the same gain
      for (let i = 0; i < l.length; i += 97) assert.ok(Math.abs(r[i] - 0.5 * l[i]) < 1e-6);
    });
  }

  test(`a signal below the ceiling passes bit-exactly, only delayed (${sampleRate} Hz)`, () => {
    const x = make(128 * 100, () => 0.5 * rand());
    const D = Math.round(0.005 * sampleRate) + 10;   // repulse.audio.output/limiter-latency-frames
    const [l] = run(x, x, sampleRate);
    for (let i = D; i < l.length; i++) assert.equal(l[i], x[i - D]);
  });
}
