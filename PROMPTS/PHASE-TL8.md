# Phase TL8 — Strudel Parity Remainder: Comparisons, Rounding, Reset & Steps

> **Automation:** 🤖 auto — pure pattern functions plus Lisp wrappers, all verifiable with
> `cljs.test` event lists and TEST1 offline renders; nothing new to listen to (markers are
> defined at the top of `ROADMAP.md`).

**Milestone:** 1 — Tidal-Lisp core
**Depends on:** TL1 (arithmetic modes, joins), TL3/TL3b (`struct`, `mask`, `polymeter`),
TL4b (`inhabit`) — all delivered.

## Goal

Milestone 1 is marked complete, but `docs/STRUDEL-PARITY.md` still lists 22 rows as 📋
and four as 🟡 — most of them labelled "TL1" although TL1 shipped without them. These are
the small words Tidal and Strudel tutorials use all the time: comparisons that make
boolean patterns for `struct`/`mask`, rounding, `pow`/`mod` on patterns, `keep-if`,
`reset`/`restart`, `silence`, stepwise `pace`/`gap`, the `/` slow in mini-notation, a
patternable `note` and a per-event `bank`. TL8 closes every remaining 📋 row that belongs
to the pattern language, so the parity summary's 📋 column only contains M3 (MIDI/OSC) rows
afterwards.

```lisp
;; Before — each of these is an "Unknown function" or a wrong result:
(struct (gt 3 (irand 8)) (pure :hh))          ; unknown function gt
(round (range 0 7 sine))                   ; round expects a number
(seq :bd "hh/2")                           ; "hh/2" is the keyword :hh/2
(note "c3 e3 g3")                          ; unknown function note

;; After:
(struct (gt 3 (irand 8)) (pure :hh))          ; hats where the random value is > 3
(->> (range 0 7 sine) (segment 8) round)   ; 8 whole numbers per cycle
(seq :bd "hh/2")                           ; :hh every second cycle in step 2
(note "c3 e3 g3")                          ; = (seq :c3 :e3 :g3) as {:note …} events
(reset (seq 1 :_ :_ 1) (fast 2 (seq :c4 :e4 :g4 :b4)))  ; arpeggio restarts on each 1
```

## Background

### Where the vocabulary lives

| Area | Code |
|---|---|
| Pattern algebra | `packages/core/src/repulse/core.cljs` — `silence` (≈ line 255, already defined, not bound in Lisp), `struct` / `mask` (≈ 845–870), `polymeter-pats` / `poly*` (≈ 1045), `reset-join` / `restart-join` (≈ 1597–1604, already ported from Strudel, not bound in Lisp), `inhabit` (≈ 1646), `app-left` / `app-right` / `app-both`, `inner-join` / `squeeze-join`, `fmap`, `as-number` |
| Pattern arithmetic built-ins | `packages/lisp/src/repulse/lisp/builtins/arith.cljs` — `make-op` (variadic, optional leading mode `:in :out :mix :squeeze`, curried 1-arg form), `numeric-op` (numbers, note keywords via MIDI, maps via `:note`), `apply-op` |
| Number built-ins | `builtins/math.cljs` — `+ - * / = not= < > <= >= not mod quot abs max min`, **numbers only** |
| Special forms | `packages/lisp/src/repulse/lisp/eval.cljs` ≈ line 38: `and`, `or`, `if`, … are special forms (short-circuit) |
| Structure built-ins | `builtins/structure.cljs` (`struct`, `mask`, …), `builtins/pick.cljs` (`inhabit`, `pick-*`) |
| Mini-notation | `packages/lisp/src/repulse/lisp/mini.cljs` — tokenizer special chars `[ ] < > * ? : @ , ! % ( ) { } \|` (≈ line 22); `parse-rational-text` makes `"3/2"` an exact rational atom; `parse-suffixes` handles `* ? : @ (…)`. A `/` is **not** a token, so `"hh/2"` becomes the keyword `:hh/2` |
| Event params | `packages/core/src/repulse/params.cljs`; drum/sample routing `app/src/repulse/audio.cljs` ≈ line 975: `voices/drum-route note @samples/active-bank-prefix samples/has-bank?` |
| Global bank | `samples/set-bank-prefix!` (`app/src/repulse/samples.cljs` ≈ line 78), built-in `(bank :prefix)` (app layer, `env/builtins/samples.cljs`) |
| Names | `app/src/repulse/content/builtin_meta.edn` (Rule 3) |

