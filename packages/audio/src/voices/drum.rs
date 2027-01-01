use crate::*;

// ── Synthesized drum kit (Phase SYN6, part B) ──────────────────────────────
// Eighteen voices on four models. Frequencies are chosen for this kit, not
// taken from a particular drum machine. All state inline; filters are built
// in `drum_voice` (trigger time), never in `tick`.

/// The kit's voice names. Mirrors `drum-voices` in app/src/repulse/voices.cljs
/// (drift-guarded by app/src/repulse/voices_test.cljs).
#[cfg_attr(not(test), allow(dead_code))]
pub(crate) const DRUM_VOICES: [&str; 18] = [
    "bd", "sd", "hh", "oh", "cp", "rim", "lt", "mt", "ht", "cb", "cr", "rd", "sh", "tb", "cl",
    "cg", "zap", "click",
];

/// Six-oscillator metal set (Hz).
pub(crate) const M6: [f64; 6] = [330.0, 443.0, 509.0, 633.0, 746.0, 912.0];

#[derive(Clone, Copy, PartialEq, Debug)]
pub(crate) enum DrumModel {
    Membrane,
    Snare,
    Metal,
    NoiseBurst,
}

pub(crate) struct DrumVoice {
    pub(crate) model: DrumModel,
    pub(crate) n_osc: usize,
    pub(crate) phase: [f64; 6],
    pub(crate) freq: [f64; 6],
    /// Pitch sweep: f = freq · (1 + excess), excess decays by excess_mul.
    pub(crate) excess: f64,
    pub(crate) excess_mul: f64,
    pub(crate) noise_state: u32,
    pub(crate) body_gain: f32,
    pub(crate) body_decay: f32,
    pub(crate) noise_gain: f32,
    pub(crate) noise_decay: f32,
    pub(crate) click_gain: f32,
    pub(crate) click_decay: f32,
    pub(crate) body_mix: f32,
    pub(crate) noise_mix: f32,
    pub(crate) f1: Option<Biquad>,
    pub(crate) f2: Option<Biquad>,
    pub(crate) f3: Option<Biquad>,
    /// Clap: restarts still pending, samples between restarts, counter.
    pub(crate) burst_left: u8,
    pub(crate) burst_len: u32,
    pub(crate) burst_pos: u32,
    pub(crate) last_decay: f32,
    pub(crate) peak: f32,
    pub(crate) attack_inc: f32,
    pub(crate) in_attack: bool,
    /// 0 = none, 1 = hat group (hh, oh).
    pub(crate) choke: u8,
}

#[inline]
pub(crate) fn lerp(lo: f32, hi: f32, t: f32) -> f32 {
    lo + (hi - lo) * t
}

