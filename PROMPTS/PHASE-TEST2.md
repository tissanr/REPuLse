# Phase TEST2 — Live-Path Test Harness: AudioWorklet + WASM, Web MIDI Mock & Network Fixtures

> **Automation:** 🤖 auto — every deliverable is a Playwright or CLJS/Rust test that runs
> headless in CI. The phase adds no sound and changes no behaviour, so no listen check is
> needed.

**Milestone:** none — development tooling (Tooling block, right after TEST4, so the
remaining 🤖👂 phases can verify more of themselves)
**Depends on:** TEST1, TEST3, EXP1, QA2 (all delivered). Recommended: TEST4 first — both
add e2e specs and helpers; TEST2's Web MIDI mock replaces TEST4's "no MIDI access/device"
assertions where a mocked device makes the real path testable.
**Unblocks:** QA6 and N1 (MIDI dispatch, clock, voice stealing), SK3–SK5 (MIDI capture),
SMP1 (live capture of recorded takes). VIZ1 (implemented 2026-11-24) can add live-path
checks for its per-track meters (`meter_next`) on top. Each of these specs names the
TEST2 helpers it should use.

## Goal

Every automated audio test today goes through the offline path: the TEST1 harness
(`"offline-js"`) or the EXP1 offline WASM render behind `(export …)`. The one path a user
actually hears while live coding — the scheduler sending `trigger_v2` / `trigger_v3`
messages to the `repulse-processor` AudioWorklet in a real `AudioContext` — is only
checked indirectly by `(export :song :realtime)`. MIDI is not tested in the browser at
all, and sample loading from GitHub is blocked in every e2e run.

TEST2 gives the live path, Web MIDI and the network the same kind of automated coverage
the offline path has:

- **A. Live audio:** capture N seconds of the live master output while a pattern plays,
  read the WASM engine's voice counters, and assert measured properties (onsets, level,
  pan, decay, FX) on the live path, plus live ↔ offline parity.
- **B. Web MIDI mock:** a fake `navigator.requestMIDIAccess` with scriptable inputs and
  recording outputs, so MIDI out, clock out, clock in and CC mapping are tested without
  hardware.
- **C. Network fixtures:** local fixtures for the GitHub sample-repo import and the
  default manifests, so `(samples! "github:…")` is tested end to end.
- **D. Docs:** `docs/TESTPLAN.md` and `CLAUDE.md` stop calling the live path "future TEST2
  scope".

