# REPuLse — Architecture

REPuLse is structured as a monorepo of three packages wired together by a browser app.
The design principle is strict layering: each layer knows only about the layer below it.

---

## Package dependency graph

```
app  ──────────────────►  packages/lisp  ──►  packages/core
 │                                              (pure, no deps)
 └──────────────────────────────────────────►  packages/core
 │
 └── packages/audio  (Rust/WASM, loaded by worklet.js on the audio thread)
 └── Web Audio API (browser)
 └── Strudel CDN (sample manifests)
```

- `core` has zero dependencies beyond `cljs.core`
- `lisp` depends on `core`, knows nothing about audio or DOM
- `audio` (Rust) is a standalone WASM crate; it has no knowledge of ClojureScript or the DOM
- `app` depends on `core` and `lisp`; owns all side effects (audio, DOM, network)

---

## Layer 1 — `packages/core`: Pattern algebra

**Source:** `packages/core/src/repulse/core.cljs`

A **Pattern** is a pure value:
```clojure
{:query (fn [timespan] [event ...])}
```

A **timespan** is `{:start rational :end rational}` where rationals are `[numerator denominator]`
vectors. All time arithmetic uses exact rational numbers — no floats until rendering.

An **event** is:
```clojure
{:value anything          ; the payload
 :whole {:start r :end r} ; logical cycle slot
 :part  {:start r :end r} ; active slice (trimmed to query span)
}
```

`:whole` is `nil` for **continuous (analog) events** produced by signals such as `sine`
or `rand`: they exist at every point in time and have no onset, so they never trigger
sound by themselves (see `core/analog?`, `core/query-onsets`).

### Core combinators

| Function | Signature | Description |
|---|---|---|
| `pure` | `value → Pattern` | One event per cycle |
| `seq*` | `[value] → Pattern` | N values spread evenly |
| `stack*` | `[Pattern] → Pattern` | Merge event streams |
| `fast` | `rational, Pattern → Pattern` | Speed up |
| `slow` | `rational, Pattern → Pattern` | Slow down |
| `rev` | `Pattern → Pattern` | Reverse within cycle |
| `every` | `n, fn, Pattern → Pattern` | Conditional transform |
| `fmap` | `fn, Pattern → Pattern` | Value transform |

---

## Layer 2 — `packages/lisp`: Reader + evaluator

**Source:** `packages/lisp/src/repulse/lisp/`

### Reader (`reader.cljs`)

A hand-written recursive-descent parser. Input: source string. Output: ClojureScript
data structures (numbers, strings, keywords, symbols, lists, vectors).

No tokeniser phase — the reader directly produces a parse tree in a single pass.

### Evaluator (`eval.cljs`)

A classic environment-based interpreter:
- **Environment**: a plain CLJS map `{name → value}`
- **`eval-form`**: walks the AST, dispatches on type
- Special forms: `def`, `let`, `fn`, `if`, `do`
- Everything else is a function call
- Levenshtein distance on unknown symbols for typo hints

The environment is created once by `make-env` (in `eval.cljs`) and passed through
each evaluation. `def` writes into a mutable `defs` atom attached to the environment
as `:*defs*`; symbol lookup checks both the env map and `@(:*defs* env)` so that
`def`-bound names are visible in subsequent evaluations.

### Builtin sub-namespaces (`lisp/builtins/`)

`make-env` is a thin assembler — it merges 8 focused builtin maps then adds the
`bpm`/`stop` closures and metadata atoms:

