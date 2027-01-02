(ns repulse.outline-test
  (:require [cljs.test :refer [deftest is testing]]
            [clojure.string :as str]
            ["./lisp-lang/parser.js" :refer [parser]]
            [repulse.outline :as outline]
            [repulse.song :as song]))

(def R
  (str/join "\n"
    ["(def kick (seq :bd :_ :bd :_))"
     "(def snare (seq :_ :sd))"
     "; (def ghost (seq :x)) — commented out, must not appear"
     "(defn humanize [p] (amp 0.9 p))"
     "(defsynth pad [freq] (saw freq))"
     "(track :drums (stack kick snare (seq \"(not a paren)\")))"
     "(track :bass (seq :c2 :eb2))"
     "(song"
     "  (section :intro 4 [:drums])"
     "  (section :verse 8 [:drums :bass])"
     "  (section :outro 2 :all))"]))

(defn- ex [text] (outline/extract (.parse parser text) text))

(defn- line-of [text pos] (inc (count (filter #(= % "\n") (subs text 0 pos)))))

(deftest extract-reference-buffer
  (let [{:keys [entries partial?]} (ex R)
        summary (mapv (fn [e] [(:kind e) (:name e) (line-of R (:from e))]) entries)]
    (is (false? partial?))
    (is (= [[:def "kick" 1] [:def "snare" 2] [:defn "humanize" 4]
            [:defsynth "pad" 5] [:track ":drums" 6] [:track ":bass" 7]
            [:song nil 8]]
           summary))
    (is (not-any? #(= "ghost" (:name %)) entries))
    (let [song-e (last entries)
          secs   (:children song-e)]
      (is (= [[":intro" 4 [":drums"]] [":verse" 8 [":drums" ":bass"]] [":outro" 2 [":all"]]]
             (mapv (juxt :name :bars :tracks) secs)))
      (is (= 14 (outline/song-bars song-e))))
    (let [kick (first entries)]
      (is (= "kick" (subs R (:name-from kick) (:name-to kick))))
      (is (= 0 (:from kick))))))

(deftest parens-in-strings
  (is (= ["kick" "snare" "humanize" "pad" ":drums" ":bass"]
         (mapv :name (remove #(= :song (:kind %)) (:entries (ex R))))))
  (let [t "(def a (seq \"((( \"))\n(def b 1)"]
    (is (= ["a" "b"] (mapv :name (:entries (ex t)))))))

(deftest nested-def-not-listed
  (is (= ["x"] (mapv :name (:entries (ex "(def x (def y 1))"))))))

(deftest partial-tree
  (let [broken (str/replace R "(seq \"(not a paren)\")))" "(seq \"(not a paren)\"))")
        {:keys [entries partial?]} (ex broken)
        names (set (map (juxt :kind :name) entries))]
    (is (not= broken R))
    (is (true? partial?))
    (doseq [n [[:def "kick"] [:def "snare"] [:defn "humanize"] [:defsynth "pad"]]]
      (is (contains? names n) (str n)))))

(deftest empty-and-unnamed
  (is (= {:entries [] :partial? false} (ex "")))
  (is (= [] (:entries (ex "(def)\n(track 1 2)\n(seq :bd)")))))

(deftest unclosed-last-form
  (let [{:keys [entries partial?]} (ex "(def a 1)\n(def b (seq :bd")]
    (is (true? partial?))
    (is (= ["a" "b"] (mapv :name entries)))))

(deftest definition-for-last-wins
  (let [t "(def kick 1)\n(def snare 2)\n(def kick 3)"
        es (:entries (ex t))
        d  (outline/definition-for es :symbol "kick")]
    (is (= (:from (second es)) (:from (outline/definition-for es :symbol "snare"))))
    (is (= (:from (nth es 2)) (:from d)))
    (is (nil? (outline/definition-for es :symbol "nope")))
    (is (nil? (outline/definition-for es :keyword "kick"))))
  (let [es (:entries (ex R))]
    (is (= :track (:kind (outline/definition-for es :keyword ":bass"))))
    (is (nil? (outline/definition-for es :symbol ":bass")))))

(deftest entry-at-test
  (let [es  (:entries (ex R))
        pos (+ (str/index-of R ":verse") 2)
        e   (outline/entry-at es pos)]
    (is (= :section (:kind e)))
    (is (= ":verse" (:name e)))
    (is (= :song (:kind (outline/entry-at es (+ (str/index-of R "(song") 1)))))
    (is (= "kick" (:name (outline/entry-at es 3))))
    (is (nil? (outline/entry-at es (str/index-of R "; (def ghost") ))
        "comment between forms")))

(deftest playing-section-test
  (let [sections (:sections
                   (song/make-song [(song/make-section :intro 4 [:drums])
                                    (song/make-section :verse 8 [:drums :bass])
                                    (song/make-section :outro 2 :all)]
                                   {} [:drums :bass] (fn [_ _] nil)))
        s        (song/make-song [(song/make-section :intro 4 [:drums])
                                  (song/make-section :verse 8 [:drums :bass])
                                  (song/make-section :outro 2 :all)]
                                 {} [:drums :bass] (fn [_ _] nil))
        outline-secs (:children (last (:entries (ex R))))
        at (fn [bar] (outline/playing-section s bar outline-secs))]
    (is (= 3 (count sections)))
    (is (= {:index 0 :section-bar 0 :section-bars 4} (at 0)))
    (is (= 0 (:index (at 3))))
    (is (= 1 (:index (at 4))))
    (is (= {:index 1 :section-bar 7 :section-bars 8} (at 11)))
    (is (= {:index 2 :section-bar 0 :section-bars 2} (at 12)))
    (is (= 2 (:index (at 13))))
    (is (nil? (at 14)) "past end of a :stop song")
    (is (nil? (at -1)))
    (testing "name mismatch (text edited since eval) → nil"
      (is (nil? (outline/playing-section s 0 [{:name ":other"}]))))))

(deftest project-definition-o1
  (let [drums  "(def kick 1)\n(track :kick (seq :bd))"
        others [["drums" (:entries (ex drums))] ["bass" (:entries (ex "(def kick 2)"))]]
        d      (outline/project-definition others :symbol "kick")
        k      (outline/project-definition others :keyword ":kick")]
    (is (= "drums" (:buffer d)))
    (is (= [:def "kick" 0] ((juxt :kind :name :from) (:entry d))))
    (is (= "drums" (:buffer k)))
    (is (= :track (:kind (:entry k))))
    (is (= 13 (:from (:entry k))))
    (is (nil? (outline/project-definition others :symbol "nope")))))

;;; Phase WS1 — :fx entries, :refs, used-by

(def W
  (str/join "\n"
    ["(def kick (seq :bd :_ :bd :_))"
     "(track :drums (->> kick (amp 0.8) (fx :filter :freq 2400)))"
     "(track :bass (->> (seq :c2 :eb2) (synth :saw) (amp 0.6) (decay 0.25)))"
     "(fx :reverb 0.3)"
     "(song"
     "  (section :intro 4 [:drums])"
     "  (section :verse 8 [:drums :bass])"
     "  (section :chorus 8 :all))"]))

(deftest fx-entries-and-refs
  (let [es (:entries (ex W))]
    (is (= [[:def "kick"] [:track ":drums"] [:track ":bass"] [:fx ":reverb"] [:song nil]]
           (mapv (juxt :kind :name) es)))
    (is (= {:from 162 :to 178} (select-keys (nth es 3) [:from :to])))
    (is (= "0.6" (subs W 142 145)))
    (is (contains? (:refs (nth es 1)) "kick"))
    (is (not (contains? (:refs (nth es 1)) "track")))
    (is (not (contains? (:refs (first es)) "kick")))
    (is (= [":drums"] (outline/used-by es "kick")))
    (is (= [] (outline/used-by es "nope")))))

(deftest fx-entry-rules
  (is (= [] (mapv :kind (:entries (ex "(fx)")))))
  (is (= [:track] (mapv :kind (:entries (ex "(track :x (->> y (fx :delay 0.2)))")))))
  (is (= [:def] (mapv :kind (:entries (ex "(def x (->> y (fx :delay 0.2)))"))))))

(deftest used-by-in-defs
  (let [t  "(def kick (seq :bd))\n(defn hum [p] (amp 0.9 p))\n(track :drums (stack kick (hum kick)))\n(def k2 (fast 2 kick))"
        es (:entries (ex t))]
    (is (= [":drums" "k2"] (outline/used-by es "kick")))
    (is (= [":drums"] (outline/used-by es "hum")))))


;;; ── Phase WS2: (master …) ────────────────────────────────────────────

(def MS
  (str/join "\n"
    ["(track :drums (->> (seq :bd :_ :bd :_) (fx :reverb 0.5)))"
     "(master"
     "  (fx :delay :time 0.375 :feedback 0.4)"
     "  (fx :reverb 0.3))"]))

(def MS-DUP
  "(master (seq :bd) (fx :reverb 0.3))\n(master (fx :delay 0.25))")

(deftest master-entry-test
  (testing "O1"
    (let [es (:entries (ex MS))]
      (is (= 125 (count MS)))
      (is (= #{"->>" "seq" "fx"} (:refs (first es))))
      (is (= {:kind :master :name nil :from 58 :to 125 :name-from nil :name-to nil
              :children [{:kind :fx :name ":delay" :from 68 :to 105
                          :name-from 72 :name-to 78 :refs #{} :children []}
                         {:kind :fx :name ":reverb" :from 108 :to 124
                          :name-from 112 :name-to 119 :refs #{} :children []}]}
             (second es)))))
  (testing "O2"
    (is (= [[:master [":reverb"]] [:master [":delay"]]]
           (mapv (juxt :kind #(mapv :name (:children %))) (:entries (ex MS-DUP))))))
  (testing "O3"
    (let [e (outline/entry-at (:entries (ex MS)) 115)]
      (is (= :fx (:kind e)))
      (is (= 108 (:from e))))))
;;; Phase SK3 — scale-at and insertion ("¦" marks the cursor)

(defn- at-cursor [marked]
  (let [pos  (.indexOf marked "¦")
        text (str/replace marked "¦" "")]
    {:pos pos :text text :tree (.parse parser text)}))

(defn- scale-of [marked]
  (let [{:keys [tree text pos]} (at-cursor marked)]
    (outline/scale-at tree text pos)))

(defn- inserted
  "The text after inserting `code` at the cursor."
  [marked code]
  (let [{:keys [tree text pos]} (at-cursor marked)
        {:keys [from insert anchor]} (outline/insertion tree text pos code)
        out (str (subs text 0 from) insert (subs text from))]
    {:text out :before-anchor (subs out 0 anchor)}))

(def ^:private two-lines "X\n     Y")

(deftest scale-at
  (is (= [:minor :c3] (scale-of "(track :lead (->> ¦ (synth :saw) (scale :minor :c3)))")))
  (is (nil? (scale-of "(bpm 120)¦")))
  (is (nil? (scale-of "¦(bpm 120)")))
  (is (= [:dorian :d4] (scale-of "(track :lead (sl¦ow 2 (scale :dorian :d4 (seq 0))))")))
  (is (nil? (scale-of "(track :a (~ \"c4 ¦e4\"))")))
  (is (nil? (scale-of "(track :a ; he¦re\n  (seq :bd))")))
  (is (nil? (scale-of "(track :a (scale \"<minor major>\" :c3 (seq 0¦)))")))
  (is (nil? (scale-of "(track :a (scale [0 2 3] :c3 (seq 0¦)))")))
  (is (nil? (scale-of "(track :a (scale :minor :c3 (seq 0)))\n(track :b (seq 0¦))")))
  (is (nil? (scale-of "¦"))))

(deftest insertion
  (testing "in place, line 2 indented to the code's column"
    (let [r (inserted "(track :lead (->> ¦ (synth :saw) (scale :minor :c3)))" two-lines)]
      (is (= (str "(track :lead (->> X\n" (apply str (repeat 23 " ")) "Y (synth :saw) (scale :minor :c3)))")
             (:text r)))
      (is (str/ends-with? (:before-anchor r) "Y"))))
  (testing "on a new line after the form"
    (is (= "(bpm 120)\nX\n     Y" (:text (inserted "(bpm 120)¦" two-lines)))))
  (testing "on its own line before the form"
    (is (= "X\n     Y\n(bpm 120)" (:text (inserted "¦(bpm 120)" two-lines)))))
  (testing "after a token, separated by spaces"
    (is (= "(track :lead (slow X 2 (scale :dorian :d4 (seq 0))))"
           (:text (inserted "(track :lead (sl¦ow 2 (scale :dorian :d4 (seq 0))))" "X")))))
  (testing "after the closing quote, never inside a string"
    (is (= "(track :a (~ \"c4 e4\" X))" (:text (inserted "(track :a (~ \"c4 ¦e4\"))" "X")))))
  (testing "on a new line after a comment"
    (is (= "(track :a ; here\nX\n  (seq :bd))"
           (:text (inserted "(track :a ; he¦re\n  (seq :bd))" "X")))))
  (testing "into an empty buffer"
    (is (= "X" (:text (inserted "¦" "X"))))))
