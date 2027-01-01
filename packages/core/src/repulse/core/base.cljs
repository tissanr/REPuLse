(ns repulse.core.base
  "Pattern engine base: rational time, count limits, spans, events, the pattern type, core combinators, onsets, structure-aware application, joins, patterned arguments and speed. Part of repulse.core (QA7 split)."
  (:refer-clojure :exclude [rand time chunk iter shuffle mask]))

;;; Rational arithmetic — rationals as [numerator denominator]

(defn gcd [a b]
  (loop [a (Math/abs a) b (Math/abs b)]
    (if (zero? b) a (recur b (mod a b)))))

(def ^:private max-safe-int 9007199254740991)

(defn rat
  ([n] [n 1])
  ([n d]
   ;; Dev-only overflow guard: once |n| or |d| leaves the safe-integer range,
   ;; JS numbers silently lose precision and timing drifts. Release builds
   ;; (goog.DEBUG = false) compile this check away.
   (when ^boolean goog/DEBUG
     (when (or (> (Math/abs n) max-safe-int) (> (Math/abs d) max-safe-int))
       (throw (ex-info (str "Rational overflow: " n "/" d)
                       {:type :rational-overflow :n n :d d}))))
   (let [g (gcd (Math/abs n) (Math/abs d))
         sign (if (neg? d) -1 1)]
     [(* sign (/ n g)) (* sign (/ d g))])))

(defn rat+ [[n1 d1] [n2 d2]] (rat (+ (* n1 d2) (* n2 d1)) (* d1 d2)))
(defn rat- [[n1 d1] [n2 d2]] (rat (- (* n1 d2) (* n2 d1)) (* d1 d2)))
(defn rat* [[n1 d1] [n2 d2]] (rat (* n1 n2) (* d1 d2)))
(defn rat-div [[n1 d1] [n2 d2]] (rat (* n1 d2) (* d1 n2)))
(defn rat< [[n1 d1] [n2 d2]] (< (* n1 d2) (* n2 d1)))
(defn rat<= [a b] (or (= a b) (rat< a b)))
(defn rat> [a b] (rat< b a))
(defn rat>= [a b] (rat<= b a))
(defn rat-min [a b] (if (rat< a b) a b))
(defn rat-max [a b] (if (rat> a b) a b))
(defn rat->float [[n d]] (/ n d))

(defn as-number
  "The numeric value of x: a number as-is, a rational pair [n d] with numeric n,
   d and d ≠ 0 → (/ n d); otherwise nil. Lenient callers use (or (as-number x) x)."
  [x]
  (cond
    (number? x) x
    (and (vector? x) (= 2 (count x)) (number? (first x)) (number? (second x))
         (not (zero? (second x))))
    (/ (first x) (second x))
    :else nil))
(defn int->rat [n] [n 1])
(defn rat-neg [[n d]] [(- n) d])

(def ^:private max-denominator 1000000)

(defn- float->rat
  "Best rational approximation of float x with denominator ≤ 1 000 000,
   via the continued-fraction convergents of x."
  [x]
  (when-not (js/isFinite x)
    (throw (ex-info (str "Expected a finite number, got " x) {:type :not-a-number})))
  (if (== x (Math/floor x))
    [x 1]
    (let [sign (if (neg? x) -1 1)
          ax   (Math/abs x)]
      ;; h/k are successive convergents; start from h₋₂/k₋₂ = 0/1, h₋₁/k₋₁ = 1/0.
      (loop [h0 0 h1 1 k0 1 k1 0 y ax i 0]
        (let [a  (Math/floor y)
              h2 (+ (* a h1) h0)
              k2 (+ (* a k1) k0)]
          (if (> k2 max-denominator)
            (rat (* sign h1) k1)
            (let [frac (- y a)]
              (if (or (zero? frac)
                      (< (Math/abs (- ax (/ h2 k2))) 1e-12)
                      (> i 64))
                (rat (* sign h2) k2)
                (recur h1 h2 k1 k2 (/ 1 frac) (inc i))))))))))

