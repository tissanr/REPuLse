//! REPuLse audio engine (Rust → WASM, runs in an AudioWorklet).
//!
//! Module map (QA7 split of the former single-file lib.rs):
//! `util` warnings/LCG/trigger-string fields · `dsp` Biquad + band-limited
//! oscillators · `voices` the `Voice` enum and each voice model · `inserts`
//! per-event inserts and modulation · `sends` meters and orbit sends ·
//! `events` event parameters, pending queue, transitions · `engine` the
//! `#[wasm_bindgen]` AudioEngine.

mod dsp;
mod engine;
mod events;
mod inserts;
mod sends;
mod util;
mod voices;

pub(crate) use dsp::*;
pub use engine::*;
pub(crate) use events::*;
pub(crate) use inserts::*;
pub(crate) use sends::*;
pub(crate) use util::*;
pub(crate) use voices::*;

#[cfg(test)]
#[path = "tests/engine.rs"]
mod engine_tests;
#[cfg(test)]
#[path = "tests/tl7a_insert.rs"]
mod tl7a_insert_tests;
#[cfg(test)]
#[path = "tests/transition.rs"]
mod transition_tests;
// ── Phase TL7b: orbit send buses ───────────────────────────────────────────
#[cfg(test)]
#[path = "tests/sends.rs"]
mod send_tests;
#[cfg(test)]
#[path = "tests/syn6.rs"]
mod syn6_tests;
// ── Phase TL7c: envelopes, pitch, vowel, coarse, postgain ────────────────
#[cfg(test)]
#[path = "tests/tl7c.rs"]
mod tl7c_tests;
// ── Phase QA2: golden render and hardening tests (test-only module) ───────
#[cfg(test)]
mod alloc_count;
#[cfg(test)]
mod qa2_tests;
#[cfg(test)]
mod qa6_tests;
#[cfg(test)]
mod test2_tests;
#[cfg(test)]
mod viz1_tests;
