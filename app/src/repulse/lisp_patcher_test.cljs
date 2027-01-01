(ns repulse.lisp-patcher-test
  (:require [cljs.test :refer [deftest is testing]]
            [clojure.string :as str]
            [repulse.lisp-patcher :as p]))

(def S
  (str/join "\n"
    ["(track :drums (->> (seq :bd :_ :bd :_) (fx :reverb 0.5)))"
     "(master"
     "  (fx :delay :time 0.375 :feedback 0.4)"
     "  (fx :reverb 0.3))"]))

(defn- apply-edit [doc {:keys [from to insert]}]
  (str (subs doc 0 from) insert (subs doc to)))

(deftest fx-form-range-test
  (is (= 125 (count S)))
  (testing "P1"
    (is (= {:from 108 :to 124} (p/fx-form-range S 108 "reverb"))))
  (testing "P2"
    (is (= {:from 68 :to 105} (p/fx-form-range S 68 "delay")))
    (is (nil? (p/fx-form-range S 108 "delay")))
    (is (nil? (p/fx-form-range S 100 "reverb")))
    (is (nil? (p/fx-form-range S nil "reverb")))
    (is (nil? (p/fx-form-range S -1 "reverb")))
    (is (nil? (p/fx-form-range S 500 "reverb")))))

(deftest fx-param-edit-test
  (testing "P3"
    (let [e (p/fx-param-edit S "reverb" "wet" "0.45" true 108)]
      (is (= {:from 120 :to 123 :insert "0.45"} e))
      (let [out (apply-edit S e)]
        (is (str/includes? out "  (fx :reverb 0.45))"))
        (is (str/includes? out "(fx :reverb 0.5)")))))
  (testing "P4: unscoped hits the first form"
    (is (= {:from 51 :to 54 :insert "0.45"}
           (p/fx-param-edit S "reverb" "wet" "0.45" true nil))))
  (testing "P5"
    (is (= {:from 101 :to 104 :insert "0.50"}
           (p/fx-param-edit S "delay" "feedback" "0.50" false 68))))
  (testing "P6"
    (let [e (p/fx-param-edit S "reverb" "room" "0.80" false 108)]
      (is (= {:from 123 :to 123 :insert " :room 0.80"} e))
      (is (str/includes? (apply-edit S e) "  (fx :reverb 0.3 :room 0.80))"))))
  (testing "P7: stale at"
    (is (nil? (p/fx-param-edit S "reverb" "wet" "0.45" true 100)))))

(deftest fx-keyword-param-edit-test
  (testing "P8"
    (is (= {:from 27 :to 32 :insert ":atan"}
           (p/fx-keyword-param-edit "(master (fx :distort :mode :tanh))" "distort" "mode" ":atan" 8)))))

;;; Inline sliders (Phase WS3)

(def T
  (str/join "\n"
    ["(track :bass (->> (seq :e1 :g1) (synth :saw) (amp (slider 0.7 0 1))))"
     "(track :hats (->> (seq :hh :hh) (decay 0.25)))"
     "(def cutoff (slider 632 20 20000))"]))

(def ^:private bass-form
  {:from 50 :to 66
   :value {:from 58 :to 61 :text "0.7"}
   :min   {:from 62 :to 63 :text "0"}
   :max   {:from 64 :to 65 :text "1"}
   :mode  nil})

(deftest find-slider-forms-test
  (is (= 151 (count T)))
  (testing "P1"
    (is (= [bass-form
            {:from 129 :to 150
             :value {:from 137 :to 140 :text "632"}
             :min   {:from 141 :to 143 :text "20"}
             :max   {:from 144 :to 149 :text "20000"}
             :mode  nil}]
           (p/find-slider-forms T))))
  (testing "P2"
    (is (= [] (p/find-slider-forms "; (slider 0.5 0 1)\n(seq \"(slider 1 0 2)\")")))
    (is (= [] (p/find-slider-forms "(slider x 0 1)")))
    (is (= [] (p/find-slider-forms "(slider 0.5 0)")))
    (is (= [] (p/find-slider-forms "(slider 0.5 0 1 :log 2)"))))
  (testing "P3"
    (is (= {:from 16 :to 20 :text ":log"}
           (:mode (first (p/find-slider-forms "(slider 0.5 0 1 :log)")))))))

