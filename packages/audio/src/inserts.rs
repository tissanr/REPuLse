use crate::*;

// ── Per-event inserts (Phase TL7a) ─────────────────────────────────────────
//
// Clamps, defaults and formulas mirror app/src/repulse/inserts.cljs, which
// drives the Web Audio node chain of the JS voice path:
//   shape:  k = 2a / (1 − a),  y = (1 + k)·x / (1 + k·|x|)
//   crush:  levels = 2^(bits − 1),  y = round(x·levels) / levels  (bits ≥ 16 → off)
// Inline fields only: no heap allocation, built at trigger time in `activate`.

/// Insert params of one event (trigger_v3 slots 4–11). Filter freq 0.0 = off.
#[derive(Clone, Copy, Debug, PartialEq)]
pub(crate) struct InsertParams {
    pub(crate) lpf: f32,
    pub(crate) resonance: f32,
    pub(crate) hpf: f32,
    pub(crate) hpq: f32,
    pub(crate) bpf: f32,
    pub(crate) bpq: f32,
    pub(crate) shape: f32,
    pub(crate) crush: f32,
}

impl InsertParams {
    pub(crate) const OFF: InsertParams = InsertParams {
        lpf: 0.0,
        resonance: 0.707,
        hpf: 0.0,
        hpq: 0.707,
        bpf: 0.0,
        bpq: 1.0,
        shape: 0.0,
        crush: 16.0,
    };
}

// ── Phase TL7c: envelopes, vowel, coarse, postgain ────────────────────────
// Formulas mirror app/src/repulse/inserts.cljs (env-value, effective-depth,
// vowel-table, djf is folded into lpf/hpf there). Envelopes are linear in
// the log domain: cutoff in octaves, pitch in semitones.

/// Control-rate period (samples) of envelope, vibrato and cutoff updates.
pub(crate) const MOD_PERIOD: u32 = 16;

/// One envelope: depth (octaves or semitones) and A D S R (seconds, S 0–1).
#[derive(Clone, Copy, Debug, PartialEq)]
pub(crate) struct EnvSpec {
    pub(crate) depth: f32,
    pub(crate) attack: f32,
    pub(crate) decay: f32,
    pub(crate) sustain: f32,
    pub(crate) release: f32,
}

impl EnvSpec {
    /// Clamped envelope from five trigger_v3 slots, None when depth is 0.
    pub(crate) fn from_slots(sl: [f32; 5], lim: f32) -> Option<EnvSpec> {
        let depth = finite_or(sl[0], 0.0).clamp(-lim, lim);
        if depth == 0.0 {
            return None;
        }
        Some(EnvSpec {
            depth,
            attack: finite_or(sl[1], 0.001).clamp(0.0, 10.0),
            decay: finite_or(sl[2], 0.2).clamp(0.0, 10.0),
            sustain: finite_or(sl[3], 0.0).clamp(0.0, 1.0),
            release: finite_or(sl[4], 0.1).clamp(0.0, 10.0),
        })
    }

    /// The envelope without release at t ≥ 0.
    pub(crate) fn peak(&self, t: f32) -> f32 {
        if t < self.attack {
            t / self.attack
        } else if t < self.attack + self.decay {
            1.0 + (self.sustain - 1.0) * (t - self.attack) / self.decay
        } else {
            self.sustain
        }
    }

    /// e(t) for gate seconds (≤ 0 = infinite).
    pub(crate) fn value(&self, gate: f32, t: f32) -> f32 {
        let g = if gate > 0.0 { gate } else { f32::INFINITY };
        if t < 0.0 {
            0.0
        } else if t < g {
            self.peak(t)
        } else if t < g + self.release {
            self.peak(g) * (1.0 - (t - g) / self.release)
        } else {
            0.0
        }
    }
}

/// TL7c params of one event (trigger_v3 slots 15–40).
#[derive(Clone, Copy, Debug, PartialEq)]
pub(crate) struct Tl7cParams {
    pub(crate) gate: f32,
    pub(crate) lp_env: Option<EnvSpec>,
    pub(crate) hp_env: Option<EnvSpec>,
    pub(crate) bp_env: Option<EnvSpec>,
    pub(crate) penv: Option<EnvSpec>,
    pub(crate) vib: f32,
    pub(crate) vib_mod: f32,
    pub(crate) vowel: usize, // 0 off, 1–5 = a e i o u
    pub(crate) coarse: u32,  // 1 = off
    pub(crate) postgain: f32,
    /// SYN6 C3: cutoff LFO of the low-pass (slots 41–43): rate in Hz, start
    /// phase 0–1, depth in octaves (0 = off).
    pub(crate) lp_rate: f32,
    pub(crate) lp_phase: f32,
    pub(crate) lp_depth: f32,
}

