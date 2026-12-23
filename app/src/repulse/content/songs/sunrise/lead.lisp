;; SUNRISE · lead — the hook
;; Theory: the hook outlines each chord (A C E over Am, C F A over F …) and leans on
;;         the top note of the chord before it moves; over G it climbs to G5.
;; Shows: :supersaw lead with lp-env, the same tune softened on :pluck for the breakdown

(def hook
  (~ "<[e5 ~ c5 e5 ~ a5 ~ g5] [e5@4 d5@2 c5@2] [c5 ~ a4 c5 ~ f5 ~ e5] [c5@4 d5@2 e5@2]
       [e5 ~ c5 e5 ~ g5 ~ e5] [g5@4 a5@2 b5@2] [d5 ~ b4 d5 ~ g5 ~ d5] [g5@4 ~@4]>"))

(track :lead
  (->> hook
       (synth :supersaw) (unison 5) (detune 18)
       (lpf 3200) (lp-env 1.5) (lp-decay 0.3) (decay 0.6)
       (amp 0.17) (delay 0.25) (delay-sync 3/16) (room 0.3) (orbit 1)))

(track :lead-soft
  (->> hook
       (synth :pluck) (decay 0.9)
       (amp 0.24) (pan 0.25)
       (delay 0.4) (delay-sync 3/8) (delay-feedback 0.55)))
