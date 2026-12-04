# Phase QA7 — CI, Tooling & Code Structure

> **Spec status:** full (expanded 2026-12-03 from the outline; line counts measured on
> `origin/dev` at `3979f64`).
>
> **Automation:** 🧑 human-in-loop. This phase changes the CI gates that the unattended
> pipeline relies on to auto-merge, plus the Vercel build. A pipeline must not rewrite its
> own gate unattended. It also splits large files, which conflicts with any phase running
> in parallel, so a human picks the moment.

**Milestone:** none (quality track)
**Depends on:** QA1–QA4 delivered (they touch the files that get split, and QA4 adds the strict lint gate).
**Order:** Tooling block, before TEST4 and TEST2 (reordered 2026-12-03). TEST2 does not edit
`.github/workflows/`; it relies on this phase for CI on pushes to `dev`. If TEST2 lands
first, split `audio.cljs` on top of its `engine-stats` / `capture-live!` additions.

## Goal

Make CI faster, cheaper and stricter. Pin the toolchain. Split the files that have grown
too large to review. Trim the agent-facing docs so they stay accurate and cheap to load.
No user-visible behaviour changes: every split is a move, every test passes unchanged and
the QA2 golden render stays bit-identical.

## Decisions (resolving the outline's open questions)

- **D1. Node 24 LTS** everywhere: CI, `.nvmrc` (`24`), `package.json` `engines`
  (`"node": "24.x"`). The Vercel project is on 24.x (checked 2026-12-03). Vercel's default
  for *new* projects is now 26, but switching the deploy runtime is out of scope here; a
  later bump changes `.nvmrc`, `engines` and the composite action together.
- **D2. Required check names stay the same.** The *Dev Branch Protection* ruleset requires
  12 contexts by job name (`Test (cljs.test)`, `Rust audio tests`, `Browser audio tests`,
  `CLJS lint (clj-kondo)`, `Rust lint (clippy + fmt)`, `AI docs drift check`,
  `Grammar drift check`, `Release build (shadow-cljs release app)`,
  `TypeScript type-check (api/)`, `Phase proposal guard`, `Detect code changes (CI)`,
  `Detect code changes (Lint)`); *Main Branch Protection* requires five of them. Every job
  keeps its `name:`, so no ruleset edit is needed.
- **D3. Coverage rides on the existing test runs.** `npm test` runs under `c8` in
  `Test (cljs.test)`; `cargo llvm-cov` replaces plain `cargo test` in `Rust audio tests`.
  Both write a text summary to `$GITHUB_STEP_SUMMARY`. No thresholds.
- **D4. The duplicate `cargo test` in `Rust lint (clippy + fmt)` goes.** Tests run once,
  in `Rust audio tests`.
- **D5. `wasm-pack` is never compiled from source.** CI and `scripts/vercel-build.sh`
  download the v0.14.0 release binary (x86_64 linux-musl tarball, SHA-256 checked).
- **D6. Superseded PR runs are cancelled** (`concurrency` per workflow and ref,
  `cancel-in-progress` only for `pull_request`). Pushes to `dev`/`main` always finish.
- **D7. Facades keep callers unchanged.** `repulse.core` and `repulse.audio` stay the
  public namespaces; extracted code moves to sub-namespaces that they re-export with
  `(def name sub/name)`. Callers (48 files require `repulse.core`, 37 require
  `repulse.audio`) don't change. Caveat: `with-redefs` on a facade var only reaches callers
  that go through the facade. The one existing case, `fx_test.cljs:401`
  (`with-redefs [audio/get-ctx …]`), redefines a var that `repulse.fx` calls through the
  facade, so it still works; `get-ctx` must be called through `repulse.audio` by `fx`.
