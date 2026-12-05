//! Phase QA6 — voice stealing with a 5 ms fade, and denormal flushing.
//! Test-only module.

use crate::*;

const SR: f32 = 44100.0;
const FRAMES: usize = 128;

fn block_time(b: usize) -> f64 {
    (b * FRAMES) as f64 / SR as f64
}

fn tone_freq(av: &ActiveVoice) -> Option<f64> {
    match &av.voice {
        Voice::Tone { freq, .. } => Some(*freq),
        _ => None,
    }
}

/// Render blocks until `t_end` (exclusive), starting at block `from`.
/// Returns the next block index.
fn render_until(e: &mut AudioEngine, from: usize, t_end: f64) -> usize {
    let mut b = from;
    while block_time(b) < t_end {
        e.process_block_into(FRAMES as u32, block_time(b));
        b += 1;
    }
    b
}

fn max_jump(x: &[f32]) -> f32 {
    x.windows(2)
        .map(|w| (w[1] - w[0]).abs())
        .fold(0.0, f32::max)
}

#[test]
fn steal_fade_len_by_rate() {
    // 0.005 · 44100 = 220.5 rounds to 221 (the spec's "220" was hand-computed)
    assert_eq!(steal_fade_len(44100.0), 221);
    assert_eq!(steal_fade_len(48000.0), 240);
    assert_eq!(steal_fade_len(96000.0), 480);
    assert_eq!(steal_fade_len(1.0), 1, "at least one sample");
}

#[test]
fn steal_prefers_oldest_released() {
    let mut e = AudioEngine::new_for_test(SR);
    // oldest of all, but still in its 5 s attack (not released)
    e.trigger_v2("441", 0.0, 0.5, 5.0, 1.5, 0.0);
    // released after 1 ms
    e.trigger_v2("442", 0.001, 0.5, 0.001, 1.5, 0.0);
    for _ in 0..254 {
        e.trigger_v2("443", 0.002, 0.5, 5.0, 1.5, 0.0);
    }
    let b = render_until(&mut e, 0, 0.05);
    assert_eq!(e.active_voice_count(), 256);
    assert_eq!(e.voices_stolen(), 0);
    e.trigger_v2("444", 0.05, 0.5, 0.001, 1.5, 0.0);
    e.process_block_into(FRAMES as u32, block_time(b));
    let stolen: Vec<&ActiveVoice> = e.voices.iter().filter(|v| v.stolen).collect();
    assert_eq!(stolen.len(), 1);
    assert_eq!(tone_freq(stolen[0]), Some(442.0));
    assert_eq!(e.voices_stolen(), 1);
    assert_eq!(e.voice_cap_drops(), 0);
    assert_eq!(e.active_voice_count(), 256);
    assert!(e.voices.iter().any(|v| tone_freq(v) == Some(444.0)));
}

#[test]
fn steal_quietest_when_none_released() {
    let mut e = AudioEngine::new_for_test(SR);
    for _ in 0..255 {
        e.trigger_v2("441", 0.0, 0.5, 5.0, 1.5, 0.0);
    }
    // youngest and quietest. A Tone peaks at amp · 0.5, so at t = 0.05 its
    // level is ≈ 0.05·0.049/5 ≈ 0.00049 vs ≈ 0.25·0.05/5 = 0.0025.
    e.trigger_v2("442", 0.001, 0.1, 5.0, 1.5, 0.0);
    let b = render_until(&mut e, 0, 0.05);
    let q = e
        .voices
        .iter()
        .find(|v| tone_freq(v) == Some(442.0))
        .unwrap()
        .voice
        .level();
    let o = e.voices[0].voice.level();
    assert!((q - 0.00049).abs() < 0.00005, "442 level {q}");
    assert!((o - 0.0025).abs() < 0.0003, "441 level {o}");
    assert!(e.voices.iter().all(|v| !v.voice.is_released()));
    e.trigger_v2("444", 0.05, 0.5, 0.001, 1.5, 0.0);
    e.process_block_into(FRAMES as u32, block_time(b));
    let stolen: Vec<usize> = (0..e.voices.len())
        .filter(|&i| e.voices[i].stolen)
        .collect();
    assert_eq!(stolen.len(), 1);
    assert_eq!(tone_freq(&e.voices[stolen[0]]), Some(442.0));
    assert!(!e.voices[0].stolen, "not the oldest");
    assert_eq!(e.voices_stolen(), 1);
    assert_eq!(e.voice_cap_drops(), 0);
    assert_eq!(e.active_voice_count(), 256);
}

