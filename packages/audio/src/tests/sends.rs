use super::*;

const SR: f32 = 44100.0;

/// trigger_v3 slots with defaults for 0–11 and the given sends in 12–14.
fn slots(room: f32, delay: f32, orbit: f32) -> Vec<f32> {
    vec![
        1.0, 0.001, 1.5, 0.0, 0.0, 0.707, 0.0, 0.707, 0.0, 1.0, 0.0, 16.0, room, delay, orbit,
    ]
}

/// Render `blocks` 128-frame blocks; return the per-bus sum of |x|.
fn bus_energy(e: &mut AudioEngine, blocks: usize) -> [f32; N_BUSES] {
    let mut acc = [0.0f32; N_BUSES];
    for b in 0..blocks {
        let t = (b * 128) as f64 / SR as f64;
        let buf = e.process_block_buses_raw(128, t);
        for (k, slot) in acc.iter_mut().enumerate() {
            *slot += buf[k * 256..(k + 1) * 256]
                .iter()
                .map(|x| x.abs())
                .sum::<f32>();
        }
    }
    acc
}

#[test]
fn room_on_orbit_2_writes_only_dry_and_room_bus_3() {
    let mut e = AudioEngine::new_for_test(SR);
    e.trigger_v3("440", 0.0, &slots(0.5, 0.0, 2.0));
    let acc = bus_energy(&mut e, 40);
    for (k, v) in acc.iter().enumerate() {
        if k == 0 || k == 3 {
            assert!(*v > 0.0, "bus {k} should carry signal");
        } else {
            assert_eq!(*v, 0.0, "bus {k} should be silent");
        }
    }
    // room 0.5 → the send is half the (unclamped) dry level
    let ratio = acc[3] / acc[0];
    assert!((ratio - 0.5).abs() < 1e-3, "room/dry ratio {ratio}");
}

#[test]
fn delay_on_orbit_1_writes_delay_bus_6() {
    let mut e = AudioEngine::new_for_test(SR);
    e.trigger_v3("440", 0.0, &slots(0.0, 0.8, 1.0));
    let acc = bus_energy(&mut e, 20);
    for (k, v) in acc.iter().enumerate() {
        if k == 0 || k == 1 + N_ORBITS + 1 {
            assert!(*v > 0.0, "bus {k} should carry signal");
        } else {
            assert_eq!(*v, 0.0, "bus {k} should be silent");
        }
    }
}

#[test]
fn room_0_leaves_send_buses_exactly_zero() {
    let mut e = AudioEngine::new_for_test(SR);
    e.trigger_v3("440", 0.0, &slots(0.0, 0.0, 0.0));
    e.trigger_v3("bd", 0.0, &slots(0.0, 0.0, 3.0));
    for b in 0..40 {
        let buf = e.process_block_buses_raw(128, (b * 128) as f64 / SR as f64);
        assert!(buf[256..].iter().all(|x| x.to_bits() == 0), "block {b}");
    }
}

#[test]
fn sends_clamp_and_out_of_range_orbit_uses_3() {
    let s = Sends::new(1.7, -0.2, 7.0);
    assert_eq!(
        s,
        Sends {
            room: 1.0,
            delay: 0.0,
            orbit: 3
        }
    );
    assert_eq!(Sends::new(f32::NAN, 0.5, -2.0).orbit, 0);
    assert_eq!(Sends::new(0.0, 0.0, 1.4).orbit, 1);
    // missing trailing slots = no sends (TL7a messages stay valid)
    let p = params_v3(&[1.0, 0.001, 1.5, 0.0]);
    assert_eq!(p.sends, Sends::OFF);
}

/// Dry bus of process_block_buses_raw is bit-identical to process_block_raw,
/// with and without sends on the voices.
#[test]
fn dry_bus_is_bit_identical_to_process_block_raw() {
    let mut a = AudioEngine::new_for_test(SR);
    let mut b = AudioEngine::new_for_test(SR);
    for e in [&mut a, &mut b] {
        e.trigger_v3("440", 0.0, &slots(0.6, 0.3, 1.0));
        e.trigger_v3("saw:110", 0.01, &slots(0.0, 0.9, 3.0));
        e.trigger_raw("sd", 0.02);
        e.trigger_v2("ks:guitar:196", 0.05, 0.8, 0.001, 1.5, -0.4);
    }
    for blk in 0..200 {
        let t = (blk * 128) as f64 / SR as f64;
        let raw = a.process_block_raw(128, t);
        let bus = b.process_block_buses_raw(128, t);
        for i in 0..256 {
            assert_eq!(raw[i].to_bits(), bus[i].to_bits(), "block {blk} sample {i}");
        }
    }
}

#[test]
fn bus_buffer_is_not_reallocated_across_1000_blocks() {
    let mut e = AudioEngine::new_for_test(SR);
    let ptr = e.bus.as_ptr();
    let cap = e.bus.capacity();
    for blk in 0..1000 {
        if blk % 50 == 0 {
            e.trigger_v3("440", (blk * 128) as f64 / SR as f64, &slots(0.5, 0.5, 2.0));
        }
        let out = e.process_block_buses_raw(128, (blk * 128) as f64 / SR as f64);
        assert_eq!(out.as_ptr(), ptr, "block {blk}");
    }
    assert_eq!(e.bus.as_ptr(), ptr);
    assert_eq!(e.bus.capacity(), cap);
}
