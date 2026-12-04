use js_sys::Float32Array;
use std::collections::VecDeque;
use wasm_bindgen::prelude::*;

use crate::*;

// ── AudioEngine ────────────────────────────────────────────────────────────

#[wasm_bindgen]
pub struct AudioEngine {
    pub(crate) sample_rate: f32,
    /// Sounding voices plus stolen voices fading out, capacity VOICE_SLOTS
    /// (never grows in `render`).
    pub(crate) voices: Vec<ActiveVoice>,
    /// Phase QA2: voices built at trigger time, sorted by ascending onset
    /// time; equal times keep trigger order. The scheduler triggers in time
    /// order, so an insert is normally a `push_back`; the next due event is
    /// `front()` and draining is `pop_front()` (no shifting, no allocation).
    pub(crate) pending: VecDeque<Scheduled>,
    pub(crate) noise_seed: u32,
    pub(crate) amp_transition: Option<Transition>,
    pub(crate) pan_transition: Option<Transition>,
    /// Phase TL7b: pre-allocated bus buffer for `process_block_buses_raw`,
    /// layout [bus][frame][channel] for the current block length n.
    pub(crate) bus: Vec<f32>,
    /// Phase QA2: pre-allocated dry output buffer for `process_block_into`.
    pub(crate) out: Vec<f32>,
    /// Phase QA2 counters (saturating; `stop_all` keeps them).
    pub(crate) invalid_drops: u32,
    pub(crate) queue_cap_drops: u32,
    pub(crate) voice_cap_drops: u32,
    pub(crate) nonfinite_kills: u32,
    /// Phase QA6: voices stolen at the voice cap (saturating).
    pub(crate) voices_stolen: u32,
    /// Phase QA6: steal fade length in samples, `steal_fade_len(sr)`.
    pub(crate) steal_fade_len: u32,
    /// Phase VIZ1: meter slot for the next scheduled event (-1 = none);
    /// set by `meter_next`, consumed by the next trigger call.
    pub(crate) next_meter: i8,
    /// Phase VIZ1: N_METERS rings of METER_LEN samples, [slot][sample],
    /// all written at `meter_pos` (they advance together).
    pub(crate) meter_rings: Vec<f32>,
    pub(crate) meter_pos: usize,
    /// Phase VIZ1: decaying absolute peak per slot (20 dB/s).
    pub(crate) meter_peaks: [f32; N_METERS],
    /// Phase VIZ1: per-sample peak decay factor, 10^(-1/sr).
    pub(crate) meter_decay: f32,
    /// Phase VIZ1: pre-allocated output of `meter_snapshot`.
    pub(crate) meter_snap: Vec<f32>,
}

#[wasm_bindgen]
impl AudioEngine {
    #[wasm_bindgen(constructor)]
    pub fn new(sample_rate: f32) -> AudioEngine {
        log(&format!(
            "[REPuLse WASM] PCM engine ready (sr={})",
            sample_rate
        ));
        AudioEngine::with_sample_rate(sample_rate)
    }

    /// Start a parameter transition. Replaces any existing transition for that param.
    /// param: "amp" or "pan"
    /// duration_samples: pre-computed on the JS side from bars * BPM * sample_rate
    /// A non-finite start or end is ignored (the current transition stays)
    /// and counted in `invalid_drops`.
    pub fn start_transition(
        &mut self,
        param: &str,
        start: f32,
        end: f32,
        duration_samples: u64,
        curve: &str,
    ) {
        if !(start.is_finite() && end.is_finite()) {
            bump(&mut self.invalid_drops);
            return;
        }
        let tr = Transition::new(start, end, duration_samples, CurveType::from_str(curve));
        match param {
            "amp" => self.amp_transition = Some(tr),
            "pan" => self.pan_transition = Some(tr),
            _ => warn(&format!(
                "[REPuLse WASM] unknown transition param: {}",
                param
            )),
        }
    }

    /// Clear all active transitions (called by stop_all).
    pub fn clear_transitions(&mut self) {
        self.amp_transition = None;
        self.pan_transition = None;
    }

