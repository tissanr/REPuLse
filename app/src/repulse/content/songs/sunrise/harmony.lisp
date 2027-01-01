;; SUNRISE · harmony — chords, bass and the suspended arpeggio
;; Theory: Am – F – C – G is i – ♭VI – ♭III – ♭VII in A minor, two bars each.
;;         The arpeggio plays sus2 and sus4 chords (no third), so it floats.
;;         In the builds the bass holds E — the dominant (V) — under every chord:
;;         a pedal that keeps the tension until the drop resolves it to A.
;; Shows: arp modes, voicing, :supersaw with unison / detune / spread, :acid with
;;        lp-env, inline (slider …) on the arpeggio cutoff

(def prog  "<Am Am F F C C G G>")
(def sus   "<Asus2 Asus2 Fsus2 Fsus2 Csus2 Csus2 Gsus4 G>")
(def homey "<Am Am F F G G Am Am>")         ; the outro comes home to A

(defn wash [chords]
  (->> (voicing {:anchor :e5} chords)
       (synth :supersaw) (unison 7) (detune 25) (spread 0.9)
       (attack 0.4) (decay 3.5) (release 1.5) (lpf 2400)
       (amp 0.13) (room 0.35) (size 0.8) (orbit 1)))

(track :pad     (wash prog))
(track :pad-end (wash homey))

(track :bass                                ; offbeat eighths, plucked by the filter
  (->> (root-notes 2 prog)
       (struct "[~ t]*4")
       (synth :acid) (resonance 2) (lp-env 2.5) (lp-decay 0.15) (shape 0.2)
       (amp 0.5)))

(track :pedal                               ; E under everything: the dominant pedal
  (->> (~ "[~ e2]*4")
       (synth :acid) (resonance 3) (lp-env 2) (lp-decay 0.12)
       (amp 0.45)))

(track :arp
  (->> (chord sus)
       (ply 4) (arp :up-down)              ; sixteenths, up and down
       (synth :pluck)
       (lpf (slider 1800 300 6000))         ; drag it while the song plays
       (lp-env 2)
       (amp 0.26) (pan -0.25)
       (delay 0.3) (delay-sync 3/16) (delay-feedback 0.45)))
