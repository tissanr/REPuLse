(ns repulse.audio.loudness-meter
  "Phase MST1 D — the live loudness meter: a silent AudioWorklet tap on the
   analyser (after the output stage, before the volume) posts one energy and
   true-peak value per 100 ms; this namespace keeps the window behind the
   status-head readout. Loaded only when a readout is enabled."
  (:require [repulse.audio.graph :as graph]
            [repulse.audio.scheduler :as scheduler]
            [repulse.loudness :as loudness]))

(def ^:private over-hold-hops "An over is shown for 1 s." 10)
(def OVER-DBTP -1.0)

(def ^:private empty-window {:hops [] :peaks []})

(defonce ^:private window (atom empty-window))
(defonce ^:private histogram (loudness/block-histogram))
(defonce ^:private on-update (atom nil))    ; (fn [readout-or-nil])
(defonce ^:private meter-node (atom nil))

(defn push-hop
  "Pure. Window + one hop {energy, linear true peak}, keeping the last 3 s."
  [{:keys [hops peaks]} z tp]
  (let [keep-last (fn [v x] (let [v (conj v x)
                                  c (count v)]
                              (if (> c loudness/short-term-hops) (vec (rest v)) v)))]
    {:hops (keep-last hops z) :peaks (keep-last peaks tp)}))

(defn readout
  "Pure. {:short LUFS :tp dBTP :over? bool} of a window; nil when it is empty.
   Loudness and true peak cover the last 3 s, :over? the last second."
  [{:keys [hops peaks]}]
  (when (seq hops)
    {:short (loudness/short-term-lufs hops)
     :tp    (loudness/amp->db (reduce max peaks))
     :over? (> (loudness/amp->db (reduce max (take-last over-hold-hops peaks))) OVER-DBTP)}))

(defn reset-integrated!
  "Start the integrated loudness over (every successful evaluation)."
  []
  (loudness/clear-histogram! histogram))

(defn integrated
  "Integrated LUFS since the last evaluation or start of playback."
  []
  (loudness/histogram-lufs histogram))

(defn- on-hop! [^js e]
  (let [^js d (.-data e)]
    (if (scheduler/playing?)
      (let [{:keys [hops] :as w} (swap! window push-hop (.-z d) (.-tp d))]
        (when (>= (count hops) loudness/momentary-hops)
          (loudness/add-block! histogram
                               (/ (reduce + (take-last loudness/momentary-hops hops))
                                  loudness/momentary-hops)))
        (when-let [f @on-update] (f (readout w))))
      (when (seq (:hops @window))
        (reset! window empty-window)
        (reset-integrated!)
        (when-let [f @on-update] (f nil))))))

(defn attach!
  "Tap the analyser of the live graph. No-op without a readout, or twice."
  []
  (when-let [^js ac (and @on-update (nil? @meter-node) @graph/ctx)]
    (when-let [^js worklet (.-audioWorklet ac)]
      (reset! meter-node :loading)
      (-> (.addModule worklet (graph/public-url "worklets/loudness-meter-processor.js"))
          (.then (fn []
                   (let [node (js/AudioWorkletNode.
                               ac "repulse-loudness-meter"
                               #js {:numberOfInputs   1
                                    :numberOfOutputs  0
                                    :channelCount     2
                                    :channelCountMode "explicit"
                                    :processorOptions
                                    #js {:stages (clj->js (loudness/k-weighting (.-sampleRate ac)))
                                         :fir    loudness/tp-filter}})]
                     (set! (.. node -port -onmessage) on-hop!)
                     (.connect ^js @graph/analyser-node node)
                     (reset! meter-node node))))
          (.catch (fn [e]
                    (js/console.warn "[REPuLse] loudness meter unavailable" e)))))))

(defn enable!
  "Show the meter: f is called ~10×/s with the readout while playing, and once
   with nil when playback has stopped."
  [f]
  (reset! on-update f)
  (attach!))