| Namespace | Builtins |
|---|---|
| `builtins/pattern` | `seq`, `stack`, `pure`, `fast`, `slow`, `rev`, `every`, `fmap`, `euclidean`, `cat`, `late`, `early`, `sometimes`, `often`, `rarely`, `sometimes-by`, `degrade`, `degrade-by`, `choose`, `wchoose`, `jux`, `jux-by`, `off`, `~`, `alt` |
| `builtins/math` | `+`, `-`, `*`, `/`, `=`, `not=`, `<`, `>`, `<=`, `>=`, `not`, `mod`, `quot`, `abs`, `max`, `min` |
| `builtins/music` | `scale`, `chord`, `transpose` |
| `builtins/params` | `amp`, `attack`, `decay`, `release`, `pan`, `rate`, `begin`, `end`, `loop-sample`, `comp`, `tween`, `env` |
| `builtins/collection` | `get`, `assoc`, `merge`, `keys`, `vals`, `conj`, `apply`, `list`, `count`, `nth`, `first`, `rest`, `empty?`, `cons`, `concat`, `vec`, `map`, `filter`, `reduce`, `range`, `str`, `symbol`, `keyword`, `name`, `identity` |
| `builtins/types` | `number?`, `string?`, `keyword?`, `map?`, `seq?`, `vector?`, `nil?` |
| `builtins/synth` | `saw`, `square`, `noise`, `fm`, `synth`, `sound` |
| `builtins/arrangement` | `arrange`, `play-scenes` |

Shared utilities (`sourced?`, `unwrap`, `source-of`, `->num`) live in `util.cljs`
and are re-exported from `eval.cljs` for backward compatibility.

### Public API (`core.cljs`)

```clojure
(eval-string source env)
;; => {:result value} | {:error message}
```

---

## Layer 3 — `packages/audio`: Rust/WASM PCM synthesis engine

**Source:** `packages/audio/src/` (`lib.rs` lists the modules: `engine.rs` AudioEngine, `voices/` voice models, `dsp/` Biquad + oscillators, `inserts.rs`, `sends.rs`, `events.rs`)
**Build:** `wasm-pack build packages/audio --target web --out-dir pkg`
**Output:** `app/public/repulse_audio.js` + `app/public/repulse_audio_bg.wasm`

A pure PCM synthesis engine with no web-sys dependency. It has no knowledge of the
Web Audio API node graph — it only generates raw `Float32Array` samples.

### Public WASM API

```rust
AudioEngine::new(sample_rate: f32) -> AudioEngine
AudioEngine::trigger(&mut self, value: &str, time: f64)          // also trigger_v2, trigger_v3
AudioEngine::render_block(&mut self, n_samples: u32, current_time: f64) -> *const f32
AudioEngine::render_block_buses(&mut self, n_samples: u32, current_time: f64) -> *const f32
AudioEngine::process_block(&mut self, n_samples: u32, current_time: f64) -> Float32Array
AudioEngine::stop_all(&mut self)
```

- `trigger(value, time)` — validates the event, **builds its voice** (buffers, filters,
  seed) and inserts it into the pending queue, sorted by onset time. Non-finite times,
  invalid frequencies (non-finite, ≤ 0, > 1 MHz) and unknown drum voices are dropped;
  amp/attack/decay/pan are made finite and clamped (Phase QA2). At most 8192 events
  wait in the queue.
- `render_block(n, t)` — called once per audio render quantum (128 samples by default);
  moves due voices from the queue into the active set (at most 256 voices sound at
  once; a due voice at the cap steals one — a dead voice, else the oldest released,
  else the quietest — which fades out over 5 ms in one of 64 extra pre-reserved slots,
  Phase QA6), sums all active voices, prunes silent voices, finished steal fades and voices
  that produced a non-finite sample, and returns a pointer to the mixed samples in a
  pre-allocated buffer in WASM memory. Performs no heap allocation.
  `render_block_buses` does the same for the dry + orbit send buses.
- `process_block(n, t)` / `process_block_buses(n, t)` — the same render, copied into
  a new `Float32Array` (kept for compatibility; not used by `worklet.js`).
- `stop_all()` — clears all voices and pending events immediately
- `invalid_drops()`, `queue_cap_drops()`, `voice_cap_drops()`, `nonfinite_kills()` —
  saturating counters of dropped events and killed voices (not reset by `stop_all`)
- `meter_next(slot)` — Phase VIZ1: the next triggered event (any trigger kind) is
  metered on slot 0–15 (any other value: not metered). `worklet.js` calls it right
  before a trigger whose message carries a `meter` field.
