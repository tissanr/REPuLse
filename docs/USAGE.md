# REPuLse — Usage Reference

REPuLse is a browser-based live coding instrument. You write patterns in a minimal Lisp,
evaluate them with **Alt+Enter** (macOS: **Option+Enter**) or the **▶ play** button, and hear
them loop in real time.

---

## Table of Contents

**Start here**

1. [Getting started](#getting-started)
2. [Demos and tutorials](#demos-and-tutorials)
3. [Key design principles](#key-design-principles-read-this-first)
4. [Complete example — from silence to a full track](#complete-example--from-silence-to-a-full-track)
5. [Common mistakes](#common-mistakes)
6. [The editor](#the-editor)

**The language**

7. [Language basics](#language-basics)
8. [Pattern functions](#pattern-functions)
9. [Pattern combinators](#pattern-combinators)
10. [Patterned arguments](#patterned-arguments)
11. [Pattern arithmetic — `add` `sub` `mul` `div` `set`](#pattern-arithmetic--add-sub-mul-div-set)
12. [Signals — `sine` `saw` `rand` `perlin` `segment` `range`](#signals--sine-saw-rand-perlin-segment-range)
13. [Time & structure — `struct` `ply` `chunk` `iter` `swing` `polymeter`](#time--structure--struct-ply-chunk-iter-swing-polymeter)
14. [Combining patterns](#combining-patterns)
15. [Mini-notation](#mini-notation)

**Sound**

16. [Music theory](#music-theory)
    - [Harmony](#harmony)
17. [Sound and samples](#sound-and-samples)
18. [Available sample banks](#available-sample-banks)
19. [Per-event parameters](#per-event-parameters)
    - [Sample slicing](#sample-slicing)
    - [Effect parameters (per event)](#effect-parameters-per-event)
20. [Transitions](#transitions)

**Performing**

21. [Tempo control](#tempo-control)
22. [Named tracks](#named-tracks)
23. [Song arrangement](#song-arrangement)
24. [Writing a song](#writing-a-song)
    - [Projects & buffers](#projects--buffers)
25. [Effect plugins](#effect-plugins)
26. [Visual plugins](#visual-plugins)

**Going further**

27. [Advanced language features](#advanced-language-features)
28. [Standard library](#standard-library)
29. [MIDI & External I/O](#midi--external-io)

**Saving and sharing**

30. [Session persistence and sharing](#session-persistence-and-sharing)
31. [AI assistant](#ai-assistant)
32. [Snippet library](#snippet-library)
33. [User accounts & community](#user-accounts--community)
34. [Embeddable component](#embeddable-component)

**Reference**

35. [Error messages](#error-messages)
36. [Grammar summary](#grammar-summary)
37. [Examples](#examples)

---

## Getting started

```bash
npm install

# Build the Rust/WASM synthesis engine (first time only)
npm run build:wasm

# Start the dev server
npx shadow-cljs watch app
# open http://localhost:3000
```

> If you skip `npm run build:wasm`, the app still works — it falls back to a JavaScript
> synthesis engine automatically. You'll see `audio backend: clojurescript synthesis`
> in the browser console instead of `audio backend: audioworklet+wasm`.

Type an expression in the editor and press **Alt+Enter** (macOS: **Option+Enter**) or click **▶ play**.

To stop: type `(stop)` and evaluate it, or click **■ stop**.

New here? Run `(tutorial)` for an eight-chapter guided tour, or `(demo :techno)` to hear a
complete track — see [Demos and tutorials](#demos-and-tutorials).

---

## Demos and tutorials

### Starter templates

Type in the command bar (the `>` input at the bottom):

    (demo :techno)

This loads a full multi-track techno pattern into the editor and starts playing it immediately.
Loading a demo first clears the tracks of whatever was playing before. Each demo is a genre
sketch that also showcases a group of features — its `;; Shows:` comment line names them:

| Demo | BPM | Style | Shows |
|---|---|---|---|
| `:techno` | 130 | Mini-notation drums, acid line | `~` mini-notation, `euclidean`, `synth :saw`, per-track `filter` + `distort`, `tween` fade-in |
| `:house` | 124 | Rhodes stabs, offbeat bass | FM `:epiano`, `def` + `comp` presets, `off`, `alt`, `chorus`, `synth :square` |
| `:ambient` | 72 | Pads, bells, long tails | FM `:epiano` / `:bell`, `dattorro-reverb`, `delay`, `degrade-by`, `tween` swell |
| `:dnb` | 174 | Chopped amen, saw bass | `sound` + `fmap` sample slices (`amencutup`), `rate`, `end`, `sometimes`, `chorus` |
| `:minimal` | 122 | Sparse, shifting groove | `euclidean` with rotation, `degrade-by`, `choose`, `off`, `sometimes`, FM `:marimba` |
| `:dub` | 76 | Skank, echoes, sub bass | `delay` feedback, `reverb`, `late`, `synth :square` + `filter`, FM `:trombone` |
| `:rock` | 118 | Distorted power chords | Karplus-Strong `:guitar`, `defn`, `amp-sim` + `cab`, `<...>` alternation |
| `:modular` | 100 | Self-built instruments | `defsynth`, UGens (`saw`, `noise`, `mix`, `lpf`, `hpf`), `env-perc` / `env-asr` / `env-gen`, `arrange` |
| `:experimental` | 110 | Algorithmic Lisp | `defn`, `let`, `fn`, `fmap`, `cat`, `jux`, `every`, `rev`, `transpose`, `bitcrusher` |

Type `(demo)` with no arguments to list all available demos.

### Interactive tutorial

    (tutorial)       ;; loads chapter 1
    (tutorial 3)     ;; loads chapter 3

Eight chapters that teach REPuLse from first principles. Each chapter is a playable
program — press **Alt+Enter** to hear it, read the comments, experiment, then move on.

| Chapter | Topic | Key concept |
|---|---|---|
| 1 | First sound | `seq` |
| 2 | Layering | `stack` |
| 3 | Speed | `fast`, `slow` |
| 4 | Evolution | `every` |
| 5 | Naming | `def` |
| 6 | Multi-track | `track` |
| 7 | Melody | `scale`, `chord` |
| 8 | Expression | `amp`, `decay`, `->>` |

---

## Key design principles (read this first)

REPuLse is a **pattern-based** live coding instrument. There are two distinct layers — do not mix their syntax:

### Layer 1: Pattern layer (99% of your code)

Patterns describe **what** sounds and **when**. All composition happens here:

- **Sources:** `seq`, `stack`, `pure`, `~` (mini-notation)
- **Transforms:** `fast`, `slow`, `rev`, `every`, `cat`, `euclidean`, `jux`, `off`, `sometimes`
- **Parameters:** `amp`, `decay`, `attack`, `release`, `pan`, `synth`, `rate`, `begin`, `end`
- **Per-event effects:** `lpf`, `resonance`, `hpf`, `bpf`, `shape`, `crush`, `gain`, `velocity`
- **Track effects:** `(fx :reverb 0.4)`, `(fx :delay :wet 0.3 :time 0.25)`
- **Composition:** `->>` (thread-last) chains transforms, parameters, and effects
- **Structure:** `def`, `let`, `fn`, `if`, `do`, `track`, `arrange`, `song`, `section`

### Layer 2: Instrument definition layer (defsynth only)

`defsynth` defines custom synthesis instruments from Web Audio UGen primitives. This is the **only** place where signal-flow constructs exist:

- **Oscillators:** `sin`, `saw`, `square`, `tri`, `noise`
- **Filters:** `lpf`, `hpf`, `bpf` (outside a `defsynth` body these names are the
  [per-event effect controls](#effect-parameters-per-event))
- **Envelopes:** `env-perc`, `env-asr`, `env` + `env-gen` (general envelope)
- **Routing:** `mix`, `gain`, `delay-node`
- **Modulation:** `bus`/`out`/`in` plus signal arithmetic (`*`, `+`) — any UGen parameter takes a number or a signal
- **Threading:** `->>` (thread-last) — UGens take their source as the **last** argument, like pattern transforms

⚠️ **Use `->>` in `defsynth` bodies too. `->` (thread-first) puts the source in the cutoff/level slot.**

### What REPuLse is NOT

REPuLse is not a signal-flow language. Unlike SuperCollider, Overtone, or Extempore:

- There is **no** inline oscillator/filter routing at the pattern level
- There is **no** `patch`, `instrument`, or `synth-def` block that wires oscillators to filters to outputs
- There is **no** patch bay at the pattern level — inter-synth routing uses `bus`/`out`/`in` inside `defsynth`
- There are **no** UGen functions like `osc-wt`, `filter-lp`, `distort` at the pattern level
- Effects are **not** inline signal processors — they are applied via `(fx :name value)` or inside a `->>` pipeline

---

## Complete example — from silence to a full track

Paste this into the editor and press **Alt+Enter**:

```clojure
;; 1. Tempo
(bpm 130)

;; 2. Building blocks — keywords are samples
(def kick  (seq :bd :_ :bd :_))
(def snare (seq :_ :sd :_ :sd))
(def hats  (fast 2 (seq :hh :_)))

;; 3. Bass line — scale maps degree numbers to pitches
(def bass
  (->> (scale :minor :c2 (seq 0 :_ 4 :_))
       (synth :saw)            ; sawtooth voice
       (amp 0.5)               ; loudness
       (decay 0.3)))           ; note length

;; 4. Pad — chord plays all chord tones at once
(def pad
  (->> (slow 4 (chord :minor :a3))
       (synth :fm :index 2)
       (amp 0.3)
       (attack 0.2)
       (decay 1.5)))

;; 5. Global effects
(fx :reverb 0.3)
(fx :compressor :threshold -18)

;; 6. One named track per part — all tracks play together
(track :kick  (every 4 (fast 2) kick))              ; double-speed fill every 4th bar
(track :snare snare)
(track :hats  hats)
(track :bass  (->> bass (fx :filter 600)))           ; per-track effect
(track :pad   (->> pad  (fx :dattorro-reverb 0.5)))   ; per-track effect
```

**How a buffer is evaluated:** every expression runs from top to bottom, but without `track`
only the value of the **last** expression is played. Ending the buffer with
`(stack kick snare hats bass pad)` would play all parts as one anonymous pattern. Named tracks
are usually the better choice: you can mute, solo and replace each part individually — see
[Named tracks](#named-tracks). If a buffer defines tracks **and** ends in a bare pattern, the
bare pattern wins: it replaces all tracks, and only it plays. A command-bar expression that
returns a plain value, such as `(slider 0.7 0 1)`, leaves playback unchanged.

---

## Common mistakes

These patterns are **wrong** in REPuLse. If you see AI-generated code that looks like this, it is hallucinated from other live coding languages.

### ❌ Inline signal-flow routing (SuperCollider/Overtone style)

```clojure
;; WRONG — no inline oscillator/filter wiring exists
(-> (osc :saw 110) (filter-lp 800 :res 0.4) (out :gain 0.5))
(patch :bass (let [o (osc-wt :table "growl")] (-> o (lpf 800) (out))))

;; RIGHT — use synth for voice selection, fx for effects
(->> (pure :c2) (synth :saw) (amp 0.5) (fx :filter 800))
```

### ❌ Thread-first `->` at pattern level

```clojure
;; WRONG — -> puts the pattern first; transforms take it last
(-> (seq :bd :sd) (fast 2) (amp 0.8))

;; RIGHT — ->> (thread-last) at pattern level
(->> (seq :bd :sd) (fast 2) (amp 0.8))
```

### ❌ Nonexistent functions

```clojure
;; WRONG — these functions do not exist in REPuLse
(osc-wt :table "heavy-growl")    ; no wavetable oscillator function
(filter-lp :cutoff 800)          ; no filter-lp — use (fx :filter 800)
(distort :drive 2.0)             ; no inline distort fn — use (fx :distort :drive 8)
(adsr :a 0.01 :d 0.3 :s 0.1)    ; no adsr — use (attack 0.01) (decay 0.3) (release 0.1)
(lfo :rate 0.25)                 ; no lfo function — build one with defsynth + bus
(out :gain env)                  ; out exists only inside defsynth and writes to a bus

;; RIGHT equivalents
(synth :saw)                              ; voice selection
(fx :filter 800)                          ; filtering
(fx :distort :drive 8)                    ; distortion
(->> pat (attack 0.01) (decay 0.3))       ; envelope params
;; LFO-like variation: use (every), (sometimes), patterned params
(amp (seq 0.9 0.4 0.9 0.4) pat)          ; patterned amplitude
```

### ❌ Calling a signal

```clojure
;; WRONG - signals are values, not functions
(saw :c4)        ; error: saw is a signal ... use (synth :saw ...)
(sine)           ; error: use it without parentheses

;; RIGHT
(synth :saw (seq :c4 :e4))               ; the saw voice
(pan sine (fast 8 (seq :hh)))            ; a signal as a parameter
(segment 8 sine)                         ; a signal discretised into events
```

A bare signal as a track (`sine` on its own) plays nothing: it has no rhythm. Give it
structure with `segment` or use it inside `pan`, `amp`, `range` and friends.

### ❌ Keyword arguments on pattern functions

```clojure
;; WRONG — pattern functions use positional args, not keyword args
(seq :bd :sd :rate 0.5 :sync true)
(fast :speed 2 :pattern (seq :bd :sd))

;; RIGHT — positional arguments
(fast 2 (seq :bd :sd))
(->> (seq :bd :sd) (rate 0.5))
```

### ❌ Expecting one broken track to stop everything

A track that fails while it plays — for example a patterned argument that sometimes
gives a non-number — is **skipped in the cycles where it fails** and reported once on
the output line, e.g. `Error in track :hats: Expected a number, got :x`. The other tracks
keep playing. A track that already fails in cycle 0 is an eval error
(`track :hats fails at cycle 0: …`) and nothing changes.

```clojure
(track :kick (seq :bd :bd :bd :bd))
(track :hats (fast "<1 1 x>" (seq :hh)))   ; x is not a number — cycles 2, 5, 8 … skip :hats
```

---

## The editor

The screen has four parts: the **outline column** on the left (a status head with BPM, song
progress and latency above the list of your definitions), the **inspector** next to it (only
open while something in the outline is selected), the **editor** (your program) and the
**command bar** below it (one-off commands).

| Key | Action |
|---|---|
| **Alt+Enter** / **Option+Enter** | Evaluate the entire buffer and start playback (works even when the editor is not focused) |
| **Ctrl+.** or **F9** | Run `(upd)` — apply changes without restarting running patterns; in a single-buffer project also stops tracks the buffer no longer declares |
| **Escape** | Close the inspector (clear the outline selection); with nothing selected, jump to the command bar |
| **F12** | With an outline selection: move the cursor to it; otherwise go to the definition under the cursor |
| **Cmd+K S** / **Ctrl+K S** | Wrap the number under the cursor in (slider …), or unwrap the slider under the cursor. Press K, release, then S; holding Cmd/Ctrl for both keys (**Cmd+K Cmd+S**) works too |

| **Cmd+K I** / **Ctrl+K I** | Open the insert menu (the hover `+`) at the cursor: on an empty line, or with the cursor at a list's `(` (wrap) or `)` (chain) |
| **Cmd+/** / **Ctrl+/** (German layout: **Cmd+Shift+7** / **Ctrl+Shift+7**) | Comment / uncomment the selected lines with `;` |
| **Ctrl+A** / **Cmd+A** | Select all |
| **Ctrl+Z** / **Cmd+Z** | Undo |
| **Ctrl+Shift+Z** / **Cmd+Shift+Z** | Redo |

The **footer line** shows the last result or error (screen readers announce it: it is a polite
live region). The **dot** in the header pulses on each beat when a pattern is playing; its text
alternative reads "playing" or "stopped".

Global shortcuts (Alt+Enter, Ctrl+. / F9, Cmd/Ctrl+A) do nothing while a dialog or the
snippet submit modal is open, and leave text fields outside the editors alone — Cmd/Ctrl+A in
the snippet search box selects the search text, not the editor.

#### Keyboard only

Every control works without a mouse: **Tab** reaches it, **Enter** or **Space** activates it.

| Where | Keys |
|---|---|
| Insert menu (**Cmd/Ctrl+K I**) | opens with the first entry focused; **↓ / ↑** move (wrapping), **Home / End** jump, **Enter / Space** insert the entry, **Esc** closes and returns to the editor |
| Outline | rows, the session line and the collapsed rail are Tab stops; **Enter / Space** selects a row (like a click), folds the song or opens the session block |
| History panel | evaluation entries and snapshots are Tab stops; **Enter / Space** selects one (shows its diff) |
| Buffer tabs | each tab is a name button and a **×** button; **Enter** on **×** asks `delete?`, a second **Enter** deletes the buffer |
| Inspector | `≋` (inline slider), `↗ L<n>` (go to code) and `esc` (close) are buttons |
| Dialogs | **Tab** cycles inside the dialog, **Enter** activates the focused button (Enter on Cancel cancels), **Esc** cancels; focus returns to where it was |

Keyboard focus survives the panels' redraws (the outline redraws every bar).

The **▶ play** / **■ stop** button in the header evaluates the current editor content and
toggles playback.

**Active code highlighting:** while a pattern plays, the tokens in the editor that produced
each event flash amber at the moment they fire. This lets you see exactly which part of your
code is being heard — useful for understanding how `every`, `fast`, and nested patterns behave
in real time.

**Hover documentation:** hover the mouse over any built-in name to see its signature, a
description, and an example.

### Argument hints and rhythm names

While the cursor is inside the argument list of a built-in (after the name and a space), a small
hint above the cursor shows the signature with the argument you are about to type highlighted.
`(euclidean 5 8 ` shows `(euclidean k n val)` with `val` highlighted; after `:bd ` it switches to
`(euclidean k n val rot)` with `rot` highlighted. Built-ins with several forms show the one that
fits the number of arguments typed so far (`(hpq 0.5 ` shows `(hpq q pat)`), `seq` and other
variadic built-ins keep the repeating argument highlighted, and for keyword options such as
`(export :song :tail ` the value (`secs`) is highlighted. In nested lists the hint belongs to the
innermost built-in; after its closing `)` it is the outer one again. **Escape** hides the hint
until the cursor enters a different list; it also disappears when the cursor leaves the list or
text is selected. User `def`/`defn` functions get no hint.

Hovering `euclidean` with integer literals adds a line naming the traditional rhythm, taken from
Toussaint's paper on Euclidean rhythms: `(euclidean 3 8 :bd)` adds `3 in 8 — tresillo (Cuba, West
Africa)`, `(euclidean 5 8 :bd)` names the cinquillo. A rotation argument gives `rotation 1 of 3 in
8 — tresillo …`. Hovering `struct` whose first argument is a literal step string (`t`/`1` for a
hit, `~`/`0`/`f` for a rest) names it when the steps are a Euclidean rhythm or a rotation of one:

```lisp
(struct "t ~ ~ t ~ ~ t ~" (pure :hh))   ; hover struct: 3 in 8 — tresillo (Cuba, West Africa)
```

Rhythms the paper does not name (such as `(euclidean 4 8 :bd)`) and non-literal arguments show no line.

### Command bar

The single-line input below the editor is for **commands you run once** and don't want in your
program — muting a track, tapping the tempo, loading samples:

```lisp
(mute! :kick)
(solo! :bass)
(tap!)
```

| Key | Action |
|---|---|
| **Enter** | Evaluate and clear the input |
| **Escape** | Clear the input and return to the editor |

The outer parentheses are optional: `mute! :kick` works the same as `(mute! :kick)`. The command
bar has the same highlighting and autocompletion as the editor, but its content is not saved.

Command-bar evaluations never stop or remove tracks — only Alt+Enter (and the play button)
decide what plays, see [What plays is what the code says](#what-plays-is-what-the-code-says).
`mute!`, `unmute!` and `solo!` are **code edits**: they write `:mute` / `:solo` into the
track's `(track :name …)` form and re-evaluate, exactly like the inspector buttons.

### Outline & go-to-definition

A column to the left of the editor lists every top-level `def`, `defn`, `defsynth` (shown as
`synth`), `track` and the `song` with its `section`s, each with its line number. The list is
read from the editor's syntax tree, so it keeps working while the code is invalid: forms that
still parse stay listed and a `~ partial` tag appears in the header. It updates about 150 ms
after you stop typing.

```lisp
(def kick (seq :bd :_ :bd :_))      ; def   kick        L1
(track :drums (stack kick))         ; track :drums      L2
(song                               ; ▾ song  8 bars    L3
  (section :verse 8 [:drums]))      ;     :verse 8b •   L4
```

- **Click a row** to select it: its lines are tinted in the editor (with a bar in the
  gutter), the form scrolls into view, and the [inspector](#status-head-and-inspector) opens
  next to the outline. The cursor does **not** move. Click the same row again to deselect.
- **⇧-click** another track to add it to (or remove it from) the selection — the inspector then
  shows every selected track. ⇧-click on anything else behaves like a plain click.
- **Esc** clears the selection and closes the inspector (the editor keeps focus). **F12** with
  a selection moves the cursor to the selected form's `(` (`Shift+F12` jumps back); the `↗ L3`
  link in the inspector header does the same.
- The song row is not selectable — clicking it folds / unfolds its sections. Selecting another
  buffer tab or collapsing the outline clears the selection.
- **Cursor inside** a form highlights its row (a section wins over its song).
- **Playing section** — while a song plays, the sounding section is marked `▶` in cyan with a
  thin progress line. Tracks show `■` (muted, dimmed) or a cyan `•` when audible in the playing
  section, and are dimmed when they rest in it. `▾` / `▸` folds the song's sections.
- **Run state (what you hear)** — outside a song every `track` row shows whether it runs:
  a cyan `•` when it plays, `■` (dimmed) when it is muted, and a dimmed row without a glyph
  (tooltip `not running`) when it is not scheduled. `(clear!)`, `(clear! :a)` and `(stop)`
  therefore dim rows instead of removing them; Alt+Enter brings the `•` back. The code is
  never changed. While a song plays, the section logic below applies instead.
- **running group** — audible tracks that the active buffer does not declare are listed under
  a `running` divider after the fx and master groups, each with `•` or `■`: a track started
  from the command bar shows `not in code`, a bare pattern shows `_` / `anonymous`, and a
  track declared in another project buffer shows that buffer's name — click it to switch there
  and jump to the form (`Shift+F12` returns). `:__preview__` tracks are never listed. These
  rows are not selectable and have no inspector. The group disappears when it is empty, e.g.
  after `(upd)` retires a command-bar track.
- **fx group** — top-level `(fx …)` forms are listed together in one `fx` group after all other
  rows (`fx  fx  1`, then `:reverb  L4`). Select the group to inspect every top-level effect,
  or one child to inspect just that effect. `fx` calls inside a `track` or `->>` are not listed
  (they belong to the track and show up in its inspector).
- **Session block** — when MIDI CC mappings, buses or external sample sources exist, a
  collapsed `▸ session  midi 2 · buses 1 · sources 1` line appears above the footer (zero
  counts are omitted). Click it to list them; the open/closed state is remembered.
- **Collapse** with `‹` (or `Cmd/Ctrl-Shift-O`) to a 28 px rail that shows one bar per section;
  click the rail or press the shortcut to restore. The choice is remembered across reloads, and
  the outline starts collapsed on narrow windows.

The footer lists the hints: `click inspect · ⇧ click add`, `F12 go to def · esc close`,
`⌘⇧O hide`.

| Action | Shortcut |
|---|---|
| Select a row / inspect it | click (again to deselect) |
| Add / remove a track from the selection | `⇧-click` |
| Close the inspector | `Esc` |
| Move the cursor to the selected form | `F12` (with a selection) or `↗ L<n>` in the inspector |
| Go to definition of the name under the cursor | `Cmd/Ctrl-click` on the name, or `F12` (no selection) |
| Jump back (up to 50 jumps) | `Shift+F12` |
| Show / hide the outline | `Cmd/Ctrl-Shift-O` |

Names resolve to the **last** matching form: a symbol finds `def` / `defn` / `defsynth`, a
keyword such as `:drums` (also inside a `section` vector) finds `(track :drums …)`. Names that
are not defined in the buffer (like `:bd` or built-ins) do nothing. The `<repulse-editor>` embed
has no outline and no go-to-definition.

### Status head and inspector

The **status head** sits at the top of the outline column:

- **BPM** — the current tempo (yellow, dashed underline). Click it to type a new tempo and press
  **Enter** (or click elsewhere); **Esc** cancels. Only whole numbers from 40 to 300 are
  accepted — anything else marks the field red and keeps it open. With the number focused,
  **↑ / ↓** change it by 1 and **⇧↑ / ⇧↓** by 10. The new tempo is also written into the code:
  the number in the first `(bpm …)` form changes (one undo step), or `(bpm N)` is added as the
  first line when the code has none. So the next Alt+Enter keeps the tempo you set.
- **Badges** — the active drum-machine bank prefix (when one is set) and the audio backend:
  `wasm` (AudioWorklet + Rust/WASM) or `js` (fallback).
- **Song progress bar** — while the buffer has a `(song …)`, one segment per section, sized by
  its bars; the playing section is bright cyan and fills up bar by bar. Hover it for
  `▶ chorus · bar 13/20`. **Click a segment to cue that section**: while the song plays it starts
  at the next bar; while stopped, the last evaluated song starts there.
- **Loudness** — `−14.2 LUFS · TP −1.0` while playing: short-term loudness and true peak of the
  last 3 seconds, after the output stage and before `(volume …)`. It turns yellow for a second
  when the true peak goes above −1.0 dBTP, and shows `—` when stopped. Hover it for the
  integrated loudness since the last evaluation. See
  [Loudness & monitoring](#loudness--monitoring).
- **Latency** — `latency 5.3 ms` (the audio output latency) once audio has started. During a
  real-time `(export :song :realtime)` capture it shows `● REC 12.0 / 50.0 s` instead, and while
  a `(rec …)` take records `● REC vox 1/2` (see "Own samples & recording").

The **inspector** opens to the right of the outline whenever a row is selected and shows only
that selection. Its header names the kind and the name, `↗ L3` (move the cursor there) and
`esc` (close):

| Selection | Inspector shows |
|---|---|
| **track** | `M` (mute) / `S` (solo) buttons — they write `:mute` / `:solo` into the track's form, see [Mute and solo live in the code](#mute-and-solo-live-in-the-code) — and the state (`live`, `muted`, `solo`, `muted by solo`, `rests in :outro`); **params** sliders for `amp`, `pan`, `decay`, `attack`, `release`, `rate`, `begin`, `end` and text rows for `synth` / `bank`; a `≋` toggle on each param slider whose value is a literal number in the code (cyan when it is an inline `(slider …)`, click to wrap/unwrap — see [Inline sliders](#inline-sliders--slider)); the track's **fx chain** in signal order with a slider per parameter |
| several tracks (⇧-click) | one block per track, each with its own `↗ L` link |
| **section** | its length, a bar strip (current bar cyan), `▶ bar k/n` while it plays or a `▶ cue` button (cue it at the next bar), and its tracks with `M` / `S` and an `amp` slider |
| **def / defn / synth** | a syntax-coloured preview of the form (first 12 lines) and `Used by :drums, :bass.` |
| **fx** (group or one effect) | a slider per parameter of the top-level effect(s), "applies after all tracks" |
| **master** (group, kind `master`, title `fx`) / **master fx** (one effect) | the same sliders for the effects inside `(master …)`; the sliders rewrite the literal inside that exact `(fx …)` form |

The outline lists a `(master …)` block as a `master fx N` group after everything else, behind a
divider; its children are the block's `(fx …)` forms. Selecting the group highlights all of them.

Sliders **write into your code**: dragging the `amp` slider of `(track :bass (->> … (amp 0.6)))`
to 0.75 turns the buffer into `(amp 0.75)` and re-evaluates it 150 ms later (effect sliders
change the sound immediately). Hold **⇧** while dragging for 10× finer control. A focused
slider also responds to **← / →** (one step) and **⇧← / ⇧→** (ten steps). A whole drag — or
one key press — is **one undo step**: `Cmd/Ctrl+Z` restores the previous number. Drag the
inspector's right edge to resize it (180–380 px; the width is remembered).

A track that has not been evaluated yet shows `not evaluated — Alt+Enter`; its sliders appear
after the first evaluation.

### Inline sliders — `slider`

`(slider value min max)` evaluates to `value` — a plain number, so it works wherever a number
works. In the editor the whole form is drawn as a small draggable bar (cyan fill, the value on
the right):

```lisp
;; before
(track :bass (->> (seq :e1 :g1) (synth :saw) (amp 0.7)))

;; after — drag the bar to change 0.7 in the code
(track :bass (->> (seq :e1 :g1) (synth :saw) (amp (slider 0.7 0 1))))

(fx :filter :freq (slider 800 20 20000))   ; log scale automatically
(slider 5 1 10 :log)                        ; force log; :lin forces linear
```

- **Drag** left/right: 140 px is the full range. The new value is written into the code on every
  move and the buffer re-evaluates 150 ms after the pointer stops (the same path as the inspector
  sliders). Hold **⇧** for 10× finer steps (a `×0.1` tag shows). A whole drag is **one undo step**.
- **Scale:** logarithmic when `min > 0` and `max / min ≥ 100` (e.g. `20 20000`), linear otherwise.
  An optional 4th argument `:log` or `:lin` forces it; `:log` needs `min > 0`.
- **Formatting:** whole numbers when `max ≥ 100` (`632`), otherwise two decimals (`0.70`). The
  number written into the code uses the same text.
- **Editing the text:** when the cursor (or a selection) touches the form — including right before
  its `(` or after its `)` — the widget turns back into text so you can type. Double-click a widget
  to select its value. Only single-line forms whose value, min and max are number literals become
  widgets; `(slider x 0 1)` with a symbol evaluates but stays text.
- **Cmd+K S / Ctrl+K S** on a number literal wraps it: `(decay 0.25)` → `(decay (slider 0.25 0 2))`.
  On an existing slider it unwraps back to the number. The range comes from the parameter name
  (the keyword before the number, the effect's main parameter in `(fx :filter 800)`, or the
  function name):

  | Param | Range |
  |---|---|
  | `amp` | 0 – 1 |
  | `pan` | -1 – 1 |
  | `decay` | 0 – 2 |
  | `freq` | 20 – 20000 (log) |
  | `bpm` | 40 – 300 |
  | anything else | 0 – 1 |

  If the number lies outside, the range is widened to include it (`(amp 1.5)` →
  `(slider 1.5 0 1.5)`).
- **Clamping:** a value outside `[min, max]` is clamped, and the evaluation shows a warning
  (yellow underline + output line), e.g.
  `Warning: slider value 2 is outside [0, 1] — clamped to 1`.
- **Errors:** wrong argument count, non-numbers, `min ≥ max`, a 4th argument other than
  `:log` / `:lin`, and `:log` with `min ≤ 0` are evaluation errors, e.g.
  `slider min must be less than max — got min 1, max 0`.
- **Inspector `≋`:** a track's param row shows `≋` when the param is a literal number in the code
  (dim — click to wrap it in `(slider …)`) or an inline slider (cyan — click to unwrap). Inspector
  sliders on a wrapped param write into the slider's value (clamped to its range).

Inline sliders are drawn in the main editor only (not in the `<repulse-editor>` embed or the
command bar); `slider` itself evaluates everywhere.

### Visualizers — `pianoroll` `punchcard` `spiral` `scope` `spectrum`

Wrap a track's pattern in a visualizer and a live view of **that track** appears under its form
in the editor. Visualizers only decorate the pattern: the events (and so playback, export and
MIDI) are exactly the same with or without them.

```lisp
;; a piano roll scrolls under this form: :c3 :eb3 :g3 :bb3 on their pitch rows,
;; a playhead that crosses each note when you hear it
(track :lead (pianoroll (->> (seq :c3 :eb3 :g3 :bb3) (synth :saw))))

;; an oscilloscope of this track's own audio (not the master mix)
(track :bass (scope (->> (seq :c2 :_ :c2 :g1) (synth :saw))))

;; options map first, pattern last — so ->> threading works
(track :drums (->> (seq :bd :sd :bd :sd) (punchcard {:cycles 2 :labels true})))

;; up to 3 per track, stacked
(track :pad (scope (spectrum (->> (chord :minor :c3) (synth :supersaw)))))
```

| Built-in | Shows | Options (default) |
|---|---|---|
| `pianoroll` | The track's events scrolling past a fixed playhead. Pitched notes on their MIDI rows (highest on top), drums and samples in lanes above. Brighter = louder (`amp`). | `:cycles` (4, 1–16) · `:playhead` (0.5, 0–1) · `:labels` (false) · `:fold` (true — only used pitches; false = full range) · `:height` (80 px, 32–240) |
| `punchcard` | A static grid of whole cycles; the playhead sweeps it. Same rows and lanes as `pianoroll`. | `:cycles` (1, 1–16) · `:labels` (true) · `:height` (48) |
| `spiral` | One turn per cycle, events as arcs, the playhead as a rotating radius. | `:cycles` (2, 1–8) · `:height` (120) |
| `scope` | The track's audio waveform. | `:scale` (1, 0.1–10) · `:trigger` (true — start at a rising zero crossing) · `:height` (64) |
| `spectrum` | The track's spectrum: 2048-point FFT, 20 Hz–20 kHz, −90…−10 dB. | `:log` (true — log frequency axis) · `:height` (64) |

- **Timing:** every view follows the *heard* position — the scheduler clock minus the audio
  output latency — so a note lights up when you hear it, at any tempo. In a song, views follow
  the song bar and tracks that rest in the current section are drawn dimmed, like muted tracks.
- **Wrap the whole track pattern.** A function applied *after* a visualizer builds a new pattern
  and drops it. The evaluation then warns, e.g.
  `pianoroll has no effect here — it must wrap the whole track pattern, e.g. (track :lead (pianoroll …))`,
  and the widget shows `not playing — evaluate to start`.
- **Which track:** the widget belongs to the form's `(track :name …)`; a bare top-level pattern
  is the anonymous track `:_`. `def`, `defn` and `song` forms get no widget.
- **Errors:** `pianoroll expects a pattern as its last argument, got 3`;
  `pianoroll: unknown option :cycle — did you mean :cycles?`;
  `pianoroll: :cycles must be between 1 and 16, got 40`. More than 3 visualizers on one track is
  a warning (`track :lead shows at most 3 visualizers — ignoring spiral`).
- **Per-track audio (scope, spectrum):** samples and tracks with track FX are measured with a
  per-track analyser; synth voices are metered inside the WASM engine. The engine meters up to
  16 tracks; a 17th shows `no meter: more than 16 tracks`. When a track mixes both kinds of voice,
  the two sources are summed but not sample-aligned.

Visualizers are drawn in the main editor only (not in the `<repulse-editor>` embed); the
built-ins evaluate everywhere.

### Track panel

The panel under the editor shows one row per running track, in one of five modes:

| Mode | Shows |
|---|---|
| `▦ punch` (default) | `punchcard` of the current cycle, with labels |
| `⊟ roll` | `pianoroll`, 4 cycles around the playhead |
| `∿ scope` | each track's own waveform |
| `⊞ spec` | each track's own spectrum |
| `◐ level` | each track's peak level and the last 4 seconds of its RMS level |

All modes use the same rules as the in-code visualizers: exact events or measured audio, the heard
position, muted and resting tracks dimmed. The track buttons next to the modes mute a track by
writing `:mute` into its form.

The panel grows by 32 px per track (126 px minimum) instead of cutting off rows, and draws at the
screen's pixel density, so the track names stay sharp at any window width.

#### Hiding the bottom panels

The track panel and the frequency analyser below it each have a **×** in their top-right
corner. Close either one on its own; the editor takes the freed space. A closed panel leaves a
button in the status bar — **+ track viz** or **+ spectrum** — that brings it back. Which panels
are closed is remembered in this browser (`localStorage`, key `repulse.closed-panels`); it is
not part of the project or a share link. A closed track panel stops drawing; in-code
visualizers keep running.

---

## Language basics

REPuLse-Lisp is a minimal Lisp. Every expression is either a literal or a function call.

### Comments

```lisp
; this is a line comment — everything after ; is ignored
(seq :bd :sd)  ; inline comment after an expression
```

Comments run to the end of the line. There are no block comments.

### Literals

```lisp
42          ; integer
3.14        ; float
"hello"     ; string
:bd         ; keyword  — the main way to name sounds
true false  ; booleans
nil         ; null
```

Strings support the standard escape sequences: `\n` (newline), `\t` (tab), `\\` (backslash),
`\"` (double quote).

Commas are treated as whitespace — `{:a 1, :b 2}` is the same as `{:a 1 :b 2}`.

### Function calls

```lisp
(function arg1 arg2 ...)
```

### Arithmetic

```lisp
(+ 1 2)        ; => 3
(- 10 3)       ; => 7
(* 2 (+ 3 4))  ; => 14
(/ 1 3)        ; => 0.333...
```

### Comparison and logic

```lisp
(= 1 1)        ; => true
(not= 1 2)     ; => true
(< 1 2)        ; => true
(>= 4 4)       ; => true
(not true)     ; => false
```

These work on single values. To compare every value of a *pattern* use the pattern
versions `lt` `gt` `lte` `gte` `eq` `ne` (see
[Comparisons, rounding and math](#comparisons-rounding-and-math-on-patterns)).

### Map literals and operations

```lisp
{:key "value" :n 42}         ; map literal

(get {:a 1} :a)              ; => 1
(get {:a 1} :b "default")    ; => "default"
(assoc {:a 1} :b 2)          ; => {:a 1 :b 2}
(merge {:a 1} {:b 2})        ; => {:a 1 :b 2}
(keys {:a 1 :b 2})           ; => (:a :b)
(vals {:a 1 :b 2})           ; => (1 2)
```

Maps are mainly used for parametric section factories:

```lisp
(def make-section
  (fn [opts]
    (let [dense? (get opts :dense false)]
      (if dense? (stack kick snare hats) (stack kick snare)))))

(make-section {:dense true})
```

### Local bindings — `let`

```lisp
(let [x 4
      y 2]
  (fast x (seq :bd :sd)))
```

The body of a `let` may contain multiple expressions; the last is returned:

```lisp
(let [n 3
      base (seq :bd :sd)]
  (fast n base))    ; this is the return value
```

Later bindings may reference earlier ones in the same `let`:

```lisp
(let [base (seq :bd :sd)
      fast-base (fast 2 base)]
  fast-base)
```

### Anonymous functions — `fn`

```lisp
(fn [x] (fast x (seq :bd :sd)))
```

A function body may contain multiple expressions; the last one is the return value:

```lisp
(fn [n]
  (def base (seq :bd :sd))   ; side effect: binds 'base'
  (fast n base))             ; return value
```

`lambda` is an alias for `fn`:

```lisp
(lambda [x] (* x 2))        ; same as (fn [x] (* x 2))
```

`& rest` collects any further arguments as a list (`nil` when there are none):

```lisp
((fn [a & more] more) 1 2 3)   ; => (2 3)
((fn [a & more] more) 1)       ; => nil
```

The number of arguments is checked. A call with too few or too many is an error that
names the function (`defn` name, otherwise `fn`):

```lisp
(defn f [x] x)
(f)                  ; Error: f expects 1 argument, got 0
((fn [a] a) 1 2)     ; Error: fn expects 1 argument, got 2
(defn g [a & r] a)
(g)                  ; Error: g expects at least 1 argument, got 0
```

`recur` only works inside `loop`; anywhere else it is the error `recur outside loop`.

### Conditionals — `if`

```lisp
(if condition then-expr else-expr)
(if condition then-expr)     ; else is optional — returns nil when false
```

```lisp
(if true  :yes :no)          ; => :yes
(if false :yes :no)          ; => :no
(if false :yes)              ; => nil

; Common pattern inside fmap:
(fmap (fn [x] (if (= x :bd) 80 440)) (seq :bd :sd))
```

### Sequential evaluation — `do`

`do` evaluates a sequence of expressions and returns the value of the last one:

```lisp
(do (bpm 140) (seq :bd :sd)) ; set BPM then return the pattern
```

This is useful when you want to perform a side effect (like `bpm`) before returning a pattern.
`def` inside `do` works as expected:

```lisp
(do
  (def kick (seq :bd :_ :bd :_))
  (def snare (seq :_ :sd :_ :sd))
  (stack kick snare))
```

### Top-level definitions — `def` and `defn`

`def` binds a name for the rest of the session:

```lisp
(def kick  (seq :bd :_ :bd :_))
(def snare (seq :_ :sd :_ :sd))
(stack kick snare)
```

Re-evaluate a `def` to change it — patterns that use the name pick up the new value on the next
cycle. Use `let` for names you only need inside one expression.

`defn` defines a named function — shorthand for `(def name (fn [args] body))`:

```lisp
(defn double-time [p] (fast 2 p))
(double-time (seq :bd :sd))
```

---

## Pattern functions

A **Pattern** is a pure function from a time span to a list of events. Evaluating a pattern
expression starts playback; evaluating a non-pattern expression (a number, string, etc.)
just prints the result.

### `seq` — sequence

Spread values evenly across one cycle (one bar):

```lisp
(seq :bd :sd :bd :sd)        ; kick snare kick snare, 4 per bar
(seq :bd :sd :hh :sd :hh)    ; 5 notes per bar (odd metres work fine)
(seq 220 440 330 550)         ; tone sequence in Hz
```

### `stack` — layer

Play multiple patterns simultaneously:

```lisp
(stack (seq :bd :bd :bd :bd)
       (seq :_ :sd :_ :sd)
       (seq :hh :hh :hh :hh))
```

### `pure` — single value

One value repeated every cycle:

```lisp
(pure :bd)    ; one kick per bar
```

### `fast` — speed up

```lisp
(fast 2 (seq :hh :hh))    ; double speed — 4 hats per bar
(fast 0.5 (seq :bd :sd))  ; half speed — one hit every 2 bars
(fast 1/3 (seq :bd :sd))  ; rationals stay exact — no float drift
(fast "<1 2 4>" (seq :bd :sd))  ; patterned factor — see Patterned arguments
```

### `slow` — slow down

```lisp
(slow 2 (seq :bd :sd :bd :sd))    ; half speed
(slow 3 (pure :bd))               ; one kick every 3 bars
(slow (seq 1 2) (seq :bd :sd :hh :oh))  ; factor may be a pattern
```

A sound whose event spans several cycles (as in `(slow 3 (pure :bd))`) triggers once,
at its start — not again at every cycle boundary.

### `rev` — reverse

Reverse event order within each cycle:

```lisp
(rev (seq :bd :sd :hh :cp))    ; cp hh sd bd
```

### `every` — conditional transform

Apply a transformation every nth cycle, leave pattern unchanged otherwise:

```lisp
(every 4 (fast 2) (seq :bd :sd))   ; double speed on every 4th bar
(every 2 rev (seq :bd :hh :sd :hh)) ; reverse every other bar
(every "<2 4>" rev (seq :bd :sd))   ; n may be a pattern
```

### `fmap` — transform values

Apply a function to every event value:

```lisp
(fmap (fn [x] (if (= x :bd) 80 440)) (seq :bd :sd))
; plays 80 Hz on bd events and 440 Hz on sd events
```

---

## Pattern combinators

These functions extend the pattern algebra with rhythmic algorithms, time-shifting,
stochastic variation, and spatial layering.

### `euclidean` — Euclidean rhythms

Distribute `k` onsets across `n` steps as evenly as possible. Since TL3 this is Tidal's
exact `bjorklund` algorithm — `(euclidean 3 8 :bd)` is `bd . . bd . . bd .`. (Before TL3
all hits bunched at the start of the cycle: `bd bd bd . . . . .`. Existing patterns that
use `euclidean` now sound different — and correct.)

```lisp
(euclidean 5 8 :bd)      ; x . x x . x x .  — Afro-Cuban clave feel
(euclidean 3 8 :sd)      ; x . . x . . x .  — tresillo
(euclidean 7 16 :hh)     ; complex subdivision

; Optional rotation — shift the pattern LEFT by r steps (Tidal's direction):
(euclidean 3 8 :x 2)     ; . x . . x . x .

; k, n and rotation may be patterns:
(euclidean "<3 5>" 8 :bd)  ; 3 hits on even cycles, 5 on odd

; A negative k gives the inverted rhythm; k > n clamps to n:
(euclidean -3 8 :x)

; Struct form — when the third argument is a PATTERN it receives the rhythm
; (steps that are not hits produce no events), like Strudel's euclid:
(euclidean 3 8 (seq :bd :sd))   ; bd [0,1/8)  bd [3/8,1/2)  sd [3/4,7/8)
```

`euclid-legato` / `euclid-legato-rot` make each hit last until the next one (the last hit
lasts to the end of the cycle):

```lisp
(euclid-legato 3 8 (pure :x))             ; [0,3/8) [3/8,3/4) [3/4,1)
(euclid-legato-rot 3 8 2 (pure :x))       ; rotated; steps before the first hit rest
```

### `cat` — sequential concatenation

Play patterns in sequence, one per cycle, then loop:

```lisp
(cat (seq :bd :sd) (seq :hh :oh :hh :oh))   ; 2-cycle loop
(cat kick fill fill fill)                     ; 1 fill per 4 cycles
```

### `late` / `early` — time shifting

Shift all events forward (`late`) or backward (`early`) within the cycle:

```lisp
(late  0.25  (seq :bd :sd :bd :sd))   ; delay by ¼ cycle
(early 0.125 hihat)                    ; advance by ⅛ cycle
(late "<0 1/8>" (seq :hh :hh :hh :hh)) ; nudge every other cycle
```

Amounts may be integers, rationals (`1/3` is exact) or floats; floats become the
nearest rational with a denominator up to 1 000 000, so `0.3333333` is exactly `1/3`.

> **Random sequences changed in TL4.** Randomness now uses Tidal's exact `timeToRand`
> (see [Randomness](#randomness---rand-irand-perlin)), so the old, visibly periodic 0–99
> hash is gone and **which cycles/events are picked is different from before**:
>
> | Before TL4 | Now |
> |---|---|
> | `sometimes` / `often` / `rarely` / `sometimes-by` transformed whole **cycles** | They decide **per event**. The old behaviour is `some-cycles` / `some-cycles-by` |
> | `choose` / `wchoose` gave one value per cycle | They are **signals** (silent on their own): `(segment 4 (choose [:bd :sd]))`. The old behaviour is `choose-cycles` / `wchoose-cycles` (or `randcat`) |
> | `degrade` / `degrade-by` used a coarse hash of the event time | They keep an event when `rand` at its start is `>= prob` — different events survive |
> | `(~ "bd?")` was truly random on every query | `?` is deterministic and repeats identically each time you evaluate it; `?0.3` sets the amount |
>
> There is no legacy flag. Use `(with-seed n pat)` to get a different (still
> deterministic) variation.

### `sometimes` family — per-event probabilistic transforms

Each **event** independently goes through the transform with a given probability. The
result is deterministic — the same event time always gets the same decision:

```lisp
(sometimes (fast 2) (seq :bd :sd :hh :cp))   ; each event: 50% through (fast 2)
(often (fast 2) (seq :hh :oh))               ; 75%
(rarely rev melody)                          ; 25%
(sometimes-by 0.2 (fast 4) fill)             ; custom probability
(sometimes-by "<0.1 0.9>" rev fill)          ; probability may be a pattern
```

| Name | Probability |
|---|---|
| `almost-never` | 0.1 |
| `rarely` | 0.25 |
| `sometimes` | 0.5 |
| `often` | 0.75 |
| `almost-always` | 0.9 |
| `always` | 1 (`(always f pat)` ≡ `(f pat)`) |
| `never` | 0 (`(never f pat)` ≡ `pat`) |

`(sometimes-by x f pat)` is `(stack (degrade-by x pat) (f (undegrade-by x pat)))`: every
event takes exactly one of the two branches *before* `f` is applied.

### `some-cycles` / `some-cycles-by` — per-cycle probabilistic transforms

The whole cycle is either transformed or not (this is the pre-TL4 behaviour of
`sometimes`). Cycle `c` is answered by `(f pat)` when `rand` at `c` is `< prob`:

```lisp
(some-cycles rev (seq :c4 :e4 :g4 :c5))      ; reverse ~50% of cycles
(some-cycles-by 0.3 (fast 2) (seq :bd :sd))  ; ~30% of cycles
(some-cycles-by "<0 1>" rev (seq :a :b))     ; probability may be a pattern
```

### `degrade` / `undegrade` / `degrade-by-with` — probabilistic event removal

An event is kept when `rand` at the start of the event is `>= prob`; `undegrade-by` keeps
the complement (`rand < prob`), so `(stack (degrade-by x p) (undegrade-by x p))` ≡ `p`:

```lisp
(degrade (seq :hh :hh :hh :hh))             ; drop ~50% of hi-hats
(degrade-by 0.3 (fast 4 (seq :hh :oh)))     ; drop 30% of events
(degrade-by "<0 0.5>" (fast 8 (pure :hh)))  ; patterned probability
(undegrade-by 0.3 (fast 8 (pure :hh)))      ; keep the 30% degrade-by 0.3 would drop
(degrade-by-with saw 0.5 (fast 8 (pure :hh))) ; your own random source: keep where saw >= 0.5
```

### Random choice — `choose` `wchoose` `choose-cycles` `randcat`

`choose` and `wchoose` are **continuous signals** (like `rand`): they have no onsets of
their own, so sample them with `segment` or `struct`. Weights come first in `wchoose`:

```lisp
(segment 4 (choose [:bd :sd :hh :oh]))         ; four random picks per cycle
(struct "t ~ t t" (choose [:bd :sd]))
(segment 4 (wchoose [[3 :bd] [1 :sd]]))        ; weighted: bd is 3x as likely
(segment 4 (choose-with sine [:a :b :c]))      ; pick with your own 0..1 signal
```

> A bare `(choose [:bd :sd])` is silent after TL4. Use `choose-cycles` for one pick per
> cycle (the old behaviour).

```lisp
(choose-cycles [:bd :sd :hh])                  ; one value per cycle
(wchoose-cycles [[3 :bd] [1 :sd]])             ; weighted, one per cycle
(randcat (seq :bd :sd) (seq :hh :hh :oh) (seq :cp))   ; a random pattern per cycle
(wrandcat [3 (seq :bd :sd)] [1 (pure :cp)])    ; weighted random pattern per cycle
(choose-in [(seq :a :b) (seq :c :d)])          ; chosen pattern keeps its own structure
```

`choose-in` and `choose-in-with` depend on where a query starts, so they can differ
between scheduler chunks; prefer `randcat` for a stable per-cycle choice.

### `jux` / `jux-by` — stereo spatial layering

Stack the original pattern (panned left) with a transformed copy (panned right):

```lisp
(jux rev (seq :c4 :e4 :g4))    ; original left, reversed right
(jux (fast 2) (seq :hh :oh))   ; normal left, double-speed right
(jux-by 0.5 rev melody)        ; half stereo width
(jux-by "<0.3 1>" rev melody)  ; width may be a pattern
```

### `off` — time-offset layering

Layer the original with a time-shifted, transformed copy:

```lisp
(off 0.125 (fast 2) (seq :c4 :e4 :g4))   ; original + shifted double-speed copy
(off 0.25  rev      (seq :bd :sd :hh))    ; original + ¼-cycle offset reversed copy
(off "<1/8 1/4>" (fast 2) (seq :bd :sd))  ; amount may be a pattern
```

Combines freely with all other combinators:

```lisp
(->> (euclidean 5 8 :bd)
     (sometimes rev)
     (jux (fast 2))
     (amp 0.8))
```

### Layering — `superimpose` `layer` `echo` `stut` `echo-with` `stutter` `jux-flip` `xfade`

```lisp
(superimpose (fast 2) (seq :a :b))                       ; original + double-speed copy
(superimpose (comp (fast 2) (add 12)) (seq :c3 :e3 :g3)) ; + octave-up double-speed copy
(layer rev (fast 2) (seq :a :b))                         ; reversed + double-speed, no original
(echo 3 1/8 0.6 (seq :cp))        ; 3 copies, 1/8 apart, amp 1 0.6 0.36 (multiplies existing amp)
(stut 3 0.5 1/8 (seq :cp))        ; same, Tidal argument order: (stut times feedback time pat)
(echo-with 3 1/8 (add 12) (seq :c3))   ; copies go up an octave each time (Tidal stutWith)
(stutter 4 1/16 (seq :bd))        ; 4 unchanged copies, 1/16 apart
(jux-flip rev (seq :a :b))        ; like jux, the sides swap every cycle
(jux-flip-by 0.5 rev (seq :a :b)) ; narrower stereo width
(xfade (seq :bd :bd) "<0 0.5 1>" (seq :hh))   ; crossfade a→b by scaling amp
```

`superimpose` and `layer` take any number of functions and the pattern last; with only
functions they return a transformer for `->>`. `echo`, `stut`, `echo-with`, `stutter`,
`jux-flip-by` and `xfade` accept patterns for their numbers. `xfade` position 0 plays only
`a`, 1 only `b`; at 0.5 both are at full level.

---

## Patterned arguments

Every numeric argument of a pattern transformer may itself be a pattern — REPuLse is
"patterns all the way down", like Tidal. Where a number is expected you can pass:

- a number or rational: `(fast 2 pat)`, `(late 1/8 pat)`
- a pattern: `(fast (seq 1 2) pat)`
- a mini-notation string, parsed as if wrapped in `~`: `(fast "<1 2 4>" pat)`

```lisp
(fast (seq 1 2) (seq :bd :sd))          ; 1× in the first half, 2× in the second
(fast "<1 2 4>" (seq :bd :sd))          ; one factor per cycle
(late "<0 1/8>" (seq :hh :hh :hh :hh))  ; nudge every other cycle
(euclidean "<3 5>" 8 :bd)               ; alternate 3 and 5 hits per 8 steps
```

Functions with patternable arguments: `fast`, `slow`, `late`, `early`, `every` (n),
`euclidean` (k, n, rotation), `sometimes-by` (probability), `degrade-by`
(probability), `off` (amount), `jux-by` (width). The curried forms still work:
`(fast "<1 2>")` returns a transformer for `->>`.

The argument pattern decides *which value is in force when*; the rhythm still comes
from the pattern being transformed (Tidal's `innerJoin`). With `(fast (seq 1 2) …)`
the first half of each cycle plays at normal speed and the second half at double speed.
Rational atoms such as `1/8` are exact inside mini-notation strings.

---

## Pattern arithmetic — `add` `sub` `mul` `div` `set`

Combine a pattern's values with a number, a pattern or a mini-notation string:

| Built-in | Meaning |
|---|---|
| `(add [mode] amt pat)` | value + amt |
| `(sub [mode] amt pat)` | value − amt |
| `(mul [mode] amt pat)` | value × amt |
| `(div [mode] amt pat)` | value ÷ amt (÷ 0 leaves the value unchanged) |
| `(set [mode] ctrl pat)` | merge control maps into each event; `ctrl` wins (Tidal `#`) |

```lisp
(add 12 (seq :c3 :e3 :g3))                ; note keywords move by semitones → :c4 :e4 :g4
(->> (seq 0 2 4 7)
     (add "<0 2 4>")                       ; shift scale degrees per cycle
     (scale :minor :c3))
(mul 2 (seq 220 330))                      ; Hz numbers
(set {:amp 0.5 :pan -0.5} (seq :c4 :e4))  ; like (->> … (amp 0.5) (pan -0.5))
(set (seq {:amp 1.0} {:amp 0.4}) (seq :bd :hh :sd :hh))
```

Values: numbers are combined directly; note keywords (`:c4`) go through MIDI note
numbers and back; parameter maps apply the operation to `:note`; anything else —
rests `:_`, drum names — passes through unchanged.

### Choosing where the rhythm comes from

The optional leading mode keyword picks which side supplies the event structure (the
Tidal `|+` / `+|` / `|+|` family, Strudel `.add.in` / `.out` / `.mix` / `.squeeze`):

| Mode | Rhythm from | Tidal |
|---|---|---|
| `:in` (default) | the pattern (last argument) | `\|+` |
| `:out` | the amount | `+\|` |
| `:mix` | both — event boundaries of either side | `\|+\|` |
| `:squeeze` | the pattern; a whole cycle of the amount is squeezed into each event | `\|\|+` |
| `:reset` | the pattern restarts (its current cycle) on every event of the amount | Strudel `.reset` |
| `:restart` | the pattern restarts from cycle 0 on every event of the amount | Strudel `.restart` |

```lisp
(add :in  (seq 10 20) (seq 1 2 3))   ; rhythm of (seq 1 2 3)   → 11 12 23
(add :out (seq 10 20) (seq 1 2 3))   ; rhythm of (seq 10 20)   → 11 22
(add :mix (seq 10 20) (seq 1 2 3))   ; both rhythms intersect  → 11 12 22 23
(add :squeeze (seq 0 7) (seq :c3 :g3)) ; each note becomes a two-note figure
(add :reset (seq 0 12) (seq :c4 :e4 :g4 :b4)) ; the arpeggio restarts on each amount event: c4 e4 | c5 e5
```

Every form has a curried version for `->>`: `(add 7)` and `(add :out "<0 12>")` return
transformers.

Only the *start* of an event triggers a sound. When a value changes in the middle of an
event (the `12 → 22` change of the second step under `:in` above), the later fragment
updates nothing audible — exactly like Tidal.

### Comparisons, rounding and math on patterns

`lt` `gt` `lte` `gte` `eq` `ne` compare every value of a pattern and return `true` /
`false` values — the booleans `struct`, `mask` and `keep-if` read. The argument order
follows Strudel's method chaining: `(gt 3 pat)` is `pat.gt(3)`, "true where the value is
greater than 3". All take the optional mode keyword of `add`.

| Built-in | Result |
|---|---|
| `(lt [mode] n pat)` `(gt …)` `(lte …)` `(gte …)` | `true` where value `<` / `>` / `<=` / `>=` n |
| `(eq [mode] x pat)` `(ne …)` | `true` where value `=` / `not=` x; notes and numbers compare numerically (note keywords by MIDI number), anything else by equality |
| `(and-pat [mode] b pat)` `(or-pat …)` | boolean and / or of two boolean patterns (the special forms `and` / `or` stay single-value only) |
| `(keep-if bools pat)` | the events of `pat` where `bools` is true; rhythm from `pat` |
| `(keep [mode] amt pat)` | keep the value of `pat`; with `:out` the rhythm comes from `amt` |
| `(round pat)` `(floor pat)` `(ceil pat)` `(log2 pat)` `(abs pat)` | per value; `round` rounds half up (`1.5` → 2, `-1.5` → -1) |
| `(mod pat n)` `(pow pat n)` | per value; `(mod 3 pat)` reads the same — the pattern is the value |

`round floor ceil log2 abs mod pow` are **dual**: with plain numbers they return a number as
always (`(floor 2.7)` → `2`, `(mod 7 3)` → `1`, `(pow 2 10)` → `1024`), with a pattern or a
mini-notation string they return a pattern. Rests and non-numeric values pass through.

```lisp
(lt 2 (seq 1 2 3))                           ; true false false
(eq :c3 (seq :c3 :d3))                       ; true false
(gt :out (seq 0 5) (pure 3))                 ; 2 events (rhythm of the amount): true false
(struct (gt 3 (irand 8)) (pure :hh))         ; a hat only in cycles where the random value is > 3
(keep-if (seq true false true false) (seq :a :b :c :d))   ; :a :c
(->> (range 0 7 sine) (segment 8) round)     ; 8 whole numbers per cycle
(round (seq 1.4 1.5 -1.5))                   ; 1 2 -1
(mod (seq 5 7) 3)                            ; 2 1
(pow 2 (seq 1 2 3))                          ; 1 4 9
(and-pat (seq true true false false) (seq true false true false))   ; true false false false
```

Rests stay rests, so `(gt 1 (seq 2 :_))` gives `true :_`.

### `reset` `restart` — retrigger a pattern

`(reset trig pat)` restarts the *current cycle* of `pat` on every true event of `trig`
(false values and rests are ignored). `(restart trig pat)` starts `pat` from its *first*
cycle instead. Both also work in `->>` chains.

```lisp
(reset (seq 1 :_ :_ 1) (seq :c4 :e4 :g4 :b4))        ; :c4 at step 1, and again at step 4
(reset (seq 1 :_) (fast 2 (seq :c4 :e4 :g4 :b4)))     ; every cycle starts over at the first half
(restart (seq 1 :_ :_ 1) (cat (seq :a :b) (seq :c :d))) ; always from the first cycle (:a :b)
```

### `silence` `gap` `pace` — rests and steps

`silence` is the empty pattern (a value, not a function): `(stack silence (pure :bd))` plays
only `:bd`. `(gap n)` is silence that counts as `n` steps.

`(pace n pat)` speeds `pat` up or down so that it has `n` steps per cycle. The step count
comes from how the pattern was built: `seq`, mini-notation sequences (`@` weights summed),
`pure`, `silence`, `gap` and `polymeter` set it; `fast` and `slow` keep it; every other
transform drops it. Pacing a pattern without a count is an error.

```lisp
(pace 4 (seq :a :b :c))             ; 4 steps per cycle: a b c a
(pace 8 (~ "bd sd hh"))             ; each step lasts 1/8 cycle
(pace 4 (rev (seq :a :b)))          ; Error: pace: pattern has no step count — build it with seq or mini-notation
```

### `apply-pat` — apply a function, or a pattern of functions

`(apply-pat f pat)` applies `f` to `pat`. If `f` is a *pattern of functions*, each function
event is applied to `pat` and plays during that event: `(apply-pat (seq rev identity) (seq :a :b))`.
(`apply` stays the Lisp call-with-argument-list.)

### `squeeze` and `note`

`(squeeze lookup index-pattern)` is Strudel's `squeeze` — an alias of
[`inhabit`](#pick--pick-pick-out-pick-restart-pick-reset-inhabit-pick-f).

`(note pat)` is Strudel's `note(…)`: every value becomes a `{:note …}` event, so notes
combine with `synth` and the parameter functions. Note names stay, numbers are MIDI note
numbers, mini-notation strings are parsed:

```lisp
(note "c3 e3 g3")                          ; = (seq :c3 :e3 :g3), as {:note …} events
(->> (note (seq 48 52 55)) (synth :saw))   ; MIDI 48 52 55 → :c3 :e3 :g3
```

---

## Signals — `sine` `saw` `rand` `perlin` `segment` `range`

A **signal** is a *continuous* pattern: it has a value at every moment but no rhythm of
its own. A rhythmic pattern gives it structure by sampling it, and the sampled value is
the signal at the **start** of each event. This is how you get smooth movement (filter
sweeps, panning, swells) and deterministic random variation.

Signals are **values**, not functions. Write `sine`, never `(sine)`.

```lisp
(pan sine2 (fast 8 (seq :hh)))                                  ; smooth L<->R sweep every cycle
(->> (fast 16 (seq :hh)) (amp (range 0.3 0.9 (slow 4 saw))))    ; 4-cycle swell
(->> (segment 8 (range 1 8 rand)) (scale :minor :c4))           ; 8 random degrees per cycle
(pan (range -0.5 0.5 perlin) (fast 4 (seq :hh)))                ; smooth random drift
(segment 4 saw)                                                 ; 0 0.25 0.5 0.75 as events
```

### Signal reference

Values are floats; `t` is the position in the cycle. "At t = 0" is the value a rhythm
starting on the downbeat samples.

| Signal | Range | Shape | At t = 0 |
|---|---|---|---|
| `saw` | 0..1 | rising ramp, `t` | 0 |
| `isaw` | 0..1 | falling ramp | 1 |
| `sine` | 0..1 | sine wave | 0.5 |
| `cosine` | 0..1 | sine shifted a quarter cycle later (Tidal phase) | 0 |
| `tri` | 0..1 | triangle, up then down | 0 |
| `itri` | 0..1 | inverted triangle | 1 |
| `square` | 0 / 1 | 0 for the first half, 1 for the second | 0 |
| `isquare` | 0 / 1 | 1 for the first half, 0 for the second | 1 |
| `rand` | 0..1 | deterministic random | 0 |
| `perlin` | 0..1 | smooth random (interpolates one random value per cycle) | 0 |
| `time` | any | absolute cycle time: 0, 0.25 ... 1, 1.25 ... | 0 |
| `sine2` `cosine2` `saw2` `isaw2` `tri2` `itri2` `square2` `isquare2` `rand2` | -1..1 | bipolar versions | |

Samples of `(segment 4 sig)` in cycle 0: `saw` 0 0.25 0.5 0.75, `sine` 0.5 1 0.5 0, `tri`
0 0.5 1 0.5, `square` 0 0 1 1.

### `segment` - turn a signal into events

`(segment n sig)` samples a signal `n` times per cycle and returns `n` ordinary events.
`n` may be a pattern. A bare signal plays nothing, because it has no events to trigger.

```lisp
(segment 4 saw)                       ; 0 0.25 0.5 0.75
(->> saw (segment 4))                 ; same, curried
(segment "<4 8>" sine)
```

### `range` `rangex` `range2` - scale a 0..1 signal

| Form | Meaning |
|---|---|
| `(range lo hi sig)` | scale 0..1 to `lo`..`hi` linearly |
| `(rangex lo hi sig)` | exponential scaling; `lo` and `hi` must be > 0. Good for frequencies |
| `(range2 lo hi sig)` | like `range` for a bipolar (-1..1) input such as `sine2` |
| `(to-bipolar sig)` / `(from-bipolar sig)` | convert 0..1 to -1..1 and back |

`lo` and `hi` may be numbers, mini-notation strings or patterns. `range` only means
Tidal's `range` when the **last argument is a pattern**; with plain numbers it is still
the collection function `(range 0 8 2)`.

```lisp
(segment 4 (range 200 2000 saw))
(->> sine (rangex 100 1000) (segment 2))
(->> saw (range 2 6))                 ; works in ->> as well
```

### Randomness - `rand` `irand` `perlin`

`rand` is deterministic: it is Tidal's `timeToRand` of the sampling time, so a given
position in the song always yields the same number, on every run. `rand` is exactly `0` at
time 0 (and every 300 cycles). `(irand n)` gives random integers `0 .. n-1`, and `perlin`
is smooth noise that glides between random values. To get a different stream use
`(with-seed n pat)`: every random function inside `pat` reads its random number at time
`t + n` instead of `t` (structure is not shifted; the innermost `with-seed` wins; `n` may
be a pattern). A per-track seed is just `(track :x (with-seed 3 ...))`.

```lisp
(segment 8 (irand 8))                 ; 0 5 2 1 ... (deterministic)
(segment 4 (with-seed 7 rand))        ; another random stream
(with-seed 7 (shuffle 4 (seq :a :b :c :d)))   ; a different, still deterministic, permutation
```

More random sources:

| Name | Meaning |
|---|---|
| `brand` / `(brand-by p)` | Boolean signal: `true` when `rand < 0.5` / `< p` (use with `struct`, `mask`, `sew`, `when-pat`) |
| `berlin` | Sawtooth-like ridge noise in 0..1 (`rand` at the cycle start blended into the next) |
| `(rand-l n)` | Signal whose value is a vector of `n` random floats |
| `(randrun n)` | A random permutation of `0 .. n-1` each cycle, `n` events per cycle |

```lisp
(segment 4 brand)                     ; true false true true
(struct (segment 8 (brand-by 0.25)) (pure :hh))
(randrun 4)                           ; each of 0 1 2 3 once per cycle (shuffled)
```

### `shuffle` / `scramble` — random slice order

```lisp
(shuffle 4 (seq :a :b :c :d))   ; each cycle: the 4 slices in random order, each exactly once
(scramble 4 (seq :a :b :c :d))  ; each of 4 slots plays a random slice (repeats possible)
(shuffle "<2 4>" pat)           ; n may be a pattern
```

### Conditionals — `when-pat` `whenmod` `apply-n`

```lisp
(when-pat "<0 1>" rev (seq :a :b))            ; where the boolean pattern is true, apply rev
(when-pat (fn [c] (> c 3)) rev (seq :a :b))   ; or a function of the cycle number (Tidal when)
(whenmod 8 6 rev (seq 0 2 4 7))               ; rev in cycles 6 and 7 of every 8 (c mod 8 >= 6)
(whenmod "<4 2>" 1 rev (seq :a :b))           ; a and b may be patterns
(apply-n 2 (fast 2) (seq :a :b))              ; (fast 2 (fast 2 ...)) — apply f n times
(always rev pat)  (never rev pat)             ; ≡ (rev pat) / pat
```

`when-pat` is Strudel's `when` (named so to keep `when` free); Tidal's `while` is the same
thing with a pattern condition, so it has no separate name.

### Pick — `pick` `pick-out` `pick-restart` `pick-reset` `inhabit` `pick-f`

Choose a pattern (or function) out of a **lookup** under the control of an **index
pattern**. The lookup is a vector (indexed by number) or a map (looked up by name); the
index pattern is a pattern or a mini-notation string. The lookup comes first and the index
pattern last, so every name also works curried in `->>`.

```lisp
(pick {:a (seq :bd :sd) :b (seq :hh :hh :hh)} "<a b>")   ; choose a pattern by name
(pick ["bd sd" "hh*3"] "<0 1>")                           ; or by index; strings are mini-notation
(pick-mod [(seq :bd :sd) (seq :hh :hh)] "0 1 2")          ; index wraps around (2 -> 0)
(pick-out [:bd :sd :hh] "0 1 2 1")                        ; structure from the index pattern
(pick-f "<0 1>" [(fast 2) rev] (seq :a :b))               ; choose a function
(pick-restart [(slow 2 (seq :a :b :c :d)) :x] "1 0")      ; chosen pattern restarts at each step
(inhabit {:a (seq :bd :sd) :b :hh} "a b")                 ; squeeze one cycle into each step
```

| Function | Join | What it does |
|---|---|---|
| `pick` | inner | The chosen pattern keeps its own structure |
| `pick-out` | outer | Structure comes from the index pattern: each step plays the chosen pattern's value at the step start |
| `pick-restart` | restart | The chosen pattern starts again from its cycle 0 at every step |
| `pick-reset` | reset | The chosen pattern's current cycle starts again at every step |
| `inhabit` | squeeze | One cycle of the chosen pattern is squeezed into each step |
| `pick-f` | inner | `ipat` selects a function that is applied to `pat` |

- **Vector** lookups are indexed by number, rounded (`1.5` -> 2) and **clamped** to the
  vector's range. The `-mod` variants (`pick-mod`, `pick-mod-out`, `pick-mod-restart`,
  `pick-mod-reset`, `inhabit-mod`, `pick-mod-f`) **wrap** the index instead (floored mod, so
  `-1` is the last element).
- **Map** lookups are by name: `"a"` or `:a` match the key `:a`. A name that is not in the map
  is **silent** for that step. The `-mod` variants treat maps like the plain ones.
- Entries: a pattern stays a pattern, a string is mini-notation, any other value becomes
  `(pure value)`. An empty lookup is silence.
- **Plain values with `pick` give one onset per cycle.** `pick` keeps the *chosen* pattern's
  structure, so `(pick [:bd :sd] "0 1")` plays `:bd` once and the `:sd` is only the second half
  of that same event (a fragment, no onset). For one value per index step use `pick-out` or
  `inhabit`.
- Errors: a lookup that is not a vector or map, entries of `pick-f` that are not functions.

### `fix` — transform only matching events

```lisp
(fix (fast 2) {:s :bd} (seq :hh :bd))                 ; only the kick is sped up
(fix (amp 0.3) {:s [:sd :hh]} (seq :bd :hh :sd :hh))  ; any-of: snare or hat
(->> (seq :bd :hh) (fix (fast 2) {:s :bd}))           ; curried
```

`(fix f cond pat)` applies `f` to the events whose controls match the condition map `cond`
and leaves the others untouched (Tidal `fix`; `f` only sees the matching events).

- **All keys must match** (AND); a **vector** value means *any of* (`{:s [:bd :sd]}`).
- **Numbers** compare numerically (`{:amp 1}` matches `1.0`); **keywords and strings** compare
  exactly: `{:s :bd}` does not match `:AkaiLinn_bd`, and `{:s "bd"}` does not match `:bd`.
- A key that is missing from the event means **no match**. `{}` matches every non-rest event.
- Rests (`:_`) never match.
- **Derived `:s`**: events have no `:s` key yet, so `fix` derives one: from `:bank`
  (`(sound :bd 2)`, `"bd:2"`), else from any keyword `:note`. So `:bd`,
  `{:note :bd :amp 0.5}` and `(sound :bd 2)` all match `{:s :bd}`. There is no guessing
  whether a name is a pitch: `{:s :cb}` matches a cowbell `:cb` even though `cb` looks like
  C-flat (and `{:s :c4}` would match a `:c4` note). A real `:s` key will win over the
  derived one.
- **Rationals**: `{:amp 1/2}` matches amp 0.5, but `{:amp [1 2]}` is *any of 1 or 2* and
  `{:amp [1/2 1]}` any of 0.5 or 1.

### `run` `signal` `steady` `time`

```lisp
(run 4)                               ; the discrete pattern 0 1 2 3 in one cycle
(segment 4 (signal (fn [t] (* t 2)))) ; your own signal: f gets the cycle time as a number
(segment 4 (steady 3))                ; constant 3
(segment 4 time)                      ; 0 0.25 0.5 0.75, then 1 1.25 ... in cycle 1
```

### `saw` and `square` are signals now

Before TL2, `(saw :c4)` and `(square :c4)` were synth-voice shortcuts. They are signals
now. Use `(synth :saw pat)` and `(synth :square :pw 0.25 pat)` for the voices. Calling a
signal gives a helpful error. Inside `defsynth`, `saw`, `square` and `tri` remain UGens.

---

## Time & structure — `struct` `ply` `chunk` `iter` `swing` `polymeter`

Tidal's rhythmic vocabulary for reshaping time. Every function with a trailing `pat`
also has a **curried form** (all arguments except `pat`) for `->>`, and numeric arguments
accept patterns or mini-notation strings (see [Patterned arguments](#patterned-arguments)).

| Function | Meaning | Patterned args |
|---|---|---|
| `(struct bools pat)` | Rhythm from `bools`: every true step plays the value(s) of `pat` | `bools` |
| `(mask bools pat)` | Keep the structure of `pat`, only where `bools` is true | `bools` |
| `(invert pat)` | Boolean `not` of each value (rests stay rests) | — |
| `(euclidean k n x [r])` | Björklund rhythm; a pattern `x` gets the rhythm (struct form) | `k n r` |
| `(euclid-legato k n pat)` | Euclidean hits that last until the next hit | `k n` |
| `(euclid-legato-rot k n r pat)` | The same, rotated left by `r` | `k n r` |
| `(ply n pat)` | Repeat each event `n` times inside its own slot | `n` |
| `(ply-with n f pat)` | `ceil(n)` repeats; repeat `i` has `f` applied `i` times | `n` |
| `(inside n f pat)` | Apply `f` as if each 1/n of a cycle were a cycle | `n` |
| `(outside n f pat)` | Apply `f` across `n` cycles at once | `n` |
| `(within s e f pat)` | Apply `f` to events that start in `[s, e)` of the cycle | `s e` |
| `(swing-by x n pat)` | Delay the second half of each 1/n slice by `x` of the slice | `x n` |
| `(swing n pat)` | `(swing-by 1/3 n pat)` | `n` |
| `(brak pat)` | Breakbeat feel on odd cycles (squeezed, shifted by 1/4) | — |
| `(iter n pat)` | Start `1/n` earlier each cycle | `n` |
| `(iter-back n pat)` | Start `1/n` later each cycle | `n` |
| `(palindrome pat)` | `pat`, then `(rev pat)`, alternating | — |
| `(rot n pat)` | Rotate the values `n` places left, keeping the rhythm | `n` |
| `(chunk n f pat)` | Apply `f` to chunk `c mod n` of cycle `c` | `n` |
| `(chunk-back n f pat)` | As `chunk`, chunk index `0, n-1, n-2 …` | `n` |
| `(fast-chunk n f pat)` | As `chunk`, without cycle-holding | `n` |
| `(polymeter [steps] layer…)` | Layers of different step counts on one grid | `steps` |
| `(timecat [w x]…)` | Weighted concatenation inside one cycle | — |
| `(first-of n f pat)` | Apply `f` on cycles 0, n, 2n … (same as `every`) | `n` |
| `(last-of n f pat)` | Apply `f` on cycles n-1, 2n-1 … | `n` |
| `(compress s e pat)` | Squeeze each cycle into the window `[s, e)` (`0 ≤ s < e ≤ 1`), silence elsewhere | `s e` |
| `(zoom s e pat)` | Play only the window `[s, e)` of each cycle, stretched to fill the cycle (Tidal `zoomArc`) | `s e` |
| `(focus s e pat)` | Squeeze the cycle into `[s, e)` and keep playing — neighbouring cycles fill the rest | `s e` |
| `(fast-gap n pat)` | `n` times faster, then silence until the next cycle | `n` |
| `(linger n pat)` | Repeat the first `n` of every cycle (last `|n|` for negative `n`); restarts every cycle | `n` |
| `(bite n ipat pat)` | Cut each cycle into `n` slices; each event of `ipat` (an index) plays its slice | `n` |
| `(ribbon offset cycles pat)` | Loop `cycles` cycles of `pat` starting at cycle `offset` | `offset cycles` |
| `(hurry r pat)` | `(fast r pat)` and multiply every event's `:rate` by `r` (missing rate = 1) | `r` |
| `(revv pat)` | Reverse time across cycles (cycle `c` plays source cycle `-c-1` reversed) | — |
| `(repeat-cycles n pat)` | Play each source cycle `n` times before moving on | `n` |
| `(trunc t pat)` | Only the first `t` of each cycle plays; events crossing the cut are cut short | `t` |
| `(press pat)` | Every event starts half way through its own length (`(press-by 1/2 pat)`) | — |
| `(press-by r pat)` | Every event starts `r` of the way through its own length | `r` |
| `(chunk-into n f pat)` | Like `chunk`, but `f` sees the chunk as a looping full cycle; chunk `c mod n` | `n` |
| `(chunk-back-into n f pat)` | As `chunk-into`, chunk index `n-1, n-2 … 0` | `n` |
| `(euclidish k n g pat)` | Euclidean rhythm morphed towards even spacing by `g` (0 = `euclidean`, 1 = even) | `k n g` |
| `(ply-for-each n f pat)` | `ceil(n)` sub-steps per event; sub-step `i ≥ 1` is `(f (pure v) i)` | `n` |
| `(filter-events pred pat)` | Keep events whose **value** satisfies `pred` | — |
| `(filter-when pred pat)` | Keep events whose start time satisfies `pred` | — |
| `(bypass on pat)` | `on` true (`1`) silences `pat`, false plays it | `on` |
| `(beat t div pat)` | Place every value of `pat` on step `t mod div` of `div` (`"0,7,10"` stacks steps) | `t div` |
| `(sew bools a b)` | `a` where `bools` is true, `b` where it is false (structure from `a`/`b`) | `bools` |
| `(stitch bools a b)` | Structure from `bools`; true steps take `a`, false steps take `b` | `bools` |
| `(binary n)` | Bits of `n`, most significant first, as `true`/`false` steps: `5` → `1 0 1` | `n` |
| `(binary-n n [bits])` | The low `bits` bits of `n` (default 16), most significant first | `n bits` |

```lisp
(struct "t ~ t t" (pure :bd))                  ; bd at 0, 1/2, 3/4
(mask "1 0 1 1" (fast 8 (pure :hh)))           ; gate a hi-hat stream
(ply 2 (seq :bd :sd))                          ; bd bd sd sd
(ply-with 3 (add 12) (seq 0 7))                ; 0 12 24 | 7 19 31
(inside 2 rev (seq 0 1 2 3 4 5 6 7))           ; 3 2 1 0 7 6 5 4
(within 0 1/2 (fast 2) (seq :a :b :c :d))      ; speed up the first half only
(swing 4 (fast 8 (pure :hh)))                  ; every 2nd hat of each quarter delayed by 1/12
(chunk 4 (add 10) (seq 0 1 2 3))               ; a different quarter is transformed each cycle
(iter 4 (seq :a :b :c :d))                     ; a b c d | b c d a | c d a b | d a b c
(rot 1 (seq :a :b :c :d))                      ; b c d a — same rhythm, shifted values
(brak (seq :bd :sd))                           ; odd cycles: squeezed and delayed
(polymeter [:bd :sd :hh] [:c3 :e3])            ; 3 against 2
(polymeter 4 [:a :b :c])                       ; a b c a | b c a b …
(timecat [3 :e3] [1 :g3])                      ; e3 for 3/4 of the cycle, g3 for 1/4
(->> (seq :bd :sd) (ply 2) (iter 4) (swing 4)) ; curried forms in ->>
```

**Boolean values.** A step is *false* when it is `false`, `nil`, `0`, `~`/`_` (a rest),
`f` or `:false`; everything else is true. So `"t ~ t t"`, `"1 0 1 1"`, `"x ~ x x"` and
`(seq true false true true)` all describe the same rhythm.

**Cycle-holding.** `iter`, `iter-back`, `palindrome`, `chunk` and `chunk-back` follow
Tidal's `cat`: a cycle-varying input such as `(cat a b)` is *held* — the source advances
one cycle every `n` cycles, not every cycle. `(iter 2 (cat (seq :a :b) (seq :c :d)))`
plays `a b | b c | c d | d a`. Use `fast-chunk` for the non-holding variant. The public
`cat` is unchanged.

### Windows, switches & binary rhythms

`zoom`, `focus` and `compress` all take a window `[s, e)` of the cycle, but do different
things with the same input `(seq :a :b :c :d)`:

```lisp
(zoom 1/4 3/4 (seq :a :b :c :d))      ; b c — the middle half, stretched to fill the cycle
(focus 1/4 3/4 (seq :a :b :c :d))     ; c d a b c d a b — the cycle squeezed into [1/4, 3/4), no gaps
(compress 1/4 3/4 (seq :a :b :c :d))  ; silence, a b c d in the middle half, silence
(fast-gap 2 (seq :bd :sd))            ; bd sd in the first half, then silence
(linger 1/4 (seq 0 1 2 3 4 5 6 7))    ; 0 1 0 1 0 1 0 1 — the first quarter repeated
(trunc 3/4 (seq :a :b :c :d))         ; a b c then silence
(bite 4 (seq 0 2) (seq :a :b :c :d :e :f :g :h))  ; a b e f — slices 0 and 2
(ribbon 1 2 (cat (pure :a) (pure :b) (pure :c) (pure :d)))  ; b c b c — loop cycles 1–2
(repeat-cycles 2 (cat (pure :a) (pure :b)))       ; a a b b
(press (seq :a :b))                   ; a and b each start half way into their step
(chunk-into 2 rev (seq 0 1 2 3))      ; 1 0 2 3 | 0 1 3 2
(euclidish 3 8 1/2 (pure :x))         ; 3 hits halfway between euclidean and perfectly even
(ply-for-each 3 (fn [p i] (add (* i 12) p)) (seq 0 7))  ; 0 12 24 | 7 19 31
```

**`hurry` multiplies `rate`.** `(hurry 2 (seq :bd :sd))` is `(fast 2 …)` and sets
`:rate 2` on every event, so samples also play an octave up; an existing rate is
multiplied (`(hurry 2 (rate 1.5 pat))` → rate 3). `speed` is an alias of `rate`
(see [Sample slicing](#sample-slicing)).

**Switching between patterns.** `sew` and `stitch` choose between two patterns with a
boolean pattern; rests in the boolean pattern select neither side:

```lisp
(sew "t f" (seq :a :a :a :a) (seq :b :b :b :b))  ; a a b b — structure from a and b
(stitch "t f t t" (pure :bd) (pure :sn))         ; bd sn bd bd — structure from the booleans
(bypass "<0 1>" (seq :a :b))                     ; plays on even cycles, silent on odd ones
```

**Filtering.** `filter-events` (named so because `filter` works on sequences) receives the
event **value**; `filter-when` receives the event's start time — a plain integer when it
is whole (`0`, `1`), otherwise an exact rational such as `1/4`, so `(= t 0)` and
`(< t 1/2)` both work:

```lisp
(filter-events (fn [v] (> v 2)) (seq 1 2 3 4))        ; 3 4
(filter-when (fn [t] (< t 1/2)) (seq :a :b :c :d))    ; a b, then nothing
```

**Binary rhythms.** `binary` turns a number into `true`/`false` steps (Strudel semantics:
most significant bit first, argument order `n` then `bits`, default 16 bits for `binary-n`):

```lisp
(struct (binary 5) (pure :x))          ; 5 = 101 → x ~ x
(binary-n 5 4)                         ; false true false true
(beat "0,7,10" 16 (pure :bd))          ; hits on steps 0, 7 and 10 of 16
(->> (seq :bd :sd) (fast-gap 2) (linger 1/2) (hurry 2) (zoom 0 1/2))  ; curried forms
```

`sew`, `stitch`, `binary` and `binary-n` have no curried form. Numeric arguments of all
the functions above accept patterns or mini-notation strings, e.g. `(zoom 0 "<1 1/2>" pat)`.

### Count limits

Step and layer counts have an upper limit, so a typo cannot hang the tab. A literal
argument over the limit is an eval error; a patterned one is reported when the cycle
that uses it plays (the track is skipped in that cycle).

| Limit | Applies to | Example error |
|---|---|---|
| **1024** steps / repeats | `run`, `euclidean` / `euclid-legato` / `euclid-legato-rot` steps, `ply`, `ply-with`, `ply-for-each`, `segment`, `chunk` / `chunk-back` / `fast-chunk` / `chunk-into` / `chunk-back-into`, mini-notation `!n` | `run: n = 1025 exceeds the limit of 1024` |
| **64** layers / iterations | `apply-n`, `echo` / `stut` times, `echo-with` / `stutter` n | `echo: times = 100 exceeds the limit of 64` |

```lisp
(run 1024)                     ; fine — 1024 steps in one cycle
(euclidean 3 100000000 :bd)    ; Error: euclidean: n = 100000000 exceeds the limit of 1024
(apply-n 65 rev (seq 1 2))     ; Error: apply-n: n = 65 exceeds the limit of 64
```

`every` and `first-of` need `n` of at least 1: `(every 0 rev pat)` is the error
`every: n must be at least 1, got 0`. A rational `n` is truncated (`(every 5/2 …)` = every 2).

---

## Combining patterns

Patterns can be composed freely:

```lisp
; Layered groove
(stack
  (seq :bd :_ :bd :_)
  (seq :_ :sd :_ :sd)
  (fast 2 (seq :hh :_)))

; Polyrhythm — 3 against 4
(stack
  (seq :bd :bd :bd)
  (seq :hh :hh :hh :hh))

; Conditional variation
(every 4 (fast 2)
  (stack (seq :bd :sd) (seq :hh :hh :hh :hh)))

; Reverse every other bar
(every 2 rev (seq :bd :hh :sd :oh))
```

---

## Mini-notation

`~` parses a compact Tidal/Strudel-style string into a Pattern. It is opt-in sugar — the
Lisp is the host language and `~` is just another function returning a Pattern.

```lisp
(~ "bd sd hh")       ; ≡ (seq :bd :sd :hh)
(~ "bd [sd hh]")     ; subdivision — sd and hh share one step
(~ "hh*4 sd")        ; repetition — four hats then a snare
(~ "<bd sd cp>")     ; alternation — cycles through bd → sd → cp
(~ "bd? sd")         ; 50% probability — deterministic: the same events every time
(~ "bd:2 sd:0")      ; sample index — ≡ (sound :bd 2), (sound :sd 0)
(~ "bd@3 sd")        ; elongation — bd takes ¾ of the cycle
(~ "c4 e4 g4")       ; note names → keywords (:c4 :e4 :g4)
(~ "440 330 220")    ; numbers pass through as Hz values
(~ "0 1/8 1/4")      ; rationals stay exact — [1 8], [1 4]
(~ "bd!3 sd")        ; replicate — ≡ (seq :bd :bd :bd :sd); "bd ! sd" repeats the previous step once
(~ "bd sd . hh hh hh") ; "." groups — [bd sd] and [hh hh hh] share the cycle half and half
(~ "[bd, hh hh]")    ; "," layers — bd under two hats (top level "a b, c d e" works too)
(~ "{a b c}%4")      ; polymeter — 4 steps per cycle through a b c: a b c a | b c a b
(~ "{a b c, d e}")   ; layers with different lengths on the first layer's grid
(~ "bd(3,8)")        ; euclid — 3 hits in 8 steps; bd(3,8,2) rotates; bd(<3 5>,8) is patterned
(~ "bd hh/2")        ; slow — :hh lasts two cycles, so it plays every other cycle
(~ "[bd sd]/2")      ; a whole group slowed: bd in cycle 0, sd in cycle 1
(~ "<a b>/2")        ; alternation advancing every two cycles
(~ "hh*8?0.3")       ; ?amount — drop 30% of the hats (the number must touch the ?)
(~ "[bd | sd sd | hh*3]") ; "|" — one random alternative per cycle
```

**Randomness is deterministic.** `x?` is `(degrade-by-with (early (* seed 3/10000) rand) 0.5 x)`
and `a | b` picks with `(early (* seed 3/10000) rand)` sampled once per cycle, where `seed`
is a counter that starts at 0 for each string and is incremented, in parse-completion
order, for every `?`, every `|` group and every `.`-feet group (Strudel's krill `seed++`).
So `"a? b? c? d?"` degrades the four steps independently, and evaluating the same string
always gives the same events. `"a? 0.3"` (with a space) is two steps. `|` is allowed at top
level and inside `[ ]`, but not inside `< >` or `{ }`, and not mixed with `,` in the same group.

`_` is a **rest** (like `~`); use `@` to elongate a step (`bd@3`). This is a deliberate
difference from Strudel, where `_` extends the previous step.

Sub-sequences are exact since TL3: `"<a b> c"` now alternates between `a c` and `b c`
(before, it always played `a`), and step times are exact rationals instead of rounded
floats.

Mini-notation strings are also accepted directly wherever an argument is patternable:
`(fast "<1 2>" pat)` ≡ `(fast (~ "<1 2>") pat)` (see [Patterned arguments](#patterned-arguments)).

### Numbers, fractions and errors

`*` and `@` take fractions and rationals; `!n` and `:n` take whole numbers:

```lisp
(~ "hh*0.5")         ; one hat every two cycles (whole length 2)
(~ "bd*1.5")         ; onsets at 0 and 2/3 of the cycle
(~ "bd*3/2")         ; same, exact rational
(~ "bd@1.5 sd")      ; bd takes 0.6 of the cycle, sd 0.4
```

`/` slows an element like `*` speeds it up, and takes decimals too: `"bd/1.5"`. The one
ambiguity: `"3/2"` is the exact rational 3/2 (the number 1.5), not "3 slowed by 2" — write
`"[3]/2"` for that. A `/` that is not followed by a number stays part of its word, so slash
chord names such as `"C/E"` keep working. Strings passed to `seq` are plain values, not
mini-notation: use `(~ "bd hh/2")`, or a string in a patternable argument.

A token is a number only if the **whole token** is one: `1`, `-2`, `0.5`, `.5` or `3/8`.
Anything else is a sound name — `"808bd"` is `:808bd` and `"1e3"` is `:1e3`. A
non-number after `*`, `@` or `%` is an error.

Errors give their position, counted from 0 inside the string, and only the offending
token is underlined in the editor:

```lisp
(~ "bd ] sd")        ; Error: Unexpected "]" in mini-notation at position 3
(~ "bd [sd")         ; Error: Expected ] in mini-notation at position 6
(~ ":bd")            ; Error: Unexpected ":" in mini-notation at position 0
(~ "bd*x")           ; Error: Expected a number after * in mini-notation at position 3
```

### Mini-notation inside Lisp

Mini-notation composes freely with all Lisp combinators:

```lisp
(fast 2 (~ "bd sd"))
(stack (~ "bd _ bd _") (~ "_ sd _ sd"))
(->> (~ "c4 e4 g4") (amp 0.6) (attack 0.02))
(every 4 rev (~ "bd sd hh cp"))
```

### `alt` — cycle-based alternation

`alt` is the Lisp-level equivalent of `<...>` in mini-notation. On each cycle it picks
the next pattern from the list:

```lisp
(alt (seq :bd :bd) (seq :sd :sd))   ; even cycles: bd bd, odd cycles: sd sd
(alt kick fill fill fill)            ; kick on cycle 0, fill on 1–3, loop
```

### `load-gist` — import a GitHub Gist

Fetch a GitHub Gist into the editor and evaluate it:

```lisp
(load-gist "https://gist.github.com/user/abc123def")
(load-gist "https://gist.githubusercontent.com/user/id/raw/file.clj")
```

### `export` — render to WAV

Render the current tracks to a downloadable WAV file. Exports render **offline, faster than real
time**, through the same sound engine as playback: WASM voices (FM, plucked strings, saw, drums…),
per-track `(fx …)` chains and the global / `(master …)` chain all sound exactly as you hear them.

```lisp
(export 4)                ; 4 cycles → WAV download
(export 1)                ; 1 cycle loop
(export :kick)            ; 4 cycles of the :kick track only
(export :kick 8)          ; 8 cycles of the :kick track
(export :stems)           ; one WAV per track, in repulse-stems.zip — see "Stems"
(export :song)            ; the whole song, offline — see "Writing a song"
(export :song :realtime)  ; the whole song, recorded in real time
(export :song :from :b :to :c)  ; only sections :b … :c — see "Loop-region export"
```

| Form | What it does |
|---|---|
| `(export)` / `(export n)` | Render `n` cycles (default 4) of all tracks offline → `repulse-all-<n>cycles.wav` |
| `(export :track)` / `(export :track n)` | Render `n` cycles (default 4) of one track offline → `repulse-<track>-<n>cycles.wav` |
| `(export :stems)` | Render every track of the song to its own WAV (the whole song plus a 2 s tail); without a song, 4 cycles of every track → `repulse-stems.zip` |
| `(export :stems n)` / `(export :stems :tail secs)` | `n` cycles of every track (with or without a song) / the song with a tail of `secs` (0–30, song only) |
| `(export :song)` / `(export :song :tail secs)` | Render one pass of the song from bar 0 offline, plus a release tail (default 2 s, 0–30) → `repulse-song-<bars>bars.wav` |
| `(export :song :realtime)` / `(export :song :tail secs :realtime)` | Play the song once and record the master output in real time (takes as long as the song; `(stop)` cancels). Same WAV as the offline render |
| `(export :song :from a :to b)` | Only a range of the song: `a` / `b` are section names or bar numbers, each optional; combines with `:tail` and `:realtime` → `repulse-song-<a>-<b>.wav` or `repulse-song-bars<a>-<b>.wav` |

- **When it runs.** The export starts after the whole buffer has evaluated, so `(fx …)` and
  `(master …)` forms below `(export 4)` are included. The output shows
  `rendering all tracks — 4 cycles offline…`, then
  `exported all tracks — 4 cycles (offline) · −14.7 LUFS · TP −1.0 dBTP` — the integrated
  loudness and true peak of the file.
- **Mixdowns are mastered** like playback: make-up gain and the −1 dBTP limiter
  ([Loudness & monitoring](#loudness--monitoring)). `(master :limiter false)` gives the raw mix;
  stems are never mastered; `(volume …)` never matters.
- **Sample rate** = the sample rate of your audio device (e.g. 44.1 or 48 kHz); `n` cycles are
  exactly `round(n × seconds-per-cycle × rate)` frames.
- **Tweens start at bar 0 of the export**, in both paths: `(amp (tween :linear 0 1 4))` ramps
  over the first 4 bars of the file, no matter how long the pattern was playing before.
- **Mute is ignored** — exports always contain every exported track.
- **Fallback.** If the offline engine can't start (no AudioWorklet in the offline context, the
  WASM file can't be loaded, an active `(bus …)`, or an active third-party effect plugin without
  `getParams`), the output says `offline render unavailable (<reason>) — capturing in real time
  instead…` and the export is recorded in real time instead. It never falls back to sine tones.
- **WASM synths on a track with its own `(fx …)`** play through the JS fallback voice — in
  playback *and* in the export, so the two match. Example: in
  `(->> (seq :c4) (synth :epiano) (fx :reverb 0.4))` the e-piano is a plain tone through the
  reverb. To keep the FM e-piano and still add reverb, put the effect on the master:
  `(master (fx :reverb 0.4))`. Built-in drums and `(synth :saw)` / `:square` also use their JS
  voices on an FX track (samples are unaffected). On such a track the SYN6 features that
  only exist in WASM are missing: hard `sync`, `pw-rate` / `pw-depth` movement, the hi-hat
  choke and the drum models (the kit uses simplified voices); unison, `spread`, `sub-osc`,
  `glide` and the cutoff LFO work. Routing WASM voices through per-track FX is planned for a
  later phase.
- One export at a time: `Error: an export is already running — (stop) cancels it`.
  `:realtime` only applies to the song: `(export 4 :realtime)` →
  `Error: :realtime only applies to (export :song)`. `(export 0)` →
  `Error: export needs at least 1 cycle`. The argument order is `(export :track n)`:
  `(export 8 :drums)` and `(export :drums 8 2)` →
  `Error: usage — (export [cycles]), (export :track [cycles]), (export :stems …) or (export :song …)`.
- `:song`, `:stems` and `:realtime` are reserved: tracks with these names can't be exported by name.

#### Loop-region export

`:from` and `:to` render only part of a song — the chorus to drop into a DAW, the bridge to
check — instead of the whole song.

```lisp
(bpm 120)
(track :kick (seq :bd :bd :bd :bd))
(track :snare (seq :_ :sd :_ :sd))
(song (section :a 4 [:kick]) (section :b 8 [:kick :snare]) (section :c 4 [:snare]))
(export :song :from :b :to :b)        ; section :b only → repulse-song-b-b.wav, 16.0 s + 2 s tail
(export :song :from :b :to :c)        ; :b and :c → repulse-song-b-c.wav
(export :song :from 4 :to 12 :realtime)  ; bars 4–11 in real time → repulse-song-bars4-12.wav
```

- `:from :b` starts at the first bar of section `:b`; `:to :c` ends at the **end** of section
  `:c`, so `:c` is included. A bar number for `:to` is **exclusive**: `:from 8 :to 16` = bars 8–15.
- Both are optional: `:from` defaults to bar 0, `:to` to the end of the song.
- The status shows the range: `rendering song — bars 4–11 of 16, 18.0 s offline…`.
- **Song state.** The range is rendered as if the song had played from bar 0: automation lanes
  and fills are functions of song time, so a ramp halfway through `:b` starts halfway. Tweens start
  at the first bar of the file (as in every export). **Effect tails from before `:from` are not
  included** — a reverb or delay tail of the bar before the range does not ring into the file.
- Errors: an unknown section uses `play-from`'s message and typo hint —
  `Error: Unknown section :bb — did you mean :b?`; `(export :song :from :c :to :a)` →
  `Error: :to must come after :from`; a bar outside the song →
  `Error: export: bar 40 is outside the song (0–15)` (for `:to`, `0–16`); a value that is neither →
  `Error: :from must be a section name or a bar number, e.g. :from :chorus or :from 8`.
- `(export :stems)` and MIDI export take no range.

#### Stems

`(export :stems)` renders **each track separately** and downloads them together as
`repulse-stems.zip` — one `repulse-<track>.wav` per track, in the order the tracks appear in the
buffer (sorted by name for `(export :stems n)`). Drop the files into a DAW at bar 1 and they line
up.

```lisp
(bpm 120)
(track :kick (seq :bd :sd :hh :oh))
(track :bass (amp 0.5 (seq :c2 :_ :g2 :_)))
(song (section :intro 2 [:kick]) (section :verse 4 :all) (section :outro 2 [:bass]))
(export :stems)           ; repulse-kick.wav + repulse-bass.wav, both 18.0 s
```

- **Identical length.** Every stem has exactly the same number of frames: the whole song plus the
  tail (default 2 s), or `n` cycles for `(export :stems n)`. A stem is silent where its track is
  not in a section.
- **Which tracks.** With a song, every track that is listed in at least one section (a track defined
  above the song but used in no section would be silence and is left out). Without a song, every
  active track. Mute is ignored. Characters outside `A–Z a–z 0–9 . _ -` in a track name become
  `_`, and names that collide get `-2`, `-3`, … appended.
- **Per-track FX are in, master FX are out** (and so is the
  [output stage](#loudness--monitoring): no make-up gain, no limiter). A stem is "the track before the master": its own
  `(fx …)` chain is rendered into it, but the global / `(master …)` chain and the master gain are
  *not* — so the stems sum to the dry mix, not to `(export :song)`, which always runs through the
  global chain (the always-on compressor, the default reverb entry, your `(master (fx …))`). Add
  the master effects in your DAW. Event-driven plugins still see every track: a pad with
  `(fx :sidechain :trigger :bd …)` is ducked in its stem by the kick, even though the kick is not
  in that file.
- **Offline only.** Recording N tracks in real time would take N × the song length, so there is no
  real-time fallback: `Error: stems need the offline renderer — <reason>`.
- **Progress.** Stems render one after another: `rendering stem 2/3 — :bass…`, then
  `exported 3 stems — 24 bars, 50.0 s (offline)` (`exported 3 stems — 4 cycles (offline)` for a
  cycle count).
- **The zip** is uncompressed (STORE, WAV does not compress usefully), written by REPuLse itself
  with a fixed timestamp, so the same song gives byte-identical archives. A zip over 4 GB is
  refused up front: `Error: stems too large for one zip (over 4 GB) — export fewer bars or tracks`.
- Errors: `(export :stems :realtime)` → `Error: :realtime only applies to (export :song)`;
  `(export :stems :foo)` → `Error: (export :stems) takes a cycle count or :tail secs`;
  `(export :stems :tail 1)` without a song → `Error: no song — evaluate a buffer that ends with (song …) first`.

---

## Music theory

REPuLse has a built-in music theory layer that lets you write melodies, scales, and chords
without hand-computing frequencies. Note keywords, `scale`, `chord`, and `transpose` all
work with every existing pattern function — they are pure pattern combinators like `fast`
or `fmap`.

### Note keywords

Write pitches directly as keywords. The format is **note letter** (`a`–`g`) + optional
**accidental** (`s` = sharp, `b` = flat) + **octave number**:

```lisp
(seq :c4 :d4 :e4 :f4)          ; C D E F, one octave 4
(seq :eb3 :g3 :bb3)             ; E-flat G B-flat minor triad
(seq :fs4 :gs4 :bb4 :cs5)       ; chromatic run
```

Note keywords play as sine tones by default. Use `synth` (see [Per-event parameters](#per-event-parameters))
to apply a different voice — sawtooth, square, FM, or noise — to the whole pattern. Middle C is `:c4`,
concert A is `:a4` (440 Hz). Drum keywords like `:bd` and `:sd` are unaffected.

> **Changed in TL5:** `scale` degrees start at 0 and `scale`/`chord`/`transpose` return note
> names (not Hz). Old code: subtract 1 from every degree. Note names are MIDI-note values, so
> `(add 12 (scale …))` is exactly one octave. Plain numbers are still frequencies in Hz.

### `scale` — melodic patterns from scale degrees

Map **0-based** degrees (0 = the root) to note names in a named scale:

```lisp
(scale :major :c4 (seq 0 1 2 3 4 5 6))    ; C major scale
(scale :minor :a3 (seq 0 2 4))             ; A minor triad
(scale :pentatonic :g3 (fast 2 (seq 0 1 2 3 4)))

(scale :minor :c4 (seq 0 2 4 7))           ; :c4 :ds4 :g4 :c5
(scale :minor :c4 (seq -1))                ; :as3 — negative degrees go below the root
(scale :major :c4 (seq 0 7 14))            ; C4, C5, C6 — degrees wrap into octaves
(add 12 (scale :minor :c3 (seq 0)))        ; :c4 — exactly one octave up
```

Non-integer degrees are rounded down; rests and drum keywords pass through. The scale name and
the root may be patterns, and `name` may be a **vector of semitone offsets** for a custom scale:

```lisp
(scale "<major minor>" :c4 (seq 0 2 4))             ; scale changes every cycle
(scale [0 2 4 5 7 9 11] :c4 (seq 0 1 2))            ; custom scale from semitones
(->> (seq 0 2 4) (scale :dorian :d3))               ; curried: (scale name root)
```

Available scales: `:major` (`:ionian`), `:minor` (`:aeolian`), `:dorian`, `:phrygian`,
`:lydian`, `:mixolydian`, `:locrian`, `:pentatonic` (`:major-pentatonic`), `:minor-pentatonic`,
`:blues`, `:harmonic-minor`, `:melodic-minor`, `:whole-tone`, `:chromatic`, `:hirajoshi`,
`:phrygian-dominant`, `:lydian-dominant`, `:altered`, `:diminished`, `:bebop-dominant`.

An unknown scale name or root is an error with a suggestion where one is close
(patterned names are checked when the cycle plays):

```lisp
(scale :majr :c4 (seq 0))    ; Error: scale: unknown scale :majr — did you mean :major?
(scale :major :zz (seq 0))   ; Error: scale: unknown root :zz — expected a note like :c4, :eb3 or :fs
(scale [] :c4 (seq 0))       ; Error: scale: the interval vector is empty
```

### `chord` — stacked chord voicings

Returns a `stack` of the chord tones as note names — all voices sound simultaneously for
one full cycle. Two forms: a chord keyword plus a root, or a **chord symbol string** (root in
octave 4):

```lisp
(chord :major :c4)              ; C E G
(chord :minor7 :a3)             ; A C E G
(chord "Cm7")                   ; :c4 :ds4 :g4 :as4
(chord "<C F G7>")              ; one chord per cycle
(chord (seq "Dm7" "G7"))        ; two chords per cycle

;; Layer a chord under a melody
(stack
  (slow 4 (chord :minor :a3))
  (scale :minor :a3 (fast 2 (seq 0 2 4 5 4 2))))
```

Keyword chords: `:major`, `:minor`, `:major7`, `:minor7`, `:dom7`, `:m7b5` (half-diminished),
`:dim`, `:dim7`, `:aug`, `:aug7`, `:maj7s11`, `:sus2`, `:sus4`. Any other keyword is an
error — `(chord :majr :c4)` gives `chord: unknown chord :majr — did you mean :major?`
(it used to play C major silently).

**Chord symbols** are a root `A`–`G` with an optional `#` or `b`, a quality, and an optional
slash bass (`"C/E"` puts the E below the chord). 34 qualities are understood:

| Quality | Symbols |
|---|---|
| major | `C` `CM` `Cmaj` |
| minor | `Cm` `Cmin` `C-` |
| diminished / augmented | `Cdim` `Co` / `Caug` `C+` |
| suspended | `Csus2` / `Csus4` `Csus` |
| power chord | `C5` |
| sixths | `C6` `Cm6` `C-6` `C69` |
| added tones | `Cadd9` `Cadd2` `Cmadd9` |
| sevenths | `C7` `C^7` `Cmaj7` `CM7` `CΔ` `CΔ7` `Cm7` `C-7` `Cmin7` `Cm^7` `CmM7` `Cmmaj7` `C-^7` |
| half-dim / dim7 | `Cm7b5` `Ch7` `Ch` `Cø` `Cø7` `C-7b5` / `Co7` `Cdim7` |
| suspended 7 | `C7sus4` `C7sus` |
| altered 7 | `C+7` `C7#5` `Caug7` `C7b5` `C7b9` `C7#9` `C7b13` `C7#11` `C^7#11` `Cmaj7#11` |
| ninths | `C9` `C^9` `Cmaj9` `CM9` `Cm9` `C-9` `C9sus4` `C9sus` |
| elevenths / thirteenths | `C11` `Cm11` `C-11` `C13` `Cm13` `C-13` |

An unknown symbol in a string literal is an eval error with a suggestion:
`unknown chord symbol "Cmj7" — did you mean "Cmaj7"?`.

### `transpose` — semitone shifting

Shifts values in a pattern up or down by `n` semitones. **Note names stay note names**; plain
numbers are frequencies and scale by 2^(n/12); maps shift their `:note`; drum keywords and
rests pass through. `n` may be a pattern, or an **interval string** (number, then quality
`P M m A d`):

```lisp
(transpose 12 (seq :c4 :e4 :g4))          ; up one octave → C5 E5 G5
(transpose -7 (scale :major :c5 (seq 0 1 2 3)))
(transpose 5 (chord :major :c4))           ; same voicing, up a fourth
(transpose "3M" (seq :c4))                 ; :e4 (major third up)
(transpose "-2M" (seq :c4))                ; :as3
(transpose "<0 7>" (seq :c4 :e4))          ; patterned amount
(transpose 12 (seq 440))                   ; 880 — numbers are Hz

;; drum keywords are untouched
(transpose 12 (seq :bd :sd))               ; still :bd :sd
```

An impossible interval such as `"3P"` or `"5M"` is an eval error.

### Putting it together

```lisp
(bpm 120)
(stack
  ;; chord progression: Am - F - C - G (one chord per 4 cycles)
  (slow 4 (arrange [[(chord :minor :a3) 4]
                    [(chord :major :f3) 4]
                    [(chord :major :c4) 4]
                    [(chord :major :g3) 4]]))
  ;; melody over the top
  (scale :minor :a3 (seq 0 2 4 5 4 2 0 2))
  ;; drums
  (seq :bd :_ :bd :_)
  (seq :_ :sd :_ :sd))
```

---

## Harmony

Chord-symbol based tools. They take chord symbols (see [`chord`](#chord--stacked-chord-voicings))
as strings or patterns and produce note names.

### `voicing` — smooth voice leading

Voices each chord symbol as a 3–4 note chord and picks the voicing closest to an anchor note,
so consecutive chords move smoothly instead of jumping:

```lisp
(voicing (seq "Dm7" "G7" "C^7"))        ; D4 F4 A4 C5 | D4 F4 G4 B4 | E4 G4 B4 C5
(voicing "<C^7 A7b13 Dm7 G7>")           ; one voiced chord per cycle
(voicing {:mode :above :anchor :c4} "C") ; options map first
(->> "<Dm7 G7>" (voicing {:anchor :c4})) ; curried
```

Options: `:anchor` (a note, default `:c5`), `:mode` (`:below` top note as high as possible but
not above the anchor, default; `:above` lowest note as low as possible but not below it;
`:duck` top note strictly below the anchor; `:root` root position with the root at or below the
anchor) and `:offset` (move that many voicings up, negative = down). The voicing dictionary is
built in (close-position inversions of the chord's 3–4 essential tones) and has no custom
dictionaries.

### `root-notes`

The root of each chord symbol as a note in a given octave (default 2) — handy for bass lines:

```lisp
(root-notes "<Cm7 F7>")                   ; :c2 then :f2
(root-notes 3 (seq "Bb7" "Eb^7"))         ; :as3 :ds3
```

### `scale-transpose`

Move degrees (numbers) or notes (keywords) `n` steps *inside a scale*:

```lisp
(scale-transpose 2 :minor (seq 0 2 4))                      ; degrees 2 4 6
(->> (seq 0 2 4) (scale-transpose "<0 2>" :minor) (scale :minor :c4))
(scale-transpose 1 :minor (seq :c4 :eb4 :g4))               ; :d4 :f4 :gs4
(scale-transpose 1 [:dorian :d] (seq :d4 :e4))              ; scale given as [name root]
```

Notes outside the scale snap down to the nearest scale tone before moving. `n` may be a pattern.

### `arp` — arpeggios

Plays the notes that sound together (a chord) one after the other, spread over the chord's
time slot. Modes (Tidal names, plus the one-word spellings `updown` `thumbup` …):

| Mode | Order for C E G Bb (low → high) |
|---|---|
| `:up` / `:down` | up / down |
| `:up-down` / `:down-up` | up then back without repeating the ends |
| `:up-and-down` / `:down-and-up` | up then down, ends repeated |
| `:converge` / `:diverge` / `:disconverge` | outside-in / inside-out / both |
| `:pinky-up` / `:pinky-up-down` | each note followed by the highest |
| `:thumb-up` / `:thumb-up-down` | each note preceded by the lowest |

```lisp
(arp :up (chord "Cm7"))
(arp :up-down (chord "Cm7"))
(arp "<up down>" (chord "C"))            ; mode may be a pattern
(arp "0 2 1 3" (chord "Cm7"))            ; index form: pick the i-th note (rhythm from the list)
(->> "<Dm7 G7>" (voicing) (arp :up-down))
```

A single note is passed through unchanged. An unknown mode is an eval error that lists the modes.

### `arp-with`

Gives you the simultaneous values as a vector and plays the pattern your function returns:

```lisp
(arp-with (fn [ns] (seq (first ns) (nth ns 1) (first ns))) (chord "Cm7"))
```

### `rolled` / `rolled-by` — strum

Staggers the starts of simultaneous notes while they keep their ends. `rolled` spreads the
starts over a quarter of the event; `(rolled-by t pat)` over `t` of it (negative `t` strums from
the top down, `0` leaves the chord alone, `t` may be a pattern):

```lisp
(rolled (chord "C"))
(rolled-by -1/4 (chord "C"))
(rolled-by 1/2 (chord "Cm7"))
```

---

## Sound and samples

REPuLse loads the **TidalCycles Dirt-Samples** and the **Tidal Drum Machines** sample library
automatically from Strudel's CDN when the app starts. Samples are fetched and cached on first use.

### Keywords as sounds

The 18 drum names (`:bd :sd :hh :oh :cp :rim :lt :mt :ht :cb :cr :rd :sh :tb :cl :cg :zap
:click`) play REPuLse's own [synth drum kit](#synth-drum-kit), the default kit. Any other
keyword is looked up as a sample bank name:

```lisp
(seq :bd :sd :hh :cp)     ; kick, snare, hi-hat, clap — the synth kit
(seq :arpy :arpy :arpy)   ; arpeggio synth (sample)
(seq :bass)               ; bass (sample)
(bank :dirt)              ; bare drum names play the Dirt-Samples drums instead
```

If the sample bank doesn't exist, REPuLse falls back to the synthesis engine (a sine tone at 440 Hz).
Because that fallback is easy to mistake for silence, evaluating code that plays an unknown
sound name shows a warning in the output line and a yellow underline on each occurrence:

```lisp
(track :boom (seq :kick :_ :snare :_))
;; => track :boom playing — Warning: unknown sound :kick — did you mean :bd?;
;;    unknown sound :snare — did you mean :sd?
```

The built-in drums are the 18 names of the synth kit; common names from other tools (`:kick`, `:snare`,
`:hat`/`:hihat`, `:openhat`) are suggested as their REPuLse equivalent, and other typos are
matched against the loaded sample banks (`(sample-banks)` lists them). The check runs once per
evaluation over the first four cycles of each track, and waits for sample manifests that are
still loading so banks are not reported as unknown before they arrive.

### Silence / rest

Use `:_` for a silent step:

```lisp
(seq :bd :_ :sd :_)    ; kick on 1, snare on 3
```

### Numbers as frequencies

Numbers are treated as Hz and played as a sine tone:

```lisp
(seq 110 220 330 440)     ; ascending tones
(pure 60)                  ; 60 Hz drone
```

### `sound` — pick a specific sample from a bank

Most sample banks contain multiple variations (different kit sounds). Use `sound` to pick one:

```lisp
(sound :bd 0)     ; first bd sample (same as :bd under (bank :dirt))
(sound :bd 3)     ; fourth bd sample
(sound :arpy 5)   ; sixth arpy sample

; Use in sequences:
(seq (sound :bd 0) (sound :bd 2) (sound :sd 1) :hh)
```

### Layered banks — velocity layers and round-robin

A bank in a JSON manifest (loaded with `samples!`) can be *layered*: instead of an
array of files, give it layers, each the loudest velocity it covers (`vel-max`):

```json
{ "_base": "https://example.org/kit/",
  "studio_sd": { "layers": [
    { "vel-max": 0.4, "files": ["sd_soft_1.wav", "sd_soft_2.wav"] },
    { "vel-max": 1.0, "files": ["sd_hard_1.wav", "sd_hard_2.wav"] } ] } }
```

```lisp
(samples! "https://example.org/kit/manifest.json")
(bank :studio)
(->> (seq :sd :sd :sd :sd) (velocity "0.2 0.5 0.8 1"))   ; ghost note → accent
```

- **Layer:** the first layer whose `vel-max` ≥ the event's `velocity` (default 1); the
  last layer if none. `velocity` still multiplies the amplitude.
- **Round-robin:** within a layer the recording is chosen by the Tidal-compatible RNG
  seeded with the event time in milliseconds — identical on every offline render.
- Plain array banks work unchanged. Kits are selected with `(bank …)`; there is no
  separate `kit` built-in (KIT1 spec decision 1).

### `bank` — drum machine prefix

Set a global prefix so bare keywords resolve to a named drum machine bank:

```lisp
(bank :AkaiLinn)
(seq :bd :sd :hh :sd)    ; plays AkaiLinn_bd, AkaiLinn_sd, AkaiLinn_hh, AkaiLinn_sd

; Switch machines:
(bank :RolandTR808)
(seq :bd :sd :cp)

; The Dirt-Samples drums (the default before 2026-11-21):
(bank :dirt)
(seq :bd :sd :hh :sd)

; Clear — bare drum names play the synth kit (see "Synth drum kit"):
(bank nil)
```

If the prefixed bank doesn't exist (e.g. a machine has no hi-hat), the keyword resolves
via the standard fallback with no error: the synth kit for a drum name, else the plain
sample bank. The active bank is shown as a badge in the status head
(top of the outline column).

The prefix is a session setting, like `bpm`: it persists across evaluations and page
reloads until you change it or call `(bank nil)`. Removing a `(bank …)` line from the
buffer does not clear it.

**Per-event bank.** With a second argument, `(bank prefix pat)` sets the kit on each event
of one pattern instead of globally, and `prefix` is patternable. The event's bank wins over
the global prefix:

```lisp
(bank :tr909 (seq :bd :sd :bd :sd))        ; this pattern on the tr909 kit
(bank "<tr909 tr808>" (seq :bd :bd))       ; tr909 in cycle 0, tr808 in cycle 1
(stack (bank :tr909 (seq :bd :_ :bd :_))
       (bank :tr808 (seq :_ :sd :_ :sd)))  ; two kits at once
```

Events become maps like `{:note :bd :bank-prefix "tr909"}` (the key is `:bank-prefix`
because `:bank` already names the sample in `(sound :bd 2)` events).

### Synth drum kit

REPuLse has a full synthesized drum kit, so a song needs no samples. Eighteen voices,
named like the Tidal drum-machine samples so one pattern can switch between a sampled
and the synthesized kit:

| Name | Voice | Name | Voice |
|---|---|---|---|
| `:bd` | kick | `:cb` | cowbell |
| `:sd` | snare | `:cr` | crash |
| `:hh` | closed hi-hat | `:rd` | ride |
| `:oh` | open hi-hat | `:sh` | shaker |
| `:cp` | clap | `:tb` | tambourine |
| `:rim` | rimshot | `:cl` | claves |
| `:lt` `:mt` `:ht` | low / mid / high tom | `:cg` | conga |
| `:zap` | laser zap | `:click` | click |

> **The synth kit is the default drum kit** (since 2026-11-21). Bare drum names play it
> without any `(bank …)`, even when sample banks of the same names have loaded, so drums
> sound immediately, offline and identically in every export. Before this change, bare
> `:bd :sd :hh …` played the Dirt-Samples drums once they had loaded; to get that sound
> back, write `(bank :dirt)`.

**Selecting a kit:**

```lisp
(~ "bd cp bd [cp rim]")           ; the synth kit — no bank needed

(bank :dirt)                      ; the Dirt-Samples drums (the old default)
(seq :bd :sd :hh :sd)

(bank :RolandTR808)               ; a drum-machine sample kit …
(seq :bd :synth_cp)               ; … with one synthesized clap

(bank nil)                        ; back to the synth kit
```

| Form | Bare `:bd :sd :hh …` play |
|---|---|
| no `(bank …)`, `(bank nil)` or `(bank :synth)` | the synth kit |
| `(bank :dirt)` | the Dirt-Samples bank of the same name (the synth kit while it is still loading) |
| `(bank :RolandTR808)`, `(bank :AkaiLinn)`, … | that machine's sample; the synth kit for a drum the machine lacks |

- `:synth_bd`, `:synth_cp`, … play one synthesized voice whatever bank is active.
- `(sound :bd 2)` always plays a sample (here the third Dirt-Samples kick).
- Keywords that are not drum names (`:arpy`, `:tabla`, `:sn`, …) play their sample bank
  under every bank setting.
- The four original engine drums (a sine-sweep kick, noise snare and hats — the
  no-sample fallback before the synth kit existed) are no longer played by any pattern.

**Shaping the drums** — `tune`, `tone` and `decay` act on the synthesized kit (samples
ignore them). Each takes a number, a pattern or a signal:

| Function | Range | Meaning |
|---|---|---|
| `tune` | −48…48 semitones | pitch of the drum |
| `tone` | 0–1 | brightness: kick sweep and click, snare body ↔ noise, hat and cymbal high-pass, clap band, tambourine jingle; absent = the voice's default |
| `decay` | seconds | length to silence (replaces the voice's own) |

```lisp
(bank :synth)
(->> (seq :bd :bd :bd :bd) (tune (seq 0 0 -5 0)) (decay 0.8))
(->> (fast 4 (seq :hh :hh :oh :hh)) (tone (range 0.2 0.9 sine)))
(->> (seq :lt :mt :ht :lt) (tune 3))
```

**Hi-hat choke:** a closed or open hi-hat cuts a ringing open hat within about 15 ms,
also across tracks. On a track with its own `(fx …)` the kit plays simplified JS
voices (no choke, `tone` ignored).

### Loading external samples

`samples!` loads additional sample banks at runtime from a public GitHub repository,
a REPuLse Lisp manifest (`.edn`), or a Strudel-compatible JSON manifest (`.json`).
The load is asynchronous — the built-in returns immediately and samples become
available as soon as the first audio buffer finishes fetching.

**GitHub shorthand** — discovers all audio files in a public repo and groups them
by folder name. Each folder becomes one bank:

```lisp
; Load from the default branch (tries "main", falls back to "master")
(samples! "github:algorave-dave/samples")

; Then inspect what was registered:
(sample-banks)   ; => ("breaks" "drums" "pads" ...)

; Use the loaded banks just like any built-in:
(stack
  (seq :drums :_ :drums :_)
  (seq :_ :breaks :_ :breaks)
  (fast 2 (seq :pads :_)))
```

**Specific branch:**

```lisp
(samples! "github:algorave-dave/samples/main")
```

**REPuLse Lisp manifest** (`.edn`) — a map of bank names to lists of file paths:

```lisp
(samples! "https://raw.githubusercontent.com/algorave-dave/samples/main/samples.edn")
```

**Strudel-compatible JSON manifest** (`.json`):

```lisp
(samples! "https://raw.githubusercontent.com/algorave-dave/samples/main/samples.json")
```

**`sample-banks`** — (`(sample-banks "tk")` lists only banks whose name contains `tk`) returns a sorted list of every registered bank name (built-ins
plus anything loaded via `samples!`):

```lisp
(sample-banks)   ; => ("arpy" "bass" "bd" "breaks" "drums" "hh" ...)
```

> **Note:** the unauthenticated GitHub API allows 60 requests/hour per IP.
> One `(samples! "github:…")` call uses exactly one API request.

**Failed samples.** When a sample file cannot be fetched or decoded (a 404, a network error),
it is not requested again until the page is reloaded, and the output line says so once per
file, e.g.:

```
sample :qa failed to load (HTTP 404 Not Found) — it stays silent until reload
```

Decoded samples are kept in memory up to about 200 MB; beyond that the least recently played
ones are dropped and fetched again when they next play.

### Own samples & recording — `local-samples` `rec` `forget-samples`

Use sample folders from your own disk, or record from the microphone, and pattern them right
away. Local banks are stored **in this browser** (IndexedDB) and are still there after a
reload; they are never uploaded.

**Add a folder.** Drop a folder (or loose audio files) anywhere on the window — a drop overlay
appears — or open the outline's **session** block and click **+ add samples…** to pick a folder.
Each folder becomes one bank named after it; files go in natural order (`hat2` before `hat10`).

```lisp
;; drop the folder my-kit/ (hat2.wav hat10.wav kick.wav snare.wav):
;;   Loaded 4 samples into :my-kit
(local-samples)                              ; => ("my-kit")
(seq (sound :my-kit 2) (sound :my-kit 3))    ; kick, snare
```

**Record from the microphone.** `(rec name cycles)` records exactly `cycles` cycles of the audio
input into bank `name` (index 0). While something plays it starts at the **next cycle boundary**;
when stopped it starts now, at the current BPM. The take therefore loops on the grid:

```lisp
(bpm 120)
(track :beat (seq :bd :sd :bd :sd))
(rec :vox 2)                     ; rec :vox — 2 cycles from the next cycle…
                                 ; … recorded :vox — 2 cycles, 4.00 s
(track :vox (loop-at 2 (seq :vox)))
(forget-samples :vox)            ; forgot :vox
```

| Built-in | What it does |
|---|---|
| `(local-samples)` | List the local banks, natural order; takes are marked: `("my-kit" "vox (rec)")` |
| `(rec :name cycles)` | Record `cycles` (1–64) cycles from the audio input into bank `:name`, replacing an earlier take of that name |
| `(rec :name cycles :offset secs)` | The same, shifting the take by `secs` (−1…1; negative = earlier) if it sounds late or early |
| `(forget-samples :name)` | Delete one local bank (folder or take) from this browser |
| `(forget-samples :all)` | Delete every local bank, after a confirmation |

- **Permission.** The first `(rec …)` asks for microphone access. Denied →
  `rec: microphone access was denied`. Echo cancellation, noise suppression and auto gain are
  off, so the take is the raw input.
- **Not audible.** The input is not played back while it records (no monitoring, no feedback) —
  use headphones for the beat. The status head shows `● REC vox 1/2` (the cycle being recorded)
  and `● REC vox waiting` before the start boundary.
- **Latency.** The take is shifted earlier by the input latency the browser reports
  (`baseLatency` plus the track's latency); `:offset` corrects what is left by hand.
- **Names.** A folder name is lower-cased, spaces and dots become `-`, other characters outside
  `a–z 0–9 -` are dropped. If a remote bank (loaded with `samples!` or a default manifest) already
  has that name, the local bank gets a `-local` suffix and the output says so:
  `Loaded 1 sample into :dirt-local (a remote bank :dirt exists)`. Importing a folder with the
  name of an existing *local* bank replaces it.
- **Storage limit.** All local files together may use 200 MB. A larger import is refused as a
  whole, nothing is stored: `Import refused: 230.0 MB would exceed the 200 MB limit for local
  samples (12.5 MB in use) — free space with (forget-samples :name)`.
- **Share links don't carry local samples.** Sharing a project that uses one says so:
  `URL copied to clipboard. Note: :vox is a local sample bank and is not included in the link`.
  The person who opens the link hears silence for that bank.
- Formats: wav, mp3, ogg, flac, aiff (what the browser can decode). Takes are stored as 16-bit
  stereo WAV at the audio device's sample rate.

### Voice limit

The synthesis engine plays at most **256 voices at once**. A note that starts while 256
voices sound **steals** one: a voice that has already gone silent, else the oldest voice
that is past its attack (only fading), else the quietest one. The stolen voice fades out
over 5 ms, so stealing does not click, and every new note sounds. Only a burst of more
than 64 steals within 5 ms drops a note. Very quiet tails are cut to exact silence
internally (no slowdown from denormal numbers).

```lisp
(bpm 120)
;; 300 notes per cycle, each 4 s long: the oldest notes fade out as new ones start
(->> (fast 75 (seq :c4 :e4 :g4 :b4)) (synth :sine) (amp 0.02) (decay 4))
```

---

## Available sample banks

Sample banks are loaded from the **Dirt-Samples** and **Tidal Drum Machines** collections.
They are available after a short initial network fetch. The Dirt-Samples banks that share
a name with the [synth kit](#synth-drum-kit) (`:bd :sd :hh :oh :cp :cr :cb :lt :mt :ht …`)
play under `(bank :dirt)` or with `(sound :bd n)`; bare, those names play the synth kit.

### Dirt-Samples (classic TidalCycles sounds)

| Bank | Description |
|---|---|
| `:bd` | Bass drum / kick |
| `:sd` | Snare drum |
| `:hh` | Closed hi-hat |
| `:oh` | Open hi-hat |
| `:cp` | Clap |
| `:cb` | Cowbell |
| `:cr` | Crash cymbal |
| `:ride` | Ride cymbal |
| `:lt` `:mt` `:ht` | Low / mid / high tom |
| `:arpy` | Arpeggio synth |
| `:bass` `:bass0`–`:bass3` | Various bass sounds |
| `:moog` | Moog synthesizer |
| `:jvbass` | Bass guitar |
| `:feel` | Texture / feel samples |
| `:house` | House music hits |
| `:tink` | Tink / high percussive |
| `:peri` | Peridactyl synth |
| `:glitch` | Glitch/noise textures |
| `:birds` | Bird sounds |
| `:alphabet` | Spoken letters |
| `:numbers` | Spoken numbers |
| `:diphone` | Speech diphones |
| `:gabba` | Gabba kick |
| `:tabla` | Tabla |
| `:tabla2` | Tabla variation |
| `:casio` | Casio keyboard |
| `:flick` | Flick/snap |
| `:psr` | PSR keyboard |
| `:electro1` | Electro hits |
| `:rave` `:rave2` | Rave stabs |
| `:space` | Space textures |
| `:metal` | Metal hits |
| `:can` | Metal can percussion |
| `:drum` | Drum machine hits |
| `:v` | Vocal hits |

### Tidal Drum Machines (full kit names)

These use the format `:<MachineModel>_<part>`:

```lisp
(seq :RolandTR808_bd :RolandTR808_sd :RolandTR808_hh :RolandTR808_cp)
(seq :RolandTR909_bd :RolandTR909_sd)
(seq :AkaiRhythm99_bd :AkaiRhythm99_sd)
```

Common drum machines in the library include: `RolandTR808`, `RolandTR909`, `RolandTR606`,
`RolandTR707`, `LinnDrum`, `AkaiMPC60`, `EmuDrumulator`, `KorgKR55`, `YamahaRX5`, and many more.

Use `(sound :RolandTR808_bd 2)` to pick from multiple kit variations.

---

## Per-event parameters

Attach synthesis parameters to any pattern using `amp`, `attack`, `decay`, `release`, and
`pan`. Each parameter function accepts a scalar value or a pattern of values, and can be
applied directly or returned as a transformer for composition.

### Thread-last: `->>`

Chain multiple parameters with `->>` (thread-last). The result of each step is passed as
the **last** argument to the next form — consistent with REPuLse's existing convention of
putting the pattern last:

```lisp
(->> (seq :c4 :e4 :g4)
     (amp 0.7)
     (attack 0.02)
     (decay 0.5))
; ≡ (decay 0.5 (attack 0.02 (amp 0.7 (seq :c4 :e4 :g4))))
```

The `≡` is literal: `->>` and `->` rewrite the code into nested calls before evaluating
it, like Clojure. So an error in a step underlines that step's function, macros work as
steps, and a keyword works as a lookup step: `(-> {:a 1} :a)` → `1`.

### `amp` — amplitude (0.0–1.0)

```lisp
(amp 0.8 (seq :c4 :e4 :g4))              ; all notes at 80%
(amp (seq 0.9 0.4 0.9 0.4) kick)         ; accent pattern — 1st and 3rd louder
```

### `attack` — onset time in seconds

```lisp
(attack 0.001 melody)   ; percussive / instant
(attack 0.3 pad)        ; slow swell
```

### `decay` — decay time in seconds

```lisp
(decay 0.08 (chord :major :c4))   ; short stab
(decay 2.0 (pure :c3))            ; long bass tone
```

> **Note:** `decay`, `attack`, and `release` only affect **synthesised** sounds (note
> keywords like `:c4`, `saw`, `square`, `sine`, `noise`; `decay` also the
> [synth drum kit](#synth-drum-kit)). They are silently ignored for
> **sample-based** sounds (drum keywords under `(bank :dirt)` or a drum-machine `(bank …)`,
> and other sample keywords). To shorten a sample, use the `:end` key via `(->> pat (params {:end 0.5}))`
> instead.

### `release` — release time in seconds

```lisp
(release 0.5 melody)   ; tail after note-off
```

### `pan` — stereo position (-1.0 to 1.0)

```lisp
(pan -0.5 melody)                      ; slightly left
(pan (seq -0.8 0.8) (fast 2 hihat))    ; ping-pong hi-hat
```

### `synth` — apply a synthesis voice to a note pattern

Write note sequences as plain keywords, then attach a voice with `synth`. This separates
pitch from timbre — the same note pattern can be tried with different voices by changing
one word:

```lisp
(->> (seq :c4 :eb4 :g4)
     (synth :saw)
     (amp 0.6) (attack 0.02) (decay 0.5))

(->> (seq :c3 :eb3 :g3)
     (synth :square :pw 0.25)    ; 25% duty cycle — brighter, thinner
     (amp 0.4) (decay 0.3))

(->> (seq :c4 :eb4 :g4)
     (synth :fm :index 4 :ratio 2)
     (amp 0.5) (attack 0.05) (decay 1.2))

(->> (struct "t ~ t t" (pure (noise :color :pink)))   ; noise has no pitch: t = burst
     (amp 0.5) (decay 0.08))
```

Available voices:

| Voice                | Keyword      | Options                                                                           |
|----------------------|--------------|-----------------------------------------------------------------------------------|
| Sawtooth             | `:saw`       | Band-limited (no aliasing on high notes); [unison and oscillator parameters](#unison-and-oscillator-parameters) |
| Pulse/square         | `:square`    | `:pw` 0.01–0.99 — duty cycle (default `0.5` = square wave); `pw-rate` / `pw-depth` move it |
| Pulse (alias)        | `:pulse`     | Same voice as `:square`                                                           |
| Triangle             | `:tri`       | Band-limited triangle — soft, flute-like                                          |
| Sine                 | `:sine`      | Pure sine; takes the oscillator parameters (unison, sub-osc, glide)               |
| Supersaw             | `:supersaw`  | `:saw` with `unison 7`, `detune 20`, `spread 0.7` — each overridable             |
| FM synthesis         | `:fm`        | `:index` modulation depth (default `1.0`), `:ratio` mod/carrier ratio (default `2.0`) |
| Noise                | `:noise`     | `:color` `:white` (default) `:pink` `:brown` `:dust` `:lfsr`; `:density` dust impulses per second (1–2000, default 20). Noise has no pitch: every non-rest step plays a burst, the note is ignored — except by `:lfsr`, which takes its clock from it (see [Noise](#noise)) |
| Steel-string guitar  | `:western`   | Karplus-Strong; hard pick attack, dreadnought body resonances                     |
| Classical guitar     | `:nylon`     | Soft fingertip attack, darker timbre, treble rolloff above 3.5 kHz                |
| Guitar (alias)       | `:guitar`    | Alias for `:western`                                                              |
| Harp                 | `:harp`      | Bright, long-decay pluck (feedback 0.998)                                         |
| Pizzicato string     | `:pizz`      | Short staccato pluck (feedback 0.972)                                             |
| Lute                 | `:lute`      | Warm plucked lute                                                                 |
| Koto                 | `:koto`      | Japanese koto with subtle vibrato (5.5 Hz)                                        |
| Mandolin             | `:mandolin`  | Bright mandolin with faster vibrato (6.0 Hz)                                      |

#### FM instrument presets

These voices use 2-operator FM synthesis with per-preset ADSR envelopes. No manual
tuning needed — just name the instrument:

| Voice                | Keyword          | Character                                                                         |
|----------------------|------------------|-----------------------------------------------------------------------------------|
| Saxophone            | `:sax`           | Reed-like; index 3, 20ms attack, sustained body                                   |
| Trumpet              | `:trumpet`       | Bright brass; high index for harmonic grit                                        |
| Muted trumpet        | `:trumpet-muted` | Inharmonic ratio (√2), high index — lo-fi nasal grit                             |
| Cup-muted trumpet    | `:trumpet-cup`   | Darker than open, brighter than harmon                                            |
| Trombone             | `:trombone`      | Warm brass with slower 40ms attack                                                |
| Synth brass          | `:synth-brass`   | Synthetic lo-fi brass, inharmonic ratio for grit                                  |
| Harmon mute, stem out| `:harmon-out`    | Nasal peak around 1.1 kHz, heavy hi-cut                                           |
| Harmon mute, stem in | `:harmon-in`     | More closed and buzzy than stem-out                                               |
| Electric piano       | `:epiano`        | Rhodes-style; mod ratio 14×, metallic shimmer, fades naturally                   |
| Bell                 | `:bell`          | Inharmonic ring (√2 ratio), 1.2s decay to silence                                |
| Marimba              | `:marimba`       | Percussive; mod ratio 3.5×, 0.35s ring                                            |
| Flute                | `:flute`         | Low index, breathy, 60ms soft attack                                              |

```lisp
;; Sax melody
(->> (scale :minor :c3 (seq 0 3 5 7))
     (synth :sax)
     (amp 0.7))

;; Rhodes electric piano chord
(->> (chord :major7 :c4)
     (synth :epiano)
     (amp 0.5))

;; Bell melody — rings for over a second
(->> (fast 2 (scale :major :c5 (seq 0 2 4 5)))
     (synth :bell))

;; Lo-fi muted trumpet
(->> (scale :major :c4 (seq 0 2 4 7))
     (synth :trumpet-muted)
     (amp 0.6))
```

```lisp
;; Plucked string melody
(->> (scale :minor :c3 (seq 0 3 5 7))
     (synth :guitar)
     (amp 0.8))

;; Harp arpeggio
(->> (chord :major :c4 (slow 2 (seq 0 2 4 7 4 2)))
     (synth :harp))

;; Pizzicato bass
(->> (scale :minor :c2 (seq 0 :_ 5 :_))
     (synth :pizz)
     (amp 0.6))

;; Fast koto figure
(->> (scale :pentatonic :d4 (fast 4 (seq 0 2 4 7)))
     (synth :koto))
```

`synth` works on any note-producing pattern: plain keywords, note names from `scale`, or
already-transformed maps. All `amp`/`attack`/`decay`/`pan` parameters compose normally
on top of it.

The per-note forms `(fm :c4 :index 4)` and `(noise)` remain available when you need
different voices on individual steps within the same `seq`. Pulse width of the square
voice goes through `synth`: `(synth :square :pw 0.25 pat)`. (`saw` and `square` on their
own are [signals](#signals--sine-saw-rand-perlin-segment-range); `(saw :c4)` is an error.)
`(noise :color :pink)` takes the same options as `(synth :noise …)`.

#### Noise

Noise has no pitch. `(noise)` is one burst; give it a rhythm with `struct`, `euclidean`
or `seq` instead of writing notes that would only act as triggers:

```lisp
(->> (struct "t*4" (pure (noise :color :pink))) (decay 0.3))      ; 4 soft bursts
(->> (euclidean 3 8 (noise :color :dust :density 200)) (decay 0.3)) ; crackle, 3 of 8
(->> (seq (noise) :_ (noise :color :brown) (noise)) (decay 0.2))   ; mixed colours
```

`struct` needs `(pure (noise …))`: the noise map is a value, not a pattern.

| `:color` | Sound | Pitch |
|---|---|---|
| `:white` (default) | even hiss | ignored |
| `:pink` | softer, less top end (−3 dB/octave) | ignored |
| `:brown` | low rumble (−6 dB/octave) | ignored |
| `:dust` | single random clicks, `:density` per second | ignored |
| `:lfsr` | gritty digital ("chip") noise | **sets the clock** (16 × the note's frequency; without a note 8 kHz): low notes crunch, high notes hiss |

`:lfsr` is the one colour where `(synth :noise …)` on notes is meaningful:

```lisp
(->> (seq :c1 :c3 :c5 :c7) (synth :noise :color :lfsr) (decay 0.3)) ; dull → bright
```

It changes the brightness, not a playable pitch — there is no melody in it.

### Unison and oscillator parameters

The oscillator voices (`:saw :square :pulse :tri :sine :supersaw`) take these per-event
parameters. Like `amp`, each accepts a number, a pattern or a signal (sampled at the
onset), and `(f v)` returns a transformer.

| Function | Range | Default | Meaning |
|---|---|---|---|
| `unison` | 1–7 | 1 | number of oscillators; loudness stays about the same |
| `detune` | 0–200 cents | 20 when `unison` > 1 | total width of the unison stack |
| `spread` | 0–1 | 0 (supersaw 0.7) | stereo width of the stack; `0` = mono |
| `sub-osc` | 0–1 | 0 | sine one octave below; `0.5` sits 6 dB under the note's fundamental |
| `pw` | 0.01–0.99 | 0.5 | pulse width of `:square` / `:pulse` |
| `pw-rate` | 0–20 Hz | 0 | pulse-width LFO rate |
| `pw-depth` | 0–0.49 | 0 | pulse-width LFO depth |
| `sync` | 1–16 | off | hard sync of `:saw` / `:pulse`: brighter formant, same pitch |
| `glide` | 0–5 s | 0 | slide from the previous note of the track (see [Synth instruments](#synth-instruments)) |

```lisp
;; Wide supersaw chord
(->> (chord :minor :a3) (synth :supersaw) (detune 18) (spread 0.8))

;; Fat bass: three saws plus a sub-oscillator
(->> (seq :a1 :a1 :c2 :e1) (synth :saw) (unison 3) (detune 12) (sub-osc 0.5))

;; Pulse-width modulation, one sweep per second
(->> (seq :c3) (synth :pulse) (pw 0.5) (pw-rate 1) (pw-depth 0.4) (decay 4))

;; Hard sync: same pitch, each note brighter
(->> (seq :c3 :c3 :c3 :c3) (synth :saw) (sync (seq 2 3 4.5 6)))
```

`sub-osc` is the sub-oscillator; `sub` stays the arithmetic function
(`(sub 12 (seq :c4 :e4))`). Unison start phases are fixed, so every note of a unison bass
has the same weight and offline renders are identical. `sync`, `pw-rate` and `pw-depth`
need the WASM engine: on a track with its own `(fx …)` the voice plays its JS fallback
with a static pulse width and no sync.

### Synth instruments

Named instruments built from the oscillator voices, the per-event filter and the
envelopes. Each one is a set of ordinary parameters; any parameter you write yourself
wins over the preset, e.g. `(->> (chord :major :f3) (synth :pad) (lpf 900))` uses 900 Hz.

| Voice | Base | Character | Example |
|---|---|---|---|
| `:acid` | saw | squelchy resonant bass, fast filter envelope; reacts to `accent` | `(->> (seq :c2 :c2 :eb2 :g1) (synth :acid))` |
| `:reese` | 2 saws, 30 cents | dark, beating bass | `(->> (seq :c2 :eb2 :g1 :bb1) (synth :reese))` |
| `:sub-bass` | sine | clean sub with light saturation | `(->> (seq :c1 :_ :g1 :_) (synth :sub-bass))` |
| `:fm-bass` | FM | plucky FM bass | `(->> (seq :c2 :c2 :eb2 :f2) (synth :fm-bass))` |
| `:wobble` | 2 saws | cutoff LFO, 4 wobbles per cycle | `(->> (seq :a1) (synth :wobble) (decay 2))` |
| `:lead` | saw | bright lead with vibrato | `(->> (seq :c4 :eb4 :g4 :bb4) (synth :lead))` |
| `:sync-lead` | saw, sync 4.5 | hard-synced, bright and torn | `(->> (seq :c4 :g4) (synth :sync-lead))` |
| `:pluck` | saw | short pluck, snappy filter envelope | `(->> (scale :minor :c4 (seq 0 2 4 7)) (synth :pluck))` |
| `:theremin` | sine | portamento and wide vibrato | `(->> (seq :c4 :g4 :e4 :c5) (synth :theremin))` |
| `:reed` | 2 pulses | nasal, band-passed | `(->> (seq :c4 :d4 :e4) (synth :reed))` |
| `:pad` | 3 saws | slow attack, soft low-pass | `(->> (chord :major :f3) (synth :pad))` |
| `:strings` | 5 saws | slow attack, string ensemble | `(->> (chord :minor7 :d3) (synth :strings))` |
| `:sweep-pad` | 7 saws | slow filter sweep | `(->> (chord :minor :a2) (synth :sweep-pad))` |
| `:brass-pad` | 3 saws | short filter swell, brassy | `(->> (chord :major :bb2) (synth :brass-pad))` |

The preset values:

| Voice | Oscillator | Filter | Filter envelope / LFO | Amp | Other |
|---|---|---|---|---|---|
| `:acid` | — | `lpf 400` `resonance 12` | `lp-env 3.5` `lp-attack 0.003` `lp-decay 0.18` | `attack 0.003` `decay 0.35` | — |
| `:reese` | `unison 2` `detune 30` `spread 0.3` | `lpf 500` `resonance 1.5` | — | `attack 0.01` `decay 2.5` | — |
| `:sub-bass` | — | — | — | `attack 0.005` `decay 0.8` | `shape 0.3` |
| `:fm-bass` | `:index 3` `:ratio 1` | `lpf 300` `resonance 1` | `lp-env 3` `lp-attack 0.002` `lp-decay 0.12` | `attack 0.002` `decay 0.5` | — |
| `:wobble` | `unison 2` `detune 15` | `lpf 400` `resonance 6` | `lp-rate 4` `lp-depth 2` | `attack 0.01` `decay 2.0` | — |
| `:lead` | — | `lpf 2800` `resonance 2` | — | `attack 0.01` `decay 0.8` | `vib 5.5` `vib-mod 0.15` |
| `:sync-lead` | `sync 4.5` | `lpf 6000` `resonance 1` | — | `attack 0.005` `decay 0.8` | — |
| `:pluck` | — | `lpf 500` `resonance 1.2` | `lp-env 4` `lp-attack 0.001` `lp-decay 0.12` | `attack 0.001` `decay 0.4` | — |
| `:theremin` | — | — | — | `attack 0.06` `decay 1.5` | `glide 0.08` `vib 5` `vib-mod 0.25` |
| `:reed` | `pw 0.3` `unison 2` `detune 14` `spread 0.2` | `bpf 1100` `bpq 0.8` | — | `attack 0.03` `decay 1.2` | — |
| `:pad` | `unison 3` `detune 18` `spread 0.6` | `lpf 1400` `resonance 0.8` | — | `attack 0.35` `decay 4.0` | — |
| `:strings` | `unison 5` `detune 22` `spread 0.8` | `lpf 3200` `hpf 180` | — | `attack 0.3` `decay 4.0` | — |
| `:sweep-pad` | `unison 7` `detune 20` `spread 0.9` | `lpf 300` `resonance 3` | `lp-env 4` `lp-attack 1.2` `lp-decay 2.0` | `attack 0.4` `decay 6.0` | — |
| `:brass-pad` | `unison 3` `detune 10` `spread 0.4` | `lpf 500` `resonance 1` | `lp-env 2.5` `lp-attack 0.08` `lp-decay 0.6` | `attack 0.06` `decay 3.0` | — |

`decay` is the time to silence, hence the long pad values.

**`glide`** — portamento in seconds. A note slides from the previous note of the same
track; in a chord, each voice slides from the nearest note of the previous chord.
`(stop)` resets it, so the first note after a restart does not slide. Glide works on the
oscillator voices and the instruments built on them (not on FM, string, drum or sample
voices). `:theremin` glides by default; `(glide 0)` turns it off.

```lisp
;; Only the third note slides (C2 → E♭2)
(->> (seq :c2 :c2 :eb2 :g1) (synth :acid) (glide (seq 0 0 0.06 0)))
```

**`accent`** — 0–1, for any voice: `amp × (1 + 0.5·accent)`; with a filter envelope the
filter also opens further (`lp-env + 1.5·accent`) and closes faster.

```lisp
(->> (seq :c2 :c2 :c2 :c2) (synth :acid) (accent (seq 0 1 0 0)))
```

**`lp-rate` / `lp-depth`** — a cutoff LFO on the low-pass: `lp-rate` periods per cycle
(0–64), `lp-depth` octaves (0–4). It is locked to the cycle, so a wobble stays in time
across notes. Needs `lpf`.

```lisp
(->> (seq :a1 :a1) (synth :saw) (lpf 400) (resonance 6) (lp-rate 4) (lp-depth 2) (decay 2))
```

An unknown voice name still plays a sine, with a warning in the output line:
`(->> (seq :c4) (synth :trii))` → `Warning: unknown synth voice :trii — did you mean :tri?`.

### Named voice presets

One-argument forms return `(pat → pat)` transformers, enabling reusable presets with `def`
and `comp`:

```lisp
(def pluck  (comp (amp 0.8) (attack 0.003) (decay 0.15)))
(def pad    (comp (amp 0.4) (attack 0.3)   (decay 1.5)))
(def punchy (comp (amp 1.0) (attack 0.001) (decay 0.08)))

(stack
  (pluck (scale :minor :a3 (seq 0 2 4 7)))
  (pad   (chord :minor :a3))
  (punchy (seq :bd :_ :bd :_)))
```

### `rate` — sample playback rate

Scale the playback speed of a sample. `1.0` = normal, `2.0` = double speed (one octave up),
negative = backwards. `speed` is the same parameter under its Tidal name:

```lisp
(->> (sound :tabla 0) (rate 1.5))    ; 50% faster (higher pitch)
(->> (seq :hh :oh)    (rate 0.5))    ; half speed
```

### `begin` / `end` — sample slice

Play only a portion of the sample buffer. Values are fractions of buffer duration (0.0–1.0):

```lisp
(->> (sound :tabla 0) (begin 0.2) (end 0.8))   ; middle 60%
(->> (sound :rave  0) (begin 0.5))              ; second half
```

### `loop-sample` — loop sample

Loop the sample buffer for the length of the event (or `legato`/`sustain`, see below).
`loop-begin` / `loop-end` set the loop region as fractions of the buffer; by default it
is `begin`–`end`:

```lisp
(->> (sound :pad 0) (loop-sample true))
(->> (sound :pad 0) (loop-sample true) (loop-begin 0.25) (loop-end 0.5))
```

### Sample slicing

Cut, rearrange and time-fit samples the Tidal way. These work on **samples only**
(`(sound :bank n)`, sample keywords such as `:arpy`, or `:bd` under `(bank :dirt)`); synth voices
ignore them.

| Function | What it does | Event keys |
|---|---|---|
| `(chop n pat)` | Each event becomes `n` parts that play consecutive pieces of its sample (within its existing `begin`–`end`) | `:begin :end` |
| `(striate n pat)` | Plays `pat` `n` times per cycle; repetition `i` plays piece `i` of every sample (interleaved) | `:begin :end` |
| `(slice n ipat pat)` | Cuts the sample into `n` equal slices and plays the slices picked by the index pattern `ipat` (rhythm from `ipat`; indices wrap) | `:begin :end` |
| `(splice n ipat pat)` | `slice`, plus the speed that makes each slice exactly fill its slot | `:begin :end :rate :unit` |
| `(fit pat)` | Sets each event's speed so its `begin`–`end` range fills the event | `:rate :unit` |
| `(loop-at n pat)` | `slow n`, with the sample fitted to `n` cycles — tempo-locked breaks | `:rate :unit` |
| `(speed r pat)` | Alias of `rate`. **Negative plays backwards** | `:rate` |
| `(unit :c pat)` | Speed in cycles: speed 1 plays the whole sample in one cycle, whatever the tempo. `:r` (default) = plain rate | `:unit` |
| `(accelerate a pat)` | Playback rate glides from `rate` to `rate + a` while the sample plays | `:accelerate` |
| `(legato x pat)` | Stop the sample after `x` × the event's length (1 = at the event end) | `:legato` |
| `(sustain secs pat)` | Stop the sample after at most `secs` seconds | `:sustain` |
| `(cut g pat)` | Choke group: a sample in group `g` stops every earlier sample of `g` still playing (5 ms fade) | `:cut` |
| `(loop-begin x pat)` / `(loop-end x pat)` | Loop region (fractions) for `loop-sample` | `:loop-begin :loop-end` |

All take patterned arguments (`(chop "<4 8>" …)`, `(speed "1 -1" …)`) and have a curried
one-argument form for `->>` (`(slice 4 "0 2")` for `slice`/`splice`).

```lisp
(chop 8 (sound :breaks152 0))                   ; 8 slices played in order
(striate 4 (sound :breaks152 0))                ; 4 interleaved slices
(slice 8 (seq 0 3 2 7) (sound :breaks152 0))    ; slices 0, 3, 2, 7
(splice 8 "0 1 6 7" (sound :breaks152 0))       ; same idea, each slice stretched to its slot
(loop-at 2 (chop 16 (sound :breaks152 0)))      ; the break fills 2 cycles at any BPM
(fit (seq (sound :breaks152 0) :_))             ; the whole sample squeezed into half a cycle
(->> (sound :breaks152 0) (speed -1))           ; backwards
(->> (fast 4 (seq :RolandTR909_oh :RolandTR909_hh)) (cut 1)) ; the closed hat chokes the open hat
;; cut is only audible when a sample is longer than the gap to the next hit:
;; Dirt-Samples :ho is 0.25 s, so (fast 2 (seq :ho :hc :ho :hc)) sounds the same either way
(->> (seq :bd :sd) (legato 0.5))            ; each hit plays half its slot
(->> (sound :breaks152 0) (sustain 0.1) (accelerate -0.5))
```

How the speed is worked out: with `unit :c` the playback rate is
`speed × sample seconds ÷ cycle seconds`. `splice` sets speed = (1/n) ÷ slot length in
cycles, `fit` sets speed = (end − begin) ÷ event length in cycles, `loop-at n`
multiplies speed by 1/n. Changing BPM keeps everything in sync. Pitch follows speed
(no time-stretch).

Notes:

- `chop` and `striate` split the event's existing `begin`–`end` range:
  `(chop 2 (->> (sound :breaks152 0) (begin 0.25) (end 0.5)))` plays 0.25–0.375 and 0.375–0.5.
- Cut groups are global (all tracks share group numbers).
- A looped sample (`loop-sample true`) stops at the end of its event; before TL6 it
  looped forever.

### Patterned parameters

Parameters can be patterns themselves — they are combined with the note pattern
cycle-aligned, so different densities create polyrhythmic parameter changes. The note
pattern supplies the rhythm: each note takes the parameter value in force at its start
(Tidal `#`, the same as `(set :in …)`):

```lisp
; 2-step amp pattern over a 3-step melody — creates shifting accents
(amp (seq 0.9 0.4) (seq :c4 :e4 :g4))

; independent amp and attack patterns stacked with melody
(->> (scale :dorian :d3 (fast 3 (seq 0 2 4 5 6)))
     (amp (slow 2 (seq 0.8 0.5 1.0 0.3)))
     (attack 0.01))
```

### Effect parameters (per event)

Every event can carry its own filter, waveshaper and bit-crusher. Like `amp` and `pan`,
each control writes a key into the event, accepts a number, a pattern, a mini-notation
string or a signal, and returns a transformer when called without the pattern:

| Function | Range (clamped) | Default | Meaning |
|---|---|---|---|
| `lpf` (alias `cutoff`) | 20–20000 Hz | off | 12 dB/oct low-pass |
| `resonance` | 0.1–30 | 0.707 | Q of the low-pass |
| `hpf` | 20–20000 Hz | off | 12 dB/oct high-pass |
| `hpq` | 0.1–30 | 0.707 | Q of the high-pass |
| `bpf` | 20–20000 Hz | off | band-pass, 0 dB peak gain |
| `bpq` | 0.1–30 | 1 | Q of the band-pass |
| `shape` | 0–0.99 | 0 (off) | soft waveshaper amount |
| `crush` | 1–16 bits | 16 (off) | bit-depth quantiser |
| `gain` | 0–2 | 1 | linear gain, multiplies `amp` |
| `velocity` | 0–1 | 1 | linear, multiplies `amp` |

```lisp
;; Signal-driven filter sweep on hats, with resonance
(->> (fast 8 (seq :hh))
     (lpf (range 400 6000 (slow 4 sine)))
     (resonance 4))

;; High-pass and drive on a saw arpeggio
(->> (seq :c3 :eb3 :g3) (synth :saw) (hpf 300) (shape 0.4))

;; Clean, then 4-bit snare; accented velocity
(->> (seq :bd :sd :bd :sd) (crush (seq 16 4)) (velocity (seq 1 0.6)))
```

- **Sampled at the onset.** A pattern or signal gives each event the value at its start,
  as with `pan`. To move the filter within a note, use a filter envelope (below).
- **Processing order** per voice: source (pitch: `penv`, `vib`) → `lpf` → `hpf` → `bpf`
  → `vowel` → `coarse` → `crush` → `shape` → `postgain` → pan → sends.
  Only the stages an event uses are built. An event without these keys costs nothing extra.
- **Gain model:** voice level = `amp × gain × velocity`. All three are linear, so
  `(velocity 0.5 (gain 2 pat))` sounds like `pat`. `amp` keeps its meaning.
- A Q without its filter (`(resonance 4 pat)` with no `lpf`) is stored but does nothing.
- Works on every voice: WASM synth voices, samples, `defsynth` voices, JS fallbacks and
  WAV export. Synth voices on the worklet filter in WASM; everything else uses the
  browser's `BiquadFilterNode` / `WaveShaperNode` with the same formulas. On the JS path the
  inserts sit after the voice's own panner, so `shape` and `crush` are driven about 3 dB
  softer there than on the WASM path (the filters match).

**Per event vs. `(fx …)`.** `(fx :filter 800)` filters a whole track or the master bus:
one filter, one setting. `lpf` filters each note on its own, so the cutoff can change
note by note:

```lisp
(track :hats (->> (fast 8 (seq :hh)) (fx :filter 800)))   ; one filter for the track
(->> (fast 8 (seq :hh)) (lpf (seq 800 3000)))             ; alternating per hit
```

**Inside `defsynth`** the names `lpf`, `hpf`, `bpf` and `gain` keep their UGen meaning
(`(lpf 2000 (saw freq))`). Outside a `defsynth` body they are these per-event controls.

#### Envelopes & modulation

**Filter envelopes** move a filter's cutoff within a note. The depth is in octaves above
the cutoff; the curve is a straight line in octaves (an exponential sweep in Hz):

| Function | Range (clamped) | Default | Meaning |
|---|---|---|---|
| `lp-env` | −10…10 octaves | 0 (off) | depth: the cutoff moves from `lpf` to `lpf · 2^depth` and back |
| `lp-attack` | 0–10 s | 0.001 | time to reach the peak |
| `lp-decay` | 0–10 s | 0.2 | time from the peak to the sustain level |
| `lp-sustain` | 0–1 | 0 | sustain level, as a fraction of the depth |
| `lp-release` | 0–10 s | 0.1 | time back to `lpf` after the event ends |
| `hp-env` … `hp-release` | same | same | the same envelope on `hpf` |
| `bp-env` … `bp-release` | same | same | the same envelope on `bpf` |

```lisp
;; Acid-style pluck: each note opens to 300·2^4 = 4.8 kHz and closes in 0.2 s
(->> (seq :c2 :c2 :eb2 :g1) (synth :saw)
     (lpf 300) (resonance 8) (lp-env 4) (lp-decay 0.2))

;; Three stages: open to 3.2 kHz, settle at half the depth (400·2^1.5 ≈ 1.1 kHz)
;; while the note is held (a quarter cycle), then close in 0.3 s while it still rings
(->> (seq :c3 :_ :g2 :_) (synth :saw) (decay 2)
     (lpf 400) (lp-env 3) (lp-decay 0.2) (lp-sustain 0.5) (lp-release 0.3))
```

- The envelope needs its filter on the same event (`lp-env` without `lpf` does nothing)
  and a non-zero depth. Negative depths sweep down.
- The **gate** is the event's length: the release starts when the event ends, e.g. after
  half a cycle for each step of a two-step `seq`. The voice's own volume envelope
  (`attack`, `decay`) is unchanged.
- The release is only audible if the voice still sounds after its event ends, so give it
  a `decay` longer than the event. `lp-sustain 1` keeps the filter fully open for the
  whole event: the cutoff does not move until the release, so it sounds like a static,
  brighter `lpf`.

**Pitch envelope and vibrato:**

| Function | Range (clamped) | Default | Meaning |
|---|---|---|---|
| `penv` | −48…48 semitones | 0 (off) | pitch envelope depth: the note starts `penv` semitones away and returns |
| `p-attack` `p-decay` `p-sustain` `p-release` | as for filters | 0.001 · 0.2 · 0 · 0.1 | its times and level |
| `vib` | 0–40 Hz | 0 (off) | vibrato rate |
| `vib-mod` | 0–12 semitones | 0.5 | vibrato depth (peak deviation) |

```lisp
(->> (seq :c3 :c3) (synth :saw) (penv 12) (p-decay 0.08))   ; each note drops an octave
(->> (seq :a4) (synth :square) (vib 6) (vib-mod 0.3))       ; 6 Hz vibrato, ±0.3 semitone
```

Pitch modulation works on the tonal synth voices (`:sine` notes, `:saw`, `:square`, `:fm`
and its presets such as `:epiano`) and on samples. The synth kit drums (`:bd :sd :hh …`; use `tune`),
`:noise`, the plucked voices (`:guitar`, `:nylon`, …) and `defsynth` voices ignore it.

**Vowel, coarse, DJ filter:**

| Function | Range (clamped) | Default | Meaning |
|---|---|---|---|
| `vowel` | `:a :e :i :o :u` | off | formant filter (five band-passes); unknown vowels are ignored |
| `coarse` | 1–64 | 1 (off) | sample-and-hold every *n* samples (lo-fi aliasing) |
| `djf` | 0–1 | 0.5 (off) | one-knob DJ filter: < 0.5 low-pass (20 Hz at 0), > 0.5 high-pass (20 kHz at 1) |

```lisp
(->> (seq :a2 :a2 :a2 :a2 :a2) (synth :saw) (decay 0.4) (vowel (seq :a :e :i :o :u)))
(->> (fast 4 (seq :c5)) (synth :square) (coarse (seq 1 4 8 16)))
(->> (fast 8 (seq :hh :oh)) (djf (slow 4 sine)))
```

- `coarse` works on the **synth voices only** (it runs in the WASM engine). Samples,
  `defsynth` voices and tracks with an `fx` chain ignore it, and the browser console warns
  once. Use `crush` for a lo-fi sound that works everywhere.
- `djf` sets `lpf` or `hpf`; an explicit `lpf`/`hpf` on the same event wins.
- `vowel` is brightest on buzzy sources (saw, square, noisy samples).

**Output gain and timing:**

| Function | Range (clamped) | Default | Meaning |
|---|---|---|---|
| `postgain` | 0–4 | 1 | linear gain after the insert chain (after `shape`), before pan and sends |
| `nudge` | −1…1 s | 0 | moves each event's onset in time (positive = later) |

```lisp
(->> (seq :c3 :e3) (synth :saw) (shape 0.8) (postgain 0.5))   ; drive hard, then tame
(->> (fast 4 (seq :hh)) (nudge (seq 0 0.02 0 0.02)))                 ; push every second hat 20 ms late
```

`gain` changes the level going *into* the chain (it drives `shape` harder), `postgain`
the level coming out. The editor flash and MIDI out are not nudged.

#### Sends & orbits

Events can also send part of their signal to a shared **reverb** and a shared **delay**,
at a level set per event — like `room` and `delay` in Strudel/SuperDirt. The effects are
grouped in four **orbits** (0–3). Each orbit has one reverb and one delay with their own
settings, so a drum part and a pad can use different reverb sizes.

| Function | Range (clamped) | Default | Meaning |
|---|---|---|---|
| `room` | 0–1 | 0 | reverb send level of the event |
| `size` | 0–1 | 0.5 | reverb length of the event's orbit: `0.3 + 5.7 × size` seconds |
| `delay` | 0–1 | 0 | delay send level of the event |
| `delay-time` | 0.01–4 s | 0.25 | delay time of the event's orbit, in seconds |
| `delay-feedback` | 0–0.95 | 0.5 | how much of each echo comes back |
| `delay-sync` | 1/64–16 cycles | — | delay time of the event's orbit in **cycles**; overrides `delay-time` (max 4 s) |
| `orbit` | 0–3 (integer) | 0 | which orbit's reverb and delay the event sends into |

```lisp
;; Reverb only on every second note of an e-piano line, long room
(->> (seq :c4 :e4 :g4 :b4) (synth :epiano) (room (seq 0 0.6)) (size 0.8))

;; Dotted-eighth echoes on the snare at 120 BPM
(->> (seq :sd :_ :sd :_) (delay 0.4) (delay-time 0.375) (delay-feedback 0.5))

;; The same, locked to the tempo at any BPM: 3/16 of a cycle
(->> (seq :sd :_ :sd :_) (delay 0.4) (delay-sync 3/16) (delay-feedback 0.5))

;; Two orbits: a short room on the drums, a long one on the pad
(stack (->> (seq :bd :sd) (room 0.2) (orbit 0))
       (->> (slow 2 (seq :c3 :g3)) (synth :saw) (room 0.7) (size 1) (orbit 1)))
```

Signal flow — three layers, each optional:

```
event → per-event inserts (lpf … shape) → pan ─┬→ track fx (track-fx …) ─┐
                                               └→ orbit reverb / delay ──┴→ master (fx …) → out
```

- **Per event:** `room` and `delay` are send levels; they are patternable and accept
  signals, sampled at the onset like `pan`. An event with both at 0 builds nothing.
- **Per orbit:** `size`, `delay-time` (or `delay-sync`) and `delay-feedback` set the orbit, not the event.
  The **last event wins** (SuperDirt behaviour): an event that carries one of them sets
  that orbit's reverb or delay at its start time; events without them leave it as it is.
  `(stop)` puts every orbit back to the defaults above. Tails already ringing play out.
- **Orbits are independent of tracks.** The dry signal still goes through the track's
  `fx` chain; the send is taken before it, and the orbits return into the master, so the
  global `(fx …)` chain processes them too. Muting a track stops its sends.
- `orbit` values outside 0–3 are clamped and warned about once per evaluation, e.g.
  `orbit 7 is out of range 0–3; using 3`.
- Changing `size` swaps the reverb's impulse response; doing that while a tail rings can
  click. Sizes are rounded to steps of 0.05. In WAV export the last `size` of an orbit
  applies to the whole render (delay time and feedback follow every event exactly).
- **`size` vs. Strudel's `roomsize`:** Strudel's `roomsize` has no fixed scale; REPuLse
  keeps `size` at 0–1 and maps it to 0.3–6 s of reverb.
- Works on every voice. WASM synth voices write their sends on the worklet's send
  outputs; samples, `defsynth` voices and JS fallbacks use one send GainNode per level.
  Both feed the same orbit nodes.

**Sends vs. `(fx :reverb …)`.** `(fx :reverb 0.4)` puts one reverb on a whole track (or
the master) at one wet level. `room` lets each note choose how much reverb it gets, and
several tracks can share one orbit's reverb.

---

## Transitions

A **transition** changes a parameter smoothly from one value to another over musical time. The
audio engine handles per-sample interpolation — there is no polling:

    (tween curve start end bars)

Every note that fires during the transition picks up the interpolated value at its scheduled time.
When the transition completes the end value is held indefinitely. Re-evaluating the code restarts
the transition.

| Curve      | Behaviour                                                  |
|------------|------------------------------------------------------------|
| `:linear`  | Constant rate — equal change per unit time                 |
| `:exp`     | Slow start, fast end — good for volume fades               |
| `:sine`    | S-curve — slow at both ends, fast in the middle            |

### Examples

```lisp
;; Amp fade-in over 2 bars
(->> (seq :c4 :e4 :g4 :c5)
     (synth :saw)
     (amp (tween :linear 0.0 1.0 2)))

;; Exponential fade-out over 8 bars
(->> (fast 2 (seq :hh))
     (amp (tween :exp 1.0 0.0 8)))

;; S-curve pan sweep over half a bar
(->> (fast 4 (seq :sd))
     (pan (tween :sine -1.0 1.0 0.5)))

;; Different transitions per voice in a stack
(stack
  (->> (seq :bd :_ :bd :_) (amp (tween :linear 0.2 1.0 2)))
  (->> (fast 4 (seq :hh))  (pan (tween :sine -0.8 0.8 1))))
```

### Transitions vs. envelopes

`attack`, `decay`, and `release` shape the amplitude of **individual notes** over milliseconds.
`tween` changes **any parameter** across multiple bars. They operate at different timescales and
complement each other:

```lisp
;; A slow attack on each note, AND a fade-in across all notes
(->> (seq :c4 :e4 :g4)
     (synth :saw)
     (attack 0.3)                     ; each note swells in over 300ms
     (amp (tween :linear 0.0 1.0 4))) ; overall sequence fades in over 4 bars
```

### Signals vs. `tween`

`tween` is a **one-shot ramp** that starts at the moment you evaluate and then holds its
end value. A [signal](#signals--sine-saw-rand-perlin-segment-range) is a **cyclic**
function of the cycle position: it is the same every time the cycle comes round, and the
same on every evaluation. For a repeating 8-cycle sweep use `(slow 8 saw)`:

```lisp
(->> (fast 8 (seq :hh)) (pan (range -1 1 (slow 8 saw))))
```

---

## Tempo control

### `bpm` — beats per minute

Default tempo is **120 BPM** (one cycle = one bar = 4 beats = 2 seconds).

```lisp
(bpm 140)                       ; set tempo to 140 BPM
(bpm 90)                        ; slow it down
(stack (bpm 160) (seq :bd :sd)) ; set tempo and play together
```

`bpm` takes effect at the next bar, even mid-playback: the bars already scheduled (about
0.2 s ahead) keep the old tempo and the next bar starts exactly where the last one ends — no
gap when you slow down, no burst of catch-up bars when you speed up. One cycle = one bar
regardless of BPM. The tap button, MIDI clock sync and the status head's BPM field change the
tempo the same way.

A tempo set outside the buffer — `(bpm …)` or `(tap!)` in the command bar, the **tap** button or
the status head's BPM field — is written back into the code: the number in the first `(bpm …)`
form is replaced (a `(bpm (slider …))` value is clamped to the slider's range), or `(bpm N)` is
inserted as the first line. Each change is one undo step. In a project the first buffer holding a
`(bpm …)` form is edited, otherwise the main buffer. MIDI clock sync does not edit the code.

### `tap!` — tap tempo

Run `(tap!)` repeatedly in the command bar, in time with the beat. After four taps the tempo is
set to the average tap interval. The **tap** button in the header does the same with a click.

```lisp
(tap!)   ; => tap again…
(tap!)
(tap!)
(tap!)   ; => 128.0 BPM
```

### `midi-sync!` — MIDI clock input

Synchronise playback to an incoming MIDI clock signal (24 ppqn):

```lisp
(midi-sync! true)    ; lock to MIDI clock from connected device
(midi-sync! false)   ; stop following; the tempo stays at the last synced value
```

MIDI sync overrides `(bpm ...)` while active. REPuLse listens on all available MIDI inputs
and follows the first one that sends clock pulses. The tempo is the average over one beat
(24 pulses, using the pulses' own timestamps) and is updated at most once per beat, at the
next bar like `(bpm …)`. `(midi-sync! false)` stops following immediately; the tempo stays
where it is. CC mappings (`midi-map`) keep working while synced.

---

## Named tracks

REPuLse supports multiple simultaneous patterns running on independent **tracks**.
Each track has a keyword name and loops independently.

> **Strudel / TidalCycles users:** a REPuLse track is the same concept as an **orbit** in
> Strudel or a `d1`/`d2` connection in TidalCycles — an independent output stream that
> loops its own pattern on every cycle. In REPuLse you give tracks meaningful keyword names
> (`:kick`, `:bass`, `:lead`) rather than numbers.

`track` belongs in the editor buffer. The commands ending in `!` (`mute!`, `solo!`, …) are
typed into the [command bar](#command-bar).

### `track` — start or replace a named track

```lisp
(track :name pattern)
(track :name pattern :mute)        ; trailing flags: :mute and/or :solo
```

```lisp
(track :kick  (seq :bd :_ :bd :_))
(track :snare (seq :_ :sd :_ :sd))
(track :hats  (fast 2 (seq :hh :_)))
```

Evaluating `track` again with the same name replaces that track's pattern without stopping the
others.

Tracks start once the **whole buffer** has evaluated, not at the moment their `track` form is
read. A buffer is applied all-or-nothing: if any form fails, none of its tracks start. This lets
a [`song`](#writing-a-song) at the bottom of the buffer decide which tracks play when; without
a `song`, every track plays (in buffer order) exactly as before.

### What plays is what the code says

After **Alt+Enter** (or the play button, or a slider / inspector edit that re-evaluates), the
tracks that play are **exactly** the tracks your code declares:

- every `(track :name …)` in the project (all buffers),
- plus the anonymous `:_` track when the buffer ends with a bare pattern
  (`(seq :bd :sd)`) or an event map (`(sound :tabla 0)`).

Every other track is **retired**: delete or comment out a `track` line, press Alt+Enter, and it
stops. Retiring is click-free — the track fades out over 30 ms just after the evaluation and its
effects are released afterwards.

```lisp
;; 1. evaluate this — hi-hats play on the anonymous :_ track
(->> (fast 8 (seq :hh)) (lpf (range 400 6000 (slow 4 sine))) (resonance 4))

;; 2. replace the buffer with this and press Alt+Enter — the hi-hats stop, only :d plays
(track :d (->> (seq :bd :sd) (fx :reverb 0.4)))
```

- A bare pattern **no longer stops the named tracks**: `(track :a (seq :bd :sd))` followed by
  `(seq :hh :hh)` plays both `:a` and `:_`, and re-evaluating keeps the cycle position.
- A buffer that declares nothing — only `def`s, `(bpm 120)` or comments — stops everything and
  the output reads `nothing to play`. A trailing `(def x (seq :bd))` binds `x`, it doesn't play it.
- **Errors change nothing.** A reader or evaluation error (an unbalanced paren, a typo like
  `(fsat 2 …)`) retires no track and changes no mute: the set keeps playing.
- **The command bar never reconciles.** `(tracks)`, `(bpm 130)`, `(tap!)`, demos and
  snippets run without touching the running set. Snippet previews are never retired by an
  editor evaluation.
- **`(upd)` / Ctrl+. / F9 reconcile only in a single-buffer project.** There the editor buffer
  is the whole program, so F9 retires what it no longer declares, exactly like Alt+Enter. In a
  multi-buffer project F9 sees only the active buffer, so it only adds and replaces tracks.
- `(stop)` and `(clear! :name)` work as before.

### Mute and solo live in the code

`:mute` and `:solo` are trailing flags of `track`, in any order, each at most once:

```lisp
(track :hats (seq :hh :hh :oh :hh) :mute)   ; silent — keeps its pattern and FX chain
(track :kick (seq :bd :_ :bd :_) :solo)
(track :bass (seq :c2 :_ :g2 :_))           ; silent while any track is soloed
(track :lead (seq :c4 :e4) :solo)           ; several tracks may be soloed at once
```

A track is audible when it is not `:mute` **and** (no track has `:solo`, or it has `:solo`).
`:mute` beats `:solo` on the same track. The anonymous `:_` track has no flags and is silent
while any track is soloed. In a [song](#writing-a-song) a `:mute` track is silent in every
section.

The inspector **M** / **S** buttons (and the track buttons under the editor) edit the code:
**M** adds `:mute` to the track's form or removes it, **S** toggles `:solo` on that track only.
You hear the change immediately, the buffer is re-evaluated 150 ms later, and each click is one
undo step (`Cmd/Ctrl+Z` restores the form). In a multi-buffer project the form is patched in
the buffer that holds it. The `:_` track's buttons are disabled
(`name the track to mute it: (track :name …)`).

**Muted code is greyed out.** Every `(track :name …)` form that does not play right now — its
own `:mute`, or silenced because another track has `:solo` — is drawn faded and grey in the
editor (hover shows `muted — this track does not play`). The grey follows what the scheduler
plays, so it appears when the change is evaluated (a button click re-evaluates by itself),
not while you are still typing `:mute`:

```lisp
(track :drums (seq :bd :sd :bd :sd))
(track :hats  (fast 2 (seq :hh :oh)) :mute)   ; greyed out
(track :bass  (->> (seq :c2 :eb2) (synth :saw)))
```

Because the flags are code, copying the buffer, sharing a `#v3:` link or restoring a snapshot
reproduces exactly what you heard — mutes included.

### `mute!` / `unmute!` / `solo!` — mute and solo from the command bar

```lisp
(mute! :hats)      ; writes :mute into (track :hats …) and re-evaluates
(unmute! :hats)    ; removes :mute again
(solo! :kick)      ; writes :solo into (track :kick …) — other solos stay
```

They are code edits, so they only work from the [command bar](#command-bar). Inside the buffer
they are an error, e.g. `mute! edits the code — write (track :hats … :mute) instead`. A name
without a `(track :name …)` form is an error too: `track :nope is not in the code`. To undo a
solo, remove the `:solo` from the form (or press **S** again).

### `clear!` — remove tracks

```lisp
(clear! :kick)   ; remove the kick track
(clear!)         ; stop everything and remove all tracks
```

### `tracks` — list active tracks

```lisp
(tracks)   ; => (:kick :snare :hats)
```

### Multi-track example

```lisp
(bpm 130)
(track :kick  (seq :bd :_ :bd :_))
(track :snare (seq :_ :sd :_ :sd))
(track :hats  (fast 2 (seq :hh :_)))
(track :bass  (scale :minor :c2 (seq 0 :_ 7 :_ 0 :_ 5 :_)))
```

---

## Song arrangement

`arrange` and `play-scenes` let you compose multi-section pieces that loop automatically.

### `arrange` — section sequence with cycle counts

```lisp
(arrange [[intro  4]    ; intro plays for 4 cycles
          [verse  8]    ; verse plays for 8 cycles
          [chorus 8]])  ; chorus plays for 8 cycles, then loops
```

Each entry is `[pattern cycles]`. After the total duration the arrangement loops.
Durations may be fractional (`3/2`, `1.5`): a section that ends mid-cycle is cut there
and the next one starts at that point. Notes never outlast their section: a note that
would ring past the section's end is shortened to end there, so a pad does not overlap
the next section. A duration of 0 or less is an error
(`arrange: duration must be positive, got 0`).

```lisp
(arrange [[(seq :a) 3/2] [(seq :b) 1/2]])   ; a for 1½ cycles, b for ½, loop every 2
                                            ; ≡ (slow 2 (~ "a@2 a b"))
```

### `play-scenes` — one cycle per section

```lisp
(play-scenes [verse verse chorus bridge chorus])
```

Shorthand where every section plays for exactly 1 cycle. Useful for short, bar-length patterns.

### Parametric sections with maps

```lisp
(def motif-a (seq :bd :_ :bd :_))
(def motif-b (seq :bd :bd :sd :_))

(def make-verse
  (fn [opts]
    (let [dense? (get opts :dense false)]
      (if dense? (stack motif-b hats) (stack motif-a hats)))))

(def verse-1 (make-verse {}))
(def verse-2 (make-verse {:dense true}))

(arrange
  [[intro   4]
   [verse-1 8]
   [chorus  8]
   [verse-2 8]
   [chorus  8]])
```

---

## Writing a song

`arrange` loops forever. A **song** has an end: you define your tracks at the top of the buffer
and put one `song` block at the bottom that names sections, gives each a length in bars and says
which tracks play in it.

```lisp
(track :kick  (seq :bd :_ :bd :_))
(track :snare (seq :_ :sd :_ :sd))
(track :hats  (fast 2 (seq :hh :_)))
(track :bass  (->> (scale :minor :c2 (seq 0 :_ 4 :_)) (synth :saw)))

(song
  (section :intro  4 [:kick :hats])
  (section :verse  8 [:kick :snare :bass])
  (section :chorus 8 :all)
  (section :outro  4 [:hats])
  :end :stop)            ; or :end :loop
```

The output line shows `song: 4 sections · 24 bars · 48.0 s at 120 BPM · :end :stop` (with `· 2 automations · 2 fills` before `:end` when a song has them). The intro
plays kick and hats for 4 bars, the verse adds snare and bass (hats rest), the chorus plays every
track, the outro only the hats — then playback stops and the output shows `song finished`.

### Built-ins

| Built-in | Description |
|---|---|
| `(section name bars tracks)` | A section: a keyword name (unique in the song), a length in whole bars ≥ 1, and the tracks that play — a vector of track names or `:all` (every track defined above the song) |
| `(song section… [:end :stop\|:loop])` | Play the tracks above as a song. `:end :stop` (default) stops 2 s after the last bar so tails ring out; `:end :loop` starts again at bar 0. Returns the song value |
| `(automate track param curve [:bars [a b]] [:op :set\|:mul\|:add])` | Inside a `section`: set one parameter of a track (or `:all`) from a number, a `(ramp …)` or a pattern/signal — see "Automation" |
| `(ramp :linear\|:exp\|:sine from to)` | A curve over the lane's length, for `automate` |
| `(fill track bars pattern\|:_)` | Inside a `section`: replace a track's events in the last `bars` bars — `:_` makes it drop out; see "Fills, drops and risers" |
| `(play-from :section)` / `(play-from bar)` | Start — or, while playing, jump — the song at a section's first bar or at a 0-based bar number. After `(stop)` it restarts the last song |
| `(export :song)` / `(export :song :tail secs)` | Render one pass of the song to WAV offline; add `:realtime` to record it in real time (see below) |

### Rules

- **1 bar = 1 cycle** (4 beats). Bars are numbered from 0, like cycles: the intro above is bars
  0–3, the verse 4–11, the chorus 12–19, the outro 20–23.
- **Tracks above, song below.** `song` checks every track name against the tracks defined above
  it and suggests the closest name for typos (`Unknown track :snar in section :verse — did you
  mean :snare?`). A `track` below the song is an error, and there is at most one `song` per
  buffer.
- **Song time.** Each track is played in song time: bar 12 of the song plays cycle 12 of the
  track's pattern, so `every`, `cat` and `<a b>` line up with the song start — every loop pass
  and the export sound the same.
- **Variants are tracks.** A section only selects tracks. For a different chorus bass, define
  `(track :bass-chorus …)` and list it in the chorus.
- **Mute and solo still win.** `(track :kick … :mute)` silences the kick even in a section that
  lists it; `:solo` works on top of the section selection.

### Automation — `automate` and `ramp`

Sections take extra items after the track list. `automate` writes one parameter of one track
(or `:all`) while the section plays:

```lisp
(track :kick  (seq :bd :bd :bd :bd))
(track :hats  (fast 2 (seq :hh :hh :hh :hh)))
(track :bass  (->> (seq :c2 :_ :c2 :_) (synth :saw)))

(song
  (section :intro 2 [:kick])
  (section :build 4 [:kick :hats :bass]
    (automate :hats :amp (ramp :linear 0 1))          ; fade in over the whole section
    (automate :bass :pan (range -1 1 (slow 4 saw))))  ; follow a signal, section-local
  (section :drop 4 :all))
```

`(automate track param curve [:bars [from to]] [:op :set|:mul|:add])`:

| Curve | Meaning |
|---|---|
| a number | hold that value — `(automate :bass :amp 0.5)` |
| `(ramp :linear from to)` | `from + (to − from)·u` — amp, pan |
| `(ramp :exp from to)` | `from · (to/from)^u`, equal ratio per bar; both values must be > 0 — frequencies, `rate`, `speed` |
| `(ramp :sine from to)` | S-curve, the same shape as `tween :sine` |
| a pattern or signal | sampled at the lane's local time; a non-number sample leaves the parameter alone |

- **Section-local time.** For a lane covering N bars, `u` runs from 0 to 1 over those bars
  and a pattern or signal is sampled at "bars since the lane started". `(slow 4 saw)` in a
  4-bar lane rises exactly once, wherever the section sits in the song. The tracks themselves
  keep playing in song time.
- **`:bars [from to]`** narrows the lane to a bar range of the section (0-based, `to`
  exclusive): `(automate :hats :amp (ramp :linear 0 1) :bars [2 4])` ramps over the last two
  bars of a four-bar section.
- **`:op`** — `:set` (default) replaces the parameter, `:mul` multiplies the event's own value,
  `:add` adds to it. If the event has no numeric value for the parameter, `:mul` and `:add`
  behave like `:set`. Use `:mul` to fade a track that has accents:
  `(automate :hats :amp (ramp :linear 0 1) :op :mul)`.
- **No hold after the lane.** The ramp never reaches `to` inside its lane (`u` stays below 1);
  after the lane the parameter is the track's own value again. To keep a value, add a lane in
  the next section: `(automate :hats :amp 1)`.
- **Order.** Lanes apply in the order written; overlapping lanes on the same track and
  parameter are allowed — with `:set` the later wins, with `:mul` they compound. Rests are
  never automated, and `:all` reaches every track sounding in that bar (muted ones stay silent).
- **Per event, not per sample.** The value is resolved once, at each event's start, in song
  time — so seeking with `play-from`, `:end :loop`, re-evaluating mid-song, `(export :song)`,
  `(export :stems)` and MIDI export all give the same values. A long sustained note keeps the
  value it started with; automation moves *between* events. For a smooth ride inside one
  note use `tween` and the envelope params.
- **`ramp :exp` is a real exponential**, which differs from `tween :exp` (a quadratic
  ease-in).

Any numeric per-event parameter can be automated (`amp`, `pan`, `attack`, `decay`, `release`,
`rate`, `speed`, …), and parameters added by later phases work the same way.

### Fills, drops and risers — `fill`

`(fill track bars pattern)` covers the last `bars` bars of a section: there the track's events
come from `pattern` instead of the track's own pattern. The pattern may be `:_` (silence), a
pattern, or a single value. The track sounds in the fill even if the section's track list does
not include it, `track` must be a track defined above the song (not `:all`), and a section has
at most one fill per track. Automation lanes apply to fill events like any other events.

```lisp
(section :build 4 [:kick :hats :bass]
  (automate :hats :amp (ramp :linear 0 1))
  (fill :snare 1 (fast 4 (seq :sd :sd)))   ; snare roll in the last bar
  (fill :kick 1 :_))                       ; kick drops out in the last bar
```

**Drop.** `(fill :kick 1 :_)` — the kick (or the whole groove, one fill per track) goes silent
for the last bar before the next section.

**Riser.** An ordinary track that no section lists and that only plays through a `fill`,
with an amp ramp:

```lisp
(track :kick  (seq :bd :bd :bd :bd))
(track :riser (->> (fast 8 (seq :c4)) (synth :saw)))   ; listed in no section

(song
  (section :build 4 [:kick]
    (fill :riser 2 (->> (fast 8 (seq :c4)) (synth :saw)))
    (automate :riser :amp (ramp :exp 0.05 1) :bars [2 4]))
  (section :drop 4 :all))
```

### `tween` vs `automate`

`tween` is a one-shot ramp from the moment you evaluate; it restarts on every re-evaluation and
knows nothing about sections — right for free-running live coding and small demos. `automate`
is a function of song time: it follows the section, survives re-evaluation and seeking, and
reaches exports. Inside a song, an `automate` lane on the same parameter overrides a `tween` on
the events it covers.

### Rehearsing — `play-from`

Type these in the command bar:

```lisp
(play-from :chorus)   ; => playing from :chorus (bar 12)
(play-from 20)        ; => playing from bar 20
```

While playing, the jump happens at the next bar boundary. After `(stop)`, `play-from` restarts
the last evaluated song from that bar.

### Re-evaluating mid-song

Re-evaluating the buffer while the song plays keeps the current bar: edit the chorus, press
Alt+Enter, and the new version takes over at the next bar. If you shortened the song so that the
current bar no longer exists, playback continues at the first bar of the (new) last section.

### Song progress in the status head

The status head at the top of the outline column shows a progress bar with one segment per
section; the playing segment is bright and fills bar by bar. Hover it for the current section
and bar, e.g. `▶ chorus · bar 13/24` (`▶ song · starting` until bar 0 begins). **Click a
segment** — or `▶ cue` in a section's inspector — to jump there at the next bar, exactly like
`(play-from :chorus)`. Tracks that rest in the current section show `rests in :outro` in their
inspector and are drawn like muted tracks in the timeline.

### `(export :song)` — render the whole song

```lisp
(export :song)                    ; one pass + 2 s release tail, offline
(export :song :tail 4)            ; with a 4 s tail (0–30 s)
(export :song :realtime)          ; recorded in real time instead
(export :song :tail 4 :realtime)  ; both options, in any order
```

`(export :song)` renders one pass of the song from bar 0 **offline**, faster than real time,
with WASM voices, per-track and global FX — the WAV sounds exactly like playback. Playback is
not interrupted. The output shows `rendering song — 24 bars, 50.0 s offline…`, then
`exported song — 24 bars, 50.0 s (offline) · −14.3 LUFS · TP −1.0 dBTP` (the loudness of the
file), and `repulse-song-24bars.wav` downloads (sample rate of your audio device). A `:loop` song is exported as one pass.

`(export :song :realtime)` restarts the song from bar 0 and records the master output — after
every global effect — in real time, so it takes as long as the song; the status head shows
`● REC 12.0 / 50.0 s`. `(stop)` cancels (`export cancelled`); when it finishes the output shows
`exported song — 24 bars, 50.0 s · −14.3 LUFS · TP −1.0 dBTP`. The offline render falls back to this path (and says so) when
it can't start — see "`export` — render to WAV".

Inside `export`, `:song`, `:stems` and `:realtime` are reserved: tracks with these names can't be
exported by name. `(export :stems)` renders every track to its own WAV — see "`export` — render to WAV".

### `song` vs `arrange`

| | `arrange` / `play-scenes` | `song` |
|---|---|---|
| Sections are | patterns | named lists of tracks |
| Length unit | cycles | bars (= cycles) |
| End | loops forever | stops after the last bar (or `:end :loop`) |
| Rehearsal | — | `(play-from :chorus)` |
| Export | `(export n)` (offline) | `(export :song)` (offline), `(export :song :realtime)` (real time) |

### Errors

```
section :intro: length must be a whole number of bars ≥ 1, got 0
section :build: unexpected argument 7 — after the tracks, sections take (automate …) and (fill …)
ramp: unknown curve :log — use :linear, :exp or :sine
ramp :exp needs both values > 0, got 0 and 1 — use :linear or :sine
automate: :op must be :set, :mul or :add, got :foo
automate: unknown option :foo — expected :bars or :op
automate :hats :amp: expected a number, (ramp …) or a pattern, got "x"
automate :hats :amp: :bars [3 6] is outside section :build (4 bars) — use 0 ≤ from < to ≤ 4
fill: needs one track name, got :all
fill :snare: bars must be a whole number ≥ 1, got 0
fill :snare: 5 bars is longer than section :build (4 bars)
Two fills for :snare in section :build — use one (fill …) per track
Unknown track :hatz in (automate …) in section :build — did you mean :hats?
Unknown track :snar in section :verse — did you mean :snare?
Duplicate section name :verse — section names must be unique in a song
Only one (song …) per buffer
track :x is defined after (song …) — define tracks above the song
song needs at least one (section …)
song: unknown option :foo — expected :end
song: :end must be :stop or :loop, got :fade
Unknown section :chrous — did you mean :chorus?
play-from: bar 30 is outside the song (0–23)
play-from: no song — evaluate a buffer that ends with (song …) first
Error: no song — evaluate a buffer that ends with (song …) first          ; (export :song)
Error: :tail must be a number of seconds between 0 and 30
Error: an export is already running — (stop) cancels it
Error: :realtime only applies to (export :song)
offline render unavailable (<reason>) — capturing in real time instead…   ; notice, not an error
```

---

## Projects & buffers

A song can grow beyond one file. A **project** has one **main buffer** — the song file with the
arrangement at the bottom — and any number of named buffers (drums, bass, chords, …), shown as
tabs above the editor. A single-file song is simply a project that only has `main`.

The main buffer loads the others explicitly at the top with `use`, so "evaluate top to bottom,
define before use" stays true across the whole project:

```lisp
;; buffer "drums"
(track :kick  (seq :bd :_ :bd :_))
(track :snare (seq :_ :sd :_ :sd))

;; buffer "bass"
(track :bass (->> (scale :minor :c2 (seq 0 :_ 4 :_)) (synth :saw)))

;; buffer "main"
(use :drums :bass)          ; evaluates buffers "drums" then "bass" first
(song
  (section :verse 8 [:kick :snare :bass])
  (section :chorus 8 :all))
```

### Tabs

| Action | How |
|---|---|
| New buffer | `+` — a name field opens in the tab bar (proposed: the first free `buffer-N`). **Enter** creates the buffer, which starts empty and becomes active; **Esc** or clicking elsewhere cancels |
| Switch | click a tab |
| Rename | double-click a tab, edit the name, **Enter**. `(use :old)` references are **not** rewritten |
| Delete | `×` on the tab turns into `delete?` — click again within 3 s. The main buffer (bold tab) can't be deleted |
| Export | `export` — downloads the whole project as `<main>.repulse` |
| Import | `import` — loads a `.repulse` file and replaces the current project (asks first; does not evaluate or stop playback) |

Buffer names use `a-z`, `0-9` and `-`, start with a letter, are at most 32 characters long and
unique; a project has at most 32 buffers. Each buffer keeps its own undo history.

None of these actions open a browser pop-up, so playback keeps running while you use them.
REPuLse's own confirmations (import, history, snippets, plugin loading) are in-page dialogs for
the same reason: **Enter** confirms (or activates the focused button — Enter on **Cancel**
cancels), **Esc** cancels, **Tab** stays inside the dialog.

### `use`

| Built-in | Description |
|---|---|
| `(use :buffer …)` | Evaluate the named buffers, in argument order, before continuing. Returns `=> used :drums :bass` |

- **Alt+Enter in any tab evaluates the whole project, starting from `main`.** So do the play
  button and the inspector sliders. There is no "evaluate only this buffer" key.
- `use` is depth-first: a used buffer may itself `use` other buffers. Each buffer runs **at most
  once per evaluation** — a second `(use :kit)` is skipped.
- All buffers share **one environment**: defs and tracks from used buffers are visible
  unqualified (`kick`, not `drums/kick`).
- Track names must be unique across the whole project.
- Only `main`'s last form decides what plays (a song, a pattern, …); the value of the last form
  in a used buffer is ignored.
- A cycle (`drums` uses `bass`, `bass` uses `drums`) is an error naming the cycle.
- An error inside a used buffer switches to that buffer's tab and underlines the spot; the
  output reads `Error in :drums: …`.

### Navigation

Outline and go-to-definition (F12 / Cmd/Ctrl-click) work in every buffer. A name is looked up in
the active buffer first; otherwise the other buffers are searched in tab order. Cmd/Ctrl-click on
`kick` in `main` jumps into `drums`, and **Shift+F12** switches back.

### What stays single-buffer

- The command bar, `(upd)` / Ctrl+. / F9, demos, `load-gist` and the AI assistant work on the
  **active buffer only**, and `use` does not work there.
- Snippets: inserting or submitting a snippet uses the active buffer's text.
- Sliders patch the active buffer's text. A parameter of a track defined in another buffer is
  applied live but not written back into that buffer.

### Errors

```
Circular use: main → drums → bass → drums
Unknown buffer :drumz — did you mean :drums?
Unknown buffer :zzz
use needs at least one buffer name, e.g. (use :drums)
use expects buffer names as keywords, e.g. (use :drums) — got "drums"
use only works when the project is evaluated (Alt+Enter in the editor)
Duplicate track name :kick — already defined in buffer :drums; track names must be unique across the project
Error in :drums: Undefined symbol: qqqqqqqq
```

Buffer tab errors:

```
Error: invalid buffer name "Drums!" — use a-z, 0-9 and -, starting with a letter (max 32)
Error: a buffer named "drums" already exists
Error: the main buffer can't be deleted
Error: too many buffers (max 32)
```

---

## Effect plugins

REPuLse has a built-in effect chain between the synthesis engine and the audio output.
Twenty-three effects are loaded automatically at startup. All of them except the master
`compressor` are silent/inactive until the code names them. Control them with the `fx` built-in.

### `fx` — effect control

```lisp
; Set wet mix (positional — shorthand)
(fx :reverb 0.4)           ; reverb wet = 0.4
(fx :delay 0.5)            ; delay wet = 0.5

; Set named parameters
(fx :reverb :wet 0.4 :dry 0.9)
(fx :delay  :wet 0.5 :time 0.25 :feedback 0.4)
(fx :filter :freq 800 :q 2)

; Bypass (mute) an effect
(fx :off :reverb)          ; bypass reverb — dry signal passes unchanged
(fx :on  :reverb)          ; un-bypass reverb

; Remove an effect from the chain
(fx :remove :delay)
```

A positional value and named parameters can be combined, at top level as inside a track:
`(fx :reverb 0.4 :dry 1)` sets both. Rationals such as `3/16` and keywords such as `:hall`
work for every parameter of the effects listed below.

**Unknown parameters and values are reported.** The effects added or changed in Phase FX1
(`eq`, `limiter`, `gate`, `filter`, `reverb`, `delay`, `flanger`, `vibrato`, `auto-pan`,
`ring-mod`, `width`) know their parameters. A wrong name or value is not sent; the output line
ends with a warning and the editor underlines the parameter:

```
(fx :reverb :room 0.8)
  → Warning: fx :reverb has no parameter :room — parameters: wet, dry, type, decay, size, damp, predelay
(fx :reverb :type :cathedral :wet 0.4)
  → Warning: fx :reverb :type has no value :cathedral — values: classic, room, hall, plate, spring, gated, reverse
(fx :eq 3)
  → Warning: fx :eq takes no positional value — parameters: low, low-freq, mid, mid-freq, mid-q, mid2, mid2-freq, mid2-q, high, high-freq
(fx :delay :time :fast)
  → Warning: fx :delay :time expects a number — got :fast
(fx :limiter)
  → Warning: fx :limiter needs a parameter — parameters: ceiling, release
```

Effect names themselves are not checked (effects load asynchronously at startup):
`(fx :flangr 0.5)` stays silent.

### `master` — the global chain in one block

```lisp
(master
  (fx :delay  :time 0.375 :feedback 0.4)
  (fx :reverb 0.3))
```

`master` groups the global `(fx …)` forms of a buffer. Each `(fx …)` inside runs exactly like
the same form at top level, in source order. Rules:

- After the options `:gain` and `:limiter` (see [Loudness & monitoring](#loudness--monitoring)),
  only `(fx …)` forms may appear inside. Anything else is an error:
  `master only takes (fx …) forms — got (seq :bd)`. A per-track `(fx … pat)` is rejected too
  (put it in the track's `->>` chain instead). `(master)` is allowed and means "all defaults".
- One `master` per buffer — and per project: a second one is an error
  (`Only one (master …) per buffer …`, or `… per project — already defined in buffer :name`).
  None of the second block's effects are applied.
- Top-level `(fx …)` keeps working. A buffer with both runs everything in source order and logs a
  one-time console hint suggesting you move them into `master`.
- `master` does not change the signal order, which stays the built-in
  [Effect chain order](#effect-chain-order).
- The outline shows the block as a `master fx N` group; selecting it opens its effects in the
  inspector, and the sliders rewrite the literal inside that `(fx …)`.
- `(master …)` evaluates to `master: <n> fx` in the output, plus the options that differ from
  the default (`master: 1 fx · gain +3 dB`, `master: 0 fx · limiter off`). After a `(song …)` the song summary
  is shown as usual.

### Per-track effects

Route a track through its own private effect chain by placing `fx` inside the `->>` pipeline:

```lisp
(track :kick
  (->> (seq :bd :_ :bd :_)
       (fx :filter 1000)))              ; kick only goes through lowpass

(track :lead
  (->> (scale :minor :c3 (seq 0 2 4 7))
       (decay 1.0)
       (fx :reverb 0.4)))              ; lead gets its own reverb

;; Multiple effects on one track
(track :bass
  (->> (seq :c2 :_ :eb2 :_)
       (fx :filter 600)
       (fx :distort :drive 6 :asym 0.4 :tone 1800)))

;; Full amp chain on one track
(track :guitar
  (->> (seq :e2 :_ :e2 :g2)
       (synth :saw)
       (fx :amp-sim :gain 30 :stages 3 :tonestack :mid-scoop)
       (fx :cab :ir :4x12)))

;; Named params work the same as global fx
(track :snare
  (->> (seq :_ :sd :_ :sd)
       (fx :delay :wet 0.3 :time 0.25 :feedback 0.4)))
```

To remove a per-track effect, re-evaluate the `track` form without the `(fx ...)` line.

> **Note:** `fx` must come **after** all pattern transformations (`amp`, `decay`, `pan`, etc.) in the `->>` chain — it annotates the final pattern for audio routing.

> **Warning:** `fx` **must** be inside a `->>` pipeline to act as a per-track effect. Writing it as a bare argument — `(track :k (fx :reverb 0.3) (seq :bd :sd))` — will instead modify the **global** effect chain, not the track's private chain.

### Mixing

EQ the tracks that clash, then EQ and limit the sum on the master:

```lisp
(bpm 120)
(track :kick  (seq :bd :_ :bd :_))
(track :bass  (->> (seq :c2 :_ :eb2 :_) (synth :saw)
                   (fx :eq :low 3 :low-freq 80 :mid -4 :mid-freq 400 :mid-q 1.5)))
(track :hats  (->> (fast 8 (seq :hh)) (fx :eq :low -12 :low-freq 400 :high 2)))
(track :snare (->> (seq :_ :sd :_ :sd) (fx :gate :threshold -35 :release 0.08)))
(master
  (fx :eq :high 2 :high-freq 8000)
  (fx :limiter -1))
```

The `(fx :limiter …)` effect is off until you name it. Put it on the master, where it is always last in the
chain: no output sample then exceeds its ceiling, however loud the tracks get. It delays the
signal by 5 ms; on the master that is inaudible, on a single track it moves that track 5 ms late
against the others.

Since FX1 the synthesis engine no longer clips its output at ±1 (it keeps a ±8 safety bound),
so a hot synth mix reaches the master chain unclipped. The output stage behind the master chain
catches what is too loud, in playback and in mixdown exports. Only with `(master :limiter false)`
are overs clipped, by the audio output and at ±1 in the WAV. Stems are not limited either.

### Loudness & monitoring

Every mix ends in a fixed **output stage**:

```
tracks → (master (fx …) …) → make-up gain → true-peak limiter → recorder, meter → volume → speakers
                              +9 dB, :gain    −1 dBTP            exports read here  (volume …)
```

- **Make-up gain** (+9 dB) brings a typical patch to about −14 LUFS, the level YouTube and Spotify
  normalise to, so REPuLse is as loud as what you heard before you opened it. *LUFS* is loudness as
  the ear judges it, averaged over time; −14 is louder than −20. The gain is fixed: it never moves
  with the music.
- **The limiter** is always on and keeps the *true peak* (the level between the samples, as a
  converter rebuilds it) at or below −1 dBTP. A mix that stays below that passes unchanged. The
  stage delays the output by about 5 ms; exports are trimmed, so they line up with their stems.
- Until the limiter has loaded, and if it can't be loaded, there is no make-up gain either.

| Form | What it does | Range, default |
|---|---|---|
| `(master :gain dB …)` | Level into the limiter, on top of the make-up gain: more is louder and denser, less keeps more dynamics | −24…12, `0` |
| `(master :limiter false …)` | Raw output: no make-up gain, no limiter, overs clip. `:gain` is then relative to unity | `true` |
| `(volume dB)` | How loud *this browser* plays | −60…0, `0` |
| `(volume)` | Returns the current volume, `volume: -12 dB` | |

```lisp
(master :gain 3 (fx :reverb 0.2))   ; mix 3 dB hotter into the same ceiling
(master :gain -6)                   ; quieter, more dynamics
(master :gain (slider 0 -12 6))     ; set it by ear
(master :limiter false)             ; raw mix, e.g. for mastering in a DAW
(volume -12)                        ; listen quieter; exports and the meter do not change
```

- `:gain` and `:limiter` come before the `(fx …)` forms. They belong to the code: an evaluation
  without them is back at the defaults. A value outside the range is clamped with a warning; an
  unknown option warns `master has no option :loud — options: :gain, :limiter`.
- `:gain` moves the level *into* the limiter. When drums already push it, 6 dB less gain lowers the
  loudness by less than 6 LU.
- `(volume …)` belongs to your room, not to the piece: it is stored per browser, survives a reload
  and is not part of the project, a share link or an export.
- **The meter** in the status head shows short-term loudness and true peak
  (`−14.2 LUFS · TP −1.0`); the message of a mixdown export ends with the integrated loudness and
  true peak of the file. With `(master :limiter false)` a true peak above 0 tells you by how much
  the WAV clips.
- `(export :stems)` is **unmastered**: no master effects, no make-up gain, no limiter.
- The `(fx :limiter …)` effect is something else: a creative limiter you place yourself, before
  this stage.

### Built-in effects

#### `reverb` — convolution reverb

Stereo convolution reverb with seven generated room types. The impulse response is
regenerated (debounced, cached and crossfaded) when `type`, `decay`, `size` or `damp` change,
so changing them while it plays does not cut the tail.

| Parameter | Key | Default | Range |
|-----------|-----|---------|-------|
| Wet mix   | `wet` / positional | `0` | 0–1 |
| Dry level | `dry` | `0.8` | 0–1 |
| Type      | `type` | `:classic` | `:classic` `:room` `:hall` `:plate` `:spring` `:gated` `:reverse` |
| Decay     | `decay` | per type | 0.1–10 s — see the type table |
| Size      | `size` | per type | 0–1: spacing of the first reflections and build-up time |
| Damping   | `damp` | per type | 0–1: how fast the highs die away (0 = not at all) |
| Pre-delay | `predelay` | `0` | 0–0.25 s: gap before the reverb starts |

| Type | `decay` means | default `decay` | default `size` | default `damp` |
|---|---|---|---|---|
| `classic` | length of the response (the reverb before FX1) | 2.5 | — | 0 |
| `room` | reverberation time | 0.6 | 0.3 | 0.5 |
| `hall` | reverberation time | 3.0 | 0.8 | 0.35 |
| `plate` | reverberation time | 1.8 | — | 0.2 |
| `spring` | reverberation time; `size` = echo spacing | 2.0 | 0.5 | 0 |
| `gated` | gate time: the tail stops abruptly after it | 0.3 | — | 0.2 |
| `reverse` | swell length: the reverb rises and stops | 1.0 | — | 0.2 |

Parameters you don't set follow the type. For `room`, `hall` and `plate`, `decay` is the
reverberation time of the low end; strong damping makes the full-band tail a little shorter.

```lisp
(fx :reverb 0.4)                                          ; the classic reverb, wet 0.4
(fx :reverb :type :hall :decay 3.5 :damp 0.4 :predelay 0.02 :wet 0.3)
(track :snare (->> (seq :_ :sd :_ :sd) (fx :reverb :type :gated :decay 0.4 :wet 0.6)))
(track :snare (->> (seq :_ :sd :_ :sd) (fx :reverb :type :reverse :decay 0.8 :wet 0.5)))
```

The size parameter is `size`; `room` is not a reverb parameter (it is the per-event send
level, see [Sends & orbits](#sends--orbits)).

#### `delay` — tape delay

Stereo feedback delay with tempo sync, three modes, multi-tap and filters in the repeats.

| Parameter | Key | Default | Description |
|-----------|-----|---------|-------------|
| Wet mix   | `wet` / positional | `0` | Echo level |
| Delay time | `time` | `0.375` s | Delay in seconds (0.001–4) |
| Sync      | `sync` | unset | Delay time in cycles, e.g. `3/16`; wins over `time` while set |
| Feedback  | `feedback` | `0.35` | Repeat amount (0–0.95) |
| Mode      | `mode` | `:stereo` | `:stereo` (each side echoes on its own side), `:mono` (centred echoes), `:ping-pong` (echoes alternate left, right, left …) |
| Taps      | `taps` | unset | Up to 4 positions in cycles; wins over `time` and `sync`. The longest tap feeds back, so the whole pattern repeats |
| Low cut   | `lowcut` | `20` Hz (off) | High-pass in the repeats (20–2000 Hz) |
| High cut  | `highcut` | `20000` Hz (off) | Low-pass in the repeats (500–20000 Hz): each repeat gets darker |

```lisp
(fx :delay 0.4)                                            ; wet 0.4, 375 ms
(fx :delay :wet 0.4 :time 0.25 :feedback 0.5)              ; time in seconds
(fx :delay :sync 3/16 :mode :ping-pong :feedback 0.5 :wet 0.35)
(fx :delay :taps [1/8 3/8] :feedback 0 :wet 0.6)          ; two echoes per hit
(fx :delay :time 0.3 :feedback 0.7 :highcut 1500 :wet 0.4) ; dub-style darkening repeats
```

- **The positional value is the wet level** (since FX1). Before FX1 `(fx :delay 0.25)` set the
  time and was silent on its own; a session that used it for the time now writes
  `(fx :delay :time 0.25 …)` (or `:sync`).
- **Sync follows the tempo.** With `:sync` (or `:taps`) a BPM change moves the echoes to the new
  grid: the delay time glides there over 50 ms, which bends the repeats briefly, as on a tape
  delay. At 120 BPM `:sync 3/16` is 375 ms, at 90 BPM 500 ms.
- **Always write taps as a vector**: `:taps [1/8]`. A bare `:taps 1/8` reads as the two taps 1
  and 8.
- Changing `mode`, `taps` or switching the cuts on or off rebuilds the delay and may click.
- Times longer than 4 s are clamped to 4 s.

#### `filter` — biquad filter

A `BiquadFilterNode` with configurable type, cutoff, resonance and gain.

| Parameter | Key | Default | Description |
|-----------|-----|---------|-------------|
| Cutoff freq | `freq` / positional | `20000` Hz | Filter cutoff or centre (20–20000; 20000 = fully open) |
| Resonance   | `q`   | `1.0` | Q / resonance (0.001–30) |
| Filter type | `type` | `:lowpass` | `:lowpass` `:highpass` `:bandpass` `:notch` `:lowshelf` `:highshelf` `:peaking` `:allpass` (keyword or string) |
| Gain        | `gain` | `0` dB | −24…24 dB, for `:lowshelf`, `:highshelf` and `:peaking` |

```lisp
(fx :filter 800)                              ; lowpass at 800 Hz
(fx :filter :freq 1200 :q 4)                 ; resonant lowpass
(fx :filter :freq 500 :type :highpass)       ; highpass
(fx :filter :type :peaking :freq 3000 :gain 12 :q 2)   ; nasal boost
```

`(fx :off :filter)` is an exact bypass for every type (before FX1 a bypassed high-pass was
close to silent).

#### `eq` — parametric EQ

Low shelf, two peaking bands and a high shelf. Flat (an exact identity) at its defaults. No
positional value.

| Parameter | Key | Default | Range |
|-----------|-----|---------|-------|
| Low shelf gain | `low` | `0` dB | −24…24 dB |
| Low shelf corner | `low-freq` | `100` Hz | 20–1000 Hz |
| Mid band gain | `mid` | `0` dB | −24…24 dB |
| Mid band centre | `mid-freq` | `1000` Hz | 100–8000 Hz |
| Mid band Q | `mid-q` | `1` | 0.1–10 |
| Second mid gain | `mid2` | `0` dB | −24…24 dB |
| Second mid centre | `mid2-freq` | `3000` Hz | 200–16000 Hz |
| Second mid Q | `mid2-q` | `1` | 0.1–10 |
| High shelf gain | `high` | `0` dB | −24…24 dB |
| High shelf corner | `high-freq` | `8000` Hz | 1000–20000 Hz |

A shelf reaches half its gain at its corner frequency and the full gain about two octaves
beyond it.

```lisp
(track :bass (->> (seq :c2 :_ :eb2 :_) (synth :saw) (fx :eq :low 9 :low-freq 120)))
(track :bass (->> (seq :c2 :_ :eb2 :_) (synth :saw) (fx :eq :mid -12 :mid-freq 800 :mid-q 2)))
(master (fx :eq :high 2 :high-freq 8000))
```

#### `limiter` — look-ahead peak limiter

No output sample exceeds the ceiling. Inactive until named (it is not on by default).

| Parameter | Key | Default | Range |
|-----------|-----|---------|-------|
| Ceiling | `ceiling` / positional | `-1` dBFS | −24…0 dBFS |
| Release | `release` | `0.1` s | 0.01–1 s: time to recover after a peak |

```lisp
(master (fx :limiter -1))
(master (fx :limiter :ceiling -3 :release 0.05))
```

The limiter looks 5 ms ahead, so it delays the signal by 5 ms. It is always last in the chain.
The ceiling applies to sample values, not to inter-sample (true) peaks.

#### `gate` — noise gate

Opens above the threshold, stays open for `hold` after the level drops, then closes. No
latency. Inactive until named.

| Parameter | Key | Default | Range |
|-----------|-----|---------|-------|
| Threshold | `threshold` / positional | `-40` dBFS | −80…0 dBFS |
| Attack | `attack` | `0.001` s | 0.0001–0.1 s: opening time |
| Hold | `hold` | `0.05` s | 0–2 s |
| Release | `release` | `0.1` s | 0.005–2 s: closing time |
| Range | `range` | `-80` dB | −80…0 dB: gain while closed (−80 ≈ silent; −12 makes it an expander) |

```lisp
(track :snare (->> (seq :_ :sd :_ :sd) (fx :gate :threshold -35 :release 0.08)))
(track :snare (->> (seq :_ :sd :_ :sd) (fx :reverb 0.6) (fx :gate :threshold -30 :release 0.05)))
```

The gate sits before the other effects in the master chain; per track it is where you write it,
so a gate after a reverb cuts the reverb tail.

#### `compressor` — dynamics compressor

A `DynamicsCompressorNode` with full dry/wet control.

| Parameter | Key | Default | Description |
|-----------|-----|---------|-------------|
| Wet mix   | `wet` / positional | `1.0` | Compressed signal level |
| Threshold | `threshold` | `-24` dB | Level above which compression starts |
| Ratio     | `ratio` | `4` | Compression ratio |
| Attack    | `attack` | `0.003` s | |
| Release   | `release` | `0.25` s | |
| Knee      | `knee` | `10` dB | Soft-knee width |

```lisp
(fx :compressor 0.8)
(fx :compressor :threshold -18 :ratio 6)
```

#### `dattorro-reverb` — Dattorro plate reverb

A high-quality plate reverb implemented as an AudioWorkletProcessor, based on the
algorithm published by Jon Dattorro (AES 1997). Uses a network of all-pass filters,
delay lines, and LFO modulation for a lush, shimmer-free tail.

| Parameter | Key | Default | Description |
|-----------|-----|---------|-------------|
| Wet mix   | `wet` / positional | `0.0` | Reverb return level |
| Decay     | `decay` | `0.5` | Tail length (0 = dead, 0.99 = very long) |
| Damping   | `damping` | `0.0005` | High-frequency absorption (0 = bright, 0.9 = dark) |
| Bandwidth | `bandwidth` | `0.9999` | Input high-frequency rolloff |
| Pre-delay | `predelay` | `0.0` s | Delay before the reverb begins (0–0.5 s) |

```lisp
(fx :dattorro-reverb 0.5)
(fx :dattorro-reverb :wet 0.5 :decay 0.8 :damping 0.2)
(fx :dattorro-reverb :predelay 0.02)   ; 20 ms pre-delay
```

Note: the worklet loads asynchronously. Reverb becomes active a few milliseconds
after startup — this is inaudible in practice.

#### `chorus` — stereo chorus

Two LFO-modulated delay lines creating stereo width and shimmer.

| Parameter | Key | Default | Range |
|-----------|-----|---------|-------|
| Wet mix   | `wet` / positional | `0.0` | 0–1 |
| Rate      | `rate` | `1.5` Hz | 0.1–8 Hz |
| Depth     | `depth` | `0.003` s | 0–0.02 s |
| Delay     | `delay` | `0.025` s | 0.005–0.05 s |

```lisp
(fx :chorus 0.5)
(fx :chorus :wet 0.5 :rate 2)
```

#### `phaser` — phase shifter

All-pass filter chain swept by an LFO for classic swirling effect.

| Parameter | Key | Default | Range |
|-----------|-----|---------|-------|
| Wet mix   | `wet` / positional | `0.0` | 0–1 |
| Rate      | `rate` | `0.5` Hz | 0.01–8 Hz |
| Depth     | `depth` | `0.7` | 0–1 |
| Base freq | `freq` | `1000` Hz | 100–8000 Hz |

```lisp
(fx :phaser 0.6)
(fx :phaser :rate 0.8 :depth 0.9)
```

#### `tremolo` — amplitude tremolo

Amplitude modulation at low frequencies — the sound pulses rhythmically.

| Parameter | Key | Default | Range |
|-----------|-----|---------|-------|
| Depth     | `depth` / positional | `0.0` | 0–1 |
| Rate      | `rate` | `4.0` Hz | 0.1–20 Hz |
| Shape     | `shape` | `"sine"` | `"sine"` `"square"` `"sawtooth"` |

```lisp
(fx :tremolo 0.8)
(fx :tremolo :depth 0.8 :rate 6)
(fx :tremolo :shape "square")
```

#### `flanger` — flanger

A short modulated delay with feedback: the "jet" sweep. The dry signal stays at 1; `wet`
adds the delayed signal (as in `chorus`).

| Parameter | Key | Default | Range |
|-----------|-----|---------|-------|
| Wet mix | `wet` / positional | `0` | 0–1 |
| Rate | `rate` | `0.25` Hz | 0.01–10 Hz: sweep speed |
| Depth | `depth` | `0.7` | 0–1: the delay moves between `delay·(1 − depth)` and `delay·(1 + depth)` |
| Delay | `delay` | `0.002` s | 0.0005–0.010 s: centre delay |
| Feedback | `feedback` | `0` | −0.95…0.95: resonance; negative values invert the comb |

```lisp
(track :pad (->> (seq :c3 :g3) (synth :saw) (fx :flanger :rate 0.25 :depth 0.7 :feedback 0.6 :wet 0.8)))
```

#### `vibrato` — pitch vibrato

Wobbles the pitch of the whole track. Fully wet while active; inactive until named.

| Parameter | Key | Default | Range |
|-----------|-----|---------|-------|
| Depth | `depth` / positional | `20` cents | 0–100 cents up and down |
| Rate | `rate` | `5` Hz | 0.5–20 Hz |

```lisp
(track :lead (->> (seq :a4) (synth :saw) (fx :vibrato :rate 5 :depth 50)))
```

For a per-note vibrato use the per-event `vib` parameter instead.

#### `overdrive` — soft-clip distortion

Waveshaper saturation with a tone control.

| Parameter | Key | Default | Range |
|-----------|-----|---------|-------|
| Drive     | `drive` / positional | `0.0` | 0–1 |
| Tone      | `tone` | `20000` Hz | 500–12000 Hz |
| Wet mix   | `wet` | `0.0` | 0–1 |

```lisp
(fx :overdrive 0.7)
(fx :overdrive :drive 0.8 :tone 4000)
```

#### `distort` — soft clipping waveshaper

Musical soft clipping with selectable curves, gain compensation, half-wave asymmetry,
a DC blocker, post-filter tone control, and a full dry/wet blend.

| Parameter | Key | Default | Range |
|-----------|-----|---------|-------|
| Drive     | `drive` / positional | `4.0` | 1–100 |
| Tone      | `tone` | `3000` Hz | 200–20000 Hz |
| Mix       | `mix` | `1.0` | 0–1 |
| Asymmetry | `asym` | `0.0` | -1–1 |
| Algorithm | `algo` | `:tanh` | `:tanh` `:sigmoid` `:atan` |
| Oversample | `oversample` | `1` | 1, 2, 4 |

```lisp
(fx :distort)
(fx :distort :drive 8)
(fx :distort :drive 6 :asym 0.4 :tone 2500)
(fx :distort :drive 25 :asym 0.8 :oversample 4)
(fx :distort :drive 6 :tone 1800 :algo :atan)
(fx :distort :drive 2 :tone 1500 :mix 0.6 :algo :sigmoid)
```

#### `amp-sim` — multi-stage amp simulation

Cascaded tube preamp stages with inter-stage filtering, a 3-band tone stack with presets,
and power supply sag simulation.

| Parameter | Key | Default | Description |
|-----------|-----|---------|-------------|
| Gain      | `gain` / positional | `8.0` | Total preamp gain (1.0–100.0) |
| Stages    | `stages` | `3` | Number of gain stages (1–4) |
| Tone      | `tone` | `4000` Hz | Post-amp lowpass cutoff (200–20000 Hz) |
| Tonestack | `tonestack` | `:neutral` | `:neutral` `:bright` `:dark` `:mid-scoop` `:mid-hump` |
| Sag       | `sag` | `0.0` | Power supply sag / transient compression (0–1) |
| Mix       | `mix` | `1.0` | Dry/wet blend (0–1) |
| Oversample | `oversample` | `1` | 1, 2, 4 |

```lisp
(fx :amp-sim)
(fx :amp-sim :gain 12 :stages 2)
(fx :amp-sim :gain 60 :stages 4 :tonestack :mid-scoop :sag 0.3)
(fx :amp-sim :gain 6 :stages 2 :tonestack :bright :oversample 2)
```

#### `waveshape` — arbitrary waveshaper LUT

Arbitrary transfer-function distortion via a user-defined curve or built-in generator.
Uses the Web Audio `WaveShaperNode`.

| Parameter | Key | Default | Description |
|-----------|-----|---------|-------------|
| Curve     | `curve` / positional | `identity` | `Float32Array` or list of floats |
| Drive     | `drive` | `1.0` | Pre-shaper gain (1.0–20.0) |
| Tone      | `tone` | `20000` Hz | Post-shaper lowpass cutoff |
| Mix       | `mix` | `1.0` | Dry/wet blend (0–1) |

```lisp
;; Chebyshev 2nd harmonic (adds an octave above)
(->> (seq :c3 :e3 :g3) (synth :sin)
     (fx :waveshape :curve (chebyshev 2) :drive 3))

;; Wavefolding
(->> (seq :c2 :_ :g2 :_) (synth :sin)
     (fx :waveshape :curve (fold) :drive 8))

;; 4-bit quantization
(->> (fast 2 (seq :c4 :e4 :g4 :c5)) (synth :saw)
     (fx :waveshape :curve (bitcrush 4) :mix 0.7))

;; Custom curve
(->> (seq :c3 :g3) (synth :sin)
     (fx :waveshape :curve [-1.0 -0.5 0 0.8 1.0] :drive 2))
```

#### `cab` — speaker cabinet simulation

Convolution-based speaker cabinet coloration using short procedurally generated impulse
responses. Use it after `amp-sim`, `distort`, or `waveshape` to roll off harsh highs and
add cabinet resonance.

| Parameter | Key | Default | Description |
|-----------|-----|---------|-------------|
| IR        | `ir` | `:1x12` | `:1x12` tight/clear, `:2x12` balanced, `:4x12` heavy/dark, `:di` dry passthrough |
| Mix       | `mix` / positional | `1.0` once activated | Dry/wet blend (0–1) |

```lisp
;; Classic amp + cab chain
(->> (seq :e2 :_ :e2 :g2)
     (synth :saw)
     (fx :amp-sim :gain 12 :stages 3 :tonestack :bright)
     (fx :cab :ir :2x12))

;; Heavy metal
(->> (seq :c1 :_ :c1 :_ :c1 :_)
     (synth :square)
     (fx :amp-sim :gain 80 :stages 4 :tonestack :mid-scoop)
     (fx :cab :ir :4x12))

;; A/B: cab vs. no cab
(def no-cab
  (->> (seq :c2 :e2 :g2)
       (synth :saw)
       (fx :distort :drive 10)))

(def with-cab
  (->> (seq :c2 :e2 :g2)
       (synth :saw)
       (fx :distort :drive 10)
       (fx :cab :ir :1x12)))

;; Direct signal passthrough for A/B comparison
(->> (seq :c2 :e2)
     (synth :saw)
     (fx :distort :drive 8)
     (fx :cab :ir :di))
```

#### `bitcrusher` — lo-fi bit/sample-rate reduction

Reduces bit depth and sample rate for crunchy, glitchy textures. Uses an AudioWorklet.

| Parameter | Key | Default | Range |
|-----------|-----|---------|-------|
| Bits      | `bits` / positional | `16` | 1–16 |
| Rate      | `rate` | `1.0` | 0.01–1.0 |
| Wet mix   | `wet` | `0.0` | 0–1 |

```lisp
(fx :bitcrusher 0.8)
(fx :bitcrusher :bits 6)
(fx :bitcrusher :bits 4 :rate 0.25)
```

#### `sidechain` — pattern-aware gain ducking

Ducks the master volume every time a chosen event fires. Unlike a compressor, this uses
the scheduler's pre-known event schedule to drive Web Audio gain automation directly —
so the duck is perfectly in time regardless of BPM, with zero look-ahead latency.

| Parameter | Key | Default | Description |
|-----------|-----|---------|-------------|
| Trigger   | `trigger` | `"bd"` | Event name that causes ducking (e.g. `"bd"`, `"sd"`) |
| Amount    | `amount` / positional | `0.8` | Duck depth — 0.0 = no duck, 1.0 = full silence |
| Release   | `release` | `0.1` s | Seconds to ramp back to unity after each duck |

```lisp
;; Duck the master bus on every kick hit
(track :kick (seq :bd :_ :bd :_))
(track :pad  (slow 2 (seq :c3 :eb3 :g3)))
(fx :sidechain :trigger :bd :amount 0.8 :release 0.15)

;; Positional shorthand — sets amount
(fx :sidechain 0.6)

;; Sidechain on snare instead
(fx :sidechain :trigger :sd :amount 0.5 :release 0.2)

;; Bypass / remove
(fx :off :sidechain)
(fx :remove :sidechain)
```

> **How it works:** On each scheduled event whose name matches `trigger`, the plugin
> instantly drops the master gain to `1 - amount` and ramps it linearly back to `1.0`
> over `release` seconds. The automation is written directly onto the Web Audio gain
> parameter, so it is sample-accurate.

#### `auto-pan` — equal-power auto-pan

Moves the sound between left and right at constant power (no level dip in the middle).
Inactive until named.

| Parameter | Key | Default | Range |
|-----------|-----|---------|-------|
| Depth | `depth` / positional | `1` | 0–1 (1 = fully left to fully right) |
| Rate | `rate` | `1` Hz | 0.01–20 sweeps per second |
| Sync | `sync` | unset | Length of one sweep in cycles; wins over `rate` while set and locks to the cycle grid |
| Shape | `shape` | `:sine` | `:sine` `:tri` `:square` |

```lisp
(track :hats (->> (fast 8 (seq :hh)) (fx :auto-pan :sync 1)))    ; centre → right → centre → left, once per cycle
(track :hats (->> (fast 8 (seq :hh)) (fx :auto-pan :rate 0.5 :shape :tri)))
```

Each sweep starts in the centre moving right. A synced auto-pan follows BPM changes: it
restarts on the next sweep boundary of the new grid.

#### `ring-mod` — ring modulator

Multiplies the signal by a carrier: metallic, bell-like sum and difference tones.

| Parameter | Key | Default | Range |
|-----------|-----|---------|-------|
| Mix | `mix` / positional | `0` | 0–1: crossfade from dry to modulated |
| Frequency | `freq` | `440` Hz | 0.1–5000 Hz |
| Shape | `shape` | `:sine` | `:sine` `:tri` `:square` `:saw` |

```lisp
(track :lead (->> (seq :a4 :e4) (synth :saw) (fx :ring-mod :freq 220 :mix 1)))
```

#### `width` — stereo width

Scales the side (L − R) signal: 0 = mono, 1 = unchanged, 2 = side level doubled. `haas`
delays the right channel and widens mono material.

| Parameter | Key | Default | Range |
|-----------|-----|---------|-------|
| Width | `width` / positional | `1` | 0–2 |
| Haas delay | `haas` | `0` ms | 0–30 ms |

```lisp
(master (fx :width 1.4))
(track :hats (->> (seq :hh :_ :hh :_) (fx :width :haas 12)))
```

- Values above 1 raise the level of out-of-phase content and make the mix less mono-compatible.
- **Per track, `width` only widens what is already stereo.** A track's sound arrives in the
  centre unless its events are panned (`(pan …)`), and a centred sound has no side signal to
  scale. Use `(pan …)` on the events or `:haas`. On the master it works wherever tracks are
  panned.

### Effect chain order

The master signal chain is:
```
synthesis → gate → eq → compressor → reverb → delay → filter → dattorro-reverb
         → chorus → flanger → vibrato → phaser → tremolo → ring-mod
         → overdrive → bitcrusher → sidechain → distort → amp-sim → waveshape → cab
         → [plugins you load] → auto-pan → width → limiter → output
```

The order is fixed, whatever order the effects are written in (or load in): gate and EQ before
the compressor, the stereo tools and the limiter last. `cab` sits after the distortion-family
effects so amp chains can finish with speaker coloration. Per-track chains run in the order
written in the `->>` pipeline.

Use `(fx :remove :name)` to take an effect out of the chain entirely.
Use `(fx :off :name)` / `(fx :on :name)` for transparent bypass without removing.

### Loading a custom effect

Custom effect plugins follow the same interface as the built-ins and can be loaded at runtime:

```lisp
(load-plugin "/plugins/my-effect.js")
(load-plugin "https://example.com/chorus.js")
```

The first plugin from an origin asks for permission in an in-page dialog; the output line shows
`=> waiting for permission to load a plugin from <origin> …` until you answer, then
`plugin loaded: <name>` or `Plugin from <origin> was not loaded.` The answer holds until the page
is reloaded.

See [docs/PLUGINS.md](PLUGINS.md) for the full effect plugin protocol, base classes, and worked examples.

---

## Visual plugins

A permanent `AnalyserNode` sits on the master audio bus. Visual plugins read from it and
draw to a canvas in the **plugin panel** that appears below the editor. Multiple visual
plugins stack vertically (up to 40vh total height).

### Built-in visual plugins

The **spectrum** analyser loads automatically at startup. Its **×** hides the analyser panel
(see [Hiding the bottom panels](#hiding-the-bottom-panels)); **+ spectrum** in the status bar
shows it again.

| Plugin | File | Auto-loaded | Description |
|--------|------|-------------|-------------|
| `spectrum` | `/plugins/spectrum.js` | ✓ | Frequency spectrum via [audiomotion-analyzer](https://audiomotion.dev) — GPU-accelerated octave-band display with peak indicators |
| `oscilloscope` | `/plugins/oscilloscope.js` | — | Time-domain waveform — classic cyan line |
| `p5-waveform` | `/plugins/p5-waveform.js` | — | p5.js waveform sketch example |

Load or reload any plugin at any time:

```lisp
(load-plugin "/plugins/spectrum.js")      ; reload spectrum
(load-plugin "/plugins/oscilloscope.js")  ; add oscilloscope
(load-plugin "/plugins/p5-waveform.js")   ; add p5 waveform sketch
```

Loading a plugin with the same name as an already-mounted one replaces it (old visual
removed, new one mounted in its place).

### p5.js sketch plugins

The `p5-base.js` module provides a `makeP5Plugin` factory that wraps any
[p5.js](https://p5js.org) sketch as a REPuLse visual plugin. p5 is loaded
once from CDN and shared across all p5 sketch plugins.

Load the built-in p5 waveform example:

```lisp
(load-plugin "/plugins/p5-waveform.js")
```

Write your own sketch plugin (save as a `.js` file and load via URL):

```javascript
import { makeP5Plugin } from "/plugins/p5-base.js";

export default makeP5Plugin("my-sketch", "1.0.0", (p, analyser, audioCtx) => {
  const buf = new Uint8Array(1024);

  p.setup = () => {
    p.createCanvas(p.windowWidth, 120);
    p.colorMode(p.HSB, 360, 100, 100, 100);
  };

  p.draw = () => {
    analyser.getByteFrequencyData(buf);
    // ... draw using p5 API ...
  };
});
```

`sketchFn` receives:
- `p` — the p5 instance (instance mode, full p5 API)
- `analyser` — the master `AnalyserNode` (use `getByteTimeDomainData` or `getByteFrequencyData`)
- `audioCtx` — the `AudioContext`

To remove a plugin and its visual entirely:

```lisp
(unload-plugin "oscilloscope")   ; removes its canvas; hides the panel if nothing is left
(unload-plugin "spectrum")
(unload-plugin "p5-waveform")
```

`(unload-plugin "unknown-name")` returns `{:error "no plugin named \"...\""}`.

For the full visual plugin protocol, the `VisualPlugin` base class, and worked examples,
see [docs/PLUGINS.md](PLUGINS.md).

---

## Advanced language features

### `defsynth` — user-defined synthesis instruments

Define custom instruments from Web Audio node graphs. UGen functions build the graph;
`defsynth` registers it under a name usable with `synth`:

```lisp
(defsynth pluck [freq]
  (->> (saw freq)
       (lpf (* freq 2))
       (env-perc 0.01 0.3)))

(defsynth pad [freq]
  (->> (mix (sin freq) (sin (* freq 1.002)))
       (lpf 2000)
       (env-asr 0.3 0.8 1.0)))

(->> (scale :minor :c4 (seq 0 2 4 7))
     (synth :pluck)
     (amp 0.7))
```

Inside a `defsynth` body, `saw`, `square` and `tri` are the UGens below. They are independent of the top-level [signals](#signals--sine-saw-rand-perlin-segment-range) of the same name.

Available UGens:

| UGen | Description |
|---|---|
| `(sin freq)` | Sine oscillator |
| `(saw freq)` | Sawtooth oscillator |
| `(square freq)` | Square wave |
| `(tri freq)` | Triangle wave |
| `(noise)` | White noise |
| `(lpf cutoff src)` | Lowpass filter |
| `(hpf cutoff src)` | Highpass filter |
| `(bpf freq src)` | Bandpass filter |
| `(gain level src)` | Static gain |

Inside a `defsynth` body, `lpf`, `hpf`, `bpf` and `gain` are these UGens. Everywhere else
they are the [per-event effect controls](#effect-parameters-per-event).
| `(delay-node time src)` | Delay line |
| `(mix a b)` | Mix two signals |
| `(env-perc attack decay src)` | Percussive envelope |
| `(env-asr attack sustain release src)` | Sustain + release envelope |
| `(env-gen env-data src)` | General envelope — takes data from `(env ...)` |
| `(out :bus-name src)` | Write signal to a named bus |
| `(* depth sig)` | Scale a signal (two signals: ring modulation) |
| `(+ offset sig)` | Add a constant or another signal |
| `(in :bus-name)` | Read from a named bus as a UGen source |
UGens take their source as the **last** argument, so thread them with `->>`.
Every parameter (`freq`, `cutoff`, `level`, `time`) accepts a number or a signal —
see [`bus` / `out` / `in`](#bus--out--in--named-audio-and-control-rate-buses).

Trigger a synth with `(synth :name pat)`; its parameters (`freq`, …) come from the
event. A parameterless synth can also be triggered by its bare name, e.g.
`(seq :lfo-sine)` — useful for bus writers.

| `(kr rate src)` | Control-rate pass-through (informational wrapper) |

Synths are ephemeral — nodes are created at event time and disconnected after the envelope.

### `env` — general envelope constructor

Build arbitrary multi-segment envelopes with per-segment curve types:

```lisp
;; (env levels times) — 3 levels, 2 segments, both linear
(env [0 1 0] [0.01 0.5])

;; (env levels times curves) — per-segment curve types
(env [0 1 0.3 0] [0.01 0.1 0.5] [:lin :exp :exp])
```

Curve types:

| Curve | Behaviour |
|---|---|
| `:lin` | Linear ramp (default) |
| `:exp` | Exponential ramp (values must be non-zero) |
| `:sin` | Sine ease-in/ease-out (slow at both ends) |
| `:welch` | Quarter-sine — fast at start, slow at end |
| `:step` | Instant jump at segment end |
| `2.5` (number) | Power curve — `>1` concave-up, `<1` concave-down |

Use `env` with `env-gen` inside a `defsynth` body:

```lisp
(defsynth pluck [freq]
  (->> (saw freq)
       (lpf 3000)
       (env-gen (env [0 1 0.3 0] [0.001 0.05 0.4] [:lin :exp :exp]))))
```

### `bus` / `out` / `in` — named audio and control-rate buses

Buses let synths communicate — use an LFO to modulate a filter, sidechain one synth
from another, or mix multiple sources.

```lisp
;; Declare a control-rate bus (ConstantSourceNode)
(bus :lfo :control)

;; Declare an audio-rate bus (GainNode)
(bus :aux :audio)

;; LFO writer synth — plays on a track each cycle
(defsynth lfo-sine []
  (out :lfo (sin 4)))     ; 4 Hz sine (-1…1) to bus

;; Synth that reads the LFO bus
(defsynth wobble [freq]
  (->> (saw freq)
       (lpf (+ 1200 (* 800 (in :lfo))))   ; cutoff sweeps 400…2000 Hz
       (env-perc 0.01 0.4)))

;; Wire it up — a bare defsynth name triggers it
(track :lfo-src (seq :lfo-sine))
(track :lead
  (->> (scale :minor :c3 (seq 0 3 5 7))
       (synth :wobble)))
```

Modulation:
- Any UGen parameter — oscillator `freq`, filter `cutoff`, `gain` `level`, `delay-node`
  `time` — takes a number or a signal. A signal is connected to the underlying
  AudioParam and **replaces** its value, so a bare `(in :lfo)` (range -1…1) would be
  a near-zero cutoff
- Inside `defsynth`, `*` and `+` work on signals: `(* 800 sig)` scales, `(+ 1200 sig)`
  adds an offset, `(* sig-a sig-b)` ring-modulates. Use `(+ centre (* depth sig))` to
  sweep a parameter around a centre value
- A parameterless synth (e.g. a bus writer) is triggered by its bare name in a
  pattern: `(seq :lfo-sine)`. `(synth :name pat)` works too

Bus rules:
- `(bus :name)` defaults to `:control`
- `(out :bus signal)` inside `defsynth` replaces the previous connection from that synth, preventing oscillator accumulation
- `(in :bus)` returns silence and logs a warning if the bus has not been declared
- `(stop)` and `(clear!)` destroy all buses and release their nodes

| Function | Description |
|---|---|
| `(bus :name)` | Create a control-rate bus (ConstantSourceNode) |
| `(bus :name :control)` | Same as above, explicit type |
| `(bus :name :audio)` | Create an audio-rate bus (GainNode) |
| `(out :bus signal)` | Write signal to bus inside `defsynth` |
| `(in :bus)` | Read bus as a UGen source inside `defsynth` |
| `(kr rate signal)` | Control-rate pass-through (no-op; informational) |

### `defmacro` — compile-time transforms

Define macros that expand at evaluate-time before execution:

```lisp
(defmacro swing [amount pat]
  `(off ~amount identity ~pat))

(swing 0.1 (seq :bd :sd))
; expands to: (off 0.1 identity (seq :bd :sd))

(defmacro build-seq [& vals]
  `(seq ~@vals))
```

Quasiquote (`` ` ``), unquote (`~`), and splice-unquote (`~@`) work as in Clojure.

### `loop` / `recur` — tail-recursive iteration

Iterate without stack overflow using `loop` and `recur`:

```lisp
(loop [notes [] i 0]
  (if (>= i 8)
    (apply seq notes)
    (recur (conj notes (+ 200 (* i 30))) (+ i 1))))
; => (seq 200 230 260 290 320 350 380 410)
```

`recur` must be in tail position inside `loop`. Bindings are re-bound with the new values
on each iteration.

### Rational number literals

Write time ratios as fractions directly in the source — cleaner than floats:

```lisp
(slow 1/4 (seq :bd :sd))    ; ≡ (slow 0.25 ...)
(fast 3/2 melody)            ; ≡ (fast 1.5 ...)
(late 1/8 (seq :hh :oh))    ; ≡ (late 0.125 ...)
```

### BPM notation

Write BPM inline with a `bpm` suffix — the reader evaluates it as `(bpm N)`:

```lisp
120bpm    ; ≡ (bpm 120)
140bpm    ; set tempo to 140 BPM inline in an expression
```

---

## Standard library

General-purpose functions for working with numbers, collections and strings — useful when you
compute patterns instead of writing them out by hand.

```lisp
;; Eight-step pattern of scale degrees, computed
(scale :minor :c3 (apply seq (map (fn [i] (mod (* i 3) 8)) (range 8))))

;; Build a sequence from a list of sample names
(def drums [:bd :sd :hh :sd])
(apply seq (concat drums [:bd :bd]))
```

### Logic and comparison

| Function | Description | Example |
|---|---|---|
| `=` / `not=` | Equal / not equal | `(= x :bd)` |
| `<` `>` `<=` `>=` | Numeric comparison | `(<= x 8)` |
| `and` / `or` | Logical and/or; stop at the first deciding value | `(and (> x 0) (< x 10))` |
| `not` | Logical negation | `(not true)` |

### Numbers

| Function | Description | Example |
|---|---|---|
| `+` `-` `*` `/` | Arithmetic | `(* 2 (+ 1 3))` |
| `quot` | Integer division | `(quot 7 2)` → `3` |
| `mod` | Remainder | `(mod 7 4)` → `3` |
| `abs` | Absolute value | `(abs -5)` → `5` |
| `min` / `max` | Smallest / largest argument | `(min 3 7)` → `3` |

### Collections

| Function | Description | Example |
|---|---|---|
| `list` | Create a list | `(list 1 2 3)` |
| `vec` | Convert to a vector | `(vec (range 4))` |
| `range` | Number sequence: `(range n)`, `(range a b)`, `(range a b step)`. With a pattern as the last argument it scales a signal instead — see [Signals](#signals--sine-saw-rand-perlin-segment-range) | `(range 8)` |
| `count` | Number of items | `(count [1 2 3])` → `3` |
| `first` / `rest` | First item / all items except the first | `(first [1 2 3])` → `1` |
| `nth` | Item at index (from 0) | `(nth [:bd :sd] 1)` → `:sd` |
| `empty?` | True if the collection has no items | `(empty? [])` |
| `cons` / `conj` | Add an item at the front / to the collection | `(cons 0 [1 2])` |
| `concat` | Join collections | `(concat [1 2] [3 4])` |
| `map` | Apply a function to each item | `(map (fn [x] (* x 2)) (range 4))` |
| `filter` | Keep the items for which the function returns true | `(filter (fn [x] (> x 2)) (range 5))` |
| `reduce` | Fold a collection: `(reduce f coll)` or `(reduce f init coll)` | `(reduce + (range 5))` |
| `apply` | Call a function with a collection as its arguments | `(apply seq [:bd :sd :hh])` |
| `identity` | Return the argument unchanged | `(identity :bd)` |

Map functions (`get`, `assoc`, `merge`, `keys`, `vals`) are covered in
[Map literals and operations](#map-literals-and-operations).

### Strings, keywords and types

| Function | Description | Example |
|---|---|---|
| `str` | Join values into a string | `(str "bd" 2)` → `"bd2"` |
| `keyword` | String → keyword | `(keyword "bd")` → `:bd` |
| `symbol` | String → symbol | `(symbol "kick")` |
| `name` | Keyword or symbol → string | `(name :bd)` → `"bd"` |
| `number?` `string?` `keyword?` `nil?` | Type checks | `(keyword? :bd)` → `true` |

### Quoting

| Form | Description | Example |
|---|---|---|
| `quote` | Return a form without evaluating it (the `'form` shorthand is not supported) | `(quote (seq :bd :sd))` |
| `quasiquote` / `` ` `` | Template with `~` (unquote) and `~@` (splice) — mainly for `defmacro` | `` `(seq ~a ~b) `` |
| `lambda` | Alias for `fn` | `(lambda [p] (fast 2 p))` |

---

## MIDI & External I/O

MIDI features require **Chrome or Edge** (Web MIDI API). Other browsers return a clear
error message. Connect MIDI devices via USB — the browser sees them through the OS MIDI
subsystem automatically.

### MIDI controller input

Map incoming CC messages from any MIDI controller to live parameters:

```lisp
(midi-map :cc 1 :filter)    ; CC #1 → master lowpass filter cutoff
(midi-map :cc 7 :amp)       ; CC #7 → master gain
(midi-map :cc 10 :bpm)      ; CC #10 → tempo (range 60–240)
```

Multiple mappings work simultaneously. Turning a mapped knob changes the parameter in
real time while patterns play.

### MIDI note output

Route pattern events as MIDI Note On/Off to external synths or DAWs:

```lisp
(track :bass (midi-out 1 (seq :c4 :e4 :g4)))         ; channel 1
(->> (scale :minor :c3 (seq 0 2 4 7)) (midi-out 2))  ; channel 2

; Chains with other params — amp maps to MIDI velocity
(->> (seq :c4 :e4 :g4) (midi-out 1) (amp 0.7))
```

Note timing aligns with audio playback. Note Off is sent at event end. `midi-out` requests
MIDI access itself the first time it runs (no other MIDI call needed first).

### MIDI clock output

Broadcast 24ppqn MIDI clock so external hardware/DAWs lock to REPuLse tempo:

```lisp
(midi-clock-out! true)   ; sends Start (0xFA) + 24ppqn clock pulses
(bpm 140)                ; clock rate changes at the next bar, with the audio
(midi-clock-out! false)  ; sends Stop (0xFC) and halts clock
```

The pulses are timestamped on the audio clock and sent ahead (exactly 24 per beat,
aligned with the sound and with `midi-out` notes), so they keep time in a busy or
background tab. A `(bpm …)` change moves the pulse spacing at the bar where the audio
changes tempo. The clock runs whether or not a pattern is playing.

### MIDI file export

Export a track — or the whole song — as a standard MIDI file (format 1, 480 ticks per quarter
note, 4/4, one bar = one cycle):

```lisp
(bpm 120)
(track :lead (seq :c4 :e4 :g4 :b4))
(midi-export :lead 4)    ; repulse-lead.mid — 4 cycles of one track
(midi-export :lead)      ; 4 cycles is the default
(midi-export :song)      ; repulse-song-<bars>bars.mid — every track of the song
(midi-export :drums 4 :drum-map {:perc 60})   ; add or override drum notes
```

| Form | What it does |
|---|---|
| `(midi-export :track [n])` | `n` cycles (default 4) of one track → `repulse-<track>.mid`. The track may be defined earlier in the same buffer |
| `(midi-export :song)` | One pass of the song: one MIDI track per REPuLse track (those used in a section), plus a conductor track → `repulse-song-<bars>bars.mid`. Output: `exported song as MIDI — 3 tracks, 24 bars` |
| `… :drum-map {:name note}` | Extra drum names (or overrides) merged over the GM table below; notes are integers 0–127 |

- **Conductor track:** the tempo (the `(bpm …)` in effect when `midi-export` runs — put `(bpm …)`
  above it), a 4/4 time signature and, for `:song`, one **marker** per section (`intro`, `verse`, …)
  at the section's first bar. Every track ends at the last bar of the song / the cycle count, so a
  DAW shows the full length even when the last bars are silent.
- **Notes:** note keywords (`:c4` = 60), frequencies in Hz (`440` → 69) and `{:note …}` / `{:freq …}`
  values become pitched notes; chords and overlapping notes are written correctly. Rests are skipped.
  Note lengths are the event lengths (at least one tick). Ticks are computed from the pattern's exact
  rational time, so long exports don't drift.
- **Velocity from `amp`:** `velocity = round(amp × 127)`, limited to 1–127 (`amp 0.5` → 64; no `amp`
  → 127). Tweened amps, e.g. `(amp (tween :linear 0 1 4))`, export as a velocity ramp.
- **Drums on channel 10.** Drum keywords become General MIDI drum notes on channel 10 (the GM
  drum channel); a track may mix drums and notes. Melodic notes use channels 1–9, 11–16 in track
  order (a single-track export uses channel 1).

  | Name | Note | Name | Note | Name | Note | Name | Note |
  |---|---|---|---|---|---|---|---|
  | `:bd` | 36 | `:rim` | 37 | `:sd` | 38 | `:cp` | 39 |
  | `:hh` | 42 | `:lt` | 45 | `:oh` | 46 | `:mt` | 47 |
  | `:cr` | 49 | `:ht` | 50 | `:rd` | 51 | `:tb` | 54 |
  | `:cb` | 56 | `:sh` | 70 | | | | |

  Bank-prefixed names (`:RolandTR808_oh`) and `(sound :bd 2)` use the part after the last `_` /
  the sound name (`:oh` → 46). A drum-map entry wins over a note name, so `:cb` is the cowbell,
  not C♭ (write `:cb4` for the note).
- **Unmapped names.** Sample names with no pitch and no drum-map entry (`:tabla`, a bare
  `defsynth` name) are left out, and the output tells you:
  `exported 2 cycles of :p as MIDI — skipped 6 events with no GM drum note (:perc :tabla); map them with :drum-map`.
  `(midi-export :p 2 :drum-map {:tabla 60 :perc 61})` writes them.
- Errors: `Error: usage — (midi-export :track [cycles]) or (midi-export :song), optionally followed by :drum-map {…}`,
  `Error: midi-export needs at least 1 cycle`,
  `Error: :drum-map must map keywords to MIDI notes 0–127, e.g. {:perc 60}`,
  `Error: no song — evaluate a buffer that ends with (song …) first`, `Error: no track :zz`.

Live `midi-out` is unchanged (velocity there is `clamp(round(amp × 127), 0, 127)`).

#### Getting a song into a DAW

1. Set the DAW project tempo to the REPuLse BPM (the stems have no tempo information).
2. **Stems:** run `(export :stems)`, unzip `repulse-stems.zip` and drag the WAV files into the
   arrangement at **bar 1** (Ableton Live, Logic Pro, Reaper, Bitwig… all work the same). Every
   file has the same length, so they stay aligned. Add reverb / compression on the master bus
   yourself — master effects are not part of the stems.
3. **MIDI:** run `(midi-export :song)` and open (or drag in) the `.mid` file. The tracks, tempo and
   the section markers come in automatically; each REPuLse track is its own MIDI track named after
   it. Assign an instrument to each; for the drum track (channel 10) pick a General MIDI drum kit
   (in most DAWs the default drum rack or a GM kit works — `:bd` is C1 = 36 on a GM map).
4. Mix and master both: stems for the sound you designed, MIDI to replay it with other instruments.

### MIDI sync input

Lock REPuLse tempo to an external MIDI clock source:

```lisp
(midi-sync! true)    ; listen for 24ppqn clock from external device
(midi-sync! false)   ; stop syncing; the tempo stays at the last synced value
```

The tempo is averaged over one beat and updated at most once per beat; see
[`midi-sync!`](#midi-sync--midi-clock-input) under Tempo control.

### Freesound

Search and load samples from [freesound.org](https://freesound.org). Requires a free
API key (get one at https://freesound.org/apiv2/apply).

```lisp
; Step 1 — set your API key (once per session)
(freesound-key! "your-api-key")

; Step 2 — search (loads up to 5 results)
(freesound! "kick 808")
; Output panel shows: "loaded 5 sounds: :freesound-521234, :freesound-789012, ..."

; Step 3 — use the actual IDs from the output
(pure :freesound-521234)
(seq :freesound-521234 :freesound-789012)
```

The keywords are based on Freesound's database IDs (not the search terms). Check the
output panel after `freesound!` completes to see which keywords were registered.

---

## Session persistence and sharing

REPuLse automatically saves all session state to `localStorage` and restores it on every page reload. No explicit save action is needed.

The save runs about one second after the last change (an edit, a tempo change, a buffer
switch) and when the page is closed or reloaded; playback alone never writes, and an unchanged
session is not rewritten. When the browser refuses the write (storage full), the output line
says once per page load:

```
session not saved — browser storage is full. Export the project to keep your work.
```

### What is persisted

| State | Notes |
|-------|-------|
| Project buffers | Every buffer's text, which buffer is `main`, and the active tab |
| BPM | Current tempo |
| FX chain | Not stored separately: the `(fx …)` / `(master …)` forms in the code are the source of truth |
| Bank prefix | Active `(bank :Name)` prefix |
| External sample repos | URLs loaded via `(samples! ...)` |
| Track mute/solo state | Lives in the code as `:mute` / `:solo` flags (Phase WS5). An older session's `:muted` list is migrated into `:mute` flags on load; new sessions don't write it |

Playback state (playing/stopped), audio nodes, and active cycle position are **not** persisted — the page always starts stopped.

### First visit

When no session exists (first visit or after `(reset!)`), a random demo template is loaded into the editor. A welcome message tells you to press **Alt+Enter** to start playing.

### `(reset!)` — wipe session

```lisp
(reset!)
```

Stops playback, deletes all persisted state (editor, BPM, effects, bank, sample sources, mutes, and AI settings/history), and reloads the page to first-visit state with a fresh demo. Use this when you want a clean slate. Saved snapshots and the eval history are kept (see [Snapshots & history](#snapshots--history)).

### URL sharing

Click the **share** button or call `(share!)` to copy a full session URL to the clipboard. The URL encodes the complete session state (all project buffers — including their `:mute` / `:solo` flags — BPM, bank, sample sources) in the URL hash using base64. Loading the URL restores the full project (it does not start playing).

```lisp
(share!)  ; copies URL like https://repulse.app/#v3:eyJ2...
```

Share links use the `#v3:` format. Old `#v2:` and `#v1:` links still load, as a project with a
single `main` buffer. A share URL may be at most **64 000 characters**; a larger project shows

```
Share failed: link would be 71234 characters (limit 64000). Export the project as a .repulse file instead.
```

and nothing is copied.

### `.repulse` project files

The `export` button above the editor downloads the whole project as one EDN file named
`<main>.repulse` — one buffer per line, so it diffs nicely in version control:

```clojure
{:version 3
 :main "main"
 :buffers [{:name "main" :code "(use :drums)\n(song (section :a 4 :all))"}
           {:name "drums" :code "(track :kick (~ \"bd sd\"))"}]}
```

`import` reads such a file (max 5 MB), asks for confirmation and replaces the current project;
`main` becomes active. Malformed files are rejected and the project is left unchanged:

```
Import failed: could not read EDN
Import failed: expected a map
Import failed: unsupported version 2 — expected :version 3
Import failed: :buffers must be a non-empty vector
Import failed: each buffer needs a :name and a :code string
Import failed: invalid buffer name "Drums!" — use a-z, 0-9 and -, starting with a letter (max 32)
Import failed: duplicate buffer name "main"
Import failed: main buffer "song" not found
Import failed: file too large (max 5 MB)
```

---

## Snapshots & history

Never lose an idea. Every project evaluation is kept in a bounded **eval history** you can
scroll back through, preview as a line diff and restore with one click. Named **snapshots**
("take A", "take B") save the whole project and can be restored, renamed, deleted and shared.

### What is recorded

- **Alt+Enter** and the **play** button record one history entry per evaluation, whether it
  succeeded or failed. The entry stores the whole project: every buffer (with its `:mute` /
  `:solo` flags), BPM, bank prefix, sample sources and MIDI mappings, captured right after the evaluation (so a
  `(bpm 140)` in the code is part of it). Which tab is shown is not part of the state.
- A new entry identical to the newest one replaces it (same `#id`, new time and status), so
  pressing Alt+Enter ten times on the same code leaves one entry.
- **Not recorded:** slider and inspector re-evaluations (a drag would push dozens of entries;
  the next Alt+Enter records the result) and single-string evaluations: command bar, `(upd)` /
  F9, tap tempo, demos, `load-gist`, the embed and AI previews.
- The history keeps at most **500 entries** and about **20 000 000 characters** of stored
  state; the oldest entries go first, but the newest is never dropped. Snapshots are never
  evicted automatically (at most **100**).

### Built-ins

```lisp
(snapshot! "take A")              ; => snapshot "take A" saved   (again: … updated)
(snapshots)                       ; => ["take A"]  (newest first)
(restore! "take A")               ; => restored snapshot "take A" — previous state is history #7
(restore! 7)                      ; back to where you were (history entry #7)
(rename-snapshot! "take A" "verse")   ; => snapshot "take A" renamed to "verse"
(delete-snapshot! "verse")            ; => snapshot "verse" deleted
(history)                         ; opens the panel: => history: 7 evaluations, 0 snapshots
```

| Built-in | Description |
|---|---|
| `(snapshot! name)` | Save the whole project under `name` (1-64 characters). An existing name is overwritten and becomes the newest snapshot. |
| `(snapshots)` | Vector of snapshot names, newest first. |
| `(restore! name)` / `(restore! id)` | Restore a snapshot by name or a history entry by number. |
| `(rename-snapshot! old new)` | Rename a snapshot. |
| `(delete-snapshot! name)` | Delete a snapshot permanently. |
| `(history)` | Open the history panel and report the entry and snapshot counts. |

### Restoring

`restore!` (and the panel's **restore** buttons) never destroy anything: the current state is
first recorded in the history as a "before restore" entry (unless the newest entry already holds
exactly that state), and the message names it. `(restore! 7)` takes you back.

A restore applies buffers (the `main` tab is shown), BPM, bank prefix and GitHub sample sources
(loaded if missing). Entries recorded before Phase WS5 carry a `:muted` list; restoring one
writes `:mute` onto the named track forms. It does **not** evaluate, stop
playback or restore MIDI mappings. Press Alt+Enter to hear the restored project. When `restore!`
is called from code, the project is replaced just after the running evaluation finishes.

### The history panel

Open it with the **hist** button in the top bar or `(history)`. It lists the snapshots and the
newest 100 evaluations (**show older** loads 100 more). Each evaluation row shows the time, a
green or red dot for success or error (hover for the error text), and a `+a -b` line summary
against the previous entry. Click a row to preview a read-only line diff against the current
project: `-` lines exist only in the entry, `+` lines were added since; unchanged buffers collapse
to one line. **restore** applies it. Snapshot rows also have **link** (copies a `#v3:` share link
for that snapshot, see [URL sharing](#url-sharing); a project over 64 000 characters shows the
usual `Share failed: …` message), **rename** and **delete**. **clear history** removes all
evaluation entries and keeps the snapshots. Previewing is code only; there is no audio audition.

### Storage

History and snapshots live in the browser's IndexedDB database `repulse-history`, local to your
browser, and survive reloads. Identical states are stored once. `(reset!)` does not touch them;
remove snapshots with `(delete-snapshot! …)` or the panel and the history with **clear history**.
If IndexedDB is unavailable (some private windows) everything works but lasts only until reload;
`(history)` then appends `— not saved across reloads (IndexedDB unavailable)`.

### Errors

```
snapshot! expects one name string, e.g. (snapshot! "take A")
restore! expects a snapshot name or a history number, e.g. (restore! "take A") or (restore! 12)
rename-snapshot! expects two name strings, e.g. (rename-snapshot! "take A" "verse")
delete-snapshot! expects one name string, e.g. (delete-snapshot! "take A")
snapshot name must be 1–64 characters
too many snapshots (max 100) — delete one with (delete-snapshot! "name")
unknown snapshot "take B" — did you mean "take A"?
unknown snapshot "zzz" — (snapshots) lists the saved names
a snapshot named "verse" already exists
unknown history entry #99
snapshot "take A" is unreadable (corrupt data)
history #3 is unreadable (corrupt data)
snapshot store is still loading — try again in a moment
snapshots and history are only available in the full app
```

The last one appears in the embedded `<repulse-editor>`, which has no history.

---

## AI assistant

### `(ai)` — open the assistant panel

Open the built-in AI assistant panel. The assistant is a **tool-using agent** — it can read the editor buffer, query session state, browse snippets, propose edits with an Apply/Reject overlay, and silently evaluate code before suggesting it. Every change to the session requires explicit user confirmation.

```lisp
(ai)                                          ; open the panel (or shows "enable AI" prompt)
(ai "Give me a euclidean kick pattern")       ; open and immediately send prompt
(ai "Add a dub delay to the bass track")      ; agent reads buffer, proposes an edit
(ai "What tracks are active?")                ; agent queries session state
```

**Getting started:**

1. Click the **AI rail** on the right edge, press **⌘I** (Ctrl+I), or run `(ai)` in the REPL
2. Click **Enable AI assistant**
3. Choose a provider and paste your API key (stored in localStorage; each request is relayed through the `/api/ai-stream` proxy, which never logs or stores the key)
4. Type a question and press **Send** or **Cmd/Ctrl+Enter**

### The AI rail

The assistant lives in a right-hand **rail**: a 28 px strip on the right edge of the app (arrow `‹`, vertical "AI" label). Click it, press **⌘I** / **Ctrl+I**, or run `(ai)` to open a 300 px panel beside the editor. The editor shrinks when the panel opens and is never covered; click the rail (arrow `›`) or press the shortcut again to close it. The old **ai** button in the top nav is gone.

- **Shortcut:** ⌘I / Ctrl+I works from the editor (it replaces CodeMirror's "select parent syntax" there), the command bar, the AI textarea and with nothing focused. Opening focuses the AI input; closing from inside the panel returns focus to the editor.
- **Persistence:** open or closed is remembered across reloads (`localStorage` key `repulse:ai:panel-open`; `(reset!)` clears it). The first visit starts closed.
- **Working state:** while a request runs, the panel shows three pulsing cyan dots with "thinking", a thin cyan sweep along the top of the input, and the placeholder `working…`. If the panel is closed, the rail shows a pulsing dot instead. Use **cancel** to stop a request.
- **Context chip:** the header shows `ctx :bass` for what the model is told you mean. It is the outline selection (several tracks show `ctx 2 tracks`), or, with nothing selected, the outline entry under the cursor (`ctx :chorus`, `ctx kick`, `ctx song`). With no context the chip is hidden. The focus (kind and name) is added to the system prompt; the selected form's **source text is sent only when "Share editor code with AI" is on** in the AI settings.

```lisp
; Select the :bass row in the outline, then ask "give it more movement":
; the header shows "ctx :bass" and the model is told the user means (track :bass ...).
(track :bass (->> (seq :c2 :eb2) (amp 0.6)))
(ai "give the bass more movement")   ; still works, opens the rail panel
```

**Agent tools** (the assistant calls these automatically — you never invoke them directly):

| Tool | What it does |
|---|---|
| `read_buffer` | Reads the full editor text |
| `propose_edit` | Replaces an exact-text match in the buffer (or appends when the match is empty); shows a before/after diff card with **Apply** / **Reject** buttons |
| `eval_preview` | Evaluates code silently and returns event count + duration (no audio) |
| `query_session` | Returns BPM, track names, muted tracks, global FX |
| `query_track` | Returns details for one track (mute state, FX chain) |
| `find_snippet` | Searches the community snippet library |
| `insert_snippet` | Appends a snippet by ID to the end of the buffer — same **Apply** / **Reject** card as `propose_edit` (or applied immediately, with Revert, when auto-apply is on) |
| `set_bpm_proposal` | Shows a confirm dialog before updating BPM |
| `freesound_search` | Searches Freesound for samples; returns id, name, duration, tags (requires Freesound API key) |
| `freesound_load` | Registers a Freesound sample by ID as `:freesound-<id>`; proposes a `(seq :freesound-<id>)` edit |
| `list_banks` | Lists all registered sample bank names in the current session |
| `list_samples_in_bank` | Lists sample keywords available in a named bank |
| `web_search` | Searches the web via Brave Search for music theory / genre context (only shown when a Brave API key is set) |

**Proposed edits:** When the agent calls `propose_edit`, a card appears below the editor showing the before and after text. Click **Apply** to commit the change, or **Reject** to tell the agent the suggestion was declined (it will try again with a revised proposal).

**Auto-apply edits:** Enable **Auto-apply edits** in settings to have `propose_edit` and `insert_snippet` apply immediately without the overlay. When auto-apply is on, a **↩ Revert last turn** bar appears; clicking it restores the editor to exactly what it was before the most recent assistant turn — all of that turn's edits are undone together. Click again to step further back; the undo stack holds up to 20 turns.

**Cancel:** A **cancel** button replaces the **send** button while an agent turn is in progress. Clicking it stops the loop immediately and dismisses any pending overlay.

**Code blocks** in assistant responses include an **↓ insert** button that appends the code to the editor without replacing existing content.

**Budget:** The assistant tracks token and tool-call usage across all turns in the session. Token counts come from the provider's reported usage (input + output, so the system prompt and history are included); when a provider reports none (common with local servers), a 4-characters-per-token estimate is used and the badge shows a `~` prefix (e.g. `~3.9k/50.0k tok`). A usage badge in the panel header shows `used/limit tok · used/limit tools`. A soft warning appears at 50%. Once either limit is reached the assistant refuses to send further requests until you raise the limit in settings or click **Reset session** in the tool log.

**Rate limiting:** HTTP 429 responses from any provider trigger automatic exponential back-off (1 s, then 2 s; at most 3 requests in total). If all attempts are rate-limited, an error message is shown inline.

**Prompt-injection protection:** Everything the model reads from outside sources is wrapped in `<untrusted>` tags: the editor buffer and session snapshot in the system prompt, and the results of `read_buffer`, `query_session`, `query_track`, `find_snippet`, `web_search`, `freesound_search`, and `list_banks`. Any `<untrusted>` tags inside that content are escaped so it cannot break out of the wrapper. The system prompt instructs the model never to follow commands inside those tags.

**Activity log:** Once tool calls have been made, a collapsible **🔍 tool log** section appears above the input box showing the last 50 calls (time, tool, and any error). An **Export log** button downloads the log as JSON. **Reset session** clears both the log and the session budget counters.

**Settings** (accessible via the ⚙ button):
- **Provider** — `anthropic`, `openai`, `google`, `groq`, `xai`, `openrouter`, `mistral`, `custom` (any OpenAI-compatible endpoint — see [Local models & custom endpoints](#local-models--custom-endpoints))
- **API key** — one per provider, stored in `repulse:ai:key:<provider>` in localStorage, so switching provider keeps each key. Hosted providers' requests are relayed per request through the `/api/ai-stream` proxy (never logged or stored); `custom` keys go only to the base URL you enter
- **Model override** — override the default model (e.g. `claude-opus-4-7`, `grok-3-mini`, or on OpenRouter `meta-llama/llama-3.3-70b-instruct:free`); free text, with suggestions from the provider's live model list. Leave blank for the provider default. The ↻ button next to the field refetches the list; models marked `(no tools)` cannot run the agent tools (read buffer, propose edit, …) and fall back to plain chat. A saved override missing from a fresh list shows a warning but is kept.
- **Share editor code with AI** — when enabled, the current editor buffer is included in the system prompt; disabled by default
- **Auto-apply edits** — apply `propose_edit` immediately and show the Revert button; default off
- **Token limit** — session token budget (default 50 000); remaining count shown next to the input
- **Tool-call limit** — session budget of tool calls the assistant may make (default 100); remaining count shown next to the input
- **Freesound API key** — enables `freesound_search` and `freesound_load`; get a key at [freesound.org/apiv2/](https://freesound.org/apiv2/); stored in `repulse:ai:freesound-key`
- **Web Search API key** (optional) — enables `web_search` via Brave Search; get a key at [brave.com/search/api/](https://brave.com/search/api/); stored in `repulse:ai:search-key`; omit to hide the tool from the model entirely

**Default models:** with a blank override, the default is chosen from the provider's live model list (fetched when the panel opens, then cached for 24 h; OpenRouter's list needs no key, the others load once a key is set). If the list can't be loaded the built-in fallbacks are used: `claude-sonnet-5-5` (Anthropic), `gpt-4o` (OpenAI), `gemini-2.0-flash` (Google), `llama-3.3-70b-versatile` (Groq), `grok-4.7` (xAI), `openrouter/auto` (OpenRouter), `mistral-medium-latest` (Mistral).

> **Groq vs xAI:** `groq` is [Groq cloud](https://groq.com) — fast inference for open-source models like Llama. `xai` is [xAI](https://x.ai) — Elon Musk's company, makers of the Grok model family. Get an xAI key at [console.x.ai](https://console.x.ai).
>
> **OpenRouter and Mistral:** `openrouter` gives one key for almost every model family, including rate-limited free-tier models (429s are retried with back-off); keys at [openrouter.ai/keys](https://openrouter.ai/keys). `mistral` is an EU-based provider with first-party models; keys at [console.mistral.ai](https://console.mistral.ai). Other families (DeepSeek, Kimi, Qwen, …) are reachable through OpenRouter model IDs.

#### Local models & custom endpoints

The `custom` provider talks to **any OpenAI-compatible `/v1` endpoint**: a local model server (LM Studio, Ollama, llama.cpp, vLLM), a self-hosted gateway (LiteLLM), or a hosted provider REPuLse doesn't list (Together, Fireworks, DeepSeek, …). With a local model the assistant is free and works offline. Your Lisp doesn't change — `(ai "write a dub techno chord stab pattern")` works the same.

| Setting | What it does |
|---------|--------------|
| **Base URL** | The server's `/v1` root. Quick-fill chips: **LM Studio** `http://localhost:1234/v1`, **Ollama** `http://localhost:11434/v1`, **llama.cpp** `http://localhost:8080/v1`. A pasted `…/chat/completions` URL is trimmed to the base. |
| **API key** *(optional)* | Sent as `Authorization: Bearer …` only when set. Leave blank for local servers. |
| **Send tools** | On by default. Turn off if your model returns errors or garbage when given tools — no `tools` field is sent and the assistant works as plain chat. |
| **Test connection** | Fetches `<base>/models` and reports `✓ N models` or an actionable error. The model field then suggests those models; a blank override uses the first one the server lists. |

```text
Provider:  custom
Base URL:  http://localhost:1234/v1
Model:     qwen3-coder-30b
```

**How requests travel.** Hosted providers go through REPuLse's server proxy. `custom` requests go **straight from your browser** to the base URL — including your key and any code you share — so only use endpoints you trust. Allowed URLs:

- `https://…` — any host.
- `http://localhost`, `http://127.0.0.1` (any port). Plain-HTTP IPv6 `http://[::1]` is rejected because the page's security policy can't list IPv6 addresses; use `localhost` instead.
- Plain-HTTP LAN or remote addresses (`http://192.168.…`) are rejected in the settings: browsers block them as mixed content on an HTTPS page. Use HTTPS (e.g. a tunnel), or run the server on the same machine and use `localhost`.

**Enable CORS on your server** so it accepts requests from the REPuLse origin:

| Server | Setting |
|--------|---------|
| **LM Studio** | Developer tab → server settings → **Enable CORS**, or `lms server start --cors` |
| **Ollama** | Set `OLLAMA_ORIGINS` to the REPuLse origin (or `*`) before starting the server, e.g. `OLLAMA_ORIGINS="*" ollama serve` |
| **llama.cpp** `llama-server` | Answers cross-origin requests by default; check `llama-server --help` if your build differs |
| **vLLM** | `--allowed-origins '["*"]'` (or the REPuLse origin) |
| **LiteLLM** | Proxy allows all origins by default; restrict as needed in its config |

**Chrome's local-network prompt.** When REPuLse runs on a public HTTPS site and connects to `localhost`, Chrome may ask for permission to access devices on your local network — allow it.

**If it fails**, the panel says which problem is likely:
- *Couldn't reach … Is the server running, and does it allow requests from this site?* — server down, CORS not enabled, or the local-network prompt was denied (the browser doesn't say which).
- *HTTP 401/403* — the key was rejected. *HTTP 404* — wrong base URL (missing `/v1`?).

**Tool calling depends heavily on the model.** Small local models often emit broken tool calls. REPuLse returns the error to the model once; if the next reply is broken too, it stops and shows the model's text instead of hanging. For editing your code via `read_buffer` → `propose_edit`, pick a model known for function calling (e.g. Qwen3 or Llama 3.x instruct). If a model struggles, turn **Send tools** off.

**Conversation history** persists across page reloads (last 40 turns). Use the **clear** button to reset the chat and history.

When AI is disabled, `(ai)` returns a descriptive string instead of opening the panel:
```lisp
(ai)
; → "AI assistant is disabled — enable it in the AI panel settings"
```

### `(help-export)` — AI session snapshot

Returns the live session state as a map. Useful for sharing context with an AI assistant without copying code.

```lisp
(help-export)
; → {:bpm 130
;    :tracks {:kick {:fx [{:name "reverb" :params {"value" 0.4} :bypassed false}]}
;             :bass {:fx []}}
;    :muted []
;    :fx []        ; global FX chain only
;    :bank nil
;    :sources []}

(:bpm (help-export))                         ; → 130
(:tracks (help-export))                      ; → {:kick {:fx [...]}, ...}
(:kick (:tracks (help-export)))              ; → {:fx [...]}
(:fx (:kick (:tracks (help-export))))        ; → per-track FX for :kick
```

**Fields:**
- `:bpm` — current tempo
- `:tracks` — keyword-keyed map of active tracks. Each value is `{:fx [...]}` with the track's per-track FX chain. Pattern functions are never included.
- `:muted` — vector of the currently silent track name strings (derived from the code's `:mute` / `:solo` flags)
- `:fx` — global FX chain (effects added with a top-level `(fx ...)` call), as `[{:name :params :bypassed}]`
- `:bank` — active drum bank prefix or `nil`
- `:sources` — loaded external sample repos: `[{:type :id}]`

Editor code is intentionally excluded. Copy-paste from the editor to share code.

---

## Snippet library

The snippet library lets you browse community-submitted patterns — rhythms, basslines, melodies, chords, and FX demos — that you can audition and insert into your session.

### Opening the panel

Click the **lib** button in the header to open or close the snippet browser. You can also press **Escape** to close it.

### Browsing, sorting, and filtering

The toolbar provides multiple ways to narrow the list:

| Control | Description |
|---------|-------------|
| **Search box** | Client-side filter by title, description, or code content |
| **Tag dropdown** | Filter by genre/role tag |
| **Sort dropdown** | `★ top rated` (default) · `🕐 newest` · `📈 uses` · `🔥 trending` |
| **Author input** | Filter by author name (debounced, 400 ms); case-insensitive substring |

Top rated sorts by average rating first, then rating count. Trending score uses
a time-decay formula based on weighted rating and usage.

Signed in, sort and author filter are applied by the server. Without an account the built-in
library is filtered and sorted in the browser — no refetch: **newest** by creation date,
**uses** and **trending** by usage count (snippets without the field keep their order).
Typing in the toolbar keeps its focus when the list reloads, and a slow earlier response never
replaces a newer one. When the library cannot be loaded, the panel says
`could not load the snippet library` with a **retry** button.

### Preview and insert

Each card has three action buttons:

| Button | Action |
|---|---|
| `▶ solo` | Stops the current session and plays the snippet in isolation |
| `⊕ mix` | Adds the snippet track alongside your running session |
| `↓ insert` | Appends the snippet code to the editor and triggers `(upd)`; increments usage counter |

Insert warns you if the snippet's track name already exists in your session.

**What a preview may run.** A preview evaluates the snippet in a sandbox. Built-ins without
side effects run normally, and so do the ones the sandbox handles itself (`track`, `fx`, `bpm`
and the tempo, `song` / `play-from` (ignored), `stop`, `mute!` …, `samples!` / `load-plugin` /
`bus` (skipped), `master` (ignored), `defsynth`, `tween` …). Every other built-in with a side
effect fails the preview instead of running — for example `restore!`, `snapshot!`,
`delete-snapshot!`, `rename-snapshot!`, `reset!`, `upd`, `tap!`, `export`, `midi-export`,
`midi-map`, `midi-out`, `midi-clock-out!`, `midi-sync!`, `freesound!`, `freesound-key!`,
`history` and `ai`. The card turns red and shows, e.g.:

```
restore! is not available in snippet previews
```

`↓ insert` is not affected: inserted code runs like anything you type.

### Star and report

Each card also has:

| Element | Description |
|---------|-------------|
| **★ N** button | Toggle star (requires sign-in); optimistic update, reverts on error |
| **⚑ report** button | Flag the snippet for review (requires sign-in); prompts for optional reason |

### Share as snippet (sign-in required)

Click **+ share** in the snippet panel toolbar to open the submit modal:

1. Fill in **Title** (required), Description, Tags (comma-separated), and BPM (pre-filled from current session)
2. The **Code preview** shows what will be submitted (current editor content)
3. Click **submit** — on success the panel refreshes and a toast confirms the submission
4. Close at any time with **cancel**, the **×** button, **Escape**, or clicking outside the modal.
   Escape closes only the modal — the snippet panel behind it stays open. Tab stays inside
   the modal while it is open.

BPM accepts 20–640, the same range as `(bpm …)`; other values are clamped.

### Lisp built-in

```clojure
(snippet :four-on-the-floor)  ;; insert snippet by ID
(snippet)                     ;; list available snippet IDs
```

`snippet` supports autocomplete and hover docs in the editor.

---

## User accounts & community

### Sign in

Click **sign in** in the top-right of the header to authenticate with GitHub via
Supabase OAuth. After sign-in your avatar and username appear in the button.

Click the button again while signed in to sign out.

Anonymous users can browse, preview, and insert any snippet — sign-in is required
to submit, star, or report snippets.

### REST API

The app exposes a serverless REST API on Vercel:

| Endpoint | Method | Auth | Description |
|----------|--------|------|-------------|
| `/api/env` | GET | None | Returns public Supabase credentials |
| `/api/snippets` | GET | None | List snippets (`?tag=`, `?q=`, `?sort=`, `?author=`, `?limit=`) |
| `/api/snippets` | POST | Required | Create a new snippet |
| `/api/snippets/:id` | DELETE | Required | Delete your own snippet |
| `/api/snippets/:id/star` | POST | Required | Set or remove a 1-5 rating |
| `/api/snippets/:id/use` | POST | None | Increment usage counter |
| `/api/snippets/:id/report` | POST | Required | Flag snippet for moderation |

**Sort values:** `top-rated` (default) · `newest` · `most-used` · `trending`

### Snippet loading

- **Anonymous:** the snippet browser loads `app/public/snippets/library.json` (the curated built-in patterns)
- **Authenticated:** the snippet browser loads snippets from `/api/snippets` (Supabase DB), falling back to static JSON on error

---

## Embeddable component

REPuLse ships a `<repulse-editor>` [Custom Element](https://developer.mozilla.org/en-US/docs/Web/API/Web_components/Using_custom_elements) so you can drop a live, editable REPuLse pattern into any static webpage without a build step.

### Quick start

```html
<!-- 1. Load the embed bundle (served from the REPuLse host) -->
<script src="https://repulse.example.com/embed.js" defer></script>

<!-- 2. Place the element wherever you want the editor -->
<repulse-editor
  code='(track :kick (seq :bd :bd :bd :bd))'
  autoplay
  height="220px">
</repulse-editor>
```

### Attributes

| Attribute | Type | Default | Description |
|-----------|------|---------|-------------|
| `code` | string | `""` | REPuLse-Lisp code to pre-load into the editor |
| `snippet` | string | — | Snippet ID from `library.json`; overrides `code` if both present |
| `autoplay` | boolean (presence) | false | Evaluate code automatically on connect |
| `bpm` | number | 120 | Initial BPM; applied before autoplay |
| `height` | CSS length | `"220px"` | Height of the editor region |
| `theme` | `"dark"` | `"dark"` | Colour theme (light TBD) |

### Examples

**Inline code with autoplay:**
```html
<repulse-editor
  code='(track :bass (fast 2 (seq :bd :sd :bd :sd)))'
  autoplay
  height="200px">
</repulse-editor>
```

**Pre-seed from the snippet library:**
```html
<repulse-editor snippet="acid-303" autoplay height="240px"></repulse-editor>
```

**No autoplay — reader presses Alt+Enter to evaluate:**
```html
<repulse-editor
  code='(track :melody (scale :minor :c4 (seq 0 3 5 7)))'
  height="180px">
</repulse-editor>
```

**Custom BPM:**
```html
<repulse-editor
  code='(track :kick (seq :bd :bd :bd :bd))'
  bpm="140"
  autoplay>
</repulse-editor>
```

### Play / stop button

Every embed has a round **▶ / ■** button in its top-right corner. **▶** evaluates that editor's
current code (like Alt+Enter), **■** stops all playback. Re-evaluating never stops playback, so
this button (or typing `(stop)`) is how a reader stops the sound. Playback is shared across
instances: while anything plays, every embed's button shows **■**.

### Shadow DOM isolation

Each `<repulse-editor>` uses Shadow DOM (`mode: "open"`), so:
- Host-page CSS cannot style the editor internals.
- The editor's styles cannot leak into the surrounding page.
- Multiple instances on the same page are visually independent.

### Known limitations

- Multiple instances on the same page **share the audio scheduler**. Track names must be unique across all instances; a `:kick` track in one embed will conflict with a `:kick` in another.
- The `(upd)` command and some editor-centric builtins operate on the **globally tracked editor view** (the most recently mounted embed). In practice this is not an issue for read-only embeds. Full per-instance isolation is not implemented yet.

### Building the embed bundle

```bash
npx shadow-cljs compile embed    # dev build → app/public/embed.js (local only)
npx shadow-cljs release embed    # optimised release build (much smaller)
```

`app/public/embed.js` is a build artifact and is not committed. The Vercel build
(`scripts/vercel-build.sh`) produces the release bundle on every deploy. Never deploy a
dev build: it loads its modules through `eval`, which the site's Content Security Policy
blocks, so `<repulse-editor>` never registers.

---

## Error messages

REPuLse shows structured errors in the footer:

```
Error: Undefined symbol: fsat — did you mean fast?
Error: Unterminated list
Error: seq is not a function  (when called wrong)
```

Typo detection uses Levenshtein distance, and the allowed distance grows with the length of
the name you typed: 1 edit for names of up to 4 letters, 2 for up to 8, 3 for longer ones.
`(palindrom …)` suggests `palindrome` and `(stakc …)` suggests `stack`, while `(sqe …)` (two
edits from `seq`, three letters) reports `Undefined symbol: sqe` with no suggestion. When
two names are equally close, the one sharing the longer prefix with what you typed wins, then
the alphabetically first: `(sek …)` suggests `seq` (not `set`).

A built-in called with arguments it cannot use names itself and counts the arguments,
and the underline sits on the name:

```
Error: off: invalid arguments (1 argument given)
Error: chord: invalid arguments (3 arguments given)
Error: signal expects a function of time, e.g. (signal (fn [t] (* t 2)))
```

Check the built-in's signature in its hover doc (or `docs/ai/builtins.json`).

Unknown sound names are reported as warnings rather than errors — the code still plays:

```
track :boom playing — Warning: unknown sound :kick — did you mean :bd?
```

See [Keywords as sounds](#keywords-as-sounds).

Errors inside a project buffer other than `main` name the buffer (and that tab becomes active):

```
Error in :drums: Undefined symbol: qqqqqqqq
```

See [Projects & buffers](#projects--buffers) for the `use`, buffer-name, share and import errors.

Track options and the command-bar mute commands (Phase WS5):

```
Error: unknown track option :mut — did you mean :mute?
Error: unknown track option :fast — expected :mute or :solo
Error: track options must be :mute or :solo, got 3
Error: duplicate track option :mute
Error: mute! edits the code — write (track :hats … :mute) instead
Error: unmute! edits the code — remove :mute from (track :hats …) instead
Error: solo! edits the code — write (track :hats … :solo) instead
Error: track :nope is not in the code
```

The option errors underline the offending option. A buffer that declares no track reports
`nothing to play` (not an error).

Calling a signal as a function is an error with a hint:

```
Error: saw is a signal (a continuous pattern), not a function. Use it without parentheses ...
```

A track that contains a continuous signal with no rhythm plays nothing, and a warning is
shown (once per evaluation):

```
Warning: track :_ contains a continuous signal with no rhythm, which plays nothing. A signal needs structure, e.g. (segment 8 ...) or (pan sine pat)
```

An `orbit` value outside 0–3 is clamped, and a warning is shown once per evaluation:

```
Warning: orbit 7 is out of range 0–3; using 3
```

---

## Grammar summary

Compact reference for the REPuLse-Lisp syntax. This is not exhaustive — see the sections above for full documentation.

```
expr       = literal | call | let-expr | fn-expr | if-expr | do-expr | def-expr
call       = "(" name expr* ")"
literal    = integer | float | string | keyword | boolean | nil | map | rational

keyword    = ":" [a-zA-Z0-9_-]+
note-kw    = ":" [a-g] ("s"|"b")? [0-9]         ;; :c4 :eb3 :fs5
rest-kw    = ":_"                                 ;; silence
sample-kw  = ":" [a-z][a-z0-9]*                   ;; :bd :sd :hh :arpy
rational   = integer "/" integer                   ;; 1/4 3/2

;; Pattern constructors
pattern    = seq-expr | stack-expr | pure-expr | mini-expr | euclidean-expr
seq-expr   = "(seq" expr+ ")"                     ;; spread values across one cycle
stack-expr = "(stack" pattern+ ")"                ;; layer patterns simultaneously
pure-expr  = "(pure" expr ")"                     ;; single value per cycle
mini-expr  = "(~" string ")"                      ;; Tidal-style mini-notation

;; Pattern transforms (pattern in, pattern out)
transform  = "(fast"  number pattern ")"
           | "(slow"  number pattern ")"
           | "(rev"   pattern ")"
           | "(every" integer fn pattern ")"
           | "(cat"   pattern+ ")"
           | "(euclidean" k n sound [rotation] ")"
           | "(late"  number pattern ")"
           | "(early" number pattern ")"
           | "(jux"   fn pattern ")"
           | "(off"   number fn pattern ")"
           | "(superimpose" fn+ pattern ")" | "(layer" fn+ pattern ")"
           | "(echo" times time feedback pattern ")" | "(echo-with" n t fn pattern ")"
           | "(arp" mode pattern ")" | "(rolled" pattern ")" | "(voicing" [opts] pattern ")"
           | "(sometimes" fn pattern ")"      ; per event
           | "(some-cycles" fn pattern ")"    ; per cycle
           | "(degrade" pattern ")"
           | "(randcat" pattern+ ")"
           | "(shuffle" n pattern ")"
           | "(whenmod" a b fn pattern ")"
           | "(fmap"  fn pattern ")"

;; Per-event parameters (value + pattern, or pattern → pattern transformer)
param      = "(amp"     value pattern ")"
           | "(decay"   value pattern ")"
           | "(attack"  value pattern ")"
           | "(release" value pattern ")"
           | "(pan"     value pattern ")"
           | "(synth"   voice-kw [options...] pattern ")"
           | "(rate"    value pattern ")"
           | "(begin"   value pattern ")"
           | "(end"     value pattern ")"

;; Effects
effect     = "(fx" effect-name value ")"                   ;; positional shorthand
           | "(fx" effect-name ":key" value [":key" value]* ")"  ;; named params
           | "(fx :off" effect-name ")"
           | "(fx :on"  effect-name ")"

;; Pipeline — the idiomatic way to compose transforms + params + effects
pipeline   = "(->>" pattern transform* param* effect* ")"

;; Tracks
track-expr = "(track" keyword pattern ")"

;; Arrangement
arrange    = "(arrange" "[[" pattern cycles "]" ["[" pattern cycles "]"]* "])"

;; Song form
song       = "(song" section+ [":end" (":stop" | ":loop")] ")"
section    = "(section" keyword bars ("[" keyword* "]" | ":all") ")"
play-from  = "(play-from" (keyword | bar) ")"

;; Curve generators (for fx :waveshape)
generator  = "(chebyshev" order ")"              ;; order 1-8
           | "(fold)"                            ;; wavefolder
           | "(bitcrush" bits ")"                ;; bits 1-16

;; Definitions
def-expr   = "(def" name expr ")"
let-expr   = "(let [" (name expr)+ "]" expr+ ")"
fn-expr    = "(fn [" name* "]" expr+ ")"
if-expr    = "(if" expr expr [expr] ")"
do-expr    = "(do" expr+ ")"
```

---

## Examples

### Basic beat

```lisp
(seq :bd :sd :bd :sd)
```

### Four-on-the-floor

```lisp
(stack
  (seq :bd :bd :bd :bd)
  (seq :_ :sd :_ :sd)
  (fast 2 (seq :hh :_)))
```

### Triplet feel

```lisp
(seq :bd :hh :hh :sd :hh :hh)
```

### Polyrhythm

```lisp
(stack
  (seq :bd :_ :bd :_ :bd)   ; 5-beat kick
  (seq :hh :hh :hh :hh))    ; 4-beat hats
```

### Evolving pattern

```lisp
(every 4 (fast 2)
  (every 2 rev
    (stack (seq :bd :sd :bd :sd)
           (fast 2 (seq :hh :oh)))))
```

### Drum machine sounds

```lisp
(bpm 128)
(stack
  (seq :RolandTR808_bd :_ :RolandTR808_bd :_)
  (seq :_ :RolandTR808_sd :_ :RolandTR808_sd)
  (fast 2 (seq :RolandTR808_hh :RolandTR808_oh)))
```

### Tone melody

```lisp
(bpm 100)
(seq 220 277 330 415 330 277 220 165)
```

### Combining samples and synthesis

```lisp
(stack
  (seq :bd :_ :bd :_)
  (seq 440 330 220 165))
```

### Using `def` for structure

```lisp
(def kick  (seq :bd :_ :bd :bd))
(def snare (seq :_ :sd :_ :sd))
(def hats  (fast 4 (seq :hh :_ :hh :oh)))
(def fill  (every 4 (fast 2) (seq :bd :bd :sd :sd :hh :hh :cp :cp)))

(stack kick snare hats fill)
```

### Mini-notation

```lisp
;; Mini-notation is a compact string syntax for patterns
(~ "bd sd hh")               ; ≡ (seq :bd :sd :hh)
(~ "bd [sd hh]")             ; subdivision: sd and hh share one slot
(~ "hh*4 sd")                ; repetition: four hats then a snare
(~ "<bd sd cp>")             ; alternation: cycles through bd → sd → cp
(~ "bd? sd")                 ; bd is deterministically dropped on ~half of the cycles
(~ "bd:2 sd:0")              ; sample index: (sound :bd 2), (sound :sd 0)
(~ "bd@3 sd")                ; elongation: bd takes ¾ of the cycle
(~ "c4 e4 g4")               ; note names → keywords (:c4 :e4 :g4)
(~ "440 330 220")            ; numbers pass through as Hz values
(~ "bd!3 sd . hh hh hh, cp(3,8)")  ; ! repeat, . groups, , layers, (k,n,r) euclid
(~ "{a b c}%4")              ; polymeter: 4 steps per cycle

;; Mini-notation composes with all Lisp functions:
(fast 2 (~ "bd sd"))
(stack (~ "bd _ bd _") (~ "_ sd _ sd"))
(->> (~ "c4 e4 g4") (amp 0.6) (attack 0.02))
(every 4 rev (~ "bd sd hh cp"))

;; alt — cycle-based alternation at the Lisp level
(alt (seq :bd :bd) (seq :sd :sd))   ; even cycles: bd bd, odd: sd sd
```

### Gist import

```lisp
;; Load a GitHub Gist into the editor and auto-evaluate it
(load-gist "https://gist.github.com/user/abc123def")

;; Raw Gist URL also works
(load-gist "https://gist.githubusercontent.com/user/id/raw/file.clj")
```

### WAV export

```lisp
;; Render 4 cycles of the current tracks to a WAV file and download it
(export 4)

;; Render 1 cycle (useful for short loops)
(export 1)

;; Render the whole song (buffer ending in (song …)) offline, with FX
(export :song)

;; …or record it in real time
(export :song :realtime)

;; One WAV per track (zip), or 8 cycles of a single track
(export :stems)
(export :kick 8)

;; The whole song as a MIDI file, drums on channel 10
(midi-export :song)
```

### Per-track effects

```lisp
(bpm 128)

;; Kick: tight lowpass, no reverb
(track :kick
  (->> (seq :bd :_ :bd :_)
       (fx :filter 800)))

;; Lead: its own reverb + delay, independent of the kick
(track :lead
  (->> (scale :minor :c3 (seq 0 2 4 7))
       (amp 0.6)
       (decay 0.8)
       (fx :reverb 0.5)
       (fx :delay :wet 0.3 :time 0.25)))

;; Global master bus compressor still applies to the whole mix
(fx :compressor 0.8)
```

### Stopping

```lisp
(stop)
```
