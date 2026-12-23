(ns repulse.ui.sample-drop
  "Phase SMP1 (D4) — import local samples: drag & drop of files or folders
   anywhere on the window (with a drop overlay) and the hidden
   <input type=file multiple webkitdirectory> behind the outline's
   \"+ add samples…\" button. Both hand [{:path :file} …] to
   repulse.samples-store/import-files!.
   Exports: init!, entries-from-input, entries-from-data-transfer."
  (:require [clojure.string :as str]
            [repulse.samples-store :as samples-store]))

(defonce ^:private drag-depth (atom 0))

(defn- overlay [] (.getElementById js/document "drop-overlay"))

(defn- show-overlay! [on?]
  (when-let [el (overlay)]
    (.toggle (.-classList el) "visible" (boolean on?))))

(defn- files-drag? [^js e]
  (let [dt (.-dataTransfer e)]
    (boolean (and dt (some #(= "Files" %) (array-seq (.-types dt)))))))

;;; ── Collect files ────────────────────────────────────────────────────

(defn entries-from-input
  "Files of an <input webkitdirectory> → [{:path \"my-kit/kick.wav\" :file f}]."
  [^js input]
  (mapv (fn [^js f]
          {:path (let [rp (.-webkitRelativePath f)] (if (str/blank? rp) (.-name f) rp))
           :file f})
        (array-seq (.-files input))))

(defn- read-all-entries
  "Promise<[FileSystemEntry …]> of a directory (readEntries returns batches)."
  [^js dir]
  (let [reader (.createReader dir)]
    (js/Promise.
     (fn [resolve reject]
       (let [acc (atom [])]
         ((fn step []
            (.readEntries reader
                          (fn [^js batch]
                            (if (zero? (.-length batch))
                              (resolve @acc)
                              (do (swap! acc into (array-seq batch)) (step))))
                          reject))))))))

(defn- walk-entry
  "Promise<[{:path :file} …]> of a FileSystemEntry (file or directory, recursive)."
  [^js entry]
  (cond
    (.-isFile entry)
    (js/Promise.
     (fn [resolve _]
       (.file entry
              (fn [f] (resolve [{:path (str/replace (str (.-fullPath entry)) #"^/" "") :file f}]))
              (fn [_] (resolve [])))))

    (.-isDirectory entry)
    (-> (read-all-entries entry)
        (.then (fn [children] (js/Promise.all (into-array (map walk-entry children)))))
        (.then (fn [parts] (vec (mapcat identity (array-seq parts))))))

    :else (js/Promise.resolve [])))

(defn entries-from-data-transfer
  "Promise<[{:path :file} …]> of a drop: folders are walked through
   webkitGetAsEntry; without entries the plain file list is used."
  [^js dt]
  (let [items   (when (.-items dt) (array-seq (.-items dt)))
        entries (keep (fn [^js it]
                        (when (and (= "file" (.-kind it)) (fn? (.-webkitGetAsEntry it)))
                          (.webkitGetAsEntry it)))
                      items)]
    (if (seq entries)
      (-> (js/Promise.all (into-array (map walk-entry entries)))
          (.then (fn [parts] (vec (mapcat identity (array-seq parts))))))
      (js/Promise.resolve
       (mapv (fn [^js f] {:path (.-name f) :file f}) (array-seq (.-files dt)))))))

;;; ── Import ───────────────────────────────────────────────────────────

(defn- import! [set-output! p]
  (-> p
      (.then (fn [entries]
               (if (empty? entries)
                 (set-output! "No files to import" :warning)
                 (do (set-output! (str "importing " (count entries) " file"
                                       (when (not= 1 (count entries)) "s") "…")
                                  :idle)
                     (-> (samples-store/import-files! entries)
                         (.then (fn [{:keys [ok error]}]
                                  (if error
                                    (set-output! error :error)
                                    (set-output! ok :success)))))))))
      (.catch (fn [e]
                (set-output! (str "Import failed: " (or (.-message e) (str e))) :error)))))

(defn init!
  "Create the drop overlay and the hidden folder input; listen for drops on
   the window (capture phase, so the editor never inserts dropped files)."
  [set-output!]
  (when-not (overlay)
    (let [ov  (.createElement js/document "div")
          inp (.createElement js/document "input")]
      (set! (.-id ov) "drop-overlay")
      (set! (.-className ov) "drop-overlay")
      (.setAttribute ov "aria-hidden" "true")
      (set! (.-innerHTML ov)
            "<div class=\"drop-overlay-box\">drop samples to add them<br><small>folders become sample banks — stored in this browser</small></div>")
      (set! (.-id inp) "local-samples-input")
      (set! (.-type inp) "file")
      (set! (.-multiple inp) true)
      (.setAttribute inp "webkitdirectory" "")
      (.setAttribute inp "aria-label" "add samples")
      (set! (.-className inp) "local-samples-input")
      (.appendChild (.-body js/document) ov)
      (.appendChild (.-body js/document) inp)
      (.addEventListener inp "change"
                         (fn [_]
                           (let [es (entries-from-input inp)]
                             (set! (.-value inp) "")
                             (import! set-output! (js/Promise.resolve es)))))
      (.addEventListener js/window "dragenter"
                         (fn [^js e]
                           (when (files-drag? e)
                             (.preventDefault e)
                             (swap! drag-depth inc)
                             (show-overlay! true)))
                         true)
      (.addEventListener js/window "dragover"
                         (fn [^js e]
                           (when (files-drag? e)
                             (.preventDefault e)
                             (.stopPropagation e)
                             (set! (.. e -dataTransfer -dropEffect) "copy")))
                         true)
      (.addEventListener js/window "dragleave"
                         (fn [^js e]
                           (when (files-drag? e)
                             (when (<= (swap! drag-depth dec) 0)
                               (reset! drag-depth 0)
                               (show-overlay! false))))
                         true)
      (.addEventListener js/window "drop"
                         (fn [^js e]
                           (when-let [dt (.-dataTransfer e)]
                             (when (or (files-drag? e) (pos? (.-length (or (.-files dt) #js []))))
                               (.preventDefault e)
                               (.stopPropagation e)
                               (reset! drag-depth 0)
                               (show-overlay! false)
                               (import! set-output! (entries-from-data-transfer dt)))))
                         true))))
