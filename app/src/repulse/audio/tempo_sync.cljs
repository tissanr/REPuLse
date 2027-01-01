(ns repulse.audio.tempo-sync
  "Tap tempo and MIDI clock sync. Part of repulse.audio (QA7 split)."
  (:require [repulse.midi :as midi]
            [repulse.midi-clock :as midi-clock]
            [repulse.audio.scheduler :refer [get-bpm set-bpm!]]))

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

;;; MIDI clock sync (clock in) — Phase QA6
;;; The :clock handler of repulse.midi's input dispatcher. Pulses are stamped
;;; with MIDIMessageEvent.timeStamp (performance.now() base); the tempo is the
;;; average over one beat (24 intervals), applied at most once per beat
;;; (repulse.midi-clock/clock-in-step) through set-bpm! (QA3 anchor).

(defonce ^:private midi-sync-enabled? (atom false))
(defonce ^:private clock-in (atom midi-clock/clock-in-init))

(defn- event-ms [^js e]
  (let [ts (.-timeStamp e)]
    (if (and (number? ts) (pos? ts)) ts (.now js/performance))))

(defn- handle-midi-msg! [^js event]
  (when @midi-sync-enabled?
    (case (aget (.-data event) 0)
      0xF8 (let [{:keys [state bpm]} (midi-clock/clock-in-step
                                      @clock-in (event-ms event)
                                      (some-> (.-target event) .-id))]
             (reset! clock-in state)
             (when (and bpm (> (Math/abs (- bpm (get-bpm))) 0.05))
               (set-bpm! bpm)))
      ;; Start / Continue / Stop reset the average (they do not move the transport)
      (0xFA 0xFB 0xFC) (reset! clock-in midi-clock/clock-in-init)
      nil)))

(defn set-midi-sync!
  "Enable or disable following the incoming MIDI clock. Enabling requests MIDI
   access (shared, repulse.midi/ensure-access!) and registers the :clock input
   handler next to the CC handler. Disabling removes it immediately; the tempo
   stays at its last value."
  [enabled?]
  (reset! midi-sync-enabled? (boolean enabled?))
  (reset! clock-in midi-clock/clock-in-init)
  (if enabled?
    (-> (midi/ensure-access!)
        (.then (fn [_]
                 (when @midi-sync-enabled?
                   (midi/add-handler! :clock handle-midi-msg!))))
        (.catch (fn [e] (js/console.warn "[REPuLse] MIDI clock sync unavailable:" e))))
    (midi/remove-handler! :clock)))
