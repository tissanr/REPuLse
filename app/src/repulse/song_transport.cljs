(ns repulse.song-transport
  "Collect/activate for track + song buffers (Phase SONG1).
   During evaluation `track` only collects name → pattern and `song` registers a
   song value; once the whole buffer has evaluated, activate-buffer! starts the
   collected tracks under the song (or free-running when there is no song),
   then applies a pending (play-from …) and (export …).
   Exports (Phase EXP1) render offline (repulse.offline-render) and fall back
   to the real-time capture when the offline path can't run.
   Depends only on audio, fx, offline-render, repulse.song, wav and the Lisp
   typo-hint, so the TEST1 harness can use it."
  (:require [repulse.audio :as audio]
            [repulse.core :as core]
            [repulse.fx :as fx]
            [repulse.loudness :as loudness]
            [repulse.offline-render :as offline-render]
            [repulse.song :as song]
            [repulse.wav :as wav]
            [repulse.zip :as zip]
            [repulse.download :as download]
            [clojure.string :as str]
            [repulse.lisp.eval :as leval]))

;;; Per-evaluation pending state

(defonce pending-tracks    (atom []))   ; [[kw pattern] …] in buffer order
(defonce pending-song      (atom nil))
(defonce pending-play-from (atom nil))  ; integer bar
;; {:kind :cycles :n n :track kw-or-nil :set-output! f}
;; {:kind :song :tail secs :realtime? bool :set-output! f
;;  :region {:from-bar a :to-bar b :from t :to t}}   (:region only with :from / :to, SMP1)
;; {:kind :stems :n n-or-nil :tail secs :set-output! f}   (SK1)
(defonce pending-export    (atom nil))
(defonce pending-track-srcs (atom {}))  ; {kw src} — first definition's source
;; {kw {:mute? bool :solo? bool}} — trailing track flags (Phase WS5). Kept
;; apart from pending-tracks so every [[kw pat] …] consumer stays pair-based.
(defonce pending-track-flags (atom {}))

;; nil, or (fn [src] → buffer name) while a multi-buffer project evaluates
;; (set only by repulse.project-eval/run-project, Phase SONG4).
(defonce buffer-of (atom nil))

;; True while an export (offline render or real-time capture) runs (E14).
(defonce export-running? (atom false))

;; Last activated song buffer {:tracks [[kw pat] …] :song song} — used by
;; play-from / export after (stop).
(defonce song-buffer (atom nil))

;; Callbacks of the most recent activation {:on-beat :on-event :set-playing!},
;; reused when play-from / export re-activate the song buffer.
(defonce ^:private activation-cbs (atom {}))

(defn reset-pending! []
  (reset! pending-tracks [])
  (reset! pending-song nil)
  (reset! pending-play-from nil)
  (reset! pending-export nil)
  (reset! pending-track-srcs {})
  (reset! pending-track-flags {}))

(defn current-song
  "The song of this evaluation, else the last activated one."
  []
  (or @pending-song (:song @song-buffer)))

(defn current-song-buffer
  "SK1: {:song s :tracks [[kw pat] …]} of this evaluation's song, else the last
   activated song buffer, else nil."
  []
  (if @pending-song
    {:song @pending-song :tracks @pending-tracks}
    @song-buffer))

(defn- src-data [src]
  (when (and src (:from src)) {:from (:from src) :to (:to src)}))

;;; Collect