(defn ->rat
  "Coerce user input to a normalised rational [n d].
   Integers → [n 1]; [n d] vectors are reduced; floats become the best
   rational approximation with denominator ≤ 1 000 000
   (0.25 → [1 4], 1.5 → [3 2], 0.3333333 → [1 3])."
  [x]
  (cond
    (vector? x)
    (let [[n d] x]
      (when (or (not (number? n)) (not (number? d)) (zero? d))
        (throw (ex-info (str "Not a rational: " (pr-str x)) {:type :not-a-number})))
      (if (and (integer? n) (integer? d))
        (rat n d)
        (rat-div (->rat n) (->rat d))))

    (integer? x) [x 1]
    (number? x)  (float->rat x)
    :else
    (throw (ex-info (str "Expected a number, got " (pr-str x)) {:type :not-a-number}))))

;;; Count limits (QA1)

(defn ->int
  "Truncate a number or rational to an integer."
  [x] (int (rat->float (->rat x))))

(def max-steps
  "Limit for steps and repeats per cycle (run, euclidean, ply, segment, chunk …)."
  1024)

(def max-layers
  "Limit for stacked layers and iterations (apply-n, echo, echo-with …)."
  64)

(defn check-count!
  "Throw an :eval-error when n exceeds limit, e.g.
   \"run: n = 1025 exceeds the limit of 1024\". Returns n."
  [fname arg n limit]
  (when (> n limit)
    (throw (ex-info (str fname ": " arg " = " n " exceeds the limit of " limit)
                    {:type :eval-error})))
  n)

(defn- rat-str
  "Print a number or rational for a message: 3, 1/2, 0.5."
  [x]
  (if (vector? x)
    (let [[n d] (->rat x)] (if (= d 1) (str n) (str n "/" d)))
    (str x)))

;;; Time spans

(defn span [start end] {:start start :end end})

(defn span-intersect [{s1 :start e1 :end} {s2 :start e2 :end}]
  (let [s (rat-max s1 s2)
        e (rat-min e1 e2)]
    (when (rat< s e)
      (span s e))))

(defn cycle-span [n]
  (span (int->rat n) (int->rat (inc n))))

;;; Events

(defn event [value whole part]
  {:value value :whole whole :part part})

;;; Pattern — a map wrapping a query function

(defn pattern [query-fn]
  ;; ::pat true is a reliable type tag so plain event-value maps (which also
  ;; happen to be Clojure maps) are never mistaken for patterns.
  {:query query-fn, ::pat true})

(defn pattern?
  "True if x is a REPuLse pattern created via (pattern ...)."
  [x]
  (true? (::pat x)))

(defn query [pat sp]
  ((:query pat) sp))

;;; Step counts (Phase TL8) — optional ":steps" metadata, a rational [n d].
;;; Only constructors (pure, silence, seq, timecat/mini sequences, gap,
;;; polymeter) set it; fast / slow / pace keep it; every other transform
;;; builds a fresh pattern map and so drops it (nil = unknown). Nothing but
;;; `pace` reads it.

(defn steps-of
  "The step count of pat as a rational [n d], or nil when unknown."
  [pat]
  (:steps pat))

(defn with-steps
  "pat carrying step count n (a rational pair); nil leaves pat unchanged."
  [pat n]
  (if n (assoc pat :steps n) pat))

(defn map-spans
  "Apply f (span → span) to the event's :part, and to its :whole when present.
   Analog events (whole = nil) keep whole = nil."
  [f ev]
  (cond-> (update ev :part f)
    (:whole ev) (update :whole f)))

(defn split-cycles
  "Split a span at cycle boundaries: [0, 5/2) → ([0,1) [1,2) [2,5/2))."
  [{:keys [start end]}]
  (let [start-c (int (Math/floor (rat->float start)))
        end-c   (int (Math/ceil  (rat->float end)))]
    (keep #(span-intersect (cycle-span %) (span start end))
          (range start-c end-c))))

(defn per-cycle
  "Lift a query fn that decides by the cycle its span starts in, so it also
   answers spans covering several cycles — as (fast 2 …) asks of its input."
  [f]
  (fn [sp] (mapcat f (split-cycles sp))))

;;; Core combinators

