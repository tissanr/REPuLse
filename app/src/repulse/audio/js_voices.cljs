(ns repulse.audio.js-voices
  "Synthesized JS voices: the fallback when the AudioWorklet is unavailable. Part of repulse.audio (QA7 split)."
  (:require [repulse.voices :as voices]
            [repulse.audio.graph :refer [master-gain offline-context? offline-graph]]))

;;; Synthesized voices (JS fallback when AudioWorklet is unavailable)

(defn output-node [ac]
  ;; A registered offline graph has its own master gain; an unregistered
  ;; OfflineAudioContext has none — route directly to its destination.
  (if-let [g (offline-graph ac)]
    (:master-gain g)
    (if (offline-context? ac)
      (.-destination ac)
      (or @master-gain (.-destination ac)))))

(defn make-kick
  "Swept sine. f-start → f-end Hz over sweep s, decay dur s (SYN6 kit fallback
   uses the long arity; the defaults are the legacy kick)."
  ([ac t amp pan dest] (make-kick ac t amp pan dest 150 40 0.06 0.4))
  ([ac t amp pan dest f-start f-end sweep dur]
   (let [osc    (.createOscillator ac)
         gain   (.createGain ac)
         panner (.createStereoPanner ac)
         pk     (float amp)]
     (set! (.-type osc) "sine")
     (.setValueAtTime (.-frequency osc) f-start t)
     (.exponentialRampToValueAtTime (.-frequency osc) f-end (+ t sweep))
     (.setValueAtTime (.-gain gain) pk t)
     (.exponentialRampToValueAtTime (.-gain gain) 0.001 (+ t dur))
     (.setValueAtTime (.-pan panner) (float pan) t)
     (.connect osc gain)
     (.connect gain panner)
     (.connect panner dest)
     (.start osc t)
     (.stop osc (+ t dur)))))

(defn make-snare
  ([ac t amp pan dest] (make-snare ac t amp pan dest 0.2))
  ([ac t amp pan dest dur]
  (let [buf-size 4096
        buf  (.createBuffer ac 1 buf-size (.-sampleRate ac))
        data (.getChannelData buf 0)
        _    (dotimes [i buf-size]
               (aset data i (- (* 2 (Math/random)) 1)))
        src  (.createBufferSource ac)
        bpf  (.createBiquadFilter ac)
        gain (.createGain ac)
        panner (.createStereoPanner ac)
        pk   (* 0.9 (float amp))]
    (set! (.-buffer src) buf)
    (set! (.-type bpf) "bandpass")
    (.setValueAtTime (.-frequency bpf) 200 t)
    (.setValueAtTime (.-gain gain) pk t)
    (.exponentialRampToValueAtTime (.-gain gain) 0.001 (+ t dur))
    (.setValueAtTime (.-pan panner) (float pan) t)
    (.connect src bpf)
    (.connect bpf gain)
    (.connect gain panner)
    (.connect panner dest)
    (.start src t)
    (.stop src (+ t dur)))))

(defn make-hihat
  "Noise burst through a highpass filter. dur controls envelope length."
  ([ac t amp pan dest] (make-hihat ac t amp pan dest 0.045 0.5 8000))
  ([ac t amp pan dest dur gain-scale hpf-freq]
   (let [buf-size 2048
         buf  (.createBuffer ac 1 buf-size (.-sampleRate ac))
         data (.getChannelData buf 0)
         _    (dotimes [i buf-size]
                (aset data i (- (* 2 (Math/random)) 1)))
         src  (.createBufferSource ac)
         hpf  (.createBiquadFilter ac)
         gain (.createGain ac)
         panner (.createStereoPanner ac)
         pk   (* gain-scale (float amp))]
     (set! (.-buffer src) buf)
     (set! (.-loop src) true)          ; loop noise for sustained tails
     (set! (.-type hpf) "highpass")
     (.setValueAtTime (.-frequency hpf) hpf-freq t)
     (.setValueAtTime (.-gain gain) pk t)
     (.exponentialRampToValueAtTime (.-gain gain) 0.001 (+ t dur))
     (.setValueAtTime (.-pan panner) (float pan) t)
     (.connect src hpf)
     (.connect hpf gain)
     (.connect gain panner)
     (.connect panner dest)
     (.start src t)
     (.stop src (+ t dur)))))