impl Tl7cParams {
    pub(crate) const OFF: Tl7cParams = Tl7cParams {
        gate: 0.0,
        lp_env: None,
        hp_env: None,
        bp_env: None,
        penv: None,
        vib: 0.0,
        vib_mod: 0.5,
        vowel: 0,
        coarse: 1,
        postgain: 1.0,
        lp_rate: 0.0,
        lp_phase: 0.0,
        lp_depth: 0.0,
    };

    pub(crate) fn from_slots(slot: impl Fn(usize, f32) -> f32) -> Tl7cParams {
        let env = |i: usize, lim: f32| {
            EnvSpec::from_slots(
                [
                    slot(i, 0.0),
                    slot(i + 1, 0.001),
                    slot(i + 2, 0.2),
                    slot(i + 3, 0.0),
                    slot(i + 4, 0.1),
                ],
                lim,
            )
        };
        Tl7cParams {
            gate: finite_or(slot(15, 0.0), 0.0).max(0.0),
            lp_env: env(16, 10.0),
            hp_env: env(21, 10.0),
            bp_env: env(26, 10.0),
            penv: env(31, 48.0),
            vib: finite_or(slot(36, 0.0), 0.0).clamp(0.0, 40.0),
            vib_mod: finite_or(slot(37, 0.5), 0.5).clamp(0.0, 12.0),
            vowel: finite_or(slot(38, 0.0), 0.0).round().clamp(0.0, 5.0) as usize,
            coarse: finite_or(slot(39, 1.0), 1.0).round().clamp(1.0, 64.0) as u32,
            postgain: finite_or(slot(40, 1.0), 1.0).clamp(0.0, 4.0),
            lp_rate: finite_or(slot(41, 0.0), 0.0).clamp(0.0, 1000.0),
            lp_phase: frac(finite_or(slot(42, 0.0), 0.0) as f64) as f32,
            lp_depth: finite_or(slot(43, 0.0), 0.0).clamp(0.0, 4.0),
        }
    }
}

/// Formants per vowel a e i o u: (freqs Hz, gains dB, bandwidths Hz).
/// Mirrors `vowel-table` in inserts.cljs (Csound bass formants; `i` from the
/// tenor table).
pub(crate) const VOWELS: [([f32; 5], [f32; 5], [f32; 5]); 5] = [
    (
        [600.0, 1040.0, 2250.0, 2450.0, 2750.0],
        [0.0, -7.0, -9.0, -9.0, -20.0],
        [60.0, 70.0, 110.0, 120.0, 130.0],
    ),
    (
        [400.0, 1620.0, 2400.0, 2800.0, 3100.0],
        [0.0, -12.0, -9.0, -12.0, -18.0],
        [40.0, 80.0, 100.0, 120.0, 120.0],
    ),
    // i: Csound tenor formants (the bass table's F2 at −30 dB sounds like "u").
    (
        [290.0, 1870.0, 2800.0, 3250.0, 3540.0],
        [0.0, -15.0, -18.0, -20.0, -30.0],
        [40.0, 90.0, 100.0, 120.0, 120.0],
    ),
    (
        [400.0, 750.0, 2400.0, 2600.0, 2900.0],
        [0.0, -11.0, -21.0, -20.0, -40.0],
        [40.0, 80.0, 100.0, 120.0, 120.0],
    ),
    (
        [350.0, 600.0, 2400.0, 2675.0, 2950.0],
        [0.0, -20.0, -32.0, -28.0, -36.0],
        [40.0, 80.0, 100.0, 120.0, 120.0],
    ),
];

/// Make-up gain after the formant bank (both paths).
pub(crate) const VOWEL_MAKEUP: f32 = 2.0;

#[derive(Clone, Copy)]
pub(crate) struct VowelBank {
    pub(crate) bands: [Biquad; 5],
    pub(crate) gains: [f32; 5],
}

impl VowelBank {
    pub(crate) fn new(index: usize, sr: f32) -> Option<VowelBank> {
        if index == 0 || index > 5 {
            return None;
        }
        let (freqs, dbs, bws) = VOWELS[index - 1];
        let nyq = sr * 0.49;
        let band = |i: usize| {
            let f = freqs[i].min(nyq);
            Biquad::bandpass(f, f / bws[i], sr)
        };
        Some(VowelBank {
            bands: [band(0), band(1), band(2), band(3), band(4)],
            gains: dbs.map(|d| 10.0_f32.powf(d / 20.0)),
        })
    }

    #[inline]
    pub(crate) fn tick(&mut self, x: f32) -> f32 {
        let mut y = 0.0;
        for i in 0..5 {
            y += self.gains[i] * self.bands[i].tick(x);
        }
        y * VOWEL_MAKEUP
    }
}

