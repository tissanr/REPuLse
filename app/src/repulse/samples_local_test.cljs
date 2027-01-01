(ns repulse.samples-local-test
  (:require [cljs.test :refer [deftest is testing]]
            [repulse.samples-local :as sl]))

(deftest audio-file-test
  (is (sl/audio-file? "my-kit/kick.wav"))
  (is (sl/audio-file? "KICK.WAV"))
  (is (sl/audio-file? "a/b/c.flac"))
  (is (sl/audio-file? "x.aif"))
  (is (not (sl/audio-file? "my-kit/README.md")))
  (is (not (sl/audio-file? "wav")))
  (is (not (sl/audio-file? ".wav"))))

(deftest sanitize-bank-name-test
  (is (= "my-kit" (sl/sanitize-bank-name "my-kit")))
  (is (= "my-kit" (sl/sanitize-bank-name "My Kit")))
  (is (= "tr-909-v2" (sl/sanitize-bank-name "TR 909.v2")))
  (is (= "drums" (sl/sanitize-bank-name "Drums_!")))
  (is (= "local" (sl/sanitize-bank-name "")))
  (is (= "local" (sl/sanitize-bank-name "äöü"))))

(deftest natural-sort-test
  (is (= ["hat2" "hat10" "kick" "snare"]
         (vec (sl/natural-sort-by identity ["snare" "hat10" "kick" "hat2"]))))
  (is (= ["a1b2" "a1b10" "a2"] (vec (sl/natural-sort-by identity ["a2" "a1b10" "a1b2"]))))
  (is (= ["Kick" "kick2"] (vec (sl/natural-sort-by identity ["kick2" "Kick"]))))
  (is (neg? (sl/natural-compare "hat2.wav" "hat10.wav")))
  (is (zero? (sl/natural-compare "a" "a"))))

