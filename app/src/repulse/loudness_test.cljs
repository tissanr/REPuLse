(ns repulse.loudness-test
  (:require [cljs.test :refer [deftest is testing]]
            [repulse.audio.loudness-meter :as meter]
            [repulse.loudness :as l]))

;; Phase MST1 A — EBU Tech 3341 style reference signals, generated here.

(def ^:private sr 48000)

(defn- sine
  "secs of a sine at hz with peak level dbfs (dBFS), phase in radians."
  ([hz dbfs secs] (sine hz dbfs secs 0 sr))
  ([hz dbfs secs phase rate]
   (let [n (Math/round (* secs rate))
         a (Math/pow 10 (/ dbfs 20))
         x (js/Float32Array. n)]
     (dotimes [i n]
       (aset x i (* a (Math/sin (+ phase (/ (* 2 Math/PI hz i) rate))))))
     x)))

(defn- join [& parts]
  (let [x (js/Float32Array. (reduce + (map alength parts)))]
    (reduce (fn [off p] (.set x p off) (+ off (alength p))) 0 parts)
    x))

(defn- near? [expected actual tol]
  (<= (Math/abs (- expected actual)) tol))

(deftest k-weighting-matches-the-standard
  (testing "48 kHz coefficients of BS.1770-4 tables 1 and 2"
    (let [[[b0 b1 b2 a1 a2] [_ _ _ c1 c2]] (l/k-weighting 48000)]
      (is (near? 1.53512485958697 b0 1e-6))
      (is (near? -2.69169618940638 b1 1e-6))
      (is (near? 1.19839281085285 b2 1e-6))
      (is (near? -1.69065929318241 a1 1e-6))
      (is (near? 0.73248077421585 a2 1e-6))
      (is (near? -1.99004745483398 c1 1e-6))
      (is (near? 0.99007225036621 c2 1e-6)))))

(deftest integrated-reference-tones
  (testing "stereo 1 kHz sine at −23 and −33 dBFS (EBU Tech 3341 cases 1, 2)"
    (doseq [rate [44100 48000 96000]
            db   [-23 -33]]
      (let [x (sine 1000 db 5 0 rate)]
        (is (near? db (l/integrated-lufs [x x] rate) 0.1) (str rate " Hz, " db " dBFS")))))
  (testing "one channel alone is 3 dB quieter"
    (let [x (sine 1000 -23 5)]
      (is (near? -26 (l/integrated-lufs [x (js/Float32Array. (alength x))] sr) 0.1)))))

(deftest gating
  (testing "silence is gated out"
    (let [z (js/Float32Array. (* 3 sr))]
      (is (= js/Number.NEGATIVE_INFINITY (l/integrated-lufs [z z] sr)))
      (is (= js/Number.NEGATIVE_INFINITY (l/true-peak-db [z z])))))
  (testing "a signal below −70 LUFS is gated out"
    (let [x (sine 1000 -80 3)]
      (is (= js/Number.NEGATIVE_INFINITY (l/integrated-lufs [x x] sr)))))
  (testing "relative gate: −36 dBFS around a −23 dBFS tone does not count (Tech 3341 case 3)"
    (let [x (join (sine 1000 -36 10) (sine 1000 -23 60) (sine 1000 -36 10))]
      (is (near? -23 (l/integrated-lufs [x x] sr) 0.1)))))

(deftest windows
  (let [x    (join (sine 1000 -40 3) (sine 1000 -20 3))
        hops (l/hop-energies [x x] sr)]
    (is (= 60 (alength hops)))
    (is (near? -20 (l/short-term-lufs hops) 0.1) "last 3 s")
    (is (near? -20 (l/momentary-lufs hops) 0.1) "last 400 ms")
    (is (near? -40 (l/short-term-lufs (take 30 hops)) 0.1))
    (is (= js/Number.NEGATIVE_INFINITY (l/short-term-lufs [])))))

(deftest live-histogram
  (testing "matches the exact gated loudness within its 0.1 LU bins"
    (let [x      (join (sine 1000 -36 10) (sine 1000 -23 20) (sine 1000 -80 5) (sine 1000 -20 10))
          blocks (l/block-energies (l/hop-energies [x x] sr))
          h      (l/block-histogram)]
      (is (= js/Number.NEGATIVE_INFINITY (l/histogram-lufs h)))
      (doseq [z blocks] (l/add-block! h z))
      (is (near? (l/integrated-from-blocks blocks) (l/histogram-lufs h) 0.1))
      (l/clear-histogram! h)
      (is (= js/Number.NEGATIVE_INFINITY (l/histogram-lufs h))))))

(deftest live-window
  (let [w (reduce (fn [w i] (meter/push-hop w 0.01 (if (= i 4) 1.0 0.5))) {:hops [] :peaks []} (range 12))]
    (is (nil? (meter/readout {:hops [] :peaks []})))
    (is (near? (l/energy->lufs 0.01) (:short (meter/readout w)) 1e-9))
    (is (= 0 (:tp (meter/readout w))))
    (is (true? (:over? (meter/readout w))) "over 0.8 s ago")
    (let [w' (reduce (fn [w _] (meter/push-hop w 0.01 0.5)) w (range 5))]
      (is (false? (:over? (meter/readout w'))) "over 1.3 s ago")
      (is (= 0 (:tp (meter/readout w'))) "still the 3 s true peak"))
    (is (= 30 (count (:hops (reduce (fn [w _] (meter/push-hop w 0.01 0.5)) w (range 50))))))))

(deftest short-signals
  (testing "shorter than 400 ms: one block of what is there"
    (let [x (sine 1000 -23 0.25)]
      (is (near? -23 (l/integrated-lufs [x x] sr) 0.3)))))

(deftest true-peak-between-samples
  (testing "997 Hz at 0 dBFS"
    (let [x (sine 997 0 1)]
      (is (near? 0 (l/true-peak-db [x x]) 0.5))))
  (testing "fs/4 sine at 45°: every sample is at −3 dB, the peaks fall between them"
    (let [x      (sine (/ sr 4) 0 0.5 (/ Math/PI 4) sr)
          sample (reduce max (map #(Math/abs %) (array-seq x)))
          tp     (l/true-peak-db [x x])]
      (is (near? -3.01 (l/amp->db sample) 0.01))
      (is (>= tp (l/amp->db sample)))
      (is (near? 0 tp 0.5))))
  (testing "a single loud sample late in a quiet channel is found"
    (let [x (js/Float32Array. 10000)]
      (aset x 9999 -0.5)
      (is (>= (l/true-peak [(js/Float32Array. 10000) x]) 0.5)))))

(deftest true-peak-ignores-the-cut-at-the-end
  (testing "a Nyquist-rate tone cut off at full level: no overshoot from imagined silence"
    (let [x (js/Float32Array. 4800)]
      (dotimes [i 4800] (aset x i (* 0.5 (if (even? i) 1 -1) (min 1 (/ i 2000)))))
      (is (near? (l/amp->db 0.5) (l/true-peak-db [x x]) 0.01)))))

(deftest text
  (is (= "−14.1" (l/db-text -14.14)))
  (is (= "0.0" (l/db-text -0.04)))
  (is (= "2.5" (l/db-text 2.5)))
  (is (= "−∞" (l/db-text js/Number.NEGATIVE_INFINITY)))
  (let [x (sine 1000 -23 2)]
    (is (= "−23.0 LUFS · TP −23.0 dBTP" (l/summary-text [x x] sr)))))
