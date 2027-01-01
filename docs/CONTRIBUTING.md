# Contributing to REPuLse

This guide covers how work on REPuLse is organised, how to set up a development environment,
the most common kinds of change, and what CI checks. For how the layers work internally, read
[ARCHITECTURE.md](ARCHITECTURE.md). The binding rules (coding conventions, phase workflow)
are in [CLAUDE.md](../CLAUDE.md).

---

## How work is organised

REPuLse is developed in **phases**. A phase is one self-contained feature or change with a
written spec.

- [ROADMAP.md](../ROADMAP.md) lists every phase and its status (`📋 *planned*` or
  `✅ *delivered*`). It is the single source of truth — there is no other status table. Its
  top section groups the phases into four milestones and defines the *Implementation order*.
- [PROMPTS/](../PROMPTS/) holds one spec per phase (`PROMPTS/PHASE-<ID>.md`): background,
  files to change, and a definition-of-done checklist.

Every phase carries an **automation marker** (defined at the top of ROADMAP.md):

| Marker | Meaning |
|---|---|
| 🤖 auto | Can be implemented and verified unattended |
| 🤖👂 auto + human check | Implemented unattended, but delivered only after a human listen or hardware check |
| 🧑 human-in-loop | Needs hardware or external software throughout |

### Branches

| Branch | Role | Who updates it |
|---|---|---|
| `dev` | Integration branch. All work — phases, fixes, docs — goes here by PR. | Anyone, by PR with green CI (auto-merge allowed) |
| `main` | Released state. | Only `dev` → `main` release PRs, merged by a maintainer |

Work branches start from the latest `dev`: `feat/phase-<id>` for a phase, `docs/phase-<id>`
for a spec, `fix/<slug>` or `docs/<slug>` otherwise. The automated pipeline uses `auto/<id>`.

`main`'s ruleset restricts updates to maintainers, so **auto-merge cannot merge into `main`**
— a PR against `main` fails with "Cannot update this protected ref". Target `dev`.

### Workflow

