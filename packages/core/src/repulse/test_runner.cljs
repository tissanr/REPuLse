(ns repulse.test-runner
  (:require [cljs.test :as test]
            [repulse.core-test]
            [repulse.edit-distance-test]
            [repulse.theory-test]
            [repulse.params-test]
            [repulse.envelope-test]
            [repulse.song-test]
            [repulse.lisp.eval-test]
            [repulse.lisp.mini-test]
            [repulse.lisp.integration-test]
            [repulse.fx-test]
            [repulse.session-test]
            [repulse.song-transport-test]
            [repulse.offline-render-test]
            [repulse.loudness-test]
            [repulse.audio.output-test]
            [repulse.wav-test]
            [repulse.zip-test]
            [repulse.midi-export-test]
            [repulse.samples-test]
            [repulse.sound-check-test]
            [repulse.content.demos-test]
            [repulse.ui.timeline-test]
            [repulse.ui.viz-model-test]
            [repulse.outline-test]
            [repulse.lisp-patcher-test]
            [repulse.content.builtin-meta-test]
            [repulse.project-test]
            [repulse.history-test]
            [repulse.project-eval-test]
            [repulse.ai.safety-test]
            [repulse.ai.edit-test]
            [repulse.ai.client-test]
            [repulse.ai.models-test]
            [repulse.ai.tool-calls-test]
            [repulse.ai.knowledge-test]
            [repulse.ai.context-test]
            [repulse.audio-clock-test]
            [repulse.midi-clock-test]
            [repulse.ui.slider-model-test]
            [repulse.ui.status-model-test]
            [repulse.ui.outline-model-test]
            [repulse.ui.selection-test]
            [repulse.ui.inspector-model-test]
            [repulse.ui.markdown-test]
            [repulse.inserts-test]
            [repulse.orbits-test]
            [repulse.tracks-model-test]
            [repulse.voices-test]
            [repulse.audio-scheduler-test]
            [repulse.snippets.preview-policy-test]
            [repulse.rhythm-names-test]
            [repulse.capture-test]))

;; Without this the process exits 0 even when tests fail, so `npm test` (and CI)
;; would pass regardless of the result.
(defmethod test/report [::test/default :end-run-tests] [m]
  (when-not (test/successful? m)
    (set! (.-exitCode js/process) 1)))

(defn main []
  (test/run-tests 'repulse.core-test 'repulse.edit-distance-test
                  'repulse.content.builtin-meta-test 'repulse.theory-test 'repulse.params-test
                  'repulse.envelope-test 'repulse.song-test
                  'repulse.lisp.eval-test 'repulse.lisp.mini-test
                  'repulse.lisp.integration-test
                  'repulse.fx-test 'repulse.session-test
                  'repulse.song-transport-test 'repulse.offline-render-test
                  'repulse.loudness-test 'repulse.audio.output-test
                  'repulse.wav-test 'repulse.zip-test 'repulse.midi-export-test
                  'repulse.samples-test
                  'repulse.sound-check-test
                  'repulse.content.demos-test
                  'repulse.ui.timeline-test
                  'repulse.ui.viz-model-test
                  'repulse.outline-test
                  'repulse.lisp-patcher-test
                  'repulse.project-test 'repulse.history-test
                  'repulse.project-eval-test
                  'repulse.ai.safety-test
                  'repulse.ai.edit-test
                  'repulse.ai.client-test
                  'repulse.ai.models-test
                  'repulse.ai.tool-calls-test
                  'repulse.ai.knowledge-test
                  'repulse.ai.context-test
                  'repulse.audio-clock-test 'repulse.midi-clock-test
                  'repulse.ui.slider-model-test
                  'repulse.ui.status-model-test
                  'repulse.ui.outline-model-test
                  'repulse.ui.selection-test
                  'repulse.ui.inspector-model-test
                  'repulse.ui.markdown-test
                  'repulse.inserts-test
                  'repulse.orbits-test
                  'repulse.tracks-model-test
                  'repulse.voices-test
                  'repulse.audio-scheduler-test
                  'repulse.snippets.preview-policy-test
                  'repulse.rhythm-names-test
                  'repulse.capture-test))
