(ns repulse.audio.play
  "Synthesis dispatch: worklet triggers, event output routing, play-event, and the offline WASM worklet (EXP1). Part of repulse.audio (QA7 split)."
  (:require [repulse.inserts :as inserts]
            [repulse.orbits :as orbits]
            [repulse.samples :as samples]
            [repulse.synth :as synth]
            [repulse.theory :as theory]
            [repulse.voices :as voices]
            [repulse.audio.graph :refer [debug? master-gain meter-slot-for offline-context? offline-graph output-for-track public-url track-tap worklet-node worklet-ready?]]
            [repulse.audio.js-voices :refer [make-hihat make-kick make-noise make-osc make-sine make-snare make-square output-node]]
            [repulse.audio.js-inserts :refer [cached-curve insert-biquad insert-shaper lp-lfo! pitch-mods! schedule-disconnect! vowel-stage warn-coarse!]]))

;;; Synthesis dispatch

(defn- worklet-target
  "The WASM worklet that play-event dispatches to for context ac:
   {:node :ready? :master}. A registered offline graph has its own worklet and
   master gain; otherwise the real-time atoms."
  [ac]
  (if-let [g (offline-graph ac)]
    {:node (:worklet-node g) :ready? true :master (:master-gain g)}
    {:node @worklet-node :ready? @worklet-ready? :master @master-gain}))

(defn- worklet-trigger!
  "Send a trigger message to the AudioWorklet. Returns true if worklet is ready.
   dest must be the target's master gain — the worklet always outputs there and
   cannot be redirected (decision E1: same rule offline and in real time)."
  [{:keys [node ready? master meter]} value t dest]
  (when (and ready? node (= dest master))
    (.. ^js node -port
        (postMessage (cond-> #js {:type "trigger" :value value :time t}
                       meter (doto (aset "meter" meter)))))
    true))

(defn- worklet-trigger-v3!
  "Send a trigger to the WASM worklet with explicit synthesis parameters, the
   event's insert params (Phase TL7a), its orbit sends (Phase TL7b) and its
   envelopes / pitch modulation (Phase TL7c, pm from inserts/pitch-params;
   gate = event length in seconds or nil). ins, snd, pm nil sends the smaller
   trigger_v2 message. Returns true if ready. dest must be the target's master
   gain — the worklet always outputs there."
  [{:keys [node ready? master meter]} value t amp attack decay pan ins snd pm gate dest]
  (when (and ready? node (= dest master))
    (when debug? (js/console.log "[REPuLse] triggering WASM:" value "at t=" t "amp=" amp))
    (.. ^js node -port
        (postMessage
          (cond-> (if (or ins snd pm)
            ;; Slot layout = engine.rs trigger_v3 (appended, never reordered):
            ;; 0–3 voice · 4–11 inserts · 12–14 room delay orbit · 15–40 TL7c.
            ;; 41–43 SYN6 cutoff LFO (after TL7c's slots).
            (let [lfo (:lp-lfo ins)
                  c?  (or (inserts/tl7c? ins pm) (some? lfo))]
              #js {:type "trigger_v3" :value value :time t
                   :params (js/Float32Array.from
                             (clj->js (cond-> (into [amp attack decay pan]
                                                    (inserts/wasm-slots (or ins inserts/off)))
                                        (or snd c?) (into (orbits/wasm-slots snd))
                                        c?          (into (inserts/wasm-slots-tl7c ins pm gate))
                                        lfo         (into [(:rate lfo) (:phase lfo) (:depth lfo)]))))})
            #js {:type "trigger_v2" :value value :time t
                 :amp amp :attack attack :decay decay :pan pan})
            ;; Phase VIZ1: the track's meter slot (worklet → engine.meter_next)
            meter (doto (aset "meter" meter)))))
    true))


