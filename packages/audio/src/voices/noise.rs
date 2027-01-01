use crate::*;

// ── Noise colours (Phase SYN6, part A) ─────────────────────────────────────

#[derive(Clone, Copy, PartialEq, Debug)]
pub(crate) enum NoiseColor {
    White,
    Pink,
    Brown,
    Dust,
    Lfsr,
}

pub(crate) struct NoiseVoice {
    pub(crate) color: NoiseColor,
    pub(crate) state: u32,
    pub(crate) gain: f32,
    pub(crate) gain_decay: f32,
    pub(crate) scale: f32,
    pub(crate) pink: [f32; 7],
    pub(crate) brown_a: f32,
    pub(crate) brown_y: f32,
    pub(crate) dust_p: f32,
    pub(crate) lfsr: u32,
    pub(crate) clock_inc: f32,
    pub(crate) clock_phase: f32,
    pub(crate) hold: f32,
}

impl NoiseVoice {
    /// rest = fields after "noise:" ("" for plain "noise").
    pub(crate) fn new(rest: &str, amp: f32, decay: f32, seed: u32, sr: f32) -> NoiseVoice {
        let color = match arg_str(rest, "color") {
            Some("pink") => NoiseColor::Pink,
            Some("brown") => NoiseColor::Brown,
            Some("dust") => NoiseColor::Dust,
            Some("lfsr") => NoiseColor::Lfsr,
            _ => NoiseColor::White,
        };
        let brown_a = (-std::f32::consts::TAU * 20.0 / sr).exp();
        let scale = match color {
            NoiseColor::Pink => 0.11,
            NoiseColor::Brown => ((1.0 + brown_a) / (1.0 - brown_a)).sqrt(),
            _ => 1.0,
        };
        let density = arg(rest, "density")
            .map(|d| d.clamp(1.0, 2000.0))
            .unwrap_or(20.0);
        let clock = arg(rest, "freq")
            .filter(|f| *f > 0.0)
            .map(|f| (f * 16.0).min(sr / 2.0))
            .unwrap_or(8000.0_f32.min(sr / 2.0));
        NoiseVoice {
            color,
            state: seed,
            gain: if color == NoiseColor::Dust {
                amp
            } else {
                amp * 0.3
            },
            gain_decay: decay_rate(decay, sr),
            scale,
            pink: [0.0; 7],
            brown_a,
            brown_y: 0.0,
            dust_p: density / sr,
            lfsr: (seed & 0x7fff) | 1,
            clock_inc: clock / sr,
            clock_phase: 1.0, // clock the first sample
            hold: 0.0,
        }
    }

    pub(crate) fn tick(&mut self) -> f32 {
        let s = match self.color {
            NoiseColor::White => lcg_next(&mut self.state),
            NoiseColor::Pink => {
                let w = lcg_next(&mut self.state);
                let b = &mut self.pink;
                b[0] = 0.99886 * b[0] + w * 0.055_517_9;
                b[1] = 0.99332 * b[1] + w * 0.075_075_9;
                b[2] = 0.96900 * b[2] + w * 0.153_852;
                b[3] = 0.86650 * b[3] + w * 0.310_485_6;
                b[4] = 0.55000 * b[4] + w * 0.532_952_2;
                b[5] = -0.7616 * b[5] - w * 0.016_898;
                let out = b[0] + b[1] + b[2] + b[3] + b[4] + b[5] + b[6] + w * 0.5362;
                b[6] = w * 0.115_926;
                out * self.scale
            }
            NoiseColor::Brown => {
                let w = lcg_next(&mut self.state);
                self.brown_y = self.brown_a * self.brown_y + (1.0 - self.brown_a) * w;
                self.brown_y * self.scale
            }
            NoiseColor::Dust => {
                let u = (lcg_next(&mut self.state) + 1.0) * 0.5;
                let h = lcg_next(&mut self.state);
                if u < self.dust_p {
                    h
                } else {
                    0.0
                }
            }
            NoiseColor::Lfsr => {
                self.clock_phase += self.clock_inc;
                while self.clock_phase >= 1.0 {
                    self.clock_phase -= 1.0;
                    let r = self.lfsr;
                    let bit = (r ^ (r >> 1)) & 1;
                    self.lfsr = (r >> 1) | (bit << 14);
                    self.hold = if self.lfsr & 1 == 1 { 1.0 } else { -1.0 };
                }
                self.hold
            }
        };
        let out = s * self.gain;
        self.gain = flush_denormal(self.gain * self.gain_decay);
        out
    }
}
