use crate::*;

// ── Per-track meters (Phase VIZ1) ─────────────────────────────────────────
// The main thread gives each track a meter slot. Every voice of a metered
// track adds its mono dry output to its slot; per slot the engine keeps the
// last METER_LEN samples (a ring) and a decaying peak, so the UI can draw a
// track's own scope / spectrum / level without one Web Audio output per track.

/// Number of meter slots (tracks metered at once).
pub const N_METERS: usize = 16;
/// Samples kept per meter slot (the scope / FFT window).
pub const METER_LEN: usize = 2048;
/// Length of the `meter_snapshot` buffer: N_METERS rings (oldest sample
/// first), then N_METERS peaks, then N_METERS RMS values.
pub const METER_SNAPSHOT_LEN: usize = N_METERS * METER_LEN + 2 * N_METERS;

// ── Orbit sends (Phase TL7b) ──────────────────────────────────────────────
// The reverb and delay of each orbit are Web Audio nodes on the main thread
// (app/src/repulse/orbits.cljs). The engine only writes each voice's panned
// output, scaled by its send levels, into per-orbit send buses.

/// Number of orbits (0–3). Must match `n-orbits` in orbits.cljs.
pub const N_ORBITS: usize = 4;
/// Buses in the `process_block_buses` output: dry + room ×4 + delay ×4.
pub const N_BUSES: usize = 1 + 2 * N_ORBITS;
/// Render quantum the bus buffer is pre-allocated for.
pub(crate) const BUS_FRAMES: usize = 128;

/// Send levels of one event (trigger_v3 slots 12–14). Levels are clamped to
/// 0–1 and the orbit to 0–3 (rounded) in `Sends::new`.
#[derive(Clone, Copy, Debug, PartialEq)]
pub(crate) struct Sends {
    pub(crate) room: f32,
    pub(crate) delay: f32,
    pub(crate) orbit: usize,
}

impl Sends {
    pub(crate) const OFF: Sends = Sends {
        room: 0.0,
        delay: 0.0,
        orbit: 0,
    };

    pub(crate) fn new(room: f32, delay: f32, orbit: f32) -> Self {
        Sends {
            room: finite_or(room, 0.0).clamp(0.0, 1.0),
            delay: finite_or(delay, 0.0).clamp(0.0, 1.0),
            orbit: finite_or(orbit, 0.0)
                .round()
                .clamp(0.0, (N_ORBITS - 1) as f32) as usize,
        }
    }
}
