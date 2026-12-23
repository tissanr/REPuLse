(ns repulse.audio.scheduler
  "Lookahead scheduler (after Chris Wilson's 'A Tale of Two Clocks'): scheduler state, tweens, per-track query isolation (QA1), BPM, visual sync and schedule-cycle!. Part of repulse.audio (QA7 split)."
  (:require [repulse.audio-clock :as clock]
            [repulse.core :as core]
            [repulse.midi :as midi]
            [repulse.midi-clock :as midi-clock]
            [repulse.preview-track :as preview-track]
            [repulse.song :as song]
            [repulse.tempo :as tempo]
            [repulse.voices :as voices]
            [repulse.audio.graph :refer [ctx]]
            [repulse.audio.play :refer [play-event]]))

;;; Scheduler state

(defn- tween? [v]
  (and (map? v) (= (:type v) :tween)))

(defn- interp-tween
  "Compute the interpolated value for a tween at audio time t.
   ts = {:tween pv :start-time t0} stored by arm-transitions!
   cycle-dur = seconds per bar (cycle)."
  [{:keys [tween start-time]} t cycle-dur]
  (let [{:keys [start end duration-bars curve]} tween
        u (-> (/ (- t start-time) (* duration-bars cycle-dur))
              (max 0.0)
              (min 1.0))
        k (case curve
            :exp  (* u u)
            :sine (* 0.5 (- 1.0 (Math/cos (* Math/PI u))))
            u)]
    (+ start (* (- end start) k))))

(defn export-frames
  "Frame count for secs at sample rate sr — shared by the offline render and
   the real-time capture (Phase EXP1, decision E3)."
  [secs sr]
  (Math/round (* secs sr)))

(defn tween-state-for
  "Pure core of arm-transitions!: detect tween descriptors in the first cycle of
   pattern → {param {:tween pv :start-time start-time}}."
  [pattern start-time]
  (let [sp  {:start [0 1] :end [1 1]}
        evs (try (vec (core/query pattern sp)) (catch :default _ []))]
    (into {}
          (for [ev   evs
                :let [v (:value ev)]
                :when (map? v)
                [k pv] v
                :when (tween? pv)]
            [k {:tween pv :start-time start-time}]))))

