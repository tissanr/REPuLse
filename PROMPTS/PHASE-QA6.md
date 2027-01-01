# Phase QA6 — Audio & MIDI Timing Quality

> **Spec status:** full
> **Automation:** 🤖👂 auto + human check. The MIDI dispatch and the numeric behaviour are testable with a mocked `requestMIDIAccess` and offline renders. Whether voice stealing clicks, and whether MIDI clock and sync hold tight against a real device, needs a human listen and real MIDI hardware.

**Milestone:** none (quality track)
**Depends on:** QA2 (allocation-free engine, hard voice cap), TEST2 (Web MIDI mock and live-path helpers). Runs **before** N1: QA6 builds the single MIDI input dispatcher, and N1's CC mapping plugs into it.
**Testing:** `e2e/helpers/midi-mock.ts` covers the dispatcher, clock in/out and sync; remove the `test.fail()` markers on `e2e/midi.spec.ts` D1b (`midi-out` never requests MIDI access) and D4 (`set-midi-sync!` walks the inputs with `array-seq` over a Map iterator, so the clock handler is never attached); they pin the bugs this phase fixes. D6 (sync + CC) and D7 (sync off) pass today only because sync never attaches; they must stay green with the new dispatcher. D3 measures 25 clock pulses per beat (whole-ms `setInterval`); tighten it to 24 with the timestamped clock. Voice stealing: update `e2e/live-audio.spec.ts` L6 from "drops counted" to "voices stolen, no non-finite output" (`engineStats` from `e2e/helpers/live.ts`). The click check stays a human listen.

## Goal

Fix the timing and voice-management issues that need ears or hardware to accept:

- MIDI input handlers that overwrite each other, and a clock-sync handler that is never
  attached;
- tempo sync that can't be switched off;
- MIDI clock out driven by a jittery, 4 %-fast `setInterval`;
- `midi-out` that stays silent unless another MIDI built-in asked for access first;
- QA2's "drop the new note when 256 voices sound" instead of voice stealing;
- denormal numbers in filter state and decaying gains.

The user-facing language does not change: no new built-ins, the same five MIDI built-ins
behave as their docs already promise.

```lisp
;; Before
(midi-map :cc 7 :amp)
(midi-sync! true)    ; never follows the clock (handler not attached); if it were
                     ; attached it would replace the CC handler, and CC 7 would stop
(midi-sync! false)   ; leaves any attached handler in place
(midi-clock-out! true)   ; 25 pulses per beat at (bpm 120), throttled in background tabs
(midi-out 1 (seq :c4 :e4))   ; silent until midi-map or midi-clock-out! ran once

;; After
(midi-map :cc 7 :amp)
(midi-sync! true)    ; CC 7 still sets the master volume, tempo follows the clock
(midi-sync! false)   ; tempo stays where it is, clock pulses are ignored from now on
(midi-clock-out! true)   ; exactly 24 timestamped pulses per beat, locked to the audio
(midi-out 1 (seq :c4 :e4))   ; requests MIDI access itself and sends notes
```

A dense pattern over the 256-voice cap now steals the oldest released voice with a 5 ms
fade instead of dropping the new note:

```lisp
(bpm 120)
(->> (fast 75 (seq :c4 :e4 :g4 :b4)) (synth :sine) (amp 0.02) (decay 4))
;; 300 notes per cycle, each 4 s long: before, new notes were dropped once 256 sounded;
;; after, every new note sounds and the oldest note fades out over 5 ms.
```

## Background

### MIDI access and input — `app/src/repulse/midi.cljs`

- State atoms: `midi-access`, `cc-mappings` (`{cc-num {:target kw :min :max :on-change fn}}`),
  `clock-interval-id`, `midi-outputs` (vector of output ports, filled once at grant).
- `ensure-access!` requests access once (`navigator.requestMIDIAccess #js {:sysex false}`),
  caches it in `midi-access`, fills `midi-outputs`, returns a Promise. It rejects with
  `"MIDI not supported in this browser — use Chrome or Edge"` when Web MIDI is missing.
- `on-midi-message` (private) handles Control Change only (`status & 0xF0 = 0xB0`): it looks
  up `cc-mappings`, scales `value / 127` into `[min, max]` and calls the mapping's
  `on-change`.
- `register-cc-listener!` (private, line ~45) does
  `(set! (.-onmidimessage input) on-midi-message)` on every input; `map-cc!` calls it
  after storing a mapping.
- Note output: `send-note-on!` / `send-note-off!` `[channel note velocity? timestamp]`
  call `(.send output msg timestamp)` on every output in `midi-outputs` (timestamp is a
  `performance.now()` ms value).
- Clock output (lines ~93–129): `send-clock-byte!` sends one byte **without** a timestamp;
  `start-pulses!` runs `(js/setInterval #(send-clock-byte! 0xF8) (* (/ 60.0 bpm 24.0) 1000))`
  — 20.833 ms at 120 BPM, which browsers round to whole milliseconds (measured in TEST2:
  25.0 pulses per beat). `start-clock!` sends Start `0xFA` then starts pulses;
  `stop-clock!` clears the interval and sends Stop `0xFC`; `update-clock-bpm!` restarts
  the interval without Stop/Start.
- `midi.cljs` must not require `repulse.audio`: `audio.cljs` already requires
  `repulse.midi` (`[repulse.midi :as midi]`). Anything that needs the scheduler state
  lives in `audio.cljs`.

### MIDI clock in — `app/src/repulse/audio.cljs` (end of file, "MIDI clock sync")

- `midi-sync-enabled?` and `clock-pulses` atoms (`defonce ^:private`).
- `handle-clock-pulse!` stamps each pulse with `(js/Date.now)` (wall clock, ms
  granularity), keeps pulses of the last 2 s (at most 48) and, from 25 pulses on, calls
  `set-bpm!` with `60000 / (avg-interval × 24)` **on every pulse** (48 re-anchors per
  second at 120 BPM).
- `handle-midi-msg!` dispatches `0xF8` → pulse, `0xFA` / `0xFC` → reset; it never checks
  `midi-sync-enabled?`.
- `set-midi-sync!` calls `navigator.requestMIDIAccess` itself (a second access request
  next to `ensure-access!`) and walks the inputs with
  `(doseq [input (array-seq (.values (.-inputs access)))] …)`. `array-seq` over a Map
  iterator is empty, so the handler is never attached (TEST2 D4, pinned with
  `test.fail()`). If it were attached, it would overwrite the CC handler (last
  `onmidimessage` assignment wins). `(set-midi-sync! false)` only clears `clock-pulses`.
- Tempo: `set-bpm!` → `(swap! scheduler-state tempo/retempo now (/ 240.0 (coerce-bpm bpm)))`.
  QA3's tempo anchor (`app/src/repulse/tempo.cljs`): cycle x starts at
  `anchor-time + (x − anchor-cycle) × cycle-dur`; `retempo` moves the anchor to the next
  unscheduled cycle while playing, or the next whole cycle when stopped. `coerce-bpm`
  clamps to [20, 640]. One cycle = one bar = 4 beats, so `get-bpm` = `240 / cycle-dur`.
- `tap!` already uses `performance.now()` (QA3 A7).

### Scheduler and MIDI note timestamps — `app/src/repulse/audio.cljs`

