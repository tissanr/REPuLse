export type OnsetOptions = {
  threshold?: number;
  minGapSeconds?: number;
};

export function rms(buffer: number[]): number {
  if (buffer.length === 0) return 0;
  const sum = buffer.reduce((acc, sample) => acc + sample * sample, 0);
  return Math.sqrt(sum / buffer.length);
}

export function rmsStereo(
  left: number[],
  right: number[],
): { left: number; right: number } {
  return { left: rms(left), right: rms(right) };
}

export function mixMono(left: number[], right: number[]): number[] {
  const n = Math.min(left.length, right.length);
  const out = new Array<number>(n);
  for (let i = 0; i < n; i += 1) {
    out[i] = (left[i] + right[i]) * 0.5;
  }
  return out;
}

export function countOnsets(
  buffer: number[],
  sampleRate: number,
  options: OnsetOptions = {},
): number {
  const threshold = options.threshold ?? 0.035;
  const minGap = Math.floor((options.minGapSeconds ?? 0.18) * sampleRate);
  let count = 0;
  let lastOnset = -minGap;
  let wasAbove = false;

  for (let i = 0; i < buffer.length; i += 1) {
    const above = Math.abs(buffer[i]) >= threshold;
    if (above && !wasAbove && i - lastOnset >= minGap) {
      count += 1;
      lastOnset = i;
    }
    wasAbove = above;
  }

  return count;
}

export function tailRms(
  buffer: number[],
  sampleRate: number,
  tailSeconds: number,
): number {
  const n = Math.max(1, Math.floor(sampleRate * tailSeconds));
  return rms(buffer.slice(Math.max(0, buffer.length - n)));
}

export function assertFinitePcm(buffer: number[]): void {
  for (let i = 0; i < buffer.length; i += 1) {
    if (!Number.isFinite(buffer[i])) {
      throw new Error(`PCM sample ${i} is not finite: ${buffer[i]}`);
    }
  }
}

/** Largest absolute sample-to-sample difference (a click shows up as a jump). */
export function maxJump(x: ArrayLike<number>): number {
  let m = 0;
  for (let i = 1; i < x.length; i += 1) m = Math.max(m, Math.abs(x[i] - x[i - 1]));
  return m;
}

/**
 * Magnitude of a single frequency bin (Goertzel algorithm), normalised by the
 * buffer length so values are comparable across buffer sizes.
 */
export function goertzel(buffer: number[], sampleRate: number, hz: number): number {
  const n = buffer.length;
  if (n === 0) return 0;
  const k = Math.round((n * hz) / sampleRate);
  const w = (2 * Math.PI * k) / n;
  const coeff = 2 * Math.cos(w);
  let s1 = 0;
  let s2 = 0;
  for (let i = 0; i < n; i += 1) {
    const s0 = buffer[i] + coeff * s1 - s2;
    s2 = s1;
    s1 = s0;
  }
  const power = s1 * s1 + s2 * s2 - coeff * s1 * s2;
  return Math.sqrt(Math.max(0, power)) / n;
}

export type Wav16 = {
  sampleRate: number;
  frames: number;
  left: number[];
  right: number[];
};

/**
 * Parse a 16-bit stereo PCM RIFF/WAVE file (as written by repulse.wav) into
 * float channels in [-1, 1] (sample / 32767).
 */
export function parseWav16(buf: Buffer): Wav16 {
  const tag = (off: number) => buf.toString('ascii', off, off + 4);
  if (tag(0) !== 'RIFF' || tag(8) !== 'WAVE') throw new Error('not a RIFF/WAVE file');
  let off = 12;
  let fmt: { format: number; channels: number; sampleRate: number; bits: number } | null = null;
  let dataOff = -1;
  let dataLen = 0;
  while (off + 8 <= buf.length) {
    const id = tag(off);
    const len = buf.readUInt32LE(off + 4);
    if (id === 'fmt ') {
      fmt = {
        format: buf.readUInt16LE(off + 8),
        channels: buf.readUInt16LE(off + 10),
        sampleRate: buf.readUInt32LE(off + 12),
        bits: buf.readUInt16LE(off + 22),
      };
    } else if (id === 'data') {
      dataOff = off + 8;
      dataLen = len;
      break;
    }
    off += 8 + len + (len % 2);
  }
  if (!fmt) throw new Error('WAV has no fmt chunk');
  if (fmt.format !== 1) throw new Error(`WAV is not PCM (format ${fmt.format})`);
  if (fmt.channels !== 2) throw new Error(`WAV has ${fmt.channels} channels, expected 2`);
  if (fmt.bits !== 16) throw new Error(`WAV has ${fmt.bits} bits, expected 16`);
  if (dataOff < 0) throw new Error('WAV has no data chunk');
  const frames = Math.floor(dataLen / 4);
  const left = new Array<number>(frames);
  const right = new Array<number>(frames);
  for (let i = 0; i < frames; i += 1) {
    left[i] = buf.readInt16LE(dataOff + i * 4) / 32767;
    right[i] = buf.readInt16LE(dataOff + i * 4 + 2) / 32767;
  }
  return { sampleRate: fmt.sampleRate, frames, left, right };
}

