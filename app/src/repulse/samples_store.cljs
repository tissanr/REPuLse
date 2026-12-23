(ns repulse.samples-store
  "Phase SMP1 — side-effecting side of local sample banks: open the IndexedDB
   store and register the stored banks at startup, import dropped / picked
   files, store (rec …) takes, forget banks. Pure planning lives in
   repulse.samples-local, storage in repulse.samples-idb.
   Browser only at run time (loads under node: nothing touches IndexedDB until
   a function is called).
   Exports: init!, import-files!, save-take!, forget!, forget-all!,
            import-summary."
  (:require [clojure.string :as str]
            [repulse.samples :as samples]
            [repulse.samples-idb :as idb]
            [repulse.samples-local :as sl]
            [repulse.wav :as wav]))

(defonce ^:private ready (atom nil))

(defn init!
  "Open the store, point samples/local-blob-fn at it and register every stored
   bank (lazy: nothing is decoded). Promise<n-banks>; called once on startup."
  []
  (or @ready
      (reset! ready
              (-> (idb/open!)
                  (.then (fn [db]
                           (if-not db
                             (do (js/console.warn "[REPuLse] IndexedDB unavailable — local samples are disabled")
                                 0)
                             (do (reset! samples/local-blob-fn idb/get-blob)
                                 (-> (idb/list-banks)
                                     (.then (fn [banks]
                                              (doseq [[bank info] (sl/natural-sort-by key banks)]
                                                (samples/register-local-bank! bank info))
                                              (count banks))))))))
                  (.catch (fn [e]
                            (js/console.warn "[REPuLse] local samples unavailable:" e)
                            0))))))

(defn- plural [n w] (str n " " w (when (not= 1 n) "s")))

(defn import-summary
  "\"Loaded 4 samples into :my-kit\" for planned banks [{:name :files :renamed? :folder}]."
  [banks]
  (str "Loaded " (plural (reduce + 0 (map (comp count :files) banks)) "sample")
       " into "
       (str/join ", " (map (fn [{:keys [name renamed?] :as b}]
                             (str ":" name
                                  (when renamed?
                                    (str " (a remote bank :" (sl/sanitize-bank-name (:folder b))
                                         " exists)"))))
                           banks))))

(defn import-files!
  "D4. entries — [{:path \"my-kit/kick.wav\" :file File} …] from a drop or the
   file picker. Plans the import (names, collisions, quota), stores all banks in
   one transaction and registers them. Promise<{:ok msg}|{:error msg}>;
   nothing is stored when it fails."
  [entries]
  (-> (init!)
      (.then (fn [_]
               (let [es   (mapv (fn [{:keys [file] :as e}] (assoc e :size (.-size ^js file))) entries)
                     plan (sl/import-plan es @samples/local-banks samples/remote-bank?)]
                 (cond
                   (:error plan)
                   {:error (:error plan)}

                   (nil? @samples/local-blob-fn)
                   {:error "Import failed: this browser has no IndexedDB storage"}

                   :else
                   (let [now   (.now js/Date)
                         banks (mapv (fn [{:keys [name files bytes]}]
                                       [name
                                        (mapv (fn [{:keys [path file]}]
                                                {:name (last (str/split path #"/"))
                                                 :type (.-type ^js file)
                                                 :blob file
                                                 :bytes (.-size ^js file)})
                                              files)
                                        {:source "files" :count (count files) :bytes bytes :created now}])
                                     (:banks plan))]
                     (-> (idb/put-banks! banks)
                         (.then (fn [_]
                                  (doseq [[bank _ info] banks]
                                    (samples/register-local-bank! bank info))
                                  {:ok (import-summary (:banks plan))}))
                         (.catch (fn [e]
                                   {:error (str "Import failed: " (or (.-message e) (str e))
                                                " — nothing was stored")}))))))))))

(defn- audio-buffer [^js ac left right sr]
  (let [buf (.createBuffer ac 2 (.-length left) sr)]
    (.copyToChannel buf left 0)
    (.copyToChannel buf right 1)
    buf))

(defn save-take!
  "D5. Store a recorded take {:left :right :sample-rate} as bank `bank`, index 0
   (replacing an earlier take of that name), and put its decoded buffer into
   the sample cache. Promise<{:ok bytes}|{:error msg}>."
  [ac bank {:keys [left right sample-rate]}]
  (-> (init!)
      (.then (fn [_]
               (let [wav-buf (wav/encode-wav-16 left right sample-rate)
                     bytes   (.-byteLength wav-buf)
                     used    (reduce + 0 (keep (fn [[k v]] (when (not= k bank) (:bytes v)))
                                               @samples/local-banks))]
                 (if-let [e (sl/quota-error used bytes)]
                   {:error (str "rec: " e)}
                   (let [blob (js/Blob. #js [wav-buf] #js {:type "audio/wav"})
                         info {:source "rec" :count 1 :bytes bytes :created (.now js/Date)}
                         buf  (audio-buffer ac left right sample-rate)
                         register! (fn []
                                     (samples/register-local-bank! bank info)
                                     (samples/put-buffer! (sl/local-url bank 0) buf))]
                     (if (nil? @samples/local-blob-fn)
                       ;; no IndexedDB: the take lives until reload
                       (do (register!) {:ok bytes :memory-only true})
                       (-> (idb/put-bank! bank [{:name (str bank ".wav") :type "audio/wav"
                                                 :blob blob :bytes bytes}]
                                          info)
                           (.then (fn [_] (register!) {:ok bytes}))
                           (.catch (fn [e]
                                     {:error (str "rec: could not store the take — "
                                                  (or (.-message e) (str e)))})))))))))))

(defn forget!
  "Delete local bank `bank` from IndexedDB and the registry. Promise<bool>."
  [bank]
  (samples/unregister-local-bank! bank)
  (-> (idb/delete-bank! bank)
      (.then (fn [_] true))
      (.catch (fn [_] false))))

(defn forget-all!
  "Delete every local bank. Promise<bool>."
  []
  (doseq [bank (keys @samples/local-banks)]
    (samples/unregister-local-bank! bank))
  (-> (idb/delete-all!)
      (.then (fn [_] true))
      (.catch (fn [_] false))))