- `scheduler-state` holds `:cycle`, `:cycle-dur` (2.0 = 120 BPM), `:anchor-time`,
  `:anchor-cycle`, `:lookahead 0.2`, `:interval-id`.
- `tick!` runs every 25 ms while playing (`(js/setInterval tick! 25)` in `start!` /
  `play-track!`) and schedules a whole cycle when `cycle-start − now < lookahead`.
- `clock-snapshot` samples `ac.currentTime`, `performance.now()`,
  `getOutputTimestamp()`, `outputLatency`, `baseLatency` together;
  `repulse.audio-clock/audible-perf-ms snapshot t` maps an AudioContext time `t` (s) to
  the `performance.now()` ms at which it is heard.
- `schedule-event!` sends MIDI notes for events with `:midi-ch` (added by `midi-out`):
  `ts-on (clock/audible-perf-ms snap t)`, `ts-off (+ ts-on (* dur 1000))`, one snapshot
  per `schedule-cycle!` call. QA6 reuses this mapping for clock pulses.
- When the transport is stopped, nothing ticks, but today's clock out runs anyway
  (TEST2 D3 enables it without playback). QA6 keeps that.

### MIDI built-ins — `app/src/repulse/env/builtins/midi.cljs`

Real names and forms (from `app/src/repulse/content/builtin_meta.edn`):
`(midi-sync! true/false)`, `(midi-map :cc N :target)` with targets `:filter`, `:amp`
(master gain), `:bpm` (60–240), `(midi-out ch pat)` / `(midi-out ch)`,
`(midi-clock-out! true/false)`, `(midi-export …)`.

- `"midi-sync!"` → `audio/set-midi-sync!`, returns `"=> MIDI sync enabled|disabled"`.
- `"midi-map"` → `midi/ensure-access!` then `midi/map-cc!`; returns `"mapping MIDI CC…"`.
- `"midi-out"` → `params/midi-out` only. It never calls `ensure-access!`, so
  `midi-outputs` stays empty (TEST2 D1b, pinned with `test.fail()`).
- `"midi-clock-out!"` → `ensure-access!`, `midi/start-clock! (audio/get-bpm)` and an
  `add-watch` on `audio/scheduler-state` (`::clock-bpm`) that calls
  `midi/update-clock-bpm!` when `:cycle-dur` changes; false → `remove-watch` +
  `midi/stop-clock!`.

### Voice cap — `packages/audio/src/lib.rs`

- `MAX_VOICES = 256`, `MAX_PENDING = 8192`, `PENDING_RESERVE = 1024` (around line 2126).
  The doc comment says "dropped (no voice stealing) and counted in `voice_cap_drops`".
- `AudioEngine` (line ~2243): `voices: Vec<ActiveVoice>` (reserved
  `Vec::with_capacity(MAX_VOICES)` in `with_sample_rate`), `pending: VecDeque<Scheduled>`,
  saturating counters `invalid_drops`, `queue_cap_drops`, `voice_cap_drops`,
  `nonfinite_kills`; read-only `active_voice_count()` (= `voices.len()`) and
  `pending_voice_count()` (TEST2).
- `render(n, current_time, out, sends)` (line ~2587): per sample, pops due `pending`
  entries and calls `admit`; ticks every voice (`voice.tick2`, `inserts.tick`, finiteness
  check → `dead`), pans, writes sends and meters, applies the engine amp/pan transitions,
  `clamp_out` (±`OUT_BOUND` = 8.0 since FX1, not ±1), meter rings and decaying meter
  peaks (`meter_peaks[s] * meter_decay`). After the block:
  `self.voices.retain(|av| !av.dead && !av.voice.is_silent())`.
- `admit(voice)` (line ~2704): `if self.voices.len() >= MAX_VOICES { bump(voice_cap_drops); return; }`,
  then the hat choke, then `push`. `voices` is in admission order (push at the end,
  `retain` keeps order), so a lower index is an older voice.
- `ActiveVoice` (line ~1998): `voice`, `pan`, `inserts`, `inserts_b`, `sends`, `mods`,
  `dead`, `meter`. Built in `build_voice` (`Some(ActiveVoice { … })`, line ~2990) and once
  in `qa2_tests.rs` (line ~306).
- Voice envelopes (`enum Voice`, line ~1255; `is_silent`, line ~1503):
  - `Tone` and `OscVoice`: linear attack (`in_attack`, `attack_inc`) to `amp`, then
    `gain *= gain_decay`; silent at `gain < 1e-5` after the attack.
  - `DrumVoice`: `body_gain`, `noise_gain`, `click_gain` each decay on their own;
    `in_attack`, `burst_left` (clap); silent when all three are `< 1e-5`.
  - `Kick`, `Hihat`: `gain`; `Snare`: `gain` and `tone_gain`; `Noise`: `gain`.
  - `FM`: `env_phase` against `attack_time`, `decay_time`, `release_time`; silent after the
    attack at `gain < 1e-4`.
  - `KarplusStrong`: `gain` follows `|out|` (`gain = out.abs().max(gain * 0.9999)`), silent
    at `< 1e-4`; feedback delay line `buf`, `lp_prev`, `body_filters`.
- `Biquad` (line ~16): Direct Form I, state `x1 x2 y1 y2`; `tick` (line ~134) stores
  `y` in `y1` with no flushing. Used by the inserts (`Inserts`, `VowelBank`), the FM and
  KS body chains, `Snare.bpf`, `Hihat.hpf`, `FM.noise_hpf`, `DrumVoice.f1/f2/f3`.