(deftest group-files-test
  (let [es [{:path "my-kit/snare.wav"} {:path "my-kit/hat10.wav"} {:path "my-kit/kick.wav"}
            {:path "my-kit/hat2.wav"} {:path "my-kit/notes.txt"}
            {:path "root.wav"} {:path "Other Kit/sub/bd.wav"}]
        g  (sl/group-files es)]
    (testing "immediate parent folder, natural order, non-audio dropped"
      (is (= ["my-kit/hat2.wav" "my-kit/hat10.wav" "my-kit/kick.wav" "my-kit/snare.wav"]
             (mapv :path (get g "my-kit")))))
    (testing "loose files go under local; nested folders use the innermost folder"
      (is (= ["root.wav"] (mapv :path (get g "local"))))
      (is (= ["Other Kit/sub/bd.wav"] (mapv :path (get g "sub")))))
    (is (= #{"my-kit" "local" "sub"} (set (keys g))))))

(deftest resolve-bank-name-test
  (is (= "dirt-local" (sl/resolve-bank-name "dirt" #{"dirt" "bd"})))
  (is (= "my-kit" (sl/resolve-bank-name "my-kit" #{"dirt"}))))

(deftest quota-test
  (is (nil? (sl/quota-error 0 (* 200 1024 1024))))
  (is (= "Import refused: 30.0 MB would exceed the 200 MB limit for local samples (180.0 MB in use) — free space with (forget-samples :name)"
         (sl/quota-error (* 180 1024 1024) (* 30 1024 1024))))
  (is (some? (sl/quota-error 0 (inc (* 200 1024 1024))))))

(deftest import-plan-test
  (let [es [{:path "my-kit/kick.wav" :size 100} {:path "my-kit/hat2.wav" :size 50}
            {:path "dirt/x.wav" :size 10}]]
    (testing "banks, renames and bytes"
      (let [p (sl/import-plan es {} #{"dirt"})]
        (is (= 160 (:bytes p)))
        (is (= [["dirt-local" true ["dirt/x.wav"] 10]
                ["my-kit" false ["my-kit/hat2.wav" "my-kit/kick.wav"] 150]]
               (mapv (juxt :name :renamed? #(mapv :path (:files %)) :bytes) (:banks p))))))
    (testing "quota: refused as a whole; a replaced local bank frees its bytes"
      (is (:error (sl/import-plan es {"old" {:bytes 900}} #{} 1000)))
      (is (:banks (sl/import-plan es {"my-kit" {:bytes 900}} #{} 1000))))
    (testing "two folders that sanitise to one name are merged"
      (let [p (sl/import-plan [{:path "My Kit/b.wav" :size 1} {:path "my-kit/a.wav" :size 1}] {} #{})]
        (is (= [["my-kit" ["my-kit/a.wav" "My Kit/b.wav"]]]
               (mapv (juxt :name #(mapv :path (:files %))) (:banks p))))))
    (testing "no audio"
      (is (= {:error "No audio files found — supported: wav, mp3, ogg, flac, aiff"}
             (sl/import-plan [{:path "a/readme.txt" :size 3}] {} #{}))))))

(deftest local-url-test
  (is (= "local://my-kit/3" (sl/local-url "my-kit" 3)))
  (is (= ["my-kit" 3] (sl/parse-local-url "local://my-kit/3")))
  (is (nil? (sl/parse-local-url "https://x/y.wav")))
  (is (nil? (sl/parse-local-url "local://my-kit/x")))
  (is (nil? (sl/parse-local-url nil))))

(deftest rec-window-test
  (let [st {:cycle-dur 2.0 :anchor-time 10.0 :anchor-cycle 5 :playing? true}]
    (testing "playing: next cycle boundary, cycles × cycle-dur long"
      (let [w (sl/rec-window st 13.0 1 0 0 48000)]
        (is (= 7 (:cycle w)))
        (is (= 14.0 (:grid-time w)))
        (is (= 2.0 (:duration w)))
        (is (= 96000 (:frames w)))
        (is (= (* 14 48000) (:start-frame w)))))
    (testing "a boundary closer than the lead is skipped"
      (is (= 16.0 (:grid-time (sl/rec-window st 13.98 2 0 0 48000)))))
    (testing "input latency and :offset shift the recorded window"
      (is (= (Math/round (* 14.01 48000)) (:start-frame (sl/rec-window st 13.0 1 0.01 0 48000))))
      (is (= (Math/round (* 14.02 48000)) (:start-frame (sl/rec-window st 13.0 1 0.01 -0.01 48000))))))
  (testing "stopped: starts now (plus the lead) at the current tempo"
    (let [w (sl/rec-window {:cycle-dur 0.5 :playing? false} 3.0 4 0 0 44100)]
      (is (nil? (:cycle w)))
      (is (= 3.05 (:grid-time w)))
      (is (= 88200 (:frames w))))))

(deftest rec-take-label-test
  (let [r {:name "vox" :grid-time 10.0 :cycles 2 :cycle-dur 2.0}]
    (is (= "REC vox waiting" (sl/rec-take-label r 9.0)))
    (is (= "REC vox 1/2" (sl/rec-take-label r 10.0)))
    (is (= "REC vox 2/2" (sl/rec-take-label r 12.5)))
    (is (= "REC vox 2/2" (sl/rec-take-label r 14.5)))))

(deftest share-warning-test
  (is (nil? (sl/share-warning ["(seq :bd :sd)"] ["my-kit"])))
  (is (= ["my-kit"] (sl/local-bank-refs ["(seq (sound :my-kit 0))"] ["my-kit" "vox"])))
  (is (= ["my-kit"] (sl/local-bank-refs ["(s \"my-kit:2 bd\")"] ["my-kit"])))
  (is (= "Note: :vox is a local sample bank and is not included in the link"
         (sl/share-warning ["(loop-at 2 (seq :vox))"] ["vox" "my-kit"])))
  (is (= "Note: :my-kit, :vox are local sample banks and are not included in the link"
         (sl/share-warning ["(seq :vox)" "(sound :my-kit 1)"] ["vox" "my-kit"]))))
