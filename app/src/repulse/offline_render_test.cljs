(ns repulse.offline-render-test
  "Phase EXP1 — pure parts of the offline export: frame counts, tween re-arming,
   FX planning and the fallback notice."
  (:require [cljs.test :refer [deftest is testing]]
            [repulse.audio :as audio]
            [repulse.core :as core]
            [repulse.lisp.core :as lisp]
            [repulse.lisp.eval :as leval]
            [repulse.offline-render :as offline-render]
            [repulse.song :as song]
            [repulse.song-transport :as st]))

(defn- eval-pat [code]
  (let [r (lisp/eval-string code (leval/make-env (fn [] nil) (fn [_] nil)))]
    (is (not (lisp/eval-error? r)) (:message r))
    (:result r)))

(deftest export-frames-test
  (testing "frames = round(secs × sr), shared by offline render and capture (E3)"
    (is (= 352800 (audio/export-frames 8.0 44100)))
    (is (= 329143 (audio/export-frames (* 4 (/ 240 140)) 48000))
        "(export 4) at 140 BPM / 48 kHz — the old (int …) truncation gave 329142")
    (is (= 176400 (audio/export-frames (* 4 1.0) 44100)))
    (is (= 192000 (audio/export-frames (* 4 1.0) 48000)))))

(deftest tween-helpers-test
  (let [pat (eval-pat "(->> (seq :c4) (amp (tween :linear 0 1 4)))")
        ts  (audio/tween-state-for pat 0.25)
        raw (:value (first (core/query-onsets pat {:start [0 1] :end [1 1]})))
        amp (fn [t] (:amp (audio/resolve-tweens raw ts t 1.0)))]
    (testing "tween-state-for finds the tweened param and arms it at start-time"
      (is (= #{:amp} (set (keys ts))))
      (is (= 0.25 (get-in ts [:amp :start-time]))))
    (testing "resolve-tweens interpolates from the armed start (cycle-dur 1.0)"
      (is (= 0.0 (amp 0.25)))
      (is (= 0.5 (amp 2.25)))
      (is (= 1.0 (amp 4.25)))
      (is (= 1.0 (amp 9.0)))
      (is (= 0.0 (amp 0.0)) "before the start the value is clamped to the start"))
    (testing "values without tweens pass through"
      (is (= :bd (audio/resolve-tweens :bd ts 1.0 1.0)))
      (is (= {:note :c4} (audio/resolve-tweens {:note :c4} {} 1.0 1.0)))))
  (testing "rearm-tweens sets every start time to t0 (decision 3)"
    (let [tw {:type :tween :curve :linear :start 0 :end 1 :duration-bars 4}
          st {:a {:amp {:tween tw :start-time 3.5} :pan {:tween tw :start-time 9.0}}
              :b {:amp {:tween tw :start-time 1.0}}}]
      (is (= {:a {:amp {:tween tw :start-time 12.0} :pan {:tween tw :start-time 12.0}}
              :b {:amp {:tween tw :start-time 12.0}}}
             (audio/rearm-tweens st 12.0)))
      (is (= {} (audio/rearm-tweens {} 12.0))))))

(defn- entry [nm ^js plugin & {:as more}]
  (merge {:name nm :plugin plugin :active? false :bypassed? false} more))

(deftest fx-plan-test
  (let [effect  #js {:type "effect" :name "reverb" :getParams (fn [] #js {})}
        visual  #js {:type "visual" :name "scope"}
        no-get  (doto #js {:type "effect" :name "third-party"}
                  (aset "getParams" (fn [] #js {}))
                  (aset "__repulseDefaultGetParams" true))
        entries [(entry "reverb" effect :active? true)
                 (entry "scope" visual)
                 (entry "third-party" no-get)]]
    (testing "a visual entry is skipped; an unused plugin without getParams is rebuilt"
      (let [plan (offline-render/fx-plan entries #{"reverb"})]
        (is (= ["scope"] (:skip plan)))
        (is (= ["reverb" "third-party"] (mapv :name (:build plan))))
        (is (nil? (:fail plan)))
        (is (nil? (offline-render/fx-plan-reason plan)))))
    (testing "a used plugin whose getParams is the installed default fails, naming it"
      (let [plan (offline-render/fx-plan entries #{"reverb" "third-party"})]
        (is (= {:plugin "third-party" :reason "no getParams"} (:fail plan)))
        (is (= "plugin \"third-party\" can't be rebuilt offline (no getParams)"
               (offline-render/fx-plan-reason plan)))
        (is (= "offline render unavailable (plugin \"third-party\" can't be rebuilt offline (no getParams)) — capturing in real time instead…"
               (st/fallback-notice (offline-render/fx-plan-reason plan))))))))

(deftest used-effects-test
  (let [pat (assoc (eval-pat "(seq :bd)")
                   :track-fx [{:name "delay" :params {"value" 0.25}}
                              {:name "oscilloscope" :params {}}])]
    (is (= #{"reverb" "delay" "oscilloscope"}
           (offline-render/used-effects [{:name "reverb" :active? true}
                                         {:name "filter" :active? false}]
                                        {:a pat})))))

(deftest used-effects-master-false-test
  (let [pat (assoc (eval-pat "(seq :bd)")
                   :track-fx [{:name "delay" :params {"value" 0.25}}])
        entries [{:name "reverb" :active? true} {:name "third-party" :active? true}]]
    (testing "SK1 stems (K5): the global chain doesn't count, track FX still do"
      (is (= #{"delay"} (offline-render/used-effects entries {:a pat} {:master? false})))
      (is (= #{"delay" "reverb" "third-party"}
             (offline-render/used-effects entries {:a pat} {:master? true})))
      (is (= #{"delay" "reverb" "third-party"}
             (offline-render/used-effects entries {:a pat}))
          "default = today's behaviour"))))

(deftest stems-job-frames-test
  (testing "SK1: every stem of a job has the same length; the job keys don't change it"
    (let [pat (eval-pat "(seq :bd)")
          s   (song/make-song [(song/make-section :a 8 [:a])] {:end :stop} [:a] nil)
          job {:kind :song :tracks {:a pat} :song s :tail 2 :cycle-dur (/ 240.0 140)}]
      (is (= 693000 (offline-render/job-frames job 44100)))
      (is (= 754286 (offline-render/job-frames job 48000)))
      (is (= (offline-render/job-frames job 44100)
             (offline-render/job-frames (assoc job :stem :a :master? false) 44100)))
      (is (= 352800 (offline-render/job-frames {:kind :cycles :tracks {:a pat} :n 4 :cycle-dur 2.0} 44100)))
      (is (= 384000 (offline-render/job-frames {:kind :cycles :tracks {:a pat} :n 4 :cycle-dur 2.0} 48000))))))

(deftest job-frames-and-events-test
  (let [pat (eval-pat "(seq :bd :_ :hh :_)")]
    (testing ":cycles — n cycles, t = whole start × cycle-dur (rests pass through, as in the scheduler)"
      (let [job {:kind :cycles :tracks {:a pat} :n 2 :cycle-dur 1.0}]
        (is (= 96000 (offline-render/job-frames job 48000)))
        (is (= [[:a :bd 0] [:a :_ 0.25] [:a :hh 0.5] [:a :_ 0.75]
                [:a :bd 1] [:a :_ 1.25] [:a :hh 1.5] [:a :_ 1.75]]
               (mapv (fn [{:keys [track event t]}] [track (:value event) t])
                     (offline-render/job-events job))))))
    (testing ":song — one pass plus tail, song bar b queries cycle b"
      (let [s   (song/make-song [(song/make-section :a 2 [:a])] {:end :stop} [:a] nil)
            job {:kind :song :tracks {:a pat} :song s :tail 0.5 :cycle-dur 0.5}]
        (is (= 72000 (offline-render/job-frames job 48000)))
        (is (= [[:a :bd 0] [:a :_ 0.125] [:a :hh 0.25] [:a :_ 0.375]
                [:a :bd 0.5] [:a :_ 0.625] [:a :hh 0.75] [:a :_ 0.875]]
               (mapv (fn [{:keys [track event t]}] [track (:value event) t])
                     (offline-render/job-events job))))))))

(deftest smp1-region-job-frames-and-events
  (testing "a loop-region job renders bars from-bar … to-bar−1, t relative to from-bar"
    (let [pat (eval-pat "(seq :bd :hh)")
          s   (song/make-song [(song/make-section :a 1 [:a]) (song/make-section :b 2 [:a])
                               (song/make-section :c 1 [:a])]
                              {:end :stop} [:a] nil)
          job {:kind :song :tracks {:a pat} :song s :tail 0.5 :cycle-dur 1.0
               :from-bar 1 :to-bar 3}]
      (is (= [1 3] (offline-render/job-bars job)))
      (is (= [0 4] (offline-render/job-bars (dissoc job :from-bar :to-bar))))
      (is (= 120000 (offline-render/job-frames job 48000)) "2 bars + 0.5 s tail")
      (is (= [[:a :bd 0] [:a :hh 0.5] [:a :bd 1] [:a :hh 1.5]]
             (mapv (fn [{:keys [track event t]}] [track (:value event) t])
                   (offline-render/job-events job))))))
  (testing "song-time automation is evaluated at the song bar, as if played from bar 0"
    (let [s   (song/make-song
               [(song/make-section :a 2 [:h]
                                   [(song/make-automation :h :amp (song/make-ramp :linear 0 1) {})])]
               {:end :stop} [:h] nil)
          job {:kind :song :tracks {:h (core/pure :hh)} :song s :tail 0 :cycle-dur 1.0}
          amp (fn [j] (mapv #(get-in % [:event :value :amp]) (offline-render/job-events j)))]
      (is (= [0.5] (amp (assoc job :from-bar 1 :to-bar 2))))
      (is (= (subvec (amp job) 1) (amp (assoc job :from-bar 1 :to-bar 2)))))))

(deftest song2-automated-job-events-test
  (testing "R15: job-events of an automated song — hats amp rises strictly over the build"
    (let [tracks {:kick  (core/seq* [:bd :bd :bd :bd])
                  :hats  (core/fast 4 (core/pure :hh))
                  :snare (core/seq* [:_ :sd :_ :sd])
                  :bass  (core/pure :c2)}
          s (song/make-song
             [(song/make-section :intro 2 [:kick])
              (song/make-section :build 4 [:kick :hats :bass]
                                 [(song/make-automation :hats :amp (song/make-ramp :linear 0 1) {})
                                  (song/make-fill :snare 1 (core/fast 2 (core/pure :sd)))
                                  (song/make-fill :kick 1 :_)])
              (song/make-section :drop 2 :all)]
             {} [:kick :hats :snare :bass] nil)
          evs  (offline-render/job-events {:kind :song :song s :tracks tracks :cycle-dur 2})
          hats (filterv #(and (= :hats (:track %)) (map? (:value (:event %)))) evs)
          amps (mapv #(:amp (:value (:event %))) hats)]
      (is (= 16 (count hats)))
      (is (= 4.0 (:t (first hats))))
      (is (apply < amps) "strictly increasing"))))

(deftest synthetic-song-buffer-test
  (testing "E9: (export n) falls back to a one-section song of n bars"
    (let [pat (eval-pat "(seq :bd)")
          {:keys [tracks] s :song} (st/synthetic-song-buffer {:a pat :b pat} 3)]
      (is (= [:a :b] (mapv first tracks)))
      (is (= 3 (song/song-length s)))
      (is (= :stop (:end s)))
      (is (= [:a :b] (:tracks (first (:sections s))))))))

(deftest qa1-job-events-isolate-failing-track
  (let [good (eval-pat "(seq :bd :hh)")
        ;; fails in cycle 1 only: "<1 x>" makes fast see :x on odd cycles
        bad  (eval-pat "(fast \"<1 x>\" (seq :sd))")
        errs (atom [])
        on-e (fn [t e] (swap! errs conj [t (ex-message e)]))]
    (testing ":cycles — the failing track is left out of that cycle only"
      (let [evs (offline-render/job-events {:kind :cycles :tracks {:a good :b bad}
                                            :n 2 :cycle-dur 1.0}
                                           on-e)]
        (is (= [[:a :bd 0] [:a :hh 0.5] [:b :sd 0] [:a :bd 1] [:a :hh 1.5]]
               (mapv (fn [{:keys [track event t]}] [track (:value event) t]) evs)))
        (is (= [[:b "Expected a number, got :x"]] @errs))))
    (testing ":song — same isolation"
      (reset! errs [])
      (let [s   (song/make-song [(song/make-section :s 2 [:a :b])] {:end :stop} [:a :b] nil)
            evs (offline-render/job-events {:kind :song :song s :tracks {:a good :b bad}
                                            :cycle-dur 1.0}
                                           on-e)]
        (is (= 5 (count evs)))
        (is (= [[:b "Expected a number, got :x"]] @errs))))))

(deftest qa1-query-error-message
  (is (= "Error in track :hats: boom" (audio/query-error-message :hats "boom")))
  (is (= "Error in pattern: boom" (audio/query-error-message :_ "boom"))))