#[derive(Clone, Copy, Debug, PartialEq)]
pub(crate) enum FilterKind {
    Low,
    High,
    Band,
}

impl FilterKind {
    pub(crate) fn make(self, freq: f32, q: f32, sr: f32) -> Biquad {
        match self {
            FilterKind::Low => Biquad::lowpass(freq, q, sr),
            FilterKind::High => Biquad::highpass(freq, q, sr),
            FilterKind::Band => Biquad::bandpass(freq, q, sr),
        }
    }
}

/// A filter envelope bound to its stage: base cutoff, Q and effective depth.
#[derive(Clone, Copy)]
pub(crate) struct FilterEnv {
    pub(crate) env: EnvSpec,
    pub(crate) kind: FilterKind,
    pub(crate) base: f32,
    pub(crate) q: f32,
    pub(crate) depth: f32, // effective depth in octaves (peak clamped to 20 Hz … min(20 kHz, 0.49·sr))
}

#[derive(Clone)]
pub(crate) struct Inserts {
    pub(crate) lpf: Option<Biquad>,
    pub(crate) hpf: Option<Biquad>,
    pub(crate) bpf: Option<Biquad>,
    /// TL7c: envelopes of lpf, hpf, bpf (index 0–2).
    pub(crate) envs: [Option<FilterEnv>; 3],
    /// SYN6 C3: low-pass (base, q) and its cutoff LFO (rate Hz, phase, octaves).
    pub(crate) lp_base: Option<(f32, f32)>,
    pub(crate) lp_lfo: Option<(f32, f32, f32)>,
    pub(crate) vowel: Option<VowelBank>,
    pub(crate) coarse_n: u32, // 1 = bypass
    pub(crate) coarse_count: u32,
    pub(crate) coarse_hold: f32,
    pub(crate) crush_levels: f32, // 0.0 = bypass
    pub(crate) shape_k: f32,      // 0.0 = bypass
    pub(crate) postgain: f32,     // 1.0 = bypass
}

pub(crate) fn finite_or(x: f32, d: f32) -> f32 {
    if x.is_finite() {
        x
    } else {
        d
    }
}

impl Inserts {
    pub(crate) fn new(p: &InsertParams, t: &Tl7cParams, sr: f32) -> Self {
        // Cutoffs are also kept below Nyquist so a low sample rate stays stable.
        let nyq = sr * 0.49;
        // (freq, q) of a stage that is on, else None.
        let stage = |freq: f32, q: f32, dq: f32| {
            let freq = finite_or(freq, 0.0);
            if freq > 0.0 {
                Some((
                    freq.clamp(20.0, 20_000.0).min(nyq),
                    finite_or(q, dq).clamp(0.1, 30.0),
                ))
            } else {
                None
            }
        };
        let lp = stage(p.lpf, p.resonance, 0.707);
        let hp = stage(p.hpf, p.hpq, 0.707);
        let bp = stage(p.bpf, p.bpq, 1.0);
        let fenv = |st: Option<(f32, f32)>, env: Option<EnvSpec>, kind: FilterKind| match (st, env)
        {
            (Some((base, q)), Some(env)) => {
                let peak = (base * 2.0_f32.powf(env.depth)).clamp(20.0, 20_000.0_f32.min(nyq));
                Some(FilterEnv {
                    env,
                    kind,
                    base,
                    q,
                    depth: (peak / base).log2(),
                })
            }
            _ => None,
        };
        let bits = finite_or(p.crush, 16.0).clamp(1.0, 16.0);
        let a = finite_or(p.shape, 0.0).clamp(0.0, 0.99);
        Inserts {
            lpf: lp.map(|(f, q)| Biquad::lowpass(f, q, sr)),
            hpf: hp.map(|(f, q)| Biquad::highpass(f, q, sr)),
            bpf: bp.map(|(f, q)| Biquad::bandpass(f, q, sr)),
            envs: [
                fenv(lp, t.lp_env, FilterKind::Low),
                fenv(hp, t.hp_env, FilterKind::High),
                fenv(bp, t.bp_env, FilterKind::Band),
            ],
            lp_base: lp,
            lp_lfo: if lp.is_some() && t.lp_depth > 0.0 {
                Some((t.lp_rate, t.lp_phase, t.lp_depth))
            } else {
                None
            },
            vowel: VowelBank::new(t.vowel, sr),
            coarse_n: t.coarse.max(1),
            coarse_count: 0,
            coarse_hold: 0.0,
            crush_levels: if bits < 16.0 {
                2.0_f32.powf(bits - 1.0)
            } else {
                0.0
            },
            shape_k: if a > 0.0 { 2.0 * a / (1.0 - a) } else { 0.0 },
            postgain: t.postgain,
        }
    }

