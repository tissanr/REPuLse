//! Phase TEST2 — read-only voice counters for the live-path e2e harness.
//! Test-only module.

use crate::*;

const SR: f32 = 44100.0;
const FRAMES: usize = 128;

#[test]
fn voice_counters_track_pending_and_active() {
    let mut e = AudioEngine::new_for_test(SR);
    assert_eq!(e.active_voice_count(), 0);
    assert_eq!(e.pending_voice_count(), 0);

    // Three short saw notes that start after the first block.
    for f in ["saw:220", "saw:330", "saw:440"] {
        e.trigger_v2(f, 0.01, 0.5, 0.001, 0.05, 0.0);
    }
    assert_eq!(e.pending_voice_count(), 3);
    assert_eq!(e.active_voice_count(), 0);

    let mut saw_three = false;
    let mut idle_at = None;
    for b in 0..(SR as usize / FRAMES) {
        let t = (b * FRAMES) as f64 / SR as f64;
        e.process_block_into(FRAMES as u32, t);
        let (a, p) = (e.active_voice_count(), e.pending_voice_count());
        assert!(
            a <= 3 && p <= 3 && a + p <= 3,
            "block {b}: active {a} pending {p}"
        );
        if a == 3 {
            assert_eq!(p, 0, "pending drains as voices start");
            saw_three = true;
        }
        if saw_three && a == 0 {
            idle_at = Some(b);
            break;
        }
    }
    assert!(saw_three, "active_voice_count reaches 3");
    assert!(
        idle_at.is_some(),
        "active_voice_count returns to 0 within 1 s"
    );
    assert_eq!(e.pending_voice_count(), 0);
    assert_eq!(e.voice_cap_drops(), 0);
    assert_eq!(e.queue_cap_drops(), 0);
}

#[test]
fn stop_all_clears_counts() {
    let mut e = AudioEngine::new_for_test(SR);
    e.trigger_v2("saw:220", 0.0, 0.5, 0.001, 2.0, 0.0);
    e.trigger_v2("saw:220", 5.0, 0.5, 0.001, 2.0, 0.0);
    e.process_block_into(FRAMES as u32, 0.0);
    assert_eq!(e.active_voice_count(), 1);
    assert_eq!(e.pending_voice_count(), 1);
    e.stop_all();
    assert_eq!(e.active_voice_count(), 0);
    assert_eq!(e.pending_voice_count(), 0);
}
