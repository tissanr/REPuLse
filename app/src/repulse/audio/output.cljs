(ns repulse.audio.output
  "Phase MST1 — the fixed output stage after the master FX chain:

     master-tap → out-gain (make-up) → out-limiter (true peak, −1 dBTP)
       → [recorder] → analyser → monitor-gain (volume) → destination

   The stage brings a typical patch to about −14 LUFS. (master :gain db)
   moves the level into the limiter, (master :limiter false) switches make-up
   and limiter off, (volume db) is the listener's own level: it sits after the
   recorder and the meter, so neither an export nor the readout sees it.
   Until the limiter worklet has loaded the stage runs at unity gain, so
   nothing is boosted without the limiter behind it."
  (:require [repulse.audio.graph :as graph]))

(def DEFAULT-MAKEUP-DB
  "Make-up gain into the limiter; brings the reference mix R1 of the MST1 spec
   to −14.7 LUFS — the least limiting that is safely inside −14 ±1."
  9)

(def GAIN-MIN -24)
(def GAIN-MAX 12)
(def VOLUME-MIN -60)
(def VOLUME-MAX 0)

(def default-opts {:gain-db 0 :limiter? true})

;; What the last evaluation's (master …) asked for.
(defonce opts (atom default-opts))

(defonce out-gain     (atom nil))
(defonce out-limiter  (atom nil))   ; AudioWorkletNode, nil until loaded
(defonce monitor-gain (atom nil))

;;; Pure

(defn db->gain [db] (Math/pow 10 (/ db 20)))

(defn clamp [lo hi x] (max lo (min hi x)))

(defn db-label
  "\"3\", \"-6\", \"-12.5\" — at most one decimal, for returned text."
  [db]
  (let [r (/ (Math/round (* 10 db)) 10)]
    (str (if (zero? r) 0 r))))

(defn stage-gain-db
  "Gain (dB) of out-gain: the user's gain on top of the make-up, relative to
   unity when the limiter is off, and always 0 while the limiter is wanted but
   not loaded."
  [{:keys [gain-db limiter?]} limiter-loaded?]
  (cond
    (not limiter?)  gain-db
    limiter-loaded? (+ DEFAULT-MAKEUP-DB gain-db)
    :else           0))

(defn limiter-latency-frames
  "Delay of output-limiter-processor.js (its D) at sample rate sr."
  [sr]
  (+ (max 1 (Math/round (* 0.005 sr))) 10))

;;; Live graph

(defn- limiter-active? []
  (boolean (and (:limiter? @opts) @out-limiter)))

(defn latency-frames
  "Frames the live output stage delays the mix by right now."
  [sr]
  (if (limiter-active?) (limiter-latency-frames sr) 0))

(defn- set-param!
  "Set an AudioParam now, or over a short click-free ramp."
  [^js ac ^js param v ramp?]
  (let [now (.-currentTime ac)]
    (.cancelScheduledValues param 0)
    (if ramp?
      (do (.setValueAtTime param (.-value param) now)
          (.linearRampToValueAtTime param v (+ now 0.02)))
      (.setValueAtTime param v now))))

(defn- apply-gain! [ramp?]
  (when-let [^js g @out-gain]
    (set-param! (.-context g) (.-gain g)
                (db->gain (stage-gain-db @opts (some? @out-limiter))) ramp?)))

(defn rewire!
  "Reconnect master-tap → out-gain → [out-limiter] → [recorder] → analyser from
   the nodes that exist now. The limiter and the recorder load independently."
  []
  (let [nodes [@graph/master-tap @out-gain
               (when (limiter-active?) @out-limiter)
               @graph/recorder-node @graph/analyser-node]]
    (doseq [^js n [@graph/master-tap @out-gain @out-limiter @graph/recorder-node] :when n]
      (.disconnect n))
    (doseq [[^js a b] (partition 2 1 (remove nil? nodes))]
      (.connect a b))))

(defn set-opts!
  "Apply the options of (master …): {:gain-db n :limiter? bool}."
  [new-opts]
  (let [old @opts]
    (when (not= old new-opts)
      (reset! opts new-opts)
      (when @out-gain
        (let [toggled? (not= (:limiter? old) (:limiter? new-opts))]
          ;; A toggle changes make-up and limiter together: no ramp, or the
          ;; boosted signal would pass without the limiter for its length.
          (apply-gain! (not toggled?))
          (when toggled? (rewire!)))))))

(defn load-limiter!
  "Add the limiter module to ac (live or offline). → Promise of a new node, or
   nil when it can't be loaded."
  [^js ac]
  (if-let [^js worklet (.-audioWorklet ac)]
    (-> (.addModule worklet (graph/public-url "worklets/output-limiter-processor.js"))
        (.then (fn [_]
                 (js/AudioWorkletNode. ac "repulse-output-limiter"
                                       #js {:numberOfInputs     1
                                            :numberOfOutputs    1
                                            :outputChannelCount #js [2]
                                            :channelCount       2
                                            :channelCountMode   "explicit"})))
        (.catch (fn [e]
                  (js/console.warn "[REPuLse] output limiter unavailable — no make-up gain" e)
                  nil)))
    (js/Promise.resolve nil)))

;;; Volume — a per-browser listener setting (Q3), never part of the project

(def ^:private volume-key "repulse-volume-db")

(defn- stored-volume []
  (let [v (try (js/parseFloat (.getItem js/localStorage volume-key))
               (catch :default _ js/NaN))]
    (if (js/isNaN v) VOLUME-MAX (clamp VOLUME-MIN VOLUME-MAX v))))

(defonce ^:private volume-db (atom nil))

(defn volume "Current monitor volume in dB." []
  (or @volume-db (reset! volume-db (stored-volume))))

(defn set-volume!
  "Set and store the monitor volume; out-of-range values are clamped. → dB."
  [db]
  (let [v (clamp VOLUME-MIN VOLUME-MAX db)]
    (reset! volume-db v)
    (try (.setItem js/localStorage volume-key (str v)) (catch :default _ nil))
    (when-let [^js g @monitor-gain]
      (set-param! (.-context g) (.-gain g) (db->gain v) true))
    v))

(defn build!
  "Insert the stage into a freshly built master chain and load the limiter."
  [^js ac]
  (let [g (.createGain ac)
        m (.createGain ac)
        ^js anl @graph/analyser-node]
    (reset! out-gain g)
    (reset! out-limiter nil)
    (reset! monitor-gain m)
    (set-param! ac (.-gain m) (db->gain (volume)) false)
    (apply-gain! false)
    (.connect anl m)
    (.connect m (.-destination ac))
    (rewire!)
    (-> (load-limiter! ac)
        (.then (fn [node]
                 (when node
                   (reset! out-limiter node)
                   (rewire!)
                   (apply-gain! false)))))))

;;; Offline graph

(defn offline-stage!
  "Build the stage in an OfflineAudioContext in front of its destination, from
   the current (master …) options. → Promise<{:input node :latency frames}>."
  [^js offline]
  (let [^js g (.createGain offline)
        wire (fn [^js limiter]
               (set! (.. g -gain -value) (db->gain (stage-gain-db @opts (some? limiter))))
               (if limiter
                 (do (.connect g limiter)
                     (.connect limiter (.-destination offline)))
                 (.connect g (.-destination offline)))
               {:input   g
                :latency (if limiter (limiter-latency-frames (.-sampleRate offline)) 0)})]
    (if (:limiter? @opts)
      (.then (load-limiter! offline) wire)
      (js/Promise.resolve (wire nil)))))
