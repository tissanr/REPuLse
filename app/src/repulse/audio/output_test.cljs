(ns repulse.audio.output-test
  (:require [cljs.test :refer [deftest is testing]]
            [repulse.audio.graph :as graph]
            [repulse.audio.output :as output]))

(deftest stage-gain
  (let [mk output/DEFAULT-MAKEUP-DB]
    (testing "make-up plus the user's gain with the limiter loaded"
      (is (= mk (output/stage-gain-db {:gain-db 0 :limiter? true} true)))
      (is (= (- mk 6) (output/stage-gain-db {:gain-db -6 :limiter? true} true))))
    (testing "unity until the limiter has loaded, whatever the gain"
      (is (= 0 (output/stage-gain-db {:gain-db 0 :limiter? true} false)))
      (is (= 0 (output/stage-gain-db {:gain-db 12 :limiter? true} false))))
    (testing ":limiter false: gain relative to unity"
      (is (= 0 (output/stage-gain-db {:gain-db 0 :limiter? false} true)))
      (is (= 3 (output/stage-gain-db {:gain-db 3 :limiter? false} false))))))

(deftest labels
  (is (= "3" (output/db-label 3)))
  (is (= "-12.5" (output/db-label -12.5)))
  (is (= "0" (output/db-label -0.01)))
  (is (= "-6.3" (output/db-label -6.28))))

(deftest limiter-latency
  (is (= 231 (output/limiter-latency-frames 44100)))
  (is (= 250 (output/limiter-latency-frames 48000))))

(defn- fake-node [log nm]
  #js {:connect    (fn [^js to] (swap! log conj [nm (.-nm to)]))
       :disconnect (fn [] nil)
       :nm         nm})

(deftest wiring
  (let [log   (atom [])
        atoms {:tap graph/master-tap :gain output/out-gain :limiter output/out-limiter
               :rec graph/recorder-node :anl graph/analyser-node}
        saved (into {} (map (fn [[k a]] [k @a]) atoms))
        opts  @output/opts
        wire! (fn [ks o]
                (doseq [[k a] atoms] (reset! a (when (ks k) (fake-node log (name k)))))
                (reset! output/opts o)
                (reset! log [])
                (output/rewire!)
                @log)]
    (try
      (is (= [["tap" "gain"] ["gain" "limiter"] ["limiter" "rec"] ["rec" "anl"]]
             (wire! #{:tap :gain :limiter :rec :anl} output/default-opts)))
      (is (= [["tap" "gain"] ["gain" "rec"] ["rec" "anl"]]
             (wire! #{:tap :gain :limiter :rec :anl} {:gain-db 0 :limiter? false}))
          "(master :limiter false)")
      (is (= [["tap" "gain"] ["gain" "anl"]]
             (wire! #{:tap :gain :anl} output/default-opts))
          "neither worklet loaded yet")
      (finally
        (doseq [[k a] atoms] (reset! a (get saved k)))
        (reset! output/opts opts)))))
