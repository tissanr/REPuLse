# REPuLse

> A Lisp that beats.

Browser-based live coding instrument for algorithmic music. The user writes patterns in
**REPuLse-Lisp** — a small, purpose-built Lisp — and hears them in real time. Inspired by
Strudel.cc and Tidal Cycles, with a Lisp instead of JavaScript and a ClojureScript
pattern engine at the core.

```
(stack
  (seq :bd :sd :bd :sd)
  (fast 2 (seq :hh :oh))
  (every 4 rev (seq :c3 :eb3 :g3)))
```

Not a general-purpose Lisp — the language exists to describe music patterns.
Desktop browser is the target.

---

## Architecture

Three layers, strictly separated:

```
┌──────────────────────────────────────────────────────────┐
│  REPuLse-Lisp  (user-facing language)                    │
│  packages/lisp — Reader + Evaluator (CLJS)               │
├──────────────────────────────────────────────────────────┤
│  Pattern Engine  (pure functions of time)                │
│  packages/core — Pattern algebra (CLJS)                  │
├──────────────────────────────────────────────────────────┤
│  Audio Layer  (synthesis + scheduling)                   │
│  packages/audio — Rust → WASM, runs in an AudioWorklet   │
│  app/src/repulse/audio.cljs — lookahead scheduler        │
└──────────────────────────────────────────────────────────┘
```

**Dependency rule:** each layer may only depend on layers below it.
`core` has zero knowledge of `lisp`, audio, or DOM. Ever.

```
packages/core/     Pattern algebra — pure CLJS, no DOM, no audio
packages/lisp/     REPuLse-Lisp reader + evaluator
packages/audio/    Rust crate → wasm-pack → WASM (AudioEngine; lib.rs lists the modules)
app/               Browser app (CLJS + CodeMirror 6 + vanilla DOM) — wires it all together
api/               Vercel serverless functions (auth, snippets, AI proxy)
e2e/               Playwright tests (offline + live audio, MIDI mock)
PROMPTS/           Phase specs (one per phase)
design/            UI design sources (briefs, Claude Design prototypes) — reference, not built
ROADMAP.md         Phase status table + planned phases — the single source of truth
docs/              USAGE (user manual), ARCHITECTURE, ROADMAP-ARCHIVE (delivered phases), …
```

**Facades (QA7).** `repulse.core` and `repulse.audio` are the public namespaces; the code
lives in `repulse.core.*` and `repulse.audio.*` and is re-exported with `(def x sub/x)`.
Callers keep requiring the facade. Add new code to the matching sub-namespace and
re-export it. `with-redefs` on a facade var only reaches callers that go through the
facade.

### Pattern

A **Pattern** is a pure function from a `TimeSpan` to a list of `Event`s.

```clojure
{:start 0N :end 1N}                ; TimeSpan — rational numbers, never floats

{:value :bd                        ; Event payload — keyword, number, map
 :whole {:start 0N :end 1N}        ; logical time of the full event
 :part  {:start 0N :end 1N}}       ; active slice (may differ from whole)
```

---

## Coding conventions

- **Pure functions by default.** Side effects only at the edges: audio output, DOM.
- **Rational time everywhere.** Use rationals (`1/4`, `3N`) in `core`. Never
  `(/ 1.0 4.0)` for time values.
- **No third-party CLJS libraries** in `core` or `lisp`. Allowed: `cljs.core`, `cljs.test`
  and the ClojureScript-bundled `clojure.string`, `clojure.set`, `cljs.reader` and
  `cljs.spec.alpha`.
- **No external Rust audio libraries** in `audio`. Only `web-sys` Web Audio bindings.
- **Errors surface as typed values at the boundary.** Reader/evaluator internals may
  throw `ex-info`; `repulse.lisp.core/eval-string` converts failures into a typed
  eval-error result for the app layer.
- **Fuzzy-match typos** in the evaluator: suggest the closest known name.
- **Tests for core.** Every function in `packages/core` has a `cljs.test` unit test.

---

## Build & test

Node 24 (`.nvmrc`, `engines`), Rust pinned by `rust-toolchain.toml`, wasm-pack by
`scripts/install-wasm-pack.sh`.

