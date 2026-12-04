mod drum;
mod fm;
mod ks;
mod noise;
mod osc;

pub(crate) use drum::*;
pub(crate) use fm::*;
pub(crate) use ks::*;
pub(crate) use noise::*;
pub(crate) use osc::*;

use crate::*;

// ── Active voices ──────────────────────────────────────────────────────────

/// QA2: cycle-unit phase accumulators are wrapped back to [0, 1) once they
/// reach this many cycles. Unwrapped, a held note's phase grows without bound
/// and loses precision (after an hour at 440 Hz the f64 ulp is ~2e-10
/// cycles; after days it becomes audible). Wrapping at 1024 instead of 1
/// keeps that bound (ulp ≤ 2.3e-13) while every note shorter than 1024
/// cycles renders bit-identically to the pre-QA2 engine, which the stored
/// legacy hashes (`syn6_tests::a9_old_strings`, 8192 samples of a 440 Hz
/// tone) require. The subtraction of an integer is exact.
pub(crate) const PHASE_WRAP: f64 = 1024.0;

/// Wrap a cycle-unit phase accumulator (increments are ≥ 0 after
/// trigger-time sanitising).
#[inline]
pub(crate) fn wrap_cycle(p: &mut f64) {
    if *p >= PHASE_WRAP {
        *p -= p.floor();
    }
}

pub(crate) enum Voice {
    Kick {
        phase: f64,
        freq: f64,
        freq_decay: f64,
        freq_floor: f64,
        gain: f32,
        gain_decay: f32,
    },
    Snare {
        noise_state: u32,
        bpf: Biquad,
        gain: f32,
        gain_decay: f32,
        // Sine crack component
        phase: f64,
        tone_gain: f32,
        tone_gain_decay: f32,
    },
    Hihat {
        noise_state: u32,
        hpf: Biquad,
        gain: f32,
        gain_decay: f32,
    },
    Tone {
        phase: f64,
        freq: f64,
        amp: f32,
        gain: f32,
        gain_decay: f32,
        attack_inc: f32,
        in_attack: bool,
    },
    /// SYN6: band-limited saw / pulse / triangle / sine with unison (stereo).
    Osc(OscVoice),
    /// SYN6: white, pink, brown, dust and LFSR noise.
    Noise(NoiseVoice),
    /// SYN6: the synthesized drum kit ("drum:<name>").
    Drum(DrumVoice),
    FM {
        carrier_phase: f64,
        mod_phase: f64,
        carrier_freq: f64,
        mod_freq: f64,
        index: f32,
        peak_gain: f32,
        gain: f32,
        attack_time: f32,
        decay_time: f32,
        sustain: f32,
        release_time: f32,
        env_phase: f32,
        body_filters: Vec<Biquad>,
        noise_amp: f32,
        noise_state: u32,
        noise_hpf: Biquad,
    },
    KarplusStrong {
        buf: Vec<f32>,
        buf_len: usize,
        write_pos: usize,
        lp_prev: f32,
        feedback: f32,
        brightness: f32,
        gain: f32,
        vib_phase: f32,
        vib_depth: f32,
        vib_rate: f32,
        body_filters: Vec<Biquad>,
    },
}