(deftest slider-form-at-test
  (testing "P4"
    (is (= bass-form (p/slider-form-at T 50)))
    (is (nil? (p/slider-form-at T 51)))
    (is (= 129 (:from (p/slider-form-at T 129))))))

(deftest visible-sliders-test
  (testing "P5"
    (doseq [[sel expected] [[[[0 0]] [50 129]]
                            [[[59 59]] [129]]
                            [[[50 50]] [129]]
                            [[[49 49]] [50 129]]
                            [[[66 66]] [129]]
                            [[[67 67]] [50 129]]
                            [[[0 151]] []]]]
      (is (= expected (mapv (comp :from :form) (p/visible-sliders T sel))) (pr-str sel))))
  (testing "P6"
    (is (= [] (p/visible-sliders "(slider 0.5\n 0 1)" [[0 0]])))
    (is (= [] (p/visible-sliders "(slider 0.5 1 0)" [[0 0]])))))

(deftest slider-toggle-edit-test
  (testing "P7"
    (is (= {:from 7 :to 11 :insert "(slider 0.25 0 2)" :cursor 19}
           (p/slider-toggle-edit "(decay 0.25)" 9))))
  (testing "P8"
    (is (= {:from 7 :to 24 :insert "0.25" :cursor 11}
           (p/slider-toggle-edit "(decay (slider 0.25 0 2))" 10)))
    (is (= {:from 7 :to 24 :insert "0.25" :cursor 11}
           (p/slider-toggle-edit "(decay (slider 0.25 0 2))" 24))))
  (testing "P9"
    (is (= {:from 18 :to 21 :insert "(slider 800 20 20000)" :cursor 29}
           (p/slider-toggle-edit "(fx :filter :freq 800)" 19)))
    (is (= {:from 12 :to 15 :insert "(slider 800 20 20000)" :cursor 23}
           (p/slider-toggle-edit "(fx :filter 800)" 13)))
    (is (= {:from 5 :to 8 :insert "(slider 1.5 0 1.5)" :cursor 16}
           (p/slider-toggle-edit "(amp 1.5 (seq :c4))" 6)))
    (is (= {:from 6 :to 7 :insert "(slider 2 0 2)" :cursor 15}
           (p/slider-toggle-edit "(fast 2 (seq :bd))" 6))))
  (testing "P10"
    (is (nil? (p/slider-toggle-edit "(seq :bd)" 3)))
    (is (nil? (p/slider-toggle-edit "; (decay 0.25)" 10)))
    (is (nil? (p/slider-toggle-edit "(bpm 120bpm)" 7)))))

(deftest slider-aware-finders-test
  (testing "P11"
    (is (= {:from 58 :to 61 :slider {:from 50 :to 66 :min 0 :max 1}}
           (p/find-param-num T 0 69 "amp")))
    (is (= {:from 109 :to 113} (p/find-param-num T 70 116 "decay"))))
  (testing "P12"
    (is (= {:from 26 :to 29 :insert "900" :slider {:from 18 :to 39 :min 20 :max 20000}}
           (p/fx-param-edit "(fx :filter :freq (slider 800 20 20000))" "filter" "freq" "900" false nil)))
    (is (= {:from 20 :to 23 :insert "0.45" :slider {:from 12 :to 28 :min 0 :max 1}}
           (p/fx-param-edit "(fx :reverb (slider 0.3 0 1))" "reverb" "wet" "0.45" true nil)))))

;; ─── Phase WS5: track flags ─────────────────────────────────────────────────

