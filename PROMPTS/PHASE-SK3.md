# Phase SK3 — MIDI Capture, Stage 1: Record to Code

> **Automation:** 🤖👂 auto + human check — quantising and code generation are pure functions testable with synthetic MIDI note streams, and the record flow can be driven in Playwright with a mocked Web MIDI input; final acceptance needs a person playing a real keyboard against the click.

**Milestone:** M4 — Sketchpad
**Depends on:** SONG4 (insert into a new buffer), TL1 (patterned params), TL7a (`velocity`),
QA3 (modal stack, focus trap), TEST2 (`e2e/helpers/midi-mock.ts`) — all delivered.
**Also uses** QA6's code on `dev` (#253: MIDI input dispatcher, audio → performance offset). QA6 is
merged but not marked delivered: its MIDI-hardware and listening checks are still open. If they
change the offset, repeat this phase's keyboard check.

## Goal

Play a part on a MIDI keyboard and get REPuLse code back. Choose a tempo and a length,
get a count-in and a click, play, and the notes are snapped to a fixed grid and written
as **mini-notation**: as **scale degrees** when a scale is active, with **velocity** as a
`velocity` pattern when the playing varies. You see the code, can play it, change the grid
or scale, and then insert it at the cursor or into a new buffer.

```lisp
;; Before: MIDI input only maps CCs (midi-map) and follows a clock; played notes are ignored.

;; After: run in the command bar, or press "midi" in the top bar
(capture!)                              ; opens the capture dialog
(capture! :bars 2 :grid 16 :bpm 100)    ; opens it and starts the count-in at once

;; Seven notes later, with (scale :minor :c3) in the form under the cursor:
(->> (slow 2 (~ "0 ~ 2 4@2 ~ ~ ~ 7 ~ ~ ~ ~ ~ ~ ~ 0 ~ ~ ~ 3@2 ~ ~ -1@6 ~ ~"))
     (scale :minor :c3)
     (velocity (slow 2 (~ "0.9 ~ 0.5 0.7@2 ~ ~ ~ 1.0 ~ ~ ~ ~ ~ ~ ~ 0.9 ~ ~ ~ 0.6@2 ~ ~ 0.4@6 ~ ~"))))
```

## Background

### MIDI input — `app/src/repulse/midi.cljs`

- `ensure-access!` returns a Promise of the `MIDIAccess`, one request per page. Without Web
  MIDI it rejects with `MIDI not supported in this browser — use Chrome or Edge`; a denied
  permission rejects with the browser's `DOMException` (`name` `NotAllowedError` or
  `SecurityError`).
- `dispatch!` is the `onmidimessage` of every input, hot-plugged ones included. It fans each
  event out to `handlers`; `add-handler!` / `remove-handler!` register `(fn [event])` under a
  keyword. **`:capture` is reserved for SK3** (comment at the top of the file).
- `event.timeStamp` is on the `performance.now()` clock. The private `event-ms` in
  `app/src/repulse/audio/tempo_sync.cljs` reads it, falling back to `performance.now()`.

### Time — `app/src/repulse/audio/scheduler.cljs`, `tempo.cljs`

- `scheduler/clock-snapshot ac` and `scheduler/midi-offset! snap` give the smoothed offset
  (ms) with *performance time = offset + 1000 × context time*. It is built on
  `audio-clock/audible-perf-ms`, so it is the moment a sound is **heard**. Inverted,
  `(ts − offset) / 1000` is the context time of the sound the player heard when they hit the
  key: exactly what a player following the click needs. Both functions are public.
- `audio/scheduler-state` holds `:playing? :cycle-dur :anchor-time :anchor-cycle :capture`.
  One cycle is one 4/4 bar. `tempo/time-at-cycle` and `tempo/cycle-at-time` convert.
  `:capture` is the **song export** recorder, and `audio/capture!` / `capture-live!` belong to
  it too. SK3 doesn't use or rename any of them; its own names all say `midi-capture`.
- `audio/set-bpm!` changes the session tempo: at the next unscheduled bar when playing, at once when stopped.
- `repulse.audio.js-voices/make-sine ac t freq dur amp attack pan dest` schedules a plain
  oscillator and returns it, so it can be stopped early. A click through `play-event` would sit
  in the WASM queue, which only `audio/stop!` can empty.

### Mini-notation — `packages/lisp/src/repulse/lisp/mini.cljs`

Checked by running the parser, not only by reading it:

- `~` and `_` are rests. `@N` weights a step; `[a,b]@N` weights a chord. In a string with a single
  element (`"c4@16"`) the weight is ignored and the element fills the cycle, which is what we want.
- Negative degrees (`-1`, `[-3,-1]`), decimals (`0.9@2`) and names with a negative octave
  (`cs-1`) parse. Accidentals are `s` and `b`; `theory/midi->note` always spells sharps.
- `(slow N (~ "…"))` spreads one string over N bars. A note crossing a bar line keeps one whole
  and has one onset.
- `(velocity p notes)` takes its structure from the notes and looks `p` up over each note's
  **whole**. So the velocity string needs the **same steps and the same `@N`** as the note
  string. A chord in the velocity string (`[0.9,0.5]`) would multiply with the chord's notes
  (2 × 2 = 4 events), so each step gets **one** velocity. `~` over a rest is silent, and the
  offline render stays finite.
- `(scale …)` leaves note keywords alone. Code that carries its own `(scale :minor :c3)` is
  therefore unchanged when pasted into a track that applies another `(scale …)`.

### Code, cursor and buffers

- `app/src/repulse/outline.cljs`: pure functions over a Lezer tree, with the private helpers
  `node-name`, `text-of`, `children`, `body-nodes`. Trees come from
  `(.parse parser text)` with `["../lisp-lang/parser.js" :refer [parser]]` from `ui/`
  (`"./lisp-lang/parser.js"` from `app/src/repulse/`).
- `app/src/repulse/ui/editor.cljs`: `editor-view` atom, the view of the active buffer.
- `app/src/repulse/ui/buffers.cljs`: `current-project`, and `(create-buffer! name code)` →
  `{:ok name}` or `{:error reason}`; it also shows and focuses the buffer.
  A buffer other than main is heard only if it declares a `(track …)` and main has `(use :name)`.

### Dialogs, preview, stop

- `repulse.ui.dialog` only offers confirm / prompt / alert. The pattern for a form is
  `app/src/repulse/ui/snippet_submit_modal.cljs`: an overlay appended to `document.body` by
  `init!`, `modal-stack/push!` / `remove!`, `a11y/trap-tab!`, the `opener` atom that gets focus
  back, `.stopPropagation` on keydown. While a modal is open the global shortcuts do nothing.
- `repulse.snippets.preview/start! :mix {:id … :code …}` plays code on a `__preview__` track
  next to the session and returns `{:ok? true}` or `{:ok? false :error msg}`.
  `preview/previewing? id`, `preview/stop!` (restores the session).
- `make-stop-fn` in `app.cljs` is what `(stop)` runs.

### Built-ins

- `app/src/repulse/env/builtins/midi.cljs` holds the MIDI built-ins; `parse-midi-args` is the
  model for a pure argument parser. It can't require the dialog: `snippets.preview` →
  `snippets.sandbox` → `env.builtins` would be a cycle. App functions reach built-ins through
  `builtins/init!` (see `:share!-fn`).
