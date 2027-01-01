(ns repulse.audio.graph
  "Audio graph state: AudioContext, worklet and recorder nodes, the master chain, per-track routing nodes, meter slots and offline graphs (EXP1). Part of repulse.audio (QA7 split)."
  (:require [clojure.string :as str]))

;; Web Audio API scheduler
;; Based on Chris Wilson's "A Tale of Two Clocks"

;; Set js/globalThis.__REPULSE_DEBUG__ = true (before page load) to enable verbose logging.
(def debug? (boolean (.-__REPULSE_DEBUG__ js/globalThis)))

;; QA3 A7: defonce — a hot reload must not create a second AudioContext.
(defonce ctx (atom nil))

;; AudioWorklet node — nil until loaded
(defonce worklet-node (atom nil))
(defonce worklet-ready? (atom false))

;; Master signal chain:
;;   sources → master-gain → [global FX…] → master-tap → output stage
;;     → [recorder] → analyser → monitor gain → destination
;; master-tap is a permanent pass-through GainNode marking the end of the master
;; FX chain. Everything after it is wired by repulse.audio.output (Phase MST1);
;; the recorder (SONG1 real-time export) records the output stage's result.
(defonce master-gain   (atom nil))
(defonce master-tap    (atom nil))
(defonce analyser-node (atom nil))

;; Recorder AudioWorkletNode ("repulse-recorder") — nil until loaded or when
;; AudioWorklet is unsupported. recorder-ready resolves to the node or nil.
(defonce recorder-node (atom nil))
(defonce recorder-ready-promise (atom nil))

;; Per-track audio routing: keyword → {:gain-node GainNode :fx-chain [...]
;;                                    :tap GainNode :analyser AnalyserNode}
;; Phase VIZ1: JS voices of a track enter through :tap (unity gain), which
;; feeds the track's first FX input (else master-gain) and, on the side, the
;; track's AnalyserNode (a dead end). WASM voices are metered in the engine.
(defonce track-nodes (atom {}))

;; Phase VIZ1: track → WASM meter slot 0–15, or -1 when all 16 are taken.
(def n-meter-slots 16)
(def meter-len 2048)
(defonce meter-slots (atom {}))

(def ^:private public-base-url
  (let [document (.-document js/globalThis)
        script-src (some-> document .-currentScript .-src)]
    (.-href
     (cond
       ;; app build (/js/main.js) and TEST1 harness build (/test-js/main.js)
       ;; both live one level below app/public
       (and script-src (or (str/includes? script-src "/js/")
                           (str/includes? script-src "/test-js/")))
       (js/URL. "../" script-src)

       script-src
       (js/URL. "./" script-src)

       document
       (js/URL. "./" (.-baseURI document))

       :else
       (js/URL. "./" "http://localhost/")))))

(defn public-url [path]
  (.-href (js/URL. path public-base-url)))

(defn build-master-chain!
  "Create master-gain → master-tap and the analyser; repulse.audio.output/build!
   adds the output stage between them and connects the destination."
  [ac]
  (let [gain (doto (.createGain ac)
               (-> .-gain (.setValueAtTime 1.0 (.-currentTime ac))))
        tap  (doto (.createGain ac)
               (-> .-gain (.setValueAtTime 1.0 (.-currentTime ac))))
        anl  (doto (.createAnalyser ac)
               (aset "fftSize" 2048)
               (aset "smoothingTimeConstant" 0.8))]
    (.connect gain tap)
    (reset! master-gain gain)
    (reset! master-tap tap)
    (reset! analyser-node anl)))


;;; Per-track routing helpers

(defn assign-meter-slot
  "Pure. slots {track slot}: the lowest free slot 0..n for track (its current
   one if it has one), or -1 when all are taken."
  [slots track n]
  (or (get slots track)
      (let [used (set (vals slots))]
        (or (first (remove used (range n))) -1))))

(defn ensure-meter-slot! [track-name]
  (when track-name
    (swap! meter-slots (fn [m] (assoc m track-name
                                      (assign-meter-slot m track-name n-meter-slots))))))

(defn free-meter-slot! [track-name]
  (swap! meter-slots dissoc track-name))

(defn ensure-track-node!
  "Create a GainNode, a VIZ1 tap and its AnalyserNode for a track if they
   don't exist; connect the gain and the tap to masterGain."
  [ac track-name]
  (when (and track-name (not (get @track-nodes track-name)))
    (let [now  (.-currentTime ac)
          gain (doto (.createGain ac)
                 (-> .-gain (.setValueAtTime 1.0 now)))
          tap  (doto (.createGain ac)
                 (-> .-gain (.setValueAtTime 1.0 now)))
          anl  (doto (.createAnalyser ac)
                 (aset "fftSize" meter-len)
                 (aset "smoothingTimeConstant" 0))]
      (.connect gain @master-gain)
      (.connect tap anl)
      (.connect tap @master-gain)
      (swap! track-nodes assoc track-name {:gain-node gain :fx-chain []
                                           :tap tap :analyser anl}))))

(defn disconnect-track-node! [{:keys [gain-node tap analyser]}]
  (doseq [n [gain-node tap analyser] :when n]
    (try (.disconnect n) (catch :default _))))

;;; Offline graphs (Phase EXP1)
;; OfflineAudioContext → {:master-gain node :worklet-node node :track-dests {kw node}}
;; registered by repulse.offline-render. An OfflineAudioContext WITHOUT a
;; registered graph keeps the JS-only path (TEST1 harness, backend "offline-js").
(defonce ^:private offline-graphs
  (when (exists? js/WeakMap) (js/WeakMap.)))

(defn register-offline-graph!
  "Register the offline graph of an OfflineAudioContext so play-event routes and
   dispatches exactly like the real-time graph (decision E2)."
  [ac graph]
  (.set offline-graphs ac graph)
  ac)

(defn offline-context? [ac]
  (and (exists? js/OfflineAudioContext) (instance? js/OfflineAudioContext ac)))

(defn offline-graph [ac]
  (when (offline-context? ac) (.get offline-graphs ac)))

(defn output-for-track
  "Returns the AudioNode that a source should connect to for the given track.
   Falls back to masterGain (or destination for an unregistered offline
   context) when track-name is nil. A registered offline graph mirrors the
   real-time routing: first track-FX input, else the offline master gain."
  [ac track-name]
  (if-let [g (offline-graph ac)]
    (get-in g [:track-dests track-name] (:master-gain g))
    (if (and track-name (not (offline-context? ac)))
      (if-let [tn (get @track-nodes track-name)]
        (if-let [first-fx (first (:fx-chain tn))]
          (:input first-fx)
          @master-gain)
        ;; track-name given but no node yet — fallback
        (or @master-gain (.-destination ac)))
      ;; no track-name or unregistered offline render
      (if (offline-context? ac)
        (.-destination ac)
        (or @master-gain (.-destination ac))))))

(defn track-tap
  "Phase VIZ1: where a JS voice of track-name connects — the track's tap
   (which forwards to dest) in the real-time graph, else dest itself."
  [ac track-name dest]
  (or (when (and track-name (not (offline-context? ac)))
        (get-in @track-nodes [track-name :tap]))
      dest))

(defn meter-slot-for
  "Phase VIZ1: the WASM meter slot of track-name in the real-time graph, or nil."
  [ac track-name]
  (when (and track-name (not (offline-context? ac)))
    (let [s (get @meter-slots track-name)]
      (when (and s (>= s 0)) s))))