```bash
npm install && npm run build:wasm   # first time (and per worktree)
npm run dev                         # shadow-cljs watch, port 3000 (no WASM build)
npm run dev:full                    # build:wasm + watch — first run of a session

npm run test                        # CLJS: core + lisp + app session tests
npm run test:rust                   # Rust AudioEngine tests
npm run test:e2e                    # Playwright offline-audio tests
npm run test:e2e:coverage           # e2e + V8 coverage → coverage/e2e/summary.md
npm run test:e2e:browsers           # adds Firefox + WebKit (@cross tests only)
npm run test:all                    # all three
npm run test:coverage               # CLJS tests under c8 (report only, as in CI)

npm run gen:grammar                 # after editing repulse-lisp.grammar
npm run gen:ai-docs                 # after editing builtin_meta.edn
```

TEST1 browser tests use a `:test-harness` build with `OfflineAudioContext` and the
`"offline-js"` backend. The live AudioWorklet + WASM path is tested with
`e2e/helpers/live.ts` (`playAndCapture`, `captureLive`, `engineStats`) and Web MIDI with
the mock in `e2e/helpers/midi-mock.ts` (TEST2).

Use `preview_start` (port 3000) to verify UI changes.

### Pre-push verification (MANDATORY)

Before pushing any ClojureScript change, run **both**:

```bash
npm run test
npx shadow-cljs compile app
```

The `:test` target does **not** compile app-layer namespaces
(`app/src/repulse/env/builtins/`, `ui/`, …). Bracket mismatches, unresolved
namespaces and unused requires there are only caught by the `:app` compile. CI runs
`shadow-cljs release app` and `clj-kondo` on the full tree, on every PR and on every push
to `dev` and `main`. CI job names are the required checks of the `dev`/`main` rulesets:
don't rename one without updating the rulesets.

### Worktrees and Vercel

Each worktree needs its own `npm install`. Env vars are only needed for auth/community
features (S2/S3): `vercel link` then `vercel env pull .env.local` (both gitignored).

---

## WASM synthesis — architectural decisions

Read before touching `packages/audio/src/` (voices in `voices/`, engine in `engine.rs`).

**Karplus-Strong delay buffer: pre-allocate max per voice.**
Every `Voice::KarplusStrong` holds a fixed buffer sized for 20 Hz, `ks_buf_cap(sr) =
ceil(sr / 20)` samples (2205 at 44.1 kHz, 4800 at 96 kHz, ~9–19 KB/voice), allocated
when the event is triggered. Wasteful on high notes, but keeps the AudioWorklet render
callback allocation-free. Do not move allocation into the render path without
profiling first.

**QA2: voices are built at trigger time; `render` never allocates.**
`trigger*` validate and sanitise the event (`EventParams::sanitised`, `parse_freq`),
build the complete `ActiveVoice` and insert it into the time-sorted `pending` queue
(`VecDeque`, reserved at construction). `render` only pops due voices into `voices`
(at most `MAX_VOICES = 256` sounding); the queue holds at most `MAX_PENDING = 8192`.
Over the pending cap the event is dropped and counted. At the voice cap (QA6) a due
voice steals one: a dead voice, else the oldest released, else the quietest; the victim
fades out over 5 ms in one of `MAX_FADING = 64` extra pre-reserved slots (`voices`
capacity 320) and is counted in `voices_stolen`; only when all fade slots are busy is
the new voice dropped (`voice_cap_drops`). Filter state, delay lines and decaying gains
flush values below 1e-20 to 0 (no denormals). A voice that produces a non-finite sample
is removed. Output goes to the pre-allocated `out` / `bus` buffers
(`render_block*` return pointers; `worklet.js` reads WASM memory through a cached view).
`qa2_tests::render_is_allocation_free` (counting allocator in `alloc_count.rs`) and
`golden_render_matches` (`src/golden/qa2.bin`, never re-recorded) guard this.

**SYN1 plucked strings: body resonance EQ chain per instrument.**
`Voice::KarplusStrong` carries `body_filters: Vec<Biquad>`, built by
`ks_body_filters(preset, sr)` from `Biquad::peaking_eq` / `Biquad::highshelf` (Audio EQ
Cookbook) and allocated at trigger time, never in the render callback. It models the
body resonances that keep an instrument recognisable through the sustain. SYN3 reuses
the same `Biquad` primitives: shared filter infrastructure, separate excitation and
waveguide models.

