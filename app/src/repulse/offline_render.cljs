(ns repulse.offline-render
  "Phase EXP1 — faster-than-real-time export that sounds like playback.
   Builds an OfflineAudioContext graph that mirrors the real-time graph
   (master gain → global FX chain → output stage → destination; per-track FX →
   master gain),
   loads the WASM worklet into it, schedules the export's events through the
   shared audio/play-event dispatch and renders. No DOM, no WAV encoding."
  (:require [repulse.audio :as audio]
            [repulse.audio.output :as output]
            [repulse.fx :as fx]
            [repulse.bus :as bus]
            [repulse.core :as core]
            [repulse.song :as song]
            [repulse.voices :as voices]))

;; Silent pre-roll trimmed from the result, so parameter glides (filter
;; setTargetAtTime, cab ramps) settle before bar 0 (decision E4).
(def pre-roll-secs 0.25)

(def ^:private ready-timeout-ms 5000)

(defn- fallback-error
  "Rejection value that makes the export fall back to real-time capture."
  [reason]
  (ex-info reason {:fallback true :reason reason}))

(defn- plugin-failure [plugin-name reason]
  (str "plugin \"" plugin-name "\" can't be rebuilt offline (" reason ")"))

;;; ── Pure planning ──────────────────────────────────────────────────────

(defn- plugin-type [^js p]
  (when p (.-type p)))

(defn- default-get-params? [^js p]
  (boolean (and p (aget p "__repulseDefaultGetParams"))))