(defn- flag [doc k fl on?]
  (when-let [e (p/track-flag-edit doc k fl on?)] (apply-edit doc e)))

(deftest track-flag-edit-test
  (testing "add and remove :mute on a one-line form"
    (let [d "(track :hats (seq :hh :oh))"]
      (is (= "(track :hats (seq :hh :oh) :mute)" (flag d :hats :mute true)))
      (is (= d (flag (flag d :hats :mute true) :hats :mute false)))
      (is (= {:from 26 :to 26 :insert " :mute"} (p/track-flag-edit d :hats :mute true)))))
  (testing "already in the requested state → nil"
    (is (nil? (p/track-flag-edit "(track :hats (seq :hh))" :hats :mute false)))
    (is (nil? (p/track-flag-edit "(track :hats (seq :hh) :mute)" :hats :mute true))))
  (testing "missing or unclosed form → nil"
    (is (nil? (p/track-flag-edit "(track :kick (seq :bd))" :hats :mute true)))
    (is (nil? (p/track-flag-edit "(track :hats (seq :hh)" :hats :mute true)))
    (is (nil? (p/track-flag-edit "(track :hats)" :hats :mute true))))
  (testing "only the named track's form is edited"
    (let [d "(track :kick (seq :bd))\n(track :hats (seq :hh))"]
      (is (= "(track :kick (seq :bd))\n(track :hats (seq :hh) :solo)" (flag d :hats :solo true)))
      (is (= "(track :kick (seq :bd) :mute)\n(track :hats (seq :hh))" (flag d :kick :mute true)))))
  (testing "a name that prefixes another is not confused"
    (is (= "(track :hatsy (seq :hh))\n(track :hats (seq :oh) :mute)"
           (flag "(track :hatsy (seq :hh))\n(track :hats (seq :oh))" :hats :mute true))))
  (testing "both flags: add after existing flags, remove either one"
    (let [d "(track :x (seq :bd) :solo)"
          m (flag d :x :mute true)]
      (is (= "(track :x (seq :bd) :solo :mute)" m))
      (is (= "(track :x (seq :bd) :mute)" (flag m :x :solo false)))
      (is (= d (flag m :x :mute false)))))
  (testing "multi-line form with a ; comment inside"
    (let [d "(track :hats\n  ;; open hat on the 2\n  (seq :hh :oh))"
          m (flag d :hats :mute true)]
      (is (= "(track :hats\n  ;; open hat on the 2\n  (seq :hh :oh) :mute)" m))
      (is (= d (flag m :hats :mute false)))))
  (testing "a trailing comment before the closing paren stays intact"
    (let [d "(track :x (seq :bd) ; kick\n )"
          m (flag d :x :mute true)]
      (is (= "(track :x (seq :bd) :mute ; kick\n )" m))
      (is (= d (flag m :x :mute false)))))
  (testing "a flag on its own line is removed with its leading whitespace"
    (is (= "(track :x\n  (seq :bd))"
           (flag "(track :x\n  (seq :bd)\n  :mute)" :x :mute false))))
  (testing "a comment between pattern and flag: only one space goes"
    (is (= "(track :x (seq :bd) ; c\n)"
           (flag "(track :x (seq :bd) ; c\n :mute)" :x :mute false))))
  (testing "strings inside the form don't confuse the tokenizer"
    (is (= "(track :v (~ \"bd ( sd\") :mute)"
           (flag "(track :v (~ \"bd ( sd\"))" :v :mute true)))))