(defn- event-output
  "Return the node a JS voice should connect to. If the event has insert params
   (ins, from inserts/insert-params), build lpf → hpf → bpf → vowel → crush →
   shape → postgain (only the stages present; filter envelopes from TL7c ride
   on their biquad, released at gate seconds) ending in dest, and schedule
   disconnection after the voice ends. gain ≠ 1 adds a leading GainNode
   (defsynth voices, whose amp the audio layer does not control). Orbit sends
   (snd, from orbits/send-params, Phase TL7b) add an output GainNode at the end
   of the chain that feeds dest (dry) and the room/delay inputs of the event's
   orbit. Without any of these, return dest — no extra nodes. coarse has no
   node here (warned once)."
  ([ac t ins snd dest dur] (event-output ac t ins snd dest dur 1.0 nil nil))
  ([ac t ins snd dest dur gain gate] (event-output ac t ins snd dest dur gain gate nil))
  ([ac t ins snd dest dur gain gate track-name]
   (if (and (nil? ins) (nil? snd) (== gain 1))
     dest
     (let [{:keys [lpf resonance hpf hpq bpf bpq shape crush
                   lp-env hp-env bp-env vowel coarse postgain]} ins
           node   (fn [n] {:in n :out n :nodes [n]})
           levels (when crush (inserts/crush-levels crush))
           _      (when coarse (warn-coarse!))
           stages (cond-> []
                    (not (== gain 1))
                    (conj (node (let [n (.createGain ac)]
                                  (.setValueAtTime (.-gain n) gain t)
                                  n)))
                    lpf    (conj (node (lp-lfo! ac t (insert-biquad ac t "lowpass" lpf resonance lp-env gate)
                                                 (:lp-lfo ins) dur)))
                    hpf    (conj (node (insert-biquad ac t "highpass" hpf hpq hp-env gate)))
                    bpf    (conj (node (insert-biquad ac t "bandpass" bpf bpq bp-env gate)))
                    vowel  (conj (vowel-stage ac t vowel))
                    levels (conj (node (insert-shaper ac (cached-curve :crush crush))))
                    (and shape (pos? shape))
                    (conj (node (insert-shaper ac (cached-curve :shape shape))))
                    (and postgain (not= postgain 1.0))
                    (conj (node (let [n (.createGain ac)]
                                  (.setValueAtTime (.-gain n) postgain t)
                                  n)))
                    snd    (conj (node (.createGain ac))))
           ;; coarse alone builds no stage: connect straight to dest.
           stages (if (seq stages) stages [(node (.createGain ac))])
           sends  (when snd (orbits/send! ac t (:out (peek stages)) snd (output-node ac)))]
       (doseq [[a b] (partition 2 1 stages)]
         (.connect (:out a) (:in b)))
       (.connect (:out (peek stages)) dest)
       (schedule-disconnect! ac t (into (vec (mapcat :nodes stages)) sends) dur track-name)
       (:in (first stages))))))

(defn- sample-length
  "Promise of how long sample n of bank sounds for the event params in extra
   (playback-plan :length), or nil when the bank has no such sample."
  [ac bank n extra]
  (when-let [url (samples/pick-url bank n extra)]
    (-> (samples/get-buffer! url ac)
        (.then (fn [buf] (:length (samples/playback-plan extra (.-duration buf)))))
        (.catch (fn [_] nil)))))

(defn- js-kit
  "JS fallback of a synthesized kit voice (SYN6 B4): the nearest JS voice
   from voices/js-drum. No choke, tone ignored. Since the default-kit decision
   (2026-11-21) this is also what bare :bd :sd :hh :oh … play on the JS path;
   the old fixed JS drums (js-synth) are gone."
  [ac t drum value amp pan dest]
  (let [p (voices/js-drum drum value)]
    (case (:kind p)
      :kick   (make-kick ac t amp pan dest (:f-start p) (:f-end p) (:sweep p) (:dur p))
      :sine   (make-sine ac t (:freq p) (:dur p) amp 0.001 pan dest)
      :snare  (make-snare ac t amp pan dest (:dur p))
      :hihat  (make-hihat ac t amp pan dest (:dur p) (:gain p) (:hpf p))
      :square (make-square ac t (:freq p) (:dur p) amp 0.001 pan dest 0.5)
      (make-sine ac t 440 1.5 amp 0.001 pan dest))))

