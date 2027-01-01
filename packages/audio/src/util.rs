use wasm_bindgen::prelude::*;

#[wasm_bindgen]
extern "C" {
    #[wasm_bindgen(js_namespace = console)]
    pub(crate) fn log(s: &str);
    #[wasm_bindgen(js_namespace = console)]
    pub(crate) fn warn(s: &str);
}

/// `console.warn` in the browser, stderr in native tests (the wasm-bindgen
/// import panics outside wasm32).
pub(crate) fn engine_warn(msg: &str) {
    #[cfg(target_arch = "wasm32")]
    warn(msg);
    #[cfg(not(target_arch = "wasm32"))]
    eprintln!("{msg}");
}

// ── LCG noise ──────────────────────────────────────────────────────────────

pub(crate) fn lcg_next(state: &mut u32) -> f32 {
    *state = state.wrapping_mul(1_664_525).wrapping_add(1_013_904_223);
    (*state as f32 / u32::MAX as f32).mul_add(2.0, -1.0)
}

// ── Decay rate: reach 1e-5 from 1.0 over `dur_secs` ──────────────────────

pub(crate) fn decay_rate(dur_secs: f32, sr: f32) -> f32 {
    let n = (dur_secs * sr).max(1.0);
    (1e-5_f32).powf(1.0 / n)
}

// ── Trigger string fields (Phase SYN6) ─────────────────────────────────────
// "<voice>[:<positional>]…[:<key>=<value>]…" — named fields in any order,
// absent = default, unknown keys ignored. Parsing walks `split(':')`: no
// allocation.

/// Named field as a string, e.g. arg_str("440:color=pink", "color") == Some("pink").
pub(crate) fn arg_str<'a>(rest: &'a str, key: &str) -> Option<&'a str> {
    rest.split(':').find_map(|f| match f.split_once('=') {
        Some((k, v)) if k == key => Some(v),
        _ => None,
    })
}

/// Named numeric field, e.g. arg("440:unison=3", "unison") == Some(3.0).
/// Non-finite values count as absent.
pub(crate) fn arg(rest: &str, key: &str) -> Option<f32> {
    arg_str(rest, key)
        .and_then(|v| v.parse::<f32>().ok())
        .filter(|x| x.is_finite())
}

/// n-th field without '='.
pub(crate) fn positional(rest: &str, n: usize) -> Option<&str> {
    rest.split(':').filter(|f| !f.contains('=')).nth(n)
}

// ── Denormal flushing (Phase QA6) ──────────────────────────────────────────
// WebAssembly has no flush-to-zero mode: subnormal floats take the slow path
// on x86. Filter state, delay lines and decaying gains flush values below
// this floor (−400 dBFS, far above f32::MIN_POSITIVE ≈ 1.18e-38) to 0.

pub(crate) const DENORMAL_FLOOR: f32 = 1e-20;

#[inline]
pub(crate) fn flush_denormal(x: f32) -> f32 {
    if x.abs() < DENORMAL_FLOOR {
        0.0
    } else {
        x
    }
}