- `env/builtins/tracks.cljs › reconciling?` is true while the whole buffer is evaluated;
  `mute!` uses it to refuse to run from inside the code.
- Option errors follow SMP1's `(rec …)` (PR #264): `rec: cycles must be a whole number from 1 to 64, got …`.

## Design decisions

### Decided by the owner (2027-01-01)

1. **Active scale: from the code, changeable before recording.** The capture takes
   the `(scale …)` of the track the cursor is in and preselects it in the capture dialog,
   where it can be changed. Without a scale, or when a captured note lies outside it, the
   whole capture is written as note names, not as a mix of degrees and names.
2. **Chords: `[c4,e4,g4]`.** `mini.cljs` has the `,` stack syntax, so no new syntax is needed.
3. **Long notes: `@N`**, e.g. `c4@3` for three steps. `_` can't be a hold: in
   REPuLse's mini-notation it is a rest.
4. **Velocity: linear, `velocity / 127`, rounded to 0.1.** The `velocity` pattern is
   left out when all notes were played about equally hard; the expansion sets the threshold.

### Settled in this expansion (2027-01-02)

5. **"About equally hard" = loudest − softest ≤ 20** MIDI velocity steps, measured over the
   written steps. Nobody plays perfectly evenly; a deliberate accent is well above 20.
   Without the pattern the notes play at the default velocity 1, also for an evenly soft take.
6. **Lowest written velocity is `0.1`.** Velocities 1–6 would round to `0.0`, a silent note.
7. **Grids are steps per bar: 8, 12, 16, 24, 32.** 12 and 24 are 1/8 and 1/16 triplets. One grid per
   take; no nested `[a b]` (mixed grids are SK5).
8. **Rounding.** An onset goes to the nearest step, exactly half a step rounds up. The take
   therefore covers onsets from half a step **before** bar 1 (a slightly early downbeat counts as
   step 0) up to half a step before the end. A later onset belongs to the bar after the take
   and is dropped. Consecutive windows never share or lose a note, which SK4 needs.
9. **One line, no voices.** Every step is a rest, a note or a chord. Notes on the same step
   are a chord: it lasts as long as its longest note and is as loud as its loudest. A note that
   still sounds at the next onset ends there, so a held bass under a melody is shortened. Without
   this a second layer with its own velocity pattern would be needed.
   Notes are at least one step long, and end with the take.
   The same key twice on one step is one note. A Note On for a key that is already down ends the first note.
10. **Rests are one `~` per step**, so the grid stays visible. Weights are not reduced
    (`c4@4 e4@4` stays), so `@N` always counts grid steps.
11. **The dialog has two stages.** *Setup* (tempo, bars, grid, count-in, click, channel, scale,
    target) and, after the take, *review* (the code, preview, insert, again). Grid, scale and target
    can still be changed in review; the code is regenerated from the same notes.
    Nothing is inserted without pressing insert.
12. **`(capture!)` opens the dialog; with any option it also starts.** It is a command, so it
    refuses to run from inside the buffer: otherwise every Alt+Enter would open it again.
13. **Tempo.** Stopped: the take runs at the chosen BPM, which becomes the session tempo (so
    preview and playback match). Closing without inserting restores the old tempo.
    Playing: the take follows the session's tempo and bar lines, the BPM field is disabled, and a
    different `:bpm` is an error. The grid is fixed when the count-in starts; a tempo change
    during the take is not followed.
14. **Count-in.** 0–4 bars, always with click. `:click false` only silences the click during the take.
15. **Scale of the code:** the first literal `(scale :name :root …)` in the **top-level form that
    contains the cursor** (a track, but also a `def` or a bare pattern). Patterned
    scales and interval vectors count as no scale. The cursor outside any form: no scale.
16. **Inserting at the cursor** never deletes anything, also not a selection, and never splits a
    token, string or comment: the code goes after it.
17. **New buffer:** the first free `take-N`, holding `(track :take-N …)`, because a bare pattern
    in a second buffer could never be heard. The message says to add `(use :take-N)`.
18. **All keyboards.** Every connected input is recorded; `:channel` picks one channel.

## Implementation

The code blocks in steps 1–4 were compiled and run while writing this spec (see *How the
expected values were checked*). Use them as they are.

### 1. Core: `packages/core/src/repulse/theory.cljs`

Add after `degree->midi`, with a test in `theory_test.cljs`:

```clojure
(defn midi->degree
  "Inverse of a scale degree: the degree of MIDI number midi in scale name on
   root, or nil when it is not in the scale. Degrees may be negative."
  [name root midi]
  (let [semis (scale-semis "scale" name)
        rel   (- midi (note->midi root))
        oct   (int (js/Math.floor (/ rel 12)))
        pc    (- rel (* 12 oct))
        i     (first (keep-indexed (fn [i s] (when (= s pc) i)) semis))]
    (when i (+ i (* oct (count semis))))))
```

Test: `[:minor :c3]` with 48, 51, 55, 60, 46, 24 gives 0, 2, 4, 7, −1, −14; 52 gives nil. For every name in
`scale-names` and every MIDI note 0–127 with a degree, `(scale name root (core/pure d))` gives `(midi->note m)`.

### 2. Pure quantiser and generator: `app/src/repulse/capture.cljs` (new)

Requires only `clojure.string`, `repulse.tempo` and `repulse.theory`. Positions are in **bars**
(floats, 0 = bar 1 beat 1), never milliseconds. Namespace docstring: "Phase SK3 — pure part of MIDI
capture: messages → notes → grid → code."