#[test]
fn steal_ties_go_to_oldest() {
    let mut e = AudioEngine::new_for_test(SR);
    for _ in 0..300 {
        e.trigger("ks:harp:110", 0.0);
    }
    e.process_block_into(FRAMES as u32, 0.0);
    assert_eq!(e.voices.len(), 300);
    assert_eq!(e.active_voice_count(), 256);
    assert_eq!(e.voices_stolen(), 44);
    assert_eq!(e.voice_cap_drops(), 0);
    let stolen: Vec<usize> = (0..e.voices.len())
        .filter(|&i| e.voices[i].stolen)
        .collect();
    assert_eq!(stolen, (0..44).collect::<Vec<_>>());
    assert_eq!(e.voices.capacity(), VOICE_SLOTS);
    assert_eq!(VOICE_SLOTS, 320);
    e.process_block_into(FRAMES as u32, block_time(1));
    assert_eq!(e.voices.len(), 256);
    assert_eq!(e.voices.capacity(), VOICE_SLOTS);
}

#[test]
fn dead_voice_is_stolen_first() {
    let mut e = AudioEngine::new_for_test(SR);
    for _ in 0..256 {
        e.trigger("ks:harp:110", 0.0);
    }
    e.process_block_into(FRAMES as u32, 0.0);
    assert_eq!(e.active_voice_count(), 256);
    e.voices[100].dead = true;
    e.trigger("ks:harp:110", block_time(1));
    e.process_block_into(FRAMES as u32, block_time(1));
    assert_eq!(e.voices_stolen(), 1);
    // the dead voice was the victim and is gone; index 0 was not touched
    assert_eq!(e.voices.len(), 256);
    assert!(e.voices.iter().all(|v| !v.stolen && !v.dead));
}

#[test]
fn fade_pool_full_drops() {
    let mut e = AudioEngine::new_for_test(SR);
    for _ in 0..321 {
        e.trigger("ks:harp:110", 0.0);
    }
    e.process_block_into(FRAMES as u32, 0.0);
    assert_eq!(e.voices_stolen(), 64);
    assert_eq!(e.voice_cap_drops(), 1);
    assert_eq!(e.voices.len(), 320);
    assert_eq!(e.voices.capacity(), VOICE_SLOTS);
}

#[test]
fn steal_fade_is_click_free() {
    let mut e = AudioEngine::new_for_test(SR);
    // the loud victim, oldest. amp 2.0 (the sanitised maximum): a Tone peaks
    // at amp · 0.5 = 1.0, so the left channel peaks at ≈ 0.707.
    e.trigger_v2("440", 0.0, 2.0, 0.001, 600.0, 0.0);
    for _ in 0..255 {
        e.trigger_v2("440", 0.01, 0.0001, 0.001, 600.0, 0.0);
    }
    // the loud sine is at phase ≈ 0.25 (its peak) at frame 4435
    let steal_frame = 4435usize;
    e.trigger_v2(
        "440",
        steal_frame as f64 / SR as f64,
        0.0001,
        0.001,
        600.0,
        0.0,
    );
    let n_blocks = (0.2 * SR) as usize / FRAMES;
    let mut left: Vec<f32> = Vec::with_capacity(n_blocks * FRAMES);
    let steal_block = steal_frame / FRAMES;
    for b in 0..n_blocks {
        let out = e.process_block_into(FRAMES as u32, block_time(b)).to_vec();
        assert!(out.iter().all(|x| x.is_finite()));
        left.extend(out.iter().copied().step_by(2));
        if b == steal_block {
            assert!(e.voices[0].stolen, "the loud voice is the victim");
            assert!(e.voices[0].voice.level() > 0.9, "the loud voice");
            assert_eq!(e.voices.iter().filter(|v| v.stolen).count(), 1);
        }
    }
    assert_eq!(e.voices_stolen(), 1);
    assert_eq!(e.voice_cap_drops(), 0);
    let before = left[steal_frame - 1];
    assert!(before.abs() > 0.6, "sample before the steal: {before}");
    let j = max_jump(&left);
    assert!(j < 0.1, "max sample-to-sample jump {j}");
    // the loud voice is gone after the fade
    let tail = &left[steal_frame + 300..];
    assert!(tail.iter().all(|x| x.abs() < 0.05));
}