(defn rearm-tweens
  "Set every :start-time in a tween-state map (track → param → ts) to t0
   (decision 3: exports start tweens at the export's bar 0)."
  [tween-state t0]
  (update-vals tween-state (fn [m] (update-vals m #(assoc % :start-time t0)))))

(defn resolve-tweens
  "Interpolate the tweened params of event value raw at audio time t.
   tween-st — {param ts} of the event's track; cycle-dur — seconds per bar."
  [raw tween-st t cycle-dur]
  (if (and (map? raw) (seq tween-st))
    (reduce-kv (fn [m k ts]
                 (if (tween? (get m k))
                   (assoc m k (interp-tween ts t cycle-dur))
                   m))
               raw tween-st)
    raw))

;; QA3 A7: defonce — a hot reload must not lose the running scheduler.
(defonce scheduler-state
  (atom {:playing?     false
         :tracks       {}     ; keyword → Pattern
         :muted        #{}    ; set of muted track keywords
         :cycle        0
         :cycle-dur    2.0    ; seconds per cycle — 120 BPM, 1 cycle = 1 bar (4 beats)
         ;; QA3 A1 tempo anchor: cycle x starts at
         ;; anchor-time + (x − anchor-cycle) × cycle-dur (repulse.tempo).
         :anchor-time  0.0
         :anchor-cycle 0
         :lookahead    0.2    ; look-ahead in seconds
         :interval-id  nil
         :on-beat      nil
         :on-event     nil
         :on-fx-event  nil
         :tween-state  {}     ; track-name → {param-key {:tween pv :start-time t}}
         ;; SONG1 song mode: {:song <song value> :origin int-or-nil :start-bar int}
         ;; song bar = scheduler cycle − origin; origin nil = fresh start, resolved
         ;; on the next tick so bar :start-bar begins at the next whole bar.
         :song         nil
         ;; Active (export :song) capture: {:status :waiting|:recording :tail s
         ;; :start-time t0 :end-time t1} — read by the status head (REC text).
         :capture      nil
         ;; Called after a :stop song has finished (and its tail rung out).
         :on-song-end  nil
         ;; QA1: (fn [message]) — shows a track's query error on the output line.
         :on-query-error nil}))

;;; QA1 — per-track query isolation

;; [track message] pairs already reported; each is shown once. A track's entries
;; are cleared when play-track! replaces it, all of them by stop!.
(defonce ^:private reported-query-errors (atom #{}))

;; Test handle: track → onsets scheduled since the last stop!.
(defonce scheduled-counts (atom {}))

(defn query-error-message
  "Pure. Output-line text for a query error of track (:_ = the pattern result)."
  [track msg]
  (if (= track :_)
    (str "Error in pattern: " msg)
    (str "Error in track " track ": " msg)))

(defn report-query-error!
  "A track's pattern threw while being queried (scheduler or export). Reported
   once per [track message]: a console warning and the :on-query-error callback."
  [track e]
  (let [msg (or (ex-message e) (str e))
        k   [track msg]]
    (when-not (contains? @reported-query-errors k)
      (swap! reported-query-errors conj k)
      (js/console.warn "[REPuLse] query error in track" (str track) e)
      (when-let [f (:on-query-error @scheduler-state)]
        (f (query-error-message track msg))))))

(defn clear-query-errors!
  ([] (reset! reported-query-errors #{}))
  ([track] (swap! reported-query-errors
                  (fn [s] (into #{} (remove #(= track (first %))) s)))))

;; Seconds a finished :end :stop song keeps the scheduler alive so tails ring out.
(def song-release-secs 2.0)

;; A fresh song start never begins on a bar that starts less than this far ahead
;; of currentTime, so the first bar is never cut.
(def song-start-margin-secs 0.05)

;; The same margin for a fresh start that a real-time capture is waiting on.
;; The first bar is scheduled on a later tick than the one that resolves the
;; origin, and schedule-event! drops events whose time has passed, so a
;; main-thread stall longer than the margin used to lose the song's downbeat
;; from the export (flaky e2e/export-parity.spec.ts on busy CI runners).
;; An export can afford to wait: the capture starts at bar 0 whenever that is.
(def capture-start-margin-secs 0.5)

(defn first-song-bar
  "Pure. The first bar index ≥ cycle whose start time is at least margin
   seconds after now. Bar x starts at anchor-time + (x − anchor-cycle) ×
   cycle-dur (QA3 tempo anchor; the 4-arity uses the anchor 0.0 / 0)."
  ([cycle cycle-dur now margin]
   (first-song-bar cycle cycle-dur now margin 0.0 0))
  ([cycle cycle-dur now margin anchor-time anchor-cycle]
   (max cycle (int (Math/ceil (+ anchor-cycle
                                 (/ (- (+ now margin) anchor-time) cycle-dur)))))))

(defn coerce-bpm
  "Clamp BPM to the safe scheduler range [20, 640]. Invalid, NaN, or
   non-positive input falls back to 120."
  [x]
  (let [n (if (number? x) x js/NaN)]
    (cond
      (or (js/isNaN n) (not (pos? n))) 120
      (< n 20) 20
      (> n 640) 640
      :else n)))

(defn set-bpm!
  "Set the tempo in BPM. One cycle = one bar (4 beats). QA3: the change takes
   effect at the next unscheduled bar, which starts exactly where the last
   scheduled bar ends (tempo/retempo)."
  [bpm]
  (swap! scheduler-state tempo/retempo
         (if-let [ac @ctx] (.-currentTime ac) 0)
         (/ 240.0 (coerce-bpm bpm))))

(defn get-bpm []
  (/ 240.0 (:cycle-dur @scheduler-state)))

;;; Visual sync — fire highlight / beat callbacks when the sound is heard

(defn clock-snapshot
  "Sample the AudioContext and performance.now() clocks together for
   repulse.audio-clock/audible-perf-ms."
  [^js ac]
  (let [ots (when (.-getOutputTimestamp ac)
              (try (.getOutputTimestamp ac) (catch :default _ nil)))]
    {:current-time   (.-currentTime ac)
     :perf-now       (.now js/performance)
     :output-ts      (when ots
                       {:context-time     (.-contextTime ots)
                        :performance-time (.-performanceTime ots)})
     :output-latency (.-outputLatency ac)
     :base-latency   (.-baseLatency ac)}))

;;; MIDI out timestamps (Phase QA6): clock pulses and midi-out notes share one
;;; smoothed mapping from AudioContext time to performance.now() ms, so they
;;; stay aligned and snapshot jitter (up to one render quantum) does not reach
;;; the pulse spacing. Timestamp of context time t = offset + 1000·t.

(defonce ^:private midi-offset-ms (atom nil))

(defn midi-offset!
  "Update the smoothed offset from snap (once per pump / per schedule-cycle!)
   and return it. audible-perf-ms is affine in t with slope 1000, so its value
   at t = 0 is the raw offset."
  [snap]
  (swap! midi-offset-ms midi-clock/smooth-offset (clock/audible-perf-ms snap 0)))

;; Pending visual callbacks [{:at perf-ms :f fn}], drained by one rAF loop.
(defonce ^:private visual-queue (atom []))
(defonce ^:private visual-raf-id (atom nil))

(def ^:private frame-slack-ms 8)    ; half a 60 Hz frame
(def ^:private visual-stale-ms 250) ; drop callbacks this late (tab was hidden)

(defn- drain-visuals! [now]
  (let [{:keys [due pending]} (clock/split-due @visual-queue now
                                               frame-slack-ms visual-stale-ms)]
    (reset! visual-queue pending)
    (doseq [{:keys [f]} due]
      (try (f) (catch :default e (js/console.warn "[REPuLse] visual callback:" e))))
    (reset! visual-raf-id
            (when (seq pending)
              (js/requestAnimationFrame drain-visuals!)))))

(defn- schedule-visual!
  "Run f on the animation frame closest to performance.now() time at-ms."
  [at-ms f]
  (when-not (.-hidden js/document)
    (swap! visual-queue clock/enqueue {:at at-ms :f f})
    (when-not @visual-raf-id
      (reset! visual-raf-id (js/requestAnimationFrame drain-visuals!)))))

(defn clear-visuals! []
  (when-let [id @visual-raf-id]
    (js/cancelAnimationFrame id))
  (reset! visual-raf-id nil)
  (reset! visual-queue []))

(defn- schedule-event!
  "Schedule one onset event of track-name at audio time t (duration dur, in
   seconds): tween interpolation, synthesis, MIDI out, FX event hooks and the
   visual callbacks. Events already in the past are skipped."
  [ac state snap track-name ev t dur]
  (let [{:keys [cycle-dur on-beat on-event on-fx-event]} state]
    (when (> t (.-currentTime ac))
      (let [tween-st (get-in state [:tween-state track-name] {})
            value    (resolve-tweens (:value ev) tween-st t cycle-dur)]
        (play-event ac t value track-name {:dur dur :cycle-dur cycle-dur})
        ;; MIDI note output — triggered by :midi-ch key added via (midi-out ch pat)
        (when-let [midi-ch (:midi-ch (:value ev))]
          (let [value    (:value ev)
                hz       (voices/played-hz value)
                note-num (when hz (midi/hz->midi (double hz)))
                amp-v    (float (:amp value 1.0))
                velocity (min 127 (max 0 (Math/round (* amp-v 127))))
                ;; QA6: the smoothed offset shared with the MIDI clock out
                ts-on    (+ (:midi-off snap) (* 1000 t))
                ts-off   (+ ts-on (* dur 1000))]
            (when note-num
              (midi/send-note-on!  midi-ch note-num velocity ts-on)
              (midi/send-note-off! midi-ch note-num ts-off))))
        (when on-fx-event
          (on-fx-event (:value ev) t))
        (when (and on-event (:source ev) (not (preview-track/preview-track? track-name)))
          (let [src (:source ev)]
            (schedule-visual! (clock/audible-perf-ms snap t) #(on-event src))))
        (when on-beat
          (schedule-visual! (clock/audible-perf-ms snap t) on-beat))))))

;; SYN6 C4: per track, the pitches of the latest onset group and the one before
;; ({track-name {:t :cur :prev}}). Cleared by stop! and clear-track!.
(defonce glide-state (atom {}))

(defn- with-glide
  "Run voices/assign-glide over one track's onsets [[ev t dur] …] with that
   track's glide state (stored back) → the onsets, sorted by time, values with
   :glide-from where a note glides."
  [track-name onsets]
  (let [[evs st] (voices/assign-glide
                   (get @glide-state track-name)
                   (map (fn [[ev t dur]]
                          {:t t :hz (voices/event-hz (:value ev)) :value (:value ev)
                           :ev ev :dur dur})
                        onsets))]
    (swap! glide-state assoc track-name st)
    (map (fn [{:keys [ev t dur value]}] [(assoc ev :value value) t dur]) evs)))

(defn schedule-cycle! [ac state cycle]
  (let [{:keys [tracks muted cycle-dur]} state
        snap (clock-snapshot ac)
        ;; QA6: one smoothed context→performance offset per cycle for MIDI out
        snap (assoc snap :midi-off (midi-offset! snap))]
    (if-let [{s :song origin :origin start-bar :start-bar} (:song state)]
      ;; ── Song mode: the song decides which tracks sound in this bar ─────
      ;; song-onsets queries each track in song time and places the events at
      ;; song bar (cycle − origin); it returns [] in pre-roll and after the
      ;; end of a :stop song. Mute always wins (decision 8).
      ;; SMP1: a fresh start at :start-bar > 0 (play-from when stopped, a
      ;; loop-region export) keeps its pre-roll silent too — the bars before
      ;; :start-bar are not played as a lead-in.
      (when (and origin (>= (- cycle origin) (or start-bar 0)))
        (doseq [[track onsets] (group-by first
                                         (for [{:keys [track event]} (song/song-onsets s tracks muted (- cycle origin)
                                                                                        report-query-error!)]
                                           (let [whole-start (core/rat->float (:start (:whole event)))
                                                 whole-end   (core/rat->float (:end   (:whole event)))]
                                             [track event
                                              (tempo/time-at-cycle state (+ origin whole-start))
                                              (* (- whole-end whole-start) cycle-dur)])))
                [event t dur] (with-glide track (map rest onsets))]
          (swap! scheduled-counts update track (fnil inc 0))
          (schedule-event! ac state snap track event t dur)))
      ;; ── Free-running tracks (no song) ──────────────────────────────────
      (let [sp {:start [cycle 1] :end [(inc cycle) 1]}]
        (doseq [[track-name pattern] tracks]
          (when (and pattern (not (contains? muted track-name)))
            ;; Only onsets trigger: a whole that crosses a cycle boundary (or is
            ;; cut by a structure-aware combinator) also yields non-onset
            ;; fragments, which must not re-trigger the sound. Continuous (analog)
            ;; events have no :whole and are skipped here on purpose; the user is
            ;; warned about structureless signals at eval time.
            ;; QA1: a track whose query throws is skipped for this cycle and
            ;; reported once; the other tracks and the cycle counter go on.
            (when-let [evs (try (vec (core/query-onsets pattern sp))
                                (catch :default e (report-query-error! track-name e) nil))]
              (doseq [[ev t dur]
                      (with-glide
                        track-name
                        (for [ev evs]
                          (let [whole-start (core/rat->float (:start (:whole ev)))
                                whole-end   (core/rat->float (:end   (:whole ev)))]
                            [ev
                             (tempo/time-at-cycle state whole-start)
                             (* (- whole-end whole-start) cycle-dur)])))]
                (swap! scheduled-counts update track-name (fnil inc 0))
                (schedule-event! ac state snap track-name ev t dur)))))))))


(defn playing? []
  (:playing? @scheduler-state))

(defn audible-cycle
  "QA3 A2: the cycle sounding now (floor of the cycle position at the audio
   clock), or nil when not playing. Unlike :cycle (the next cycle to schedule)
   this is the bar the listener hears."
  []
  (let [state @scheduler-state]
    (when-let [ac (and (:playing? state) @ctx)]
      (max 0 (int (Math/floor (tempo/cycle-at-time state (.-currentTime ac))))))))
