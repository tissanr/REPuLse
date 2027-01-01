(ns repulse.audio
  "Audio layer public API. Owns AudioContext creation (worklet + recorder init), song mode and real-time capture (SONG1), and the transport (start!, stop!, play-track!, retire-track!). MIDI clock out (QA6) lives here too: its pump needs get-ctx. The rest lives in repulse.audio.{graph,js-voices,js-inserts,play,scheduler,meters,tempo-sync} and is re-exported here, so callers keep requiring repulse.audio. with-redefs on a re-exported var only reaches callers that go through repulse.audio."
  (:require [repulse.bus :as bus]
            [repulse.midi :as midi]
            [repulse.midi-clock :as midi-clock]
            [repulse.orbits :as orbits]
            [repulse.song :as song]
            [repulse.tempo :as tempo]
            [repulse.audio.graph :as graph]
            [repulse.audio.input :as input]
            [repulse.audio.js-inserts :as js-inserts]
            [repulse.audio.play :as play]
            [repulse.audio.scheduler :as scheduler]
            [repulse.audio.meters :as meters]
            [repulse.audio.output :as output]
            [repulse.audio.loudness-meter :as loudness-meter]
            [repulse.audio.tempo-sync :as tempo-sync]))

;;; ── Re-exports (QA7 split) ─────────────────────────────────────────
;; Public vars of the sub-namespaces, so callers keep requiring repulse.audio.
;; Atoms are shared: reset! on audio/scheduler-state hits the same atom.
;; graph
(def ctx graph/ctx)
(def worklet-node graph/worklet-node)
(def worklet-ready? graph/worklet-ready?)
(def master-gain graph/master-gain)
(def master-tap graph/master-tap)
(def analyser-node graph/analyser-node)
(def recorder-node graph/recorder-node)
(def track-nodes graph/track-nodes)
(def n-meter-slots graph/n-meter-slots)
(def meter-len graph/meter-len)
(def meter-slots graph/meter-slots)
(def assign-meter-slot graph/assign-meter-slot)
(def register-offline-graph! graph/register-offline-graph!)
;; js-inserts
(def pending-disconnects js-inserts/pending-disconnects)
(def split-due js-inserts/split-due)
;; play
(def play-event play/play-event)
(def init-offline-worklet! play/init-offline-worklet!)
(def sync-worklet! play/sync-worklet!)
;; scheduler
(def export-frames scheduler/export-frames)
(def tween-state-for scheduler/tween-state-for)
(def rearm-tweens scheduler/rearm-tweens)
(def resolve-tweens scheduler/resolve-tweens)
(def scheduler-state scheduler/scheduler-state)
(def scheduled-counts scheduler/scheduled-counts)
(def query-error-message scheduler/query-error-message)
(def report-query-error! scheduler/report-query-error!)
(def song-release-secs scheduler/song-release-secs)
(def first-song-bar scheduler/first-song-bar)
(def coerce-bpm scheduler/coerce-bpm)
(def set-bpm! scheduler/set-bpm!)
(def get-bpm scheduler/get-bpm)
(def schedule-cycle! scheduler/schedule-cycle!)
(def playing? scheduler/playing?)
(def audible-cycle scheduler/audible-cycle)
;; meters
(def heard-cycle-pos meters/heard-cycle-pos)
(def request-meters! meters/request-meters!)
(def track-audio meters/track-audio)
;; input (SMP1)
(def input-rec input/input-rec)
(def last-take input/last-take)
;; tempo-sync
(def tap! tempo-sync/tap!)
(def set-midi-sync! tempo-sync/set-midi-sync!)
;; private helpers used below
(def ^:private build-master-chain! graph/build-master-chain!)
(def ^:private debug? graph/debug?)
(def ^:private disconnect-track-node! graph/disconnect-track-node!)
(def ^:private ensure-meter-slot! graph/ensure-meter-slot!)
(def ^:private ensure-track-node! graph/ensure-track-node!)
(def ^:private free-meter-slot! graph/free-meter-slot!)
(def ^:private public-url graph/public-url)
(def ^:private recorder-ready-promise graph/recorder-ready-promise)
(def ^:private disconnect-entries! js-inserts/disconnect-entries!)
(def ^:private disconnect-track-chains! js-inserts/disconnect-track-chains!)
(def ^:private sweep-disconnects! js-inserts/sweep-disconnects!)
(def ^:private capture-start-margin-secs scheduler/capture-start-margin-secs)
(def ^:private clear-query-errors! scheduler/clear-query-errors!)
(def ^:private clear-visuals! scheduler/clear-visuals!)
(def ^:private glide-state scheduler/glide-state)
(def ^:private song-start-margin-secs scheduler/song-start-margin-secs)
(def ^:private on-meter-buffer! meters/on-meter-buffer!)