    /// Schedule a sound event at the given AudioContext time (uses default parameters).
    pub fn trigger(&mut self, value: &str, time: f64) {
        self.schedule(value, time, EventParams::DEFAULT);
    }

    /// Phase VIZ1: meter the next triggered event (any trigger kind) on slot
    /// 0..N_METERS; any other value means not metered. Consumed by the next
    /// trigger call, so the main thread sends it right before each trigger.
    pub fn meter_next(&mut self, slot: i32) {
        self.next_meter = if (0..N_METERS as i32).contains(&slot) {
            slot as i8
        } else {
            -1
        };
    }

    /// Phase VIZ1: fill the pre-allocated snapshot buffer and return a
    /// pointer to its METER_SNAPSHOT_LEN floats in WASM memory: per slot the
    /// last METER_LEN samples, oldest first, then N_METERS peaks, then
    /// N_METERS RMS values (over the ring). No allocation.
    pub fn meter_snapshot(&mut self) -> *const f32 {
        self.fill_meter_snapshot().as_ptr()
    }

    /// Phase VIZ1: METER_SNAPSHOT_LEN.
    pub fn meter_snapshot_len(&self) -> u32 {
        METER_SNAPSHOT_LEN as u32
    }

    /// Schedule a sound event with explicit synthesis parameters.
    pub fn trigger_v2(
        &mut self,
        value: &str,
        time: f64,
        amp: f32,
        attack: f32,
        decay: f32,
        pan: f32,
    ) {
        self.schedule(value, time, EventParams::v2(amp, attack, decay, pan));
    }

    /// Schedule a sound event with a parameter slot array (Phase TL7a).
    ///
    /// Slot layout (fixed; later phases append, never reorder):
    /// 0 amp · 1 attack · 2 decay · 3 pan · 4 lpf · 5 resonance · 6 hpf · 7 hpq
    /// 8 bpf · 9 bpq · 10 shape · 11 crush        (filter slots: 0.0 = off)
    /// 12 room · 13 delay · 14 orbit              (Phase TL7b sends)
    /// 15–40                                     (Phase TL7c, see Tl7cParams)
    /// 41 lp LFO rate Hz · 42 start phase · 43 depth octaves (Phase SYN6)
    ///
    /// A missing trailing slot means its default.
    pub fn trigger_v3(&mut self, value: &str, time: f64, params: &[f32]) {
        self.schedule(value, time, params_v3(params));
    }

    /// Generate one audio quantum. Returns an interleaved stereo Float32Array of
    /// `n_samples * 2` values: [L0, R0, L1, R1, …].
    /// `current_time` = AudioWorkletGlobalScope.currentTime at the block start.
    ///
    /// Allocates a new JS array per call; kept for compatibility. worklet.js
    /// uses the allocation-free `render_block` instead.
    pub fn process_block(&mut self, n_samples: u32, current_time: f64) -> Float32Array {
        let buf = self.process_block_into(n_samples, current_time);
        let arr = Float32Array::new_with_length(buf.len() as u32);
        arr.copy_from(buf);
        arr
    }

    /// Generate one audio quantum into all buses (Phase TL7b). Returns
    /// `N_BUSES · n_samples · 2` floats, layout [bus][frame][channel]:
    /// bus 0 = dry (identical to `process_block`), 1..=4 = room sends of
    /// orbits 0–3, 5..=8 = delay sends of orbits 0–3.
    ///
    /// Allocates a new JS array per call; kept for compatibility. worklet.js
    /// uses the allocation-free `render_block_buses` instead.
    pub fn process_block_buses(&mut self, n_samples: u32, current_time: f64) -> Float32Array {
        let buf = self.process_block_buses_raw(n_samples, current_time);
        let arr = Float32Array::new_with_length(buf.len() as u32);
        arr.copy_from(buf);
        arr
    }

    /// Phase QA2: render one quantum into the engine's dry buffer and return a
    /// pointer to its `n_samples · 2` interleaved floats in WASM memory (valid
    /// until the next render call or memory growth). No allocation.
    pub fn render_block(&mut self, n_samples: u32, current_time: f64) -> *const f32 {
        self.process_block_into(n_samples, current_time).as_ptr()
    }

