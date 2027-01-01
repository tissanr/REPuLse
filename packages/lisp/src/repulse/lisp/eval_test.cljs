(ns repulse.lisp.eval-test
  (:require [cljs.test :refer-macros [deftest is testing]]
            [repulse.core :as core]
            [repulse.lisp.core :as lisp]
            [repulse.lisp.eval :as leval]
            [repulse.lisp.reader :as reader]
            [repulse.lisp.builtins.slider :as b-slider]))

;;; Helpers

(defn- make-test-env []
  (leval/make-env (fn [] nil) (fn [_] nil)))

(def ^:private one-cycle
  (core/span (core/int->rat 0) (core/int->rat 1)))

;;; ── seq source ───────────────────────────────────────────────────────

(deftest lisp-seq-attaches-source
  (testing "seq in Lisp attaches :source to events from keyword positions"
    (let [code "(seq :bd :sd)"
          ;;    0123456789012
          ;;         ^5   ^9
          env  (make-test-env)
          pat  (:result (lisp/eval-string code env))
          evs  (core/query pat one-cycle)]
      (is (= 2 (count evs)))
      ;; :bd starts at position 5 (after "(seq "), ends at 8
      (is (= {:from 5 :to 8} (:source (first evs))))
      ;; :sd starts at 9, ends at 12
      (is (= {:from 9 :to 12} (:source (second evs)))))))

;;; ── ->> source propagation ───────────────────────────────────────────

(deftest lisp-thread-last-preserves-source
  (testing "->> passes :source through param chains"
    (let [code "(->> (seq :c4 :e4 :g4) (amp 0.7) (attack 0.02) (decay 0.5))"
          ;;    0         1         2         3         4         5
          ;;    0123456789012345678901234567890123456789012345678901234567890
          ;;              ^10  ^14  ^18
          env  (make-test-env)
          pat  (:result (lisp/eval-string code env))
          evs  (core/query pat one-cycle)]
      (is (= 3 (count evs)))
      ;; :c4 is at positions 10-13
      (is (= {:from 10 :to 13} (:source (nth evs 0))))
      ;; :e4 is at positions 14-17
      (is (= {:from 14 :to 17} (:source (nth evs 1))))
      ;; :g4 is at positions 18-21
      (is (= {:from 18 :to 21} (:source (nth evs 2)))))))

(deftest lisp-amp-preserves-source
  (testing "(amp v pat) preserves :source in Lisp evaluator"
    (let [code "(amp 0.7 (seq :c4 :e4))"
          ;;    0         1         2
          ;;    0123456789012345678901 2
          ;;    (amp 0.7 (seq :c4 :e4))
          ;;                  ^14  ^18
          env  (make-test-env)
          pat  (:result (lisp/eval-string code env))
          evs  (core/query pat one-cycle)]
      (is (= 2 (count evs)))
      ;; :c4 starts at 14 (after "(amp 0.7 (seq "), ends at 17
      (is (= {:from 14 :to 17} (:source (first evs))))
      ;; :e4 starts at 18, ends at 21
      (is (= {:from 18 :to 21} (:source (second evs)))))))

;;; ── choose / wchoose source propagation ─────────────────────────────

(deftest lisp-choose-attaches-source
  (testing "choose (a signal since TL4) carries the :source of the sampled element"
    (let [pat (:result (lisp/eval-string "(choose [:a :b :c])" (make-test-env)))
          ev  (first (core/query pat (core/span [1 4] [1 2])))]
      ;; (choose [:a :b :c]) — :b sits at 12-14
      (is (= :b (:value ev)))
      (is (= {:from 12 :to 14} (:source ev)))))
  (testing "choose-cycles attaches :source of the chosen element to the event"
    (let [code "(choose-cycles [:a :b :c :d])"
          ;;    0         1         2
          env  (make-test-env)
          pat  (:result (lisp/eval-string code env))
          srcs #{;; (choose-cycles [ — :a at 16-18, :b at 19-21, :c at 22-24, :d at 25-27
                 {:from 16 :to 18} {:from 19 :to 21}
                 {:from 22 :to 24} {:from 25 :to 27}}]
      (is (some? pat))
      ;; Every chosen event must carry a :source pointing to one of the keywords
      (doseq [cy (range 20)]
        (let [ev (first (core/query pat (core/cycle-span cy)))]
          (is (contains? srcs (:source ev))))))))

