use super::AudioEngine;

fn peak(buf: &[f32]) -> f32 {
    buf.iter().fold(0.0f32, |m, s| m.max(s.abs()))
}

#[test]
fn fx1_output_bound_is_eight_not_one() {
    // Four in-phase sines at amp 1: the sum exceeds ±1 and is no longer
    // clipped there (Q2), but stays within the ±8 safety bound.
    let mut eng = AudioEngine::new_for_test(44100.0);
    for _ in 0..4 {
        eng.trigger_v2("440", 0.0, 1.0, 0.001, 1.0, 0.0);
    }
    let buf = eng.process_block_raw(4410, 0.0);
    let p = peak(&buf);
    assert!(p > 1.0, "summed voices should pass ±1, peak {p}");
    assert!(p <= 8.0, "safety bound is ±8, peak {p}");
}

#[test]
fn fx1_single_voice_below_one_is_unchanged() {
    // A single voice at amp 0.5 never reaches ±1, so the old ±1 clamp was a
    // no-op for it and the render is bit-identical to before.
    let mut eng = AudioEngine::new_for_test(44100.0);
    eng.trigger_v2("440", 0.0, 0.5, 0.001, 1.0, 0.0);
    let buf = eng.process_block_raw(4410, 0.0);
    let p = peak(&buf);
    assert!(p > 0.01 && p < 1.0, "peak {p}");
    let clamped: Vec<f32> = buf.iter().map(|s| s.clamp(-1.0, 1.0)).collect();
    assert_eq!(buf, clamped);
}

fn rms(buf: &[f32]) -> f32 {
    let sum: f32 = buf.iter().map(|s| s * s).sum();
    (sum / buf.len() as f32).sqrt()
}

fn rms_stereo(buf: &[f32]) -> (f32, f32) {
    let n = buf.len() / 2;
    let mut l_sum = 0.0f32;
    let mut r_sum = 0.0f32;
    for i in 0..n {
        l_sum += buf[i * 2] * buf[i * 2];
        r_sum += buf[i * 2 + 1] * buf[i * 2 + 1];
    }
    ((l_sum / n as f32).sqrt(), (r_sum / n as f32).sqrt())
}

#[test]
fn kick_produces_nonsilent_output() {
    let mut eng = AudioEngine::new_for_test(44100.0);
    eng.trigger_raw("bd", 0.0);
    let buf = eng.process_block_raw(4410, 0.0);
    assert!(rms(&buf) > 0.001, "kick should produce audible output");
}

#[test]
fn snare_produces_nonsilent_output() {
    let mut eng = AudioEngine::new_for_test(44100.0);
    eng.trigger_raw("sd", 0.0);
    let buf = eng.process_block_raw(4410, 0.0);
    assert!(rms(&buf) > 0.001, "snare should produce audible output");
}

#[test]
fn hihat_produces_nonsilent_output() {
    let mut eng = AudioEngine::new_for_test(44100.0);
    eng.trigger_raw("hh", 0.0);
    let buf = eng.process_block_raw(4410, 0.0);
    assert!(rms(&buf) > 0.001, "hihat should produce audible output");
}

#[test]
fn tone_440_produces_nonsilent_output() {
    let mut eng = AudioEngine::new_for_test(44100.0);
    eng.trigger_raw("440", 0.0);
    let buf = eng.process_block_raw(4410, 0.0);
    assert!(rms(&buf) > 0.001, "tone 440 should produce audible output");
}

#[test]
fn saw_produces_nonsilent_output() {
    let mut eng = AudioEngine::new_for_test(44100.0);
    eng.trigger_raw("saw:440", 0.0);
    let buf = eng.process_block_raw(4410, 0.0);
    assert!(rms(&buf) > 0.001, "saw should produce audible output");
}

#[test]
fn square_produces_nonsilent_output() {
    let mut eng = AudioEngine::new_for_test(44100.0);
    eng.trigger_raw("square:440:0.5", 0.0);
    let buf = eng.process_block_raw(4410, 0.0);
    assert!(rms(&buf) > 0.001, "square should produce audible output");
}

#[test]
fn noise_produces_nonsilent_output() {
    let mut eng = AudioEngine::new_for_test(44100.0);
    eng.trigger_raw("noise", 0.0);
    let buf = eng.process_block_raw(4410, 0.0);
    assert!(rms(&buf) > 0.001, "noise should produce audible output");
}

