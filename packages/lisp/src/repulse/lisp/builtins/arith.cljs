(ns repulse.lisp.builtins.arith
  "Pattern arithmetic (Phase TL1): add, sub, mul, div, set.

   Every operator takes an optional leading mode keyword that chooses where
   the rhythm (event structure) comes from — the Tidal/Strudel operator family:

     :in      structure from the pattern (last argument)   Tidal |+   (default)
     :out     structure from the amount                     Tidal +|
     :mix     structure from both (wholes intersect)        Tidal |+|
     :squeeze each cycle of the amount squeezed into every event of the pattern
     :reset   the pattern restarts (current cycle) on every event of the amount
     :restart the pattern restarts from cycle 0 on every event of the amount

   (add 7 pat) · (add \"<0 2 4>\" pat) · (add :out (seq 10 20) pat) · (add 12)"
  (:require [repulse.core :as core]
            [repulse.theory :as theory]
            [repulse.lisp.util :as u]))

(def ^:private modes #{:in :out :mix :squeeze :reset :restart})

(defn- numeric-op
  "Lift a binary number fn to event values. Note keywords go through MIDI note
   numbers and back (:c3 + 12 → :c4); maps apply the op to :note; anything
   non-numeric (rests, drum names) passes through unchanged."
  [f]
  (fn [v amt]
    (if-let [a (core/as-number amt)]
      (let [app (fn [x]
                  (cond
                    (number? x)               (f x a)
                    (theory/note-keyword? x)  (theory/midi->note (f (theory/note->midi x) a))
                    :else                     x))]
        (if (map? v)
          (if (contains? v :note) (update v :note app) v)
          (app v)))
      v)))

(defn- set-op
  "Tidal `#`: control values win. Maps merge into the event value (a bare
   value becomes {:note v}); a non-map control replaces the value. Rests stay rests."
  [v ctrl]
  (cond
    (= v :_)     v
    (map? ctrl)  (merge (if (map? v) v {:note v}) ctrl)
    :else        ctrl))

(defn apply-op
  "Combine pat with amt (scalar or pattern) using (op value amount),
   taking structure according to mode."
  [mode op amt pat]
  (let [pat (if (core/pattern? pat) pat (core/pure pat))]
    (if (and (= mode :in) (not (core/pattern? amt)))
      ;; Fast path: a scalar amount adds no structure of its own.
      (core/fmap #(op % amt) pat)
      (let [amt-pat (if (core/pattern? amt) amt (core/pure amt))]
        (case mode
          :in      (core/app-left  op pat amt-pat)
          :out     (core/app-right op pat amt-pat)
          :mix     (core/app-both  op pat amt-pat)
          :squeeze (core/squeeze-join
                    (core/fmap (fn [v] (core/fmap #(op v %) amt-pat)) pat))
          ;; Strudel .reset / .restart: each amount event starts pat afresh.
          :reset   (core/reset-join
                    (core/fmap (fn [a] (core/fmap #(op % a) pat)) amt-pat))
          :restart (core/restart-join
                    (core/fmap (fn [a] (core/fmap #(op % a) pat)) amt-pat)))))))

(defn- make-op
  "Build the variadic builtin: ([mode] amt) → transformer, ([mode] amt pat) → pattern."
  [name op]
  (fn [& args]
    (let [m              (u/unwrap (first args))
          [mode args']   (if (contains? modes m) [m (rest args)] [:in args])]
      (case (count args')
        1 (let [amt (u/pat-arg (first args'))]
            (fn [p] (apply-op mode op amt (u/unwrap p))))
        2 (apply-op mode op (u/pat-arg (first args')) (u/unwrap (second args')))
        (throw (ex-info (str name " expects ([mode] amount pattern), got "
                             (count args) " argument(s)")
                        {:type :eval-error}))))))

(defn- cmp-num
  "Number behind a comparison operand: numbers, rationals, note keywords (MIDI)
   and {:note …} maps; nil for anything else."
  [x]
  (cond
    (map? x)                  (cmp-num (:note x))
    (theory/note-keyword? x)  (theory/note->midi x)
    :else                     (core/as-number x)))

(defn- cmp-op
  "Comparison (cmp value amount) → true/false. Rests stay rests; operands that
   are not numeric compare false."
  [cmp]
  (fn [v amt]
    (let [a (cmp-num v) b (cmp-num amt)]
      (cond
        (= v :_)          v
        (and a b)         (cmp a b)
        :else             false))))

(defn- eq-op
  "eq / ne: numeric when both sides are numbers or notes, plain equality otherwise."
  [negate?]
  (fn [v amt]
    (let [a (cmp-num v) b (cmp-num amt)
          same (if (and a b) (== a b) (= v amt))]
      (if (= v :_) v (if negate? (not same) (boolean same))))))

(defn- bool-op [f]
  (fn [v amt] (if (= v :_) v (boolean (f (core/step-true? v) (core/step-true? amt))))))

(defn make-builtins []
  {"lt"  (make-op "lt"  (cmp-op <))
   "gt"  (make-op "gt"  (cmp-op >))
   "lte" (make-op "lte" (cmp-op <=))
   "gte" (make-op "gte" (cmp-op >=))
   "eq"  (make-op "eq"  (eq-op false))
   "ne"  (make-op "ne"  (eq-op true))
   "keep"    (make-op "keep" (fn [v _] v))
   "and-pat" (make-op "and-pat" (bool-op #(and %1 %2)))
   "or-pat"  (make-op "or-pat"  (bool-op #(or %1 %2)))
   "add" (make-op "add" (numeric-op +))
   "sub" (make-op "sub" (numeric-op -))
   "mul" (make-op "mul" (numeric-op *))
   "div" (make-op "div" (numeric-op (fn [x a] (if (zero? a) x (/ x a)))))
   "set" (make-op "set" set-op)})
