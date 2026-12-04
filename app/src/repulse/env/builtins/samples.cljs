(ns repulse.env.builtins.samples
  "Sample-management builtins: samples!, sample-banks, bank."
  (:require [repulse.core :as core]
            [repulse.samples :as samples]
            [repulse.lisp.builtins.arith :as arith]
            [repulse.lisp.util :as u]
            [repulse.lisp.eval :as leval]))

(defn- with-bank
  "TL8: set :bank-prefix on one event value. A bare value becomes {:note v};
   rests stay rests. The prefix is a drum-machine prefix such as \"tr909\"."
  [v prefix]
  (cond
    (= v :_)       v
    (nil? prefix)  v
    :else          (assoc (if (map? v) v {:note v}) :bank-prefix (if (keyword? prefix) (name prefix) (str prefix)))))

(defn make-builtins
  "No ctx dependencies."
  [_ctx]
  {"samples!"
   (fn [url]
     (let [url' (leval/unwrap url)]
       (samples/load-external! url')
       (str "loading " url' "…")))

   "sample-banks"
   (fn ([] (samples/format-banks))
       ([flt] (samples/format-banks (leval/unwrap flt))))

   "bank"
   ;; TEST4: prefix arrives source-wrapped, so test the unwrapped value —
   ;; (bank nil) used to fail with "Doesn't support name".
   ;; TL8: (bank prefix pat) is per-event and patternable —
   ;; (bank "<tr909 tr808>" (seq :bd :bd)); (bank prefix) stays global.
   (fn
     ([prefix]
      (let [p (leval/unwrap prefix)]
        (samples/set-bank-prefix! p)
        (str "bank: " (if p (name p) "cleared"))))
     ([prefix pat]
      (let [pat (u/unwrap pat)]
        (when-not (core/pattern? pat)
          (throw (ex-info "bank: the second argument must be a pattern, e.g. (bank :tr909 (seq :bd :sd))"
                          {:type :eval-error})))
        (arith/apply-op :in with-bank (u/pat-arg prefix) pat))))})