(defn make-sine
  "JS-synthesis fallback for when the AudioWorklet/WASM is unavailable.
   dur     — decay duration in seconds (default 1.5)
   amp     — peak amplitude 0.0–1.0 (default 1.0; scaled by 0.5 internally)
   attack  — linear ramp-up time in seconds (default 0.001 = instant)
   pan     — stereo position -1.0 (left) to 1.0 (right), default 0.0
   dest    — AudioNode to connect to (default: output-node)"
  ([ac t freq] (make-sine ac t freq 1.5 1.0 0.001 0.0 (output-node ac)))
  ([ac t freq dur] (make-sine ac t freq dur 1.0 0.001 0.0 (output-node ac)))
  ([ac t freq dur amp] (make-sine ac t freq dur amp 0.001 0.0 (output-node ac)))
  ([ac t freq dur amp attack] (make-sine ac t freq dur amp attack 0.0 (output-node ac)))
  ([ac t freq dur amp attack pan] (make-sine ac t freq dur amp attack pan (output-node ac)))
  ([ac t freq dur amp attack pan dest]
   (let [osc    (.createOscillator ac)
         gain   (.createGain ac)
         panner (.createStereoPanner ac)
         peak   (* 0.5 (float amp))    ; headroom for polyphony
         atk    (max 0.001 (float attack))
         stop-t (+ t atk (float dur))]
     (set! (.-type osc) "sine")
     (.setValueAtTime (.-frequency osc) freq t)
     (.setValueAtTime (.-gain gain) 0.0001 t)
     (.linearRampToValueAtTime (.-gain gain) peak (+ t atk))
     (.exponentialRampToValueAtTime (.-gain gain) 0.0001 stop-t)
     (.setValueAtTime (.-pan panner) (float pan) t)
     (.connect osc gain)
     (.connect gain panner)
     (.connect panner dest)
     (.start osc t)
     (.stop osc stop-t)
     osc)))