/** RMS of consecutive non-overlapping windows of `size` samples (last partial window included). */
export function rmsPerWindow(mono: number[], size: number): number[] {
  const out: number[] = [];
  for (let i = 0; i < mono.length; i += size) {
    out.push(rms(mono.slice(i, Math.min(mono.length, i + size))));
  }
  return out;
}

/** Amplitude ratio in dB, floored at 1e-9 to stay finite. */
export function toDb(x: number): number {
  return 20 * Math.log10(Math.max(x, 1e-9));
}

/** In-place radix-2 FFT of (re, im); both length must be a power of two. */
function fftInPlace(re: Float64Array, im: Float64Array): void {
  const n = re.length;
  for (let i = 1, j = 0; i < n; i += 1) {
    let bit = n >> 1;
    for (; j & bit; bit >>= 1) j ^= bit;
    j ^= bit;
    if (i < j) {
      [re[i], re[j]] = [re[j], re[i]];
      [im[i], im[j]] = [im[j], im[i]];
    }
  }
  for (let len = 2; len <= n; len <<= 1) {
    const ang = (-2 * Math.PI) / len;
    const wr = Math.cos(ang);
    const wi = Math.sin(ang);
    for (let i = 0; i < n; i += len) {
      let cr = 1;
      let ci = 0;
      for (let k = 0; k < len / 2; k += 1) {
        const a = i + k;
        const b = a + len / 2;
        const tr = re[b] * cr - im[b] * ci;
        const ti = re[b] * ci + im[b] * cr;
        re[b] = re[a] - tr;
        im[b] = im[a] - ti;
        re[a] += tr;
        im[a] += ti;
        const nr = cr * wr - ci * wi;
        ci = cr * wi + ci * wr;
        cr = nr;
      }
    }
  }
}

const FFT_SIZE = 4096;
const CENTROID_MIN_RMS = 0.01; // −40 dBFS

/**
 * Spectral centroid in Hz: magnitude-weighted mean frequency of a 4096-point
 * Hann-windowed FFT, averaged over the non-overlapping windows whose RMS is above
 * −40 dBFS (silence would only add noise). Returns 0 when no window is loud enough.
 */
export function spectralCentroid(mono: number[], sampleRate: number): number {
  const hann = new Float64Array(FFT_SIZE);
  for (let i = 0; i < FFT_SIZE; i += 1) hann[i] = 0.5 - 0.5 * Math.cos((2 * Math.PI * i) / (FFT_SIZE - 1));
  let sum = 0;
  let count = 0;
  for (let start = 0; start + FFT_SIZE <= mono.length; start += FFT_SIZE) {
    const frame = mono.slice(start, start + FFT_SIZE);
    if (rms(frame) < CENTROID_MIN_RMS) continue;
    const re = new Float64Array(FFT_SIZE);
    const im = new Float64Array(FFT_SIZE);
    for (let i = 0; i < FFT_SIZE; i += 1) re[i] = frame[i] * hann[i];
    fftInPlace(re, im);
    let num = 0;
    let den = 0;
    for (let k = 1; k < FFT_SIZE / 2; k += 1) {
      const mag = Math.hypot(re[k], im[k]);
      num += mag * ((k * sampleRate) / FFT_SIZE);
      den += mag;
    }
    if (den > 0) {
      sum += num / den;
      count += 1;
    }
  }
  return count === 0 ? 0 : sum / count;
}

/**
 * Fundamental frequency in Hz by autocorrelation: the first local maximum within
 * 90 % of the global one over lags sampleRate/maxHz … sampleRate/minHz (so a strong
 * 2nd period cannot win), refined by parabolic interpolation. 0 when there is none.
 */
export function estimatePitch(
  mono: number[],
  sampleRate: number,
  minHz: number,
  maxHz: number,
): number {
  const minLag = Math.max(2, Math.floor(sampleRate / maxHz));
  const maxLag = Math.min(mono.length - 2, Math.ceil(sampleRate / minHz));
  if (maxLag <= minLag) return 0;
  const n = mono.length - maxLag;
  const r = new Float64Array(maxLag + 2);
  for (let lag = minLag - 1; lag <= maxLag + 1; lag += 1) {
    let acc = 0;
    for (let i = 0; i < n; i += 1) acc += mono[i] * mono[i + lag];
    r[lag] = acc;
  }
  let best = -Infinity;
  for (let lag = minLag; lag <= maxLag; lag += 1) best = Math.max(best, r[lag]);
  if (!(best > 0)) return 0;
  for (let lag = minLag; lag <= maxLag; lag += 1) {
    if (r[lag] >= 0.9 * best && r[lag] >= r[lag - 1] && r[lag] >= r[lag + 1]) {
      const a = r[lag - 1];
      const b = r[lag];
      const c = r[lag + 1];
      const denom = a - 2 * b + c;
      const shift = denom === 0 ? 0 : (0.5 * (a - c)) / denom;
      return sampleRate / (lag + shift);
    }
  }
  return 0;
}

