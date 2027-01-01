(ns repulse.lisp.mini-test
  (:require [cljs.test :refer-macros [deftest is testing]]
            [repulse.lisp.mini :as mini]
            [repulse.core :as core]))

(def ^:private one-cycle
  (core/span (core/int->rat 0) (core/int->rat 1)))

(defn- values [pat]
  (mapv :value (core/query pat one-cycle)))

;;; ── Basic sequences ─────────────────────────────────────────────────

(deftest simple-sequence
  (is (= [:bd :sd :hh] (values (mini/parse "bd sd hh")))))

(deftest single-element
  (is (= [:bd] (values (mini/parse "bd")))))

(deftest rest-tilde
  (is (= [:bd :_ :sd] (values (mini/parse "bd ~ sd")))))

(deftest rest-underscore
  (is (= [:bd :_ :sd] (values (mini/parse "bd _ sd")))))

;;; ── Numbers and note names ──────────────────────────────────────────

(deftest number-value
  (is (= [440] (values (mini/parse "440")))))

(deftest note-keyword
  (is (= [:c4 :e4 :g4] (values (mini/parse "c4 e4 g4")))))

(deftest mixed-types
  (is (= [:bd 440 :c4] (values (mini/parse "bd 440 c4")))))

;;; ── Subdivision ─────────────────────────────────────────────────────

(deftest subdivision
  ;; "bd [sd hh]" → 2 top-level slots; second slot has 2 sub-events
  (let [evs (core/query (mini/parse "bd [sd hh]") one-cycle)]
    (is (= 3 (count evs)))
    (is (= :bd (:value (first evs))))
    (is (= :sd (:value (second evs))))
    (is (= :hh (:value (nth evs 2))))))

(deftest nested-subdivision
  ;; "bd [[sd hh] cp]" → bd takes half, then [sd hh] and cp split the other half
  (let [evs (core/query (mini/parse "bd [[sd hh] cp]") one-cycle)]
    (is (= 4 (count evs)))
    (is (= :bd (:value (first evs))))))

;;; ── Repetition ──────────────────────────────────────────────────────