impl Voice {
    /// One sample. `pitch` multiplies the oscillator frequency of the tonal
    /// voices (Tone, Saw, Square, FM) — TL7c pitch envelope and vibrato; every
    /// other voice ignores it. 1.0 = unmodulated (bit-identical to before).
    pub(crate) fn tick(&mut self, sr: f32, pitch: f64) -> f32 {
        use std::f64::consts::TAU;
        match self {
            Voice::Kick {
                phase,
                freq,
                freq_decay,
                freq_floor,
                gain,
                gain_decay,
            } => {
                *freq = (*freq * *freq_decay).max(*freq_floor);
                let s = (*phase * TAU).sin() as f32;
                *phase += *freq / sr as f64;
                wrap_cycle(phase);
                let out = s * *gain;
                *gain = flush_denormal(*gain * *gain_decay);
                out
            }
            Voice::Snare {
                noise_state,
                bpf,
                gain,
                gain_decay,
                phase,
                tone_gain,
                tone_gain_decay,
            } => {
                let body = bpf.tick(lcg_next(noise_state)) * *gain;
                *gain = flush_denormal(*gain * *gain_decay);
                let crack = (*phase * TAU).sin() as f32 * *tone_gain * 0.35;
                *phase += 180.0 / sr as f64;
                wrap_cycle(phase);
                *tone_gain = flush_denormal(*tone_gain * *tone_gain_decay);
                body + crack
            }
            Voice::Hihat {
                noise_state,
                hpf,
                gain,
                gain_decay,
            } => {
                let out = hpf.tick(lcg_next(noise_state)) * *gain;
                *gain = flush_denormal(*gain * *gain_decay);
                out
            }
            Voice::Tone {
                phase,
                freq,
                amp,
                gain,
                gain_decay,
                attack_inc,
                in_attack,
            } => {
                if *in_attack {
                    *gain += *attack_inc;
                    if *gain >= *amp {
                        *gain = *amp;
                        *in_attack = false;
                    }
                } else {
                    *gain = flush_denormal(*gain * *gain_decay);
                }
                let s = (*phase * TAU).sin() as f32;
                *phase += *freq * pitch / sr as f64;
                wrap_cycle(phase);
                s * *gain
            }
            // Stereo voices are ticked through tick2; a mono read sums the buses.
            Voice::Osc(o) => {
                let (a, b) = o.tick2(sr, pitch);
                0.5 * (a + b)
            }
            Voice::Noise(n) => n.tick(),
            Voice::Drum(d) => d.tick(sr),
            Voice::FM {
                carrier_phase,
                mod_phase,
                carrier_freq,
                mod_freq,
                index,
                peak_gain,
                gain,
                attack_time,
                decay_time,
                sustain,
                release_time,
                env_phase,
                body_filters,
                noise_amp,
                noise_state,
                noise_hpf,
            } => {
                let dt = 1.0 / sr;
                let ep = *env_phase;
                *gain = if ep < *attack_time {
                    if *attack_time < 1e-6 {
                        *peak_gain
                    } else {
                        *peak_gain * (ep / *attack_time)
                    }
                } else if ep < *attack_time + *decay_time {
                    let t = (ep - *attack_time) / (*decay_time + 1e-6);
                    *peak_gain * (1.0 - t * (1.0 - *sustain))
                } else {
                    let t = (ep - *attack_time - *decay_time) / (*release_time + 0.01);
                    (*peak_gain * *sustain * (1.0 - t)).max(0.0)
                };
                *env_phase += dt;
                let mod_sig = (*mod_phase * TAU).sin() as f32;
                let carrier_raw = (*carrier_phase * TAU + (*index * mod_sig) as f64).sin() as f32;
                *carrier_phase += *carrier_freq * pitch / sr as f64;
                wrap_cycle(carrier_phase);
                *mod_phase += *mod_freq * pitch / sr as f64;
                wrap_cycle(mod_phase);
                let tonal = body_filters.iter_mut().fold(carrier_raw, |s, f| f.tick(s));
                let noise_out = noise_hpf.tick(lcg_next(noise_state)) * *noise_amp;
                (tonal + noise_out) * *gain
            }
            Voice::KarplusStrong {
                buf,
                buf_len,
                write_pos,
                lp_prev,
                feedback,
                brightness,
                gain,
                vib_phase,
                vib_depth,
                vib_rate,
                body_filters,
            } => {
                let vib_offset = (*vib_depth * (*vib_phase).sin()) as isize;
                let read_pos = (*write_pos + 1 + *buf_len) % *buf_len;
                let vib_pos =
                    ((read_pos as isize + vib_offset).rem_euclid(*buf_len as isize)) as usize;
                let x = buf[vib_pos];
                let y = *brightness * x + (1.0 - *brightness) * *lp_prev;
                let y_fb = flush_denormal(y * *feedback);
                buf[*write_pos] = y_fb;
                *write_pos = (*write_pos + 1) % *buf_len;
                *lp_prev = flush_denormal(y);
                *vib_phase += 2.0 * std::f32::consts::PI * *vib_rate / sr;
                if *vib_phase >= std::f32::consts::TAU {
                    *vib_phase -= std::f32::consts::TAU;
                }
                let out = body_filters.iter_mut().fold(y_fb, |s, f| f.tick(s));
                *gain = out.abs().max(*gain * 0.9999);
                out
            }
        }
    }