    /// Phase QA2: `process_block_buses` without the copy — returns a pointer
    /// to the `N_BUSES · n_samples · 2` floats of the bus buffer.
    pub fn render_block_buses(&mut self, n_samples: u32, current_time: f64) -> *const f32 {
        self.process_block_buses_raw(n_samples, current_time)
            .as_ptr()
    }

    /// Number of buses in the `render_block_buses` output (N_BUSES).
    pub fn bus_count(&self) -> u32 {
        N_BUSES as u32
    }

    pub fn stop_all(&mut self) {
        self.voices.clear();
        self.pending.clear();
        self.clear_transitions();
        // VIZ1: meters go flat with the sound.
        self.next_meter = -1;
        self.meter_rings.fill(0.0);
        self.meter_peaks = [0.0; N_METERS];
    }

    /// Events and transitions dropped for invalid input (non-finite time or
    /// transition value, invalid frequency, unknown drum voice).
    pub fn invalid_drops(&self) -> u32 {
        self.invalid_drops
    }

    /// Triggers dropped because MAX_PENDING events were already waiting.
    pub fn queue_cap_drops(&self) -> u32 {
        self.queue_cap_drops
    }

    /// Due events dropped at the voice cap because all MAX_FADING fade slots
    /// were busy (Phase QA6; normally 0, the cap steals a voice instead).
    pub fn voice_cap_drops(&self) -> u32 {
        self.voice_cap_drops
    }

    /// Phase QA6: voices stolen (faded out over 5 ms) to admit a new voice
    /// while MAX_VOICES were sounding.
    pub fn voices_stolen(&self) -> u32 {
        self.voices_stolen
    }

    /// Voices removed because they produced a non-finite sample.
    pub fn nonfinite_kills(&self) -> u32 {
        self.nonfinite_kills
    }

    /// Phase TEST2: voices currently sounding (≤ MAX_VOICES); since QA6
    /// stolen voices that fade out are not counted. Read-only; the render
    /// path does not touch it.
    pub fn active_voice_count(&self) -> u32 {
        self.voices.iter().filter(|v| !v.stolen).count() as u32
    }

    /// Phase TEST2: triggered voices waiting for their start time
    /// (≤ MAX_PENDING). Read-only.
    pub fn pending_voice_count(&self) -> u32 {
        self.pending.len() as u32
    }
}

impl AudioEngine {
    /// Shared constructor: every buffer the render path uses is reserved here.
    pub(crate) fn with_sample_rate(sample_rate: f32) -> AudioEngine {
        AudioEngine {
            sample_rate,
            voices: Vec::with_capacity(VOICE_SLOTS),
            pending: VecDeque::with_capacity(PENDING_RESERVE),
            noise_seed: 0xDEAD_BEEF,
            amp_transition: None,
            pan_transition: None,
            bus: vec![0.0; BUS_FRAMES * 2 * N_BUSES],
            out: vec![0.0; BUS_FRAMES * 2],
            invalid_drops: 0,
            queue_cap_drops: 0,
            voice_cap_drops: 0,
            nonfinite_kills: 0,
            voices_stolen: 0,
            steal_fade_len: steal_fade_len(sample_rate),
            next_meter: -1,
            meter_rings: vec![0.0; N_METERS * METER_LEN],
            meter_pos: 0,
            meter_peaks: [0.0; N_METERS],
            meter_decay: 10f32.powf(-1.0 / sample_rate.max(1.0)),
            meter_snap: vec![0.0; METER_SNAPSHOT_LEN],
        }
    }

    /// Phase VIZ1: see `meter_snapshot`.
    pub fn fill_meter_snapshot(&mut self) -> &[f32] {
        let pos = self.meter_pos;
        for s in 0..N_METERS {
            let ring = &self.meter_rings[s * METER_LEN..(s + 1) * METER_LEN];
            let out = &mut self.meter_snap[s * METER_LEN..(s + 1) * METER_LEN];
            let older = METER_LEN - pos;
            out[..older].copy_from_slice(&ring[pos..]);
            out[older..].copy_from_slice(&ring[..pos]);
            let sq: f32 = ring.iter().map(|x| x * x).sum();
            self.meter_snap[N_METERS * METER_LEN + s] = self.meter_peaks[s];
            self.meter_snap[N_METERS * METER_LEN + N_METERS + s] = (sq / METER_LEN as f32).sqrt();
        }
        &self.meter_snap
    }

