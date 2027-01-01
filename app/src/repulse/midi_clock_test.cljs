(ns repulse.midi-clock-test
  (:require [cljs.test :refer [deftest is testing]]
            [repulse.midi-clock :as mc]))

(def ^:private s0 {:cycle-dur 2.0 :anchor-time 0.0 :anchor-cycle 0})

(defn- close? [eps a b] (< (Math/abs (- a b)) eps))

(defn- diffs [ts] (map - (rest ts) ts))

(deftest constants
  (is (= 96 mc/pulses-per-cycle))
  (is (= 125.0 mc/max-pulse-gap-ms))
  (is (= {:times [] :since 0 :source nil} mc/clock-in-init)))

(deftest pulse-times-one-segment
  (testing "120 BPM from the origin: 24 pulses per beat, 1/48 s apart"
    (let [ts (mc/pulse-times nil s0 0.0 0.5)]
      (is (= 24 (count ts)))
      (is (close? 1e-12 (/ 1 48) (first ts)))
      (is (close? 1e-12 0.5 (last ts)))
      (is (every? #(close? 1e-12 (/ 1 48) %) (diffs ts)))))
  (testing "a moved anchor: the window (10.0, 10.1] has 4 pulses"
    (let [ts (mc/pulse-times nil {:cycle-dur 2.0 :anchor-time 10.0 :anchor-cycle 4} 10.0 10.1)]
      (is (= 4 (count ts)))
      (is (close? 1e-9 (+ 10.0 (/ 1 48)) (first ts)))))
  (testing "140 BPM: 17.857 ms spacing"
    (let [ts (mc/pulse-times nil (assoc s0 :cycle-dur (/ 240 140)) 0.0 1.0)]
      (is (every? #(close? 1e-9 (/ 60.0 140 24) %) (diffs ts)))
      (is (close? 1e-9 0.017857142857 (first (diffs ts))))))
  (testing "the window bounds are (after, until]"
    (is (= [] (mc/pulse-times nil s0 0.5 0.5)))
    (is (= 1 (count (mc/pulse-times nil s0 0.49 0.5)))))
  (testing "at most 1024 pulses per call"
    (is (<= (count (mc/pulse-times nil s0 0.0 100.0)) 1024))))

(deftest pulse-times-tempo-change-at-a-bar
  (let [cur {:cycle-dur 1.6 :anchor-time 4.0 :anchor-cycle 2}   ; 150 BPM from bar 2
        ts  (mc/pulse-times s0 cur 3.9 4.09)
        want [(/ 188 48) (/ 189 48) (/ 190 48) (/ 191 48)
              4.0 (+ 4 (/ 1 60)) (+ 4 (/ 2 60)) 4.05 (+ 4 (/ 4 60)) (+ 4 (/ 5 60))]]
    (is (= 10 (count ts)))
    (is (every? true? (map #(close? 1e-9 %1 %2) want ts)))
    (is (= 1 (count (filter #(close? 1e-9 4.0 %) ts))) "4.0 exactly once")
    (is (apply < ts) "strictly increasing")
    (testing "a window entirely before the anchor uses prev only"
      (is (= 4 (count (mc/pulse-times s0 cur 3.9 3.99)))))
    (testing "a window after the anchor uses cur only"
      (let [ts (mc/pulse-times s0 cur 4.1 4.2)]
        (is (every? #(close? 1e-9 (/ 1 60) %) (diffs ts)))))
    (testing "without prev the current segment is used everywhere"
      (is (every? #(close? 1e-9 (/ 1 60) %) (diffs (mc/pulse-times nil cur 3.9 4.09)))))))

(deftest next-segments-test
  (let [st  (assoc s0 :playing? true :cycle 3 :tracks {})
        seg (mc/segment st)]
    (is (= {:anchor-time 0.0 :anchor-cycle 0 :cycle-dur 2.0} seg))
    (testing "first read"
      (is (= {:prev nil :cur seg} (mc/next-segments nil st))))
    (testing "same anchor → unchanged"
      (let [segs {:prev :p :cur seg}]
        (is (identical? segs (mc/next-segments segs st)))))
    (testing "anchor time moved → old cur becomes prev"
      (let [st2 (assoc st :cycle-dur 1.6 :anchor-time 4.0 :anchor-cycle 2)]
        (is (= {:prev seg :cur (mc/segment st2)}
               (mc/next-segments {:prev nil :cur seg} st2)))))
    (testing "only cycle-dur changed at the same anchor time → prev kept"
      (let [cur {:cycle-dur 1.6 :anchor-time 4.0 :anchor-cycle 2}
            st3 (assoc st :cycle-dur 1.2 :anchor-time 4.0 :anchor-cycle 2)]
        (is (= {:prev seg :cur (mc/segment st3)}
               (mc/next-segments {:prev seg :cur cur} st3)))))
    (testing "missing anchor keys default like repulse.tempo"
      (is (= {:anchor-time 0.0 :anchor-cycle 0 :cycle-dur 2.0}
             (mc/segment {:cycle-dur 2.0}))))))

(defn- run-clock-in
  "Feed [ts source] pulses → vector of emitted bpm (nil where none)."
  ([tss] (run-clock-in mc/clock-in-init (map vector tss (repeat "in-1"))))
  ([st pulses]
   (second
    (reduce (fn [[st out] [ts src]]
              (let [{st' :state bpm :bpm} (mc/clock-in-step st ts src)]
                [st' (conj out bpm)]))
            [st []]
            pulses))))

(deftest clock-in-step-test
  (testing "pulses exactly 25 ms apart: bpm 100 at pulses 25 and 49, nil otherwise"
    (let [out (run-clock-in (map #(* 25.0 %) (range 60)))]
      (is (= 60 (count out)))
      (is (= 100.0 (nth out 24)))
      (is (= 100.0 (nth out 48)))
      (is (= 2 (count (remove nil? out))))))
  (testing "alternating ±2 ms jitter still gives 100"
    (let [out (run-clock-in (map #(+ 1000.0 (* 25 %) (if (odd? %) -2 2)) (range 60)))]
      (is (close? 1e-9 100.0 (nth out 24)))
      (is (close? 1e-9 100.0 (nth out 48)))
      (is (= 2 (count (remove nil? out))))))
  (testing "20.8333… ms spacing gives 120"
    (let [out (run-clock-in (map #(* (/ 60000.0 120 24) %) (range 25)))]
      (is (close? 1e-9 120.0 (last out)))))
  (testing "a 200 ms gap after 24 pulses: nothing until 25 pulses after the gap"
    (let [before (map #(* 25.0 %) (range 24))
          after  (map #(+ 775.0 (* 25.0 %)) (range 25))   ; 575 + 200 ms gap
          out    (run-clock-in (concat before after))]
      (is (every? nil? (take 48 out)))
      (is (= 100.0 (last out)))))
  (testing "a negative interval resets too"
    (let [out (run-clock-in (concat (map #(* 25.0 %) (range 24)) [10.0]))]
      (is (every? nil? out))))
  (testing "zero intervals are allowed (two pulses in one task)"
    (let [{st :state} (mc/clock-in-step {:times [5.0] :since 1 :source "a"} 5.0 "a")]
      (is (= [5.0 5.0] (:times st)))))
  (testing "a pulse from a second source is ignored"
    (let [st  {:times [0.0 25.0] :since 2 :source "in-1"}
          res (mc/clock-in-step st 50.0 "in-2")]
      (is (= {:state st :bpm nil} res))))
  (testing "the first source after a reset is followed"
    (is (= "in-2" (:source (:state (mc/clock-in-step mc/clock-in-init 0.0 "in-2"))))))
  (testing "keeps at most 25 timestamps"
    (let [st (reduce (fn [st ts] (:state (mc/clock-in-step st ts "a")))
                     mc/clock-in-init (map #(* 25.0 %) (range 40)))]
      (is (= 25 (count (:times st)))))))

(deftest smooth-offset-test
  (is (= 100 (mc/smooth-offset nil 100)))
  (is (close? 1e-12 100.1 (mc/smooth-offset 100 102)))
  (is (= 125 (mc/smooth-offset 100 125)))
  (is (close? 1e-12 99.9 (mc/smooth-offset 100 98))))
