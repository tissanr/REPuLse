(ns repulse.ui.capture-dialog
  "Phase SK3 — the MIDI capture dialog: setup (tempo, bars, grid, …), the
   running take, and the review of the generated code, which is inserted at the
   cursor or into a new buffer. The pure part is repulse.capture, the take
   itself repulse.midi-capture.
   Exports: init!, open!, close!, snapshot."
  (:require [clojure.string :as str]
            ["../lisp-lang/parser.js" :refer [parser]]
            [repulse.audio :as audio]
            [repulse.capture :as capture]
            [repulse.midi :as midi]
            [repulse.midi-capture :as midi-capture]
            [repulse.outline :as outline]
            [repulse.snippets.preview :as preview]
            [repulse.theory :as theory]
            [repulse.ui.a11y :as a11y]
            [repulse.ui.buffers :as buffers]
            [repulse.ui.editor :as editor]
            [repulse.ui.modal-stack :as modal-stack]))

;;; State

(def ^:private preview-id "midi-capture")
(def ^:private no-notes-text "no notes were played — nothing to insert")

;; {:phase :setup|:waiting|:recording|:review, :opts {…}, :notes [], :q {…},
;;  :code str, :take-bpm n, :restore-bpm n, :token n}
(defonce ^:private state (atom {:phase :setup :token 0}))
(defonce ^:private visible? (atom false))
(defonce ^:private opener (atom nil))    ; element focused before open!
(defonce ^:private output-fn (atom nil))

;;; DOM helpers

(defn- el [id] (.getElementById js/document id))
(defn- value [id] (.-value (el id)))
(defn- set-value! [id v] (set! (.-value (el id)) (str v)))
(defn- set-text! [id s]
  (let [^js e (el id)]
    (when (not= (.-textContent e) s)      ; don't flood the screen reader
      (set! (.-textContent e) s))))
(defn- show-error! [s] (set-text! "mcap-error" (or s "")))
(defn- set-hidden! [id hidden?]
  (.toggle (.-classList (el id)) "hidden" (boolean hidden?)))
(defn- set-disabled! [id disabled?]
  (set! (.-disabled (el id)) (boolean disabled?)))

(defn- round1 [x] (/ (js/Math.round (* 10 x)) 10))
(defn- playing? [] (boolean (audio/playing?)))
(defn- same-bpm? [a b] (<= (js/Math.abs (- a b)) 0.05))

;;; Fields

(defn- number-field [id]
  (let [s (str/trim (value id))]
    (when (seq s) (js/Number s))))

