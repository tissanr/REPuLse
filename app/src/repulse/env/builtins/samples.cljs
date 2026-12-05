(ns repulse.env.builtins.samples
  "Sample-management builtins: samples!, sample-banks, bank; local banks and
   input recording (Phase SMP1): rec, local-samples, forget-samples."
  (:require [clojure.string :as str]
            [repulse.audio :as audio]
            [repulse.core :as core]
            [repulse.edit-distance :as edit-distance]
            [repulse.samples :as samples]
            [repulse.samples-local :as samples-local]
            [repulse.samples-store :as samples-store]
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

;;; ── Phase SMP1: local banks and (rec …) ─────────────────────────────

(def ^:private max-rec-cycles 64)

(defn- eval-error [msg arg]
  (ex-info msg (merge {:type :eval-error}
                      (when-let [src (leval/source-of arg)] {:from (:from src) :to (:to src)}))))

(defn- bank-arg
  "Keyword or string argument → bank name string, else nil."
  [v]
  (cond (keyword? v) (name v)
        (and (string? v) (not (str/blank? v))) v
        :else nil))

(defn local-samples-list
  "Pure. {bank {:source …}} → (\"my-kit\" \"vox (rec)\") in natural order; (rec …)
   takes are marked."
  [banks]
  (apply list
         (map (fn [[bank {:keys [source]}]]
                (if (= "rec" source) (str bank " (rec)") bank))
              (samples-local/natural-sort-by key banks))))

(defn parse-rec-args
  "Pure. Arguments of (rec name cycles [:offset secs]), already unwrapped →
   {:name str :cycles n :offset secs} or {:error msg :arg i}."
  [args]
  (let [[nm cycles & opts] args
        bank (some-> (bank-arg nm) samples-local/sanitize-bank-name)]
    (cond
      (nil? bank)
      {:error "rec: expected a sample name, e.g. (rec :vox 2)" :arg 0}

      (not (and (number? cycles) (integer? cycles) (<= 1 cycles max-rec-cycles)))
      {:error (str "rec: cycles must be a whole number from 1 to " max-rec-cycles
                   ", got " (if (nil? cycles) "nothing" (pr-str cycles)))
       :arg 1}

      :else
      (loop [opts opts acc {:name bank :cycles cycles :offset 0} i 2]
        (if (empty? opts)
          acc
          (let [[k v & more] opts]
            (cond
              (not= :offset k)
              {:error (str "rec: unknown option " (pr-str k) " — expected :offset") :arg i}

              (not (and (number? v) (js/isFinite v) (<= -1 v 1)))
              {:error "rec: :offset must be a number of seconds between -1 and 1, e.g. :offset -0.01"
               :arg (inc i)}

              :else (recur more (assoc acc :offset v) (+ i 2)))))))))

(defn- start-rec!
  "Run (rec …) in the background; report the result through set-output!."
  [{:keys [name cycles offset]} set-output!]
  (let [out (or set-output! (fn [_ _]))]
    (-> (audio/rec! name cycles offset)
        (.then (fn [take]
                 (-> (samples-store/save-take! (audio/get-ctx) name take)
                     (.then (fn [{:keys [error memory-only]}]
                              (if error
                                (out error :error)
                                (out (str "recorded :" name " — " cycles " cycle"
                                          (when (not= 1 cycles) "s") ", "
                                          (.toFixed (/ (:frames take) (:sample-rate take)) 2) " s"
                                          (when memory-only " (not stored: no IndexedDB)"))
                                     :success)))))))
        (.catch (fn [e]
                  (out (or (ex-message e) (some-> e .-message) (str e)) :error))))))

(defn- forget-one [bank]
  (let [locals (keys @samples/local-banks)]
    (if (contains? @samples/local-banks bank)
      (do (samples-store/forget! bank)
          (str "forgot :" bank))
      (let [names (mapv #(str ":" %) (samples-local/natural-sort-by identity locals))
            hint  (edit-distance/typo-hint (str ":" bank) names)]
        (str "Error: :" bank " is not a local sample bank"
             (cond hint          (str " — did you mean " hint "?")
                   (seq names)   (str " — local banks: " (str/join " " names))
                   :else         " — there are no local sample banks"))))))

(defn make-builtins
  "ctx — {:set-output! f} (used by rec for the result of the take)."
  [{:keys [set-output!]}]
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
        (arith/apply-op :in with-bank (u/pat-arg prefix) pat))))

   ;; SMP1: record `cycles` cycles from the audio input into bank `name`
   "rec"
   (fn [& args]
     (let [vals (mapv leval/unwrap args)
           r    (parse-rec-args vals)]
       (when (:error r)
         (throw (eval-error (:error r) (nth args (min (:arg r) (dec (count args))) nil))))
       (let [renamed (samples-local/resolve-bank-name (:name r) samples/remote-bank?)
             r       (assoc r :name renamed)]
         (start-rec! r set-output!)
         (str "rec :" renamed " — " (:cycles r) " cycle" (when (not= 1 (:cycles r)) "s")
              (if (audio/playing?) " from the next cycle" " from now")
              (when (not= renamed (samples-local/sanitize-bank-name (bank-arg (first vals))))
                (str " (a remote bank :" (bank-arg (first vals)) " exists)"))
              "…"))))

   ;; SMP1: the local banks (dropped folders, "Add samples…", rec takes)
   "local-samples"
   (fn [] (local-samples-list @samples/local-banks))

   ;; SMP1: delete one local bank, or all of them with :all (asks first)
   "forget-samples"
   (fn [target]
     (let [t (leval/unwrap target)]
       (cond
         (= :all t)
         (let [n (count @samples/local-banks)]
           (cond
             (zero? n) "there are no local sample banks"
             (and (exists? js/confirm)
                  (not (js/confirm (str "Delete all " n " local sample bank" (when (not= 1 n) "s")
                                        " from this browser? This cannot be undone."))))
             "kept the local sample banks"
             :else (do (samples-store/forget-all!)
                       (str "forgot " n " local sample bank" (when (not= 1 n) "s")))))

         (bank-arg t)
         (forget-one (bank-arg t))

         :else
         (throw (eval-error "forget-samples: expected a bank name, e.g. (forget-samples :vox), or :all"
                            target)))))})