;;; ── partial application of combinators ───────────────────────────────

(deftest fast-partial-returns-transform-fn
  (testing "(fast n) returns a function, not a pattern"
    (let [env (make-test-env)
          ;; (fast 2) should return a fn, not crash
          f   (:result (lisp/eval-string "(fast 2)" env))]
      (is (fn? f)))))

(deftest jux-fast-partial
  (testing "(jux (fast 2) pat) does not crash and produces events"
    (let [env  (make-test-env)
          pat  (:result (lisp/eval-string "(jux (fast 2) (seq :c4 :e4))" env))
          evs  (core/query pat (core/cycle-span 0))]
      (is (some? pat))
      (is (pos? (count evs))))))

(deftest transpose-partial-returns-transform-fn
  (testing "(transpose n) returns a function"
    (let [env (make-test-env)
          f   (:result (lisp/eval-string "(transpose 12)" env))]
      (is (fn? f)))))

;;; ── Phase M: loop/recur ─────────────────────────────────────────────

(deftest loop-basic
  (testing "(loop [i 0] ...) counts to 10"
    (let [env (make-test-env)
          r   (:result (lisp/eval-string "(loop [i 0] (if (>= i 10) i (recur (+ i 1))))" env))]
      (is (= 10 r)))))

(deftest loop-multiple-bindings
  (testing "loop with two bindings sums 0..10"
    (let [env (make-test-env)
          r   (:result (lisp/eval-string "(loop [i 0 s 0] (if (> i 10) s (recur (+ i 1) (+ s i))))" env))]
      (is (= 55 r)))))

(deftest loop-returns-body-value
  (testing "loop returns the last expression in body when no recur"
    (let [env (make-test-env)
          r   (:result (lisp/eval-string "(loop [x 42] x)" env))]
      (is (= 42 (leval/unwrap r))))))

(deftest loop-large-count-no-overflow
  (testing "loop handles 10000 iterations without stack overflow"
    (let [env (make-test-env)
          r   (:result (lisp/eval-string "(loop [i 0] (if (>= i 10000) i (recur (+ i 1))))" env))]
      (is (= 10000 r)))))

(deftest loop-runaway-returns-eval-error
  (testing "runaway loop/recur stops at the evaluator budget"
    (let [env (make-test-env)
          r   (lisp/eval-string "(loop [i 0] (recur (+ i 1)))" env)]
      (is (lisp/eval-error? r))
      (is (= "loop exceeded 10000 iterations" (:message r))))))

;;; ── Phase M: defn ────────────────────────────────────────────────────

