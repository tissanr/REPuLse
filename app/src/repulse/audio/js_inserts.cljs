(ns repulse.audio.js-inserts
  "Per-event inserts on the JS path (TL7a, native nodes only) and the deferred disconnect sweep. Part of repulse.audio (QA7 split)."
  (:require [repulse.inserts :as inserts]
            [repulse.audio.graph :refer [offline-context?]]))

;;; Per-event inserts on the JS path (Phase TL7a) — native nodes only, no DSP.

(defonce ^:private curve-cache (atom {}))

(defn cached-curve
  "Shared WaveShaper curve for kind (:shape amount | :crush bits), keyed on the
   value rounded to 3 decimals. Small bounded cache: a signal-driven value would
   otherwise grow it without limit."
  [kind x]
  (let [x' (/ (Math/round (* x 1000)) 1000)
        k  [kind x']]
    (or (get @curve-cache k)
        (let [c (if (= kind :shape)
                  (inserts/shape-curve x' 4096)
                  (inserts/crush-curve x' 65536))]
          (when (>= (count @curve-cache) 64) (reset! curve-cache {}))
          (swap! curve-cache assoc k c)
          c))))

(defn insert-biquad
  "BiquadFilterNode of type at freq/q. env (inserts/env-params map, TL7c)
   moves the cutoff from freq to freq·2^depth and back, following
   inserts/env-points: exponential ramps = straight lines in octaves."
  ([ac t type freq q] (insert-biquad ac t type freq q nil nil))
  ([ac t type freq q env gate]
   (let [f (.createBiquadFilter ac)
         p (.-frequency f)]
     (set! (.-type f) type)
     (if env
       (let [d (inserts/effective-depth freq (:depth env) (.-sampleRate ac))]
         (doseq [[pt e kind] (inserts/env-points env gate)
                 :let [v (* freq (Math/pow 2 (* d e)))]]
           (if (= kind :set)
             (.setValueAtTime p v (+ t pt))
             (.exponentialRampToValueAtTime p v (+ t pt)))))
       (.setValueAtTime p freq t))
     (.setValueAtTime (.-Q f) (inserts/q->webaudio type q) t)
     f)))

(defn lp-lfo!
  "SYN6 C3 on the JS path: an OscillatorNode at the LFO rate, started at its
   phase (PeriodicWave), into the low-pass detune in cents. Returns f."
  [ac t ^js f lfo dur]
  (when lfo
    (let [o    (.createOscillator ac)
          g    (.createGain ac)
          ph   (* 2 Math/PI (:phase lfo))
          real (js/Float32Array. #js [0 (Math/sin ph)])
          imag (js/Float32Array. #js [0 (Math/cos ph)])]
      (.setPeriodicWave o (.createPeriodicWave ac real imag #js {:disableNormalization true}))
      (.setValueAtTime (.-frequency o) (:rate lfo) t)
      (.setValueAtTime (.-gain g) (* 1200 (:depth lfo)) t)
      (.connect o g)
      (.connect g (.-detune f))
      (.start o t)
      (.stop o (+ t (if (number? dur) dur 10)))))
  f)

(defn vowel-stage
  "Formant bank for vowel kw (TL7c): in → 5 band-passes × formant gains → out
   (gain inserts/vowel-makeup). → {:in node :out node :nodes [all]}"
  [ac t kw]
  (let [[freqs dbs bws] (get inserts/vowel-table kw)
        in    (.createGain ac)
        out   (.createGain ac)
        bands (mapv (fn [f db bw]
                      (let [bq (insert-biquad ac t "bandpass" f (/ f bw))
                            g  (.createGain ac)]
                        (.setValueAtTime (.-gain g) (Math/pow 10 (/ db 20)) t)
                        (.connect in bq)
                        (.connect bq g)
                        (.connect g out)
                        [bq g]))
                    freqs dbs bws)]
    (.setValueAtTime (.-gain out) inserts/vowel-makeup t)
    {:in in :out out :nodes (into [in out] (mapcat identity bands))}))

(defn pitch-mods!
  "Pitch envelope and vibrato (TL7c, pm from inserts/pitch-params) on the
   detune AudioParam of src (an OscillatorNode or AudioBufferSourceNode)
   starting at t. The vibrato LFO stops when src ends."
  [ac t ^js src pm gate]
  (let [param (.-detune src)]
    (when-let [env (:penv pm)]
      (let [cents (* 100 (:depth env))]
        (doseq [[pt e kind] (inserts/env-points env gate)]
          (if (= kind :set)
            (.setValueAtTime param (* cents e) (+ t pt))
            (.linearRampToValueAtTime param (* cents e) (+ t pt))))))
    (when (pos? (:vib pm 0))
      (let [lfo (.createOscillator ac)
            g   (.createGain ac)]
        (set! (.-type lfo) "sine")
        (.setValueAtTime (.-frequency lfo) (:vib pm) t)
        (.setValueAtTime (.-gain g) (* 100 (:vib-mod pm)) t)
        (.connect lfo g)
        (.connect g param)
        (.start lfo t)
        (.addEventListener src "ended"
                           (fn [] (try (.stop lfo) (.disconnect g) (catch :default _ nil))))))
    src))

(defonce ^:private coarse-warned? (atom false))

(defn warn-coarse!
  "coarse has no native node (TL7c decision 2): warn once per session when an
   event with coarse takes the JS path."
  []
  (when-not @coarse-warned?
    (reset! coarse-warned? true)
    (js/console.warn "[REPuLse] coarse only works on synth voices (WASM); ignored for"
                     "samples, defsynth voices and tracks with an fx chain")))

(defn insert-shaper [ac curve]
  (let [ws (.createWaveShaper ac)]
    (set! (.-curve ws) curve)
    (set! (.-oversample ws) "none")
    ws))

;; QA3 A5: per-event JS node chains waiting to be disconnected — one list
;; instead of one js/setTimeout per event. Entries {:at t-or-nil :track kw
;; :nodes [...]}: :at = end of the voice + 0.5 s (swept by tick!), nil = length
;; unknown (removed with the track, by clear-track! / retire-track! / stop!).
(defonce pending-disconnects (atom []))

(defn split-due
  "Pure. [due keep] of pending-disconnect entries: due = :at known and ≤ now."
  [entries now]
  (let [due? (fn [{:keys [at]}] (and (some? at) (<= at now)))]
    [(filterv due? entries) (filterv (complement due?) entries)]))

(defn disconnect-entries! [entries]
  (doseq [{:keys [nodes]} entries
          n nodes]
    (try (.disconnect n) (catch :default _ nil))))

(defn sweep-disconnects!
  "Disconnect every pending chain whose voice has ended by now."
  [now]
  (let [[due keep] (split-due @pending-disconnects now)]
    (when (seq due)
      (reset! pending-disconnects keep)
      (disconnect-entries! due))))

(defn disconnect-track-chains!
  "Disconnect and drop every pending chain of track-name."
  [track-name]
  (let [[mine others] ((juxt filterv remove) #(= track-name (:track %)) @pending-disconnects)]
    (when (seq mine)
      (reset! pending-disconnects (vec others))
      (disconnect-entries! mine))))

(defn schedule-disconnect!
  "Disconnect nodes dur seconds (+ 0.5 s) after t. dur is a number or a Promise
   of one (sample length, known once the buffer is loaded). nil, non-finite or a
   Promise resolving to nil/non-finite = unknown: the chain stays until its
   track is cleared or retired, or (stop). Offline contexts skip this: the
   context is discarded after rendering."
  [ac t nodes dur track-name]
  (when-not (offline-context? ac)
    (let [at    (fn [d] (when (and (number? d) (js/isFinite d)) (+ t d 0.5)))
          entry {:at (when (number? dur) (at dur)) :track track-name :nodes nodes}]
      (swap! pending-disconnects conj entry)
      (when (and dur (not (number? dur)) (fn? (.-then dur)))
        ;; Known once the buffer is loaded: set :at on this very entry (it may
        ;; already be gone when the track was cleared meanwhile).
        (.then dur (fn [d]
                     (when-let [t' (at d)]
                       (swap! pending-disconnects
                              (fn [es] (mapv #(if (identical? (:nodes %) nodes) (assoc % :at t') %) es))))))))))
