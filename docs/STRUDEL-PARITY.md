# REPuLse — Strudel / Tidal Parity Checklist

Tracks how much of the Strudel (and TidalCycles) pattern vocabulary REPuLse covers.
This is the measuring stick for **Milestone 1 — Tidal-Lisp core** (phases TL1–TL7c in
[ROADMAP.md](../ROADMAP.md)): every row is either done, scheduled into a phase, an
alias of something else, or explicitly rejected with a reason.

Source of the Strudel vocabulary: `packages/core/pattern.mjs`, `signal.mjs`,
`pick.mjs`, `euclid.mjs`, `controls.mjs` and `packages/tonal/*` in
[uzu/strudel](https://codeberg.org/uzu/strudel) (October 2026). Tidal-only functions
are listed in their own section.

---

## Naming rule

Strudel/Tidal names are converted to kebab-case Lisp names with **the same
semantics**: `someCyclesBy` → `some-cycles-by`, `echoWith` → `echo-with`,
`fastGap` → `fast-gap`. Tidal tutorials should translate one-to-one. Where REPuLse
already uses a different name (`seq`, `euclidean`, `amp`, `rate`), the existing name
stays and the Strudel name becomes an alias only if it adds clarity.

Method-chaining (`s("bd").fast(2)`) maps to Lisp application or threading:
`(fast 2 (s :bd))` / `(->> (s :bd) (fast 2))`.

## Status legend

| Mark | Meaning |
|---|---|
| ✅ | Done — REPuLse has it with matching semantics |
| 🟡 | Partial — exists, but arguments or semantics differ; completion is scheduled in the listed phase |
| 📋 | Planned in the listed phase |
| 🔁 | Alias of another row — no separate implementation work |
| ⛔ | Won't do (reason in Notes) |
| ❓ | Undecided |

---

## Summary

| Family | Phase | ✅ | 🟡 | 📋 | 🔁 | ⛔ | ❓ | Total |
|---|---|---|---|---|---|---|---|---|
| Core & pattern arithmetic | TL1 | 33 | 1 | 0 | 8 | 4 | 8 | 54 |
| Continuous signals | TL2/TL4 | 30 | 0 | 0 | 3 | 1 | 2 | 36 |
| Time & structure | TL3/TL3b | 44 | 0 | 0 | 9 | 2 | 6 | 61 |
| Randomness & conditionals | TL4/TL4b | 33 | 0 | 0 | 8 | 1 | 2 | 44 |
| Layering, pitch & harmony | TL5 | 18 | 1 | 0 | 5 | 0 | 2 | 26 |
| Sample manipulation | TL6 | 15 | 0 | 0 | 2 | 1 | 2 | 20 |
| Control parameters & effects | TL7a–c, SYN6 | 29 | 2 | 2 | 9 | 7 | 11 | 60 |
| Mini-notation | TL1/TL3/TL4 | 16 | 0 | 0 | 0 | 1 | 0 | 17 |
| Tidal-only functions | TL3–TL5 | 8 | 0 | 0 | 3 | 0 | 2 | 13 |
| Visuals, I/O & JS-specific | VIZ1 | 5 | 1 | 1 | 1 | 13 | 4 | 25 |
| **Total** | | **231** | **5** | **3** | **48** | **30** | **39** | **356** |

Rows grouped in one line (e.g. `sine2 / cosine2 / …`) count once.

---

## Core & pattern arithmetic — TL1

The machinery the rest of Milestone 1 depends on: patterned arguments (every numeric
argument may itself be a pattern), structure-aware combination of two patterns, and
arithmetic on pattern values.

| Strudel | REPuLse | Status | Phase | Notes |
|---|---|---|---|---|
| `pure` | `pure` | ✅ | — | |
| `silence` | `silence` | ✅ | TL8 | A value (not a function): the empty pattern, one step. `:_` still rests inside `seq` |
| `nothing` / `gap` | `silence`, `gap` | ✅ | TL8 | `nothing` is `silence`; `(gap n)` is silence with `n` steps, for `pace` |
| `seq` / `sequence` / `fastcat` | `seq` | ✅ | — | |
| `cat` / `slowcat` | `cat` | ✅ | — | REPuLse `cat` is one-pattern-per-cycle, same as Strudel |
| `slowcatPrime` | — | ❓ | — | Slowcat that keeps each pattern's own cycle position; niche |
| `stack` | `stack` | ✅ | — | |
| `polyrhythm` / `pr` | `stack` | 🔁 | — | |
| `stackLeft` / `stackRight` / `stackCentre` / `stackBy` | — | ❓ | — | Step-aligned stacking from Strudel's experimental stepwise API |
| `stackRepeat` | — | ❓ | — | Stepwise |
| `arrange` | `arrange` | 🟡 | TL1 | REPuLse takes `[[pat cycles] …]`, Strudel `[cycles, pat]`; keep REPuLse order, document the difference |
| `seqPLoop` | — | ❓ | — | |
| `fmap` / `withValue` | `fmap` | ✅ | — | |
| `withValue` | `fmap` | 🔁 | — | |
| `fast` | `fast` | ✅ | TL1 | Factor may be a number, rational, pattern or mini-notation string: `(fast "<1 2>" p)` |
| `slow` / `sparsity` | `slow` | ✅ | TL1 | Patterned factor, exact rationals |
| `sparsity` | `slow` | 🔁 | — | |
| `set` (`#` in Tidal) | `set` | ✅ | TL1 | `(set [mode] ctrl pat)` — merge control maps, ctrl wins, structure from `pat` |
| `keep` | `keep` | ✅ | TL8 | `(keep [mode] amt pat)`: keep the value of `pat`, structure per mode (`:out` takes the rhythm of `amt`) |
| `keepif` | `keep-if` | ✅ | TL8 | `(keep-if bools pat)`: events of `pat` where `bools` is true; rhythm from `pat` |
| `add` | `add` | ✅ | TL1 | Numbers, Hz and note keywords (via MIDI numbers); maps apply to `:note` |
| `sub` | `sub` | ✅ | TL1 | |
| `mul` | `mul` | ✅ | TL1 | |
| `div` | `div` | ✅ | TL1 | Division by zero leaves the value unchanged |
| `mod` | `mod` (dual) | ✅ | TL8 | Numbers give a number (`(mod 7 3)` → 1); one pattern argument gives a pattern (`(mod (seq 5 7) 3)` → 2 1, same as `(mod 3 (seq 5 7))`) |
| `pow` | `pow` (dual) | ✅ | TL8 | `(pow 2 10)` → 1024; `(pow 2 (seq 1 2 3))` → 1 4 9 |
| `band` / `bor` / `bxor` / `blshift` / `brshift` | — | ❓ | — | Bitwise ops on patterns; low musical value |
| `lt` / `gt` / `lte` / `gte` | `lt` `gt` `lte` `gte` | ✅ | TL8 | `(gt 3 pat)` is `pat.gt(3)`; `true`/`false` values for `struct`/`mask`/`keep-if`; leading mode keyword; Lisp `<` `>` stay number-only |
| `eq` / `ne` / `eqt` / `net` | `eq` `ne` | ✅ | TL8 | Notes compare by MIDI number, anything else by equality; the name `eq` is also the `:eq` effect keyword (no clash: keyword vs function) |
| `eqt`, `net` | `eq`, `ne` | 🔁 | — | |
| `and` / `or` (pattern) | `and-pat` `or-pat` | ✅ | TL8 | `and`/`or` stay short-circuiting special forms, so the pattern versions have their own names |
| `round` | `round` | ✅ | TL8 | rounds half up (`Math.floor(x + 0.5)`) like Strudel; dual: numbers give a number |
| `floor` | `floor` | ✅ | TL8 | dual: numbers give a number |
| `ceil` | `ceil` | ✅ | TL8 | dual: numbers give a number |
| `log2` | `log2` | ✅ | TL8 | dual: numbers give a number |
| `ratio` | — | ❓ | — | Parses `"3:2"` strings to numbers |
| `func` | — | ⛔ | — | JS function wrapper; Lisp functions are already values |
| Structure modes `.in` / `.out` / `.mix` / `.squeeze` / `.reset` / `.restart` | leading mode keyword: `(add :out amt pat)` | ✅ | TL8 | `:in` `:out` `:mix` `:squeeze` (Tidal `\|+`, `+\|`, `\|+\|`, `\|\|+`), `:reset` and `:restart` (each amount event restarts the pattern: `(add :reset (seq 0 7) pat)`) |
| `bind` / `innerBind` / `outerBind` / `squeezeBind` | `inner-join`, `outer-join`, `squeeze-join` | ✅ | TL1 | Core functions (`repulse.core`) used for patterned arguments; not exposed as Lisp built-ins |
| `stepBind` / `polyBind` | — | ❓ | — | Stepwise joins |
| `squeeze` | `squeeze` | 🔁 | TL8 | Alias of `inhabit` (`pickSqueeze`) |
| `reset` / `restart` | `reset`, `restart` | ✅ | TL8 | `(reset trig pat)`: every true event of `trig` restarts the current cycle of `pat`; `restart` starts from cycle 0 |
| `apply` | `apply-pat` | ✅ | TL8 | `(apply-pat f pat)`, `f` a function or a pattern of functions; Lisp `apply` stays |
| `register` | `defn` | ⛔ | — | Lisp `defn`/`defmacro` already define new pattern functions |
| `reify` / `isPattern` | — | ⛔ | — | Internal coercion; REPuLse coerces in the evaluator |
| `steps` / `pace` | `pace` | ✅ | TL8 | Minimal step counts only (set by `seq`, mini-notation sequences, `pure`, `silence`, `gap`, `polymeter`; kept by `fast`/`slow`/`pace`); `pace` on a pattern without a count is an error. No `stepcat`/`expand`/`extend` |
| `early` | `early` | ✅ | TL1 | Exact rationals; floats → nearest rational (denominator ≤ 10⁶); patterned amount |
| `late` | `late` | ✅ | TL1 | Same as `early` |
| `hush` | `stop` | 🔁 | — | |
| `layer` | `layer` | ✅ | TL5 | Delivered in TL5 with `superimpose`: `(layer f … pat)` stacks `(f pat)` for every f, without the original |
| `compressSpan`, `focusSpan`, `zoomArc` | see TL3 | 🔁 | — | |
| `ref` | — | ❓ | — | Reference to a live value; overlaps with T1 tweens and N1 CC mapping |
| `cpm` | `bpm` | 🔁 | — | Strudel sets cycles/min per pattern; REPuLse tempo is global |
| `sequenceP` | — | ⛔ | — | Internal |

---

## Continuous signals — TL2

Signals are sampled at the **start** of the structure event's whole (`app-left`/`app-right` query the signal over the whole), so `(segment 4 saw)` gives `0 0.25 0.5 0.75`; this follows Strudel and differs from Tidal ≥ 1.9's midpoint rule. `rand` is Tidal's `timeToRand` (64-bit) exactly. **Name clashes, decided (2026-10-26):** UGen names inside `defsynth` live
in their own environment and are unaffected. At top level, `saw` and `square` become
signals (the voice shortcuts `(saw :c4)` / `(square :c4)` give way to `(synth :saw …)`),
`(noise)` stays a voice, and `range` dispatches on whether its last argument is a pattern.

| Strudel | REPuLse | Status | Phase | Notes |
|---|---|---|---|---|
| `signal` | `signal` | ✅ | TL2 | Build a signal from a function of time |
| `steady` | `steady` | ✅ | TL2 | Constant continuous value |
| `time` | `time` | ✅ | TL2 | Current cycle position as a signal |
| `sine` | `sine` | ✅ | TL2 | 0..1 |
| `cosine` | `cosine` | ✅ | TL2 | Tidal phase (`0.25 ~> sine`, 0 at t = 0); Strudel's is `early 1/4` (1 at t = 0) |
| `saw` | `saw` (signal) | ✅ | TL2 | Voice shortcut removed; use `(synth :saw …)`; calling `(saw :c4)` is an error with a hint |
| `isaw` | `isaw` | ✅ | TL2 |  |
| `tri` | `tri` (signal) | ✅ | TL2 | Tidal `fastAppend saw isaw`; top-level signal (the `defsynth` UGen `tri` is unaffected) |
| `itri` | `itri` | ✅ | TL2 |  |
| `square` | `square` (signal) | ✅ | TL2 | Voice shortcut removed; use `(synth :square :pw … )` |
| `isquare` | `isquare` | ✅ | TL2 |  |
| `sine2` / `cosine2` / `saw2` / `isaw2` / `tri2` / `itri2` / `square2` / `isquare2` | same | ✅ | TL2 | Bipolar −1..1 versions |
| `rand` | `rand` | ✅ | TL2 | Tidal `timeToRand` exactly (64-bit); sampled at span start like Strudel |
| `rand2` | `rand2` | ✅ | TL2 |  |
| `irand` | `irand` | ✅ | TL2 |  |
| `brand` | `brand` | ✅ | TL4 | Boolean signal, `true` when `rand < 0.5` |
| `brandBy` | `brand-by` | ✅ | TL4 | `rand < p`; patterned p |
| `perlin` | `perlin` | ✅ | TL2 |  |
| `berlin` | `berlin` | ✅ | TL4 | Strudel `_berlin` on TL2 `rand` |
| `run` | `run` | ✅ | TL2 | `0 1 2 … n-1` — discrete, but defined with the signals |
| `binary` / `binaryN` | `binary`, `binary-n` | ✅ | TL3b | Number → boolean step pattern; Strudel arg order, default 16 bits |
| `binaryL` / `binaryNL` | — | ⛔ | — | Returns a list, not a pattern; `binary-n` covers the use case (TL3b decision) |
| `randL` | `rand-l` | ✅ | TL4 | Signal of a vector of n floats (Tidal `timeToRands`) |
| `randrun` | `randrun` | ✅ | TL4 | Random permutation of `0..n-1` per cycle (Tidal `timeToRands`, sampled at `c + 1/2`) |
| `segment` / `seg` | `segment` | ✅ | TL2 | Sample a signal n times per cycle |
| `seg` | `segment` | 🔁 | — | |
| `range` | `range` | ✅ | TL2 | Dispatches on the last argument: pattern → Tidal `range`, otherwise the Lisp collection `range` |
| `rangex` | `rangex` | ✅ | TL2 | Exponential range |
| `range2` | `range2` | ✅ | TL2 |  |
| `toBipolar` | `to-bipolar` | ✅ | TL2 |  |
| `fromBipolar` | `from-bipolar` | ✅ | TL2 |  |
| `mousex` / `mousey` | — | ❓ | — | UI-driven signals; app layer, not `core` |
| `withSeed` / `seed` | `with-seed` | ✅ | TL4 | Per-pattern time offset on every random read (Strudel legacy `seed`); no global seed |
| `useRNG` / `getRandsAtTime` | — | ❓ | — | Internal RNG plumbing |
| `envelope` signals (`lfo`, `env` modulators) | — | 🔁 | — | See TL7 modulators; T1 `tween` covers parameter ramps |
| `discretise` (Tidal) | `segment` | 🔁 | — | |

---

## Time & structure — TL3 / TL3b

| Strudel | REPuLse | Status | Phase | Notes |
|---|---|---|---|---|
| `struct` | `struct` | ✅ | TL3 | Boolean pattern as rhythm. A step is false for false/nil/0/~/f |
| `mask` | `mask` | ✅ | TL3 |  |
| `euclid` | `euclidean` | ✅ | TL3 | Tidal bjorklund (fixed in TL3); struct form when the 3rd arg is a pattern, value form otherwise; patterned k/n/r |
| `euclidRot` / `euclidrot` | `euclidean` (4th arg) | ✅ | TL3 | Tidal direction (rotate left); patterned rotation |
| `bjork` | `euclidean` | 🔁 | — | |
| `bjorklund` | — | ⛔ | — | Internal helper |
| `euclidLegato` | `euclid-legato` | ✅ | TL3 |  |
| `euclidLegatoRot` | `euclid-legato-rot` | ✅ | TL3 |  |
| `euclidish` / `eish` | `euclidish` | ✅ | TL3b | |
| `ply` | `ply` | ✅ | TL3 |  |
| `plyWith` | `ply-with` | ✅ | TL3 |  |
| `plyForEach` | `ply-for-each` | ✅ | TL3b | |
| `compress` | `compress` | ✅ | TL3b | |
| `compressSpan` | `compress` | 🔁 | — | |
| `fastGap` / `fastgap` | `fast-gap` | ✅ | TL3b | |
| `focus` | `focus` | ✅ | TL3b | Strudel focus (squeezes into [s, e), no gaps) |
| `focusSpan` | `focus` | 🔁 | — | |
| `zoom` | `zoom` | ✅ | TL3b | Tidal zoomArc |
| `zoomArc` | `zoom` | 🔁 | — | |
| `inside` | `inside` | ✅ | TL3 |  |
| `outside` | `outside` | ✅ | TL3 |  |
| `linger` | `linger` | ✅ | TL3b | Restarts every cycle |
| `bite` | `bite` | ✅ | TL3b | |
| `isobite` / `cycleStruct` | — | ❓ | — | Recent Strudel addition; semantics still moving |
| `swingBy` | `swing-by` | ✅ | TL3 | Also needed by MIDI capture (keep the played feel) |
| `swing` | `swing` | ✅ | TL3 |  |
| `invert` / `inv` | `invert` | ✅ | TL3 | Boolean patterns |
| `inv` | `invert` | 🔁 | — | |
| `brak` | `brak` | ✅ | TL3 |  |
| `press` | `press` | ✅ | TL3b | |
| `pressBy` | `press-by` | ✅ | TL3b | |
| `rev` | `rev` | ✅ | — | |
| `revv` | `revv` | ✅ | TL3b | Reverse across cycles, not within |
| `palindrome` | `palindrome` | ✅ | TL3 |  |
| `iter` | `iter` | ✅ | TL3 | Tidal cat cycle-holding |
| `iterBack` | `iter-back` | ✅ | TL3 | Tidal cat cycle-holding |
| `repeatCycles` | `repeat-cycles` | ✅ | TL3b | |
| `chunk` / `slowChunk` | `chunk` | ✅ | TL3 | Tidal cat cycle-holding; window via within |
| `slowChunk` | `chunk` | 🔁 | — | |
| `chunkBack` | `chunk-back` | ✅ | TL3 | Strudel order (0, n-1, …); cycle-holding |
| `fastChunk` | `fast-chunk` | ✅ | TL3 |  |
| `chunkInto` | `chunk-into` | ✅ | TL3b | |
| `chunkBackInto` | `chunk-back-into` | ✅ | TL3b | |
| `ribbon` / `rib` | `ribbon` | ✅ | TL3b | Loop a section of the timeline |
| `rib` | `ribbon` | 🔁 | — | |
| `hurry` | `hurry` | ✅ | TL3b | `fast` + multiplies `rate` (`speed` is an alias since TL6) |
| `within` | `within` | ✅ | TL3 |  |
| `filter` | `filter-events` | ✅ | TL3b | Lisp `filter` already exists for sequences; needs a distinct name |
| `filterWhen` | `filter-when` | ✅ | TL3b | |
| `polymeter` | `polymeter` | ✅ | TL3 |  |
| `polymeterSteps` | `polymeter` | 🔁 | — | |
| `stepcat` / `timecat` / `timeCat` | `timecat` | ✅ | TL3 | Weighted concatenation; mini-notation `@` already covers the string form |
| `timecat`, `s_cat` | `timecat` | 🔁 | — | |
| `stepalt` | — | ❓ | — | Stepwise API |
| `take` / `drop` | — | ❓ | — | Stepwise API (`s_add` / `s_sub`); Lisp `take`/`drop` name clash |
| `extend` / `replicate` / `expand` / `contract` | — | ❓ | — | Stepwise API |
| `shrink` / `grow` / `shrinklist` / `growlist` | — | ❓ | — | Stepwise API |
| `tour` / `zip` | — | ❓ | — | Stepwise API |
| `bypass` | `bypass` | ✅ | TL3b | Silence a pattern by a boolean pattern |
| `beat` | `beat` | ✅ | TL3b | Place hits on numbered steps |
| `match` (internal `_match`) | — | ⛔ | — | Internal |

---

## Randomness & conditionals — TL4

**Resolved in TL4:** `sometimes-by` / `sometimes` / `often` / `rarely` now decide
**per event** like Strudel's `sometimesBy`; the old per-cycle behaviour lives in
`some-cycles-by` / `some-cycles`. Every random decision reads Tidal's exact
`timeToRand` (TL2) instead of the old linear 0–99 hash (deleted). `choose` / `wchoose`
are continuous signals (Strudel) and keep REPuLse's **vector** argument with **weight
first**; the old one-pick-per-cycle behaviour is `choose-cycles` / `wchoose-cycles`.
The `pick` family, `inhabit` and Tidal `fix` followed in **TL4b**.

| Strudel | REPuLse | Status | Phase | Notes |
|---|---|---|---|---|
| `degradeBy` | `degrade-by` | ✅ | TL4 | Per event; Tidal `>=` comparison on TL2 `rand` (Strudel uses `>`) |
| `degrade` | `degrade` | ✅ | — | |
| `undegradeBy` | `undegrade-by` | ✅ | TL4 | Tidal parameter: keeps `rand < x`; = Strudel `undegradeBy(1−x)` |
| `undegrade` | `undegrade` | ✅ | TL4 | |
| `degradeByWith` | `degrade-by-with` | ✅ | TL4 | Custom random pattern sampled at the event start |
| `sometimesBy` | `sometimes-by` | ✅ | TL4 | Per event (was per cycle before TL4) |
| `sometimes` | `sometimes` | ✅ | TL4 | Per event |
| `often` | `often` | ✅ | TL4 | Per event |
| `rarely` | `rarely` | ✅ | TL4 | Per event |
| `almostNever` | `almost-never` | ✅ | TL4 | |
| `almostAlways` | `almost-always` | ✅ | TL4 | |
| `never` | `never` | ✅ | TL4 | |
| `always` | `always` | ✅ | TL4 | |
| `someCyclesBy` | `some-cycles-by` | ✅ | TL4 | Tidal `somecyclesBy`; the pre-TL4 `sometimes-by` behaviour |
| `someCycles` | `some-cycles` | ✅ | TL4 | |
| `choose` | `choose` | ✅ | TL4 | Signal; vector argument. Silent unless sampled (`segment`, `struct`); old behaviour is `choose-cycles` |
| `chooseWith` / `chooseInWith` | `choose-with`, `choose-in-with` | ✅ | TL4 | Outer / inner join |
| `chooseIn` | `choose-in` | ✅ | TL4 | Inner join; depends on the query start |
| `chooseCycles` / `randcat` | `choose-cycles`, `randcat` | ✅ | TL4 | Random pattern per cycle; `randcat` is variadic |
| `randcat` | `randcat` | 🔁 | — | |
| `wchoose` | `wchoose` | ✅ | TL4 | Signal; vector of `[weight value]` — weight first |
| `wchooseCycles` / `wrandcat` | `wchoose-cycles`, `wrandcat` | ✅ | TL4 | Weight first |
| `wrandcat` | `wrandcat` | 🔁 | — | |
| `shuffle` | `shuffle` | ✅ | TL4 | Each cycle a random permutation of the n slices |
| `scramble` | `scramble` | ✅ | TL4 | n random slices with repetition |
| `when` | `when-pat` | ✅ | TL4 | Patterned boolean condition; also the Tidal fn-of-cycle form. `when` stays free |
| `firstOf` / `every` | `every` | ✅ | — | |
| `firstOf` | `every` | 🔁 | — | |
| `lastOf` | `last-of` | ✅ | TL3 | Exact Tidal `_lastOf` (moved from TL4); delivered in TL3 |
| `applyN` | `apply-n` | ✅ | TL4 | |
| `pick` | `pick` | ✅ | TL4b | Vector clamped, map by name; inner join |
| `pickmod` | `pick-mod` | ✅ | TL4b | Floored mod |
| `pickF` / `pickmodF` | `pick-f`, `pick-mod-f` | ✅ | TL4b | Pick a function |
| `pickmodF` | `pick-mod-f` | 🔁 | — | Separate name, not an option |
| `pickOut` / `pickmodOut` | `pick-out`, `pick-mod-out` | ✅ | TL4b | Outer join: structure from the index pattern |
| `pickRestart` / `pickReset` (+ `mod` variants) | `pick-restart`, `pick-mod-restart`, `pick-reset`, `pick-mod-reset` | ✅ | TL4b | New `restart-join` / `reset-join` in core |
| `inhabit` / `pickSqueeze` | `inhabit` | ✅ | TL4b | Squeeze join |
| `pickSqueeze`, `pickmodSqueeze` | `inhabit`, `inhabit-mod` | 🔁 | — | |
| `inhabitmod` | `inhabit-mod` | 🔁 | — | Separate name |
| `whenKey` / `keyDown` | — | ⛔ | — | Computer-keyboard triggers; REPuLse's editor owns the keyboard |
| `cyclesPer` / `per` / `perx` | — | ❓ | — | Recent Strudel addition |
| `open` / `close` | — | ❓ | — | Recent Strudel addition |
| `alt` (REPuLse) | `alt` | 🔁 | — | REPuLse-only; same as `cat` |
| Mini `\|` random choice | see Mini-notation | 🔁 | — | |

---

## Layering, pitch & harmony — TL5

**Delivered (TL5):** REPuLse `scale` is now **0-indexed and returns note keywords** (it was
1-indexed and returned Hz), as in Tidal/Strudel, so tutorials translate directly. `chord` and
`transpose` return note keywords too. This was a deliberate breaking change.

| Strudel | REPuLse | Status | Phase | Notes |
|---|---|---|---|---|
| `superimpose` | `superimpose` | ✅ | TL5 | Variadic in functions; curried when only functions are given |
| `off` | `off` | ✅ | — | |
| `echo` | `echo` | ✅ | TL5 | Multiplies `:amp` by `feedback^i` (Strudel sets `gain`) |
| `stut` | `stut` | 🔁 | — | Strudel `stut` = `echo` with Tidal argument order; implemented as an alias, Tidal argument order |
| `echoWith` / `stutWith` | `echo-with` | ✅ | TL5 | Follows Tidal `stutWith` (original untouched, `f` takes one argument); Strudel's `echoWith` also applies `f` to layer 0 |
| `stutWith` | `echo-with` | 🔁 | — | |
| `jux` | `jux` | ✅ | — | |
| `juxBy` | `jux-by` | ✅ | — | |
| `juxFlip` / `flux` | `jux-flip` | ✅ | TL5 | |
| `juxFlipBy` / `fluxBy` | `jux-flip-by` | ✅ | TL5 | Patterned width |
| `arp` | `arp` | ✅ | TL5 | Tidal modes (keyword/pattern) and Strudel index lists (`"0 2 1 3"`); one-note groups pass through |
| `arpWith` | `arp-with` | ✅ | TL5 | `f` gets a vector of values, returns a pattern |
| `voicing` | `voicing` | ✅ | TL5 | Chord symbols are strings; anchor-based voice leading; own small dictionary (no port of Strudel's AGPL one) |
| `voicings` | `voicing` | 🔁 | — | Older API |
| `rootNotes` | `root-notes` | ✅ | TL5 | |
| `chord` (control, `"<C Am F G>"`) | `chord` | ✅ | TL5 | `(chord "Cm7")` takes chord symbols (34 qualities, slash chords) as strings; the keyword form `(chord :major7 :c4)` still works and returns notes |
| `dictionary` / `anchor` / `mode` / `offset` / `octaves` | voicing options | 🟡 | TL5 | `anchor`/`mode`/`offset` done; single built-in dictionary, no `dictionary`/`octaves` |
| `setVoicingRange` / `addVoicings` / `registerVoicings` / `voicingAlias` | — | ❓ | — | Custom voicing dictionaries |
| `scale` | `scale` | ✅ | TL5 | 0-based degrees returning notes (breaking); patterned name and root; 11 more scales |
| `scaleTranspose` / `scaleTrans` / `strans` | `scale-transpose` | ✅ | TL5 | |
| `scaleTrans`, `strans` | `scale-transpose` | 🔁 | — | |
| `transpose` / `trans` | `transpose` | ✅ | TL5 | Note keywords stay keywords; interval strings (`"3M"`); patterned amount |
| `trans` | `transpose` | 🔁 | — | |
| `xfade` | `xfade` | ✅ | TL5 | Crossfade two patterns by scaling `:amp` |
| `morph` | — | ❓ | — | Strudel's new morph; candidate phase in FUTURE-FEATURES (`morph` with REPuLse semantics) |
| Note names (`c4`, `eb3`) | `:c4`, `:eb3` | ✅ | — | |

---

## Sample manipulation — TL6

| Strudel | REPuLse | Status | Phase | Notes |
|---|---|---|---|---|
| `chop` | `chop` | ✅ | TL6 | Splits the event's existing begin–end range |
| `striate` | `striate` | ✅ | TL6 | |
| `slice` | `slice` | ✅ | TL6 | Indices wrap |
| `splice` | `splice` | ✅ | TL6 | |
| `loopAt` | `loop-at` | ✅ | TL6 | |
| `loopAtCps` | `loop-at` | ⛔ | — | REPuLse has one global tempo |
| `fit` | `fit` | ✅ | TL6 | Strudel semantics (not Tidal's list `fit`) |
| `cut` | `cut` | ✅ | TL6 | Choke groups for samples, global (no orbits); 5 ms fade |
| `clip` / `legato` | `legato` | ✅ | TL6 | Sample length relative to event; samples only. Also `sustain` (seconds) |
| `clip` | `legato` | 🔁 | — | |
| `speed` | `speed`, `rate` | ✅ | TL6 | `speed` is an alias of `rate`; negative = reverse (reversed buffer copy) |
| `unit` | `unit` | ✅ | TL6 | `:c` = speed in cycles |
| `accelerate` | `accelerate` | ✅ | TL6 | Linear rate glide over the sample's playing time |
| `begin` | `begin` | ✅ | — | |
| `end` | `end` | ✅ | — | |
| `loop` | `loop-sample` | ✅ | — | |
| `loopBegin` / `loopEnd` | `loop-begin`, `loop-end` | ✅ | TL6 | |
| `stretch` | — | ❓ | — | Time-stretch; needs a granular/phase-vocoder engine |
| `scrub` | — | ❓ | — | |
| `n` (sample index) | `(sound :bd 2)`, `"bd:2"` | 🔁 | — | Exists via `sound` and mini-notation `:` |

---

## Control parameters & effects — TL7

REPuLse's `fx` effects are **per track**: `(fx :filter 800)` filters a whole track.
Since TL7a, filters, `shape`, `crush`, `gain` and `velocity` also exist **per event**;
TL7c added filter and pitch envelopes, vibrato, `vowel`, `coarse`, `djf`, `postgain`,
`nudge` and `delay-sync`. Strudel controls (`lpf`, `room`, `delay`, …) are per event and
patternable. TL7 is split in three: **TL7a** per-event filters, `shape`, `crush`,
`gain`, `velocity`; **TL7b** `room`/`delay` sends per `orbit`; **TL7c** vowel,
envelopes, modulators and the rest. They apply to WASM synth voices and to the JS path
(samples, `defsynth`, offline). The track-level `fx` chain stays for mixing.

| Strudel | REPuLse | Status | Phase | Notes |
|---|---|---|---|---|
| `s` / `sound` | keywords, `sound` | ✅ | — | `:bd` or `(sound :bd 2)` |
| `bank` | `bank` | ✅ | TL8 | `(bank :prefix)` is the global prefix, `(bank prefix pat)` a patternable per-event control (stored as `:bank-prefix`, wins over the global prefix) |
| `note` | `note` | ✅ | TL8 | `(note "c3 e3")` → `{:note :c3}` …; numbers are MIDI note numbers |
| `freq` | Hz numbers | 🔁 | — | |
| `gain` | `gain` | ✅ | TL7a | Linear 0–2, multiplies `amp` (Strudel's `gain` uses a curve); `amp` stays linear |
| `amp` | `amp` | ✅ | — | |
| `velocity` | `velocity` | ✅ | TL7a | Linear 0–1, multiplies `amp`; MIDI capture will write it (SK3) |
| `postgain` | `postgain` | ✅ | TL7c | Linear 0–4, after `shape`, before pan and sends |
| `attack` / `decay` / `release` | same | ✅ | — | |
| `sustain` / `hold` | `sustain`, `hold` | ❓ | — | Deferred by TL7c: REPuLse `sustain` is the sample length in seconds (TL6, Tidal); synth voices have no gate yet |
| `adsr` / `ad` / `ar` / `ds` | `adsr` | ❓ | — | Shorthands; deferred with `sustain`/`hold` (TL7c decision 3) |
| `pan` | `pan` | ✅ | — | |
| `panspan` / `pansplay` / `panwidth` / `panorient` | — | ⛔ | — | Multichannel SuperDirt panning |
| `lpf` / `cutoff` / `ctf` / `lp` | `lpf`, `cutoff` | ✅ | TL7a | Per event, 12 dB/oct; inside `defsynth` `lpf` stays the UGen |
| `cutoff`, `ctf`, `lp` | `lpf` | 🔁 | — | |
| `resonance` / `lpq` | `resonance` | ✅ | TL7a | Linear Q 0.1–30; no `lpq` alias |
| `hpf` / `hp` / `hcutoff`, `hresonance` / `hpq` | `hpf`, `hpq` | ✅ | TL7a | |
| `bpf` / `bandf` / `bp`, `bandq` / `bpq` | `bpf`, `bpq` | ✅ | TL7a | Constant 0 dB peak gain |
| `djf` | `djf` | ✅ | TL7c | DJ filter: < 0.5 low-pass, > 0.5 high-pass; sets `lpf`/`hpf` |
| `ftype` / `fanchor` | — | ❓ | — | Filter model selection |
| Filter envelopes `lpenv` `lpattack` `lpdecay` `lpsustain` `lprelease` (and `hp*`, `bp*`) | `lp-env` … `bp-release` | ✅ | TL7c | Depth in octaves, linear in octaves; gate = event length |
| Filter LFOs `lprate` `lpdepth` `lpshape` … | — | ❓ | — | Overlaps generic `lfo` modulator |
| `vowel` | `vowel` | ✅ | TL7c | `:a :e :i :o :u`, five formant band-passes |
| `room` | `room` | ✅ | TL7b | Per-event reverb send 0–1 into the event's orbit; track-level `(fx :reverb …)` stays |
| `roomsize` / `size` / `sz` | `size` | ✅ | TL7b | Orbit reverb size 0–1 → IR length 0.3 + 5.7·size s; last event wins per orbit. Strudel's `roomsize` is a length-like factor with no fixed scale; REPuLse keeps 0–1 (documented in USAGE) |
| `roomlp`, `roomdim`, `roomfade` | — | ❓ | — | Reverb tone and fade controls; deferred by TL7c |
| `ir` / `irspeed` / `irbegin` | — | ❓ | — | Custom impulse responses; `(fx :cab :ir …)` covers cabinets |
| `delay` | `delay` | ✅ | TL7b | Per-event delay send 0–1 into the event's orbit; track-level `(fx :delay …)` stays |
| `delaytime` / `delayfeedback` | `delay-time`, `delay-feedback` | ✅ | TL7b | Seconds (0.01–4) and 0–0.95; last event wins per orbit |
| `delaysync` | `delay-sync` | ✅ | TL7c | Delay time in cycles; overrides `delay-time` |
| `crush` | `crush` | ✅ | TL7a | Per event, 1–16 bits; track-level `bitcrush` remains |
| `coarse` | `coarse` | ✅ | TL7c | Sample-and-hold 1–64; synth voices (WASM) only, samples ignore it |
| `shape` | `shape` | ✅ | TL7a | Soft shaper, k = 2a/(1−a) |
| `distort` / `distortvol` / `distorttype` | `shape` + `postgain`, `(fx :distort …)` | 🔁 | — | Per note: `shape` then `postgain`; per track: `(fx :distort …)` (TL7c decision 4) |
| `drive`, `triode`, `krush`, `squiz`, `fold`/`sinefold`, `soft`/`hard`/`cubic`/`diode`/`asym` | — | ❓ | — | Waveshaper variants; DST1–6 covers most at track level |
| `chebyshev` | `(fx :chebyshev …)` | 🔁 | — | Track-level only (TL7c decision 4) |
| `compressor` (+ ratio/knee/attack/release) | `(fx :compressor …)` | 🔁 | — | Track-level only (TL7c decision 4) |
| `phaser` / `phaserrate` / `phaserdepth` / … | `(fx :phaser …)` | 🔁 | — | Track-level plugin (Phase A); not per event (TL7c decision 4) |
| `tremolo` (+ sync/depth/shape) | `(fx :tremolo …)` | 🔁 | — | Track-level plugin (Phase A); not per event (TL7c decision 4) |
| `chorus` / `leslie` | `(fx :chorus …)` | 🔁 | — | Track-level chorus (Phase A); no `leslie` (TL7c decision 4) |
| `vib` / `vibmod` | `vib`, `vib-mod` | ✅ | TL7c | Rate in Hz, depth in semitones; tonal voices and samples |
| Pitch envelope `penv` `pattack` `pdecay` `psustain` `prelease` `pcurve` `panchor` | `penv`, `p-attack` … `p-release` | ✅ | TL7c | Semitones, linear; no `pcurve`/`panchor`; tonal voices and samples |
| `detune` / `unison` / `spread` (supersaw) | `detune`, `unison`, `spread`, `(synth :supersaw)` | ✅ | SYN6 | Per event on the oscillator voices; detune in cents (total width), spread 0–1 |
| `fm` / `fmh` / `fmenv` / `fmattack` … (8 operators, matrix) | `(synth :fm :index …)` | 🟡 | — | 2-operator FM and the `:fm-bass` preset (SYN6); per-event FM controls (index envelope) still open |
| Wavetable `wt*` / `warp*` | — | ⛔ | — | Synth-design scope, out of Milestone 1 |
| ZZFX `z*` / `zzfx` | — | ⛔ | — | Strudel-specific chiptune engine |
| Spectral `freeze` `xsdelay` `tsdelay` `real` `imag` `enhance` `comb` `smear` `scram` `binshift` `hbrick` `lbrick` `waveloss` `ring*` `fshift*` `octer*` | — | ⛔ | — | SuperDirt-only effects |
| `orbit` / `o`, `bus`, `busgain` | `orbit`, `track` | ✅ | TL7b | `orbit` 0–3 selects the send group (reverb + delay); tracks still route the dry signal (Phase L), `bus` in `defsynth` (Phase P) |
| `duckorbit` / `duckdepth` / `duckattack` | `duck` | ❓ | — | Sidechain ducking per orbit; deferred by TL7c (track-level `(fx :sidechain …)` exists) |
| `nudge` | `nudge` | ✅ | TL7c | Seconds, −1…1 (also used by MIDI capture) |
| `cps` | `bpm` | 🔁 | — | |
| `channel` / `channels` | — | ❓ | — | Multi-output; Milestone 3 |
| `lfo` / `env` / `bmod` modulators | — | ❓ | — | Generic modulation; T1 `tween` covers ramps |
| `midichan` / `midiport` / `midicmd` | `midi-out` | 🟡 | M3 | Channel works; port/cmd selection missing |
| `ccn` / `ccv` / `nrpnn` / `progNum` / `sysex` / `midibend` / `miditouch` | — | 📋 | M3 | MIDI output controls |
| `oschost` / `oscport` | — | 📋 | M3 | OSC output via the companion bridge |
| `label` / `color` / `activeLabel` | — | ⛔ | — | Visual metadata; REPuLse highlights by source position |
| `byteBeatExpression` / `byteBeatStartTime` | — | ⛔ | — | Strudel-specific |
| `analyze` / `fft` | — | ⛔ | — | REPuLse visual plugins tap the master analyser |
| `degree` / `mtranspose` / `ctranspose` / `harmonic` / `stepsPerOctave` / `octaveR` / `octave` | — | ❓ | — | SuperCollider-style pitch model; overlaps TL5 |

---

## Mini-notation

REPuLse's `~` parser (`packages/lisp/src/repulse/lisp/mini.cljs`) supports
`[ ] < > * / ? : @` plus `~`/`_` rests.

| Strudel mini | REPuLse | Status | Phase | Notes |
|---|---|---|---|---|
| space sequence | ✅ | ✅ | — | |
| `[ ]` subdivision | ✅ | ✅ | — | |
| `< >` alternation | ✅ | ✅ | — | |
| `*n` | ✅ | ✅ | — | |
| `?` | ✅ | ✅ | — | |
| `?0.3` probability | — | ✅ | TL4 | `x?` and `x?0.3` are deterministic (seeded per string, Strudel krill rule); the number must touch the `?` |
| `:n` | ✅ | ✅ | — | |
| `@n` | ✅ | ✅ | — | |
| `~` rest | ✅ | ✅ | — | |
| `,` stack inside brackets | — | ✅ | TL1 | `"[c3,e3,g3]"` chords; delivered in TL3 |
| `/n` slow | — | ✅ | TL8 | `"hh/2"`, `"[bd sd]/2"`, `"<a b>/2"`; `"3/2"` stays the number 3/2, write `"[3]/2"` for 3 slowed by 2. A `/` not followed by a number stays in the word (slash chords `C/E`) |
| `!` / `!n` replicate | — | ✅ | TL3 | delivered in TL3 |
| `_` elongation | `@` weights | ⛔ | — | **Decided:** `_` stays a rest in REPuLse (consistent with `:_`); use `@` for elongation. Deliberate difference |
| `{ }` polymeter, `{ }%n` | — | ✅ | TL3 | delivered in TL3 |
| `(k,n,r)` euclid | — | ✅ | TL3 |  |
| `.` grouping | — | ✅ | TL3 |  |
| `\|` random choice | — | ✅ | TL4 | One alternative per cycle; top level and inside `[ ]` |

---

## Tidal-only functions

Not in Strudel, but common in Tidal tutorials.

| Tidal | REPuLse | Status | Phase | Notes |
|---|---|---|---|---|
| `whenmod` | `whenmod` | ✅ | TL4 | Tidal `whenmod a b`; `c mod a >= b`; patterned a, b |
| `rot` | `rot` | ✅ | TL3 | Rotate values, keep structure; rests keep their place |
| `stutter` | `stutter` | ✅ | TL5 | |
| `sew` | `sew` | ✅ | TL3b | |
| `stitch` | `stitch` | ✅ | TL3b | |
| `fix` | `fix` | ✅ | TL4b | Condition map; any-of vectors; derived `:s` |
| `trunc` | `trunc` | ✅ | TL3b | |
| `rolled` / `rolledBy` | `rolled` / `rolled-by` | ✅ | TL5 | Strum chords |
| `toScale` | `scale` | 🔁 | — | `scale` with a semitone vector |
| `discretise` | `segment` | 🔁 | — | |
| `fastspread` / `spread` | — | ❓ | — | The name `spread` is taken by the unison stereo width (SYN6); a port would need another name |
| `nTake` | — | ❓ | — | |
| `euclidOff` | `euclidean` | 🔁 | — | Rotation argument |

---

## Visuals, I/O & JS-specific

| Strudel | REPuLse | Status | Phase | Notes |
|---|---|---|---|---|
| `$:` labelled blocks | `track` | ✅ | — | |
| `_$:` muted block | `mute!` | ✅ | — | |
| `hush` | `stop` | ✅ | — | |
| `setcps` / `setcpm` | `bpm` | 🟡 | — | Tempo in BPM, not cycles |
| `samples()` | `samples!` | ✅ | — | Strudel JSON manifests supported |
| `soundAlias` | — | ❓ | — | |
| `all` / `each` | — | ❓ | — | Apply a function to every track |
| `._pianoroll` / `._punchcard` / `._spiral` / `._scope` / `._spectrum` (inline) | `pianoroll` `punchcard` `spiral` `scope` `spectrum` | ✅ | VIZ1 | Wrap a track's pattern; the view of that track (its exact events or its own audio) appears under its form. Full-screen background variants are not included |
| `pitchwheel` | — | ❓ | — | Not in VIZ1; a follow-on visual |
| `color` / `hsl` / `hsla` / `markcss` | — | ⛔ | — | Visual styling of highlights |
| Hydra (`H`, `initHydra`) | — | ⛔ | — | p5.js visuals exist (Phase B) instead |
| Csound | — | ⛔ | — | Out of scope |
| `speak` (TTS) | — | ⛔ | — | |
| `worklet` | — | ⛔ | — | Raw AudioWorklet code; `defsynth` covers custom sound |
| `partials` / `phases` / `parray` | — | ⛔ | — | Additive-synthesis controls; synth-design scope |
| `midi` output | `midi-out` | 🔁 | — | |
| `midin` (MIDI input as patterns) | — | 📋 | M3 | With N1 CC mapping |
| `osc` | — | ⛔ | — | Replaced by the M3 companion bridge |
| `mqtt` | — | ⛔ | — | |
| `serial` | — | ⛔ | — | |
| `gamepad` | — | ⛔ | — | |
| `mousex` / `mousey` | — | ❓ | — | |
| `device motion` / `acceleration` | — | ⛔ | — | Mobile sensors |
| `evaluate` / `initStrudel` | — | ⛔ | — | Embedding API; REPuLse has `<repulse-editor>` (O1) |
| Tidal syntax mode | — | ⛔ | — | REPuLse's language is the Lisp |