(defn- make-pulse-wave
  "Build a PeriodicWave for a pulse wave with duty cycle pw (0.0–1.0).
   Uses Fourier synthesis so any pulse width is supported — unlike the native
   OscillatorNode 'square' type which is always 50%.
   Coefficients: real[n] = 2·sin(2πnD)/(πn), imag[n] = 2·(1−cos(2πnD))/(πn)."
  [ac pw]
  (let [n    64
        real (js/Float32Array. n)
        imag (js/Float32Array. n)
        d    (double pw)]
    (aset real 0 0.0)   ; zero DC offset
    (aset imag 0 0.0)
    (dotimes [i (dec n)]
      (let [k  (inc i)
            pk (* js/Math.PI k)]
        (aset real k (/ (* 2.0 (js/Math.sin (* 2.0 js/Math.PI k d))) pk))
        (aset imag k (/ (* 2.0 (- 1.0 (js/Math.cos (* 2.0 js/Math.PI k d)))) pk))))
    (.createPeriodicWave ac real imag #js {:disableNormalization false})))

(defn make-square [ac t freq dur amp attack pan dest pw]
  (let [osc    (.createOscillator ac)
        gain   (.createGain ac)
        panner (.createStereoPanner ac)
        peak   (* 0.5 (float amp))
        atk    (max 0.001 (float attack))
        stop-t (+ t atk (float dur))]
    ;; Use native "square" only for the 50% default — any other pw needs
    ;; PeriodicWave because OscillatorNode has no pulse-width parameter.
    (if (== (double pw) 0.5)
      (set! (.-type osc) "square")
      (.setPeriodicWave osc (make-pulse-wave ac pw)))
    (.setValueAtTime (.-frequency osc) freq t)
    (.setValueAtTime (.-gain gain) 0.0001 t)
    (.linearRampToValueAtTime (.-gain gain) peak (+ t atk))
    (.exponentialRampToValueAtTime (.-gain gain) 0.0001 stop-t)
    (.setValueAtTime (.-pan panner) (float pan) t)
    (.connect osc gain)
    (.connect gain panner)
    (.connect panner dest)
    (.start osc t)
    (.stop osc stop-t)
    osc))

(defn make-osc
  "JS fallback of the oscillator voices (SYN6 A8): one native OscillatorNode
   per unison oscillator (detune and pan from voices/unison-layout), an
   optional sub-oscillator, one gain envelope, glide as an exponential
   frequency ramp. on-osc is applied to every oscillator (TL7c pitch mods).
   Not available here: sync, pw-rate/pw-depth (static pw). Returns the first
   oscillator."
  [ac t hz dur amp attack pan dest value on-osc]
  (let [synth  (:synth value)
        n      (max 1 (min 7 (Math/round (or (:unison value) 1))))
        det    (or (:detune value) (if (> n 1) 20 0))
        layout (voices/unison-layout n det (or (:spread value) 0))
        gain   (.createGain ac)
        panner (.createStereoPanner ac)
        peak   (* 0.5 (float amp))
        atk    (max 0.001 (float attack))
        stop-t (+ t atk (float dur))
        pw     (double (or (:pw value) 0.5))
        from   (:glide-from value)
        gl     (:glide value)
        freq!  (fn [^js o f]
                 (if (and from (number? gl) (pos? gl))
                   (do (.setValueAtTime (.-frequency o) from t)
                       (.exponentialRampToValueAtTime (.-frequency o) f (+ t (min 5 gl))))
                   (.setValueAtTime (.-frequency o) f t)))
        ;; Native oscillators all start at phase 0; the unison start phases of
        ;; the layout become a start offset of phase/hz (≤ one period).
        start! (fn [^js o node phase]
                 (.connect o node)
                 (on-osc o)
                 (.start o (+ t (/ phase hz)))
                 (.stop o stop-t)
                 o)
        oscs   (mapv (fn [{:keys [cents pan phase]}]
                       (let [o  (.createOscillator ac)
                             g  (.createGain ac)
                             sp (.createStereoPanner ac)]
                         (case synth
                           (:square :pulse) (if (== pw 0.5)
                                              (set! (.-type o) "square")
                                              (.setPeriodicWave o (make-pulse-wave ac pw)))
                           :tri  (set! (.-type o) "triangle")
                           :sine (set! (.-type o) "sine")
                           (set! (.-type o) "sawtooth"))
                         (freq! o hz)
                         (.setValueAtTime (.-detune o) cents t)
                         (.setValueAtTime (.-gain g) (/ 1 (Math/sqrt n)) t)
                         (.setValueAtTime (.-pan sp) pan t)
                         (.connect g sp)
                         (.connect sp gain)
                         (start! o g (if (> n 1) phase 0))))
                     layout)]
    (when-let [sub (:sub-osc value)]
      (when (pos? sub)
        (let [o (.createOscillator ac)
              g (.createGain ac)
              c (case synth (:square :pulse) 1.27324 :tri 0.81057 :sine 1.0 0.63662)]
          (set! (.-type o) "sine")
          (freq! o (/ hz 2))
          (when from
            (.setValueAtTime (.-frequency o) (/ from 2) t)
            (when (and (number? gl) (pos? gl))
              (.exponentialRampToValueAtTime (.-frequency o) (/ hz 2) (+ t (min 5 gl)))))
          (.setValueAtTime (.-gain g) (* (min 1 sub) c) t)
          (.connect g gain)
          (start! o g 0))))
    (.setValueAtTime (.-gain gain) 0.0001 t)
    (.linearRampToValueAtTime (.-gain gain) peak (+ t atk))
    (.exponentialRampToValueAtTime (.-gain gain) 0.0001 stop-t)
    (.setValueAtTime (.-pan panner) (float pan) t)
    (.connect gain panner)
    (.connect panner dest)
    (first oscs)))

(defn- fill-noise!
  "Fill data with noise of colour (SYN6 A7; Math/random as the source).
   → the gain factor of the colour (dust: 1/0.3, so its impulses are not
   scaled down like continuous noise)."
  [^js data color density sr freq]
  (let [n    (.-length data)
        w    #(- (* 2 (Math/random)) 1)]
    (case color
      :pink
      (let [b (js/Float64Array. 7)]
        (dotimes [i n]
          (let [x (w)]
            (aset b 0 (+ (* 0.99886 (aget b 0)) (* x 0.0555179)))
            (aset b 1 (+ (* 0.99332 (aget b 1)) (* x 0.0750759)))
            (aset b 2 (+ (* 0.96900 (aget b 2)) (* x 0.1538520)))
            (aset b 3 (+ (* 0.86650 (aget b 3)) (* x 0.3104856)))
            (aset b 4 (+ (* 0.55000 (aget b 4)) (* x 0.5329522)))
            (aset b 5 (- (* -0.7616 (aget b 5)) (* x 0.0168980)))
            (aset data i (* 0.11 (+ (aget b 0) (aget b 1) (aget b 2) (aget b 3)
                                    (aget b 4) (aget b 5) (aget b 6) (* x 0.5362))))
            (aset b 6 (* x 0.115926))))
        1)
      :brown
      (let [a (Math/exp (/ (* -2 Math/PI 20) sr))
            k (Math/sqrt (/ (+ 1 a) (- 1 a)))]
        (loop [i 0 y 0]
          (when (< i n)
            (let [y' (+ (* a y) (* (- 1 a) (w)))]
              (aset data i (* k y'))
              (recur (inc i) y'))))
        1)
      :dust
      (let [p (/ (max 1 (min 2000 (or density 20))) sr)]
        (dotimes [i n]
          (aset data i (if (< (Math/random) p) (w) 0)))
        (/ 1 0.3))
      :lfsr
      (let [clock (min (/ sr 2) (if freq (* 16 freq) 8000))
            inc'  (/ clock sr)]
        (loop [i 0 ph 1 r (bit-or 1 (Math/floor (* 32767 (Math/random)))) hold 0]
          (when (< i n)
            (let [[ph r hold] (loop [ph (+ ph inc') r r hold hold]
                                (if (>= ph 1)
                                  (let [bit (bit-and (bit-xor r (bit-shift-right r 1)) 1)
                                        r'  (bit-or (bit-shift-right r 1) (bit-shift-left bit 14))]
                                    (recur (dec ph) r' (if (= 1 (bit-and r' 1)) 1 -1)))
                                  [ph r hold]))]
              (aset data i hold)
              (recur (inc i) ph r hold))))
        1)
      (do (dotimes [i n] (aset data i (w)))
          1))))

(defn make-noise
  ([ac t dur amp pan dest] (make-noise ac t dur amp pan dest nil))
  ([ac t dur amp pan dest opts]
  (let [buf-size (max 1 (* (.-sampleRate ac) (int (Math/ceil dur))))
        buf  (.createBuffer ac 1 buf-size (.-sampleRate ac))
        data (.getChannelData buf 0)
        k    (fill-noise! data (:color opts) (:density opts) (.-sampleRate ac) (:freq opts))
        src  (.createBufferSource ac)
        gain (.createGain ac)
        panner (.createStereoPanner ac)
        pk   (* 0.3 k (float amp))]
    (set! (.-buffer src) buf)
    (.setValueAtTime (.-gain gain) pk t)
    (.exponentialRampToValueAtTime (.-gain gain) 0.001 (+ t dur))
    (.setValueAtTime (.-pan panner) (float pan) t)
    (.connect src gain)
    (.connect gain panner)
    (.connect panner dest)
    (.start src t)
    (.stop src (+ t dur)))))