    #[cfg(test)]
    pub fn new_for_test(sample_rate: f32) -> AudioEngine {
        AudioEngine::with_sample_rate(sample_rate)
    }

    #[cfg(test)]
    pub fn trigger_raw(&mut self, value: &str, time: f64) {
        self.schedule(value, time, EventParams::DEFAULT);
    }

    #[cfg(test)]
    pub fn trigger_raw_v2(
        &mut self,
        value: &str,
        time: f64,
        amp: f32,
        attack: f32,
        decay: f32,
        pan: f32,
    ) {
        self.schedule(value, time, EventParams::v2(amp, attack, decay, pan));
    }

    /// Pure-Rust stereo render — no JS types. Returns interleaved [L0, R0, L1, …].
    /// The dry signal only: send levels are ignored here. Allocates the
    /// returned Vec (tests); the audio path uses `process_block_into`.
    pub fn process_block_raw(&mut self, n_samples: u32, current_time: f64) -> Vec<f32> {
        self.process_block_into(n_samples, current_time).to_vec()
    }

    /// Render one block of the dry signal into the pre-allocated `out` buffer
    /// and return it, interleaved [L0, R0, L1, …]. The buffer only grows when
    /// n exceeds its length (never for 128-frame render quanta).
    pub fn process_block_into(&mut self, n_samples: u32, current_time: f64) -> &[f32] {
        let n = n_samples as usize;
        let len = n * 2;
        if self.out.len() < len {
            self.out.resize(len, 0.0);
        }
        let mut out = std::mem::take(&mut self.out);
        out[..len].fill(0.0);
        if n > 0 {
            self.render(n, current_time, &mut out[..len], false);
        }
        self.out = out;
        &self.out[..len]
    }

    /// Render one block into the pre-allocated bus buffer (Phase TL7b) and
    /// return it, layout [bus][frame][channel]; see `process_block_buses`.
    /// Bus 0 is bit-identical to `process_block_raw`. The buffer only grows
    /// when n exceeds its capacity (never for 128-frame render quanta).
    pub fn process_block_buses_raw(&mut self, n_samples: u32, current_time: f64) -> &[f32] {
        let n = n_samples as usize;
        let len = N_BUSES * n * 2;
        if self.bus.len() < len {
            self.bus.resize(len, 0.0);
        }
        let mut bus = std::mem::take(&mut self.bus);
        bus[..len].fill(0.0);
        if n > 0 {
            self.render(n, current_time, &mut bus, true);
        }
        self.bus = bus;
        &self.bus[..len]
    }

