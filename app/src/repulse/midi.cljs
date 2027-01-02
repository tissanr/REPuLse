(ns repulse.midi
  (:require [repulse.specs :as specs]))

;;; ── State ──────────────────────────────────────────────────────────

(defonce midi-access       (atom nil))
(defonce cc-mappings       (atom {}))   ; {cc-num {:target kw :min f :max f :on-change fn}}
(defonce midi-outputs      (atom []))
;; Phase QA6: the pending access request, so that concurrent callers share it
;; (exactly one requestMIDIAccess per page).
(defonce ^:private access-promise (atom nil))

;;; ── Input dispatcher (Phase QA6) ───────────────────────────────────
;; One function, dispatch!, is the onmidimessage of every input. It fans each
;; MIDIMessageEvent out to the handler registry, keyword → (fn [event]):
;;   :cc       CC mapping (registered below; N1 replaces it)
;;   :clock    clock-in sync (registered by repulse.audio/set-midi-sync!)
;;   :capture  note capture (registered by repulse.midi-capture while a take runs)
;; An exception in one handler is logged and the others still run.

(defonce handlers (atom (sorted-map)))

(defn add-handler!
  "Register (or replace) the input handler under key k."
  [k f]
  (swap! handlers assoc k f))

(defn remove-handler!
  "Remove the input handler under key k (no-op when absent)."
  [k]
  (swap! handlers dissoc k))

(defn- dispatch! [event]
  (doseq [[k f] @handlers]
    (try (f event)
         (catch :default e
           (js/console.warn "[REPuLse] MIDI handler" (name k) "failed:" e)))))

(defn- attach!
  "Point every input at dispatch! and refresh midi-outputs (on grant and on
   every access statechange, so hot-plugged ports are picked up)."
  [^js access]
  (.forEach (.-inputs access) (fn [^js input] (set! (.-onmidimessage input) dispatch!)))
  (let [outs (array)]
    (.forEach (.-outputs access) #(.push outs %))
    (reset! midi-outputs (vec outs))))

;;; ── Access ─────────────────────────────────────────────────────────

