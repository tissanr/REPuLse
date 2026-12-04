use super::*;

const SR: f32 = 44100.0;

// ── helpers ─────────────────────────────────────────────────────────────

/// In-place radix-2 FFT (re, im), n a power of two.
fn fft(re: &mut [f64], im: &mut [f64]) {
    let n = re.len();
    let mut j = 0;
    for i in 1..n {
        let mut bit = n >> 1;
        while j & bit != 0 {
            j ^= bit;
            bit >>= 1;
        }
        j |= bit;
        if i < j {
            re.swap(i, j);
            im.swap(i, j);
        }
    }
    let mut len = 2;
    while len <= n {
        let ang = -2.0 * std::f64::consts::PI / len as f64;
        for start in (0..n).step_by(len) {
            for k in 0..len / 2 {
                let (wr, wi) = ((ang * k as f64).cos(), (ang * k as f64).sin());
                let (a, b) = (start + k, start + k + len / 2);
                let (xr, xi) = (re[b] * wr - im[b] * wi, re[b] * wi + im[b] * wr);
                re[b] = re[a] - xr;
                im[b] = im[a] - xi;
                re[a] += xr;
                im[a] += xi;
            }
        }
        len <<= 1;
    }
}

/// Power spectrum |X[k]|², k = 0 … n/2.
fn power(x: &[f64]) -> Vec<f64> {
    let mut re = x.to_vec();
    let mut im = vec![0.0; x.len()];
    fft(&mut re, &mut im);
    (0..=x.len() / 2)
        .map(|k| re[k] * re[k] + im[k] * im[k])
        .collect()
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

fn hann(x: &[f32]) -> Vec<f32> {
    let n = x.len() as f32;
    x.iter()
        .enumerate()
        .map(|(i, s)| s * 0.5 * (1.0 - (std::f32::consts::TAU * i as f32 / n).cos()))
        .collect()
}

fn db(r: f64) -> f64 {
    10.0 * r.max(1e-30).log10()
}

fn rms(x: &[f32]) -> f32 {
    if x.is_empty() {
        return 0.0;
    }
    (x.iter().map(|s| s * s).sum::<f32>() / x.len() as f32).sqrt()
}

fn rms_db(x: &[f32]) -> f32 {
    let r = rms(x);
    if r <= 0.0 {
        -200.0
    } else {
        20.0 * r.log10()
    }
}

/// Stereo render of one trigger_v2 event at 0 → (left, right).
fn render2(value: &str, amp: f32, decay: f32, secs: f32) -> (Vec<f32>, Vec<f32>) {
    let mut e = AudioEngine::new_for_test(SR);
    e.trigger_raw_v2(value, 0.0, amp, 0.001, decay, 0.0);
    let b = e.process_block_raw((secs * SR) as u32, 0.0);
    (
        b.iter().step_by(2).copied().collect(),
        b.iter().skip(1).step_by(2).copied().collect(),
    )
}

/// Mono (left channel) render.
fn render(value: &str, decay: f32, secs: f32) -> Vec<f32> {
    render2(value, 1.0, decay, secs).0
}

fn win(x: &[f32], from: f32, to: f32) -> &[f32] {
    &x[(from * SR) as usize..((to * SR) as usize).min(x.len())]
}

/// Frequency in lo…hi (step Hz) with the strongest Goertzel response.
fn peak_freq(x: &[f32], lo: f32, hi: f32, step: f32) -> f32 {
    let w = hann(x);
    let mut best = (lo, 0.0);
    let mut f = lo;
    while f <= hi {
        let g = goertzel(&w, f);
        if g > best.1 {
            best = (f, g);
        }
        f += step;
    }
    best.0
}

fn naive_saw(t: f64) -> f64 {
    2.0 * t - 1.0
}

fn naive_pulse(t: f64, pw: f64) -> f64 {
    (if t < pw { 1.0 } else { -1.0 }) - (2.0 * pw - 1.0)
}

/// 32768 samples of a waveform function at bin-centred frequency `bin`.
fn wave_buf(bin: usize, f: impl Fn(f64, f64) -> f64) -> Vec<f64> {
    let n = 32768;
    let dt = bin as f64 / n as f64;
    let mut t = 0.0;
    (0..n)
        .map(|_| {
            let y = f(t, dt);
            t = frac(t + dt);
            y
        })
        .collect()
}

/// Power of the non-harmonic bins (±1 bin of a harmonic excluded) in lo…hi Hz.
fn alias_power(p: &[f64], bin: usize, lo: f64, hi: f64) -> f64 {
    let n = (p.len() - 1) * 2;
    let hz = SR as f64 / n as f64;
    (0..p.len())
        .filter(|&k| {
            let f = k as f64 * hz;
            let near = (k + 1) % bin <= 2 && k + 1 >= bin;
            f >= lo && f <= hi && !near
        })
        .map(|k| p[k])
        .sum()
}

// ── Part A ──────────────────────────────────────────────────────────────

#[test]
fn a1_aliasing() {
    let bin = 2616; // 3520.7 Hz
    type Wf = Box<dyn Fn(f64, f64) -> f64>;
    let cases: [(&str, Wf, Wf); 3] = [
        ("saw", Box::new(saw_wave), Box::new(|t, _| naive_saw(t))),
        (
            "pulse 0.5",
            Box::new(|t, dt| pulse_wave(t, dt, 0.5)),
            Box::new(|t, _| naive_pulse(t, 0.5)),
        ),
        (
            "pulse 0.25",
            Box::new(|t, dt| pulse_wave(t, dt, 0.25)),
            Box::new(|t, _| naive_pulse(t, 0.25)),
        ),
    ];
    for (name, new, old) in cases.iter() {
        let pn = power(&wave_buf(bin, new));
        let po = power(&wave_buf(bin, old));
        let below = db(alias_power(&po, bin, 20.0, 3400.0) / alias_power(&pn, bin, 20.0, 3400.0));
        let band =
            db(alias_power(&po, bin, 20.0, 10_000.0) / alias_power(&pn, bin, 20.0, 10_000.0));
        println!("A1 {name}: below fundamental {below:.1} dB, 20 Hz–10 kHz {band:.1} dB");
        assert!(below >= 30.0, "{name}: {below} dB below the fundamental");
        assert!(band >= 12.0, "{name}: {band} dB in 20 Hz–10 kHz");
    }
}

#[test]
fn a2_triangle_harmonics() {
    let bin = 327; // 440.08 Hz
    let p = power(&wave_buf(bin, tri_wave));
    let h = |k: usize| p[bin * k];
    let third = db(h(1) / h(3));
    println!(
        "A2 tri: 3rd {third:.1} dB below, 2nd {:.1}, 4th {:.1}",
        db(h(1) / h(2)),
        db(h(1) / h(4))
    );
    assert!((third - 19.0).abs() <= 2.0, "3rd harmonic {third} dB below");
    assert!(db(h(1) / h(2)) >= 40.0 && db(h(1) / h(4)) >= 40.0);
}

#[test]
fn a3_detune_three_peaks() {
    let x = render("saw:440:unison=3:detune=20", 100.0, 4.0);
    let w = hann(&x);
    let mut f = 430.0;
    let mut spec = vec![];
    while f <= 450.0 {
        spec.push((f, goertzel(&w, f)));
        f += 0.25;
    }
    let top = spec.iter().map(|s| s.1).fold(0.0, f32::max);
    let peaks: Vec<f32> = (1..spec.len() - 1)
        .filter(|&i| spec[i].1 > spec[i - 1].1 && spec[i].1 >= spec[i + 1].1)
        .filter(|&i| spec[i].1 >= top * 10f32.powf(-12.0 / 20.0))
        .map(|i| spec[i].0)
        .collect();
    println!("A3 peaks {peaks:?}");
    assert_eq!(peaks.len(), 3, "{peaks:?}");
    for (p, want) in peaks.iter().zip([437.5, 440.0, 442.5]) {
        assert!((p - want).abs() <= 0.5, "{p} vs {want}");
    }
}

fn correlation(l: &[f32], r: &[f32]) -> f32 {
    let (mut lr, mut ll, mut rr) = (0.0f64, 0.0f64, 0.0f64);
    for (a, b) in l.iter().zip(r) {
        lr += (a * b) as f64;
        ll += (a * a) as f64;
        rr += (b * b) as f64;
    }
    (lr / (ll * rr).sqrt()) as f32
}

#[test]
fn a4_spread() {
    let (l, r) = render2("saw:220:unison=7:detune=20:spread=1", 1.0, 1.5, 1.0);
    let c = correlation(&l, &r);
    println!("A4 correlation spread 1: {c}");
    assert!(c < 0.9, "correlation {c}");
    let (l, r) = render2("saw:220:unison=7:detune=20:spread=0", 1.0, 1.5, 1.0);
    assert_eq!(l, r);
}

#[test]
fn a5_sub_oscillator() {
    let x = render("saw:440:sub-osc=0.5", 100.0, 1.0);
    let w = hann(&x);
    let d = 20.0 * (goertzel(&w, 440.0) / goertzel(&w, 220.0)).log10();
    println!("A5 sub {d:.2} dB below the note");
    assert!((d - 6.0).abs() <= 2.0, "{d} dB");
}

#[test]
fn a6_rms_change_against_naive() {
    for f in [110.0, 440.0, 1760.0, 3520.0] {
        let dt = f / SR as f64;
        let n = SR as usize;
        let run = |g: &dyn Fn(f64) -> f64| {
            let mut t = 0.0;
            let mut s = 0.0;
            for _ in 0..n {
                let y = g(t);
                s += y * y;
                t = frac(t + dt);
            }
            (s / n as f64).sqrt()
        };
        let saw_d = 20.0 * (run(&|t| saw_wave(t, dt)) / run(&naive_saw)).log10();
        let pul_d =
            20.0 * (run(&|t| pulse_wave(t, dt, 0.5)) / run(&|t| naive_pulse(t, 0.5))).log10();
        println!("A6 {f} Hz: saw {saw_d:+.3} dB, pulse {pul_d:+.3} dB");
        if f <= 440.0 {
            assert!(saw_d.abs() <= 0.5 && pul_d.abs() <= 0.5);
        }
    }
}

/// Octave-band PSD (dB) at 125 … 8000 Hz of 10 s of a noise colour.
fn noise_bands(color: &str) -> Vec<f64> {
    let mut v = NoiseVoice::new(&format!(":color={color}"), 1.0, 1.0, 0x1234_5678, SR);
    v.gain = 1.0;
    v.gain_decay = 1.0;
    let x: Vec<f64> = (0..(10.0 * SR) as usize).map(|_| v.tick() as f64).collect();
    let n = 65536;
    let mut acc = vec![0.0; n / 2 + 1];
    let mut segs = 0;
    let mut start = 0;
    while start + n <= x.len() {
        let seg: Vec<f64> = x[start..start + n]
            .iter()
            .enumerate()
            .map(|(i, s)| s * 0.5 * (1.0 - (std::f64::consts::TAU * i as f64 / n as f64).cos()))
            .collect();
        for (a, p) in acc.iter_mut().zip(power(&seg)) {
            *a += p;
        }
        segs += 1;
        start += n / 2;
    }
    let hz = SR as f64 / n as f64;
    [125.0, 250.0, 500.0, 1000.0, 2000.0, 4000.0, 8000.0]
        .iter()
        .map(|fc: &f64| {
            let (lo, hi) = (fc / 2f64.sqrt(), fc * 2f64.sqrt());
            let ks: Vec<usize> = (0..acc.len())
                .filter(|&k| k as f64 * hz >= lo && (k as f64 * hz) < hi)
                .collect();
            let band: f64 = ks.iter().map(|&k| acc[k]).sum::<f64>() / segs as f64;
            db(band / (hi - lo))
        })
        .collect()
}

/// Least-squares slope in dB per octave.
fn slope(b: &[f64]) -> f64 {
    let n = b.len() as f64;
    let mx = (n - 1.0) / 2.0;
    let my = b.iter().sum::<f64>() / n;
    let num: f64 = b
        .iter()
        .enumerate()
        .map(|(i, y)| (i as f64 - mx) * (y - my))
        .sum();
    let den: f64 = (0..b.len()).map(|i| (i as f64 - mx).powi(2)).sum();
    num / den
}

#[test]
fn a7_noise_colours() {
    let white = noise_bands("white");
    let mean = white.iter().sum::<f64>() / white.len() as f64;
    println!("A7 white {white:?}");
    assert!(white.iter().all(|b| (b - mean).abs() <= 1.0));
    let pink = slope(&noise_bands("pink"));
    let brown = slope(&noise_bands("brown"));
    println!("A7 pink {pink:.2} dB/oct, brown {brown:.2} dB/oct");
    assert!((pink + 3.0).abs() <= 1.0, "pink {pink}");
    assert!((brown + 6.0).abs() <= 1.5, "brown {brown}");

    let mut d = NoiseVoice::new(":color=dust:density=100", 1.0, 1.0, 0xBEEF, SR);
    d.gain_decay = 1.0;
    let nz = (0..(10.0 * SR) as usize)
        .filter(|_| d.tick() != 0.0)
        .count();
    println!("A7 dust {nz} impulses");
    assert!((800..=1200).contains(&nz), "{nz}");

    let mut l = NoiseVoice::new(":color=lfsr:freq=440", 1.0, 1.0, 0xBEEF, SR);
    l.gain_decay = 1.0;
    let xs: Vec<f32> = (0..SR as usize).map(|_| l.tick()).collect();
    let flips = xs
        .windows(2)
        .filter(|w| w[0].signum() != w[1].signum())
        .count();
    println!("A7 lfsr {flips} sign changes");
    assert!((2800..=4200).contains(&flips), "{flips}");
}

#[test]
fn a8_unison_is_deterministic() {
    let run = || {
        let mut e = AudioEngine::new_for_test(SR);
        for (i, v) in [
            "saw:110:unison=7:spread=0.7",
            "square:220:unison=3:detune=30",
            "tri:330:unison=5:spread=1",
            "saw:55:unison=2:sub-osc=0.5:sync=3",
        ]
        .iter()
        .enumerate()
        {
            e.trigger_raw_v2(v, i as f64 * 0.01, 0.7, 0.01, 1.0, 0.0);
        }
        e.process_block_raw(8192, 0.0)
    };
    assert_eq!(run(), run());
}

/// FNV-1a over the first 8192 frames of trigger_raw_v2(v, 0, 0.8, 0.01, 0.5, 0.3).
fn legacy_hash(v: &str) -> u64 {
    let mut e = AudioEngine::new_for_test(SR);
    e.trigger_raw_v2(v, 0.0, 0.8, 0.01, 0.5, 0.3);
    let mut h: u64 = 0xcbf29ce484222325;
    for s in e.process_block_raw(8192, 0.0) {
        h = (h ^ s.to_bits() as u64).wrapping_mul(0x100000001b3);
    }
    h
}

/// The pre-SYN6 hat voice, step for step: LCG noise → high-pass 8 kHz →
/// exponential decay, panned like the engine. Uses the same Biquad, so it
/// matches on every libm (the hats' f32 coefficients differ between glibc and
/// Apple's libm in the last bit, which a stored hash cannot cover).
fn legacy_hat(gain_scale: f32, dur: f32) -> Vec<f32> {
    let (amp, pan) = (0.8f32, 0.3f32);
    let mut state = 0xDEAD_BEEFu32
        .wrapping_mul(1_664_525)
        .wrapping_add(1_013_904_223);
    let mut hpf = Biquad::highpass(8000.0, 0.7, SR);
    let mut gain = gain_scale * amp;
    let decay = decay_rate(dur, SR);
    let angle = (pan + 1.0) / 2.0 * std::f32::consts::FRAC_PI_2;
    let mut out = Vec::with_capacity(16384);
    for _ in 0..8192 {
        let s = hpf.tick(lcg_next(&mut state)) * gain;
        // QA6: the engine flushes decaying gains below 1e-20 to 0.
        gain = flush_denormal(gain * decay);
        out.push((0.0 + s * angle.cos()).clamp(-1.0, 1.0));
        out.push((0.0 + s * angle.sin()).clamp(-1.0, 1.0));
    }
    out
}

#[test]
fn a9_old_strings() {
    // Captured on the engine before SYN6 (voices without f32 libm calls,
    // identical on macOS and Linux).
    for (v, want) in [
        ("440", 0x4a9f_4c4c_7510_e149u64),
        ("261.63", 0x1a2c_24f2_458d_8862),
        ("bd", 0x7d36_a131_fdfd_80d4),
        ("sd", 0xcdbc_bd2f_ffcc_de33),
        ("noise", 0x5f3d_afae_9c2c_194c),
    ] {
        assert_eq!(legacy_hash(v), want, "{v} changed");
    }
    for (v, gain, dur) in [("hh", 0.5, 0.045), ("oh", 0.4, 1.0)] {
        let mut e = AudioEngine::new_for_test(SR);
        e.trigger_raw_v2(v, 0.0, 0.8, 0.01, 0.5, 0.3);
        let got = e.process_block_raw(8192, 0.0);
        assert!(got == legacy_hat(gain, dur), "{v} changed");
    }
    for v in ["saw:440", "square:440:0.25"] {
        assert!(rms(&render(v, 1.0, 0.2)) > 0.001, "{v}");
    }
}

fn duty(x: &[f32]) -> f32 {
    let (lo, hi) = x
        .iter()
        .fold((f32::MAX, f32::MIN), |(a, b), &s| (a.min(s), b.max(s)));
    let mid = (lo + hi) / 2.0;
    x.iter().filter(|&&s| s > mid).count() as f32 / x.len() as f32
}

#[test]
fn a10_pwm() {
    let x = render("square:220:pw=0.5:pw-rate=0.5:pw-depth=0.4", 100.0, 4.0);
    let w = (0.05 * SR) as usize;
    let d: Vec<f32> = x.chunks(w).filter(|c| c.len() == w).map(duty).collect();
    let (lo, hi) = d
        .iter()
        .fold((1.0f32, 0.0f32), |(a, b), &v| (a.min(v), b.max(v)));
    println!("A10 duty {lo:.2}…{hi:.2}");
    assert!(lo < 0.2 && hi > 0.8);
    let x = render("square:220:pw=0.5:pw-depth=0", 100.0, 1.0);
    assert!(x
        .chunks(w)
        .filter(|c| c.len() == w)
        .map(duty)
        .all(|v| (v - 0.5).abs() <= 0.05));
}

fn strongest_harmonic(x: &[f32], f0: f32) -> usize {
    let w = hann(x);
    (1..=12)
        .max_by(|a, b| {
            goertzel(&w, f0 * *a as f32)
                .partial_cmp(&goertzel(&w, f0 * *b as f32))
                .unwrap()
        })
        .unwrap()
}

#[test]
fn a11_hard_sync() {
    let h = strongest_harmonic(&render("saw:220:sync=4.5", 100.0, 1.0), 220.0);
    println!("A11 synced strongest harmonic {h}");
    assert!(h == 4 || h == 5, "{h}");
    assert_eq!(strongest_harmonic(&render("saw:220", 100.0, 1.0), 220.0), 1);
}

#[test]
#[ignore]
fn bench_supersaw() {
    let mut e = AudioEngine::new_for_test(SR);
    for i in 0..16 {
        e.trigger_raw_v2(
            &format!("saw:{}:unison=7:spread=0.7", 110.0 + i as f32 * 13.0),
            0.0,
            0.5,
            0.01,
            100.0,
            0.0,
        );
    }
    let secs = 10.0;
    let t0 = std::time::Instant::now();
    let blocks = (secs * SR / 128.0) as usize;
    for b in 0..blocks {
        e.process_block_raw(128, b as f64 * 128.0 / SR as f64);
    }
    let rtf = secs as f64 / t0.elapsed().as_secs_f64();
    println!("A12 real-time factor: {rtf:.1}x (16 voices × unison 7)");
    assert!(rtf >= 20.0, "{rtf}");
}

// ── Part B ──────────────────────────────────────────────────────────────

#[test]
fn b1_every_drum_sounds_and_stays_below_the_clamp() {
    for d in DRUM_VOICES {
        let (l, r) = render2(&format!("drum:{d}"), 1.0, 1.5, 2.0);
        let r100 = rms(&l[..(0.1 * SR) as usize]);
        let peak = l.iter().chain(r.iter()).fold(0.0f32, |m, s| m.max(s.abs()));
        println!("B1 {d:>5}: rms100 {r100:.4} peak {peak:.3}");
        assert!(r100 > 0.001, "{d} rms {r100}");
        assert!(peak < 0.99, "{d} peak {peak}");
    }
}

#[test]
fn b2_kick_tune() {
    let a = peak_freq(
        win(&render("drum:bd:decay=2", 1.5, 0.8), 0.2, 0.7),
        30.0,
        130.0,
        0.5,
    );
    let b = peak_freq(
        win(&render("drum:bd:decay=2:tune=12", 1.5, 0.8), 0.2, 0.7),
        30.0,
        130.0,
        0.5,
    );
    println!("B2 {a} Hz, tuned {b} Hz");
    assert!((a / 48.0 - 1.0).abs() <= 0.05 && (b / 96.0 - 1.0).abs() <= 0.05);
}

#[test]
fn b3_kick_decay() {
    let long = rms_db(win(&render("drum:bd:decay=0.8", 1.5, 0.5), 0.3, 0.4));
    let short = rms_db(win(&render("drum:bd:decay=0.2", 1.5, 0.5), 0.3, 0.4));
    println!("B3 {long:.1} vs {short:.1} dB");
    assert!(long - short >= 20.0);
}

/// Share of energy above / below a frequency (FFT of the first 8192 samples).
fn energy_share(x: &[f32], split: f64, above: bool) -> f64 {
    let n = 8192;
    let mut buf: Vec<f64> = x.iter().take(n).map(|s| *s as f64).collect();
    buf.resize(n, 0.0);
    let p = power(&buf);
    let hz = SR as f64 / n as f64;
    let total: f64 = p.iter().sum();
    let part: f64 = p
        .iter()
        .enumerate()
        .filter(|(k, _)| (*k as f64 * hz >= split) == above)
        .map(|(_, v)| v)
        .sum();
    part / total
}

#[test]
fn b4_spectral_balance() {
    let hh = energy_share(&render("drum:hh", 1.5, 0.2), 5000.0, true);
    let bd = energy_share(&render("drum:bd", 1.5, 0.2), 200.0, false);
    println!("B4 hh above 5k {hh:.3}, bd below 200 {bd:.3}");
    assert!(hh >= 0.8 && bd >= 0.8);
}

#[test]
fn b5_clap_bursts() {
    let x = render("drum:cp", 1.5, 0.05);
    let w = (0.002 * SR) as usize;
    let env: Vec<f32> = x[..(0.04 * SR) as usize].chunks(w).map(rms_db).collect();
    // Count rises followed by a ≥ 6 dB dip.
    let (mut peaks, mut hi, mut lo, mut rising) = (0, f32::MIN, f32::MAX, true);
    for &e in &env {
        if rising {
            hi = hi.max(e);
            if e <= hi - 6.0 {
                peaks += 1;
                rising = false;
                lo = e;
            }
        } else {
            lo = lo.min(e);
            if e >= lo + 6.0 {
                rising = true;
                hi = e;
            }
        }
    }
    println!("B5 clap envelope {env:?} → {peaks} peaks");
    assert!(peaks >= 3, "{peaks}");
}

#[test]
fn b6_tom_tune_and_hat_tone() {
    let a = peak_freq(
        win(&render("drum:lt:decay=2", 1.5, 0.8), 0.2, 0.7),
        60.0,
        160.0,
        0.5,
    );
    let b = peak_freq(
        win(&render("drum:lt:decay=2:tune=7", 1.5, 0.8), 0.2, 0.7),
        60.0,
        160.0,
        0.5,
    );
    println!("B6 lt {a} Hz, +7 st {b} Hz");
    assert!((a / 82.0 - 1.0).abs() <= 0.05 && (b / 123.0 - 1.0).abs() <= 0.05);
    let dark = energy_share(&render("drum:hh:tone=0.1", 1.5, 0.2), 8000.0, true);
    let bright = energy_share(&render("drum:hh:tone=0.9", 1.5, 0.2), 8000.0, true);
    println!("B6 hh share above 8k: {dark:.3} vs {bright:.3}");
    assert!(db(bright / dark) >= 3.0);
}

#[test]
fn b7_choke() {
    let mut e = AudioEngine::new_for_test(SR);
    e.trigger_raw_v2("drum:oh", 0.0, 1.0, 0.001, 1.5, 0.0);
    let alone: Vec<f32> = e
        .process_block_raw(4410, 0.0)
        .iter()
        .step_by(2)
        .copied()
        .collect();
    let mut e = AudioEngine::new_for_test(SR);
    e.trigger_raw_v2("drum:oh", 0.0, 1.0, 0.001, 1.5, 0.0);
    e.trigger_raw_v2("drum:hh", 0.05, 0.0, 0.001, 1.5, 0.0);
    let choked: Vec<f32> = e
        .process_block_raw(4410, 0.0)
        .iter()
        .step_by(2)
        .copied()
        .collect();
    let d = rms_db(win(&alone, 0.06, 0.07)) - rms_db(win(&choked, 0.06, 0.07));
    println!("B7 choke {d:.1} dB");
    assert!(d >= 40.0, "{d}");
}

/// One hit of `drum` at time t (alone, or after other voices at amp 0,
/// which consume the engine's running seed but add only silence).
fn drum_hit(drum: &str, t: f64, with_others: bool) -> Vec<f32> {
    let mut e = AudioEngine::new_for_test(SR);
    if with_others {
        for (i, v) in [
            "saw:110:unison=7",
            "noise",
            "drum:hh",
            "fm:sax:220",
            "drum:cp",
            "sd",
        ]
        .iter()
        .enumerate()
        {
            e.trigger_raw_v2(v, t * i as f64 / 7.0, 0.0, 0.001, 0.5, 0.0);
        }
    }
    e.trigger_raw_v2(&format!("drum:{drum}"), t, 0.8, 0.001, 1.5, 0.0);
    let start = (t * SR as f64) as usize;
    let b = e.process_block_raw(start as u32 + 4410, 0.0);
    b[start * 2..].to_vec()
}

#[test]
fn b9_drum_noise_varies_from_hit_to_hit() {
    for d in ["sd", "hh", "cp", "sh"] {
        let a = drum_hit(d, 0.25, false);
        let b = drum_hit(d, 0.5, false);
        assert!(rms(&a) > 0.001 && rms(&b) > 0.001, "{d} silent");
        assert_ne!(a, b, "{d}: two hits at different times are identical");
    }
}

#[test]
fn b10_drum_hit_ignores_other_voices() {
    // Stems sum to the mix: a hit renders the same alone and after other
    // voices have started (with the engine's running seed it would not).
    for d in ["bd", "sd", "hh", "cp", "tb"] {
        assert_eq!(drum_hit(d, 0.3, false), drum_hit(d, 0.3, true), "{d}");
    }
}

#[test]
fn b8_unknown_drum_adds_no_voice() {
    let mut e = AudioEngine::new_for_test(SR);
    e.trigger_raw("drum:nope", 0.0);
    e.process_block_raw(128, 0.0);
    assert!(e.voices.is_empty());
}

// ── Parts C and D ───────────────────────────────────────────────────────

/// Frequency from upward zero crossings (linearly interpolated) in x.
fn crossing_freq(x: &[f32]) -> f32 {
    let ts: Vec<f32> = x
        .windows(2)
        .enumerate()
        .filter(|(_, w)| w[0] < 0.0 && w[1] >= 0.0)
        .map(|(i, w)| i as f32 + w[0] / (w[0] - w[1]))
        .collect();
    (ts.len() - 1) as f32 * SR / (ts[ts.len() - 1] - ts[0])
}

#[test]
fn c_r2_glide() {
    let x = render("saw:261.63:glide-from=130.81:glide=0.1", 100.0, 0.3);
    let early = crossing_freq(win(&x, 0.04, 0.06));
    let late = crossing_freq(win(&x, 0.15, 0.25));
    println!("C-R2 glide {early:.1} Hz → {late:.2} Hz");
    assert!((150.0..=230.0).contains(&early), "{early}");
    assert!((late / 261.63 - 1.0).abs() <= 0.01, "{late}");
}

#[test]
fn c_r1_cutoff_lfo() {
    let mut sl = vec![
        1.0, 0.001, 100.0, 0.0, 400.0, 0.707, 0.0, 0.707, 0.0, 1.0, 0.0, 16.0,
    ];
    sl.extend_from_slice(&[0.0; 3]); // sends
    sl.push(0.0); // gate
    for _ in 0..4 {
        sl.extend_from_slice(&[0.0, 0.001, 0.2, 0.0, 0.1]);
    }
    sl.extend_from_slice(&[0.0, 0.5, 0.0, 1.0, 1.0]);
    sl.extend_from_slice(&[2.0, 0.0, 2.0]); // 2 Hz, phase 0, 2 octaves
    let mut e = AudioEngine::new_for_test(SR);
    e.trigger_v3("saw:110", 0.0, &sl);
    let x: Vec<f32> = e
        .process_block_raw(SR as u32, 0.0)
        .iter()
        .step_by(2)
        .copied()
        .collect();
    let w = (0.05 * SR) as usize;
    let lv: Vec<f32> = x
        .chunks(w)
        .map(|c| 20.0 * goertzel(&hann(c), 1100.0).max(1e-9).log10())
        .collect();
    let (lo, hi) = lv
        .iter()
        .fold((f32::MAX, f32::MIN), |(a, b), &v| (a.min(v), b.max(v)));
    let peaks = (1..lv.len() - 1)
        .filter(|&i| lv[i] > lv[i - 1] && lv[i] >= lv[i + 1] && lv[i] > (lo + hi) / 2.0)
        .count();
    println!("C-R1 1100 Hz level {lo:.1}…{hi:.1} dB, {peaks} peaks: {lv:?}");
    assert!(hi - lo >= 12.0, "swing {}", hi - lo);
    assert_eq!(peaks, 2);
}

#[test]
fn d_r1_every_fm_and_string_preset_sounds() {
    for p in FM_PRESETS {
        assert!(
            rms(&render(&format!("fm:{p}:440"), 1.5, 0.1)) > 0.001,
            "fm {p}"
        );
    }
    for p in KS_PRESETS {
        assert!(
            rms(&render(&format!("ks:{p}:440"), 1.5, 0.1)) > 0.001,
            "ks {p}"
        );
    }
}

#[test]
fn trigger_fields_parse() {
    assert_eq!(arg("440:unison=3", "unison"), Some(3.0));
    assert_eq!(arg("440:unison=3", "detune"), None);
    assert_eq!(arg("440:detune=nan", "detune"), None);
    assert_eq!(arg_str(":color=pink:density=4", "color"), Some("pink"));
    assert_eq!(positional("220:pw=0.3:0.25", 1), Some("0.25"));
    assert_eq!(positional("bd:tune=-5", 0), Some("bd"));
}

#[test]
fn unison_layout_matches_worked_rows() {
    let row = |n: usize| -> Vec<(f64, f64)> {
        (0..n)
            .map(|i| unison_layout(i, n, 20.0, 1.0))
            .map(|(c, _, q)| (c, q))
            .collect()
    };
    let close = |a: &[(f64, f64)], b: &[(f64, f64)]| {
        a.iter()
            .zip(b)
            .all(|(x, y)| (x.0 - y.0).abs() < 0.01 && (x.1 - y.1).abs() < 0.01)
    };
    assert!(close(&row(2), &[(-10.0, -1.0), (10.0, 1.0)]));
    assert!(close(&row(3), &[(-10.0, -1.0), (0.0, 0.0), (10.0, 1.0)]));
    assert!(close(
        &row(7),
        &[
            (-10.0, -1.0),
            (-5.44, 0.6667),
            (-1.92, -0.3333),
            (0.0, 0.0),
            (1.92, 0.3333),
            (5.44, -0.6667),
            (10.0, 1.0)
        ]
    ));
}

#[test]
fn new_voices_render() {
    for v in [
        "tri:440",
        "sine:440",
        "square:440:pw=0.3",
        "saw:440:unison=7:spread=0.7",
        "noise:color=pink",
    ] {
        assert!(rms(&render(v, 1.0, 0.2)) > 0.001, "{v}");
    }
}
