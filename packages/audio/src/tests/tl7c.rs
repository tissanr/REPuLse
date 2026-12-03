use super::*;

const SR: f32 = 44100.0;
const A2: f32 = 110.0;

/// trigger_v3 slots 0–40, all at their defaults (TL7a/TL7b/TL7c off).
pub(crate) fn base_slots() -> Vec<f32> {
    let mut v = vec![
        1.0, 0.001, 1.5, 0.0, // amp attack decay pan
        0.0, 0.707, 0.0, 0.707, 0.0, 1.0, 0.0, 16.0, // inserts
        0.0, 0.0, 0.0, // sends
        0.0, // gate
    ];
    for _ in 0..4 {
        v.extend_from_slice(&[0.0, 0.001, 0.2, 0.0, 0.1]); // lp hp bp pitch envs
    }
    v.extend_from_slice(&[0.0, 0.5, 0.0, 1.0, 1.0]); // vib vib-mod vowel coarse postgain
    assert_eq!(v.len(), 41);
    v
}

fn slots(f: impl FnOnce(&mut Vec<f32>)) -> Vec<f32> {
    let mut v = base_slots();
    f(&mut v);
    v
}

/// Mono render of one voice triggered at 0 with the given slots.
fn render(value: &str, sl: &[f32], secs: f32) -> Vec<f32> {
    let mut e = AudioEngine::new_for_test(SR);
    e.trigger_v3(value, 0.0, sl);
    let buf = e.process_block_raw((secs * SR) as u32, 0.0);
    buf.iter().step_by(2).copied().collect()
}

