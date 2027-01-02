(ns repulse.capture-test
  "Phase SK3 — the reference vectors V1–V19 of PROMPTS/PHASE-SK3.md, each with
   its exact code and the round trip through the evaluator."
  (:require [cljs.test :refer [deftest is testing]]
            [clojure.string :as str]
            [repulse.capture :as capture]
            [repulse.core :as core]
            [repulse.lisp.core :as lisp]
            [repulse.lisp.eval :as leval]
            [repulse.theory :as theory]))

;;; Vectors: notes are [onset-ms duration-ms midi-note velocity]

(def goal-code
  (str "(->> (slow 2 (~ \"0 ~ 2 4@2 ~ ~ ~ 7 ~ ~ ~ ~ ~ ~ ~ 0 ~ ~ ~ 3@2 ~ ~ -1@6 ~ ~\"))\n"
       "     (scale :minor :c3)\n"
       "     (velocity (slow 2 (~ \"0.9 ~ 0.5 0.7@2 ~ ~ ~ 1.0 ~ ~ ~ ~ ~ ~ ~ 0.9 ~ ~ ~ 0.6@2 ~ ~ 0.4@6 ~ ~\"))))"))

(def vectors
  [["V1" 120 1 8 [:minor :c3]
    [[0 250 48 100] [250 250 51 100] [500 250 55 100]]
    "(->> (~ \"0 2 4 ~ ~ ~ ~ ~\")\n     (scale :minor :c3))"]
   ["V2" 100 2 16 [:minor :c3]
    [[12 140 48 114] [310 130 51 64] [440 290 55 89] [1210 150 60 127]
     [2380 160 48 110] [3010 280 53 76] [3590 900 46 50]]
    goal-code]
   ["V3" 120 1 8 nil
    [[0 240 60 90] [500 240 64 95] [1000 240 67 88] [1500 240 61 92]]
    "(~ \"c4 ~ e4 ~ g4 ~ cs4 ~\")"]
   ["V4" 120 1 8 [:minor :c3]
    [[0 250 48 100] [250 250 52 100] [500 250 55 100]]
    "(~ \"c3 e3 g3 ~ ~ ~ ~ ~\")"]
   ["V5" 120 1 16 nil
    [[0 370 60 100] [375 120 62 100] [1000 980 64 100]]
    "(~ \"c4@3 d4 ~ ~ ~ ~ e4@8\")"]
   ["V6" 120 1 8 nil
    [[0 480 60 120] [8 240 64 60] [15 700 67 90] [1000 250 65 50] [1004 250 69 45]]
    "(->> (~ \"[c4,e4,g4]@3 ~ [f4,a4] ~ ~ ~\")\n     (velocity (~ \"0.9@3 ~ 0.4 ~ ~ ~\")))"]
   ["V7" 120 1 8 nil
    [[0 2000 48 100] [500 240 60 100] [1000 240 64 100]]
    "(~ \"c3@2 c4 ~ e4 ~ ~ ~\")"]
   ["V8" 120 1 16 nil
    [[-62.5 100 60 100] [187.4 60 62 100] [187.5 60 64 100] [1937.4 400 65 100] [1937.5 300 67 100]]
    "(~ \"c4 d4 e4 ~ ~ ~ ~ ~ ~ ~ ~ ~ ~ ~ ~ f4\")"]
   ["V8b" 120 1 16 nil [[-62.6 600 60 100]] nil]
   ["V9" 120 1 16 nil [[0 5000 60 100]] "(~ \"c4@16\")"]
   ["V9b" 120 2 8 nil [[0 5000 60 100] [0 5000 64 100]] "(slow 2 (~ \"[c4,e4]@16\"))"]
   ["V10" 120 1 8 nil [[0 250 60 80] [1000 250 62 100]] "(~ \"c4 ~ ~ ~ d4 ~ ~ ~\")"]
   ["V11" 120 1 8 nil [[0 250 60 79] [1000 250 62 100]]
    "(->> (~ \"c4 ~ ~ ~ d4 ~ ~ ~\")\n     (velocity (~ \"0.6 ~ ~ ~ 0.8 ~ ~ ~\")))"]
   ["V12" 120 1 8 nil [[0 250 60 3] [1000 250 62 127]]
    "(->> (~ \"c4 ~ ~ ~ d4 ~ ~ ~\")\n     (velocity (~ \"0.1 ~ ~ ~ 1.0 ~ ~ ~\")))"]
   ["V13" 120 1 8 [:minor :c3]
    [[0 250 46 100] [0 250 43 100] [500 250 62 100] [1000 250 24 100]]
    "(->> (~ \"[-3,-1] ~ 8 ~ -14 ~ ~ ~\")\n     (scale :minor :c3))"]
   ["V14" 120 1 12 nil
    [[0 160 60 100] [170 160 64 100] [330 160 67 100] [1500 400 60 100]]
    "(~ \"c4 e4 g4 ~ ~ ~ ~ ~ ~ c4@2 ~\")"]
   ["V15" 120 1 8 nil
    [[0 250 51 100] [500 250 70 100] [1000 250 1 100]]
    "(~ \"ds3 ~ as4 ~ cs-1 ~ ~ ~\")"]
   ["V16" 120 2 8 nil
    [[1750 750 60 120] [3000 1000 62 60]]
    "(->> (slow 2 (~ \"~ ~ ~ ~ ~ ~ ~ c4@3 ~ ~ d4@4\"))\n     (velocity (slow 2 (~ \"~ ~ ~ ~ ~ ~ ~ 0.9@3 ~ ~ 0.5@4\"))))"]
   ["V17" 120 1 8 nil [[0 50 60 100] [60 200 60 110]] "(~ \"c4 ~ ~ ~ ~ ~ ~ ~\")"]
   ["V18" 90 1 32 [:dorian :d4]
    [[0 80 62 100] [83.33 80 64 100] [166.67 80 65 100]]
    (str "(->> (~ \"0 1 2 " (str/join " " (repeat 29 "~")) "\")\n     (scale :dorian :d4))")]
   ["V19" 120 2 16 nil [] nil]])

