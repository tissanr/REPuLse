;; ANTHEM — pop song in G major, last chorus in A major, 102 bpm, ~2:40
;; Theory: the verse circles vi–IV–I–V (Em C G D), the chorus the four-chord loop
;;         I–V–vi–IV (G D Em C). The pre-chorus borrows E♭ and F from G minor:
;;         ♭VI–♭VII–I is a "modal interchange" lift into the chorus. The bridge ends on
;;         F–G, which is ♭VI–♭VII of A, so the last chorus lands a whole step up.
;; Listen for: the E♭ chord in the pre-chorus (the floor drops, then rises); the
;;         riser before the second chorus; the snare roll and the jump to A major
;;         after the bridge
;; Form: intro 4 · verse 8 · pre 4 · chorus 8 · verse 8 · pre 8 · chorus 8 · bridge 8 ·
;;       chorus (in A) 8 · outro 4
;; Shows: song form, automate + ramp (filter risers), fill (snare roll, drop, riser),
;;        play-from, chord, voicing, arp, superimpose, ply-with, hp-env, sub-osc,
;;        :supersaw :pluck :strings :lead :pulse, tune
;; Try: (play-from :bridge) to hear the key change, or (play-from :pre2)
(bpm 102)

;; ── Harmony: one chord per bar ──────────────────────────────────────────────────
(def intro  "G D Em C")
(def verse  "Em C G D Em C G D")
(def pre    "C D Eb F")
(def chorus "G D Em C G D Em C")
(def bridge "C D Bm Em C D F G")
(def up     "A E F#m D A E F#m D")
(def outro  "D E A A")
(def changes
  (str "<" intro " " verse " " pre " " chorus " " verse " " pre " " pre " "
       chorus " " bridge " " up " " outro ">"))

;; ── Tunes ───────────────────────────────────────────────────────────────────────
(def verse-tune
  (~ "<[~ e4 g4 a4] [b4@2 a4 g4] [g4 a4 b4 d5] [a4@3 ~]>"))
(def pre-tune
  (~ "<[e5@2 d5 c5] [d5@2 e5 fs5] [g5@2 f5 eb5] [f5@2 eb5 d5]>"))
(def hook
  (~ "<[b4 d5 d5@2] [e5 d5 a4@2] [b4 d5 e5 g5] [g5@2 e5 d5]
       [b4 d5 d5@2] [e5 d5 fs5@2] [g5@2 fs5 e5] [d5@3 ~]>"))

(defn sing [tune]
  (->> tune
       (synth :lead) (amp 0.8) (decay 0.9)
       (superimpose (comp (transpose -12) (amp 0.15)))   ; a soft octave below
       (delay 0.2) (delay-sync 3/16)))

;; ── Band ────────────────────────────────────────────────────────────────────────
(track :kick  (->> (~ "bd*4") (tune -2) (amp 1) (gain 1.5)))
(track :beat  (->> (~ "bd ~ ~ bd ~ ~ bd ~") (tune -2) (amp 1) (gain 1.3)))
(track :snare (->> (~ "~ sd ~ [sd cp]") (amp 1) (room 0.15)))
(track :hats  (->> (~ "hh*8") (amp (~ "0.75 0.4 0.6 0.4")) (tone 0.6)
                   (sometimes-by 0.1 (ply 2))))
(track :crash (->> (~ "<cr ~ ~ ~ ~ ~ ~ ~>") (amp 0.5)))

(track :bass
  (->> (root-notes 2 changes)
       (struct "t*8")
       (synth :pulse) (pw 0.3) (sub-osc 0.4)
       (lpf 700) (decay 0.25) (amp 0.9)))

(track :pad
  (->> (voicing {:anchor :g4} changes)
       (synth :strings) (amp 0.3) (release 0.8)
       (pan (steady -0.15)) (room 0.3) (orbit 1)))

(track :wall
  (->> (chord changes)
       (struct "t ~ ~ t ~ ~ t ~")
       (synth :supersaw) (lpf 2400) (decay 0.6) (shape 0.15) (amp 0.4)))

(track :arp
  (->> (chord changes)                     ; root position: the same shape in every key
       (ply 4)                           ; four arpeggios per bar
       (arp :up-down)
       (synth :pluck) (amp 0.45) (pan 0.3)))

(def riser                                 ; noise bursts, each opening upwards
  (->> (struct "t*16" (pure (noise :color :pink)))
       (hpf 400) (hp-env 3) (hp-attack 0.1) (hp-decay 0.4)
       (decay 0.12) (amp 0.5)))
(track :riser riser)                        ; listed in no section: only the fill plays it

(track :verse-tune  (sing verse-tune))
(track :pre-tune    (sing pre-tune))
(track :hook        (sing hook))
(track :hook-up     (sing (transpose 2 hook)))

;; ── Form ────────────────────────────────────────────────────────────────────────
(song
  (section :intro  4 [:pad :arp :hats]
    (automate :arp :lpf (ramp :exp 300 2000)))
  (section :verse1 8 [:beat :snare :hats :bass :pad :verse-tune])
  (section :pre1   4 [:beat :snare :hats :bass :pad :arp :pre-tune]
    (automate :arp :lpf (ramp :exp 400 4000))
    (fill :snare 1 (->> (~ "sd*4") (ply-with 2 (gain 0.7)) (amp (~ "0.3 0.4 0.5 0.6")))))
  (section :chorus1 8 [:kick :snare :hats :crash :bass :wall :arp :hook])
  (section :verse2 8 [:beat :snare :hats :bass :pad :arp :verse-tune]
    (automate :arp :amp 0.2))
  (section :pre2   8 [:beat :snare :hats :bass :pad :arp :pre-tune]
    (automate :arp :lpf (ramp :exp 300 5000))
    (fill :riser 2 riser)
    (automate :riser :amp (ramp :exp 0.04 0.7) :bars [6 8])
    (fill :beat 1 :_))                      ; one bar without kick before the chorus
  (section :chorus2 8 [:kick :snare :hats :crash :bass :wall :arp :hook])
  (section :bridge  8 [:beat :hats :bass :pad :arp]
    (automate :pad :amp (ramp :linear 0.3 0.45))
    (fill :snare 2 (->> (~ "sd*8") (amp (~ "0.1 0.15 0.2 0.25 0.3 0.4 0.5 0.6")))))
  (section :chorus3 8 [:kick :snare :hats :crash :bass :wall :arp :hook-up])
  (section :outro   4 [:pad :bass :crash]
    (automate :pad :amp (ramp :linear 0.35 0)))
  :end :stop)
