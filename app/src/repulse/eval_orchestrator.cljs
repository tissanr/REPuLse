(ns repulse.eval-orchestrator
  "Evaluation entry point, diagnostics, and live slider patching.
   Responsibility: own evaluate!, set-diagnostics!, track reconciliation
   (Phase WS5) and all editor code-patching logic for slider updates.
   Exports: evaluate!, evaluate-project!, evaluate-whole!, evaluate-in-context!,
            set-diagnostics!, declared-flags, track-flag-patch-and-eval!,
            slider-patch-and-eval!, fx-slider-patch-and-eval!,
            fx-select-patch-and-eval!, per-track-fx-slider-patch-and-eval!,
            per-track-fx-select-patch-and-eval!,
            begin-slider-drag!, end-slider-drag! (WS1: one undo step per drag),
            inline-slider-patch-and-eval! (WS3: inline (slider …) widget drags)"
  (:require [repulse.lisp.core :as lisp]
            [repulse.lisp.reader :as reader]
            [repulse.lisp.eval :as leval]
            [repulse.core :as core]
            [repulse.audio :as audio]
            [repulse.audio.loudness-meter :as loudness-meter]
            [repulse.samples :as samples]
            [repulse.sound-check :as sound-check]
            [repulse.voices :as voices]
            [repulse.orbits :as orbits]
            [repulse.synth :as synth]
            [repulse.fx :as fx]
            [repulse.env.builtins :as builtins]
            [repulse.env.builtins.fx :as b-fx]
            [repulse.env.builtins.tracks :as b-tracks]
            [repulse.env.builtins.viz :as b-viz]
            [repulse.tracks-model :as tracks-model]
            [repulse.song :as song]
            [repulse.song-transport :as song-transport]
            [repulse.project :as project]
            [repulse.project-eval :as project-eval]
            [repulse.ui.editor :as editor]
            [repulse.ui.buffers :as buffers]
            [repulse.ui.slider-model :as sm]
            [repulse.lisp-patcher :as patcher]
            [repulse.ai.tools :as ai-tools]
            [repulse.history-store :as history-store]
            [repulse.session :as session]
            [clojure.string :as cstr]
            ["@codemirror/lint" :refer [setDiagnostics]]
            ["@codemirror/state" :refer [Transaction]]
            ["@codemirror/commands" :refer [isolateHistory]]))

;;; Owned atoms

;; Phase WS5: {track-kw {:mute? :solo?}} declared by the last reconciling
;; evaluation (:_ included, unflagged). The inspector reads its M/S state from
;; here — it is the code's view, never a second store.
(defonce declared-flags (atom {}))

(defonce ^:private slider-timeout (atom nil))

;; Incremented on every evaluate! — a deferred unknown-sound report is dropped
;; when a newer evaluation has happened in the meantime.
(defonce ^:private eval-generation (atom 0))

;;; Callbacks from app.cljs — populated via init! before evaluate! is called.

(defonce ^:private cbs (atom {}))

;;; Silent evaluation for AI agent preview

(defn evaluate-in-context!
  "Evaluate REPuLse-Lisp code silently (no audio, no UI side-effects).
   Returns {:ok true :event-count N :duration-bars 1} or {:ok false :error msg}."
  [code]
  ;; track/song/play-from/export only collect into song-transport's pending
  ;; atoms; nothing is activated here, so the AI preview stays silent.
  (song-transport/reset-pending!)
  (b-fx/reset-master-run!)
  (reset! builtins/eval-warnings [])
    (b-viz/reset-calls!)
  (try
    (builtins/ensure-env!)
    (let [env    @builtins/env-atom
          result (lisp/eval-string code env)]
      (if (lisp/eval-error? result)
        {:ok false :error (:message result)}
        (let [val (:result result)]
          (if (core/pattern? val)
            (let [events (core/query val (core/cycle-span 0))]
              {:ok true :event-count (count events) :duration-bars 1})
            {:ok true :event-count 0 :duration-bars 0 :value (pr-str (leval/deep-unwrap val))}))))
    (catch :default e
      {:ok false :error (.-message e)})
    (finally
      (song-transport/reset-pending!)
      (b-fx/reset-master-run!)
      (reset! builtins/eval-warnings [])
    (b-viz/reset-calls!))))

(declare track-flag-patch-and-eval!)

