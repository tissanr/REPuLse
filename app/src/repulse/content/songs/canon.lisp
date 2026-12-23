;; CANON — baroque canon over a ground bass in D major, 80 bpm, ~2:15
;; Theory: a two-bar ground bass, one chord per beat: I–V–vi–iii–IV–I–IV–V
;;         (D A Bm F#m G D G A). Three voices play the same melody, each entering
;;         two bars (one ground) after the last — a canon at the unison. The episode
;;         is a sequence by falling fifths (D G C#° F#m Bm Em A D): one motif, moved
;;         down the scale with the roots. A IV–V–I cadence closes the piece.
;; Listen for: the second voice entering at bar 7 and the third at bar 9 with the same
;;         tune; the motif stepping down in the episode; the final rolled D chord
;; Form: ground 4 · entries 2 + 2 · canon 16 · episode 8 · canon 8 · cadence 4
;; Shows: Lisp as score — defn voice, map and reduce build the voices, late entries,
;;        scale-transpose sequence, run, mask, off, layer, rolled-by,
;;        :harp :lute :mandolin :pizz :strings
;; Try: (play-from :episode), or give the third voice another instrument
(bpm 80)

;; ── The ground: one chord per beat, two bars ────────────────────────────────────
(def ground-chords "<[D A Bm F#m] [G D G A]>")
(def ground-bass   (~ "<[d3 a2 b2 fs2] [g2 d2 g2 a2]>"))

;; ── The canon melody: eight two-bar phrases over the ground ─────────────────────
(def phrases
  ["[a4 cs5 d5 fs5] [g5 fs5 g5 e5]"
   "[d5 e5 cs5 e5 b4 d5 a4 cs5] [b4 d5 a4 fs4 b4 d5 cs5 e5]"
   "[d5 ~ e5 fs5 d5 b4 cs5 a4] [g4 b4 a4 d5 b4 g5 a5 e5]"
   "[fs5 a5 e5 a5 d5 fs5 cs5 e5] [d5 g5 a5 fs5 g5 b5 a5 cs6]"
   "[d6@2 a5 fs5 b5@2 fs5 d5] [g5 d5 a4 d5 b4 d5 cs5 e5]"
   "[fs5 d5 e5 cs5 d5 b4 cs5 a4] [b4 g4 a4 fs4 g4 b4 a4 e5]"
   "[a4@2 e5@2 d5 fs5 cs5 a4] [b4@2 a4@2 b4 d5 e5@2]"
   "[d5@2 e5@2 fs5@2 cs5@2] [d5@2 d5@2 b4@2 a4@2]"])

;; one 16-bar line: "<phrase1 phrase2 …>"
(def melody (~ (str "<" (reduce (fn [acc p] (str acc " " p)) phrases) ">")))

;; voice n enters 2·n bars after the first, which starts after the 4-bar ground
(defn voice [n inst side]
  (->> (late (+ 4 (* 2 n)) melody)
       (synth inst)
       (pan side)
       (amp 0.9) (gain 1.3)
       (room 0.25) (size 0.6)))

(def voices
  (map (fn [v] (apply voice v))
       [[0 :harp -0.5] [1 :lute 0.5] [2 :mandolin 0]]))

;; ── The episode: one motif moved down the circle of fifths ──────────────────────
(def fifths "<D G C#dim F#m Bm Em A D>")
(def motif (~ "[4 2 0 2] [4 6 5 4]"))
(defn sequence [shift]
  (->> motif
       (scale-transpose "<0 -4 -1 -5 -2 -6 -3 -7>" :major)   ; follow the roots
       (scale-transpose shift :major)
       (scale :major :d5)))

;; ── The cadence: IV – V – I ─────────────────────────────────────────────────────
(def cadence "<G A7 D D>")

;; ── Instruments ─────────────────────────────────────────────────────────────────
(defn continuo [notes]                      ; plucked and bowed, like cello + theorbo
  (stack (->> notes (synth :pizz) (amp 1) (gain 2))
         (->> notes (synth :strings) (attack 0.03) (decay 0.6) (lpf 900) (amp 0.35))))

(track :bass   (->> (continuo ground-bass) (velocity (~ "1 0.8 0.9 0.8"))))
(track :pad    (->> (voicing {:anchor :a4} ground-chords)
                    (synth :strings) (attack 0.08) (decay 1.2) (amp 0.28)))
(track :v1     (nth voices 0))
(track :v2     (nth voices 1))
(track :v3     (nth voices 2))

(track :seq-hi (->> (sequence 0) (synth :harp) (pan -0.4) (amp 0.9) (gain 1.2) (room 0.25)))
(track :seq-lo (->> (sequence -2) (synth :lute) (pan 0.4) (amp 0.8) (gain 1.2)
                    (off 1/8 (amp 0.1))))   ; a soft echo one eighth later
(track :ep-bass (continuo (struct "t ~ t ~" (root-notes 2 fifths))))
(track :ep-pad  (->> (voicing {:anchor :a4} fifths)
                     (synth :strings) (attack 0.2) (decay 3) (amp 0.27)))

(track :cad-bass (continuo (struct "t ~ t ~" (root-notes 2 cadence))))
(track :cad-pad  (->> (voicing {:anchor :a4} cadence)
                      (synth :strings) (attack 0.2) (decay 4) (amp 0.3)))
(track :cad-tune (->> (late 40 (~ "<[d5 b4 g4 b4] ~ [fs5@4] ~>"))
                      (synth :harp) (amp 0.9) (gain 1.2) (room 0.3)))
(track :cad-run  (->> (scale :mixolydian :a4 (run 8))    ; A B C# D E F# G A over A7
                      (mask "<~ t ~ ~>")
                      (synth :lute) (amp 0.9) (gain 1.2) (room 0.3)))
(track :final    (->> (chord "<~ ~ D ~>")
                      (layer identity (add -12))           ; and the same an octave down
                      (rolled-by 1/4)                      ; the last chord, strummed
                      (synth :harp) (amp 0.7) (gain 1.2) (room 0.4)))

;; ── Form ────────────────────────────────────────────────────────────────────────
(song
  (section :ground  4 [:bass :pad])
  (section :voice1  2 [:bass :pad :v1])
  (section :voice2  2 [:bass :pad :v1 :v2])
  (section :canon  16 [:bass :pad :v1 :v2 :v3])
  (section :episode 8 [:ep-bass :ep-pad :seq-hi :seq-lo])
  (section :reprise 8 [:bass :pad :v1 :v2 :v3]
    (automate :pad :amp (ramp :linear 0.28 0.38)))
  (section :cadence 4 [:cad-bass :cad-pad :cad-tune :cad-run :final])
  :end :stop)