```clojure
(def grids
  "Steps per bar: 1/8, 1/8 triplet, 1/16, 1/16 triplet, 1/32."
  [8 12 16 24 32])
(def max-bars 16)
(def max-count-in 4)
(def even-velocity-spread
  "Loudest − softest MIDI velocity up to which a take counts as evenly played."
  20)

(defn note-message
  "MIDI bytes → {:type :on|:off :channel 1–16 :note 0–127 :velocity 0–127}, or
   nil for anything else. Note On with velocity 0 is a Note Off."
  [data]
  (let [status (aget data 0)
        cmd    (bit-and status 0xF0)]
    (when (or (= cmd 0x90) (= cmd 0x80))
      (let [vel (aget data 2)]
        {:type     (if (and (= cmd 0x90) (pos? vel)) :on :off)
         :channel  (inc (bit-and status 0x0F))
         :note     (aget data 1)
         :velocity vel}))))

(defn pair-notes
  "Messages [{:type :key :note :velocity :at}] in arrival order → notes
   [{:note :velocity :on :off}] in onset order. :at, :on, :off are bar positions
   (0 = bar 1, beat 1). :key identifies a key of a keyboard. A note without a
   Note Off ends at `end`; a second Note On of a sounding key ends the first."
  [msgs end]
  (let [close (fn [{:keys [open] :as st} k at]
                (if-let [n (get open k)]
                  (-> st (update :open dissoc k) (update :done conj (assoc n :off at)))
                  st))
        st (reduce (fn [st {:keys [type key note velocity at]}]
                     (let [st (close st key at)]
                       (if (= type :on)
                         (assoc-in st [:open key] {:note note :velocity velocity :on at})
                         st)))
                   {:open {} :done []} msgs)]
    (vec (sort-by (juxt :on :note)
                  (:done (reduce #(close %1 %2 end) st (keys (:open st))))))))

(defn- nearest-step [pos grid] (js/Math.floor (+ (* pos grid) 0.5)))

(defn quantise
  "Notes (pair-notes) → {:bars :grid :steps [{:step :len :notes :velocity}]}.
   :step counts from 0 over the whole take; :notes are ascending distinct MIDI
   numbers; :velocity is the loudest member's. Onsets go to the nearest step
   (half a step rounds up); onsets outside [0, bars × grid) are dropped. A step
   lasts as long as its longest note, at least 1, and never into the next step
   or past the end."
  [notes {:keys [bars grid]}]
  (let [total  (* bars grid)
        placed (for [{:keys [on off note velocity]} notes
                     :let  [s (nearest-step on grid)]
                     :when (and (<= 0 s) (< s total))]
                 {:step s :end (max (inc s) (nearest-step off grid))
                  :note note :velocity velocity})
        groups (sort-by key (group-by :step placed))
        nexts  (concat (map key (rest groups)) [total])]
    {:bars bars :grid grid
     :steps (mapv (fn [[s ns] nxt]
                    {:step     s
                     :len      (- (min nxt (reduce max (map :end ns))) s)
                     :notes    (vec (sort (distinct (map :note ns))))
                     :velocity (reduce max (map :velocity ns))})
                  groups nexts)}))

(defn- mini-text
  "One mini-notation step per grid step: (f step) @len, ~ for a rest."
  [{:keys [bars grid steps]} f]
  (let [total (* bars grid)]
    (loop [pos 0 [s & more :as steps] steps acc []]
      (cond
        (and s (= pos (:step s)))
        (recur (+ pos (:len s)) more
               (conj acc (str (f s) (when (> (:len s) 1) (str "@" (:len s))))))
        (< pos total) (recur (inc pos) steps (conj acc "~"))
        :else (str/join " " acc)))))

(defn- pattern-text [q f]
  (let [s (str "(~ \"" (mini-text q f) "\")")]
    (if (= 1 (:bars q)) s (str "(slow " (:bars q) " " s ")"))))

(defn velocity-text
  "MIDI velocity → one decimal of velocity / 127, at least 0.1 (0.0 is silent)."
  [v]
  (.toFixed (max 0.1 (/ v 127)) 1))

(defn- evenly-played? [steps]
  (let [vs (map :velocity steps)]
    (<= (- (reduce max vs) (reduce min vs)) even-velocity-spread)))

(defn outside-scale
  "Note names of the take that are not in scale [name root], lowest first."
  [{:keys [steps]} [nm root]]
  (->> (mapcat :notes steps) distinct sort
       (remove #(theory/midi->degree nm root %))
       (mapv #(name (theory/midi->note %)))))

(defn generate
  "Quantised take → code string, or nil without notes. scale — [name root]
   keywords or nil. Degrees only when every note lies in the scale."
  [{:keys [steps] :as q} scale]
  (when (seq steps)
    (let [[nm root] scale
          degrees?  (and scale (empty? (outside-scale q scale)))
          label     (if degrees?
                      #(str (theory/midi->degree nm root %))
                      #(name (theory/midi->note %)))
          step-text (fn [{:keys [notes]}]
                      (if (= 1 (count notes))
                        (label (first notes))
                        (str "[" (str/join "," (map label notes)) "]")))
          forms     (cond-> [(pattern-text q step-text)]
                      degrees?
                      (conj (str "(scale " nm " " root ")"))
                      (not (evenly-played? steps))
                      (conj (str "(velocity "
                                 (pattern-text q #(velocity-text (:velocity %)))
                                 ")")))]
      (if (= 1 (count forms))
        (first forms)
        (str "(->> " (str/join "\n     " forms) ")")))))

(defn indent
  "code with every line after the first moved right by n columns."
  [code n]
  (str/replace code "\n" (str "\n" (apply str (repeat n " ")))))

(defn next-take-name
  "The first free \"take-N\" (N ≥ 1) among the buffer names."
  [names]
  (let [used (set names)]
    (some #(let [n (str "take-" %)] (when-not (used n) n)) (iterate inc 1))))

(defn take-buffer-code [take-name code]
  (str "(track :" take-name "\n  " (indent code 2) ")\n"))

(defn click-times
  "Clicks {:t s :accent? bool} in (after, until]: every beat of the count-in, and
   of the take when click? is true. start — audio time of bar 1 of the take."
  [{:keys [start bar-dur count-in bars click?]} after until]
  (let [beat (/ bar-dur 4)]
    (vec (for [k (range (* -4 count-in) (if click? (* 4 bars) 0))
               :let  [t (+ start (* k beat))]
               :when (and (> t after) (<= t until))]
           {:t t :accent? (zero? (mod k 4))}))))

(defn plan
  "Timing of a take: {:start :bar-dur}. Playing: the count-in starts at the next
   bar of the session that is ≥ 0.1 s away, at the session's tempo. Stopped: it
   starts 0.2 s from now, at bpm."
  [state now {:keys [bpm count-in]}]
  (if (:playing? state)
    (let [bar (js/Math.ceil (tempo/cycle-at-time state (+ now 0.1)))]
      {:start   (tempo/time-at-cycle state (+ bar count-in))
       :bar-dur (:cycle-dur state)})
    (let [bar-dur (/ 240.0 bpm)]
      {:start (+ now 0.2 (* count-in bar-dur)) :bar-dur bar-dur})))

(def defaults
  {:bars 2 :grid 16 :count-in 1 :click? true :to :cursor :channel :all})

(defn parse-args
  "Unwrapped arguments of (capture! …) → a map with only the given options
   (:bars :grid :bpm :count-in :click? :scale :to :channel), or
   {:error msg :arg index}. :scale is [name root] or :none."
  [args]
  (let [show  #(if (nil? %) "nothing" (pr-str %))
        whole (fn [lo hi v] (and (number? v) (integer? v) (<= lo v hi)))]
    (loop [[k v & more :as args] args acc {} i 0]
      (let [fail (fn [msg] {:error (str "capture!: " msg) :arg (inc i)})]
        (if (empty? args)
          acc
          (case k
            :bars
            (if (whole 1 max-bars v)
              (recur more (assoc acc :bars v) (+ i 2))
              (fail (str ":bars must be a whole number from 1 to " max-bars ", got " (show v))))
            :grid
            (if (some #{v} grids)
              (recur more (assoc acc :grid v) (+ i 2))
              (fail (str ":grid must be 8, 12, 16, 24 or 32 steps per bar, got " (show v))))
            :bpm
            (if (and (number? v) (<= 20 v 640))
              (recur more (assoc acc :bpm v) (+ i 2))
              (fail (str ":bpm must be a number from 20 to 640, got " (show v))))
            :count-in
            (if (whole 0 max-count-in v)
              (recur more (assoc acc :count-in v) (+ i 2))
              (fail (str ":count-in must be a whole number of bars from 0 to " max-count-in ", got " (show v))))
            :click
            (if (boolean? v)
              (recur more (assoc acc :click? v) (+ i 2))
              (fail (str ":click must be true or false, got " (show v))))
            :to
            (if (contains? #{:cursor :new-buffer} v)
              (recur more (assoc acc :to v) (+ i 2))
              (fail (str ":to must be :cursor or :new-buffer, got " (show v))))
            :channel
            (if (or (= :all v) (whole 1 16 v))
              (recur more (assoc acc :channel v) (+ i 2))
              (fail (str ":channel must be :all or a number from 1 to 16, got " (show v))))
            :scale
            (if (or (= :none v)
                    (and (vector? v) (= 2 (count v))
                         (some #{(first v)} (theory/scale-names))
                         (theory/note-keyword? (second v))))
              (recur more (assoc acc :scale v) (+ i 2))
              (fail (str ":scale must be :none or a scale and root like [:minor :c3], got " (show v))))
            {:error (str "capture!: unknown option " (show k)
                         " — expected :bars :grid :bpm :count-in :click :scale :to or :channel")
             :arg i}))))))

(defn- plural [n word] (str n " " word (when (not= 1 n) "s")))

(defn status-text
  "Live text of a running take. pos — bars since bar 1, negative in the count-in."
  [{:keys [pos notes]} {:keys [bars count-in]}]
  (let [bar (js/Math.floor pos)]
    (if (neg? pos)
      (str "count-in " (max 1 (+ count-in bar 1)) "/" count-in)
      (str "● bar " (min bars (inc bar)) "/" bars " · " (plural notes "note")))))

(defn access-error-text
  "Message for a rejected repulse.midi/ensure-access!."
  [^js e]
  (if (contains? #{"NotAllowedError" "SecurityError"} (.-name e))
    "MIDI access was denied — allow MIDI for this site in the browser's settings and try again"
    (or (.-message e) (str e))))

(defn done-text
  "Output line after inserting. buffer — the new buffer's name or nil;
   new-bpm? — the capture changed the session tempo."
  [{:keys [bars steps]} {:keys [bpm buffer new-bpm?]}]
  (str "captured " (plural bars "bar") " at " bpm " BPM — "
       (plural (reduce + (map (comp count :notes) steps)) "note")
       (when buffer (str ", in buffer " buffer "; add (use :" buffer ") to main to play it"))
       (when new-bpm? (str " · the tempo is now " bpm "; add (bpm " bpm ") to your code to keep it"))))
```

