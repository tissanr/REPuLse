;; LOFI — lo-fi hip hop in F major, 82 bpm, ~1:45
;; Theory: jazz chords with 9ths and 11ths (Fmaj9 Dm9 Gm9 C11) make the loop soft
;;         and unresolved. The B loop borrows B♭m6 — iv from F MINOR — right after
;;         B♭maj9: one note (D → D♭) turns warm into wistful. A♭°7 slides chromatically
;;         from Am7 down to Gm9. The outro ends on the same "minor plagal" B♭m6 → F.
;; Listen for: the D♭ in B♭m6 in bar 2 of the B loop; the bass stepping A – A♭ – G;
;;         the chopped break pitched down; the keys ducking under every kick
;; Form: intro 4 · loop A 8 · loop A 8 · break 4 · loop B 8 · outro 4
;; Shows: sample chops — chop, splice, slice, striate, loop-at, speed, accelerate,
;;        begin, legato, cut; sound, bank, sample-banks; swing-by, crush, coarse, bitcrush
;;        via waveshape, djf sweep, rolled, ducking via an amp pattern, :trumpet-cup
;; Try: (play-from :b), or change (splice 8 …) to (splice 16 …)
(bpm 82)
(sample-banks "break")                      ; the break banks this demo chops

;; ── Harmony: one chord per bar ──────────────────────────────────────────────────
(def loop-a "Fmaj9 Dm9 Gm9 C11")
(def loop-b "Bbmaj9 Bbm6 Am7 Abo7 Gm9 C11 Fmaj9 Fmaj9")
(def brk    "Bbmaj9 Bbm6 Fmaj9 Fmaj9")
(def outro  "Bbm6 Bbm6 Fmaj9 Fmaj9")
(def changes
  (str "<" loop-a " " loop-a " " loop-a " " loop-a " " loop-a " " brk " "
       loop-b " " outro ">"))

(def duck (~ "0.55 0.85 1 0.85 0.6 0.85 1 0.9"))   ; dips where the kick lands

;; ── Keys ────────────────────────────────────────────────────────────────────────
(track :keys
  (->> (voicing {:anchor :c5} changes)
       (struct "t ~ ~ [~ t] ~ ~ t ~")
       (rolled)
       (swing-by 1/5 4)
       (sometimes-by 0.2 (late 1/48))       ; a lazy hand: some chords drag
       (synth :epiano)
       (crush 9) (coarse 2)                 ; a little dust on the e-piano
       (amp (mul 0.22 duck))                ; sidechain-style ducking
       (room 0.25)))

(track :bass
  (->> (root-notes 2 changes)
       (struct "t ~ ~ [~ t] ~ ~ ~ ~")
       (synth :sub-bass) (decay 0.9) (amp 0.55)))

;; ── Drums: a sampled break, chopped and pitched down, on top of a synth kick ────
(track :break
  (->> (loop-at 1 (chop 16 (sound :breaks125 0)))
       (swing-by 1/5 4)
       (amp 0.5) (hpf 120) (cut 1)
       (fx :waveshape :curve (bitcrush 6) :mix 0.35)))

(track :chops                               ; the same break re-ordered for loop B
  (->> (sound :breaks125 0)
       (splice 8 (~ "<[0 1 6 3 4 5 6 7] [0 1 2 3 0 1 6 7]>"))
       (legato 0.9) (cut 1)
       (amp 0.45) (hpf 120)))

(track :kick  (->> (~ "bd ~ ~ [~ bd] ~ ~ bd ~") (amp 1) (tone 0.2)))
(track :snare (->> (~ "~ ~ sd ~ ~ ~ sd ~") (swing-by 1/5 4) (amp 0.9) (crush 8)))
(track :hats  (->> (bank :dirt (~ "~ hh ~ hh ~ hh ~ [hh hh]"))
                   (swing-by 1/5 4) (degrade-by 0.1) (amp 0.5)))

(def stutter-fill                              ; a sliced snare fill before loop B
  (->> (slice 8 (~ "4 4 [4 4] [6 7]") (sound :breaks125 0))
       (begin 0.02) (speed 0.9) (accelerate -0.1) (amp 0.25)))
(track :stutter stutter-fill)

(def tape-stop                              ; the break slowing down like a tape
  (->> (striate 4 (sound :breaks125 0))
       (speed 0.85) (accelerate -0.6) (amp 0.4)))

(track :vinyl
  (->> (struct "t*2" (pure (noise :color :dust :density 30)))
       (decay 2) (amp 0.08)))

;; ── Melody: a muted trumpet over loop B ─────────────────────────────────────────
(track :horn
  (->> (late 24 (~ "<[a4@3 c5 f5@4] [f5@2 g5 db5@5] [c5@4 e5 g5@3] [f5@4 ~@4]
                     [d5@3 f5 bb4@4] [g4@2 bb4@2 c5@4] [a4@8] [~@8]>"))
       (synth :trumpet-cup) (amp 0.45)
       (delay 0.25) (delay-sync 3/8) (room 0.3)))

;; ── Form ────────────────────────────────────────────────────────────────────────
(song
  (section :intro 4 [:keys :vinyl]
    (automate :keys :djf (ramp :linear 0.15 0.5)))   ; the filter opens up
  (section :a1    8 [:keys :bass :break :kick :snare :hats :vinyl])
  (section :a2    8 [:keys :bass :break :kick :snare :hats :vinyl]
    (fill :break 1 tape-stop))
  (section :brk   4 [:keys :bass :vinyl]
    (fill :stutter 1 stutter-fill))
  (section :b     8 [:keys :bass :chops :kick :snare :hats :horn :vinyl])
  (section :outro 4 [:keys :bass :vinyl]
    (automate :keys :djf (ramp :linear 0.5 0.2)))
  :end :stop)
