(ns repulse.samples-idb
  "Phase SMP1 — IndexedDB adapter for local sample banks (hand-written, no
   library; modelled on repulse.history-idb). Browser only at run time; safe to
   load under node (IndexedDB is only touched when a function is called).
   Database repulse-samples:
     files — key [bank index] → #js {name type blob bytes}
     banks — key bank        → #js {source count bytes created}
   Every write is one transaction, so an import is stored completely or not at
   all. All functions return Promises.
   Exports: open!, put-banks!, put-bank!, get-blob, delete-bank!, delete-all!, list-banks.")

(def DB-NAME "repulse-samples")
(def DB-VERSION 1)

(defonce ^:private db-promise (atom nil))

(defn- req->promise [^js req]
  (js/Promise.
   (fn [resolve reject]
     (set! (.-onsuccess req) (fn [_] (resolve (.-result req))))
     (set! (.-onerror req) (fn [_] (reject (.-error req)))))))

(defn- tx->promise [^js tx]
  (js/Promise.
   (fn [resolve reject]
     (set! (.-oncomplete tx) (fn [_] (resolve true)))
     (set! (.-onerror tx) (fn [_] (reject (or (.-error tx) (js/Error. "IndexedDB write failed")))))
     (set! (.-onabort tx) (fn [_] (reject (or (.-error tx) (js/Error. "IndexedDB write aborted"))))))))

(defn open!
  "Promise<IDBDatabase|nil> — nil when IndexedDB is unavailable. Opened once."
  []
  (or @db-promise
      (reset! db-promise
              (js/Promise.
               (fn [resolve _]
                 (try
                   (if-not (exists? js/indexedDB)
                     (resolve nil)
                     (let [req (.open js/indexedDB DB-NAME DB-VERSION)]
                       (set! (.-onupgradeneeded req)
                             (fn [_]
                               (let [db (.-result req)]
                                 (when-not (.contains (.-objectStoreNames db) "files")
                                   (.createObjectStore db "files"))
                                 (when-not (.contains (.-objectStoreNames db) "banks")
                                   (.createObjectStore db "banks")))))
                       (set! (.-onsuccess req) (fn [_] (resolve (.-result req))))
                       (set! (.-onerror req) (fn [_] (resolve nil)))
                       (set! (.-onblocked req) (fn [_] (resolve nil)))))
                   (catch :default _ (resolve nil))))))))

(defn- bank-range [bank]
  (.bound js/IDBKeyRange #js [bank 0] #js [bank js/Infinity]))

(defn put-banks!
  "Store banks in ONE transaction, so an import is stored completely or not at
   all. banks — [[bank files info] …]; files — [{:name :type :blob :bytes} …] in
   order (index = position); info — {:source :count :bytes :created}. Every
   earlier file of a bank is replaced."
  [banks]
  (-> (open!)
      (.then (fn [^js db]
               (if-not db
                 (js/Promise.reject (js/Error. "IndexedDB is unavailable"))
                 (let [tx   (.transaction db #js ["files" "banks"] "readwrite")
                       fs   (.objectStore tx "files")
                       bs   (.objectStore tx "banks")
                       done (tx->promise tx)]
                   (doseq [[bank files info] banks]
                     (.delete fs (bank-range bank))
                     (doseq [[i {nm :name t :type :keys [blob bytes]}] (map-indexed vector files)]
                       (.put fs #js {:name nm :type t :blob blob :bytes bytes} #js [bank i]))
                     (.put bs (clj->js (select-keys info [:source :count :bytes :created])) bank))
                   done))))))

(defn put-bank!
  "Store one bank (see put-banks!)."
  [bank files info]
  (put-banks! [[bank files info]]))

(defn get-blob
  "Promise<Blob|nil> of file `index` of `bank`."
  [bank index]
  (-> (open!)
      (.then (fn [^js db]
               (when db
                 (-> (req->promise (.get (.objectStore (.transaction db "files" "readonly") "files")
                                         #js [bank index]))
                     (.then (fn [^js v] (when v (.-blob v))))))))))

(defn delete-bank!
  "Delete bank `bank` and its files."
  [bank]
  (-> (open!)
      (.then (fn [^js db]
               (when db
                 (let [tx (.transaction db #js ["files" "banks"] "readwrite")
                       done (tx->promise tx)]
                   (.delete (.objectStore tx "files") (bank-range bank))
                   (.delete (.objectStore tx "banks") bank)
                   done))))))

(defn delete-all!
  "Delete every local bank."
  []
  (-> (open!)
      (.then (fn [^js db]
               (when db
                 (let [tx (.transaction db #js ["files" "banks"] "readwrite")
                       done (tx->promise tx)]
                   (.clear (.objectStore tx "files"))
                   (.clear (.objectStore tx "banks"))
                   done))))))

(defn list-banks
  "Promise<{bank {:source :count :bytes :created}}> of every stored bank."
  []
  (-> (open!)
      (.then (fn [^js db]
               (if-not db
                 {}
                 (let [store (.objectStore (.transaction db "banks" "readonly") "banks")]
                   (-> (js/Promise.all #js [(req->promise (.getAllKeys store))
                                            (req->promise (.getAll store))])
                       (.then (fn [^js kv]
                                (zipmap (array-seq (aget kv 0))
                                        (map #(js->clj % :keywordize-keys true)
                                             (array-seq (aget kv 1)))))))))))))