(defn- ->notes
  "Vector rows as pair-notes' result: positions in bars."
  [bpm rows]
  (let [bar-ms (/ 240000 bpm)]
    (vec (sort-by (juxt :on :note)
                  (for [[on dur note velocity] rows]
                    {:note note :velocity velocity
                     :on  (/ on bar-ms)
                     :off (/ (+ on dur) bar-ms)})))))

(defn- quantised [[_ bpm bars grid _ rows _]]
  (capture/quantise (->notes bpm rows) {:bars bars :grid grid}))

(deftest vectors-give-their-code
  (doseq [[id _ _ _ scale _ code :as v] vectors]
    (is (= code (capture/generate (quantised v) scale)) id)))

;;; Round trip

(defn- eval-events
  "[onset length note velocity] of every note of code, bar by bar."
  [code bars]
  (let [r (lisp/eval-string code (leval/make-env (fn []) (fn [_])))
        _ (assert (not (lisp/eval-error? r)) (:message r))
        pat (:result r)]
    (vec (sort-by (fn [[on _ note _]] [(core/rat->float on) (theory/note->midi note)])
                  (for [bar (range bars)
                        ev  (core/query pat (core/cycle-span bar))
                        :when (core/onset? ev)
                        :let [{:keys [start end]} (:whole ev)
                              v (:value ev)]
                        ;; under (velocity …) a rest is {:note :_ :velocity :_}
                        :when (not= :_ (if (map? v) (:note v) v))]
                    [start (core/rat- end start)
                     (if (map? v) (:note v) v)
                     (if (map? v) (:velocity v) 1)])))))

