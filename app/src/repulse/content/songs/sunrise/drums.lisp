;; SUNRISE · drums — the beat (main evaluates this buffer through (use :drums …))
;; Shows: :mute in code, inhabit, echo-with, binary-n, iter-back, tune/tone on the synth
;;        kit, ply-with for the snare roll

(track :kick                                ; every fourth bar a skip in the last beat
  (->> (inhabit {:four (~ "bd*4") :skip (~ "bd bd bd [~ bd]")} "<four four four skip>")
       (tune -3) (tone 0.45) (amp 0.9)))
(track :clap  (->> (~ "~ cp ~ cp")
                   (echo-with 2 1/64 (amp 0.12))   ; a soft flam
                   (amp 0.45) (room 0.2) (orbit 2)))
(track :hats  (->> (~ "[~ hh]*4") (amp 0.4) (tone 0.75)))
(track :ohats (->> (~ "[~ oh]*4") (amp 0.22) (tone 0.6) (hpf 600)))
(track :shuf  (->> (~ "hh*16") (amp (~ "0.12 0.06 0.1 0.06")) (iter-back 4) (pan sine2)))
(track :rim   (->> (struct (binary-n 173 8) (pure :rim))   ; 173 = 10101101
                   (amp 0.2) (pan 0.4)))
(track :crash (->> (~ "<cr ~ ~ ~ ~ ~ ~ ~>") (amp 0.3)))

;; A ride for the drop — muted in the code. Delete ":mute" (or write ":solo")
;; and press Alt+Enter: the code is the mixer.
(track :ride  (->> (~ "rd*4") (amp 0.15)) :mute)

;; The snare roll only plays through (fill …) in the builds: 4 hits per beat
(track :roll  (->> (~ "sd*4") (ply-with 4 (gain 0.9)) (amp 0.35)))