#[test]
fn fm_produces_nonsilent_output() {
    let mut eng = AudioEngine::new_for_test(44100.0);
    eng.trigger_raw("fm:440:2.0:3.0", 0.0);
    let buf = eng.process_block_raw(4410, 0.0);
    assert!(rms(&buf) > 0.001, "fm should produce audible output");
}

#[test]
fn fm_presets_all_produce_output() {
    let presets = [
        "sax",
        "trumpet",
        "trumpet-muted",
        "trombone",
        "synth-brass",
        "harmon-out",
        "harmon-in",
        "epiano",
        "bell",
        "marimba",
        "flute",
    ];
    for preset in &presets {
        let mut eng = AudioEngine::new_for_test(44100.0);
        eng.trigger_raw(&format!("fm:{}:440", preset), 0.0);
        let buf = eng.process_block_raw(4410, 0.0);
        assert!(
            rms(&buf) > 0.001,
            "FM preset '{}' should produce audible output",
            preset
        );
    }
}

#[test]
fn fm_bell_rings_for_one_second() {
    let mut eng = AudioEngine::new_for_test(44100.0);
    eng.trigger_raw("fm:bell:440", 0.0);
    // Render 0.9s — bell has 1.2s ring, should still be audible
    let buf = eng.process_block_raw(39690, 0.0);
    let tail: Vec<f32> = buf[buf.len() - 4410..].to_vec();
    assert!(
        rms(&tail) > 1e-4,
        "bell should still be audible at 0.9s, got rms={}",
        rms(&tail)
    );
}

#[test]
fn karplus_strong_guitar_produces_nonsilent_output() {
    let mut eng = AudioEngine::new_for_test(44100.0);
    eng.trigger_raw("ks:guitar:440", 0.0);
    let buf = eng.process_block_raw(4410, 0.0);
    assert!(rms(&buf) > 0.001, "guitar KS should produce audible output");
}

#[test]
fn karplus_strong_all_presets_produce_output() {
    for preset in &["guitar", "harp", "koto", "pizz", "lute", "mandolin"] {
        let mut eng = AudioEngine::new_for_test(44100.0);
        eng.trigger_raw(&format!("ks:{}:440", preset), 0.0);
        let buf = eng.process_block_raw(4410, 0.0);
        assert!(
            rms(&buf) > 0.001,
            "preset '{}' should produce audible output",
            preset
        );
    }
}

#[test]
fn karplus_strong_decays_to_silence() {
    let mut eng = AudioEngine::new_for_test(44100.0);
    eng.trigger_raw("ks:pizz:440", 0.0);
    // Render 5s — pizz has low feedback so should die out
    let buf = eng.process_block_raw(220500, 0.0);
    let tail: Vec<f32> = buf[buf.len() - 2000..].to_vec();
    assert!(rms(&tail) < 1e-3, "pizz KS should decay to silence");
}

#[test]
fn voice_decays_to_silence() {
    let mut eng = AudioEngine::new_for_test(44100.0);
    eng.trigger_raw_v2("440", 0.0, 1.0, 0.001, 0.1, 0.0);
    // Render 0.5s — well past the 0.1s decay
    let buf = eng.process_block_raw(22050, 0.0);
    // Last 1000 samples should be near-silent
    let tail: Vec<f32> = buf[buf.len() - 2000..].to_vec();
    assert!(rms(&tail) < 0.001, "voice should decay to silence");
    assert!(eng.voices.is_empty(), "silent voices should be pruned");
}

#[test]
fn pan_right_produces_right_heavy_stereo() {
    let mut eng = AudioEngine::new_for_test(44100.0);
    eng.trigger_raw_v2("440", 0.0, 1.0, 0.001, 1.5, 1.0);
    let buf = eng.process_block_raw(4410, 0.0);
    let (l, r) = rms_stereo(&buf);
    assert!(
        r > l * 5.0,
        "pan=1.0 should be right-heavy, got L={:.4} R={:.4}",
        l,
        r
    );
}