- No denormal handling anywhere. WebAssembly has no flush-to-zero mode, so subnormal
  floats run on the slow path on x86. Voices are culled at 1e-5 / 1e-4, which hides most
  cases, but a Biquad fed silence (dust noise, a gated insert chain), a component gain
  that keeps decaying while another keeps the voice alive (e.g. `Snare.tone_gain`,
  the `DrumVoice` snare model's `noise_gain`), and the meter peak of a silent slot
  all reach the subnormal range.
- Engine stats reach the page through `app/public/worklet.js` (`msg.type === 'stats'`,
  line ~83: `voices`, `pending`, `queueCapDrops`, `voiceCapDrops`, `nonfiniteKills`),
  `audio.cljs` `on-engine-stats!` / `engine-stats` (line ~101–129) and
  `e2e/helpers/live.ts` (`EngineStats`, `engineStats`, `waitForIdleEngine`).

### Existing engine tests — `packages/audio/src/qa2_tests.rs`

- `golden_render_matches` compares against `src/golden/qa2.bin` (never re-recorded) with
  **dry samples ≤ 1e-5 absolute** and **bus energies ≤ 1e-4 relative** (a golden energy
  of exactly 0.0 must stay exactly 0.0). The outline's "1e-6" was imprecise; the test's
  own tolerances are the contract and are not changed. The golden scene has ~40 events,
  far below the cap, so stealing never acts in it.
- `voice_cap`: 300 × `"ks:harp:110"` at t = 0 → `voices.len() == 256`,
  `voice_cap_drops() == 44`, `voices.capacity() == MAX_VOICES`. QA6 changes it.
- `render_is_allocation_free`: counts allocations (`alloc_count.rs`; frees are not
  counted, QA2 Decision 14) over 2050 blocks incl. 300 KS voices at block 400; asserts
  `max_voices == MAX_VOICES` and `voice_cap_drops() > 0`. QA6 changes the two cap
  assertions; the zero-allocation assertion stays.
- `test2_tests.rs` `voice_counters_track_pending_and_active` uses
  `active_voice_count()` and `voice_cap_drops() == 0`.

### Browser tests

- `e2e/helpers/midi-mock.ts`: fake `requestMIDIAccess` resolving `{inputs: Map, outputs: Map}`;
  outputs record `send(data, timestamp)` as `{port, data, timestamp, at}` in
  `__MIDI_MOCK__.sent` (`at` = `performance.now()` at the call); inputs fire
  `onmidimessage` **and** `addEventListener` listeners with
  `{type, data, timeStamp, target: port}`; `receive(bytes, timestamp?)` defaults the
  timestamp to `performance.now()`; `requests` counts access requests. The mock already
  supports `output.clear()` (no-op) and `access.onstatechange` (never fired).
- `e2e/midi.spec.ts` D1–D7 (D1b and D4 carry `test.fail()`); D3 measures pulses per beat
  from the `at` field and accepts 24 ± 2; D6 polls `requests > 1` after `(midi-sync! true)`
  because today sync makes its own access request.
- `e2e/live-audio.spec.ts` L6: `(->> (fast 512 (seq :c4)) (synth :sine) (amp 0.01) (decay 4))`
  at `(bpm 120)`; asserts `voices ≤ 256`, `voiceCapDrops > 0`, `nonfiniteKills == 0`,
  capture RMS > 1e-3 (measured: voices 255, voiceCapDrops 298, RMS 0.029).
- The TEST1 harness (`test-harness.html`, `"offline-js"` backend) uses JS synthesis, not
  the WASM engine, so stealing and denormal flushing are verified in Rust tests
  (`cargo test`, offline renders of the engine) and, end to end, by L6 on the live
  AudioWorklet + WASM path.

## Decisions

1. **Steal policy (Q1) — Decided:** when a due voice arrives and 256 voices are sounding,
   steal one: first a `dead` voice (already silent), else the **oldest released** voice,
   else the **quietest** voice; ties go to the oldest. "Oldest" = lowest index in
   `voices` (admission order; no age field needed). The victim fades out linearly over
   **5 ms** (`steal_fade_len(sr) = round(0.005·sr).max(1)`: 220 samples at 44.1 kHz,
   240 at 48 kHz), then is removed at the end of the block. Verified by listening to a
   300-voice stress pattern (human check) and numerically (Rust tests).
2. **"Released" (new) — Decided:** these voices have no note-off, so "released" means the
   amplitude envelope is past its peak and only falls: `Tone`/`Osc` `!in_attack`;
   `Drum` `!in_attack && burst_left == 0`; `FM` `env_phase >= attack_time`; `Kick`,
   `Snare`, `Hihat`, `Noise`, `KarplusStrong` always (they start at peak). New method
   `Voice::is_released(&self) -> bool`. *Rationale:* it is what a held-note synth's
   "released" means for AD envelopes, and it never steals a pad that is still swelling
   while a decaying voice exists.
3. **"Quietest" (new) — Decided:** the current envelope level, `Voice::level(&self) -> f32`:
   `Tone`/`Osc`/`Noise`/`Kick`/`Hihat`/`FM`/`KarplusStrong` → `gain`; `Snare` →
   `gain.max(tone_gain)`; `Drum` → `body_gain.max(noise_gain).max(click_gain)`. Not the
   post-insert output (a sine crossing zero is not quiet; envelope gains are
   deterministic and free to read). In a burst of slow-attack voices the newest one is
   usually the quietest; stealing it is the intended (and least audible) outcome.
4. **Fade without allocation (new) — Decided:** `ActiveVoice` gains `stolen: bool` and
   `fade_left: u32`; the engine gains `steal_fade_len: u32` (set in `with_sample_rate`).
   While `stolen`, both bus samples (after the inserts, before pan/sends/meters) are
   multiplied by `fade_left as f32 / steal_fade_len as f32`, then `fade_left` is
   decremented (saturating). The multiply sits in an `if av.stolen` branch, so
   non-stolen voices compute exactly what they compute today (golden unchanged).
   `retain` also removes `stolen && fade_left == 0`.
5. **Room for fading voices (new) — Decided:** `voices` is reserved with
   `VOICE_SLOTS = MAX_VOICES + MAX_FADING` where `MAX_FADING = 64`. The cap counts only
   non-stolen voices (≤ 256); stolen voices fading out use the extra 64 slots, so
   `push` never reallocates. If all 64 fade slots are busy (≥ 64 steals within 5 ms, e.g.
   321 notes on one sample), the new voice is dropped and counted in `voice_cap_drops`.
   *Rationale:* a hard cut of a fading voice to make room would bring back the click; a
   65th simultaneous steal is a pathological burst.
6. **Counters (new) — Decided:** keep `queue_cap_drops` (pending-queue overflow, unchanged)
   and `voice_cap_drops` (now: fade pool full, normally 0); add `voices_stolen: u32`
   (saturating, kept by `stop_all` like the others) with getter `voices_stolen()`.
   `active_voice_count()` returns the non-stolen voices (≤ 256, the number the cap
   applies to). Worklet stats add `voicesStolen`; `engine-stats` and `EngineStats` add it.
7. **Denormal flushing (new) — Decided:** explicit threshold flush, not a DC-offset
   trick: `const DENORMAL_FLOOR: f32 = 1e-20;` (−400 dBFS, far above
   `f32::MIN_POSITIVE` ≈ 1.18e-38) and
   `#[inline] fn flush_denormal(x: f32) -> f32 { if x.abs() < DENORMAL_FLOOR { 0.0 } else { x } }`.
   Applied at: (a) `Biquad::tick` — the value stored in `y1` (and returned);
   (b) `KarplusStrong` — `y_fb` before it is written to `buf`, and `lp_prev`;
   (c) every exponential gain update in the voice ticks (`x *= x_decay`: `Tone`, `Kick`,
   `Snare` incl. `tone_gain`, `Hihat`, `OscVoice`, `NoiseVoice`, `DrumVoice`
   body/noise/click and `envelope()`); (d) the meter peak decay in `render`. Only values
   below 1e-20 change, so `golden_render_matches` passes with its tolerances unchanged.
   If it ever fails on a bus energy because of a flush, lower the floor (e.g. 1e-30);
   never re-record the golden.
8. **Single dispatcher (new) — Decided:** `repulse.midi` owns one function `dispatch!`
   assigned as `onmidimessage` of every input (on grant, and again on
   `access.onstatechange` for hot-plugged ports, which also refreshes `midi-outputs`).
   It fans the raw `MIDIMessageEvent` out to a registry
   `(defonce handlers (atom (sorted-map)))` of `keyword → fn`, via public
   `add-handler!` / `remove-handler!`. Keys: `:cc` (registered at namespace load,
   today's `on-midi-message`; N1 replaces it), `:clock` (registered by
   `set-midi-sync!`), `:capture` reserved for SK3 (documented, not registered). An
   exception in one handler is caught and logged (`console.warn`) and the others still
   run. Every access path (`midi-map`, `midi-out`, `midi-sync!`, `midi-clock-out!`) goes
   through `ensure-access!`, so there is exactly one `requestMIDIAccess` per page.
9. **Sync off (new) — Decided:** `(midi-sync! false)` removes the `:clock` handler and
   resets the clock-in state immediately; the handler also checks `midi-sync-enabled?`
   first (covers a sync-off that lands before the access promise resolves). The tempo
   stays at its last value (it does not revert to the pre-sync BPM).
10. **Clock-in smoothing (Q2) — Decided:** moving average over 24 pulse intervals (one
    beat): keep the last 25 pulse timestamps; BPM = `60000 / (t_last − t_first)` (the span
    of 24 intervals is one beat). Re-anchor at most once per beat: only when 25
    timestamps are present and ≥ 24 pulses arrived since the last application (pulses 25,
    49, 73, …). Applied via `set-bpm!` (QA3 anchor) only when it differs from `get-bpm`
    by more than 0.05 BPM.
11. **Clock-in timestamps and discontinuities (new) — Decided:** use
    `MIDIMessageEvent.timeStamp` (same base as `performance.now()`); fall back to
    `performance.now()` when it is missing or ≤ 0. The ring resets on Start `0xFA`,
    Continue `0xFB`, Stop `0xFC`, on an interval > 125 ms (slower than the 20 BPM floor
    of `coerce-bpm`: `60000 / 20 / 24 = 125`) and on a negative interval. Zero intervals
    are allowed (two pulses delivered in one task share a timestamp; the span average
    absorbs it). The clock follows the first input that sends a pulse after a reset
    (`event.target.id`); pulses from other inputs are ignored until the next reset.
    Start/Continue/Stop do not start or stop the transport (that would be a new
    feature).
12. **Clock-out pulse grid (new) — Decided:** pulse p (integer) of a tempo segment
    `seg = {:anchor-time :anchor-cycle :cycle-dur}` sits at
    `tempo/time-at-cycle seg (/ p 96)` — 96 = 24 ppqn × 4 beats per cycle — so the
    pulses are on the same anchor as the audio. A tempo change re-anchors at a future bar
    (next unscheduled bar while playing, next whole bar when stopped), and the bars before
    it keep the old tempo. The current anchor alone cannot place those pulses (it would
    back-extrapolate the new tempo), so the pump keeps the previous segment too: pulses
    before the current `anchor-time` come from `prev`, pulses from `anchor-time` on from
    `cur` (both grids have a pulse exactly at the anchor bar; it is taken from `cur` only).
    `prev` is replaced only when a change moves the anchor time; a second change before
    the same anchor only replaces `cur`. Pure function
    `repulse.midi-clock/pulse-times prev cur after until` (`prev` may be nil) returns the
    times in `(after, until]`, strictly increasing, at most 1024 per call (iteration
    guard). Pulse spacing therefore changes exactly at the bar where the audio changes
    tempo.
13. **Clock-out pump (new) — Decided:** its own 25 ms `setInterval` in `audio.cljs`
    (clock out runs with the transport stopped, as today). Each pump sends the pulses in
    `(max last-sent now, now + window]` with `output.send([0xF8], ts)`, `window` =
    `(:lookahead state)` (0.2 s) when the tab is visible and 1.5 s when
    `document.hidden` (Chrome throttles hidden-tab timers to 1 s). Pulses whose time has
    passed are skipped, never sent in a burst (same rule as `schedule-event!`). While
    playing with the 0.2 s window, sent pulses never pass a re-anchor point (the next
    unscheduled bar starts ≥ 0.375 s ahead at the 640 BPM maximum). When a re-anchor lands
    before the last sent pulse (stopped transport with a bar < 0.2 s ahead, or the 1.5 s
    hidden window), the pulses already sent stay on the old grid and the next one comes
    from the new grid: one irregular interval — accepted.
14. **Start / Stop out (new) — Decided, as today:** `(midi-clock-out! true)` sends Start
    `0xFA` immediately (no timestamp), then pumps; already running → Stop, then Start
    (today's restart). `(midi-clock-out! false)` stops the pump and sends Stop `0xFC`
    immediately. No `output.clear()`: it would also discard queued `midi-out` note-offs
    (stuck notes); pulses already queued after a Stop (≤ 0.2 s) are harmless per the MIDI
    spec. The `::clock-bpm` watch and `midi/update-clock-bpm!` go away (the grid follows
    the anchor).
15. **One context→performance mapping for all MIDI out (new) — Decided:** per pump and
    per `schedule-cycle!`, compute `raw = audible-perf-ms(snap, t) − 1000·t` once and
    smooth it: `smooth-offset held raw` = `raw` when `held` is nil or
    `|raw − held| > 20` ms (re-sync), else `held + 0.05·(raw − held)`. Timestamps are
    `held + 1000·t`. Clock pulses and `midi-out` notes share it, so they stay aligned and
    snapshot jitter (up to one render quantum, ~3 ms) does not reach the pulse spacing.
16. **`midi-out` access (new) — Decided:** the `"midi-out"` built-in calls
    `(midi/ensure-access!)` (errors go to `set-output!` as `"MIDI error: …"`, like
    `midi-map`) and returns the pattern as before.

## Implementation

Run Rule 4 first (`npm run gen:grammar && npm run gen:ai-docs && npm run test`) and
`npm run test:rust` on the unmodified branch.

### 1. Engine: voice stealing (`packages/audio/src/lib.rs`) — Decisions 1–6

1. Constants next to `MAX_VOICES`:
   ```rust
   /// Voices sounding at once (not counting stolen voices that fade out).
   const MAX_VOICES: usize = 256;
   /// Stolen voices fading out at once; extra slots reserved in `voices`.
   const MAX_FADING: usize = 64;
   const VOICE_SLOTS: usize = MAX_VOICES + MAX_FADING;
   const STEAL_FADE_SECS: f32 = 0.005;
   fn steal_fade_len(sr: f32) -> u32 { ((sr * STEAL_FADE_SECS).round() as u32).max(1) }
   ```
   Rewrite the `MAX_VOICES` doc comment ("a due event while 256 voices sound steals one,
   see `admit`").
2. `ActiveVoice`: add `stolen: bool` and `fade_left: u32`; initialise `false, 0` in
   `build_voice` and in the test constructor in `qa2_tests.rs`.
3. `Voice::is_released` and `Voice::level` per Decisions 2–3 (match on every variant; no
   `_ =>` arm, so a new voice kind must decide).
4. `AudioEngine`: fields `voices_stolen: u32`, `steal_fade_len: u32`; in
   `with_sample_rate`: `voices: Vec::with_capacity(VOICE_SLOTS)`,
   `steal_fade_len: steal_fade_len(sample_rate)`, `voices_stolen: 0`. Getter
   `pub fn voices_stolen(&self) -> u32`. `active_voice_count` →
   `self.voices.iter().filter(|v| !v.stolen).count() as u32`.
5. `admit`:
   ```rust
   fn admit(&mut self, voice: ActiveVoice) {
       let fading = self.voices.iter().filter(|v| v.stolen).count();
       if self.voices.len() - fading >= MAX_VOICES {
           let victim = if fading < MAX_FADING { pick_victim(&self.voices) } else { None };
           let Some(i) = victim else {
               bump(&mut self.voice_cap_drops);
               return;
           };
           let av = &mut self.voices[i];
           av.stolen = true;
           av.fade_left = self.steal_fade_len;
           bump(&mut self.voices_stolen);
       }
       // … hat choke and push as today
   }

   /// QA6 steal order: a dead voice, else the oldest released voice, else the
   /// quietest (envelope level); ties go to the oldest (lowest index).
   fn pick_victim(voices: &[ActiveVoice]) -> Option<usize> { /* one scan, no allocation */ }
   ```
6. `render`, inside the voice loop after the finiteness check:
   ```rust
   let (sa, sb) = if av.stolen {
       let g = av.fade_left as f32 / fade_len as f32;
       av.fade_left = av.fade_left.saturating_sub(1);
       (sa * g, sb * g)
   } else {
       (sa, sb)
   };
   ```
   (`let fade_len = self.steal_fade_len;` before the loop.) The end-of-block `retain`
   becomes `!av.dead && !av.voice.is_silent() && !(av.stolen && av.fade_left == 0)`.
7. `app/public/worklet.js` stats: add `voicesStolen: e ? e.voices_stolen() : null`.
   `audio.cljs` `on-engine-stats!`: add `:voicesStolen (.-voicesStolen d)`; update the
   `engine-stats` docstring. `e2e/helpers/live.ts` `EngineStats`: add `voicesStolen: number`.
8. `npm run build:wasm`.

### 2. Engine: denormals — Decision 7

Add `DENORMAL_FLOOR` and `flush_denormal` near `Biquad`. In `Biquad::tick`:
`let y = flush_denormal(…);` before the state shift. In the `KarplusStrong` arm:
`let y_fb = flush_denormal(y * *feedback);` and `*lp_prev = flush_denormal(y);`. Wrap
each `x *= x_decay` gain update listed in Decision 7 (`grep -n "\*= .*decay"` finds them;
the `excess *= excess_mul` pitch sweeps are f64 and decay toward 0 harmlessly, flush them
too only if trivially adjacent). Meter peaks: `let p = flush_denormal(self.meter_peaks[s] * decay);`.

### 3. Rust tests — new `packages/audio/src/qa6_tests.rs` (`#[cfg(test)] mod qa6_tests;` in `lib.rs`)

SR = 44100, 128-frame blocks, `trigger_v2(value, time, amp, attack, decay, pan)`.
Identify voices by frequency (e.g. `Voice::Tone { freq, .. }`) or pan.

- `steal_fade_len_by_rate`: `steal_fade_len(44100.0) == 220`, `(48000.0) == 240`,
  `(96000.0) == 480`.
- `steal_prefers_oldest_released`: t = 0: one `"441"` amp 0.5 attack **5.0** (not
  released, oldest of all); t = 0.001: one `"442"` amp 0.5 attack 0.001 (released after
  1 ms); t = 0.002: 254 × `"443"` attack 5.0. Render to t = 0.05, then trigger one
  `"444"` at 0.05 and render one more block. Expect: exactly one voice with
  `stolen == true` and it is the `442` voice; `voices_stolen() == 1`,
  `voice_cap_drops() == 0`, `active_voice_count() == 256`.
- `steal_quietest_when_none_released`: t = 0: 255 × `"441"` amp 0.5 attack 5.0;
  t = 0.001: one `"442"` amp 0.1 attack 5.0 (youngest and quietest: at t = 0.05 its gain
  ≈ 0.1·0.049/5 ≈ 0.00098 vs ≈ 0.005). Trigger `"444"` at 0.05 → the stolen voice is the
  `442` voice, not index 0.
- `steal_ties_go_to_oldest` and `voice_cap` (update the QA2 test in `qa2_tests.rs`):
  300 × `"ks:harp:110"` at t = 0, one block → `voices.len() == 300`,
  `active_voice_count() == 256`, `voices_stolen() == 44`, `voice_cap_drops() == 0`, the
  stolen voices are indices 0–43; second block (fade ends at frame 220) →
  `voices.len() == 256`; `voices.capacity() == VOICE_SLOTS` (320) after both.
- `fade_pool_full_drops`: 321 × `"ks:harp:110"` at t = 0, one block →
  `voices_stolen() == 64`, `voice_cap_drops() == 1`, `voices.len() == 320`.
- `steal_fade_is_click_free`: t = 0: `"440"` amp 1.0 attack 0.001 decay 600 pan 0 (the
  loud victim, oldest); t = 0.01: 255 × `"440"` amp 0.0001 attack 0.001 decay 600; at
  frame 4435 (t = 4435/44100, the loud sine is at phase ≈ 0.25, its peak): one `"440"` amp
  0.0001. Render 0.2 s. Assert: `voices_stolen() == 1` and the stolen voice was the loud
  one; the left dry sample at frame 4434 has `|x| > 0.6` (≈ 0.69: a hard cut here would
  jump > 0.5); the maximum `|x[i+1] − x[i]|` of the left channel over the whole render is
  `< 0.1` (the 5 ms ramp adds ≤ 0.707/220 ≈ 0.003 per sample to the sine's own
  ≤ 0.045); all samples finite.
- `stress_300_sine_voices`: 300 × `"sine:220"` amp 0.05 attack 0.001 decay 8 pan 0 at
  `t_k = k/300` s (k = 0…299); render 2.0 s (690 blocks). Expect
  `voices_stolen() == 44`, `voice_cap_drops() == 0`, `queue_cap_drops() == 0`,
  `nonfinite_kills() == 0`, every sample finite, max sample-to-sample jump on each
  channel ≤ 0.5, peak `active_voice_count()` == 256.
- `biquad_flushes_denormals`: `Biquad::lowpass(500.0, 0.707, 44100.0)` fed 1.0 for 100
  samples then 0.0 for 44100 samples: no output with `0 < |y| < f32::MIN_POSITIVE`, and
  `x1 x2 y1 y2` are exactly 0.0 at the end.
- `meter_peak_flushes`: set `meter_peaks[0] = 1.0001e-20` on an idle engine, render one
  block → `meter_peaks[0] == 0.0`.
- `qa2_tests.rs` `render_is_allocation_free`: replace `max_voices == MAX_VOICES` with
  `max_voices >= MAX_VOICES` (it now counts fading voices too, ≤ `VOICE_SLOTS`) and
  `a.voice_cap_drops() > 0` with `a.voices_stolen() > 0`; the zero-allocation assertion
  is unchanged. `golden_render_matches` is **not touched**.
- `test2_tests.rs`: unchanged (stays under the cap; `voice_cap_drops() == 0` still holds).

### 4. MIDI dispatcher (`app/src/repulse/midi.cljs`) — Decision 8

```clojure
(defonce handlers (atom (sorted-map)))   ; :cc, :clock; :capture reserved for SK3

(defn add-handler!    [k f] (swap! handlers assoc k f))
(defn remove-handler! [k]   (swap! handlers dissoc k))

(defn- dispatch! [event]
  (doseq [[k f] @handlers]
    (try (f event)
         (catch :default e (js/console.warn "[REPuLse] MIDI handler" (name k) "failed:" e)))))

(defn- attach! [^js access]
  (.forEach (.-inputs access) (fn [^js input] (set! (.-onmidimessage input) dispatch!)))
  (let [outs (array)] (.forEach (.-outputs access) #(.push outs %)) (reset! midi-outputs (vec outs))))
```

`ensure-access!` calls `(attach! access)` and sets
`(set! (.-onstatechange access) (fn [_] (attach! access)))` on grant. Register the CC
handler at load: `(add-handler! :cc on-midi-message)` (top level; reload replaces it).
Delete `register-cc-listener!`; `map-cc!` only stores the mapping. Delete the clock-out
code (`clock-interval-id`, `start-pulses!`, `start-clock!`, `stop-clock!`,
`update-clock-bpm!`); make `send-clock-byte!` public with arity
`[byte-val timestamp]` (nil = immediately), sending like `send-note-on!`.

### 5. Pure clock math — new `app/src/repulse/midi_clock.cljs` (`repulse.midi-clock`)

Requires only `repulse.tempo`. Functions:

- `pulses-per-cycle` = 96, `max-pulse-gap-ms` = 125.0, `clock-in-init` =
  `{:times [] :since 0 :source nil}`.
- `(pulse-times prev cur after until)` — Decision 12, built on a one-segment helper:
  ```clojure
  (defn- grid [seg after until]          ; pulses of one segment in (after, until]
    (let [p0 (inc (Math/floor (* pulses-per-cycle (tempo/cycle-at-time seg after))))]
      (loop [p p0 n 0 acc []]
        (let [t (tempo/time-at-cycle seg (/ p pulses-per-cycle))]
          (cond (or (> t until) (>= n 1024)) acc
                (<= t (+ after 1e-9))        (recur (inc p) (inc n) acc)
                :else                        (recur (inc p) (inc n) (conj acc t)))))))

  (defn pulse-times [prev cur after until]
    (let [a (:anchor-time cur)]
      (if (and prev (< after a))
        (into (filterv #(< % (- a 1e-9)) (grid prev after (min until a)))
              (if (>= until a) (grid cur (- a 1e-6) until) []))
        (grid cur after until))))
  ```
  (`(grid cur (- a 1e-6) until)` includes the pulse exactly at the anchor.)
- `(next-segments {:prev :cur} state)` → the pump's segment pair after reading `state`:
  unchanged when `state`'s anchor/cycle-dur equal `cur`; `{:prev cur :cur new}` when the
  anchor time moved; `{:prev prev :cur new}` when only `cycle-dur` changed at the same
  anchor time.
- `(clock-in-step st ts source)` → `{:state st' :bpm bpm-or-nil}` — Decisions 10–11
  (source mismatch → unchanged state, nil; gap > 125 ms or negative → times `[ts]`,
  since 1, source; else append, keep the last 25, `since + 1`; when 25 times and
  `since ≥ 24` → bpm `60000 / (last − first)`, since 0).
- `(smooth-offset held raw)` — Decision 15.

New `app/src/repulse/midi_clock_test.cljs`, registered in
`packages/core/src/repulse/test_runner.cljs` (both the `:require` and `run-tests` list).

### 6. Clock in (`app/src/repulse/audio.cljs`) — Decisions 9–11

Replace `clock-pulses`, `handle-clock-pulse!`, `handle-clock-start!`,
`handle-clock-stop!`:

```clojure
(defonce ^:private clock-in (atom midi-clock/clock-in-init))

(defn- event-ms [^js e]
  (let [ts (.-timeStamp e)] (if (and (number? ts) (pos? ts)) ts (.now js/performance))))

(defn- handle-midi-msg! [^js event]
  (when @midi-sync-enabled?
    (case (aget (.-data event) 0)
      0xF8 (let [{:keys [state bpm]} (midi-clock/clock-in-step
                                      @clock-in (event-ms event)
                                      (some-> (.-target event) .-id))]
             (reset! clock-in state)
             (when (and bpm (> (Math/abs (- bpm (get-bpm))) 0.05))
               (set-bpm! bpm)))
      (0xFA 0xFB 0xFC) (reset! clock-in midi-clock/clock-in-init)
      nil)))

(defn set-midi-sync! [enabled?]
  (reset! midi-sync-enabled? (boolean enabled?))
  (reset! clock-in midi-clock/clock-in-init)
  (if enabled?
    (-> (midi/ensure-access!)
        (.then (fn [_] (when @midi-sync-enabled? (midi/add-handler! :clock handle-midi-msg!))))
        (.catch (fn [e] (js/console.warn "[REPuLse] MIDI clock sync unavailable:" e))))
    (midi/remove-handler! :clock)))
```

### 7. Clock out and the shared mapping (`app/src/repulse/audio.cljs`) — Decisions 12–15

```clojure
(defonce ^:private midi-offset-ms (atom nil))
(defn- midi-offset! [snap]          ; once per pump / per schedule-cycle!
  ;; raw = audible-perf-ms(snap, t) − 1000·t; audible-perf-ms is affine in t
  (swap! midi-offset-ms midi-clock/smooth-offset (clock/audible-perf-ms snap 0)))

;; {:interval-id id :last-t s :segs {:prev seg-or-nil :cur seg}} while clock out runs
(defonce ^:private midi-clock-out (atom nil))
(def ^:private hidden-clock-window-s 1.5)

(defn- pump-midi-clock! []
  (when-let [{:keys [last-t segs]} @midi-clock-out]
    (let [ac (get-ctx) state @scheduler-state now (.-currentTime ac)
          {:keys [prev cur] :as segs} (midi-clock/next-segments segs state)
          window (if (.-hidden js/document) hidden-clock-window-s (:lookahead state))
          ts  (midi-clock/pulse-times prev cur (max last-t now) (+ now window))
          off (midi-offset! (clock-snapshot ac))]
      (doseq [t ts] (midi/send-clock-byte! 0xF8 (+ off (* 1000 t))))
      (swap! midi-clock-out assoc :segs segs :last-t (if (seq ts) (peek ts) last-t)))))

(defn start-midi-clock! []   ; Stop+Start when already running
  (stop-midi-clock!) (midi/send-clock-byte! 0xFA nil)
  (reset! midi-clock-out {:last-t (.-currentTime (get-ctx))
                          :segs   (midi-clock/next-segments nil @scheduler-state)
                          :interval-id (js/setInterval pump-midi-clock! 25)})
  (pump-midi-clock!))

(defn stop-midi-clock! []
  (when-let [{:keys [interval-id]} @midi-clock-out]
    (js/clearInterval interval-id) (reset! midi-clock-out nil) (midi/send-clock-byte! 0xFC nil)))
```

(`start-midi-clock!` needs a `declare` of `stop-midi-clock!` or the reverse order.) In `schedule-cycle!` compute `off (midi-offset! snap)` once and pass it to
`schedule-event!`; there `ts-on (+ off (* 1000 t))` replaces
`(clock/audible-perf-ms snap t)` for MIDI notes only (visual callbacks keep
`audible-perf-ms`). `stop!` does not stop the clock (unchanged behaviour). Add
`[repulse.midi-clock :as midi-clock]` to the `ns` form.

### 8. Built-ins (`app/src/repulse/env/builtins/midi.cljs`) — Decisions 14, 16

- `"midi-out"`: `(-> (midi/ensure-access!) (.catch #(set-output! (str "MIDI error: " %) :error)))`
  then return the pattern as today (both arities).
- `"midi-clock-out!"`: true → `ensure-access!` then `audio/start-midi-clock!`; false →
  `audio/stop-midi-clock!`. Remove the `::clock-bpm` watch.
- `builtin_meta.edn` `:doc` updates (no new names): `midi-sync!` — "Follow the 24 ppqn
  MIDI clock of a connected device (tempo averaged over one beat, updated at most once
  per beat). (midi-sync! false) stops following immediately; the tempo stays where it
  is. CC mappings keep working while synced."; `midi-clock-out!` — mention that pulses
  are timestamped on the audio clock and follow tempo changes at the bar. Then
  `npm run gen:ai-docs` and commit the generated files.

### 9. Browser tests

`e2e/midi.spec.ts`:
- Header comment: the bugs are fixed; describe the dispatcher instead.
- D1: update the "midi-out has no access request of its own" comment (the `midi-map`
  line may stay).
- D1b, D4: remove `test.fail()`.
- D3 (rewrite the measurement on `timestamp`, not `at`): pulses `p` = sent with
  `data[0] === 0xf8`; every consecutive `timestamp` difference within
  20.833 ± 1 ms; `(p.length − 1) / ((ts_last − ts_first) / 500)` within 24 ± 0.05; Start
  first, Stop last, no sends 300 ms after `false` (as today).
- D3b (new) tempo change: `(bpm 120)`, clock on, wait 0.5 s, `(bpm 150)`, wait 3 s (the
  stopped transport re-anchors at the next whole bar, ≤ 2 s), clock off: the last 20
  pulse intervals are 16.667 ± 1 ms (`60000 / 150 / 24`).
- D4b (new) timestamps, not arrival: sync on, then in **one** `page.evaluate` fire 49
  pulses with `receive([0xf8], t0 + 25*k + (k % 2 ? -2 : 2))`, k = 0…48 (all delivered
  within ~1 ms) → `bpm` within 100 ± 0.01.
- D6: replace the `requests > 1` poll with `expect(requests).toBe(1)` (sync reuses the
  granted access); the rest unchanged, stays green.
- D7: unchanged, stays green.
- D8 (new) sync and CC together: `(midi-map :cc 74 :bpm)`, `(midi-sync! true)`,
  `sendClock(page, 100, 60)` → bpm 100 ± 2; then `[0xb0, 74, 127]` → bpm 240 (± 0.001).
- D9 (new) sync off stops immediately: sync on, `sendClock(100, 60)` → 100 ± 2;
  `(midi-sync! false)`; `sendClock(60, 60)` → bpm still within 100 ± 2.

`e2e/live-audio.spec.ts` L6: same pattern; assert `voices ≤ 256`, `voicesStolen > 0`,
`voiceCapDrops === 0`, `nonfiniteKills === 0`, RMS > 1e-3, captured PCM finite
(`assertFinitePcm`) and max sample-to-sample jump ≤ 0.5 (add
`export function maxJump(x: ArrayLike<number>): number` to
`e2e/helpers/audio-analysis.ts`). Log the measured values in the comment as the other
tests do.

### 10. Docs

- `CLAUDE.md`, "QA2: voices are built at trigger time; `render` never allocates.":
  replace "Over a cap the event is dropped and counted (no voice stealing)." with
  "Over the pending cap the event is dropped and counted. At the voice cap (QA6) a due
  voice steals one: a dead voice, else the oldest released, else the quietest; the victim
  fades out over 5 ms in one of `MAX_FADING = 64` extra pre-reserved slots (`voices`
  capacity 320) and is counted in `voices_stolen`; only when all fade slots are busy is
  the new voice dropped (`voice_cap_drops`). Filter state, delay lines and decaying gains
  flush values below 1e-20 to 0 (no denormals)."
- `docs/ARCHITECTURE.md` line ~145 ("at most 256 voices sound at once; no voice
  stealing"): describe stealing and the fade; the MIDI section: one dispatcher with
  handler keys.
- `docs/USAGE.md`: `midi-sync!` sections (~3131, ~4861: "return to manual BPM" →
  "stop following; the tempo stays at the last synced value"; one-beat averaging);
  `midi-clock-out!` (~4783: timestamped, follows `bpm` changes at the next bar); a note
  on the 256-voice limit and stealing where voices/performance are described.
- `docs/TESTPLAN.md` Web MIDI row: no `test.fail()` markers remain; list D1–D9.
- `ROADMAP.md`: Rule 2 (delivered, implementation-order status, *Where we stand*).

## Files to change

| File | Change |
|------|--------|
| `packages/audio/src/lib.rs` | `MAX_FADING`, `VOICE_SLOTS`, `steal_fade_len`, `ActiveVoice.stolen/fade_left`, `Voice::is_released/level`, `pick_victim`, `admit`, fade in `render`, `retain`, `voices_stolen` counter/getter, `active_voice_count` (non-stolen), `DENORMAL_FLOOR`/`flush_denormal` in `Biquad::tick`, KS, gain decays, meter peaks |
| `packages/audio/src/qa6_tests.rs` | New: stealing order, fade, pool, stress, denormal tests |
| `packages/audio/src/qa2_tests.rs` | `voice_cap` and `render_is_allocation_free` cap assertions; `ActiveVoice` test constructor gets the new fields; golden untouched |
| `app/public/worklet.js` | Stats: `voicesStolen` |
| `npm run build:wasm` | Rebuild `app/public/repulse_audio*.{js,wasm}` |
| `app/src/repulse/midi.cljs` | Dispatcher + handler registry, `attach!` on grant/statechange, CC handler registered as `:cc`, remove `register-cc-listener!` and the `setInterval` clock, public `send-clock-byte!` with timestamp |
| `app/src/repulse/midi_clock.cljs` | New pure ns: `pulse-times`, `next-segments`, `clock-in-step`, `smooth-offset` |
| `app/src/repulse/midi_clock_test.cljs` | New unit tests (vectors below) |
| `packages/core/src/repulse/test_runner.cljs` | Register `repulse.midi-clock-test` |
| `app/src/repulse/audio.cljs` | Clock-in via dispatcher and event timestamps, `set-midi-sync!` through `ensure-access!`, clock-out pump `start-midi-clock!`/`stop-midi-clock!`, `midi-offset!` shared with `midi-out` notes, `voicesStolen` in `engine-stats` |
| `app/src/repulse/env/builtins/midi.cljs` | `midi-out` requests access; `midi-clock-out!` uses the pump; drop `::clock-bpm` watch |
| `app/src/repulse/content/builtin_meta.edn` | `:doc` of `midi-sync!`, `midi-clock-out!` |
| `npm run gen:ai-docs` | Regenerated `builtins.generated.js`, `docs/ai/builtins.json` (+ grammar files if touched) |
| `e2e/midi.spec.ts` | Remove `test.fail()` (D1b, D4), tighten D3, D6 `requests` = 1, new D3b, D4b, D8, D9 |
| `e2e/live-audio.spec.ts` | L6: stolen instead of dropped, finite, max jump |
| `e2e/helpers/live.ts` | `EngineStats.voicesStolen` |
| `e2e/helpers/audio-analysis.ts` | `maxJump` |
| `CLAUDE.md` | QA2 paragraph: stealing, fade slots, denormal flush |
| `docs/ARCHITECTURE.md`, `docs/USAGE.md`, `docs/TESTPLAN.md` | See step 10 |
| `ROADMAP.md` | Mark delivered (Rule 2) |

## Definition of done

Reference vectors are exact unless a tolerance is given. Everything except the two human
checks runs in CI (`cargo test`, `npm run test`, `npm run test:e2e`).

- [ ] **Rust steal order** (`qa6_tests`): `steal_prefers_oldest_released` steals the
      released `442` voice although the unreleased `441` voice is older;
      `steal_quietest_when_none_released` steals the youngest voice when it is the
      quietest (gain ≈ 0.00098 vs ≈ 0.005); in both `voices_stolen() == 1`,
      `voice_cap_drops() == 0`, `active_voice_count() == 256`.
- [ ] **Rust cap and fade slots:** 300 × `ks:harp:110` at t = 0 → after one block
      `voices.len() == 300`, `active_voice_count() == 256`, `voices_stolen() == 44`
      (indices 0–43), `voice_cap_drops() == 0`; after two blocks `voices.len() == 256`;
      capacity 320 throughout. 321 at t = 0 → `voices_stolen() == 64`,
      `voice_cap_drops() == 1`. `steal_fade_len` = 220 / 240 / 480 at 44.1 / 48 / 96 kHz.
- [ ] **Rust click-free steal:** in `steal_fade_is_click_free` the sample before the steal
      has `|x| > 0.6` and the maximum sample-to-sample jump of the whole render is
      `< 0.1`.
- [ ] **Rust stress:** 300 `sine:220` voices at `t_k = k/300` s over 2 s →
      `voices_stolen() == 44`, `voice_cap_drops() == 0`, `queue_cap_drops() == 0`,
      `nonfinite_kills() == 0`, all samples finite, no sample-to-sample jump > 0.5.
- [ ] **Rust denormals:** the 500 Hz lowpass fed 100 ones then 44 100 zeros never outputs
      `0 < |y| < f32::MIN_POSITIVE` and ends with all four state values exactly 0.0; a
      meter peak of 1.0001e-20 is 0.0 after one block.
- [ ] **Rust guards:** `golden_render_matches` passes unchanged (dry ≤ 1e-5, energy ≤ 1e-4
      relative; `qa2.bin` not re-recorded, the test file's golden section not edited);
      `render_is_allocation_free` reports 0 allocations with `voices_stolen() > 0`;
      `cargo clippy -- -D warnings` and `cargo fmt --check` pass.
- [ ] **CLJS clock math** (`repulse.midi-clock-test`), with
      `s0 = {:cycle-dur 2.0 :anchor-time 0.0 :anchor-cycle 0}`:
      `(pulse-times nil s0 0.0 0.5)` has 24 times, first `0.0208333…` (1/48), last `0.5`,
      every difference `0.0208333…` (± 1e-12); with
      `{:cycle-dur 2.0 :anchor-time 10.0 :anchor-cycle 4}` the window `(10.0, 10.1]` gives
      4 pulses starting at `10.0208333…`; at 140 BPM (`:cycle-dur (/ 240 140)`) the
      spacing is 17.857 ms (± 1e-9 s). Tempo change at a bar:
      `prev = s0`, `cur = {:cycle-dur 1.6 :anchor-time 4.0 :anchor-cycle 2}` (150 BPM from
      bar 2), window `(3.9, 4.09]` → `3.9166…, 3.9375, 3.9583…, 3.9791…` from `prev`'s
      20.833 ms grid, then `4.0, 4.0166…, 4.0333…, 4.05, 4.0666…, 4.0833…` on `cur`'s
      16.667 ms grid (10 times, 4.0 exactly once, ± 1e-9). `next-segments`: same anchor →
      unchanged; anchor time moved → old `cur` becomes `prev`; only `cycle-dur` changed at
      the same anchor time → `prev` kept.
      `clock-in-step` over pulses at exactly 25 ms emits bpm 100.0 at pulse 25 and 49 and
      nil on all other pulses of 60; alternating ±2 ms jitter (`25k ± 2`) still gives 100.0
      (± 1e-9); 20.8333… ms spacing gives 120.0 (± 1e-9); a 200 ms gap after 24 pulses
      emits nothing until 25 pulses after the gap; a pulse from a second source is
      ignored. `(smooth-offset nil 100)` = 100, `(smooth-offset 100 102)` = 100.1,
      `(smooth-offset 100 125)` = 125.
- [ ] **E2E MIDI** (`e2e/midi.spec.ts`, no `test.fail()` left): D1b sends notes with
      `(midi-out 1 (seq :c4 :e4))` alone; D3 at `(bpm 120)`: every pulse interval
      20.833 ± 1 ms and 24 ± 0.05 pulses per beat, measured on `timestamp`; D3b after
      `(bpm 150)` the last 20 intervals are 16.667 ± 1 ms; D4 `(midi-sync! true)` +
      pulses at 100 BPM → 100 ± 2; D4b 49 timestamped jittered pulses delivered at once →
      100 ± 0.01; D6 CC still maps with sync on and exactly 1 `requestMIDIAccess`; D7 sync
      off leaves 120; D8 clock → 100 ± 2 then CC 74 → 240; D9 after
      `(midi-sync! false)` pulses at 60 BPM leave 100 ± 2.
- [ ] **E2E live** L6: `voices ≤ 256`, `voicesStolen > 0`, `voiceCapDrops === 0`,
      `nonfiniteKills === 0`, capture finite, RMS > 1e-3, max jump ≤ 0.5, playback
      stops and restarts.
- [ ] **Docs:** `CLAUDE.md` QA2 paragraph describes stealing, the 64 fade slots and the
      denormal floor; `docs/USAGE.md` `midi-sync!` / `midi-clock-out!` text matches
      Decisions 9–14; `docs/ARCHITECTURE.md` no longer says "no voice stealing";
      `builtin_meta.edn` docs updated and `npm run gen:ai-docs` output committed
      (`check:ai-docs` clean).
- [ ] **Hardware check (human):** REPuLse as clock master drives a hardware sequencer or
      DAW for 5 minutes without audible drift. As clock slave it follows a tempo change
      within one bar.
- [ ] **Listen check (human):** the stress pattern shows no clicks from voice stealing.
- [ ] `npm run test:all` passes and `npx shadow-cljs compile app` compiles without
      warnings.
- [ ] The PR description ends with a test protocol (CLAUDE.md Rule 5) that includes both
      human checks, with these snippets at least:
      `(->> (fast 75 (seq :c4 :e4 :g4 :b4)) (synth :sine) (amp 0.02) (decay 4))` at
      `(bpm 120)` (listen: every new note sounds, no clicks),
      `(midi-clock-out! true)` / `(bpm 140)` / `(midi-clock-out! false)` (DAW follows,
      tempo change at the next bar), `(midi-map :cc 7 :amp)` + `(midi-sync! true)` (CC 7
      moves the volume while tempo follows), `(midi-sync! false)` (tempo stays),
      `(midi-out 1 (seq :c4 :e4))` in a fresh tab (notes arrive without another MIDI call).

## What NOT to do

- Don't add a default-on master limiter. FX1 decides that (opt-in recommended there).
- Don't implement new MIDI features (capture, new CC targets). Those are N1 and SK3–SK5.
  No transport start/stop from incoming Start/Stop, no Song Position Pointer, no MIDI
  output port selection.
- Don't change Ableton Link or OSC. That's LIVE1.
- Don't re-record `src/golden/qa2.bin` or loosen `golden_render_matches`; a golden
  failure means stealing or flushing touched a path it must not touch.
- Don't grow `voices` in `render` and don't steal below the cap (no "pre-emptive"
  stealing, no voice priority per track); stealing only acts when 256 non-stolen voices
  sound.
- Don't call `output.clear()` on clock stop (it would discard queued note-offs); don't
  move the clock to a Worker timer or the AudioWorklet (separate phase if hidden-tab
  timing ever needs more than the 1.5 s window).
- Don't add stealing to the JS synthesis fallback / `"offline-js"` path; QA6 changes the
  WASM engine only.
