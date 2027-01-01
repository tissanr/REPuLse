;; BLUES — shuffle blues in E, 96 bpm, ~2:05
;; Theory: the 12-bar blues uses three dominant chords, I7 IV7 V7 (E7 A7 B7). The
;;         "quick change" moves to A7 in bar 2 and back; bar 12 is the turnaround,
;;         B7, which pulls back to E for the next chorus. Over all three chords the
;;         soloist plays one scale, E blues (E G A B♭ B D) — its G and B♭ clash
;;         with the chords' G# and B on purpose: that rub is the blues.
;; Listen for: A7 already in bar 2; the B7 turnaround in bar 12 with the doubled
;;         snare; sax and trumpet improvising (seeded random) in choruses 2 and 3
;; Form: head 12 · solo (sax) 12 · solo (trumpet) 12 · head 12 · ending 2
;; Shows: swing, ply, whenmod and last-of in the turnaround, chunk, wchoose + with-seed
;;        + degrade-by + rarely solo from (scale :blues …), :guitar through amp-sim + cab,
;;        :sax :trumpet :fm-bass
;; Try: change the seed 3 to any number for a new solo, or (play-from :solo1)
(bpm 96)

;; ── The 12 bars ─────────────────────────────────────────────────────────────────
(def changes "<E7 A7 E7 E7 A7 A7 E7 E7 B7 A7 E7 B7>")
(def roots (root-notes 2 changes))

;; ── Rhythm section ──────────────────────────────────────────────────────────────
(def boogie                                 ; root + fifth, root + sixth, per beat
  (->> roots
       (struct "t t t t")
       (transpose 12)
       (stack (->> roots (struct "t t t t") (transpose "19 19 21 21")))))

(track :guitar
  (->> boogie
       (ply 2) (swing 4)
       (synth :guitar) (amp 0.22) (decay 0.25)
       (fx :amp-sim :gain 12 :tone 2400)
       (fx :cab :ir :1x12)))

(track :bass
  (->> roots
       (struct "t t t t")
       (velocity (~ "1 0.8 0.9 0.8"))
       (transpose "<[0 4 7 9] [0 10 9 7]>")   ; walk up, walk down
       (synth :fm-bass) (amp 0.27)))

(track :keys                                ; e-piano stabs on 2 and 4
  (->> (voicing {:anchor :b4} changes)
       (struct "~ t ~ [~ t]")
       (swing 4)
       (last-of 12 (ply 2))                 ; busier in the turnaround bar
       (synth :epiano) (amp 0.16) (pan -0.3)))

(track :kick  (->> (~ "bd ~ bd ~") (amp 1) (gain 1.1)))
(track :snare (->> (~ "~ sd ~ sd")
                   (whenmod 12 11 (ply 2))   ; bar 12: the turnaround
                   (amp 1)))
(track :hats  (->> (~ "hh*8") (swing 4)
                   (sometimes-by 0.1 (ply 2))
                   (amp 0.45) (tone 0.5)
                   (chunk 4 (amp 0.7))))     ; one quarter of the bar a little louder

;; ── The head: call and response ─────────────────────────────────────────────────
(def head
  (~ "<[b4 d5 e5@2 ~@4] [~@4 g5 e5 d5 e5] [b4 d5 e5@2 ~@4] [~@2 g5@2 gs5 b5@3]
       [e5 g5 a5@2 ~@4] [~@4 c6 a5 g5 e5] [b4 d5 e5@2 ~@4] [~@4 g5 e5 d5 b4]
       [fs5@2 a5 b5@2 a5 fs5 ds5] [e5@2 cs5 a4@2 ~@3] [e5@2 g5 e5 d5 b4 g4 e4]
       [~@4 fs4 a4 b4 ds5]>"))

(track :sax-head (->> head (swing 4) (synth :sax) (amp 0.41) (room 0.2)))

;; ── Solos: random notes from the E blues scale, weighted towards E, G and B ─────
(defn solo [seed]
  (->> (segment 8 (wchoose [[4 0] [3 1] [2 2] [2 3] [3 4] [2 5] [3 6] [1 7] [1 8]]))
       (with-seed seed)
       (degrade-by 0.3)
       (rarely (ply 2))                     ; a quick repeated note now and then
       (scale :blues :e4)
       (swing 4)))

(track :sax-solo  (->> (solo 3)  (synth :sax) (amp 0.29) (room 0.2)))
(track :trp-solo  (->> (solo 11) (synth :trumpet) (amp 0.26) (room 0.25) (pan 0.2)))

;; ── Ending: F9 slides into E9 ───────────────────────────────────────────────────
(track :ending
  (->> (late 48 (chord "<[~ ~ ~ ~ ~ ~ F9 E9] [E9 ~]>"))
       (synth :epiano) (amp 0.3)))
(track :end-hit (->> (late 48 (~ "<[~ ~ ~ ~ ~ ~ bd bd] [cr ~]>")) (amp 0.5)))

;; ── Form ────────────────────────────────────────────────────────────────────────
(song
  (section :head1  12 [:guitar :bass :keys :kick :snare :hats :sax-head])
  (section :solo1  12 [:guitar :bass :keys :kick :snare :hats :sax-solo])
  (section :solo2  12 [:guitar :bass :keys :kick :snare :hats :trp-solo])
  (section :head2  12 [:guitar :bass :keys :kick :snare :hats :sax-head])
  (section :ending  2 [:ending :end-hit])
  :end :stop)