(defn collect-track!
  "Register a track during evaluation. Throws on duplicates and on tracks
   defined below the song. flags — {:mute? :solo?} (Phase WS5), default off."
  ([name' pat' src] (collect-track! name' pat' src nil))
  ([name' pat' src flags]
  (when (some #(= name' (first %)) @pending-tracks)
    (let [f (or @buffer-of (constantly nil))
          a (f (get @pending-track-srcs name'))
          b (f src)]
      (throw (ex-info (if (and a b (not= a b))
                        (str "Duplicate track name :" (name name')
                             " — already defined in buffer :" a
                             "; track names must be unique across the project")
                        (str "Duplicate track name :" (name name')
                             " — each track must have a unique name in the buffer"))
                      (merge {:type :eval-error} (src-data src))))))
  (when @pending-song
    (throw (ex-info (str "track :" (name name') " is defined after (song …) — define tracks above the song")
                    (merge {:type :eval-error} (src-data src)))))
  (swap! pending-track-srcs assoc name' src)
  (swap! pending-track-flags assoc name' (merge {:mute? false :solo? false}
                                                (select-keys flags [:mute? :solo?])))
  (swap! pending-tracks conj [name' pat'])))

(defn- hint-fn [name-str known-strs]
  (leval/typo-hint name-str known-strs))

(defn register-song!
  "Build and store this buffer's song value from section maps."
  [sections opts src]
  (when @pending-song
    (throw (ex-info "Only one (song …) per buffer"
                    (merge {:type :eval-error} (src-data src)))))
  (let [s (try
            (song/make-song sections opts (mapv first @pending-tracks) hint-fn)
            (catch :default e
              (let [data (ex-data e)]
                (if (= :song-error (:type data))
                  (let [sec    (some #(when (= (:section data) (:name %)) %) sections)
                        src'   (or (:item-source data)
                                   (get-in sec [:track-sources (:track data)])
                                   (:source sec)
                                   src)]
                    (throw (ex-info (ex-message e)
                                    (merge (assoc data :type :eval-error) (src-data src')))))
                  (throw e)))))]
    (reset! pending-song s)
    s))

;;; Activation

(defn- play-tracks! [tracks {:keys [on-beat on-event]}]
  (doseq [[nm pat] tracks]
    (audio/play-track! nm pat on-beat on-event)
    (fx/apply-track-effects! nm (:track-fx pat))))

(defn replay-buffer!
  "Restart song buffer {:tracks [[kw pat] …] :song s} from start-bar.
   opts — {:end :stop|:loop} overrides the song's :end for this run (export);
   :to-bar b (SMP1 loop-region export) ends the song before bar b."
  [buffer start-bar opts]
  (when-let [{:keys [tracks] s :song} buffer]
    (let [cbs @activation-cbs]
      (audio/stop!)
      (audio/set-song! (cond-> (merge s (select-keys opts [:end]))
                         (:to-bar opts) (assoc :total (:to-bar opts)))
                       {:start-bar start-bar})
      (play-tracks! tracks cbs)
      (when-let [f (:set-playing! cbs)] (f true))
      true)))

(defn replay-song-buffer!
  "Restart the last activated song buffer from start-bar.
   opts — {:end :stop|:loop} overrides the song's :end for this run (export)."
  [start-bar opts]
  (replay-buffer! @song-buffer start-bar opts))

(defn- apply-play-from! [bar song-activated?]
  (cond
    song-activated? nil   ; already passed as :start-bar to set-song!
    (and (audio/playing?) (:song @audio/scheduler-state)) (audio/relocate-song! bar)
    :else (replay-song-buffer! bar {})))

(defn cue-bar!
  "Cue `bar` like (play-from bar) issued while a song is active: playing → it
   becomes the next scheduled bar; stopped → the last song buffer restarts
   there. WS1 (status-head progress segments, inspector ▶ cue)."
  [bar]
  (apply-play-from! bar false))

(defn- secs-str [x] (.toFixed (double x) 1))

(defn region-song
  "SMP1. The part of song s that a loop-region export plays, for duration math:
   s with :total = number of bars in region. nil region → s."
  [s region]
  (if region
    (assoc s :total (- (:to-bar region) (:from-bar region)))
    s))

(defn song-summary
  "\"24 bars, 50.0 s\" for a song at the current BPM plus tail seconds; with a
   loop-region range (SMP1) \"bars 8–15 of 32, 16.0 s\"."
  ([s tail] (song-summary s tail nil))
  ([s tail region]
   (str (if region
          (str "bars " (:from-bar region) "–" (dec (:to-bar region)) " of " (song/song-length s))
          (str (song/song-length s) " bars"))
        ", "
        (secs-str (+ (song/song-duration-secs (region-song s region) (audio/get-bpm)) tail)) " s")))

(defn- file-part [x]
  (str/replace (name x) #"[^A-Za-z0-9._-]" "_"))

(defn song-filename
  "SMP1. WAV name of a song export: repulse-song-<n>bars.wav for the whole song,
   repulse-song-b-c.wav when :from and :to are both section names, else
   repulse-song-bars8-16.wav (from bar, exclusive to bar)."
  [s region]
  (cond
    (nil? region)
    (str "repulse-song-" (song/song-length s) "bars.wav")

    (and (keyword? (:from region)) (keyword? (:to region)))
    (str "repulse-song-" (file-part (:from region)) "-" (file-part (:to region)) ".wav")

    :else
    (str "repulse-song-bars" (:from-bar region) "-" (:to-bar region) ".wav")))

(defn capture-song!
  "Replay song buffer {:tracks :song} once from bar 0 (as :end :stop) and
   capture the master output in real time. With :region (SMP1) only bars
   from-bar … to-bar−1 are played and captured.
   Resolves with {:left :right :sample-rate :frames :late}.
   The one-argument form captures the last activated song buffer."
  ([opts] (capture-song! @song-buffer opts))
  ([buffer {:keys [tail region]}]
   (-> (audio/recorder-ready)
       (.then (fn [node]
                (cond
                  (nil? node)   (throw (ex-info "(export :song) needs AudioWorklet support for real-time capture" {}))
                  (nil? buffer) (throw (ex-info "no song" {}))
                  :else (do (replay-buffer! buffer (or (:from-bar region) 0)
                                            (cond-> {:end :stop}
                                              region (assoc :to-bar (:to-bar region))))
                            (audio/capture! {:tail tail}))))))))

(defn synthetic-song-buffer
  "E9: a one-section song that plays cycles 0…n−1 of tracks once, so the
   real-time capture can stand in for an offline (export n)."
  [tracks n]
  (let [kws (mapv first tracks)]
    {:tracks (vec tracks)
     :song   (song/make-song [(song/make-section :export n kws)] {:end :stop} kws nil)}))

(defn cycles-label
  "\"all tracks\" or \":kick\" for an (export n) / (export :track) job."
  [track]
  (if track (str ":" (name track)) "all tracks"))

(defn cycles-filename [track n]
  (str "repulse-" (if track (name track) "all") "-" n "cycles.wav"))

(defn fallback-notice [reason]
  (str "offline render unavailable (" reason ") — capturing in real time instead…"))

(defn- export-tracks
  "Tracks of an (export n) / (export :track) job, after activation."
  [track]
  (let [all (:tracks @audio/scheduler-state)]
    (if track
      (select-keys all [track])
      all)))

(defn stem-tracks
  "K2. The tracks of song s that are listed in at least one section, in song
   track order — a track used in no section would be pure silence."
  [s]
  (let [used (set (mapcat :tracks (:sections s)))]
    (filterv used (:tracks s))))

(defn stem-filenames
  "K1. [kw …] → [\"repulse-<track>.wav\" …]; characters outside [A-Za-z0-9._-]
   become `_`, names that collide get -2, -3, … appended."
  [track-kws]
  (:names
   (reduce (fn [{:keys [seen names]} kw]
             (let [base (str/replace (name kw) #"[^A-Za-z0-9._-]" "_")
                   k    (inc (get seen base 0))]
               {:seen  (assoc seen base k)
                :names (conj names (str "repulse-" base (when (> k 1) (str "-" k)) ".wav"))}))
           {:seen {} :names []}
           track-kws)))

(defn- download! [{:keys [left right sample-rate]} filename]
  (wav/download-wav! (wav/encode-wav-16 left right sample-rate) filename))

(defn- with-loudness
  "MST1: export message + the loudness of the rendered mix. It is measured
   before the 16-bit encoding, so with (master :limiter false) a true peak above
   0 shows by how much the file clips."
  [msg {:keys [left right sample-rate]}]
  (str msg " · " (loudness/summary-text [left right] sample-rate)))

(defn- export-job
  "→ {:job offline-render job :filename str :done str :capture f} for a
   pending export (nil job when there is nothing to render)."
  [{:keys [kind n track tail region]}]
  (let [cd (:cycle-dur @audio/scheduler-state)]
    (case kind
      :cycles
      (let [tracks (export-tracks track)]
        {:job      (when (seq tracks)
                     {:kind :cycles :tracks tracks :n n :cycle-dur cd})
         :filename (cycles-filename track n)
         :done     (str "exported " (cycles-label track) " — " n " cycles")
         :capture  #(capture-song! (synthetic-song-buffer tracks n) {:tail 0})})

      :song
      (let [buf @song-buffer
            s   (:song buf)]
        {:job      (when s
                     (cond-> {:kind :song :tracks (into {} (:tracks buf)) :song s
                              :tail tail :cycle-dur cd}
                       region (assoc :from-bar (:from-bar region) :to-bar (:to-bar region))))
         :filename (when s (song-filename s region))
         :done     (str "exported song — " (when s (song-summary s tail region)))
         :capture  #(capture-song! buf {:tail tail :region region})}))))

(defn- stems-job
  "→ {:job offline-render base job :kws [kw …] :done str} for a pending :stems
   export. A song without a cycle count renders the song (K3); otherwise n
   cycles (default 4) of every active track, sorted by name."
  [{:keys [n tail]}]
  (let [cd  (:cycle-dur @audio/scheduler-state)
        buf @song-buffer
        s   (:song buf)]
    (if (and s (nil? n))
      (let [kws (stem-tracks s)]
        {:job  {:kind :song :tracks (into {} (:tracks buf)) :song s :tail tail :cycle-dur cd}
         :kws  kws
         :done (str "exported " (count kws) " stems — " (song-summary s tail))})
      (let [tracks (export-tracks nil)
            kws    (vec (sort (keys tracks)))
            n'     (or n 4)]
        {:job  {:kind :cycles :tracks tracks :n n' :cycle-dur cd}
         :kws  kws
         :done (str "exported " (count kws) " stems — " n' " cycles")}))))

(defn- report-failure! [out e]
  (cond
    (:cancelled (ex-data e)) (out "export cancelled" :idle)
    :else (do (js/console.error "[REPuLse] export failed:" e)
              (out (str "Error: export failed — " (ex-message e)) :error))))

(def stems-too-large-error
  "Error: stems too large for one zip (over 4 GB) — export fewer bars or tracks")

(defn- render-stems!
  "Render the stems one after the other (K7) → Promise<[ArrayBuffer …]> (WAVs)."
  [out job kws]
  (let [total (count kws)]
    (reduce
     (fn [p [i kw]]
       (.then p
              (fn [wavs]
                (out (str "rendering stem " (inc i) "/" total " — :" (name kw) "…") :idle)
                (-> (offline-render/render! (assoc job :stem kw :master? false))
                    (.then (fn [{:keys [left right sample-rate]}]
                             (conj wavs (wav/encode-wav-16 left right sample-rate))))))))
     (js/Promise.resolve [])
     (map-indexed vector kws))))

(defn- start-stems!
  "(export :stems …) — one WAV per track in repulse-stems.zip. Offline only (K4)."
  [{:keys [set-output!] :as pending}]
  (let [out (or set-output! (fn [_ _]))
        {:keys [job kws done]} (stems-job pending)]
    (cond
      (empty? kws)
      (out "Error: no active tracks to export" :error)

      @export-running?
      (out "Error: an export is already running — (stop) cancels it" :error)

      :else
      (let [sr     (.-sampleRate ^js (audio/get-ctx))
            size   (* 4 (offline-render/job-frames job sr))
            names  (stem-filenames kws)]
        (if (> (zip/zip-size (map (fn [nm] {:name nm :size (+ 44 size)}) names))
               zip/max-zip-bytes)
          (out stems-too-large-error :error)
          (do
            (reset! export-running? true)
            (-> (render-stems! out job kws)
                (.then (fn [wavs]
                         (download/download-parts!
                          (zip/zip-parts (map (fn [nm w] {:name nm :data (js/Uint8Array. w)})
                                              names wavs))
                          "application/zip" "repulse-stems.zip")
                         (out (str done " (offline)") :success)))
                (.catch (fn [e]
                          (if (:fallback (ex-data e))
                            (out (str "Error: stems need the offline renderer — " (ex-message e))
                                 :error)
                            (report-failure! out e))))
                (.finally (fn [] (reset! export-running? false))))))))))

(defn- start-wav-export!
  "Offline render (or real-time capture) of one WAV."
  [{:keys [kind realtime? set-output!] :as pending}]
  (let [out (or set-output! (fn [_ _]))
        {:keys [job filename done capture]} (export-job pending)
        run-capture (fn []
                      (-> (capture)
                          (.then (fn [res]
                                   (download! res filename)
                                   (out (with-loudness (if (= kind :song) done (str done " (real time)")) res)
                                        :success)))))]
    (cond
      (nil? job)
      (out (if (= kind :song)
             "Error: no song — evaluate a buffer that ends with (song …) first"
             "Error: no active tracks to export")
           :error)

      @export-running?
      (out "Error: an export is already running — (stop) cancels it" :error)

      :else
      (do
        (reset! export-running? true)
        (-> (if realtime?
              (run-capture)
              (-> (offline-render/render! job)
                  (.then (fn [res]
                           (download! res filename)
                           (out (with-loudness (str done " (offline)") res) :success)))
                  (.catch (fn [e]
                            (if (:fallback (ex-data e))
                              (do (js/console.warn "[REPuLse] offline export unavailable:" (ex-message e))
                                  (out (fallback-notice (ex-message e)) :idle)
                                  (run-capture))
                              (throw e))))))
            (.catch (fn [e] (report-failure! out e)))
            (.finally (fn [] (reset! export-running? false))))))))

(defn start-export!
  "Run a pending export after the buffer has evaluated (E5): render offline
   (or capture in real time for (export :song :realtime) and as the fallback)
   and download the WAV. (export :stems …) renders one WAV per track into a zip."
  [{:keys [kind] :as pending}]
  (if (= :stems kind)
    (start-stems! pending)
    (start-wav-export! pending)))

(defn hot-swap-def
  "Legacy :_ hot-swap candidate: the one pattern that this evaluation bound
   with def, else nil. defs-before / defs-after are the *defs* maps before and
   after the evaluation; a def counts only if its value is not identical? to
   the earlier one, so stale defs from earlier evaluations (e.g. a previous
   buffer) never replace the playing pattern, and command-bar input such as
   (slider 0.7 0 1) that defines nothing swaps nothing."
  [defs-before defs-after]
  (let [fresh (for [[k v] defs-after
                    :when (and (core/pattern? v)
                               (not (identical? v (get defs-before k))))]
                v)]
    (when (= 1 (count fresh))
      (first fresh))))

(defn activate-buffer!
  "Called after every successful evaluation. Starts the collected tracks (under
   the song, if any), then applies (play-from …) and (export :song).
   Returns the declared tracks [[kw {:mute? :solo?}] …] in buffer order
   (Phase WS5: the evaluation reconciles the scheduler against them)."
  [{:keys [set-playing!] :as cbs}]
  (let [tracks    @pending-tracks
        flags     @pending-track-flags
        s         @pending-song
        play-from @pending-play-from
        export    @pending-export]
    (reset-pending!)
    (when (or (seq tracks) s)
      (reset! activation-cbs cbs)
      (if s
        (audio/set-song! s {:start-bar play-from})
        (audio/clear-song!))
      (play-tracks! tracks cbs)
      (when (and (seq tracks) set-playing!) (set-playing! true))
      (reset! song-buffer (when s {:tracks tracks :song s})))
    (when (some? play-from)
      (apply-play-from! play-from (some? s)))
    (when export
      (start-export! export))
    (mapv (fn [[k _]] [k (get flags k {:mute? false :solo? false})]) tracks)))
