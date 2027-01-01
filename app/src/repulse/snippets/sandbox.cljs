(ns repulse.snippets.sandbox
  "Sandbox helpers for snippet preview evaluation.
   Preview code runs in a forked Lisp env and any app-level mutable state it
   touches is restored when the preview ends."
  (:require [repulse.audio :as audio]
            [repulse.core :as core]
            [repulse.env.builtins :as builtins]
            [repulse.fx :as fx]
            [repulse.lisp.core :as lisp]
            [repulse.lisp.eval :as leval]
            [repulse.preview-track :as preview-track]
            [repulse.snippets.preview-policy :as policy]
            [repulse.samples :as samples]
            [repulse.synth :as synth]
            [repulse.tracks-model :as tracks-model]))

(defn- ->num [x]
  (let [v (leval/unwrap x)]
    (if (and (vector? v) (= 2 (count v)) (number? (first v)) (number? (second v)))
      (/ (first v) (second v))
      v)))

(defn snapshot []
  (builtins/ensure-env!)
  (let [env @builtins/env-atom]
    {:env-defs      (some-> (:*defs* env) deref)
     :env-macros    (some-> (:*macros* env) deref)
     :env-synths    (some-> (:*synths* env) deref)
     :synth-defs    @synth/synth-defs
     :scheduler     (select-keys @audio/scheduler-state
                                  [:playing? :tracks :muted :cycle-dur
                                   :on-beat :on-event :on-fx-event])
     :fx-active     (mapv #(select-keys % [:name :active? :bypassed?]) @fx/chain)
     :bank-prefix   @samples/active-bank-prefix}))

(defn restore! [snap]
  (builtins/ensure-env!)
  (let [env @builtins/env-atom]
    (when-let [defs (:*defs* env)]   (reset! defs (:env-defs snap)))
    (when-let [macros (:*macros* env)] (reset! macros (:env-macros snap)))
    (when-let [synths (:*synths* env)] (reset! synths (:env-synths snap))))
  (reset! synth/synth-defs (:synth-defs snap))
  (reset! samples/active-bank-prefix (:bank-prefix snap))
  (let [{:keys [cycle-dur muted]} (:scheduler snap)]
    ;; QA3 A1: through set-bpm! so the tempo anchor keeps time continuous.
    (when (and cycle-dur (not= cycle-dur (:cycle-dur @audio/scheduler-state)))
      (audio/set-bpm! (/ 240.0 cycle-dur)))
    (swap! audio/scheduler-state assoc :muted (or muted #{})))
  (doseq [{:keys [name active? bypassed?]} (:fx-active snap)]
    (swap! fx/chain
           (fn [chain]
             (mapv (fn [entry]
                     (if (= name (:name entry))
                       (assoc entry :active? active? :bypassed? bypassed?)
                       entry))
                   chain)))))

(defn restore-audio! [snap expected-preview-tracks]
  (let [{:keys [playing? tracks muted on-beat on-event]} (:scheduler snap)]
    ;; If another stop path already cleared the preview tracks, do not resurrect
    ;; the session from the stale snapshot. Normal preview stops still have at
    ;; least one reserved preview track present at this point.
    (let [current-tracks         (set (keys (:tracks @audio/scheduler-state)))
          preview-still-present? (or (empty? expected-preview-tracks)
                                     (boolean (some current-tracks expected-preview-tracks)))]
      (doseq [track-name current-tracks]
        (when (preview-track/preview-track? track-name)
          (audio/clear-track! track-name)))
      (swap! audio/scheduler-state assoc :muted (or muted #{}))
      (when (and preview-still-present? playing? (seq tracks))
        (doseq [[track-name pattern] tracks]
          (audio/play-track! track-name pattern on-beat on-event)
          (fx/apply-track-effects! track-name (:track-fx pattern)))
        (swap! audio/scheduler-state assoc :muted (or muted #{}))))))

(defn- fork-env [env]
  (assoc env
         :*defs*   (atom (or (some-> (:*defs* env) deref) {}))
         :*macros* (atom (or (some-> (:*macros* env) deref) {}))
         :*synths* (atom (or (some-> (:*synths* env) deref) {}))))

(defn- sandbox-fx [& raw-args]
  (let [args'    (mapv leval/deep-unwrap raw-args)
        last-arg (last args')
        per-track? (and (> (count args') 1) (core/pattern? last-arg))]
    (when per-track?
      (let [effect-name (cljs.core/name (first args'))
            ;; shared parser (Phase FX1); previews record no warnings
            {:keys [pairs]} (fx/prepare-fx-args effect-name (rest (butlast raw-args)))]
        (update last-arg :track-fx (fnil conj [])
                {:name effect-name :params (into {} pairs)})))))

(defn- deny
  "QA3 B: a stand-in for a built-in that previews may not run."
  [message]
  (fn [& _]
    (throw (ex-info message {:type :eval-error}))))

(defn- apply-policy
  "Replace every string key of env that previews may not call (policy/allowed?)
   by a function that throws (message-fn name) — the snippet-preview text by
   default."
  ([env] (apply-policy env policy/denial-message))
  ([env message-fn]
   (reduce-kv (fn [m k _]
                (if (and (string? k) (not (policy/allowed? k)))
                  (assoc m k (deny (message-fn k)))
                  m))
              env env)))

(def ^:private inert
  "Stand-ins for the built-ins that policy/preview-extra allows although they
   act on the session, the editor or the network: in a preview they do nothing."
  {"stop" (fn [] nil)
   "clear!" (fn [& _] nil)
   "mute!" (fn [& _] nil)
   "unmute!" (fn [& _] nil)
   "solo!" (fn [& _] nil)
   "samples!" (fn [url] (str "preview skipped sample load: " (leval/unwrap url)))
   "load-plugin" (fn [& _] "preview skipped plugin load")
   "unload-plugin" (fn [& _] "preview skipped plugin unload")
   "bus" (fn [& _] "preview skipped bus creation")
   "share!" (fn [] nil)
   "snippet" (fn [& _] "snippet insertion is disabled during preview")
   "demo" (fn [& _] "demo loading is disabled during preview")
   "tutorial" (fn [& _] "tutorial loading is disabled during preview")
   "load-gist" (fn [& _] "gist loading is disabled during preview")
   ;; QA3 B: previews never touch the master chain
   "master" (fn [& _] "preview: master block ignored")})

(defn preview-env
  [{:keys [on-track]}]
  (builtins/ensure-env!)
  (let [env (fork-env @builtins/env-atom)]
    (apply-policy
     (merge
      (assoc env
           :*register-synth-fn* synth/register-synth!
           "track"
           ;; WS5: trailing :mute / :solo flags are accepted; a :mute track
           ;; is not previewed, :solo is ignored (previews loop every track).
           (fn [track-name pat & flag-args]
             (let [name'         (leval/unwrap track-name)
                   pat'          (leval/unwrap pat)
                   preview-name  (preview-track/preview-track-name name')
                   flags         (tracks-model/parse-flags (mapv leval/unwrap flag-args))]
               (cond
                 (:error flags) (str "Error: " (:error flags))
                 (:mute? flags) (str "=> preview :" (name name') " muted")
                 (core/pattern? pat')
                 (do
                   (on-track preview-name)
                   (audio/play-track! preview-name pat' nil nil)
                   (fx/apply-track-effects! preview-name (:track-fx pat'))
                   (str "=> preview :" (name name') " playing"))
                 :else "Error: second argument to track must be a pattern")))
           "fx" sandbox-fx
           ;; SONG1: previews play every track looping; the song form is ignored
           "song" (fn [& _] "preview: song form ignored — tracks loop")
           "play-from" (fn [& _] nil)
           "bpm" (fn [b] (audio/set-bpm! (->num b)) nil))
      inert))))

(defn eval-string [code opts]
  (lisp/eval-string code (preview-env opts)))

;;; Silent evaluation (the AI agent's eval_preview)

(defn silent-env
  "Env for evaluating code without any effect on the session: a fork of the
   live env (defs, macros and synths are copies) under the preview policy, in
   which nothing plays, the tempo stays, no synth is registered and no master
   chain is built. track, song and play-from stay the live built-ins: they only
   collect into song-transport's pending state, which the caller resets."
  []
  (builtins/ensure-env!)
  (-> (fork-env @builtins/env-atom)
      (dissoc :*register-synth-fn* :*master-fn*)
      (assoc "fx" sandbox-fx
             "bpm" (fn [& _] nil))
      (merge inert)
      (apply-policy #(str % " is not available in a preview"))))

(defn eval-silently
  "Evaluate code in silent-env → the lisp/eval-string result. Whatever
   app-level state an allowed built-in still touched (sample bank prefix,
   synth definitions, tempo, mutes, effect bypass) is put back afterwards."
  [code]
  (let [snap (snapshot)]
    (try
      (lisp/eval-string code (silent-env))
      (finally
        (restore! snap)))))