(def ^:private sample-param-keys
  [:rate :begin :end :loop :loop-begin :loop-end :unit :accelerate :legato :sustain :cut])

(defn- sample-extra
  "Sample playback params of an event value plus the event timing (TL6, S12).
   With pitch modulation (pm, TL7c) :on-source applies pitch! to the source."
  ([value timing] (sample-extra value timing nil nil))
  ([value timing pitch! pm]
   (cond-> (merge (select-keys value (conj sample-param-keys :velocity))
                  (select-keys timing [:dur :cycle-dur]))
     pm (assoc :on-source (fn [src _t'] (pitch! src))))))

(defn play-event
  "Play one event value at audio time t. timing — optional {:dur :cycle-dur} in
   seconds (TL6): needed by legato, looped samples and unit :c.
   Per-event inserts (TL7a: lpf hpf bpf crush shape) run in WASM when the worklet
   takes the event, else as native Web Audio nodes in front of dest; gain and
   velocity multiply the voice amp. Orbit sends (TL7b: room delay orbit) go out
   on the worklet's send buses or through per-event send GainNodes; size,
   delay-time and delay-feedback set the event's orbit at t.
   TL7c: filter envelopes ride on the inserts (gate = (:dur timing)); penv/vib
   modulate tonal voices and samples (not drums, noise, ks or defsynth);
   nudge shifts t; delay-sync sets the orbit delay in cycles."
  ([ac t value] (play-event ac t value nil nil))
  ([ac t value track-name] (play-event ac t value track-name nil))
  ([ac t0 value0 track-name timing]
   ;; An OfflineAudioContext without a registered graph has no worklet — skip
   ;; to JS fallbacks (TEST1 harness). A registered offline graph (EXP1 export)
   ;; takes exactly the real-time branches.
   (let [;; SYN6 C1/C2: instrument presets and accent expand into ordinary
         ;; event parameters (a defsynth of the same name wins).
         value    (if (and (map? value0) (not (synth/lookup-synth (:synth value0))))
                    (voices/expand-preset value0)
                    value0)
         nud      (inserts/nudge value)
         t        (if (zero? nud)
                    t0
                    (cond-> (+ t0 nud) (offline-context? ac) (max 0)))
         offline? (and (offline-context? ac) (nil? (offline-graph ac)))
         wt       (when-not offline?
                    (assoc (worklet-target ac) :meter (meter-slot-for ac track-name)))
         dest     (output-for-track ac track-name)
         ;; VIZ1: JS voices enter through the track's tap; dest stays the
         ;; WASM-eligibility check (worklet-trigger! needs it = master).
         jd       (track-tap ac track-name dest)
         ins      (let [ins (inserts/insert-params value)
                        ;; SYN6 C3: cutoff LFO rides on the low-pass.
                        lfo (when (map? value) (voices/lp-lfo value t (:cycle-dur timing)))]
                    (cond-> ins lfo (assoc :lp-lfo lfo)))
         snd      (orbits/send-params value)
         af       (inserts/amp-factor value)
         pm       (inserts/pitch-params value)
         gate     (:dur timing)
         ;; TL7c: pitch envelope / vibrato on a JS voice's source node.
         pitch!   (fn [src] (when (and pm src) (pitch-mods! ac t src pm gate)) src)
         ;; Destination for a JS voice sounding dur seconds. Only called on the
         ;; fallback branches, so a worklet event never builds a node chain; WASM
         ;; eligibility is still decided on the original dest.
         js-dest  (fn [dur] (event-output ac t ins snd jd dur 1.0 gate track-name))]
     ;; TL7b: size / delay-time / delay-feedback set the event's orbit, whichever
     ;; path plays the voice (and even when its own sends are 0). Rests carry
     ;; the keys too but are not events.
     (when (and (map? value) (not= :_ (:note value)))
       (orbits/apply-orbit-settings! ac (orbits/orbit-index (:orbit value)) t value
                                     (:cycle-dur timing)))
     (cond
       ;; Silence / rest
       (= value :_) nil

       ;; User-defined synth — check BEFORE built-in dispatch.
       ;; Produced by (synth :my-synth pat) when :my-synth is registered via defsynth.
       (and (map? value) (:synth value) (synth/lookup-synth (:synth value)))
       (let [synth-def (synth/lookup-synth (:synth value))]
         ;; The defsynth's own envelope sets its length (unknown here); 30 s
         ;; bounds the cleanup so long pads are never cut.
         (synth/play-synth! ac t synth-def value (event-output ac t ins snd jd 30.0 af gate track-name)))

       ;; Bare defsynth name — (seq :lfo-sine) triggers a parameterless synth,
       ;; e.g. a bus writer. Note names keep their meaning.
       (and (keyword? value) (not (theory/note-keyword? value)) (synth/lookup-synth value))
       (synth/play-synth! ac t (synth/lookup-synth value) {} jd)

       ;; Parameter map {:note … :amp … :attack … :decay … :pan … :synth …}
       ;; from amp/attack/decay/release/pan/saw/square/noise/fm transformers
       (and (map? value) (:note value))
       (let [note     (:note value)
             amp-v    (float (* (:amp value 1.0) af))
             attack-v (float (:attack value 0.001))
             decay-v  (float (:decay value 1.5))
             pan-v    (float (:pan value 0.0))
             synth    (:synth value)
             wasm!    (fn [v] (worklet-trigger-v3! wt v t amp-v attack-v decay-v pan-v ins snd pm gate dest))
             tone-dur (+ attack-v decay-v)]
         (cond
           (= note :_) nil

           ;; SYN6: noise for every non-rest event (owner decision 4).
           (= synth :noise)
           (let [hz  (voices/event-hz value)
                 dv  (float (:decay value 0.3))]
             (or (when-not offline?
                   (worklet-trigger-v3! wt (voices/noise-string value hz) t amp-v 0.001 dv
                                        pan-v ins snd pm gate dest))
                 (make-noise ac t dv amp-v pan-v (js-dest dv)
                             (assoc (select-keys value [:color :density]) :freq hz))))

           ;; SYN6: band-limited oscillators — saw square pulse tri sine supersaw
           (voices/osc-voice? synth)
           (let [hz (if (theory/note-keyword? note) (theory/note->hz note) (double note))
                 v  (voices/with-defaults value)]
             (or (when-not offline? (wasm! (voices/osc-string v hz)))
                 (make-osc ac t hz decay-v amp-v attack-v pan-v (js-dest tone-dur) v pitch!)))

           (= synth :fm)
           (let [hz    (if (theory/note-keyword? note) (theory/note->hz note) (double note))
                 index (or (:index value) 1.0)
                 ratio (or (:ratio value) 2.0)]
             (or (when-not offline? (wasm! (str "fm:" hz ":" index ":" ratio)))
                 ;; JS fallback: sine (FM needs two connected oscillators — WASM only)
                 (pitch! (make-sine ac t hz decay-v amp-v attack-v pan-v (js-dest tone-dur)))))

           (contains? voices/fm-presets synth)
           (let [hz     (if (theory/note-keyword? note) (theory/note->hz note) (double note))
                 preset (clojure.core/name synth)]
             (or (when-not offline? (wasm! (str "fm:" preset ":" hz)))
                 (pitch! (make-sine ac t hz decay-v amp-v attack-v pan-v (js-dest tone-dur)))))

           (contains? voices/string-presets synth)
           (let [hz     (if (theory/note-keyword? note) (theory/note->hz note) (double note))
                 preset (clojure.core/name synth)]
             (or (when-not offline? (wasm! (str "ks:" preset ":" hz)))
                 (make-sine ac t hz decay-v amp-v attack-v pan-v (js-dest tone-dur))))

           ;; Standard note/sample dispatch
           (keyword? note)
           (if (theory/note-keyword? note)
             (let [hz (theory/note->hz note)]
               (or (when-not offline? (wasm! (str hz)))
                   (pitch! (make-sine ac t hz decay-v amp-v attack-v pan-v (js-dest tone-dur)))))
             (let [route (voices/drum-route note
                                            (or (:bank-prefix value) @samples/active-bank-prefix)
                                            samples/has-bank?)]
               (case (:kind route)
                 :sample
                 (let [bank  (:bank route)
                       extra (assoc (sample-extra value timing pitch! pm) :seed t)]
                   (samples/play! ac t bank 0 amp-v pan-v extra
                                  (js-dest (when ins (sample-length ac bank 0 extra)))))
                 ;; SYN6 kit voice — the default drum kit (decision 2026-11-21,
                 ;; see voices/drum-route): tune / tone / decay travel in the string.
                 :synth-drum
                 (or (when-not offline? (wasm! (voices/drum-string (:name route) value)))
                     (js-kit ac t (:name route) value amp-v pan-v (js-dest 2.0)))
                 ;; :unknown — a quiet 440 Hz sine (the engine plays any
                 ;; unparsable string as 440 Hz); sound-check warns.
                 (or (when-not offline? (wasm! (name note)))
                     (make-sine ac t 440 1.5 amp-v 0.001 pan-v (js-dest 1.5))))))

           (number? note)
           (or (when-not offline? (wasm! (str note)))
               (pitch! (make-sine ac t note decay-v amp-v attack-v pan-v (js-dest tone-dur))))))

       ;; Map {:bank :bd :n 2} from (sound :bd 2) — always use samples
       (and (map? value) (:bank value))
       (let [{:keys [bank n]} value
             amp-v  (float (* (:amp value 1.0) af))
             pan-v  (float (:pan  value 0.0))
             extra  (assoc (sample-extra value timing pitch! pm) :seed t :fixed-take true)]
         (if (samples/has-bank? bank)
           (samples/play! ac t bank n amp-v pan-v extra
                          (js-dest (when ins (sample-length ac bank n extra))))
           (if offline?
             (make-sine ac t 440 1.5 1.0 0.001 0.0 jd)
             (or (worklet-trigger-v3! wt (name bank) t amp-v 0.001 1.5 pan-v ins snd pm gate dest)
                 (make-sine ac t 440 1.5 amp-v 0.001 pan-v (js-dest 1.5))))))

       ;; Keyword — note name → Hz tone, or sample bank
       (keyword? value)
       (if (theory/note-keyword? value)
         (let [hz (theory/note->hz value)]
           (if offline?
             (make-sine ac t hz 1.5 1.0 0.001 0.0 jd)
             (or (worklet-trigger! wt (str hz) t dest)
                 (make-sine ac t hz 1.5 1.0 0.001 0.0 jd))))
         (let [route (voices/drum-route value @samples/active-bank-prefix samples/has-bank?)]
           (case (:kind route)
             :sample     (samples/play! ac t (:bank route) 0 1.0 0.0 {} jd)
             :synth-drum (or (when-not offline?
                               (worklet-trigger! wt (voices/drum-string (:name route) nil) t dest))
                             (js-kit ac t (:name route) nil 1.0 0.0 jd))
             ;; :unknown — 440 Hz sine
             (if offline?
               (make-sine ac t 440 1.5 1.0 0.001 0.0 jd)
               (or (worklet-trigger! wt (name value) t dest)
                   (make-sine ac t 440 1.5 1.0 0.001 0.0 jd))))))

       ;; Map with :synth :noise — no :note key
       (and (map? value) (= (:synth value) :noise))
       (let [amp-v  (float (* (:amp value 1.0) af))
             decay-v (float (:decay value 0.3))
             pan-v  (float (:pan value 0.0))]
         (or (when-not offline?
               (worklet-trigger-v3! wt (voices/noise-string value nil) t amp-v 0.001 decay-v
                                    pan-v ins snd pm gate dest))
             (make-noise ac t decay-v amp-v pan-v (js-dest decay-v)
                         (select-keys value [:color :density]))))

       ;; Number — frequency in Hz
       (number? value)
       (if offline?
         (make-sine ac t value 1.5 1.0 0.001 0.0 jd)
         (or (worklet-trigger! wt (str value) t dest)
             (make-sine ac t value 1.5 1.0 0.001 0.0 jd)))

       :else (make-sine ac t 440 1.5 1.0 0.001 0.0 jd)))))

;;; Offline WASM worklet (Phase EXP1, decision E11)

(def ^:private offline-init-timeout-ms 5000)

(defn init-offline-worklet!
  "Load the WASM worklet into an OfflineAudioContext, connect it to dest (the
   offline master gain) and initialise the engine with freshly fetched WASM
   bytes. → Promise<node>; rejects on any addModule/fetch failure, on the
   worklet's \"error\" message and after 5 s without \"ready\"."
  [^js offline dest]
  (js/Promise.
   (fn [resolve reject]
     (let [done?  (atom false)
           finish (fn [f v] (when-not @done? (reset! done? true) (f v)))
           timer  (js/setTimeout
                   #(finish reject (js/Error. "WASM worklet did not report ready within 5 s"))
                   offline-init-timeout-ms)
           fail   (fn [e] (js/clearTimeout timer) (finish reject e))]
       (if-let [worklet (.-audioWorklet offline)]
         (-> (.addModule worklet (public-url "worklet.js"))
             (.then (fn []
                      (let [node (js/AudioWorkletNode. offline "repulse-processor"
                                                       (clj->js orbits/worklet-outputs))]
                        (.connect node dest 0)
                        (orbits/connect-worklet! offline node dest)
                        (set! (.. node -port -onmessage)
                              (fn [e]
                                (let [d (.-data e)]
                                  (case (.-type d)
                                    "ready" (do (js/clearTimeout timer) (finish resolve node))
                                    "error" (fail (js/Error. (str "WASM init failed: " (.-message d))))
                                    "synced" (when-let [cb (aget node "__repulseOnSynced")]
                                               (cb (.-id d)))
                                    nil))))
                        (-> (js/fetch (public-url "repulse_audio_bg.wasm"))
                            (.then (fn [^js resp]
                                     (if (.-ok resp)
                                       (.arrayBuffer resp)
                                       (throw (js/Error. (str "WASM fetch failed (HTTP " (.-status resp) ")"))))))
                            (.then (fn [buf]
                                     (.. node -port
                                         (postMessage #js {:type "init" :wasmBytes buf} #js [buf]))))))))
             (.catch fail))
         (fail (js/Error. "AudioWorklet unavailable offline")))))))

(defonce ^:private sync-counter (atom 0))

(defn sync-worklet!
  "Post {type: \"sync\", id} to an offline worklet node and resolve once it
   answers \"synced\" — every message posted before has then been handled.
   Rejects after 5 s."
  [^js node]
  (js/Promise.
   (fn [resolve reject]
     (let [id    (swap! sync-counter inc)
           timer (js/setTimeout #(reject (js/Error. "WASM worklet did not answer sync within 5 s"))
                                offline-init-timeout-ms)]
       (aset node "__repulseOnSynced"
             (fn [got] (when (= got id) (js/clearTimeout timer) (resolve true))))
       (.. node -port (postMessage #js {:type "sync" :id id}))))))