Before / after, for one release-protocol item (#108, `docs/TESTPLAN.md`):

```text
Before: "Live playback: e-piano with reverb sounds as before"
        covered on the export path; "the live AudioWorklet path is TEST2"

After:  e2e/live-audio.spec.ts › L8: live capture of the FM e-piano with a master
        reverb is finite, non-silent and has a tail > 10× the dry tail
```

## Background

### What already exists (the old stub predates it)

- **Backend proof.** `window.__REPULSE_APP__.audioBackend()` (`app/src/repulse/app.cljs`
  ≈ line 400) returns `"audioworklet+wasm"` once `audio/worklet-ready?` and
  `audio/recorder-node` are set. `e2e/helpers/app-export.ts › loadApp` already polls it.
  The worklet's `"ready"` message also logs `[REPuLse] audio backend: audioworklet+wasm`.
- **Real-time capture.** `init-recorder!` (`app/src/repulse/audio.cljs` ≈ line 144) puts a
  pass-through recorder worklet (`app/public/worklets/recorder-processor.js`) between
  `master-tap` and the analyser. `capture!`, `arm-capture!`, `on-recorder-message!` and
  `finish-capture!` (≈ lines 1429–1600) use it for `(export :song :realtime)`. The specs
  `export-parity.spec.ts` and `audio-properties.spec.ts › M5` already run real-time
  captures headless in CI, so a real `AudioContext` is stable enough there.
- **Engine counters.** `AudioEngine` (`packages/audio/src/lib.rs` ≈ line 2385) exposes
  `queue_cap_drops`, `voice_cap_drops` and `nonfinite_kills`. There is no getter for the
  number of sounding or pending voices, and `worklet.js` has no message that reports any
  counter to the main thread.
- **Worklet messages** (`app/public/worklet.js`): `init`, `trigger`, `trigger_v2`,
  `trigger_v3`, `stop`, `sync` (replies `synced`), `transition`.
- **Randomness is already deterministic.** `time->rand` / `time->rands`
  (`packages/core/src/repulse/core.cljs` ≈ line 563) are Tidal's xorshift on the event
  time; `core_test.cljs › sometimes-deterministic` and the TL4 tests pin it. The
  `docs/TESTPLAN.md` gap "randomized pattern determinism" is stale; TEST2 only corrects
  the doc.

### MIDI code today

- `app/src/repulse/midi.cljs`: `ensure-access!` (`requestMIDIAccess {:sysex false}`), CC
  mapping via `on-midi-message` set as `input.onmidimessage` on every input, outputs in
  `midi-outputs`, clock out driven by `setInterval` (`clock-interval-id`).
- `app/src/repulse/audio.cljs` ≈ line 1875: `set-midi-sync!` calls `requestMIDIAccess`
  again and **overwrites** `input.onmidimessage` with `handle-midi-msg!` (clock pulses
  `0xF8`, start `0xFA`, stop `0xFC`). This is the QA6 bug "enabling sync silently disables
  CC mapping"; `(midi-sync! false)` only clears the pulse buffer and keeps the handler.
- Built-ins: `midi-out`, `midi-map`, `midi-clock-out!`, `midi-sync!`, `midi-export`.
- The only browser MIDI test is the file export (`stems-midi.spec.ts`).

### Network code today

- `app/src/repulse/samples.cljs`: `load-github!` fetches
  `https://api.github.com/repos/<owner>/<repo>/git/trees/<branch>?recursive=1`, then audio
  files from `https://raw.githubusercontent.com/<owner>/<repo>/<branch>/…`;
  `load-lisp-manifest!` fetches `.edn` manifests; the default manifests also come from
  `raw.githubusercontent.com`.
- `loadApp` aborts every `raw.githubusercontent.com` request so `:bd`/`:sd`/`:hh` fall
  back to the WASM drum voices. No test loads a sample over the (mocked) network.
- Freesound search (`app/src/repulse/ai/tools.cljs › freesound-search!`) needs a user API
  key and goes through the AI agent; it stays out of scope.

## Implementation

### 0. Baseline

Run Rule 4 (`npm run gen:grammar && npm run gen:ai-docs && npm run test`) and
`npm run test:e2e` on the unmodified branch. Record the e2e wall time; the DoD compares
against it.

### 1. Engine counters (Rust, read-only)

In `packages/audio/src/lib.rs` add two getters next to `voice_cap_drops`:

```rust
/// Voices currently sounding (≤ MAX_VOICES).
pub fn active_voice_count(&self) -> u32 { self.voices.len() as u32 }
/// Triggered voices waiting for their start time (≤ MAX_PENDING).
pub fn pending_voice_count(&self) -> u32 { self.pending.len() as u32 }
```

Add a Rust test that triggers 3 voices with a short decay, renders until they end and
asserts `active_voice_count` goes 0 → 3 → 0 and `pending_voice_count` drains. Run
`qa2_tests::render_is_allocation_free` and `golden_render_matches` unchanged — the getters
must not touch the render path. Rebuild WASM (`npm run build:wasm`) and commit the
regenerated `app/public/repulse_audio*` files the same way earlier phases did.

### 2. Worklet `stats` message

In `app/public/worklet.js` handle `{type: 'stats', id}` by replying
`{type: 'stats', id, voices, pending, queueCapDrops, voiceCapDrops, nonfiniteKills}`
(all from the getters; `null`s while `this.engine` is not ready). No per-block work, no
allocation in `process()`.

In `audio.cljs` add `engine-stats` → Promise of a JS object, keyed by `id` the way
`sync-worklet!` matches `synced` (reuse its counter pattern; the `"stats"` branch goes
into the existing `onmessage` `condp`). Resolve `nil` when the worklet is not ready.

### 3. Live capture hook

Add `audio/capture-live!` `[seconds]` → Promise of `{:sample-rate :left :right}` that
records the master output for `seconds` while whatever is playing keeps playing. Reuse the
recorder worklet and its message protocol — **no second recorder, no new worklet**. Read
`arm-capture!` / `on-recorder-message!` / `finish-capture!` first: if the recorder
protocol is song-specific, factor the shared start/stop/collect part out and keep
`(export :song :realtime)` byte-for-byte the same (its specs must stay green unchanged).
A live capture while a song capture is armed rejects with a clear error.

Expose both on the existing test object in `app.cljs` (`__REPULSE_APP__`, which already
ships in release builds and holds `audioBackend`, `playing`, `evaluate`):

```clojure
:engineStats (fn [] (audio/engine-stats))
:captureLive (fn [secs] (-> (audio/capture-live! secs)
                            (.then (fn [{:keys [sample-rate left right]}]
                                     #js {:sampleRate sample-rate
                                          :left (js/Array.from left)
                                          :right (js/Array.from right)}))))
```

### 4. Live helpers — `e2e/helpers/live.ts`

- `loadLive(page)` = `loadApp` + a first user-gesture-free `ensure-running` (the config
  already passes `--autoplay-policy=no-user-gesture-required`).
- `playAndCapture(page, code, {warmup = 0.5, seconds = 2})`: set the editor text,
  Alt+Enter, wait `warmup`, `captureLive(seconds)`, `(stop)`, return a `Wav16`-shaped
  object and run `assertFinitePcm` on both channels.
- `engineStats(page)` and `waitForIdleEngine(page, timeout)` (polls until `voices === 0
  && pending === 0`).

Reuse `rms`, `countOnsets`, `tailRms`, `spectralCentroid`, `estimatePitch`, `rmsStereo`
from `e2e/helpers/audio-analysis.ts`; add nothing there unless a test needs it.

### 5. Live audio spec — `e2e/live-audio.spec.ts`

Property assertions only. Thresholds come from measured values with at least a 2× margin,
written next to each assertion as `// measured: …` (the TEST3 convention). Each pair of
renders is captured in the same page so the machine, sample rate and Chromium version
match.

| Test | Code (sketch) | Assertion |
|---|---|---|
| L1 backend + onsets | `(bpm 120) (seq :bd :sd :bd :sd)` | backend `audioworklet+wasm`; 2 s capture finite, RMS > floor, `countOnsets` equals the event count `evalToEvents` reports for the captured window (± 1) |
| L2 amp | same with `(amp 0.25 …)` vs `(amp 1 …)` | RMS ratio in [0.15, 0.4] (≈ 0.25) |
| L3 pan | `(pan -1 …)` vs `(pan 1 …)` | left/right energy > 10× on the panned side, both ways |
| L4 decay | `(decay 0.05 …)` vs `(decay 0.8 …)` on a saw | windowed RMS 0.2–0.4 s after each onset is ≥ 5× larger for the long decay |
| L5 cleanup | play, `(stop)` | `waitForIdleEngine` within 2 s; drops and `nonfiniteKills` stay 0 |
| L6 voice cap | 512 long-decay notes per cycle | `voices ≤ 256`, `voiceCapDrops > 0`, capture finite, page responsive (`playing()` toggles). Annotate: QA6 replaces drop-when-full with stealing and updates the drops assertion |
| L7 WASM voices | one SYN2 FM preset, one SYN1 pluck, one SYN6 oscillator | each finite and non-silent; `estimatePitch` within ±5 % of the note on the oscillator |
| L8 master FX | FM e-piano ± `(master (fx :reverb 0.4))` | tail > 10× dry tail (release item #108) |
| L9 track FX | `(fx :filter :freq 800)` on a saw track vs none | `spectralCentroid` ratio < 0.5 |
| L10 orbit send | TL7b reverb send on one track | tail present on the live path, absent with send 0 |
| L11 effect-plugin worklet | one plugin effect from `app/public/worklets/` (limiter: peak ≤ ceiling + 1 dB) | property holds on the live capture |
| L12 live ↔ offline parity | a 2-track pattern via `captureLive` and via `(export 2)` | onset times align within 15 ms after aligning the first onset; RMS within ±3 dB |

No PCM golden files on the live path: start phase and block timing vary between runs.
Exact-output stability stays guarded at engine level by QA2's `golden_render_matches`.

### 6. Web MIDI mock — `e2e/helpers/midi-mock.ts`

`installMidiMock(page, {inputs = 1, outputs = 1})` runs in `addInitScript` and replaces
`navigator.requestMIDIAccess` with a function that resolves a fake `MIDIAccess`:

- `inputs` / `outputs`: real `Map`s of fake ports (`id`, `name`, `state: 'connected'`),
  as `midi.cljs` (`.forEach`) and `audio.cljs` (`.values`) both iterate them.
- Fake inputs honour both `onmidimessage =` and `addEventListener('midimessage', …)`, so
  the mock keeps working after QA6 switches to one dispatcher.
- Fake outputs record every `send(data, timestamp)` into `window.__MIDI_MOCK__.sent` as
  `{port, data: number[], timestamp, at: performance.now()}`.
- `window.__MIDI_MOCK__.receive(bytes, timestamp?)` fires a `midimessage` on every input.

### 7. MIDI spec — `e2e/midi.spec.ts`

| Test | Assertion |
|---|---|
| D1 `midi-out` notes | `(midi-out 1 (seq :c4 :e4))` for one cycle sends note-on `0x90 60 v` and `0x90 64 v` plus matching note-offs, in order, on channel 1 |
| D2 `midi-out` channel | channel 10 → status bytes `0x99` / `0x89` |
| D3 clock out | `(midi-clock-out! true)` at `(bpm 120)` sends 24 ± 2 `0xF8` per beat over 2 s; `false` stops them |
| D4 clock in | 24 `0xF8` pulses per beat at 100 bpm through `receive` with `(midi-sync! true)` → `__REPULSE_APP__` BPM ≈ 100 (± 2) |
| D5 CC mapping | `(midi-map :cc 74 :filter)` then CC 74 = 127 and = 0 → the mapped value moves to max and min (read it where the inspector reads it) |
| D6 sync + CC together | `(midi-map :cc 74 :filter)`, then `(midi-sync! true)`, then CC 74 → mapping still fires. **Fails today** (QA6 bug): mark with `test.fail()` and the comment `// QA6 fixes this; remove test.fail() there`. Playwright then fails the suite as soon as QA6 makes it pass without removing the marker |
| D7 sync off | `(midi-sync! false)` then pulses at 60 bpm → BPM unchanged. Also `test.fail()` until QA6 |

Use the exact built-in signatures from `builtin_meta.edn`; adjust the snippets above to
them rather than the other way round.

### 8. Network fixtures — `e2e/fixtures/samples/` + `e2e/samples-net.spec.ts`

- Fixture repo: a tree JSON in the GitHub API shape with two folders (`kick/`, `snare/`)
  and two tiny 16-bit mono WAVs each (≤ 4 KB, generated by a script in the spec setup or
  committed; no third-party audio).
- A `routeFixtureRepo(page)` helper fulfils `api.github.com/repos/test/repo/git/trees/…`
  and `raw.githubusercontent.com/test/repo/…` from the fixture; every other external
  request stays aborted, as `loadApp` does today.

| Test | Assertion |
|---|---|
| N1 import | `(samples! "github:test/repo")` → `(sample-banks)` lists `kick` and `snare`; no console error |
| N2 play | `(s "kick")` (exact form per `builtin_meta.edn`) on the live path → `captureLive` non-silent, onset count matches |
| N3 missing branch | tree request 404 for `main` → falls back the way `load-github!`'s caller documents, or shows its error text verbatim |
| N4 bad manifest | an `.edn` manifest that does not parse → the `Lisp manifest parse failed` warning, no crash |

### 9. CI

The new specs live in `e2e/` and run in the existing Playwright job with the existing
`chromium` project. **Do not edit `.github/workflows/`** — QA7 owns the CI files (and a
🤖 phase must not change the gate). If the full e2e run grows by more than 3 minutes,
tag the slowest live specs `@slow` and report the numbers in the PR instead of changing
CI.

### 10. Docs

- `docs/TESTPLAN.md`: rewrite *Browser Audio Boundary* (offline harness, EXP1 offline
  WASM, live path = TEST2 helpers); update *What Is Not Fully Covered Yet* (remove live
  capture, plugin output through the production graph and randomness — point to the
  core tests; keep MIDI **hardware**, Freesound, real GitHub); add coverage-map rows for
  `live-audio`, `midi`, `samples-net`; flip release item #108 to covered; rewrite the
  *Adding Coverage* bullet "use or extend the future TEST2 harness" into concrete helper
  names.
- `CLAUDE.md`, *Build & test*: replace "(that is TEST2)" with one sentence naming
  `e2e/helpers/live.ts` and `e2e/helpers/midi-mock.ts`.
- `docs/CONTRIBUTING.md`: one line per new helper if it lists test helpers.
- No `USAGE.md` change: no user-facing built-in.

## Files to change

| File | Change |
|---|---|
| `packages/audio/src/lib.rs` | `active_voice_count`, `pending_voice_count` + test |
| `app/public/repulse_audio*` | regenerated by `npm run build:wasm` |
| `app/public/worklet.js` | `stats` message |
| `app/src/repulse/audio.cljs` | `engine-stats`, `capture-live!` (shared recorder protocol) |
| `app/src/repulse/app.cljs` | `engineStats`, `captureLive` on `__REPULSE_APP__` |
| `e2e/helpers/live.ts`, `midi-mock.ts` | new |
| `e2e/live-audio.spec.ts`, `midi.spec.ts`, `samples-net.spec.ts` | new |
| `e2e/fixtures/samples/` | new fixture repo |
| `docs/TESTPLAN.md`, `CLAUDE.md`, `docs/CONTRIBUTING.md` | docs |
| `ROADMAP.md` | delivered section, table row, *Where we stand* |

## Definition of done

- [ ] `npm run test:all` passes; `qa2_tests` (allocation-free, golden render) unchanged.
- [ ] `live-audio.spec.ts` L1–L12, `midi.spec.ts` D1–D7 (D6/D7 as `test.fail()`),
      `samples-net.spec.ts` N1–N4 pass headless in Chromium, three runs in a row locally.
- [ ] Every threshold has a `// measured:` comment with at least a 2× margin.
- [ ] `export-parity.spec.ts` and `audio-properties.spec.ts` pass unchanged.
- [ ] e2e wall time before/after is in the PR; `.github/workflows/` is untouched.
- [ ] `docs/TESTPLAN.md` no longer calls the live path future work; release item #108 is
      covered.
- [ ] QA6, N1, SK3 and SMP1 specs mention which TEST2 helper they should use (one line
      each under *Depends on* / testing notes).
- [ ] PR ends with a `## Test protocol` (Rule 5): for a test-only phase it lists the new
      spec runs and two regressions (`(export :song :realtime)` still downloads;
      live playback of a demo still sounds as before).

## What NOT to do

- Don't add a second recorder worklet or a test-only processor; reuse the recorder.
- Don't put any counting or posting into `process()` beyond what exists.
- Don't commit live-path PCM golden files.
- Don't fix the QA6 MIDI bugs here — pin them with `test.fail()`.
- Don't touch `.github/workflows/`, `vercel.json` or the pipeline commands.
- Don't call real network services in any test.
