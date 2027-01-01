(ns repulse.audio.input
  "Phase SMP1 — (rec …): record a whole number of cycles from the audio input,
   quantised to the cycle grid (decision D5).
   A second `repulse-recorder` worklet (the unchanged recorder-processor.js) is
   fed by a MediaStreamAudioSourceNode and pulled through a zero-gain node into
   the destination: nothing of the input is audible (no monitoring, no
   feedback) and it never reaches the master bus.
   repulse.audio/rec! wraps record! with the shared AudioContext.
   Exports: input-rec, last-take, record!, denied-message."
  (:require [repulse.samples-local :as sl]))

;; While a take is armed or records: {:name str :cycles n :cycle-dur s
;; :grid-time t-or-nil :tick n}. The status head shows REC <name> k/n from it.
(defonce input-rec (atom nil))

(def denied-message "rec: microphone access was denied")

;; Timing of the last finished take (no PCM) — test/diagnostic only.
(defonce last-take (atom nil))

(defn- rec-error [msg] (ex-info msg {:rec-error true}))

(defn- user-media-error
  "A getUserMedia rejection → the message shown in the output line."
  [^js e]
  (case (some-> e .-name)
    ("NotAllowedError" "SecurityError" "PermissionDeniedError") denied-message
    ("NotFoundError" "DevicesNotFoundError" "OverconstrainedError")
    "rec: no microphone or audio input found"
    (str "rec: could not open the audio input — " (or (some-> e .-message) (str e)))))

(defn- input-latency
  "Seconds the input runs behind the AudioContext clock: baseLatency plus the
   track's reported latency, when the browser knows them."
  [^js ac ^js track]
  (let [base (.-baseLatency ac)
        tl   (when (and track (fn? (.-getSettings track)))
               (.-latency (.getSettings track)))]
    (+ (if (number? base) base 0) (if (number? tl) tl 0))))

(defn- run-take!
  "Record from stream into a new recorder node. Resolves with the take."
  [^js ac ^js stream {:keys [name cycles offset state-fn]}]
  (js/Promise.
   (fn [resolve reject]
     (let [state  (state-fn)
           sr     (.-sampleRate ac)
           track  (first (array-seq (.getAudioTracks stream)))
           lat    (input-latency ac track)
           now    (.-currentTime ac)
           {:keys [grid-time cycle start-frame frames] :as w}
           (sl/rec-window state now cycles lat offset sr)
           src    (.createMediaStreamSource ac stream)
           node   (js/AudioWorkletNode. ac "repulse-recorder"
                                        #js {:numberOfInputs     1
                                             :numberOfOutputs    1
                                             :outputChannelCount #js [2]
                                             :channelCount       2
                                             :channelCountMode   "explicit"})
           mute   (.createGain ac)
           left   (js/Float32Array. frames)
           right  (js/Float32Array. frames)
           timers (atom {})
           cleanup! (fn []
                      (let [{:keys [ticker guard]} @timers]
                        (when ticker (js/clearInterval ticker))
                        (when guard (js/clearTimeout guard)))
                      (set! (.. node -port -onmessage) nil)
                      (try (.disconnect src) (catch :default _ nil))
                      (try (.disconnect node) (catch :default _ nil))
                      (try (.disconnect mute) (catch :default _ nil))
                      (doseq [t (array-seq (.getTracks stream))] (.stop ^js t))
                      (reset! input-rec nil))]
       (set! (.. mute -gain -value) 0)
       (.connect src node)
       (.connect node mute)
       (.connect mute (.-destination ac))
       (set! (.. node -port -onmessage)
             (fn [^js e]
               (let [^js d (.-data e)]
                 (case (.-type d)
                   "chunk" (let [off (.-offset d)
                                 n   (min (.-frames d) (- frames off))]
                             (when (pos? n)
                               (.set left  (.subarray (.-left d) 0 n) off)
                               (.set right (.subarray (.-right d) 0 n) off)))
                   "done"  (do (cleanup!)
                               (reset! last-take (assoc w :name name :sample-rate sr :latency lat
                                                        :late (boolean (.-late d))))
                               (resolve (merge w {:left left :right right :sample-rate sr
                                                  :latency lat :late (boolean (.-late d))})))
                   nil))))
       (reset! input-rec {:name name :cycles cycles :cycle-dur (:cycle-dur state)
                          :grid-time grid-time :cycle cycle :tick 0})
       (.. node -port (postMessage #js {:type        "start"
                                        :startFrame  start-frame
                                        :endFrame    (+ start-frame frames)
                                        :chunkFrames sr}))
       (swap! timers assoc
              :ticker (js/setInterval #(swap! input-rec (fn [r] (when r (update r :tick inc)))) 100)
              ;; the worklet only runs while the context runs: give up 3 s late
              :guard  (js/setTimeout
                       (fn []
                         (cleanup!)
                         (reject (rec-error "rec: the recording did not finish — is audio running?")))
                       (* 1000 (+ (- (/ start-frame sr) now) (/ frames sr) 3))))))))

(defn record!
  "Record `cycles` cycles from the audio input into a take.
   ac       — the running AudioContext; ready — Promise of the master recorder
   node (its module registers the `repulse-recorder` processor);
   opts     — {:name str :cycles n :offset secs :state-fn (fn [] scheduler-state)};
   the state is read when recording starts (after the permission prompt).
   Promise<{:left :right :sample-rate :frames :grid-time :cycle :start-frame
   :latency :late}>; rejects with ex-info {:rec-error true} and a message."
  [^js ac ready {:keys [name] :as opts}]
  (let [^js md (some-> js/globalThis .-navigator .-mediaDevices)]
    (cond
      @input-rec
      (js/Promise.reject (rec-error "rec: a recording is already running"))

      (or (nil? md) (not (fn? (.-getUserMedia md))))
      (js/Promise.reject (rec-error "rec: this browser has no audio input (getUserMedia)"))

      :else
      (do
        (reset! input-rec {:name name :cycles (:cycles opts) :cycle-dur (:cycle-dur ((:state-fn opts)))
                           :grid-time nil :tick 0})
        (-> (js/Promise.resolve (.resume ac))
            (.then (fn [_] ready))
            (.then (fn [node]
                     (when-not node
                       (throw (rec-error "rec: needs AudioWorklet support")))
                     (-> (.getUserMedia md #js {:audio #js {:echoCancellation false
                                                            :noiseSuppression false
                                                            :autoGainControl  false}})
                         (.catch (fn [e] (throw (rec-error (user-media-error e))))))))
            (.then (fn [stream] (run-take! ac stream opts)))
            (.catch (fn [e]
                      (reset! input-rec nil)
                      (throw (if (:rec-error (ex-data e))
                               e
                               (rec-error (str "rec: " (or (ex-message e) (some-> e .-message) (str e)))))))))))))
