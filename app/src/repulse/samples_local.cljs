(ns repulse.samples-local
  "Phase SMP1 — pure helpers for local sample banks (dropped folders, the
   \"Add samples…\" file picker, (rec …) takes): bank-name sanitising and the
   remote-collision rule (D3), natural sort, grouping files into banks, the
   200 MB quota (D2), local:// URLs (D1), the (rec …) timing window (D5) and the
   share-link warning (D6). No DOM, no IndexedDB, no audio.
   Exports: AUDIO-EXTS, audio-file?, sanitize-bank-name, natural-compare,
            natural-sort-by, group-files, resolve-bank-name, quota-bytes,
            quota-error, import-plan, local-url, parse-local-url, rec-window,
            rec-take-label, local-bank-refs, share-warning, format-mb."
  (:require [clojure.string :as str]))

;;; ── Files and names ──────────────────────────────────────────────────

(def AUDIO-EXTS #{"wav" "mp3" "ogg" "flac" "aiff" "aif"})

(defn- file-name [path]
  (last (str/split (str path) #"/")))

(defn audio-file?
  "True when path ends in a supported audio extension (case-insensitive)."
  [path]
  (let [n (file-name path)
        i (.lastIndexOf n ".")]
    (and (pos? i) (contains? AUDIO-EXTS (str/lower-case (subs n (inc i)))))))

(defn sanitize-bank-name
  "D3. Folder name → bank name: lower-case, spaces and dots → `-`, only
   [a-z0-9-] kept. Empty → \"local\"."
  [s]
  (let [n (-> (str s)
              str/lower-case
              (str/replace #"[\s.]" "-")
              (str/replace #"[^a-z0-9-]" ""))]
    (if (str/blank? n) "local" n)))

(defn- chunks
  "\"hat10b\" → [\"hat\" 10 \"b\"] — digit runs as numbers, for natural sort."
  [s]
  (mapv (fn [c] (if (re-matches #"\d+" c) (js/parseInt c 10) (str/lower-case c)))
        (re-seq #"\d+|\D+" (str s))))

(defn natural-compare
  "Compare two strings so digit runs order by value: hat2 < hat10."
  [a b]
  (loop [[x & xs] (chunks a) [y & ys] (chunks b)]
    (cond
      (and (nil? x) (nil? y)) (compare (str a) (str b))
      (nil? x) -1
      (nil? y) 1
      :else
      (let [c (cond
                (and (number? x) (number? y)) (compare x y)
                (number? x) -1
                (number? y) 1
                :else (compare x y))]
        (if (zero? c) (recur xs ys) c)))))

(defn natural-sort-by
  "Sort coll by (keyfn x) in natural order."
  [keyfn coll]
  (sort (fn [a b] (natural-compare (keyfn a) (keyfn b))) coll))

(defn group-files
  "D3/D4. [{:path \"my-kit/kick.wav\" …} …] → {raw-folder [entry …]} — grouped by
   the immediate parent folder as load-github! does; files without a folder go
   under \"local\". Non-audio files are dropped; each group is in natural order
   of the file name."
  [entries]
  (->> entries
       (filter #(audio-file? (:path %)))
       (group-by (fn [{:keys [path]}]
                   (let [parts (vec (remove str/blank? (str/split (str path) #"/")))]
                     (if (> (count parts) 1) (nth parts (- (count parts) 2)) "local"))))
       (reduce-kv (fn [acc k es] (assoc acc k (vec (natural-sort-by (comp file-name :path) es))))
                  {})))

(defn resolve-bank-name
  "D3. A sanitised name that is already a remote bank gets a `-local` suffix
   (an existing local bank of that name is replaced instead).
   remote? — (fn [name] bool) for banks that are registered and not local."
  [nm remote?]
  (if (remote? nm) (str nm "-local") nm))

;;; ── Quota ────────────────────────────────────────────────────────────

(def quota-bytes
  "D2. Total size of all local sample files that IndexedDB may hold."
  (* 200 1024 1024))

(defn format-mb [bytes]
  (str (.toFixed (/ bytes 1024 1024) 1) " MB"))

(defn quota-error
  "nil when used + adding ≤ cap, else the refusal message."
  ([used adding] (quota-error used adding quota-bytes))
  ([used adding cap]
   (when (> (+ used adding) cap)
     (str "Import refused: " (format-mb adding) " would exceed the "
          (Math/round (/ cap 1024 1024)) " MB limit for local samples ("
          (format-mb used) " in use) — free space with (forget-samples :name)"))))

(defn import-plan
  "Pure plan for one import (D2, D3).
   entries — [{:path str :size bytes …}]; banks — {name {:bytes n …}} stored
   local banks; remote? — (fn [name] bool).
   → {:banks [{:name n :folder raw :renamed? bool :files [entry …] :bytes n}]
      :bytes total} or {:error msg}. A bank that replaces a stored local bank
   frees that bank's bytes first; nothing is stored when the plan errs."
  ([entries banks remote?] (import-plan entries banks remote? quota-bytes))
  ([entries banks remote? cap]
   (let [groups (group-files entries)]
     (if (empty? groups)
       {:error "No audio files found — supported: wav, mp3, ogg, flac, aiff"}
       (let [planned (->> groups
                          (map (fn [[folder es]]
                                 (let [base (sanitize-bank-name folder)
                                       nm   (resolve-bank-name base remote?)]
                                   {:name     nm
                                    :folder   folder
                                    :renamed? (not= nm base)
                                    :files    es
                                    :bytes    (reduce + 0 (map #(or (:size %) 0) es))})))
                          (natural-sort-by :name)
                          ;; two folders that sanitise to one name: merge them
                          (reduce (fn [acc b]
                                    (if-let [i (first (keep-indexed #(when (= (:name %2) (:name b)) %1) acc))]
                                      (update acc i (fn [a] (-> a
                                                                (update :files #(vec (natural-sort-by (comp file-name :path) (into % (:files b)))))
                                                                (update :bytes + (:bytes b)))))
                                      (conj acc b)))
                                  []))
             adding  (reduce + 0 (map :bytes planned))
             replace (set (map :name planned))
             used    (reduce + 0 (keep (fn [[k v]] (when-not (replace k) (:bytes v))) banks))]
         (if-let [e (quota-error used adding cap)]
           {:error e}
           {:banks planned :bytes adding}))))))

;;; ── URLs ─────────────────────────────────────────────────────────────

(defn local-url
  "D1. \"local://<bank>/<index>\"."
  [bank i]
  (str "local://" bank "/" i))

(defn parse-local-url
  "\"local://my-kit/3\" → [\"my-kit\" 3]; anything else nil."
  [url]
  (when-let [[_ bank i] (and (string? url) (re-matches #"local://([^/]+)/(\d+)" url))]
    [bank (js/parseInt i 10)]))

;;; ── (rec …) timing (D5) ──────────────────────────────────────────────

(def rec-lead-secs
  "A recording never starts closer than this to now, so the recorder's start
   frame is still ahead when the message reaches the worklet."
  0.05)

(defn rec-window
  "Pure. When and how long (rec name cycles) records.
   state    — scheduler state (:cycle-dur, :anchor-time, :anchor-cycle, :playing?)
   now      — AudioContext time
   cycles   — whole number of cycles
   latency  — input latency in seconds (baseLatency + track latency)
   offset   — :offset (seconds; negative moves the take earlier)
   sr       — sample rate
   Playing: the grid start is the next cycle boundary at least rec-lead-secs
   ahead; stopped: now + rec-lead-secs. The take is cycles × cycle-dur long; the
   recorded window is shifted later by latency − offset, so the take lands on
   the grid.
   → {:grid-time t0 :cycle c-or-nil :start-frame n :frames n :duration secs}"
  [state now cycles latency offset sr]
  (let [cd     (:cycle-dur state)
        at     (or (:anchor-time state) 0.0)
        ac     (or (:anchor-cycle state) 0)
        cyc    (when (:playing? state)
                 (int (Math/ceil (+ ac (/ (- (+ now rec-lead-secs) at) cd)))))
        t0     (if cyc (+ at (* (- cyc ac) cd)) (+ now rec-lead-secs))
        dur    (* cycles cd)
        shift  (- (or latency 0) (or offset 0))]
    {:grid-time   t0
     :cycle       cyc
     :start-frame (Math/round (* (max (+ now rec-lead-secs) (+ t0 shift)) sr))
     :frames      (Math/round (* dur sr))
     :duration    dur}))

(defn rec-take-label
  "\"REC vox 1/2\" — the cycle of the take now records (1-based), or
   \"REC vox waiting\" before the start."
  [{:keys [name grid-time cycles cycle-dur]} now]
  (if (< now grid-time)
    (str "REC " name " waiting")
    (str "REC " name " "
         (min cycles (inc (int (Math/floor (/ (- now grid-time) cycle-dur)))))
         "/" cycles)))

;;; ── Share links (D6) ─────────────────────────────────────────────────

(defn local-bank-refs
  "Sorted local bank names referenced in codes as keywords (:my-kit) or
   inside strings (\"my-kit:2\", \"my-kit\")."
  [codes local-names]
  (let [names (set local-names)
        toks  (into #{}
                    (mapcat (fn [code]
                              (concat (map second (re-seq #":([A-Za-z0-9_.\-]+)" (str code)))
                                      (re-seq #"[A-Za-z0-9_.\-]+" (str/join " " (map second (re-seq #"\"([^\"]*)\"" (str code))))))))
                    codes)]
    (vec (sort (filter #(contains? toks %) names)))))

(defn share-warning
  "nil, or \"Note: :vox is a local sample bank and is not included in the link\"."
  [codes local-names]
  (let [refs (local-bank-refs codes local-names)]
    (case (count refs)
      0 nil
      1 (str "Note: :" (first refs) " is a local sample bank and is not included in the link")
      (str "Note: " (str/join ", " (map #(str ":" %) refs))
           " are local sample banks and are not included in the link"))))
