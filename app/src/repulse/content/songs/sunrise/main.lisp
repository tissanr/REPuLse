;; SUNRISE — trance in A minor, 138 bpm, ~2:50 · a project with four buffers
;; Theory: the loop i–♭VI–♭III–♭VII (Am F C G) under suspended arpeggios. The two
;;         builds hold the bass on E, the dominant, while the chords move above it;
;;         the drop releases that tension onto A. Tension → release is the whole form.
;; Listen for: the bass stuck on E in the builds; the arpeggio filter opening over
;;         16 bars; the snare roll and the one empty bar before the drop
;; Form: intro 8 · build 16 · breakdown 16 · build 16 · drop 32 · outro 8
;; Shows: a multi-buffer project — (use …) evaluates the drums, harmony and lead tabs
;;        first; automate over 16 bars, fill + ply snare rolls, master eq + limiter,
;;        :mute in the drums tab, an inline slider in the harmony tab
;; Try: Alt+Enter in any tab re-evaluates the whole project from here;
;;      (play-from :drop)
(bpm 138)

(use :drums :harmony :lead)

(master
  (fx :eq :low 1.5 :low-freq 70 :high 1.5 :high-freq 9000)
  (fx :limiter -1))

(song
  (section :intro      8 [:kick :hats :pad]
    (automate :pad :lpf (ramp :exp 400 2400)))
  (section :build     16 [:kick :clap :hats :shuf :pedal :arp]
    (automate :arp :lpf (ramp :exp 300 4000))        ; the 16-bar filter ramp
    (fill :roll 2 (->> (~ "sd*4") (ply 4) (amp (~ "0.15 0.25 0.35 0.5"))))
    (fill :kick 1 :_))
  (section :breakdown 16 [:pad :arp :lead-soft]
    (automate :arp :lpf 900))
  (section :build2    16 [:kick :clap :hats :shuf :pedal :arp :lead-soft]
    (automate :arp :lpf (ramp :exp 300 5000))
    (fill :roll 4 (->> (~ "sd*4") (ply "<2 4 4 8>") (amp (~ "0.15 0.25 0.35 0.5"))))
    (fill :kick 1 :_))
  (section :drop      32 [:kick :clap :hats :ohats :rim :crash :ride :bass :pad :arp :lead])
  (section :outro      8 [:kick :hats :pad-end]
    (automate :pad-end :amp (ramp :linear 0.13 0.03))
    (fill :kick 2 :_) (fill :hats 2 :_))
  :end :stop)
