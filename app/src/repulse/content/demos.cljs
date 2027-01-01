(ns repulse.content.demos
  "Demo template data and the `demo` Lisp built-in factory.
   Responsibility: store demo-templates (song demos and sketches); provide a factory
   for the demo builtin fn. Song demos live as plain .lisp files under
   content/songs/ (inlined at compile time); a project demo has several buffers.
   Exports: demo-templates, demo-names, demo-listing, demo-project, project-fns,
   demo-builtin."
  (:require [repulse.lisp.eval :as leval]
            [repulse.audio :as audio]
            [repulse.project :as project]
            [clojure.string :as cstr]
            [shadow.resource :as rc]))

;; Each sketch is a short genre loop that also showcases one group of features —
;; the `;; Shows:` line names them. Keep that line accurate when editing.
(def ^:private sketch-templates
  "The nine genre sketches (before DEMO1 these were all demos): one loop each."
  {:techno
   {:bpm 130
    :code
";; TECHNO — mini-notation drums, euclidean percussion, filtered acid line
;; Shows: (~ \"...\") mini-notation, euclidean, synth :saw, per-track fx, tween
;; Try: change the euclidean 5 to 3 or 7, or the filter :freq to 2000
;; Scale degrees are 0-based: 0 = root, 7 = root an octave up
(bpm 130)

(track :kick (~ \"bd*4\"))

(track :hat
  (->> (~ \"[~ hh]*4\")
       (amp (~ \"0.4 0.6 0.4 0.9\"))))

(track :clap (~ \"~ cp ~ cp\"))

(track :perc
  (->> (euclidean 5 16 :rm 2)
       (amp 0.35)
       (pan 0.4)))

(track :acid
  (->> (scale :minor :c2 (~ \"0 0 [7 0] 3 0 [5 4] 0 6\"))
       (synth :saw)
       (decay 0.18)
       (amp (tween :linear 0.0 0.6 8))   ; fades in over 8 bars
       (fx :filter :freq 900 :q 8)
       (fx :distort :drive 4)))
"}

   :house
   {:bpm 124
    :code
";; HOUSE — Rhodes stabs, offbeat bass, shuffled hats
;; Shows: FM preset :epiano, def + comp voice presets, off, alt, chorus, synth :square
(bpm 124)

(def stab (comp (amp 0.45) (attack 0.005) (decay 0.3)))

(track :kick (~ \"bd*4\"))

(track :clap (~ \"~ cp ~ cp\"))

(track :hat
  (->> (~ \"[~ hh]*4\")
       (amp 0.5)
       (off 0.0625 (amp 0.15))))   ; ghost hat one 16th later

(track :keys
  (->> (alt (chord :minor7 :a3) (chord :minor7 :d3))
       (fast 2)
       (late 0.125)                ; push the stabs onto the offbeat
       (synth :epiano)
       stab
       (fx :chorus 0.4)))

(track :bass
  (->> (scale :minor :a1 (~ \"~ 0 ~ 0 ~ 0 ~ <3 4>\"))
       (synth :square :pw 0.3)
       (amp 0.55)
       (decay 0.15)
       (fx :filter :freq 500 :q 4)))
"}

   :ambient
   {:bpm 72
    :code
";; AMBIENT — Rhodes pads, bell melody, plate reverb and tape echoes
;; Shows: FM presets :epiano / :bell, dattorro-reverb, delay, degrade-by, tween fade-in
(bpm 72)

(track :keys
  (->> (slow 2 (alt (chord :minor7 :a3) (chord :major7 :f3)))
       (synth :epiano)
       (amp (tween :sine 0.0 0.45 4))   ; swells in over 4 bars
       (fx :dattorro-reverb :wet 0.5 :decay 0.85)))

(track :bells
  (->> (scale :minor :a4 (~ \"0 ~ 4 ~ <7 9> ~ 4 2\"))
       (degrade-by 0.3)                 ; drop ~30% of notes, differently each cycle
       (synth :bell)
       (amp 0.25)
       (pan (seq -0.6 0.6))
       (fx :delay :wet 0.35 :time 0.42 :feedback 0.5)))

(track :sub
  (->> (slow 2 (~ \"<a1 f1>\"))
       (attack 1.0)
       (decay 3.5)
       (amp 0.3)))
"}

   :dnb
   {:bpm 174
    :code
";; DRUM & BASS — chopped amen break, pitched slices, chorused saw bass
;; Shows: sound + fmap for sample slices, rate, end, sometimes, degrade-by, fx :chorus
(bpm 174)

(track :break
  (->> (~ \"0 1 2 3 4 5 6 7 8 9 10 11 [12 12] 13 <14 30> 15\")
       (fmap (fn [n] (sound :amencutup n)))   ; numbers → amen slices
       (end 0.8)                              ; tighter chops
       (sometimes (rate 1.5))                 ; pitch up the break on some cycles
       (amp 0.8)))

(track :hat
  (->> (~ \"hh*8\")
       (degrade-by 0.2)
       (amp 0.3)
       (pan (~ \"-0.3 0.3\"))))

(track :bass
  (->> (scale :minor :e1 (~ \"0 ~ ~ 0 ~ ~ <3 5> ~\"))
       (synth :saw)
       (attack 0.01)
       (decay 0.6)
       (amp 0.6)
       (fx :filter :freq 400 :q 3)
       (fx :chorus 0.5)))
"}

   :minimal
   {:bpm 122
    :code
";; MINIMAL — euclidean rhythms, probability, small changes every cycle
;; Shows: euclidean with rotation, degrade-by, choose, sometimes, off, FM :marimba
(bpm 122)

(track :kick (~ \"bd*4\"))

(track :rim
  (->> (euclidean 3 8 :rm 1)
       (amp 0.3)))

(track :hat
  (->> (euclidean 7 16 :hh)
       (degrade-by 0.3)
       (amp (choose [0.15 0.25 0.35]))))   ; new level each cycle

(track :blip
  (->> (scale :dorian :d4 (~ \"0 ~ ~ 4 ~ ~ <7 9> ~\"))
       (off 0.1875 (transpose 12))        ; octave echo, three 16ths later
       (sometimes (late 0.0625))
       (synth :marimba)
       (amp 0.35)
       (pan -0.3)))

(track :bass
  (->> (~ \"~ d2 ~ ~ ~ d2 ~ <~ a1>\")
       (synth :fm :index 2 :ratio 1)
       (amp 0.5)
       (decay 0.12)))
"}

   :dub
   {:bpm 76
    :code
";; DUB — offbeat skank, echo-drenched rimshot, deep sub bass, trombone
;; Shows: delay feedback, reverb, late, synth :square + filter, FM :trombone
(bpm 76)

(track :kick (~ \"bd ~ ~ ~ ~ ~ bd ~\"))

(track :rim
  (->> (~ \"~ ~ ~ ~ rm ~ ~ ~\")
       (amp 0.6)
       (fx :delay :wet 0.5 :time 0.59 :feedback 0.65)   ; dotted-8th echo
       (fx :reverb 0.3)))

(track :hat
  (->> (~ \"~ hh ~ hh ~ hh ~ hh\")
       (amp 0.25)))

(track :skank
  (->> (chord :minor :g3)
       (fast 2)
       (late 0.25)                        ; chords on 2 and 4
       (synth :square :pw 0.2)
       (amp 0.25)
       (decay 0.12)
       (fx :filter :freq 1800)
       (fx :delay :wet 0.3 :time 0.395 :feedback 0.4)))

(track :bass
  (->> (scale :minor :g1 (~ \"0 ~ ~ 0 ~ 3 ~ <4 2>\"))
       (attack 0.01)
       (decay 0.5)
       (amp 0.85)))

(track :horn
  (->> (slow 2 (scale :minor :g3 (~ \"~ ~ 4 3 ~ 2 0 ~\")))
       (synth :trombone)
       (amp 0.4)
       (fx :reverb 0.4)))
"}

   :rock
   {:bpm 118
    :code
";; ROCK — plucked-string guitar through a tube amp and a 4x12 cabinet
;; Shows: Karplus-Strong synth :guitar, defn, fx :amp-sim + :cab, <...> alternation
(bpm 118)

(defn power [pat]                        ; power chord: root + fifth
  (stack pat (transpose 7 pat)))

(track :kick  (~ \"bd ~ ~ ~ bd bd ~ ~\"))
(track :snare (~ \"~ ~ sd ~ ~ ~ sd ~\"))
(track :hat   (->> (~ \"hh*8\") (amp 0.3)))
(track :crash (->> (~ \"<cr ~ ~ ~>\") (amp 0.4)))   ; crash every 4th bar

(track :guitar
  (->> (power (~ \"e2 e2 ~ e2 <g2 a2> ~ <d2 b1> ~\"))
       (synth :guitar)
       (amp 0.7)
       (fx :amp-sim :gain 30 :stages 3 :tonestack :mid-scoop)
       (fx :cab :ir :4x12)))

(track :bass
  (->> (~ \"e1 e1 ~ e1 <g1 a1> ~ <d1 b0> ~\")
       (synth :saw)
       (amp 0.5)
       (decay 0.25)
       (fx :filter :freq 300)))
"}

   :modular
   {:bpm 100
    :code
";; MODULAR — design your own instruments from oscillators, filters and envelopes
;; Shows: defsynth, UGens (saw noise mix lpf hpf), env-perc, env-asr, env + env-gen, arrange
(bpm 100)

(defsynth supersaw [freq]
  (->> (mix (saw freq) (saw (* freq 1.007)))   ; two detuned saws
       (lpf (* freq 4))
       (env-asr 0.05 0.6 0.4)))

(defsynth pluck [freq]
  (->> (saw freq)
       (lpf (* freq 3))
       (env-gen (env [0 1 0.3 0.001] [0.002 0.05 0.4] [:lin :exp :exp]))))

(defsynth tick [freq]
  (->> (noise)
       (hpf 7000)
       (env-perc 0.001 0.04)))

(def verse
  (stack (~ \"bd ~ sd ~\")
         (->> (scale :minor :c3 (~ \"0 2 4 7\"))
              (synth :pluck)
              (amp 0.5))))

(def chorus
  (stack (~ \"bd bd sd [~ bd]\")
         (->> (fast 8 (pure :c4)) (synth :tick) (amp 0.25))
         (->> (slow 2 (chord :minor :c4)) (synth :supersaw) (amp 0.25))
         (->> (scale :minor :c4 (~ \"0 2 3 5 7 5 3 2\"))
              (synth :pluck)
              (amp 0.4))))

(track :song
  (arrange [[verse 4] [chorus 4]]))      ; 4 bars each, then loop
"}

   :experimental
   {:bpm 110
    :code
";; EXPERIMENTAL — the Lisp is the instrument: functions that build patterns
;; Shows: defn, let, fn, fmap, cat, jux, every, rev, sometimes, transpose, bitcrusher
(bpm 110)

(defn phrase [root degrees]
  (->> (scale :dorian root degrees)
       (synth :koto)
       (decay 0.8)))

(track :melody
  (->> (cat (phrase :d4 (~ \"0 2 4 6 7 4 2 0\"))
            (phrase :a3 (~ \"0 ~ 4 ~ 7 ~ 9 7\")))
       (every 4 rev)
       (jux rev)                         ; reversed copy in the right ear
       (amp 0.45)))

(track :rhythm
  (->> (seq :bd :_ :sd :_ :bd :bd :_ :sd)
       (every 3 rev)
       (sometimes (fast 2))))

(track :texture
  (->> (~ \"hh*8\")
       (amp (fmap (fn [n] (/ n 10)) (~ \"2 5 3 8 2 6 4 9\")))   ; numbers → levels
       (pan (~ \"-0.7 0.7\"))
       (fx :bitcrusher :bits 6 :wet 0.6)))

(track :drone
  (let [root (pure :d2)]
    (->> (stack root (transpose 7 root))
         (synth :fm :index 1.5 :ratio 0.5)
         (attack 0.5)
         (decay 3)
         (amp 0.2))))
"}})

;; Phase DEMO1 — song demos: complete pieces with a form and an ending, each built
;; on one idea from harmony. Each file starts with a header block (;; Theory:,
;; ;; Listen for:, ;; Form:, ;; Shows:) — demos_test enforces it.
(def ^:private song-templates
  {:nocturne
   {:bpm 72 :title "Nocturne" :key "D♭ major"
    :idea "ii–V–I chains, tritone substitution, voice-led extended chords"
    :code (rc/inline "repulse/content/songs/nocturne.lisp")}

   :anthem
   {:bpm 102 :title "Anthem" :key "G major → A major" :first-visit true
    :idea "I–V–vi–IV, modal interchange (♭VI–♭VII–I), last chorus up a whole step"
    :code (rc/inline "repulse/content/songs/anthem.lisp")}

   :canon
   {:bpm 80 :title "Canon" :key "D major"
    :idea "ground bass, three-voice canon, sequence by falling fifths, cadences"
    :code (rc/inline "repulse/content/songs/canon.lisp")}

   :bossa
   {:bpm 130 :title "Bossa" :key "A minor" :first-visit true
    :idea "minor ii–V, line cliché Am–Am(maj7)–Am7–Am6, chromatic descent"
    :code (rc/inline "repulse/content/songs/bossa.lisp")}

   :blues
   {:bpm 96 :title "Blues" :key "E"
    :idea "12-bar blues with quick change and turnaround, blues scale over dominant chords"
    :code (rc/inline "repulse/content/songs/blues.lisp")}

   :cinema
   {:bpm 70 :title "Cinema" :key "D minor"
    :idea "i–♭VI–♭III–♭VII, chromatic mediant, pedal point, suspensions, Picardy third"
    :code (rc/inline "repulse/content/songs/cinema.lisp")}

   :aurora
   {:bpm 60 :title "Aurora" :key "D Lydian"
    :idea "Lydian ♯4 colour over a pedal; loops of 5, 7, 11 and 13 cycles never align"
    :code (rc/inline "repulse/content/songs/aurora.lisp")}

   :lofi
   {:bpm 82 :title "Lo-fi" :key "F major" :first-visit true
    :idea "jazz 9th/11th chords, borrowed minor iv (B♭m6), chromatic passing chord"
    :code (rc/inline "repulse/content/songs/lofi.lisp")}

   :odyssey
   {:bpm 140 :title "Odyssey" :key "E dorian"
    :idea "7/8 and 5/4 meters, 3:4 polyrhythm, quartal harmony"
    :code (rc/inline "repulse/content/songs/odyssey.lisp")}

   :sunrise
   {:bpm 138 :title "Sunrise" :key "A minor"
    :idea "i–♭VI–♭III–♭VII, suspended arpeggios, dominant pedal, tension → release"
    :buffers [[:main    (rc/inline "repulse/content/songs/sunrise/main.lisp")]
              [:drums   (rc/inline "repulse/content/songs/sunrise/drums.lisp")]
              [:harmony (rc/inline "repulse/content/songs/sunrise/harmony.lisp")]
              [:lead    (rc/inline "repulse/content/songs/sunrise/lead.lisp")]]}})

(def demo-templates
  "keyword → template. Every template has :kind (:song | :sketch), :bpm and exactly
   one of :code (one buffer) or :buffers (an ordered [[name code] …] project whose
   first buffer is :main). :first-visit true marks the demos the first visit picks."
  (merge (into {} (map (fn [[k v]]
                         [k (cond-> (assoc v :kind :sketch)
                              (#{:house :techno} k) (assoc :first-visit true))]))
               sketch-templates)
         (into {} (map (fn [[k v]] [k (assoc v :kind :song)])) song-templates)))

(defn demo-names
  "Sorted names (strings) of the demos of one kind."
  [kind]
  (sort (keep (fn [[k v]] (when (= kind (:kind v)) (name k))) demo-templates)))

(defn demo-listing
  "The (demo) listing: songs and sketches, each sorted."
  []
  (str "songs: " (cstr/join " " (demo-names :song))
       " · sketches: " (cstr/join " " (demo-names :sketch))))

(defn main-code
  "The code a demo puts in the main buffer."
  [{:keys [code buffers]}]
  (or code (second (first buffers))))

(defn demo-project
  "The project a demo loads: one main buffer for a :code demo, every buffer of a
   :buffers demo (main active). Pure — uses repulse.project."
  [{:keys [code buffers]}]
  (let [[[_ main] & more] (or buffers [[:main code]])
        p (reduce (fn [p [n c]] (:ok (project/add-buffer p (name n) c)))
                  (assoc-in (project/empty-project) [:buffers 0 :code] main)
                  more)]
    (:ok (project/set-active p "main"))))

;; Project hooks, wired by app.cljs (repulse.content must not require repulse.ui.*):
;; {:current-project   (fn [] project)
;;  :replace-project!  (fn [project])     — swap every buffer (repulse.ui.buffers)
;;  :evaluate-project! (fn [])}           — evaluate from main, like Alt+Enter
(defonce project-fns (atom nil))

(defn- load-project-demo!
  "Replace the open project with the demo's buffers and evaluate it from main."
  [tpl]
  (let [{:keys [replace-project! evaluate-project!]} @project-fns]
    (replace-project! (demo-project tpl))
    (js/setTimeout #(evaluate-project!) 50)))

(defn- load-code-demo!
  "Put a one-buffer demo into the editor and evaluate it. With several buffers
   open, the project is first replaced by a single main buffer, so the old
   buffers stop playing through (use …)."
  [editor-view-atom evaluate-ref code tpl]
  (let [{:keys [current-project replace-project!]} @project-fns]
    (if (and current-project
             (> (count (:buffers (current-project))) 1))
      (replace-project! (demo-project tpl))
      (when-let [view @editor-view-atom]
        (.dispatch view
                   #js {:changes #js {:from 0
                                      :to   (.. view -state -doc -length)
                                      :insert code}})))
    (js/setTimeout #(when-let [f @evaluate-ref] (f code)) 50)))

(defn demo-builtin
  "Returns the Lisp `demo` built-in fn.
   editor-view-atom — atom holding the current CodeMirror EditorView.
   evaluate-ref     — atom holding the evaluate! fn (populated after eval-orchestrator init).
   Project demos use the hooks in project-fns."
  [editor-view-atom evaluate-ref]
  (fn [& args]
    (let [kw (when (seq args) (leval/unwrap (first args)))]
      (if (nil? kw)
        (demo-listing)
        (if-let [{:keys [bpm code buffers] :as tpl} (get demo-templates kw)]
          (if (and buffers (nil? (:replace-project! @project-fns)))
            (str "demo :" (name kw) " is a project — it needs the editor with buffers")
            (do
              ;; Drop the previous demo's tracks, buses and per-track fx —
              ;; evaluation only replaces tracks the new code names.
              (audio/stop!)
              (audio/set-bpm! bpm)
              (if buffers
                (load-project-demo! tpl)
                (load-code-demo! editor-view-atom evaluate-ref code tpl))
              (str "=> loaded demo :" (name kw)
                   (when buffers (str " — project with buffers "
                                      (cstr/join " " (map (comp name first) buffers)))))))
          (str "unknown demo :" (name kw) " — " (demo-listing)))))))