/// Build a kit voice. tone 0–1 (None = the voice's default), tune in
/// semitones, decay in seconds to −100 dB (None = the preset's). None for an
/// unknown name.
pub(crate) fn drum_voice(
    name: &str,
    tone: Option<f32>,
    tune: f32,
    decay: Option<f32>,
    amp: f32,
    seed: u32,
    sr: f32,
) -> Option<DrumVoice> {
    let mul = 2.0_f64.powf(tune.clamp(-48.0, 48.0) as f64 / 12.0);
    let nyq = sr * 0.49;
    let fq = |f: f32| f.clamp(20.0, nyq);
    let tone_or = |d: f32| tone.map(|t| t.clamp(0.0, 1.0)).unwrap_or(d);
    let mut v = DrumVoice {
        model: DrumModel::Membrane,
        n_osc: 0,
        phase: [0.0; 6],
        freq: [0.0; 6],
        excess: 0.0,
        excess_mul: 1.0,
        noise_state: seed,
        body_gain: 0.0,
        body_decay: 1.0,
        noise_gain: 0.0,
        noise_decay: 1.0,
        click_gain: 0.0,
        click_decay: 1.0,
        body_mix: 1.0,
        noise_mix: 0.0,
        f1: None,
        f2: None,
        f3: None,
        burst_left: 0,
        burst_len: 1,
        burst_pos: 0,
        last_decay: 1.0,
        peak: 0.0,
        attack_inc: 0.0,
        in_attack: false,
        choke: 0,
    };
    match name {
        // Membrane: (f_end, ratio, τ ms, decay, click, level)
        "bd" | "lt" | "mt" | "ht" | "cg" | "cl" | "zap" => {
            let (mut f_end, mut ratio, mut tau, dec, mut click, level) = match name {
                "bd" => (48.0, 4.0, 18.0, 0.5, 0.25, 1.0),
                "lt" => (82.0, 1.6, 30.0, 0.55, 0.10, 0.8),
                "mt" => (123.0, 1.6, 25.0, 0.45, 0.10, 0.8),
                "ht" => (185.0, 1.6, 20.0, 0.35, 0.10, 0.8),
                "cg" => (220.0, 1.25, 12.0, 0.30, 0.15, 0.7),
                "cl" => (2500.0, 1.0, 10.0, 0.06, 0.0, 0.6),
                _ => (60.0, 40.0, 25.0, 0.25, 0.0, 0.7), // zap
            };
            match name {
                "bd" => {
                    let t = tone_or(0.5);
                    ratio = lerp(2.5, 5.5, t);
                    click = lerp(0.0, 0.5, t);
                }
                "lt" | "mt" | "ht" => ratio = lerp(1.2, 2.0, tone_or(0.5)),
                "cg" => click = lerp(0.0, 0.3, tone_or(0.5)),
                "cl" => f_end = lerp(1800.0, 3200.0, tone_or(0.5)),
                _ => tau = lerp(10.0, 60.0, tone_or(0.3)),
            }
            let d = decay.unwrap_or(dec).clamp(0.005, 10.0);
            v.model = DrumModel::Membrane;
            v.n_osc = 1;
            v.freq[0] = f_end as f64 * mul;
            v.excess = (ratio - 1.0) as f64;
            v.excess_mul = (-1.0 / (tau as f64 * 0.001 * sr as f64)).exp();
            v.body_gain = level * amp;
            v.body_decay = decay_rate(d, sr);
            v.click_gain = click * level * amp;
            v.click_decay = decay_rate(0.004 * d / dec, sr);
        }
        // Snare: two swept sines + high-passed noise.
        "sd" | "rim" => {
            let (fa, fb, body_d, hp, noise_d, level, t0) = if name == "sd" {
                (180.0, 330.0, 0.12, 1200.0, 0.22, 0.9, 0.5)
            } else {
                (480.0, 1150.0, 0.03, 3000.0, 0.015, 0.7, 0.3)
            };
            let t = tone_or(t0);
            let d = decay.unwrap_or(noise_d).clamp(0.005, 10.0);
            v.model = DrumModel::Snare;
            v.n_osc = 2;
            v.freq[0] = fa * mul;
            v.freq[1] = fb * mul;
            v.excess = 0.3;
            v.excess_mul = (-1.0 / (0.010 * sr as f64)).exp();
            v.body_gain = level * amp;
            v.body_decay = decay_rate(body_d * d / noise_d, sr);
            v.noise_gain = level * amp;
            v.noise_decay = decay_rate(d, sr);
            v.body_mix = 1.0 - 0.8 * t;
            v.noise_mix = 0.3 + 0.7 * t;
            v.f1 = Some(Biquad::highpass(fq(hp), 0.7, sr));
        }
        // Metal: band-limited squares (+ noise) → band-pass → 2× high-pass.
        "hh" | "oh" | "cr" | "rd" | "cb" | "tb" => {
            let t = tone;
            let (oscs, bp, mut bq, mut hp, dec, mut nmix, level): (
                &[f64],
                f32,
                f32,
                f32,
                f32,
                f32,
                f32,
            ) = match name {
                "hh" => (&M6, 9000.0, 1.0, 7000.0, 0.05, 0.0, 0.6),
                "oh" => (&M6, 9000.0, 1.0, 7000.0, 0.6, 0.0, 0.5),
                "cr" => (&M6, 6000.0, 0.6, 3500.0, 1.8, 0.3, 0.5),
                "rd" => (&M6, 7500.0, 2.0, 4500.0, 1.4, 0.1, 0.4),
                "cb" => (&[555.0, 835.0], 700.0, 3.0, 0.0, 0.35, 0.0, 0.6),
                _ => (&M6, 8500.0, 1.5, 6000.0, 0.18, 0.5, 0.5), // tb
            };
            let mut bp = bp;
            match name {
                // tone moves the high-pass and, by the squared ratio, the band-pass
                // (the high-pass alone barely changes a 9 kHz band).
                "hh" | "oh" => {
                    let k = t.unwrap_or(0.5).clamp(0.0, 1.0);
                    hp = lerp(5000.0, 9000.0, k);
                    bp *= (hp / 7000.0).powi(2);
                }
                "cr" => hp = lerp(2500.0, 5000.0, t.unwrap_or(0.4).clamp(0.0, 1.0)),
                "rd" => bq = lerp(1.0, 3.0, t.unwrap_or(0.5).clamp(0.0, 1.0)),
                "cb" => bp = lerp(500.0, 1000.0, t.unwrap_or(0.4).clamp(0.0, 1.0)),
                _ => nmix = lerp(0.2, 0.8, t.unwrap_or(0.5).clamp(0.0, 1.0)),
            }
            let rmul = if name == "rd" { 1.23 } else { 1.0 };
            v.model = DrumModel::Metal;
            v.n_osc = oscs.len();
            // Start phases from the hit's seed: like the free-running
            // oscillators of an analog drum machine, each hit starts at other
            // phases, so repeated hats (which have little or no noise) differ.
            let mut ph_state = seed ^ 0x9E37_79B9;
            for (i, f) in oscs.iter().enumerate() {
                v.freq[i] = f * rmul * mul;
                v.phase[i] =
                    frac(i as f64 * 0.618_034 + 0.5 * (lcg_next(&mut ph_state) as f64 + 1.0));
            }
            v.noise_mix = nmix;
            v.f1 = Some(Biquad::bandpass(fq(bp), bq, sr));
            if hp > 0.0 {
                v.f2 = Some(Biquad::highpass(fq(hp), 0.707, sr));
                v.f3 = Some(Biquad::highpass(fq(hp), 0.707, sr));
            }
            let d = decay.unwrap_or(dec).clamp(0.005, 10.0);
            // Make-up only where the high-passes thin the squares out.
            v.peak = level * amp * if hp > 0.0 { METAL_MAKEUP } else { 1.0 };
            v.body_decay = decay_rate(d, sr);
            if name == "tb" {
                v.in_attack = true;
                v.attack_inc = v.peak / (0.004 * sr).max(1.0);
            } else {
                v.body_gain = v.peak;
            }
            if name == "hh" || name == "oh" {
                v.choke = 1;
            }
        }
        // NoiseBurst: filtered noise through an envelope.
        "cp" | "sh" | "click" => {
            v.model = DrumModel::NoiseBurst;
            match name {
                "cp" => {
                    let d = decay.unwrap_or(0.18).clamp(0.005, 10.0);
                    v.f1 = Some(Biquad::bandpass(
                        fq(lerp(700.0, 1500.0, tone_or(0.5))),
                        1.4,
                        sr,
                    ));
                    v.peak = 0.9 * amp;
                    v.body_gain = v.peak;
                    v.body_decay = decay_rate(0.03, sr);
                    v.burst_left = 3;
                    v.burst_len = (0.011 * sr).round().max(1.0) as u32;
                    v.last_decay = decay_rate(d, sr);
                }
                "sh" => {
                    let d = decay.unwrap_or(0.08).clamp(0.005, 10.0);
                    v.f1 = Some(Biquad::highpass(
                        fq(lerp(4000.0, 8000.0, tone_or(0.5))),
                        0.7,
                        sr,
                    ));
                    v.peak = 0.5 * amp;
                    v.in_attack = true;
                    v.attack_inc = v.peak / (0.012 * sr).max(1.0);
                    v.body_decay = decay_rate(d, sr);
                }
                _ => {
                    let d = decay.unwrap_or(0.008).clamp(0.002, 10.0);
                    v.f1 = Some(Biquad::bandpass(
                        fq(lerp(1000.0, 5000.0, tone_or(0.5))),
                        2.0,
                        sr,
                    ));
                    v.peak = 0.8 * amp;
                    v.body_gain = v.peak;
                    v.body_decay = decay_rate(d, sr);
                }
            }
        }
        _ => return None,
    }
    Some(v)
}

