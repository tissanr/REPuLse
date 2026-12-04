# REPuLse — Roadmap

## Where we stand (updated 2026-12-04)

| Milestone | Delivered | Still open |
|---|---|---|
| **M1** Tidal-Lisp core | 15 / 16 | MST1 (🤖👂) |
| **M2** Full songs | 10 / 13 | VIZ1 (🤖👂, implemented — watch-and-listen check open), DEMO1 (🤖👂, implemented — listen check open), WS7 (🤖) |
| **M3** Plays with others | 0 / 3 | N1, LIVE1, LIVE2 |
| **M4** Sketchpad | 3 / 7 | SMP1 (🤖👂), SK3, SK4, SK5 |

- **Testing first (2026-12-03):** the Tooling block runs before the remaining milestone
  work. The live AudioWorklet + WASM path (only indirectly tested through
  `(export :song :realtime)`), Web MIDI and sample loading over the network had no
  browser tests, yet QA6, N1, SMP1 and SK3–SK5 build on them. Order: **QA7** (✅
  2026-12-03: CI on `dev`, Node 24, coverage, file splits, `ROADMAP.md` archive),
  **TEST4**, **TEST2** (🤖, expanded from a stub to a full spec: live capture and engine
  counters, Web MIDI mock, network fixtures).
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
  the rest questioned. Later the same day: WS7 (argument hints while typing and rhythm
  names on hover, M2) and loop-region export (`(export :song :from :b :to :c)`) as a
  third part of SMP1.
- **Next for a human session:** the VIZ1 watch-and-listen check (PR on `dev`), DEMO1
  and WS7 (the open M2 phases), then N1 opens M3. FX1 and KIT1 passed their listen checks on 2026-11-24. TL7c's
  listen check runs in the next release test round.
