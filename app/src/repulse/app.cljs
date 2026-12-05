(ns repulse.app
  (:require [repulse.audio :as audio]
            [repulse.fx :as fx]
            [repulse.midi :as midi]
            [repulse.samples :as samples]
            [repulse.samples-idb :as samples-idb]
            [repulse.samples-store :as samples-store]
            [repulse.ui.sample-drop :as sample-drop]
            [repulse.voices :as voices]
            [repulse.plugins :as plugins]
            [repulse.session :as session]
            [repulse.plugins.compressor :as compressor-plugin]
            [repulse.ui.editor :as editor]
            [repulse.ui.timeline :as timeline]
            [repulse.ui.panels :as panels]
            [repulse.ui.outline-panel :as outline-panel]
            [repulse.ui.status-head :as status-head]
            [repulse.ui.inspector :as inspector]
            [repulse.ui.inline-slider :as inline-slider]
            [repulse.ui.inline-viz :as inline-viz]
            [repulse.ui.muted-tracks :as muted-tracks]
            [repulse.ui.selection-highlight :as selection-highlight]
            [repulse.ui.dialog :as dialog]
            [repulse.ui.modal-stack :as modal-stack]
            [repulse.tempo :as tempo]
            [repulse.ui.goto :as goto]
            [repulse.ui.buffers :as buffers]
            [repulse.project :as project]
            [repulse.outline :as outline]
            [repulse.ui.snippet-panel :as snippet-panel]
            [repulse.ui.history-panel :as history-panel]
            [repulse.history :as history]
            [repulse.history-store :as history-store]
            [repulse.history-idb :as history-idb]
            [repulse.ui.snippet-submit-modal :as snippet-submit-modal]
            [repulse.snippets.preview :as snippet-preview]
            [repulse.ui.auth-button :as auth-button]
            [repulse.auth :as auth]
            [repulse.env.builtins :as builtins]
            [repulse.lisp.eval :as leval]
            [repulse.eval-orchestrator :as eo]
            [repulse.offline-render :as offline-render]
            [repulse.song-transport :as song-transport]
            [repulse.plugin-loading :as plugin-loading]
            [repulse.content.first-visit :as first-visit]
            [repulse.content.demos :as demos]
            [repulse.content.tutorial :as tutorial]
            [repulse.snippets :as snippets]
            [repulse.ui.assistant-panel :as assistant-panel]
            [clojure.string :as str]
            ["./lisp-lang/providers.js" :refer [setBankNamesProvider setFxNamesProvider
                                                setVoiceNamesProvider setDrumNamesProvider]]
            ["@codemirror/commands" :refer [selectAll]]
            ["./lisp-lang/parser.js" :refer [parser]]
            ["@vercel/speed-insights" :refer [injectSpeedInsights]]))

;;; DOM helpers

(defn el [id] (.getElementById js/document id))

