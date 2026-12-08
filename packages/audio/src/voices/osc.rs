use crate::*;

/// Oscillator voice: saw / pulse / triangle / sine with unison, spread,
/// sub-oscillator, PWM, hard sync and glide. All state inline (no heap).
pub(crate) struct OscVoice {
    pub(crate) wave: Wave,
    pub(crate) n: usize,
    pub(crate) phase: [f64; MAX_UNISON],
    pub(crate) ratio: [f64; MAX_UNISON],
    pub(crate) wl: [f32; MAX_UNISON],
    pub(crate) wr: [f32; MAX_UNISON],
    pub(crate) norm: f32,
    pub(crate) stereo: bool,
    pub(crate) freq: f64,
    pub(crate) target: f64,
    pub(crate) glide_mul: f64,
    pub(crate) glide_left: u32,
    pub(crate) pw: f32,
    pub(crate) pw_rate: f32,
    pub(crate) pw_depth: f32,
    pub(crate) lfo_phase: f32,
    pub(crate) sync: f64,
    pub(crate) master: [f64; MAX_UNISON],
    pub(crate) sync_sw: [f32; MAX_UNISON],
    pub(crate) sub_phase: f64,
    pub(crate) sub_gain: f32,
    pub(crate) amp: f32,
    pub(crate) gain: f32,
    pub(crate) gain_decay: f32,
    pub(crate) attack_inc: f32,
    pub(crate) in_attack: bool,
}

impl OscVoice {
    /// Build from the fields after "<wave>:" (frequency first; for square
    /// the second positional field is the legacy pulse width).
    pub(crate) fn new(
        wave: Wave,
        rest: &str,
        amp: f32,
        attack: f32,
        decay: f32,
        sr: f32,
    ) -> OscVoice {
        let target = positional(rest, 0)
            .and_then(|s| s.parse::<f64>().ok())
            .filter(|x| x.is_finite() && *x > 0.0)
            .unwrap_or(440.0);
        let n = arg(rest, "unison")
            .map(|u| u.round().clamp(1.0, MAX_UNISON as f32) as usize)
            .unwrap_or(1);
        let detune = arg(rest, "detune")
            .map(|d| d.clamp(0.0, 200.0))
            .unwrap_or(if n > 1 { 20.0 } else { 0.0 }) as f64;
        let spread = arg(rest, "spread")
            .map(|s| s.clamp(0.0, 1.0))
            .unwrap_or(0.0) as f64;
        let pw = arg(rest, "pw")
            .or_else(|| positional(rest, 1).and_then(|s| s.parse::<f32>().ok()))
            .filter(|x| x.is_finite())
            .unwrap_or(0.5)
            .clamp(0.01, 0.99);
        let sync = match wave {
            Wave::Saw | Wave::Pulse => arg(rest, "sync")
                .map(|s| s.clamp(1.0, 16.0) as f64)
                .unwrap_or(0.0),
            _ => 0.0,
        };
        let sub = arg(rest, "sub-osc")
            .map(|s| s.clamp(0.0, 1.0))
            .unwrap_or(0.0);

        let mut phase = [0.0; MAX_UNISON];
        let mut ratio = [1.0; MAX_UNISON];
        let mut wl = [0.0f32; MAX_UNISON];
        let mut wr = [0.0f32; MAX_UNISON];
        let mut stereo = false;
        for i in 0..n {
            let (cents, ph, q) = unison_layout(i, n, detune, spread);
            phase[i] = ph;
            ratio[i] = 2.0_f64.powf(cents / 1200.0);
            if q == 0.0 {
                wl[i] = 1.0;
                wr[i] = 1.0;
            } else {
                let a = (q + 1.0) * std::f64::consts::FRAC_PI_4;
                wl[i] = (std::f64::consts::SQRT_2 * a.cos()) as f32;
                wr[i] = (std::f64::consts::SQRT_2 * a.sin()) as f32;
                stereo = true;
            }
        }
        // Glide: start at glide-from, reach the target on a straight line in pitch.
        let glide = arg(rest, "glide").map(|g| g.clamp(0.0, 5.0)).unwrap_or(0.0);
        let from = arg(rest, "glide-from")
            .filter(|f| *f > 0.0)
            .map(|f| f as f64);
        let (freq, glide_left, glide_mul) = match from {
            Some(f0) if glide > 0.0 && (f0 - target).abs() > 1e-9 => {
                let left = ((glide * sr).round() as u32).max(1);
                (f0, left, (target / f0).powf(1.0 / left as f64))
            }
            _ => (target, 0, 1.0),
        };
        let peak = amp * 0.5;
        let attack_samples = (attack * sr).max(1.0);
        OscVoice {
            wave,
            n,
            master: phase,
            // With sync the slave starts where a free-running slave would be.
            phase: if sync > 0.0 {
                phase.map(|m| frac(m * sync))
            } else {
                phase
            },
            ratio,
            wl,
            wr,
            norm: 1.0 / (n as f32).sqrt(),
            stereo,
            freq,
            target,
            glide_mul,
            glide_left,
            pw,
            pw_rate: arg(rest, "pw-rate")
                .map(|r| r.clamp(0.0, 20.0))
                .unwrap_or(0.0),
            pw_depth: arg(rest, "pw-depth")
                .map(|d| d.clamp(0.0, 0.49))
                .unwrap_or(0.0),
            lfo_phase: 0.0,
            sync,
            sync_sw: [1.0; MAX_UNISON],
            sub_phase: 0.0,
            sub_gain: sub * wave.fundamental(),
            amp: peak,
            gain: 0.0,
            gain_decay: decay_rate(decay, sr),
            attack_inc: peak / attack_samples,
            in_attack: true,
        }
    }