**Seams for SK4 and SK5; build nothing for them here.** SK4 keeps its own list of `note-message` maps with
`:at` in bars, shifts a window to 0 and calls `pair-notes` → `quantise` → `generate` unchanged. SK5
replaces `quantise` with one that returns the same `{:bars :grid :steps}` map, and adds forms
to `generate`'s `forms` vector.

### 3. Cursor helpers: `app/src/repulse/outline.cljs`

Add `scale-at` and `insertion`; require `[clojure.string :as str]`,
`[repulse.capture :as capture]` and `[repulse.theory :as theory]`.
`node-name`, `text-of`, `children` and `body-nodes` exist there. Add both to the docstring's exports.

```clojure
(defn scale-at
  "[name root] of the first literal (scale :name :root …) inside the top-level
   form that contains pos, or nil. Patterned, computed or unknown scales and
   interval vectors count as none."
  [^js tree text pos]
  (let [form (first (filter #(and (= "List" (node-name %)) (<= (.-from ^js %) pos (.-to ^js %)))
                            (children (.-topNode tree))))
        kw   (fn [n] (when (and n (= "Keyword" (node-name n)))
                       (keyword (subs (text-of text n) 1))))
        hit  (fn hit [n]
               (or (when (= "List" (node-name n))
                     (let [[head a b] (body-nodes n)
                           nm (kw a) root (kw b)]
                       (when (and head (= "scale" (text-of text head))
                                  nm root
                                  (some #{nm} (theory/scale-names))
                                  (theory/note-keyword? root))
                         [nm root])))
                   (some hit (children n))))]
    (when form (hit form))))

(defn insertion
  "Where and how to put `code` at pos: {:from :insert :anchor}. Never splits a
   token, string or comment (it goes after it); adds the spaces or line breaks
   that keep it separate; indents its later lines to its column."
  [^js tree text pos code]
  (let [^js before (.resolveInner tree pos -1)
        ^js inside (.resolveInner tree pos 0)
        comment?   (= "LineComment" (node-name before))
        container? #(contains? #{"Program" "List" "Vector" "Map"} (node-name %))
        at         (cond comment?                  (.-to before)
                         (not (container? inside)) (.-to inside)
                         :else                     pos)
        nested?    (loop [^js n (.resolveInner tree at 0)]
                     (cond (nil? n) false
                           (contains? #{"List" "Vector" "Map"} (node-name n)) true
                           :else (recur (.-parent n))))
        head       (subs text 0 at)
        line       (subs head (inc (or (str/last-index-of head "\n") -1)))
        prefix     (cond comment?                                "\n"
                         (str/blank? line)                       ""
                         (not nested?)                           "\n"
                         (re-find #"[\s,(\[{]$" line)            ""
                         :else                                   " ")
        next-ch    (when (< at (count text)) (subs text at (inc at)))
        suffix     (cond (nil? next-ch)                     ""
                         (re-find #"[\s,)\]}]" next-ch)     ""
                         nested?                            " "
                         :else                              "\n")
        col        (if (= prefix "\n") 0 (+ (count line) (count prefix)))
        body       (str prefix (capture/indent code col))]
    {:from at :insert (str body suffix) :anchor (+ at (count body))}))
```

### 4. Take controller: `app/src/repulse/midi_capture.cljs` (new) and `midi.cljs`