### The open parity rows (`docs/STRUDEL-PARITY.md`)

📋: `silence`, `nothing`/`gap`, `keep`, `keepif`, `mod` (pattern), `pow`,
`lt`/`gt`/`lte`/`gte`, `eq`/`ne`, `and`/`or` (pattern), `round`, `floor`, `ceil`, `log2`,
`squeeze`, `reset`/`restart`, `apply`, `steps`/`pace`, `/n` slow.
🟡 in scope: structure modes `.reset`/`.restart`, `note`, `bank`.
Out of scope (stay as they are): `arrange` argument order (documented difference),
voicing `dictionary`/`octaves` (TL5), FM operators (SYNTHESIS-COVERAGE), MIDI/OSC rows (M3),
`setcps`, visuals (VIZ1).

There is no step-count ("tactus") metadata on patterns today; `pace` and `gap` need a
minimal version of it.

## Design decisions (settled here)

- **D1. Lisp names stay Lisp names; pattern versions overload only where it is safe.**
  `mod`, `round`, `floor`, `ceil`, `log2`, `pow`, `abs` become **dual**: number arguments
  return a number as today, any pattern (or mini-notation string) argument returns a
  pattern. `=`/`<`/`and`/`or` keep their number/special-form meaning; the pattern
  comparisons are the Strudel names `lt gt lte gte eq ne`, and the pattern boolean ops
  are `and-pat` / `or-pat` (like the planned `apply-pat`, because `and`/`or` are
  short-circuiting special forms). Update the parity rows accordingly (🔁 notes).
- **D2. Argument order follows Strudel's method chaining:** `(gt 3 pat)` is
  `pat.gt(3)` — true where the pattern value is greater than 3. Same for all binary ops,
  consistent with `(add 7 pat)`. The optional TL1 mode keyword works for all of them:
  `(gt :out (seq 1 5) pat)`.
- **D3. Booleans are `true`/`false` event values.** `struct` and `mask` already treat
  `true`/`false`/`1`/`0`; `keep-if` uses the same truthiness.
- **D4. Minimal step counts.** A pattern map may carry `:steps` (a rational). Only
  constructors set it: `seq`/`cat`/mini-notation sequences (number of top-level steps,
  `@` weights summed), `pure` (1), `silence` (1), `gap n` (n), `polymeter` (its step
  count). `fast`/`slow`/`pace` keep it; every other transform drops it (`nil` = unknown).
  `(pace n pat)` speeds `pat` so that one step lasts `1/n` cycle; on a pattern without
  `:steps` it raises `pace: pattern has no step count — build it with seq or mini-notation`.
  `(gap n)` is silence with `n` steps. Nothing else in the engine reads `:steps`.
- **D5. `/` in mini-notation.** The tokenizer emits a `:slash` token for `/`, **except**
  inside a numeric literal (`-?\d+/\d+`), which stays an exact rational as TL1 decided.
  `parse-suffixes` treats `:slash n` like `*` with `1/n`: `"hh/2"`, `"[bd sd]/2"`,
  `"<a b c>/2"`. Document the one ambiguity: `"3/2"` is the number 1.5, not "3 slowed by
  2"; write `"[3]/2"` for the latter.
- **D6. `note` and per-event `bank`.** `(note pat)` maps every value to `{:note v}`
  (note keywords, numbers as MIDI, mini-notation strings) — Strudel's `note("…")`.
  `(bank :tr909 pat)` (two arguments) sets `:bank` on each event and is patternable
  (`(bank "<tr909 tr808>" pat)`); `(bank :prefix)` with one argument keeps the global
  meaning. In `audio.cljs` the drum route uses the event's `:bank` before
  `@samples/active-bank-prefix`.
- **D7. `squeeze`** is Strudel's `squeeze(indexPat, [pats])` = `inhabit` on a vector:
  bind it as an alias (🔁) with its own `builtin_meta.edn` entry pointing to `inhabit`.

