// OutputLimiterProcessor (Phase MST1, B) — the fixed true-peak limiter at the
// end of the master output stage, stereo-linked. Not a plugin: (fx :limiter …)
// is limiter-processor.js, a sample-peak limiter the user opts into.
//
// It works like limiter-processor.js (window minimum of the required gain →
// instant attack / exponential release envelope → moving average), but its
// detector measures the 4× oversampled peak (ITU-R BS.1770-4 Annex 2 filter).
//
// Per frame n (L = round(0.005 · sampleRate), T = 12 filter taps):
//   p   = max over both channels of |x[n−6]|, |x[n−5]| and the 4 interpolated
//         points between them (the filter reads x[n−11 … n])
//   req = p > c ? c / p : 1
//   m   = min of req over the last L + T − 1 frames
//   env = min(m, a · env + (1 − a))               a = exp(−1 / (release · sampleRate))
//   g   = mean of env over the last L frames
//   out = x[n − D] · g                            D = L + T − 2
//
// With this D and window every one of the 12 samples that form an
// interpolated point gets a gain at or below the point's required gain. The
// gain moves by at most 1/L per sample, so what is left of an over after the
// limiter is far smaller than the 0.02 dB margin kept below −1 dBTP.
// A signal below the ceiling passes unchanged (g = 1 exactly), D frames late;
// repulse.audio.output/limiter-latency-frames repeats D for the exports.
//
// All buffers are allocated in the constructor; process() allocates nothing.

const CEILING_DB = -1.02;    // −1 dBTP, minus 0.02 dB for gain movement and 16-bit rounding
const RELEASE_S = 0.1;
const TAPS = 12;

// 4 phases of 12 taps; phases 2 and 3 mirror 1 and 0.
const FIR = new Float64Array([
  0.001708984375, 0.010986328125, -0.0196533203125, 0.033203125, -0.0594482421875, 0.1373291015625,
  0.97216796875, -0.102294921875, 0.047607421875, -0.026611328125, 0.014892578125, -0.00830078125,
  -0.0291748046875, 0.029296875, -0.0517578125, 0.089111328125, -0.16650390625, 0.465087890625,
  0.77978515625, -0.2003173828125, 0.1015625, -0.0582275390625, 0.0330810546875, -0.0189208984375,
  -0.0189208984375, 0.0330810546875, -0.0582275390625, 0.1015625, -0.2003173828125, 0.77978515625,
  0.465087890625, -0.16650390625, 0.089111328125, -0.0517578125, 0.029296875, -0.0291748046875,
  -0.00830078125, 0.014892578125, -0.026611328125, 0.047607421875, -0.102294921875, 0.97216796875,
  0.1373291015625, -0.0594482421875, 0.033203125, -0.0196533203125, 0.010986328125, 0.001708984375,
]);

// Peak around x[n−6 … n−5]; h holds every sample twice (h[p] and h[p + TAPS]),
// so h[p + 1 … p + TAPS] is the last 12 samples, oldest first.
function truePeak(h, p) {
  let peak = Math.max(Math.abs(h[p + 6]), Math.abs(h[p + 7]));
  const newest = p + TAPS;
  for (let ph = 0; ph < 4 * TAPS; ph += TAPS) {
    let s = 0;
    for (let k = 0; k < TAPS; k++) s += FIR[ph + k] * h[newest - k];
    const v = Math.abs(s);
    if (v > peak) peak = v;
  }
  return peak;
}

class OutputLimiterProcessor extends AudioWorkletProcessor {
  constructor() {
    super();
    const L = Math.max(1, Math.round(0.005 * sampleRate));
    this._L = L;
    this._D = L + TAPS - 2;
    this._W = L + TAPS - 1;
    this._c = Math.pow(10, CEILING_DB / 20);
    this._a = Math.exp(-1 / (RELEASE_S * sampleRate));
    this._hL = new Float64Array(2 * TAPS);         // detector history
    this._hR = new Float64Array(2 * TAPS);
    this._hPos = 0;
    this._delL = new Float32Array(this._D);        // input delay lines
    this._delR = new Float32Array(this._D);
    this._dPos = 0;
    // Sliding-window minimum: a ring of candidates with rising values.
    this._qVal = new Float64Array(this._W + 1);
    this._qAt = new Float64Array(this._W + 1);
    this._qHead = 0;
    this._qLen = 0;
    this._n = 0;
    this._avg = new Float64Array(L).fill(1);       // envelope values, moving average
    this._aPos = 0;
    this._sum = L;
    this._env = 1;
  }

  process(inputs, outputs) {
    const out = outputs[0];
    const oL = out[0];
    const oR = out[1] ?? out[0];
    const inp = inputs[0];
    const iL = inp && inp[0];
    const iR = inp && (inp[1] ?? inp[0]);
    const frames = oL.length;
    const L = this._L, D = this._D, W = this._W, Q = W + 1, c = this._c, a = this._a;
    const hL = this._hL, hR = this._hR, delL = this._delL, delR = this._delR;
    const qVal = this._qVal, qAt = this._qAt, avg = this._avg;
    let hPos = this._hPos, dPos = this._dPos, aPos = this._aPos;
    let head = this._qHead, len = this._qLen, n = this._n;
    let env = this._env, sum = this._sum;

    for (let i = 0; i < frames; i++) {
      const l = iL ? iL[i] : 0;
      const r = iR ? iR[i] : 0;

      hL[hPos] = l; hL[hPos + TAPS] = l;
      hR[hPos] = r; hR[hPos + TAPS] = r;
      const p = Math.max(truePeak(hL, hPos), truePeak(hR, hPos));
      hPos = hPos + 1 === TAPS ? 0 : hPos + 1;
      const req = p > c ? c / p : 1;

      while (len > 0) {
        let back = head + len - 1;
        if (back >= Q) back -= Q;
        if (qVal[back] < req) break;
        len--;
      }
      let tail = head + len;
      if (tail >= Q) tail -= Q;
      qVal[tail] = req;
      qAt[tail] = n;
      len++;
      if (qAt[head] <= n - W) { head = head + 1 === Q ? 0 : head + 1; len--; }
      n++;

      env = Math.min(qVal[head], a * env + (1 - a));
      sum += env - avg[aPos];
      avg[aPos] = env;
      aPos = aPos + 1 === L ? 0 : aPos + 1;
      if (aPos === 0) {                      // re-sum once per window: no drift
        let s = 0;
        for (let k = 0; k < L; k++) s += avg[k];
        sum = s;
      }
      const g = Math.min(1, sum / L);

      const dl = delL[dPos], dr = delR[dPos];
      delL[dPos] = l;
      delR[dPos] = r;
      dPos = dPos + 1 === D ? 0 : dPos + 1;
      oL[i] = dl * g;
      if (oR !== oL) oR[i] = dr * g;
    }

    this._hPos = hPos; this._dPos = dPos; this._aPos = aPos;
    this._qHead = head; this._qLen = len; this._n = n;
    this._env = env; this._sum = sum;
    return true;
  }
}

try { registerProcessor("repulse-output-limiter", OutputLimiterProcessor); } catch (_) { /* already registered */ }
