(ns repulse.env.builtins.samples
  "Sample-management builtins: samples!, sample-banks, bank."
  (:require [repulse.samples :as samples]
            [repulse.lisp.eval :as leval]))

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
   (fn [prefix]
     (let [p (leval/unwrap prefix)]
       (samples/set-bank-prefix! p)
       (str "bank: " (if p (name p) "cleared"))))})
