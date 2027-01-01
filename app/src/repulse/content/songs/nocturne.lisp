;; NOCTURNE — jazz ballad in D♭ major, AABA, 72 bpm, ~2:15
;; Theory: ii–V–I chains through three keys: E♭m9–A♭13–D♭maj9 (D♭), A♭m9–D♭13–G♭maj9
;;         (G♭), B♭13 back to E♭m9. The B part visits E major, then reaches D♭ through
;;         the tritone sub: D13 stands in for A♭13, a tritone away, and falls to D♭maj9.
;; Listen for: the bass falling a half step E♭ → D → D♭ on the sub; the 13th on top of
;;         every dominant; the trumpet's C♭ (the ♭9) over B♭13 at the end of each A
;; Form: intro 4 · A 8 · A 8 · B 8 · A 8 · outro 4
;; Shows: chord symbols, voicing :anchor :mode, root-notes, rolled-by, swing-by, struct,
;;        sometimes-by, velocity, :nylon :sub-bass :harmon-out, room/delay sends on two
;;        orbits, automate fade
;; Try: (play-from :b), or change :anchor :c5 to :g4 and hear the chords sink
(bpm 72)

;; ── Harmony: one chord per bar, the whole song in one score ─────────────────────
(def intro "Dbmaj9 Bbm11 Ebm9 Ab13")
(def a     "Ebm9 Ab13 Dbmaj9 Bbm11 Abm9 Db13 Gbmaj9 Bb13")
(def b     "F#m9 B13 Emaj9 E6 Ebm9 D13 Dbmaj9 Bb13")
(def outro "Ebm9 D13 Dbmaj9 Dbmaj9")
(def changes (str "<" intro " " a " " a " " b " " a " " outro ">"))

;; ── Melodies (they start after the 4-bar intro, hence late 4) ──────────────────
(def tune-a
  (~ "<[f5@2 eb5 db5] [eb5@2 f5 gb5] [f5@3 ~] [eb5 db5 c5 db5]
       [bb4@2 b4 eb5] [bb5@2 ab5 f5] [f5@3 ~] [d5 f5 ab5 b5]>"))

(def tune-b
  (~ "<[gs5@2 e5 cs5] [a5@3 gs5] [gs5@4] [fs5 e5 cs5 b4]
       [bb4@2 db5 f5] [fs5@2 e5 c5] [f5@4] [d5 f5 ab5 b5]>"))

(defn horn [tune]
  (->> (late 4 tune)
       (synth :harmon-out)
       (swing-by 1/6 4)
       (amp 0.4) (release 0.4)
       (delay 0.25) (delay-sync 3/8) (delay-feedback 0.35)
       (room 0.25) (orbit 1)))

;; ── Instruments ─────────────────────────────────────────────────────────────────
(track :keys
  (->> (voicing {:anchor :c5 :mode :below} changes)
       (struct "t ~ ~ ~ ~ t ~ ~")         ; on 1, again on the "and" of 3
       (rolled-by 1/6)                    ; strummed like a jazz guitar
       (synth :nylon)
       (amp 0.35) (velocity (~ "1 0.75"))
       (room 0.3) (size 0.6) (orbit 2)))

(track :bass
  (->> (root-notes 2 changes)
       (struct "t ~ t ~")
       (transpose (~ "0 <0 7>"))           ; beat 3: the root again, or the fifth
       (synth :sub-bass)
       (decay 1.6)
       (amp 0.5)))

(track :melody   (horn tune-a))
(track :melody-b (horn tune-b))

(track :shaker
  (->> (~ "sh [sh sh] sh [sh sh]")
       (swing-by 1/3 4)
       (sometimes-by 0.15 (ply 2))         ; now and then a quick double stroke
       (amp (~ "0.3 [0.16 0.22] 0.28 [0.16 0.22]"))))

(track :brush
  (->> (~ "bd ~ ~ ~ ~ ~ [~ bd] ~")
       (amp 0.55)
       (stack (->> (~ "~ ~ ~ rim") (amp 0.28)))))

;; ── Form ────────────────────────────────────────────────────────────────────────
(song
  (section :intro 4 [:keys :bass :shaker])
  (section :a1    8 [:keys :bass :melody :shaker :brush])
  (section :a2    8 [:keys :bass :melody :shaker :brush])
  (section :b     8 [:keys :bass :melody-b :shaker :brush])
  (section :a3    8 [:keys :bass :melody :shaker :brush])
  (section :outro 4 [:keys :bass :shaker]
    (automate :shaker :amp (ramp :linear 1 0) :op :mul)
    (automate :keys :amp (ramp :linear 1 0.5) :op :mul :bars [2 4]))
  :end :stop)