(defn- expected-events
  "What the quantised notes should sound like. Without a velocity pattern the
   notes play at velocity 1."
  [{:keys [grid steps]} code]
  (vec (sort-by (fn [[on _ note _]] [(core/rat->float on) (theory/note->midi note)])
                (for [{:keys [step len notes velocity]} steps
                      n notes]
                  [(core/rat step grid) (core/rat len grid) (theory/midi->note n)
                   (if (str/includes? code "velocity")
                     (js/Number (capture/velocity-text velocity))
                     1)]))))

(deftest round-trip
  (doseq [[id _ bars _ scale _ code :as v] vectors
          :when code]
    (let [q (quantised v)]
      (is (= (expected-events q code)
             (mapv (fn [[on len note vel]] [on len note vel])
                   (eval-events (capture/generate q scale) bars)))
          id))))

;;; Messages

(defn- msg [bytes] (capture/note-message (js/Uint8Array. (to-array bytes))))

(deftest note-message
  (is (= {:type :on :channel 3 :note 60 :velocity 64} (msg [0x92 0x3C 0x40])))
  (is (= :off (:type (msg [0x90 0x3C 0x00]))))
  (is (= {:type :off :channel 6 :note 60 :velocity 10} (msg [0x85 0x3C 0x0A])))
  (is (nil? (msg [0xB0 0x01 0x02])))
  (is (nil? (msg [0xF8]))))

(deftest pair-notes
  (let [m (fn [type note velocity at] {:type type :key note :note note :velocity velocity :at at})]
    (is (= [[60 100 0 0.25] [60 90 0.25 0.5] [64 80 0.75 1]]
           (mapv (juxt :note :velocity :on :off)
                 (capture/pair-notes [(m :on 60 100 0) (m :on 60 90 0.25) (m :off 60 0 0.5)
                                      (m :off 61 0 0.6) (m :on 64 80 0.75)]
                                     1))))))

;;; Timing

(defn- close? [a b] (< (js/Math.abs (- a b)) 1e-9))
(defn- all-close? [a b] (and (= (count a) (count b)) (every? true? (map close? a b))))

