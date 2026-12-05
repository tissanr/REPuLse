(ns repulse.samples-test
  (:require [cljs.test :refer [deftest is async testing]]
            [clojure.string :as str]
            [repulse.samples :as samples]
            [repulse.env.builtins.samples :as b-samples]
            [repulse.lisp.core :as lisp]
            [repulse.lisp.eval :as leval]))

(defn- fake-response [status body]
  #js {:ok         (= 200 status)
       :status     status
       :statusText (if (= 200 status) "OK" "Not Found")
       :json       (fn [] (js/Promise.resolve (clj->js body)))})

(defn- with-fake-fetch
  "Replace js/fetch with handler (url → [status body]) while (f done') runs;
   restores the original fetch and registry before calling done."
  [done handler f]
  (let [orig-fetch    (.-fetch js/globalThis)
        orig-registry @samples/registry
        orig-sources  @samples/loaded-sources
        requested     (atom [])]
    (set! (.-fetch js/globalThis)
          (fn [url]
            (swap! requested conj url)
            (let [[status body] (handler url)]
              (js/Promise.resolve (fake-response status body)))))
    (f requested
       (fn []
         (set! (.-fetch js/globalThis) orig-fetch)
         (reset! samples/registry orig-registry)
         (reset! samples/loaded-sources orig-sources)
         (done)))))

(def ^:private tree
  {:tree [{:type "blob" :path "drums/kick.wav"}]})

(deftest github-falls-back-to-master
  (async done
    (with-fake-fetch done
      (fn [url] (if (str/includes? url "/trees/master") [200 tree] [404 {}]))
      (fn [requested finish]
        (-> (samples/load-external! "github:someone/kit")
            (.then (fn []
                     (is (= 2 (count @requested)) "tries main, then master")
                     (is (= ["https://raw.githubusercontent.com/someone/kit/master/drums/kick.wav"]
                            (get @samples/registry "drums")))
                     (finish))))))))

(deftest github-explicit-branch-does-not-fall-back
  (async done
    (with-fake-fetch done
      (fn [_] [404 {}])
      (fn [requested finish]
        (-> (samples/load-external! "github:someone/kit/dev")
            (.then (fn []
                     (is (= 1 (count @requested)))
                     (is (nil? (get @samples/registry "drums")))
                     (finish))))))))

;;; ── Phase TL6: playback-plan / cut-plan ─────────────────────────────

(defn- approx= [a b] (< (Math/abs (- a b)) 1e-9))

(deftest playback-plan-defaults
  (let [p (samples/playback-plan {} 2.0)]
    (is (= false (:reverse? p)))
    (is (= 1.0 (:rate p)))
    (is (= 0.0 (:offset p)))
    (is (= 2.0 (:content p)))
    (is (nil? (:stop p)))
    (is (= 2.0 (:length p)))))

(deftest playback-plan-begin-end
  (let [p (samples/playback-plan {:begin 0.25 :end 0.5 :rate 2} 4.0)]
    (is (= 1.0 (:offset p)))
    (is (= 1.0 (:content p)))
    (is (= 0.5 (:length p))))
  (is (nil? (samples/playback-plan {:begin 0.5 :end 0.5} 1.0)))
  (is (nil? (samples/playback-plan {:rate 0} 1.0)))
  (testing "[n d] rationals from Lisp literals"
    (is (= 0.5 (:offset (samples/playback-plan {:begin [1 4]} 2.0))))))

(deftest playback-plan-unit-c-splice
  ;; 3 s sample, 2 s cycles: (splice 4 …) gives rate 1 unit :c for 1/4-cycle
  ;; slots → playback rate 1·3/2 = 1.5, and slice 3/4 s / 1.5 = 0.5 s = the slot
  (let [p (samples/playback-plan {:begin 0.25 :end 0.5 :rate 1.0 :unit :c
                                  :cycle-dur 2.0} 3.0)]
    (is (approx= 1.5 (:rate p)))
    (is (approx= 0.5 (:length p))))
  (testing "loop-at 2 on a 1 s sample at 0.25 s cycles → rate 2"
    (is (approx= 2.0 (:rate (samples/playback-plan {:rate 0.5 :unit :c :cycle-dur 0.25} 1.0)))))
  (testing "no cycle length → :c falls back to plain rate (S5)"
    (is (= 1.0 (:rate (samples/playback-plan {:rate 1 :unit :c} 3.0))))))

(deftest playback-plan-reverse
  (let [p (samples/playback-plan {:rate -1 :begin 0.25 :end 0.5} 4.0)]
    (is (true? (:reverse? p)))
    (is (= 1.0 (:rate p)))
    ;; forward 1–2 s → reversed buffer 2–3 s
    (is (= 2.0 (:offset p)))
    (is (= 1.0 (:content p)))))