(defn ensure-access!
  "Request MIDI access if not already granted. Returns a Promise of the
   MIDIAccess. Every MIDI built-in goes through here: one request per page."
  []
  (cond
    @midi-access    (js/Promise.resolve @midi-access)
    @access-promise @access-promise
    (not (.-requestMIDIAccess js/navigator))
    (js/Promise.reject
      (js/Error. "MIDI not supported in this browser — use Chrome or Edge"))
    :else
    (reset! access-promise
            (-> (.requestMIDIAccess js/navigator #js {:sysex false})
                (.then (fn [^js access]
                         (reset! midi-access access)
                         (attach! access)
                         (set! (.-onstatechange access) (fn [_] (attach! access)))
                         access))
                (.catch (fn [e]
                          (reset! access-promise nil)
                          (throw e)))))))

(defn event-ms
  "The event's time in performance.now() ms, or now when it has none."
  [^js e]
  (let [ts (.-timeStamp e)]
    (if (and (number? ts) (pos? ts)) ts (.now js/performance))))

;;; ── Input: CC mapping ──────────────────────────────────────────────

(defn- on-midi-message [event]
  (let [data   (.-data event)
        status (aget data 0)
        cmd    (bit-and status 0xF0)]
    (when (= cmd 0xB0)
      (let [cc-num (aget data 1)
            value  (aget data 2)]   ; 0–127
        (when-let [mapping (get @cc-mappings cc-num)]
          (let [{:keys [min max on-change]} mapping
                normalized (/ value 127.0)
                scaled     (+ min (* normalized (- max min)))]
            (when on-change
              (on-change (:target mapping) scaled))))))))

;; Top level: a hot reload replaces the handler.
(add-handler! :cc on-midi-message)

(defn map-cc!
  "Map a MIDI CC number to a parameter target.
   on-change-fn is called with (target-kw scaled-value) on each CC message."
  [cc-num target-kw on-change-fn]
  (let [mapping {:target target-kw :min 0.0 :max 1.0 :on-change on-change-fn}]
    (if (and (integer? cc-num) (<= 0 cc-num 127) (specs/midi-cc-mapping? mapping))
      (swap! cc-mappings assoc cc-num mapping)
      (js/console.warn "[REPuLse] Ignoring invalid MIDI CC mapping:" cc-num target-kw))))

;;; ── Output: Note On/Off ────────────────────────────────────────────

(defn hz->midi
  "Convert Hz frequency to MIDI note number (0–127)."
  [hz]
  (let [m (+ 69 (* 12 (/ (Math/log (/ hz 440.0)) (Math/log 2))))]
    (Math/round (Math/max 0 (Math/min 127 m)))))

(defn- send-all! [msg timestamp]
  (doseq [^js output @midi-outputs]
    (if timestamp
      (.send output msg timestamp)
      (.send output msg))))

(defn send-note-on!
  "Send MIDI Note On on the given channel (1-indexed) to all outputs.
   timestamp is a performance.now() value in ms (nil = send immediately)."
  [channel note velocity timestamp]
  (send-all! (js/Uint8Array. #js [(+ 0x90 (dec channel)) note velocity]) timestamp))

(defn send-note-off!
  "Send MIDI Note Off on the given channel to all outputs."
  [channel note timestamp]
  (send-all! (js/Uint8Array. #js [(+ 0x80 (dec channel)) note 0]) timestamp))

;;; ── Output: Clock ──────────────────────────────────────────────────
;; Phase QA6: the pulse timing lives in repulse.audio (start-midi-clock!), on
;; the audio clock; this only sends the bytes.

(defn send-clock-byte!
  "Send one MIDI real-time byte (0xF8 pulse, 0xFA Start, 0xFC Stop) to all
   outputs. timestamp is a performance.now() value in ms (nil = immediately)."
  [byte-val timestamp]
  (send-all! (js/Uint8Array. #js [byte-val]) timestamp))

;;; ── MIDI file export ───────────────────────────────────────────────

(defn- write-vlq
  "Encode n as a MIDI variable-length quantity."
  [n]
  (if (< n 128)
    [n]
    (loop [v n acc []]
      (if (zero? v)
        (let [rev (vec (reverse acc))]
          (into (mapv #(bit-or % 0x80) (butlast rev)) [(last rev)]))
        (recur (unsigned-bit-shift-right v 7)
               (conj acc (bit-and v 0x7F)))))))

(defn- write-u16 [n]
  [(bit-and (unsigned-bit-shift-right n 8) 0xFF)
   (bit-and n 0xFF)])

(defn- write-u32 [n]
  [(bit-and (unsigned-bit-shift-right n 24) 0xFF)
   (bit-and (unsigned-bit-shift-right n 16) 0xFF)
   (bit-and (unsigned-bit-shift-right n 8) 0xFF)
   (bit-and n 0xFF)])

(def ppqn 480)
(def ticks-per-bar (* 4 ppqn))   ; 1 cycle = 1 bar = 4 quarter notes (K9)

(defn amp->velocity
  "Decision 3 / K15: amp 0–1 → velocity 1–127, linear.
   A missing, non-numeric or NaN amp counts as 1.0 → 127."
  [amp]
  (if (and (number? amp) (not (js/isNaN amp)))
    (-> (Math/round (* amp 127)) (Math/min 127) (Math/max 1))
    127))

(defn tempo-us
  "K11: microseconds per quarter note for a cycle of cycle-dur seconds
   (60 000 000 / bpm with bpm = 240 / cycle-dur), rounded."
  [cycle-dur]
  (Math/round (* cycle-dur 250000)))

(defn- write-u24 [n]
  [(bit-and (unsigned-bit-shift-right n 16) 0xFF)
   (bit-and (unsigned-bit-shift-right n 8) 0xFF)
   (bit-and n 0xFF)])

(defn- utf8-bytes [s]
  (vec (array-seq (.encode (js/TextEncoder.) s))))

(defn- meta-text [type text]
  (let [bs (utf8-bytes text)]
    (into [0xFF type] (concat (write-vlq (count bs)) bs))))

(defn- smf-chunk [tag data]
  (vec (concat tag (write-u32 (count data)) data)))

(def ^:private mtrk [0x4D 0x54 0x72 0x6B])

(defn- with-deltas
  "events [[tick bytes] …] sorted by tick, then an end-of-track at end-tick →
   flat byte vector of delta-time + event pairs."
  [events end-tick]
  (let [end (reduce max end-tick (map first events))
        all (conj (vec events) [end [0xFF 0x2F 0x00]])]
    (:bytes
     (reduce (fn [{:keys [bytes last]} [tick evt]]
               {:bytes (into (into bytes (write-vlq (- tick last))) evt)
                :last  tick})
             {:bytes [] :last 0}
             all))))

(defn- conductor-track [cycle-dur markers end-tick]
  (let [us (tempo-us cycle-dur)
        head (vec (concat [0x00 0xFF 0x58 0x04 0x04 0x02 0x18 0x08]
                          [0x00 0xFF 0x51 0x03] (write-u24 us)))
        evts (mapv (fn [{:keys [tick text]}] [tick (meta-text 0x06 text)])
                   (sort-by :tick markers))]
    (smf-chunk mtrk (into head (with-deltas evts end-tick)))))

(defn- note-track [name' notes end-tick]
  (let [evts (->> notes
                  (filter specs/midi-export-event?)
                  (mapcat (fn [{:keys [tick dur note velocity channel]}]
                            (let [ch (dec channel)]
                              [[[tick 1 channel note] [tick [(+ 0x90 ch) note velocity]]]
                               [[(+ tick dur) 0 channel note]
                                [(+ tick dur) [(+ 0x80 ch) note 0]]]])))
                  (sort-by first)
                  (mapv second))
        head (into [0x00] (meta-text 0x03 name'))]
    (smf-chunk mtrk (into head (with-deltas evts end-tick)))))

(defn midi-file
  "Pure. → Uint8Array of a format-1 Standard MIDI File (K9, K16).
   {:cycle-dur cd :end-tick t :markers [{:tick t :text str}]
    :tracks [{:name str :notes [{:tick t :dur d :note n :velocity v :channel ch}]}]}
   Track 0 is the conductor (time signature, tempo, section markers)."
  [{:keys [cycle-dur end-tick markers tracks]}]
  (let [end-tick (or end-tick 0)
        header   (vec (concat [0x4D 0x54 0x68 0x64]
                              (write-u32 6)
                              (write-u16 1)
                              (write-u16 (inc (count tracks)))
                              (write-u16 ppqn)))
        body     (into (conductor-track cycle-dur markers end-tick)
                       (mapcat #(note-track (:name %) (:notes %) end-tick))
                       tracks)]
    (js/Uint8Array. (clj->js (into header body)))))