(defn- eval-seq
  "Evaluate multiple forms sharing one env. Returns result of last form."
  [src]
  (let [env (make-test-env)
        forms (reader/read-all src)]
    (last (map #(leval/eval-form % env) forms))))

(deftest defn-basic
  (testing "(defn double [x] (* x 2)) works"
    (is (= 6 (eval-seq "(defn double [x] (* x 2)) (double 3)")))))

(deftest defn-recursive
  (testing "(defn fact [n] ...) computes factorial"
    (is (= 120 (eval-seq "(defn fact [n] (if (<= n 1) 1 (* n (fact (- n 1))))) (fact 5)")))))

;;; ── Phase M: defmacro + quasiquote ──────────────────────────────────

(deftest defmacro-simple-wrap
  (testing "macro that doubles a value by expanding to (+ x x)"
    ;; The macro receives the unevaluated argument form (a number literal 5)
    ;; and expands to a list that is then evaluated: (+ 5 5) → 10
    (is (= 10 (eval-seq "(defmacro add-self [x] (list (symbol \"+\") x x)) (add-self 5)")))))

(deftest defmacro-quasiquote-pattern
  (testing "macro using backtick/unquote expanding to a pattern combinator"
    (let [env (make-test-env)
          ;; (swing 0.04 pat) expands to (off 0.04 identity pat)
          code "(defmacro swing [amount pat] `(off ~amount identity ~pat)) (swing 0.04 (seq :bd :sd))"
          r    (:result (lisp/eval-string code env))]
      (is (some? r))
      (is (fn? (:query r))))))

(deftest quasiquote-basic
  (testing "quasiquote with unquote inserts the evaluated value"
    (let [env (make-test-env)
          r   (:result (lisp/eval-string "(let [x 42] (quasiquote (unquote x)))" env))]
      (is (= 42 (leval/unwrap r))))))

(deftest quasiquote-splice
  (testing "quasiquote with splice-unquote splices a list into the template"
    (let [env (make-test-env)
          r   (:result (lisp/eval-string
                         "(let [xs (list 2 3 4)] (quasiquote (1 (splice-unquote xs) 5)))"
                         env))]
      ;; result is a list; elements may be SourcedVals from the template positions
      (is (= '(1 2 3 4 5) (map leval/unwrap r))))))

;;; ── Phase M: rational literals ───────────────────────────────────────

(deftest rational-literal-reads
  (testing "1/4 parses as a two-element vector [1 4]"
    (let [forms (reader/read-all "1/4")
          v     (leval/unwrap (first forms))]
      (is (= [1 4] v)))))

(deftest rational-used-in-arithmetic
  (testing "rational pair coerces to float in arithmetic"
    (let [env (make-test-env)
          r   (:result (lisp/eval-string "(* 1/4 4)" env))]
      (is (= 1.0 r)))))

(deftest rational-in-slow
  (testing "(slow 1/4 (seq :bd :sd)) does not crash"
    (let [env (make-test-env)
          r   (:result (lisp/eval-string "(slow 1/4 (seq :bd :sd))" env))]
      (is (some? r))
      (is (fn? (:query r))))))

;;; ── Phase M: collection helpers ──────────────────────────────────────

(deftest conj-test
  (testing "(conj [1 2] 3) → [1 2 3]"
    (let [env (make-test-env)
          r   (:result (lisp/eval-string "(conj [1 2] 3)" env))]
      (is (= [1 2 3] (mapv leval/unwrap r))))))

(deftest apply-test
  (testing "(apply + (list 1 2 3)) → 6"
    (let [env (make-test-env)
          r   (:result (lisp/eval-string "(apply + (list 1 2 3))" env))]
      (is (= 6 r)))))

(deftest range-test
  (testing "(range 5) → (0 1 2 3 4)"
    (let [env (make-test-env)
          r   (:result (lisp/eval-string "(vec (range 5))" env))]
      (is (= [0 1 2 3 4] r)))))

(deftest parenthesized-literal-list
  (testing "literal lists can start with a sourced number"
    (let [env (make-test-env)
          r   (:result (lisp/eval-string "(vec (-1.0 -0.5 0 0.5 1.0))" env))]
      (is (= [-1.0 -0.5 0 0.5 1.0] (mapv leval/unwrap r))))))

(deftest apply-seq-from-list
  (testing "(apply seq (list :bd :sd :hh)) creates a pattern"
    (let [env (make-test-env)
          r   (:result (lisp/eval-string "(apply seq (list :bd :sd :hh))" env))]
      (is (some? r))
      (is (fn? (:query r))))))

;;; ── Phase M: defn + loop integration ────────────────────────────────

(deftest defn-with-loop
  (testing "defn using loop to build a note list"
    (let [env  (make-test-env)
          code "(defn gen [n]
                  (loop [notes [] i 0]
                    (if (>= i n)
                      (apply seq notes)
                      (recur (conj notes (+ 200 (* i 30))) (+ i 1)))))
                (gen 4)"
          r    (:result (lisp/eval-string code env))]
      (is (some? r))
      (is (fn? (:query r)))
      ;; pattern should have 4 events per cycle
      (let [evs (core/query r one-cycle)]
        (is (= 4 (count evs)))))))

;;; ── R0: correctness fixes ───────────────────────────────────────────

(deftest and-short-circuits
  (testing "(and) returns true"
    (is (= true (leval/unwrap (:result (lisp/eval-string "(and)" (make-test-env)))))))
  (testing "(and false ...) does not evaluate later operands"
    (is (= false (leval/unwrap (:result (lisp/eval-string "(and false undefined-sym)" (make-test-env)))))))
  (testing "(and ...) returns the last truthy value"
    (is (= :c (leval/unwrap (:result (lisp/eval-string "(and :a :b :c)" (make-test-env))))))))

(deftest or-short-circuits
  (testing "(or) returns nil"
    (is (= nil (:result (lisp/eval-string "(or)" (make-test-env))))))
  (testing "(or truthy ...) does not evaluate later operands"
    (is (= :found (leval/unwrap (:result (lisp/eval-string "(or :found undefined-sym)" (make-test-env)))))))
  (testing "nested combinations preserve short-circuit behaviour"
    (is (= :ok
           (leval/unwrap (:result (lisp/eval-string "(or nil (and true :ok) undefined-sym)" (make-test-env))))))
    (is (= false
           (leval/unwrap (:result (lisp/eval-string "(and true (or nil false) undefined-sym)" (make-test-env))))))))

(deftest eval-error-map-is-data
  (testing "a user map with :error is returned as plain data"
    (let [env    (make-test-env)
          result (lisp/eval-string "(do (def err {:error \"x\"}) err)" env)]
      (is (map? (:result result)))
      (is (= {:error "x"} (:result result))))))

(deftest eval-string-single-form-eval-error-bubbles
  (testing "a single-form EvalError is returned directly"
    (let [env    (assoc (make-test-env) "fail-now" (fn [] (lisp/eval-error "nope")))
          result (lisp/eval-string "(fail-now)" env)]
      (is (lisp/eval-error? result))
      (is (= "nope" (:message result))))))

(deftest eval-string-final-form-eval-error-bubbles
  (testing "a final-form EvalError in a multi-form program is returned directly"
    (let [env    (assoc (make-test-env)
                        "fail-later" (fn [] (lisp/eval-error "nope")))
          result (lisp/eval-string "(def ok 1)\n(fail-later)" env)]
      (is (lisp/eval-error? result))
      (is (= "nope" (:message result))))))

;;; ── Keyword as lookup function ───────────────────────────────────────

(deftest keyword-as-function-basic
  (testing "(:key m) looks up key in map"
    (is (= 42 (eval-seq "(:answer {:answer 42})")))))

(deftest keyword-as-function-missing-returns-nil
  (testing "(:key m) returns nil when key absent"
    (is (nil? (eval-seq "(:missing {:answer 42})")))))

(deftest keyword-as-function-with-default
  (testing "(:key m default) returns default when key absent"
    (is (= 0 (eval-seq "(:missing {:answer 42} 0)")))))

(deftest keyword-as-function-via-def
  (testing "keyword lookup works on a def'd map"
    (is (= 99 (eval-seq "(def m {:x 99}) (:x m)")))))

;;; ── Phase SONG4: eval-string {:offset n} ──────────────────────────────

(deftest eval-string-offset-shifts-event-sources
  (testing "L1: {:offset 1000} shifts event :source ranges"
    (let [env (make-test-env)
          evs (core/query (:result (lisp/eval-string "(seq :bd :sd)" env {:offset 1000})) one-cycle)]
      (is (= [{:from 1005 :to 1008} {:from 1009 :to 1012}] (mapv :source evs)))))
  (testing "L1: 2-arity result is unchanged"
    (let [env (make-test-env)
          evs (core/query (:result (lisp/eval-string "(seq :bd :sd)" env)) one-cycle)]
      (is (= [{:from 5 :to 8} {:from 9 :to 12}] (mapv :source evs)))))
  (testing "mini-notation positions are shifted too"
    (let [env (make-test-env)
          evs (core/query (:result (lisp/eval-string "(~ \"bd sd\")" env {:offset 1000})) one-cycle)]
      (is (= [{:from 1004 :to 1006} {:from 1007 :to 1009}] (mapv :source evs))))))

(deftest eval-string-offset-shifts-eval-error
  (testing "L2: undefined symbol error position is shifted"
    (let [r (lisp/eval-string "(qqqqqqqq 1)" (make-test-env) {:offset 1000})]
      (is (lisp/eval-error? r))
      (is (= "Undefined symbol: qqqqqqqq" (:message r)))
      (is (= {:from 1001 :to 1009} (:source r))))))

(deftest eval-string-offset-shifts-read-error
  (testing "L3: reader error position is shifted"
    (let [r (lisp/eval-string "(seq \"ab" (make-test-env) {:offset 1000})]
      (is (lisp/eval-error? r))
      (is (= "Unterminated string — missing closing \"" (:message r)))
      (is (= {:from 1005 :to 1006} (:source r))))))

(deftest shift-sources-preserves-collection-types
  (let [[form] (reader/read-all "(def m {:a [1 (x)]})" 10)]
    (is (seq? form))
    (is (= {:from 10 :to 30} (:source (meta form))))
    (let [m (nth form 2)]
      (is (map? m))
      (is (= {:from 17 :to 29} (:source (meta m))))
      (let [[k v] (first m)]
        (is (= {:from 18 :to 20} (:source k)))
        (is (vector? v))
        (is (seq? (second v)))))))

;;; ── master special form (Phase WS2, no app hook) ─────────────────────

(defn- master-env [calls]
  (assoc (make-test-env)
         "fx" (fn [& args] (swap! calls conj (mapv leval/deep-unwrap args)) nil)))

(deftest master-form-runs-fx-children-in-order
  (testing "E1: children run in source order, result nil"
    (let [calls (atom [])
          r (lisp/eval-string "(master (fx :reverb 0.3) (fx :delay 0.25))" (master-env calls))]
      (is (= {:result nil} r))
      (is (= [[:reverb 0.3] [:delay 0.25]] @calls)))))

(deftest master-form-rejects-non-fx-child
  (testing "E2: non-fx child is an eval error with the child's range"
    (let [calls (atom [])
          r (lisp/eval-string "(master (seq :bd))" (master-env calls))]
      (is (lisp/eval-error? r))
      (is (= "master only takes (fx …) forms — got (seq :bd)" (:message r)))
      (is (= {:from 8 :to 17} (:source r)))
      (is (= [] @calls))))
  (testing "E3: children are checked before any runs"
    (let [calls (atom [])
          r (lisp/eval-string "(master (fx :reverb 0.3) :reverb)" (master-env calls))]
      (is (lisp/eval-error? r))
      (is (= "master only takes (fx …) forms — got :reverb" (:message r)))
      (is (= [] @calls)))))

(deftest master-form-empty
  (testing "E4: (master) is allowed"
    (is (= {:result nil} (lisp/eval-string "(master)" (master-env (atom [])))))))

;;; ── slider (Phase WS3) ────────────────────────────────────────────────

(defn- slider-envw [warns]
  (assoc (make-test-env) "slider" (b-slider/make-slider-fn #(swap! warns conj %))))

(defn- R [s env] (:result (lisp/eval-string s env)))

(def ^:private arity-msg
  "slider expects 3 or 4 arguments: (slider value min max) or (slider value min max :log) — got ")

(deftest slider-evaluates-to-value
  (let [env (make-test-env)]
    (testing "E1"
      (is (= 0.7 (R "(slider 0.7 0 1)" env))))
    (testing "E6"
      (is (= 800 (R "(slider 800 20 20000)" env)))
      (is (= 800 (R "(slider 800 20 20000 :lin)" env)))
      (is (= 800 (R "(slider 800 20 20000 :log)" env))))
    (testing "E7"
      (is (= 0.25 (R "(slider 1/4 0 1)" env))))
    (testing "E8"
      (is (= 0.5 (R "(do (def v 0.5) (slider v 0 1))" env))))))

(deftest slider-clamps-with-warning
  (testing "E2"
    (let [warns (atom [])]
      (is (= 1 (R "(slider 2 0 1)" (slider-envw warns))))
      (is (= [{:message "slider value 2 is outside [0, 1] — clamped to 1" :from 8 :to 9}]
             @warns))))
  (testing "E3"
    (let [warns (atom [])]
      (is (= 0 (R "(slider -0.5 0 1)" (slider-envw warns))))
      (is (= ["slider value -0.5 is outside [0, 1] — clamped to 0"] (mapv :message @warns)))))
  (testing "E4: no hook, no throw"
    (is (= 1 (R "(slider 2 0 1)" (make-test-env)))))
  (testing "E5: bounds are inside"
    (let [warns (atom [])]
      (is (= 0 (R "(slider 0 0 1)" (slider-envw warns))))
      (is (= 1 (R "(slider 1 0 1)" (slider-envw warns))))
      (is (= [] @warns)))))

(deftest slider-errors
  (let [env (make-test-env)
        err (fn [s] (lisp/eval-string s env))]
    (testing "E9: arity"
      (let [r (err "(slider 0.7 0)")]
        (is (lisp/eval-error? r))
        (is (= (str arity-msg 2) (:message r)))
        (is (= {:from 1 :to 7} (:source r))))
      (is (= (str arity-msg 0) (:message (err "(slider)"))))
      (is (= (str arity-msg 5) (:message (err "(slider 1 0 1 :log 2)")))))
    (testing "E10"
      (let [r (err "(slider :a 0 1)")]
        (is (= "slider value must be a number — got :a" (:message r)))
        (is (= {:from 8 :to 10} (:source r)))))
    (testing "E11"
      (let [r (err "(slider 0.5 \"0\" 1)")]
        (is (= "slider min must be a number — got \"0\"" (:message r)))
        (is (= {:from 12 :to 15} (:source r)))))
    (testing "E12"
      (is (= "slider max must be a number — got a pattern"
             (:message (err "(slider 0.5 0 (seq 1 2))")))))
    (testing "E13"
      (let [r (err "(slider 0.5 1 0)")]
        (is (= "slider min must be less than max — got min 1, max 0" (:message r)))
        (is (= {:from 1 :to 7} (:source r))))
      (is (= "slider min must be less than max — got min 1, max 1"
             (:message (err "(slider 0.5 1 1)")))))
    (testing "E14"
      (let [r (err "(slider 0.5 0 1 :exp)")]
        (is (= "slider scale must be :log or :lin — got :exp" (:message r)))
        (is (= {:from 16 :to 20} (:source r)))))
    (testing "E15"
      (let [r (err "(slider 0.5 0 1 :log)")]
        (is (= "slider :log needs min > 0 — got min 0" (:message r)))
        (is (= {:from 16 :to 20} (:source r)))))))

(deftest slider-in-amp-equals-literal
  (testing "E16"
    (let [env (make-test-env)
          a   (core/query (R "(amp (slider 0.7 0 1) (seq :c4 :e4))" env) one-cycle)
          b   (core/query (R "(amp 0.7 (seq :c4 :e4))" env) one-cycle)]
      (is (= 2 (count a)))
      ;; :source differs by construction (the tokens sit at other offsets)
      (is (= (map #(dissoc % :source) a) (map #(dissoc % :source) b)))
      (is (every? #(= 0.7 (:amp (:value %))) a)))))

;;; ── Phase QA1: threading, arity, recur, reader errors ───────────────

(defn- qa1-eval
  "Evaluate code in a fresh env → {:result v} or {:error msg :source {:from :to}}."
  [code]
  (let [r (lisp/eval-string code (make-test-env))]
    (if (lisp/eval-error? r)
      {:error (:message r) :source (:source r)}
      r)))

(defn- per-cycle-count [pat]
  (count (core/query-onsets pat one-cycle)))

(deftest qa1-threading-rewrite
  (testing "keyword steps"
    (is (= 1 (leval/unwrap (:result (qa1-eval "(-> {:a 1} :a)"))))))
  (testing "-> puts the value first, ->> last"
    (is (= -1 (leval/unwrap (:result (qa1-eval "(-> 1 (- 2))")))))
    (is (= 1 (leval/unwrap (:result (qa1-eval "(->> 1 (- 2))"))))))
  (testing "macros expand inside a thread"
    (is (= 2 (per-cycle-count
              (:result (qa1-eval "(defmacro twice [p] `(fast 2 ~p)) (->> (seq :bd) (twice))"))))))
  (testing "an error in a step underlines that step's head"
    ;;                      0123456789012345678
    (let [r (qa1-eval "(->> (seq 1) (fast :x))")]
      (is (= "Expected a number, got :x" (:error r)))
      (is (= {:from 14 :to 18} (:source r)))))
  (testing "a thread needs an argument"
    (is (= "->> needs at least one argument" (:error (qa1-eval "(->>)"))))
    (is (= "-> needs at least one argument" (:error (qa1-eval "(->)"))))))

(deftest qa1-closure-arity
  (is (= "f expects 1 argument, got 0" (:error (qa1-eval "(def x 5) (defn f [x] x) (f)"))))
  (is (= "f expects 2 arguments, got 3" (:error (qa1-eval "(defn f [a b] a) (f 1 2 3)"))))
  (is (= "fn expects 1 argument, got 2" (:error (qa1-eval "((fn [a] a) 1 2)"))))
  (is (= "f expects at least 1 argument, got 0" (:error (qa1-eval "(defn f [a & r] a) (f)"))))
  (is (= [2 3] (map leval/unwrap (:result (qa1-eval "((fn [a & r] r) 1 2 3)")))))
  (is (nil? (:result (qa1-eval "((fn [a & r] r) 1)"))))
  (is (= "m expects 1 argument, got 2" (:error (qa1-eval "(defmacro m [p] p) (m 1 2)")))))

(deftest qa1-recur-outside-loop
  (let [r (qa1-eval "(recur 1)")]
    (is (= "recur outside loop" (:error r)))
    (is (= {:from 0 :to 9} (:source r))))
  (testing "a fn body inside loop is not a recur target"
    (is (= "recur outside loop" (:error (qa1-eval "(loop [i 0] ((fn [] (recur 1))))")))))
  (testing "loop/recur still works"
    (is (= 3 (leval/unwrap (:result (qa1-eval "(loop [i 0] (if (< i 3) (recur (+ i 1)) i))")))))))

(deftest qa1-not-a-function-text
  (is (= "\"a\" is not a function" (:error (qa1-eval "(\"a\" 1)")))))

(deftest qa1-map-filter-eager
  (testing "errors inside map/filter surface at the call"
    (is (some? (:error (qa1-eval "(map (fn [v] (nope v)) [1 2])"))))
    (is (some? (:error (qa1-eval "(filter (fn [v] (nope v)) [1 2])"))))))

(deftest qa1-reader-errors
  (is (= {:error "Invalid rational 1/0 — the denominator is 0" :source {:from 0 :to 3}}
         (qa1-eval "1/0")))
  (is (= {:error "Invalid number 1.2.3" :source {:from 0 :to 5}} (qa1-eval "1.2.3")))
  (is (= {:error "Unterminated string — missing closing \"" :source {:from 0 :to 1}}
         (qa1-eval "\"abc\\"))))

(deftest qa1-theory-at-eval
  (is (= "scale: unknown scale :majr — did you mean :major?"
         (:error (qa1-eval "(scale :majr :c4 (seq 0))"))))
  (is (= "chord: unknown chord :majr — did you mean :major?"
         (:error (qa1-eval "(chord :majr :c4)"))))
  (is (= "scale: unknown root :zz — expected a note like :c4, :eb3 or :fs"
         (:error (qa1-eval "(scale :major :zz (seq 0))"))))
  (is (= "scale: the interval vector is empty" (:error (qa1-eval "(scale [] :c4 (seq 0))")))))

(deftest qa1-limits-at-eval
  (is (= "run: n = 1025 exceeds the limit of 1024" (:error (qa1-eval "(run 1025)"))))
  (is (= "apply-n: n = 65 exceeds the limit of 64" (:error (qa1-eval "(apply-n 65 rev (seq 1 2))"))))
  (is (= "echo: times = 100 exceeds the limit of 64" (:error (qa1-eval "(echo 100 1/8 0.5 (seq :bd))"))))
  (is (= "! count = 100000000 exceeds the limit of 1024 in mini-notation at position 2"
         (:error (qa1-eval "(~ \"bd!100000000\")"))))
  (let [r (qa1-eval "(~ \"bd ] sd\")")]
    (is (= "Unexpected \"]\" in mini-notation at position 3" (:error r)))
    ;; only the ] is underlined: (~ " is 4 chars, so position 3 → 7
    (is (= {:from 7 :to 8} (:source r))))
  (testing "a mini-notation error in a patterned argument"
    ;;        0123456789012
    (let [r (qa1-eval "(fast \"<1 2\" (seq :bd))")]
      (is (= "Expected > in mini-notation at position 4" (:error r)))
      (is (= {:from 10 :to 11} (:source r))))))

(deftest qa1-arrange-and-every-at-eval
  (is (= "arrange: duration must be positive, got 0"
         (:error (qa1-eval "(arrange [[(seq :a) 0]])"))))
  (is (= "every: n must be at least 1, got 0" (:error (qa1-eval "(every 0 rev (seq 1 2))"))))
  (is (= "every: n must be at least 1, got 1/2" (:error (qa1-eval "(every 1/2 rev (seq 1 2))")))))

;;; ── Regressions from the December 2026 review ───────────────────────

(defn- param-vals
  "Values of event key k over cycle 0 of the pattern code evaluates to."
  [code k]
  (let [r (qa1-eval code)]
    (if (:error r)
      r
      (mapv #(get (:value %) k) (core/query (:result r) one-cycle)))))

(deftest basic-params-take-mini-notation
  ;; amp, attack, decay, release, pan, rate, begin, end and loop-sample rejected
  ;; a mini-notation string, unlike every other parameter.
  (is (= [0.8 0.4] (param-vals "(amp \"0.8 0.4\" (seq :a :b))" :amp)))
  (is (= [0.01 0.2] (param-vals "(attack \"0.01 0.2\" (seq :a :b))" :attack)))
  (is (= [0.1 0.5] (param-vals "(decay \"0.1 0.5\" (seq :a :b))" :decay)))
  (is (= [0.3 1] (param-vals "(release \"0.3 1\" (seq :a :b))" :release)))
  (is (= [-1 1] (param-vals "(pan \"-1 1\" (seq :a :b))" :pan)))
  (is (= [1 2] (param-vals "(rate \"1 2\" (seq :a :b))" :rate)))
  (is (= [0 0.5] (param-vals "(begin \"0 0.5\" (seq :a :b))" :begin)))
  (is (= [0.5 1] (param-vals "(end \"0.5 1\" (seq :a :b))" :end)))
  (testing "alternation, and the curried form in a ->> chain"
    (is (= [0.2 0.2] (param-vals "(amp \"<0.2 0.9>\" (seq :a :b))" :amp)))
    (is (= [-1 1] (param-vals "(->> (seq :a :b) (pan \"-1 1\"))" :pan))))
  (testing "numbers and patterns still work"
    (is (= [0.7 0.7] (param-vals "(amp 0.7 (seq :a :b))" :amp)))
    (is (= [0.9 0.5] (param-vals "(amp (seq 0.9 0.5) (seq :a :b))" :amp)))
    (is (= [true true] (param-vals "(loop-sample true (seq :a :b))" :loop))))
  (testing "a mini-notation error points into the string"
    (is (= "Expected > in mini-notation at position 4"
           (:error (qa1-eval "(amp \"<1 2\" (seq :bd))"))))))

(deftest def-shadows-a-builtin
  ;; (def gain 0.8) was silently ignored: the built-in won the lookup.
  (is (= 0.8 (leval/unwrap (:result (qa1-eval "(def gain 0.8) gain")))))
  (is (= 3 (leval/unwrap (:result (qa1-eval "(defn fast [x] x) (fast 3)")))))
  (testing "the manual's example: a def named like a built-in voice"
    (is (= [0.8 0.8]
           (param-vals "(def pluck (comp (amp 0.8) (decay 0.15))) (pluck (seq :c4 :e4))" :amp))))
  (testing "other built-ins are untouched, and can use the def"
    (is (= [0.8 0.8] (param-vals "(def gain 0.8) (amp gain (seq :a :b))" :amp))))
  (testing "a later def of the same name wins"
    (is (= 2 (leval/unwrap (:result (qa1-eval "(def gain 1) (def gain 2) gain"))))))
  (testing "locals still shadow session defs and built-ins"
    (is (= 2 (leval/unwrap (:result (qa1-eval "(def x 1) (let [x 2] x)")))))
    (is (= 5 (leval/unwrap (:result (qa1-eval "(def gain 1) ((fn [gain] gain) 5)")))))
    (is (= 7 (leval/unwrap (:result (qa1-eval "(let [gain 7] gain)"))))))
  (testing "an override in a derived env (a preview stub) is not shadowed"
    (let [env (assoc (make-test-env) "stop" (fn [] :stub))
          r   (lisp/eval-string "(def stop 1) (stop)" env)]
      (is (= :stub (leval/unwrap (:result r))))))
  (testing "calling a def that replaced a built-in function explains itself"
    (is (= (str "gain is not a function: (def gain …) replaced the built-in gain in this"
                " session. Use another name for your value; reload to get the built-in back")
           (:error (qa1-eval "(def gain 0.8) (gain 0.5 (seq :a))"))))
    (is (= (str "fast is a pattern, not a function: (def fast …) replaced the built-in fast"
                " in this session. Use another name for your pattern; reload to get the"
                " built-in back")
           (:error (qa1-eval "(def fast (seq :a :b)) (fast 2 (seq :a))"))))))
