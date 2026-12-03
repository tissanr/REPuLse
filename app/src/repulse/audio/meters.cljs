(ns repulse.audio.meters
  "Heard clock and per-track meters (VIZ1). Part of repulse.audio (QA7 split)."
  (:require [repulse.audio-clock :as clock]
            [repulse.tempo :as tempo]
            [repulse.audio.graph :refer [ctx meter-len meter-slots n-meter-slots track-nodes worklet-node worklet-ready?]]
            [repulse.audio.scheduler :refer [scheduler-state]]))

;;; Heard clock & per-track meters (Phase VIZ1)

(defonce ^:private last-heard (atom nil))

(defn- output-latency-s [^js ac]
  (clock/latency-s {:output-latency (.-outputLatency ac)
                    :base-latency   (.-baseLatency ac)}))

(defn heard-cycle-pos
  "Phase VIZ1: the float cycle position the listener hears now —
   tempo/cycle-at-time at currentTime minus the output latency. While stopped
   it stays at the last heard position (nil before the first play)."
  []
  (let [state @scheduler-state
        ac    @ctx]
    (if (and (:playing? state) ac)
      (let [c (max 0 (tempo/cycle-at-time state (- (.-currentTime ac) (output-latency-s ac))))]
        (reset! last-heard c)
        c)
      @last-heard)))

;; Ping-pong meter buffers: :latest holds the last snapshot from the worklet
;; (rings, peaks, RMS — engine.rs meter_snapshot layout), :spare is sent with the
;; next request. One request is in flight at a time.
(def ^:private meter-snapshot-len (+ (* n-meter-slots meter-len) (* 2 n-meter-slots)))
(defonce ^:private meter-bufs
  (atom {:latest nil :spare nil :in-flight? false :at 0}))

(defn on-meter-buffer! [^js buf]
  (when buf
    (swap! meter-bufs (fn [{:keys [latest] :as m}]
                        (assoc m :latest buf :spare (or latest (:spare m)) :in-flight? false)))))

(defn request-meters!
  "Phase VIZ1: ask the worklet for a meter snapshot, at most ~30×/s and only
   one at a time. Call while an audio view (scope, spectrum, level) is visible."
  []
  (when-let [^js node (and @worklet-ready? @worklet-node)]
    (let [now (.now js/performance)
          {:keys [in-flight? at spare latest]} @meter-bufs]
      (when (or (not in-flight?) (> (- now at) 1000)) ; a lost reply never blocks
        (when (>= (- now at) 33)
          (let [buf (or spare (js/Float32Array. meter-snapshot-len))]
            (swap! meter-bufs assoc :spare nil :in-flight? true :at now
                   :latest (or latest (js/Float32Array. meter-snapshot-len)))
            (.. node -port (postMessage #js {:type "meter-req" :buf buf} #js [(.-buffer buf)]))))))))

;; Per-track scratch buffers for track-audio: {track {:out f32 :tap f32}}
(defonce ^:private audio-scratch (atom {}))

(defn- scratch [track-name]
  (or (get @audio-scratch track-name)
      (let [b {:out (js/Float32Array. meter-len) :tap (js/Float32Array. meter-len)}]
        (swap! audio-scratch assoc track-name b)
        b)))

(defn track-audio
  "Phase VIZ1: a track's own audio right now — {:samples Float32Array(2048)
   :peak :rms :slot} — the sum of its JS tap (AnalyserNode) and its WASM meter
   ring. The two sources are not sample-aligned (a track almost always plays
   one kind of voice). :slot -1 = no WASM meter (more than 16 tracks). The
   samples buffer is reused between calls."
  [track-name]
  (let [{:keys [out tap]} (scratch track-name)
        ^js anl (get-in @track-nodes [track-name :analyser])
        slot    (get @meter-slots track-name)
        ^js lat (:latest @meter-bufs)
        ring?   (and lat slot (>= slot 0))
        ring-pk (if ring? (aget lat (+ (* n-meter-slots meter-len) slot)) 0)]
    (if anl
      (.getFloatTimeDomainData anl tap)
      (.fill tap 0))
    (let [base (if ring? (* slot meter-len) 0)]
      (loop [i 0 sq 0.0 pk 0.0]
        (if (< i meter-len)
          (let [v (+ (aget tap i) (if ring? (aget lat (+ base i)) 0))]
            (aset out i v)
            (recur (inc i) (+ sq (* v v)) (max pk (Math/abs v))))
          {:samples out
           :rms     (Math/sqrt (/ sq meter-len))
           :peak    (max pk ring-pk)
           :slot    (or slot -1)})))))
