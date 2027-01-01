// LoudnessMeterProcessor (Phase MST1, D) — a silent tap on the analyser branch.
//
// Every 100 ms it posts { z, tp }: the K-weighted energy of that hop (sum of
// squares over both channels, divided by the hop length) and its linear 4×
// oversampled true peak. repulse.loudness turns the hops into LUFS; the filter
// coefficients come from there too (processorOptions: stages, fir), so the
// readout and the export message use the same numbers.
//
// All buffers are allocated in the constructor; process() only posts one small
// message per hop.

const TAPS = 12;
// No filter phase can exceed the window's peak by more than its sum of |taps|.
const MAX_OVERSHOOT = 2.03;

class LoudnessMeterProcessor extends AudioWorkletProcessor {
  constructor(options) {
    super();
    const { stages, fir } = options.processorOptions;
    this._s1 = Float64Array.from(stages[0]);
    this._s2 = Float64Array.from(stages[1]);
    this._fir = Float64Array.from(fir);
    this._hop = Math.round(0.1 * sampleRate);
    this._z = new Float64Array(8);                 // 4 filter states per channel
    this._hist = [new Float64Array(2 * TAPS), new Float64Array(2 * TAPS)];
    this._hPos = 0;
    this._fill = 0;
    this._acc = 0;
    this._peak = 0;
    this._msg = { z: 0, tp: 0 };
  }

  process(inputs) {
    const inp = inputs[0];
    const iL = inp && inp[0];
    const iR = inp && (inp[1] ?? inp[0]);
    const n = iL ? iL.length : 128;
    const [b0, b1, b2, a1, a2] = this._s1;
    const c1 = this._s2[3], c2 = this._s2[4];
    const z = this._z, fir = this._fir;
    for (let i = 0; i < n; i++) {
      const pos = this._hPos;
      for (let ch = 0; ch < 2; ch++) {
        const x = iL ? (ch === 0 ? iL[i] : iR[i]) : 0;
        const o = 4 * ch;
        const y = b0 * x + z[o];
        z[o] = b1 * x - a1 * y + z[o + 1];
        z[o + 1] = b2 * x - a2 * y;
        const u = y + z[o + 2];                    // second stage: b = 1 −2 1
        z[o + 2] = -2 * y - c1 * u + z[o + 3];
        z[o + 3] = y - c2 * u;
        this._acc += u * u;

        const h = this._hist[ch];
        h[pos] = x;
        h[pos + TAPS] = x;
        let top = 0;
        for (let k = pos + 1; k <= pos + TAPS; k++) {
          const v = Math.abs(h[k]);
          if (v > top) top = v;
        }
        if (top > this._peak) this._peak = top;
        if (top * MAX_OVERSHOOT > this._peak) {
          for (let ph = 0; ph < 4 * TAPS; ph += TAPS) {
            let s = 0;
            for (let k = 0; k < TAPS; k++) s += fir[ph + k] * h[pos + TAPS - k];
            const v = Math.abs(s);
            if (v > this._peak) this._peak = v;
          }
        }
      }
      this._hPos = pos + 1 === TAPS ? 0 : pos + 1;
      if (++this._fill === this._hop) {
        this._msg.z = this._acc / this._hop;
        this._msg.tp = this._peak;
        this.port.postMessage(this._msg);
        this._fill = 0;
        this._acc = 0;
        this._peak = 0;
      }
    }
    return true;
  }
}

try { registerProcessor("repulse-loudness-meter", LoudnessMeterProcessor); } catch (_) { /* already registered */ }
