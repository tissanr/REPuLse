;; AURORA — generative ambient in D Lydian, 60 bpm, plays until you stop it
;; Theory: no chord progression at all. A D pedal holds still while clusters drift
;;         above it, each built from four notes of D Lydian (D E F# G# A B C#).
;;         The G# — the raised fourth that makes Lydian bright and floating — sits in
;;         most of them. Every layer is a loop of a different prime length (5, 7, 11
;;         and 13 bars), so the layers never line up the same way twice.
;; Listen for: the G# rubbing gently against the D drone; the bell, theremin and
;;         clusters drifting in and out of phase; the filter breathing on the drone
;; Form: one 385-bar section that loops (:end :loop) — about 25 minutes before it
;;       starts again; (stop) ends it
;; Shows: slow with prime lengths, polymeter, randcat, wchoose, irand, brand-by, rand-l,
;;        degrade-by-with, euclidish, a custom (signal …), perlin + range + segment on
;;        cutoff, rangex, to-bipolar / from-bipolar, auto-pan, :pad :bell :theremin
;; Try: change the 7 in the clusters to 6 and hear the pattern start to repeat
(bpm 60)

;; ── The pedal ───────────────────────────────────────────────────────────────────
(track :drone
  (->> (slow 2 (~ "[d2,a2]"))
       (synth :pad) (attack 2.5) (decay 9) (release 3)
       (cutoff (segment 1 (range 350 1100 perlin)))   ; breathes, never the same twice
       (amp 0.28)))

;; ── Clusters: four Lydian notes each, one every 7 bars ──────────────────────────
(def clusters
  (~ "<[e4,fs4,a4,b4] [d4,gs4,a4,cs5] [fs4,gs4,b4,e5] [a3,e4,gs4,b4] [d4,e4,fs4,a4]>"))

(track :clusters
  (->> (slow 7 clusters)
       (synth :pad) (attack 3) (decay 12)
       (cutoff (segment 1 (rangex 600 2400 (slow 11 sine))))
       (amp 0.22)
       (pan (range -0.5 0.1 (from-bipolar (slow 7 sine2))))
       (room 0.5) (size 0.9)))

;; ── Bell: a five-bar phrase, some notes left out at random ──────────────────────
(track :bell
  (->> (slow 5 (~ "d5 ~ a5 gs5 ~ e5 ~ ~ fs5 ~ ~ ~ b4 ~ cs5 ~"))
       (degrade-by-with (slow 3 perlin) 0.3)   ; gaps that come and go in clumps
       (synth :bell) (amp 0.24)
       (pan (mul 0.5 (to-bipolar (slow 9 perlin))))
       (delay 0.35) (delay-sync 3/4) (delay-feedback 0.55)
       (room 0.45) (orbit 1)))

;; ── Theremin: an eleven-bar line that slides from note to note ──────────────────
(track :theremin
  (->> (slow 11 (~ "fs5 ~ gs5 ~ a5 ~ ~ e5 ~ cs5 ~"))
       (synth :theremin)
       (vib-mod (segment 1 (signal (fn [t] (* 0.04 (mod t 5))))))   ; widens, resets
       (amp 0.35) (room 0.5) (size 0.9)))

;; ── Sparkle: 3 against 5 on one grid, stretched over 13 bars, chosen at random ──
(track :sparkle
  (->> (randcat (polymeter [:d6 :a5 :e6] [:gs5 :cs6 :fs5 :b5 :e6])
                (polymeter [:a5 :e6] [:gs5 :fs6 :b5])
                (segment 6 (wchoose [[3 :gs5] [2 :cs6] [2 :e6] [1 :a5]]))
                (scale :lydian :d5 (segment 4 (irand 7))))
       (slow 13)
       (mask (segment 4 (brand-by 0.8)))
       (synth :bell) (amp 0.14)
       (pan (fmap (fn [v] (- (first v) 0.5)) (segment 1 (rand-l 1))))
       (room 0.6) (orbit 1)))

;; ── Wind: soft pink noise, panned slowly across the room ────────────────────────
(track :wind
  (->> (euclidish 3 8 1/2 (pure (noise :color :pink)))   ; three uneven breaths
       (attack 1.5) (decay 4)
       (lpf (segment 2 (range 500 1500 (slow 13 tri))))
       (amp 0.12)
       (fx :auto-pan 0.7 :sync 4)))

;; ── Form: one long section, looped ──────────────────────────────────────────────
(song
  (section :sky 385 :all)
  :end :loop)