## Implementation

### 1. Core (`packages/core/src/repulse/core.cljs`)

- `:steps` metadata (D4): set in the sequence constructors, `pure`, `silence`, `polymeter`;
  preserve in `fast*`/`slow*`. Add `steps-of`, `pace`, `gap`.
- `keep-if` (`app-left` with the boolean pattern, keeping events where it is truthy;
  structure from the value pattern, as Strudel `keepif.out`), `keep` (op returning the left
  value — structure per mode).
- `apply-pat`: `(inner-join (app-left (fn [f v] (f v)) fpat (pure pat)))` semantics as in
  Strudel `apply`: each function event applies to the pattern for its span.
- Unary lift helper `fmap-num` that passes rests and non-numbers through (same rule as
  `numeric-op`).
- Unit tests for every function in `core_test.cljs` (CLAUDE.md: every core function has a
  test), using Strudel/Tidal reference event lists where they exist.

### 2. Lisp built-ins

- `builtins/arith.cljs`: add `pow`, `mod-pat` (internal), `lt gt lte gte eq ne` (result
  `true`/`false`; for note keywords compare MIDI numbers), `keep`, `and-pat`, `or-pat`
  through `make-op`.
- `builtins/math.cljs`: make `mod round floor ceil log2 pow abs` dual (D1): if any argument
  is a pattern or string, delegate to the pattern version; otherwise unchanged. `round` is
  half-up like Strudel (`Math.floor(x + 0.5)`), not banker's rounding.
- `builtins/structure.cljs`: `silence` (value, not a function), `gap`, `pace`, `keep-if`,
  `reset`, `restart` (`(reset trig pat)` → `reset-join` of `fmap (constantly pat) trig`,
  only truthy trigger events count), `apply-pat`.
- `builtins/pick.cljs`: `squeeze` alias of `inhabit`.
- `builtins/params.cljs` or `music.cljs`: `note`.
- `builtins/arith.cljs` mode set: add `:reset` and `:restart` modes (the 🟡 structure-modes
  row): `(add :reset (seq 0 7) pat)` restarts `pat` on each amount event.
- App layer `env/builtins/samples.cljs`: two-argument `bank` (D6); `audio.cljs` drum route
  prefers the event `:bank`.

### 3. Mini-notation (`mini.cljs`)

Tokenizer and `parse-suffixes` per D5; extend `mini_test.cljs` with `"hh/2"`,
`"[bd sd]/2"`, `"<a b>/2"`, `"bd*2/2"`, `"3/2"` (still a rational) and `"1/8"`.
Run `npm run gen:grammar` only if the Lezer grammar tokenises mini-notation strings
differently (it treats them as strings; check `repulse-lisp.grammar` before touching it).

### 4. Names, docs, generated files

- `builtin_meta.edn`: an entry with all Rule 3 keys for every new name: `silence gap pace
  keep keep-if pow lt gt lte gte eq ne and-pat or-pat round floor ceil log2 squeeze reset
  restart apply-pat note`; update `mod`, `abs`, `bank` (both forms). Then
  `npm run gen:ai-docs` and commit the generated files.
- `docs/USAGE.md`: a "Comparisons & rounding" block in the pattern-arithmetic section,
  `reset`/`restart`, `pace`/`gap`, `/` in the mini-notation table, `note`, per-event
  `bank`.
- `docs/STRUDEL-PARITY.md`: flip the rows to ✅ / 🔁 with notes, and recompute the summary
  table (the 📋 column must only contain M3 rows).

## Files to change