`midi.cljs`: move `event-ms` from `audio/tempo_sync.cljs` here as a public function (docstring: "The
event's time in performance.now() ms, or now when it has none."), call `midi/event-ms` in
`tempo_sync.cljs`, and change the `:capture` comment to `note capture (registered by
repulse.midi-capture while a take runs)`.

```clojure
(ns repulse.midi-capture
  "Phase SK3 — runs one take: count-in, click, note input, end. No DOM; the
   dialog is repulse.ui.capture-dialog, the pure part repulse.capture."
  (:require [repulse.audio :as audio]
            [repulse.audio.js-voices :refer [make-sine]]
            [repulse.audio.scheduler :as scheduler]
            [repulse.capture :as capture]
            [repulse.midi :as midi]))

;; The running take, or nil:
;; {:start s :bar-dur s :bars n :count-in n :click? bool :channel :all|n
;;  :offset ms :last-t s :msgs [] :clicks [] :oscs [] :interval-id id
;;  :on-tick f :on-done f}
(defonce take-state (atom nil))

(def ^:private finish-grace-s
  "Wait after the last beat, so a message still on its way is not lost."
  0.06)
(def ^:private hidden-window-s 1.5)    ; Chrome throttles hidden tabs to 1 s

(defn running? [] (some? @take-state))

(defn- refresh-offset!
  "ms between context time 0 (as heard) and performance.now(), smoothed (QA6)."
  [ac]
  (scheduler/midi-offset! (scheduler/clock-snapshot ac)))

(defn- on-midi [^js event]
  (when-let [{:keys [start bar-dur offset channel]} @take-state]
    (when-let [m (capture/note-message (.-data event))]
      (when (or (= :all channel) (= channel (:channel m)))
        (let [at (/ (- (/ (- (midi/event-ms event) offset) 1000) start) bar-dur)]
          (swap! take-state update :msgs conj
                 (assoc m :at at
                          :key [(some-> (.-target event) .-id) (:channel m) (:note m)])))))))

(defn- click! [^js ac t accent?]
  (make-sine ac t (if accent? 1760 1320) 0.04 (if accent? 0.7 0.45) 0.001 0 @audio/master-gain))

(defn- teardown!
  "Stop the timer, the handler and every click still scheduled. → the take."
  []
  (when-let [{:keys [interval-id oscs] :as take} @take-state]
    (js/clearInterval interval-id)
    (midi/remove-handler! :capture)
    (doseq [^js o oscs] (try (.stop o) (catch :default _ nil)))
    (reset! take-state nil)
    take))

(defn cancel!
  "Abort a running take; its callbacks are not called."
  []
  (teardown!)
  nil)

(defn- pump! []
  (when-let [{:keys [start bar-dur bars last-t msgs on-tick on-done] :as take} @take-state]
    (let [^js ac  (audio/get-ctx)
          now     (.-currentTime ac)
          offset  (refresh-offset! ac)
          until   (+ now (if (.-hidden js/document) hidden-window-s 0.2))
          clicks  (capture/click-times take (max last-t now) until)
          oscs    (mapv (fn [{:keys [t accent?]}] (click! ac t accent?)) clicks)
          heard   (/ (- (.now js/performance) offset) 1000)]
      (swap! take-state
             (fn [s] (-> s
                         (assoc :offset offset)
                         (update :last-t #(if (seq clicks) (:t (peek clicks)) %))
                         (update :clicks into clicks)
                         (update :oscs #(vec (take-last 8 (into % oscs)))))))
      (if (>= heard (+ start (* bars bar-dur) finish-grace-s))
        (do (teardown!)
            (on-done (capture/pair-notes msgs bars)))
        (on-tick {:pos   (/ (- heard start) bar-dur)
                  :notes (count (filter #(= :on (:type %)) msgs))})))))

(defn start!
  "Start the count-in of a take now. The AudioContext must be running.
   opts — {:bars :bpm :count-in :click? :channel}; on-tick — (fn [{:pos :notes}])
   every 25 ms (:pos in bars, negative during the count-in); on-done —
   (fn [notes]) once, with capture/pair-notes' result."
  [opts {:keys [on-tick on-done]}]
  (cancel!)
  (let [^js ac (audio/get-ctx)
        now    (.-currentTime ac)]
    (reset! take-state
            (merge (select-keys opts [:bars :count-in :click? :channel])
                   (capture/plan @audio/scheduler-state now opts)
                   {:offset (refresh-offset! ac) :last-t now
                    :msgs [] :clicks [] :oscs [] :on-tick on-tick :on-done on-done}))
    (midi/add-handler! :capture on-midi)
    (swap! take-state assoc :interval-id (js/setInterval pump! 25))
    (pump!)))
```

Notes are kept by timestamp, not by when they arrive, so the handler runs from the start of the
count-in and `quantise` decides what belongs to the take. The click is independent of the
transport: a song that ends during the take doesn't stop it.

### 5. Dialog: `app/src/repulse/ui/capture_dialog.cljs` (new)

Exports `init!`, `open!`, `close!`, `snapshot`. Structure, focus and key handling follow
`snippet_submit_modal.cljs` (overlay created once in `init!`, `hidden` class, modal-stack id `:midi-capture`).

Markup: `#capture-overlay.capture-overlay` › `#capture-modal.capture-modal` (`role="dialog"`,
`aria-modal="true"`, `aria-labelledby="mcap-title"`), reusing the `ssm-header`, `ssm-body`, `ssm-label`,
`ssm-input`, `ssm-code-preview`, `ssm-error`, `ssm-footer`, `ssm-btn` classes. Every field has a `<label for>`.

| Id | Control | Default |
|---|---|---|
| `mcap-title` | heading `MIDI capture` | |
| `mcap-bpm` | number, 20–640 | session tempo, rounded to 1 decimal |
| `mcap-bars` | number, 1–16 | 2 |
| `mcap-grid` | select: `8` "1/8", `12` "1/8 triplet", `16` "1/16", `24` "1/16 triplet", `32` "1/32" | 16 |
| `mcap-count-in` | select 0–4 | 1 |
| `mcap-click` | checkbox "click while recording" | on |
| `mcap-channel` | select `all`, 1–16 | all |
| `mcap-scale` | select `none` + `theory/scale-names` | `scale-at` the cursor, else `none` |
| `mcap-root` | text; disabled while the scale is `none` | root from the code, else `c4` |
| `mcap-to` | select `cursor` "at the cursor", `new-buffer` "new buffer" | `cursor` |
| `mcap-status` | `role="status"` `aria-live="polite"` | |
| `mcap-error` | `role="alert"` | |
| `mcap-code` | `<pre>`, review only | |
| `mcap-cancel`, `mcap-preview`, `mcap-start`, `mcap-insert`, `mcap-close` (×) | buttons | |

State: one atom `{:phase :opts :notes :q :code :restore-bpm :token}`.

| Phase | Enabled fields | Buttons (main one last) | Esc, backdrop click, × |
|---|---|---|---|
| `:setup` | all (BPM disabled while playing) | cancel, **start** | close |
| `:waiting` (MIDI permission) | none | **cancel** | back to setup |
| `:recording` (incl. count-in) | none | **cancel** | discard the take, back to setup |
| `:review` | grid, scale, root, target | cancel, preview, again (`mcap-start`), **insert** | close, discard |

On a phase change, focus the main button. Enter in a field that is not a button or select presses it.
The cancel button does what Esc does.

- **Validation.** Build an argument vector from the fields
  (`[:bars 2 :grid 16 … :scale [:minor :c3]]`, an empty number as nil) and run it through
  `capture/parse-args`. Show `:error` in `mcap-error` without the leading `capture!: `. So
  the dialog and the built-in have the same limits and texts.
- **`open!` `[opts]`**: `close!` if open, remember the opener, merge `capture/defaults`, the tempo and
  `scale-at` with the given `opts` (`:scale :none` overrides the code's scale). With non-empty
  `opts`, press start.
- **Start:** stop a preview; validate; refuse with `an (export :song :realtime) is recording —
  wait until it has finished` when `(:capture @audio/scheduler-state)` is set. Then `:waiting`, a
  new `:token`, `midi/ensure-access!`, and:
  - rejected → setup, error `(capture/access-error-text e)`
  - `(.. access -inputs -size)` is 0 → setup, error `no MIDI input found — connect a keyboard and try again`
  - else `(.resume (audio/get-ctx))`; when stopped and the BPM differs from `(audio/get-bpm)`, store the old tempo in
    `:restore-bpm` (only if not stored yet) and `audio/set-bpm!`; then `midi-capture/start!`, phase `:recording`.

  After each `.then`, do nothing if `:token` has changed: the dialog was closed or cancelled meanwhile.
- **`on-tick`:** write `capture/status-text` to `mcap-status` only when the text changed, so a screen
  reader isn't flooded.
- **`on-done`:** quantise. No steps → setup, error `no notes were played — nothing to insert`. Otherwise `:review`.
- **Review:** `:q` and `:code` from `capture/quantise` and `capture/generate`, again on every change of
  grid, scale or root (and stop a preview). An invalid root shows the error, keeps the old code and
  disables insert. `mcap-status` says `12 notes · 2 bars`, and when the scale doesn't fit
  (`capture/outside-scale`) `outside :minor :c3: e3 — written as note names`.
- **Preview:** `(preview/start! :mix {:id "midi-capture" :code code})`; the button toggles `preview` / `stop preview`.
  Errors go to `mcap-error`. Like every preview, it loops from the current position of the session.
- **Insert at the cursor:** with `view` = `@editor/editor-view` and `pos` = `view.state.selection.main.head`, dispatch
  `{:changes {:from :insert} :selection {:anchor} :userEvent "input.capture" :scrollIntoView true}` from
  `outline/insertion`, then close and focus the view. It is one undo step and isn't evaluated.
- **Insert into a new buffer:** `capture/next-take-name` over the buffer names,
  `buffers/create-buffer!` with `capture/take-buffer-code`. On `{:error reason}` show the reason and stay
  open, so the take isn't lost.
- After inserting, `set-output!` gets `capture/done-text` (`:success`), and the new tempo stays.
- **`close!`:** cancel the take, stop a running capture preview, new `:token`; without an insert and when not playing,
  restore `:restore-bpm`. Focus goes back to the opener.

`snapshot` returns for tests `{:phase :start :startPerf :barDur :clicks :notes :code}` from `take-state`
(`startPerf` = `offset + 1000 × start`; `notes` = messages so far). Timing and clicks are only there while a take runs, so C1 polls them during the take.

### 6. Wiring

- `app.cljs`:
  - `<button id="capture-btn" class="capture-btn" aria-label="capture MIDI notes">midi</button>` after `history-toggle-btn`;
    click → `(capture-dialog/open! {})`.
  - `(capture-dialog/init! {:set-output! set-output!})` next to `snippet-submit-modal/init!`.
  - `:capture!-fn capture-dialog/open!` in the `builtins/init!` call.
  - `(capture-dialog/close!)` first in `make-stop-fn`, so `(stop)` cancels a take.
  - `:midiCapture (fn [] (clj->js (capture-dialog/snapshot)))` in `__REPULSE_APP__`.
- `env/builtins.cljs`: pass `:capture!-fn` through `init!` to `ctx` as `:capture!`, like `:share!`.
- `env/builtins/midi.cljs`: require `repulse.capture` and `[repulse.env.builtins.tracks :as b-tracks]`, and add:

```clojure
"capture!"
(fn [& args]
  (let [opts (capture/parse-args (mapv leval/deep-unwrap args))
        bpm  (audio/get-bpm)
        fail (fn [msg arg]
               (throw (ex-info msg (merge {:type :eval-error}
                                          (select-keys (leval/source-of arg) [:from :to])))))]
    (cond
      @b-tracks/reconciling?
      (fail "capture! is a command, not part of the code — run it in the command bar or press midi" nil)

      (:error opts)
      (fail (:error opts) (nth args (min (:arg opts) (dec (count args))) nil))

      (and (:bpm opts) (audio/playing?) (> (Math/abs (- (:bpm opts) bpm)) 0.05))
      (fail (str "capture!: :bpm " (:bpm opts) " differs from the playing tempo ("
                 (/ (Math/round (* 10 bpm)) 10) ") — leave :bpm out, or stop playback first") nil)

      (nil? capture!)
      (fail "capture! is not available here" nil)          ; the embed

      :else
      (do (capture! opts)
          (if (seq args)
            "MIDI capture: count-in started"
            "MIDI capture: press start in the dialog")))))
```

- `insert-helper.js`: add `"capture!"` to `NON_PATTERN_HEADS`.
- `app/public/css/main.css`: add `.capture-btn` to the `.history-toggle-btn` rules (base, `:hover`) and `.capture-overlay` /
  `.capture-modal` to the `.snippet-submit-overlay` / `.snippet-submit-modal` rules. In the
  modal lay the short fields out in two columns.

### 7. Metadata (CLAUDE.md Rule 3)

`builtin_meta.edn`, in the MIDI section, then `npm run gen:ai-docs`. Side effects are listed, so snippet
previews refuse it without further work.

```clojure
:capture!   {:type "function"
             :detail "(capture!) — play notes on a MIDI keyboard and get code; options start the count-in at once"
             :signature "(capture! [:bars n] [:grid steps] [:bpm n] [:count-in bars] [:click on?] [:scale scale] [:to target] [:channel ch])"
             :doc "Open the MIDI capture dialog: count-in, click, play, and the notes come back as mini-notation, to insert at the cursor or into a new buffer. With options it starts at once. :bars 1–16 (2), :grid steps per bar 8, 12, 16, 24 or 32 (16; 12 and 24 are triplets), :bpm (the session tempo), :count-in bars 0–4 (1), :click true/false (true), :scale [:minor :c3] or :none (from the code at the cursor), :to :cursor or :new-buffer, :channel 1–16 or :all. Run it in the command bar. Requires Chrome or Edge."
             :category "midi"
             :returns "string"
             :side-effects ["midi" "audio" "dom"]
             :examples ["(capture!)" "(capture! :bars 2 :grid 16 :bpm 100)"
                        "(capture! :bars 4 :scale [:minor :c3] :to :new-buffer)"]
             :see-also ["midi-map" "scale" "velocity" "bpm"]}
```

`e2e/builtins-meta.spec.ts`, `builtin_meta_test`, `e2e/gen-examples.spec.ts` (MIDI is mocked there and `(stop)` after each
example closes the dialog) and `scripts/ws7.test.mjs` (the signature parses) pick the name up without an allow-list entry.

### 8. Tests

- **`packages/core/src/repulse/theory_test.cljs`** — step 1.
- **`app/src/repulse/capture_test.cljs`** (new) — register `repulse.capture-test` in **both** lists of
  `packages/core/src/repulse/test_runner.cljs` (`:require` and `run-tests`). The vectors below, each
  with the exact string **and** the round trip: evaluate the code with
  `repulse.lisp.core/eval-string` in `(leval/make-env (fn []) (fn [_]))`, collect
  `core/query-onsets` of every bar without rests, and compare `[onset length note velocity]` with the quantised steps
  (`core/rat step grid`, `core/rat len grid`, `theory/midi->note`).
- **`app/src/repulse/outline_test.cljs`** — `scale-at` and `insertion`.
- **`app/src/repulse/snippets/preview_policy_test.cljs`** — add `"capture!"` to `side-effecting-builtins-are-denied`.
- **`e2e/midi-capture.spec.ts`** (new, full app, `loadLive` + `installMidiMock`). The mock needs no change:
  `receive(bytes, timestamp)` takes any timestamp. Wait until `midiCapture().startPerf` is set, then
  send all notes of the take at once, stamped `startPerf + onset`. Use 240 BPM (1 bar = 1 s).

### 9. Docs

`docs/USAGE.md`: a section *Capture notes from a keyboard* under *MIDI & External I/O*: the flow, the option
table, decisions 5–9 and 13 in user words, that the keyboard isn't played back while recording, the messages.
`docs/ARCHITECTURE.md`: `:capture` in the dispatcher list and the two new namespaces. `README.md`: one line.
`ROADMAP.md` per CLAUDE.md Rule 2.

### Merging with open PRs

Nothing here depends on SMP1 (#264) or DEMO1 (#255). Both touch `app.cljs` (requires and the
`__REPULSE_APP__` object), `builtin_meta.edn`, the generated files and `docs/USAGE.md`; SMP1 also
`main.css` and `test_runner.cljs`. Keep both sides; for generated files take either and run `npm run gen:ai-docs`.

## Reference vectors

Notes are `onset ms, duration ms, MIDI note, velocity`; bar position = ms ÷ (240000 ÷ BPM).
V1–V19 go into `capture_test.cljs`.

| # | BPM · bars · grid · scale | Notes | Expected code |
|---|---|---|---|
| V1 | 120 · 1 · 8 · `[:minor :c3]` | `0 250 48 100`, `250 250 51 100`, `500 250 55 100` | `(->> (~ "0 2 4 ~ ~ ~ ~ ~")⏎     (scale :minor :c3))` |
| V2 | 100 · 2 · 16 · `[:minor :c3]` | `12 140 48 114`, `310 130 51 64`, `440 290 55 89`, `1210 150 60 127`, `2380 160 48 110`, `3010 280 53 76`, `3590 900 46 50` | the code in *Goal* |
| V3 | 120 · 1 · 8 · none | `0 240 60 90`, `500 240 64 95`, `1000 240 67 88`, `1500 240 61 92` | `(~ "c4 ~ e4 ~ g4 ~ cs4 ~")` |
| V4 out of scale | 120 · 1 · 8 · `[:minor :c3]` | `0 250 48 100`, `250 250 52 100`, `500 250 55 100` | `(~ "c3 e3 g3 ~ ~ ~ ~ ~")` |
| V5 held | 120 · 1 · 16 · none | `0 370 60 100`, `375 120 62 100`, `1000 980 64 100` | `(~ "c4@3 d4 ~ ~ ~ ~ e4@8")` |
| V6 chords of unequal notes | 120 · 1 · 8 · none | `0 480 60 120`, `8 240 64 60`, `15 700 67 90`, `1000 250 65 50`, `1004 250 69 45` | `(->> (~ "[c4,e4,g4]@3 ~ [f4,a4] ~ ~ ~")⏎     (velocity (~ "0.9@3 ~ 0.4 ~ ~ ~")))` |
| V7 held bass | 120 · 1 · 8 · none | `0 2000 48 100`, `500 240 60 100`, `1000 240 64 100` | `(~ "c3@2 c4 ~ e4 ~ ~ ~")` |
| V8 boundaries | 120 · 1 · 16 · none | `-62.5 100 60 100`, `187.4 60 62 100`, `187.5 60 64 100`, `1937.4 400 65 100`, `1937.5 300 67 100` | `(~ "c4 d4 e4 ~ ~ ~ ~ ~ ~ ~ ~ ~ ~ ~ ~ f4")` |
| V8b too early | 120 · 1 · 16 · none | `-62.6 600 60 100` | `nil` |
| V9 whole take | 120 · 1 · 16 · none | `0 5000 60 100` | `(~ "c4@16")` |
| V9b | 120 · 2 · 8 · none | `0 5000 60 100`, `0 5000 64 100` | `(slow 2 (~ "[c4,e4]@16"))` |
| V10 spread 20 | 120 · 1 · 8 · none | `0 250 60 80`, `1000 250 62 100` | `(~ "c4 ~ ~ ~ d4 ~ ~ ~")` |
| V11 spread 21 | 120 · 1 · 8 · none | `0 250 60 79`, `1000 250 62 100` | `(->> (~ "c4 ~ ~ ~ d4 ~ ~ ~")⏎     (velocity (~ "0.6 ~ ~ ~ 0.8 ~ ~ ~")))` |
| V12 very soft | 120 · 1 · 8 · none | `0 250 60 3`, `1000 250 62 127` | `(->> (~ "c4 ~ ~ ~ d4 ~ ~ ~")⏎     (velocity (~ "0.1 ~ ~ ~ 1.0 ~ ~ ~")))` |
| V13 below the root | 120 · 1 · 8 · `[:minor :c3]` | `0 250 46 100`, `0 250 43 100`, `500 250 62 100`, `1000 250 24 100` | `(->> (~ "[-3,-1] ~ 8 ~ -14 ~ ~ ~")⏎     (scale :minor :c3))` |
| V14 triplets | 120 · 1 · 12 · none | `0 160 60 100`, `170 160 64 100`, `330 160 67 100`, `1500 400 60 100` | `(~ "c4 e4 g4 ~ ~ ~ ~ ~ ~ c4@2 ~")` |
| V15 accidentals | 120 · 1 · 8 · none | `0 250 51 100`, `500 250 70 100`, `1000 250 1 100` | `(~ "ds3 ~ as4 ~ cs-1 ~ ~ ~")` |
| V16 over the bar line | 120 · 2 · 8 · none | `1750 750 60 120`, `3000 1000 62 60` | `(->> (slow 2 (~ "~ ~ ~ ~ ~ ~ ~ c4@3 ~ ~ d4@4"))⏎     (velocity (slow 2 (~ "~ ~ ~ ~ ~ ~ ~ 0.9@3 ~ ~ 0.5@4"))))` |
| V17 same key twice | 120 · 1 · 8 · none | `0 50 60 100`, `60 200 60 110` | `(~ "c4 ~ ~ ~ ~ ~ ~ ~")` |
| V18 32 steps | 90 · 1 · 32 · `[:dorian :d4]` | `0 80 62 100`, `83.33 80 64 100`, `166.67 80 65 100` | `(->> (~ "0 1 2 ~ … ~")⏎     (scale :dorian :d4))` with 29 rests |
| V19 empty | 120 · 2 · 16 · none | — | `nil` |

(`⏎` is a line break.)

**Messages.** `note-message`: `92 3C 40` → on, channel 3, note 60, velocity 64; `90 3C 00` → off; `85 3C 0A` → off,
channel 6; `B0 01 02` and `F8` → nil. `pair-notes` with end 1: key 60 on at 0 (velocity 100), on again at 0.25 (90), off at 0.5,
a stray off for 61, 64 on at 0.75 (80) → `60: 0–0.25`, `60: 0.25–0.5`, `64: 0.75–1`.

**Timing.** `click-times` with start 10, bar 2.4 s, count-in 1, 2 bars → 12 clicks from 7.6 to 14.2, 0.6 s apart,
accents at 7.6, 10, 12.4; with `:click? false` only the first 4. `plan` stopped at 5 s, 100 BPM, count-in 1 → start
7.6, bar 2.4. Playing with 2 s bars anchored at 0: at 5 s with count-in 1 → 8; at 5.95 s with count-in 0 → 8 (6 is too close).

**Cursor** (`¦` = cursor, code `X⏎     Y` stands for a two-line form):

| Before | `scale-at` | Result |
|---|---|---|
| `(track :lead (->> ¦ (synth :saw) (scale :minor :c3)))` | `[:minor :c3]` | inserted in place, line 2 indented to the code's column |
| `(bpm 120)¦` | nil | on a new line after the form |
| `¦(bpm 120)` | nil | on its own line before the form |
| `(track :lead (sl¦ow 2 (scale :dorian :d4 (seq 0))))` | `[:dorian :d4]` | after `slow`, separated by spaces |
| `(track :a (~ "c4 ¦e4"))` | nil | after the closing quote |
| `(track :a ; he¦re⏎  (seq :bd))` | nil | on a new line after the comment |
| `(track :a (scale "<minor major>" :c3 (seq 0¦)))`, `(… (scale [0 2 3] :c3 …))` | nil | |
| `(track :a (scale :minor :c3 (seq 0)))⏎(track :b (seq 0¦))` | nil | |

**E2E take (E1):** 240 BPM, 2 bars, grid 16, `[:minor :c3]`, count-in 1; notes `5 60 48 114`, `130 50 51 64`, `1000 180 55 127` →

```lisp
(->> (slow 2 (~ "0 ~ 2 ~ ~ ~ ~ ~ ~ ~ ~ ~ ~ ~ ~ ~ 4@3 ~ ~ ~ ~ ~ ~ ~ ~ ~ ~ ~ ~ ~"))
     (scale :minor :c3)
     (velocity (slow 2 (~ "0.9 ~ 0.5 ~ ~ ~ ~ ~ ~ ~ ~ ~ ~ ~ ~ ~ 1.0@3 ~ ~ ~ ~ ~ ~ ~ ~ ~ ~ ~ ~ ~"))))
```

### How the expected values were checked

- **Run:** every vector above, the messages, timing and cursor tables, all `parse-args` error texts and the
  `status-text` / `done-text` strings, with the code of steps 1–3 in a throwaway Node build. Every generated string was
  evaluated with the project's evaluator and its onsets, lengths, notes and velocities matched the quantised
  notes, as they did for 300 random takes. V1, V2, V3, V5, V6, V9, V9b, V13 and V15 also went through `evalToEvents` and `renderOffline`
  on `test-harness.html` (finite, not silent).
- **Run in the real app** with a throwaway prototype of step 4 and the MIDI mock: E1 (string, 12 clicks on the beat), a
  take over a playing session (starts on its bar line), audible click, silence 100 ms after cancel, `:mix`
  preview with and without playback, insertion into a track that then plays, and `take-1` played through `(use :take-1)`.
- **Only reasoned:** the dialog itself (phases, focus, keys, permission errors), the built-in's wrapper and the CSS.

## Files to change

| File | Change |
|---|---|
| `packages/core/src/repulse/theory.cljs`, `theory_test.cljs` | `midi->degree` |
| `app/src/repulse/capture.cljs`, `capture_test.cljs` | new: pure quantiser, generator, arguments, texts |
| `app/src/repulse/outline.cljs`, `outline_test.cljs` | `scale-at`, `insertion` |
| `app/src/repulse/midi.cljs`, `audio/tempo_sync.cljs` | public `event-ms`, `:capture` comment |
| `app/src/repulse/midi_capture.cljs` | new: take controller |
| `app/src/repulse/ui/capture_dialog.cljs` | new: dialog |
| `app/src/repulse/app.cljs` | button, init, `:capture!-fn`, stop, test handle |
| `app/src/repulse/env/builtins.cljs`, `env/builtins/midi.cljs` | `capture!` |
| `app/src/repulse/content/builtin_meta.edn` + `npm run gen:ai-docs` | entry and generated files |
| `app/src/repulse/lisp-lang/insert-helper.js` | `NON_PATTERN_HEADS` |
| `app/public/css/main.css` | button, modal |
| `packages/core/src/repulse/test_runner.cljs` | register `repulse.capture-test` (twice) |
| `app/src/repulse/snippets/preview_policy_test.cljs` | `capture!` is denied |
| `e2e/midi-capture.spec.ts` | new |
| `docs/USAGE.md`, `docs/ARCHITECTURE.md`, `README.md`, `ROADMAP.md` | docs |

## Definition of done

Unit tests (`npm run test`):

- [ ] Note On/Off bytes become messages, and messages become notes, as in *Messages* (`capture_test › note-message`, `› pair-notes`).
- [ ] Onsets snap to the grid at a given BPM, including early, half-step and too-late onsets: V2, V8, V8b, V14 (`capture_test › vectors`).
- [ ] Every vector V1–V19 gives exactly its string, and parsing that string gives back the quantised notes (`capture_test › vectors`, `› round-trip`).
- [ ] With `[:minor :c3]`, C3–E♭3–G3 become `0 2 4` (V1); without a scale, or with one note outside it, only note names are written (V3, V4).
- [ ] A note held for three steps is `@3` (V5); simultaneous notes are one chord with one velocity (V6).
- [ ] Velocity 127 / 64 is written `1.0` / `0.5` (V2); the pattern is missing at a spread of 20 and present at 21 (V10, V11).
- [ ] `midi->degree` inverts `scale` for every scale (`theory_test › midi->degree`).
- [ ] Clicks and start time as in *Timing* (`capture_test › click-times`, `› plan`).
- [ ] `parse-args` accepts the three documented examples and gives the exact text for each invalid option, e.g. `capture!: :grid must be 8, 12, 16, 24 or 32 steps per bar, got 10` (`capture_test › parse-args`).
- [ ] The *Cursor* table holds (`outline_test › scale-at`, `› insertion`).

Playwright (`e2e/midi-capture.spec.ts`):

- [ ] C1: `(capture! :bars 2 :grid 16 :bpm 240 :scale [:minor :c3])` plays 12 clicks ¼ s apart from one bar before `start`, ends by itself after 2 bars and shows E1's code; `captureLive` during the count-in isn't silent.
- [ ] C2: insert puts E1's code at the cursor in `(track :lead (->> ¦ (synth :saw)))`; Alt+Enter gives `track :lead playing`; one undo removes it.
- [ ] C3: target "new buffer" creates `take-1` with `(track :take-1 …)`, and `(use :take-1)` in main plays it.
- [ ] C4: with the cursor in a track with `(scale :dorian :d4 …)`, the dialog preselects `dorian` / `d4`; switching to `none` in review rewrites the code in note names.
- [ ] C5: while a track plays at 240 BPM the take starts on a bar line (`(nextCycleTime − start) / cycleDur` is whole, ± 0.01), the track keeps playing, and `(capture! :bpm 100)` gives the tempo error.
- [ ] C6: preview plays `__preview__`; stop preview, closing and inserting remove it and leave the session as it was.
- [ ] C7: Esc during the take returns to setup with no clicks after 100 ms; `(stop)` closes the dialog; after both, sent notes have no effect and a changed tempo is restored on close.
- [ ] C8: a take without notes shows `no notes were played — nothing to insert` and inserts nothing.
- [ ] C9: no Web MIDI, denied permission and no input (`installMidiMock(page, { inputs: 0 })`) each show their exact message in the dialog, and start works again afterwards.
- [ ] C10: keyboard only: the `midi` button opens the dialog with focus on start, Tab stays inside, Enter starts, and focus returns to the button on Esc.
- [ ] C11: `(capture!)` in the editor buffer gives `Error: capture! is a command, not part of the code — run it in the command bar or press midi`.

General:

- [ ] `capture!` follows CLAUDE.md Rule 3; `check:ai-docs`, `builtins-meta.spec.ts`, `gen-examples.spec.ts` and `npm run test:all` pass; `npx shadow-cljs compile app` has no new warnings; `docs/USAGE.md` documents the flow.
- [ ] **Manual check (owner):** play a 2-bar riff on a real keyboard against the click; the inserted code plays it back recognisably, and notes played on the beat land on the beat (recorded in the PR).
- [ ] The PR description ends with a test protocol (CLAUDE.md Rule 5)

## What NOT to do

- No always-on/retroactive capture — that is SK4.
- No grid detection, mixed grids, or swing/feel preservation — that is SK5.
- No audio (microphone) to code.
- No CC recording into automation lanes; the sustain pedal (CC 64) is ignored.
- No monitoring: REPuLse doesn't sound the keys while you play.
- No separate voices for held notes under a melody (decision 9), no quantise strength, no note editing in the dialog.
- Don't change `repulse.ui.dialog`, the scheduler or the song-export recorder (`audio/capture!`).