(defn pure
  "A pattern with one event per cycle carrying value. Without an explicit
   source, a {:from :to} :source in value's metadata is used, so a value map
   returned by a call such as (sound :bd 0) still highlights in the editor."
  ([value] (pure value (:source (meta value))))
  ([value source]
   (with-steps
     (pattern
      (fn [{:keys [start end]}]
        (let [start-c (int (Math/floor (rat->float start)))
              end-c   (int (Math/ceil  (rat->float end)))]
          (for [c (range start-c end-c)
                :let [whole (cycle-span c)
                      part  (span-intersect whole (span start end))]
                :when part]
            (let [base (event value whole part)]
              (if source (assoc base :source source) base))))))
     [1 1])))

(defn seq*
  ([values] (seq* values nil))
  ([values sources]
   (let [n (count values)]
     (if (zero? n)
       (pattern (fn [_] []))
       (with-steps
         (pattern
          (fn [{:keys [start end] :as sp}]
            (let [start-c (int (Math/floor (rat->float start)))
                  end-c   (int (Math/ceil  (rat->float end)))]
              (for [c (range start-c end-c)
                    i (range n)
                    :let [s (rat (+ (* c n) i) n)
                          e (rat (+ (* c n) (inc i)) n)
                          whole (span s e)
                          part  (span-intersect whole sp)]
                    :when part]
                (let [base (event (nth values i) whole part)
                      src  (when sources (nth sources i nil))]
                  (if src (assoc base :source src) base))))))
         [n 1])))))