    /// Stereo tick (SYN6). Mono voices return the same sample twice, so the
    /// engine's `l += a·cos; r += b·sin` is the old arithmetic for them.
    pub(crate) fn tick2(&mut self, sr: f32, pitch: f64) -> (f32, f32) {
        match self {
            Voice::Osc(o) => o.tick2(sr, pitch),
            _ => {
                let s = self.tick(sr, pitch);
                (s, s)
            }
        }
    }

    /// True when tick2 can return two different buses.
    pub(crate) fn is_stereo(&self) -> bool {
        matches!(self, Voice::Osc(o) if o.stereo)
    }

    pub(crate) fn is_silent(&self) -> bool {
        match self {
            Voice::Tone {
                gain, in_attack, ..
            } => !*in_attack && *gain < 1e-5,
            Voice::Osc(o) => o.is_silent(),
            Voice::Drum(d) => d.is_silent(),
            Voice::Noise(n) => n.gain < 1e-5,
            Voice::FM {
                gain,
                env_phase,
                attack_time,
                ..
            } => *env_phase > *attack_time && *gain < 1e-4,
            Voice::Kick { gain, .. } | Voice::Snare { gain, .. } | Voice::Hihat { gain, .. } => {
                *gain < 1e-5
            }
            Voice::KarplusStrong { gain, .. } => *gain < 1e-4,
        }
    }

    /// Phase QA6: past the envelope peak, only falling (these voices have no
    /// note-off). Kick, Snare, Hihat, Noise and KarplusStrong start at peak.
    pub(crate) fn is_released(&self) -> bool {
        match self {
            Voice::Tone { in_attack, .. } => !*in_attack,
            Voice::Osc(o) => !o.in_attack,
            Voice::Drum(d) => !d.in_attack && d.burst_left == 0,
            Voice::FM {
                env_phase,
                attack_time,
                ..
            } => *env_phase >= *attack_time,
            Voice::Kick { .. }
            | Voice::Snare { .. }
            | Voice::Hihat { .. }
            | Voice::Noise(_)
            | Voice::KarplusStrong { .. } => true,
        }
    }

    /// Phase QA6: current envelope level (not the post-insert output), the
    /// "quietest" measure of the steal order.
    pub(crate) fn level(&self) -> f32 {
        match self {
            Voice::Tone { gain, .. }
            | Voice::Kick { gain, .. }
            | Voice::Hihat { gain, .. }
            | Voice::FM { gain, .. }
            | Voice::KarplusStrong { gain, .. } => *gain,
            Voice::Osc(o) => o.gain,
            Voice::Noise(n) => n.gain,
            Voice::Snare {
                gain, tone_gain, ..
            } => gain.max(*tone_gain),
            Voice::Drum(d) => d.body_gain.max(d.noise_gain).max(d.click_gain),
        }
    }
}

// ── ActiveVoice — wraps a Voice with its stereo pan position ──────────────

pub(crate) struct ActiveVoice {
    pub(crate) voice: Voice,
    pub(crate) pan: f32, // -1.0 (left) … 0.0 (centre) … 1.0 (right)
    pub(crate) inserts: Inserts,
    /// SYN6: insert chain of bus B for stereo (unison) voices; None = mono.
    pub(crate) inserts_b: Option<Inserts>,
    pub(crate) sends: Sends,
    pub(crate) mods: Mods,
    /// QA2: produced a non-finite sample; silent from then on, removed at
    /// the end of the block.
    pub(crate) dead: bool,
    /// Phase VIZ1: per-track meter slot 0..N_METERS, or -1 (not metered).
    pub(crate) meter: i8,
    /// Phase QA6: stolen at the voice cap; fades out over `steal_fade_len`
    /// samples, then is removed at the end of the block.
    pub(crate) stolen: bool,
    /// Phase QA6: fade samples left while `stolen`.
    pub(crate) fade_left: u32,
}
