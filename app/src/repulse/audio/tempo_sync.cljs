(ns repulse.audio.tempo-sync
  "Tap tempo and MIDI clock sync. Part of repulse.audio (QA7 split)."
  (:require [repulse.audio.scheduler :refer [set-bpm!]]))

;;; Tap tempo

(defonce ^:private tap-times (atom []))

(defn tap!
  "Register a tap for BPM detection. Returns computed BPM or nil if fewer than 2 taps."
  []
  ;; QA3 A7: monotonic clock — Date.now jumps with wall-clock adjustments.
  (let [now (.now js/performance)]
    (swap! tap-times (fn [ts]
      (->> (conj ts now)
           (filterv #(> % (- now 4000)))
           (take-last 8)
           vec)))
    (let [ts @tap-times]
      (when (>= (count ts) 2)
        (let [diffs (map - (rest ts) ts)
              avg   (/ (reduce + diffs) (count diffs))
              bpm   (/ 60000.0 avg)]
          (set-bpm! bpm)
          bpm)))))

;;; MIDI clock sync

(defonce ^:private midi-sync-enabled? (atom false))
(defonce ^:private clock-pulses (atom []))

(defn- handle-clock-pulse! []
  (let [now (js/Date.now)]
    (swap! clock-pulses (fn [ps]
      (->> (conj ps now)
           (filterv #(> % (- now 2000)))
           (take-last 48)
           vec)))
    (let [ps @clock-pulses]
      ;; Need at least 25 samples for 24 inter-pulse intervals
      (when (>= (count ps) 25)
        (let [diffs (map - (rest ps) ps)
              avg   (/ (reduce + diffs) (count diffs))
              bpm   (/ 60000.0 (* avg 24))]
          (set-bpm! bpm))))))

(defn- handle-clock-start! [] (reset! clock-pulses []))
(defn- handle-clock-stop!  [] (reset! clock-pulses []))

(defn- handle-midi-msg! [event]
  (let [data (.-data event)]
    (case (aget data 0)
      0xF8 (handle-clock-pulse!)
      0xFA (handle-clock-start!)
      0xFC (handle-clock-stop!)
      nil)))

(defn set-midi-sync!
  "Enable or disable MIDI clock sync. Requests MIDI access on first enable."
  [enabled?]
  (reset! midi-sync-enabled? enabled?)
  (if enabled?
    (if (.-requestMIDIAccess js/navigator)
      (-> (.requestMIDIAccess js/navigator)
          (.then (fn [access]
            (doseq [input (array-seq (.values (.-inputs access)))]
              (set! (.-onmidimessage input) handle-midi-msg!))
            (js/console.log "[REPuLse] MIDI clock sync enabled")))
          (.catch (fn [e]
            (js/console.warn "[REPuLse] MIDI access failed:" e))))
      (js/console.warn "[REPuLse] Web MIDI not supported"))
    (reset! clock-pulses [])))
