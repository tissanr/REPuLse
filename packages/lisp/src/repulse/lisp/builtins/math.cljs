(ns repulse.lisp.builtins.math
  "Arithmetic and comparison builtins: +, -, *, /, =, <, mod, etc.

   Phase TL8: mod pow abs round floor ceil log2 are dual — plain numbers give
   a number as before, a pattern (or mini-notation string) gives a pattern."
  (:require [repulse.core :as core]
            [repulse.lisp.builtins.arith :as arith]
            [repulse.lisp.util :as u]))

(defn- patty?
  "True for a pattern or a mini-notation string (a patternable argument)."
  [x]
  (let [v (u/unwrap x)]
    (or (core/pattern? v) (string? v))))

(defn- dual1
  "Unary builtin: number → number, pattern/string → pattern (rests and
   non-numbers pass through)."
  [f]
  (fn [x]
    (if (patty? x)
      (core/fmap-num f (u/pat-arg x))
      (f (u/->num x)))))

(def ^:private math-modes #{:in :out :mix})

(defn- dual2
  "Binary builtin ([mode] a b). Two numbers → (f a b) as a number. Exactly one
   pattern → that pattern is the value and the other argument the operand, so
   (mod pat 3) and (mod 3 pat) read the same in ->> chains. Two patterns →
   (f a b) per event, structure from a (:in, default), b (:out) or both (:mix)."
  [name f]
  (fn [& args]
    (let [m            (u/unwrap (first args))
          [mode args'] (if (contains? math-modes m) [m (rest args)] [:in args])]
      (when-not (= 2 (count args'))
        (throw (ex-info (str name " expects ([mode] a b), got " (count args) " argument(s)")
                        {:type :eval-error})))
      (let [[a b] args'
            pa?   (patty? a)
            pb?   (patty? b)]
        (cond
          (and pa? pb?)
          (arith/apply-op mode
                          (fn [x y] (if (and (number? x) (number? y)) (f x y) x))
                          (u/pat-arg b) (u/pat-arg a))
          pa? (let [s (u/->num b)] (core/fmap-num #(f % s) (u/pat-arg a)))
          pb? (let [s (u/->num a)] (core/fmap-num #(f % s) (u/pat-arg b)))
          :else (f (u/->num a) (u/->num b)))))))

(defn- mod* [a b] (if (zero? b) a (mod a b)))

(defn- round* [x] (js/Math.floor (+ x 0.5)))   ; half-up, like Strudel

(defn make-builtins []
  {"+"    (fn [& args] (apply + (map u/->num args)))
   "-"    (fn [& args] (apply - (map u/->num args)))
   "*"    (fn [& args] (apply * (map u/->num args)))
   "/"    (fn [& args] (apply / (map u/->num args)))
   "="    (fn [& args] (apply = (map u/unwrap args)))
   "not=" (fn [& args] (apply not= (map u/unwrap args)))
   "<"    (fn [& args] (apply < (map u/->num args)))
   ">"    (fn [& args] (apply > (map u/->num args)))
   "<="   (fn [& args] (apply <= (map u/->num args)))
   ">="   (fn [& args] (apply >= (map u/->num args)))
   "not"  (fn [x] (not (u/unwrap x)))
   "mod"  (dual2 "mod" mod*)
   "pow"  (dual2 "pow" (fn [a b] (js/Math.pow a b)))
   "quot" (fn [a b] (quot (u/->num a) (u/->num b)))
   "abs"   (dual1 #(js/Math.abs %))
   "round" (dual1 round*)
   "floor" (dual1 #(js/Math.floor %))
   "ceil"  (dual1 #(js/Math.ceil %))
   "log2"  (dual1 #(js/Math.log2 %))
   "max"  (fn [& args] (apply max (map u/->num args)))
   "min"  (fn [& args] (apply min (map u/->num args)))})
