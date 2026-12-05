use super::*;

const SR: f32 = 44100.0;

/// Goertzel magnitude of `freq` in `buf`.
fn goertzel(buf: &[f32], freq: f32, sr: f32) -> f32 {
    let w = 2.0 * std::f64::consts::PI * freq as f64 / sr as f64;
    let coeff = 2.0 * w.cos();
    let (mut s1, mut s2) = (0.0f64, 0.0f64);
    for &x in buf {
        let s0 = x as f64 + coeff * s1 - s2;
        s2 = s1;
        s1 = s0;
    }
    ((s1 * s1 + s2 * s2 - coeff * s1 * s2).max(0.0)).sqrt() as f32
}

fn db(ratio: f32) -> f32 {
    20.0 * ratio.max(1e-12).log10()
}

fn sine(freq: f32, amp: f32, secs: f32) -> Vec<f32> {
    let n = (secs * SR) as usize;
    (0..n)
        .map(|i| amp * (2.0 * std::f32::consts::PI * freq * i as f32 / SR).sin())
        .collect()
}

fn params(f: impl FnOnce(&mut InsertParams)) -> InsertParams {
    let mut p = InsertParams::OFF;
    f(&mut p);
    p
}

/// Run `input` through inserts built from `p`; drop the first 0.05 s (filter settling).
fn through(p: InsertParams, input: &[f32]) -> Vec<f32> {
    let mut ins = Inserts::new(&p, &Tl7cParams::OFF, SR);
    let out: Vec<f32> = input.iter().map(|&x| ins.tick(x)).collect();
    out[(0.05 * SR) as usize..].to_vec()
}

/// Filter response at `freq` in dB (filtered vs unfiltered sine).
fn response_db(p: InsertParams, freq: f32) -> f32 {
    let x = sine(freq, 0.5, 0.5);
    let dry = &x[(0.05 * SR) as usize..];
    db(goertzel(&through(p, &x), freq, SR) / goertzel(dry, freq, SR))
}

#[test]
fn inserts_off_is_identity() {
    let mut ins = Inserts::new(&InsertParams::OFF, &Tl7cParams::OFF, SR);
    for &x in &[0.0f32, 0.25, -0.731, 1.5, -2.0] {
        assert_eq!(ins.tick(x).to_bits(), x.to_bits());
    }
    assert!(ins.lpf.is_none() && ins.hpf.is_none() && ins.bpf.is_none());
}

#[test]
fn lpf_500_cuts_5k_and_passes_200() {
    let p = params(|p| p.lpf = 500.0);
    let at_5k = response_db(p, 5000.0);
    let at_200 = response_db(p, 200.0);
    assert!(at_5k <= -20.0, "5 kHz through lpf 500: {at_5k} dB");
    assert!(at_200.abs() <= 1.0, "200 Hz through lpf 500: {at_200} dB");
}

#[test]
fn hpf_2000_cuts_200() {
    let p = params(|p| p.hpf = 2000.0);
    let at_200 = response_db(p, 200.0);
    assert!(at_200 <= -20.0, "200 Hz through hpf 2000: {at_200} dB");
}

#[test]
fn bpf_1000_q5_rejects_100_and_8k() {
    let p = params(|p| {
        p.bpf = 1000.0;
        p.bpq = 5.0;
    });
    let centre = response_db(p, 1000.0);
    for f in [100.0, 8000.0] {
        let rel = centre - response_db(p, f);
        assert!(rel >= 15.0, "{f} Hz is only {rel} dB below 1 kHz");
    }
}

#[test]
fn crush_4_has_at_most_16_values() {
    let mut e = AudioEngine::new_for_test(SR);
    e.trigger_v3(
        "440",
        0.0,
        &[
            1.0, 0.001, 1.5, 0.0, 0.0, 0.707, 0.0, 0.707, 0.0, 1.0, 0.0, 4.0,
        ],
    );
    let buf = e.process_block_raw((0.1 * SR) as u32, 0.0);
    let mut vals: Vec<u32> = buf.iter().step_by(2).map(|x| x.to_bits()).collect();
    vals.sort_unstable();
    vals.dedup();
    assert!(vals.len() <= 16, "{} distinct values", vals.len());
    assert!(vals.len() >= 3, "crush must still pass a waveform");
}

#[test]
fn shape_08_raises_third_harmonic_20db() {
    let x = sine(440.0, 0.5, 0.3);
    let dry = through(InsertParams::OFF, &x);
    let wet = through(params(|p| p.shape = 0.8), &x);
    let rise = db(goertzel(&wet, 1320.0, SR) / goertzel(&dry, 1320.0, SR));
    assert!(rise >= 20.0, "3rd harmonic rose by {rise} dB");
}