// ── Phase FX1 — effect reference measurements ───────────────────────────

/** Peak absolute sample in dBFS. */
export function peakDb(x: ArrayLike<number>): number {
  let p = 0;
  for (let i = 0; i < x.length; i += 1) p = Math.max(p, Math.abs(x[i]));
  return toDb(p);
}

/** Peak of the sample-wise difference a − b in dBFS (over the shorter length). */
export function nullDb(a: ArrayLike<number>, b: ArrayLike<number>): number {
  const n = Math.min(a.length, b.length);
  let p = 0;
  for (let i = 0; i < n; i += 1) p = Math.max(p, Math.abs(a[i] - b[i]));
  return toDb(p);
}

/**
 * Energy of x between f0 and f1 Hz in dB (sum of |X(k)|² over the bins of a
 * Hann-windowed FFT zero-padded to the next power of two, normalised by length).
 */
export function bandEnergyDb(x: ArrayLike<number>, sampleRate: number, f0: number, f1: number): number {
  let n = 1;
  while (n < x.length) n <<= 1;
  const re = new Float64Array(n);
  const im = new Float64Array(n);
  const len = x.length;
  for (let i = 0; i < len; i += 1) {
    const w = len > 1 ? 0.5 - 0.5 * Math.cos((2 * Math.PI * i) / (len - 1)) : 1;
    re[i] = x[i] * w;
  }
  fftInPlace(re, im);
  const k0 = Math.max(0, Math.floor((f0 * n) / sampleRate));
  const k1 = Math.min(n / 2, Math.ceil((f1 * n) / sampleRate));
  let e = 0;
  for (let k = k0; k <= k1; k += 1) e += re[k] * re[k] + im[k] * im[k];
  return 10 * Math.log10(Math.max(e / len, 1e-30));
}

/**
 * RT60 by Schroeder backward integration: T30 (the time the energy decay
 * curve takes from −5 to −35 dB) × 2.
 */
export function schroederRt60(x: ArrayLike<number>, sampleRate: number): number {
  const n = x.length;
  const edc = new Float64Array(n);
  let acc = 0;
  for (let i = n - 1; i >= 0; i -= 1) {
    acc += x[i] * x[i];
    edc[i] = acc;
  }
  const total = edc[0];
  if (!(total > 0)) return 0;
  let i5 = -1;
  let i35 = -1;
  for (let i = 0; i < n; i += 1) {
    const db = 10 * Math.log10(edc[i] / total);
    if (i5 < 0 && db <= -5) i5 = i;
    if (i35 < 0 && db <= -35) {
      i35 = i;
      break;
    }
  }
  if (i5 < 0 || i35 < 0) return Infinity;
  return ((i35 - i5) / sampleRate) * 2;
}

/**
 * Instantaneous frequency by zero crossings: one value per period (upward
 * crossing to upward crossing, linearly interpolated), at the time of the
 * period's end. → { t: seconds[], hz: number[] }.
 */
export function instFreq(x: ArrayLike<number>, sampleRate: number): { t: number[]; hz: number[] } {
  const t: number[] = [];
  const hz: number[] = [];
  let last = -1;
  for (let i = 1; i < x.length; i += 1) {
    if (x[i - 1] < 0 && x[i] >= 0) {
      const frac = x[i - 1] / (x[i - 1] - x[i]);
      const pos = i - 1 + frac;
      if (last >= 0) {
        t.push(pos / sampleRate);
        hz.push(sampleRate / (pos - last));
      }
      last = pos;
    }
  }
  return { t, hz };
}

/** RMS of x between from and to seconds. */
export function rmsBetween(x: ArrayLike<number>, sampleRate: number, from: number, to: number): number {
  const a = Math.max(0, Math.round(from * sampleRate));
  const b = Math.min(x.length, Math.round(to * sampleRate));
  let s = 0;
  for (let i = a; i < b; i += 1) s += x[i] * x[i];
  return b > a ? Math.sqrt(s / (b - a)) : 0;
}

// ── Phase MST1 — loudness (ITU-R BS.1770-4) ─────────────────────────────
// The same algorithm as app/src/repulse/loudness.cljs, ported on purpose: the
// specs measure the exported WAV independently of the app's own meter.