- `meter_snapshot()` / `meter_snapshot_len()` — Phase VIZ1: fills a pre-allocated
  buffer and returns a pointer to it: per slot the last 2048 mono dry samples (oldest
  first), then 16 peaks (decaying 20 dB/s), then 16 RMS values. No allocation.

### Synthesized voices

| Value | Voice | Description |
|---|---|---|
| `"bd"` | Kick | Sine sweep 150 → 40 Hz, amplitude envelope |
| `"sd"` | Snare | LCG noise through biquad bandpass + 180 Hz sine crack |
| `"hh"` | Hi-hat (closed) | LCG noise through highpass, 45 ms decay |
| `"oh"` | Hi-hat (open) | LCG noise through highpass, 350 ms decay |
| `"<N>"` | Tone | Phase accumulator sine at frequency N Hz |

All noise uses a deterministic LCG (Linear Congruential Generator) — no `Math.random()`.
Biquad filters use Direct Form I with per-sample coefficient update.

---

## Layer 4 — `app`: Browser application

**Source:** `app/src/repulse/`

### `audio.cljs` — Web Audio scheduler + AudioWorklet bridge

Implements the [lookahead clock pattern](https://web.dev/articles/audio-scheduling):
- `setInterval` fires every **25ms**
- Looks ahead **200ms** and schedules any events in that window
- Events are scheduled using `AudioContext.currentTime` (sample-accurate)
- Cycle duration is configurable (`set-bpm!`); default 120 BPM = 2.0s/cycle

At startup, `get-ctx` first calls `build-master-chain!` to create a permanent master
signal chain:

```
WorkletNode ──► masterGain ──► FX, output stage ──► analyser ──► destination
```

- `masterGain` (GainNode, value 1.0) — master volume control point
- `analyser` (AnalyserNode, fftSize 2048, smoothing 0.8) — exposed to visual plugins

Then `init-worklet!` is called:
1. Resolves `worklet.js` from the app public base and calls `audioWorklet.addModule(...)` to register the processor
2. Creates an `AudioWorkletNode` connected to `masterGain` (not `destination` directly)
3. Fetches the WASM bytes from the app public base and sends them to the worklet in an `init` message
4. On `ready` reply, sets `worklet-ready?` to `true` and logs the active backend

The JS fallback synth voices also connect to `masterGain` via the `output-node` helper.

Sound dispatch in `play-event`:
1. `:_` → silence (no-op)
2. Map `{:bank k :n i}` → sample lookup → `samples/play!`
3. Keyword → sample registry → `worklet-trigger!` → JS synth fallback
4. Number → `worklet-trigger!` (frequency string) → JS sine fallback

The two-tier fallback chain:
- **AudioWorklet + WASM** (preferred) — console: `[REPuLse] audio backend: audioworklet+wasm`
- **JS synthesis** (fallback) — console: `[REPuLse] audio backend: clojurescript synthesis`

### `midi.cljs` / `midi_clock.cljs` — Web MIDI (Phase QA6)

- **One access request per page:** every MIDI built-in (`midi-map`, `midi-out`,
  `midi-sync!`, `midi-clock-out!`) goes through `repulse.midi/ensure-access!`.
- **One input dispatcher:** `dispatch!` is the `onmidimessage` of every input (set on
  grant and again on `access.onstatechange` for hot-plugged ports, which also refreshes
  the output list). It fans each message out to a handler registry (`add-handler!` /
  `remove-handler!`) keyed `:cc` (CC mapping), `:clock` (registered by
  `audio/set-midi-sync!`, removed by `(midi-sync! false)`) and `:capture` (registered by
  `repulse.midi-capture` while a take runs). A handler that throws is logged; the others still run.
- **Clock in** (`audio.cljs`): pulses are stamped with `MIDIMessageEvent.timeStamp`;
  `repulse.midi-clock/clock-in-step` averages 24 intervals (one beat) and applies the
  tempo through `set-bpm!` at most once per beat.
- **Clock out** (`audio.cljs`): a 25 ms pump sends `0xF8` with timestamps for the pulses
  in the next 0.2 s (1.5 s in a hidden tab). `repulse.midi-clock/pulse-times` places them
  on the scheduler's tempo anchor (96 pulses per cycle), keeping the previous tempo
  segment so a tempo change moves the spacing at the bar where the audio changes.
- **Shared timestamps:** clock pulses and `midi-out` notes use one smoothed
  AudioContext → `performance.now()` offset (`midi-clock/smooth-offset`).

### `capture.cljs` / `midi_capture.cljs` — MIDI capture (Phase SK3)

- `repulse.capture` is pure: MIDI bytes → messages → notes (positions in bars) → grid →
  mini-notation code, plus argument parsing, click times, take timing and the message texts.
- `repulse.midi-capture` runs one take: the `:capture` input handler, a 25 ms pump that
  schedules the click as plain oscillators (so cancelling silences them) and ends the take.
  It maps event timestamps to audio time with the same smoothed offset as MIDI out, i.e. to
  the moment the click was *heard*.
- `ui/capture_dialog.cljs` is the dialog (setup, take, review). `outline/scale-at` and
  `outline/insertion` find the scale under the cursor and place the code. The built-in
  `capture!` reaches the dialog through `builtins/init!` (`:capture!-fn`).

### `worklet.js` — AudioWorkletProcessor

**Source:** `app/public/worklet.js`

A plain JavaScript file (not processed by shadow-cljs/Closure Compiler) that runs on the
dedicated audio render thread inside an `AudioWorkletGlobalScope`.

- On `init` message: calls `init(wasmModule)` with the pre-compiled `WebAssembly.Module`
  received from the main thread, constructs `AudioEngine(sampleRate)`, posts `ready`
- On `trigger` message: calls `engine.trigger(value, time)`
- On `stop` message: calls `engine.stop_all()`
- `process(_inputs, outputs)`: calls `engine.render_block(n, currentTime)` (or
  `render_block_buses` for the 9-output node) and copies the samples from a cached
  `Float32Array` view of WASM memory into the output channels. The view is rebuilt
  only when the pointer changes or WASM memory grew — no typed array per block

The WASM module is compiled on the main thread via `WebAssembly.compileStreaming` and sent
via `postMessage` (structured-clone serialises `WebAssembly.Module`). This avoids the
`AudioWorkletGlobalScope` ban on dynamic `import()`. The worklet imports
`worklet-polyfills.js` first to provide `TextDecoder`/`TextEncoder`, which the wasm-pack
glue calls at module top-level before the worklet scope has them available.

### `samples.cljs` — Sample loader

Fetches two manifests from Strudel's CDN at startup:
- `https://strudel.b-cdn.net/dirt-samples.json` — TidalCycles Dirt-Samples
- `https://strudel.b-cdn.net/tidal-drum-machines.json` — Drum machine library

`get-buffer!` returns a `Promise<AudioBuffer>`, deduplicating concurrent requests
and caching decoded buffers. `play!` uses `max(scheduledTime, currentTime)` to
handle first-load latency gracefully.

**External sample loading (Phase 9):**

`load-external!` is the router called by the `(samples! url)` Lisp built-in:

| URL form | Handler |
|---|---|
| `"github:owner/repo"` | `load-github!` — queries GitHub tree API, groups audio by folder |
| `"github:owner/repo/branch"` | `load-github!` on the named branch |
| `"https://…/samples.edn"` | `load-lisp-manifest!` — parses via `repulse.lisp.reader` |
| any other URL | `load-manifest!` — existing Strudel JSON handler |

REPuLse Lisp manifest format (`.edn`):
```clojure
{:_base "https://raw.githubusercontent.com/user/repo/main/samples/"
 :kick  ["kick1.wav" "kick2.wav"]
 :snare ["snare1.wav"]}
```
Keywords become bank names; `:_base` is prepended to relative filenames.
Parsed by the existing reader — no new dependencies required.

### `plugins.cljs` — Plugin registry

Maintains a map of `plugin-name → {:plugin js-obj :type keyword}`.

```clojure
(register! plugin host)   ; validate/normalize, call .init, replace existing registration
(unregister! name)        ; calls .destroy, removes from registry
(visual-plugins)          ; returns all registered :visual plugins
```

`register!` validates plugin identity, type, and required methods before calling
`init`. Optional protocol methods are normalized to safe defaults, and effect
plugins are checked again when `createNodes(ctx)` returns its audio graph. Missing
methods or invalid `{inputNode, outputNode}` results produce descriptive errors at
the boundary rather than a silent failure later.

Plugins are ES module default exports. Two authoring styles are supported:

- **Class style** — extend `VisualPlugin` or `EffectPlugin` from `app/public/plugin-base.js`.
  The base classes set `type` automatically and provide default no-op implementations for
  optional methods.
- **Plain object style** — export a literal object with the required methods; optional
  methods are installed by the registry when absent.

See [`docs/PLUGINS.md`](PLUGINS.md) for the complete protocol, Host API, worked examples,
and registration rules.

The built-in visual plugins live under `app/public/plugins/` and are auto-loaded
at startup:

| Plugin | File | Library |
|--------|------|---------|
| oscilloscope | `oscilloscope.js` | hand-rolled canvas |
| spectrum | `spectrum.js` | [audiomotion-analyzer](https://audiomotion.dev) (CDN, pinned) |

Third-party plugins can be loaded at runtime, including p5.js sketch plugins:

```lisp
(load-plugin "/plugins/oscilloscope.js")
(load-plugin "/plugins/spectrum.js")
(load-plugin "/plugins/p5-waveform.js")
(load-plugin "https://example.com/my-plugin.js")
```

#### p5-base shared loader pattern

`app/public/plugins/p5-base.js` exports `makeP5Plugin(name, version, sketchFn)`.
It loads p5.js from CDN once (shared across all p5 plugins via a module-level
promise) and returns a `VisualPlugin` instance whose `mount`/`unmount` lifecycle
wraps `new P5(sketchFn, container)` / `p5instance.remove()`. Sketch authors
only need to implement `p.setup` and `p.draw`; the analyser and audioCtx are
forwarded via closure.

### `fx.cljs` — Effect chain manager

**Source:** `app/src/repulse/fx.cljs`

Maintains an ordered vector of effect plugin entries and manages the audio graph wiring
between them.

```clojure
(defonce chain (atom []))   ; [{:name "reverb" :plugin js-obj :input node :output node} ...]

(add-effect! plugin)              ; call createNodes, append to chain, rewire
(remove-effect! effect-name)      ; destroy plugin, remove from chain, rewire
(set-param! effect-name param value) ; forward to plugin.setParam
(bypass! effect-name enabled)     ; forward to plugin.bypass
```

`rewire!` rebuilds the audio graph after any change:

```
masterGain → effect1.input → effect1.output
           → effect2.input → effect2.output
           → …
           → master-tap → output stage → [recorder] → analyser → monitor gain → destination
```

All disconnections happen before reconnection to avoid duplicate signal paths.

### Output stage and loudness (Phase MST1)

`rewire!` ends at `master-tap`. Everything behind it belongs to `repulse.audio.output`:

```
master-tap → out-gain (make-up + :gain) → out-limiter → [recorder] → analyser → monitor-gain → destination
                                                                        └→ loudness meter
```

- `out-limiter` is `worklets/output-limiter-processor.js`: look-ahead, stereo-linked, 4× oversampled
  detector, −1 dBTP. Until it has loaded, and with `(master :limiter false)`, `output/rewire!` leaves
  it out; `output/stage-gain-db` then drops the make-up gain too.
- `(master …)` options are staged like global `(fx …)` calls (`[:output opts]`, applied by
  `fx/commit-staging!`), so a failed evaluation changes nothing.
- `offline_render` builds the same stage for mixdowns (`output/offline-stage!`) and trims the
  limiter's delay; stems (`:master? false`) skip it. A real-time song capture starts later by the
  same number of frames (`output/latency-frames`).
- `repulse.loudness` holds the BS.1770 maths (K-weighting, gating, true peak) for the export message;
  the meter worklet gets its filter coefficients from there and posts 100 ms energies to
  `repulse.audio.loudness-meter`, which feeds the status head.

### `app.cljs` — Orchestrator (thin bootstrap layer)

`app.cljs` is the entry point and thin wiring layer (~370 lines). It owns DOM helpers,
session persistence (encode/decode URL hash), and the `init` function that wires all
modules together at startup. All domain logic lives in focused namespaces:

```
app/src/repulse/
├── app.cljs                      Orchestrator: DOM helpers, session, bootstrap, init
├── eval_orchestrator.cljs        evaluate!, set-diagnostics!, slider code-patching
├── plugin_loading.cljs           load-plugin consent dialog + load/unload builtins
├── download.cljs                 download-parts!: one Blob → file download (WAV, zip, MIDI)
├── zip.cljs                      Pure STORE-only zip writer (CRC-32, headers) for stems
├── midi_export.cljs              Pure: events → MIDI file spec (GM drums, velocity, ticks, markers)
├── midi.cljs                     Web MIDI access, input dispatcher + handler registry, note/clock bytes
├── midi_clock.cljs               Pure: clock-out pulse grid, clock-in averaging, timestamp offset
├── capture.cljs                  Pure: MIDI capture quantiser + code generator (SK3)
├── midi_capture.cljs             Take controller: count-in, click, note input (SK3)
├── env/
│   ├── builtins.cljs             Facade: owns atoms, init!, ensure-env! assembler
│   └── builtins/
│       ├── tracks.cljs           track, mute!, unmute!, solo!, clear!, tracks, upd, tap!
│       ├── fx.cljs               fx (context-aware per-track / global)
│       ├── samples.cljs          samples!, sample-banks, bank
│       ├── midi.cljs             midi-sync!, midi-map, midi-out, midi-clock-out!, midi-export, capture!
│       ├── content.cljs          snippet, demo, tutorial, load-gist
│       ├── export.cljs           export (cycles, :stems, :song validation)
│       ├── session.cljs          share!, reset!
│       └── routing.cljs          bus, load-plugin, unload-plugin, freesound-key!, freesound!
├── ui/
│   ├── capture_dialog.cljs       MIDI capture dialog (SK3)
│   ├── editor.cljs               CodeMirror editor, highlighting (highlight-range!)
│   ├── timeline.cljs             Track panel (VIZ1 modes) + the one viz animation loop
│   ├── viz_model.cljs            Pure: heard cycle, windows, event layout, options (VIZ1)
│   ├── viz_draw.cljs             Shared canvas renderer for panel and inline visualizers
│   ├── inline_viz.cljs           CodeMirror block widgets under (pianoroll …) etc.
│   ├── muted_tracks.cljs         CodeMirror marks greying out muted (track …) forms
│   ├── panels.cljs               × / restore for the track panel and the analyser panel
│   ├── outline_panel.cljs        Outline column: rows, selection, fx group, session block
│   ├── status_head.cljs          Status head: BPM edit, backend/bank badges, song progress + cue, latency
│   ├── inspector.cljs            Inspector column: track/section/def/fx blocks, sliders, M/S, resize
│   ├── selection_highlight.cljs  CodeMirror line + gutter decoration for the outline selection
│   ├── slider_model.cljs         Pure: slider/FX config, snap, drag, key-step, text-diff
│   ├── status_model.cljs         Pure: song bar/status text, BPM parse/step, latency, progress segments
│   ├── selection.cljs            Pure: selection ids, pick, prune, ranges, header
│   └── inspector_model.cljs      Pure: track params, fx rows, mute/solo flags and actions
└── content/
    ├── demos.cljs                Demo template data + demo builtin factory
    ├── tutorial.cljs             Tutorial chapters + tutorial builtin factory
    └── first_visit.cljs          First-visit random demo loader
```

**Module dependency rules:**
- `content/*` depend only on audio/samples/core/lisp — not on app, ui, or eval
- `ui/*` depend only on audio/fx/midi/samples/bus/core — not on app or eval; the exception is
  `ui/inspector`, which calls the eval-orchestrator's slider write-back (`*-patch-and-eval!`,
  `begin-slider-drag!` / `end-slider-drag!`). The `ui/*_model` namespaces and `ui/selection`
  are pure (no DOM, no atoms) and unit-tested.
- `eval_orchestrator` depends on ui/editor and ui/slider_model — not on app
- `env/builtins` and `env/builtins/*` depend on content/*, ui/editor, plugin_loading — not on eval-orchestrator
- `app.cljs` is the only module that depends on everything
- No circular dependencies

**Circular-dependency break:** `env/builtins/ensure-env!` builds builtins that call
`evaluate!` (demo, load-gist). Since `eval_orchestrator` requires `env.builtins` (not
vice-versa), the cycle is broken via `builtins/evaluate-ref` — an atom populated by
`app.cljs` at startup: `(reset! builtins/evaluate-ref eo/evaluate!)`.

**Built-in plugins auto-loaded at startup:**
- **Visual:** `spectrum.js` (audiomotion-analyzer)
- **Effects:** `reverb`, `delay`, `filter`, `dattorro-reverb`, `chorus`, `phaser`,
  `tremolo`, `overdrive`, `bitcrusher`, `sidechain`, `compressor` (built-in CLJS)

### `lisp-lang/` — CodeMirror 6 language extension

**Source:** `app/src/repulse/lisp-lang/`

Provides syntax highlighting, rainbow delimiters, bracket matching, and indentation
for the CodeMirror 6 editor. Built with [Lezer](https://lezer.codemirror.net/).

| File | Purpose |
|---|---|
| `repulse-lisp.grammar` | Lezer grammar source — tokens, precedence, node types |
| `parser.js` + `parser.terms.js` | Pre-compiled parser (committed; no build step at dev time) |
| `highlight.js` | `styleTags` mapping Lezer nodes → `@lezer/highlight` tags (oneDark colours) |
| `rainbow.js` | `ViewPlugin` that walks the syntax tree and applies `rainbow-N` CSS classes by nesting depth |
| `index.js` | `LRLanguage` + `LanguageSupport` export; includes indent/fold props and `rainbowBrackets` |

Colour mapping (oneDark palette):

| Token | Highlight tag | Colour |
|---|---|---|
| `:bd`, `:sd`, … | `tags.atom` | orange |
| `seq`, `stack`, … | `tags.keyword` | purple |
| numbers | `tags.number` | gold |
| strings | `tags.string` | green |
| `; comments` | `tags.lineComment` | grey |
| `( )` depth 0–5 | `.rainbow-1` … `.rainbow-6` | red / gold / green / cyan / purple / blue |

The `BuiltinName` token list is generated from `builtin_meta.edn` (between the
`// BEGIN/END GENERATED BuiltinName` markers). Regenerate it and the parser with:
```bash
npm run gen:ai-docs
```

---

## Audio graph topology

At runtime the master signal chain is:

```
AudioWorkletNode (synthesis)
        │
        ▼
   masterGain
        │
        ▼  (rewired by fx.cljs whenever effects are added/removed)
  reverb.input → reverb.output
        │
        ▼
  delay.input  → delay.output
        │
        ▼
  filter.input → filter.output
        │
        ▼
  compressor.input → compressor.output
        │
        ▼
  dattorro-reverb.input → dattorro-reverb.output
        │
        ▼
   analyser (AnalyserNode — tapped by visual plugins)
        │
        ▼
   destination
```

Each effect plugin internally routes through a dry/wet topology so bypassing any
single effect is click-free and transparent:

```
inputNode ─┬─── dry GainNode ───────────────────────┬── outputNode
           └─── processing (conv/delay/etc) ─ wet GainNode ─┘
```

When `wet = 0` (default for delay, dattorro-reverb) the effect is inaudible but
in the chain; the dry signal passes unchanged.

### Per-track meters (Phase VIZ1)

The track panel and the in-code visualizers (`scope`, `spectrum`, the panel's
`level`) show each track's own audio, measured on two paths and summed on the main
thread by `audio/track-audio`:

```
JS voices of track T ──► T's tap (GainNode, gain 1) ──► T's first FX input | masterGain
                              └──► T's AnalyserNode (fftSize 2048, dead end)

WASM voices ──► engine: each voice also adds its mono dry sample to its track's
                meter slot (0–15, assigned per track in audio/meter-slots)
                → 16 rings × 2048 samples + peak, in the render loop, no allocation

main thread ──{type "meter-req" buf}──► worklet  (≤ 30×/s, only while an audio view
            ◄──{type "meter"   buf}───          is visible; the Float32Array is
                                                 transferred both ways, ping-pong)
```

The tap only replaces the node a JS voice connects to; WASM eligibility is still
decided on the track's original destination (the worklet plays a voice only when it
would go straight to the master gain). The two sources are not sample-aligned, which
is acceptable because a track almost always plays one kind of voice. Offline renders
(export, TEST1) have no taps and send no meter slots.

Event views (`pianoroll`, `punchcard`, `spiral`, the panel's `punch` / `roll`) need
no audio: they query the track's pattern around `audio/heard-cycle-pos` (the cycle at
`currentTime − outputLatency`) and cache the result per track and integer cycle
window (`repulse.ui.timeline`). One animation loop draws the panel and every visible
inline canvas.

The track panel and the visual-plugin panel (frequency analyser) can each be closed
(`repulse.ui.panels`: a `.panel-closed` class, restore buttons in the status bar, the
closed set in `localStorage`); a closed track panel is skipped by the animation loop.
`repulse.ui.muted-tracks` mirrors the scheduler's `:muted` set into the editor state
(a `StateEffect` on every change) and marks those `(track :name …)` forms.

---

## Data flow: evaluation to sound

```
User types expression
        │
        ▼
  CodeMirror editor
        │  Alt+Enter
        ▼
  lisp/reader.cljs         parse source → AST
        │
        ▼
  lisp/eval.cljs           eval AST in env → Pattern (or error)
        │
        ▼
  app.cljs                 pattern? → audio/start!
        │
        ▼
  audio.cljs               setInterval tick (every 25ms)
        │
        ▼
  core/query               pattern.query({start: [n,1], end: [n+1,1]}) → [event]
        │
        ▼
  audio/play-event         for each event: schedule at AudioContext time t
        │
        ├── samples/play!  fetch buffer → AudioBufferSourceNode.start(t)
        │
        └── worklet-trigger!
                │  MessagePort postMessage({type:"trigger", value, time})
                ▼
          worklet.js       AudioWorkletProcessor.process() → engine.render_block_buses()
                │
                ▼
          packages/audio   Rust PCM engine sums voices → Float32Array → output buffer
```

---

## Build system

**shadow-cljs** compiles all ClojureScript. Two build targets:

| Target | Command | Output |
|---|---|---|
| `:app` | `npx shadow-cljs watch app` | `app/public/js/main.js` |
| `:test` | `npx shadow-cljs compile test` | `out/test.js` (Node) |

Source paths span all three CLJS packages:
```edn
:source-paths ["app/src" "packages/core/src" "packages/lisp/src"]
```

**wasm-pack** builds the Rust synthesis engine:
```bash
npm run build:wasm
# → packages/audio/pkg/repulse_audio{.js,_bg.wasm}
# → copied to app/public/ for serving
```

`worklet.js` is a static file in `app/public/` — it is served directly and never
processed by the ClojureScript build pipeline.

npm workspaces link the three packages together. The dev HTTP server serves
`app/public/` at port 3000.

See `ROADMAP.md` for the full phase history and delivery status.