#[test]
fn pan_left_produces_left_heavy_stereo() {
    let mut eng = AudioEngine::new_for_test(44100.0);
    eng.trigger_raw_v2("440", 0.0, 1.0, 0.001, 1.5, -1.0);
    let buf = eng.process_block_raw(4410, 0.0);
    let (l, r) = rms_stereo(&buf);
    assert!(
        l > r * 5.0,
        "pan=-1.0 should be left-heavy, got L={:.4} R={:.4}",
        l,
        r
    );
}

#[test]
fn center_pan_produces_balanced_stereo() {
    let mut eng = AudioEngine::new_for_test(44100.0);
    eng.trigger_raw_v2("440", 0.0, 1.0, 0.001, 1.5, 0.0);
    let buf = eng.process_block_raw(4410, 0.0);
    let (l, r) = rms_stereo(&buf);
    let ratio = if l > r { l / r } else { r / l };
    assert!(
        ratio < 1.1,
        "pan=0 should be balanced, got L={:.4} R={:.4}",
        l,
        r
    );
}

#[test]
fn stop_all_clears_voices() {
    let mut eng = AudioEngine::new_for_test(44100.0);
    eng.trigger_raw("bd", 0.0);
    eng.trigger_raw("sd", 0.0);
    eng.process_block_raw(128, 0.0);
    assert!(!eng.voices.is_empty());
    eng.stop_all();
    assert!(eng.voices.is_empty());
    assert!(eng.pending.is_empty());
}

#[test]
fn amp_half_produces_lower_rms() {
    let mut eng1 = AudioEngine::new_for_test(44100.0);
    eng1.trigger_raw_v2("440", 0.0, 1.0, 0.001, 1.5, 0.0);
    let buf1 = eng1.process_block_raw(4410, 0.0);
    let rms1 = rms(&buf1);

    let mut eng2 = AudioEngine::new_for_test(44100.0);
    eng2.trigger_raw_v2("440", 0.0, 0.5, 0.001, 1.5, 0.0);
    let buf2 = eng2.process_block_raw(4410, 0.0);
    let rms2 = rms(&buf2);

    assert!(
        rms2 < rms1 * 0.7,
        "amp=0.5 should produce lower RMS than amp=1.0, got {:.4} vs {:.4}",
        rms2,
        rms1
    );
}

#[test]
fn stereo_output_is_interleaved() {
    let mut eng = AudioEngine::new_for_test(44100.0);
    eng.trigger_raw("bd", 0.0);
    let buf = eng.process_block_raw(128, 0.0);
    assert_eq!(
        buf.len(),
        256,
        "128 samples should produce 256 interleaved values"
    );
}

#[test]
fn pending_event_activates_in_block() {
    let mut eng = AudioEngine::new_for_test(44100.0);
    // Schedule at time 0.001 — should activate in a block starting at 0.0
    eng.trigger_raw("bd", 0.001);
    assert!(eng.voices.is_empty());
    assert_eq!(eng.pending.len(), 1);
    let _buf = eng.process_block_raw(128, 0.0);
    assert!(!eng.voices.is_empty(), "pending event should activate");
    assert!(eng.pending.is_empty());
}

#[test]
fn pending_event_starts_at_in_block_sample_offset() {
    let mut eng = AudioEngine::new_for_test(44100.0);
    let event_time = 0.001;
    let sample_idx = (event_time * 44100.0_f64).floor() as usize;
    eng.trigger_raw_v2("440", event_time, 1.0, 0.001, 1.5, 0.0);

    let buf = eng.process_block_raw(256, 0.0);
    let before: Vec<f32> = buf[..sample_idx * 2].to_vec();
    let after_start = ((sample_idx + 8) * 2).min(buf.len());
    let after_end = ((sample_idx + 80) * 2).min(buf.len());
    let after: Vec<f32> = buf[after_start..after_end].to_vec();

    assert!(
        rms(&before) < 1e-8,
        "samples before scheduled time should stay silent"
    );
    assert!(
        rms(&after) > 0.001,
        "samples after scheduled time should contain the event"
    );
}

#[test]
fn pending_event_deferred_past_block() {
    let mut eng = AudioEngine::new_for_test(44100.0);
    // Schedule at time 1.0 — should NOT activate in a short block at 0.0
    eng.trigger_raw("bd", 1.0);
    let _buf = eng.process_block_raw(128, 0.0);
    assert!(
        eng.voices.is_empty(),
        "event at t=1.0 should not activate in block at t=0.0"
    );
    assert_eq!(eng.pending.len(), 1);
}