| Step | What to do |
|---|---|
| 1. Propose | Open an [issue](https://github.com/tissanr/REPuLse/issues) describing the idea, or comment on an existing one to claim a planned phase. |
| 2. Spec | For a new phase, write `PROMPTS/PHASE-<ID>.md` with milestone, automation marker and dependencies, add a `## Phase <ID> — Title 📋 *planned*` section and a row in the *Implementation order* table to ROADMAP.md, and open a PR against `dev`. |
| 3. Branch | Create a work branch from the latest `dev` (names above). |
| 4. Implement | Follow the spec's "Files to change" table and the conventions in CLAUDE.md. |
| 5. Finish | Meet the [definition of done](#definition-of-done) below. |
| 6. Pull request | Open a PR against `dev` (format below). It merges once CI is green. |
| 7. Release | A maintainer merges `dev` → `main` and tags a release (`/create-release`). |

Small fixes that are not part of a phase (typos, bug fixes, dependency updates) skip steps 2
and 5 — branch from `dev`, fix, open a PR against `dev`.

### Automated pipeline

Feature ideas start as **Story** issues (issue template *Story*: *As a … I want … so
that …*). `/auto-phase` runs hourly from a usage-gated scheduled task and does one unit of
work per run:

- **Grooming** (`/groom`): checks new stories against the code and roadmap, answers or asks
  on the issue, and groups new ones into a **phase-proposal PR** against `dev` that may only
  change `PROMPTS/*.md` and `ROADMAP.md`. Markdown-only PRs skip the heavy CI jobs; the
  *Phase proposal guard* check enforces the file limit. Merging the proposal approves the
  phase; review comments get the proposal revised on the next run.
- **Implementation:** the next approved 🤖 or 🤖👂 phase from the *Implementation order*
  table, in its own worktree on `auto/<id>`. It expands outline specs, implements,
  verifies, and opens a PR labelled `auto-phase`. 🤖 PRs auto-merge when CI is green;
  🤖👂 PRs are labelled `needs-review` and wait for the human check and merge. They never
  stop the pipeline: it goes on with the next phase and keeps the waiting PRs merged with
  `dev` and green.

The pipeline notifies the owner when something waits for them, and stops on the
`needs-human` label. The full rules are in `.claude/commands/auto-phase.md` and
`.claude/commands/groom.md`.

### Definition of done

A phase is delivered only when **all** of these hold:

1. **Verified.** `npm run test:all` passes. For docs-only changes `npm test` is enough — say
   why in the PR.
2. **Documented.** [USAGE.md](USAGE.md) lists every new built-in, effect or parameter with at
   least one example. README.md is updated if user-facing syntax or the quick start changed.
3. **Marked delivered.** In ROADMAP.md, `📋 *planned*` becomes `✅ *delivered*`, followed by a
   **Delivered:** list matching the style of the existing phases. A 🤖👂 phase is marked
   delivered only after its human check.
4. Docs are committed together with (or immediately after) the implementation.
5. **Test protocol.** The PR description ends with a `## Test protocol` section (below).

### Commits and pull requests

Commit messages use conventional-commit prefixes: `feat:`, `fix:`, `refactor:`, `docs:`, … A
phase implementation is committed as `feat: implement Phase <ID> — <short title>`.

The PR description starts with a `## Summary` (1–3 bullets: what changed and why) and ends
with a `## Test protocol`: a task list the reviewer works through in the browser and ticks off
on GitHub. One checkbox per test, each with a pasteable snippet and a concrete expected
outcome:

```markdown
## Test protocol

Setup: `npm run dev:full`, open http://localhost:3000. Evaluate each snippet with Alt+Enter.

### New features
- [ ] **1. Stereo sweep.** `(pan sine2 (fast 8 (seq :hh)))`
  Expected: 8 hats per cycle moving centre → right → centre → left, smoothly.

### Regressions
- [ ] **2. Basic playback.** `(seq :bd :sd :bd :sd)`
  Expected: kick and snare alternate, 4 hits per cycle.
```

Cover every new built-in, message and changed behaviour plus at least two nearby
regressions. "Expected" must be concrete — what you hear and see, never "works correctly".
For changes without runtime behaviour (docs, tooling), write `No runtime behaviour changed.`
and the commands that verify it. The full rules are Rule 5 in [CLAUDE.md](../CLAUDE.md).

A PR's test protocol lists only what a human must check. Anything deterministic gets an
e2e or unit test in the same PR, and the protocol item points at it (for example
`e2e/editor.spec.ts › E4: Ctrl/Cmd+K S wraps numbers in (slider …)`). What stays in the
protocol is what needs ears, a MIDI device, a DAW, a login, an AI key, the Supabase SQL
editor or the deployment itself. [TESTPLAN.md](TESTPLAN.md) lists, item by item, which
checks of the v0.1.1 release protocol are automated and which are not.

### Claude Code commands

The repository ships [Claude Code](https://claude.com/claude-code) slash commands in
`.claude/commands/` that automate the workflow above:

| Command | Does |
|---|---|
| `/evaluate-idea <idea>` | Assesses an idea and suggests where it fits in the roadmap |
| `/create-phase <idea>` | Writes the spec and the planned ROADMAP entries, opens a PR against `dev` (step 2) |
| `/implement-phase <ID>` | Implements a phase on its own branch, updates the docs, marks it delivered and opens a PR against `dev` (steps 3–6) |
| `/groom` | Turns open *Story* issues into phase-proposal PRs against `dev` |
| `/auto-phase` | Unattended: grooms stories, or implements the next approved 🤖/🤖👂 phase end to end |
| `/commit-push-pr` | Verifies, commits, pushes and opens a PR against `dev` in the format above |
| `/update-docs` | Brings README, ROADMAP and `docs/` in line with the code |
| `/create-release` | Drafts release notes, bumps the version via PR and tags the release on `main` (step 7) |

---

## Development setup

**Requirements:** Node.js 20+, Java 21+ (shadow-cljs 3 needs it), Rust +
[wasm-pack](https://rustwasm.github.io/wasm-pack/) (for the WASM synthesis engine).

```bash
git clone https://github.com/tissanr/REPuLse.git
cd REPuLse
npm install
npm run build:wasm   # build the Rust/WASM engine; repeat after changing packages/audio
npm run dev          # shadow-cljs watch with hot reload on http://localhost:3000
```

`npm run dev:full` runs both steps in one go. Without the WASM build the app falls back to a
JavaScript synthesis engine, which is enough for most work outside `packages/audio`.

Each git worktree needs its own `npm install` and `npm run build:wasm`.

### Backend features (optional)

Patterns, audio, the editor and plugins need no backend. Sign-in, the community snippet
library and the AI assistant go through the serverless functions in `api/`, so they need the
Vercel dev server:

```bash
vercel link                    # once: connect the checkout to the Vercel project
vercel env pull .env.local     # fetch the Supabase variables (file is gitignored)
vercel dev                     # app + /api functions
```

Without access to the Vercel project, copy `.env.local.example` to `.env.local` and fill in your own
Supabase project's values — see [DEPLOYMENT.md](DEPLOYMENT.md) for setting one up.

---

## Repository layout

```
packages/
  core/      Pattern algebra — pure CLJS, no DOM, no audio
             core.cljs (patterns), theory.cljs (scales, chords), params.cljs, envelope.cljs
  lisp/      REPuLse-Lisp reader and evaluator
             builtins/ — language built-ins grouped by topic (pattern, music, params, …)
  audio/     Rust crate → WASM synthesis engine (runs in an AudioWorklet)
app/
  src/repulse/
    app.cljs                Bootstrap: wires all modules together
    eval_orchestrator.cljs  Evaluates the editor buffer and routes results
    audio.cljs              Lookahead scheduler + AudioWorklet bridge
    env/builtins/           App-layer built-ins (tracks, fx, samples, MIDI, …)
    ui/                     Editor, outline + status head + inspector, timeline, snippet panel, AI panel
    ai/                     AI assistant (agent loop, tools, providers)
    lisp-lang/              CodeMirror language support (grammar, completions, hover)
    content/                Demos, tutorial, built-in metadata (builtin_meta.edn)
  public/
    plugins/                Built-in effect and visual plugins (JS)
api/         Vercel serverless functions (auth, snippets, AI proxy)
e2e/         Playwright tests (offline and live audio, mocked MIDI and network)
scripts/     Test runner, AI-docs generator, Vercel build script
PROMPTS/     Phase specs, one per phase
docs/        User and contributor documentation
```

ARCHITECTURE.md has the detailed module map and dependency rules.

---

## Common changes

### Adding a built-in function

1. **Implement it** in the right layer:
   - Pure pattern or music functions (no DOM, no audio): in the matching namespace in
     `packages/core/src/repulse/` (`core.cljs`, `theory.cljs`, `params.cljs`, …), then expose
     it in the matching map in `packages/lisp/src/repulse/lisp/builtins/`.
   - Functions with side effects (audio, DOM, network): in the matching file in
     `app/src/repulse/env/builtins/` (`tracks.cljs`, `fx.cljs`, `samples.cljs`, …).
2. **Test it.** Every function in `packages/core` needs a `cljs.test` unit test in the
   namespace's `*_test.cljs` file (e.g. `core_test.cljs`, `theory_test.cljs`). A new test
   namespace must also be added to `packages/core/src/repulse/test_runner.cljs`.
3. **Make the editor and the AI assistant know it:**
   1. Add an entry to `app/src/repulse/content/builtin_meta.edn` with every required key:
      `:type`, `:detail`, `:signature`, `:doc`, `:category`, `:returns`, `:side-effects`,
      `:examples` (at least one) and `:see-also`
   2. Run `npm run gen:ai-docs` — it generates completions, hover docs, the grammar's
      `BuiltinName` region, `parser.js`, `parser.terms.js` and `docs/ai/builtins.json`
4. **Document it** in [USAGE.md](USAGE.md) with at least one example.

Commit the `.edn` together with the generated files (`builtins.generated.js`, the grammar,
`parser.js`, `parser.terms.js`, `builtins.json`) and never edit those by hand — CI fails on
drift.

### Adding a synthesized voice

Voices live in `packages/audio/src/voices/` (the `Voice` enum in `voices/mod.rs`, one file per model). Read the "WASM synthesis — architectural
decisions" section of [CLAUDE.md](../CLAUDE.md) first: the render callback must stay
allocation-free. Rebuild with `npm run build:wasm` and test with `npm run test:rust`.

### Writing a plugin

See [PLUGINS.md](PLUGINS.md).

---

## Testing

```bash
npm test              # CLJS unit and integration tests (core, lisp, selected app namespaces)
npm run test:rust     # Rust AudioEngine tests
npm run test:e2e      # Playwright browser tests (offline + live audio)
npm run test:all      # all three
npm run test:e2e:coverage   # e2e with V8 coverage → coverage/e2e/summary.md
npm run test:e2e:browsers   # also Firefox and WebKit, @cross tests only
```

Before the first `npm run test:e2e`, install the browser once:
`npx playwright install chromium`.

**Before pushing a ClojureScript change, also run `npx shadow-cljs compile app`.** The test
build only compiles namespaces reachable from `test_runner.cljs`; app-layer code such as
`env/builtins/` and most of `ui/` is compiled only by the app build, so bracket mismatches and unresolved or
unused requires there show up nowhere else.

Most browser tests render audio with an `OfflineAudioContext` and a JavaScript backend (or
read the WAV of `(export …)` from the full app). The live production path (AudioWorklet +
WASM in a real `AudioContext`) has its own helpers (Phase TEST2):

- `e2e/helpers/live.ts` — `loadLive`, `playAndCapture`, `captureLive` (records the live
  master output), `engineStats` / `waitForIdleEngine` (the WASM engine's voice and drop
  counters).
- `e2e/helpers/midi-mock.ts` — `installMidiMock` (fake `requestMIDIAccess` with recording
  outputs), `midiSent`, `midiReceive`.
- `e2e/helpers/sample-fixtures.ts` — `routeFixtureRepo` serves `github:test/repo` from
  `e2e/fixtures/samples/`, so `(samples! "github:…")` runs without the network.

The e2e server (`scripts/serve-static.mjs`) sends the
`vercel.json` headers, including the CSP, so a CSP violation fails `e2e/smoke.spec.ts`. [TESTPLAN.md](TESTPLAN.md) has the
full coverage map.

**Generated and fuzz tests (Phase TEST4).** `e2e/gen-examples.spec.ts` evaluates every example in
`builtin_meta.edn`, so a new built-in is tested as soon as its examples are written: make each
example runnable on its own. `e2e/fuzz.spec.ts` runs 200 generated programs from a fixed seed
(the seed is in the test title). To reproduce a failure, run
`REPULSE_FUZZ_SEED=<seed> npx playwright test e2e/fuzz.spec.ts`; the failing program is also
written to `test-results/fuzz-<seed>-<index>.lisp`. `REPULSE_FUZZ_N=2000` runs more programs.
A crash you cannot fix goes into `e2e/fixtures/fuzz-known.txt` with a reason.

**E2E coverage.** `npm run test:e2e:coverage` runs the suite on Chromium with V8 coverage and
writes `coverage/e2e/summary.md` (per-namespace function and byte coverage, sorted from the
lowest, plus every never-called function) and `coverage/e2e/summary.json`. Use it to find the
code no e2e test reaches. `npm run test:e2e:browsers` adds Firefox and WebKit for the tests
tagged `@cross` (install them first: `npx playwright install firefox webkit`).

---

## CI pipeline

Every pull request and every push to `main` runs these jobs:

| Job | Workflow | What it runs |
|---|---|---|
| Test (cljs.test) | `ci.yml` | `npm test` |
| Rust audio tests | `ci.yml` | `cargo test` in `packages/audio` |
| Browser audio tests | `ci.yml` | `npm run test:e2e` (Playwright, Chromium) |
| AI docs drift check | `ci.yml` | `npm run check:ai-docs` — regenerates `builtins.generated.js`, the grammar `BuiltinName` region, parser and `builtins.json`, then fails on any diff |
| Release build | `ci.yml` | `npm run build:wasm && npx shadow-cljs release app` |
| CLJS lint | `lint.yml` | `clj-kondo` 2025.10.23 on `packages/` and `app/src/` — fails on warnings and errors |
| TypeScript type-check | `lint.yml` | `npm run typecheck` (the `api/` functions) |
| Rust lint | `lint.yml` | `cargo test`, `cargo clippy -- -D warnings`, `cargo fmt --check` |
| Grammar drift check | `lint.yml` | `npm run gen:grammar`, then fails if `parser.js` or `parser.terms.js` changed |

To reproduce the Rust lint locally, run the three cargo commands inside `packages/audio/`.

Dependabot opens grouped update PRs for npm packages (weekly) and GitHub Actions (monthly).

---

## Deployment

Vercel deploys automatically: every branch gets a preview deployment, and `main` goes to
production. No manual steps are needed. [DEPLOYMENT.md](DEPLOYMENT.md) covers the one-time
project setup.