#[test]
fn amp_clamp_allows_two() {
    let render = |amp: f32| {
        let mut e = AudioEngine::new_for_test(SR);
        e.trigger_raw_v2("440", 0.0, amp, 0.001, 1.5, 0.0);
        let b = e.process_block_raw(4410, 0.0);
        (b.iter().map(|x| x * x).sum::<f32>() / b.len() as f32).sqrt()
    };
    let ratio = render(1.6) / render(0.8);
    assert!((ratio - 2.0).abs() < 0.01, "amp 1.6 / amp 0.8 = {ratio}");
}

/// Fingerprint of a fixed trigger_v2 render. GOLDEN was recorded on the engine
/// before Phase TL7a: the no-insert path must stay bit-identical. SYN6
/// replaced the naive saw and square by band-limited oscillators (decision 3),
/// so they left the list; the other voices keep their original onsets and
/// GOLDEN was re-recorded on the pre-SYN6 engine. Only voices without f32
/// libm calls fall inside the 0.116 s window (the hat's Biquad coefficients
/// differ in the last bit between glibc and Apple's libm); the legacy hats
/// are checked against a reference model in syn6_tests::a9_old_strings.
fn v2_fingerprint(v3: bool) -> u64 {
    let mut e = AudioEngine::new_for_test(SR);
    let voices = [
        "bd",
        "sd",
        "hh",
        "440",
        "fm:epiano:220",
        "ks:nylon:110",
        "noise",
    ];
    for (i, v) in voices.iter().enumerate() {
        let t = (i + 2) as f64 * 0.05;
        if v3 {
            e.trigger_v3(v, t, &[0.8, 0.01, 0.3, 0.25]);
        } else {
            e.trigger_raw_v2(v, t, 0.8, 0.01, 0.3, 0.25);
        }
    }
    let mut h: u64 = 0;
    for b in 0..40 {
        for s in e.process_block_raw(128, b as f64 * 128.0 / SR as f64) {
            h = h
                .wrapping_mul(1_099_511_628_211)
                .wrapping_add(s.to_bits() as u64);
        }
    }
    h
}

const GOLDEN: u64 = 0xa621_466a_7a51_2714;

#[test]
fn trigger_v2_render_is_bit_identical_to_pre_tl7a() {
    assert_eq!(v2_fingerprint(false), GOLDEN);
}

#[test]
fn trigger_v3_without_inserts_matches_v2() {
    assert_eq!(v2_fingerprint(true), v2_fingerprint(false));
    assert_eq!(v2_fingerprint(true), GOLDEN);
}

#[test]
fn trigger_v3_missing_slots_default() {
    let p = params_v3(&[0.5]);
    assert_eq!(p.amp, 0.5);
    assert_eq!(p.decay, 1.5);
    assert_eq!(p.inserts, InsertParams::OFF);
}

/// Relative levels (dB vs the 262 Hz fundamental) of a saw at C4 through
/// lpf 1200, resonance 4 — the WASM half of the JS↔WASM parity check.
/// e2e/audio-render.spec.ts asserts the offline JS render (make-saw → native
/// BiquadFilterNode) against PARITY_DB within 2 dB.
pub(crate) fn parity_levels() -> [f32; 2] {
    let mut e = AudioEngine::new_for_test(SR);
    e.trigger_v3(
        "saw:261.6255653005986",
        0.0,
        &[
            1.0, 0.001, 1.5, 0.0, 1200.0, 4.0, 0.0, 0.707, 0.0, 1.0, 0.0, 16.0,
        ],
    );
    let n = (0.5 * SR) as u32;
    let buf = e.process_block_raw(n, 0.0);
    let mono: Vec<f32> = buf.iter().step_by(2).copied().collect();
    let w = &mono[(0.05 * SR) as usize..];
    let f0 = goertzel(w, 261.625_57, SR);
    // 1200 Hz is not a harmonic of C4; measure the harmonics nearest it
    // (1308 Hz = 5th) and 4000 Hz (3924 Hz = 15th), as the JS side does.
    [
        db(goertzel(w, 261.625_57 * 5.0, SR) / f0),
        db(goertzel(w, 261.625_57 * 15.0, SR) / f0),
    ]
}

pub(crate) const PARITY_DB: [f32; 2] = [-4.69, -44.36];

#[test]
fn parity_reference_levels() {
    let l = parity_levels();
    println!("PARITY_DB = {:?}", l);
    for (got, want) in l.iter().zip(PARITY_DB.iter()) {
        assert!(
            (got - want).abs() <= 0.5,
            "parity level {got} dB, pinned {want} dB"
        );
    }
}