**FM preset tests: "produces non-silent output" is the complete scope.**
Each `Voice::FM` preset test triggers 440 Hz, renders 0.1 s and asserts RMS > 0.001.
Tests cannot verify that a sound *sounds like* a saxophone — that needs a human listen
loop. Don't add tests claiming spectral/tonal checks unless they make a concrete FFT
assertion (e.g. peak frequency within ±5%). A test that passes when the sound is wrong
is worse than no test.

**SYN3 bowed string: full bi-directional waveguide, not a Karplus approximation.**
Two delay lines (nut→bridge, bridge→nut), a piecewise-linear bow friction table, and
per-instrument body IIR filters. A Karplus bow (slow attack + high feedback) was
rejected: it sounds plucked and re-triggers instead of sustaining.

---

## Phase workflow (IMPORTANT — follow every time)

`main` is protected — all changes go via Pull Request.

**Branches:** `dev` is the integration branch. Phase work, both manual and automated,
targets `dev`; a human merges `dev` → `main` by PR.

**From story to phase (the pipeline).** The unattended pipeline
(`.claude/commands/auto-phase.md`, run hourly by a usage-gated scheduled task) does one
unit of work per run:

1. **Stories.** Feature ideas are GitHub issues from the *Story* template (label `story`):
   *As a … I want … so that …*. No planning document needed.
2. **Grooming** (`.claude/commands/groom.md`). The pipeline checks each new story against
   the code, `ROADMAP.md` and open proposals: it answers "already exists", links an
   existing phase, asks one question (`needs-info`), or groups new stories into a
   **phase-proposal PR** against `dev` (label `phase-proposal`, branch `proposal/<id>`).
   A proposal may only change `PROMPTS/*.md` and `ROADMAP.md` (CI check *Phase proposal
   guard*); Markdown-only PRs skip the heavy CI jobs.
3. **Approval = merging the proposal PR.** Review comments on it are picked up and the
   proposal is revised on the next run.
4. **Implementation.** Approved phases are implemented in roadmap order. **🤖** phases
   auto-merge into `dev` once CI passes; **🤖👂** phases get a ready PR labelled
   `needs-review`, the human is notified, does the listen/hardware check and merges.
   Waiting PRs don't stop the pipeline; it keeps them merged with `dev` and green.
   **🧑** phases are never picked. Stories are closed when their phase lands on `dev`.

**Source of truth:** the *Implementation order* table in `ROADMAP.md` holds every phase
and its status; `ROADMAP.md` keeps the sections of planned phases,
`docs/ROADMAP-ARCHIVE.md` those of delivered (✅) and deferred (⏸) ones; `PROMPTS/PHASE-*.md` holds each spec.
There is no other status table to update.

### Rule 1 — Creating a phase

Write `PROMPTS/PHASE-XYZ.md` and add a `## Phase XYZ — Title 📋 *planned*` section to
`ROADMAP.md` (2–4 bullets + `See full spec: [PROMPTS/PHASE-XYZ.md](PROMPTS/PHASE-XYZ.md)`).
Give every new phase a milestone and an automation marker (🤖 auto · 🤖👂 auto + human
check · 🧑 human-in-loop, defined at the top of `ROADMAP.md`) in both files, and add it
to the *Implementation order* table there. Commit both together.

Phases marked 🤖 may be implemented and verified unattended. 🤖👂 phases may be
implemented unattended but are not delivered until a human has done the listen or
hardware check named in the spec; the pipeline's PR marks them delivered, and the human
merges it only after the check. New phases usually come from stories via a proposal PR
(see above); `/create-phase` is the manual route. An *outline* spec must be expanded into a full spec
before implementation starts.

### Rule 2 — Definition of done for a phase

A phase is delivered only when **all** of these hold:

1. **Verified.** `npm run test:all` passes for code phases; `npm test` at minimum for
   docs-only phases (say why the full suite wasn't needed). If the full suite can't run,
   state the exact blocker and run the strongest available subset.
2. **Documented.** `docs/USAGE.md` lists every new built-in, effect or parameter in its
   reference tables with at least one example; `README.md` is updated if user-facing
   syntax or the quick-start changed.
3. **Marked delivered.** In `ROADMAP.md`, `📋 *planned*` → `✅ *delivered*` plus a
   **Delivered:** section matching the existing style; set its *Status* cell in the
   *Implementation order* table to ✅ and update *Where we stand* at the top. Then move
   the section to the end of `docs/ROADMAP-ARCHIVE.md` and link the table row to it.
4. Docs are committed with (or immediately after) the implementation.
5. **Test protocol in the PR** (Rule 5). Its PR description ends with a `## Test protocol` section.

"The code works" is necessary but not sufficient.

### Rule 3 — New built-in names

`app/src/repulse/content/builtin_meta.edn` is the single source of built-in names. For any
built-in that should be highlighted, autocompleted, shown on hover and known to the AI:

1. Add the entry to `builtin_meta.edn` with all required keys: `:type`
   (`"function"`, `"keyword"` or `"variable"`), `:detail` (completion one-liner),
   `:signature`, `:doc` (hover text), `:category`, `:returns`, `:side-effects`,
   `:examples` (at least one; the first is the hover example) and `:see-also`.
2. **Run `npm run gen:ai-docs`** — regenerates `builtins.generated.js` (completions and
   hover), the marked `BuiltinName` region of the grammar, `parser.js`,
   `parser.terms.js` and `docs/ai/builtins.json`.
3. Commit the `.edn` together with the generated files. Never edit
   `builtins.generated.js`, the `// BEGIN/END GENERATED BuiltinName` region or
   `builtins.json` by hand — CI (`check:ai-docs`) fails on drift.

A unit test (`builtin_meta_test`) and a Playwright spec (`e2e/builtins-meta.spec.ts`)
fail when a name is bound in the evaluator but missing from the `.edn` (or the reverse).

### Rule 4 — Verify build tooling at session start

Before writing phase code, run on the unmodified branch:

```bash
npm run gen:grammar && npm run gen:ai-docs && npm run test
```

A broken script masquerades as a data problem. If a script hangs or exits 1 with no
output, **the script is broken — don't fix the input data first.** Isolate each step
with explicit prints and a subprocess wrapper capturing stderr and exit code.
`setTimeout` can't detect synchronous infinite loops — use an iteration-counter guard.

### Rule 5 — Test protocol at the end of every PR

Every PR that changes behaviour (every phase PR, manual or auto-phase, and every
feature or fix PR) ends its description with a `## Test protocol` section, placed last
and followed only by the 🤖 attribution line. It is a GitHub task list that the reviewer
works through in the browser and ticks off in the PR. No separate document or file.

Format: one checkbox per test, grouped under `###` headings (new features, warnings and
errors, regressions, editor), each with a pasteable snippet and its concrete expected
outcome:

````markdown
## Test protocol

Setup: `npm run dev:full`, open http://localhost:3000, headphones on. Evaluate each
snippet with Alt+Enter (macOS Option+Enter); stop playback between tests.

### New features
- [ ] **1. Stereo sweep.** `(pan sine2 (fast 8 (seq :hh)))`
  Expected: 8 hats per cycle moving centre → right → centre → left, smoothly.

### Warnings and errors
- [ ] **2. Old voice shortcut.** `(saw :c4)`
  Expected: eval error `saw is a signal (a continuous pattern), not a function. …`

### Regressions
- [ ] **3. Saw voice.** `(->> (seq :c3 :e3 :g3) (synth :saw))`
  Expected: buzzy 3-note arpeggio, as before.

### Known issues (not blockers)
- `sinewave` highlights as `sine` + `wave`; evaluates correctly.
````

Rules:

- Cover every new built-in, effect or parameter, every new error or warning message,
  every removed or changed behaviour (and its replacement), and at least two
  regressions in nearby features. Multi-line snippets go in an indented ```` ```lisp ````
  block under the checkbox.
- "Expected" is concrete: what you hear (note names, hits per cycle, sweep direction,
  louder/quieter over how many cycles) and what you see (exact message text, output
  line). Never "works correctly".
- Values must be real. Check pattern snippets with the TEST1 harness
  (`window.__REPULSE_TEST__.evalToEvents(code, cycles)` on `test-harness.html`, from a
  scratch Playwright spec deleted before committing) and copy note names and values
  from its output; take message texts from the code. Use only built-ins, demos and synth
  voices that exist.
- For 🤖👂 phases the spec's listen or hardware check is part of the protocol.
- When updating a PR description later, keep the protocol as the last section.