#[test]
fn stress_300_sine_voices() {
    let mut e = AudioEngine::new_for_test(SR);
    for k in 0..300 {
        e.trigger_v2("sine:220", k as f64 / 300.0, 0.05, 0.001, 8.0, 0.0);
    }
    let n_blocks = (2.0 * SR) as usize / FRAMES;
    assert_eq!(n_blocks, 689);
    let mut l: Vec<f32> = Vec::with_capacity((n_blocks + 1) * FRAMES);
    let mut r: Vec<f32> = Vec::with_capacity((n_blocks + 1) * FRAMES);
    let mut peak = 0;
    for b in 0..=n_blocks {
        let out = e.process_block_into(FRAMES as u32, block_time(b)).to_vec();
        l.extend(out.iter().copied().step_by(2));
        r.extend(out.iter().copied().skip(1).step_by(2));
        peak = peak.max(e.active_voice_count());
        assert!(e.voices.len() <= VOICE_SLOTS);
    }
    assert_eq!(e.voices_stolen(), 44);
    assert_eq!(e.voice_cap_drops(), 0);
    assert_eq!(e.queue_cap_drops(), 0);
    assert_eq!(e.nonfinite_kills(), 0);
    assert!(l.iter().chain(r.iter()).all(|x| x.is_finite()));
    let (jl, jr) = (max_jump(&l), max_jump(&r));
    assert!(jl <= 0.5 && jr <= 0.5, "max jump l {jl} r {jr}");
    assert_eq!(peak, 256);
}

#[test]
fn biquad_flushes_denormals() {
    let mut f = Biquad::lowpass(500.0, 0.707, 44100.0);
    for _ in 0..100 {
        f.tick(1.0);
    }
    for i in 0..44100 {
        let y = f.tick(0.0);
        assert!(
            !(y != 0.0 && y.abs() < f32::MIN_POSITIVE),
            "subnormal output {y} at {i}"
        );
    }
    assert_eq!((f.x1, f.x2, f.y1, f.y2), (0.0, 0.0, 0.0, 0.0));
}

#[test]
fn ks_delay_line_flushes_denormals() {
    let mut e = AudioEngine::new_for_test(SR);
    e.trigger("ks:harp:110", 0.0);
    e.process_block_into(FRAMES as u32, 0.0);
    // run the voice directly far past its audible tail
    let mut v = e.voices.pop().unwrap().voice;
    for _ in 0..(SR as usize * 60) {
        let y = v.tick(SR, 1.0);
        assert!(!(y != 0.0 && y.abs() < f32::MIN_POSITIVE));
    }
    if let Voice::KarplusStrong { buf, lp_prev, .. } = &v {
        assert!(buf
            .iter()
            .all(|x| *x == 0.0 || x.abs() >= f32::MIN_POSITIVE));
        assert!(*lp_prev == 0.0 || lp_prev.abs() >= f32::MIN_POSITIVE);
    } else {
        panic!("not a KS voice");
    }
}

#[test]
fn decaying_gains_flush_to_zero() {
    // The snare's tone_gain keeps decaying while its body keeps the voice
    // alive; every exponential gain update flushes below the floor.
    let mut e = AudioEngine::new_for_test(SR);
    for v in [
        "sd", "bd", "hh", "440", "sine:220", "noise", "drum:sd", "drum:hh",
    ] {
        e.trigger_v2(v, 0.0, 1.0, 0.001, 0.05, 0.0);
    }
    e.process_block_into(FRAMES as u32, 0.0);
    let mut voices: Vec<Voice> = e.voices.drain(..).map(|av| av.voice).collect();
    assert_eq!(voices.len(), 8);
    for v in voices.iter_mut() {
        for _ in 0..(SR as usize * 30) {
            v.tick(SR, 1.0);
        }
        let l = v.level();
        assert!(l == 0.0 || l >= DENORMAL_FLOOR, "level {l}");
        if let Voice::Snare { tone_gain, .. } = v {
            assert_eq!(*tone_gain, 0.0);
        }
    }
}

#[test]
fn meter_peak_flushes() {
    let mut e = AudioEngine::new_for_test(SR);
    e.meter_peaks[0] = 1.0001e-20;
    e.process_block_into(FRAMES as u32, 0.0);
    assert_eq!(e.meter_peaks[0], 0.0);
}

#[test]
fn flush_denormal_threshold() {
    assert_eq!(flush_denormal(9.9e-21), 0.0);
    assert_eq!(flush_denormal(-9.9e-21), 0.0);
    assert_eq!(flush_denormal(1e-20), 1e-20);
    assert_eq!(flush_denormal(0.5), 0.5);
}