(defn- strip-console-prefix [msg]
  (str/replace (str msg) #"^=>\s*" ""))

(def ^:private header-icon-svg
  (str "<svg xmlns=\"http://www.w3.org/2000/svg\" viewBox=\"0 0 128 128\""
       " id=\"header-icon\" class=\"header-icon\" aria-hidden=\"true\">"
       "<defs>"
       "<filter id=\"icon-glow-pink\" x=\"-40%\" y=\"-40%\" width=\"180%\" height=\"180%\">"
       "<feGaussianBlur in=\"SourceGraphic\" stdDeviation=\"2.5\" result=\"blur\"/>"
       "<feMerge><feMergeNode in=\"blur\"/><feMergeNode in=\"blur\"/><feMergeNode in=\"SourceGraphic\"/></feMerge>"
       "</filter>"
       "<filter id=\"icon-glow-cyan\" x=\"-60%\" y=\"-60%\" width=\"220%\" height=\"220%\">"
       "<feGaussianBlur in=\"SourceGraphic\" stdDeviation=\"2\" result=\"blur\"/>"
       "<feMerge><feMergeNode in=\"blur\"/><feMergeNode in=\"blur\"/><feMergeNode in=\"SourceGraphic\"/></feMerge>"
       "</filter>"
       "<clipPath id=\"icon-sweep\"><rect class=\"icon-sweep-rect\" x=\"-128\" y=\"0\" width=\"128\" height=\"128\"/></clipPath>"
       "<style>"
       "@keyframes icon-sweep{0%{transform:translateX(0)}85%{transform:translateX(128px)}86%,100%{transform:translateX(0)}}"
       "@keyframes icon-cursor-x{0%{cx:36}85%{cx:92}86%,100%{cx:36}}"
       "@keyframes icon-cursor-y{0%,32%,85%,86%,100%{cy:64}43%{cy:41}52%{cy:80}57%{cy:64}}"
       "#header-icon.playing .icon-sweep-rect{animation:icon-sweep 2.2s cubic-bezier(.4,0,.2,1) infinite}"
       "#header-icon.playing .icon-cursor{animation:icon-cursor-x 2.2s cubic-bezier(.4,0,.2,1) infinite,icon-cursor-y 2.2s cubic-bezier(.4,0,.2,1) infinite}"
       "</style>"
       "</defs>"
       "<path d=\"M 38,16 C 14,16 9,40 9,64 C 9,88 14,112 38,112\" fill=\"none\" stroke=\"#e94560\" stroke-width=\"7.5\" stroke-linecap=\"round\" filter=\"url(#icon-glow-pink)\"/>"
       "<path d=\"M 90,16 C 114,16 119,40 119,64 C 119,88 114,112 90,112\" fill=\"none\" stroke=\"#e94560\" stroke-width=\"7.5\" stroke-linecap=\"round\" filter=\"url(#icon-glow-pink)\"/>"
       "<path d=\"M 36,64 L 50,64 L 56,41 L 61,80 L 66,64 L 92,64\" fill=\"none\" stroke=\"#56b6c2\" stroke-width=\"2\" stroke-linecap=\"round\" stroke-linejoin=\"round\" opacity=\"0.22\"/>"
       "<g clip-path=\"url(#icon-sweep)\" filter=\"url(#icon-glow-cyan)\">"
       "<path d=\"M 36,64 L 50,64 L 56,41 L 61,80 L 66,64 L 92,64\" fill=\"none\" stroke=\"#56b6c2\" stroke-width=\"2.5\" stroke-linecap=\"round\" stroke-linejoin=\"round\"/>"
       "</g>"
       "<circle class=\"icon-cursor\" cx=\"36\" cy=\"64\" r=\"2.2\" fill=\"#56b6c2\" filter=\"url(#icon-glow-cyan)\" opacity=\"0.9\"/>"
       "</svg>"))

(defn set-output! [msg status]
  (when-let [e (el "output")]
    (set! (.-textContent e) (strip-console-prefix msg))
    (set! (.-className e) (str "output " (name status)))))

(defn set-playing! [playing?]
  (when-let [dot (el "playing-dot")]
    (if playing?
      (.add (.-classList dot) "active")
      (.remove (.-classList dot) "active"))
    ;; QA3 D: text alternative of the status dot
    (.setAttribute dot "aria-label" (if playing? "playing" "stopped")))
  (when-let [btn (el "play-btn")]
    (set! (.-textContent btn) (if playing? "■ stop" "▶ play"))
    (if playing?
      (.add (.-classList btn) "active")
      (.remove (.-classList btn) "active")))
  (when-let [icon (el "header-icon")]
    (if playing?
      (.add (.-classList icon) "playing")
      (.remove (.-classList icon) "playing"))))

(defn on-beat []
  (when-let [dot (el "playing-dot")]
    (.add (.-classList dot) "flash")
    (js/setTimeout #(.remove (.-classList dot) "flash") 80)))

;;; Stop factory

(defn make-stop-fn []
  (fn []
    (snippet-preview/stop!)
    (audio/stop!)
    (editor/clear-highlights!)
    (set-playing! false)
    (set-output! "stopped" :idle)))

;;; Plugin host support

(defn make-host []
  #js {:audioCtx    (audio/get-ctx)
       :analyser    @audio/analyser-node
       :masterGain  @audio/master-gain
       :sampleRate  (.-sampleRate (audio/get-ctx))
       :version     "1.0.0"
       :registerLisp (fn [name f]
                       (swap! builtins/env-atom assoc name f))})

(defn mount-visual! [plugin]
  (let [panel (el "plugin-panel")]
    (.mount plugin panel)
    (.remove (.-classList panel) "hidden")))

(defn maybe-hide-visual-panel! []
  (when (empty? (plugins/visual-plugins))
    (.add (.-classList (el "plugin-panel")) "hidden")))

;;; Session persistence

(defn share! []
  (let [base (str (.-origin js/location) (.-pathname js/location))
        {:keys [url error warning]} (session/share-link base (session/build-session-snapshot)
                                                        (keys @samples/local-banks))]
    (cond
      error
      (set-output! error :error)

      (.-clipboard js/navigator)
      (-> (.writeText (.-clipboard js/navigator) url)
          (.then (fn [] (if warning
                          (set-output! (str "URL copied to clipboard. " warning) :warning)
                          (set-output! (str "URL copied to clipboard") :success))))
          (.catch (fn [_] (dialog/prompt! (if warning (str warning ". Copy this URL:") "Copy this URL:")
                                          url))))

      :else
      (dialog/prompt! (if warning (str warning ". Copy this URL:") "Copy this URL:") url))))

;;; App bootstrap

(defonce ^:private loaded-plugins (atom #{}))

(defn on-play-btn-click []
  (if (audio/playing?)
    (do (snippet-preview/stop!)
        (audio/stop!)
        (editor/clear-highlights!)
        (set-playing! false)
        (set-output! "stopped" :idle))
    (when @editor/editor-view
      (eo/evaluate-project!))))


(defn build-dom! []
  (let [app (el "app")]
    (set! (.-innerHTML app)
          (str "<header class=\"top-nav\">"
               "  <div class=\"brand-mark\">"
               header-icon-svg
               "    <h1>REP<span class=\"brand-cyan\">u</span>Lse</h1>"
               "  </div>"
               "  <div class=\"header-controls nav-actions\">"
               "    <button id=\"tap-btn\" class=\"tap-btn\" aria-label=\"tap tempo\">tap</button>"
               "    <button id=\"snippet-toggle-btn\" class=\"snippet-toggle-btn\" aria-label=\"snippet library\">lib</button>"
               "    <button id=\"history-toggle-btn\" class=\"history-toggle-btn\" aria-label=\"evaluation history\">hist</button>"
               "    <button id=\"share-btn\" class=\"share-btn\">share</button>"
               "  </div>"
               "  <div class=\"nav-spacer\"></div>"
               "  <div class=\"auth-slot\"></div>"
               "  <div class=\"transport-controls\">"
               "    <button id=\"play-btn\" class=\"play-btn\">&#9654; play</button>"
               "    <div id=\"playing-dot\" class=\"playing-dot\" role=\"img\" aria-label=\"stopped\"></div>"
               "  </div>"
               "</header>"
               "<div class=\"main-area app-shell\">"
               "  <div id=\"outline-panel\" class=\"outline-panel\">"
               "    <div id=\"status-head\" class=\"status-head\"></div>"
               "    <div id=\"outline-main\" class=\"outline-main\"></div>"
               "  </div>"
               "  <div id=\"inspector\" class=\"inspector hidden\"></div>"
               "  <div class=\"workbench\">"
               "    <div id=\"buffer-tabs\" class=\"buffer-tabs\"></div>"
               "    <div id=\"editor-container\" class=\"editor-container\"></div>"
               "    <div id=\"snippet-panel\" class=\"snippet-panel hidden\"></div>"
               "    <div id=\"history-panel\" class=\"history-panel hidden\"></div>"
               "    <div id=\"cmd-bar\" class=\"cmd-bar console-panel\">"
               "      <div class=\"console-history\">"
               "        <div class=\"console-line console-line-out\">"
               "          <span class=\"console-prefix\">=&gt;</span>"
               "          <span id=\"output\" class=\"output\" aria-live=\"polite\" aria-atomic=\"true\">ready &mdash; Alt+Enter or click play</span>"
               "        </div>"
               "      </div>"
               "      <div class=\"console-input-row\">"
               "        <span class=\"cmd-prompt\">&gt;</span>"
               "        <div id=\"cmd-container\" class=\"cmd-container\"></div>"
               "      </div>"
               "    </div>"
               "    <div id=\"track-panel\" class=\"track-panel\"></div>"
               "    <div id=\"plugin-panel\" class=\"plugin-panel hidden\"></div>"
               "    <footer class=\"status-bar\">"
               (panels/restore-buttons-html)
               "      <span class=\"status-spacer\"></span>"
               "      <span class=\"hint\">Alt+Enter to eval</span>"
               "    </footer>"
               "  </div>"
               "  <div id=\"ai-panel\" class=\"ai-panel hidden\"></div>"
               "  <button id=\"ai-rail\" class=\"ai-rail\" type=\"button\" aria-label=\"Toggle AI assistant\" aria-expanded=\"false\" aria-controls=\"ai-panel\"><span class=\"ai-rail-arrow\">‹</span><span class=\"ai-rail-label\">ai</span><span class=\"ai-rail-dot\"></span></button>"
               "</div>"
               )))
  (.addEventListener (el "play-btn")           "click" on-play-btn-click)
  (.addEventListener (el "tap-btn")            "click" (fn [] (eo/evaluate-command! "(tap!)")))
  (.addEventListener (el "share-btn")          "click" share!)
  (.addEventListener (el "snippet-toggle-btn") "click" snippet-panel/toggle-panel!)
  (.addEventListener (el "history-toggle-btn") "click" history-panel/toggle!)
  (panels/init!))

(defn init []
  (injectSpeedInsights)
  ;; Wire module-level callbacks before anything else runs
  (builtins/init! {:on-beat-fn      on-beat
                   :set-playing!-fn set-playing!
                   :set-output!-fn  set-output!
                   :make-stop-fn-fn make-stop-fn
                   :share!-fn       share!})
  (eo/init! {:on-beat-fn      on-beat
             :make-stop-fn-fn make-stop-fn
             :set-playing!-fn set-playing!
             :set-output!-fn  set-output!})
  (plugin-loading/init! {:make-host-fn             make-host
                         :mount-visual!-fn          mount-visual!
                         :maybe-hide-visual!-fn     maybe-hide-visual-panel!
                         :set-output!-fn            set-output!})
  ;; Wire evaluate-ref so builtins (demo, load-gist) can call evaluate! lazily
  (reset! builtins/evaluate-ref eo/evaluate!)

  (build-dom!)
  (auth/init-auth! :on-change-fn (fn [session]
                                    (auth-button/render-auth-btn!)
                                    ;; Re-render snippet panel toolbar so "share" btn appears/disappears
                                    (when @snippet-panel/visible?
                                      (snippet-panel/show-panel!))
                                    ;; Hydrate ratings atom so stars persist across reloads
                                    (when session
                                      (snippets/load-ratings!))))
  (auth-button/init!)
  (snippet-panel/init!)
  (snippet-submit-modal/init!)
  (assistant-panel/init!)
  (builtins/ensure-env!)
  (setBankNamesProvider (fn [] (clj->js (samples/bank-names))))
  ;; SYN6: (synth :su… offers :supersaw / :sub-bass; :synth_bd for the kit.
  (let [voice-names (clj->js (sort (map name voices/synth-voices)))
        drum-names  (clj->js voices/drum-voices)]
    (setVoiceNamesProvider (fn [] voice-names))
    (setDrumNamesProvider (fn [] drum-names)))
  (setFxNamesProvider   (fn [] (clj->js (mapv :name @fx/chain))))

  ;; Register global mute-toggle for the track panel's button click handlers.
  ;; Phase WS5: it toggles the :mute flag on the track's form in the code.
  (set! (.-_repulseMuteToggle js/window)
        (fn [track-name-str]
          (let [kw (keyword track-name-str)]
            (when-not (= :_ kw)
              (eo/track-flag-patch-and-eval!
               kw :mute (not (:mute? (get @eo/declared-flags kw))))))))

  (reset! editor/cmd-view (editor/make-cmd-editor (el "cmd-container") eo/evaluate-command!))

  ;; ── Session restore ───────────────────────────────────────────────────────
  ;; Precedence: URL hash (#v3:/#v2:/#v1:) > localStorage (v3, v2 migrated)
  ;; > legacy keys > first visit. Every restored session is a v3 project.
  (let [hash        (.-hash js/location)
        url-session (session/decode-share-hash hash)
        stored      (or (session/load-session) (session/migrate-legacy!))
        active-sess (or url-session stored)
        ;; WS5: a legacy :muted list becomes :mute flags in the code before
        ;; the buffers reach the editor (no undo entry — it is the load).
        proj        (if active-sess
                      (select-keys (session/migrate-session-muted active-sess)
                                   [:main :active :buffers])
                      (project/empty-project))]

    ;; Remove hash from URL (avoid re-consuming on F5)
    (when url-session
      (.replaceState js/history nil nil (.-pathname js/location)))

    ;; One EditorView, one EditorState per buffer (Phase SONG4). Outline panel
    ;; + go-to-definition are main-app only (never the embed).
    (let [container (el "editor-container")
          exts      (.concat (editor/editor-extensions
                              (fn [_] (eo/evaluate-project!))
                              #(eo/evaluate! "(upd)"))
                             #js [outline-panel/extension goto/extension
                                  selection-highlight/extension
                                  inline-slider/extension
                                  inline-viz/extension
                                  muted-tracks/extension
                                  assistant-panel/extension])
          view      (editor/make-view container (editor/make-state "" exts))]
      (reset! editor/editor-view view)
      (muted-tracks/init! editor/editor-view)
      (buffers/init! view proj exts {:set-output! set-output!})
      (outline-panel/init! view)
      (status-head/init!)
      (inspector/init!)
      ;; refresh! also clears the selection (WS1)
      (buffers/add-switch-hook! #(outline-panel/refresh! view))
      (reset! goto/cross-buffer
              {:active  buffers/active-name
               :exists? (fn [n] (some #(= n (:name %)) (:buffers (buffers/current-project))))
               :switch! buffers/switch-to!
               :find    (fn [kind text]
                          (let [p      (buffers/current-project)
                                others (for [{:keys [name code]} (:buffers p)
                                             :when (not= name (:active p))]
                                         [name (:entries (outline/extract (.parse parser code) code))])]
                            (outline/project-definition others kind text)))})
      ;; Phase WS6: {track-kw buffer-name} for :track entries of the other
      ;; buffers (first in tab order wins); parses are memoised per code string.
      (let [memo (atom {})]
        (buffers/add-switch-hook! #(reset! memo {}))
        (reset! outline-panel/other-tracks-fn
                (fn []
                  (let [p (buffers/current-project)]
                    (reduce
                      (fn [acc {:keys [name code]}]
                        (if (= name (:active p))
                          acc
                          (let [[c r] (get @memo name)
                                r (if (= c code)
                                    r
                                    (let [r (vec (keep #(when (= :track (:kind %)) (:name %))
                                                       (:entries (outline/extract (.parse parser code) code))))]
                                      (swap! memo assoc name [code r])
                                      r))]
                            (reduce (fn [a tn] (let [k (keyword (subs tn 1))]
                                                 (if (contains? a k) a (assoc a k name))))
                                    acc r))))
                      {} (:buffers p))))))
      ;; Test/debug handles (used by e2e/outline.spec.ts, e2e/workspace.spec.ts).
      (set! (.-__REPULSE_EDITOR__ js/window) view)
      (set! (.-__REPULSE_APP__ js/window)
            #js {:cycleDur   (fn [] (:cycle-dur @audio/scheduler-state))
                 :muted      (fn [] (clj->js (sort (map name (:muted @audio/scheduler-state)))))
                 ;; Phase WS5 (e2e/code-truth.spec.ts): scheduled track names and
                 ;; a track's GainNode (to watch the retire ramp).
                 :tracks     (fn [] (clj->js (sort (map name (keys (:tracks @audio/scheduler-state))))))
                 :cycle      (fn [] (:cycle @audio/scheduler-state))
                 ;; Phase QA4 (e2e/builtins-meta.spec.ts): every name bound in the
                 ;; full env plus the special forms, sorted.
                 :builtinNames (fn [] (clj->js (sort (into (set (filter string? @builtins/builtin-names))
                                                           leval/special-forms))))
                 ;; Phase QA3 (e2e/qa3-robustness.spec.ts): start time of the
                 ;; next cycle to schedule, the cycle sounding now, timeline
                 ;; query counter / last drawn cycle, pending JS node chains.
                 :nextCycleTime (fn [] (let [st @audio/scheduler-state]
                                         (tempo/time-at-cycle st (:cycle st))))
                 :audibleCycle  (fn [] (audio/audible-cycle))
                 :timelineQueries (fn [] @timeline/query-count)
                 ;; Phase VIZ1 (e2e/viz.spec.ts): last drawn summary of a view
                 ;; (source "inline" or "panel"), a track's own audio, the
                 ;; heard cycle position.
                 :vizSummary (fn [track kind source]
                               (clj->js (get @timeline/summaries
                                             [(keyword track) (keyword kind) (or source "inline")])))
                 :trackAudio (fn [track]
                               (let [{:keys [rms peak slot]} (audio/track-audio (keyword track))]
                                 #js {:rms rms :peak peak :slot slot}))
                 :heardCycle (fn [] (audio/heard-cycle-pos))
                 :requestMeters (fn [] (audio/request-meters!))
                 :timelineCycle   (fn [] @timeline/last-cycle)
                 :pendingDisconnects (fn [] (count @audio/pending-disconnects))
                 ;; QA3 (e2e/qa3-keyboard.spec.ts): the share button needs a
                 ;; login; tests open the submit modal directly.
                 :openSubmitModal (fn [] (snippet-submit-modal/open!))
                 ;; QA3 (e2e/snippets-lib.spec.ts): re-fetch the library
                 :reloadSnippets  (fn [] (snippets/reload!))
                 ;; Phase QA1 (e2e/robust-playback.spec.ts): onsets scheduled
                 ;; for a track since the last stop.
                 :onsetCount (fn [track] (get @audio/scheduled-counts (keyword track) 0))
                 :trackGainNode (fn [track] (get-in @audio/track-nodes [(keyword track) :gain-node]))
                 :audioTime  (fn [] (.-currentTime (audio/get-ctx)))
                 :selection  (fn [] (clj->js @outline-panel/selection))
                 :trackParam (fn [track param]
                               (inspector/track-param (keyword track) (keyword param)))
                 :fxParam    (fn [effect param]
                               (when-let [e (some #(when (and (:active? %) (= effect (:name %))) %)
                                                  @fx/chain)]
                                 (get (js->clj (.getParams ^js (:plugin e))) param)))
                 ;; Phase EXP1 (e2e/export-parity.spec.ts): evaluate like the
                 ;; command bar, and report whether the live WASM backend is up.
                 :evaluate     (fn [code] (eo/evaluate! code))
                 ;; Phase TEST4 (e2e/gen-content.spec.ts): the demo and tutorial
                 ;; content, so the spec needs no CLJS parser.
                 :demos            (fn [] (clj->js demos/demo-templates))
                 :tutorialChapters (fn [] (clj->js tutorial/tutorial-chapters))
                 ;; Phase TEST3 (e2e/smoke.spec.ts): is the scheduler running?
                 :playing      (fn [] (boolean (audio/playing?)))
                 ;; Phase TEST2 (e2e/helpers/live.ts): the live WASM engine's
                 ;; voice/drop counters, and N seconds of the live master output.
                 :engineStats  (fn [] (audio/engine-stats))
                 :captureLive  (fn [secs]
                                 (-> (audio/capture-live! secs)
                                     (.then (fn [{:keys [sample-rate left right]}]
                                              #js {:sampleRate sample-rate
                                                   :left  (js/Array.from left)
                                                   :right (js/Array.from right)}))))
                 ;; Phase SMP1 (e2e/local-samples.spec.ts, e2e/rec.spec.ts):
                 ;; the stored local banks, one stored file decoded, the
                 ;; (rec …) state and the timing of the last take.
                 :localBanks   (fn [] (-> (samples-store/init!)
                                          (.then (fn [_] (samples-idb/list-banks)))
                                          (.then clj->js)))
                 :localSample  (fn [bank i]
                                 (-> (samples-idb/get-blob bank i)
                                     (.then (fn [^js blob]
                                              (when blob
                                                (-> (.arrayBuffer blob)
                                                    (.then #(.decodeAudioData (audio/get-ctx) %))
                                                    (.then (fn [^js buf]
                                                             #js {:sampleRate (.-sampleRate buf)
                                                                  :frames     (.-length buf)
                                                                  :left       (js/Array.from (.getChannelData buf 0))}))))))))
                 :inputRec     (fn [] (clj->js @audio/input-rec))
                 :lastTake     (fn [] (when-let [t @audio/last-take]
                                        #js {:gridTime   (:grid-time t)
                                             :cycle      (:cycle t)
                                             :frames     (:frames t)
                                             :startFrame (:start-frame t)
                                             :sampleRate (:sample-rate t)
                                             :latency    (:latency t)
                                             :late       (:late t)}))
                 :cycleTime    (fn [c] (tempo/time-at-cycle @audio/scheduler-state c))
                 :audioBackend (fn [] (if (and @audio/worklet-ready? @audio/recorder-node)
                                        "audioworklet+wasm" "js"))
                 ;; Phase SK1 (e2e/stems-midi.spec.ts): the last song buffer's
                 ;; stem tracks in ONE pass with no master — the reference the
                 ;; sum of the stems must equal (K5).
                 :renderDryMix (fn [tail]
                                 (let [{:keys [tracks] s :song} @song-transport/song-buffer
                                       kws (song-transport/stem-tracks s)
                                       all (into {} tracks)]
                                   (-> (offline-render/render!
                                        {:kind :song :tracks (select-keys all kws) :song s
                                         :tail tail :master? false
                                         :cycle-dur (:cycle-dur @audio/scheduler-state)})
                                       (.then (fn [{:keys [left right sample-rate frames]}]
                                                #js {:sampleRate sample-rate
                                                     :frames     frames
                                                     :left       (js/Array.from left)
                                                     :right      (js/Array.from right)})))))})
      (.focus view))

    ;; Register the project getter for session snapshots
    (reset! session/project-fn buffers/current-project)

    ;; Phase SMP1: local sample banks (IndexedDB) — register the stored banks
    ;; (nothing is decoded), then accept dropped folders / "+ add samples…"
    (samples-store/init!)
    (sample-drop/init! set-output!)

    ;; Phase SK2: eval history + snapshots (IndexedDB, in-memory fallback)
    (history-panel/init! {:set-output! set-output!})
    (history-idb/open!
      (fn [idb]
        (when-not idb
          (js/console.warn "[REPuLse] IndexedDB unavailable — history and snapshots last only until reload"))
        (history-store/init! (or idb (history/memory-storage)) (some? idb))))

    (if active-sess
      ;; ── Restore existing session ──────────────────────────────────────────
      (do
        (audio/set-bpm! (audio/coerce-bpm (:bpm active-sess)))
        ;; Bank prefix (stored as string, set-bank-prefix! accepts string or keyword)
        (when (:bank active-sess)
          (samples/set-bank-prefix! (:bank active-sess)))
        ;; Re-fetch external github sample sources asynchronously
        (doseq [{:keys [type id]} (or (:sources active-sess) [])]
          (when (and id (= "github" (str type)))
            (samples/load-external! (str "github:" id)))))
        ;; FX params and mutes are intentionally NOT restored as hidden state —
        ;; the buffer's source code is the sole source of truth (mutes were
        ;; migrated into :mute flags above, Phase WS5).

      ;; ── First visit / after (reset!) ─────────────────────────────────────
      (first-visit/first-visit-setup! editor/editor-view set-output!)))

  ;; ── Session save watchers ────────────────────────────────────────────────
  ;; QA3 A3: the scheduler changes every bar (:cycle) — save only when the
  ;; persisted part (the tempo) changed. fx/chain is not watched: the session
  ;; stores no FX state (the code is the source of truth).
  (add-watch audio/scheduler-state      :session-save
             (fn [_ _ o n] (when (session/project-relevant-change? o n) (session/schedule-save!))))
  (add-watch samples/active-bank-prefix :session-save (fn [_ _ _ _] (session/schedule-save!)))
  (add-watch samples/loaded-sources     :session-save (fn [_ _ _ _] (session/schedule-save!)))
  ;; Persist the restored / first-visit session once (an unchanged session is
  ;; not rewritten) and flush a pending save when the page goes away.
  (session/schedule-save!)
  (.addEventListener js/window "pagehide" session/flush-save!)

  ;; QA3: storage full → say so once
  (reset! session/on-save-error
          #(set-output! "session not saved — browser storage is full. Export the project to keep your work." :warning))
  ;; QA3 A6: a sample that fails to load is reported once per URL
  (reset! samples/on-load-error
          (fn [bank reason]
            (set-output! (str "sample :" (name bank) " failed to load (" reason
                              ") — it stays silent until reload")
                         :warning)))

  ;; Global keyboard shortcuts — capture phase so we fire before any child handler
  (.addEventListener js/document "keydown"
    (fn [e]
      (when-let [view @editor/editor-view]
        (let [target     (.-target e)
              editor-dom (.-dom view)
              cmd-dom    (el "cmd-container")
              in-editor? (.contains editor-dom target)
              in-cmd?    (and cmd-dom (.contains cmd-dom target))
              ;; QA3 C: text fields outside both editors keep their keys
              field?     (and (instance? js/Element target)
                              (or (contains? #{"INPUT" "TEXTAREA" "SELECT"} (.-tagName target))
                                  (= "true" (.getAttribute target "contenteditable")))
                              (not in-editor?) (not in-cmd?))]
          (cond
            ;; QA3 C: a modal (dialog, submit modal) owns the keyboard
            (or (modal-stack/any-open?) field?)
            nil

            ;; Alt/Option+Enter — evaluate the project (from main) from anywhere.
            (and (.-altKey e) (= "Enter" (.-key e)))
            (do (.preventDefault e)
                (eo/evaluate-project!))

            ;; Ctrl+. or F9 — run (upd) from anywhere
            (or (and (.-ctrlKey e) (= "." (.-key e)))
                (= "F9" (.-key e)))
            (do (.preventDefault e)
                (eo/evaluate! "(upd)"))

            ;; Ctrl/Cmd+A — focus editor + select all when outside both editors
            (and (or (.-metaKey e) (.-ctrlKey e))
                 (= "a" (.-key e))
                 (not in-editor?)
                 (not in-cmd?))
            (do (.preventDefault e)
                (.focus view)
                (selectAll view))))))
    true) ;; true = capture phase

  ;; Auto-load built-in visual plugins
  (when-not (contains? @loaded-plugins "spectrum")
    (-> (plugin-loading/dynamic-import! "/plugins/spectrum.js")
        (.then (fn [m]
                 (let [plug (.-default m)]
                   (plugins/register! plug (make-host))
                   (mount-visual! plug)
                   (swap! loaded-plugins conj "spectrum"))))
        (.catch (fn [e]
                  (js/console.warn "[REPuLse] spectrum load failed:" e)))))

  ;; Auto-load built-in effect plugins
  (when-not (contains? @loaded-plugins "compressor")
    (plugins/register! compressor-plugin/plugin (make-host))
    (fx/add-effect!    compressor-plugin/plugin)
    (swap! loaded-plugins conj "compressor"))

  (doseq [url ["/plugins/reverb.js"
               "/plugins/delay.js"
               "/plugins/filter.js"
               "/plugins/dattorro-reverb.js"
               "/plugins/chorus.js"
               "/plugins/phaser.js"
               "/plugins/tremolo.js"
               "/plugins/overdrive.js"
               "/plugins/bitcrusher.js"
               "/plugins/sidechain.js"
               "/plugins/distort.js"
               "/plugins/amp-sim.js"
               "/plugins/waveshape.js"
               "/plugins/cab.js"
               ;; Phase FX1 — the chain is sorted by fx/default-order, so the
               ;; order of this list does not matter
               "/plugins/gate.js"
               "/plugins/eq.js"
               "/plugins/flanger.js"
               "/plugins/vibrato.js"
               "/plugins/ring-mod.js"
               "/plugins/auto-pan.js"
               "/plugins/width.js"
               "/plugins/limiter.js"]]
    (when-not (contains? @loaded-plugins url)
      (-> (plugin-loading/dynamic-import! url)
          (.then (fn [m]
                   (let [plug (.-default m)]
                     (plugins/register! plug (make-host))
                     (fx/add-effect! plug)
                     (swap! loaded-plugins conj url))))
          (.catch (fn [e]
                    (js/console.warn "[REPuLse] Effect load failed:" url e))))))

  ;; Reactive workspace (outline + status head + inspector, WS1) + track panel
  (add-watch audio/scheduler-state      ::workspace (fn [_ _ _ _]
                                                      (outline-panel/schedule-render!)
                                                      (status-head/schedule-render!)
                                                      (inspector/schedule-render!)
                                                      (timeline/render-track-panel!)))
  (add-watch fx/chain                   ::workspace (fn [_ _ _ _] (inspector/schedule-render!)))
  (add-watch samples/active-bank-prefix ::workspace (fn [_ _ _ _] (status-head/schedule-render!)))
  (add-watch audio/worklet-ready?       ::workspace (fn [_ _ _ _] (status-head/schedule-render!)))
  (add-watch samples/loaded-sources     ::workspace (fn [_ _ _ _] (outline-panel/schedule-render!)))
  (add-watch audio/input-rec            ::workspace (fn [_ _ _ _] (status-head/schedule-render!)))
  (add-watch midi/cc-mappings           ::workspace (fn [_ _ _ _] (outline-panel/schedule-render!)))

  (timeline/render-track-panel!)
  (timeline/start-viz-raf!))

(defn reload []
  ;; Hot-reload hook: reset env so new/changed built-in bindings take effect
  ;; without a full page reload.  User defs are lost but that is expected.
  (reset! builtins/env-atom nil))