fn goertzel(buf: &[f32], freq: f32) -> f32 {
    let w = 2.0 * std::f64::consts::PI * freq as f64 / SR as f64;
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

fn win(x: &[f32], from: f32, to: f32) -> &[f32] {
    &x[(from * SR) as usize..(to * SR) as usize]
}

/// Hann-windowed copy (keeps leakage from the strong low harmonics out of
/// the 1–3 kHz bins).
fn hann(x: &[f32]) -> Vec<f32> {
    let n = x.len() as f32;
    x.iter()
        .enumerate()
        .map(|(i, s)| s * 0.5 * (1.0 - (std::f32::consts::TAU * i as f32 / n).cos()))
        .collect()
}

/// Energy of the A2 harmonics between 1 and 3 kHz (k = 10…27), Hann window.
fn high_band(x: &[f32]) -> f32 {
    let w = hann(x);
    (10..=27)
        .map(|k| goertzel(&w, A2 * k as f32).powi(2))
        .sum::<f32>()
        .sqrt()
}

fn rms(x: &[f32]) -> f32 {
    (x.iter().map(|s| s * s).sum::<f32>() / x.len() as f32).sqrt()
}

fn fingerprint(sl: &[f32]) -> u64 {
    let mut e = AudioEngine::new_for_test(SR);
    for (i, v) in [
        "saw:261.63",
        "square:220:0.3",
        "bd",
        "440",
        "fm:epiano:220",
        "ks:nylon:110",
    ]
    .iter()
    .enumerate()
    {
        e.trigger_v3(v, i as f64 * 0.05, sl);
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

#[test]
fn env_value_breakpoints() {
    let e = EnvSpec {
        depth: 1.0,
        attack: 0.1,
        decay: 0.2,
        sustain: 0.5,
        release: 0.4,
    };
    // Same table as inserts_test.cljs env-value-breakpoints.
    for (t, want) in [
        (0.0, 0.0),
        (0.05, 0.5),
        (0.1, 1.0),
        (0.2, 0.75),
        (0.3, 0.5),
        (1.0, 0.5),
        (1.2, 0.25),
        (1.4, 0.0),
        (2.0, 0.0),
    ] {
        assert!((e.value(1.0, t) - want).abs() < 1e-5, "t={t}");
    }
    assert!(
        (e.value(0.05, 0.05) - 0.5).abs() < 1e-5,
        "release from inside the attack"
    );
    assert!((e.value(0.05, 0.25) - 0.25).abs() < 1e-5);
    assert!(
        (e.value(0.0, 100.0) - 0.5).abs() < 1e-5,
        "gate 0 = infinite"
    );
}

#[test]
fn slots_parse_and_clamp() {
    let t = Tl7cParams::from_slots(|i, d| {
        *slots(|v| {
            v[15] = 0.5;
            v[16] = 99.0;
            v[17] = -1.0;
            v[31] = 12.0;
            v[36] = 100.0;
            v[38] = 3.2;
            v[39] = 500.0;
            v[40] = 9.0;
        })
        .get(i)
        .unwrap_or(&d)
    });
    assert_eq!(t.gate, 0.5);
    let lp = t.lp_env.unwrap();
    assert_eq!((lp.depth, lp.attack), (10.0, 0.0));
    assert!(t.hp_env.is_none() && t.bp_env.is_none());
    assert_eq!(t.penv.unwrap().depth, 12.0);
    assert_eq!((t.vib, t.vowel, t.coarse, t.postgain), (40.0, 3, 64, 4.0));
    // Missing trailing slots → defaults (a 15-slot TL7b trigger).
    let short = [0.0f32; 15];
    assert_eq!(
        Tl7cParams::from_slots(|i, d| short.get(i).copied().unwrap_or(d)),
        Tl7cParams::OFF
    );
}

#[test]
fn all_default_tl7c_slots_are_bit_identical() {
    let fifteen = &base_slots()[..15];
    assert_eq!(fingerprint(&base_slots()), fingerprint(fifteen));
    assert_eq!(fingerprint(&base_slots()), fingerprint(&base_slots()[..4]));
}

/// Filter-envelope ratio, early (5–25 ms) over late (300–320 ms) energy of
/// the 1–3 kHz harmonics of a saw at A2 through lpf 300, lp-env 4,
/// lp-decay 0.2 (decay 10 so the amp envelope barely moves) — the WASM half
/// of the JS↔WASM check in e2e/audio-render.spec.ts.
pub(crate) fn env_parity_db() -> f32 {
    let x = render(
        "saw:110",
        &slots(|v| {
            v[2] = 10.0;
            v[4] = 300.0;
            v[16] = 4.0;
            v[18] = 0.2;
        }),
        0.4,
    );
    db(high_band(win(&x, 0.005, 0.025)) / high_band(win(&x, 0.3, 0.32)))
}

pub(crate) const ENV_PARITY_DB: f32 = 30.36;

#[test]
fn filter_envelope_opens_and_closes() {
    let r = env_parity_db();
    println!("ENV_PARITY_DB = {r}");
    assert!(r >= 10.0, "early/late high band {r} dB");
}

#[test]
fn filter_envelope_parity_pinned() {
    let r = env_parity_db();
    assert!(
        (r - ENV_PARITY_DB).abs() <= 0.5,
        "{r} dB, pinned {ENV_PARITY_DB} dB"
    );
}

#[test]
fn filter_release_starts_at_the_gate() {
    let x = render(
        "saw:110",
        &slots(|v| {
            v[2] = 10.0;
            v[4] = 300.0;
            v[15] = 0.25; // gate
            v[16] = 4.0;
            v[19] = 1.0; // lp-sustain
            v[20] = 0.05; // lp-release
        }),
        0.5,
    );
    let held = high_band(win(&x, 0.1, 0.2));
    let released = high_band(win(&x, 0.35, 0.45));
    assert!(db(held / released) >= 10.0, "{} dB", db(held / released));
}

#[test]
fn hp_and_bp_envelopes_move_their_filter() {
    // hpf 2000 with a negative envelope opens the low end at the start.
    let x = render(
        "saw:110",
        &slots(|v| {
            v[2] = 10.0;
            v[6] = 2000.0;
            v[21] = -4.0;
            v[23] = 0.2;
        }),
        0.4,
    );
    let early = goertzel(win(&x, 0.005, 0.025), 220.0);
    let late = goertzel(win(&x, 0.3, 0.32), 220.0);
    assert!(db(early / late) >= 10.0, "hp {} dB", db(early / late));
    let y = render(
        "saw:110",
        &slots(|v| {
            v[2] = 10.0;
            v[8] = 300.0;
            v[9] = 4.0;
            v[26] = 3.0;
            v[28] = 0.2;
        }),
        0.4,
    );
    let early = high_band(win(&y, 0.005, 0.025));
    let late = high_band(win(&y, 0.3, 0.32));
    assert!(db(early / late) >= 10.0, "bp {} dB", db(early / late));
}

#[test]
fn pitch_envelope_falls_an_octave() {
    let x = render(
        "440",
        &slots(|v| {
            v[2] = 10.0;
            v[31] = 12.0;
            v[33] = 0.5;
        }),
        0.7,
    );
    let early = win(&x, 0.0, 0.02);
    let late = win(&x, 0.6, 0.7);
    assert!(db(goertzel(early, 880.0) / goertzel(early, 440.0)) >= 10.0);
    assert!(db(goertzel(late, 440.0) / goertzel(late, 880.0)) >= 10.0);
}

/// Instantaneous frequencies from successive interpolated upward zero crossings.
fn crossing_freqs(x: &[f32]) -> Vec<f32> {
    let mut ts = vec![];
    for i in 1..x.len() {
        if x[i - 1] < 0.0 && x[i] >= 0.0 {
            ts.push((i - 1) as f32 + x[i - 1] / (x[i - 1] - x[i]));
        }
    }
    ts.windows(2).map(|w| SR / (w[1] - w[0])).collect()
}

#[test]
fn vibrato_swings_a_semitone() {
    let x = render(
        "440",
        &slots(|v| {
            v[2] = 10.0;
            v[36] = 5.0;
            v[37] = 1.0;
        }),
        1.0,
    );
    let f = crossing_freqs(&x);
    let lo = f.iter().cloned().fold(f32::MAX, f32::min);
    let hi = f.iter().cloned().fold(f32::MIN, f32::max);
    assert!(lo < 425.0 && hi > 455.0, "range {lo}–{hi} Hz");
    assert!(
        lo > 400.0 && hi < 480.0,
        "no more than ~1 semitone: {lo}–{hi} Hz"
    );
}

#[test]
fn pitch_mods_leave_drums_unchanged() {
    let plain = render("bd", &base_slots(), 0.3);
    let modded = render("bd", &slots(|v| v[36] = 6.0), 0.3);
    assert_eq!(plain, modded);
}

#[test]
fn vowel_a_and_i_differ_at_their_formants() {
    let v = |idx: f32| {
        render(
            "saw:110",
            &slots(|s| {
                s[2] = 10.0;
                s[38] = idx;
            }),
            0.5,
        )
    };
    let (a, i) = (v(1.0), v(3.0));
    let (a, i) = (win(&a, 0.1, 0.5), win(&i, 0.1, 0.5));
    // a: F2 1040 Hz (nearest harmonic 1100); i: F1 250 Hz (nearest 220).
    let at = |x: &[f32], f: f32| goertzel(x, f);
    assert!(db(at(a, 1100.0) / at(i, 1100.0)) >= 6.0, "a over i at 1100");
    assert!(db(at(i, 220.0) / at(a, 220.0)) >= 6.0, "i over a at 220");
}

#[test]
fn vowel_i_has_an_audible_second_formant() {
    // i reads as "ee" only with energy at its F2 (1870 Hz = 17th harmonic of
    // A2); the bass table's i (F2 −30 dB) was as dull as u there.
    let v = |idx: f32| {
        render(
            "saw:110",
            &slots(|s| {
                s[2] = 10.0;
                s[38] = idx;
            }),
            0.5,
        )
    };
    let (i, u) = (v(3.0), v(5.0));
    let (i, u) = (win(&i, 0.1, 0.5), win(&u, 0.1, 0.5));
    let d = db(goertzel(i, 1870.0) / goertzel(u, 1870.0));
    println!("i over u at 1870 Hz: {d} dB");
    assert!(d >= 12.0, "i over u at 1870 Hz: {d} dB");
}

#[test]
fn coarse_8_aliases_a_1k_sine() {
    let input: Vec<f32> = (0..(0.5 * SR) as usize)
        .map(|i| 0.5 * (std::f32::consts::TAU * 1000.0 * i as f32 / SR).sin())
        .collect();
    let run = |coarse: u32| {
        let t = Tl7cParams {
            coarse,
            ..Tl7cParams::OFF
        };
        let mut ins = Inserts::new(&InsertParams::OFF, &t, SR);
        input.iter().map(|&x| ins.tick(x)).collect::<Vec<f32>>()
    };
    let image = SR / 8.0 - 1000.0;
    let (on, off) = (run(8), run(1));
    assert!(db(goertzel(&on, image) / goertzel(&off, image).max(1e-9)) >= 20.0);
    assert_eq!(off, input, "coarse 1 is bypass");
}

#[test]
fn postgain_half_is_minus_6_db() {
    let plain = render("saw:110", &base_slots(), 0.3);
    let half = render("saw:110", &slots(|v| v[40] = 0.5), 0.3);
    let d = db(rms(&half) / rms(&plain));
    assert!((d + 6.02).abs() <= 0.1, "{d} dB");
}