(deftest playback-plan-legato-sustain-loop
  (is (= 0.25 (:stop (samples/playback-plan {:legato 0.5 :dur 0.5} 2.0))))
  (is (= 0.1 (:stop (samples/playback-plan {:legato 1 :dur 0.5 :sustain 0.1} 2.0))))
  (is (nil? (:stop (samples/playback-plan {:legato 0.5} 2.0))) "no event duration known")
  (testing "looped samples stop at the event end (S9)"
    (let [p (samples/playback-plan {:loop true :dur 0.75} 2.0)]
      (is (nil? (:content p)))
      (is (= 0.75 (:stop p)))
      (is (= 0.75 (:length p)))))
  (testing "loop region"
    (let [p (samples/playback-plan {:loop true :loop-begin 0.25 :loop-end 0.5} 2.0)]
      (is (= [0.5 1.0] [(:loop-start p) (:loop-end p)]))
      (is (= ##Inf (:length p))))))

(deftest playback-plan-accelerate
  (is (= 0.5 (:accel-to (samples/playback-plan {:accelerate -0.5} 1.0))))
  (is (= 0.01 (:accel-to (samples/playback-plan {:accelerate -2} 1.0))))
  (is (nil? (:accel-to (samples/playback-plan {} 1.0)))))

(deftest cut-plan-chokes-earlier-voices
  (let [vs [{:id 1 :start 0.0 :end 1.0}
            {:id 2 :start 0.2 :end 0.3}
            {:id 3 :start 0.4 :end 0.9}
            {:id 5 :start 0.5 :end 0.9}
            {:id 4 :start 2.0 :end 3.0}]]
    (is (= {:choke [1 3] :self-stop 2.0} (samples/cut-plan vs 0.5))))
  (is (= {:choke [] :self-stop nil} (samples/cut-plan [] 1.0))))

;;; ── KIT1: velocity layers + round-robin ──────────────────────────────

(def ^:private fixture-layers
  [{:vel-max 0.4 :urls ["soft1.wav" "soft2.wav" "soft3.wav"]}
   {:vel-max 1.0 :urls ["hard1.wav" "hard2.wav" "hard3.wav"]}])

(deftest parse-layers-sorts-and-prefixes
  (let [ls (samples/parse-layers
            {"layers" [{"vel-max" 1.0 "files" ["h.wav"]}
                       {"vel-max" 0.4 "files" ["s1.wav" "s2.wav"]}]}
            "http://x/")]
    (is (= [0.4 1.0] (mapv :vel-max ls)))
    (is (= ["http://x/s1.wav" "http://x/s2.wav"] (:urls (first ls)))))
  (is (nil? (samples/parse-layers ["a.wav"] "")) "plain arrays are not layered")
  (is (nil? (samples/parse-layers {"layers" []} ""))))

(deftest velocity-selects-layer
  (is (str/starts-with? (samples/select-url fixture-layers 0.1 0) "soft"))
  (is (str/starts-with? (samples/select-url fixture-layers 0.9 0) "hard"))
  (is (str/starts-with? (samples/select-url fixture-layers nil 0) "hard") "default velocity 1"))

(deftest round-robin-is-deterministic-and-rotates
  (let [times (map #(* % 0.25) (range 8))
        pick  #(mapv (fn [t] (samples/select-url fixture-layers 0.9 t)) times)]
    (is (= (pick) (pick)) "same times → same recordings")
    (is (> (count (set (pick))) 1) "8 hits use more than one recording")))

(deftest layered-bank-via-pick-url
  (let [orig @samples/layers]
    (reset! samples/layers {"kit_sd" fixture-layers})
    (is (str/starts-with? (samples/pick-url :kit_sd 0 {:velocity 0.1 :seed 0}) "soft"))
    (reset! samples/layers orig))
  (testing "unlayered banks keep using get-url"
    (let [orig @samples/registry]
      (reset! samples/registry {"bd" ["a.wav" "b.wav"]})
      (is (= "b.wav" (samples/pick-url :bd 1 {:velocity 0.1})))
      (reset! samples/registry orig))))

(deftest sound-fixed-take-skips-layers
  (let [lo @samples/layers
        ro @samples/registry]
    (reset! samples/layers {"kit_sd" fixture-layers})
    (reset! samples/registry {"kit_sd" (vec (mapcat :urls fixture-layers))})
    (is (= "soft2.wav" (samples/pick-url :kit_sd 1 {:fixed-take true :velocity 1.0})))
    (is (= "hard1.wav" (samples/pick-url :kit_sd 3 {:fixed-take true})))
    (reset! samples/layers lo)
    (reset! samples/registry ro)))

(deftest format-banks-filter
  (let [ro @samples/registry]
    (reset! samples/registry {"tk_bd" ["a.wav"] "tk_sd" ["b.wav"] "bd" ["c.wav"]})
    (is (str/includes? (samples/format-banks "tk") "tk"))
    (is (not (str/includes? (samples/format-banks "tk") "general")))
    (is (str/includes? (samples/format-banks :TK) "2 sample banks"))
    (is (str/includes? (samples/format-banks "zzz") "No sample banks match"))
    (reset! samples/registry ro)))

;; TEST4 (e2e/gen-examples.spec.ts found it): the documented (bank nil) failed with
;; "Doesn't support name" because the source-wrapped nil argument is truthy.
(deftest bank-nil-clears-the-prefix
  (let [env  (merge (leval/make-env (fn [] nil) (fn [_] nil)) (b-samples/make-builtins {}))
        prev @samples/active-bank-prefix
        run  (fn [code] (:result (lisp/eval-string code env)))]
    (is (= "bank: AkaiLinn" (run "(bank :AkaiLinn)")))
    (is (= "AkaiLinn" @samples/active-bank-prefix))
    (is (= "bank: cleared" (run "(bank nil)")))
    (is (nil? @samples/active-bank-prefix))
    (reset! samples/active-bank-prefix prev)))

;;; ── Phase SMP1: rec / local-samples argument handling (pure) ─────────

(deftest smp1-parse-rec-args
  (is (= {:name "vox" :cycles 2 :offset 0} (b-samples/parse-rec-args [:vox 2])))
  (is (= {:name "my-take" :cycles 1 :offset -0.01} (b-samples/parse-rec-args ["My Take" 1 :offset -0.01])))
  (is (= {:error "rec: expected a sample name, e.g. (rec :vox 2)" :arg 0} (b-samples/parse-rec-args [])))
  (is (= {:error "rec: expected a sample name, e.g. (rec :vox 2)" :arg 0} (b-samples/parse-rec-args [2 2])))
  (is (= {:error "rec: cycles must be a whole number from 1 to 64, got nothing" :arg 1}
         (b-samples/parse-rec-args [:vox])))
  (is (= {:error "rec: cycles must be a whole number from 1 to 64, got 1.5" :arg 1}
         (b-samples/parse-rec-args [:vox 1.5])))
  (is (= {:error "rec: cycles must be a whole number from 1 to 64, got 65" :arg 1}
         (b-samples/parse-rec-args [:vox 65])))
  (is (= {:error "rec: unknown option :gain — expected :offset" :arg 2}
         (b-samples/parse-rec-args [:vox 2 :gain 1])))
  (is (= {:error "rec: :offset must be a number of seconds between -1 and 1, e.g. :offset -0.01" :arg 3}
         (b-samples/parse-rec-args [:vox 2 :offset 2])))
  (is (= {:error "rec: :offset must be a number of seconds between -1 and 1, e.g. :offset -0.01" :arg 3}
         (b-samples/parse-rec-args [:vox 2 :offset]))))

(deftest smp1-local-samples-list
  (is (= '() (b-samples/local-samples-list {})))
  (is (= '("hat2" "hat10" "vox (rec)")
         (b-samples/local-samples-list {"vox" {:source "rec"} "hat10" {:source "files"}
                                        "hat2" {:source "files"}}))))

(deftest smp1-register-local-bank
  (let [orig-registry @samples/registry
        orig-local    @samples/local-banks
        orig-sources  @samples/loaded-sources
        orig-cache    @samples/buffer-cache]
    (try
      (reset! samples/registry {"dirt" ["https://x/dirt.wav"]})
      (reset! samples/local-banks {})
      (reset! samples/loaded-sources [])
      (testing "registered under local:// URLs, listed as a :local source"
        (samples/register-local-bank! "my-kit" {:source "files" :count 2 :bytes 10 :created 1})
        (is (= ["local://my-kit/0" "local://my-kit/1"] (get @samples/registry "my-kit")))
        (is (= [{:type :local :bank "my-kit" :count 2 :source "files"}] @samples/loaded-sources))
        (is (= "local://my-kit/1" (samples/get-url :my-kit 1))))
      (testing "remote-bank? tells remote banks from local ones"
        (is (samples/remote-bank? "dirt"))
        (is (not (samples/remote-bank? "my-kit")))
        (is (not (samples/remote-bank? "nope"))))
      (testing "a remote bank of the same name that loads later does not replace a local bank"
        (#'samples/merge-remote! {"my-kit" ["https://x/remote.wav"] "cp" ["https://x/cp.wav"]})
        (is (= ["local://my-kit/0" "local://my-kit/1"] (get @samples/registry "my-kit")))
        (is (= ["https://x/cp.wav"] (get @samples/registry "cp"))))
      (testing "re-registering replaces the bank and drops its cached buffers"
        (swap! samples/buffer-cache assoc "local://my-kit/0" :old-buffer)
        (samples/register-local-bank! "my-kit" {:source "files" :count 1 :bytes 5 :created 2})
        (is (= ["local://my-kit/0"] (get @samples/registry "my-kit")))
        (is (nil? (get @samples/buffer-cache "local://my-kit/0")))
        (is (= 1 (count @samples/loaded-sources))))
      (testing "unregister removes it; a remote bank is left alone"
        (samples/unregister-local-bank! "my-kit")
        (samples/unregister-local-bank! "dirt")
        (is (nil? (get @samples/registry "my-kit")))
        (is (= ["https://x/dirt.wav"] (get @samples/registry "dirt")))
        (is (= [] @samples/loaded-sources)))
      (finally
        (reset! samples/registry orig-registry)
        (reset! samples/local-banks orig-local)
        (reset! samples/loaded-sources orig-sources)
        (reset! samples/buffer-cache orig-cache)))))