(deftest repetition
  ;; "hh*4" → fast 4 of a single hh — produces 4 events per cycle
  (let [evs (core/query (mini/parse "hh*4") one-cycle)]
    (is (= 4 (count evs)))
    (is (every? #(= :hh (:value %)) evs))))

(deftest repetition-in-sequence
  ;; "bd hh*2 sd" → 3 top-level slots; hh slot has 2 sub-events
  (let [evs (core/query (mini/parse "bd hh*2 sd") one-cycle)]
    (is (= 4 (count evs)))
    (is (= :bd (:value (first evs))))
    (is (= :hh (:value (second evs))))
    (is (= :hh (:value (nth evs 2))))
    (is (= :sd (:value (nth evs 3))))))

;;; ── Alternation ─────────────────────────────────────────────────────

(deftest alternation-cycle-0
  ;; "<bd sd>" on cycle 0 → bd
  (let [evs (core/query (mini/parse "<bd sd>") (core/span [0 1] [1 1]))]
    (is (= [:bd] (mapv :value evs)))))

(deftest alternation-cycle-1
  ;; "<bd sd>" on cycle 1 → sd
  (let [evs (core/query (mini/parse "<bd sd>") (core/span [1 1] [2 1]))]
    (is (= [:sd] (mapv :value evs)))))

(deftest alternation-multi-cycle-span
  ;; (fast 2 "<bd sd>") asks for two cycles at once → bd then sd
  (is (= [:bd :sd] (values (core/fast 2 (mini/parse "<bd sd>"))))))

(deftest alternation-wraps
  ;; "<bd sd cp>" on cycle 3 → wraps back to bd
  (let [evs (core/query (mini/parse "<bd sd cp>") (core/span [3 1] [4 1]))]
    (is (= [:bd] (mapv :value evs)))))

;;; ── Sample index ────────────────────────────────────────────────────

(deftest sample-index
  (let [evs (core/query (mini/parse "bd:2") one-cycle)]
    (is (= 1 (count evs)))
    (is (= {:bank :bd :n 2} (:value (first evs))))))

(deftest sample-index-in-sequence
  (let [vals (values (mini/parse "bd:0 sd:1"))]
    (is (= [{:bank :bd :n 0} {:bank :sd :n 1}] vals))))

;;; ── Probability ─────────────────────────────────────────────────────

(defn- vc [pat n]
  (mapv :value (sort-by #(core/rat->float (:start (:whole %)))
                        (core/query-onsets pat (core/cycle-span n)))))

(defn- vcs [s from to] (mapv #(vc (mini/parse s) %) (range from to)))

(defn- parse-msg [s]
  (try (mini/parse s) nil (catch :default e (ex-message e))))

(deftest tl4-degrade-deterministic
  (is (= [[] [:bd] [] [:bd]] (vcs "bd?" 0 4)))
  (is (= (vcs "hh*8?" 0 4) (vcs "hh*8?" 0 4)))
  (is (= (vc (mini/parse "hh*8?") 0) (vc (mini/parse "hh*8?") 0)))
  (is (= [[:c :d] [:a :d] [:c :d] [:a :d]] (vcs "a? b? c? d?" 0 4)))
  (is (= [[:b] [:a :d] [:c :d] [:a :c :d]] (vcs "[a b c d]?" 0 4)))
  (is (= [2 5] (mapv #(count (vc (mini/parse "hh*8?") %)) [0 1]))))

(deftest tl4-degrade-amount
  (is (= [4 7] (mapv #(count (vc (mini/parse "hh*8?0.3") %)) [0 1])))
  (is (= [[:b] [:a :b] [:b] [:a :b]] (vcs "a?0.3 b" 0 4)))
  (testing "a space after ? makes 0.3 a separate step"
    (is (= [[0.3]] (vcs "a? 0.3" 0 1)))
    (is (= [[:a 0.3]] (vcs "a? 0.3" 1 2)))))

(deftest tl4-random-choice
  (is (= [[:a] [:b] [:a] [:b] [:a] [:a] [:b] [:a]] (vcs "a | b" 0 8)))
  (is (= [[:bd] [:sd :sd] [:bd] [:hh :hh :hh] [:bd] [:bd]] (vcs "[bd | sd sd | hh*3]" 0 6)))
  (is (= [[] [:a] [] [:a] [:b] [] [:a] []] (vcs "a? | b" 0 8))))

(deftest tl4-random-choice-errors
  (is (= "| is only allowed at top level and inside [ ] in mini-notation at position 0"
         (parse-msg "<a | b>")))
  (is (= "| is only allowed at top level and inside [ ] in mini-notation at position 0"
         (parse-msg "{a | b}")))
  (is (= "Cannot mix , and | in one group in mini-notation at position 6"
         (parse-msg "[a, b | c]")))
  (is (nil? (parse-msg "[a | b] c"))))

(deftest tl4-seed-numbering
  (testing "feet groups consume a seed after their children (post-order)"
    (is (= (vcs "a? . b?" 0 4) (vcs "a? . b?" 0 4))))
  (testing "different positions use different seeds"
    (is (not= (vcs "a? a? a? a?" 0 8) (vcs "a? a? a? a?" 8 16)))))

;;; ── Weight / elongation ─────────────────────────────────────────────

(deftest weight-simple
  ;; "bd@3 sd" → bd takes 3/4 of the cycle, sd takes 1/4
  (let [evs (core/query (mini/parse "bd@3 sd") one-cycle)]
    (is (= 2 (count evs)))
    (is (= :bd (:value (first evs))))
    (is (= :sd (:value (second evs))))
    ;; bd occupies [0, 3/4), sd occupies [3/4, 1)
    (let [bd-end   (core/rat->float (:end (:part (first evs))))
          sd-start (core/rat->float (:start (:part (second evs))))]
      (is (< (Math/abs (- bd-end 0.75)) 0.01))
      (is (< (Math/abs (- sd-start 0.75)) 0.01)))))

;;; ── Composition with Lisp ───────────────────────────────────────────

(deftest fast-of-mini
  (let [pat (core/fast 2 (mini/parse "bd sd"))
        evs (core/query pat one-cycle)]
    (is (= 4 (count evs)))))

(deftest stack-of-minis
  (let [pat (core/stack* [(mini/parse "bd sd") (mini/parse "hh hh hh hh")])
        evs (core/query pat one-cycle)]
    (is (= 6 (count evs)))))

;;; ── Edge cases ──────────────────────────────────────────────────────

(deftest empty-string
  (let [evs (core/query (mini/parse "") one-cycle)]
    (is (empty? evs))))

(deftest extra-whitespace
  (is (= [:bd :sd] (values (mini/parse "  bd   sd  ")))))

(deftest group-with-suffix
  ;; "[bd sd]*2" — the group is repeated twice
  (let [evs (core/query (mini/parse "[bd sd]*2") one-cycle)]
    (is (= 4 (count evs)))))

(deftest rational-atoms-are-exact
  ;; TL1: "1/8" used to parse as the float 1 (parseFloat stops at "/")
  (is (= [[1 8] [1 4]] (values (mini/parse "1/8 2/8"))))
  (is (= [[-1 2]] (values (mini/parse "-1/2")))))

;;; ── Phase TL3: nested alternation, !, ., ",", {}%n, (k,n,r) ─────────

(defn- cyc-evs [s c]
  (sort-by (juxt #(core/rat->float (:start (:whole %))) #(str (:value %)))
           (core/query (mini/parse s) (core/cycle-span c))))

(defn- tuples
  "[value whole-start whole-end part-start part-end] with rationals as vectors"
  [evs]
  (mapv (fn [e] [(:value e) (:start (:whole e)) (:end (:whole e))
                 (:start (:part e)) (:end (:part e))])
        evs))

(defn- wh [evs] (mapv (fn [e] [(:value e) (:start (:whole e)) (:end (:whole e))]) evs))

(defn- onset-starts [s c]
  (mapv #(:start (:whole %))
        (sort-by #(core/rat->float (:start (:whole %)))
                 (core/query-onsets (mini/parse s) (core/cycle-span c)))))

(deftest tl3-exact-sequence-times
  (is (= [[:a [0 1] [1 3]] [:b [1 3] [2 3]] [:c [2 3] [1 1]]]
         (wh (cyc-evs "a b c" 0)))))

(deftest tl3-nested-alternation-alternates
  (is (= [[:b [1 1] [3 2]] [:c [3 2] [2 1]]] (wh (cyc-evs "<a b> c" 1))))
  (is (= [[:a [0 1] [1 2]] [:c [1 2] [1 1]]] (wh (cyc-evs "<a b> c" 0)))))

(deftest alternation-inside-alternation-plays-everything
  ;; Regression: "<a <b c>>" played a c a c — b was never reached.
  (is (= [[:a] [:b] [:a] [:c]]
         (mapv #(mapv :value (cyc-evs "<a <b c>>" %)) (range 4))))
  (is (= [[:a] [:b] [:a] [:c] [:a] [:d]]
         (mapv #(mapv :value (cyc-evs "<a <b c d>>" %)) (range 6)))))

(deftest tl3-bang-replicate
  (is (= (wh (cyc-evs "bd bd bd sd" 0)) (wh (cyc-evs "bd!3 sd" 0))))
  (is (= (wh (cyc-evs "bd bd sd" 0)) (wh (cyc-evs "bd ! sd" 0))))
  (is (= (wh (cyc-evs "[bd sd] [bd sd]" 0)) (wh (cyc-evs "[bd sd]!2" 0))))
  (let [src (fn [s] (mapv :source (core/query (mini/parse s 10) (core/cycle-span 0))))]
    (is (= [{:from 10 :to 12} {:from 10 :to 12} {:from 10 :to 12}]
           (take 3 (src "bd!3 sd"))))))

(deftest tl3-dot-grouping
  (is (= [[:bd [0 1] [1 4]] [:sd [1 4] [1 2]] [:hh [1 2] [2 3]] [:hh [2 3] [5 6]] [:hh [5 6] [1 1]]]
         (wh (cyc-evs "bd sd . hh hh hh" 0))))
  (is (= [0.5 1] (mapv :value (cyc-evs "0.5 1" 0)))))

(deftest tl3-comma-layers
  (is (= [[:bd [0 1] [1 1]] [:hh [0 1] [1 2]] [:hh [1 2] [1 1]]]
         (wh (cyc-evs "[bd, hh hh]" 0))))
  (is (= 3 (count (cyc-evs "[c3,e3,g3]" 0))))
  (is (every? #(= [[0 1] [1 1]] [(:start (:whole %)) (:end (:whole %))]) (cyc-evs "[c3,e3,g3]" 0)))
  (is (= 5 (count (cyc-evs "bd sd, hh hh hh" 0)))))

(deftest tl3-polymeter-braces
  (is (= [:a :b :c :a] (mapv :value (cyc-evs "{a b c}%4" 0))))
  (is (= [:b :c :a :b] (mapv :value (cyc-evs "{a b c}%4" 1))))
  (is (= [[:a [0 1] [1 4]] [:b [1 4] [1 2]] [:c [1 2] [3 4]] [:a [3 4] [1 1]]]
         (wh (cyc-evs "{a b c}%4" 0))))
  (is (= (wh (cyc-evs "{a b c, d e}" 1))
         (wh (sort-by (juxt #(core/rat->float (:start (:whole %))) #(str (:value %)))
                      (core/query (core/polymeter nil [[:a :b :c] [:d :e]]) (core/cycle-span 1)))))))

(deftest tl3-euclid-suffix
  (is (= [[0 1] [3 8] [3 4]] (onset-starts "bd(3,8)" 0)))
  (is (= [[1 8] [1 2] [3 4]] (onset-starts "bd(3,8,2)" 0)))
  (is (= [[1 1] [5 4] [11 8] [13 8] [7 4]] (onset-starts "bd(<3 5>,8)" 1)))
  (is (every? #(= [1 8] (core/rat- (:end (:whole %)) (:start (:whole %))))
              (cyc-evs "bd(3,8)" 0))))

(deftest tl3-parse-errors
  (doseq [s ["{a b" "bd(3,8" "! bd" "[a b" "<a b"]]
    (is (= :mini-parse-error
           (try (mini/parse s) nil
                (catch :default e (:type (ex-data e)))))
        s)))

;;; ── Phase QA1: errors with positions, fractions, strict numbers ─────

(defn- qa1-err [s offset]
  (try (mini/parse s offset) nil
       (catch :default e (assoc (select-keys (ex-data e) [:type :str-from :str-to :from :to])
                                :message (ex-message e)))))

(defn- onsets
  "[[value whole-start whole-end] …] of onset events in cycles [0, n), as floats."
  [pat n]
  (->> (core/query-onsets pat (core/span [0 1] [n 1]))
       (map (fn [{:keys [value whole]}]
              [value (core/rat->float (:start whole)) (core/rat->float (:end whole))]))
       (sort-by second)
       vec))

(deftest qa1-trailing-tokens
  (is (= {:type :mini-parse-error :str-from 3 :str-to 4
          :message "Unexpected \"]\" in mini-notation at position 3"}
         (qa1-err "bd ] sd" nil)))
  (is (= "Unexpected \">\" in mini-notation at position 3" (:message (qa1-err "bd > sd" nil))))
  (is (= "Unexpected \"}\" in mini-notation at position 2" (:message (qa1-err "a }" nil))))
  (is (= "Unexpected \")\" in mini-notation at position 1" (:message (qa1-err "a)" nil))))
  (is (= "Unexpected \":\" in mini-notation at position 0" (:message (qa1-err ":bd" nil)))))

(deftest qa1-error-ranges
  (testing "base-offset adds :from/:to over the token"
    (is (= {:from 13 :to 14} (select-keys (qa1-err "bd ] sd" 10) [:from :to]))))
  (testing "end of input: position = length, underline the last character"
    (let [e (qa1-err "bd [sd" 10)]
      (is (= "Expected ] in mini-notation at position 6" (:message e)))
      (is (= {:from 15 :to 16} (select-keys e [:from :to])))))
  (testing "without base-offset there is no :from"
    (is (nil? (:from (qa1-err "bd ] sd" nil))))))

(deftest qa1-fractional-suffixes
  (testing "* takes fractions"
    (is (= [[:hh 0 2] [:hh 2 4]] (onsets (mini/parse "hh*0.5") 4)))
    (is (= [[:bd 0 (/ 2 3)] [:bd (/ 2 3) (/ 4 3)]] (onsets (mini/parse "bd*1.5") 1)))
    (is (= [[:bd 0 (/ 2 3)] [:bd (/ 2 3) (/ 4 3)]] (onsets (mini/parse "bd*3/2") 1))))
  (testing "@ takes fractions"
    (is (= [[:bd 0 0.6] [:sd 0.6 1]] (onsets (mini/parse "bd@1.5 sd") 1)))
    (is (= [[:bd 0 0.6] [:sd 0.6 1]] (onsets (mini/parse "bd@3/2 sd") 1))))
  (testing "a non-number after * or @ is an error"
    (is (= "Expected a number after * in mini-notation at position 3"
           (:message (qa1-err "bd*x sd" nil))))
    (is (= "Expected a number after @ in mini-notation at position 3"
           (:message (qa1-err "bd@2x" nil))))))

(deftest qa1-strict-numbers
  (is (= [:808bd] (values (mini/parse "808bd"))))
  (is (= [:1e3] (values (mini/parse "1e3"))))
  (is (= [:1x] (values (mini/parse "1x"))))
  (is (= [1.5 -2 0.5] (values (mini/parse "1.5 -2 .5"))))
  (is (= [[1 8]] (values (mini/parse "1/8")))))

(deftest qa1-bang-cap
  (is (= "! count = 100000000 exceeds the limit of 1024 in mini-notation at position 2"
         (:message (qa1-err "bd!100000000" nil))))
  (is (= 1024 (count (values (mini/parse "bd!1024"))))))

;;; ── Phase TL8: "/" slow ─────────────────────────────────────────────

(defn- tl8-q [s from to]
  (->> (core/query (mini/parse s) (core/span (core/rat from 1) (core/rat to 1)))
       (filter core/onset?)
       (sort-by #(core/rat->float (:start (:whole %))))
       (mapv (fn [e] [(:value e) (:start (:whole e)) (:end (:whole e))]))))

(deftest slash-slows-an-element
  (testing "\"hh/2\" lasts two cycles: step 2 of \"bd hh/2\" plays :hh every other cycle"
    (is (= [[:bd [0 1] [1 2]] [:hh [1 2] [3 2]]] (tl8-q "bd hh/2" 0 1)))
    (is (= [[:bd [1 1] [3 2]]] (tl8-q "bd hh/2" 1 2))))
  (testing "a slowed group"
    (is (= [[:bd [0 1] [1 1]]] (tl8-q "[bd sd]/2" 0 1)))
    (is (= [[:sd [1 1] [2 1]]] (tl8-q "[bd sd]/2" 1 2))))
  (testing "a slowed alternation"
    (is (= [[:a [0 1] [2 1]]] (tl8-q "<a b>/2" 0 2)))
    (is (= [[:b [2 1] [4 1]]] (tl8-q "<a b>/2" 2 4))))
  (testing "* and / combine; / takes decimals"
    (is (= [[:bd [0 1] [1 1]]] (tl8-q "bd*2/2" 0 1)))
    (is (= [[:bd [0 1] [3 2]]] (tl8-q "bd/1.5" 0 1))))
  (testing "a slowed step keeps its slot: \"a/2 b\" is still two steps"
    (is (= [[:a [0 1] [1 1]] [:b [1 2] [1 1]]] (tl8-q "a/2 b" 0 1)))))

(deftest slash-in-numbers-and-chord-names
  (testing "\"3/2\" and \"1/8\" stay exact rationals"
    (is (= [[3 2]] (values (mini/parse "3/2"))))
    (is (= [[1 8]] (values (mini/parse "1/8"))))
    (is (= [[1 8] [3 4]] (values (mini/parse "1/8 3/4")))))
  (testing "[3]/2 is 3 slowed by 2"
    (is (= [[3 [0 1] [2 1]]] (tl8-q "[3]/2" 0 2))))
  (testing "a slash that is not followed by a number stays in the word (slash chords)"
    (is (= [:C/E] (values (mini/parse "C/E"))))))
