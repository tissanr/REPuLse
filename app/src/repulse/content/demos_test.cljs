(ns repulse.content.demos-test
  (:require [cljs.test :refer [deftest is testing]]
            [clojure.string :as str]
            [repulse.ai.knowledge :as knowledge]
            [repulse.content.demos :as demos]
            [repulse.content.first-visit :as first-visit]
            [repulse.lisp.reader :as reader]))

(def ^:private defining-forms #{'def 'defn 'defsynth 'defmacro})

(defn- buffers-of
  "[[name code] …] of a template — one :main buffer for a :code demo."
  [{:keys [code buffers]}]
  (or buffers [[:main code]]))

(defn- all-code
  "Every buffer of a template, concatenated."
  [tpl]
  (str/join "\n" (map second (buffers-of tpl))))

(defn- prim
  "The value of a reader literal (keywords, numbers … arrive boxed with their source)."
  [x]
  (if (instance? reader/SourcedVal x) (:v x) x))

(defn- all-forms [code]
  (tree-seq #(and (coll? %) (not (instance? reader/SourcedVal %)))
            seq
            (reader/read-all code)))

(defn- list-forms [code]
  (filter #(and (seq? %) (symbol? (first %))) (all-forms code)))

(defn- called-names
  "Every symbol in head position of a list form."
  [code]
  (set (map (comp str first) (list-forms code))))

(defn- defined-names [code]
  (->> (list-forms code)
       (filter #(contains? defining-forms (first %)))
       (map (comp str second))
       set))

(deftest every-demo-parses
  (doseq [[k tpl] demos/demo-templates
          [b code] (buffers-of tpl)]
    (testing (str (name k) " " (name b))
      (is (seq (reader/read-all code))))))

(deftest demo-bpm-matches-code
  (doseq [[k {:keys [bpm] :as tpl}] demos/demo-templates]
    (testing (name k)
      (is (str/includes? (all-code tpl) (str "(bpm " bpm ")"))))))

(deftest demos-name-their-features
  (doseq [[k tpl] demos/demo-templates]
    (testing (name k)
      (is (re-find #"(?m)^;; Shows: " (all-code tpl))))))

(deftest demos-only-call-known-builtins
  (let [known (set (keys knowledge/builtins))]
    (is (seq known) "builtins.json is available")
    (doseq [[k tpl] demos/demo-templates]
      (testing (name k)
        (let [code (all-code tpl)]
          (is (empty? (remove (into known (defined-names code))
                              (called-names code)))))))))

(deftest demos-do-not-shadow-builtins
  ;; A (def stutter …) is silently shadowed by the built-in when used as a value.
  ;; defsynth names are voice names, so a custom :pluck is fine.
  (let [known (set (keys knowledge/builtins))]
    (doseq [[k tpl] demos/demo-templates]
      (testing (name k)
        (is (empty? (->> (list-forms (all-code tpl))
                         (filter #(contains? #{'def 'defn 'defmacro} (first %)))
                         (map (comp str second))
                         (filter known))))))))

;;; ── DEMO1 ─────────────────────────────────────────────────────────────────

(defn- songs [] (filter #(= :song (:kind (val %))) demos/demo-templates))

(deftest d-m1-template-shape
  (doseq [[k {:keys [kind code buffers bpm]}] demos/demo-templates]
    (testing (name k)
      (is (contains? #{:song :sketch} kind))
      (is (number? bpm))
      (is (not= (some? code) (some? buffers)) "exactly one of :code / :buffers")
      (when buffers
        (is (= :main (ffirst buffers)) ":buffers starts with :main")
        (is (apply distinct? (map first buffers))))))
  (is (= 10 (count (songs))))
  (is (= 9 (count (filter #(= :sketch (:kind (val %))) demos/demo-templates)))))

(deftest d-m2-song-headers-and-layout
  (doseq [[k {:keys [bpm] :as tpl}] (songs)]
    (testing (name k)
      (let [code (all-code tpl)]
        (doseq [line [";; Theory:" ";; Listen for:" ";; Form:" ";; Shows:"]]
          (is (re-find (re-pattern (str "(?m)^" line " ")) code) line))
        (is (str/includes? code "(song") "a (song …) form")
        (is (str/includes? code (str "(bpm " bpm ")"))))
      (doseq [[b c] (buffers-of tpl)]
        (let [lines (str/split-lines c)]
          (is (<= (count lines) 160) (str (name b) ": ≤ 160 lines, got " (count lines)))
          (doseq [l lines]
            (is (<= (count l) 100) (str (name b) ": line over 100 chars: " l))))))))

(deftest demo-listing-has-both-groups
  (is (= (str "songs: anthem aurora blues bossa canon cinema lofi nocturne odyssey sunrise"
              " · sketches: ambient dnb dub experimental house minimal modular rock techno")
         (demos/demo-listing))))

(deftest demo-project-builds-buffers
  (let [p (demos/demo-project (:sunrise demos/demo-templates))]
    (is (= ["main" "drums" "harmony" "lead"] (mapv :name (:buffers p))))
    (is (= "main" (:main p) (:active p)))
    (is (str/includes? (:code (first (:buffers p))) "(use :drums :harmony :lead)")))
  (let [p (demos/demo-project (:blues demos/demo-templates))]
    (is (= ["main"] (mapv :name (:buffers p))))
    (is (= (:code (:blues demos/demo-templates)) (:code (first (:buffers p)))))))

(deftest first-visit-picks-only-marked-templates
  (is (= [:anthem :bossa :house :lofi :techno] (vec (first-visit/first-visit-picks))))
  (is (every? #(:first-visit (get demos/demo-templates %)) (first-visit/first-visit-picks))))

;;; ── D-C1 / D-C2: coverage of the musical built-ins ────────────────────────
;; Counting rule (Phase DEMO1 spec, Part D): a built-in counts as used when
;;  1. it is called in head position, (name …), anywhere in a demo;
;;  2. it is the first argument of (synth :x …) or (fx :x …) — :x names a voice or
;;     effect (e.g. (synth :epiano …) counts "epiano", (fx :limiter …) "limiter");
;;  3. it is a keyword in a list form after the first argument whose name is a
;;     built-in of the `param` category, e.g. :unison in (synth :supersaw :unison 3)
;;     or :lpf in (automate :arp :lpf …).
;; The relevant set: the categories below plus the special forms
;; def defn let fn defmacro defsynth loop, and slider.
;; scripts/gen-demo-coverage.mjs applies the same rule for docs/DEMO-COVERAGE.md.

(def ^:private floors
  {"source" 0.50 "transform" 0.45 "signal" 0.40 "synth" 0.60
   "param" 0.45 "ugen" 0.60 "effect" 0.70 "sample" 0.75})

(def ^:private extra-relevant #{"def" "defn" "let" "fn" "defmacro" "defsynth" "loop" "slider"})

(defn- category-names [cat]
  (set (keep (fn [[n m]] (when (= cat (get m "category")) n)) knowledge/builtins)))

(defn- used-names [code]
  (let [params (category-names "param")]
    (set
     (mapcat (fn [l]
               (let [h (str (first l))
                     a (prim (second l))]
                 (concat [h]
                         (when (and (#{"synth" "fx"} h) (keyword? a)) [(name a)])
                         (for [x (drop 2 l)
                               :let [v (prim x)]
                               :when (and (keyword? v) (params (name v)))]
                           (name v)))))
             (list-forms code)))))

(defn- demo-usage []
  (reduce into #{} (map (comp used-names all-code val) demos/demo-templates)))

(deftest d-c1-overall-coverage
  (let [relevant (into extra-relevant (mapcat category-names (keys floors)))
        used     (filter relevant (demo-usage))
        ratio    (/ (count used) (count relevant))]
    (testing (str "demos use " (count used) " of " (count relevant) " musical built-ins ("
                  (Math/round (* 100 ratio)) " %)")
      (println (str "D-C1: demos use " (count used) "/" (count relevant) " musical built-ins = "
                    (.toFixed (* 100 ratio) 1) " %"))
      (is (>= ratio 0.55)))))

(deftest d-c2-category-floors
  (let [used (demo-usage)]
    (doseq [[cat floor] (sort floors)]
      (let [names (category-names cat)
            n     (count (filter used names))
            ratio (/ n (count names))]
        (testing (str cat ": " n "/" (count names))
          (println (str "D-C2: " cat " " n "/" (count names) " = " (.toFixed (* 100 ratio) 1)
                        " % (floor " (* 100 floor) " %)"))
          (is (>= ratio floor)))))))
