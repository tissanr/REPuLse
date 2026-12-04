# REPuLse — Roadmap

## Where we stand (updated 2026-12-04)

| Milestone | Delivered | Still open |
|---|---|---|
| **M1** Tidal-Lisp core | 15 / 16 | MST1 (🤖👂) |
| **M2** Full songs | 10 / 12 | VIZ1 (🤖👂, implemented — watch-and-listen check open), DEMO1 (🤖👂, implemented — listen check open) |
| **M3** Plays with others | 0 / 3 | N1, LIVE1, LIVE2 |
| **M4** Sketchpad | 3 / 7 | SMP1 (🤖👂), SK3, SK4, SK5 |

- **Testing first (2026-12-03):** the Tooling block runs before the remaining milestone
  work. The live AudioWorklet + WASM path (only indirectly tested through
  `(export :song :realtime)`), Web MIDI and sample loading over the network had no
  browser tests, yet QA6, N1, SMP1 and SK3–SK5 build on them, and pushes to `dev` (where
  the pipeline auto-merges) are not tested after the merge. Order: **QA7** (🧑: CI on
  `dev`, Node 24, coverage, file splits), **TEST4**, **TEST2** (🤖, expanded from a stub
  to a full spec: live capture and engine counters, Web MIDI mock, network fixtures).
- **DEMO1 implemented (2026-12-04):** ten song demos (`(demo)` lists songs and sketches,
  `:sunrise` opens as a four-buffer project), harmony/form/level tests and
  `docs/DEMO-COVERAGE.md` (56.7 % of the musical built-ins). Not delivered until the owner's
  listen check (🤖👂) has passed — PR on `dev`.
- **TL8 delivered (2026-12-03):** comparisons, rounding, `reset`/`restart`, `pace`/`gap`,
  `/` slow in mini-notation, `note` and per-event `bank`; `docs/STRUDEL-PARITY.md` has no 📋 row
  outside M3 any more.
- **TEST2 delivered (2026-12-03):** live-path capture and engine counters
  (`e2e/helpers/live.ts`), a Web MIDI mock (`e2e/helpers/midi-mock.ts`) and GitHub
  sample-repo fixtures; the MIDI bugs it found are pinned with `test.fail()` for QA6.
- **Next for the unattended pipeline:** TEST4 (e2e coverage expansion: generated tests
  from `builtin_meta.edn`, demos and tutorial, measured e2e coverage, fuzzing, added
  2026-11-27; merged into `dev`). Since 2026-11-28 the pipeline also builds 🤖👂 phases (QA6, DEMO1, N1, …
  in table order) into `needs-review` PRs that wait for the human check; MST1 waits for
  its owner decisions. VIZ1 is implemented (2026-11-24); WS6 and QA1–QA4 are delivered.
- **New ideas** go in as *Story* issues; the pipeline turns them into phase-proposal PRs
  (see *Where new phases come from* below).
- **Added 2026-11-27:** DEMO1 (song demos): ten complete pieces built on real harmony
  (ii–V–I, modulation, modes, odd meters, canon) that together use ≥ 55 % of the musical
  built-ins; delivered after the owner's listen check.
- **Added 2026-11-24:** MST1 (master output stage & loudness): REPuLse plays 6–11 dB
  quieter than streaming audio; three owner decisions (Q1–Q3) are open in its spec.
- **Added 2026-12-03:** TL8 (Strudel parity remainder: `docs/STRUDEL-PARITY.md` still had
  22 📋 rows although TL1 was delivered) and SMP1 (own sample folders and `(rec …)` from
  the audio input, M4). `docs/FUTURE-FEATURES.md` was pruned: delivered ideas removed,
  the rest questioned.
- **Next for a human session:** QA7 (before the pipeline starts TEST4/TEST2: its file
  splits conflict with phases in flight), the VIZ1 watch-and-listen check (PR on `dev`), DEMO1
  (the last open M2 phase), then N1 opens M3. FX1 and KIT1 passed their listen checks on 2026-11-24. TL7c's
  listen check runs in the next release test round.
