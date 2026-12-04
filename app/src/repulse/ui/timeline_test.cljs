(ns repulse.ui.timeline-test
  "Phase VIZ1: the panel's modes. The fake-energy code (energy-curve,
   sample-energy, value-pitch) is gone; the event and audio arithmetic is
   tested in repulse.ui.viz-model-test."
  (:require [cljs.test :refer [deftest is]]
            [repulse.ui.timeline :as timeline]
            [repulse.ui.viz-model :as vm]))

(deftest panel-modes
  (is (= ["punch" "roll" "scope" "spec" "level"] (mapv :id timeline/modes)))
  (is (= :punchcard (:kind (first timeline/modes))))
  (is (every? #(contains? vm/opt-specs (:kind %)) timeline/modes))
  (is (every? #(:ok (vm/validate-opts (:kind %) (:opts %))) timeline/modes)))

(deftest panel-height-grows-with-tracks-up-to-40-percent-of-the-window
  ;; few tracks: the 126 px minimum
  (is (= 126 (timeline/panel-height 0 720)))
  (is (= 126 (timeline/panel-height 3 720)))
  ;; 32 px per row while it fits
  (is (= 256 (timeline/panel-height 8 720)))
  ;; 19 tracks (608 px) in a 720 px window: capped at 40 % = 288 px
  (is (= 288 (timeline/panel-height 19 720)))
  ;; a tall window shows them all at 32 px
  (is (= 608 (timeline/panel-height 19 2000)))
  ;; a tiny window never goes below the minimum
  (is (= 126 (timeline/panel-height 19 200))))