- **D8. ROADMAP archive.** Delivered (✅) and deferred (⏸) phase sections move verbatim to
  `docs/ROADMAP-ARCHIVE.md`. `ROADMAP.md` keeps *Where we stand*, *Direction &
  milestones*, the *Implementation order* table and every planned section. Each table row
  of an archived phase links to its archive anchor. Old links to `ROADMAP.md#phase-…`
  anchors in closed PRs break; the archive's header says where they went.
- **D9. Toolchain pins:** Rust `1.100.1` in `rust-toolchain.toml` (current stable,
  2026-11-25; CI's `stable` already resolves to it), Java Temurin 21 (unchanged), Node 24,
  wasm-pack 0.14.0, clj-kondo 2025.10.23 (unchanged), npm via `package-lock.json`.

## Background

### CI today (`.github/workflows/`)

- `ci.yml` (219 lines): `changes`, `test`, `cargo-test`, `browser-audio`, `ai-docs`,
  `release-build`. `lint.yml` (147 lines): `changes`, `lint`, `typecheck`, `cargo-lint`,
  `grammar`. `phase-proposal.yml`: `guard`.
- Triggers: `push` on `main` only, plus `pull_request`. Merges into `dev` are never tested
  on the merged state.
- Node 20 (EOL; Vercel stopped deploying it on 2026-10-01) in 5 jobs. No `.nvmrc`, no
  `engines`.
- Java/Node/m2/Cargo setup is copy-pasted into every job.
- `cargo install --locked wasm-pack@0.14.0` compiles from source in `browser-audio` and
  `release-build` (61–82 s each in run 47095143494) and again in `scripts/vercel-build.sh`.
- `cargo test` runs twice: `cargo-test` and `cargo-lint`.
- Baseline (run 47095143494, a code PR, 2026-12-03): wall time 11 min 15 s. The critical
  path is `Browser audio tests`: setup 2 min 30 s (of which wasm-pack 82 s, `npm ci` 34 s),
  `test:e2e` 8 min 02 s. Docs-only PRs already skip everything (8 s, `pr-changes.sh`).
- `rust-toolchain.toml` says `channel = "stable"`; locally that's 1.94.0, in CI 1.100.1.

### Large files

| File | Lines | Structure |
|---|---:|---|
| `packages/audio/src/lib.rs` | 5,009 | prod code 1–3006 (Biquad 16–147, presets 163–327, arg parsing 339–361, PolyBLEP oscillators 362–460, `OscVoice` 461–712, `NoiseVoice` 713–835, drums 836–1243, `Voice` enum 1244–1534, inserts/mods 1535–1997, `ActiveVoice` 1998–2019, meters/buses/`Sends` 2020–2069, `EventParams`/queue/transitions 2070–2242, `AudioEngine` 2243–2993, output clamp 2994–3006); inline test modules 3007–5003 (`transition_tests`, `engine_tests`, `tl7a_insert_tests`, `send_tests`, `tl7c_tests`, `syn6_tests` = 835 lines) |
| `packages/core/src/repulse/core.cljs` | 1,819 | 200 public vars, 96 private. Rationals 4–96, limits 97–126, spans/events/pattern 127–180, core combinators/onsets/structure/joins/patterned args/speed 181–502, Phase I + TL2 503–727, TL3 728–1078, TL3b 1079–1350, TL4 + TL4b 1351–1663, TL5 1664–1819. One `^:dynamic` var (`*rand-seed*`, 588), used only inside core. |
| `app/src/repulse/audio.cljs` | 2,035 | context/worklet/recorder 1–198, per-track routing + offline graphs 199–294, JS fallback voices 295–603, worklet dispatch 604–656, JS-path inserts + disconnect sweep 657–827, `play-event` 828–1113, offline worklet 1114–1174, tweens/query errors/bpm 1175–1342, visual sync + scheduler 1343–1482, song mode + capture 1483–1665, transport (`stop!`, retire, `play-track!`, `start!`) 1666–1884, heard clock + meters 1885–1967, tap tempo 1968–1989, MIDI clock 1990–2035 |
| `app/src/repulse/ui/assistant_panel.cljs` | 814 | pure Markdown renderer 140–231 (`inline-md`, `render-md-block`), untested |
| `app/src/repulse/eval_orchestrator.cljs` | 825 | `evaluate-staged*` 331–532 (202 lines). The outline's `evaluate*` is now the 13-line staging wrapper at 317. |
| `packages/lisp/src/repulse/lisp/eval.cljs` | 431 | `eval-form` 171–407 (237 lines, one `cond` over special forms) |

References to `lib.rs` by path that must follow the split: `app/src/repulse/voices_test.cljs:153`
(slurps the file for `DRUM_VOICES`), comments in `orbits.cljs`, `voices.cljs`,
`inserts.cljs`, `audio.cljs`, `e2e/per-event-inserts.spec.ts`, `e2e/tl7c-envelopes.spec.ts`,
`docs/ARCHITECTURE.md`, `docs/SYNTHESIS-COVERAGE.md`, `docs/CONTRIBUTING.md`, `CLAUDE.md`,
`.claude/commands/{evaluate-idea,create-phase,groom}.md`.

### Docs

- `ROADMAP.md`: 3,381 lines; 90 delivered sections, 21 planned. Header + direction +
  table: 178 lines; planned sections: 487 lines. Read on every pipeline run.
- `AGENTS.md` (26 lines, test baseline "132 tests") and `GEMINI.md` (17 lines) are stale
  partial copies of `CLAUDE.md`.
- `CLAUDE.md`: 315 lines. `.claude/commands/*.md`: 1,395 lines in 9 files.

## Implementation

### 0. Baseline (CLAUDE.md Rule 4)

`npm install && npm run build:wasm`, then `npm run gen:grammar && npm run gen:ai-docs &&
npm run test` on the unchanged branch (841 tests, 6,541 assertions, 0 failures on
2026-12-03). Record `wasm-pack build` output hashes of `pkg/repulse_audio.js` and
`pkg/repulse_audio.d.ts` (the split must not change the JS bindings).

### 1. Toolchain pins

- `.nvmrc`: `24`. `package.json`: `"engines": {"node": "24.x"}`.
- `rust-toolchain.toml`: `channel = "1.100.1"` (targets/components unchanged). The
  coverage job adds `llvm-tools-preview` itself, so local installs stay lean.
- CI installs Rust with `rustup toolchain install`, which reads the toolchain file (no
  `dtolnay/rust-toolchain@stable`).

### 2. Composite action `.github/actions/setup/action.yml`

Inputs: `node` and `npm-ci` (default `true`), `java`, `rust`, `wasm-pack` (default
`false`), `cargo-cache-key`. The wasm-pack download lives in `scripts/install-wasm-pack.sh`
(version + SHA-256 in one place), shared with `scripts/vercel-build.sh`.
Steps: `actions/setup-node` with `node-version-file: .nvmrc` and npm cache; Temurin 21 +
`~/.m2` cache keyed on `shadow-cljs.edn` (when `java`); Rust from `rust-toolchain.toml` +
Cargo cache keyed on `Cargo.lock` and the toolchain file (when `rust`); wasm-pack release
tarball into `~/.local/bin` with SHA-256 check (when `wasm-pack`); `npm ci`.

### 3. Workflows

- `ci.yml`, `lint.yml`: `on.push.branches: [main, dev]`; `concurrency` (D6); every job
  uses the composite action; job names unchanged (D2).
- `Test (cljs.test)`: `npm run test:coverage` (`shadow-cljs compile test` + `c8 node
  out/test.js`); `.c8rc.json` limits the report to `repulse.*` namespaces without tests;
  summary and per-file table appended to `$GITHUB_STEP_SUMMARY`.
- `Rust audio tests`: `taiki-e/install-action` for `cargo-llvm-cov`, then
  `cargo llvm-cov --manifest-path packages/audio/Cargo.toml --summary-only` → step summary.
- `Rust lint (clippy + fmt)`: drop `cargo test`.
- `Browser audio tests`, `Release build`: prebuilt wasm-pack.
- `scripts/vercel-build.sh`: download the same wasm-pack tarball (same SHA-256) instead of
  `cargo install`.
- `c8` becomes a devDependency (pinned in `package-lock.json`).

### 4. Split `lib.rs` (Rust, moves only)

```
packages/audio/src/
  lib.rs            mod declarations, crate docs, pub re-exports (AudioEngine, N_METERS, …)
  util.rs           engine_warn, lcg_next, arg/arg_str/positional, decay_rate, finite_or, lerp
  dsp/mod.rs        dsp/biquad.rs (Biquad), dsp/osc.rs (PolyBLEP, Wave, unison_layout)
  voices/mod.rs     Voice enum + impl, ActiveVoice, wrap_cycle, PHASE_WRAP
  voices/fm.rs      FM_PRESETS, fm_preset, fm_body_filters, fm_noise_amp
  voices/ks.rs      KS_PRESETS, ks_preset, ks_body_filters, ks_buf_cap
  voices/osc.rs     OscVoice        voices/noise.rs   NoiseVoice, NoiseColor
  voices/drum.rs    DRUM_VOICES, DrumModel, DrumVoice, drum_voice, drum_noise_seed
  inserts.rs        InsertParams, EnvSpec, Tl7cParams, VowelBank, FilterKind, Inserts, Mods
  sends.rs          meter/bus constants, Sends
  events.rs         EventParams, Scheduled, caps, parse_freq, params_v3, CurveType, Transition
  engine.rs         AudioEngine (both impl blocks, #[wasm_bindgen]), OUT_BOUND, clamp_out
  tests/            transition.rs, engine.rs, tl7a_insert.rs, sends.rs, tl7c.rs, syn6.rs,
                    declared in lib.rs with #[path] so module names stay *_tests
                    (+ existing alloc_count.rs, qa2_tests.rs, viz1_tests.rs stay where they are)
```

Private items become `pub(crate)`; nothing new becomes `pub`. `lib.rs` keeps
`pub(crate) use` globs so existing `use super::*` in test modules resolves. Check:
`cargo test` (incl. `golden_render_matches`, `render_is_allocation_free`), `cargo clippy
-- -D warnings`, `cargo fmt --check`, and `pkg/repulse_audio.{js,d.ts}` byte-identical to
step 0. Update the path in `voices_test.cljs` and the comments/docs listed above.

### 5. Split `core.cljs` (CLJS, moves only)

```
packages/core/src/repulse/core/
  base.cljs        rationals, limits, spans, events, pattern, core combinators, onsets,
                   app-left/right/both, joins, patterned args, speed      (lines 4–502)
  signals.cljs     Phase I combinators, TL2 RNG (*rand-seed*), signals, shaping (503–727)
  structure.cljs   TL3: euclid, boolean structure, repetition, windows, rotation, chunks,
                   meters (728–1078)
  windowing.cljs   TL3b (1079–1350); not `zoom`, which would clash with the var core/zoom
  random.cljs      TL4 + TL4b (1351–1663)
  layering.cljs    TL5 (1664–1819)
packages/core/src/repulse/core.cljs   facade: ns docstring + (def x sub/x) for all 200 public vars
```

Each sub-namespace requires only lower ones (base ← signals ← structure ← windowing ←
random ← layering, skipping links they don't need). `:refer-clojure :exclude` moves with the
names. `core/specs.cljs` stays. `core_test.cljs` is unchanged and still tests through
`repulse.core`. A check script (`scripts/check-facade.mjs`, used once in step 9, not
committed) confirms that every public name of the old `repulse.core` exists in the new one.

### 6. Split `audio.cljs` (CLJS, moves only)

```
app/src/repulse/audio/
  graph.cljs        graph state atoms, master chain, track nodes, meter slots, offline
                    graphs, output routing                        (16–92, 199–294)
  js_voices.cljs    JS fallback voices (295–603)
  js_inserts.cljs   JS-path per-event inserts, disconnect sweep (657–827)
  play.cljs         worklet dispatch, event-output, play-event, offline worklet
                    (604–656, 828–1174)
  scheduler.cljs    scheduler state, tweens, query errors, bpm, visual sync,
                    schedule-cycle!, playing?, audible-cycle (1175–1482, 1873–1884)
  meters.cljs       heard clock + per-track meters (1885–1967)
  tempo_sync.cljs   tap tempo, MIDI clock sync (1968–2035); not `tempo`, the alias of
                    repulse.tempo
app/src/repulse/audio.cljs   re-exports + AudioContext creation (worklet/recorder init),
                    song mode + capture, transport (93–198, 1483–1872)
```

Layering was checked with a def-level dependency scan: no sub-namespace uses anything
above it. Song mode/capture and the transport call each other (`tick!` → `stop!`,
`finish-capture!` → `stop!`), and the recorder message handler is capture code, so
context creation, capture and transport stay together in `repulse.audio`. The former
`(declare on-meter-buffer!)` is replaced by a private alias of `meters/on-meter-buffer!`.

Shared atoms (`ctx`, `scheduler-state`, `track-nodes`, `master-gain`, …) are defined
once in the lowest namespace that needs them and re-exported, so `reset!` on
`audio/scheduler-state` in tests still hits the same atom. If TEST2 lands after QA7, its
`engine-stats` belongs in `graph.cljs` and `capture-live!` next to the capture code in
`repulse.audio` (TEST2 had not landed when QA7 was implemented).

### 7. Assistant Markdown renderer

Move `inline-md` and `render-md-block` to `app/src/repulse/ui/markdown.cljs` (public,
pure); `assistant_panel.cljs` requires it. New `app/src/repulse/ui/markdown_test.cljs`,
registered in `test_runner.cljs`: headings, both list kinds, list continuation, inline
code, paragraphs, and HTML escaping of `<script>` input. Known issue found while writing
the tests (left unchanged, it is not a move): contrary to its docstring, `**x**` inside
backticks still becomes `<strong>`.

### 8. Long functions

- `eval-form` (`packages/lisp/src/repulse/lisp/eval.cljs`): each special-form branch
  becomes a private `eval-<form>` function; `eval-form` keeps the dispatch `cond` and the
  same branch order.
- `evaluate-staged*` (`eval_orchestrator.cljs`): split into `reset-eval-state!`,
  `run-code`, `result-value`, `probe-new-tracks`, `report-probe-error!`,
  `commit-success!`, `show-result!`, `hot-swap-underscore!`, `reconcile-declared!` and
  `report-track-warnings!`, called in the same order with the same arguments.

### 9. Docs

- `docs/ROADMAP-ARCHIVE.md` (D8), `ROADMAP.md` < 700 lines.
- `AGENTS.md`, `GEMINI.md`: one line each pointing to `CLAUDE.md`.
- `CLAUDE.md`: fix stale paths (`lib.rs` → module paths), mention `.nvmrc`/Node 24, move
  nothing else out.
- `.claude/commands/*.md`: update `lib.rs` paths; `auto-phase.md` and `groom.md` still
  read `ROADMAP.md` only (planned phases stay there); `implement-phase.md`,
  `create-phase.md` note that delivered sections live in the archive.
- `docs/ARCHITECTURE.md`, `docs/CONTRIBUTING.md`, `docs/SYNTHESIS-COVERAGE.md`: new module
  paths.

### 10. Verify

`npm run test:all`, `npx shadow-cljs compile app`, `npx shadow-cljs release app`,
`clj-kondo --parallel --fail-level warning --lint packages/ app/src/`, `cargo clippy`,
`cargo fmt --check`, `npm run check:ai-docs`, `npm run typecheck`, and
`/auto-phase --dry-run` selects the same next phase as before the archive move.

## Files to change

| Area | Files |
|---|---|
| CI | `.github/actions/setup/action.yml` (new), `.github/workflows/ci.yml`, `.github/workflows/lint.yml`, `.github/dependabot.yml`, `scripts/install-wasm-pack.sh` (new), `scripts/vercel-build.sh` |
| Toolchain | `.nvmrc` (new), `.c8rc.json` (new), `.gitignore`, `package.json`, `package-lock.json`, `rust-toolchain.toml` |
| Rust | `packages/audio/src/lib.rs` → `util.rs`, `dsp/`, `voices/`, `inserts.rs`, `sends.rs`, `events.rs`, `engine.rs`, `tests/` |
| Core | `packages/core/src/repulse/core.cljs`, `packages/core/src/repulse/core/{base,signals,structure,windowing,random,layering}.cljs` |
| App | `app/src/repulse/audio.cljs`, `app/src/repulse/audio/*.cljs`, `app/src/repulse/ui/{assistant_panel,markdown,markdown_test}.cljs`, `app/src/repulse/eval_orchestrator.cljs`, `packages/lisp/src/repulse/lisp/eval.cljs`, `packages/core/src/repulse/test_runner.cljs`, `app/src/repulse/voices_test.cljs` + path comments |
| Docs | `ROADMAP.md`, `docs/ROADMAP-ARCHIVE.md` (new), `AGENTS.md`, `GEMINI.md`, `CLAUDE.md`, `.claude/commands/*.md`, `docs/{ARCHITECTURE,CONTRIBUTING,SYNTHESIS-COVERAGE}.md` |

## Definition of done

- [ ] All workflows use the composite setup action and Node 24. `.nvmrc` and `engines` match.
- [ ] No job and no Vercel build compiles `wasm-pack` from source; `cargo test` runs once.
      Wall time of a code PR is recorded before (11 min 15 s) and after in the PR.
- [ ] CI and Lint run on pushes to `dev` and `main`; required check names unchanged.
- [ ] Coverage summaries appear in the job summary for CLJS and Rust.
- [ ] `lib.rs`, `core.cljs` and `audio.cljs` are each under 800 lines; no new file over
      1,000 lines except the moved `syn6` test module. All tests pass unchanged, golden
      renders (QA2) are identical, WASM JS bindings are byte-identical.
- [ ] Markdown renderer has its own namespace and tests; `eval-form` and
      `evaluate-staged*` are split into named steps.
- [ ] `ROADMAP.md` is under 700 lines (owner decision 2026-12-03: archive delivered,
      deferred and split sections verbatim and leave planned sections unreworded; that
      leaves ~670 lines, not the outline's 600), and the pipeline still selects the
      correct next phase (table statuses match the former section headings).
- [ ] `AGENTS.md` and `GEMINI.md` point to `CLAUDE.md`; no doc references `lib.rs` for code
      that moved.
- [ ] `npm run test:all`, `npx shadow-cljs compile app` and clj-kondo are clean.

## What NOT to do

- Don't change behaviour while splitting files. Moves and renames only.
- Don't rename CI jobs (required status checks are bound to their names).
- Don't add coverage thresholds that fail CI in this phase.
- Don't change the auto-phase pipeline's selection rules or usage gate.
- Don't change the Vercel project's Node setting or `vercel.json`.
- Don't wire TEST4's opt-in e2e pieces into CI here. TEST4 (merged into `dev` while this
  phase was in review) left the Firefox/WebKit projects (`REPULSE_E2E_BROWSERS=all`,
  `@cross` tests, `npm run test:e2e:browsers`) and the e2e coverage summary
  (`npm run test:e2e:coverage` → `coverage/e2e/summary.md`) for CI. They are a follow-up
  (job summary, no threshold), not part of QA7's delivered scope.