(defn init!
  "Wire app-level callback fns into this module.
   Must be called during app init before the first evaluation.
   config — {:on-beat-fn f :make-stop-fn-fn f :set-playing!-fn f :set-output!-fn f}"
  [{:keys [on-beat-fn make-stop-fn-fn set-playing!-fn set-output!-fn]}]
  (reset! cbs {:on-beat      on-beat-fn
               :make-stop-fn make-stop-fn-fn
               :set-playing! set-playing!-fn
               :set-output!  set-output!-fn})
  ;; Wire the silent eval function for the AI agent eval_preview tool.
  (reset! ai-tools/eval-preview-fn evaluate-in-context!)
  ;; WS5: mute!/unmute!/solo! from the command bar patch the code.
  (reset! b-tracks/flag-edit-ref (fn [k flag on?] (track-flag-patch-and-eval! k flag on?)))
  ;; (upd) / Ctrl+. / F9 reconciles when the buffer is the whole program.
  (reset! b-tracks/single-buffer-ref
          #(= 1 (count (:buffers (buffers/current-project)))))
  ;; A finished (song … :end :stop) stops itself — reflect that in the UI.
  (swap! audio/scheduler-state assoc :on-song-end
         (fn []
           (editor/clear-highlights!)
           (set-playing!-fn false)
           (set-output!-fn "song finished" :idle)))
  ;; QA1: a track whose query throws while playing is reported once.
  (swap! audio/scheduler-state assoc :on-query-error
         (fn [msg] (set-output!-fn msg :error))))

;;; Diagnostics

(defn set-diagnostics!
  "Push a single error diagnostic into the editor, or clear all diagnostics.
   Pass nil for from/to/message to clear."
  [view from to message]
  (let [diags (if (and from to (< from to))
                #js [#js {:from from :to to :severity "error" :message message}]
                #js [])]
    (.dispatch view (setDiagnostics (.-state view) diags))))

(defn- set-warning-diagnostics!
  "Replace editor diagnostics with warning-severity entries [{:from :to :message}]."
  [view diags]
  (.dispatch view (setDiagnostics (.-state view)
                                  (clj->js (mapv #(assoc % :severity "warning") diags)))))

;;; Unknown sound names

(defn- report-unknown-sounds!
  "Warn about sound keywords in the tracks just evaluated that nothing can play
   (they fall back to a quiet 440 Hz sine). Waits for in-flight sample manifest
   loads so banks that are still loading are not reported. Appends the warning
   to base-msg in the output line and marks each occurrence in the editor.
   extra-diags (WS3 slider warnings) are kept in front of its own diagnostics."
  [extra-diags track-names code base-msg set-output!]
  (let [gen @eval-generation]
    (samples/when-loaded!
     (fn []
       (when (= gen @eval-generation)
         (let [tracks   (:tracks @audio/scheduler-state)
               pats     (keep #(get tracks %) track-names)
               unknown  (concat
                         (sound-check/unknown-sounds
                          pats
                          #(or (synth/lookup-synth %)
                               (samples/has-bank? (samples/resolve-keyword %)))
                          (samples/bank-names))
                         ;; SYN6 D2: unknown (synth …) voices play a sine.
                         (map #(assoc % :voice? true)
                              (sound-check/unknown-voices
                               pats
                               #(or (contains? voices/synth-voices %)
                                    (synth/lookup-synth %)))))]
           (when (seq unknown)
             (let [msgs (map #(if (:voice? %)
                                (sound-check/voice-warning-message %)
                                (sound-check/warning-message %))
                             unknown)]
               (set-output! (str (when base-msg (str base-msg " — "))
                                 "Warning: " (cstr/join "; " msgs))
                            :warning)
               (when-let [view @editor/editor-view]
                 (set-warning-diagnostics!
                  view
                  (concat extra-diags
                          (for [[entry msg] (map vector unknown msgs)
                                r           (sound-check/keyword-ranges code (:name entry))]
                            (assoc r :message msg)))))))))))))

;;; Continuous signals without structure

(defn- report-structureless-signals!
  "Warn about tracks (just evaluated) whose pattern yields continuous signal
   events: those have no onsets, so nothing sounds. Runs once per evaluation.
   Appends to the current output line, like the unknown-sound warning."
  [track-names last-output set-output!]
  (let [tracks (:tracks @audio/scheduler-state)
        bad    (filter (fn [tn]
                         (when-let [pat (get tracks tn)]
                           (try (sound-check/has-analog-events? pat)
                                (catch :default _ false))))
                       track-names)
        msgs   (map sound-check/structure-warning-message bad)]
    (when (seq msgs)
      (doseq [m msgs] (js/console.warn "[REPuLse]" m))
      (set-output! (str (when @last-output (str @last-output " — "))
                        "Warning: " (cstr/join "; " msgs))
                   :warning))))

;;; Out-of-range orbits (Phase TL7b)

(def ^:private orbit-scan-cycles
  "Cycles of each evaluated track scanned for out-of-range :orbit values."
  8)

(defn- report-orbit-warnings!
  "Warn once per evaluation about :orbit values outside 0–3 in the tracks just
   evaluated (they are clamped, e.g. `orbit 7 is out of range 0–3; using 3`).
   Appends to the current output line, like the structureless-signal warning."
  [track-names last-output set-output!]
  (let [tracks (:tracks @audio/scheduler-state)
        msgs   (orbits/orbit-warnings (keep #(get tracks %) track-names)
                                      (fn [pat c] (vec (core/query pat (core/cycle-span c))))
                                      orbit-scan-cycles)]
    (when (seq msgs)
      (doseq [m msgs] (js/console.warn "[REPuLse]" m))
      (set-output! (str (when @last-output (str @last-output " — "))
                        "Warning: " (cstr/join "; " msgs))
                   :warning))))

;;; Slider clamp warnings (Phase WS3)

(defn- slider-warning-diags
  "Diagnostics [{:from :to :message}] for the active editor buffer from the
   collected eval warnings. Project mode maps global ranges to their buffer."
  [warnings project bases]
  (vec
    (for [{:keys [from to message]} warnings
          :when (and from to)
          :let [loc (if project
                      (when-let [l (project/locate bases from to)]
                        (when (= (:buffer l) (buffers/active-name)) l))
                      {:from from :to to})]
          :when loc]
      {:from (:from loc) :to (:to loc) :message message})))

(defn- report-slider-warnings!
  "Append the eval warnings (distinct messages) to the output line and mark
   them in the editor. Returns nothing; no-op without warnings."
  [diags last-output set-output!]
  (when-let [ws (seq @builtins/eval-warnings)]
    (let [msgs (distinct (map :message ws))]
      (doseq [m msgs] (js/console.warn "[REPuLse]" m))
      (set-output! (str (when @last-output (str @last-output " — "))
                        "Warning: " (cstr/join "; " msgs))
                   :warning)
      (when-let [view @editor/editor-view]
        (set-warning-diagnostics! view diags)))))

;;; Evaluation

;; Offset bases of the last successful project evaluation (Phase SONG4).
(defonce last-bases (atom {"main" 0}))

;; Buffers run by the last successful project evaluation, main first, then the
;; ones it pulled in with `use` (repulse.project-eval/run-project :order).
(defonce last-order (atom []))

(defn- project-highlighter
  "on-event callback for a project evaluation: map a global source range back
   to its buffer and highlight it only when that buffer is shown."
  [bases]
  (fn [src]
    (when-let [{:keys [buffer from to]} (project/locate bases (:from src) (:to src))]
      (when (= buffer (buffers/active-name))
        (editor/highlight-range! {:from from :to to})))))

(defn- report-eval-error!
  "Show an evaluation error: diagnostic + output line. In project mode the
   global position is mapped to its buffer, which becomes active."
  [result project set-output!]
  (editor/clear-highlights!)
  (let [{:keys [from to]} (:source result)
        msg (:message result)]
    (if project
      (let [loc (project/locate (project/offset-bases project) from to)
            buf (or (:buffer loc) (:main project))]
        (when (and (:buffer loc) (not= buf (buffers/active-name)))
          (buffers/switch-to! buf))
        (buffers/clear-all-diagnostics!)
        (when-let [view @editor/editor-view]
          (when loc (set-diagnostics! view (:from loc) (:to loc) msg)))
        (set-output! (if (= buf (:main project))
                       (str "Error: " msg)
                       (str "Error in :" buf ": " msg))
                     :error))
      (do
        (when-let [view @editor/editor-view]
          (set-diagnostics! view from to msg))
        (set-output! (str "Error: " msg) :error)))))

(defn- def-final?
  "True when the last top-level form of code is a (def …): its value is a
   binding, not something to play (Phase WS5 — a buffer of only defs plays
   nothing)."
  [code]
  (try
    (let [form (last (reader/read-all (or code "")))]
      (and (seq? form)
           (= "def" (str (leval/unwrap (first form))))))
    (catch :default _ false)))

(defn- reconcile!
  "Phase WS5: make the scheduler match the declared tracks
   [[kw {:mute? :solo?}] …] — retire every other (non-preview) track and
   rebuild the muted set from the flags. Returns true when nothing is declared."
  [declared]
  (let [{:keys [retire]} (tracks-model/plan (set (keys (:tracks @audio/scheduler-state)))
                                            (set (map first declared)))]
    (doseq [k retire] (audio/retire-track! k))
    (swap! audio/scheduler-state assoc :muted (tracks-model/muted-set declared))
    (reset! declared-flags (into {} declared))
    (empty? declared)))

(declare evaluate-staged*)

(defn- evaluate*
  "QA3 A4: global (fx …) calls are staged while the code runs and applied only
   when the evaluation succeeds (fx/commit-staging!); a failed or throwing
   evaluation discards them. A nested evaluation joins the outer staging."
  [code opts]
  (if (some? @fx/staging)
    (evaluate-staged* code (assoc opts ::nested? true))
    (do (fx/begin-staging!)
        (try
          (evaluate-staged* code opts)
          (finally
            ;; no-op after commit-staging!; discards on error or throw
            (fx/discard-staging!))))))

(defn- reset-eval-state!
  "Per-evaluation resets before the code runs."
  []
  (swap! eval-generation inc)
  (builtins/ensure-env!)
  ;; Global FX are no longer reset here (QA3 A4): they are reset by
  ;; fx/commit-staging! once the evaluation succeeded, so removed or partial
  ;; (fx ...) calls still cannot inherit values from an earlier evaluation.
  ;; Clear per-evaluation duplicate-track detector
  (reset! builtins/seen-tracks #{})
  ;; Clear the per-evaluation eval warnings (Phase WS3: slider clamps)
  (reset! builtins/eval-warnings [])
  (b-viz/reset-calls!)
  ;; Clear the per-evaluation (master …) state (Phase WS2)
  (b-fx/reset-master-run!)
  ;; Clear tracks/song/play-from/export collected by the previous evaluation
  (song-transport/reset-pending!)
  (reset! b-tracks/whole-buffer-upd nil))

(defn- run-code
  "Evaluate the code (or the project) in env → {:value :bases :order}.
   Project mode (Phase SONG4): evaluate from the main buffer with `use`
   enabled; every source position is global (offset per buffer).
   WS5: mute!/unmute!/solo! refuse to run inside a reconciling eval."
  [code project reconcile? env]
  (reset! b-tracks/reconciling? (boolean reconcile?))
  (try
    (if project
      (project-eval/run-project project env)
      {:value (lisp/eval-string code env)})
    (finally (reset! b-tracks/reconciling? false))))

(defn- result-value
  "The value to play or show for a successful evaluation."
  [result run-song reconcile? project code]
  ;; WS2: `(song …)` followed by `(master …)` still reports the song.
  (let [v (:result result)]
    (cond
      (and run-song (b-fx/master-result? v)) run-song
      ;; WS5: a trailing (def …) binds, it doesn't play
      (and reconcile? (core/pattern? v)
           (def-final? (if project (project/code-of project (:main project)) code)))
      nil
      :else v)))

(defn- probe-new-tracks
  "QA1 decision 3: query every new track (and a pattern result) for cycle 0
   before anything starts. A throw is an eval error; nothing is activated or
   retired. Returns the probe error or nil."
  [val]
  (sound-check/probe-error
   (cond-> @song-transport/pending-tracks
     (core/pattern? val) (conj [:_ val])
     (and (map? val) (not (core/pattern? val))
          (or (:note val) (:bank val) (:synth val)))
     (conj [:_ (core/pure val)]))))

(defn- report-probe-error!
  [{:keys [track message from to]} project set-output!]
  (let [msg (if (= track :_)
              (str "pattern fails at cycle 0: " message)
              (str "track " track " fails at cycle 0: " message))
        src (if from
              {:from from :to to}
              (select-keys (get @song-transport/pending-track-srcs track) [:from :to]))]
    (song-transport/reset-pending!)
    (report-eval-error! {:message msg :source src} project set-output!)
    {:ok? false :error msg}))

(defn- commit-success!
  "QA3 A4: the evaluation succeeded — apply its staged global (fx …) calls (a
   whole program resets the master chain first), remember the project layout
   and clear stale diagnostics."
  [val project reconcile? bases order opts]
  (when-not (::nested? opts)
    (fx/commit-staging! (boolean (or reconcile? @b-tracks/whole-buffer-upd)))
    ;; MST1: the meter's integrated loudness counts from the last evaluation
    (loudness-meter/reset-integrated!))
  (when project
    (reset! last-bases bases)
    (reset! last-order order))
  ;; Clear stale diagnostics only when there is a real result.
  ;; A nil val means the command handled output itself (e.g. (upd), (stop))
  ;; and may have already set its own diagnostics — don't clobber them.
  (if project
    (buffers/clear-all-diagnostics!)
    (when (some? val)
      (when-let [view @editor/editor-view]
        (set-diagnostics! view nil nil nil)))))

(defn- show-result!
  "Play or display the evaluation's value. Tracks were already activated."
  [val run-song {:keys [on-beat on-event set-playing! set-output! underscore?]}]
  (cond
    ;; Song value — tracks were activated under it above
    (song/song? val)
    (set-output! (str "song: " (count (:sections val)) " sections · "
                      (song/song-length val) " bars · "
                      (.toFixed (song/song-duration-secs val (audio/get-bpm)) 1)
                      " s at " (Math/round (audio/get-bpm)) " BPM"
                      (let [cnt (fn [k] (reduce + (map (comp count k) (:sections val))))
                            pl  (fn [n w] (when (pos? n) (str " · " n " " w (when (> n 1) "s"))))]
                        (str (pl (cnt :automations) "automation")
                             (pl (cnt :fills) "fill")))
                      " · :end :"
                      (name (:end val)))
                 :success)

    ;; Pattern — the anonymous :_ track (legacy single-pattern mode).
    ;; WS5 decision 4: no stop! — :_ is hot-swapped in place next to
    ;; the named tracks, keeping the cycle position. play-track!
    ;; creates the track node so :track-fx (per-track fx in ->>) apply.
    (core/pattern? val)
    (do
      ;; replaces stop!'s old job of leaving song mode
      (when-not run-song (audio/clear-song!))
      (audio/play-track! :_ val on-beat on-event)
      (fx/apply-track-effects! :_ (:track-fx val))
      (vreset! underscore? true)
      (set-playing! true)
      (set-output! "playing pattern — Alt+Enter to re-evaluate, (stop) to stop" :success))

    ;; Plain event-value map: (sound :tabla 0), (noise), (fm :c4), etc.
    ;; Auto-wrap in pure so users don't need to write (pure (fm :c4)).
    (and (map? val) (or (:note val) (:bank val) (:synth val)))
    (do
      (when-not run-song (audio/clear-song!))
      (audio/play-track! :_ (core/pure val) on-beat on-event)
      (vreset! underscore? true)
      (set-playing! true)
      (set-output! "playing — Alt+Enter to re-evaluate, (stop) to stop" :success))

    ;; stop fn was called directly — handled inside stop fn
    (nil? val)
    nil

    ;; Pre-formatted string (e.g. sample-banks, track ops) — display as-is
    (string? val)
    (set-output! val :success)

    :else
    (set-output! (str "=> " (pr-str (leval/deep-unwrap val))) :success)))

(defn- hot-swap-underscore!
  "Legacy :_ track hot-swap. When the last form is not a pattern (e.g.
   (defsynth lfo ...) follows (def bass ...)), the scheduler's :_ track is never
   updated because no play-track! call is made. After evaluation, if :_ is
   active and this evaluation (re)defined exactly one pattern, update :_ with it
   so slider changes and re-evaluations are reflected immediately. Only defs
   bound by *this* evaluation count: *defs* outlives the buffer, so a stale def
   from an earlier buffer must not replace the playing pattern when the command
   bar evaluates e.g. a number."
  [val env defs-before {:keys [on-beat on-event underscore?]}]
  (when (and (not (core/pattern? val))
             (contains? (:tracks @audio/scheduler-state) :_))
    (when-let [pat (song-transport/hot-swap-def
                    defs-before (some-> (:*defs* env) deref))]
      (audio/play-track! :_ pat on-beat on-event)
      (fx/apply-track-effects! :_ (:track-fx pat))
      (vreset! underscore? true))))

(defn- reconcile-declared!
  "Reconciliation (Phase WS5): what plays is exactly what the code declares.
   (upd) / F9 in a single-buffer project evaluated the whole program too."
  [val activated reconcile? {:keys [set-playing! set-output! underscore?]}]
  (when-let [upd-eval (or (when reconcile? {})
                          @b-tracks/whole-buffer-upd)]
    (let [declared (cond-> activated
                     (or @underscore? (:underscore? upd-eval))
                     (conj [:_ {:mute? false :solo? false}]))]
      (when (reconcile! declared)
        (set-playing! false)
        (when-not (string? val)
          (set-output! "nothing to play" :success))))))

(defn- report-track-warnings!
  "Warnings about this evaluation's tracks: continuous signals with no rhythm,
   orbits outside 0–3 (TL7b), unknown sound names. Tracks defined by this
   evaluation, plus the anonymous :_ track. In project mode the unknown-sound
   ranges are placed in the active buffer."
  [slider-diags code project last-output set-output!]
  (report-structureless-signals! (sort (conj @builtins/seen-tracks :_))
                                 last-output set-output!)
  (report-orbit-warnings! (sort (conj @builtins/seen-tracks :_))
                          last-output set-output!)
  (report-unknown-sounds! slider-diags
                          (conj @builtins/seen-tracks :_)
                          (if project
                            (or (project/code-of project (:active project)) "")
                            code)
                          @last-output set-output!))

(defn- evaluate-staged* [code {:keys [project reconcile?] :as opts}]
  (let [{:keys [on-beat make-stop-fn set-playing!]} @cbs
        ;; Remember the last output message so an unknown-sound warning can be
        ;; appended to it rather than replacing it.
        last-output (volatile! nil)
        set-output! (fn [msg status]
                      (vreset! last-output msg)
                      ((:set-output! @cbs) msg status))]
    (reset-eval-state!)
    ;; Keep stop fn up to date (in case env was reset)
    (let [env    (assoc @builtins/env-atom "stop" (make-stop-fn))
          defs-before (some-> (:*defs* env) deref)
          {result :value bases :bases order :order} (run-code code project reconcile? env)
          on-event (if project (project-highlighter bases) editor/highlight-range!)]
      (if (lisp/eval-error? result)
        ;; WS5 decision 3: an error retires nothing and changes no mute state.
        (do (report-eval-error! result project set-output!)
            {:ok? false :error (:message result)})
        (let [slider-diags (slider-warning-diags @builtins/eval-warnings project bases)
              run-song @song-transport/pending-song
              val      (result-value result run-song reconcile? project code)
              probe    (probe-new-tracks val)]
          (if probe
            (report-probe-error! probe project set-output!)
            (let [ctx {:on-beat      on-beat
                       :on-event     on-event
                       :set-playing! set-playing!
                       :set-output!  set-output!
                       :underscore?  (volatile! false)}]
              (commit-success! val project reconcile? bases order opts)
              ;; SONG1: start the tracks collected during evaluation (under the
              ;; buffer's song, if any), then apply (play-from …) / (export :song).
              ;; WS5: returns the declared tracks with their :mute/:solo flags.
              (let [activated (song-transport/activate-buffer! {:on-beat      on-beat
                                                                :on-event     on-event
                                                                :set-playing! set-playing!})]
                (show-result! val run-song ctx)
                ;; WS2: one-time console hint for master + top-level (fx …)
                (b-fx/loose-fx-hint!)
                (hot-swap-underscore! val env defs-before ctx)
                (reconcile-declared! val activated reconcile? ctx)
                ;; WS3: clamped (slider …) values; FX1: unknown fx parameters and
                ;; values. Last, so no later status line ("nothing to play")
                ;; overwrites them.
                (report-slider-warnings! slider-diags last-output set-output!))
              (report-track-warnings! slider-diags code project last-output set-output!)
              {:ok? true})))))))

(defn evaluate!
  "Evaluate a single code string (command bar, (upd), tap, demos, …).
   Not recorded in the eval history (Phase SK2, K1). Never reconciles: one-off
   commands must not tear down the running set (Phase WS5). The exception is
   (upd) in a single-buffer project, which evaluates the whole program."
  [code]
  (evaluate* code nil)
  nil)

;;; Tempo changes outside the code write the code

(defn- bpm-target
  "{:buffer name-or-nil :code str} to write the tempo into: of the buffers the
   program runs (main, then those it `use`s in the last evaluation), the first
   holding a (bpm …) form, else the main buffer. A buffer the program does not
   run is never written — its (bpm …) would not take effect and the edit would
   happen out of sight. Without a project (embed) the editor's own doc."
  []
  (if (buffers/active-name)
    (let [{:keys [main buffers]} (buffers/current-project)
          by-name  (into {} (map (juxt :name identity)) buffers)
          run      (keep by-name (distinct (cons main @last-order)))
          has-bpm? #(patcher/find-param-num (:code %) 0 (count (:code %)) "bpm")]
      (when-let [{:keys [name code]} (or (first (filter has-bpm? run))
                                         (by-name main))]
        {:buffer name :code code}))
    (when-let [view @editor/editor-view]
      {:buffer nil :code (.. view -state -doc (toString))})))

(defn write-bpm-to-code!
  "Write bpm into the code's (bpm …) form (inserted as the first line when
   there is none) as one undo step, so the next Alt+Enter keeps the tempo set
   by the BPM field, tap or command bar. Does not re-evaluate: the tempo is
   already running."
  [bpm]
  (when-let [{:keys [buffer code]} (bpm-target)]
    (when-let [{:keys [from to insert]} (patcher/bpm-edit code bpm)]
      (let [spec #js {:changes     #js {:from from :to to :insert insert}
                      :annotations #js [(.of isolateHistory "full")]}]
        (if buffer
          (buffers/dispatch-in! buffer spec)
          (when-let [view @editor/editor-view] (.dispatch view spec)))))))

(defn evaluate-command!
  "Command bar and tap button: evaluate! and, when the evaluation changed the
   tempo ((bpm n), (tap!)), write the new tempo into the code."
  [code]
  (let [before (audio/get-bpm)]
    (evaluate! code)
    (let [after (audio/get-bpm)]
      (when (> (Math/abs (- after before)) 1e-9)
        (write-bpm-to-code! after)))))

(defn evaluate-whole!
  "Evaluate a whole single-buffer program and reconcile the tracks to it
   (Phase WS5) — the embed editor's Alt+Enter / play."
  [code]
  (evaluate* code {:reconcile? true})
  nil)

(defn evaluate-project!
  "Evaluate the whole project starting from its main buffer (Alt+Enter, play
   button, slider re-evaluation) — Phase SONG4. Records the result in the eval
   history unless :record? is false (Phase SK2; slider re-evals pass false).
   Reconciles the scheduled tracks to the code (Phase WS5)."
  ([] (evaluate-project! {:record? true}))
  ([{:keys [record?]}]
   (let [p (buffers/current-project)
         r (evaluate* (project/code-of p (:main p)) {:project p :reconcile? true})]
     (when record?
       (history-store/record-eval! (session/build-session-snapshot)
                                   (:ok? r) (:error r)))
     nil)))

;;; Code patching for live slider updates

(defn- fmt-num [v]
  (if (== v (Math/round v)) (str (int v)) (.toFixed v 2)))

;; Slider drag session (Phase WS1): the doc string at drag start, or nil.
;; While set, slider patches stay out of the undo history; end-slider-drag!
;; then records the whole drag as one history event.
(defonce ^:private drag-origin (atom nil))

(defn begin-slider-drag!
  "Start a slider drag (or a one-step keyboard change) on the main editor."
  []
  (when-let [view @editor/editor-view]
    (reset! drag-origin (.. view -state -doc (toString)))))

(defn- no-history [] (.of (.-addToHistory Transaction) false))

(defn- schedule-slider-eval!
  "Debounced (150 ms) re-evaluation after a slider patch."
  []
  (when @slider-timeout (js/clearTimeout @slider-timeout))
  (reset! slider-timeout
    (js/setTimeout
      (fn []
        (reset! slider-timeout nil)
        (evaluate-project! {:record? false}))
      150)))

(defn- clamp-to-slider
  "Clamp v into the (slider …) range of a finder result r (WS3); v otherwise."
  [r v]
  (let [{:keys [min max]} (:slider r)]
    (if (and (number? min) (number? max))
      (cljs.core/max min (cljs.core/min max v))
      v)))

(defn- dispatch-replace! [view from to text]
  (.dispatch view
    (if @drag-origin
      #js {:changes #js {:from from :to to :insert text}
           :annotations #js [(no-history)]}
      #js {:changes #js {:from from :to to :insert text}})))

(defn end-slider-drag!
  "Finish a slider drag: revert the buffer to its drag-start text without
   history, then re-apply the net change as exactly one (isolated) undo event.
   The buffer text is unchanged; only the history is collapsed."
  []
  (when-let [orig @drag-origin]
    (reset! drag-origin nil)
    (when-let [view @editor/editor-view]
      (let [cur (.. view -state -doc (toString))]
        (when-let [back (sm/text-diff cur orig)]
          (.dispatch view #js {:changes (clj->js back)
                               :annotations #js [(no-history)]})
          (let [fwd (sm/text-diff orig cur)]
            (.dispatch view #js {:changes (clj->js fwd)
                                 :annotations #js [(.of isolateHistory "full")]})))))))

(defn- patch-param-in-editor!
  "Replace the number in the first (param-name NUMBER) form at or after
   the position of :track-name in the editor, using a paren-aware scanner."
  [track-name param-name new-val]
  (when-let [view @editor/editor-view]
    (let [doc         (.. view -state -doc (toString))
          track-kw    (str ":" track-name)
          scope-start (let [p (.indexOf doc track-kw)] (if (>= p 0) p 0))]
      (when-let [{:keys [from to] :as r} (patcher/find-param-num doc scope-start (.-length doc) param-name)]
        (dispatch-replace! view from to (fmt-num (clamp-to-slider r new-val)))))))

(defn slider-patch-and-eval! [track-name param-name new-val]
  (patch-param-in-editor! track-name param-name new-val)
  (schedule-slider-eval!))

(defn- patch-fx-param-in-editor!
  "Update or insert a param in a (fx :effect-name ...) call. With `at` (char
   offset of the form's open paren) only that form is edited; a stale `at`
   writes nothing. Without `at` the first matching form in the buffer is used."
  [effect-name param-name new-val at]
  (when-let [view @editor/editor-view]
    (let [doc (.. view -state -doc (toString))]
      (when-let [{:keys [from to insert] :as edit}
                 (patcher/fx-param-edit doc effect-name param-name (fmt-num new-val)
                                        (= param-name (get sm/FX-PRIMARY-PARAM effect-name))
                                        at)]
        (dispatch-replace! view from to
                           (if (:slider edit)
                             (fmt-num (clamp-to-slider edit new-val))
                             insert))))))

(defn fx-slider-patch-and-eval!
  ([effect-name param-name new-val]
   (fx-slider-patch-and-eval! effect-name param-name new-val nil))
  ([effect-name param-name new-val at]
   (fx/set-param! effect-name param-name new-val)
   (patch-fx-param-in-editor! effect-name param-name new-val at)
   (schedule-slider-eval!)))

(defn- patch-fx-keyword-param-in-editor!
  "Update or insert a keyword param in a (fx :effect-name ...) call (see
   patch-fx-param-in-editor! for `at`)."
  [effect-name param-name new-val at]
  (when-let [view @editor/editor-view]
    (let [doc (.. view -state -doc (toString))]
      (when-let [{:keys [from to insert]}
                 (patcher/fx-keyword-param-edit doc effect-name param-name
                                                (str ":" new-val) at)]
        (dispatch-replace! view from to insert)))))

(defn fx-select-patch-and-eval!
  ([effect-name param-name new-val]
   (fx-select-patch-and-eval! effect-name param-name new-val nil))
  ([effect-name param-name new-val at]
   (fx/set-param! effect-name param-name new-val)
   (patch-fx-keyword-param-in-editor! effect-name param-name new-val at)
   (schedule-slider-eval!)))

(defn- patch-per-track-fx-param-in-editor!
  "Update or insert a param in (fx :effect-name ...) scoped to (track :track-name ...)."
  [track-name effect-name param-name new-val]
  (when-let [view @editor/editor-view]
    (let [doc         (.. view -state -doc (toString))
          track-kw    (str "(track :" track-name)
          track-start (.indexOf doc track-kw)]
      (when (>= track-start 0)
        (let [scope-end (let [p (.indexOf doc "(track :" (inc track-start))]
                          (if (>= p 0) p (.-length doc)))
              primary?  (= param-name (get sm/FX-PRIMARY-PARAM effect-name))
              fmtd      (fmt-num new-val)
              result    (or (patcher/find-fx-named-param-num doc track-start scope-end effect-name param-name)
                            (when primary?
                              (patcher/find-fx-pos-param-num doc track-start scope-end effect-name)))]
          (if result
            (dispatch-replace! view (:from result) (:to result)
                               (fmt-num (clamp-to-slider result new-val)))
            (when-let [close (patcher/find-fx-form-close doc track-start scope-end effect-name)]
              (dispatch-replace! view close close (str " :" param-name " " fmtd)))))))))

(defn per-track-fx-slider-patch-and-eval! [track-name effect-name param-name new-val]
  (fx/set-track-param! (keyword track-name) effect-name param-name new-val)
  (patch-per-track-fx-param-in-editor! track-name effect-name param-name new-val)
  (schedule-slider-eval!))

(defn- patch-per-track-fx-keyword-param-in-editor!
  "Update or insert a keyword param in (fx :effect-name ...) scoped to (track :track-name ...)."
  [track-name effect-name param-name new-val]
  (when-let [view @editor/editor-view]
    (let [doc         (.. view -state -doc (toString))
          track-kw    (str "(track :" track-name)
          track-start (.indexOf doc track-kw)]
      (when (>= track-start 0)
        (let [scope-end (let [p (.indexOf doc "(track :" (inc track-start))]
                          (if (>= p 0) p (.-length doc)))
              fmtd      (str ":" new-val)
              result    (patcher/find-fx-named-param-keyword doc track-start scope-end effect-name param-name)]
          (if result
            (dispatch-replace! view (:from result) (:to result) fmtd)
            (when-let [close (patcher/find-fx-form-close doc track-start scope-end effect-name)]
              (dispatch-replace! view close close (str " :" param-name " " fmtd)))))))))

(defn per-track-fx-select-patch-and-eval! [track-name effect-name param-name new-val]
  (fx/set-track-param! (keyword track-name) effect-name param-name new-val)
  (patch-per-track-fx-keyword-param-in-editor! track-name effect-name param-name new-val)
  (schedule-slider-eval!))

;;; Inline slider widgets (Phase WS3)

(defn inline-slider-patch-and-eval!
  "Phase WS3: set the value literal of the (slider …) form whose ( is at `at` to
   `text` and schedule the debounced re-evaluation. A stale `at` (no slider
   form starts there) writes nothing and schedules nothing."
  [at text]
  (when-let [view @editor/editor-view]
    (let [doc (.. view -state -doc (toString))]
      (when-let [{:keys [value]} (patcher/slider-form-at doc at)]
        (when (not= text (:text value))
          (dispatch-replace! view (:from value) (:to value) text)
          (schedule-slider-eval!))))))

;;; Track flags in the code (Phase WS5)

(defn- flag-target
  "{:buffer name-or-nil :code str} of the buffer holding `(track :name …)`, or
   nil. Without a project (embed) the editor's own doc is searched."
  [track-kw]
  (if (buffers/active-name)
    (some (fn [{:keys [name code]}]
            (when (patcher/find-track-form code track-kw)
              {:buffer name :code code}))
          (:buffers (buffers/current-project)))
    (when-let [view @editor/editor-view]
      (let [code (.. view -state -doc (toString))]
        (when (patcher/find-track-form code track-kw)
          {:buffer nil :code code})))))

(defn track-flag-patch-and-eval!
  "Phase WS5: set (on? true) or remove the :mute / :solo flag on the
   `(track :name …)` form, in whichever buffer holds it. The predicted muted
   set is applied at once (the click is heard immediately), the form is
   patched as one undo step, then the debounced re-evaluation reconciles to
   the same state. Returns false when no such form exists."
  [track-kw flag on?]
  (if-let [{:keys [buffer code]} (flag-target track-kw)]
    (do
      (when-let [{:keys [from to insert]} (patcher/track-flag-edit code track-kw flag on?)]
        (let [fk        ({:mute :mute? :solo :solo?} flag)
              predicted (assoc-in (merge {track-kw {:mute? false :solo? false}} @declared-flags)
                                  [track-kw fk] (boolean on?))
              spec      #js {:changes     #js {:from from :to to :insert insert}
                             :annotations #js [(.of isolateHistory "full")]}]
          (reset! declared-flags predicted)
          (swap! audio/scheduler-state assoc :muted (tracks-model/muted-set (vec predicted)))
          (if buffer
            (buffers/dispatch-in! buffer spec)
            (when-let [view @editor/editor-view] (.dispatch view spec)))
          (schedule-slider-eval!)))
      true)
    false))
