use super::{CurveType, Transition};

#[test]
fn linear_values_at_quartiles() {
    let mut tr = Transition::new(0.0, 1.0, 100, CurveType::Linear);
    for _ in 0..25 {
        tr.tick();
    }
    assert!((tr.interpolate(0.25) - 0.25).abs() < 1e-5);
    for _ in 0..25 {
        tr.tick();
    }
    assert!((tr.interpolate(0.5) - 0.5).abs() < 1e-5);
    for _ in 0..25 {
        tr.tick();
    }
    assert!((tr.interpolate(0.75) - 0.75).abs() < 1e-5);
}

#[test]
fn exp_midpoint_below_linear() {
    let tr = Transition::new(0.0, 1.0, 100, CurveType::Exp);
    assert!(
        tr.interpolate(0.5) < 0.5,
        "exp at t=0.5 should be < 0.5, got {}",
        tr.interpolate(0.5)
    );
}

#[test]
fn sine_midpoint_at_half() {
    let tr = Transition::new(0.0, 1.0, 100, CurveType::Sine);
    assert!(
        (tr.interpolate(0.5) - 0.5).abs() < 1e-5,
        "sine at t=0.5 should be ≈0.5, got {}",
        tr.interpolate(0.5)
    );
}

#[test]
fn clamps_at_end_value_no_overshoot() {
    let mut tr = Transition::new(0.0, 1.0, 100, CurveType::Linear);
    for _ in 0..200 {
        tr.tick();
    }
    assert!((tr.tick() - 1.0).abs() < 1e-6, "should hold at end value");
}

#[test]
fn start_value_at_t_zero() {
    let tr = Transition::new(0.3, 0.9, 100, CurveType::Linear);
    assert!((tr.interpolate(0.0) - 0.3).abs() < 1e-6);
}

#[test]
fn end_value_at_t_one() {
    let tr = Transition::new(0.3, 0.9, 100, CurveType::Sine);
    assert!((tr.interpolate(1.0) - 0.9).abs() < 1e-6);
}

#[test]
fn zero_duration_clamps_to_end() {
    let mut tr = Transition::new(0.0, 1.0, 0, CurveType::Linear);
    assert!((tr.tick() - 1.0).abs() < 1e-6);
}

#[test]
#[cfg(target_arch = "wasm32")]
fn amp_transition_applied_in_engine() {
    use super::AudioEngine;
    let mut eng = AudioEngine::new(44100.0);
    eng.start_transition("amp", 0.0, 1.0, 44100, "linear");
    assert!(eng.amp_transition.is_some());
    eng.clear_transitions();
    assert!(eng.amp_transition.is_none());
}