(deftest find-track-form-test
  (is (= {:from 0 :to 29 :flags #{:mute}}
         (p/find-track-form "(track :hats (seq :hh) :mute)" :hats)))
  (is (= #{:mute :solo} (:flags (p/find-track-form "(track :x (seq :bd) :solo :mute)" :x))))
  (is (= #{} (:flags (p/find-track-form ";; c\n(track :x (seq :bd))" :x))))
  (is (nil? (p/find-track-form "(track :x (seq :bd))" :y)))
  (is (nil? (p/find-track-form ";; (track :y (seq :bd))" :y))))

(deftest bpm-edit-test
  (testing "replaces the number of the first (bpm …) form"
    (let [doc "(bpm 120)\n(track :a (seq :bd :sd))"]
      (is (= "(bpm 480)\n(track :a (seq :bd :sd))" (apply-edit doc (p/bpm-edit doc 480))))
      (is (= "(bpm 97.3)\n(track :a (seq :bd :sd))" (apply-edit doc (p/bpm-edit doc 97.34))))
      (is (nil? (p/bpm-edit doc 120)))))
  (testing "skips comments and strings, keeps the first real form"
    (let [doc ";; (bpm 90)\n(bpm 100)\n(bpm 140)"]
      (is (= ";; (bpm 90)\n(bpm 130)\n(bpm 140)" (apply-edit doc (p/bpm-edit doc 130))))))
  (testing "a slider value is clamped to its range"
    (let [doc "(bpm (slider 120 60 200))"]
      (is (= "(bpm (slider 150 60 200))" (apply-edit doc (p/bpm-edit doc 150))))
      (is (= "(bpm (slider 200 60 200))" (apply-edit doc (p/bpm-edit doc 300))))))
  (testing "no (bpm …) form: inserted as the first line"
    (let [doc "(track :a (seq :bd :sd))"]
      (is (= "(bpm 90)\n(track :a (seq :bd :sd))" (apply-edit doc (p/bpm-edit doc 90)))))))

;;; ── Inspector sliders stay inside their own track (review, Dec 2026) ──

(deftest track-param-num-stays-in-its-track
  (testing "a track without the parameter never matches the next track's"
    (let [doc (str "(def riff (->> (seq :c2) (amp 0.4)))\n"
                   "(track :a riff)\n"
                   "(track :b (->> (seq :c3) (amp 0.8)))")]
      (is (nil? (p/track-param-num doc "a" "amp")))
      (is (= "0.8" (let [{:keys [from to]} (p/track-param-num doc "b" "amp")]
                     (subs doc from to))))))
  (testing "a track name that is a prefix of another, or only mentioned elsewhere"
    (let [doc (str ";; :bass is too loud\n"
                   "(mute! :bass)\n"
                   "(track :bassline (->> (seq :c3) (amp 0.3)))\n"
                   "(track :bass (->> (seq :c2) (amp 0.6) (decay 0.25)))")]
      (is (= "0.6" (let [{:keys [from to]} (p/track-param-num doc "bass" "amp")]
                     (subs doc from to))))
      (is (= "0.3" (let [{:keys [from to]} (p/track-param-num doc "bassline" "amp")]
                     (subs doc from to))))
      (is (nil? (p/track-param-num doc "bassline" "decay")))))
  (testing "a (slider …) value is still found, with its range"
    (let [doc "(track :a (seq :c2))\n(track :b (amp (slider 0.7 0 1) (seq :c3)))"]
      (is (= {:min 0 :max 1} (select-keys (:slider (p/track-param-num doc "b" "amp")) [:min :max])))
      (is (nil? (p/track-param-num doc "a" "amp")))))
  (testing "the anonymous track has no form: the whole buffer is its scope"
    (is (= {:from 5 :to 8} (p/track-param-num "(amp 0.5 (seq :bd))" "_" "amp"))))
  (testing "a named track that is not in this buffer matches nothing"
    (is (nil? (p/track-param-num "(track :b (amp 0.8 (seq :c3)))" "a" "amp")))))

(deftest track-scope-test
  (is (= [0 20] (p/track-scope "(track :a (seq :c2))\n(track :ab (seq :c3))" "a")))
  (is (= [21 42] (p/track-scope "(track :a (seq :c2))\n(track :ab (seq :c3))" "ab")))
  (is (nil? (p/track-scope "(track :a (seq :c2))" "b"))))