(defn fx-plan
  "Pure. entries — global chain entries ({:name :plugin …}); used — set of
   effect names in use (active global entries + names in exported tracks'
   :track-fx). Visual plugins are skipped (they don't change the sound); a used
   plugin whose getParams is the installed default can't be rebuilt (E8).
   → {:build [entry…] :skip [name…] :fail {:plugin name :reason str} or nil}"
  [entries used]
  (reduce (fn [acc {:keys [name plugin] :as entry}]
            (cond
              (= "visual" (plugin-type plugin))
              (update acc :skip conj name)

              (and (contains? used name) (default-get-params? plugin))
              (cond-> acc
                (nil? (:fail acc)) (assoc :fail {:plugin name :reason "no getParams"}))

              :else
              (update acc :build conj entry)))
          {:build [] :skip [] :fail nil}
          entries))

(defn used-effects
  "Names of the effects an export uses: active global chain entries plus every
   effect named in the exported tracks' :track-fx metadata.
   opts {:master? false} (SK1 stems, K5) leaves the global chain out: only the
   track chains count."
  ([entries tracks] (used-effects entries tracks {}))
  ([entries tracks {:keys [master?] :or {master? true}}]
   (into (if master?
           (set (keep #(when (:active? %) (:name %)) entries))
           #{})
         (for [[_ pat] tracks
               {:keys [name]} (:track-fx pat)]
           name))))

(defn fx-plan-reason
  "The fallback reason for a failed plan, or nil."
  [plan]
  (when-let [{:keys [plugin reason]} (:fail plan)]
    (plugin-failure plugin reason)))

(defn job-bars
  "SMP1. [from-bar to-bar) of a :song job: :from-bar / :to-bar when the job is a
   loop-region export, else the whole song."
  [{:keys [from-bar to-bar] s :song}]
  [(or from-bar 0) (or to-bar (song/song-length s))])

(defn job-frames
  "Frames of the rendered result (without pre-roll) for a job at sample rate sr."
  [{:keys [kind n tail cycle-dur] s :song :as job} sr]
  (case kind
    :cycles (audio/export-frames (* n cycle-dur) sr)
    :song   (let [[a b] (job-bars job)]
              (audio/export-frames (+ (song/song-duration-secs (assoc s :total (- b a))
                                                               (/ 240.0 cycle-dur))
                                      (or tail 0))
                                   sr))))

(defn job-events
  "Pure. The export's onsets as [{:track kw :event ev :t secs}] with t relative
   to bar 0 (exports ignore mute, E12).
   :cycles — cycles 0…n−1 of every track; :song — one pass of the song, or
   bars from-bar … to-bar−1 of it (SMP1), with t relative to from-bar. Song-time
   automation and fills are functions of the song bar, so a range renders them
   as if the song had played from bar 0.
   With on-error (fn [track-kw error]), a track whose query throws is left out
   of that cycle and reported; the export goes on (QA1 decision 4)."
  ([job] (job-events job nil))
  ([{:keys [kind tracks n cycle-dur] s :song :as job} on-error]
   (case kind
     :cycles
     (vec
      (for [c         (range n)
            [kw pat]  tracks
            :when     pat
            ev        (let [sp {:start [c 1] :end [(inc c) 1]}]
                        (if on-error
                          (try (vec (core/query-onsets pat sp))
                               (catch :default e (on-error kw e) nil))
                          (core/query-onsets pat sp)))
            :let      [t (* (core/rat->float (:start (:whole ev))) cycle-dur)]
            :when     (>= t 0)]
        {:track kw :event ev :t t}))

     :song
     (let [[a b] (job-bars job)]
       (vec
        (for [bar (range a b)
              {:keys [track event]} (song/song-onsets s tracks #{} bar on-error)]
          {:track track :event event
           :t (* (- (core/rat->float (:start (:whole event))) a) cycle-dur)}))))))

;;; ── Graph building ─────────────────────────────────────────────────────

(defn- offline-host [^js offline sr master]
  #js {:audioCtx     offline
       :sampleRate   sr
       :masterGain   master
       :analyser     nil
       :version      "1.0.0"
       :registerLisp (fn [_ _] nil)})

(defn- build-instance!
  "Instantiate effect-name's registered plugin in the offline context (decision
   2 / E7): fresh instance → init(offline host) → createNodes → validate →
   setTempo(cycle-dur, pre-roll-secs) (FX1, D1: cycle 0 starts after the pre-roll).
   → {:name :plugin :input :output}. Throws a fallback error on failure."
  [effect-name ^js plugin ^js offline host cycle-dur]
  (try
    (let [^js fresh (fx/instantiate-plugin plugin)]
      (when (fn? (.-init fresh)) (.init fresh host))
      (let [^js nodes (fx/validate-effect-nodes! effect-name (.createNodes fresh offline))]
        (fx/call-set-tempo! fresh cycle-dur pre-roll-secs)
        {:name   effect-name
         :plugin fresh
         :input  (.-inputNode nodes)
         :output (.-outputNode nodes)}))
    (catch :default e
      (throw (fallback-error (plugin-failure effect-name (or (ex-message e) (str e))))))))

(defn- replay-global-params!
  "Copy the live state of a global entry onto its offline instance: getParams
   → setParam (decision 2), then the set-param! log (E6), then bypass."
  [{:keys [name plugin bypassed?]} ^js fresh]
  (let [^js live plugin]
    (when (fn? (.-getParams live))
      (let [ps (.getParams live)]
        (when ps
          (doseq [[k v] (js/Object.entries ps)]
            (when (some? v) (.setParam fresh k v))))))
    (doseq [[k v] (get @fx/param-log name)]
      (.setParam fresh k v))
    (when bypassed?
      (.bypass fresh true))))

(defn- wire-chain!
  "Connect from → e1 → … → eN → to (from → to when empty)."
  [^js from instances ^js to]
  (if (empty? instances)
    (.connect from to)
    (do (.connect from (:input (first instances)))
        (doseq [[a b] (partition 2 1 instances)]
          (.connect ^js (:output a) (:input b)))
        (.connect ^js (:output (last instances)) to))))

(defn- build-graph!
  "Build master + global chain + per-track chains in offline, ending in out (the
   input of the MST1 output stage, or the destination).
   master? false (SK1 stems, K5): unity master gain straight to out,
   no global chain; the plan's entries are only used to look track-FX plugins up.
   → {:master node :instances [inst…] :track-dests {kw node}}."
  [^js offline sr plan tracks master? cycle-dur out]
  (let [master   (.createGain offline)
        _        (set! (.. master -gain -value)
                       (if-let [^js mg (and master? @audio/master-gain)]
                         (.. mg -gain -value)
                         1.0))
        host     (offline-host offline sr master)
        global   (if master?
                   (vec (for [{:keys [name plugin] :as entry} (:build plan)]
                          (let [inst (build-instance! name plugin offline host cycle-dur)]
                            (replay-global-params! entry (:plugin inst))
                            inst)))
                   [])
        _        (wire-chain! master global out)
        by-name  (into {} (map (juxt :name :plugin) (:build plan)))
        tracks'  (vec
                  (for [[kw pat] tracks
                        :let [insts (vec
                                     (for [{:keys [name params]} (:track-fx pat)
                                           :let [p (get by-name name)]
                                           :when p]
                                       (let [inst (build-instance! name p offline host cycle-dur)]
                                         ;; same as fx/apply-track-effects!: metadata params only
                                         (doseq [[k v] params]
                                           (.setParam ^js (:plugin inst) k v))
                                         inst)))]
                        :when (seq insts)]
                    (let [gain (.createGain offline)]
                      (wire-chain! gain insts master)
                      [kw insts])))]
    {:master      master
     :instances   (into global (mapcat second tracks'))
     :track-dests (into {} (map (fn [[kw insts]] [kw (:input (first insts))]) tracks'))}))

(defn- await-ready!
  "Promise.all of ready() of every instance that has it, with a 5 s timeout.
   Rejects with a fallback error naming the plugin."
  [instances]
  (let [pending (atom (set (map :name (filter #(fn? (.-ready ^js (:plugin %))) instances))))
        waits   (for [{:keys [name plugin]} instances
                      :when (fn? (.-ready ^js plugin))]
                  (-> (js/Promise.resolve (.ready ^js plugin))
                      (.then (fn [_] (swap! pending disj name) true))
                      (.catch (fn [e]
                                (throw (fallback-error
                                        (plugin-failure name (or (ex-message e) (str e)))))))))
        timeout (js/Promise.
                 (fn [_ reject]
                   (js/setTimeout
                    #(reject (fallback-error
                              (plugin-failure (or (first @pending) "?")
                                              "not ready after 5 s")))
                    ready-timeout-ms)))]
    (js/Promise.race #js [(js/Promise.all (into-array waits)) timeout])))

;;; ── Render ─────────────────────────────────────────────────────────────

(defn- thenable? [x]
  (and (some? x) (fn? (.-then ^js x))))

(defn- precondition-failure
  "Reason the offline path can't run at all, or nil."
  [plan]
  (cond
    (or (not (exists? js/OfflineAudioContext))
        (not (exists? js/AudioWorkletNode)))
    "AudioWorklet unavailable offline"

    (seq (bus/active-buses))
    "buses (bus …) are not rendered offline yet"

    :else (fx-plan-reason plan)))

(defn render!
  "job — {:kind :cycles|:song, :tracks {kw pattern}, :song s (for :song), :n n,
          :tail secs, :cycle-dur cd,
          :from-bar a :to-bar b (SMP1: only bars a … b−1 of the song),
          :stem kw (SK1: play only this track, build only its FX chain),
          :master? false (SK1: no global chain, unity master gain, no output stage)}
   → Promise<{:left Float32Array :right Float32Array :sample-rate sr :frames n}>;
   rejects with (ex-info reason {:fallback true}) when the offline path can't run."
  [{:keys [tracks cycle-dur stem] :as job}]
  (let [master?      (not (false? (:master? job)))
        ;; SK1 stems: only the stem track gets a chain; every track's events
        ;; are still scheduled (K6)
        plan-tracks  (if stem (select-keys tracks [stem]) tracks)
        entries      @fx/chain
        plan         (fx-plan entries (used-effects entries plan-tracks {:master? master?}))]
    (if-let [reason (precondition-failure plan)]
      (js/Promise.reject (fallback-error reason))
      (let [sr      (.-sampleRate ^js (audio/get-ctx))
            pre     (audio/export-frames pre-roll-secs sr)
            frames  (job-frames job sr)
            ;; MST1: room for the output limiter's look-ahead, trimmed below, so a
            ;; mixdown stays sample-aligned with its stems
            stage-frames (if master? (output/limiter-latency-frames sr) 0)
            offline (js/OfflineAudioContext. 2 (+ pre frames stage-frames) sr)
            skip    (volatile! pre)]
        (if (nil? (.-audioWorklet offline))
          (js/Promise.reject (fallback-error "AudioWorklet unavailable offline"))
          (-> (js/Promise.resolve nil)
              (.then (fn [_] (if master?
                               (output/offline-stage! offline)
                               {:input (.-destination offline) :latency 0})))
              (.then (fn [{:keys [input latency]}]
                       (vswap! skip + latency)
                       (build-graph! offline sr plan plan-tracks master? cycle-dur input)))
              (.then
               (fn [{:keys [master instances track-dests]}]
                 (-> (audio/init-offline-worklet! offline master)
                     (.catch (fn [e]
                               (throw (fallback-error
                                       (str "WASM worklet failed to start offline: "
                                            (or (ex-message e) (str e)))))))
                     (.then (fn [node]
                              (-> (await-ready! instances)
                                  (.then (fn [_] {:node node :master master
                                                  :instances instances
                                                  :track-dests track-dests}))))))))
              (.then
               (fn [{:keys [node master instances track-dests]}]
                 (audio/register-offline-graph! offline {:master-gain  master
                                                         :worklet-node node
                                                         :track-dests  track-dests})
                 (let [plugins  (map :plugin instances)
                       tween-st (into {} (for [[kw pat] tracks]
                                           [kw (audio/tween-state-for pat pre-roll-secs)]))
                       ;; Sample voices schedule their source once the buffer is
                       ;; fetched (samples/play! returns that promise): wait for
                       ;; all of them, so no sample is created after rendering starts.
                       pending  (into []
                                      (keep (fn [{:keys [track event t value]}]
                                              (let [t'    (+ pre-roll-secs t)
                                                    w     (:whole event)
                                                    dur   (* (core/rat->float (core/rat- (:end w) (:start w)))
                                                             cycle-dur)
                                                    value (audio/resolve-tweens
                                                           value (get tween-st track)
                                                           t' cycle-dur)
                                                    ret   (when (or (nil? stem) (= track stem))
                                                            (audio/play-event offline t' value track
                                                                                {:dur dur :cycle-dur cycle-dur}))]
                                                (fx/notify-plugins! plugins value t')
                                                (when (thenable? ret)
                                                  (.catch ret (fn [_] nil))))))
                                      ;; SYN6 C4: glide like playback.
                                      (voices/glide-all
                                        (map #(assoc % :value (:value (:event %)))
                                             (job-events job audio/report-query-error!))))]
                   (-> (js/Promise.all (into-array pending))
                       (.then (fn [_] (audio/sync-worklet! node)))))))
              (.then (fn [_] (.startRendering offline)))
              (.then (fn [^js buf]
                       {:left        (.slice (.getChannelData buf 0) @skip (+ @skip frames))
                        :right       (.slice (.getChannelData buf 1) @skip (+ @skip frames))
                        :sample-rate sr
                        :frames      frames}))))))))
