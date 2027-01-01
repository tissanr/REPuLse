(ns repulse.loudness
  "Phase MST1 — loudness measurement after ITU-R BS.1770-4 / EBU R128.
   Functions over Float32Array channels: K-weighting, momentary (400 ms),
   short-term (3 s) and gated integrated loudness in LUFS, and the 4×
   oversampled true peak in dBTP. No DOM, no audio nodes, no atoms.

   Everything works on hops: the K-weighted energy (sum of squares, summed over
   the channels, divided by the hop length) of consecutive 100 ms slices. The
   live meter worklet (app/public/worklets/loudness-meter-processor.js) sends
   the same hop energies, so the live readout and the export message share the
   gating below. e2e/helpers/audio-analysis.ts ports the same algorithm.")

(def hop-secs "Length of one energy slice (a quarter of the 400 ms block)." 0.1)
(def momentary-hops 4)
(def short-term-hops 30)

(def ^:private absolute-gate-lufs -70)
(def ^:private relative-gate-lu -10)

;;; K-weighting

(defn k-weighting
  "The two BS.1770 biquads for sample rate sr, as [[b0 b1 b2 a1 a2] …]: the
   head-effect high shelf and the RLB high-pass. At 48 kHz they equal the
   tabulated coefficients of the standard."
  [sr]
  (let [k  (Math/tan (/ (* Math/PI 1681.974450955533) sr))
        q  0.7071752369554196
        vh (Math/pow 10 (/ 3.999843853973347 20))
        vb (Math/pow vh 0.4996667741545416)
        kk (* k k)
        kq (/ k q)
        a0 (+ 1 kq kk)
        k2 (Math/tan (/ (* Math/PI 38.13547087602444) sr))
        q2 0.5003270373238773
        c0 (+ 1 (/ k2 q2) (* k2 k2))]
    [[(/ (+ vh (* vb kq) kk) a0)
      (/ (* 2 (- kk vh)) a0)
      (/ (+ (- vh (* vb kq)) kk) a0)
      (/ (* 2 (- kk 1)) a0)
      (/ (+ (- 1 kq) kk) a0)]
     [1 -2 1
      (/ (* 2 (- (* k2 k2) 1)) c0)
      (/ (+ (- 1 (/ k2 q2)) (* k2 k2)) c0)]]))

(defn- add-hop-energies!
  "Add the K-weighted energy of channel x to out (one slot per whole hop)."
  [^js x sr hop ^js out]
  (let [[[b0 b1 b2 a1 a2] [_ _ _ c1 c2]] (k-weighting sr)
        n (alength out)]
    (loop [h 0 z1 0.0 z2 0.0 w1 0.0 w2 0.0]
      (when (< h n)
        (let [end (* (inc h) hop)
              st  (loop [i (* h hop) z1 z1 z2 z2 w1 w1 w2 w2 acc 0.0]
                    (if (< i end)
                      (let [v (aget x i)
                            y (+ (* b0 v) z1)
                            u (+ y w1)]        ; second stage: b = 1 −2 1
                        (recur (inc i)
                               (+ (- (* b1 v) (* a1 y)) z2)
                               (- (* b2 v) (* a2 y))
                               (+ (- (* -2 y) (* c1 u)) w2)
                               (- y (* c2 u))
                               (+ acc (* u u))))
                      (do (aset out h (+ (aget out h) (/ acc hop)))
                          #js [z1 z2 w1 w2])))]
          (recur (inc h) (aget st 0) (aget st 1) (aget st 2) (aget st 3)))))))

(defn hop-energies
  "Float64Array of the K-weighted energy per 100 ms hop, summed over channels.
   A trailing partial hop is left out; a signal shorter than one hop is one hop."
  [channels sr]
  (let [len (alength (first channels))
        hop (min (max 1 len) (Math/round (* hop-secs sr)))
        out (js/Float64Array. (if (pos? len) (quot len hop) 0))]
    (doseq [x channels] (add-hop-energies! x sr hop out))
    out))

;;; Loudness

(defn energy->lufs
  "Loudness of a mean K-weighted energy; -Infinity for silence."
  [z]
  (if (pos? z)
    (+ -0.691 (* 10 (Math/log10 z)))
    js/Number.NEGATIVE_INFINITY))

(defn- mean-of [xs]
  (/ (reduce + 0 xs) (count xs)))

(defn window-lufs
  "Loudness of the last n hops (all of them when there are fewer)."
  [hops n]
  (let [hops (vec hops)
        c    (count hops)]
    (if (zero? c)
      js/Number.NEGATIVE_INFINITY
      (energy->lufs (mean-of (subvec hops (max 0 (- c n))))))))

(defn momentary-lufs "Loudness of the last 400 ms." [hops]
  (window-lufs hops momentary-hops))

(defn short-term-lufs "Loudness of the last 3 s." [hops]
  (window-lufs hops short-term-hops))

(defn block-energies
  "Energies of the 400 ms blocks (75 % overlap) of a hop sequence. Fewer than
   4 hops make one block of what is there."
  [hops]
  (let [hops (vec hops)
        n    (count hops)]
    (cond
      (zero? n)            []
      (< n momentary-hops) [(mean-of hops)]
      :else (mapv #(mean-of (subvec hops % (+ % momentary-hops)))
                  (range 0 (inc (- n momentary-hops)))))))

(defn integrated-from-blocks
  "Gated loudness of 400 ms block energies: blocks at or below −70 LUFS are
   dropped, then blocks more than 10 LU below the mean of the rest."
  [blocks]
  (let [above (fn [gate zs] (filterv #(> (energy->lufs %) gate) zs))
        loud  (above absolute-gate-lufs blocks)]
    (if (empty? loud)
      js/Number.NEGATIVE_INFINITY
      (energy->lufs
       (mean-of (above (+ (energy->lufs (mean-of loud)) relative-gate-lu) loud))))))

(defn integrated-lufs
  "Integrated loudness (LUFS) of whole channels; -Infinity when all is gated."
  [channels sr]
  (integrated-from-blocks (block-energies (hop-energies channels sr))))

;;; Integrated loudness of an endless signal: a histogram of block energies in
;;; 0.1 LU bins (as R128 allows), so the live meter's cost stays constant.

(def ^:private bins 1000)              ; −70 … +30 LUFS

(defn block-histogram "Empty mutable histogram." []
  #js {:counts (js/Float64Array. bins) :sums (js/Float64Array. bins)})

(defn clear-histogram! [^js h]
  (.fill (.-counts h) 0)
  (.fill (.-sums h) 0))

(defn add-block! "Count a 400 ms block energy; gated blocks are dropped." [^js h z]
  (let [l (energy->lufs z)]
    (when (> l absolute-gate-lufs)
      (let [i (min (dec bins) (Math/floor (* 10 (- l absolute-gate-lufs))))]
        (aset (.-counts h) i (inc (aget (.-counts h) i)))
        (aset (.-sums h) i (+ (aget (.-sums h) i) z))))))

(defn histogram-lufs "Gated loudness of all blocks added so far." [^js h]
  (let [mean-from (fn [from]
                    (loop [i from c 0.0 s 0.0]
                      (if (< i bins)
                        (recur (inc i) (+ c (aget (.-counts h) i)) (+ s (aget (.-sums h) i)))
                        (if (pos? c) (/ s c) 0))))
        gate      (+ (energy->lufs (mean-from 0)) relative-gate-lu)]
    (if (js/isFinite gate)
      (energy->lufs (mean-from (max 0 (Math/floor (* 10 (- gate absolute-gate-lufs))))))
      js/Number.NEGATIVE_INFINITY)))

;;; True peak

(def ^:private phase-0
  [0.001708984375 0.010986328125 -0.0196533203125 0.033203125 -0.0594482421875 0.1373291015625
   0.97216796875 -0.102294921875 0.047607421875 -0.026611328125 0.014892578125 -0.00830078125])
(def ^:private phase-1
  [-0.0291748046875 0.029296875 -0.0517578125 0.089111328125 -0.16650390625 0.465087890625
   0.77978515625 -0.2003173828125 0.1015625 -0.0582275390625 0.0330810546875 -0.0189208984375])

(def tp-taps 12)
(def tp-filter
  "BS.1770-4 Annex 2 interpolation filter, 4 phases of 12 taps in one flat
   array; phases 2 and 3 mirror 1 and 0. The live meter worklet gets this table
   through its processorOptions."
  (js/Float64Array. (into-array (concat phase-0 phase-1 (reverse phase-1) (reverse phase-0)))))

;; No phase can exceed the window's peak by more than its sum of |taps| (< 2.03).
(def ^:private max-overshoot 2.03)
(def ^:private scan-block 64)

(defn- sample-peak [^js x]
  (let [n (alength x)]
    (loop [i 0 p 0.0]
      (if (< i n) (recur (inc i) (Math/max p (Math/abs (aget x i)))) p))))

(defn- channel-true-peak
  "The larger of p0 and the 4× oversampled peak of x. Blocks too quiet to
   exceed the peak found so far are skipped, so long exports stay fast. Like
   libebur128 the filter stops with the last sample: a loop that is cut off
   mid-sound is not measured as if silence followed it."
  [^js x p0]
  (let [^js h tp-filter
        len  (alength x)]
    (loop [start 0 peak p0]
      (if (>= start len)
        peak
        (let [end  (min len (+ start scan-block))
              from (max 0 (- start (dec tp-taps)))
              top  (loop [i from p 0.0]
                     (if (< i end) (recur (inc i) (Math/max p (Math/abs (aget x i)))) p))]
          (recur end
                 (if (<= (* top max-overshoot) peak)
                   peak
                   (loop [i start peak peak]
                     (if (< i end)
                       (recur (inc i)
                              (loop [ph 0 peak peak]
                                (if (< ph 4)
                                  (recur (inc ph)
                                         (Math/max
                                          peak
                                          (Math/abs
                                           (loop [k 0 s 0.0]
                                             (if (< k tp-taps)
                                               (let [j (- i k)]
                                                 (recur (inc k)
                                                        (if (>= j 0)
                                                          (+ s (* (aget h (+ (* ph tp-taps) k)) (aget x j)))
                                                          s)))
                                               s)))))
                                  peak)))
                       peak)))))))))

(defn amp->db "Linear amplitude → dB; -Infinity for 0." [a]
  (if (pos? a) (* 20 (Math/log10 a)) js/Number.NEGATIVE_INFINITY))

(defn true-peak
  "Linear true peak over all channels: never below the sample peak."
  [channels]
  (reduce (fn [p x] (channel-true-peak x p))
          (reduce max 0.0 (map sample-peak channels))
          channels))

(defn true-peak-db "True peak (dBTP) over all channels." [channels]
  (amp->db (true-peak channels)))

;;; Text

(defn db-text
  "One decimal with a real minus sign: \"−14.1\", \"0.3\"; \"−∞\" for silence."
  [x]
  (if (js/isFinite x)
    (let [s (.toFixed (Math/abs x) 1)]
      (if (and (neg? x) (not= s "0.0")) (str "−" s) s))
    "−∞"))

(defn summary-text
  "\"−14.1 LUFS · TP −1.0 dBTP\" of rendered channels (the export message)."
  [channels sr]
  (str (db-text (integrated-lufs channels sr)) " LUFS · TP "
       (db-text (true-peak-db channels)) " dBTP"))
