(ns repulse.midi-capture
  "Phase SK3 — runs one take: count-in, click, note input, end. No DOM; the
   dialog is repulse.ui.capture-dialog, the pure part repulse.capture."
  (:require [repulse.audio :as audio]
            [repulse.audio.js-voices :refer [make-sine]]
            [repulse.audio.scheduler :as scheduler]
            [repulse.capture :as capture]
            [repulse.midi :as midi]))

;; The running take, or nil:
;; {:start s :bar-dur s :bars n :count-in n :click? bool :channel :all|n
;;  :offset ms :last-t s :msgs [] :clicks [] :oscs [] :interval-id id
;;  :on-tick f :on-done f}
(defonce take-state (atom nil))

(def ^:private finish-grace-s
  "Wait after the last beat, so a message still on its way is not lost."
  0.06)
(def ^:private hidden-window-s 1.5)    ; Chrome throttles hidden tabs to 1 s

(defn running? [] (some? @take-state))

(defn- refresh-offset!
  "ms between context time 0 (as heard) and performance.now(), smoothed (QA6)."
  [ac]
  (scheduler/midi-offset! (scheduler/clock-snapshot ac)))

(defn- on-midi [^js event]
  (when-let [{:keys [start bar-dur offset channel]} @take-state]
    (when-let [m (capture/note-message (.-data event))]
      (when (or (= :all channel) (= channel (:channel m)))
        (let [at (/ (- (/ (- (midi/event-ms event) offset) 1000) start) bar-dur)]
          (swap! take-state update :msgs conj
                 (assoc m :at at
                          :key [(some-> (.-target event) .-id) (:channel m) (:note m)])))))))

(defn- click! [^js ac t accent?]
  (make-sine ac t (if accent? 1760 1320) 0.04 (if accent? 0.7 0.45) 0.001 0 @audio/master-gain))

(defn- teardown!
  "Stop the timer, the handler and every click still scheduled. → the take."
  []
  (when-let [{:keys [interval-id oscs] :as take} @take-state]
    (js/clearInterval interval-id)
    (midi/remove-handler! :capture)
    (doseq [^js o oscs] (try (.stop o) (catch :default _ nil)))
    (reset! take-state nil)
    take))

(defn cancel!
  "Abort a running take; its callbacks are not called."
  []
  (teardown!)
  nil)

(defn- pump! []
  (when-let [{:keys [start bar-dur bars last-t msgs on-tick on-done] :as take} @take-state]
    (let [^js ac  (audio/get-ctx)
          now     (.-currentTime ac)
          offset  (refresh-offset! ac)
          until   (+ now (if (.-hidden js/document) hidden-window-s 0.2))
          clicks  (capture/click-times take (max last-t now) until)
          oscs    (mapv (fn [{:keys [t accent?]}] (click! ac t accent?)) clicks)
          heard   (/ (- (.now js/performance) offset) 1000)]
      (swap! take-state
             (fn [s] (-> s
                         (assoc :offset offset)
                         (update :last-t #(if (seq clicks) (:t (peek clicks)) %))
                         (update :clicks into clicks)
                         (update :oscs #(vec (take-last 8 (into % oscs)))))))
      (if (>= heard (+ start (* bars bar-dur) finish-grace-s))
        (do (teardown!)
            (on-done (capture/pair-notes msgs bars)))
        (on-tick {:pos   (/ (- heard start) bar-dur)
                  :notes (count (filter #(= :on (:type %)) msgs))})))))

(defn start!
  "Start the count-in of a take now. The AudioContext must be running.
   opts — {:bars :bpm :count-in :click? :channel}; on-tick — (fn [{:pos :notes}])
   every 25 ms (:pos in bars, negative during the count-in); on-done —
   (fn [notes]) once, with capture/pair-notes' result."
  [opts {:keys [on-tick on-done]}]
  (cancel!)
  (let [^js ac (audio/get-ctx)
        now    (.-currentTime ac)]
    (reset! take-state
            (merge (select-keys opts [:bars :count-in :click? :channel])
                   (capture/plan @audio/scheduler-state now opts)
                   {:offset (refresh-offset! ac) :last-t now
                    :msgs [] :clicks [] :oscs [] :on-tick on-tick :on-done on-done}))
    (midi/add-handler! :capture on-midi)
    (swap! take-state assoc :interval-id (js/setInterval pump! 25))
    (pump!)))
