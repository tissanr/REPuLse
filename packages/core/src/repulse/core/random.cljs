(ns repulse.core.random
  "TL4 randomness and conditionals, TL4b pick and fix. Part of repulse.core (QA7 split)."
  (:refer-clojure :exclude [rand time chunk iter shuffle mask])
  (:require [repulse.core.base :refer [->int ->pat ->rat app-left as-number check-count! event fast* fmap inner-join int->rat max-layers outer-join pattern pattern? patternify patternify2 per-cycle pure query rat rat* rat+ rat- rat->float rat-div rat<= rat>= silence span span-intersect squeeze-join stack* steps-of whole-or-part with-steps]]
            [repulse.core.signals :refer [*rand-seed* irand* late* rand rand-at rands-at segment* signal]]
            [repulse.core.structure :refer [cycle-of keep-values step-true?]]
            [repulse.core.windowing :refer [repeat-cycles* zoom*]]))

;;; ── Phase TL4: Randomness & conditionals ────────────────────────────

(defn- degrade-by-with* [rpat x pat]
  (let [x (or (as-number x) x)]
    (app-left (fn [v _] v) pat
              (keep-values #(and (number? %) (>= % x)) (->pat rpat)))))

(defn degrade-by-with
  "Keep events where rpat (sampled at the event's whole start) is >= x."
  [rpat x pat]
  ((patternify (fn [x' p] (degrade-by-with* rpat x' p))) x pat))

(defn degrade-by
  "Randomly drop events with probability x (a number or pattern). Tidal
   semantics: an event is kept iff rand at its whole start >= x.
   (degrade-by 0.3 pat) — drop ~30% of events"
  [x pat]
  ((patternify (fn [x' p] (degrade-by-with* rand x' p))) x pat))

(defn degrade
  "Drop ~50% of events randomly. (degrade-by 0.5 pat)"
  [pat]
  (degrade-by 0.5 pat))

(defn- undegrade-by* [x pat]
  (let [x (or (as-number x) x)]
    (app-left (fn [v _] v) pat (keep-values #(< % x) rand))))

(defn undegrade-by
  "Keep events with rand < x — the exact complement of degrade-by."
  [x pat]
  ((patternify undegrade-by*) x pat))

(defn undegrade [pat] (undegrade-by 0.5 pat))

(defn- sometimes-by* [x f pat]
  (stack* [(degrade-by-with* rand x pat) (f (undegrade-by* x pat))]))

(defn sometimes-by
  "Per event: each event goes through f with probability x (x may be a pattern)."
  [x f pat]
  ((patternify (fn [x' p] (sometimes-by* x' f p))) x pat))

(defn sometimes      [f pat] (sometimes-by 0.5 f pat))
(defn often          [f pat] (sometimes-by 0.75 f pat))
(defn rarely         [f pat] (sometimes-by 0.25 f pat))
(defn almost-never   [f pat] (sometimes-by 0.1 f pat))
(defn almost-always  [f pat] (sometimes-by 0.9 f pat))
(defn always         [f pat] (f pat))
(defn never          [_f pat] pat)

(defn- some-cycles-by* [x f pat]
  (let [x (or (as-number x) x) fp (f pat)]
    (pattern (per-cycle (fn [sp]
                          (query (if (< (rand-at (int->rat (cycle-of sp))) x) fp pat) sp))))))

(defn some-cycles-by
  "Per cycle: cycle c is answered by (f pat) iff rand(c) < x, else by pat."
  [x f pat]
  ((patternify (fn [x' p] (some-cycles-by* x' f p))) x pat))

(defn some-cycles [f pat] (some-cycles-by 0.5 f pat))

;; Choice

(defn- with-sources [xs sources]
  (mapv (fn [x s] (if (pattern? x) x (pure x s))) xs (concat sources (repeat nil))))

(defn- choose-index [v n]
  (int (min (dec n) (max 0 (Math/floor (* (or (as-number v) v) n))))))

(defn- choose-pats [sig xs]
  (let [xs (mapv ->pat xs) n (count xs)]
    (fmap #(nth xs (choose-index % n)) (->pat sig))))

(defn choose-with
  "Signal sig in [0,1) picks from xs; outer join (structure from sig)."
  [sig xs]
  (if (empty? xs) silence (outer-join (choose-pats sig xs))))

(defn choose-in-with
  "Like choose-with but inner join: the chosen pattern keeps its own structure."
  [sig xs]
  (if (empty? xs) silence (inner-join (choose-pats sig xs))))

(defn choose
  "Random signal choosing from xs. Silent unless sampled: (segment 4 (choose [:bd :sd]))."
  ([xs] (choose xs nil))
  ([xs sources] (choose-with rand (with-sources xs sources))))

(defn choose-in [xs] (choose-in-with rand xs))

(defn choose-cycles
  "One random pick per cycle."
  ([xs] (choose-cycles xs nil))
  ([xs sources] (choose-in-with (segment* 1 rand) (with-sources xs sources))))

(defn randcat [pats] (choose-cycles pats))

(defn- wchoose-pats [sig pairs]
  (let [ws    (mapv #(max 0 (or (as-number (first %)) (first %))) pairs)
        xs    (mapv #(->pat (second %)) pairs)
        total (reduce + ws)
        cum   (vec (reductions + ws))]
    (when (pos? total)
      (fmap (fn [v] (let [find (* total (or (as-number v) v))]
                      (nth xs (or (first (keep-indexed (fn [i c] (when (> c find) i)) cum))
                                  (dec (count xs))))))
            (->pat sig)))))

(defn- wpairs [pairs sources]
  (map (fn [[w x] s] [w (if (pattern? x) x (pure x s))])
       pairs (concat sources (repeat nil))))

(defn wchoose
  "Weighted random signal; pairs = [[weight value] …] (weight first)."
  ([pairs] (wchoose pairs nil))
  ([pairs sources]
   (if-let [pp (wchoose-pats rand (wpairs pairs sources))]
     (outer-join pp)
     silence)))

(defn wchoose-cycles
  "Weighted random pick, one per cycle."
  ([pairs] (wchoose-cycles pairs nil))
  ([pairs sources]
   (if-let [pp (wchoose-pats (segment* 1 rand) (wpairs pairs sources))]
     (inner-join pp)
     silence)))

(defn wrandcat [pairs] (wchoose-cycles pairs))

;; Signals

(defn- brand-by* [p] (let [p (or (as-number p) p)] (fmap #(< % p) rand)))
(defn brand-by [p] (if (pattern? p) (inner-join (fmap brand-by* p)) (brand-by* p)))
(def brand (brand-by* 0.5))

(def berlin
  (signal (fn [[n d :as t]]
            (let [fl (Math/floor (/ n d))]
              (/ (+ (rand-at [fl 1]) (* (- (rat->float t) fl) (rand-at [(inc fl) 1]))) 2)))))

(defn- rand-l* [n]
  (let [k (->int n)] (if (< k 1) silence (signal #(rands-at % k)))))
(defn rand-l [n] (if (pattern? n) (inner-join (fmap rand-l* n)) (rand-l* n)))

(defn- randrun* [n]
  (let [k (->int n)]
    (if (< k 1)
      silence
      (pattern
       (per-cycle
        (fn [sp]
          (let [c     (cycle-of sp)
                order (mapv second (sort-by first (map vector (rands-at (rat+ (int->rat c) [1 2]) k) (range k))))]
            (keep (fn [i]
                    (let [w (span (rat (+ (* c k) i) k) (rat (+ (* c k) i 1) k))]
                      (when-let [p (span-intersect w sp)] (event (nth order i) w p))))
                  (range k)))))))))
(defn randrun [n] (if (pattern? n) (inner-join (fmap randrun* n)) (randrun* n)))

;; Seed

(defn- with-seed* [s pat]
  (let [s (->rat s)]
    ;; vec: realise every nested query while the binding is active
    (pattern (fn [sp] (binding [*rand-seed* s] (vec (query pat sp)))))))

(defn with-seed
  "Every random read inside pat uses t + n. n may be a pattern."
  [s pat]
  ((patternify with-seed*) s pat))

;; Rearrangement

(defn- rearrange-with* [ipat k pat]
  (let [slices (mapv #(fast* k (repeat-cycles* k (zoom* (rat % k) (rat (inc %) k) pat))) (range k))]
    (inner-join (fmap #(nth slices (mod (->int %) k)) ipat))))

(defn- shuffle* [n pat]
  (let [k (->int n)] (if (< k 1) silence (rearrange-with* (randrun* k) k pat))))

(defn shuffle
  "Each cycle: the n slices of the cycle in random order, each exactly once."
  [n pat] ((patternify shuffle*) n pat))

(defn- scramble* [n pat]
  (let [k (->int n)] (if (< k 1) silence (rearrange-with* (segment* k (irand* k)) k pat))))

(defn scramble
  "Each of n slots plays a random slice (with repetition)."
  [n pat] ((patternify scramble*) n pat))

;; Conditionals

(defn when-pat
  "on: a boolean pattern (Strudel when) or a fn of the cycle number (Tidal when)."
  [on f pat]
  (if (fn? on)
    (let [fp (f pat)]
      (pattern (per-cycle (fn [sp] (query (if (on (cycle-of sp)) fp pat) sp)))))
    ((patternify (fn [o p] (if (step-true? o) (f p) p))) on pat)))

(defn- whenmod* [a b f pat]
  (let [a (->rat a) b (->rat b)]
    (if (rat<= a [0 1])
      pat
      (let [fp (f pat)]
        (pattern
         (per-cycle
          (fn [sp]
            (let [c (int->rat (cycle-of sp))
                  m (rat- c (rat* a (int->rat (Math/floor (rat->float (rat-div c a))))))]
              (query (if (rat>= m b) fp pat) sp)))))))))

(defn whenmod
  "Cycle c: (f pat) iff (c mod a) >= b."
  [a b f pat]
  ((patternify2 (fn [a' b' p] (whenmod* a' b' f p))) a b pat))

(defn apply-n
  "Apply f n times."
  [n f pat]
  ((patternify (fn [n' p]
                 (nth (iterate f p) (max 0 (check-count! "apply-n" "n" (->int n') max-layers)))))
   n pat))

;;; ── Phase TL4b: Pick & fix ───────────────────────────────────────────

(defn- reset-join* [pp restart?]
  (pattern
   (fn [sp]
     (for [oe (query pp sp)
           :when (:whole oe)
           :let [ws  (:start (:whole oe))
                 off (if restart?
                       ws
                       (rat- ws (int->rat (Math/floor (rat->float ws)))))]
           ie (query (late* off (->pat (:value oe))) (:part oe))
           :let [p (span-intersect (:part ie) (:part oe))]
           :when p]
       (assoc ie
              :whole (when (:whole ie) (span-intersect (:whole ie) (:whole oe)))
              :part  p)))))

(defn reset-join
  "Strudel resetJoin: each outer event restarts the current cycle of its inner pattern
   (the inner pattern is shifted so its cycle start lines up with the event)."
  [pp] (reset-join* pp false))

(defn restart-join
  "Strudel restartJoin: each outer event restarts its inner pattern from cycle 0."
  [pp] (reset-join* pp true))

(defn- pick-entry
  "K3/K4: the lookup entry selected by index value v, or nil."
  [lookup v mod?]
  (if (vector? lookup)
    (when-let [x (as-number v)]
      (let [n (count lookup) i (Math/round x)]
        (nth lookup (if mod? (mod i n) (min (dec n) (max 0 i))))))
    (or (get lookup v)
        (when (string? v) (get lookup (keyword v))))))

(defn- pick-pats [lookup ipat mod?]
  (fmap #(or (pick-entry lookup % mod?) silence) (->pat ipat)))

(defn- pick-with [join lookup ipat mod?]
  (if (empty? lookup) silence (join (pick-pats lookup ipat mod?))))

(defn pick
  "Strudel pick: choose a pattern from a vector (clamped index) or map (name); inner join."
  [lookup ipat] (pick-with inner-join lookup ipat false))
(defn pick-mod
  "Strudel pickmod: as pick, vector index wraps; inner join."
  [lookup ipat] (pick-with inner-join lookup ipat true))
(defn pick-out
  "Strudel pickOut: as pick, structure from the index pattern; outer join."
  [lookup ipat] (pick-with outer-join lookup ipat false))
(defn pick-mod-out
  "Strudel pickmodOut: as pick-out, vector index wraps."
  [lookup ipat] (pick-with outer-join lookup ipat true))
(defn pick-restart
  "Strudel pickRestart: chosen pattern restarts from cycle 0 at each step; restart join."
  [lookup ipat] (pick-with restart-join lookup ipat false))
(defn pick-mod-restart
  "Strudel pickmodRestart: as pick-restart, vector index wraps."
  [lookup ipat] (pick-with restart-join lookup ipat true))
(defn pick-reset
  "Strudel pickReset: chosen pattern's current cycle restarts at each step; reset join."
  [lookup ipat] (pick-with reset-join lookup ipat false))
(defn pick-mod-reset
  "Strudel pickmodReset: as pick-reset, vector index wraps."
  [lookup ipat] (pick-with reset-join lookup ipat true))
(defn inhabit
  "Strudel inhabit/pickSqueeze: squeeze one cycle of the chosen pattern into each step."
  [lookup ipat] (pick-with squeeze-join lookup ipat false))
(defn inhabit-mod
  "Strudel inhabitmod/pickmodSqueeze: as inhabit, vector index wraps."
  [lookup ipat] (pick-with squeeze-join lookup ipat true))

(defn- pick-f* [ipat fs pat mod?]
  (if (empty? fs)
    silence
    (inner-join (fmap #(if-let [f (pick-entry fs % mod?)] (f pat) silence) (->pat ipat)))))
(defn pick-f
  "Strudel pickF: apply the function chosen by ipat to pat; inner join."
  [ipat fs pat] (pick-f* ipat fs pat false))
(defn pick-mod-f
  "Strudel pickmodF: as pick-f, vector index wraps."
  [ipat fs pat] (pick-f* ipat fs pat true))

;;; ── Phase TL8: steps, keep-if, apply, reset triggers ────────────────

(defn- pace* [n pat]
  (let [st (steps-of pat)]
    (when-not st
      (throw (ex-info "pace: pattern has no step count — build it with seq or mini-notation"
                      {:type :eval-error})))
    (let [nr (->rat n)]
      (if (<= (first nr) 0)
        silence
        (with-steps (fast* (rat-div nr st) pat) nr)))))

(defn pace
  "Strudel pace: speed pat so that one step lasts 1/n cycle (n steps per
   cycle). pat needs a step count — set by seq, mini-notation sequences, pure,
   silence, gap and polymeter, and kept by fast / slow. Throws an :eval-error
   otherwise. n may be a number, a rational or a pattern."
  [n pat]
  ((patternify pace*) n pat))

(defn gap
  "Silence that lasts n steps (n > 0), for use with pace."
  [n]
  (let [nr (->rat n)]
    (if (<= (first nr) 0) silence (with-steps (pattern (fn [_] [])) nr))))

(defn keep-if
  "Strudel keepif: keep the events of pat whose value is paired with a truthy
   value of bools (step-true?). Structure comes from pat; bools is queried over
   each event's whole."
  [bools pat]
  (let [b (->pat bools)]
    (pattern
     (fn [sp]
       (for [ev (query pat sp)
             eb (query b (whole-or-part ev))
             :when (step-true? (:value eb))
             :let [p (span-intersect (:part ev) (:part eb))]
             :when p]
         (assoc ev :part p))))))

(defn apply-pat
  "Strudel apply: fpat is a function or a pattern of functions; each function
   (value of an event) is applied to pat and the result plays during that event
   (inner join)."
  [fpat pat]
  (if (pattern? fpat)
    (inner-join (fmap (fn [f] (->pat (f pat))) fpat))
    (fpat pat)))

(defn fmap-num
  "Lift a unary number function to event values. Numbers and rationals go
   through f, maps with a numeric :note have it mapped; rests, keywords and
   other values pass through unchanged (the same rule as pattern arithmetic)."
  [f pat]
  (let [app (fn [x] (if-let [n (as-number x)] (f n) x))]
    (fmap (fn [v]
            (if (map? v)
              (if (contains? v :note) (update v :note app) v)
              (app v)))
          pat)))

(defn reset-on
  "Strudel reset: every truthy event of trig restarts the current cycle of pat
   at the event's start (events of trig that are false or rests are ignored)."
  [trig pat]
  (reset-join (fmap (constantly pat) (keep-values step-true? (->pat trig)))))

(defn restart-on
  "Strudel restart: every truthy event of trig restarts pat from cycle 0."
  [trig pat]
  (restart-join (fmap (constantly pat) (keep-values step-true? (->pat trig)))))