    /// Shared render loop. `out` holds at least n·2 floats (dry, interleaved);
    /// with `sends`, it holds N_BUSES·n·2 zeroed floats and each voice is also
    /// added to the room/delay bus of its orbit. The engine's amp/pan
    /// transitions and the output clamp apply to the dry bus only.
    ///
    /// Phase QA2: no heap allocation. Voices were built at trigger time;
    /// due ones are popped off the sorted queue into `voices` (capacity
    /// VOICE_SLOTS). Removing finished voices frees their buffers here.
    pub(crate) fn render(&mut self, n: usize, current_time: f64, out: &mut [f32], sends: bool) {
        let sr = self.sample_rate;
        let block_end = current_time + n as f64 / sr as f64;
        let mut kills = 0u32;

        let stride = n * 2;
        let decay = self.meter_decay;
        let fade_len = self.steal_fade_len;
        for i in 0..n {
            // VIZ1: this sample's mono dry sum per meter slot.
            let mut macc = [0.0f32; N_METERS];
            // Activate every event due at or before sample i.
            while let Some(next) = self.pending.front() {
                if next.time >= block_end {
                    break;
                }
                let idx = if next.time <= current_time {
                    0
                } else {
                    ((next.time - current_time) * sr as f64).floor() as usize
                };
                if idx.min(n - 1) > i {
                    break;
                }
                if let Some(s) = self.pending.pop_front() {
                    self.admit(s.voice);
                }
            }

            let mut l = 0.0f32;
            let mut r = 0.0f32;
            for av in self.voices.iter_mut() {
                if av.dead {
                    continue;
                }
                // TL7c: envelopes and vibrato at control rate.
                let m = &mut av.mods;
                if m.active() && m.age % MOD_PERIOD == 0 {
                    let t = m.age as f32 / sr;
                    if m.filter_env {
                        av.inserts.modulate(t, m.gate, sr);
                        if let Some(ib) = av.inserts_b.as_mut() {
                            ib.modulate(t, m.gate, sr);
                        }
                    }
                    if m.penv.is_some() || m.vib > 0.0 {
                        m.pitch = 2.0_f64.powf(m.semitones(t) as f64 / 12.0);
                    }
                }
                m.age = m.age.wrapping_add(1);
                let (a, b) = av.voice.tick2(sr, m.pitch);
                let sa = av.inserts.tick(a);
                let sb = match av.inserts_b.as_mut() {
                    Some(ib) => ib.tick(b),
                    None => sa,
                };
                // QA2 safety net: a voice that goes non-finite is removed.
                if !(sa.is_finite() && sb.is_finite()) {
                    av.dead = true;
                    kills = kills.saturating_add(1);
                    continue;
                }
                // QA6: a stolen voice fades out linearly over fade_len samples.
                let (sa, sb) = if av.stolen {
                    let g = av.fade_left as f32 / fade_len as f32;
                    av.fade_left = av.fade_left.saturating_sub(1);
                    (sa * g, sb * g)
                } else {
                    (sa, sb)
                };
                let angle = (av.pan + 1.0) / 2.0 * std::f32::consts::FRAC_PI_2;
                let (vl, vr) = (sa * angle.cos(), sb * angle.sin());
                l += vl;
                r += vr;
                if av.meter >= 0 {
                    macc[av.meter as usize] += 0.5 * (vl + vr);
                }
                if sends {
                    let Sends { room, delay, orbit } = av.sends;
                    if room > 0.0 {
                        let k = (1 + orbit) * stride + i * 2;
                        out[k] += vl * room;
                        out[k + 1] += vr * room;
                    }
                    if delay > 0.0 {
                        let k = (1 + N_ORBITS + orbit) * stride + i * 2;
                        out[k] += vl * delay;
                        out[k + 1] += vr * delay;
                    }
                }
            }

            let amp_scale = if let Some(ref mut tr) = self.amp_transition {
                tr.tick()
            } else {
                1.0
            };

            let (dl, dr) = if let Some(ref mut tr) = self.pan_transition {
                let pan_val = tr.tick().clamp(-1.0, 1.0);
                let bal_angle = (pan_val + 1.0) / 2.0 * std::f32::consts::FRAC_PI_2;
                (
                    (l + r) * bal_angle.cos() * amp_scale,
                    (l + r) * bal_angle.sin() * amp_scale,
                )
            } else {
                (l * amp_scale, r * amp_scale)
            };
            out[i * 2] = clamp_out(dl);
            out[i * 2 + 1] = clamp_out(dr);

            let pos = self.meter_pos;
            for (s, &v) in macc.iter().enumerate() {
                let v = if v.is_finite() { v } else { 0.0 };
                self.meter_rings[s * METER_LEN + pos] = v;
                let p = flush_denormal(self.meter_peaks[s] * decay);
                self.meter_peaks[s] = if v.abs() > p { v.abs() } else { p };
            }
            self.meter_pos = (pos + 1) % METER_LEN;
        }
        self.voices
            .retain(|av| !(av.dead || av.voice.is_silent() || (av.stolen && av.fade_left == 0)));
        self.nonfinite_kills = self.nonfinite_kills.saturating_add(kills);
    }

