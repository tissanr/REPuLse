;; BOSSA — bossa nova in A minor, A–B–A, 130 bpm, ~1:50
;; Theory: a "line cliché": the chord stays A minor while one inner voice falls
;;         A – G# – G – F# (Am, Am(maj7), Am7, Am6); the same line returns on D minor.
;;         The minor ii–V Bm7♭5 – E7♭9 leads home to Am. In the B part the roots fall
;;         chromatically F – E – E♭ – D – D♭ – C, with D♭7 as a tritone sub for G7.
;; Listen for: the falling inner voice in the guitar and the flute (G#, G, F#);
;;         the F over E7♭9 (the ♭9); the bass sliding down by half steps in B
;; Form: intro 4 · A 16 · B 16 · A 16 · coda 8
;; Shows: :nylon comping via struct + 2-bar clave, timecat bass rhythm, :flute with vib,
;;        :reed counter-line with arp-with, glide and vowel, euclid-legato-rot conga,
;;        transpose patterns, bpf + nudge on the shaker
;; Try: (play-from :b), or change the clave to (euclidean 5 16 :rim)
(bpm 130)

;; ── Harmony: one chord per bar ──────────────────────────────────────────────────
(def intro "Am Am Bm7b5 E7b9")
(def a "Am AmM7 Am7 Am6 Bm7b5 E7b9 Am6 Am6 Dm DmM7 Dm7 Dm6 Bm7b5 E7b9 Am6 E7b9")
(def b "Dm7 G7 Cmaj7 Fmaj7 Bm7b5 E7b9 Am7 Am7 Fmaj7 E7 Ebmaj7 D7 Dm7 Db7 Cmaj7 E7b9")
(def coda "Dm7 E7b9 Am AmM7 Am7 Am6 Am6 Am6")
(def changes (str "<" intro " " a " " b " " a " " coda ">"))

;; ── Tunes (each starts after the intro, hence late 4) ───────────────────────────
(def tune-a
  (~ "<[e5@3 c5 b4@2 a4@2] [gs5@4 e5@2 c5 b4] [g5@4 e5@2 c5 a4] [fs5@6 e5 d5]
       [d5@3 f5@3 a5 g5] [f5@4 e5@2 d5 c5] [c5@4 b4@2 a4@2] [~@6 e5 a5]
       [a5@3 f5 e5@2 d5@2] [cs5@4 d5@2 e5 f5] [c6@4 a5@2 f5 d5] [b5@6 a5 g5]
       [f5@3 d5@3 b4 c5] [d5@4 c5@2 b4 gs4] [a4@8] [~@4 b4 d5 f5 gs5]>"))

(def tune-b
  (~ "<[f5@3 e5 d5@2 c5@2] [b4@4 d5@2 f5 a5] [g5@6 e5 d5] [e5@4 c5@2 a4@2]
       [d5@3 f5@3 a5 c6] [b5@4 gs5@2 f5@2] [e5@8] [~@4 c5 d5 e5 g5]
       [a5@6 g5 f5] [e5@4 d5@2 b4@2] [g5@6 f5 eb5] [fs5@4 d5@2 c5@2]
       [f5@6 e5 d5] [f5@4 ab4@2 b4@2] [e5@6 d5 c5] [b4@4 d5@2 gs4@2]>"))

;; ── Rhythm section ──────────────────────────────────────────────────────────────
(def clave (~ "<[rim ~ ~ rim ~ ~ rim ~] [~ ~ rim ~ ~ rim ~ ~]>"))   ; 3-2 bossa clave

(track :guitar
  (->> (voicing {:anchor :e4 :mode :below} changes)
       (struct "<[t ~ t t ~ t ~ t] [~ t t ~ t ~ t ~]>")
       (rolled-by 1/16)
       (synth :nylon) (amp 0.55) (pan 0.2)))

(track :thumb                               ; root on 1 and 2&, fifth on 3 and 4&
  (->> (root-notes 2 changes)
       (struct (timecat [3 true] [1 true] [3 true] [1 true]))
       (transpose "0 7")
       (synth :nylon) (amp 0.7) (pan 0.2)))

(track :rim    (->> clave (amp 0.6) (pan -0.3)))
(track :kick   (->> (~ "bd ~ ~ bd bd ~ ~ bd") (amp 0.55) (tone 0.2) (decay 0.3)))
(track :conga  (->> (euclid-legato-rot 3 8 2 (pure :cg))   ; 3 of 8, rotated
                    (tune (~ "0 5 0")) (amp 0.3) (pan 0.45)))
(track :shaker (->> (~ "sh*8")
                    (amp (~ "0.55 0.25 0.38 0.25"))
                    (bpf 3500) (bpq 1.5)
                    (nudge (~ "0 0.012 0 0.008"))))   ; a human hand, a little late

(track :flute
  (->> (late 4 tune-a)
       (synth :flute) (vib 5) (vib-mod 0.15)
       (amp 0.45) (room 0.3) (size 0.5)))

(track :flute-b
  (->> (late 4 tune-b)
       (synth :flute) (vib 5) (vib-mod 0.15)
       (amp 0.45) (room 0.3) (size 0.5)))

(track :counter                             ; the lowest voice of each chord, gliding
  (->> (voicing {:anchor :c4 :mode :below} changes)
       (arp-with (fn [ns] (pure (first ns))))
       (struct "t ~ ~ t ~ ~ ~ ~")
       (synth :reed) (glide 0.05) (vowel :o)
       (lpf 1800) (amp 0.6) (pan -0.4)))

(track :ending
  (->> (chord "<~ ~ Am6 ~ ~ ~ ~ ~>")   ; bar 59 of 60: the last chord
       (rolled-by 1/4)
       (synth :nylon) (amp 0.7)))

;; ── Form ────────────────────────────────────────────────────────────────────────
(song
  (section :intro 4 [:guitar :thumb :rim :shaker])
  (section :a1   16 [:guitar :thumb :rim :kick :shaker :conga :flute])
  (section :b    16 [:guitar :thumb :rim :kick :shaker :conga :flute-b :counter])
  (section :a2   16 [:guitar :thumb :rim :kick :shaker :conga :flute])
  (section :coda  8 [:guitar :thumb :rim :shaker :ending]
    (automate :shaker :amp (ramp :linear 1 0) :op :mul :bars [4 8])
    (fill :guitar 2 :_)
    (fill :thumb 2 :_)
    (fill :rim 2 :_))
  :end :stop)