- **Added 2026-11-27:** V1 (version 1 launch: domain, link previews, phone fallback,
  issues #11 and #73, version label, demo video, `1.0.0` release). 🧑; waits for MST1
  and QA5 parts 1–3.
- **Side track open:** DOC1, UI1, R3, PLUG1, O2, PL1; quality track QA5 (🧑), QA6 (🤖👂;
  TEST2's MIDI mock is in place, runs before N1).
- **Delivered phases** (✅ and ⏸ deferred sections) live in
  [docs/ROADMAP-ARCHIVE.md](docs/ROADMAP-ARCHIVE.md) since QA7; this file keeps the box,
  the direction, the table and the planned phases.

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
| 0 | [TEST3](docs/ROADMAP-ARCHIVE.md#phase-test3--release-protocol-automation-ui-workflows--measured-sound--delivered) | ✅ | Release-protocol automation: UI workflows & measured sound | 🤖 | full | sonnet |
| 0 | [QA7](docs/ROADMAP-ARCHIVE.md#phase-qa7--ci-tooling--code-structure--delivered) | ✅ | CI, tooling & code structure (CI on `dev`, Node 24, coverage, file splits) | 🧑 | full | sonnet |
| 0 | TEST4 | 📋 | E2E coverage expansion: generated, measured, fuzzed | 🤖 | full | opus |
| 0 | [TEST2](docs/ROADMAP-ARCHIVE.md#phase-test2--live-path-test-harness-audioworklet--wasm-web-midi-mock--network-fixtures--delivered) | ✅ | Live-path test harness: AudioWorklet + WASM, Web MIDI mock, network fixtures | 🤖 | full | opus |
| **Quality** | | | **Quality track (no milestone, from the 2026-11-20 review)** | | | |
| 0a | [QA1](docs/ROADMAP-ARCHIVE.md#phase-qa1--robust-language--pattern-engine--delivered) | ✅ | Robust language & pattern engine | 🤖 | full | opus |
| 0b | [QA2](docs/ROADMAP-ARCHIVE.md#phase-qa2--hardened-allocation-free-audio-engine--delivered) | ✅ | Hardened, allocation-free audio engine | 🤖 | full | opus |
| 0c | [QA3](docs/ROADMAP-ARCHIVE.md#phase-qa3--app-robustness--keyboard-accessibility--delivered) | ✅ | App robustness & keyboard accessibility | 🤖 | full | opus |
| 0d | [QA4](docs/ROADMAP-ARCHIVE.md#phase-qa4--one-source-for-builtins-strict-lint-shared-helpers--delivered) | ✅ | One source for builtins, strict lint, shared helpers | 🤖 | full | sonnet |
| 0e | QA5 | 📋 | Security & backend hardening | 🧑 | outline | opus |
| 0f | QA6 | 📋 | Audio & MIDI timing quality | 🤖👂 | full | opus |
| **Release** | | | **Release track (no milestone, after M1 and M2)** | | | |
| 0h | V1 | 📋 | Version 1 launch: public address, first impression & 1.0.0 release | 🧑 | full | sonnet |
| **M1** | | | **Tidal-Lisp core** | | | |
| 1 | [TL1](docs/ROADMAP-ARCHIVE.md#phase-tl1--patterned-arguments--pattern-arithmetic--delivered) | ✅ | Patterned arguments & pattern arithmetic | 🤖 | full | opus |
| 2 | [TL2](docs/ROADMAP-ARCHIVE.md#phase-tl2--continuous-signals--delivered) | ✅ | Continuous signals | 🤖 | full | sonnet |
| 3 | [TL3](docs/ROADMAP-ARCHIVE.md#phase-tl3--time--structure-combinators--delivered) | ✅ | Time & structure combinators | 🤖 | full | sonnet |
| 4 | [TL3b](docs/ROADMAP-ARCHIVE.md#phase-tl3b--zoom-compress--structure-extras--delivered) | ✅ | Zoom, compress & structure extras | 🤖 | full | sonnet |
| 5 | [TL4](docs/ROADMAP-ARCHIVE.md#phase-tl4--randomness--conditionals--delivered) | ✅ | Randomness & conditionals | 🤖 | full | sonnet |
| 6 | [TL5](docs/ROADMAP-ARCHIVE.md#phase-tl5--layering-pitch--harmony--delivered) | ✅ | Layering, pitch & harmony | 🤖 | full | sonnet |
| 6a | [TL4b](docs/ROADMAP-ARCHIVE.md#phase-tl4b--pick--fix--delivered) | ✅ | Pick & fix | 🤖 | full | sonnet |
| 7 | [TL6](docs/ROADMAP-ARCHIVE.md#phase-tl6--sample-slicing--playback-control--delivered) | ✅ | Sample slicing & playback control | 🤖👂 | full | opus |
| 8 | [TL7a](docs/ROADMAP-ARCHIVE.md#phase-tl7a--per-event-filters-shape--crush--delivered) | ✅ | Per-event filters, shape & crush | 🤖👂 | full | opus |
| 8b | [TL7b](docs/ROADMAP-ARCHIVE.md#phase-tl7b--reverb--delay-sends-per-orbit--delivered) | ✅ | Reverb & delay sends per orbit | 🤖👂 | full | opus |
| 8c | [TL7c](docs/ROADMAP-ARCHIVE.md#phase-tl7c--vowel-envelopes--modulators--delivered) | ✅ | Vowel, envelopes & modulators | 🤖👂 | full | opus |
| 9 | [KIT1](docs/ROADMAP-ARCHIVE.md#phase-kit1--high-quality-drum-kits--delivered) | ✅ | High-quality drum kits | 🤖👂 | full | opus |
| 9a | [SYN6](docs/ROADMAP-ARCHIVE.md#phase-syn6--synth-essentials-oscillators-drum-kit--synth-instruments--delivered) | ✅ | Synth essentials: oscillators, drum kit, synth instruments | 🤖👂 | full | opus |
| 9b | [FX1](docs/ROADMAP-ARCHIVE.md#phase-fx1--mixing-space--modulation-effects--delivered) | ✅ | Mixing, space & modulation effects | 🤖👂 | full | sonnet |
| 9c | MST1 | 📋 | Master output stage & loudness (−14 LUFS, true-peak limiter, meter) | 🤖👂 | full | opus |
| 9d | [TL8](docs/ROADMAP-ARCHIVE.md#phase-tl8--strudel-parity-remainder-comparisons-rounding-reset--steps--delivered) | ✅ | Strudel parity remainder: comparisons, rounding, reset, steps, `note`, per-event `bank` | 🤖 | full | sonnet |
| **M2** | | | **Full songs** | | | |
| 10 | [SONG1](docs/ROADMAP-ARCHIVE.md#phase-song1--sections-song-form--full-song-render--delivered) | ✅ | Sections, song form & full-song render | 🤖 | full | opus |
| 11 | [SONG2](docs/ROADMAP-ARCHIVE.md#phase-song2--song-time-automation--transitions--delivered) | ✅ | Song-time automation & transitions | 🤖 | full | sonnet |
| 12 | [SONG3](docs/ROADMAP-ARCHIVE.md#phase-song3--editor-navigation-outline--go-to-definition--delivered) | ✅ | Editor navigation: outline & go-to-definition | 🤖 | full | sonnet |
| 13 | [SONG4](docs/ROADMAP-ARCHIVE.md#phase-song4--multi-buffer-projects--delivered) | ✅ | Multi-buffer projects | 🤖 | full | opus |
| 13a | [WS1](docs/ROADMAP-ARCHIVE.md#phase-ws1--inspector-column--status-head--delivered) | ✅ | Inspector column & status head (retire context panel) | 🤖 | full | opus |
| 13b | [WS2](docs/ROADMAP-ARCHIVE.md#phase-ws2--master--form--master-fx-group--delivered) | ✅ | `(master …)` form & master fx outline group | 🤖 | full | sonnet |
| 13c | [WS3](docs/ROADMAP-ARCHIVE.md#phase-ws3--inline-sliders-in-code--delivered) | ✅ | Inline sliders in code: `(slider v min max)` | 🤖 | full | opus |
| 13d | [WS4](docs/ROADMAP-ARCHIVE.md#phase-ws4--ai-assistant-rail--delivered) | ✅ | AI assistant rail | 🤖 | outline | sonnet |
| 13e | [WS5](docs/ROADMAP-ARCHIVE.md#phase-ws5--code-is-the-source-of-truth-track-reconciliation-mute--solo--delivered) | ✅ | Code is the source of truth: track reconciliation, `:mute`/`:solo` in code | 🤖 | full | opus |
| 13f | [WS6](docs/ROADMAP-ARCHIVE.md#phase-ws6--runtime-aware-outline-what-you-hear-is-what-you-see--delivered) | ✅ | Runtime-aware outline: run state per track, running group | 🤖 | full | sonnet |
| 13g | VIZ1 | 📋 | Honest track visuals & in-code visualizers (`pianoroll`, `scope`, …) | 🤖👂 | full | opus |
| 13h | DEMO1 | 📋 | Song demos: real music that shows everything | 🤖👂 | full | opus |
| 13i | WS7 | 📋 | Argument hints while typing & rhythm names on hover | 🤖 | full | sonnet |
| **M3** | | | **Plays with others** | | | |
| 14 | N1 | 📋 | MIDI CC → parameter mapping | 🤖👂 | full | sonnet |
| 15 | LIVE1 | 📋 | Companion bridge: Ableton Link & OSC | 🧑 | outline | opus |
| 16 | LIVE2 | 📋 | Latency compensation, nudge & per-track outputs | 🧑 | outline | sonnet |
| **M4** | | | **Sketchpad** | | | |
| 17 | [EXP1](docs/ROADMAP-ARCHIVE.md#phase-exp1--export-parity-offline-render-with-wasm-voices--fx--delivered) | ✅ | Export parity: offline render with WASM voices & FX | 🤖 | outline | opus |
| 18 | [SK1](docs/ROADMAP-ARCHIVE.md#phase-sk1--stem-export--full-song-midi-export--delivered) | ✅ | Stem export & full-song MIDI export | 🤖 | full | sonnet |
| 19 | [SK2](docs/ROADMAP-ARCHIVE.md#phase-sk2--session-snapshots--eval-history--delivered) | ✅ | Session snapshots & eval history | 🤖 | full | sonnet |
| 19a | SMP1 | 📋 | Own samples, audio input & loop-region export: local folders, `(rec …)`, `(export :song :from … :to …)` | 🤖👂 | full | opus |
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

**Implemented (awaiting human check):** branch `auto/qa6` (PR #253 into `dev`). Not marked
delivered until both human checks below are done.
- WASM engine: at the 256-voice cap a due voice steals one (dead → oldest released →
  quietest, ties to the oldest) and the victim fades out over 5 ms in one of 64 extra
  pre-reserved slots; new counter `voices_stolen`; filter state, the KS delay line,
  decaying gains and meter peaks flush values below 1e-20 (`qa6_tests.rs`, golden unchanged).
- MIDI: one input dispatcher with a handler registry (`:cc`, `:clock`), one access request
  per page, `midi-out` requests access itself, `(midi-sync! false)` removes the clock handler
  at once; clock in averages event timestamps over one beat; clock out sends timestamped
  pulses on the tempo anchor grid (new pure `repulse.midi-clock`, unit-tested).
- `e2e/midi.spec.ts` D1–D9 without `test.fail()`; L6 asserts stealing, no drops, no clicks.
- **Remaining human checks:** (1) hardware — REPuLse as clock master drives a sequencer/DAW
  for 5 minutes without audible drift, and as clock slave follows a tempo change within one
  bar; (2) listen — the 300-voice stress pattern
  `(->> (fast 75 (seq :c4 :e4 :g4 :b4)) (synth :sine) (amp 0.02) (decay 4))` at `(bpm 120)`
  has no clicks from voice stealing.

See full spec: [PROMPTS/PHASE-QA6.md](PROMPTS/PHASE-QA6.md)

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

## Phase WS7 — Argument Hints & Rhythm Names 📋 *planned*

> **Milestone 2** · **Automation:** 🤖 auto

While typing inside a built-in's argument list, a hint above the cursor shows its
signature with the current argument highlighted; hovering `euclidean` or a boolean
`struct` with literal steps names the traditional rhythm.

**Key additions:**
- `scripts/gen_builtins.mjs` parses the `:signature` strings into an `ARGS` export in
  `builtins.generated.js` (forms, optional groups, keyword options, rest params); no new
  `.edn` key
- `lisp-lang/arg-hint.js`: CM6 `StateField` + `showTooltip` above the cursor, form choice
  by argument count and typed keywords (pure `arg-hint-core.js`), `Escape` hides it
- `lisp-lang/rhythm-names.js`: curated table from Toussaint (2005) — `(euclidean 3 8 :bd)`
  hover adds `3 in 8 — tresillo …`; rotations and `struct` step strings recognised

See full spec: [PROMPTS/PHASE-WS7.md](PROMPTS/PHASE-WS7.md)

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

## Phase SMP1 — Own Samples, Audio Input & Loop-Region Export 📋 *planned*

> **Milestone 4** · **Automation:** 🤖👂 auto + human check (real microphone and sample folder)

Use sample folders from your own disk and record cycles from the audio input, both
stored in the browser and playable like any bank; export only some sections of a song.

**Key additions:**
- Drag & drop and "Add samples…" (`<input webkitdirectory>`) → local banks in IndexedDB
  (`samples_idb.cljs`), registered under `local://<bank>/<i>` URLs that `get-buffer!`
  reads without `fetch` (no CSP change)
- `(rec :name cycles)`: a second `recorder-processor.js` instance on the microphone
  input, quantised to the next cycle, take stored as a bank; REC status in the status head
- `(local-samples)`, `(forget-samples :name)`; share links warn about local banks
- `(export :song :from :b :to :c)` (section names or bars, offline and `:realtime`) via a
  pure `song/resolve-bar` shared with `play-from`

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