    /// Move a due voice into `voices` (applying its hat choke). When
    /// MAX_VOICES non-stolen voices sound, steal one first (Phase QA6,
    /// `pick_victim`); the victim fades out in one of the MAX_FADING extra
    /// slots. Only when every fade slot is busy is the new voice dropped.
    /// Never grows `voices` (capacity VOICE_SLOTS).
    pub(crate) fn admit(&mut self, voice: ActiveVoice) {
        let fading = self.voices.iter().filter(|v| v.stolen).count();
        if self.voices.len() - fading >= MAX_VOICES {
            let victim = if fading < MAX_FADING {
                pick_victim(&self.voices)
            } else {
                None
            };
            let Some(i) = victim else {
                bump(&mut self.voice_cap_drops);
                return;
            };
            let av = &mut self.voices[i];
            av.stolen = true;
            av.fade_left = self.steal_fade_len;
            bump(&mut self.voices_stolen);
        }
        if let Voice::Drum(d) = &voice.voice {
            if d.choke != 0 {
                let sr = self.sample_rate;
                for av in self.voices.iter_mut() {
                    if let Voice::Drum(o) = &mut av.voice {
                        if o.choke == d.choke {
                            o.choke(sr);
                        }
                    }
                }
            }
        }
        self.voices.push(voice);
    }

    /// Validate, build and queue one event (every trigger entry point).
    /// Order: time check → queue cap → build (frequency check, seed) → sorted
    /// insert. All allocation of the event happens here, never in `render`.
    pub(crate) fn schedule(&mut self, value: &str, time: f64, p: EventParams) {
        // VIZ1: the meter slot belongs to this trigger, even a dropped one.
        let meter = std::mem::replace(&mut self.next_meter, -1);
        if !time.is_finite() {
            bump(&mut self.invalid_drops);
            return;
        }
        if self.pending.len() >= MAX_PENDING {
            bump(&mut self.queue_cap_drops);
            return;
        }
        let p = p.sanitised();
        match self.build_voice(value, time, &p) {
            Some(mut voice) => {
                voice.meter = meter;
                // After every queued event with time ≤ this one.
                let at = self.pending.partition_point(|q| q.time <= time);
                self.pending.insert(at, Scheduled { time, voice });
            }
            None => bump(&mut self.invalid_drops),
        }
    }

    pub(crate) fn next_seed(&mut self) -> u32 {
        self.noise_seed = self
            .noise_seed
            .wrapping_mul(1_664_525)
            .wrapping_add(1_013_904_223);
        self.noise_seed
    }

