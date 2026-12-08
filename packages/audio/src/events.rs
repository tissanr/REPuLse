use crate::*;

// ── Event parameters and the pending queue (Phase QA2) ────────────────────

/// Synthesis parameters of one event (trigger_v3 slots 0–43).
#[derive(Clone, Copy, Debug, PartialEq)]
pub(crate) struct EventParams {
    pub(crate) amp: f32,    // 0.0–2.0 (amp × gain × velocity), default 1.0
    pub(crate) attack: f32, // seconds, default 0.001
    pub(crate) decay: f32,  // seconds, default 1.5 for tones
    pub(crate) pan: f32,    // -1.0–1.0, default 0.0
    pub(crate) inserts: InsertParams,
    pub(crate) sends: Sends,
    pub(crate) tl7c: Tl7cParams,
}

impl EventParams {
    /// The defaults of `trigger` (and of missing trigger_v3 slots).
    pub(crate) const DEFAULT: EventParams = EventParams {
        amp: 1.0,
        attack: 0.001,
        decay: 1.5,
        pan: 0.0,
        inserts: InsertParams::OFF,
        sends: Sends::OFF,
        tl7c: Tl7cParams::OFF,
    };

    pub(crate) fn v2(amp: f32, attack: f32, decay: f32, pan: f32) -> EventParams {
        EventParams {
            amp,
            attack,
            decay,
            pan,
            ..EventParams::DEFAULT
        }
    }

    /// QA2: slots 0–3 made finite and clamped (non-finite = the slot default).
    /// The ranges contain every documented value, so valid input is
    /// unchanged; decay ≥ 0 keeps the FM release divisor ≥ 0.01. Slots 4–43
    /// are already sanitised by `Inserts::new`, `Sends::new` and
    /// `Tl7cParams::from_slots`.
    pub(crate) fn sanitised(self) -> EventParams {
        EventParams {
            amp: finite_or(self.amp, 1.0).clamp(0.0, 2.0),
            attack: finite_or(self.attack, 0.001).clamp(0.0, 60.0),
            decay: finite_or(self.decay, 1.5).clamp(0.0, 600.0),
            pan: finite_or(self.pan, 0.0).clamp(-1.0, 1.0),
            ..self
        }
    }
}

/// A voice built at trigger time, waiting for its onset.
pub(crate) struct Scheduled {
    pub(crate) time: f64,
    pub(crate) voice: ActiveVoice,
}

/// Voices sounding at once, not counting stolen voices that fade out. A due
/// event while 256 voices sound steals one (Phase QA6), see `admit`.
pub(crate) const MAX_VOICES: usize = 256;
/// Stolen voices fading out at once; extra slots reserved in `voices`.
pub(crate) const MAX_FADING: usize = 64;
pub(crate) const VOICE_SLOTS: usize = MAX_VOICES + MAX_FADING;
pub(crate) const STEAL_FADE_SECS: f32 = 0.005;

/// Phase QA6: length of the steal fade in samples (220 at 44.1 kHz).
pub(crate) fn steal_fade_len(sr: f32) -> u32 {
    ((sr * STEAL_FADE_SECS).round() as u32).max(1)
}

/// Phase QA6 steal order: a dead voice, else the oldest released voice, else
/// the quietest (envelope level); ties go to the oldest (lowest index).
/// Voices already stolen are never picked. One scan, no allocation.
pub(crate) fn pick_victim(voices: &[ActiveVoice]) -> Option<usize> {
    let mut released: Option<usize> = None;
    let mut quietest: Option<(usize, f32)> = None;
    for (i, av) in voices.iter().enumerate() {
        if av.stolen {
            continue;
        }
        if av.dead {
            return Some(i);
        }
        if released.is_none() && av.voice.is_released() {
            released = Some(i);
        }
        let lv = av.voice.level();
        match quietest {
            Some((_, q)) if lv >= q => {}
            _ => quietest = Some((i, lv)),
        }
    }
    released.or(quietest.map(|(i, _)| i))
}
/// Events waiting for their onset. A trigger while the queue is full is
/// dropped and counted in `queue_cap_drops`.
pub(crate) const MAX_PENDING: usize = 8192;
/// Queue capacity reserved at construction (it grows at trigger time only).
pub(crate) const PENDING_RESERVE: usize = 1024;

