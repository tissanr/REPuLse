(ns repulse.capture
  "Phase SK3 — pure part of MIDI capture: messages → notes → grid → code."
  (:require [clojure.string :as str]
            [repulse.tempo :as tempo]
            [repulse.theory :as theory]))

(def grids
  "Steps per bar: 1/8, 1/8 triplet, 1/16, 1/16 triplet, 1/32."
  [8 12 16 24 32])
(def max-bars 16)
(def max-count-in 4)
(def even-velocity-spread
  "Loudest − softest MIDI velocity up to which a take counts as evenly played."
  20)

(defn note-message
  "MIDI bytes → {:type :on|:off :channel 1–16 :note 0–127 :velocity 0–127}, or
   nil for anything else. Note On with velocity 0 is a Note Off."
  [data]
  (let [status (aget data 0)
        cmd    (bit-and status 0xF0)]
    (when (or (= cmd 0x90) (= cmd 0x80))
      (let [vel (aget data 2)]
        {:type     (if (and (= cmd 0x90) (pos? vel)) :on :off)
         :channel  (inc (bit-and status 0x0F))
         :note     (aget data 1)
         :velocity vel}))))

(defn pair-notes
  "Messages [{:type :key :note :velocity :at}] in arrival order → notes
   [{:note :velocity :on :off}] in onset order. :at, :on, :off are bar positions
   (0 = bar 1, beat 1). :key identifies a key of a keyboard. A note without a
   Note Off ends at `end`; a second Note On of a sounding key ends the first."
  [msgs end]
  (let [close (fn [{:keys [open] :as st} k at]
                (if-let [n (get open k)]
                  (-> st (update :open dissoc k) (update :done conj (assoc n :off at)))
                  st))
        st (reduce (fn [st {:keys [type key note velocity at]}]
                     (let [st (close st key at)]
                       (if (= type :on)
                         (assoc-in st [:open key] {:note note :velocity velocity :on at})
                         st)))
                   {:open {} :done []} msgs)]
    (vec (sort-by (juxt :on :note)
                  (:done (reduce #(close %1 %2 end) st (keys (:open st))))))))

(defn- nearest-step [pos grid] (js/Math.floor (+ (* pos grid) 0.5)))

(defn quantise
  "Notes (pair-notes) → {:bars :grid :steps [{:step :len :notes :velocity}]}.
   :step counts from 0 over the whole take; :notes are ascending distinct MIDI
   numbers; :velocity is the loudest member's. Onsets go to the nearest step
   (half a step rounds up); onsets outside [0, bars × grid) are dropped. A step
   lasts as long as its longest note, at least 1, and never into the next step
   or past the end."
  [notes {:keys [bars grid]}]
  (let [total  (* bars grid)
        placed (for [{:keys [on off note velocity]} notes
                     :let  [s (nearest-step on grid)]
                     :when (and (<= 0 s) (< s total))]
                 {:step s :end (max (inc s) (nearest-step off grid))
                  :note note :velocity velocity})
        groups (sort-by key (group-by :step placed))
        nexts  (concat (map key (rest groups)) [total])]
    {:bars bars :grid grid
     :steps (mapv (fn [[s ns] nxt]
                    {:step     s
                     :len      (- (min nxt (reduce max (map :end ns))) s)
                     :notes    (vec (sort (distinct (map :note ns))))
                     :velocity (reduce max (map :velocity ns))})
                  groups nexts)}))

(defn- mini-text
  "One mini-notation step per grid step: (f step) @len, ~ for a rest."
  [{:keys [bars grid steps]} f]
  (let [total (* bars grid)]
    (loop [pos 0 [s & more :as steps] steps acc []]
      (cond
        (and s (= pos (:step s)))
        (recur (+ pos (:len s)) more
               (conj acc (str (f s) (when (> (:len s) 1) (str "@" (:len s))))))
        (< pos total) (recur (inc pos) steps (conj acc "~"))
        :else (str/join " " acc)))))

(defn- pattern-text [q f]
  (let [s (str "(~ \"" (mini-text q f) "\")")]
    (if (= 1 (:bars q)) s (str "(slow " (:bars q) " " s ")"))))

(defn velocity-text
  "MIDI velocity → one decimal of velocity / 127, at least 0.1 (0.0 is silent)."
  [v]
  (.toFixed (max 0.1 (/ v 127)) 1))

(defn- evenly-played? [steps]
  (let [vs (map :velocity steps)]
    (<= (- (reduce max vs) (reduce min vs)) even-velocity-spread)))

(defn outside-scale
  "Note names of the take that are not in scale [name root], lowest first."
  [{:keys [steps]} [nm root]]
  (->> (mapcat :notes steps) distinct sort
       (remove #(theory/midi->degree nm root %))
       (mapv #(name (theory/midi->note %)))))

(defn generate
  "Quantised take → code string, or nil without notes. scale — [name root]
   keywords or nil. Degrees only when every note lies in the scale."
  [{:keys [steps] :as q} scale]
  (when (seq steps)
    (let [[nm root] scale
          degrees?  (and scale (empty? (outside-scale q scale)))
          label     (if degrees?
                      #(str (theory/midi->degree nm root %))
                      #(name (theory/midi->note %)))
          step-text (fn [{:keys [notes]}]
                      (if (= 1 (count notes))
                        (label (first notes))
                        (str "[" (str/join "," (map label notes)) "]")))
          forms     (cond-> [(pattern-text q step-text)]
                      degrees?
                      (conj (str "(scale " nm " " root ")"))
                      (not (evenly-played? steps))
                      (conj (str "(velocity "
                                 (pattern-text q #(velocity-text (:velocity %)))
                                 ")")))]
      (if (= 1 (count forms))
        (first forms)
        (str "(->> " (str/join "\n     " forms) ")")))))

(defn indent
  "code with every line after the first moved right by n columns."
  [code n]
  (str/replace code "\n" (str "\n" (apply str (repeat n " ")))))

(defn next-take-name
  "The first free \"take-N\" (N ≥ 1) among the buffer names."
  [names]
  (let [used (set names)]
    (some #(let [n (str "take-" %)] (when-not (used n) n)) (iterate inc 1))))

(defn take-buffer-code [take-name code]
  (str "(track :" take-name "\n  " (indent code 2) ")\n"))

(defn click-times
  "Clicks {:t s :accent? bool} in (after, until]: every beat of the count-in, and
   of the take when click? is true. start — audio time of bar 1 of the take."
  [{:keys [start bar-dur count-in bars click?]} after until]
  (let [beat (/ bar-dur 4)]
    (vec (for [k (range (* -4 count-in) (if click? (* 4 bars) 0))
               :let  [t (+ start (* k beat))]
               :when (and (> t after) (<= t until))]
           {:t t :accent? (zero? (mod k 4))}))))

(defn plan
  "Timing of a take: {:start :bar-dur}. Playing: the count-in starts at the next
   bar of the session that is ≥ 0.1 s away, at the session's tempo. Stopped: it
   starts 0.2 s from now, at bpm."
  [state now {:keys [bpm count-in]}]
  (if (:playing? state)
    (let [bar (js/Math.ceil (tempo/cycle-at-time state (+ now 0.1)))]
      {:start   (tempo/time-at-cycle state (+ bar count-in))
       :bar-dur (:cycle-dur state)})
    (let [bar-dur (/ 240.0 bpm)]
      {:start (+ now 0.2 (* count-in bar-dur)) :bar-dur bar-dur})))

(def defaults
  {:bars 2 :grid 16 :count-in 1 :click? true :to :cursor :channel :all})

(defn parse-args
  "Unwrapped arguments of (capture! …) → a map with only the given options
   (:bars :grid :bpm :count-in :click? :scale :to :channel), or
   {:error msg :arg index}. :scale is [name root] or :none."
  [args]
  (let [show  #(if (nil? %) "nothing" (pr-str %))
        whole (fn [lo hi v] (and (number? v) (integer? v) (<= lo v hi)))]
    (loop [[k v & more :as args] args acc {} i 0]
      (let [fail (fn [msg] {:error (str "capture!: " msg) :arg (inc i)})]
        (if (empty? args)
          acc
          (case k
            :bars
            (if (whole 1 max-bars v)
              (recur more (assoc acc :bars v) (+ i 2))
              (fail (str ":bars must be a whole number from 1 to " max-bars ", got " (show v))))
            :grid
            (if (some #{v} grids)
              (recur more (assoc acc :grid v) (+ i 2))
              (fail (str ":grid must be 8, 12, 16, 24 or 32 steps per bar, got " (show v))))
            :bpm
            (if (and (number? v) (<= 20 v 640))
              (recur more (assoc acc :bpm v) (+ i 2))
              (fail (str ":bpm must be a number from 20 to 640, got " (show v))))
            :count-in
            (if (whole 0 max-count-in v)
              (recur more (assoc acc :count-in v) (+ i 2))
              (fail (str ":count-in must be a whole number of bars from 0 to " max-count-in ", got " (show v))))
            :click
            (if (boolean? v)
              (recur more (assoc acc :click? v) (+ i 2))
              (fail (str ":click must be true or false, got " (show v))))
            :to
            (if (contains? #{:cursor :new-buffer} v)
              (recur more (assoc acc :to v) (+ i 2))
              (fail (str ":to must be :cursor or :new-buffer, got " (show v))))
            :channel
            (if (or (= :all v) (whole 1 16 v))
              (recur more (assoc acc :channel v) (+ i 2))
              (fail (str ":channel must be :all or a number from 1 to 16, got " (show v))))
            :scale
            (if (or (= :none v)
                    (and (vector? v) (= 2 (count v))
                         (some #{(first v)} (theory/scale-names))
                         (theory/note-keyword? (second v))))
              (recur more (assoc acc :scale v) (+ i 2))
              (fail (str ":scale must be :none or a scale and root like [:minor :c3], got " (show v))))
            {:error (str "capture!: unknown option " (show k)
                         " — expected :bars :grid :bpm :count-in :click :scale :to or :channel")
             :arg i}))))))

(defn- plural [n word] (str n " " word (when (not= 1 n) "s")))

(defn status-text
  "Live text of a running take. pos — bars since bar 1, negative in the count-in."
  [{:keys [pos notes]} {:keys [bars count-in]}]
  (let [bar (js/Math.floor pos)]
    (if (neg? pos)
      (str "count-in " (max 1 (+ count-in bar 1)) "/" count-in)
      (str "● bar " (min bars (inc bar)) "/" bars " · " (plural notes "note")))))

(defn access-error-text
  "Message for a rejected repulse.midi/ensure-access!."
  [^js e]
  (if (contains? #{"NotAllowedError" "SecurityError"} (.-name e))
    "MIDI access was denied — allow MIDI for this site in the browser's settings and try again"
    (or (.-message e) (str e))))

(defn done-text
  "Output line after inserting. buffer — the new buffer's name or nil;
   new-bpm? — the capture changed the session tempo."
  [{:keys [bars steps]} {:keys [bpm buffer new-bpm?]}]
  (str "captured " (plural bars "bar") " at " bpm " BPM — "
       (plural (reduce + (map (comp count :notes) steps)) "note")
       (when buffer (str ", in buffer " buffer "; add (use :" buffer ") to main to play it"))
       (when new-bpm? (str " · the tempo is now " bpm "; add (bpm " bpm ") to your code to keep it"))))
