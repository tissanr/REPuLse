;; ODYSSEY — math rock in E dorian, 140 bpm, ~1:45
;; Theory: odd meters — the A part is in 7/8, counted 2+2+3 (one bar = one cycle
;;         split into 7 steps), the B part in 5/4 (5 steps). The chords are quartal:
;;         stacked fourths (E A D G, with a B on top — the "So What" shape) instead of
;;         thirds, so they sound open and unresolved. E dorian is E minor with a
;;         bright C#. The coda plays 3 against 4.
;; Listen for: the long-short limp of 2+2+3; in A′ the glass riff starting one step
;;         further on every bar (iter); the B part suddenly feeling faster; 3 against 4
;; Form: intro 4 · A 16 (7/8) · B 16 (5/4) · A′ 16 (7/8) · coda 8 (3 against 4)
;; Shows: timecat, polymeter, iter, rot, palindrome, rev, run, within, ply, jux, jux-by,
;;        defsynths from UGens (square tri sin saw mix delay-node env-gen env env-asr
;;        env-perc) through fold, chebyshev, distort and ring-mod, :sync-lead :fm-bass
;; Try: (play-from :b), or change (iter 7 …) to (iter 4 …)
(bpm 140)

;; ── Instruments built from UGens ────────────────────────────────────────────────
;; (a defsynth voice is levelled with the per-event gain — amp does not reach it)
(defsynth glass [freq]
  (->> (mix (square freq) (tri (* freq 2)))
       (lpf (* freq 4))
       (env-gen (env [0 1 0.35 0] [0.004 0.12 0.5] [:lin :exp :exp]))))

(defsynth hum [freq]
  (let [body (mix (sin freq) (saw (* freq 0.5)))]
    (->> (mix body (delay-node 0.012 body))   ; a short comb for width
         (lpf 1400)
         (env-asr 0.3 0.7 0.8))))

(defsynth tick [freq]
  (->> (sin (* freq 8)) (env-perc 0.001 0.03)))

;; ── 7/8: 2 + 2 + 3 ──────────────────────────────────────────────────────────────
(def riff (timecat [2 (seq :e2 :e3)] [2 (seq :e2 :d3)] [3 (seq :e2 :b2 :a2)]))
(def quartal-a
  (~ "<[e3,a3,d4,g4,b4] [e3,a3,d4,g4,b4] [fs3,b3,e4,a4,cs5] [d3,g3,cs4,fs4,a4]>"))
(def tune-a (~ "<[b4 ~ d5 ~ e5 fs5 e5] [d5 ~ b4 ~ a4 ~ ~]>"))

(track :kick7  (->> (~ "bd ~ bd ~ ~ ~ ~") (amp 1) (gain 1.3)))
(track :snare7 (->> (~ "~ ~ ~ ~ sd ~ ~") (amp 1)))
(track :hats7  (->> (~ "hh*7") (amp (~ "0.8 0.3 0.65 0.3 0.7 0.3 0.4"))))

(track :bass7  (->> riff (synth :fm-bass) (accent (~ "1 0 1 0 1 0 0")) (amp 0.14)))
(track :riff7  (->> riff (transpose 12) (iter 7)                ; A′: one step later per bar
                    (synth :glass) (gain 0.025) (jux-by 0.5 (late 1/7))
                    (fx :waveshape :curve (fold) :drive 3 :mix 0.5)
                    (fx :distort :drive 3 :mix 0.25)))
(track :chords7
  (->> quartal-a (struct "t ~ t ~ t ~ ~") (synth :hum) (gain 0.02)
       (fx :waveshape :curve (chebyshev 3) :drive 1.5 :mix 0.3)))
(track :lead7  (->> tune-a (synth :glass) (gain 0.05) (jux rev)))
(track :lead7b (->> tune-a (palindrome) (rot 2) (synth :sync-lead) (amp 0.35)))

;; ── 5/4 ─────────────────────────────────────────────────────────────────────────
(def quartal-b
  (~ "<[b2,e3,a3,d4,fs4] [a2,d3,g3,cs4,e4] [fs2,b2,e3,a3,cs4] [e2,a2,d3,g3,b3]>"))
(def tune-b (~ "<[e5 ~ fs5 g5 a5] [b5 ~ a5 ~ fs5] [g5 ~ e5 d5 e5] [e5 ~ ~ ~ ~]>"))

(track :kick5  (->> (~ "bd ~ ~ bd ~") (amp 1) (gain 1.3)))
(track :snare5 (->> (~ "~ ~ sd ~ sd") (amp 1)))
(track :hats5  (->> (~ "hh*5") (amp (~ "0.8 0.4 0.6 0.4 0.5"))))
(track :bass5  (->> (root-notes 2 "<Bsus4 A Bm7 Em7>") (struct "t ~ t t ~")
                    (synth :fm-bass) (amp 0.16)))
(track :chords5 (->> quartal-b (struct "t ~ ~ t ~") (synth :hum) (gain 0.02)))
(track :lead5  (->> tune-b
                    (whenmod 8 4 (within 0 2/5 (transpose 12)))   ; 2nd time: up an octave
                    (synth :sync-lead) (amp 0.4) (delay 0.2) (delay-sync 1/5)))

;; ── Coda: three against four ────────────────────────────────────────────────────
(track :four   (->> (~ "bd sd bd sd") (amp 1)))
(track :three  (->> (polymeter [:e5 :b4 :d5] [:a4 :g4 :fs4 :e4])   ; 3 steps a bar
                    (rev)
                    (synth :glass) (gain 0.12)))
(track :ticks  (->> (~ "x*12") (fmap (fn [_] :e4)) (synth :tick) (gain 0.2)
                    (fx :ring-mod 0.4 :freq 330)))
(track :drone  (->> (~ "[e2,b2]") (synth :hum) (gain 0.05)))
(track :rolls  (->> (~ "sd*4") (ply 2) (amp 0.3)))

;; ── Form ────────────────────────────────────────────────────────────────────────
(song
  (section :intro 4 [:hats7 :bass7]
    (fill :kick7 1 (~ "bd ~ bd ~ bd bd bd")))
  (section :a    16 [:kick7 :snare7 :hats7 :bass7 :chords7 :lead7])
  (section :b    16 [:kick5 :snare5 :hats5 :bass5 :chords5 :lead5]
    (fill :rolls 1 (->> (~ "sd*5") (ply 2) (amp (~ "0.2 0.3 0.4 0.5 0.6")))))
  (section :a2   16 [:kick7 :snare7 :hats7 :bass7 :chords7 :riff7 :lead7b]
    (fill :lead7b 1 (->> (scale :dorian :e5 (run 7)) (synth :sync-lead) (amp 0.35))))
  (section :coda  8 [:four :three :ticks :drone]
    (automate :drone :gain (ramp :linear 0.05 0) :bars [4 8])
    (fill :four 1 (~ "bd ~ ~ ~")))
  :end :stop)