(deftest click-times
  (let [take {:start 10 :bar-dur 2.4 :count-in 1 :bars 2 :click? true}
        all  (capture/click-times take 0 100)]
    (is (= 12 (count all)))
    (is (all-close? (map #(+ 7.6 (* 0.6 %)) (range 12)) (map :t all)))
    (is (close? 14.2 (:t (last all))))
    (is (all-close? [7.6 10 12.4] (map :t (filter :accent? all))))
    (is (all-close? [7.6 8.2 8.8 9.4]
                    (map :t (capture/click-times (assoc take :click? false) 0 100))))
    (is (all-close? [8.2] (map :t (capture/click-times take 7.6 8.2)))
        "the window is (after, until]")))

(deftest plan
  (let [stopped (capture/plan {:playing? false} 5 {:bpm 100 :count-in 1})]
    (is (close? 7.6 (:start stopped)))
    (is (close? 2.4 (:bar-dur stopped))))
  (let [playing {:playing? true :cycle-dur 2 :anchor-time 0 :anchor-cycle 0}]
    (is (close? 8 (:start (capture/plan playing 5 {:bpm 100 :count-in 1}))))
    (is (close? 8 (:start (capture/plan playing 5.95 {:bpm 100 :count-in 0})))
        "the bar at 6 is less than 0.1 s away")
    (is (= 2 (:bar-dur (capture/plan playing 5 {:bpm 100 :count-in 1}))))))

;;; Arguments

(deftest parse-args
  (is (= {} (capture/parse-args [])))
  (is (= {:bars 2 :grid 16 :bpm 100} (capture/parse-args [:bars 2 :grid 16 :bpm 100])))
  (is (= {:bars 4 :scale [:minor :c3] :to :new-buffer}
         (capture/parse-args [:bars 4 :scale [:minor :c3] :to :new-buffer])))
  (is (= {:count-in 0 :click? false :channel 16 :scale :none}
         (capture/parse-args [:count-in 0 :click false :channel 16 :scale :none])))
  (is (= {:channel :all :to :cursor} (capture/parse-args [:channel :all :to :cursor])))
  (doseq [[args message index]
          [[[:bars 0] "capture!: :bars must be a whole number from 1 to 16, got 0" 1]
           [[:bars 17] "capture!: :bars must be a whole number from 1 to 16, got 17" 1]
           [[:bars 2.5] "capture!: :bars must be a whole number from 1 to 16, got 2.5" 1]
           [[:bars nil] "capture!: :bars must be a whole number from 1 to 16, got nothing" 1]
           [[:grid 10] "capture!: :grid must be 8, 12, 16, 24 or 32 steps per bar, got 10" 1]
           [[:bpm 19] "capture!: :bpm must be a number from 20 to 640, got 19" 1]
           [[:bpm 641] "capture!: :bpm must be a number from 20 to 640, got 641" 1]
           [[:count-in 5] "capture!: :count-in must be a whole number of bars from 0 to 4, got 5" 1]
           [[:click 1] "capture!: :click must be true or false, got 1" 1]
           [[:to :clipboard] "capture!: :to must be :cursor or :new-buffer, got :clipboard" 1]
           [[:channel 0] "capture!: :channel must be :all or a number from 1 to 16, got 0" 1]
           [[:scale [:majr :c3]] "capture!: :scale must be :none or a scale and root like [:minor :c3], got [:majr :c3]" 1]
           [[:scale :minor] "capture!: :scale must be :none or a scale and root like [:minor :c3], got :minor" 1]
           [[:bars 2 :grid 7] "capture!: :grid must be 8, 12, 16, 24 or 32 steps per bar, got 7" 3]
           [[:length 2] "capture!: unknown option :length — expected :bars :grid :bpm :count-in :click :scale :to or :channel" 0]]]
    (is (= {:error message :arg index} (capture/parse-args args)) (pr-str args))))

;;; Texts and names

(deftest status-text
  (let [opts {:bars 2 :count-in 2}]
    (is (= "count-in 1/2" (capture/status-text {:pos -1.9 :notes 0} opts)))
    (is (= "count-in 2/2" (capture/status-text {:pos -0.5 :notes 0} opts)))
    (is (= "● bar 1/2 · 0 notes" (capture/status-text {:pos 0.1 :notes 0} opts)))
    (is (= "● bar 2/2 · 1 note" (capture/status-text {:pos 1.5 :notes 1} opts)))
    (is (= "● bar 2/2 · 3 notes" (capture/status-text {:pos 2.01 :notes 3} opts)))))

(deftest done-text
  (let [q {:bars 2 :steps [{:notes [60 64]} {:notes [62]}]}]
    (is (= "captured 2 bars at 100 BPM — 3 notes" (capture/done-text q {:bpm 100})))
    (is (= "captured 2 bars at 100 BPM — 3 notes, in buffer take-1; add (use :take-1) to main to play it"
           (capture/done-text q {:bpm 100 :buffer "take-1"})))
    (is (= "captured 2 bars at 100 BPM — 3 notes · the tempo is now 100; add (bpm 100) to your code to keep it"
           (capture/done-text q {:bpm 100 :new-bpm? true}))))
  (is (= "captured 1 bar at 90 BPM — 1 note"
         (capture/done-text {:bars 1 :steps [{:notes [60]}]} {:bpm 90}))))

(deftest access-error-text
  (is (= "MIDI access was denied — allow MIDI for this site in the browser's settings and try again"
         (capture/access-error-text #js {:name "NotAllowedError" :message "x"})
         (capture/access-error-text #js {:name "SecurityError" :message "x"})))
  (is (= "MIDI not supported in this browser — use Chrome or Edge"
         (capture/access-error-text
          (js/Error. "MIDI not supported in this browser — use Chrome or Edge")))))

(deftest take-names
  (is (= "take-1" (capture/next-take-name ["main"])))
  (is (= "take-3" (capture/next-take-name ["main" "take-1" "take-2" "take-4"])))
  (is (= "(track :take-1\n  (->> x\n       y))\n" (capture/take-buffer-code "take-1" "(->> x\n     y)"))))