    /// True when a cutoff moves (TL7c envelope or SYN6 cutoff LFO).
    pub(crate) fn has_envelope(&self) -> bool {
        self.envs.iter().any(|e| e.is_some()) || self.lp_lfo.is_some()
    }

    /// Recompute the coefficients of the enveloped stages for t seconds after
    /// onset (control rate; filter state is kept).
    pub(crate) fn modulate(&mut self, t: f32, gate: f32, sr: f32) {
        let nyq = sr * 0.49;
        for i in 0..3 {
            let env = self.envs[i].map(|fe| fe.depth * fe.env.value(gate, t));
            // SYN6 C3: the low-pass LFO adds its octaves to the envelope's.
            let lfo = if i == 0 {
                self.lp_lfo.map(|(rate, ph, depth)| {
                    depth * (std::f32::consts::TAU * (ph + rate * t)).sin()
                })
            } else {
                None
            };
            if env.is_none() && lfo.is_none() {
                continue;
            }
            let (base, q, kind) = match (self.envs[i], self.lp_base) {
                (Some(fe), _) => (fe.base, fe.q, fe.kind),
                (None, Some((b, q))) => (b, q, FilterKind::Low),
                _ => continue,
            };
            let f = (base * 2.0_f32.powf(env.unwrap_or(0.0) + lfo.unwrap_or(0.0)))
                .clamp(20.0, 20_000.0_f32.min(nyq));
            let target = match i {
                0 => self.lpf.as_mut(),
                1 => self.hpf.as_mut(),
                _ => self.bpf.as_mut(),
            };
            if let Some(bq) = target {
                bq.set_coeffs(&kind.make(f, q, sr));
            }
        }
    }

    /// lpf → hpf → bpf → vowel → coarse → crush → shape → postgain.
    /// All stages off returns `x` unchanged.
    #[inline]
    pub(crate) fn tick(&mut self, x: f32) -> f32 {
        let mut y = x;
        if let Some(f) = self.lpf.as_mut() {
            y = f.tick(y);
        }
        if let Some(f) = self.hpf.as_mut() {
            y = f.tick(y);
        }
        if let Some(f) = self.bpf.as_mut() {
            y = f.tick(y);
        }
        if let Some(v) = self.vowel.as_mut() {
            y = v.tick(y);
        }
        if self.coarse_n > 1 {
            if self.coarse_count == 0 {
                self.coarse_hold = y;
            }
            self.coarse_count = (self.coarse_count + 1) % self.coarse_n;
            y = self.coarse_hold;
        }
        if self.crush_levels > 0.0 {
            // floor(x + 0.5) = JS Math.round, as in the WaveShaper curve.
            let l = self.crush_levels;
            y = (y.clamp(-1.0, 1.0) * l + 0.5).floor() / l;
        }
        if self.shape_k > 0.0 {
            let k = self.shape_k;
            let c = y.clamp(-1.0, 1.0);
            y = (1.0 + k) * c / (1.0 + k * c.abs());
        }
        if self.postgain != 1.0 {
            y *= self.postgain;
        }
        y
    }
}

/// Per-voice modulation state (TL7c): pitch envelope, vibrato, and the
/// control-rate clock that also drives the filter envelopes.
#[derive(Clone, Copy)]
pub(crate) struct Mods {
    pub(crate) age: u32, // samples since activation
    pub(crate) gate: f32,
    pub(crate) penv: Option<EnvSpec>,
    pub(crate) vib: f32,
    pub(crate) vib_mod: f32,
    pub(crate) filter_env: bool,
    pub(crate) pitch: f64, // frequency multiplier, 1.0 = none
}

impl Mods {
    pub(crate) fn new(t: &Tl7cParams, filter_env: bool) -> Mods {
        Mods {
            age: 0,
            gate: t.gate,
            penv: t.penv,
            vib: t.vib,
            vib_mod: if t.vib > 0.0 { t.vib_mod } else { 0.0 },
            filter_env,
            pitch: 1.0,
        }
    }

    pub(crate) fn active(&self) -> bool {
        self.filter_env || self.penv.is_some() || self.vib > 0.0
    }

    /// Semitones of pitch modulation t seconds after onset.
    pub(crate) fn semitones(&self, t: f32) -> f32 {
        let env = self.penv.map_or(0.0, |e| e.depth * e.value(self.gate, t));
        let vib = if self.vib > 0.0 {
            self.vib_mod * (std::f32::consts::TAU * self.vib * t).sin()
        } else {
            0.0
        };
        env + vib
    }
}
