// ── Band-limited waveforms (Phase SYN6, part A) ────────────────────────────
// t = phase in [0, 1), dt = freq / sr. 2-point PolyBLEP / PolyBLAMP.

pub(crate) fn poly_blep(t: f64, dt: f64) -> f64 {
    if t < dt {
        let x = t / dt;
        x + x - x * x - 1.0
    } else if t > 1.0 - dt {
        let x = (t - 1.0) / dt;
        x * x + x + x + 1.0
    } else {
        0.0
    }
}

pub(crate) fn poly_blamp(t: f64, dt: f64) -> f64 {
    if t < dt {
        let x = t / dt - 1.0;
        -x * x * x / 3.0
    } else if t > 1.0 - dt {
        let x = (t - 1.0) / dt + 1.0;
        x * x * x / 3.0
    } else {
        0.0
    }
}

#[inline]
pub(crate) fn frac(x: f64) -> f64 {
    x - x.floor()
}

pub(crate) fn saw_wave(t: f64, dt: f64) -> f64 {
    2.0 * t - 1.0 - poly_blep(t, dt)
}

/// Pulse with duty cycle pw, DC removed.
pub(crate) fn pulse_wave(t: f64, dt: f64, pw: f64) -> f64 {
    let naive = if t < pw { 1.0 } else { -1.0 };
    naive + poly_blep(t, dt) - poly_blep(frac(t + 1.0 - pw), dt) - (2.0 * pw - 1.0)
}

/// Triangle starting at 0, peak at t = 0.25, corners rounded by PolyBLAMP.
pub(crate) fn tri_wave(t: f64, dt: f64) -> f64 {
    let mut y = 4.0 * t;
    if y >= 3.0 {
        y -= 4.0;
    } else if y > 1.0 {
        y = 2.0 - y;
    }
    y + 4.0 * dt * (poly_blamp(frac(t + 0.25), dt) - poly_blamp(frac(t + 0.75), dt))
}

#[derive(Clone, Copy, PartialEq, Debug)]
pub(crate) enum Wave {
    Saw,
    Pulse,
    Tri,
    Sine,
}

impl Wave {
    /// Amplitude of the fundamental of a unit waveform (sub-osc reference).
    pub(crate) fn fundamental(self) -> f32 {
        use std::f32::consts::{FRAC_2_PI, PI};
        match self {
            Wave::Saw => FRAC_2_PI,         // 2/π
            Wave::Pulse => 2.0 * FRAC_2_PI, // 4/π
            Wave::Tri => 8.0 / (PI * PI),   // 8/π²
            Wave::Sine => 1.0,
        }
    }
}

pub(crate) const MAX_UNISON: usize = 7;

/// Unison layout of oscillator i of n (SYN6 A3): (cents, start phase, pan q).
/// Mirrors `unison-layout` in app/src/repulse/voices.cljs.
pub(crate) fn unison_layout(i: usize, n: usize, detune: f64, spread: f64) -> (f64, f64, f64) {
    let phase = frac(i as f64 * 0.618_034);
    if n <= 1 {
        return (0.0, phase, 0.0);
    }
    let h = (n as f64 - 1.0) / 2.0;
    let k = i as f64 - h;
    let u = k / h;
    let cents = detune / 2.0 * u.signum() * u.abs().powf(1.5);
    let q = if k == 0.0 {
        0.0
    } else {
        let alt = if (k.abs().ceil() as i64 + 1) % 2 == 0 {
            1.0
        } else {
            -1.0
        };
        spread * u.abs() * k.signum() * alt
    };
    (cents, phase, q)
}