/// Noise seed of one kit hit: FNV-1a of the drum name mixed with the onset
/// time (splitmix64 finaliser over its bits). Depends only on the event
/// itself, never on other voices (see the comment in `activate`).
pub(crate) fn drum_noise_seed(name: &str, time: f64) -> u32 {
    let mut h = name.bytes().fold(0xcbf2_9ce4_8422_2325u64, |h, b| {
        (h ^ b as u64).wrapping_mul(0x0000_0100_0000_01b3)
    });
    h ^= time.to_bits();
    h = (h ^ (h >> 30)).wrapping_mul(0xbf58_476d_1ce4_e5b9);
    h = (h ^ (h >> 27)).wrapping_mul(0x94d0_49bb_1331_11eb);
    h ^= h >> 31;
    (h ^ (h >> 32)) as u32
}

/// Gain after the metal filter chain: the band-pass and the two high-passes
/// keep only the upper harmonics of the squares.
pub(crate) const METAL_MAKEUP: f32 = 4.0;

impl DrumVoice {
    pub(crate) fn tick(&mut self, sr: f32) -> f32 {
        use std::f64::consts::TAU;
        let srd = sr as f64;
        match self.model {
            DrumModel::Membrane => {
                let f = self.freq[0] * (1.0 + self.excess);
                self.excess *= self.excess_mul;
                let s = (self.phase[0] * TAU).sin() as f32;
                self.phase[0] = frac(self.phase[0] + f / srd);
                let mut out = s * self.body_gain;
                self.body_gain = flush_denormal(self.body_gain * self.body_decay);
                if self.click_gain > 1e-6 {
                    out += lcg_next(&mut self.noise_state) * self.click_gain;
                    self.click_gain = flush_denormal(self.click_gain * self.click_decay);
                }
                out
            }
            DrumModel::Snare => {
                let k = 1.0 + self.excess;
                self.excess *= self.excess_mul;
                let mut body = 0.0f64;
                for i in 0..2 {
                    body += (self.phase[i] * TAU).sin();
                    self.phase[i] = frac(self.phase[i] + self.freq[i] * k / srd);
                }
                let body = 0.5 * body as f32 * self.body_gain;
                self.body_gain = flush_denormal(self.body_gain * self.body_decay);
                let w = lcg_next(&mut self.noise_state);
                let noise = match self.f1.as_mut() {
                    Some(f) => f.tick(w),
                    None => w,
                } * self.noise_gain;
                self.noise_gain = flush_denormal(self.noise_gain * self.noise_decay);
                body * self.body_mix + noise * self.noise_mix
            }
            DrumModel::Metal => {
                let mut x = 0.0f64;
                for i in 0..self.n_osc {
                    let dt = self.freq[i] / srd;
                    x += pulse_wave(self.phase[i], dt, 0.5);
                    self.phase[i] = frac(self.phase[i] + dt);
                }
                let mut y = (x / self.n_osc as f64) as f32;
                if self.noise_mix > 0.0 {
                    y += self.noise_mix * lcg_next(&mut self.noise_state);
                }
                for f in [&mut self.f1, &mut self.f2, &mut self.f3]
                    .into_iter()
                    .flatten()
                {
                    y = f.tick(y);
                }
                self.envelope();
                y * self.body_gain
            }
            DrumModel::NoiseBurst => {
                let w = lcg_next(&mut self.noise_state);
                let y = match self.f1.as_mut() {
                    Some(f) => f.tick(w),
                    None => w,
                };
                if self.burst_left > 0 {
                    self.burst_pos += 1;
                    if self.burst_pos >= self.burst_len {
                        self.burst_pos = 0;
                        self.burst_left -= 1;
                        self.body_gain = self.peak;
                        if self.burst_left == 0 {
                            self.body_decay = self.last_decay;
                        }
                    }
                }
                self.envelope();
                y * self.body_gain
            }
        }
    }

    /// Linear attack to peak, then exponential decay.
    #[inline]
    pub(crate) fn envelope(&mut self) {
        if self.in_attack {
            self.body_gain += self.attack_inc;
            if self.body_gain >= self.peak {
                self.body_gain = self.peak;
                self.in_attack = false;
            }
        } else {
            self.body_gain = flush_denormal(self.body_gain * self.body_decay);
        }
    }

    /// Hat choke: fade to −100 dB within 15 ms.
    pub(crate) fn choke(&mut self, sr: f32) {
        let d = decay_rate(0.015, sr);
        self.in_attack = false;
        self.body_decay = d;
        self.noise_decay = d;
        self.click_decay = d;
        self.burst_left = 0;
    }

    pub(crate) fn is_silent(&self) -> bool {
        !self.in_attack
            && self.burst_left == 0
            && self.body_gain < 1e-5
            && self.noise_gain < 1e-5
            && self.click_gain < 1e-5
    }
}
