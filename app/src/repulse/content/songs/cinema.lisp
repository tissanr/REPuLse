;; CINEMA — film cue in D minor, 70 bpm, ~2:20
;; Theory: the epic minor loop i–♭VI–♭III–♭VII (Dm B♭ F C). The rise shifts to D♭
;;         major, a "chromatic mediant": a chord a third away that shares just one
;;         note (F), so the floor seems to tilt. Over a D pedal in the low strings the
;;         chords change above it; sus4 chords hold the fourth and then fall to the
;;         third. The last chord is D MAJOR in a minor piece: a Picardy third.
;; Listen for: the low D that never moves in the opening and the ending; the D♭ chord
;;         in the rise; G falling to F# over the last chord (sus4 → major third)
;; Form: dawn 8 · theme 8 · rise 8 · climax 8 · after 4 · amen 4 (quiet → climax → rest)
;; Shows: :strings :brass-pad :sweep-pad :trumpet, synth timpani and taiko (tune, tone,
;;        decay), automate crescendo with (ramp :exp …), master dattorro-reverb, eq,
;;        width and limiter, slash chords, penv, within, range2
;; Try: (play-from :climax), or change the last chord "D" to "Dm" and hear the difference
(bpm 70)

;; ── Harmony: one chord per bar ──────────────────────────────────────────────────
(def dawn   "Dm Bb/D Gm/D Dm Dm Bb/D Gm/D A")
(def theme  "Dm Bb F C Dm Bb F C")
(def rise   "Gm Bb Db Db Gm Bb Db C")
(def climax "Dm Bb F C Db Bb Csus4 C")
(def after  "Dm Bb F Asus4")
(def amen   "Gm/D Dsus4 D D")
(def changes (str "<" dawn " " theme " " rise " " climax " " after " " amen ">"))

;; ── Tunes ───────────────────────────────────────────────────────────────────────
(def theme-tune
  (~ "<[a4@3 d5] [f5@2 e5 d5] [c5@3 a4] [g4@2 e5@2]
       [a4@3 d5] [f5@2 g5 a5] [c6@2 a5 f5] [g5@4]>"))
(def rise-tune
  (~ "<[g4@3 bb4] [d5@2 c5 bb4] [ab4@3 f4] [db5@4]
       [g4@3 bb4] [d5@2 f5 d5] [f5@2 ab5@2] [g5@4]>"))
(def climax-tune
  (~ "<[d5@3 a5] [bb5@2 a5 f5] [a5@3 c6] [g5@4]
       [ab5@3 f5] [f5@2 d5 bb4] [c5@2 f5@2] [e5@4]>"))
(def after-tune (~ "<[a4@4] [bb4@2 d5@2] [c5@4] [d5@4]>"))
(def amen-tune  (~ "<[d5@2 bb4@2] [g5@4] [fs5@4] ~>"))

;; ── Orchestra ───────────────────────────────────────────────────────────────────
(track :pedal                               ; the low D that holds still
  (->> (~ "d2") (synth :strings) (sub-osc 0.4) (lpf 900) (attack 0.6) (decay 4)
       (amp 0.45)))

(track :basses
  (->> (root-notes 2 changes) (synth :strings) (lpf 900) (attack 0.3) (decay 4)
       (amp 0.42)))

(track :pad
  (->> (voicing {:anchor :a4} changes)
       (synth :sweep-pad) (amp 0.14)
       (pan (range2 -0.35 0.35 (slow 8 sine2)))))   ; drifts slowly across

(track :brass
  (->> (voicing {:anchor :f4 :mode :below} changes)
       (struct "t ~ ~ [~ t]")
       (synth :brass-pad) (amp 0.2) (pan 0.2)))

(defn strings-line [tune]
  (->> tune (synth :strings) (attack 0.15) (decay 2) (release 1.2) (amp 0.34)))

(track :theme   (strings-line (late 8 theme-tune)))
(track :rising  (strings-line (late 16 rise-tune)))
(track :horn    (->> (late 24 climax-tune) (synth :trumpet) (amp 0.34)
                     (penv -1) (p-decay 0.06)            ; each note scoops up into pitch
                     (room 0.3)))
(track :octave  (strings-line (transpose -12 (late 24 climax-tune))))
(track :after   (strings-line (late 32 after-tune)))
(track :amen    (strings-line (late 36 amen-tune)))

;; ── Percussion: synth timpani and taiko ─────────────────────────────────────────
(track :timpani
  (->> (~ "lt ~ ~ ~ ~ ~ [lt lt] ~")
       (tune -14) (tone 0.3) (decay 1.4) (amp 0.3)))
(track :roll
  (->> (~ "lt*16") (tune -14) (tone 0.25) (decay 0.5) (amp 0.22)
       (velocity (segment 16 (range 0.5 1 saw)))))   ; each bar swells
(track :taiko
  (->> (~ "bd ~ [~ bd] ~ bd bd ~ [mt mt]")
       (within 3/4 1 (ply 2))               ; the last beat doubles up
       (tune -6) (tone 0.15) (decay 0.9) (amp 0.3)))
(track :cymbal (->> (~ "<cr ~ ~ ~>") (amp 0.25) (room 0.5)))

;; ── Hall ────────────────────────────────────────────────────────────────────────
(master
  (fx :eq :low 2 :low-freq 90 :mid -2 :mid-freq 450)
  (fx :dattorro-reverb :wet 0.25 :decay 0.75)
  (fx :width 1.25)
  (fx :limiter -1))

;; ── Form ────────────────────────────────────────────────────────────────────────
(song
  (section :dawn   8 [:pedal :pad]
    (automate :pad :amp (ramp :exp 0.03 0.14)))
  (section :theme  8 [:basses :pad :theme :timpani])
  (section :rise   8 [:basses :pad :brass :rising :roll]
    (automate :roll :amp (ramp :exp 0.03 0.3))
    (automate :brass :amp (ramp :exp 0.06 0.22)))
  (section :climax 8 [:basses :pad :brass :horn :octave :taiko :timpani :cymbal])
  (section :after  4 [:basses :pad :after]
    (automate :pad :amp (ramp :linear 0.14 0.08)))
  (section :amen   4 [:pedal :pad :amen :timpani]
    (fill :timpani 3 :_))
  :end :stop)