| File | Change |
|---|---|
| `packages/core/src/repulse/core.cljs` | `:steps`, `steps-of`, `pace`, `gap`, `keep`, `keep-if`, `apply-pat`, `fmap-num` |
| `packages/core/src/repulse/core_test.cljs` | tests for each |
| `packages/lisp/src/repulse/lisp/builtins/arith.cljs` | `pow lt gt lte gte eq ne keep and-pat or-pat`, `:reset`/`:restart` modes |
| `packages/lisp/src/repulse/lisp/builtins/math.cljs` | dual `mod round floor ceil log2 pow abs` |
| `packages/lisp/src/repulse/lisp/builtins/structure.cljs` | `silence gap pace keep-if reset restart apply-pat` |
| `packages/lisp/src/repulse/lisp/builtins/pick.cljs` | `squeeze` alias |
| `packages/lisp/src/repulse/lisp/builtins/params.cljs` or `music.cljs` | `note` |
| `packages/lisp/src/repulse/lisp/mini.cljs`, `mini_test.cljs` | `/` slow |
| `packages/lisp/src/repulse/lisp/integration_test.cljs` | every DoD example |
| `app/src/repulse/env/builtins/samples.cljs`, `app/src/repulse/audio.cljs` | per-event `bank` |
| `app/src/repulse/content/builtin_meta.edn` + `npm run gen:ai-docs` output | names |
| `docs/USAGE.md`, `docs/STRUDEL-PARITY.md`, `ROADMAP.md` | docs, delivered entry |
| `e2e/` (one spec) | per-event `bank` through the TEST1 harness (`setBankPrefix` + `registerTestSample`) |

## Definition of done

- [ ] `(struct (gt 3 (irand 8)) (pure :hh))` produces events only where `irand 8` > 3; the
      event list for cycles 0–3 matches the values `evalToEvents` reports for `(irand 8)`.
- [ ] `(lt 2 (seq 1 2 3))` → values `true false false`; `(eq :c3 (seq :c3 :d3))` →
      `true false`; mode keywords work: `(gt :out (seq 0 5) (pure 3))` has two events.
- [ ] `(round (seq 1.4 1.5 -1.5))` → `1 2 -1`; `(floor 2.7)` still returns the number
      `2`; `(mod (seq 5 7) 3)` → `2 1` and `(mod 7 3)` → `1`.
- [ ] `(keep-if (seq true false true false) (seq :a :b :c :d))` → `:a :c`.
- [ ] `(reset (seq 1 :_ :_ 1) (seq :c4 :e4 :g4 :b4))` restarts on steps 1 and 4 (event list
      checked against Strudel's `reset` semantics in a core test).
- [ ] `silence` evaluates to an empty pattern; `(stack silence (pure :bd))` plays only `:bd`.
- [ ] `(pace 4 (seq :a :b :c))` plays 4 steps per cycle; `(pace 4 (fast 2 (seq :a :b)))`
      keeps the step count; `(pace 4 (rev (seq :a :b)))` raises the "no step count" error.
- [ ] `(seq :bd "hh/2")` plays `:hh` in step 2 every other cycle; `"[bd sd]/2"` and
      `"<a b>/2"` parse; `"3/2"` is still the rational 3/2.
- [ ] `(note "c3 e3 g3")` → `{:note :c3}` `{:note :e3}` `{:note :g3}`.
- [ ] `(bank "<tr909 tr808>" (seq :bd :bd))` routes cycle 0 to the `tr909` bank and cycle 1
      to `tr808` (e2e with test samples); `(bank :dirt)` still sets the global prefix.
- [ ] `(squeeze (seq 0 1) [(seq :a :b) (seq :c :d)])` equals the `inhabit` result.
- [ ] Every new name has a complete `builtin_meta.edn` entry; `builtin_meta_test` and
      `e2e/builtins-meta.spec.ts` pass; `check:ai-docs` shows no drift.
- [ ] `docs/STRUDEL-PARITY.md` summary recomputed; no 📋 row outside the M3 family.
- [ ] `npm run test:all` and `npx shadow-cljs compile app` pass.
- [ ] The PR description ends with a test protocol (CLAUDE.md Rule 5)

## What NOT to do

- Don't change `=`, `<`, `and`, `or` or any special form — pattern versions get their own
  names (D1).
- Don't build full Strudel stepwise semantics (`stepcat`, `expand`, `extend`, tactus
  propagation through every combinator); only what `pace` and `gap` need (D4).
- Don't add voicing dictionaries, FM operator controls, MIDI output controls or OSC —
  those rows stay with TL5 follow-ups, SYNTHESIS-COVERAGE and M3.
- Don't change `arrange`'s argument order; it stays a documented difference.
- Don't change how `(bank :prefix)` with one argument behaves.
