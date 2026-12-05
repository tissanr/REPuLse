(ns repulse.rhythm-names-test
  (:require [cljs.test :refer [deftest is testing]]
            ["./lisp-lang/rhythm-names.js" :as rn]
            [repulse.core :as c]))

(defn- core-bools
  "What (euclidean k n :x rot) produces over one cycle, as a vector of booleans."
  [k n rot]
  (mapv #(= :x (:value %)) (c/query (c/euclidean k n :x rot) (c/cycle-span 0))))

(defn- steps->bools [s] (mapv #(= % \x) s))

(deftest bjorklund-matches-core-for-every-table-entry
  (doseq [row (array-seq rn/RHYTHMS)
          :let [[k n rot] [(aget row 0) (aget row 1) (aget row 2)]
                paper (aget rn/PAPER_PATTERNS (str k "," n))]]
    (testing (str "E(" k "," n ")")
      (is (= (c/bjorklund k n) (vec (array-seq (rn/bjorklund k n)))))
      ;; the paper's pattern is bjorklund(k,n) rotated left by `rot`, as repulse produces it
      (is (= (steps->bools paper) (core-bools k n rot))))))

(deftest bjorklund-matches-core-everywhere
  (doseq [n (range 1 17) k (range 0 (inc n))]
    (is (= (c/bjorklund k n) (vec (array-seq (rn/bjorklund k n)))) (str k " " n))))