    /// One synced slave sample of oscillator i (SYN6 A6).
    pub(crate) fn synced(&mut self, i: usize, dtm: f64, pw: f64) -> f64 {
        let dts = dtm * self.sync;
        let m = self.master[i];
        let s = self.phase[i];
        let pulse = self.wave == Wave::Pulse;
        let mut y = if pulse {
            pulse_wave(s, dts, pw)
        } else {
            saw_wave(s, dts)
        };
        if m > 1.0 - dtm {
            // The master wraps before the next sample: the slave resets from s_w.
            let sw = frac(s + dts * (1.0 - m) / dtm);
            self.sync_sw[i] = sw as f32;
            let b = poly_blep(m, dtm);
            y += if pulse {
                if sw >= pw {
                    b
                } else {
                    0.0
                }
            } else {
                -sw * b
            };
        } else if m < dtm {
            // Just after the reset. The waveform's own edge correction
            // assumed a full step; replace it by the step that happened.
            let sw = self.sync_sw[i] as f64;
            let b = poly_blep(m, dtm);
            y += if pulse {
                if sw >= pw {
                    0.0
                } else {
                    -b
                }
            } else {
                (1.0 - sw) * b
            };
        }
        let mn = m + dtm;
        if mn >= 1.0 {
            let mn = mn - 1.0;
            self.master[i] = mn;
            self.phase[i] = dts * (mn / dtm);
        } else {
            self.master[i] = mn;
            self.phase[i] = frac(s + dts);
        }
        y
    }

    pub(crate) fn tick2(&mut self, sr: f32, pitch: f64) -> (f32, f32) {
        use std::f64::consts::TAU;
        if self.in_attack {
            self.gain += self.attack_inc;
            if self.gain >= self.amp {
                self.gain = self.amp;
                self.in_attack = false;
            }
        } else {
            self.gain = flush_denormal(self.gain * self.gain_decay);
        }
        if self.glide_left > 0 {
            self.freq *= self.glide_mul;
            self.glide_left -= 1;
            if self.glide_left == 0 {
                self.freq = self.target;
            }
        }
        let base = self.freq * pitch / sr as f64;
        let pw = if self.pw_depth > 0.0 {
            let p = (self.pw + self.pw_depth * (std::f32::consts::TAU * self.lfo_phase).sin())
                .clamp(0.01, 0.99);
            self.lfo_phase += self.pw_rate / sr;
            if self.lfo_phase >= 1.0 {
                self.lfo_phase -= 1.0;
            }
            p as f64
        } else {
            self.pw as f64
        };
        let (mut a, mut b) = (0.0f64, 0.0f64);
        for i in 0..self.n {
            let dt = base * self.ratio[i];
            let y = if self.sync > 0.0 {
                self.synced(i, dt, pw)
            } else {
                let t = self.phase[i];
                let y = match self.wave {
                    Wave::Saw => saw_wave(t, dt),
                    Wave::Pulse => pulse_wave(t, dt, pw),
                    Wave::Tri => tri_wave(t, dt),
                    Wave::Sine => (t * TAU).sin(),
                };
                self.phase[i] = frac(t + dt);
                y
            };
            a += y * self.wl[i] as f64;
            b += y * self.wr[i] as f64;
        }
        let mut sub = 0.0;
        if self.sub_gain > 0.0 {
            sub = (self.sub_phase * TAU).sin() * self.sub_gain as f64;
            self.sub_phase = frac(self.sub_phase + base * 0.5);
        }
        let g = self.gain as f64;
        let nrm = self.norm as f64;
        (((a * nrm + sub) * g) as f32, ((b * nrm + sub) * g) as f32)
    }

    pub(crate) fn is_silent(&self) -> bool {
        !self.in_attack && self.gain < 1e-5
    }
}