;;; Engine counters (Phase TEST2) — the worklet answers {type: "stats", id}
;;; with the WASM engine's voice and drop counters. Test/diagnostic only.

(defonce ^:private stats-counter (atom 0))
(defonce ^:private stats-pending (atom {}))   ; id -> resolve fn

(defn- on-engine-stats! [^js d]
  (let [id (.-id d)]
    (when-let [resolve (get @stats-pending id)]
      (swap! stats-pending dissoc id)
      (resolve (when (some? (.-voices d))
                 #js {:voices        (.-voices d)
                      :pending       (.-pending d)
                      :queueCapDrops (.-queueCapDrops d)
                      :voiceCapDrops (.-voiceCapDrops d)
                      :nonfiniteKills (.-nonfiniteKills d)
                      :voicesStolen  (.-voicesStolen d)})))))

(defn engine-stats
  "Promise of the live WASM engine's counters as a JS object
   {voices pending queueCapDrops voiceCapDrops nonfiniteKills voicesStolen}
   (QA6: voices = sounding voices without the stolen ones fading out;
   voiceCapDrops = new voices dropped because all fade slots were busy); resolves nil
   while the worklet is not ready (or after 2 s without an answer)."
  []
  (js/Promise.
   (fn [resolve _]
     (if-let [^js node (and @worklet-ready? @worklet-node)]
       (let [id (swap! stats-counter inc)]
         (swap! stats-pending assoc id resolve)
         (js/setTimeout (fn []
                          (when (contains? @stats-pending id)
                            (swap! stats-pending dissoc id)
                            (resolve nil)))
                        2000)
         (.. node -port (postMessage #js {:type "stats" :id id})))
       (resolve nil)))))

(defn- init-worklet!
  "Register the AudioWorkletProcessor. The main thread fetches the WASM bytes
   and transfers them as an ArrayBuffer; the worklet uses initSync to compile
   and instantiate synchronously — works on Chrome, Firefox, and Safari.
  Falls back to JS synthesis if AudioWorklet is unavailable."
  [ac]
  (if-let [worklet (.-audioWorklet ac)]
    (-> (.addModule worklet (public-url "worklet.js"))
        (.then (fn []
                 (let [node (js/AudioWorkletNode. ac "repulse-processor"
                                                  (clj->js orbits/worklet-outputs))]
                   ;; Output 0 = dry → master; outputs 1–8 = orbit sends (TL7b).
                   (.connect node @master-gain 0)
                   (orbits/connect-worklet! ac node @master-gain)
                   (reset! worklet-node node)
                   (set! (.. node -port -onmessage)
                         (fn [e]
                           (let [d (.-data e)]
                             (condp = (.-type d)
                               "ready" (do (reset! worklet-ready? true)
                                           (js/console.log "[REPuLse] audio backend: audioworklet+wasm"))
                               "error" (js/console.warn "[REPuLse] Worklet WASM error:" (.-message d))
                               "meter" (on-meter-buffer! (.-buf ^js d))
                               "stats" (on-engine-stats! d)
                               nil))))
                   ;; Fetch raw WASM bytes on the main thread and transfer the
                   ;; ArrayBuffer to the worklet.  The worklet uses initSync()
                   ;; (new WebAssembly.Module + new WebAssembly.Instance) which
                   ;; avoids every browser-specific limitation we hit before.
                   (-> (js/fetch (public-url "repulse_audio_bg.wasm"))
                       ;; QA3 A7: a 404 page must not reach the worklet as WASM.
                       (.then (fn [resp]
                                (if (.-ok resp)
                                  (.arrayBuffer resp)
                                  (throw (js/Error. (str "HTTP " (.-status resp)))))))
                       (.then (fn [buf]
                                (when debug? (js/console.log "[REPuLse] WASM fetched, initializing worklet..."))
                                (.. node -port
                                    (postMessage #js {:type "init" :wasmBytes buf}
                                                 #js [buf]))
                                (js/setTimeout
                                 (fn []
                                   (when-not @worklet-ready?
                                     (js/console.warn
                                      "[REPuLse] audio backend: clojurescript synthesis (WASM init timed out — worklet did not send 'ready' after 5 s)")))
                                 5000)))
                       (.catch (fn [e]
                                 (js/console.warn
                                  (str "[REPuLse] audio backend: clojurescript synthesis (WASM fetch failed: "
                                       (or (ex-message e) (str e)) ")"))))))))
        (.catch (fn [e]
                  (js/console.warn "[REPuLse] audio backend: clojurescript synthesis (Worklet load failed)" e))))
    (js/console.warn "[REPuLse] audio backend: clojurescript synthesis (AudioWorklet not supported)")))

(defn- make-audio-context []
  ;; Safari < 14.1 requires the webkit prefix
  (let [ctor (or (.-AudioContext js/window)
                 (.-webkitAudioContext js/window))]
    (new ctor)))

(declare on-recorder-message!)

(defn- init-recorder!
  "Load the pass-through recorder worklet and insert it between the
   output stage and the analyser. On failure the stage stays connected straight
   to the analyser and recorder-node stays nil."
  [ac]
  (reset! recorder-ready-promise
          (if-let [worklet (.-audioWorklet ac)]
            (-> (.addModule worklet (public-url "worklets/recorder-processor.js"))
                (.then (fn []
                         (let [node (js/AudioWorkletNode. ac "repulse-recorder"
                                                          #js {:numberOfInputs     1
                                                               :numberOfOutputs    1
                                                               :outputChannelCount #js [2]
                                                               :channelCount       2
                                                               :channelCountMode   "explicit"})]
                           (set! (.. node -port -onmessage) on-recorder-message!)
                           (reset! recorder-node node)
                           (output/rewire!)
                           node)))
                (.catch (fn [e]
                          (js/console.warn "[REPuLse] recorder worklet unavailable — (export :song) disabled" e)
                          nil)))
            (do (js/console.warn "[REPuLse] AudioWorklet not supported — (export :song) disabled")
                (js/Promise.resolve nil)))))

(defn get-ctx []
  (or @ctx
      (let [c (make-audio-context)]
        (reset! ctx c)
        (build-master-chain! c)
        (output/build! c)
        (loudness-meter/attach!)
        (init-worklet! c)
        (init-recorder! c)
        c)))

(defn recorder-ready
  "Promise resolving to the recorder node once loaded, or nil when unavailable."
  []
  (get-ctx)
  @recorder-ready-promise)


;;; Song mode and real-time capture (SONG1)

;; Main-thread side of an active capture: promise fns + preallocated PCM.
(defonce ^:private capture-ctl (atom nil))

(defn- arm-capture!
  "Start the recorder once the song origin is known: record from the start of
   bar :start-bar to the end of the song (:total) plus the tail."
  [ac state]
  (let [{s :song origin :origin start-bar :start-bar} (:song state)
        cap  (:capture state)
        ctl  @capture-ctl
        node @recorder-node]
    (when (and (= :waiting (:status cap)) ctl node origin)
      (let [cd          (:cycle-dur state)
            sr          (.-sampleRate ac)
            tail        (:tail cap)
            t0          (tempo/time-at-cycle state (+ origin start-bar))
            ;; SMP1: a loop-region export starts at :start-bar and its song
            ;; ends at the region's end (:total), so record total − start-bar bars
            dur         (song/song-duration-secs (assoc s :total (- (:total s) start-bar))
                                                 (/ 240.0 cd))
            t1          (+ t0 dur tail)
            ;; MST1: the recorder hears the mix after the limiter's look-ahead
            start-frame (+ (Math/round (* t0 sr)) (output/latency-frames sr))
            frames      (export-frames (+ dur tail) sr)]
        ;; Decision 3 (EXP1): every tween starts at the captured song's bar 0.
        ;; No event of the song has been scheduled yet (pre-roll bars are empty).
        (swap! scheduler-state update :tween-state rearm-tweens t0)
        (swap! capture-ctl assoc
               :left   (js/Float32Array. frames)
               :right  (js/Float32Array. frames)
               :frames frames
               :sample-rate sr)
        (.. node -port (postMessage #js {:type        "start"
                                         :startFrame  start-frame
                                         :endFrame    (+ start-frame frames)
                                         :chunkFrames sr}))
        (swap! scheduler-state assoc :capture
               {:status :recording :tail tail :start-time t0 :end-time t1})))))

(defn- resolve-song-origin!
  "Fresh song start: place bar :start-bar on the next whole bar boundary."
  [ac now]
  (let [state @scheduler-state
        sg    (:song state)]
    (when (and sg (nil? (:origin sg)))
      (let [{:keys [cycle cycle-dur anchor-time anchor-cycle]} state
            margin    (if (= :waiting (:status (:capture state)))
                        capture-start-margin-secs
                        song-start-margin-secs)
            first-bar (first-song-bar cycle cycle-dur now margin
                                      (or anchor-time 0.0) (or anchor-cycle 0))]
        (swap! scheduler-state assoc-in [:song :origin] (- first-bar (:start-bar sg)))
        (arm-capture! ac @scheduler-state)))))

(declare stop!)

(defn- song-finished?
  "True once a :stop song has played its last bar and the release has passed.
   While a capture is active the capture's \"done\" handler stops instead."
  [state now]
  (let [{s :song origin :origin} (:song state)]
    (and s origin (= :stop (:end s)) (nil? (:capture state))
         (>= now (+ (tempo/time-at-cycle state (+ origin (:total s))) song-release-secs)))))

;; QA3 A5: tick! sweeps pending-disconnects every sweep-every-ticks calls
;; (10 × 25 ms = 250 ms).
(def ^:private sweep-every-ticks 10)
(defonce ^:private tick-count (atom 0))

(defn tick! []
  (let [ac (get-ctx)]
    (when (:playing? @scheduler-state)
      (let [now (.-currentTime ac)]
        (when (zero? (mod (swap! tick-count inc) sweep-every-ticks))
          (sweep-disconnects! now))
        (resolve-song-origin! ac now)
        (let [state @scheduler-state]
          (if (song-finished? state now)
            (let [on-end (:on-song-end state)]
              (stop!)
              (when on-end (on-end)))
            (let [{:keys [cycle lookahead]} state
                  cycle-start (tempo/time-at-cycle state cycle)]
              (when (< (- cycle-start now) lookahead)
                ;; QA1: the cycle always advances, even if scheduling throws —
                ;; otherwise the same cycle is retried every tick and all goes silent.
                (try
                  (schedule-cycle! ac state cycle)
                  (catch :default e
                    (js/console.error "[REPuLse] schedule-cycle! failed:" e))
                  (finally
                    (swap! scheduler-state update :cycle inc)))))))))))

(defn set-song!
  "Activate a song value. Not playing → fresh start at :start-bar (default 0).
   Playing a song → keep the bar position (decision 6), or jump to :start-bar.
   Playing without a song → the song starts at the next unscheduled bar."
  [s {:keys [start-bar]}]
  (swap! scheduler-state
         (fn [st]
           (let [cur (:song st)]
             (cond
               (not (:playing? st))
               (assoc st :song {:song s :origin nil :start-bar (or start-bar 0)})

               (nil? cur)
               (assoc st :song {:song s :origin (- (:cycle st) (or start-bar 0))
                                :start-bar (or start-bar 0)})

               (nil? (:origin cur))
               (assoc st :song (assoc cur :song s :start-bar (or start-bar (:start-bar cur))))

               :else
               (let [old  (:song cur)
                     bar  (- (:cycle st) (:origin cur))
                     bar  (if (and (= :loop (:end old)) (>= bar 0)) (mod bar (:total old)) bar)
                     pos  (or start-bar (song/position-after-reeval s bar))]
                 (assoc st :song {:song s :origin (- (:cycle st) pos) :start-bar pos})))))))

(defn clear-song! []
  (swap! scheduler-state assoc :song nil))

(defn relocate-song!
  "Playing with a song: make `bar` the next scheduled song bar."
  [bar]
  (swap! scheduler-state
         (fn [st]
           (if-let [sg (:song st)]
             (if (:origin sg)
               (assoc st :song (assoc sg :origin (- (:cycle st) bar) :start-bar bar))
               (assoc st :song (assoc sg :start-bar bar)))
             st))))

(defn- finish-capture! [late?]
  (when-let [{:keys [kind resolve left right frames sample-rate]} @capture-ctl]
    (reset! capture-ctl nil)
    ;; Phase TEST2: a live capture (capture-live!) only records — playback
    ;; goes on. A song capture ends the song.
    (when-not (= :live kind)
      (swap! scheduler-state assoc :capture nil)
      (let [on-end (:on-song-end @scheduler-state)]
        (stop!)
        (when on-end (on-end))))
    (resolve {:left left :right right :sample-rate sample-rate
              :frames frames :late (boolean late?)})))

(defn- on-recorder-message! [^js e]
  (let [^js d (.-data e)]
    (case (.-type d)
      "chunk" (when-let [{:keys [left right frames]} @capture-ctl]
                (let [off (.-offset d)
                      n   (min (.-frames d) (- frames off))]
                  (when (pos? n)
                    (.set left  (.subarray (.-left d)  0 n) off)
                    (.set right (.subarray (.-right d) 0 n) off))))
      "done"  (finish-capture! (.-late d))
      nil)))

(defn capture!
  "Record one pass of the active song from the master output in real time.
   Requires a freshly activated song (origin not yet resolved) and a loaded
   recorder. Returns a Promise of {:left :right :sample-rate :frames :late}
   (Float32Arrays); rejects with ex-info {:cancelled true} when (stop) cancels."
  [{:keys [tail]}]
  (js/Promise.
   (fn [resolve reject]
     (let [sg (:song @scheduler-state)]
       (cond
         (nil? @recorder-node)
         (reject (ex-info "recorder unavailable" {}))

         (or (nil? sg) (some? (:origin sg)))
         (reject (ex-info "capture! needs a freshly started song" {}))

         @capture-ctl
         (reject (ex-info "an export is already running" {}))

         :else
         (do (reset! capture-ctl {:resolve resolve :reject reject})
             (swap! scheduler-state assoc :capture {:status :waiting :tail (or tail 0)})))))))

;; Phase TEST2: frames between "now" and the first recorded frame, so the
;; recorder's start frame is still ahead when the message arrives.
(def ^:private live-capture-lead-secs 0.02)

(defn capture-live!
  "Phase TEST2: record `seconds` of the live master output, starting now,
   while whatever is playing keeps playing. Uses the same recorder worklet and
   start/chunk/done protocol as (export :song :realtime). Returns a Promise of
   {:sample-rate :left :right} (Float32Arrays); rejects while another capture
   (a song export or another live capture) is armed, and when (stop) cancels."
  [seconds]
  (js/Promise.
   (fn [resolve reject]
     (let [^js node @recorder-node
           ^js ac   @ctx
           ctl      @capture-ctl]
       (cond
         (or (nil? node) (nil? ac))
         (reject (ex-info "recorder unavailable" {}))

         (not (and (number? seconds) (pos? seconds) (js/isFinite seconds)))
         (reject (ex-info (str "capture-live! needs a positive number of seconds, got " seconds) {}))

         ctl
         (reject (ex-info (if (= :live (:kind ctl))
                            "a live capture is already running"
                            "an (export :song :realtime) capture is armed — live capture refused")
                          {}))

         :else
         (let [sr     (.-sampleRate ac)
               frames (export-frames seconds sr)
               start  (Math/round (* (+ (.-currentTime ac) live-capture-lead-secs) sr))]
           (reset! capture-ctl {:kind        :live
                                :resolve     (fn [{:keys [left right sample-rate]}]
                                               (resolve {:sample-rate sample-rate
                                                         :left left :right right}))
                                :reject      reject
                                :left        (js/Float32Array. frames)
                                :right       (js/Float32Array. frames)
                                :frames      frames
                                :sample-rate sr})
           (.. node -port (postMessage #js {:type        "start"
                                            :startFrame  start
                                            :endFrame    (+ start frames)
                                            :chunkFrames sr}))))))))

(defn- cancel-capture! []
  (when-let [{:keys [reject]} @capture-ctl]
    (reset! capture-ctl nil)
    (when-let [node @recorder-node]
      (.. node -port (postMessage #js {:type "cancel"})))
    (reject (ex-info "export cancelled" {:cancelled true}))))

(defn- ensure-running!
  "Start the scheduler tick loop if not already running."
  [ac on-beat-fn on-event-fn]
  (when-not (:interval-id @scheduler-state)
    (let [now         (.-currentTime ac)
          start-cycle (int (Math/floor (tempo/cycle-at-time @scheduler-state now)))]
      (swap! scheduler-state assoc
             :playing?    true
             :cycle       start-cycle
             :on-beat     on-beat-fn
             :on-event    on-event-fn))
    (let [id (js/setInterval tick! 25)]
      (swap! scheduler-state assoc :interval-id id))
    (tick!)))

;; Phase WS5: {track-kw timeout-id} of tracks whose GainNode is ramping out
;; before it is disconnected (retire-track!).
(defonce ^:private retiring (atom {}))

(defn- cancel-retire-timers! []
  (doseq [[_ id] @retiring] (js/clearTimeout id))
  (reset! retiring {}))

(defn stop! []
  (reset! glide-state {})
  (clear-query-errors!)
  (reset! scheduled-counts {})
  (cancel-capture!)
  (cancel-retire-timers!)
  (when-let [node @worklet-node]
    (.. node -port (postMessage #js {:type "stop"})))
  ;; TL7b: every orbit back to its default size / delay-time / feedback
  (orbits/reset-orbits! @ctx)
  (when-let [id (:interval-id @scheduler-state)]
    (js/clearInterval id))
  (clear-visuals!)
  ;; Disconnect and clean up all per-track nodes
  (doseq [[_ {:keys [fx-chain] :as tn}] @track-nodes]
    (disconnect-track-node! tn)
    (doseq [{:keys [plugin]} fx-chain]
      (try (.destroy ^js plugin) (catch :default _))))
  (reset! track-nodes {})
  (reset! meter-slots {})
  ;; QA3 A5: every per-event JS chain goes with the tracks
  (disconnect-entries! @pending-disconnects)
  (reset! pending-disconnects [])
  ;; Clean up all named buses and their persistent synth writers
  (bus/cleanup-all!)
  (swap! scheduler-state assoc
         :playing?     false
         :interval-id  nil
         :tracks       {}
         :muted        #{}
         :tween-state  {}
         :song         nil
         :capture      nil))


(defn- arm-transitions!
  "Detect tween descriptors in the first cycle of pattern and record their start time.
   schedule-cycle! uses this to interpolate values per event at schedule time,
   which works uniformly for WASM synths, JS synths, and sample-based sounds."
  [track-name pattern ac]
  (swap! scheduler-state update :tween-state assoc track-name
         (tween-state-for pattern (.-currentTime ac))))

(def retire-ramp-start-secs
  "Phase WS5: a retired track's gain ramp starts this far after the
   evaluation, so the events about to play start into the ramp."
  0.05)

(def retire-ramp-secs
  "Phase WS5: length of the click-free gain ramp to 0 of a retired track."
  0.03)

(defn- ramp-gain!
  "Ramp GainNode g from its current value to `to` over [t0, t1]."
  [^js g to t0 t1]
  (let [p (.-gain g)]
    (.cancelScheduledValues p 0)
    (.setValueAtTime p (.-value p) t0)
    (.linearRampToValueAtTime p to t1)))

(defn- revive-retiring!
  "A track re-declared while its retire ramp runs: cancel the pending
   disconnect and ramp its gain back to 1."
  [ac track-name]
  (when-let [id (get @retiring track-name)]
    (js/clearTimeout id)
    (swap! retiring dissoc track-name)
    (when-let [g (get-in @track-nodes [track-name :gain-node])]
      (let [now (.-currentTime ac)]
        (ramp-gain! g 1.0 now (+ now retire-ramp-secs))))))

(defn retire-track!
  "Phase WS5: remove a track the code no longer declares, click-free. It
   leaves :tracks and :muted now (no new events are scheduled), its GainNode
   ramps to 0 (retire-ramp-start-secs → + retire-ramp-secs), then the node is
   disconnected and its FX destroyed. stop! runs when no track is left by
   then. play-track! for the same name inside the ramp revives it."
  [track-name]
  (swap! scheduler-state (fn [s] (-> s
                                     (update :tracks dissoc track-name)
                                     (update :muted disj track-name)
                                     (update :tween-state dissoc track-name))))
  (let [ac @ctx
        tn (get @track-nodes track-name)
        finish! (fn []
                  (when (and (empty? (:tracks @scheduler-state))
                             (:playing? @scheduler-state))
                    (stop!)))]
    (if (and ac tn)
      (let [g       (:gain-node tn)
            now     (.-currentTime ac)
            t0      (+ now retire-ramp-start-secs)
            t1      (+ t0 retire-ramp-secs)
            wait-ms (+ (* 1000 (+ retire-ramp-start-secs retire-ramp-secs)) 50)]
        (ramp-gain! g 0.0 t0 t1)
        (when-let [old (get @retiring track-name)] (js/clearTimeout old))
        (swap! retiring assoc track-name
               (js/setTimeout
                (fn []
                  (swap! retiring dissoc track-name)
                  (disconnect-track-chains! track-name)
                  (disconnect-track-node! tn)
                  (doseq [{:keys [plugin]} (:fx-chain tn)]
                    (try (.destroy ^js plugin) (catch :default _)))
                  ;; Only drop the entry when it still is this node.
                  (when (identical? g (get-in @track-nodes [track-name :gain-node]))
                    (swap! track-nodes dissoc track-name)
                    (free-meter-slot! track-name))
                  (finish!))
                wait-ms)))
      (do (disconnect-track-chains! track-name)
          (finish!)))))

(defn play-track!
  "Add or replace a named track. Creates a per-track GainNode if needed.
   Starts the scheduler if not already running."
  [track-name pattern on-beat-fn on-event-fn]
  (let [ac (get-ctx)]
    ;; ensure-track-node!, arm-transitions!, and the state swap do not require a
    ;; running context — they just create/connect nodes and update atoms.  Only
    ;; ensure-running! must wait for .resume() so the scheduler clock is live.
    (revive-retiring! ac track-name)
    (clear-query-errors! track-name)
    (ensure-track-node! ac track-name)
    (ensure-meter-slot! track-name)
    (arm-transitions! track-name pattern ac)
    (swap! scheduler-state update :tracks assoc track-name pattern)
    ;; The latest evaluation's callbacks win even while the scheduler already
    ;; runs: a project evaluation's on-event maps global source positions to
    ;; its buffer (SONG4) and must replace a stale one from an earlier
    ;; evaluation. nil (snippet previews) keeps the current callbacks.
    (swap! scheduler-state
           (fn [s] (cond-> s
                     on-beat-fn  (assoc :on-beat on-beat-fn)
                     on-event-fn (assoc :on-event on-event-fn))))
    (-> (.resume ac)
        (.then (fn [] (ensure-running! ac on-beat-fn on-event-fn))))))

;; Phase WS5: mute-track! / unmute-track! / solo-track! are gone — the muted
;; set is derived from the code's :mute / :solo flags on every reconciling
;; evaluation (repulse.eval-orchestrator) and never edited directly.

(defn clear-track! [track-name]
  (swap! glide-state dissoc track-name)
  (disconnect-track-chains! track-name)
  (when-let [id (get @retiring track-name)]
    (js/clearTimeout id)
    (swap! retiring dissoc track-name))
  ;; Disconnect and remove per-track node and its FX chain
  (when-let [tn (get @track-nodes track-name)]
    (disconnect-track-node! tn)
    (doseq [{:keys [plugin]} (:fx-chain tn)]
      (try (.destroy ^js plugin) (catch :default _)))
    (swap! track-nodes dissoc track-name))
  (free-meter-slot! track-name)
  (swap! scheduler-state (fn [s]
    (-> s
        (update :tracks dissoc track-name)
        (update :muted disj track-name))))
  (when (empty? (:tracks @scheduler-state))
    (stop!)))

(defn start!
  "Legacy single-pattern start: stops all tracks, starts fresh with one anonymous pattern."
  [pattern on-beat-fn on-event-fn]
  (stop!)
  (let [ac (get-ctx)]
    (.resume ac)
    (ensure-track-node! ac :_)
    (ensure-meter-slot! :_)
    (arm-transitions! :_ pattern ac)
    (let [now         (.-currentTime ac)
          start-cycle (int (Math/floor (tempo/cycle-at-time @scheduler-state now)))]
      (swap! scheduler-state assoc
             :playing?    true
             :tracks      {:_ pattern}
             :muted       #{}
             :cycle       start-cycle
             :on-beat     on-beat-fn
             :on-event    on-event-fn))
    (let [id (js/setInterval tick! 25)]
      (swap! scheduler-state assoc :interval-id id))
    (tick!)))

;;; Audio input — Phase SMP1

(defn rec!
  "(rec name cycles): record `cycles` cycles of the audio input, starting at the
   next cycle boundary (now when stopped), at the current tempo. offset —
   seconds, negative moves the take earlier. Promise of the take
   {:left :right :sample-rate :frames :grid-time :cycle :start-frame :latency}
   (see repulse.audio.input/record!)."
  [nm cycles offset]
  (let [ac (get-ctx)]
    (input/record! ac (recorder-ready)
                   {:name nm :cycles cycles :offset offset
                    :state-fn (fn [] @scheduler-state)})))

;;; MIDI clock out — Phase QA6
;;; 24 ppqn pulses on the scheduler's tempo anchor, sent ahead with
;;; output.send([0xF8], timestamp) by a 25 ms pump (it runs with the transport
;;; stopped too). repulse.midi-clock/pulse-times places them; a tempo change
;;; moves the pulse spacing at the bar where the audio changes tempo.

;; {:interval-id id :last-t s :segs {:prev seg-or-nil :cur seg}} while running
(defonce ^:private midi-clock-out (atom nil))
;; Chrome throttles timers of hidden tabs to 1 s: send further ahead there.
(def ^:private hidden-clock-window-s 1.5)

(defn- pump-midi-clock! []
  (when-let [{:keys [last-t segs]} @midi-clock-out]
    (let [^js ac (get-ctx)
          state  @scheduler/scheduler-state
          now    (.-currentTime ac)
          {:keys [prev cur] :as segs} (midi-clock/next-segments segs state)
          window (if (.-hidden js/document) hidden-clock-window-s (:lookahead state))
          ;; pulses whose time has passed are skipped, never sent in a burst
          ts     (midi-clock/pulse-times prev cur (max last-t now) (+ now window))
          off    (scheduler/midi-offset! (scheduler/clock-snapshot ac))]
      (doseq [t ts] (midi/send-clock-byte! 0xF8 (+ off (* 1000 t))))
      (swap! midi-clock-out assoc :segs segs :last-t (if (seq ts) (peek ts) last-t)))))

(defn stop-midi-clock!
  "Stop the clock-out pump and send MIDI Stop (0xFC) immediately. No
   output.clear(): it would also drop queued midi-out note-offs."
  []
  (when-let [{:keys [interval-id]} @midi-clock-out]
    (js/clearInterval interval-id)
    (reset! midi-clock-out nil)
    (midi/send-clock-byte! 0xFC nil)))

(defn start-midi-clock!
  "Send MIDI Start (0xFA) immediately, then 24 ppqn timestamped pulses. Already
   running → Stop, then Start."
  []
  (stop-midi-clock!)
  (midi/send-clock-byte! 0xFA nil)
  (reset! midi-clock-out {:last-t      (.-currentTime ^js (get-ctx))
                          :segs        (midi-clock/next-segments nil @scheduler/scheduler-state)
                          :interval-id (js/setInterval pump-midi-clock! 25)})
  (pump-midi-clock!))