/// Frequency field of a trigger string. Missing or unparsable = 440 Hz (as
/// before QA2); a number that is non-finite, ≤ 0 or > 1 MHz = None (drop).
pub(crate) fn parse_freq(s: Option<&str>) -> Option<f64> {
    match s.and_then(|s| s.parse::<f64>().ok()) {
        None => Some(440.0),
        Some(f) if f.is_finite() && f > 0.0 && f <= 1e6 => Some(f),
        Some(_) => None,
    }
}

#[inline]
pub(crate) fn bump(counter: &mut u32) {
    *counter = counter.saturating_add(1);
}

// ── Parameter transitions ──────────────────────────────────────────────────

#[derive(Clone, Copy, Debug, PartialEq)]
pub enum CurveType {
    Linear,
    Exp,
    Sine,
}

impl CurveType {
    pub(crate) fn from_str(s: &str) -> Self {
        match s {
            "exp" => CurveType::Exp,
            "sine" => CurveType::Sine,
            _ => CurveType::Linear,
        }
    }
}

/// One-shot parameter transition. Zero heap allocation — all state is inline.
#[derive(Clone, Copy, Debug)]
pub struct Transition {
    pub(crate) start_value: f32,
    pub(crate) end_value: f32,
    pub(crate) duration_samples: u64,
    pub(crate) elapsed_samples: u64,
    pub(crate) curve: CurveType,
}

impl Transition {
    pub(crate) fn new(start: f32, end: f32, duration_samples: u64, curve: CurveType) -> Self {
        Transition {
            start_value: start,
            end_value: end,
            duration_samples,
            elapsed_samples: 0,
            curve,
        }
    }

    /// Advance one sample, return interpolated value. Clamps at end — never resets.
    pub(crate) fn tick(&mut self) -> f32 {
        self.elapsed_samples = self.elapsed_samples.saturating_add(1);
        let t = if self.duration_samples == 0 {
            1.0_f32
        } else {
            (self.elapsed_samples as f32 / self.duration_samples as f32).min(1.0)
        };
        self.interpolate(t)
    }

    pub(crate) fn interpolate(&self, t: f32) -> f32 {
        let k = match self.curve {
            CurveType::Linear => t,
            CurveType::Exp => t * t,
            CurveType::Sine => 0.5 * (1.0 - f32::cos(std::f32::consts::PI * t)),
        };
        self.start_value + (self.end_value - self.start_value) * k
    }
}

/// EventParams from a trigger_v3 slot array (see `AudioEngine::trigger_v3`).
/// Not yet sanitised (`schedule` does that).
pub(crate) fn params_v3(params: &[f32]) -> EventParams {
    let slot = |i: usize, d: f32| params.get(i).copied().unwrap_or(d);
    let off = InsertParams::OFF;
    EventParams {
        amp: slot(0, 1.0),
        attack: slot(1, 0.001),
        decay: slot(2, 1.5),
        pan: slot(3, 0.0),
        inserts: InsertParams {
            lpf: slot(4, off.lpf),
            resonance: slot(5, off.resonance),
            hpf: slot(6, off.hpf),
            hpq: slot(7, off.hpq),
            bpf: slot(8, off.bpf),
            bpq: slot(9, off.bpq),
            shape: slot(10, off.shape),
            crush: slot(11, off.crush),
        },
        sends: Sends::new(slot(12, 0.0), slot(13, 0.0), slot(14, 0.0)),
        tl7c: Tl7cParams::from_slots(slot),
    }
}