type Biquad = [b0: number, b1: number, b2: number, a1: number, a2: number];

/** The two K-weighting biquads (head shelf, RLB high-pass) for any sample rate. */
export function kWeighting(sampleRate: number): [Biquad, Biquad] {
  const k1 = Math.tan((Math.PI * 1681.974450955533) / sampleRate);
  const q1 = 0.7071752369554196;
  const vh = 10 ** (3.999843853973347 / 20);
  const vb = vh ** 0.4996667741545416;
  const n1 = 1 + k1 / q1 + k1 * k1;
  const k2 = Math.tan((Math.PI * 38.13547087602444) / sampleRate);
  const q2 = 0.5003270373238773;
  const n2 = 1 + k2 / q2 + k2 * k2;
  return [
    [
      (vh + (vb * k1) / q1 + k1 * k1) / n1,
      (2 * (k1 * k1 - vh)) / n1,
      (vh - (vb * k1) / q1 + k1 * k1) / n1,
      (2 * (k1 * k1 - 1)) / n1,
      (1 - k1 / q1 + k1 * k1) / n1,
    ],
    [1, -2, 1, (2 * (k2 * k2 - 1)) / n2, (1 - k2 / q2 + k2 * k2) / n2],
  ];
}

function biquad(x: ArrayLike<number>, [b0, b1, b2, a1, a2]: Biquad): Float64Array {
  const y = new Float64Array(x.length);
  let z1 = 0;
  let z2 = 0;
  for (let i = 0; i < x.length; i += 1) {
    const v = b0 * x[i] + z1;
    z1 = b1 * x[i] - a1 * v + z2;
    z2 = b2 * x[i] - a2 * v;
    y[i] = v;
  }
  return y;
}

/** Integrated loudness in LUFS: 400 ms blocks every 100 ms, −70 LUFS and −10 LU gates. */
export function lufsIntegrated(channels: ArrayLike<number>[], sampleRate: number): number {
  const [s1, s2] = kWeighting(sampleRate);
  const hop = Math.round(0.1 * sampleRate);
  const n = Math.floor(channels[0].length / hop);
  const hops = new Float64Array(n);
  for (const ch of channels) {
    const y = biquad(biquad(ch, s1), s2);
    for (let h = 0; h < n; h += 1) {
      for (let i = h * hop; i < (h + 1) * hop; i += 1) hops[h] += y[i] * y[i];
    }
  }
  const blocks: number[] = [];
  for (let h = 0; h + 4 <= n; h += 1) {
    blocks.push((hops[h] + hops[h + 1] + hops[h + 2] + hops[h + 3]) / (4 * hop));
  }
  const lufs = (z: number) => -0.691 + 10 * Math.log10(z);
  const mean = (zs: number[]) => zs.reduce((a, b) => a + b, 0) / zs.length;
  const abs = blocks.filter((z) => lufs(z) > -70);
  if (abs.length === 0) return -Infinity;
  const gate = lufs(mean(abs)) - 10;
  const rel = abs.filter((z) => lufs(z) > gate);
  return lufs(mean(rel));
}

/** BS.1770-4 Annex 2: 4-phase, 12-tap interpolation filter (phases 2 and 3 mirror 1 and 0). */
const TP_0 = [
  0.001708984375, 0.010986328125, -0.0196533203125, 0.033203125, -0.0594482421875, 0.1373291015625,
  0.97216796875, -0.102294921875, 0.047607421875, -0.026611328125, 0.014892578125, -0.00830078125,
];
const TP_1 = [
  -0.0291748046875, 0.029296875, -0.0517578125, 0.089111328125, -0.16650390625, 0.465087890625,
  0.77978515625, -0.2003173828125, 0.1015625, -0.0582275390625, 0.0330810546875, -0.0189208984375,
];
const TP_PHASES = [TP_0, TP_1, [...TP_1].reverse(), [...TP_0].reverse()];

/**
 * True peak in dBTP: the 4× oversampled peak, never below the sample peak. Like
 * libebur128 the filter stops with the last sample: a loop that is cut off
 * mid-sound is not measured as if silence followed it.
 */
export function truePeakDb(channels: ArrayLike<number>[]): number {
  let p = 0;
  for (const x of channels) {
    for (let i = 0; i < x.length; i += 1) p = Math.max(p, Math.abs(x[i]));
    for (const h of TP_PHASES) {
      for (let i = 0; i < x.length; i += 1) {
        let s = 0;
        for (let k = 0; k < 12; k += 1) if (i - k >= 0) s += h[k] * x[i - k];
        p = Math.max(p, Math.abs(s));
      }
    }
  }
  return p === 0 ? -Infinity : 20 * Math.log10(p);
}
