(ns repulse.core.signals
  "Phase I combinators, deterministic RNG (Tidal timeToRand), continuous signals and shaping (TL2). Part of repulse.core (QA7 split)."
  (:refer-clojure :exclude [rand time chunk iter shuffle mask])
  (:require [repulse.core.base :refer [->int ->pat ->rat app-both app-left as-number check-count! event fast* fmap inner-join map-spans max-steps pattern pattern? patternify per-cycle pure query rat+ rat- rat->float rat-neg rat< seq* silence span stack*]]))

;;; ── Phase I: Pattern Combinators ───────────────────────────────────

(defn cat*
  "Concatenate patterns: each plays for one full cycle, then the whole sequence loops.
   Unlike seq* (which subdivides one cycle), cat* gives each pattern its own cycle.
   (cat* [p1 p2 p3]) — 3-cycle loop: p1 for cycle 0, p2 for cycle 1, p3 for cycle 2.
   As in Tidal's cat, a pattern advances by one of its own cycles per turn: on its
   k-th turn it plays its cycle k, not the absolute cycle. So a child that changes
   from cycle to cycle plays all of its material:
   (cat* [a (cat* [b c])]) — a b a c."
  [pats]
  (let [n (count pats)]
    (if (zero? n)
      (pattern (fn [_] []))
      (pattern
       (per-cycle
        (fn [{:keys [start end]}]
          (let [cycle  (int (Math/floor (rat->float start)))
                idx    (mod cycle n)
                pat    (nth pats idx)
                ;; whole cycles to shift by: cycle − (the child's own cycle)
                off    (->rat (- cycle (/ (- cycle idx) n)))]
            (map (fn [e]
                   (map-spans #(span (rat+ (:start %) off) (rat+ (:end %) off)) e))
                 (query pat (span (rat- start off) (rat- end off)))))))))))

(defn late* [amount pat]
  (let [off (->rat amount)]
    (pattern
     (fn [{:keys [start end]}]
       (let [q-start (rat- start off)
             q-end   (rat- end off)
             evs     (query pat (span q-start q-end))]
         (map (fn [e]
                (map-spans #(span (rat+ (:start %) off)
                                  (rat+ (:end %) off))
                           e))
              evs))))))

(defn late
  "Shift all events forward in time by amount (fraction of a cycle).
   amount may be a number, a rational [n d] or a pattern of numbers.
   Preserves :source for editor highlighting.
   (late 1/4 pat) — delay by 1/4 cycle"
  [amount pat]
  ((patternify late*) amount pat))

(defn early
  "Shift all events backward in time by amount (fraction of a cycle).
   Equivalent to (late (- amount) pat); amount may be a pattern.
   (early 1/4 pat) — advance by 1/4 cycle"
  [amount pat]
  ((patternify (fn [a p] (late* (rat-neg (->rat a)) p))) amount pat))

(defn off
  "Layer the original pattern with a time-shifted, transformed copy.
   amount may be a number, a rational or a pattern of numbers.
   (off 1/8 (fast 2) pat) — original + 1/8-cycle-shifted double-speed copy"
  [amount f pat]
  (stack* [pat (late amount (f pat))]))

;;; ── Phase TL2: Deterministic RNG (Tidal timeToRand) ─────────────────

(def ^:private two-29 536870912)

(defn- i64 [x] (js/BigInt.asIntN 64 x))

(defn xorwise
  "Tidal's xorshift step on a 64-bit signed integer (BigInt in, BigInt out).
   Public: TL4's random combinators reuse it."
  [x]
  (let [a (i64 (js* "((~{} << 13n) ^ ~{})" x x))
        b (i64 (js* "((~{} >> 17n) ^ ~{})" a a))]
    (i64 (js* "((~{} << 5n) ^ ~{})" b b))))

(defn time->int-seed
  "Tidal timeToIntSeed' (before xorwise): truncate(frac(t / 300) * 2^29) for an
   exact rational time [n d] → BigInt, in (-2^29, 2^29)."
  [[n d]]
  (let [n   (js/BigInt n)
        den (js* "(~{} * 300n)" (js/BigInt d))
        r   (js* "(~{} % ~{})" n den)]               ; truncating remainder = properFraction
    (js* "((~{} * 536870912n) / ~{})" r den)))       ; BigInt division truncates toward zero

(defn- seed->rand [s]
  (let [m (js* "(((~{} % 536870912n) + 536870912n) % 536870912n)" s)] ; floored mod
    (/ (js/Number m) two-29)))

(defn time->rand
  "Tidal timeToRand: deterministic float in [0, 1) for rational time t."
  [t]
  (seed->rand (xorwise (time->int-seed (->rat t)))))

(def ^:dynamic *rand-seed*
  "Time offset added to every random read; bound by with-seed (TL4)."
  [0 1])

(defn time->rands
  "Tidal timeToRands: n floats in [0,1) for rational t. (first (time->rands t n)) = (time->rand t)."
  [t n]
  (loop [s (xorwise (time->int-seed (->rat t))) k n out []]
    (if (<= k 0) out (recur (xorwise s) (dec k) (conj out (seed->rand s))))))

(defn rand-at  [t]   (time->rand  (rat+ (->rat t) *rand-seed*)))
(defn rands-at [t n] (time->rands (rat+ (->rat t) *rand-seed*) n))

;;; ── Phase TL2: Continuous signals ───────────────────────────────────

(defn signal
  "Continuous pattern from f : rational time → value. A query returns one analog
   event (whole nil) covering the query span, sampled at the span's start."
  [f]
  (pattern
   (fn [{:keys [start end] :as sp}]
     (if (rat< start end)
       [(event (f start) nil sp)]
       []))))

(defn steady [v] (signal (constantly v)))

(defn- cycle-pos
  "Exact position within the cycle, as a float in [0, 1): (n mod d) / d."
  [[n d]]
  (/ (mod n d) d))

(defn- sine-at [x] (/ (+ (Math/sin (* 2 Math/PI x)) 1) 2))

(def time (signal rat->float))
(def saw (signal cycle-pos))
(def isaw (signal #(- 1 (cycle-pos %))))
(def sine (signal #(sine-at (cycle-pos %))))
(def cosine (signal #(sine-at (cycle-pos (rat- % [1 4])))))
(defn- tri-at [x] (if (< x 0.5) (* 2 x) (- 2 (* 2 x))))
(def tri (signal #(tri-at (cycle-pos %))))
(def itri (signal #(- 1 (tri-at (cycle-pos %)))))
(def square (signal #(if (< (cycle-pos %) 0.5) 0 1)))
(def isquare (signal #(if (< (cycle-pos %) 0.5) 1 0)))
(def rand (signal rand-at))

(def perlin
  (signal
   (fn [[n d :as t]]
     (let [fl (Math/floor (/ n d))
           x  (- (rat->float t) fl)
           a  (rand-at [fl 1])
           b  (rand-at [(inc fl) 1])
           sm (+ (* 6 (Math/pow x 5)) (* -15 (Math/pow x 4)) (* 10 (Math/pow x 3)))]
       (+ a (* sm (- b a)))))))

(defn to-bipolar   [pat] (fmap #(if (number? %) (- (* 2 %) 1) %) pat))
(defn from-bipolar [pat] (fmap #(if (number? %) (/ (+ % 1) 2) %) pat))

(def sine2 (to-bipolar sine))
(def cosine2 (to-bipolar cosine))
(def saw2 (to-bipolar saw))
(def isaw2 (to-bipolar isaw))
(def tri2 (to-bipolar tri))
(def itri2 (to-bipolar itri))
(def square2 (to-bipolar square))
(def isquare2 (to-bipolar isquare))
(def rand2 (to-bipolar rand))

(defn irand* [n]
  (fmap #(Math/floor (* % (rat->float (->rat n)))) rand))

(defn irand
  "Random integers 0 … n-1 as a continuous pattern. n may be a pattern."
  [n]
  (if (pattern? n) (inner-join (fmap irand* n)) (irand* n)))

(defn- run* [n]
  (let [k (check-count! "run" "n" (->int n) max-steps)]
    (if (pos? k) (seq* (vec (range k))) silence)))

(defn run
  "Discrete pattern 0 … n-1 in one cycle. n may be a pattern."
  [n]
  (if (pattern? n) (inner-join (fmap run* n)) (run* n)))

;;; ── Phase TL2: Shaping ──────────────────────────────────────────────

(defn ceil-count
  "Rounded-up step count of n (ply, segment), checked against max-steps."
  [fname n]
  (check-count! fname "n" (Math/ceil (rat->float (->rat n))) max-steps))

(defn segment* [n pat]
  ;; Tidal: _segment n p = _fast n (pure id) <* p
  (ceil-count "segment" n)
  (app-left (fn [_ v] v) (fast* n (pure true)) pat))

(defn segment
  "Sample pat n times per cycle: n discrete events with values taken from pat at
   each onset. n may be a number, rational or pattern."
  [n pat]
  ((patternify segment*) n pat))

(defn- scale-val [v lo hi]
  (if (number? v)
    (let [lo (or (as-number lo) lo) hi (or (as-number hi) hi)]
      (+ lo (* (- hi lo) v)))
    v))

(defn range-pat
  "Tidal range: scale numeric values v in [0,1] to lo + (hi - lo)·v.
   lo/hi: numbers (fast path, fmap) or patterns (app-left, structure from pat).
   Non-numeric values pass through unchanged."
  [lo hi pat]
  (if (or (pattern? lo) (pattern? hi))
    (app-left (fn [v [l h]] (scale-val v l h))
              pat
              (app-both vector (->pat lo) (->pat hi)))
    (fmap #(scale-val % lo hi) pat)))

(defn rangex-pat
  "Exponential range: exp(range(log lo, log hi, v)). lo and hi must be > 0,
   otherwise throw ex-info {:type :eval-error} \"rangex needs positive bounds\"."
  [lo hi pat]
  (let [check (fn [x] (when (and (number? (or (as-number x) x)) (not (pos? (or (as-number x) x))))
                        (throw (ex-info "rangex needs positive bounds"
                                        {:type :eval-error}))))]
    (when-not (pattern? lo) (check lo))
    (when-not (pattern? hi) (check hi))
    (let [lg (fn [x] (if (pattern? x) (fmap #(do (check %) (Math/log (or (as-number %) %))) x)
                         (Math/log (or (as-number x) x))))]
      (fmap #(if (number? %) (Math/exp %) %)
            (range-pat (lg lo) (lg hi) pat)))))

(defn range2-pat
  "Strudel range2: range over a bipolar input = (range-pat lo hi (from-bipolar pat))."
  [lo hi pat]
  (range-pat lo hi (from-bipolar pat)))