    /// Build the complete voice of one event (trigger time). None drops the
    /// event: an invalid frequency (checked before the seed is drawn) or an
    /// unknown drum voice (after it, as before QA2). Formulas and the order
    /// of RNG calls are those of the pre-QA2 `activate`.
    pub(crate) fn build_voice(
        &mut self,
        value: &str,
        time: f64,
        p: &EventParams,
    ) -> Option<ActiveVoice> {
        let sr = self.sample_rate;
        let value = value.trim_start_matches(':');

        // QA2: the frequency field of this voice kind, if it has one.
        let freq_field = if let Some(rest) = value
            .strip_prefix("saw:")
            .or_else(|| value.strip_prefix("square:"))
            .or_else(|| value.strip_prefix("tri:"))
            .or_else(|| value.strip_prefix("sine:"))
        {
            Some(positional(rest, 0))
        } else if value == "noise" || value.starts_with("noise:") || value.starts_with("drum:") {
            None
        } else if let Some(rest) = value.strip_prefix("fm:") {
            if rest.chars().next().unwrap_or('0').is_ascii_digit() {
                Some(rest.split(':').next())
            } else {
                Some(rest.split_once(':').map(|(_, f)| f))
            }
        } else if let Some(rest) = value.strip_prefix("ks:") {
            Some(rest.split_once(':').map(|(_, f)| f))
        } else if matches!(value, "bd" | "sd" | "hh" | "oh") {
            None
        } else {
            Some(Some(value))
        };
        let freq = match freq_field {
            Some(f) => parse_freq(f)?,
            None => 440.0,
        };

        let seed = self.next_seed();
        let amp = p.amp;
        let inserts = Inserts::new(&p.inserts, &p.tl7c, sr);
        let mods = Mods::new(&p.tl7c, inserts.has_envelope());

        let osc = |wave: Wave, rest: &str| {
            Voice::Osc(OscVoice::new(wave, rest, amp, p.attack, p.decay, sr))
        };
        let voice = if let Some(rest) = value.strip_prefix("saw:") {
            osc(Wave::Saw, rest)
        } else if let Some(rest) = value.strip_prefix("square:") {
            osc(Wave::Pulse, rest)
        } else if let Some(rest) = value.strip_prefix("tri:") {
            osc(Wave::Tri, rest)
        } else if let Some(rest) = value.strip_prefix("sine:") {
            osc(Wave::Sine, rest)
        } else if value == "noise" || value.starts_with("noise:") {
            let rest = value.strip_prefix("noise").unwrap_or("");
            Voice::Noise(NoiseVoice::new(rest, amp, p.decay, seed, sr))
        } else if let Some(rest) = value.strip_prefix("drum:") {
            let name = positional(rest, 0).unwrap_or("");
            // Noise seed from the drum name and the hit's onset time — not the
            // engine's running seed, which depends on how many other voices
            // started before. So every hit sounds slightly different (like the
            // old running seed), yet a track renders bit-identically alone
            // (stem export) and in the mix, and exports are reproducible.
            // The hat choke is applied when the voice starts (`admit`).
            let drum_seed = drum_noise_seed(name, time);
            match drum_voice(
                name,
                arg(rest, "tone"),
                arg(rest, "tune").unwrap_or(0.0),
                arg(rest, "decay").filter(|d| *d > 0.0),
                amp,
                drum_seed,
                sr,
            ) {
                Some(d) => Voice::Drum(d),
                None => {
                    engine_warn(&format!("[REPuLse WASM] unknown drum voice: {}", name));
                    return None;
                }
            }
        } else if let Some(rest) = value.strip_prefix("fm:") {
            let first_char = rest.chars().next().unwrap_or('0');
            if first_char.is_ascii_digit() {
                // Legacy format: "fm:<carrier_hz>:<index>:<ratio>"
                let mut parts = rest.splitn(3, ':');
                let carrier_freq = freq;
                parts.next();
                let index: f32 = parts.next().and_then(|s| s.parse().ok()).unwrap_or(1.0);
                let ratio: f64 = parts.next().and_then(|s| s.parse().ok()).unwrap_or(2.0);
                let index = finite_or(index, 1.0).clamp(0.0, 100.0);
                let ratio = if ratio.is_finite() {
                    ratio.clamp(0.0, 100.0)
                } else {
                    2.0
                };
                let peak = amp * 0.5;
                Voice::FM {
                    carrier_phase: 0.0,
                    mod_phase: 0.0,
                    carrier_freq,
                    mod_freq: carrier_freq * ratio,
                    index,
                    peak_gain: peak,
                    gain: 0.0,
                    attack_time: p.attack,
                    decay_time: p.decay * 0.4,
                    sustain: 0.5,
                    release_time: p.decay * 0.6,
                    env_phase: 0.0,
                    body_filters: vec![],
                    noise_amp: 0.0,
                    noise_state: seed,
                    noise_hpf: Biquad::highpass(3000.0, 0.7, sr),
                }
            } else {
                // Preset format: "fm:<preset>:<freq>"
                let preset = rest.split(':').next().unwrap_or("");
                let carrier_freq = freq;
                let (index, ratio, attack_time, decay_time, sustain, release_time) =
                    fm_preset(preset);
                let peak = amp * 0.7;
                Voice::FM {
                    carrier_phase: 0.0,
                    mod_phase: 0.0,
                    carrier_freq,
                    mod_freq: carrier_freq * ratio,
                    index,
                    peak_gain: peak,
                    gain: 0.0,
                    attack_time,
                    decay_time,
                    sustain,
                    release_time,
                    env_phase: 0.0,
                    body_filters: fm_body_filters(preset, sr),
                    noise_amp: fm_noise_amp(preset),
                    noise_state: seed,
                    noise_hpf: Biquad::highpass(3000.0, 0.7, sr),
                }
            }
        } else if let Some(rest) = value.strip_prefix("ks:") {
            let mut parts = rest.splitn(2, ':');
            let preset = parts.next().unwrap_or("guitar");
            // f32 parse as before QA2 (the f64 check above only validates).
            let freq: f32 = parts.next().and_then(|s| s.parse().ok()).unwrap_or(440.0);
            let (feedback, brightness, pick_pos, vib_depth, vib_rate, excitation) =
                ks_preset(preset);
            let cap = ks_buf_cap(sr);
            let buf_len = ((sr / freq).floor() as usize).clamp(2, cap);
            let peak = amp * 0.5;
            let fill = peak * excitation;
            let mut buf = vec![0.0f32; cap];
            for slot in buf.iter_mut().take(buf_len) {
                *slot = lcg_next(&mut self.noise_seed) * fill;
            }
            let comb = (buf_len as f32 * pick_pos).floor() as usize;
            if comb > 0 {
                for i in (0..buf_len).step_by(comb) {
                    buf[i] = 0.0;
                }
            }
            Voice::KarplusStrong {
                buf,
                buf_len,
                write_pos: 0,
                lp_prev: 0.0,
                feedback,
                brightness,
                gain: fill,
                vib_phase: 0.0,
                vib_depth,
                vib_rate,
                body_filters: ks_body_filters(preset, sr),
            }
        } else {
            // The four original drum voices. Since the default-kit decision
            // (2026-11-21, see drum-route in app/src/repulse/voices.cljs) no
            // pattern reaches them: bare :bd :sd :hh :oh play the synth kit
            // ("drum:<name>") and (bank :dirt) plays the Dirt-Samples. They stay
            // so old trigger strings still play; remove in a cleanup phase.
            match value {
                "bd" => {
                    let sweep_samples = 0.06 * sr as f64;
                    Voice::Kick {
                        phase: 0.0,
                        freq: 150.0,
                        freq_floor: 40.0,
                        freq_decay: (40.0_f64 / 150.0).powf(1.0 / sweep_samples),
                        gain: amp,
                        gain_decay: decay_rate(0.4, sr),
                    }
                }
                "sd" => Voice::Snare {
                    noise_state: seed,
                    bpf: Biquad::bandpass(200.0, 0.7, sr),
                    gain: 0.9 * amp,
                    gain_decay: decay_rate(0.2, sr),
                    phase: 0.0,
                    tone_gain: amp,
                    tone_gain_decay: decay_rate(0.1, sr),
                },
                "hh" => Voice::Hihat {
                    noise_state: seed,
                    hpf: Biquad::highpass(8000.0, 0.7, sr),
                    gain: 0.5 * amp,
                    gain_decay: decay_rate(0.045, sr),
                },
                "oh" => Voice::Hihat {
                    noise_state: seed,
                    hpf: Biquad::highpass(8000.0, 0.7, sr),
                    gain: 0.4 * amp,
                    gain_decay: decay_rate(1.0, sr),
                },
                _ => {
                    let peak = amp * 0.5;
                    let attack_samples = (p.attack * sr).max(1.0);
                    Voice::Tone {
                        phase: 0.0,
                        freq,
                        amp: peak,
                        gain: 0.0,
                        gain_decay: decay_rate(p.decay, sr),
                        attack_inc: peak / attack_samples,
                        in_attack: true,
                    }
                }
            }
        };
        let inserts_b = if voice.is_stereo() {
            Some(inserts.clone())
        } else {
            None
        };
        Some(ActiveVoice {
            voice,
            pan: p.pan,
            inserts,
            inserts_b,
            sends: p.sends,
            mods,
            dead: false,
            meter: -1,
            stolen: false,
            fade_left: 0,
        })
    }
}

/// Safety bound of the dry output (Phase FX1, Q2): ±8 (+18 dBFS). It only stops
/// runaway values; overs above ±1 reach the effect chain (a master limiter can
/// catch them) and are clipped by the audio output or the WAV writer, not here.
pub const OUT_BOUND: f32 = 8.0;

/// Final dry sample: clamped to ±OUT_BOUND; a non-finite value (QA2 safety net,
/// not reached by valid input) is written as silence.
#[inline]
pub(crate) fn clamp_out(x: f32) -> f32 {
    if x.is_finite() {
        x.clamp(-OUT_BOUND, OUT_BOUND)
    } else {
        0.0
    }
}