- **Added 2026-11-27:** V1 (version 1 launch: domain, link previews, phone fallback,
  issues #11 and #73, version label, demo video, `1.0.0` release). 🧑; waits for MST1
  and QA5 parts 1–3.
- **Side track open:** DOC1, UI1, R3, PLUG1, O2, PL1; quality track QA5 (🧑), QA6 (🤖👂;
  TEST2's MIDI mock is in place, runs before N1).

The *Status* column in the [implementation order](#implementation-order) table shows
every phase at a glance. Keep this box and that column current whenever a phase is
delivered or added.

## Direction & milestones (from 2026-10-26)

REPuLse is a **Tidal-style Lisp** for writing **full songs in code**, which can also
**play alongside other gear** and works as a **sketchpad** that hands ideas on to a DAW.
The four goals form layers, each depending on the one below, so the implementation
order follows the layers:

```
M4  Sketchpad          capture ideas (incl. MIDI keyboard → code), export, snapshots
M3  Plays with others  MIDI CC, Ableton Link, OSC, latency, outputs
M2  Full songs         sections, song form, automation, navigation, multi-buffer projects
M1  Tidal-Lisp core    the pattern language: Strudel/Tidal parity, effects, drum kits
```

Strudel parity is tracked function by function in
[docs/STRUDEL-PARITY.md](docs/STRUDEL-PARITY.md) and is the yardstick for M1.

The sound palette (which synthetic sounds and effects exist, are planned or are missing)
is tracked in [docs/SYNTHESIS-COVERAGE.md](docs/SYNTHESIS-COVERAGE.md). SYN6 and FX1
close the gaps a song needs; SYN7 and FX2 hold the rest and are deferred.

### Automation markers

Every planned phase carries one marker saying how far it can be implemented and verified
without a human:

| Marker | Meaning |
|---|---|
| 🤖 **auto** | Claude can implement it and verify it end to end with unit tests, offline-render tests and Playwright. Safe to run unattended. |
| 🤖👂 **auto + human check** | Implementable and mostly testable automatically, but final acceptance needs a human listen or real hardware (MIDI keyboard). |
| 🧑 **human-in-loop** | Needs hardware or external software (Ableton, other apps, audio interfaces) in the loop throughout. |

### Where new phases come from

Ideas are captured as **Story** issues on GitHub (*As a … I want … so that …*). The
pipeline grooms them (`.claude/commands/groom.md`): it checks code and roadmap, answers
"already exists", links a planned phase, asks one question, or groups related stories into
a **phase-proposal PR** that adds the spec and the entry here. Merging that PR approves the
phase; the pipeline then implements it in table order. 🤖 phases auto-merge into `dev`
when CI passes, 🤖👂 phases wait in a `needs-review` PR for the human check, 🧑 phases are
left to a human. Details: *Phase workflow* in `CLAUDE.md`.

### Implementation order

| # | Phase | Status | Title | Marker | Spec | Build model |
|---|---|---|---|---|---|---|
| **Tooling** | | | **Test coverage & CI (no milestone, runs first)** | | | |
| 0 | TEST3 | ✅ | Release-protocol automation: UI workflows & measured sound | 🤖 | full | sonnet |
| 0 | QA7 | 📋 | CI, tooling & code structure (CI on `dev`, Node 24, coverage, file splits) | 🧑 | outline | sonnet |
| 0 | TEST4 | 📋 | E2E coverage expansion: generated, measured, fuzzed | 🤖 | full | opus |
| 0 | TEST2 | ✅ | Live-path test harness: AudioWorklet + WASM, Web MIDI mock, network fixtures | 🤖 | full | opus |
| **Quality** | | | **Quality track (no milestone, from the 2026-11-20 review)** | | | |
| 0a | QA1 | ✅ | Robust language & pattern engine | 🤖 | full | opus |
| 0b | QA2 | ✅ | Hardened, allocation-free audio engine | 🤖 | full | opus |
| 0c | QA3 | ✅ | App robustness & keyboard accessibility | 🤖 | full | opus |
| 0d | QA4 | ✅ | One source for builtins, strict lint, shared helpers | 🤖 | full | sonnet |
| 0e | QA5 | 📋 | Security & backend hardening | 🧑 | outline | opus |
| 0f | QA6 | 📋 | Audio & MIDI timing quality | 🤖👂 | outline | opus |
| **Release** | | | **Release track (no milestone, after M1 and M2)** | | | |
| 0h | V1 | 📋 | Version 1 launch: public address, first impression & 1.0.0 release | 🧑 | full | sonnet |
| **M1** | | | **Tidal-Lisp core** | | | |
| 1 | TL1 | ✅ | Patterned arguments & pattern arithmetic | 🤖 | full | opus |
| 2 | TL2 | ✅ | Continuous signals | 🤖 | full | sonnet |
| 3 | TL3 | ✅ | Time & structure combinators | 🤖 | full | sonnet |
| 4 | TL3b | ✅ | Zoom, compress & structure extras | 🤖 | full | sonnet |
| 5 | TL4 | ✅ | Randomness & conditionals | 🤖 | full | sonnet |
| 6 | TL5 | ✅ | Layering, pitch & harmony | 🤖 | full | sonnet |
| 6a | TL4b | ✅ | Pick & fix | 🤖 | full | sonnet |
| 7 | TL6 | ✅ | Sample slicing & playback control | 🤖👂 | full | opus |
| 8 | TL7a | ✅ | Per-event filters, shape & crush | 🤖👂 | full | opus |
| 8b | TL7b | ✅ | Reverb & delay sends per orbit | 🤖👂 | full | opus |
| 8c | TL7c | ✅ | Vowel, envelopes & modulators | 🤖👂 | full | opus |
| 9 | KIT1 | ✅ | High-quality drum kits | 🤖👂 | full | opus |
| 9a | SYN6 | ✅ | Synth essentials: oscillators, drum kit, synth instruments | 🤖👂 | full | opus |
| 9b | FX1 | ✅ | Mixing, space & modulation effects | 🤖👂 | full | sonnet |
| 9c | MST1 | 📋 | Master output stage & loudness (−14 LUFS, true-peak limiter, meter) | 🤖👂 | full | opus |
| 9d | TL8 | ✅ | Strudel parity remainder: comparisons, rounding, reset, steps, `note`, per-event `bank` | 🤖 | full | sonnet |
| **M2** | | | **Full songs** | | | |
| 10 | SONG1 | ✅ | Sections, song form & full-song render | 🤖 | full | opus |
| 11 | SONG2 | ✅ | Song-time automation & transitions | 🤖 | full | sonnet |
| 12 | SONG3 | ✅ | Editor navigation: outline & go-to-definition | 🤖 | full | sonnet |
| 13 | SONG4 | ✅ | Multi-buffer projects | 🤖 | full | opus |
| 13a | WS1 | ✅ | Inspector column & status head (retire context panel) | 🤖 | full | opus |
| 13b | WS2 | ✅ | `(master …)` form & master fx outline group | 🤖 | full | sonnet |
| 13c | WS3 | ✅ | Inline sliders in code: `(slider v min max)` | 🤖 | full | opus |
| 13d | WS4 | ✅ | AI assistant rail | 🤖 | outline | sonnet |
| 13e | WS5 | ✅ | Code is the source of truth: track reconciliation, `:mute`/`:solo` in code | 🤖 | full | opus |
| 13f | WS6 | ✅ | Runtime-aware outline: run state per track, running group | 🤖 | full | sonnet |
| 13g | VIZ1 | 📋 | Honest track visuals & in-code visualizers (`pianoroll`, `scope`, …) | 🤖👂 | full | opus |
| 13h | DEMO1 | 📋 | Song demos: real music that shows everything | 🤖👂 | full | opus |
| **M3** | | | **Plays with others** | | | |
| 14 | N1 | 📋 | MIDI CC → parameter mapping | 🤖👂 | full | sonnet |
| 15 | LIVE1 | 📋 | Companion bridge: Ableton Link & OSC | 🧑 | outline | opus |
| 16 | LIVE2 | 📋 | Latency compensation, nudge & per-track outputs | 🧑 | outline | sonnet |
| **M4** | | | **Sketchpad** | | | |
| 17 | EXP1 | ✅ | Export parity: offline render with WASM voices & FX | 🤖 | outline | opus |
| 18 | SK1 | ✅ | Stem export & full-song MIDI export | 🤖 | full | sonnet |
| 19 | SK2 | ✅ | Session snapshots & eval history | 🤖 | full | sonnet |
| 19a | SMP1 | 📋 | Own samples & audio input: local folders, `(rec …)` | 🤖👂 | full | opus |
| 20 | SK3 | 📋 | MIDI capture 1: click, fixed grid, velocity → code | 🤖👂 | outline | sonnet |
| 21 | SK4 | 📋 | MIDI capture 2: always-on capture | 🤖👂 | outline | sonnet |
| 22 | SK5 | 📋 | MIDI capture 3: grid & feel detection | 🤖👂 | outline | opus |

**Models.** Expanding an outline into a full spec is always done with **Opus**: it makes
the design decisions and writes reference test cases. The *Build model* column is the
model that implements the phase from its full spec: **sonnet** where the spec leaves no
judgment calls, **opus** where the design keeps needing decisions during the build
(foundation code, the audio engine, cross-cutting state). If Sonnet can't get the tests
green, the phase is escalated to Opus. Haiku isn't used for phases.

**Outline** specs settle goal, scope, open questions and acceptance criteria. Expand an
outline into a full spec (exact code paths, step-by-step implementation, files to change)
before implementing it. Dependencies are listed at the top of each spec.

**Quality track** (added 2026-11-20): a code review of all layers found ~100 issues,
bundled into seven phases. QA1–QA4 are 🤖 and sit above M1 so the pipeline takes them
next: a query error stalling all playback, NaN voices and allocation in the audio render
callback, tempo changes breaking timing, and builtin lists drifting apart are the issues
most likely to hurt a live set. QA5 (security, needs deployed previews and the live
database), QA6 (needs ears and MIDI hardware) and QA7 (changes the pipeline's own CI gate)
stay with a human.

**Release track** (added 2026-11-27): V1 packages the delivered work as version 1. It
runs after MST1 and the QA5 security parts, needs the owner throughout and adds no
language features.

**Tooling block** (reordered 2026-12-03): QA7 and TEST2 joined TEST4 ahead of the
milestone work. With harnesses for the live path, MIDI and the network, each remaining
🤖👂 phase verifies more of itself before its human check, and the auto-merged `dev`
branch is tested after every merge, not only in PR checks.

**Side track** (not on the critical path, can run any time): DOC1, UI1, R3,
PLUG1, O2, PL1 (🧑, development tooling; the auto-phase pipeline never picks it).

**Deferred** (⏸, outside the four milestones; revisit after M2): AI4b, AI5,
SYN3, SYN4, SYN5, SYN7, FX2, P2, O3, O4.

**Sound palette** (added 2026-11-13): four large phases instead of many small ones. The
dividing line is the one that deferred SYN3–SYN5: *does a song need it?* **SYN6** (clean
oscillators, a synth drum kit, the standard synth instruments) and **FX1** (EQ, limiter,
controllable reverb and delay, modulation and stereo effects) are the sound side track
of M1, like KIT1; they don't block M2–M4. **SYN7** (more acoustic instruments, mallets,
organ, choir, sound-effect generators) and **FX2** (filter models, tape and vinyl
colour, pitch and time effects, vocoder) are deferred with SYN3–SYN5: samples cover
those roles, and each one costs a human listen. All four are 🤖👂: the pipeline can
build them, but each PR waits for a human listen before it merges. SYN6 parts A, B and D and all of FX1 have no dependencies; SYN6
part C (synth instruments) needs TL7a and TL7c.

---

## Phase 1 — First Sound ✅ *delivered*

Browser REPL with ClojureScript pattern engine and Web Audio synthesis.

**Delivered:**
- Monorepo: `packages/core`, `packages/lisp`, `app/`
- REPuLse-Lisp: reader + evaluator with typo hints
- Pattern algebra: `seq`, `stack`, `pure`, `fast`, `slow`, `rev`, `every`, `fmap`
- Web Audio lookahead scheduler (Chris Wilson clock)
- Synthesized voices: kick, snare, hi-hat via oscillators/noise
- CodeMirror 6 editor, Ctrl+Enter evaluation
- ▶ play / ■ stop button
- Strudel CDN sample library (Dirt-Samples + Tidal Drum Machines)
- `(sound :bank n)` for indexed sample access, `(bpm N)` for tempo, `:_` rest
- Core unit tests (6 tests, 18 assertions)
- Safari compatibility: `webkitAudioContext` fallback, unconditional `.resume()`, improved first-play timing

---

## Phase 2 — Rust/WASM Synthesis ✅ *delivered*

Replace JS oscillator synthesis with a Rust/WASM module for better sound quality.
Sample loading from the Strudel CDN is unchanged.

**What changes:**
- `packages/audio/` — Rust crate compiles to WASM via `wasm-pack`
- `AudioEngine.trigger(value, time)` — WASM API called from ClojureScript
- Fallback chain: sample bank → WASM synth → JS synth
- Console shows `[REPuLse] audio backend: wasm` when active

**Synthesis improvements over Phase 1:**
- Kick: sine sweep 150 → 40 Hz, LCG noise-free envelope
- Snare: bandpass noise body + 180 Hz sine crack, tuned separately
- Hi-hat: closed (45 ms) and open (350 ms) as distinct voices
- All noise: LCG pre-generated 2s buffer in Rust (deterministic, no Math.random)

### Build requirements

```bash
# Install Rust (if not already)
curl --proto '=https' --tlsv1.2 -sSf https://sh.rustup.rs | sh
source ~/.cargo/env
rustup target add wasm32-unknown-unknown

# Install wasm-pack
cargo install wasm-pack

# Build WASM and start dev server
npm run build:wasm
npx shadow-cljs watch app
```

Or in one step: `npm run dev:full`

**Definition of done:**
- [x] `npm run build:wasm` completes without errors
- [x] Browser console shows `[REPuLse] audio backend: wasm`
- [x] `:bd :sd :hh :oh` sound noticeably better than Phase 1
- [x] `(stop)` stops sound immediately
- [x] Fallback verified (JS synthesis when WASM unavailable — confirmed Firefox, Chrome, Safari)

See full spec: [PROMPTS/phase-2-rust-wasm.md](PROMPTS/phase-2-rust-wasm.md)

---

## Phase 3 — AudioWorklet ✅ *delivered*

Move the WASM module into an `AudioWorkletProcessor` so synthesis runs on the
dedicated audio thread — eliminating main-thread jank and GC pauses.

**What changed:**
- `packages/audio/` — Rust crate rewritten for PCM synthesis; `web-sys` removed entirely
- `AudioEngine` now accepts `sample_rate: f32` (not an `AudioContext`), generates raw `Float32Array` samples
- `app/public/worklet.js` — `AudioWorkletProcessor` that loads WASM via dynamic `import()` on the audio thread
- `MessagePort` channel: main thread → Worklet for `trigger`, `stop`, and `init` messages
- `app/src/repulse/audio.cljs` — `init-worklet!` replaces `init-wasm!`; `wasm-engine` atom replaced by `worklet-node` + `worklet-ready?`
- `app/public/index.html` — removed `<script type="module">` WASM bootstrap block
- Two-tier fallback: Worklet+WASM → JS synthesis (main-thread WASM tier removed)
- Console shows `[REPuLse] audio backend: audioworklet+wasm` when active

**Synthesis improvements over Phase 2:**
- All DSP runs on the dedicated audio render thread — zero main-thread audio work
- `process_block(n_samples, current_time)` called directly from `AudioWorkletProcessor.process()`
- Pending events are time-stamped and activated sample-accurately within each block
- Voice lifecycle managed in Rust; `voices.retain(|v| !v.is_silent())` keeps the voice list lean

**Definition of done:**
- [x] `npm run build:wasm` completes without errors (no `web-sys` dependency)
- [x] `app/public/worklet.js` registered as `repulse-processor`
- [x] Browser console shows `[REPuLse] audio backend: audioworklet+wasm`
- [x] `:bd :sd :hh :oh` play via PCM synthesis on the audio thread
- [x] `(stop)` clears all voices and pending events in the Worklet
- [x] JS synthesis fallback active when AudioWorklet is unavailable

See full spec: [PROMPTS/phase-3-audioworklet.md](PROMPTS/phase-3-audioworklet.md)

---

## Phase 5 — Active Code Highlighting ✅ *delivered*

As a pattern plays, the editor highlights the exact tokens in the source code that are
generating the current sound — like Strudel.cc.

**How it works:**
- Reader extended to attach `{:from N :to N}` source ranges to every parsed form
- Evaluator propagates source ranges from literals into pattern events as `:source`
- Scheduler fires a `setTimeout` for each event, timed to the event's audio time
- CodeMirror applies a 120 ms CSS flash (`active-event` class) on the source range

**Example:** for `(seq :bd :sd :hh :sd)`, `:bd` flashes on beat 1, `:sd` on beats 2 and 4,
`:hh` on beat 3. Works with `stack`, `fast`, `every`, `def`, and numeric frequencies.

See full spec: [PROMPTS/phase-5-active-highlighting.md](PROMPTS/phase-5-active-highlighting.md)

---

## Phase 6a — Plugin System + Visual Plugins ✅ *delivered*

A lightweight plugin API and the first plugin type: visual plugins that receive the audio
stream and draw to a canvas — like Strudel's oscilloscope and spectrum views.

**Key additions:**
- Plugin registry (`plugins.cljs`) — register, list, unregister plugins by name
- Host API object passed to every plugin on `init` (audioCtx, analyser, registerLisp)
- Permanent `AnalyserNode` tap on the master bus (no audible change)
- Plugin panel DOM (collapsible, below the editor)
- Built-in **oscilloscope** plugin (`app/public/plugins/oscilloscope.js`)
- `(load-plugin url)` Lisp built-in — dynamically imports a third-party plugin

See full spec: [PROMPTS/phase-6a-plugins-visual.md](PROMPTS/phase-6a-plugins-visual.md)

---

## Phase 6b — Effect Plugins ✅ *delivered*

The second plugin type: Web Audio nodes inserted into the master signal chain, addressable
from the Lisp REPL via `(fx :name ...)`.

**Key additions:**
- Effect plugin interface — `createNodes`, `setParam`, `bypass`, `destroy`
- Graph manager (`fx.cljs`) — inserts/rewires effect nodes cleanly, with dry/wet bypass
- Five built-in effects: **reverb**, **delay**, **filter**, **compressor**, **dattorro-reverb**
- `(fx :reverb 0.4)` / `(fx :delay :wet 0.4 :time 0.25)` / `(fx :off :reverb)` Lisp built-ins
- Compressor reimplemented in ClojureScript (`app/src/repulse/plugins/compressor.cljs`)
- Dattorro plate reverb runs in its own `AudioWorkletProcessor` (high-quality, audio-thread)

See full spec: [PROMPTS/phase-6b-plugins-effects.md](PROMPTS/phase-6b-plugins-effects.md)

---

## Phase 8 — Song Arrangement Language ✅ *delivered*

A three-layer abstraction for composing full songs: motifs → sections → arrangement.
Keeps live coding readable as pieces grow beyond a handful of patterns.

**The three layers:**
```lisp
; Layer 1: motifs
(def kick  (seq :bd :_ :bd :_))
(def snare (seq :_ :sd :_ :sd))

; Layer 2: sections
(def verse  (stack kick snare))
(def chorus (stack kick snare (fast 2 (seq :hh :oh))))

; Layer 3: arrangement
(arrange [[intro 4] [verse 8] [chorus 8] [verse 8] [chorus 8]])
```

**Key additions:**
- `arrange* ` in `core.cljs` — time-shifting combinator; sections play in order, arrangement loops
- `(arrange [[pattern cycles] ...])` Lisp built-in — full arrangement with per-section cycle counts
- `(play-scenes [pat pat pat ...])` — each section plays for 1 cycle (Ableton scene-chain style)
- Map literals `{:key val}` in the reader + `get`, `assoc`, `merge` built-ins
- Parametric section factories: `(def make-verse (fn [opts] (if (get opts :dense false) ...)))`

See full spec: [PROMPTS/phase-8-song-arrangement.md](PROMPTS/phase-8-song-arrangement.md)

---

## Phase 10 — Syntax Highlighting ✅ *delivered*

A CodeMirror 6 language extension for REPuLse-Lisp — bracket matching and colour-coded
syntax using a hand-written Lezer grammar.

**Key additions:**
- Lezer grammar (`repulse-lisp.grammar`) — compiled once, parser committed to repo
- Highlight spec mapping Lezer node types to `@lezer/highlight` tags that integrate
  with the existing oneDark theme
- Keywords (`:bd`, `:sd`, …) in orange; built-ins (`seq`, `stack`, …) in purple;
  numbers gold; strings green; comments grey
- `(bracketMatching)` — clicking a delimiter highlights its pair
- `gen:grammar` npm script to regenerate the parser after grammar edits

See full spec: [PROMPTS/phase-10-syntax-highlighting.md](PROMPTS/phase-10-syntax-highlighting.md)

---

## Phase 9 — External Sample Repository Import ✅ *delivered*

Load sample banks at runtime from any public GitHub repository or a manifest file,
directly from the REPL. Two manifest formats are supported.

**Key additions:**
- `(samples! "https://…/samples.edn")` — REPuLse Lisp manifest (native format, parsed by the existing reader)
- `(samples! "https://…/samples.json")` — Strudel-compatible JSON manifest (ecosystem compat)
- `(samples! "github:owner/repo")` — auto-discovers audio files via the GitHub public tree API, groups by folder name, registers as banks
- `(samples! "github:owner/repo/branch")` — target a specific branch
- `(sample-banks)` — list all currently registered bank names
- After loading, new banks usable immediately: `(seq :my-kick :my-snare)`

**REPuLse Lisp manifest format (`.edn`):**
```clojure
{:_base "https://raw.githubusercontent.com/user/repo/main/samples/"
 :kick  ["kick1.wav" "kick2.wav"]
 :snare ["snare1.wav" "snare2.wav"]}
```
Parsed by the existing `repulse.lisp.reader` — no new dependencies. Keywords become bank names.

**How GitHub discovery works:**
Queries `api.github.com/repos/{owner}/{repo}/git/trees/{branch}?recursive=1`,
filters for audio extensions (`.wav`, `.mp3`, `.ogg`, `.flac`, `.aiff`),
groups files by immediate parent folder name, and fetches samples from
`raw.githubusercontent.com`. Both endpoints support CORS from the browser.

See full spec: [PROMPTS/phase-9-external-sample-repos.md](PROMPTS/phase-9-external-sample-repos.md)

---

## Phase C — Code Completion ✅ *delivered*

Autocompletion for the editor: all built-in names with docstrings, plus live tracking
of user-defined `def` bindings as the code changes.

**Key additions:**
- `completions.js` — static list of all built-ins with `detail` strings shown in the popup
- `defs-completion.js` — CM6 `CompletionSource` that walks the Lezer syntax tree to find `(def name …)` bindings and adds them dynamically
- `@codemirror/autocomplete` wired into `lispLanguage` in `index.js` — no `app.cljs` changes

See full spec: [PROMPTS/phase-c-code-completion.md](PROMPTS/phase-c-code-completion.md)

---

## Phase A — More Effects ✅ *delivered*

Additional effect plugins: chorus, phaser, tremolo, overdrive, and bitcrusher — all
following the same dry/wet plugin interface, addressable via `(fx :name ...)`.

**Key additions:**
- **Chorus** — two LFO-modulated delay lines, 1% rate offset for stereo detuning
- **Phaser** — 4 all-pass stages + LFO sweep + feedback delay node
- **Tremolo** — amplitude LFO with DC bias so gain never inverts the signal
- **Overdrive** — WaveShaperNode soft-clip with pre-gain boost and tone lowpass
- **Bitcrusher** — AudioWorklet processor with per-sample bit and rate reduction

See full spec: [PROMPTS/phase-a-more-effects.md](PROMPTS/phase-a-more-effects.md)

---

## Phase D — Editor Persistence ✅ *delivered*

Editor content survives page reloads via `localStorage`.

**Key additions:**
- `save-listener` CodeMirror extension — writes to `localStorage` on every document change
- `load-editor-content` — restores on startup, falls back to the default pattern
- `try/catch` around both operations for private-mode Safari compatibility

See full spec: [PROMPTS/phase-d-editor-persistence.md](PROMPTS/phase-d-editor-persistence.md)

---

## Phase D2 — Full Session Persistence ✅ *delivered*

Persist **all session state** to localStorage so a page reload restores exactly what
the user had — effects, bank prefix, sample sources, mute/solo state, MIDI mappings,
and BPM. Adds `(reset!)` to wipe everything back to defaults.

**Key additions:**
- Persist FX chain (names, params, bypass state), bank prefix, mute/solo sets, BPM
- Persist loaded external sample sources (`samples!` calls)
- `(reset!)` — stops playback, clears all localStorage, reloads default demo
- New localStorage keys with versioned schema; forward-compat handling for unknown keys

**Delivered:**
- New `app/src/repulse/session.cljs` module — `build-session-snapshot`, `save-session!`, `schedule-save!` (debounced 300ms), `load-session`, `migrate-legacy!`, `wipe!`
- Single `"repulse-session"` v2 JSON blob replaces separate `"repulse-editor"` / `"repulse-bpm"` keys
- Automatic migration: existing Phase D users silently upgraded on first load, legacy keys deleted
- Watchers on `audio/scheduler-state`, `fx/chain`, `samples/active-bank-prefix`, `samples/loaded-sources` trigger debounced saves
- Session restore at boot: BPM, bank prefix, editor text, FX chain params+bypass, muted tracks, external sample sources
- First-visit flow: random demo template loaded (from `:techno` / `:ambient` / `:house` / `:dnb` / `:minimal`), welcome message shown, not auto-played
- `(reset!)` built-in: stops playback, wipes all localStorage keys, reloads page to first-visit state
- `(share!)` upgraded to `#v2:` encoding with full session state; `#v1:` URLs remain backward-compatible
- `reset!` added to grammar (`npm run gen:grammar` run), completions, and hover docs

See full spec: [PROMPTS/phase-d2-session-persistence.md](PROMPTS/phase-d2-session-persistence.md)

---

## Phase E — Session Context Panel ✅ *delivered*

A live sidebar to the right of the editor showing the current session state at a glance.

**Key additions:**
- **Status bar** — BPM (updates live when `(bpm N)` is called) + playing/stopped indicator
- **Bindings** — user `def`s with inferred type (`pattern`, `fn`, `number`, …); built-ins filtered out
- **Effects** — active effect chain with first key param value, or `off` indicator when bypassed
- `add-watch` on `env-atom`, `fx/chain`, and `scheduler-state` for zero-polling reactivity
- `:bypassed?` field added to `fx/chain` entries so bypass state is observable

See full spec: [PROMPTS/phase-e-context-panel.md](PROMPTS/phase-e-context-panel.md)

---

## Phase E2 — Live Session Dashboard ✅ *delivered*

Upgraded the context panel from a basic status display into a full live mirror of the session.

**Key additions:**
- **Tracks section** — every active track with state icon (`▶`/`■`/`★`), name, and inline params extracted from cycle 0 of its pattern (`amp`, `pan`, `decay`, `attack`, `release`, `synth`, `bank`, `rate`, `begin`, `end`); muted/solo states indicated; hidden when no tracks active
- **Conditional FX section** — only shown when at least one effect has been explicitly activated via `(fx :name value)`; `:active?` flag added to `fx/chain` entries, set to `true` by `set-param!`; bypassed active effects still shown with `off` indicator
- **MIDI section** — UI slot ready; appears automatically when `midi/cc-mappings` is non-empty (Phase N1)
- **Sources section** — tracks `(samples! "github:…")` loads via new `loaded-sources` atom in `samples.cljs`; `(freesound! …)` appends Freesound entries; hidden when none loaded
- **Bindings section** — hidden when empty (no more `—` placeholder)
- **Status bar** — adds `[wasm]`/`[js]` audio backend tag
- **rAF throttling** — `schedule-render!` debounces via `requestAnimationFrame`; all watchers call this instead of rendering directly
- **New watchers** — `samples/loaded-sources` and `midi/cc-mappings` now trigger panel updates

See full spec: [PROMPTS/phase-e2-live-session-dashboard.md](PROMPTS/phase-e2-live-session-dashboard.md)

---

## Phase E2b — Parameter Sliders ✅ *delivered*

Make numeric params in the session dashboard **interactive sliders** that update
the editor code live and change the audio immediately, without re-evaluation.

**Key additions:**
- Per-param `<input type="range">` sliders with param-appropriate min/max/step
- Exponential scaling for time params (attack, decay, release)
- Slider drag → writes to `param-overrides` atom (instant audio) + rewrites number
  literal in editor via Lezer parse tree traversal
- Undo-friendly: micro-movements not in undo history; final value on release is
- Alt+Enter clears overrides — code is now source of truth
- Depends on Phase E2 (per-track param display) and Phase N1 (`param-overrides` atom)

See full spec: [PROMPTS/phase-e2b-param-sliders.md](PROMPTS/phase-e2b-param-sliders.md)

---


## Phase F — Drum Machine Bank Prefix ✅ *delivered*

A `(bank :MachineName)` built-in that sets a global drum machine prefix for the session.
After `(bank :AkaiLinn)`, a bare `:bd` resolves to the `AkaiLinn_bd` sample bank
automatically — no need to spell out the full name every time.

```lisp
(do
  (bank :AkaiLinn)
  (seq :bd :sd :_ :sd))
```

**Key additions:**
- `active-bank-prefix` atom in `samples.cljs` — nil or a prefix string like `"AkaiLinn"`
- `set-bank-prefix!` — sets or clears the prefix; logs to console
- `resolve-keyword` — tries `<prefix>_<kw>` first; falls through silently if bank absent
- `play-event` in `audio.cljs` updated to call `resolve-keyword` before sample lookup
- `(bank :Name)` / `(bank nil)` Lisp built-in registered in `ensure-env!`
- Context panel status bar shows the active bank name (in purple); hidden when cleared
- `add-watch` on `active-bank-prefix` so the panel updates reactively

See full spec: [PROMPTS/phase-f-bank-prefix.md](PROMPTS/phase-f-bank-prefix.md)

---

## Phase G — Music Theory ✅ *delivered*

A music theory layer: note keywords, scales, chords, and semitone transposition —
making melodic patterns as natural to write as rhythmic ones.

**Key additions:**
- `packages/core/src/repulse/theory.cljs` — new namespace with note parsing, scale/chord/transpose
- Note keywords `:c4`, `:eb3`, `:fs5` etc. resolve directly to Hz in the audio dispatcher
- `(scale kw root pat)` — maps degree integers to Hz using named scales (major, minor, dorian, etc.)
- `(chord kw root)` — stacks chord tones as a simultaneous pattern of Hz values
- `(transpose n pat)` — shifts all Hz values by n semitones; drum keywords pass through unchanged
- 10 supported scales, 13 chord types; equal-temperament with A4 = 440 Hz
- Unit tests in `packages/core/test/repulse/theory_test.cljs`
- Syntax highlighting and code completion for all three functions

See full spec: [PROMPTS/phase-g-music-theory.md](PROMPTS/phase-g-music-theory.md)

---

## Phase H — Per-Event Parameters ✅ *delivered*

Amplitude, envelope shape, and stereo position attached directly to pattern events as
first-class parameters that compose freely with all combinators.

**Key additions:**
- `combine` in `packages/core/src/repulse/core.cljs` — applicative liftA2 over patterns
- `packages/core/src/repulse/params.cljs` — `amp`, `attack`, `decay`, `release`, `pan`
- Each parameter function is curried: `(amp 0.8 pat)` applies directly; `(amp 0.8)` returns a transformer
- `->>` thread-last special form in the evaluator — chains transformers, pattern as last arg
- `comp` built-in — compose transformers right-to-left for reusable voice presets
- Map-value routing in `play-event` — `{:note :c4 :amp 0.8}` dispatched to WASM with full params
- WASM `trigger_v2` API extended with amp, attack, decay, pan
- `StereoPannerNode` in the JS synthesis fallback for pan support
- Unit tests in `packages/core/test/repulse/params_test.cljs`

See full spec: [PROMPTS/phase-h-per-event-params.md](PROMPTS/phase-h-per-event-params.md)

---

## Phase 4 — Live Performance Features ✅ *delivered*

Multiple named pattern tracks, a bash-style command bar for imperative commands,
tap BPM, MIDI clock sync, a visual track timeline, and session URL sharing.

**Key additions:**
- `scheduler-state` extended: `:tracks {kw → Pattern}` + `:muted #{kw}` replaces single `:pattern`
- `(play :name pattern)` — starts or replaces a named track; `ensure-running!` starts the interval only once
- `(mute! :name)`, `(unmute! :name)`, `(solo! :name)` — track mute controls; `!` marks side effects (Clojure convention)
- `(clear! :name)` / `(clear!)` — remove one or all tracks; `(tracks)` — list active track names
- `(upd)` — hot-swap: re-evaluates the editor buffer and updates running tracks without stopping; for raw patterns replaces the anonymous `:_` track; for `(play ...)` calls updates named tracks in-place
- **Command bar** — separate single-line CodeMirror editor below the main buffer for imperative one-shot commands; Enter evaluates + clears, Escape clears, Cmd+A selects all; not saved to localStorage; includes syntax highlighting + completions
- **Tap BPM** — rolling window of last 8 taps within 4 seconds; `(tap!)` Lisp built-in or tap button
- **MIDI clock sync** — `(midi-sync! true/false)` enables Web MIDI API 24ppqn clock handler
- **Session URLs** — `#v1:<base64-JSON>` URL hash encoding `{v, bpm, editor}`; share button copies URL
- **Track timeline** — SVG per-track rows with proportional event bars and RAF playhead sweep
- BPM auto-saved to `localStorage`; restored on reload

See full spec: [PROMPTS/phase-4-live-features.md](PROMPTS/phase-4-live-features.md)

---

## Phase I — Pattern Combinators ✅ *delivered*

Eight new pure pattern functions that complete REPuLse's expressive vocabulary.
Highest-value additions: cheap to implement (pure CLJS, no DOM/audio), immediate
impact on what you can write in one line.

**Key additions:**
- `(euclidean k n pat)` — Björklund algorithm; `(euclidean 5 8 :bd)` distributes 5 hits across 8 steps
- `(cat pat-a pat-b ...)` — multi-pattern concatenation; each plays for one full cycle in sequence
- `(late n pat)` / `(early n pat)` — rational-arithmetic time shift within a cycle
- `(sometimes f pat)` / `(often f pat)` / `(rarely f pat)` — cycle-hashed stochastic transforms; deterministic per cycle
- `(degrade pat)` / `(degrade-by p pat)` — per-event stochastic dropout
- `(choose [v1 v2 ...])` / `(wchoose [[v1 w1] ...])` — cycle-deterministic random selection
- `(jux f pat)` — juxtapose: apply `f` to the right channel while left plays unchanged; needs `pan`
- `(off n f pat)` — offset copy: `(stack pat (late n (f pat)))`
- All functions in `packages/core/src/repulse/core.cljs`; `jux` in `params.cljs`

See full spec: [PROMPTS/phase-i-pattern-combinators.md](PROMPTS/phase-i-pattern-combinators.md)

---

## Phase J — Onboarding & Discoverability ✅ *delivered*

Lower the activation energy for new users — the "first 60 seconds" experience.
No new language features; pure UX and documentation.

**Key additions:**
- **Demo patterns** — curated starter examples selectable from a dropdown or `(demo :name)` Lisp call
- **Hover docs** — CodeMirror hover extension shows docstring + example for any built-in under the cursor
- **Signature hints** — parameter hints appear as you type after an opening paren
- **Error messages** — contextual hints in the output footer for the 10 most common mistakes
- **Interactive tutorial** — `(tutorial)` loads a step-by-step guided session into the editor

See full spec: [PROMPTS/phase-j-onboarding.md](PROMPTS/phase-j-onboarding.md)

**Backlog:**
- [ ] Expand tutorials beyond the current 8 chapters to cover **all** built-in functions and effects — euclidean, cat, late/early, sometimes/often/rarely, degrade, choose/wchoose, jux/off, arrange/play-scenes, fx (reverb, delay, filter, compressor, chorus, phaser, tremolo, overdrive, bitcrusher, dattorro), samples!/bank/sound, and MIDI sync
- [ ] Add more demo templates covering additional genres and showcasing uncovered features

---

## Phase K — Mini-Notation & Sharing ✅ *delivered*

Tidal/Strudel-compatible mini-notation as opt-in Lisp sugar, plus Gist import and WAV export.

**Key additions:**
- `(~ "bd sd [hh hh] bd")` — mini-notation parser in `packages/lisp/src/repulse/lisp/mini.cljs`
- Supported syntax: sequences `bd sd`, sub-groups `[bd sd]`, alternation `<bd sd>`, repetition `hh*4`, rest `~`/`_`, sample index `bd:2`, weight/elongation `bd@3`, probability `bd?`
- `(alt pat-a pat-b ...)` — cycle-based alternation as a first-class Lisp function
- `(load-gist url)` — fetch a GitHub Gist and load into the editor
- `(export n)` — render n cycles of the current pattern to a downloadable WAV file via `OfflineAudioContext`
- `mini.cljs` has no audio or DOM dependency — pure pattern algebra

**Delivered:**
- `packages/lisp/src/repulse/lisp/mini.cljs` — tokeniser → recursive-descent parser → compiler to patterns
- `seq-of-pats` and `weighted-seq*` for pattern sequences (not `core/seq*` which treats args as plain values)
- `alt*` for cycle-based alternation, `degrade` for 50% probability
- `float->rat` helper (local, denominator 100000) since `core/float->rat` doesn't exist
- `~` and `alt` registered in `eval.cljs` `make-env`
- `load-gist` and `export` registered in `app.cljs` `ensure-env!`
- Grammar: `~`, `alt`, `load-gist`, `export` added to `BuiltinName`; `~` added to `identStart`/`identChar`
- 20 new mini-notation unit tests, all passing (96 total, 0 failures)
- `packages/lisp/src/repulse/lisp/mini_test.cljs` co-located with source (matching project convention)

See full spec: [PROMPTS/phase-k-mini-notation.md](PROMPTS/phase-k-mini-notation.md)

---

## Phase L — Per-Track Audio Routing & Sample Control ✅ *delivered*

Independent effect chains per track, per-event sample playback parameters, pattern-aware
sidechain, and four new synth voices.

**Key additions:**
- Per-track `GainNode` routing: each `(play :name pat)` gets its own node before `masterGain`
- `(track-fx :name :effect param ...)` — apply/remove/adjust effects on a single track
- New param functions: `(rate 1.5 pat)`, `(begin 0.2 pat)`, `(end 0.8 pat)`, `(loop-sample true pat)`
- **Pattern-aware sidechain** (`sidechain.js` plugin) — ducks master bus on `:bd` events via pre-scheduled gain automation
- Four new WASM voice types: `saw`, `square`, `noise`, `fm` (index + ratio)
- Dependency architecture: `fx.cljs` owns `notify-fx-event!`; scheduler calls it via an `:on-fx-event` callback — keeps `audio ↛ fx` acyclic

See full spec: [PROMPTS/phase-l-per-track-audio.md](PROMPTS/phase-l-per-track-audio.md)

---

## Phase M — Lisp Superpowers ✅ *delivered*

Four language-level additions that make REPuLse-Lisp a genuine instrument, not just a
shell around pattern combinators.

**Key additions:**
- `(defsynth name [params] body)` — user-defined instruments from Web Audio node graphs; UGen vocabulary: `sin`, `saw`, `square`, `tri`, `noise`, `lpf`, `hpf`, `bpf`, `mix`, `env-perc`, `env-asr`
- `(synth :name pat)` — apply a user-defined synth to any pattern
- `(defmacro name [params] body)` — compile-time macro expansion with backtick/unquote/splice-unquote
- `(loop [bindings] body)` / `(recur ...)` — trampoline-style tail-call optimised iteration
- `(defn name [params] body)` — named function sugar (`def` + `fn`)
- Rational number literals: `1/4` → `[1 4]`; `120bpm` → `(bpm 120)`
- Collection helpers: `conj`, `count`, `nth`, `first`, `rest`, `concat`, `map`, `range`, `apply`

See full spec: [PROMPTS/phase-m-lisp-superpowers.md](PROMPTS/phase-m-lisp-superpowers.md)

---

## Phase N — MIDI & External I/O ✅ *delivered*

Connect REPuLse to the outside world: hardware controllers, DAWs, sample libraries.

**Key additions:**
- `(midi-map :cc N :target)` — map MIDI CC messages from any controller to `:filter`, `:amp`, or `:bpm`
- `(midi-out ch pat)` — route pattern events as MIDI Note On/Off on a channel (1–16)
- `(midi-clock-out! true/false)` — broadcast 24ppqn MIDI clock + Start/Stop at current BPM
- `(midi-export :track N)` — export N cycles as a `.mid` file (pure binary, no external library)
- `(freesound-key! "key")` + `(freesound! "query")` — search freesound.org and load samples directly
- Chrome/Edge only (Web MIDI API); other browsers return a clear error
- Extends `app/src/repulse/midi.cljs` (new namespace)

See full spec: [PROMPTS/phase-n-midi-io.md](PROMPTS/phase-n-midi-io.md)

---

## Phase N1 — MIDI CC → Parameter Mapping 📋 *planned*

> **Milestone 3** · **Automation:** 🤖👂 auto + human check — CC handling is testable with synthetic MIDI messages; a real controller check is needed for acceptance.

Bind any MIDI controller knob or fader to any numeric parameter in REPuLse for
hands-on live performance control.

**Key additions:**
- `(midi-map cc target)` — bind CC number to `:filter`, `:amp`, `:bpm`, `:reverb`, or
  any per-event param (optionally scoped to a track with `:track :name`)
- `(midi-unmap cc)` / `(midi-maps)` — remove or inspect mappings
- `(midi-learn target)` — learn mode: move a knob, it maps to the target automatically
- `param-overrides` atom applies CC values at event dispatch without re-evaluation
- Mappings persisted in localStorage (via Phase D2); shown in E2 dashboard MIDI section
- Global targets: `:bpm` (scaled 60–240), `:amp`, FX param names
- Track-scoped targets: any per-event param on a named track

See full spec: [PROMPTS/phase-n1-midi-cc-mapping.md](PROMPTS/phase-n1-midi-cc-mapping.md)

---

## Phase O1 — Embeddable Component ✅ *delivered*

Drop a live REPuLse editor into any static website with one `<script>` tag.

**Key additions:**
- **`<repulse-editor>` custom element** — Shadow DOM isolation; attributes: `code`, `snippet`, `autoplay`, `bpm`, `height`, `theme`
- **`snippet="id"` attribute** — pre-seeds editor from S1's `library.json` by snippet ID
- **Separate `embed.js` bundle** — shadow-cljs `:embed` build target outputting `app/public/embed.js`
- **`embed-test.html`** — minimal host page exercising all three attribute modes (inline code, snippet, no-autoplay)

**Delivered:**
- `app/src/repulse/embed.cljs` — custom element entry point; defines `<repulse-editor>` via `js*` ES6 class expression extending `HTMLElement`
- `app/src/repulse/embed_css.cljs` — Shadow DOM CSS string (editor styles, rainbow delimiters, active-event highlight, lint squiggle, hover tooltip)
- `app/public/embed-test.html` — three-instance test page demonstrating inline code + autoplay, snippet library, and no-autoplay modes
- `shadow-cljs.edn` `:embed` build target — produces `app/public/embed.js` (dev build ~647 KB gzipped; release build significantly smaller)
- All 134 core/lisp tests continue to pass

See full spec: [PROMPTS/PHASE-O1.md](PROMPTS/PHASE-O1.md)

---

## Phase O — Platform & Deployment 🧭 *split*

Umbrella phase split into focused implementation phases. O1 is already delivered;
the remaining platform work is tracked as O2/O3/O4.

**Split phases:**
- O1 — embeddable component, delivered
- O2 — PWA/offline app shell and offline sample caching
- O3 — collaborative editor sessions
- O4 — mobile responsive/touch layout

See full spec: [PROMPTS/phase-o-platform.md](PROMPTS/phase-o-platform.md)

---

## Phase O2 — PWA & Offline Mode 📋 *planned*

Installable/offline REPuLse app shell.

**Key additions:**
- Web app manifest and installable app metadata
- Service worker with versioned app-shell caching for HTML, JS, CSS, WASM, worklet,
  built-in plugins, fonts, and icons
- Cache-on-use sample strategy and explicit offline bank download command
- Clear cache/update behaviour so stale WASM/worklet assets do not linger

See full spec: [PROMPTS/PHASE-O2-PWA-OFFLINE.md](PROMPTS/PHASE-O2-PWA-OFFLINE.md)

---

## Phase O3 — Collaborative Sessions ⏸ *deferred*

> **Deferred (2026-10-26):** outside the four-milestone plan (see *Direction & milestones* at the top); revisit after M2.

Shared live-coding editor sessions.

**Key additions:**
- CRDT-backed shared editor buffer
- Session start/join UI and Lisp commands
- Presence/connection state in the UI
- Explicit handling for audio ownership: code syncs, local audio remains local

See full spec: [PROMPTS/PHASE-O3-COLLAB.md](PROMPTS/PHASE-O3-COLLAB.md)

---

## Phase O4 — Mobile Layout ⏸ *deferred*

> **Deferred (2026-10-26):** outside the four-milestone plan (see *Direction & milestones* at the top); revisit after M2.

Touch-friendly responsive layout for phones and tablets.

**Key additions:**
- Responsive app shell and panels for narrow viewports
- Touch target sizing and keyboard-safe editor/command-bar behaviour
- Mobile transport controls and context/timeline adjustments
- Manual browser smoke test checklist for iOS Safari and Android Chrome

See full spec: [PROMPTS/PHASE-O4-MOBILE.md](PROMPTS/PHASE-O4-MOBILE.md)

---

## Phase B — Richer Visuals ✅ *delivered*

Two new visual plugin types: a high-quality spectrum analyser and a p5.js canvas
plugin adapter for generative graphics driven by audio data.

**Delivered:**
- **`spectrum.js`** — GPU-accelerated frequency spectrum via audiomotion-analyzer@4.5.4;
  auto-loads at startup; 1/12-octave band display with prism gradient and peak indicators
- **`p5-base.js`** — shared p5.js loader (esm.sh, pinned to v1.11.11) and `makeP5Plugin(name, version, sketchFn)`
  factory; sketch receives `(p, analyser, audioCtx)` and sets up `p.setup` / `p.draw`
- **`p5-waveform.js`** — built-in example p5 sketch (time-domain waveform, HSB colours)
- **`(unload-plugin "name")`** — removes a plugin and its DOM element; hides the panel
  when no visual plugins remain; returns `{:error …}` for unknown names
- Plugin panel layout updated to `flex-direction: column`, `max-height: 40vh`
- Grammar and completions updated with `unload-plugin`

**Usage:**
```lisp
(load-plugin "/plugins/oscilloscope.js")  ; add oscilloscope alongside spectrum
(load-plugin "/plugins/p5-waveform.js")   ; add p5 waveform sketch
(unload-plugin "spectrum")                ; remove spectrum and its canvas
```

See full spec: [PROMPTS/phase-b-richer-visuals.md](PROMPTS/phase-b-richer-visuals.md)

---

## Phase T1 — Parameter Transitions ✅ *delivered*

Smooth parameter changes over musical time via a `tween` built-in. A single message
is sent to the WASM audio engine, which handles per-sample interpolation — no polling
from ClojureScript.

**Key additions:**
- `(tween curve start end bars)` — returns a tween descriptor stored inside event maps; curve is `:linear`, `:exp`, or `:sine`
- `CurveType` enum + `Transition` struct in `packages/audio/src/lib.rs` — zero-allocation per-sample interpolation
- `start_transition` / `clear_transitions` on `AudioEngine` — replaces any running transition for `"amp"` or `"pan"`
- `{type: "transition"}` worklet message — WASM receives the full ramp spec at note-on time
- `arm-transitions!` in `app/src/repulse/audio.cljs` — detects tween descriptors in the first cycle and dispatches transition messages; re-evaluation restarts the transition
- Rust unit tests: linear quartiles, exp midpoint, sine symmetry, clamp-at-end, zero-duration

**Delivered:**
- `tween` built-in in the Lisp evaluator: validates curve type and duration, returns a plain data map stored as a parameter value
- `Transition` struct with per-sample `tick()` interpolation and three curve shapes (linear, quadratic/exp, sine S-curve)
- `AudioEngine::start_transition` / `clear_transitions` wasm_bindgen methods; `stop_all` clears transitions
- Global amp + pan transitions applied in `process_block` after voice mix; holds end value indefinitely on completion
- `arm-transitions!` function queries the first cycle of each pattern, detects tween descriptors, and sends a single `transition` message to the worklet on (re-)evaluation
- `schedule-cycle!` replaces tween descriptors with neutral values (`1.0` for amp, `0.0` for pan) so the WASM ramp applies correctly
- Grammar, completions, and hover docs updated; `parser.js` regenerated

See full spec: [PROMPTS/PHASE-T1.md](PROMPTS/PHASE-T1.md)

---

## Phase P — Modular Routing: Busses & Control Rate ✅ *delivered*

Named audio and control-rate busses for inter-synth modulation — patch an LFO
into a filter cutoff, sidechain one synth from another, build modular-style rigs.

**Key additions:**
- `(bus :name)` / `(bus :name :control|:audio)` — creates a named bus backed by a `ConstantSourceNode` (control) or `GainNode` (audio); registry in `app/src/repulse/bus.cljs`
- `(out :bus-name signal)` / `(in :bus-name)` — write/read bus signals inside `defsynth` bodies; re-triggers replace the previous oscillator so connections don't accumulate
- `(kr rate signal)` — control-rate pass-through wrapper (informational; Web Audio is sample-rate throughout)
- `(env levels times curves?)` — general envelope descriptor with per-segment curve types: `:lin`, `:exp`, `:sin`, `:welch`, `:step`, or a numeric curvature value
- `(env-gen env-data signal)` — apply any `env` envelope to a UGen signal via `GainNode` automation; uses `setValueCurveAtTime` for non-linear shapes
- Pure envelope math (`packages/core/src/repulse/envelope.cljs`) with `lin-samples`, `sin-samples`, `welch-samples`, `exp-samples`, `custom-curve-samples`; tested in `envelope_test.cljs`
- Bus inspector section in the context panel — lists active bus names and types at a glance
- `(stop)` and `(clear!)` clean up all bus nodes and tracked synth writers

**Delivered:**
- `app/src/repulse/bus.cljs` — bus registry with per-synth writer tracking
- `app/src/repulse/synth.cljs` — `out-node`, `in-node`, `kr-node`, `env-gen-node`, `apply-env-automation!`
- `packages/core/src/repulse/envelope.cljs` — pure curve math (no Web Audio dependency)
- `packages/core/src/repulse/envelope_test.cljs` — 126 total tests passing, 0 failures
- Grammar + completions + hover docs for `bus`, `out`, `in`, `kr`, `env`, `env-gen`

See full spec: [PROMPTS/phase-p-modular-routing.md](PROMPTS/phase-p-modular-routing.md)

---

## Phase P2 — Modular Effect Routing ⏸ *deferred*

> **Deferred (2026-10-26):** outside the four-milestone plan (see *Direction & milestones* at the top); revisit after M2.

Advanced routing for the global and per-track effect chains: reorderable master
bus, parallel effect paths, and "Aux Sends" that route audio to named busses.

**Key additions:**
- `(fx-chain :name1 :name2 ...)` — reorder the master FX chain dynamically
- Parallel per-track FX via `(stack (fx :a) (fx :b))` syntax
- `(fx :send :bus-name amount)` — route track audio to a named audio bus
- Integration with the Phase P bus system for advanced "outboard" style processing

See full spec: [PROMPTS/PHASE-P2-MODULAR-FX.md](PROMPTS/PHASE-P2-MODULAR-FX.md)

---

## Phase DST1 — Soft Clipping Distortion ✅ *delivered*

Add `:distort` to the `(fx ...)` effect chain — a musical soft-clip waveshaper with
drive, tone, dry/wet, and three clipping algorithms (`:tanh`, `:sigmoid`, `:atan`).

**Key additions:**
- `(fx :distort :drive 8)` — soft clip with 1–100 drive range and gain compensation
- `:tone` — post-distortion lowpass cutoff (200–20000 Hz)
- `:mix` — dry/wet blend
- `:algo` — clipping curve: `:tanh` (default), `:sigmoid`, `:atan`

See full spec: [PROMPTS/PHASE-DST1.md](PROMPTS/PHASE-DST1.md)

---

## Phase DST2 — Asymmetric Soft Clipping ✅ *delivered*

Extends Phase DST1. Adds `:asym` parameter to `:distort` for even-harmonic "warm tube"
coloration, plus a DC blocker to remove the offset asymmetric clipping introduces.

**Key additions:**
- `:asym` (-1.0–1.0) — positive values produce harder clipping on the positive half-wave
- DC blocker (`IIRFilterNode`, ~5 Hz highpass) always in path to enable click-free live changes

**Delivered:**
- `app/public/plugins/distort.js` — `:asym` param, asymmetric `makeCurve`, DC blocker IIR filter, full `destroy()` cleanup
- `app/src/repulse/lisp-lang/hover.js` — hover docs for `:asym`
- `app/src/repulse/lisp-lang/completions.js` — `:asym` completion entry
- `app/src/repulse/lisp-lang/insert-categories.js` — `:asym` in insert categories
- `app/src/repulse/ui/context_panel.cljs` — `:asym` slider in session panel
- `docs/USAGE.md` — `:asym` documented in distortion effect table

See full spec: [PROMPTS/PHASE-DST2.md](PROMPTS/PHASE-DST2.md)

---

## Phase DST3 — Multi-Stage Amp Simulation ✅ *delivered*

New `(fx :amp-sim ...)` effect — cascaded tube preamp stages with inter-stage filters,
a 3-band tone stack with presets, and power supply sag simulation.

**Delivered:**
- `app/public/plugins/amp-sim.js` — multi-stage (1–4) cascaded waveshapers with asymmetric `STAGE_ASYM 0.2`
- 3-band tone stack (EQ) with 5 presets: `:neutral`, `:bright`, `:dark`, `:mid-scoop`, `:mid-hump`
- Power supply sag simulation via `DynamicsCompressorNode` approximation
- Inter-stage HPF/LPF filtering and DC blocker
- Interactive sliders in session dashboard for gain, stages, tone, sag, and mix
- Syntax highlighting and hover docs updated

**Key additions:**
- `:gain` (1–100), `:stages` (1–4), `:tone`, `:mix`
- `:tonestack` — `:neutral`, `:bright`, `:dark`, `:mid-scoop`, `:mid-hump` presets
- `:sag` (0–1) — transient compression / "spongy" feel

See full spec: [PROMPTS/PHASE-DST3.md](PROMPTS/PHASE-DST3.md)

---

## Phase DST4 — Oversampling Wrapper ✅ *delivered*

Adds `:oversample 1/2/4` to both `:distort` and `:amp-sim` using the native
`WaveShaperNode.oversample` property — zero-cost anti-aliasing at high drive.

**Delivered:**
- `:oversample` parameter added to `distort` and `amp-sim` plugins
- Real-time switching between `"none"`, `"2x"`, and `"4x"` oversampling
- Hover documentation and USAGE.md updated with new parameter
- Interactive sliders in session dashboard context panel

See full spec: [PROMPTS/PHASE-DST4.md](PROMPTS/PHASE-DST4.md)

---

## Phase DST5 — Waveshaper Lookup Table ✅ *delivered*

New `(fx :waveshape :curve C ...)` effect for arbitrary transfer-function distortion,
plus three Lisp built-in curve generators.

**Delivered:**
- `app/public/plugins/waveshape.js` — wrapper around Web Audio `WaveShaperNode`
- `:curve` parameter supporting `Float32Array`, Lisp vectors, or JS arrays
- `chebyshev` built-in generator for harmonic distortion (orders 1–8)
- `fold` built-in generator for triangle-wave wavefolding
- `bitcrush` built-in generator for quantization staircase curves (1–16 bits)
- `:drive` (pre-gain), `:tone` (post-LPF), and `:mix` controls
- Syntax highlighting and hover docs updated

**Key additions:**
- `(fx :waveshape :curve (chebyshev 3) :drive 2)`
- `(fx :waveshape :curve (fold) :drive 8)`
- `(fx :waveshape :curve (bitcrush 4))`
- `(fx :waveshape :curve [-1.0 -0.5 0 0.5 1.0])`

See full spec: [PROMPTS/PHASE-DST5.md](PROMPTS/PHASE-DST5.md)

---

## Phase DST6 — Cabinet Simulation ✅ *delivered*

New `(fx :cab :ir :4x12)` effect — convolution-based speaker cabinet simulation using
Web Audio `ConvolverNode` with procedurally generated impulse responses.

**Delivered:**
- `app/public/plugins/cab.js` — Web Audio `ConvolverNode` cabinet simulation
- Procedural stereo impulse responses for `:1x12`, `:2x12`, and `:4x12`
- `:di` dry passthrough mode for A/B comparison
- `:mix` dry/wet blend and context-panel controls
- Syntax highlighting, completions, insertion helper, hover docs, README, and usage docs updated

**Key additions:**
- `:ir` — `:1x12`, `:2x12`, `:4x12` (synthetic cabinet IRs), `:di` (bypass)
- IRs generated via `OfflineAudioContext` filtered noise — no external files
- Pairs naturally with `(fx :amp-sim ...)` for a full amp chain

See full spec: [PROMPTS/PHASE-DST6.md](PROMPTS/PHASE-DST6.md)

---

## Phase FX1 — Mixing, Space & Modulation Effects ✅ *delivered*

> **Milestone 1** · **Automation:** 🤖👂 auto + human check

Every effect a finished song needs, in one phase: mixing tools, a controllable reverb and
delay, and the missing modulation and stereo effects. All are track-level plugins.

**Key additions:**
- Mixing: `eq` (shelves + two peaking bands), opt-in `limiter` (true output ceiling; the engine's ±1 hard clip is widened to a ±8 safety bound), `gate`; shelving, peaking and all-pass types plus `gain` on `filter`
- Space: `(fx :reverb :type :room|:hall|:plate|:spring|:gated|:reverse :decay … :size … :damp … :predelay …)` via impulse-response generators (today `reverb` has only `wet`); `(fx :delay :sync 3/16 :mode :ping-pong …)`, positional value = wet (was time), multi-tap, filters in the feedback path
- Modulation & stereo: `flanger`, `vibrato`, `auto-pan`, `ring-mod`, `width`
- All effects work per track and in offline export; acceptance by offline-render measurements plus a human listen

**Delivered (implemented 2026-11-23, listen check passed 2026-11-24):**
- Groundwork: a `params` descriptor per plugin drives the `fx` built-in (rationals,
  keywords and lists converted; unknown names and values are eval warnings such as
  `fx :reverb has no parameter :room — parameters: wet, dry, type, decay, size, damp,
  predelay`); positional + named values also at top level; `setTempo(cycleDur, origin)` for
  global, per-track and offline instances; the master chain is sorted by `fx/default-order`
  (limiter always last), and the master inspector lists it in that order.
- New effects: `eq`, `limiter` (5 ms look-ahead worklet), `gate` (worklet), `flanger`
  (worklet), `vibrato`, `auto-pan` (equal power, `:sync`), `ring-mod`, `width` (`:haas`).
  `filter` gets all 8 types, `gain` and an exact bypass. `reverb` gets 7 seeded IR types
  (`lib/reverb-ir.js`) with `decay`, `size`, `damp`, `predelay`, debounced and crossfaded.
  `delay` gets `:sync`, `:mode`, `:taps`, `:lowcut`/`:highcut`; its feedback loop now holds
  one DelayNode minus a render quantum, so repeats are sample-exact (before, each repeat came
  128 samples late).
- Changed behaviour: `(fx :delay 0.4)` sets the wet level (Q3) — track chains that wrote
  `(fx :delay 0.25 …)` for the time now write `(fx :delay :time 0.25 …)`. The engine's output
  bound is ±8 instead of ±1 (Q2); the limiter is opt-in (Q1).
- Tests: 45 Playwright tests in `e2e/fx-effects.spec.ts` (bench A1–A12, B1–B15, C1–C10, X1;
  app B16, X2–X4, limiter export), 2 Rust tests, CLJS tests for the parser, descriptor rules,
  chain order, tempo and the slider tables.
- Listen check passed (project owner, 2026-11-24): `:spring` stays (D7); the reverb trims
  stay as implemented.

See full spec: [PROMPTS/PHASE-FX1.md](PROMPTS/PHASE-FX1.md)

---

## Phase MST1 — Master Output Stage & Loudness 📋 *planned*

> **Milestone 1** · **Automation:** 🤖👂 auto + human check

REPuLse plays at −20 to −25 dB RMS, 6–11 dB quieter than streaming audio (−14 LUFS). A
fixed output stage at the end of the master chain brings typical patches to about
−14 LUFS without clipping, with metering and a listening volume.

**Key additions:**
- Output stage in `audio.cljs` after `master-tap`: make-up gain → always-on true-peak limiter (−1 dBTP, new `output-limiter-processor.js`) → recorder → analyser → `monitor-gain`; also in mixdown exports (`offline_render.cljs`), not in stems
- `app/src/repulse/loudness.cljs`: BS.1770 / EBU R128 LUFS (momentary, short-term, integrated) and true peak, tested against EBU Tech 3341 signals
- `(master :gain db …)` for mix level into the limiter; new built-in `(volume db)` for listening level only (per browser, never in exports)
- LUFS + true-peak readout in the status head and in the export message; default master compressor measured and re-tuned
- Owner decisions open: Q1 default make-up + limiter, Q2 exports vs stems, Q3 where `volume` is stored

See full spec: [PROMPTS/PHASE-MST1.md](PROMPTS/PHASE-MST1.md)

---

## Phase TL8 — Strudel Parity Remainder: Comparisons, Rounding, Reset & Steps ✅ *delivered*

> **Milestone 1** · **Automation:** 🤖 auto

Close every pattern-language row still 📋 in `docs/STRUDEL-PARITY.md`, so Tidal and
Strudel tutorials translate one to one.

**Key additions:**
- Pattern comparisons `lt gt lte gte eq ne`, `and-pat` / `or-pat`, `pow`, `keep`,
  `keep-if` (all with TL1 mode keywords, plus `:reset` / `:restart` modes); `mod round
  floor ceil log2 abs` accept numbers or patterns
- `silence`, `reset` / `restart` (binding the existing `reset-join` / `restart-join`),
  `apply-pat`, `squeeze` (alias of `inhabit`)
- Minimal `:steps` metadata for `pace` and `gap`; `/` slow in mini-notation (`"hh/2"`,
  numeric `"3/2"` stays a rational)
- `(note pat)` and a patternable per-event `(bank :tr909 pat)` next to the global
  `(bank :prefix)`

**Delivered:**
- Core: optional `:steps` metadata (set by `pure`, `silence`, `seq*`, `timecat`/mini-notation
  sequences, `polymeter`, `gap`; kept by `fast`/`slow`/`pace`), `pace`, `gap`, `keep-if`,
  `apply-pat`, `fmap-num`, `reset-on` / `restart-on`, `params/note`; unit tests for each
- Lisp: `lt gt lte gte eq ne keep and-pat or-pat` through the TL1 operator family (new `:reset`
  and `:restart` modes), dual `mod pow abs round floor ceil log2` (numbers in, number out;
  pattern in, pattern out; `round` half-up), `silence gap pace keep-if reset restart apply-pat
  squeeze note`
- Mini-notation `/n` slow (`"hh/2"`, `"[bd sd]/2"`, `"<a b>/2"`); `"3/2"` stays a rational and
  a `/` not followed by a number stays in the word, so slash chords (`"C/E"`) are unchanged
- Per-event `(bank prefix pat)` stored as `:bank-prefix` (not `:bank`, which already names the
  sample in `(sound :bd 2)` events); the drum route in `audio.cljs` prefers it over the global
  prefix; the TEST1 harness env now has `bank`; `e2e/tl8-bank.spec.ts`
- 22 new `builtin_meta.edn` entries (+ `mod`, `abs`, `bank`, `eq` updated), generated files
  regenerated; `docs/USAGE.md` and `docs/STRUDEL-PARITY.md` updated (summary recomputed: the
  📋 column holds only the three M3 rows)
- Deviations: the keyword `:eq` (effect) and the function `eq` share one `builtin_meta.edn`
  entry; `seq` keeps strings as plain values, so the mini-notation `/` is reached with `(~ …)` or a
  patternable argument; `(mod pat n)` and `(mod n pat)` both read "the pattern is the value"
  so `->>` chains work

See full spec: [PROMPTS/PHASE-TL8.md](PROMPTS/PHASE-TL8.md)

---

## Phase FX2 — Character, Filter Models & Pitch/Time Effects ⏸ *deferred*

> **Deferred (2026-11-13):** outside the four-milestone plan (see *Direction & milestones* at the top); revisit after M2.

Effects that add colour or change audio that is already playing. A song can be written
and mixed without them; most need hand-written worklets and a human listen.

**Key additions:**
- Filter models: `ladder` (24 dB/oct, self-oscillating), `comb`, `resonator`, `auto-wah`
- Colour & dynamics: `fold` (wavefolder), `exciter`, `tape`, `vinyl`, tape mode on `delay`, `rotary`, `transient`, `multiband`
- Pitch: `pitch-shift`, `octaver`, `harmonizer`, `freq-shift`, `shimmer`
- Buffer & time: `freeze`, `stutter`, `reverse`, `grain`; `vocoder` (may need P2 routing)

See full spec: [PROMPTS/PHASE-FX2.md](PROMPTS/PHASE-FX2.md)

---

## Phase SYN1 — Karplus-Strong Plucked String ✅ *delivered*

Add a Karplus-Strong delay-line voice to the WASM engine, giving REPuLse its first
melodic instrument tier: six plucked-string presets callable as `(synth :guitar)`,
`(synth :harp)`, `(synth :koto)`, `(synth :pizz)`, `(synth :lute)`, `(synth :mandolin)`.

**Key additions:**
- `packages/audio/src/lib.rs` — `Voice::KarplusStrong` with pre-allocated 2205-sample
  ring buffer, `ks_preset()` 6-tuple table (feedback/brightness/pick-pos/vibrato/excitation),
  `ks_body_filters()` per-instrument EQ chain, `tick` and `is_silent` implementations
- `Biquad::peaking_eq` and `Biquad::highshelf` added — shared with SYN3 body filters
- Trigger dispatch via `"ks:{preset}:{freq}"` value string; amp/attack/decay/pan from `p`
- `app/src/repulse/audio.cljs` — KS branch in `play-event` after FM dispatch; JS offline
  fallback uses `make-sine`
- Grammar, completions, `builtin_meta.edn`, and `docs/ai/builtins.json` updated for all
  six names

**Delivered:**
- All six presets produce distinct timbres shaped by decay time, pick position, vibrato,
  per-preset excitation amplitude, and a 2–3 biquad body resonance EQ chain
- `:pizz` uses `excitation = 0.18` — soft fingertip pluck energy vs. full pick stroke
- `:koto` and `:mandolin` include subtle vibrato via LFO-modulated read position
- Body filters model acoustic cavity + top-plate resonances throughout the sustain
  (not just at the attack transient): guitar Helmholtz air ~90 Hz, harp open soundboard
  ~110 Hz, koto thud ~220 Hz, pizz violin air ~270 Hz + wood ~520 Hz, lute gut warmth
- `Biquad::peaking_eq` / `highshelf` are the shared primitive SYN3 will reuse — MECE
  boundary documented in CLAUDE.md
- 28 Rust tests pass; app compiles clean

See full spec: [PROMPTS/PHASE-SYN1.md](PROMPTS/PHASE-SYN1.md)

---

## Phase SYN2 — FM Instrument Presets ✅ *delivered*

Extend the existing WASM FM voice with a full ADSR envelope and a hard-coded preset
table, unlocking nine named instruments — `(synth :sax)`, `(synth :trumpet)`,
`(synth :trumpet-muted)`, `(synth :epiano)`, `(synth :bell)`, and more — without any
new synthesis algorithm.

**Delivered:**
- `packages/audio/src/lib.rs` — `Voice::FM` struct replaced `gain_decay`/`attack_inc`/
  `in_attack` with full ADSR (`attack_time`, `decay_time`, `sustain`, `release_time`,
  `env_phase`, `peak_gain`); `fm_preset()` table returns tuned coefficients for nine
  instruments; `trigger_v2` dispatches `"fm:{preset}:{freq}"` (letter-first) alongside
  the legacy `"fm:{freq}:{index}:{ratio}"` (digit-first)
- `app/src/repulse/audio.cljs` — nine-preset `#{:sax :trumpet …}` branch added to
  `play-event` cond, producing `"fm:{preset}:{freq}"` worklet messages
- Zero-sustain voices (`:bell`, `:marimba`, `:epiano`) use the decay phase for ring-out;
  `:bell` rings for 1.2s, `:epiano` for 0.8s, `:marimba` for 0.35s
- Grammar, completions, `builtin_meta.edn`, and `docs/ai/builtins.json` updated for
  all nine names; legacy `(synth :fm :index … :ratio …)` unchanged
- 3 new Rust tests: `fm_presets_all_produce_output`, `fm_bell_rings_for_one_second`

See full spec: [PROMPTS/PHASE-SYN2.md](PROMPTS/PHASE-SYN2.md)

---

## Phase SYN3 — Bowed String Waveguide ⏸ *deferred*

> **Deferred (2026-10-26):** outside the four-milestone plan (see *Direction & milestones* at the top); revisit after M2.

Add a full bi-directional digital waveguide bowed-string voice to the WASM engine,
unlocking `:violin`, `:viola`, `:cello`, and `:bass-arco` as continuously sustaining
voices with `bow-pressure` and `bow-pos` per-event parameters.

**Key additions:**
- `packages/audio/src/lib.rs` — `Voice::BowedString`: two 2205-sample pre-allocated
  delay lines, piecewise-linear `bow_table()` friction function, `bow_preset()` table
  with body resonance IIR coefficients per instrument, `tick` and `is_silent`
- Trigger dispatch via `"bow:{preset}:{freq}:{amp}:{pressure}:{pos}"`
- `app/src/repulse/env/builtins/tracks.cljs` — `bow-pressure` and `bow-pos` parameter
  transformer builtins (same pattern as `amp`, `decay`, `pan`)
- Grammar, completions, `builtin_meta.edn`, `docs/ai/builtins.json` updated for four
  synth names and two new parameter names

See full spec: [PROMPTS/PHASE-SYN3.md](PROMPTS/PHASE-SYN3.md)

---

## Phase SYN4 — Electric Guitar Voices ⏸ *deferred*

> **Deferred (2026-10-26):** outside the four-milestone plan (see *Direction & milestones* at the top); revisit after M2.

Add five electric guitar presets — `:strat`, `:tele`, `:es335`, `:sg`, `:lp` — to the
SYN1 Karplus-Strong engine with per-instrument body resonance IIR filters and two new
per-event parameters (`pick-pos`, `tone`) for live tonal shaping. Depends on SYN1.

**Key additions:**
- `packages/audio/src/lib.rs` — five new entries in `ks_preset()`; body resonance
  IIR fields added to `Voice::KarplusStrong`; `pick_pos` and `tone` overrides in the
  `"ks:"` trigger string; acoustic presets from SYN1 use identity IIR (no change in
  behaviour)
- `app/src/repulse/env/builtins/tracks.cljs` — `pick-pos` and `tone` parameter
  transformer builtins
- `builtin_meta.edn` `see-also` entries cross-reference `:amp-sim`, `:cab`,
  `:overdrive`, `:distort` for the full guitar signal chain

See full spec: [PROMPTS/PHASE-SYN4.md](PROMPTS/PHASE-SYN4.md)

---

## Phase SYN5 — Lo-Fi Piano ⏸ *deferred*

> **Deferred (2026-10-26):** outside the four-milestone plan (see *Direction & milestones* at the top); revisit after M2.

Add `(synth :piano)` and `(synth :piano-felt)` using an extended Karplus-Strong model
with a bi-linear decay filter that approximates hammer-struck string character — bright
transient, warm sustain — without attempting full physical accuracy. Depends on SYN1.

**Key additions:**
- `packages/audio/src/lib.rs` — `brightness_peak`, `brightness_low`, `bright_dur`,
  `elapsed` fields added to `Voice::KarplusStrong`; bi-linear decay in `tick`; pitch-
  dependent feedback scaling; piano and piano-felt presets in `ks_preset()`
- `app/src/repulse/synth.cljs` — two dispatch entries: `:piano`, `:piano-felt`
- `builtin_meta.edn` `see-also` references to `:bitcrusher`, `:reverb` for lo-fi chain
- High-fidelity piano (inharmonicity, multi-string beating, soundboard) is intentionally
  deferred to `docs/FUTURE-FEATURES.md`

See full spec: [PROMPTS/PHASE-SYN5.md](PROMPTS/PHASE-SYN5.md)

---

## Phase SYN6 — Synth Essentials: Oscillators, Drum Kit & Synth Instruments ✅ *delivered*

> **Milestone 1** · **Automation:** 🤖👂 auto + human check

Everything a song needs from the built-in synthesizer, in one phase.

**Key additions:**
- Oscillator core: band-limited (PolyBLEP) saw, pulse and triangle in the WASM engine (the current ones alias on high notes, and a filter cannot remove that); voices `:tri` `:sine` `:pulse` `:supersaw`; `unison`, `detune`, `spread`, `sub-osc`, PWM, hard sync; `(synth :noise :color :pink|:brown|:dust|:lfsr)`
- Synth drum kit as its own bank: `(bank :synth)` selects it even when sample banks are loaded; voices `:bd :sd :hh :oh :cp :rim :lt :mt :ht :cb :cl :cr :rd :sh :tb :cg`, tunable with `tune`, `tone`, `decay`; hat choke
- Synth instruments (after TL7a and TL7c): `:acid` `:reese` `:sub-bass` `:fm-bass` `:wobble` `:lead` `:sync-lead` `:pluck` `:theremin` `:reed` `:pad` `:strings` `:sweep-pad` `:brass-pad`; `(glide secs pat)`; explicit parameters override preset values
- Housekeeping: warning for unknown `(synth :name)` voices (today they play a plain sine without a message), `:trumpet-cup` (documented, not implemented), one shared voice list

**Delivered:**
- Rust: PolyBLEP saw/pulse and PolyBLAMP triangle in one `Voice::Osc` (replaces `Saw` /
  `Square`) with up to 7 unison oscillators (fixed start phases, stereo via `tick2` and a
  second insert chain), `sub-osc`, PWM, hard sync and glide; noise colours white, pink,
  brown, dust, LFSR; `Voice::Drum` with 18 voices on four models and the hat choke;
  `:trumpet-cup`; cutoff LFO in trigger_v3 slots 41–43. Named trigger-string fields
  (`"saw:440:unison=3"`). Measured: aliasing below the fundamental 57–60 dB lower than the
  naive saw/pulse; supersaw benchmark 72× real time (16 voices × 7). Bare `"440"` and the
  legacy `bd sd hh oh` stay bit-identical.
- `repulse.voices`: one voice list (drift-guarded against `lib.rs`, completions and
  builtin_meta), trigger strings, `drum-route`, `unison-layout`, `expand-preset`,
  `assign-glide`, the JS kit fallback. `play-event` dispatches through it;
  `(synth :noise pat)` now plays noise; `(bank :synth)` / `:synth_bd` select the kit.
- 14 parameter functions (`unison detune spread sub-osc pw pw-rate pw-depth sync tune tone
  glide accent lp-rate lp-depth`), 14 instruments (`:acid` … `:brass-pad`) as parameter
  presets that explicit parameters override, glide state per track in the scheduler,
  export and harness. Unknown voices warn: `unknown synth voice :trii — did you mean :tri?`.
- Tests: 26 Rust tests (A1–A12, B1–B8, C-R1/2, D-R1), `voices_test`, params and
  sound-check tests, 6 TEST1 and 5 WASM-export Playwright tests.
- **Default kit (owner decision 2026-11-21, replaces spec decision 3):** the synth kit is
  REPuLse's default drum kit — bare `:bd :sd :hh …` play it even with sample banks
  loaded. `(bank :dirt)` restores the Dirt-Samples drums (the old default); drum-machine
  banks and `(sound :bd n)` are unchanged. The four legacy engine drums are no longer
  reachable from patterns.
- Listen check passed: the project owner worked through the PR #212 test protocol
  before merging (2026-11-21)

See full spec: [PROMPTS/PHASE-SYN6.md](PROMPTS/PHASE-SYN6.md)

---

## Phase SYN7 — Instrument Library: Presets, Mallets, Organ, Voices & Sound Effects ⏸ *deferred*

> **Deferred (2026-11-13):** outside the four-milestone plan (see *Direction & milestones* at the top); revisit after M2, together with SYN3–SYN5.

The wider instrument palette. Samples and the SYN6 instruments cover these roles until
then; every instrument here costs a human listen loop.

**Key additions:**
- FM and Karplus-Strong presets: `:clarinet` `:oboe` `:bassoon` `:horn` `:tuba` `:pan-flute` `:recorder` `:whistle` `:celesta` `:music-box`; `:bass-guitar` `:upright` `:banjo` `:ukulele` `:harpsichord` `:clav` `:shamisen` `:oud` `:dulcimer`
- `Voice::Modal`: `:vibes` `:glock` `:xylophone` `:kalimba` `:steel-drum` `:tubular` `:glass` `:gong` `:timpani` `:tabla`; `Voice::Additive`: `(synth :organ :drawbars "888000000")`, `:pipe-organ`
- Formant voice: `:vox`, `:choir` with a patternable `vowel`
- Sound-effect generators: `:riser` `:downer` `:sweep` `:siren` (they last as long as their event), `:impact` `:blip` `:dial`, textures `:wind` `:rain` `:surf` `:crackle`

See full spec: [PROMPTS/PHASE-SYN7.md](PROMPTS/PHASE-SYN7.md)

---

## Phase J2 — Contextual Insertion Buttons ✅ *delivered*

Point-and-click code scaffolding: `+` buttons appear on hover over parentheses and
at empty line beginnings. Opening-paren `+` wraps the form (e.g., `fast`, `rev`,
`every`); closing-paren `+` chains after it via `->>` (e.g., `amp`, `pan`, effects);
empty-line `+` inserts a new top-level form.

**Key additions:**
- `app/src/repulse/lisp-lang/insert-helper.js` — ViewPlugin + WidgetType for `+` buttons and dropdown
- `app/src/repulse/lisp-lang/insert-categories.js` — categorised function lists (wrap, chain, top-level) with templates
- Opening `(` dropdown: `fast`, `slow`, `rev`, `every`, `jux`, `off`, `sometimes`, `degrade`, `stack`
- Closing `)` dropdown: `amp`, `pan`, `decay`, `attack`, `release`, and effects (`reverb`, `delay`, `filter`, …)
- Auto `->>` wrapping: extends existing `->>` chains or creates new ones
- Reuses `BUILTINS` from `completions.js` and `DOCS` from `hover.js`

See full spec: [PROMPTS/PHASE-J2.md](PROMPTS/PHASE-J2.md)

---

## Phase R0 — Correctness & Safety Fixes ✅ *delivered*

Fixed a small set of concrete correctness and security issues surfaced in code
review. This phase landed ahead of the larger refactor work and snippet-library
phases so those changes build on a safer baseline.

**Key additions:**
- `and` / `or` become short-circuiting special forms in `eval.cljs` (not eager functions)
- `coerce-bpm` helper clamps BPM to `[20, 400]`, rejects NaN/non-number — applied at `audio.cljs`, `session.cljs`, and `app.cljs` write sites
- `load-plugin` shows a confirmation dialog on first load per origin; consent remembered for the session
- Eval errors use a typed marker (`EvalError` record) instead of `{:error msg}` maps — so user data like `{:error "x"}` round-trips correctly
- `session_test.cljs` — first app-layer test, exercising BPM coercion on restore
- Remove unused `svelte` dependency from `app/package.json`
- `CLAUDE.md` corrections: remove "Svelte 5" claim, fix `npm run dev` description

See full spec: [PROMPTS/PHASE-R0.md](PROMPTS/PHASE-R0.md)

---

## Phase S1 — Local Snippet Library ✅ *delivered*

Browsable, auditionable snippet library inside the editor — curated starter set
shipped as static JSON. No backend required; runs on current Netlify deployment.
First step of the Snippet Library epic (S1–S4); validates the UX before building
the community backend.

**Delivered:**
- `app/public/snippets/library.json` — 24 curated snippets across 5 genres (rhythm, bassline, melody, chord-progression, fx-demo) with title, author, tags, BPM, description, and code
- `app/src/repulse/snippets.cljs` — snippet registry, async fetch, full-text + tag search/filter
- `app/src/repulse/ui/snippet_panel.cljs` — collapsible panel ("lib" button in header) with card grid, search input, and tag dropdown
- **Solo preview** (`▶ solo`): stops current session and plays snippet in isolation
- **Mix preview** (`⊕ mix`): adds snippet track alongside the running session
- **Insert** (`↓ insert`): appends snippet code to the editor and triggers `(upd)`; warns if track name conflicts
- `(snippet :id)` Lisp built-in for programmatic insertion; `(snippet)` lists available IDs
- `snippet` added to grammar, autocomplete, and hover docs

See full spec: [PROMPTS/PHASE-S1.md](PROMPTS/PHASE-S1.md)

---

## Phase R1 — App.cljs Modularization ✅ *delivered*

Pure refactor: split the 2035-line `app.cljs` into focused namespaces so the
upcoming Snippet Library backend (S2–S4) has a clean place to land. No new
features, no API changes — move-and-organize only.

**Delivered:**
- `content/demos.cljs` — demo template data + `demo` builtin factory (~200 lines)
- `content/tutorial.cljs` — tutorial chapters + `tutorial` builtin factory (~170 lines)
- `content/first_visit.cljs` — first-visit random demo loader (~30 lines)
- `ui/editor.cljs` — CodeMirror editor setup, highlighting infra, `make-editor`, `make-cmd-editor` (~140 lines)
- `ui/timeline.cljs` — SVG track timeline + RAF playhead loop (~55 lines)
- `ui/context_panel.cljs` — context panel DOM, slider config constants, `render-context-panel!`, `schedule-render!` (~290 lines)
- `plugin_loading.cljs` — plugin consent dialog (R0 code moved here) + `load-plugin`/`unload-plugin` factories (~85 lines)
- `env/builtins.cljs` — `ensure-env!` with all 40+ Lisp built-ins + owned atoms (`env-atom`, `builtin-names`, `seen-tracks`) (~370 lines)
- `eval_orchestrator.cljs` — `evaluate!`, `set-diagnostics!`, all slider code-patching fns (~160 lines)
- `app.cljs` trimmed from 2035 → **368 lines** (orchestrator: DOM helpers, session, bootstrap wiring)
- `docs/ARCHITECTURE.md` updated with module map and dependency rules
- `shadow-cljs compile app` — 0 warnings, clean build
- All 134 core+lisp tests still passing

See full spec: [PROMPTS/PHASE-R1.md](PROMPTS/PHASE-R1.md)

---

## Phase S2 — Backend & Authentication ✅ *delivered*

Migrated from static Netlify to Vercel + Supabase. Adds user accounts (GitHub OAuth),
snippet CRUD API, and database schema for community snippets. Pure infrastructure —
community browsing UI ships in S3.

**Delivered:**
- `vercel.json` — Vercel build config (WASM + shadow-cljs release, API functions, SPA rewrites)
- `supabase/schema.sql` — `profiles`, `snippets`, `stars` tables with RLS policies and star-count trigger
- `supabase/seed.sql` — all 24 S1 curated snippets seeded as system content
- `api/env.ts` — serves public Supabase credentials to the browser SPA
- `api/snippets.ts` — `GET` list (public) + `POST` create (authenticated)
- `api/snippets/[id]/star.ts` — `POST` toggle star for authenticated users
- `app/src/repulse/auth.cljs` — `auth-atom`, `init-auth!`, `login!`, `logout!` via `@supabase/supabase-js`
- `app/src/repulse/api.cljs` — fetch wrapper with JWT `Authorization` header
- `app/src/repulse/ui/auth_button.cljs` — login/avatar button in the app header
- `snippets.cljs` updated: loads from API when authenticated, falls back to static JSON for anonymous users
- `docs/DEPLOYMENT.md` — complete Vercel + Supabase setup guide
- Anonymous users: S1 static library unchanged; session URL sharing unaffected

See full spec: [PROMPTS/PHASE-S2.md](PROMPTS/PHASE-S2.md)

---

## Phase S3 — Community Snippets ✅ *delivered*

User-submitted snippets with ranking, usage tracking, and community browsing.
Depends on S2.

**Key additions:**
- **Share as snippet** button in snippet panel toolbar (logged-in only) — opens submit modal with title, description, tags, BPM pre-filled from current session; submits via `POST /api/snippets`
- **1-5 rating control** on each card with optimistic UI update; reverts on API error; disabled for anonymous users
- **Usage counter** incremented silently via `POST /api/snippets/:id/use` when Insert is clicked; uses `increment_snippet_usage` stored function for atomicity
- **Sort dropdown**: top rated, newest, most used, trending (server-side; trending uses time-decay formula in TypeScript)
- **Author filter**: debounced input → server-side filter by profile `display_name`; free-text search remains client-side
- **Report button** on each card → prompt for reason → `POST /api/snippets/:id/report` → row in `reports` table for manual review
- **`reports` table** added to Supabase schema with RLS (insert by auth user only)
- **Toast notifications** for successful snippet submission; error messages shown inline in modal
- Anonymous users: browse, preview, insert (all unchanged); authenticated users gain submit, star, report

**Delivered:**
- `api/snippets.ts` — extended GET with `sort`, `author` query params
- `api/snippets/[id]/use.ts` — new endpoint for usage tracking
- `api/snippets/[id]/report.ts` — new endpoint for moderation reports
- `supabase/schema.sql` — `reports` table + `increment_snippet_usage` function
- `app/src/repulse/api.cljs` — `track-usage!`, `report-snippet!`, updated `fetch-snippets`
- `app/src/repulse/snippets.cljs` — `sort-order`, `author-filter`, `ratings` atoms; `reload!` function
- `app/src/repulse/ui/snippet_submit_modal.cljs` — new submit modal with validation, Escape/click-outside close
- `app/src/repulse/ui/snippet_panel.cljs` — sort dropdown, author filter, rating/report buttons, share button

See full spec: [PROMPTS/PHASE-S3.md](PROMPTS/PHASE-S3.md)

---

## Phase S4 — Snippet Audio Preview ✅ *delivered*

Production-quality audition for community snippets: sandboxed eval, state
isolation, visual playing indicators, and per-card mini waveforms. Upgrades
S1's minimal preview.

**Key additions:**
- `app/src/repulse/snippets/preview.cljs` — isolated preview engine
- `app/src/repulse/snippets/sandbox.cljs` — env snapshot/restore so previews don't mutate user state
- 500ms execution time limit for runaway snippets
- Playing indicator (animated) on the active snippet card
- Mini waveform canvas per card, client-rendered via AnalyserNode during preview
- Syntax errors show as tooltip on the card, never crash the app
- Solo + mix preview both routed through the sandbox
- Owner-only snippet delete endpoint and card action for submitted snippets

See full spec: [PROMPTS/PHASE-S4.md](PROMPTS/PHASE-S4.md)

---

## Phase R2 — Builtin Environment Decomposition ✅ *delivered*

Pure refactor of the two builtin registration monoliths: split pure language
builtins out of `packages/lisp/src/repulse/lisp/eval.cljs`, and split app/audio/UI
builtins out of `app/src/repulse/env/builtins.cljs`. No behaviour change, no new
built-ins, no public API change.

**Delivered:**
- `packages/lisp/src/repulse/lisp/util.cljs` — shared `sourced?`, `unwrap`,
  `source-of`, `->num` helpers (re-exported from `eval.cljs` for backward compat)
- Track A: 8 new `repulse.lisp.builtins.*` namespaces — `pattern`, `math`, `music`,
  `params`, `collection`, `types`, `synth`, `arrangement`; each exports `make-builtins`
- Track B: 8 new `repulse.env.builtins.*` namespaces — `tracks`, `fx`, `samples`,
  `midi`, `content`, `export`, `session`, `routing`; each exports `make-builtins` taking
  a context map of callbacks and atoms
- `eval.cljs` reduced to evaluator core (special forms, `levenshtein`, `make-closure`,
  `eval-form`) + thin `make-env` assembler
- `env/builtins.cljs` reduced to owned atoms + `init!` + thin `ensure-env!` assembler;
  all public exports (`env-atom`, `builtin-names`, `seen-tracks`, `evaluate-ref`) unchanged
- 135 tests, 0 failures — full key-set parity confirmed

See full spec: [PROMPTS/PHASE-R2.md](PROMPTS/PHASE-R2.md)

---

## Phase CI1 — CI Pipeline ✅ *delivered*

GitHub Actions CI pipeline that runs on every PR and push to `main`: test suite,
CLJS lint, Rust checks, grammar-drift guard, and release build smoke test. No
feature changes — pure infrastructure. CD is unchanged (Vercel continues to
handle preview + production via git integration).

**Delivered:**
- `.github/workflows/ci.yml` — two jobs: `test` (`npm test` with Maven cache) and `release-build` (`npm run build:wasm` + `npx shadow-cljs release app` with Cargo + Maven cache)
- `.github/workflows/lint.yml` — three jobs: `lint` (clj-kondo across `packages/` and `app/src/`), `cargo-lint` (`cargo test` + `cargo clippy -D warnings` + `cargo fmt --check`), and `grammar` (drift check via `npm run gen:grammar` + `git diff --exit-code`)
- `.clj-kondo/config.edn` — silences CLJS false-positives (`deftype`, `defrecord`, `cljs.test` macros, `js/` interop) while keeping all real error classes active
- Status badges (`CI` and `Lint`) added to `README.md` header
- `docs/CONTRIBUTING.md` — pipeline overview table and local reproduction commands for all five checks

See full spec: [PROMPTS/PHASE-CI1.md](PROMPTS/PHASE-CI1.md)

---

## Phase TEST1 — Automated Audio Verification ✅ *delivered*

Layered audio verification suite: Lisp eval → pattern events, Rust AudioEngine
DSP tests, and browser OfflineAudioContext render → PCM analysis. Claude Code can
run `./scripts/test-all.sh` or `npm run test:all` after any dev session for
automated verification.

**Delivered:**
- CLJS integration tests: eval-to-events pipeline (`lisp/integration_test.cljs`)
- Rust engine unit tests: `process_block_raw` extraction, voice/pan/envelope tests
- Browser offline audio tests: Playwright + OfflineAudioContext render → PCM analysis
- Test harness API: `window.__REPULSE_TEST__` namespace (`repulse.test-api`)
- Dedicated `:test-harness` shadow-cljs build
- Audio analysis helpers: RMS power, onset count, stereo balance, leak detection
- Unified runners: `scripts/test-all.sh` and `npm run test:all`
- CI: add `cargo test` job, Playwright job with headless browser

**Boundary:** TEST1 browser tests verify the offline/export-style JS render path.
Production browser AudioWorklet + WASM PCM capture is deferred to TEST2.

See full spec: [PROMPTS/PHASE-TEST1.md](PROMPTS/PHASE-TEST1.md)

---

## Phase TEST3 — Release-Protocol Automation: UI Workflows & Measured Sound ✅ *delivered*

> **Tooling** (no milestone, row 0 of the implementation order) · **Automation:** 🤖 auto

Cut the hand-tested part of a release round (100 items in v0.1.1) to the ≈15 that need
ears, hardware, login or the deployment, by automating deterministic UI and measurable sound.

**Key additions:**
- `scripts/serve-static.mjs` sends the `vercel.json` headers, so e2e catches CSP violations (`e2e/smoke.spec.ts`)
- New full-app specs: `editor` (completion, hover, Ctrl+K S, comment toggle), `project-share` (`#v3:`/`#v2:` links, share limit, buffer-name errors), `snippets-lib` (mocked API, XSS-as-text), `embed`; additions to `history` and `ai-rail`
- `e2e/audio-properties.spec.ts` with `spectralCentroid` / `estimatePitch` helpers: filter, amp/slider, rate, accelerate, reverb tail
- `docs/TESTPLAN.md` table mapping every v0.1.1 release-protocol item to its test or a reason it stays manual

**Delivered:**
- `scripts/serve-static.mjs` sends the `vercel.json` headers (`--no-headers` to turn it off; the
  e2e server adds `--dev-eval` because the dev build loads modules through `eval`); `e2e/smoke.spec.ts` S1–S3
  assert no console error / CSP violation, a first evaluation + `(stop)`, and the production CSP
- New specs `editor` (E1–E6), `project-share` (P1–P7, with the `#v2:` fixture), `snippets-lib` (L1–L4, mocked
  API), `embed` (EM1) and `messages` (R45, R46, R59, R84, R107); additions `history` H8–H10 and `ai-rail` A11–A13
- `spectralCentroid` and `estimatePitch` in `e2e/helpers/audio-analysis.ts` (inline FFT, no dependency) and
  `e2e/audio-properties.spec.ts` M1–M5: filter centroid, amp/slider RMS, `rate` pitch, `accelerate` glide,
  master-reverb tail (offline export and real-time capture). M6 was dropped: not separable (see TESTPLAN)
- `docs/TESTPLAN.md`: the release-protocol coverage table for all 100 Teil 1 items of PR #181
  (14 stay manual) and the new coverage-map rows
- Test-only hooks: `__REPULSE_APP__.playing()` (app.cljs) and `window.__REPULSE_EMBED_OUTPUT__` (embed.cljs)

See full spec: [PROMPTS/PHASE-TEST3.md](PROMPTS/PHASE-TEST3.md)

---

## Phase QA1 — Robust Language & Pattern Engine ✅ *delivered*

> **Quality track** · **Automation:** 🤖 auto

A bad pattern, a huge count or a malformed mini-notation string never stalls playback or
hangs the tab; every such mistake becomes a clear eval error with a position.

**Key additions:**
- Per-track error isolation in `schedule-cycle!` plus an eval-time probe query of cycle 0;
  count caps for `run`, `euclidean`, `ply`, `apply-n`, `echo`, mini `!`
- Mini-notation: trailing tokens are errors, fractional `*`/`@`, no `parseFloat` prefixes
- Evaluator/reader: `->`/`->>` on the shared call path, arity errors and `& rest`, no
  leaked `recur` sentinel; theory names with fuzzy hints; rational `arrange`; tests for
  untested core functions

**Delivered:**
- Scheduler: each track's query runs in its own `try`; a failing track is skipped for
  that cycle and reported once (`Error in track :hats: …`, `:on-query-error`), and the
  cycle always advances. Song mode (`song-onsets` 5-arity), WAV/stem render
  (`job-events`) and MIDI export use the same isolation. After eval, every new track and
  a pattern result is probed at cycle 0 (`sound-check/probe-error`): a throw is an eval
  error (`track :bad fails at cycle 0: …`) and nothing is activated or retired
- Count limits (`core/check-count!`): 1024 steps for `run`, the euclid family, `ply*`,
  `segment`, the `chunk` family and mini `!n`; 64 layers for `apply-n`, `echo`/`stut`,
  `echo-with`/`stutter`. `every`/`first-of` need n ≥ 1; `every`, `last-of`, `chunk*`,
  `chunk-into*` build their transformed patterns once. `arrange` takes rational
  durations and cuts sections mid-cycle
- Mini-notation: leftover tokens are errors, every error has a position (`Unexpected "]"
  in mini-notation at position 3`, only the token underlined), fractional/rational `*`
  and `@`, whole-token numbers (`"808bd"` → `:808bd`)
- Evaluator/reader: `->`/`->>` are a syntactic rewrite (highlight, macros, keyword steps);
  closures check arity and support `& rest` (`&` added to reader and editor grammar);
  `recur outside loop`; `"a" is not a function`; eager `map`/`filter`; reader errors for
  `1/0`, `1.2.3` and a trailing backslash. `levenshtein`/`typo-hint` moved to `util`
- Theory: unknown scale/chord names and roots fail with a hint
  (`scale: unknown scale :majr — did you mean :major?`), empty interval vectors fail
- Tests: 13 previously untested core helpers, caps, `every`, rational `arrange`,
  `song-onsets`/`job-events` isolation, `probe-error`, mini/eval/reader/theory messages;
  `e2e/robust-playback.spec.ts` (scheduler counters via `__REPULSE_APP__.onsetCount`)

See full spec: [PROMPTS/PHASE-QA1.md](PROMPTS/PHASE-QA1.md)

---

## Phase QA2 — Hardened, Allocation-Free Audio Engine ✅ *delivered*

> **Quality track** · **Automation:** 🤖 auto

The WASM engine survives any input value and allocates nothing in the render callback;
valid input sounds sample-identical to before.

**Key additions:**
- `finite_or` sanitising of every incoming param; NaN/inf frequencies and times dropped;
  FM release divide-by-zero fixed; non-finite voices killed
- Voices built at trigger time, pre-reserved pending queue and voice pool, reused output
  buffers; KS buffer sized from the sample rate
- Hard caps (256 voices, 8192 pending); counting-allocator and golden-render tests

**Delivered:**
- Golden render first: `src/golden/qa2.bin` (345 blocks, dry bus + per-bus energy of
  37 voice kinds incl. every FM/KS preset and the SYN6 oscillators, noise and kit with
  inserts, sends, TL7c and transitions) was recorded and committed before any engine
  change; `golden_render_matches` passes at the end (max dry difference 6e-8)
- Sanitising at trigger time: `EventParams::sanitised` (amp 0–2, attack 0–60 s, decay
  0–600 s, pan ±1, non-finite = slot default), legacy FM index/ratio and square pulse
  width finite and clamped; `parse_freq` drops non-finite, ≤ 0 or > 1 MHz frequencies
  (missing/unparsable stays 440 Hz); non-finite event times and transition values are
  dropped. A voice with a non-finite sample is removed; a non-finite dry sample is 0
- Voices are built in `schedule` at trigger time (KS buffer, body filters, inserts,
  seed); the pending queue is a time-sorted `VecDeque` (reserve 1024, push_back for
  in-order triggers, `pop_front` when due). Caps `MAX_VOICES = 256`,
  `MAX_PENDING = 8192`, no stealing; counters `invalid_drops`, `queue_cap_drops`,
  `voice_cap_drops`, `nonfinite_kills` with wasm getters
- `render` allocates nothing: `process_block_into` / `render_block` /
  `render_block_buses` write to pre-allocated `out` / `bus` buffers and return
  pointers; `worklet.js` reads WASM memory through a cached `Float32Array` view
  (rebuilt only on memory growth). `process_block*` remain as copying wrappers
- KS buffer `ks_buf_cap(sr) = ceil(sr/20)` (2205 at 44.1 kHz, 4800 at 96 kHz); f64 phase
  accumulators (Kick, Snare, Tone, FM carrier/modulator) wrap at 1024 cycles, KS vibrato
  at 2π
- Tests: `alloc_count.rs` counting allocator; `qa2_tests` — non-finite slots, invalid
  frequencies, negative FM decay, non-finite time, NaN voice kill, voice cap, queue cap,
  queue order, phase wrap, KS buffer per sample rate, `render_is_allocation_free`
  (0 allocations over 2000 blocks with the voice cap hit)

See full spec: [PROMPTS/PHASE-QA2.md](PROMPTS/PHASE-QA2.md)

---

## Phase QA3 — App Robustness & Keyboard Accessibility ✅ *delivered*

> **Quality track** · **Automation:** 🤖 auto

Tempo changes keep time, previews can't touch user data, and every control works from the
keyboard.

**Key additions:**
- Tempo anchor in the scheduler (no silence/dropped cycles on BPM change); timeline shows
  the audible bar; throttled autosave; no FX reset on failed evals; sample negative cache
- Snippet preview sandbox as an allow-list derived from `builtin_meta.edn` `:side-effects`
- Dialogs with focus trap, correct Enter/Escape and ARIA; global shortcuts stay out of
  inputs; focusable rows and buttons, keyboard insert menu, `aria-live` output; snippet
  panel keeps focus and ignores stale responses

**Delivered:**
- Tempo anchor (`repulse.tempo`: `time-at-cycle`, `cycle-at-time`, `retempo`): `:anchor-time`
  / `:anchor-cycle` in the scheduler; every cycle→time site (tick, free and song scheduling,
  capture start, song end, `first-song-bar` 6-arity, start cycle) uses it. A BPM change
  re-anchors at the next unscheduled bar — 480→120 BPM continues within one old bar,
  120→480 schedules no catch-up burst. `ctx` / `scheduler-state` are `defonce`; the WASM fetch
  checks `resp.ok`; `tap!` uses `performance.now`
- Timeline draws the audible bar (`audio/audible-cycle`), queries each track at most once
  per bar (cache by pattern identity, cycle, mute) and animates only while playing.
  Autosave: 1 s debounce, only on tempo / code / bank / source changes (no per-bar or
  `fx/chain` saves), unchanged JSON not rewritten, flushed on `pagehide`; a full storage
  says so once
- FX staging: global `(fx …)` ops are recorded during an evaluation and applied on success
  (whole programs reset the master chain first); a failed eval, `(tap!)` or any op-less
  command leaves the master effects alone. Plugin `onEvent` failures are logged once per
  plugin
- Per-event JS node chains go into one pending list swept every 10th tick; unknown-length
  chains (samples with sends but no inserts) are freed with their track or by `(stop)`.
  Samples: negative cache per URL (no refetch, one `sample :x failed to load (…) — it stays
  silent until reload` message), 200 MB LRU of decoded buffers, `defonce` registries
- Snippet previews use an allow-list (`snippets/preview-policy`): built-ins with documented
  side effects throw `<name> is not available in snippet previews` unless the sandbox
  handles them (`preview-extra`); `restore!`, `delete-snapshot!`, `reset!`, `upd`, `tap!`,
  `export`, MIDI and AI built-ins can no longer run from a preview
- One modal stack (`ui/modal-stack`) and `ui/a11y` helpers: dialogs label themselves, trap
  Tab, activate the focused button on Enter and restore focus; the submit modal is a real
  dialog (BPM 20–640, Escape closes only it); global shortcuts ignore open modals and
  outside text fields. Keyboard access: buffer tabs as name + close buttons, focusable outline
  rows / session head / rail and history entries (Enter/Space), inspector buttons, `Mod-k i`
  insert menu with arrow keys, `aria-live` output, labelled header buttons and playing dot.
  Snippet panel: toolbar built once (focus survives reloads), request sequencing, client-side
  sort/author filter for anonymous users, load error with retry. Tests:
  `audio_scheduler_test`, `preview_policy_test`, fx staging tests, `e2e/qa3-robustness`,
  `e2e/qa3-keyboard`, snippet panel E1–E4

See full spec: [PROMPTS/PHASE-QA3.md](PROMPTS/PHASE-QA3.md)

---

## Phase QA4 — One Source for Builtins, Strict Lint, Shared Helpers ✅ *delivered*

> **Quality track** · **Automation:** 🤖 auto

Adding a builtin means editing `builtin_meta.edn` and the implementation; completions,
hover docs and grammar highlighting are generated and can't drift.

**Key additions:**
- `gen:ai-docs` also generates completion and hover data and the grammar's `BuiltinName`
  region; a test checks env ↔ meta; CI drift check covers all generated files
- clj-kondo at 0 warnings and failing CI on warnings; pinned installer
- One shared implementation each for `xf`, number→float, Levenshtein, `shift-event`;
  dead code removed; CLAUDE.md library rule amended for `clojure.string`/`cljs.spec`

**Delivered:**
- `builtin_meta.edn` is the only hand-written name list: every entry carries `:type`,
  `:detail`, `:signature` and `:doc` (123 names got hover docs they lacked). `npm run
  gen:ai-docs` (`scripts/gen_builtins.mjs`, edn-only, validates required keys, examples,
  `:see-also` and duplicates, fixed escape handling) writes `builtins.generated.js`
  (completions + hover), the marked `BuiltinName` grammar region, `parser.js`,
  `parser.terms.js` and `docs/ai/builtins.json`; `completions.js` and `hover.js` keep only
  logic. `check:ai-docs` diffs all five generated files; the grammar now highlights
  `samples! + - * / = not= < > <= >= keys vals`. CLAUDE.md Rule 3 rewritten
- Env ↔ meta guard in two layers: `builtin_meta_test` (lisp env + `leval/special-forms`)
  and `e2e/builtins-meta.spec.ts` (full app env via `__REPULSE_APP__.builtinNames`, both
  directions; `play`, a rename stub that throws, is the one exclusion, and
  synth/effect/UGen docs entries are documented-only). Added `map?`, `seq?`, `vector?`
  entries the test found missing. Hover/highlight e2e cases in `e2e/editor.spec.ts`
- clj-kondo 2025.10.23 at 0 warnings (the 8 listed plus one new in
  `preview_policy_test`); `lint.yml` pins the installer and runs with
  `--fail-level warning`
- One implementation each: `repulse.lisp.builtins.common` (`xf`, `step->pat`, `n+p`,
  `n+f+p`, `numeric-token?`), `core/as-number` (replaces seven coercions; `1/0` pairs now
  give nil/the pair instead of ±Infinity), `core/shift-event`, `repulse.edit-distance`
  (O(m·n) Levenshtein, `typo-hint` threshold 1/2/3 edits for names of ≤4/≤8/more letters).
  Removed `core/combine`, `mini/alt*` (now `core/cat*`), the `:rest` branch,
  `params/pat?`; `defmacro` uses `make-closure`
- CLAUDE.md library rule allows the ClojureScript-bundled `clojure.string`, `clojure.set`,
  `cljs.reader` and `cljs.spec.alpha`

See full spec: [PROMPTS/PHASE-QA4.md](PROMPTS/PHASE-QA4.md)

---

## Phase QA5 — Security & Backend Hardening 📋 *planned*

> **Quality track** · **Automation:** 🧑 human-in-loop

CSP without a wildcard, AI proxies that can't be used as a free relay, community
endpoints that can't be gamed, and a Supabase schema that passes the linter.

**Key additions:**
- `script-src` host list; origin gate without the foreign-project regex or production
  localhost; proxy timeouts, size caps, real streaming, rate limits
- Snippets API validation, correct trending/top-rated, star upsert, deduped `use`,
  generic error bodies; `api/` unit tests in CI
- `supabase/migrations/`, `search_path` on definer functions, private star rows,
  constraints and indexes; pinned JDK in the Vercel build

See full spec: [PROMPTS/PHASE-QA5.md](PROMPTS/PHASE-QA5.md)

---

## Phase QA6 — Audio & MIDI Timing Quality 📋 *planned*

> **Quality track** · **Automation:** 🤖👂 auto + human check

MIDI sync and CC mapping work together, clock out is sample-timed, and a full voice pool
steals voices without clicks.

**Key additions:**
- One MIDI input dispatcher; `(midi-sync! false)` really stops following
- MIDI clock out scheduled with timestamps instead of `setInterval`; clock-in from event
  timestamps
- Voice stealing with a short fade on top of QA2's cap; denormal flushing

See full spec: [PROMPTS/PHASE-QA6.md](PROMPTS/PHASE-QA6.md)

---

## Phase QA7 — CI, Tooling & Code Structure 📋 *planned*

> **Quality track** · **Automation:** 🧑 human-in-loop

Faster, stricter CI on a current Node, and files small enough to review.

**Key additions:**
- Node 24 with `.nvmrc`/`engines`; composite setup action; prebuilt `wasm-pack`; no
  duplicate `cargo test`; CI on pushes to `dev`; coverage summaries
- Split `lib.rs`, `core.cljs`, `audio.cljs` and the assistant's Markdown renderer
- Archive delivered phases out of `ROADMAP.md`; `AGENTS.md`/`GEMINI.md` point to CLAUDE.md

See full spec: [PROMPTS/PHASE-QA7.md](PROMPTS/PHASE-QA7.md)

---

## Phase V1 — Version 1 Launch: Public Address, First Impression & 1.0.0 Release 📋 *planned*

> **Release track** · **Automation:** 🧑 human-in-loop

Make REPuLse showable to strangers: a real address, link previews, a phone fallback where
play stays reachable, the two open GitHub issues fixed, a demo video and a tagged `1.0.0`.

**Key additions:**
- Custom production domain on the Vercel project, redirect from `repulse-ten.vercel.app`,
  Supabase Site/Redirect URLs, GitHub OAuth app and QA5's `ALLOWED_ORIGINS` updated;
  "Custom domain" section in `docs/DEPLOYMENT.md`
- `index.html`: description, Open Graph and Twitter card tags, `og.png` (1200×630),
  `<noscript>`; a no-Web-Audio message in `app.cljs`
- Phone fallback: header fits at 320–375 px with ▶ play always visible, dismissible
  "made for a desktop keyboard" banner (`ui/mobile_notice.cljs`), `press ▶ play` welcome
  line on touch devices (`content/first_visit.cljs`); `e2e/mobile.spec.ts`
- Version label next to the wordmark (`repulse.version`, `goog-define`s fed from
  `package.json` and the Vercel commit by `vercel-build.sh`; click copies the full string)
- #73 snippet report/delete alignment (duplicate CSS rules in `main.css`); #11 Safari
  WAV buzz re-checked on the post-EXP1 export paths
- README Try-it link and demo video, manual Chrome/Firefox/Safari pass, `/test-protocol`
  and `/create-release` → `v1.0.0`. Depends on MST1 and QA5 parts 1–3; six owner
  decisions (D1–D6: domain, landing, phone, legal pages, video hosting, version)

See full spec: [PROMPTS/PHASE-V1.md](PROMPTS/PHASE-V1.md)

---

## Phase TEST4 — E2E Coverage Expansion: Generated, Measured, Fuzzed 📋 *planned*

> **Tooling** (no milestone, row 0 of the implementation order) · **Automation:** 🤖 auto

Scale e2e coverage from hand-written per-feature specs to tests generated from the
project's own data, measured per namespace and backed by a seeded fuzz test.

**Key additions:**
- `e2e/gen-examples.spec.ts`: one test per builtin name, which runs all 753 `builtin_meta.edn`
  examples in the harness or the app env (allow-list ≤ 25). `e2e/gen-content.spec.ts`
  plays every demo and tutorial chapter. Editor E7–E9 check highlight and hover for every
  name. `e2e/error-messages.spec.ts` covers every "did you mean" and reader error
- `npm run test:e2e:coverage`: V8 coverage fixture (`e2e/helpers/coverage.ts`) plus
  `scripts/e2e-coverage-report.mjs`, giving per-namespace function/byte coverage and
  never-called functions. Targeted specs for the weakest namespaces raise app function
  coverage by ≥ 15 points
- `e2e/fuzz.spec.ts`: 200 seeded random programs per run, each ending in a result or a
  typed `Error:` line, and playback must survive. Opt-in Firefox/WebKit (`@cross`,
  `npm run test:e2e:browsers`). ARIA snapshots of 8 layout states (`e2e/layout.spec.ts`)
- No CI workflow changes (QA7), no `api/` tests (QA5), no production-audio capture (TEST2)

See full spec: [PROMPTS/PHASE-TEST4.md](PROMPTS/PHASE-TEST4.md)

---

## Phase TEST2 — Live-Path Test Harness: AudioWorklet + WASM, Web MIDI Mock & Network Fixtures ✅ *delivered*

> **Tooling** (no milestone, after TEST4 in the implementation order) · **Automation:** 🤖 auto

Automated tests for what a user hears while live coding (the scheduler → `repulse-processor`
AudioWorklet → WASM path), for Web MIDI without hardware, and for sample loading over a
mocked network. Unblocks more automated acceptance in QA6, N1, SMP1 and SK3–SK5.

**Key additions:**
- Engine counters (`active_voice_count`, `pending_voice_count`) and a worklet `stats`
  message; `captureLive(seconds)` on the existing recorder worklet;
  `e2e/live-audio.spec.ts` L1–L12 (onsets, amp, pan, decay, voice cleanup and cap, WASM
  voices, master/track/orbit/plugin FX, live ↔ offline parity)
- `e2e/helpers/midi-mock.ts` (fake `requestMIDIAccess`) and `e2e/midi.spec.ts`: MIDI out,
  clock out/in, CC mapping; the QA6 bugs pinned with `test.fail()`
- GitHub sample-repo fixtures and `e2e/samples-net.spec.ts`; `docs/TESTPLAN.md` no longer
  lists the live path as future work

**Delivered:**
- `active_voice_count` / `pending_voice_count` on `AudioEngine` (+ `test2_tests.rs`), a worklet
  `stats` message, `audio/engine-stats` and `audio/capture-live!` on the existing recorder worklet
  (`(export :song :realtime)` unchanged); `__REPULSE_APP__.engineStats()` / `captureLive(secs)`
- `e2e/helpers/live.ts` (`loadLive`, `playAndCapture`, `captureLive`, `engineStats`,
  `waitForIdleEngine`) and `e2e/live-audio.spec.ts` L1–L12, every threshold with a `// measured:`
  comment; release item #108 now has a live-path test (L8)
- `e2e/helpers/midi-mock.ts` and `e2e/midi.spec.ts` D1–D7: `midi-out` notes/channel/velocity
  (#133 now covered), clock out, CC mapping, sync + CC, sync off; D1b (`midi-out` never requests
  access) and D4 (`midi-sync!` never attaches its clock handler) pinned with `test.fail()` for
  QA6; `gen-examples` runs the MIDI examples against the mock instead of accepting "no access"
- `e2e/fixtures/samples/` + `e2e/helpers/sample-fixtures.ts › routeFixtureRepo` and
  `e2e/samples-net.spec.ts` N1–N4 (`github:` import, live playback, `main` → `master`
  fallback, broken `.edn` manifest)
- `docs/TESTPLAN.md`, `CLAUDE.md`, `docs/CONTRIBUTING.md` name the new helpers; QA6 and SMP1 specs
  point at them. Found while testing (not fixed): `(export N)` renders silence after an eval
  that contained `(fx :off :compressor)`; MIDI clock out runs ~4 % fast (whole-ms `setInterval`)

See full spec: [PROMPTS/PHASE-TEST2.md](PROMPTS/PHASE-TEST2.md)

---

## Phase HRD2 — Security Hardening ✅ *delivered*

Security audit follow-up covering five vulnerability classes identified before
public launch of the community snippet library.

**Delivered:**
- `context_panel.cljs` — added `escape-html` and applied it to every user-controlled
  string site in all eight section renderers and three slider renderers, closing XSS
  via track names, binding names, FX names, bus names, source IDs, and param values
- `supabase/schema.sql` — enabled RLS on `profiles` table (was missing while `snippets`
  and `stars` already had it); added select-for-anyone and update-own-row policies
- `api/snippets.ts` — replaced `Access-Control-Allow-Origin: *` with a `setCors`
  helper that reflects origin only for `ALLOWED_ORIGINS` env var entries, `localhost:*`,
  and `*.vercel.app` previews; added field length limits (title 120, description 500,
  code 32 k, tags 40 chars × 20 items) and BPM range validation (1–999)
- `api/snippets/[id]/star.ts` — same CORS fix
- `vercel.json` — added `Content-Security-Policy` (blocks inline scripts; `'unsafe-eval'`
  required for shadow-cljs `new Function()` dispatch; `https:` in `script-src` for
  the plugin system), `X-Frame-Options: DENY`, `X-Content-Type-Options: nosniff`,
  `Referrer-Policy: strict-origin-when-cross-origin`, and `frame-src` for Vercel toolbar

See full spec: [PROMPTS/PHASE-HRD2.md](PROMPTS/PHASE-HRD2.md)

---

## Phase HRD3 — Interface Specs ✅ *delivered*

Harden REPuLse's runtime boundaries with explicit `cljs.spec` contracts, starting
with the public plugin API and extending to the data maps that cross persistence,
network, audio-routing, MIDI, and pattern-engine boundaries.

Prompt note: HRD3 has been adapted for the post-R1/R2 codebase. Core rational specs
target REPuLse's current `[numerator denominator]` representation. AI tool-call
specs were kept out of HRD3 and should receive a separate follow-up hardening pass.

**Delivered:**
- Added `repulse.core.specs` for normalized vector rationals, spans, events, and
  tagged Pattern maps without adding app dependencies to `packages/core`
- Added `repulse.specs` for app boundary shapes: event payloads, tween descriptors,
  FX entries, sample registries/loaded sources, session snapshots, MIDI mappings,
  MIDI export events, and Web Audio node-like effect graph returns
- Reworked plugin registration around explicit `validate-plugin!` and
  `normalize-plugin!`: visual plugins now require only `mount`/`unmount`; effect
  plugins require `createNodes`/`setParam`/`destroy`; documented optional methods
  get safe defaults
- Validated `createNodes(ctx)` before global or per-track effects enter an FX chain,
  including a fix to use `Object.getPrototypeOf` for plain-object per-track clones
- Sanitized session restore and URL hash decode at the v2 boundary after BPM
  coercion, filtering malformed sources, mutes, MIDI mappings, and persisted FX
  state rather than partially applying bad data
- Added validation at sample manifest/registration and MIDI CC/export boundaries
- Added focused tests for core specs, plugin validation/normalization, effect-node
  validation, and malformed persisted session sanitization
- Updated plugin documentation so required/optional method tables match runtime
  validation. AI tool-call specs remain out of HRD3 scope per the phase prompt.

See full spec: [PROMPTS/PHASE-HRD3.md](PROMPTS/PHASE-HRD3.md)

---

## Phase PL1 — Pipeline Run Journal & Manual Retro 📋 *planned*

> **Side track** (development tooling, no milestone) · **Automation:** 🧑 human-in-loop.
> It rewrites the pipeline's own instructions, and acceptance needs the owner to run `/retro`.

Stage 1 of a learning pipeline. Every auto-phase run records what happened, and a manual
retro turns the records plus post-merge fixes into evidence-backed learning candidates.
Nothing is applied automatically.

**Key additions:**
- Run journal `.pipeline/runs/<PHASE>.json` (schema v1: entry, outcome, attempts with
  failure category, models, usage deltas), appended via `scripts/pipeline/journal.mjs`
  in a new `auto-phase.md` step 8b. Idle exits are logged to `.git/auto-phase-runs.jsonl`.
- `scripts/pipeline/metrics.mjs`: first-pass rate, attempts, recoveries, lead time, usage
  per phase, review coverage, and post-merge fix attribution (fix PR → phase via shared
  source files + `git blame` confidence)
- One-off backfill of the 17 merged auto-phase PRs (#127–#164)
- `/retro` command (`.claude/commands/retro.md`): writes `.pipeline/retros/<date>.md` with
  metrics, fix candidates and ≤ 5 learning candidates for the owner to confirm

See full spec: [PROMPTS/PHASE-PL1.md](PROMPTS/PHASE-PL1.md)

---

## Phase DOC1 — User Documentation Overhaul 📋 *planned*

Split the current monolithic user documentation into a friendly manual that works
for beginners, performers, and reference lookups. No app or language behaviour
changes — documentation-only.

**Key additions:**
- New 11-file user documentation structure: index, getting started, tutorial,
  cookbook, language, patterns, sound, effects, performance, reference,
  troubleshooting
- In-app help design: searchable help drawer, `(help ...)` commands, richer hover
  docs, contextual error help, recipe browser, and stable docs anchors
- Copyable, manually tested examples across drums, bass, melody, arrangement,
  effects, samples, MIDI, and live performance workflows
- Complete built-in reference with signatures and examples, cross-checked against
  evaluator built-ins, app built-ins, completions, hover docs, and grammar names
- `README.md` and legacy `docs/USAGE.md` updated so new users land on the right
  reading path instead of a single oversized manual

See full spec: [PROMPTS/PHASE-DOC1.md](PROMPTS/PHASE-DOC1.md)

---

## Phase HRD1 — Hardening ✅ *delivered*

AST-aware editor patching, remote fetch validation, and reproducible Rust builds.
No new features or language changes — pure correctness and infrastructure hardening.

**Delivered:**
- `app/src/repulse/lisp_patcher.cljs` (new): minimal Lisp tokenizer that skips
  comments and string literals, with four public paren-aware scanners
  (`find-param-num`, `find-fx-named-param-num`, `find-fx-pos-param-num`,
  `find-fx-form-close`). Replaces three regex-based patching functions in
  `eval_orchestrator.cljs` that silently misfired on nested forms, comments, and
  duplicate parameter names across tracks.
- `eval_orchestrator.cljs`: rewritten `patch-param-in-editor!`,
  `patch-fx-param-in-editor!`, and `patch-per-track-fx-param-in-editor!` to use
  the new scanner; extracted shared `fmt-num` and `dispatch-replace!` helpers.
- `samples.cljs`: added `fetch-ok!` helper that rejects with a descriptive error
  on non-2xx responses; applied to all four fetch chains (JSON manifest, Lisp
  manifest, GitHub tree API, audio buffer fetch).
- `rust-toolchain.toml` (new): pins `channel = "stable"` with
  `targets = ["wasm32-unknown-unknown"]` and `components = ["clippy", "rustfmt"]`,
  ensuring reproducible Rust builds and correct CI lint toolchain setup.
- `netlify.toml`: deleted (Netlify no longer used).
- `plugin_loading.cljs`: replaced `js/Function.` eval workaround with
  `js/window.__import__`; `index.html` exposes the global from a plain `<script>`
  tag so Closure never processes the `import()` syntax.
- `vercel.json`: removed `'unsafe-eval'` from CSP; cleaned build command to use
  `cargo install --locked wasm-pack@0.14.0` instead of curl-pipe-sh.

See full spec: [PROMPTS/PHASE-HRD1.md](PROMPTS/PHASE-HRD1.md)

---

## Phase R3 — JavaScript Purification 📋 *planned*

Move maintainable hand-written app logic from JavaScript into ClojureScript
without disturbing generated files, worklet boundaries, or the public plugin
authoring surface.

**Key additions:**
- Port CodeMirror language-support helpers from `app/src/repulse/lisp-lang/*.js`
  to CLJS equivalents
- Keep generated Lezer parser output, wasm-pack glue, externs, AudioWorklets,
  and public plugin examples as intentional JavaScript boundaries
- Update editor/app imports to consume CLJS language support directly
- Document the remaining JS boundary rationale in `docs/ARCHITECTURE.md`

See full spec: [PROMPTS/PHASE-R3.md](PROMPTS/PHASE-R3.md)

---

## Phase PLUG1 — Drop-In Local JS Plugins 📋 *planned*

Let users install trusted third-party plugins by dragging local single-file `.js`
plugins onto the app. Zip/package support is deferred.

**Key additions:**
- Single-file plugin loading through the existing plugin registry and consent model
- Drag/drop install flow with explicit trust dialog before executing code
- IndexedDB persistence plus enable, disable, reload, and remove controls
- Clear "not supported yet" handling for zip/package plugin drops
- Preserve the existing effect/visual plugin protocols

See full spec: [PROMPTS/PHASE-PLUG1.md](PROMPTS/PHASE-PLUG1.md)


---

## Phase AI1 — AI-Ready Knowledge Base ✅ *delivered*

Machine-readable documentation of REPuLse's language, vocabulary, and live session state —
the foundation any AI assistant needs to write correct REPuLse-Lisp. Ships standalone;
serves both the future in-app co-pilot (AI2+) and external agents using this repo today.

**Key additions:**
- `docs/ai/builtins.json` — one entry per built-in with `category`, `signature`,
  `returns`, `side-effects`, `examples`, and `see-also`; generated by `scripts/gen_ai_docs.mjs`
  from `completions.js` + `builtin_meta.edn` + the Lezer grammar
- `docs/ai/concepts.json` — hand-authored: pattern model, rational time, transformer vs.
  pattern, `->>` semantics, mini-notation EBNF, all value types
- `docs/ai/session-schema.json` — JSON Schema for the AI session snapshot (track names,
  BPM, FX names, bank, sources — no editor code)
- `docs/ai/cookbook.json` — structured cookbook recipes tagged by musical goal
- `app/src/repulse/content/builtin_meta.edn` — enriched metadata companion to `completions.js`
- `(help-export)` Lisp built-in — emits the current session as the AI session snapshot;
  omits editor code by default
- `npm run gen:ai-docs` + `check:ai-docs` scripts; CI `ai-docs` drift-check job
- CLAUDE.md Rule 5 — AI docs maintenance step alongside `gen:grammar`

**Delivered:**
- `docs/ai/builtins.json` — 161 entries covering all grammar + completions built-ins,
  generated by `scripts/gen_ai_docs.mjs` from three sources; CI drift check via `check:ai-docs`
- `docs/ai/concepts.json` — covers pattern model, rational time, transformer/pattern distinction,
  ->> threading, mini-notation syntax, all value types, track model, effects, synthesis, and session snapshot
- `docs/ai/session-schema.json` — valid JSON Schema Draft 2020-12 with three example snapshots
- `docs/ai/cookbook.json` — 28 tagged recipes seeded from snippet library plus additional demos
- `app/src/repulse/content/builtin_meta.edn` — enriched metadata for every built-in
- `(help-export)` added to session builtins — returns `{bpm, tracks, muted, fx, bank, sources}`; editor code intentionally excluded
- `completions.js` — added `and`, `or`, `symbol`, `quote`, `quasiquote`, `help-export` entries to match grammar
- Grammar updated with `help-export`; `parser.js` regenerated
- CI `ai-docs` job added to `.github/workflows/ci.yml`

See full spec: [PROMPTS/PHASE-AI1.md](PROMPTS/PHASE-AI1.md)

---

## Phase AI2 — Assistant Panel & Providers ✅ *delivered*

In-app AI chat panel with bring-your-own-key support for OpenAI, Anthropic, Google, and
Groq — streaming responses, message persistence, and session context injection. Opt-in
feature gate; no tool calling yet.

**Delivered:**
- `app/src/repulse/ai/settings.cljs` — localStorage-backed atoms: `enabled?`, `provider`,
  `api-key`, `model-override`, `include-code?`; persisted under `repulse:ai:*` namespace
- `app/src/repulse/ai/client.cljs` — streaming fetch abstraction supporting all four
  providers; SSE line buffer handles partial chunks; per-provider system prompt placement
  (top-level field for Anthropic, first message for OpenAI/Groq, `systemInstruction` for Google)
- `app/src/repulse/ai/system_prompt.cljs` — builds context from live session state
  (BPM, track names, FX chain) + optional editor buffer (`include-code?`) + builtins summary
- `app/src/repulse/ui/assistant_panel.cljs` — collapsible panel with streaming render,
  code-block "↓ insert" button, settings drawer, conversation history, and clear button
- `app/src/repulse/env/builtins/ai.cljs` — `(ai)` and `(ai "prompt")` Lisp built-ins
- `(reset!)` now wipes `repulse:ai:*` localStorage entries alongside the session wipe
- Grammar, completions, hover docs, and `builtin_meta.edn` updated with `ai` entry

See full spec: [PROMPTS/PHASE-AI2.md](PROMPTS/PHASE-AI2.md)

---

## Phase AI2b — Live Model Catalogue, OpenRouter & Mistral ✅ *delivered*

Fetch each provider's model list instead of hard-coding IDs that go stale, and add
OpenRouter (one key for almost every model family, free-tier models) and Mistral
(EU-based, first-party models). Both are OpenAI-compatible — no new wire format.
Rescoped in October 2026: DeepSeek, Venice.ai and EUrouter were dropped (reachable via
OpenRouter, or weaker than Mistral as the EU option).

**Key additions:**
- `api/ai-models.ts` — GET-only, path-restricted `/models` proxy sharing the AI host
  allowlist with `/api/ai-stream` (moved into `api/_lib.ts`)
- `app/src/repulse/ai/models.cljs` — fetch, normalise (incl. tool-support flags),
  24 h localStorage cache, refresh on panel open / provider or key change / ↻ button,
  `pick-default` chooses the default model from the live list
- `app/src/repulse/ai/client.cljs` — `openai-like` endpoint table replaces per-provider
  branches; OpenRouter attribution headers
- Assistant panel — `openrouter` + `mistral` providers, model `<datalist>` suggestions,
  "(no tools)" labels, refreshed static fallback defaults

**Delivered:**
- `api/ai-models.ts` GET-only `/models` proxy (HTTPS, `/models` paths, size-capped); `AI_ALLOWED_HOSTS` and `HOP_BY_HOP` shared via `api/_lib.ts`; `openrouter.ai` and `api.mistral.ai` allowlisted
- `client.cljs`: `openai-like` endpoint table, pure `models-request`, OpenRouter `HTTP-Referer`/`X-Title` headers, `fetch-models!`
- `models.cljs`: per-provider normalisers, 24 h localStorage cache, `pick-default` (pattern order, tools-capable, newest); `effective-model` resolves from the live list
- Panel: `openrouter` + `mistral`, model `<datalist>`, ↻ refresh, status hint, "(no tools)" labels, stale-override warning
- Unit tests for URLs, headers, normalisers, `pick-default`, TTL

**Verification status — ⚠️ not fully done.** Verified live: `/api/ai-models` handler (local), OpenRouter public catalogue, Anthropic + xAI model lists, xAI chat with tool call. **Still open** (needs keys / a deploy / credits): OpenRouter and Mistral chat, agent loop (`read_buffer` → `propose_edit`) on both, HTTP 429 back-off on OpenRouter, Mistral/OpenAI/Google/Groq catalogues, Anthropic chat (account out of credits), deployed `/api/ai-models` 403 checks, in-app panel flow (datalist, ↻, "(no tools)", stale-override warning). Static fallbacks for `openai`, `google` and `groq` are not yet checked against live lists.

See full spec: [PROMPTS/PHASE-AI2b.md](PROMPTS/PHASE-AI2b.md)

---

## Phase AI2c — Custom & Local AI Endpoints ✅ *delivered*

A `custom` provider for any OpenAI-compatible endpoint — local servers (LM Studio,
Ollama, llama.cpp, vLLM), self-hosted gateways (LiteLLM), or unlisted hosted providers.
Requests go browser-direct, never through the server proxies. Depends on AI2b.

**Key additions:**
- Base URL setting with LM Studio / Ollama / llama.cpp presets, optional key,
  "Send tools" toggle, Test connection; per-provider key storage
- Browser-direct transport for `custom` only; https anywhere, plain http only for
  `localhost` / `127.0.0.1` / `[::1]`; CSP `connect-src` extended for localhost
- Agent loop recovers from malformed tool calls; budget estimates tokens when a
  server omits `usage`
- `docs/USAGE.md` "Local models" section: CORS setup per server, Chrome
  local-network prompt

**Delivered:**
- `client.cljs`: `normalise-base-url` (https any host; http loopback only; trims `/` and `/chat/completions`), `custom` branches in `build-request` / `models-request` (Bearer only with a key, no tools when "Send tools" is off), `direct-provider?` as the single direct-vs-proxy branch point, `direct-error-text` for unreachable / 401 / 403 / 404, `test-connection!`
- `settings.cljs`: `custom-base-url`, `custom-tools?`, per-provider keys (`repulse:ai:key:<provider>`) with migration of the old single key; `custom` defaults to the first model the server lists
- New `tool_calls.cljs`: malformed tool calls (bad JSON args, unknown or missing name) are fed back once as tool errors, then the turn ends with the model's text; `budget.cljs` estimates tokens when `usage` is absent and labels the badge `~`
- Panel: `custom` provider with Base URL + LM Studio / Ollama / llama.cpp chips, optional key, Send tools, Test connection, trust warning; CSP `connect-src` += `http://localhost:* http://127.0.0.1:* http://[::1]:*`
- `docs/USAGE.md` "Local models & custom endpoints"; unit tests for URL validation, custom requests, transport selection, error mapping, malformed-call recovery and the usage estimate
- Verified in dev against a mock OpenAI-compatible server (no `usage`): test connection, `read_buffer` → `propose_edit` diff card, malformed-call recovery, tools off. Not yet verified against a real local model or on a Vercel preview

See full spec: [PROMPTS/PHASE-AI2c.md](PROMPTS/PHASE-AI2c.md)

---

## Phase AI3 — Tool-Using Agent ✅ *delivered*

Promote the assistant from chat to agent: it can read the editor buffer, query session
state, browse snippets, propose unified-diff edits, and silently preview evaluated code
— all with explicit user confirmation before any change is applied.

**Delivered:**
- `app/src/repulse/ai/tools.cljs` — tool registry with 8 executors: `read_buffer`,
  `propose_edit`, `eval_preview`, `query_session`, `query_track`, `find_snippet`,
  `insert_snippet`, `set_bpm_proposal`; provider-specific schema builders for OpenAI,
  Anthropic, and Google; `show-diff-overlay!` renders an Apply/Reject card in the editor area
- `app/src/repulse/ai/agent_loop.cljs` — Promise-based bounded loop (max 8 tool calls/turn),
  Cancel button, per-tool status lines in panel, conversation history management
- `app/src/repulse/ai/client.cljs` — new `complete!` function (non-streaming, supports tools),
  normalised message format with provider-specific conversion for tool-calls and tool results
- `app/src/repulse/eval_orchestrator.cljs` — `evaluate-in-context!` for silent pattern
  evaluation: parses code with the full Lisp env, queries the pattern for events, returns
  `{:ok true :event-count N :duration-bars 1}` with no audio side-effects
- `app/src/repulse/ui/assistant_panel.cljs` — `add-message!` / `set-pending!` public API,
  Cancel button replaces Send during agent turns; `send!` delegates to agent loop
- No tool can modify the session without explicit user click (Apply button or confirm dialog)

See full spec: [PROMPTS/PHASE-AI3.md](PROMPTS/PHASE-AI3.md)

---

## Phase AI3b — AI Sample Discovery & Web Search Tools ✅ *delivered*

Extend the AI3 tool registry so the assistant can find Freesound samples, list available
banks, and optionally search the web — all without the user leaving the editor.

**Key additions:**
- `app/src/repulse/ai/tools.cljs` — four new tools: `freesound_search`, `freesound_load`,
  `list_banks`, `list_samples_in_bank`; optional `web_search` when Brave Search key set
- `app/src/repulse/ai/settings.cljs` — `freesound-api-key` and `search-api-key` atoms,
  persisted under `repulse:ai:freesound-key` / `repulse:ai:search-key` in localStorage
- `app/src/repulse/ui/assistant_panel.cljs` — "Sample & Search" settings section with
  API key inputs; show/hide toggles and clear buttons for both keys
- `freesound_load` calls `samples/register-url!` and returns `{:keyword ":freesound-<id>"}`;
  the agent then calls `propose_edit` so the user confirms before the sample plays
- `web_search` is omitted from the tool descriptor list when no Brave Search key is set

**Delivered:**
- `freesound_search` — fetches from Freesound API using BYO key; returns `[:id :name :duration :tags]`
- `freesound_load` — fetches HQ MP3 preview URL by ID, registers with `samples/register-url!`
- `list_banks` — returns all registered bank names from `@samples/registry`
- `list_samples_in_bank` — returns count and `:bank-N` keyword list for a named bank
- `web_search` — Brave Search API integration; conditionally exposed based on stored key
- Settings modal "Sample & Search" section with password inputs, show/hide, and clear controls

See full spec: [PROMPTS/PHASE-AI3b.md](PROMPTS/PHASE-AI3b.md)

---

## Phase AI4 — Assistant Safety & Limits ✅ *delivered*

The trust and economics layer: hard token + tool-call budgets, prompt-injection guards
for untrusted content the assistant reads, auto-apply toggle with full undo, retry
handling, and activity logging.

**Key additions:**
- Hard token + tool-call budget per session, checked before every request; soft warning
  at 50%; limits configurable in AI settings and persisted to localStorage
- Prompt-injection guards — editor code, session data, snippet, web-search, Freesound
  and sample-bank content wrapped in `<untrusted>` XML tags (nested tags escaped);
  system prompt instructs model never to follow instructions found inside those tags
- Auto-apply toggle (default off) — when on, every `propose_edit` lands immediately and
  records a pre-turn snapshot (max 20 turns); "Revert last turn" undoes every edit of
  the most recent turn
- `complete-with-retry!` wrapper adds exponential back-off on HTTP 429 (max 3 attempts);
  errors surfaced inline after retries exhausted
- Activity log panel — last 50 tool calls with tool name and args, collapsible, exportable
  as JSON; "Reset session" clears both the log and the budget counters

**Delivered:**
- `app/src/repulse/ai/budget.cljs` — budget state atom, `exhausted?` pre-request check, `record-usage!`, `save-limits!`, `reset-budget!`
- `app/src/repulse/ai/injection_guard.cljs` — `wrap` (escapes nested tags), `guard-tool-result` applied in `tools/execute!` for buffer, session, snippet, web, Freesound and bank results
- `app/src/repulse/ai/edit.cljs` — pure `locate` (exact-text match) / `append` / `push-snapshot` helpers
- `app/src/repulse/ai/undo.cljs` — one snapshot per turn, `record-pre-edit!`, `revert-last-turn!`
- `app/src/repulse/ai/settings.cljs` — added `auto-apply?` atom with localStorage persistence
- `app/src/repulse/ai/client.cljs` — provider-reported token usage, 429 detection + `complete-with-retry!` (3 attempts); unused SSE `stream!` path removed
- `app/src/repulse/ai/agent_loop.cljs` — pre-request budget check, usage recording, undo turn begin, activity log callback
- `app/src/repulse/ai/tools.cljs` — injection guard on all results; `propose_edit` and `insert_snippet` share the overlay / auto-apply + undo path
- `app/src/repulse/ai/system_prompt.cljs` — `<untrusted>` instruction block; session snapshot and editor code wrapped; sound-name rules (`:bd :sd :hh :oh`, no invented `:kick`/`:snare`/`:hat`)
- `app/src/repulse/ai/knowledge.cljs` — `docs/ai/builtins.json` and `cookbook.json` inlined at build time; the prompt gets the full built-in vocabulary and six cookbook examples (the panel previously fetched `/docs/ai/builtins.json`, which 404s because only `app/public` is served, so the assistant never saw the knowledge base)
- `app/src/repulse/ui/assistant_panel.cljs` + `main.css` — budget badge, undo bar, activity log panel, budget settings fields
- Tests: `safety_test` (budget, injection guard), `edit_test` (edit matching, undo snapshots), `client_test` (request building and response/usage parsing for all providers); the CLJS test runner now exits non-zero on failure

See full spec: [PROMPTS/PHASE-AI4.md](PROMPTS/PHASE-AI4.md)

---

## Phase AI4b — Encrypted AI Key Relay ⏸ *deferred*

> **Deferred (2026-10-26):** outside the four-milestone plan (see *Direction & milestones* at the top); revisit after M2.

Optional backend-backed AI provider key storage and request relay for users who do not
want provider keys stored in browser localStorage.

**Key additions:**
- Supabase-backed encrypted provider key storage per authenticated user
- AI settings UI for enabling server-relay mode
- `/api/ai-stream` extension or dedicated proxy route that retrieves the server-side key
- Server-side budget/rate guard as a second safety layer
- BYO localStorage key mode remains fully supported

See full spec: [PROMPTS/PHASE-AI4B-KEY-RELAY.md](PROMPTS/PHASE-AI4B-KEY-RELAY.md)

---

## Phase AI5 — Variation Workflows & Live Audition ⏸ *deferred*

> **Deferred (2026-10-26):** outside the four-milestone plan (see *Direction & milestones* at the top); revisit after M2.

Extend the AI3 agent so it can generate multiple code variants for any named def (or
the full buffer), then let the user hear each one live before committing — turning AI
generation from a guess-and-apply loop into an audible *hear → compare → commit* flow.

**Key additions:**
- `app/src/repulse/ai/variations.cljs` — variations state atom, `audition-variant!`
  (swaps `:audition-tracks` in `scheduler-state`), `cancel-audition!` (restores original)
- `app/src/repulse/audio.cljs` — `:audition-tracks {}` added to `scheduler-state`;
  `schedule-cycle!` merges `:audition-tracks` over `:tracks` so one track can be
  previewed live without touching the real pattern
- `app/src/repulse/ai/tools.cljs` — three new tools: `generate_variations` (returns
  N structured variants), `audition_track` (live swap for arbitrary code), `cancel_audition`
- `app/src/repulse/ai/buffer_scope.cljs` — `def-ranges` pass over the reader output;
  maps def names to `{:from N :to N}` char ranges so the agent can target named forms
- Variations strip in `app/src/repulse/ui/assistant_panel.cljs` — tabs A / B / C,
  "Use this" button (writes buffer + AI4 undo stack), "Cancel" button

See full spec: [PROMPTS/PHASE-AI5.md](PROMPTS/PHASE-AI5.md)

---

## Phase UI1 — Theming & Settings Dialog 📋 *planned*

A Settings dialog (gear icon in the header) with a theme dropdown that repaints the
entire application — chrome, panels, and CodeMirror editor — instantly on selection.

**Key additions:**
- `app/src/repulse/themes.cljs` — theme registry with five named palettes (`:dark`,
  `:light`, `:high-contrast`, `:solarized`, `:nord`), `apply-theme!` mutates `:root`
  CSS custom properties; `current-theme` atom persisted via D2 session as `:theme`
- `app/src/repulse/ui/settings_modal.cljs` — modal component following the
  `snippet_submit_modal.cljs` overlay pattern; ESC + outside-click to close
- `app/src/repulse/ui/editor.cljs` — wrap `oneDark` in a CodeMirror `Compartment`;
  add `set-editor-theme!` so chrome and editor theme always switch together
- Gear button (⚙) added to the header in `app/src/repulse/app.cljs`

See full spec: [PROMPTS/PHASE-UI1.md](PROMPTS/PHASE-UI1.md)

---

## Phase TL1 — Patterned Arguments & Pattern Arithmetic ✅ *delivered*

> **Milestone 1** · **Automation:** 🤖 auto

Make every numeric argument patternable and add arithmetic on patterns with an explicit
choice of rhythm source; fix onset retriggering and rational precision on the way.

**Key additions:**
- Scheduler, export and MIDI paths trigger only onsets (fixes events that cross a cycle
  boundary firing twice, e.g. `(slow 4 …)`)
- `->rat` float → rational coercion; `1/3` stays exact through `fast`/`slow`/`late`; dev overflow guard
- `app-left` / `app-right` / `app-both`, `inner-join` / `outer-join` / `squeeze-join`, `patternify`
- Patterned args for `fast slow late early every euclidean sometimes-by degrade-by off jux-by`;
  mini-notation strings accepted as pattern arguments (`(fast "<1 2>" pat)`)
- `add sub mul div set` with modes `:in` (default) / `:out` / `:mix` / `:squeeze`

**Delivered:**
- `packages/core/src/repulse/core.cljs` — `onset?` / `query-onsets`; `->rat` (continued
  fractions, denominator ≤ 1 000 000) used by `fast` `slow` `late` `early`; `goog.DEBUG`-only
  `:rational-overflow` guard in `rat`; `app-left` / `app-right` / `app-both` ported from
  Tidal (`combine` is now `app-right`); `inner-join` / `outer-join` / `squeeze-join`;
  `patternify` / `patternify2` / `patternify3`; patterned arguments for `fast slow late
  early every euclidean sometimes-by degrade-by off` (scalars keep the old fast path);
  `silence`; `fast 0` / `slow 0` are silence
- `params.cljs` — `apply-param` uses `app-right`; `jux-by` width is patternable;
  `theory/midi->note` for note-keyword arithmetic
- `app/` — the scheduler, MIDI out, WAV `export`, `midi-export` and the offline test
  harness trigger only onsets, timed and sized by the event whole (fixes `(slow 4 …)` and
  `(late 1/2 (pure :bd))` re-triggering at cycle boundaries)
- Lisp — time arguments pass through raw (`1/3` stays `[1 3]`); strings in patterned
  positions are mini-notation (with editor highlighting); mini-notation `"1/8"` atoms are
  exact rationals; new `builtins/arith.cljs` with `add sub mul div set`, mode keywords and
  curried forms
- Rule 5 artefacts: grammar + `parser.js`, `completions.js`, `hover.js`,
  `builtin_meta.edn` (patterned examples), `docs/ai/builtins.json`; USAGE "Patterned
  arguments" and "Pattern arithmetic" sections; STRUDEL-PARITY TL1 rows updated
- Tests: core (onsets, `->rat`, overflow guard, `fast 1/3` over 3000 cycles, Tidal
  `|+` / `+|` / `|+|` event lists, joins, patterned combinators), Lisp integration
  (all DoD examples), mini-notation rationals, two Playwright offline-render onset tests

See full spec: [PROMPTS/PHASE-TL1.md](PROMPTS/PHASE-TL1.md)

---

## Phase TL2 — Continuous Signals ✅ *delivered*

> **Milestone 1** · **Automation:** 🤖 auto

Continuous patterns sampled by rhythmic structure, for smooth movement and randomness.

**Key additions:**
- Analog (whole-less) events in `core.cljs`
- `sine cosine saw isaw tri square rand irand perlin`, `range rangex segment`
- Tidal-compatible deterministic `time->rand` (reused by TL4 and KIT1)

**Delivered:**
- `packages/core/src/repulse/core.cljs` — analog (whole-less) events: `analog?`, nil-whole
  safety in `fast`/`slow`/`rev`/`late`/`early`/`arrange` via `map-spans`; `signal` / `steady`
  (one event over the query span, sampled at its start); `time saw isaw sine cosine tri itri
  square isquare perlin`, bipolar `…2` variants, `to-bipolar` / `from-bipolar`; `run`,
  `segment`, `range-pat` / `rangex-pat` / `range2-pat`; `core/specs` accepts analog events
- Tidal-exact RNG: `xorwise`, `time->int-seed`, `time->rand` (64-bit semantics via BigInt),
  `rand`, `rand2`, `irand`; `cycle-hash` untouched (TL4 replaces it)
- Lisp — new `builtins/signals.cljs` (signals are bare values; `signal steady segment rangex
  range2 irand run …`); `range` dispatches on a pattern last argument; the `saw`/`square`
  voice shortcuts are removed in favour of `(synth :saw …)`; calling a pattern gives a
  helpful eval error
- App — a track that is a bare signal (no rhythm) plays nothing and shows an output warning
  plus one `console.warn` per evaluation (`sound_check/has-analog-events?`); test API reports
  nil whole times for analog events
- Rule 5 artefacts: grammar + `parser.js`, `completions.js`, `hover.js`, `builtin_meta.edn`
  (new `"signal"` category), `docs/ai/builtins.json`, `docs/ai/concepts.json`; USAGE "Signals"
  and "Signals vs. tween" sections; STRUDEL-PARITY TL2 rows (23 done)
- Tests: core (shape, waveforms, `time->rand` reference table, perlin, range, nil-whole
  safety), Lisp integration (DoD examples, helpful error, documented examples), sound-check
  guard, two Playwright offline-render tests (bare `sine` is silent, `pan sine2` has 8 onsets)

See full spec: [PROMPTS/PHASE-TL2.md](PROMPTS/PHASE-TL2.md)

---

## Phase TL3 — Time & Structure Combinators ✅ *delivered*

> **Milestone 1** · **Automation:** 🤖 auto

Tidal's core rhythmic vocabulary (25 functions from `docs/STRUDEL-PARITY.md`); the
zoom/compress family moved to TL3b.

**Key additions:**
- `struct mask invert ply ply-with inside outside within swing swing-by brak`
- `iter iter-back palindrome rot chunk chunk-back fast-chunk polymeter timecat first-of last-of`
- `euclidean` fixed to Tidal's `bjorklund` (today all hits bunch at the start), struct form
  `(euclidean 3 8 pat)`, `euclid-legato` / `euclid-legato-rot`
- Mini-notation `!`, `.`, `,`, `{ }%n`, `(k,n,r)`; sub-sequences via exact `timecat`
  (fixes `"<a b> c"` never alternating)

**Delivered:**
- `packages/core/src/repulse/core.cljs` — 25 functions: `struct mask invert euclid-legato
  euclid-legato-rot ply ply-with inside outside within swing-by swing brak iter iter-back
  palindrome rot chunk chunk-back fast-chunk polymeter timecat first-of last-of`, plus
  `bjorklund` and `step-true?`; private `compress*`, `slowcat-held*` (Tidal `cat` offsets),
  `within*`, `fastcat*` reserved for TL3b
- **Björklund fix:** `euclidean` now uses a literal port of Tidal's `bjorklund` — `(euclidean
  3 8 :bd)` is `x . . x . . x .` (before, all hits bunched at the start; existing patterns
  using `euclidean` change sound). A pattern third argument gives the struct form;
  negative `k` inverts; rotation is a left rotation
- Mini-notation: `!`, `.`, `,`, `{ }%n`, `x(k,n,r)`; sub-sequences compile through exact
  `core/timecat` (no more float rounding). **Nested-alternation fix:** `"<a b> c"` now
  alternates (before it always played `a`)
- Lisp — new `builtins/structure.cljs` with curried forms for `->>`; numeric args accept
  patterns / mini-notation strings
- Rule 5 artefacts: grammar + `parser.js`, `completions.js`, `hover.js`,
  `builtin_meta.edn`, `docs/ai/builtins.json`; USAGE "Time & structure" section,
  `euclidean` and mini-notation updates; README rows; STRUDEL-PARITY TL3 rows
- Tests: Björklund table, per-function Tidal/Strudel vectors (core, mini, Lisp integration),
  documented-examples evaluation, three Playwright onset-count tests

See full spec: [PROMPTS/PHASE-TL3.md](PROMPTS/PHASE-TL3.md)

---

## Phase TL3b — Zoom, Compress & Structure Extras ✅ *delivered*

> **Milestone 1** · **Automation:** 🤖 auto

The time & structure functions deferred from TL3: windows of a cycle and the remaining
structure helpers.

**Key additions:**
- Windows: `compress fast-gap press press-by euclidish beat` on TL3's private `compress*`; new
  private `zoom*` (Tidal `zoomArc`) for `zoom bite chunk-into chunk-back-into`; `focus linger
  ribbon trunc revv`; `repeat-cycles` on `slowcat-held*`
- `hurry` in `params.cljs` (fast + multiplies `rate`; no `speed` alias), `ply-for-each`
- `filter-events filter-when bypass sew stitch binary binary-n` (`binary-l` dropped; Strudel
  `binaryN` argument order, default 16 bits)

**Delivered:**
- `packages/core/src/repulse/core.cljs` — 24 functions on TL3's private helpers (`compress*`,
  `slowcat-held*`, `within*`, `fastcat*`) plus new private `zoom*`: `compress zoom focus
  fast-gap linger bite ribbon revv repeat-cycles trunc press press-by chunk-into
  chunk-back-into euclidish ply-for-each filter-events filter-when bypass beat sew stitch
  binary binary-n`. Exact rational time throughout; patterned numeric arguments via
  `patternify`/`patternify2`/`patternify3`
- `packages/core/src/repulse/params.cljs` — `hurry` (`fast` + multiplies the `rate` control;
  no `speed` alias)
- Lisp — 25 builtins in `builtins/structure.cljs` with curried forms for `->>` (except
  `sew`, `stitch`, `binary`, `binary-n`); `filter-events` / `filter-when` take Lisp closures
- Rule 3/5 artefacts: grammar + `parser.js`, `completions.js`, `hover.js`,
  `builtin_meta.edn`, `docs/ai/builtins.json`; USAGE "Windows, switches & binary rhythms",
  README rows, STRUDEL-PARITY rows and summary
- Tests: every spec vector in `core_test`/`params_test`/`integration_test` (one patterned
  test per numeric argument), `tl3b-documented-examples-evaluate`, three Playwright
  onset-count tests; two hand-computed spec vectors corrected (`ribbon` patterned offset,
  `hurry 1/2` whole)

See full spec: [PROMPTS/PHASE-TL3b.md](PROMPTS/PHASE-TL3b.md)

---

## Phase TL4 — Randomness & Conditionals ✅ *delivered*

> **Milestone 1** · **Automation:** 🤖 auto

Controlled unpredictability with Tidal semantics; replaces the coarse `cycle-hash`.

**Key additions:**
- Existing random functions re-based on `time->rand` (probabilities preserved); `sometimes*`
  per event (Strudel), per-cycle behaviour as `some-cycles*`; `choose`/`wchoose` become signals
- `randcat wrandcat choose-cycles shuffle scramble randrun brand berlin when-pat whenmod apply-n`,
  per-pattern seeds via `with-seed`
- Mini-notation: deterministic `?`, `?0.3` and `|` random choice

**Delivered:**
- `packages/core/src/repulse/core.cljs` — seeded RNG (`*rand-seed*`, `seed->rand`,
  `time->rands`, `rand-at`; `rand`/`perlin` seed-aware); `cycle-hash` and `event-hash` deleted.
  New TL4 block: `degrade-by degrade undegrade-by undegrade degrade-by-with` (Tidal `>=`),
  per-event `sometimes-by sometimes often rarely almost-never almost-always always never`,
  per-cycle `some-cycles-by some-cycles`, signal-based `choose wchoose choose-with
  choose-in-with choose-in`, per-cycle `choose-cycles wchoose-cycles randcat wrandcat`,
  `brand brand-by berlin rand-l randrun`, `with-seed`, `shuffle scramble`, `when-pat whenmod
  apply-n`. 27 new built-ins, 8 re-based ones
- Mini-notation — deterministic `?` (Strudel seeding, no more `Math/random`), `?0.3`
  amounts and `|` random choice with a per-string seed counter; parse errors for `|` inside
  `< >`/`{ }` and for mixing `,` and `|`
- Lisp — new `builtins/random.cljs` (curried forms for `->>`); `brand`/`berlin` in
  `builtins/signals.cljs`; `choose`/`wchoose` keep the vector, weight-first signature
- Rule 3/5 artefacts: grammar + `parser.js`, `completions.js`, `hover.js`,
  `builtin_meta.edn`, `docs/ai/builtins.json`; USAGE rewritten sections plus the "Random
  sequences changed in TL4" note, README rows, STRUDEL-PARITY rows and summary
- Tests: every spec vector in `core_test`/`mini_test`/`integration_test`, statistics over
  1000 cycles, `tl4-documented-examples-evaluate`, four Playwright onset-count tests. Existing
  tests migrated to the new semantics: `choose`/`wchoose` per-cycle tests moved to
  `choose-cycles`/`wchoose-cycles`, `choose-attaches-source`, `lisp-choose-attaches-source`,
  `degrade-produces-subset` (mini `?` is now deterministic) and
  `sometimes-by-multi-cycle-span` (the per-event stack lists branch by branch)
- Deferred to TL4b: `pick*`, `inhabit`, `fix`

See full spec: [PROMPTS/PHASE-TL4.md](PROMPTS/PHASE-TL4.md)

---

## Phase TL4b — Pick & Fix ✅ *delivered*

> **Milestone 1** · **Automation:** 🤖 auto

The selection and matching functions deferred from TL4.

**Key additions:**
- `pick pick-mod pick-f pick-mod-f pick-out pick-mod-out pick-restart pick-mod-restart
  pick-reset pick-mod-reset inhabit inhabit-mod` — choose patterns or functions from a vector
  (by index) or map (by name) under an index pattern
- `fix` — Tidal `fix`: apply a function to events matching a control map (AND, any-of, derived `:s`)

**Delivered:**
- `packages/core/src/repulse/core.cljs` — new `restart-join` and `reset-join` (Strudel
  `resetJoin`) and the TL4b pick block: `pick pick-mod pick-out pick-mod-out pick-restart
  pick-mod-restart pick-reset pick-mod-reset inhabit inhabit-mod pick-f pick-mod-f`
  (vector clamped or wrapped, map by name; each variant differs only in its join)
- `packages/core/src/repulse/params.cljs` — `fix` and `controls-match?`: numeric `==`, exact
  keywords/strings, any-of vectors, derived `:s` from `:bank` or a non-note `:note`
- Lisp — new `builtins/pick.cljs` (13 built-ins, curried forms for `->>`, string entries as
  mini-notation, rational-literal vs any-of handling for `fix`, errors E1–E3)
- Rule 3/5 artefacts: grammar + `parser.js`, `completions.js`, `hover.js`,
  `builtin_meta.edn`, `docs/ai/builtins.json`; USAGE "Pick" and "`fix`" subsections,
  STRUDEL-PARITY rows and summary
- Tests: every spec vector in `core_test`/`params_test`/`integration_test`,
  `tl4b-documented-examples-evaluate`, four Playwright onset-count tests

See full spec: [PROMPTS/PHASE-TL4b.md](PROMPTS/PHASE-TL4b.md)

---

## Phase TL5 — Layering, Pitch & Harmony ✅ *delivered*

> **Milestone 1** · **Automation:** 🤖 auto

Layer a pattern on itself and work with harmony musically.

**Key additions:**
- `superimpose layer echo echo-with`
- Chord-symbol parser (`"Cm7"`, `"F#7b9"`), `arp` modes, `voicing`, `root-notes`, `scale-transpose`

**Delivered:**
- Layering — `superimpose`, `layer` (variadic), `echo`/`stut` (amp × feedback^i), `echo-with`
  (Tidal `stutWith`), `stutter`, `jux-flip`, `jux-flip-by` (sides swap every cycle), `xfade`;
  generic ones in `core`, amp-scaling ones in `params`
- Harmony — chord-symbol parser (34 qualities, slash chords, did-you-mean errors), `(chord "Cm7")`,
  `voicing` (own small MIT dictionary, anchor-based voice leading, `:anchor :mode :offset`),
  `root-notes`, `scale-transpose`, `arp` (13 Tidal modes + Strudel index lists), `arp-with`,
  `rolled`/`rolled-by`; patterned `transpose` with interval strings (`"3M"`); 11 new scales
- **Breaking:** `scale` is 0-based and `scale`/`chord`/`transpose` return note keywords instead
  of Hz (so `(add 12 (scale …))` is an octave); `scale` also takes a semitone vector and
  patterned name/root. Tutorial chapter 7, README and USAGE migrated; old code: subtract 1 from
  every degree
- 16 new built-ins registered (grammar + `parser.js`, `completions.js`, `hover.js`,
  `builtin_meta.edn`, `docs/ai/builtins.json`); USAGE Music theory rewritten, new Harmony and
  Layering sections; STRUDEL-PARITY rows and summary updated
- Tests: every spec vector in `theory_test`/`core_test`/`params_test`/`integration_test`
  (including a table-driven test of all 34 chord qualities and chunk-independence of `arp`),
  `tl5-documented-examples-evaluate`, Playwright onset counts; no audio, MIDI or WASM code changed

See full spec: [PROMPTS/PHASE-TL5.md](PROMPTS/PHASE-TL5.md)

---

## Phase TL6 — Sample Slicing & Playback Control ✅ *delivered*

> **Milestone 1** · **Automation:** 🤖👂 auto + human check

Cut, rearrange and fit samples, the core of breakbeat live coding.

**Key additions:**
- `chop striate slice splice fit loop-at legato sustain speed unit accelerate loop-begin loop-end`
- `cut` choke groups in the playback path (identical in offline render)

**Delivered:**
- 14 built-ins in `repulse.params`: `chop`, `striate`, `slice`, `splice`, `fit`, `loop-at`
  (pattern level, patterned `n`/indices) and the params `speed` (alias of `rate`), `unit`,
  `accelerate`, `legato`, `sustain`, `cut`, `loop-begin`, `loop-end`
- Pure `samples/playback-plan` (unit `:c` = rate × sample ÷ cycle length, reverse via a
  cached reversed buffer, legato/sustain stop with 5 ms fade, loop region, accelerate glide)
  and `samples/cut-plan`; choke groups per audio context, order-independent
- `audio/play-event` takes `{:dur :cycle-dur}`; scheduler, EXP1 export and TEST1 harness pass
  it, so live playback and offline render behave the same. Looped samples now stop at the
  event end instead of looping forever
- Tests: params/integration/samples unit tests and `e2e/sample-slicing.spec.ts` (onsets ±1 ms,
  slice order, splice/loop-at speed, reverse, legato, cut truncation) on synthetic buffers
- `(sound …)` calls now carry their source position, so the editor highlights the sample
  while it plays, also through `chop`, `slice`, `speed` and other wrappers
- Human listen check passed (PR #167 protocol items 13–14: chopped break and rearranged break)

See full spec: [PROMPTS/PHASE-TL6.md](PROMPTS/PHASE-TL6.md)

---

## Phase TL7a — Per-Event Filters, Shape & Crush ✅ *delivered*

> **Milestone 1** · **Automation:** 🤖👂 auto + human check

Every event can carry its own filter, waveshaper and bit-crusher, patterned or driven
by signals. First of three phases split from TL7 (2026-11-10).

**Key additions:**
- Controls `lpf`/`cutoff` `resonance` `hpf` `hpq` `bpf` `bpq` `shape` `crush` `gain` `velocity`
- WASM: `Inserts` per `ActiveVoice` (allocation-free), `Biquad::lowpass`, `trigger_v3` with a fixed parameter-slot layout
- JS path (samples, `defsynth`, offline): the same inserts as native `BiquadFilterNode`/`WaveShaperNode` chains, no hand-written DSP; JS↔WASM parity test

**Delivered:**
- 10 control fns in `repulse.params` (+ `cutoff` alias in the Lisp): `lpf` `resonance` `hpf`
  `hpq` `bpf` `bpq` `shape` `crush` `gain` `velocity`; patternable, signals sampled at onset.
  Inside `defsynth` `lpf`/`hpf`/`bpf`/`gain` stay UGens
- `repulse.inserts`: the one place for clamps, defaults, shape/crush curves and Web Audio Q
  conversion; gain model `amp × gain × velocity`
- WASM: `Biquad::lowpass`, inline `Inserts` per `ActiveVoice` (lpf → hpf → bpf → crush →
  shape, built at trigger time), `trigger_v3` with the fixed 12-slot layout, amp clamp 0–2.
  The `trigger_v2` render stays bit-identical (golden fingerprint test)
- JS path: `with-inserts` builds only the stages an event uses (none without inserts) in front
  of every JS voice, sample and `defsynth` voice, with cached curves and timed disconnect
- Tests: Rust Goertzel tests (lpf/hpf/bpf/crush/shape, parity reference), `inserts_test`,
  `params_test`, `e2e/per-event-inserts.spec.ts` (filter, sweep, gain/velocity, sample lpf,
  shape, crush, node-count spy, JS↔WASM parity within 2 dB)
- Human listen check passed (filter sweep, resonance, shape, crush; PR #183 test protocol)

See full spec: [PROMPTS/PHASE-TL7a.md](PROMPTS/PHASE-TL7a.md)

---

## Phase TL7b — Reverb & Delay Sends per Orbit ✅ *delivered*

> **Milestone 1** · **Automation:** 🤖👂 auto + human check

Per-event send levels into a shared reverb and delay, grouped in 4 orbits.

**Key additions:**
- Controls `room` `size` `delay` `delay-time` `delay-feedback` `orbit`
- `app/src/repulse/orbits.cljs`: one `ConvolverNode` reverb + one feedback `DelayNode` per orbit, returning into `master-gain`
- Worklet gets 9 stereo outputs (dry + room/delay send per orbit) that feed the same orbit nodes, so the send effects exist once

**Delivered:**
- 6 control fns in `repulse.params` (`delay*` registered as `delay`): `room` `size` `delay`
  `delay-time` `delay-feedback` `orbit`; patternable, signals sampled at onset
- `repulse.orbits`: per-context orbit buses (`ConvolverNode` reverb + feedback `DelayNode`,
  output into the master gain), created on first use; last-event-wins orbit settings,
  seeded noise-burst IRs cached per 0.05 size step, `reset-orbits!` on `(stop)`;
  `orbit` outside 0–3 clamped with the warning `orbit 7 is out of range 0–3; using 3`
- WASM: `trigger_v3` slots 12–14 (room delay orbit), per-voice `Sends`, pre-allocated bus
  buffer and `process_block_buses`; the dry bus stays bit-identical to `process_block`.
  `worklet.js` writes 9 stereo outputs; the live and EXP1 offline worklets connect them
  to the orbit buses
- JS path (samples, `defsynth`, fallbacks, offline-js): `event-output` adds an output
  GainNode plus one send GainNode per level, only when an event sends
- Tests: Rust `send_tests` (bus routing, zero sends, clamps, bit-identical dry bus, no
  reallocation over 1000 blocks), `orbits_test`, `params_test`,
  `e2e/orbit-sends.spec.ts` (tail, size, echoes, no nodes for `delay 0`, independent
  orbits, patterned `room`), `e2e/orbit-sends-app.spec.ts` (WASM export tail, live worklet
  sends per orbit, warning text, `(stop)` reset)
- Marked delivered on merge at the project owner's request; the listen checks run in the
  next release test round (PR #194 test protocol)

See full spec: [PROMPTS/PHASE-TL7b.md](PROMPTS/PHASE-TL7b.md)

---

## Phase TL7c — Vowel, Envelopes & Modulators ✅ *delivered*

> **Milestone 1** · **Automation:** 🤖👂 auto + human check

The rest of the per-event control set: movement within a note and the effects native
nodes can't express.

**Key additions:**
- Filter envelopes `lp-env` … `bp-release`, pitch envelope `penv` …, `vib`/`vib-mod`
- `vowel`, `coarse` (synth voices only), `djf`, `postgain`, `nudge`, `delay-sync`
- Deferred with reasons: ADSR/`sustain`-level/`hold`, per-event `distort`/`tremolo`/
  `phaser`/`chorus`/`compressor`, `duck`, `room-lp`…, FM controls (SYN6)

**Delivered:**
- 28 control fns in `repulse.params`, registered per Rule 3; core does not clamp
- `repulse.inserts`: envelope model (`env-value`, `env-points`, `effective-depth`), shared
  with lib.rs; `pitch-params`, vowel table, `djf` folded into `lpf`/`hpf`, `nudge`,
  `trigger_v3` slots 15–40 (gate, three filter envelopes, pitch envelope, vib, vowel,
  coarse, postgain)
- WASM: `EnvSpec`, control-rate (16 samples) cutoff and pitch modulation with
  `Biquad::set_coeffs`, `VowelBank` (inline array), `coarse` sample-and-hold, `postgain`;
  `Voice::tick` takes a pitch multiplier; the unmodulated path stays bit-identical
- JS path: envelopes as `AudioParam` automation (exponential ramps on `frequency`,
  linear ramps on `detune`), vowel as a five-band-pass sub-graph, vibrato LFO on
  `detune` (oscillators and sample sources via a new `:on-source` hook), one console
  warning for `coarse`
- `delay-sync` in `orbits/orbit-settings` (cycles × cycle length, overrides `delay-time`)
- Tests: Rust `tl7c_tests` (envelope breakpoints, filter/pitch envelopes, release at the
  gate, vibrato range, vowel formants, coarse aliasing, postgain, bit-identity, pinned
  `ENV_PARITY_DB`), `inserts_test`, `orbits_test`, `params_test`,
  `e2e/tl7c-envelopes.spec.ts` (JS↔WASM envelope parity within 3 dB, release, `penv` on
  a voice and a sample, vowel, `djf`, `postgain`, `nudge`, `delay-sync`)
- Marked delivered on merge at the project owner's request; the listen check runs in the
  next release test round (PR #208 test protocol, tests 1–9)

See full spec: [PROMPTS/PHASE-TL7c.md](PROMPTS/PHASE-TL7c.md)

---

## Phase KIT1 — High-Quality Drum Kits ✅ *delivered*

> **Milestone 1** · **Automation:** 🤖👂 auto + human check

Studio-quality multisampled drum kits with velocity layers and round-robin, from
openly licensed sources only (CC0 / CC-BY / CC-BY-SA; no proprietary Roland module samples).

**Key additions:**
- Layered banks: manifest entries with velocity layers and takes (backwards compatible)
- `velocity` picks the recording layer on layered banks; round-robin without repeats,
  seeded by onset; hat choke
- `JazzKit` (Virtuosity Drums, CC0) and `StudioKit` (DRSKit, CC-BY 4.0), selected with
  `(bank :JazzKit)` — no new built-in

**Delivered (PRs #223, #225; listen check passed 2026-11-24):**
- `repulse.kits`: pure manifest parse/validate, `pick-layer`, `layer-scale`, `pick-take`
- `samples.cljs`: `repulse-kit/1` manifest entries, layered playback, `kit-names`, a kits
  section in `sample-banks`, `preload-kit!`; hat choke (closed hat cuts open hat)
- Layered banks play via bare keywords and `:note` maps; `sound` picks a fixed take;
  round-robin seeded by onset
- `scripts/kits/build-kit.mjs`; `JazzKit` (Virtuosity Drums, CC0) and `StudioKit`
  (DRSKit, CC-BY 4.0) in `app/public/kits`, selected with `(bank :JazzKit)`
- Unit and e2e tests, USAGE "Drum kits" docs
- Listen check passed (project owner, 2026-11-24): both kits ship

See full spec: [PROMPTS/PHASE-KIT1.md](PROMPTS/PHASE-KIT1.md)

---

## Phase SONG1 — Sections, Song Form & Full-Song Render ✅ *delivered*

> **Milestone 2** · **Automation:** 🤖 auto

Songs with a beginning and an end: tracks defined top to bottom, one arrangement block
at the bottom with named sections.

**Key additions:**
- `song` / `section` form: named sections with bar lengths and per-section track selection
- Song position in the scheduler; end behaviour `:stop` / `:loop`; `(play-from :section)`
- `(export :song)`: real-time capture of the master output, so the WAV sounds exactly like playback; progress in the context panel
- `arrange` and `play-scenes` keep working unchanged

**Delivered:**
- Pure song model in `repulse.song` (core): `make-section`, `make-song` (fuzzy-matched unknown
  tracks, `:all` resolved to the tracks above the song), bar/section queries, `wrap-bar`,
  `position-after-reeval`, `song-status` and `song-onsets` — tracks queried in song time, mute
  always wins; shared by the scheduler and the TEST1 harness
- `section` (Lisp layer, `& more` kept for SONG2), `song` and `play-from` built-ins; `track` now
  only collects during evaluation and `repulse.song-transport` activates the buffer
  all-or-nothing afterwards — without `song`, tracks play exactly as before; AI `eval_preview`
  stays silent; snippet previews ignore `song`
- Scheduler song mode: lazy origin on the next whole bar, `:end :stop` stops 2 s after the last
  bar (`song finished`), `:end :loop`, re-evaluation keeps the bar (or jumps to the last
  section's start), `play-from` relocates live or restarts the last song after `(stop)`
- `(export :song [:tail s])`: pass-through `repulse-recorder` AudioWorklet after a new
  `master-tap` (end of the master FX chain), trimmed by audio-clock frames, 16-bit WAV at the
  context's sample rate; `(stop)` cancels; WAV encoder extracted unchanged into `repulse.wav`
- Context panel `▶ chorus · bar 13/24`, `● REC x / y s`, `(not in :outro)`; timeline draws
  resting tracks as muted; grammar, completions, hover (incl. a new `export` entry),
  `builtin_meta.edn`, AI docs; USAGE "Writing a song", README
- Tests: every DoD vector in `song_test`, `song_transport_test`, `wav_test`, `integration_test`;
  Playwright `songEvents` vectors and a real-`AudioContext` capture (frame count, WASM backend,
  saw harmonics via Goertzel); CI `browser-audio` job now builds WASM

See full spec: [PROMPTS/PHASE-SONG1.md](PROMPTS/PHASE-SONG1.md)

---

## Phase SONG2 — Song-Time Automation & Transitions ✅ *delivered*

> **Milestone 2** · **Automation:** 🤖 auto

Parameters that follow curves over the song timeline, plus fills and drops at section ends.

**Key additions:**
- `(automate :track :param curve [:bars [a b]] [:op :set|:mul|:add])` inside `section`: a constant, `(ramp :linear|:exp|:sine from to)` or a TL2 signal in section-local time
- `(fill :track bars pattern|:_)`: replaces, adds or silences a track in the last bars of a section; risers and drops are recipes, not built-ins
- Evaluated per event inside `song-onsets`, so seeking, loops, re-evaluation, every export and the MIDI file give the same values; `tween` is unchanged

**Delivered:**
- Pure core model in `repulse.song`: `make-ramp`, `make-automation`, `make-fill`, a 4-arity `make-section`
  (items validated against the section length), `make-song` item track checks with fuzzy hints and
  `:item-source`, absolute lane/fill ranges, `ramp-value`, `sample-at`, `curve-value`, `automate-value`,
  `automation-value`, `fill-at`
- `song-onsets` applies fills (replace / add / silence a track in the last bars) and automation lanes per
  event in song time, so the scheduler, `play-from`, `:end :loop`, re-evaluation, `(export :song)`,
  `(export :stems)`, MIDI export and the TEST1 harness all agree; songs without items take the old path
- Lisp built-ins `ramp`, `automate`, `fill` and `section` items, every error with a source range;
  `register-song!` prefers the item's source; the song output line gains `N automations · N fills`
- Grammar, completions, `builtin_meta.edn`, AI docs; USAGE "Automation", "Fills, drops and risers",
  `tween` vs `automate`
- Tests: reference vectors R1–R14 (`song_test`), R15 (`offline_render_test`), R16 (`song_transport_test`),
  Lisp argument errors (`integration_test`), R17 via `songEvents` (`e2e/song.spec.ts`)

See full spec: [PROMPTS/PHASE-SONG2.md](PROMPTS/PHASE-SONG2.md)

---

## Phase SONG3 — Editor Navigation: Outline & Go-to-Definition ✅ *delivered*

> **Milestone 2** · **Automation:** 🤖 auto

Make define-before-use songs navigable: the arrangement sits at the bottom, one click
away from every definition.

**Key additions:**
- Pure outline extraction of `def defn defsynth track song section` (tolerates invalid code)
- Outline panel with click-to-jump and current-entry highlight
- Cmd/Ctrl-click go-to-definition for symbols and track keywords, with "back"

**Delivered:**
- `repulse.outline` (pure): `extract` over the Lezer tree (def/defn/defsynth/track/song with
  sections, bars and tracks; `:partial?` on syntax errors), `entry-at`, `definition-for` (last
  binding wins), `song-bars`, `playing-section` (SONG1 song + bar → outline section index)
- `repulse.ui.goto`: Cmd/Ctrl-click and F12 go-to-definition, Shift+F12 back (50-deep jump
  stack), shared reveal/flash decoration; installed only in the main editor, never the embed
- `repulse.ui.outline-panel`: 192 px left column (28 px rail, state in `localStorage`,
  `Cmd/Ctrl-Shift-O`), cursor-inside and playing-section highlights with progress line,
  muted/audible track glyphs, `~ partial` tag, key-hint footer, empty state; HTML-string
  rendering with escaped names, repainted on the scheduler-state watch
- Spike: a node unit test can load `parser.js`, so extraction is covered by `outline_test` in
  `npm test` (no harness fallback needed); hover underline while Mod is held was skipped
- Playwright `e2e/outline.spec.ts` against the real app page (`playwright.config.ts` now also
  compiles `app`); `window.__REPULSE_EDITOR__` exposes the editor view for tests
- Docs: USAGE "Outline & go-to-definition"

See full spec: [PROMPTS/PHASE-SONG3.md](PROMPTS/PHASE-SONG3.md)

---

## Phase SONG4 — Multi-Buffer Projects ✅ *delivered*

> **Milestone 2** · **Automation:** 🤖 auto

Projects with several named buffers; a one-file song is a project with only `main`.

**Key additions:**
- Buffer tabs; one `main` buffer; `(use :drums :bass)` evaluates buffers top to bottom (cycle detection)
- Project-wide duplicate-track check and buffer-aware error locations
- Session schema v3 with migration from v2; outline/go-to-definition across buffers

**Delivered:**
- `(use :buffer …)`: depth-first, argument-order evaluation of other buffers in one shared
  environment, each buffer at most once per evaluation; cycle, unknown-buffer (with typo hint)
  and argument errors; only active inside a project evaluation (`repulse.project-eval`)
- Global source offsets: `eval-string` takes `{:offset n}` (reader `shift-sources`); each buffer
  gets an offset base so errors, event highlights and the project-wide duplicate-track check
  (`already defined in buffer :drums`) map back to the right buffer; an error in a used buffer
  switches to its tab and shows `Error in :drums: …`
- `repulse.project` (pure model: add/rename/remove/switch, offset bases, `.repulse` EDN
  export/import with exact validation errors) and `repulse.ui.buffers` (one `EditorView`, one
  `EditorState` per buffer, tab bar with `+`, rename on double-click, `×`, export/import);
  Alt+Enter, the play button and slider re-evaluation evaluate the project from `main`
- Session v3 (`:main :active :buffers`) with v2/legacy migration; `#v3:` share links (`#v2:`/`#v1:`
  still load) with a 64 000-character limit and a clear error instead of a broken link
- Cross-buffer go-to-definition (`outline/project-definition`); the jump stack stores
  `{:buffer :pos}` so Shift+F12 switches back
- Tests: lisp L1–L3, `project_test` P1–P7, `project_eval_test` E1–E8, session S1–S5, outline
  O1, Playwright `e2e/buffers.spec.ts` W1–W8; docs: USAGE "Projects & buffers"

See full spec: [PROMPTS/PHASE-SONG4.md](PROMPTS/PHASE-SONG4.md)

---

## Phase WS1 — Inspector Column & Status Head ✅ *delivered*

> **Milestone 2** · **Automation:** 🤖 auto

The workspace from Claude Design's *Outline Panel v2*: the right context panel goes away.

**Key additions:**
- Status head in the outline column: editable BPM, a song progress bar (click a section to cue it), latency
- Inspector column (only open while something is selected): track params + fx chain, section, def preview
- Click selects + highlights instead of moving the cursor; ⇧-click multi-selects tracks; Esc closes

**Delivered:**
- The right context panel is gone (`repulse.ui.context-panel` deleted): status → status head,
  TRACKS → track inspector, FX → the outline's `fx` group, MIDI / buses / sources → a collapsible
  `session` block above the outline footer (`repulse:outline-session-open`), BINDINGS dropped
- `repulse.ui.status-head`: editable BPM (Enter/blur commit, Esc cancel, 40–300 integers only,
  ↑↓ ±1 / ⇧↑↓ ±10 via `audio/set-bpm!`), bank + `wasm`/`js` badges, a song progress bar with one
  segment per section (click = `song-transport/cue-bar!`, next-bar cue), `latency x.x ms` or the
  REC text; no cpu figure
- `repulse.ui.inspector` (220 px, resizable 180–380 px, `repulse:inspector-width`): track (M/S,
  `live`/`muted`/`solo`/`rests in :x`, param sliders, fx chain), multi-track, section (bar strip,
  `▶ cue`, tracks with M/S + amp), def/defn/synth (`highlightCode` preview + `Used by …`) and fx
  blocks; custom pointer/keyboard sliders (⇧ = 10× finer / ten steps) through the existing
  `*-patch-and-eval!` write-back
- Selection model: `data-id` rows (`track::bass`, `section:1`, `fx`, `fx:0`, …), click / ⇧-click /
  Esc / F12 via a `Prec.highest` keymap that falls through when nothing is selected; the cursor
  never moves on click; `repulse.ui.selection-highlight` tints the selected lines and adds a gutter
  bar; `repulse.outline` gains the `:fx` kind, `:refs` and `used-by`
- One undo step per drag: `eval-orchestrator/begin-slider-drag!` / `end-slider-drag!` keep
  intermediate patches out of history and replay the net change as one isolated event
- Pure, unit-tested namespaces `slider-model`, `status-model`, `selection`, `inspector-model`
  (+ outline and `cue-bar!` tests); Playwright `e2e/workspace.spec.ts` (13 tests) and the SONG3
  row-click test rewritten to the selection behaviour; docs: USAGE "Status head and inspector"

See full spec: [PROMPTS/PHASE-WS1.md](PROMPTS/PHASE-WS1.md)

---

## Phase WS2 — `(master …)` Form & Master FX Group ✅ *delivered*

> **Milestone 2** · **Automation:** 🤖 auto

Global effects get a home in the code and in the outline.

**Key additions:**
- New built-in `master` grouping the global `(fx …)` chain; top-level `(fx …)` keeps working
- Outline `master` group and an inspector block with write-back sliders

**Delivered:**
- `master` is a special form in `repulse.lisp.eval` (checks only the `fx` head symbol; children
  run in source order). The app hook `:*master-fn*` (`repulse.env.builtins.fx/run-master!`)
  allows one `master` per evaluation / project, returns `"=> master: <n> fx"` and counts loose
  top-level `(fx …)` for a once-per-page-load console hint. Errors: non-`(fx …)` child,
  per-track `(fx … pat)` child, second master (per buffer / per project)
- `(song …)` followed by `(master …)` still prints the song summary
  (`eval-orchestrator/evaluate*` reports the song registered in the run)
- `repulse.outline` gains the `:master` kind with `:fx` children; selection ids `master` /
  `master:<i>`; the outline lists a `master fx N` group last behind a divider; the inspector
  shows all global effects (group) or one (child) with kind colour `#6f9bd8`
- Slider write-back is scoped to the selected `(fx …)` form: new pure
  `lisp-patcher/fx-form-range`, `fx-param-edit`, `fx-keyword-param-edit`; the inspector passes the
  form offset as `data-at` (stale offsets write nothing). This also fixes WS1's loose `fx` group
  patching a same-named per-track effect
- Language surface: grammar `BuiltinName`, completion, hover doc, `builtin_meta.edn`,
  `docs/ai/builtins.json`; test handle `__REPULSE_APP__.fxParam`
- Tests: E1–E4, F1–F7, P1–P8, O1–O3, S1–S5 (CLJS, 531 total) and `e2e/master.spec.ts`;
  docs: USAGE "master — the global chain in one block", README Effects bullet

See full spec: [PROMPTS/PHASE-WS2.md](PROMPTS/PHASE-WS2.md)

---

## Phase WS3 — Inline Sliders in Code ✅ *delivered*

> **Milestone 2** · **Automation:** 🤖 auto

`(slider v min max)` evaluates to `v` and is drawn as a draggable widget in the editor.

**Key additions:**
- Drag writes the value back into the code (⇧ = fine); the cursor inside shows raw text
- ⌘K S wraps or unwraps a number, with the range guessed from the param name (log for freq)

**Delivered:**
- New built-in `slider` (`repulse.lisp.builtins.slider/make-slider-fn`): evaluates to its value
  (a JS number, rationals accepted), clamped to `[min, max]`; optional `:log` / `:lin`; seven
  exact eval-error texts (arity, value/min/max not a number, min ≥ max, bad scale, `:log` with
  min ≤ 0). The app env installs a variant that records clamp warnings
  (`repulse.env.builtins/eval-warnings`); `evaluate*` appends `Warning: …` to the output line and
  sets warning diagnostics (kept when the unknown-sound report adds its own)
- Editor widget `repulse.ui.inline-slider` (main app only): a `StateField` replaces each
  well-formed single-line `(slider …)` with a 70×15 `WidgetType` bar (shadow `defclass`) unless a
  selection touches it; drag = 140 px full range, ⇧ = 10× finer with a `×0.1` tag, log scale when
  min > 0 and max/min ≥ 100; each move patches the value literal and re-evaluates through
  `eval-orchestrator/inline-slider-patch-and-eval!` (150 ms debounce), one undo step per drag;
  double-click selects the value
- **⌘K S / Ctrl-K S** (`"Mod-k s"`) wraps the number under the cursor with a range from the param
  name (amp 0–1, pan −1–1, decay 0–2, freq 20–20000, bpm 40–300, else 0–1, widened to include the
  literal) or unwraps the slider under the cursor; inspector track param rows get a `≋` toggle
  (cyan when the param is an inline slider)
- `lisp-patcher` learns `find-slider-forms`, `slider-form-at`, `visible-sliders`,
  `slider-toggle-edit`, and its track/fx numeric finders look through `(slider NUMBER …)`
  (inspector and fx write-backs land in the slider's value, clamped to its range);
  `slider-model` gains the pure inline mapping/formatting helpers
- Language surface: grammar, completion, hover doc, `builtin_meta.edn`, `docs/ai/builtins.json`.
  Tests: E1–E16, M1–M9, P1–P12 (CLJS) and `e2e/inline-slider.spec.ts` (11 Playwright tests);
  docs: USAGE "Inline sliders — slider" + key row + inspector `≋`, README bullet

See full spec: [PROMPTS/PHASE-WS3.md](PROMPTS/PHASE-WS3.md)

---

## Phase WS4 — AI Assistant Rail ✅ *delivered*

> **Milestone 2** · **Automation:** 🤖 auto

The assistant moves from the editor column to a 28 px right rail with a 300 px panel.

**Key additions:**
- Rail toggle (⌘I) replaces the `ai` nav button; the open state persists
- Working-state animation (pulsing dots, sweep on the input); the selection is sent as context

**Delivered:**
- `#ai-panel` is now a 300 px column and `#ai-rail` a 28 px button, both direct children of
  `.app-shell` (after `.workbench`); the `ai` nav button and its CSS are gone. Open/closed is
  stored in `localStorage["repulse:ai:panel-open"]` (`"1"`/`"0"`, default closed).
- ⌘I / Ctrl+I: a `Prec.high` `Mod-i` keymap (`assistant-panel/extension`, added to the main editor
  in `app.cljs`) plus a document `keydown` listener for everywhere else, toggling exactly once;
  opening focuses `#ai-input`, closing from the panel refocuses the editor.
- Working state: `#ai-working` (three `ai-dot-pulse` dots + "thinking"), `.ai-sweep` on the busy
  input row, `working…` placeholder, rail `busy` dot only while the panel is closed;
  reduced-motion disables the animations.
- Context: new pure `repulse.ai.context` (`resolve-context`, `chip-text`, `prompt-block`) — the WS1
  selection, else the outline entry under the cursor — shown as the `ctx …` chip (updated in
  place via `add-watch`) and appended to the system prompt through the additive
  `system-prompt/focus-fn` hook; source text only with "Share editor code with AI" on.
- Tests: K1–K12 (+ master/fx) in `repulse.ai.context-test`; `e2e/ai-rail.spec.ts` (T1–T10) with a
  mocked `/api/ai-stream` and `/api/ai-models`. Docs: USAGE "The AI rail". No providers, tool
  calling, budgets or guard changes.

See full spec: [PROMPTS/PHASE-WS4.md](PROMPTS/PHASE-WS4.md)

---

## Phase WS5 — Code Is the Source of Truth: Track Reconciliation, `:mute` & `:solo` ✅ *delivered*

> **Milestone 2** · **Automation:** 🤖 auto

After Alt+Enter, what plays is exactly what the code says: tracks whose code is gone stop,
and mute/solo live in the code instead of hidden dashboard state.

**Key additions:**
- Whole-code evaluations reconcile: undeclared tracks (including the anonymous `:_`) retire
  with a short gain ramp via `audio/retire-track!`; errors and command-bar evaluations change nothing
- `(track :name pattern :mute)` / `:solo` flags (multi-solo); inspector buttons and command-bar
  `mute!`/`unmute!`/`solo!` patch the code through `lisp-patcher/track-flag-edit`
- A bare pattern no longer stops the named tracks; it plays as `:_` alongside them
- Session `:muted` is migrated into `:mute` flags on load and no longer saved; `pending-mutes` removed

**Delivered:**
- New pure `repulse.tracks-model` (`parse-flags`, `muted-set`, `plan`): `evaluate-project!` and the
  embed's `evaluate-whole!` pass `:reconcile? true`; after a successful evaluation every scheduled
  track that is not declared (named tracks across all buffers, plus `:_` for a final bare
  pattern / event map / legacy hot-swap) is retired, `:__*` preview tracks excepted, and
  `scheduler-state :muted` is rebuilt from the flags. A declare-nothing buffer (only `def`s,
  `(bpm …)`, comments; a trailing `(def …)` no longer plays) stops with `nothing to play`.
  Errors and command-bar / tap / `upd` / snippet evaluations retire nothing (amended by
  PR #190: `upd` / F9 in a single-buffer project reconciles like Alt+Enter).
- `audio/retire-track!`: leaves `:tracks`/`:muted` at once, ramps the track GainNode to 0
  (50 ms → 80 ms after the evaluation), then disconnects it and destroys its FX; `play-track!`
  inside the ramp revives it; `stop!` once nothing is left. A bare pattern no longer calls
  `stop!` — `:_` plays next to the named tracks and the cycle keeps running.
- `(track :name pat & flags)` with `:mute` / `:solo` (fuzzy `did you mean :mute?`, underlined);
  inspector M/S, the track-panel buttons and command-bar `mute!`/`unmute!`/`solo!` patch the code
  through `lisp-patcher/track-flag-edit` (any buffer, one undo step) via
  `eval-orchestrator/track-flag-patch-and-eval!`; in the buffer the commands are eval errors.
  `:_` buttons are disabled. `audio/mute-track!`/`unmute-track!`/`solo-track!` are removed.
- Sessions, `#v3:` links, snapshots and history no longer store `:muted`;
  `session/migrate-muted` writes a legacy list into `:mute` flags on load/restore.
  `pending-mutes` / `:set-pending-mutes!` are gone; history blobs hash differently from before.
- Tests: `tracks-model-test`, `track-flag-edit` / `find-track-form` and `migrate-muted` cases,
  updated `history_test` canonical text, `inspector-model` flags; `e2e/code-truth.spec.ts`
  (15 real-app tests incl. the gain-ramp and project-mode checks). Docs: USAGE "What plays is
  what the code says", "Mute and solo live in the code", README feature line.

See full spec: [PROMPTS/PHASE-WS5.md](PROMPTS/PHASE-WS5.md)

---

## Phase WS6 — Runtime-Aware Outline: What You Hear Is What You See ✅ *delivered*

> **Milestone 2** · **Automation:** 🤖 auto

The outline shows the union of the code and the scheduler: every track row carries its run
state, and audible tracks that the active buffer doesn't declare get their own rows. The code
is never changed.

**Key additions:**
- Track rows outside a song show `•` playing, `■` muted or dimmed `ol-off` "not running", so
  `(clear!)`, `(clear! :a)` and `(stop)` are visible instead of leaving the outline unchanged
- A *running* group after the master group lists command-bar tracks (`not in code`), the
  anonymous `:_` (`anonymous`) and tracks of other project buffers (buffer name, click jumps there)
- New pure `repulse.ui.outline-model` (`track-state`, `running-rows`) with unit tests;
  `outline-panel` render + `goto/goto-entry-in-buffer!`; no new built-ins

**Delivered:**
- `repulse.ui.outline-model` (`track-state`, `running-rows`, reference-vector unit tests in
  `outline_model_test.cljs`, registered in the test runner)
- Track rows outside a song: `•` / `■` / `ol-off` + `title="not running"`; the song section logic
  is unchanged; `ol-off` now dims name, kind and line number
- Running group after the master group (divider + `running` header with count); origins
  `not in code`, `anonymous` and other-buffer name; not selectable (no `data-id`); shown even
  when the active buffer has no entries
- `outline-panel/other-tracks-fn` (set in `app.cljs`, parses memoised per buffer code), a
  `goto-buffer` click via the new `goto/goto-entry-in-buffer!` (Shift+F12 returns)
- `e2e/outline-runtime.spec.ts` (6 real-app tests); docs: USAGE "Outline & go-to-definition"

See full spec: [PROMPTS/PHASE-WS6.md](PROMPTS/PHASE-WS6.md)

---

## Phase VIZ1 — Honest Track Visuals & In-Code Visualizers 📋 *planned*

> **Milestone 2** · **Automation:** 🤖👂 auto + human watch-and-listen check

The track panel shows the exact pattern events or the track's real audio, timed by the
heard clock, and five Strudel-style built-ins draw a live view of a track under its form
in the code.

**Key additions:**
- Panel modes `punch roll scope spec level` replace the synthesized `wave spec loud beat
  seg`; pure `repulse.ui.viz-model` (heard cycle, window, real pitch rows via a shared
  `audio/event-hz`, drum lanes) and a shared `repulse.ui.viz-draw` renderer
- Per-track audio: a JS `tap` + `AnalyserNode` per track for JS voices, and 16 meter slots
  inside the WASM `AudioEngine` (`meter_snapshot`, `trigger_v3` params slot 15), read via
  ping-pong transferable buffers
- Built-ins `pianoroll`, `punchcard`, `spiral`, `scope`, `spectrum` (`(pianoroll pat)`,
  `(pianoroll {:cycles 2} pat)`), shown inline by a CodeMirror block widget
  (`repulse.ui.inline-viz`); warning when a combinator wraps the viz and drops it

**Implemented (2026-11-24) — not delivered until the watch-and-listen check (🤖👂) has passed:**
- Track panel (`repulse.ui.timeline`): modes `punch roll scope spec level`; the synthesized
  `wave spec loud beat seg` modes, `energy-curve`, `value-pitch` and the wall-clock `phase`
  are gone. One animation loop (`start-viz-raf!`) draws the panel and every visible inline
  canvas; event queries are cached per track and integer cycle window.
- Pure model `repulse.ui.viz-model` (heard cycle, windows, event layout with real MIDI rows
  from `voices/played-hz` — shared with MIDI out —, drum lanes, opacity from `amp`, option
  validation with exact texts, scope trigger, `song-resting-tracks`) and the shared renderer
  `repulse.ui.viz-draw` (six views, plain-CLJS radix-2 FFT). `audio/heard-cycle-pos` = cycle
  at `currentTime − outputLatency`; song mode follows the wrapped song bar.
- Per-track audio: a `tap` GainNode + `AnalyserNode` per track for JS voices (rewired with
  the track FX chain); 16 meter slots in the WASM engine (`meter_next`, `meter_snapshot`,
  rings of 2048 samples, peaks decaying 20 dB/s, allocation-free), ping-pong transferable
  buffers ≤ 30×/s while an audio view is visible; `audio/track-audio` sums both.
  Deviation from the spec: the slot travels as a `meter` field on every trigger message
  (the worklet calls `meter_next` before the trigger) instead of `trigger_v3` slot 44, so
  bare-keyword `trigger` and `trigger_v2` events are metered too without padding slots.
- Built-ins `pianoroll punchcard spiral scope spectrum` (`env/builtins/viz.cljs`, also in the
  TEST1 harness env), `track` warnings (viz dropped, at most 3), inline block widgets
  (`repulse.ui.inline-viz`, main app only).
- Tests: `viz_model_test` (all spec reference vectors), 6 Rust tests (`viz1_tests.rs`: slot
  isolation, unmetered voices, ring order, stop, no allocation / no growth),
  `e2e/viz.spec.ts` (9 tests: events unchanged, pianoroll rows, punchcard lanes, per-track
  scope for WASM and JS voices, muted/silent flat, tempo 60 vs 180 BPM, song dimming, exact
  warning and error texts, panel modes).
- Review follow-ups (2026-11-27): sharp, unstretched panel text (canvas sized to its box ×
  `devicePixelRatio`, 32 px per track instead of clipped rows); song playhead held at bar 0
  until the song is heard; `×` on the track panel and the frequency analyser with
  `+ track viz` / `+ spectrum` restore buttons in the status bar (`repulse.ui.panels`,
  remembered in `localStorage`); muted track forms greyed out in the editor
  (`repulse.ui.muted-tracks`); toolbar no longer rebuilt every tick (clicks were lost);
  flaky `per-event-inserts` hat-onset threshold fixed. `e2e/viz.spec.ts` now 11 tests.

See full spec: [PROMPTS/PHASE-VIZ1.md](PROMPTS/PHASE-VIZ1.md)

---

## Phase DEMO1 — Song Demos: Real Music That Shows Everything 📋 *planned*

> **Milestone 2** · **Automation:** 🤖👂 auto + human check

Ten complete song demos (1½–3 min, intro to ending) written with real harmony, which
together show at least half of what REPuLse can do; the nine genre sketches stay as starters.

**Key additions:**
- `demo-templates` gains `:kind :song|:sketch`, `:key`, `:idea`, `:first-visit` and
  `:buffers` (project demos); `(demo)` lists songs and sketches separately
- Songs `:nocturne` (ii–V–I, tritone subs), `:anthem` (pop form, ♭VI–♭VII, key change up),
  `:canon` (ground bass, 3-voice canon), `:bossa` (line cliché), `:blues` (12-bar),
  `:cinema` (chromatic mediants, Picardy third), `:aurora` (generative Lydian),
  `:lofi` (sample chops, borrowed iv), `:odyssey` (7/8, 5/4, quartal), `:sunrise`
  (4-buffer trance project); each with `;; Theory:` / `;; Listen for:` / `;; Form:` lines
- Coverage made measurable: ≥ 55 % of the 336 musical built-ins (today 18 %) with
  per-category floors, `docs/DEMO-COVERAGE.md` via `npm run gen:demo-coverage`
- `e2e/demos.spec.ts` checks the harmony on real events (key change +2, canon offset,
  12-bar roots, Picardy third, 7/8 grid, no repeats in `:aurora`) and the levels (no clip,
  ±4 dB RMS); owner listen check before delivery

**Implemented (2026-12-04) — not delivered until the owner's listen check (🤖👂) has passed:**
- Ten song demos as plain `.lisp` files in `app/src/repulse/content/songs/` (inlined with
  `shadow.resource`): `:nocturne` (2:13), `:anthem` (2:40), `:canon` (2:12), `:bossa` (1:51),
  `:blues` (2:05), `:cinema` (2:17), `:aurora` (loops), `:lofi` (1:45), `:odyssey` (1:43) and
  the four-buffer project `:sunrise` (2:47). Each is a `song` with `;; Theory:` /
  `;; Listen for:` / `;; Form:` / `;; Shows:` lines. Templates carry `:kind :title :key :idea`,
  `:first-visit` (`:anthem :bossa :lofi :house :techno`) and `:code` or `:buffers`.
- `(demo)` lists `songs: … · sketches: …`; `(demo :sunrise)` replaces the project through
  hooks wired from `app.cljs` (`repulse.content.demos/project-fns`) and evaluates it from
  `main`; a one-buffer demo replaces a multi-buffer project with a single `main`.
- Coverage: the demos use 200 of 353 musical built-ins (56.7 %); `demos_test` enforces D-C1
  and the per-category floors D-C2; `npm run gen:demo-coverage` writes
  `docs/DEMO-COVERAGE.md`. D-M1/D-M2 check the template shape, headers and line limits;
  a new test keeps `def`/`defn` names from shadowing built-ins.
- `e2e/demos.spec.ts`: D-H1–D-H9 on real events (TEST1 harness, which now evaluates per-track
  `fx`, `bank` and stubs `use`), D-L1 levels through the offline export path
  (`offline_render` jobs accept `:from-bar`/`:to-bar`; test hook `renderSongWindow`), D-L2
  project loading. Reference levels on the current master chain: −18.3 … −24.4 dBFS RMS,
  peaks ≤ −3.7 dBFS; re-run D-L1 and re-balance when MST1 lands.
- Deviations from the spec: KIT1's sampled kits are not on `dev`, so `:anthem` uses the synth
  kit shaped with `tune`/`gain` (`bank` appears per-event in `:lofi`); FM voices do not glide,
  so `:bossa`'s glide is on the `:reed` counter-line; `:anthem` has an 8-bar second pre-chorus
  so all three choruses start on the same bar of the 8-bar cycle; `:lofi` chops Dirt-Samples
  `breaks125`; `:canon`'s bass doubles `:pizz` with bowed `:strings` (pizz alone is too quiet);
  automations write `:lpf`, not its alias `:cutoff` (an `(automate … :cutoff …)` lane writes a
  key the audio layer does not read); `defsynth` voices are levelled with `gain` (they ignore
  `amp`).
- Listen check: open — answers go here.

See full spec: [PROMPTS/PHASE-DEMO1.md](PROMPTS/PHASE-DEMO1.md)

---

## Phase LIVE1 — Companion Bridge: Ableton Link & OSC 📋 *planned*

> **Milestone 3** · **Automation:** 🧑 human-in-loop

A small local helper app so REPuLse can sync with DAWs and drive other tools.

**Key additions:**
- Localhost WebSocket bridge with Ableton Link (tempo, phase, start/stop) and OSC UDP send
- `osc-out` with timestamped OSC bundles; connection status in the context panel
- REPuLse stays fully usable without the bridge

See full spec: [PROMPTS/PHASE-LIVE1.md](PROMPTS/PHASE-LIVE1.md)

---

## Phase LIVE2 — Latency Compensation, Nudge & Per-Track Outputs 📋 *planned*

> **Milestone 3** · **Automation:** 🧑 human-in-loop

Sit tight with external gear and route tracks to separate outputs where browsers allow.

**Key additions:**
- Per-path offsets (audio, MIDI, clock, OSC/Link), live nudge (key/command/MIDI CC), calibration helper
- Per-track output routing on multi-channel devices with clear fallback; latency readout

See full spec: [PROMPTS/PHASE-LIVE2.md](PROMPTS/PHASE-LIVE2.md)

---

## Phase EXP1 — Export Parity: Offline Render with WASM Voices & FX ✅ *delivered*

> **Milestone 4** · **Automation:** 🤖 auto

Offline export that sounds exactly like playback, faster than real time.

**Key additions:**
- WASM worklet loaded into the `OfflineAudioContext` (today `play-event` falls back to JS sines offline)
- Per-track and global FX chains rebuilt offline from cloned plugins and their current params, incl. plugin worklets
- `(export n)`, `(export :track)` and `(export :song)` use it; fallback to SONG1 real-time capture, never to sines

**Delivered:**
- New `repulse.offline-render` (`fx-plan`, `render!`): an `OfflineAudioContext` at the live
  device sample rate with a 0.25 s trimmed pre-roll, master gain → global FX chain →
  destination, per-track FX chains → master, and the WASM worklet (`init-offline-worklet!`,
  `sync`/`synced` message) — so FM, Karplus-Strong, saw and drum voices and every effect render
  offline. Sample voices are awaited before rendering starts.
- `audio/play-event` looks up a graph registered per `OfflineAudioContext` (`WeakMap`) and then
  takes exactly the real-time branches, including the "WASM only into master gain" rule
  (decision E1); unregistered offline contexts (TEST1 `"offline-js"` harness) are unchanged.
  Shared helpers `export-frames`, `tween-state-for`, `rearm-tweens`, `resolve-tweens`.
- Plugins are rebuilt like per-track FX (`fx/instantiate-plugin`), re-`init`ed with an offline
  host, then `getParams` → `setParam` plus the `(fx …)` parameter log (`fx/param-log`); visual
  plugins are skipped. Optional `ready()` protocol method on `bitcrusher`, `dattorro-reverb` and
  `cab`.
- `(export n)`, `(export :track)` and `(export :song [:tail s])` start after evaluation and
  render offline (`… (offline)`); `(export :song … :realtime)` keeps the SONG1 capture. If the
  offline path can't start (worklet/WASM load, buses, plugin without `getParams`), the output
  says `offline render unavailable (<reason>) — capturing in real time instead…` and the
  capture runs instead (a synthetic one-section song for `(export n)`).
- Tweens are re-armed to the export's bar 0 in both paths, so exports are reproducible;
  `export-running?` guards one export at a time.
- Tests: `offline-render-test` + fx/song-transport unit tests; `e2e/export-parity.spec.ts`
  (length, FM sidebands, KS harmonics, track reverb tail, master delay echo, bitcrusher /
  dattorro worklets, offline vs real-time song within 1 dB, fallback, `:realtime`, visualisers,
  tween reproducibility within 0.1 dB).

See full spec: [PROMPTS/PHASE-EXP1.md](PROMPTS/PHASE-EXP1.md)

---

## Phase SK1 — Stem Export & Full-Song MIDI Export ✅ *delivered*

> **Milestone 4** · **Automation:** 🤖 auto

Hand a song to a DAW: one WAV per track and one multi-track MIDI file.

**Key additions:**
- Fix `midi-export` (events from every cycle are currently stacked on cycle 0)
- Stems for the full song length with identical frame counts, rendered through the EXP1 offline path (WASM voices + FX)
- Format-1 MIDI with one track per REPuLse track, velocity, tempo and section markers; drums on channel 10

**Delivered:**
- `(export :stems [n | :tail secs])` renders every track of the song (or `n` cycles of every track)
  to its own WAV of identical length through the EXP1 offline path and downloads
  `repulse-stems.zip` (hand-written STORE-only zip writer `repulse.zip`, fixed timestamp,
  4 GB guard; `repulse.download/download-parts!` replaces the inline `<a>` code). Stems carry the
  track's own FX chain but not the master chain (`offline-render/render!` job keys `:stem` and
  `:master? false`); event-driven plugins (sidechain) still see every track's events. No
  real-time fallback: `Error: stems need the offline renderer — <reason>`.
- `(export :track n)` takes a cycle count; other argument shapes are a usage error.
- `(midi-export :song)` writes a format-1 MIDI file with one track per REPuLse track, a conductor
  track (tempo, 4/4, section markers) and velocity from `amp`; drums map to the GM drum notes on
  channel 10 (`:drum-map` extends/overrides; unmapped names are reported). `(midi-export :track n)`
  uses the same encoder (`repulse.midi/midi-file`, `repulse.midi-export`).
- Fixed `midi-export`: absolute event times (every cycle used to land on cycle 0), overlapping
  notes/chords (negative delta times corrupted the file), exact rational-to-tick rounding, tempo
  rounding, tracks defined in the same buffer.
- Docs: USAGE (stems, MIDI export, GM table, DAW import walkthrough), hover/completions/AI docs.
- Tests: `zip-test`, `midi-export-test` (song S byte vectors), export/stems/midi-export grammar in
  `song-transport-test`, `offline-render-test` additions; `e2e/stems-midi.spec.ts` (identical
  length, isolation by section, Σ stems = dry mix within 2.5e-4, per-track FX in / master FX out,
  sidechain ducking, no real-time fallback, `(export :track n)`, MIDI file bytes).

See full spec: [PROMPTS/PHASE-SK1.md](PROMPTS/PHASE-SK1.md)

---

## Phase SK2 — Session Snapshots & Eval History ✅ *delivered*

> **Milestone 4** · **Automation:** 🤖 auto

Never lose an idea: every evaluation is kept, and named takes can be restored.

**Key additions:**
- Append-only eval history (deduplicated, bounded) with preview, restore and diff
- Named project snapshots ("take A / take B"); restore auto-snapshots the current state

**Delivered:**
- Pure `repulse.history` store: content-addressed blobs (canonical text of the sanitized v3
  session map, 64-bit FNV-1a hash), bounded eval history (500 entries / 20 000 000 characters,
  identical consecutive states collapsed, oldest evicted, unreferenced blobs collected), named
  snapshots (max 100), restore points and a line/project diff, all over a `HistoryStorage`
  protocol (`memory-storage` for tests and as fallback)
- Hand-written IndexedDB adapter (`repulse.history-idb`) and write-behind in-memory mirror
  (`repulse.history-store`); history and snapshots survive reloads, `(reset!)` leaves them alone
- `evaluate-project!` (Alt+Enter, play) records every evaluation, success or error; slider
  re-evaluations and single-string evaluations are not recorded
- Built-ins `snapshot!`, `snapshots`, `restore!`, `rename-snapshot!`, `delete-snapshot!`, `history`
  and the `hist` panel: preview diff, restore, copy `#v3:` link, rename, delete, clear history,
  show older
- Tests: `history-test` (H1-H12 vectors) and `e2e/history.spec.ts` (recording, panel, restore,
  snapshots, link, reload persistence)

See full spec: [PROMPTS/PHASE-SK2.md](PROMPTS/PHASE-SK2.md)

---

## Phase SMP1 — Own Samples & Audio Input 📋 *planned*

> **Milestone 4** · **Automation:** 🤖👂 auto + human check (real microphone and sample folder)

Use sample folders from your own disk and record cycles from the audio input, both
stored in the browser and playable like any bank.

**Key additions:**
- Drag & drop and "Add samples…" (`<input webkitdirectory>`) → local banks in IndexedDB
  (`samples_idb.cljs`), registered under `local://<bank>/<i>` URLs that `get-buffer!`
  reads without `fetch` (no CSP change)
- `(rec :name cycles)`: a second `recorder-processor.js` instance on the microphone
  input, quantised to the next cycle, take stored as a bank; REC status in the status head
- `(local-samples)`, `(forget-samples :name)`; share links warn about local banks

See full spec: [PROMPTS/PHASE-SMP1.md](PROMPTS/PHASE-SMP1.md)

---

## Phase SK3 — MIDI Capture 1: Click, Fixed Grid, Velocity → Code 📋 *planned*

> **Milestone 4** · **Automation:** 🤖👂 auto + human check

Play a part on a MIDI keyboard and get REPuLse code.

**Key additions:**
- MIDI Note On/Off input (today only CC is handled)
- Capture dialog / `capture!`: tempo, bars, grid, count-in, click, target (cursor or new buffer)
- Pure fixed-grid quantiser and code generator: mini-notation, scale degrees when a scale is active,
  optional `velocity` pattern; preview before insert

See full spec: [PROMPTS/PHASE-SK3.md](PROMPTS/PHASE-SK3.md)

---

## Phase SK4 — MIDI Capture 2: Always-On Capture 📋 *planned*

> **Milestone 4** · **Automation:** 🤖👂 auto + human check

Keep listening; turn the last N bars you played into code after the fact.

**Key additions:**
- Bar-aligned ring buffer of note events while capture mode is on
- `grab!` (command, key, button or MIDI trigger) → SK3 quantiser + generator → insert

See full spec: [PROMPTS/PHASE-SK4.md](PROMPTS/PHASE-SK4.md)

---

## Phase SK5 — MIDI Capture 3: Grid & Feel Detection 📋 *planned*

> **Milestone 4** · **Automation:** 🤖👂 auto + human check

Detect the grid and keep the human feel as `swing`/`nudge` instead of snapping it away.

**Key additions:**
- Pure grid detection (8/16/32/triplets) with a complexity penalty
- Swing ratio and timing offset extraction; optional tempo detection
- Simplest-code-that-matches generation; "keep feel" toggle and strictness setting

See full spec: [PROMPTS/PHASE-SK5.md](PROMPTS/PHASE-SK5.md)

---

## Future ideas (unscheduled)

See [docs/FUTURE-FEATURES.md](docs/FUTURE-FEATURES.md) for the full prioritised feature
backlog — tiered by impact and implementation cost.