(defn stack* [pats]
  (pattern
   (fn [sp]
     (mapcat #(query % sp) pats))))

(defn fmap [f pat]
  (pattern
   (fn [sp]
     (map (fn [e] (update e :value f)) (query pat sp)))))

;;; ── Onsets ─────────────────────────────────────────────────────────

(defn onset?
  "True when ev is the start of its event: it has a :whole and its :part begins
   where the whole begins. Fragments (a whole cut by a query boundary, or by a
   structure-aware combinator) are not onsets and must not trigger sound."
  [ev]
  (boolean
   (when-let [w (:whole ev)]
     (= (:start w) (:start (:part ev))))))

(defn analog?
  "True for a continuous (analog) event: it has no :whole."
  [ev]
  (nil? (:whole ev)))

(defn query-onsets
  "Like query, but returns only the onset events — those that should trigger
   a sound in sp. Used by the scheduler, offline render and MIDI export."
  [pat sp]
  (filter onset? (query pat sp)))

;;; ── Structure-aware application (Tidal appLeft / appRight / appBoth) ─

(def silence (with-steps (pattern (fn [_] [])) [1 1]))

(defn ->pat [x] (if (pattern? x) x (pure x)))

(defn whole-or-part [ev] (or (:whole ev) (:part ev)))

(defn with-source [ev src]
  (if src (assoc ev :source src) ev))

(defn app-left
  "Tidal appLeft (`|+`): structure from pat-a. For every event of pat-a,
   query pat-b over that event's whole and pair them; the result keeps
   pat-a's whole and the intersection of both parts. Value: (f va vb)."
  [f pat-a pat-b]
  (pattern
   (fn [sp]
     (for [ea (query pat-a sp)
           eb (query pat-b (whole-or-part ea))
           :let [p (span-intersect (:part ea) (:part eb))]
           :when p]
       (with-source (event (f (:value ea) (:value eb)) (:whole ea) p)
                    (:source ea))))))

(defn app-right
  "Tidal appRight (`+|`): structure from pat-b. For every event of pat-b,
   query pat-a over that event's whole and pair them; the result keeps
   pat-b's whole and the intersection of both parts. Value: (f va vb)."
  [f pat-a pat-b]
  (pattern
   (fn [sp]
     (for [eb (query pat-b sp)
           ea (query pat-a (whole-or-part eb))
           :let [p (span-intersect (:part ea) (:part eb))]
           :when p]
       (with-source (event (f (:value ea) (:value eb)) (:whole eb) p)
                    (:source eb))))))

(defn app-both
  "Tidal appBoth (`|+|`): structure from both sides. Pairs events whose wholes
   and parts intersect; whole and part are the respective intersections.
   Value: (f va vb). :source comes from pat-a, falling back to pat-b."
  [f pat-a pat-b]
  (pattern
   (fn [sp]
     (let [evs-b (query pat-b sp)]
       (for [ea (query pat-a sp)
             eb evs-b
             :let [w (if (and (:whole ea) (:whole eb))
                       (span-intersect (:whole ea) (:whole eb))
                       (or (:whole ea) (:whole eb)))
                   p (span-intersect (:part ea) (:part eb))]
             :when (and w p)]
         (with-source (event (f (:value ea) (:value eb)) w p)
                      (or (:source ea) (:source eb))))))))

;;; ── Joins ────────────────────────────────────────────────────────────

(defn inner-join
  "Flatten a pattern of patterns, taking structure from the inner patterns:
   for each outer event, the inner pattern is queried over the outer part."
  [pp]
  (pattern
   (fn [sp]
     (for [oe (query pp sp)
           ie (query (->pat (:value oe)) (:part oe))
           :let [p (span-intersect (:part ie) sp)]
           :when p]
       (assoc ie :part p)))))

(defn outer-join
  "Flatten a pattern of patterns, taking structure from the outer pattern:
   each outer event takes the value(s) the inner pattern has at the start
   of the outer event's whole."
  [pp]
  (pattern
   (fn [sp]
     (for [oe (query pp sp)
           :let [w (whole-or-part oe)
                 t (:start w)]
           ie (query (->pat (:value oe)) w)
           :when (and (rat<= (:start (:part ie)) t)
                      (rat< t (:end (:part ie))))]
       (with-source (event (:value ie) (:whole oe) (:part oe))
                    (or (:source ie) (:source oe)))))))

(defn squeeze-join
  "Flatten a pattern of patterns by squeezing one cycle of each inner pattern
   into the whole of the outer event that carries it (Tidal squeezeJoin).
   The outer event in cycle c plays cycle c of its inner pattern."
  [pp]
  (pattern
   (fn [sp]
     (mapcat
      (fn [oe]
        (let [w        (whole-or-part oe)
              ws       (:start w)
              d        (rat- (:end w) ws)
              c        (int->rat (Math/floor (rat->float ws)))
              to-inner (fn [t] (rat+ c (rat-div (rat- t ws) d)))
              to-outer (fn [t] (rat+ ws (rat* (rat- t c) d)))
              map-span (fn [f s] (span (f (:start s)) (f (:end s))))]
          (for [ie (query (->pat (:value oe)) (map-span to-inner (:part oe)))
                :let [nw (span-intersect w (map-span to-outer (whole-or-part ie)))
                      np (span-intersect (:part oe) (map-span to-outer (:part ie)))]
                :when (and nw np)]
            (assoc ie :whole nw :part np))))
      (query pp sp)))))

;;; ── Patterned arguments ──────────────────────────────────────────────

(defn patternify
  "Lift (f arg pat) so arg may be a scalar or a pattern.
   Scalars take the fast path (identical to the pre-TL1 behaviour and
   performance); a patterned arg is inner-joined (Tidal tParam)."
  [f]
  (fn [arg pat]
    (if (pattern? arg)
      (inner-join (fmap #(f % pat) arg))
      (f arg pat))))

(defn patternify2
  "Like patternify for (f a b pat): a and b may each be a scalar or a pattern.
   Patterned args are combined with app-both, then inner-joined."
  [f]
  (fn [a b pat]
    (if (or (pattern? a) (pattern? b))
      (inner-join (app-both (fn [x y] (f x y pat)) (->pat a) (->pat b)))
      (f a b pat))))

(defn patternify3
  "Like patternify for (f a b c pat)."
  [f]
  (fn [a b c pat]
    (if (or (pattern? a) (pattern? b) (pattern? c))
      (inner-join (app-both (fn [[x y] z] (f x y z pat))
                            (app-both vector (->pat a) (->pat b))
                            (->pat c)))
      (f a b c pat))))

;;; ── Speed ────────────────────────────────────────────────────────────

(defn fast* [factor pat]
  (let [fr (->rat factor)]
    (if (zero? (first fr))
      silence
      (with-steps
        (pattern
         (fn [sp]
           (let [fast-sp (span (rat* (:start sp) fr) (rat* (:end sp) fr))
                 evs     (query pat fast-sp)]
             (map (fn [e]
                    (map-spans #(span (rat-div (:start %) fr)
                                      (rat-div (:end %) fr))
                               e))
                  evs))))
        (steps-of pat)))))

(defn slow* [factor pat]
  (let [fr (->rat factor)]
    (if (zero? (first fr))
      silence
      (fast* (rat-div (int->rat 1) fr) pat))))

(defn fast
  "Speed pat up by factor. factor may be a number, a rational [n d] or a
   pattern of numbers: (fast (seq 1 2) pat)."
  [factor pat]
  ((patternify fast*) factor pat))

(defn slow
  "Slow pat down by factor. factor may be a number, a rational [n d] or a
   pattern of numbers."
  [factor pat]
  ((patternify slow*) factor pat))

(defn rev [pat]
  (pattern
   (per-cycle
    (fn [{:keys [start end]}]
      ;; Reflect time within the queried cycle c: t ↦ c + (c+1) − t.
      ;; Query the reflected span so partial spans return the right events.
      (let [c       (int (Math/floor (rat->float start)))
            axis    (int->rat (inc (* 2 c)))
            reflect (fn [t] (rat- axis t))
            mirror  (fn [{s :start e :end}] (span (reflect e) (reflect s)))]
        (map (fn [e] (map-spans mirror e))
             (query pat (span (reflect end) (reflect start)))))))))

(defn every* [fname n transform pat]
  (let [k (->int n)]
    (when (< k 1)
      (throw (ex-info (str fname ": n must be at least 1, got " (rat-str n))
                      {:type :eval-error})))
    (let [tp (transform pat)]
      (pattern
       (per-cycle
        (fn [sp]
          (let [cycle (int (Math/floor (rat->float (:start sp))))]
            (query (if (zero? (mod cycle k)) tp pat) sp))))))))

(defn every
  "Apply transform to pat on every nth cycle (cycles 0, n, 2n, …).
   n may be a number or a pattern of numbers."
  [n transform pat]
  ((patternify (fn [n' p] (every* "every" n' transform p))) n pat))

(defn arrange*
  "plan: [[pattern cycles] …]; cycles may be integers, rationals [n d] or floats.
   Returns a Pattern that plays each section in order, looping after the total
   duration. A section ending mid-cycle cuts its events there — notes end at the
   section boundary (whole ends are clipped, onsets kept); the next section starts
   at that point."
  [plan]
  (let [timeline (reduce
                   (fn [acc [pat dur]]
                     (let [d    (->rat dur)
                           prev (:to (peek acc) [0 1])]
                       (when-not (pos? (first d))
                         (throw (ex-info (str "arrange: duration must be positive, got "
                                              (rat-str dur))
                                         {:type :eval-error})))
                       (conj acc {:pat pat :from prev :to (rat+ prev d)})))
                   [] plan)
        total    (or (:to (peek timeline)) [1 1])]
    (pattern
     (per-cycle
      (fn [{:keys [start end] :as piece}]
        (let [l0 (int (Math/floor (rat->float (rat-div start total))))]
          (->> (iterate inc l0)
               (take-while #(rat< (rat* (int->rat %) total) end))
               (mapcat
                (fn [l]
                  (let [loop-off (rat* (int->rat l) total)]
                    (mapcat
                     (fn [{:keys [pat from to]}]
                       (let [off  (rat+ loop-off from)
                             wend (rat+ loop-off to)]
                         (when-let [is (span-intersect piece (span off wend))]
                           ;; Shift into place; a note never outlasts its section
                           ;; (the whole's end is clipped, its onset is kept).
                           (map (fn [e]
                                  (let [e (map-spans #(span (rat+ (:start %) off)
                                                            (rat+ (:end %) off))
                                                     e)]
                                    (cond-> e
                                      (:whole e) (update-in [:whole :end] rat-min wend))))
                                (query pat (span (rat- (:start is) off)
                                                 (rat- (:end is) off)))))))
                     timeline)))))))))))