(defn- scale-value []
  (let [nm (value "mcap-scale")]
    (if (= nm "none")
      :none
      (let [root (str/replace (str/trim (value "mcap-root")) #"^:" "")]
        [(keyword nm) (when (seq root) (keyword root))]))))

(defn- field-args
  "The fields as the argument vector of (capture! …)."
  []
  (let [channel (value "mcap-channel")]
    [:bars     (number-field "mcap-bars")
     :grid     (js/Number (value "mcap-grid"))
     :bpm      (number-field "mcap-bpm")
     :count-in (js/Number (value "mcap-count-in"))
     :click    (.-checked (el "mcap-click"))
     :scale    (scale-value)
     :to       (keyword (value "mcap-to"))
     :channel  (if (= channel "all") :all (js/Number channel))]))

(defn- read-fields
  "capture/parse-args of the fields; an error loses its \"capture!: \" prefix."
  []
  (let [r (capture/parse-args (field-args))]
    (if (:error r)
      (update r :error str/replace #"^capture!: " "")
      r)))

(defn- code-scale [scale] (when (vector? scale) scale))

;;; Phases

(def ^:private setup-fields
  ["mcap-bpm" "mcap-bars" "mcap-grid" "mcap-count-in" "mcap-click"
   "mcap-channel" "mcap-scale" "mcap-root" "mcap-to"])

(def ^:private review-fields
  #{"mcap-grid" "mcap-scale" "mcap-root" "mcap-to"})

(def ^:private main-button
  {:setup "mcap-start" :waiting "mcap-cancel" :recording "mcap-cancel" :review "mcap-insert"})

(defn- render-fields! []
  (let [phase (:phase @state)]
    (doseq [id setup-fields]
      (set-disabled! id (case phase
                          :setup  (case id
                                    "mcap-bpm"  (playing?)
                                    "mcap-root" (= "none" (value "mcap-scale"))
                                    false)
                          :review (or (not (contains? review-fields id))
                                      (and (= id "mcap-root") (= "none" (value "mcap-scale"))))
                          true)))))

(defn- render-preview-button! []
  (set-text! "mcap-preview" (if (preview/previewing? preview-id) "stop preview" "preview")))

(defn- set-phase! [phase]
  (swap! state assoc :phase phase)
  (render-fields!)
  (set-hidden! "mcap-start" (contains? #{:waiting :recording} phase))
  (set-hidden! "mcap-preview" (not= phase :review))
  (set-hidden! "mcap-insert" (not= phase :review))
  (set-hidden! "mcap-code-label" (not= phase :review))
  (set-hidden! "mcap-code" (not= phase :review))
  (set-text! "mcap-start" (if (= phase :review) "again" "start"))
  (set-disabled! "mcap-insert" false)
  (set-disabled! "mcap-preview" false)
  (render-preview-button!)
  (.focus (el (main-button phase))))

(defn- to-setup! [error]
  (swap! state dissoc :notes :q :code)
  (set-text! "mcap-status" "")
  (show-error! error)
  (set-phase! :setup))

(defn- new-token! []
  (:token (swap! state update :token inc)))

(defn- stop-preview! []
  (when (preview/previewing? preview-id)
    (preview/stop!)
    (render-preview-button!)))

;;; Close

(defn- hide!
  "Close the dialog. A tempo the capture set is restored unless the take was
   inserted or the session is playing."
  [inserted?]
  (when @visible?
    (reset! visible? false)
    (new-token!)
    (midi-capture/cancel!)
    (stop-preview!)
    (when-let [bpm (:restore-bpm @state)]
      (when-not (or inserted? (playing?))
        (audio/set-bpm! bpm)))
    (swap! state #(-> (select-keys % [:token]) (assoc :phase :setup)))
    (modal-stack/remove! :midi-capture)
    (.add (.-classList (el "capture-overlay")) "hidden")
    (let [^js o @opener]
      (reset! opener nil)
      (when (and o (.-isConnected o) (fn? (.-focus o)))
        (.focus o)))))

(defn close! [] (hide! false))

(defn- escape!
  "Esc, backdrop click, × and the cancel button: a running take goes back to
   setup, everything else closes."
  []
  (case (:phase @state)
    (:waiting :recording) (do (new-token!)
                              (midi-capture/cancel!)
                              (to-setup! nil))
    (close!)))

;;; Review

(defn- note-count [q] (reduce + 0 (map (comp count :notes) (:steps q))))

(defn- status-line [q scale]
  (let [n       (note-count q)
        bars    (:bars q)
        outside (when scale (capture/outside-scale q scale))]
    (str n " note" (when (not= 1 n) "s") " · " bars " bar" (when (not= 1 bars) "s")
         (when (seq outside)
           (str " · outside " (first scale) " " (second scale) ": "
                (str/join ", " outside) " — written as note names")))))

(defn- regenerate!
  "Quantise the take's notes with the current grid and scale and show the code.
   An invalid field keeps the old code and disables insert."
  []
  (stop-preview!)
  (let [opts (read-fields)]
    (if-let [error (:error opts)]
      (do (show-error! error)
          (set-disabled! "mcap-insert" true))
      (let [scale (code-scale (:scale opts))
            ;; the bar count belongs to the take; only the grid changes here
            q     (capture/quantise (:notes @state) {:bars (:bars (:opts @state))
                                                     :grid (:grid opts)})
            code  (capture/generate q scale)]
        (swap! state assoc :q q :code code)
        (swap! state update :opts merge (select-keys opts [:grid :scale :to]))
        (set-text! "mcap-code" (or code ""))
        (set-text! "mcap-status" (if code (status-line q scale) ""))
        (show-error! (when-not code no-notes-text))
        (set-disabled! "mcap-insert" (not code))
        (set-disabled! "mcap-preview" (not code))))))

;;; Take

(defn- on-tick [info]
  (set-text! "mcap-status" (capture/status-text info (:opts @state))))

(defn- on-done [notes]
  (let [{:keys [bars grid scale]} (:opts @state)
        q (capture/quantise notes {:bars bars :grid grid})]
    (if (empty? (:steps q))
      (to-setup! no-notes-text)
      (let [scale (code-scale scale)]
        (swap! state assoc :notes notes :q q :code (capture/generate q scale))
        (set-text! "mcap-code" (:code @state))
        (set-text! "mcap-status" (status-line q scale))
        (show-error! nil)
        (set-phase! :review)))))

(defn- begin-take!
  "MIDI access is granted and the AudioContext runs: set the tempo and count in."
  [opts]
  (let [current (audio/get-bpm)]
    (when (and (not (playing?)) (not (same-bpm? (:bpm opts) current)))
      (when-not (:restore-bpm @state)
        (swap! state assoc :restore-bpm current))
      (audio/set-bpm! (:bpm opts)))
    (set-phase! :recording)
    (midi-capture/start! (assoc opts :bpm (audio/get-bpm))
                         {:on-tick on-tick :on-done on-done})
    (when-let [{:keys [bar-dur]} @midi-capture/take-state]
      (swap! state assoc :take-bpm (round1 (/ 240 bar-dur))))))

(defn- start! []
  (stop-preview!)
  (let [opts (read-fields)]
    (cond
      (:error opts)
      (to-setup! (:error opts))

      (:capture @audio/scheduler-state)
      (to-setup! "an (export :song :realtime) is recording — wait until it has finished")

      :else
      (let [token (do (swap! state assoc :opts opts)
                      (swap! state dissoc :notes :q :code)
                      (new-token!))
            current? #(= token (:token @state))]
        (show-error! nil)
        (set-text! "mcap-status" "waiting for MIDI access…")
        (set-phase! :waiting)
        (-> (midi/ensure-access!)
            (.then (fn [^js access]
                     (when (current?)
                       (if (zero? (.. access -inputs -size))
                         (to-setup! "no MIDI input found — connect a keyboard and try again")
                         (-> (.resume (audio/get-ctx))
                             (.then (fn [_] (when (current?) (begin-take! opts)))))))))
            (.catch (fn [e]
                      (when (current?)
                        (midi-capture/cancel!)
                        (to-setup! (capture/access-error-text e))))))))))

;;; Preview and insert

(defn- toggle-preview! []
  (if (preview/previewing? preview-id)
    (preview/stop!)
    (when-let [code (:code @state)]
      (let [{:keys [ok? error]} (preview/start! :mix {:id preview-id :code code})]
        (show-error! (when-not ok? error)))))
  (render-preview-button!))

(defn- finish!
  "Close after an insert and report it. buffer — the new buffer's name or nil."
  [buffer]
  (let [{:keys [q take-bpm restore-bpm]} @state
        new-bpm? (boolean (and restore-bpm (not (same-bpm? restore-bpm (audio/get-bpm)))))]
    (hide! true)
    (some-> ^js @editor/editor-view (.focus))
    (when-let [f @output-fn]
      (f (capture/done-text q {:bpm take-bpm :buffer buffer :new-bpm? new-bpm?}) :success))))

(defn- insert-at-cursor! []
  (when-let [^js view @editor/editor-view]
    (let [text (.. view -state -doc (toString))
          pos  (.. view -state -selection -main -head)
          {:keys [from insert anchor]}
          (outline/insertion (.parse parser text) text pos (:code @state))]
      (stop-preview!)
      (.dispatch view #js {:changes        #js {:from from :insert insert}
                           :selection      #js {:anchor anchor}
                           :userEvent      "input.capture"
                           :scrollIntoView true})
      (finish! nil))))

(defn- insert-new-buffer! []
  (let [names     (map :name (:buffers (buffers/current-project)))
        take-name (capture/next-take-name names)]
    (stop-preview!)
    (let [r (buffers/create-buffer! take-name (capture/take-buffer-code take-name (:code @state)))]
      (if-let [reason (:error r)]
        (show-error! reason)
        (finish! take-name)))))

(defn- insert! []
  (when (:code @state)
    (if (= "new-buffer" (value "mcap-to"))
      (insert-new-buffer!)
      (insert-at-cursor!))))

;;; Open

(defn- cursor-scale
  "[name root] of the (scale …) in the form under the editor's cursor, or nil."
  []
  (when-let [^js view @editor/editor-view]
    (let [text (.. view -state -doc (toString))]
      (outline/scale-at (.parse parser text) text (.. view -state -selection -main -head)))))

(defn- fill-fields! [{:keys [bars grid bpm count-in click? channel scale to]}]
  (set-value! "mcap-bpm" (if (and bpm (not (playing?))) bpm (round1 (audio/get-bpm))))
  (set-value! "mcap-bars" bars)
  (set-value! "mcap-grid" grid)
  (set-value! "mcap-count-in" count-in)
  (set! (.-checked (el "mcap-click")) click?)
  (set-value! "mcap-channel" (if (= :all channel) "all" channel))
  (set-value! "mcap-scale" (if (vector? scale) (name (first scale)) "none"))
  (set-value! "mcap-root" (if (vector? scale) (name (second scale)) "c4"))
  (set-value! "mcap-to" (name to)))

(defn open!
  "Open the dialog. opts — the options given to (capture! …), parsed
   (capture/parse-args); with any, the count-in starts at once."
  ([] (open! {}))
  ([opts]
   (close!)
   (reset! opener (.-activeElement js/document))
   (reset! visible? true)
   (modal-stack/push! :midi-capture)
   (.remove (.-classList (el "capture-overlay")) "hidden")
   (let [scale  (cursor-scale)
         merged (merge capture/defaults (when scale {:scale scale}) opts)]
     (fill-fields! merged))
   (to-setup! nil)
   (when (seq opts)
     (start!))))

;;; Test handle

(defn snapshot
  "For e2e tests: the phase, the running take's timing, clicks and messages,
   and the generated code."
  []
  (let [{:keys [start bar-dur offset clicks msgs]} @midi-capture/take-state]
    {:phase     (:phase @state)
     :start     start
     :startPerf (when start (+ offset (* 1000 start)))
     :barDur    bar-dur
     :clicks    clicks
     :notes     (when msgs (mapv #(dissoc % :key) msgs))
     :code      (:code @state)}))

;;; Initialization

(defn- options-html [pairs]
  (apply str (for [[v label] pairs]
               (str "<option value=\"" v "\">" label "</option>"))))

(defn- field-html [id label control]
  (str "<div class=\"mcap-field\"><label for=\"" id "\" class=\"ssm-label\">" label "</label>"
       control "</div>"))

(defn- select-html [id pairs]
  (str "<select id=\"" id "\" class=\"ssm-input\">" (options-html pairs) "</select>"))

(defn- modal-html []
  (str "<div class=\"capture-modal\" id=\"capture-modal\" tabindex=\"-1\""
       " role=\"dialog\" aria-modal=\"true\" aria-labelledby=\"mcap-title\">"
       "<div class=\"ssm-header\">"
       "<span class=\"ssm-title-label\" id=\"mcap-title\">MIDI capture</span>"
       "<button type=\"button\" class=\"ssm-close-btn\" id=\"mcap-close\" aria-label=\"Close\">&times;</button>"
       "</div>"
       "<div class=\"ssm-body\">"
       "<div class=\"mcap-grid-fields\">"
       (field-html "mcap-bpm" "BPM"
                   "<input id=\"mcap-bpm\" class=\"ssm-input\" type=\"number\" min=\"20\" max=\"640\" step=\"any\">")
       (field-html "mcap-bars" "Bars"
                   "<input id=\"mcap-bars\" class=\"ssm-input\" type=\"number\" min=\"1\" max=\"16\">")
       (field-html "mcap-grid" "Grid"
                   (select-html "mcap-grid" [[8 "1/8"] [12 "1/8 triplet"] [16 "1/16"]
                                             [24 "1/16 triplet"] [32 "1/32"]]))
       (field-html "mcap-count-in" "Count-in bars"
                   (select-html "mcap-count-in" (for [n (range 0 (inc capture/max-count-in))] [n n])))
       (field-html "mcap-channel" "Channel"
                   (select-html "mcap-channel" (cons ["all" "all"] (for [n (range 1 17)] [n n]))))
       (field-html "mcap-to" "Insert"
                   (select-html "mcap-to" [["cursor" "at the cursor"] ["new-buffer" "new buffer"]]))
       (field-html "mcap-scale" "Scale"
                   (select-html "mcap-scale" (cons ["none" "none"]
                                                   (for [n (theory/scale-names)] [(name n) (name n)]))))
       (field-html "mcap-root" "Root"
                   "<input id=\"mcap-root\" class=\"ssm-input\" type=\"text\" maxlength=\"8\" spellcheck=\"false\" autocomplete=\"off\">")
       "</div>"
       "<div class=\"mcap-check\"><input id=\"mcap-click\" type=\"checkbox\">"
       "<label for=\"mcap-click\" class=\"ssm-label\">click while recording</label></div>"
       "<div id=\"mcap-status\" class=\"mcap-status\" role=\"status\" aria-live=\"polite\"></div>"
       "<div id=\"mcap-error\" class=\"ssm-error\" role=\"alert\"></div>"
       "<span id=\"mcap-code-label\" class=\"ssm-label hidden\">Code</span>"
       "<pre id=\"mcap-code\" class=\"ssm-code-preview hidden\" aria-labelledby=\"mcap-code-label\"></pre>"
       "</div>"
       "<div class=\"ssm-footer\">"
       "<button type=\"button\" class=\"ssm-btn ssm-cancel-btn\" id=\"mcap-cancel\">cancel</button>"
       "<button type=\"button\" class=\"ssm-btn ssm-cancel-btn hidden\" id=\"mcap-preview\">preview</button>"
       "<button type=\"button\" class=\"ssm-btn ssm-submit-btn\" id=\"mcap-start\">start</button>"
       "<button type=\"button\" class=\"ssm-btn ssm-submit-btn hidden\" id=\"mcap-insert\">insert</button>"
       "</div>"
       "</div>"))

(defn- on-keydown [^js e]
  (case (.-key e)
    "Escape" (do (.preventDefault e) (escape!))
    "Tab"    (a11y/trap-tab! e (el "capture-modal"))
    "Enter"  (let [tag (.-tagName (.-target e))]
               (when-not (contains? #{"BUTTON" "SELECT"} tag)
                 (.preventDefault e)
                 (.click (el (main-button (:phase @state))))))
    nil)
  (.stopPropagation e))

(defn init!
  "Create the dialog in the DOM and wire its events. Call once after page load.
   opts — {:set-output! f}"
  [{:keys [set-output!]}]
  (reset! output-fn set-output!)
  (let [overlay (js/document.createElement "div")]
    (set! (.-id overlay) "capture-overlay")
    (set! (.-className overlay) "capture-overlay hidden")
    (set! (.-innerHTML overlay) (modal-html))
    (.appendChild js/document.body overlay)
    (.addEventListener (el "mcap-close")   "click" escape!)
    (.addEventListener (el "mcap-cancel")  "click" escape!)
    (.addEventListener (el "mcap-start")   "click" start!)
    (.addEventListener (el "mcap-preview") "click" toggle-preview!)
    (.addEventListener (el "mcap-insert")  "click" insert!)
    (.addEventListener (el "mcap-scale") "change"
                       (fn [_]
                         (render-fields!)
                         (when (= :review (:phase @state)) (regenerate!))))
    (.addEventListener (el "mcap-grid") "change"
                       (fn [_] (when (= :review (:phase @state)) (regenerate!))))
    (.addEventListener (el "mcap-root") "input"
                       (fn [_] (when (= :review (:phase @state)) (regenerate!))))
    (.addEventListener overlay "click"
                       (fn [^js e] (when (= (.-target e) overlay) (escape!))))
    (.addEventListener overlay "keydown" on-keydown)))
