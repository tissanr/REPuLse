(ns repulse.lisp.eval
  (:require [repulse.core :as core]
            [repulse.edit-distance :as edit-distance]
            [repulse.lisp.util :as util]
            [repulse.lisp.builtins.pattern :as b-pattern]
            [repulse.lisp.builtins.signals :as b-signals]
            [repulse.lisp.builtins.structure :as b-structure]
            [repulse.lisp.builtins.random :as b-random]
            [repulse.lisp.builtins.pick :as b-pick]
            [repulse.lisp.builtins.arith :as b-arith]
            [repulse.lisp.builtins.math :as b-math]
            [repulse.lisp.builtins.music :as b-music]
            [repulse.lisp.builtins.params :as b-params]
            [repulse.lisp.builtins.collection :as b-collection]
            [repulse.lisp.builtins.types :as b-types]
            [repulse.lisp.builtins.synth :as b-synth]
            [repulse.lisp.builtins.arrangement :as b-arrangement]
            [repulse.lisp.builtins.slider :as b-slider]))

;;; Re-export helpers used by app-layer code (e.g. env/builtins.cljs)

(def sourced? util/sourced?)
(def unwrap   util/unwrap)
(def deep-unwrap util/deep-unwrap)
(def source-of util/source-of)
(def ->num    util/->num)

;;; Levenshtein / typo hints (implemented in repulse.edit-distance; re-exported for the app layer)

(def levenshtein edit-distance/levenshtein)
(def typo-hint edit-distance/typo-hint)

(declare eval-form)

(def special-forms
  "The heads handled by the `case` in eval-form. They are not env bindings, so
   builtin_meta.edn and the env <-> meta tests take them from here."
  #{"def" "defn" "let" "fn" "lambda" "if" "and" "or" "quote" "do" "->>" "->"
    "quasiquote" "defmacro" "master" "defsynth" "loop" "recur"})

(defn- form-str
  "Short printed form for error messages: deep-unwrapped pr-str, max 40 chars."
  [form]
  (let [s (pr-str (deep-unwrap form))]
    (if (> (count s) 40) (str (subs s 0 39) "…") s)))

(defn- fx-form? [child]
  (and (seq? child) (symbol? (first child)) (= "fx" (str (first child)))))


(defn- arg-count-str [n] (str n " argument" (when (not= n 1) "s")))

(defn bind-params
  "Local bindings {\"name\" value} for params ([a b] or [a b & rest]) and args.
   A wrong argument count throws: \"f expects 1 argument, got 0\",
   \"f expects at least 1 argument, got 0\". Every parameter is always bound,
   so a global of the same name is never read in its place. rest is nil when
   no extra arguments were passed, else a seq."
  [fname params args]
  (let [names  (mapv str params)
        amp    (.indexOf names "&")
        fixed  (if (neg? amp) names (subvec names 0 amp))
        rest-n (when-not (neg? amp) (get names (inc amp)))
        nfix   (count fixed)
        nargs  (count args)]
    (when (if rest-n (< nargs nfix) (not= nargs nfix))
      (throw (ex-info (str fname " expects " (when rest-n "at least ")
                           (arg-count-str nfix) ", got " nargs)
                      {:type :eval-error})))
    (cond-> (zipmap fixed args)
      rest-n (assoc rest-n (seq (drop nfix args))))))

(defn make-closure
  ([params body env] (make-closure params body env "fn"))
  ([params body env fname]
   ;; A fn body is not a recur target of an enclosing loop.
   (let [env (dissoc env :*in-loop*)]
     (fn [& args]
       (let [local (merge env (bind-params fname params args))]
         (last (map #(eval-form % local) body)))))))

(defn- thread-form
  "Rewrite (->> x s1 s2 …) / (-> x s1 s2 …) into nested calls: each step
   (f a) becomes (f a acc) for :last or (f acc a) for :first; a bare step g
   becomes (g acc). Steps keep their {:source …} metadata."
  [kind [x & steps]]
  (reduce (fn [acc step]
            (if (seq? step)
              (let [[h & args] step]
                (with-meta (apply list h (if (= kind :last)
                                           (concat args [acc])
                                           (cons acc args)))
                  (meta step)))
              (with-meta (list step acc)
                (when-let [src (source-of step)] {:source src}))))
          x steps))

;;; loop/recur sentinel — a plain map, caught by `loop` iteration

(def ^:private recur-sentinel-type ::recur-sentinel)
(def ^:private max-loop-iterations 10000)

(defn- recur-sentinel [args]
  {::type recur-sentinel-type ::args args})

(defn- recur-sentinel? [x]
  (and (map? x) (= (::type x) recur-sentinel-type)))

;;; Quasiquote expansion

(defn expand-quasiquote
  "Walk a quasiquoted form. (unquote x) → evaluate x.
   (splice-unquote x) → splice evaluated x into surrounding list/vector."
  [form env]
  (cond
    ;; (unquote expr) → evaluate expr
    (and (seq? form) (= (first form) (symbol "unquote")))
    (eval-form (second form) env)

    ;; List — walk items, handle splice-unquote
    (seq? form)
    (apply list
      (reduce
        (fn [acc item]
          (if (and (seq? item) (= (first item) (symbol "splice-unquote")))
            (into acc (eval-form (second item) env))
            (conj acc (expand-quasiquote item env))))
        [] form))

    ;; Vector — walk items, handle splice-unquote
    (vector? form)
    (reduce
      (fn [acc item]
        (if (and (seq? item) (= (first item) (symbol "splice-unquote")))
          (into acc (eval-form (second item) env))
          (conj acc (expand-quasiquote item env))))
      [] form)

    ;; Symbols, keywords, numbers, strings — return as-is (quoted)
    :else form))

(defn- not-a-function-msg
  "Error text for calling a non-function. Signals/patterns get a hint, and so
   does a session def that shadows a built-in function (shadowed? true)."
  [head-form f shadowed?]
  (let [nm  (let [h (unwrap head-form)] (when (symbol? h) (str h)))
        raw (unwrap f)]
    (cond
      (and nm shadowed? (core/pattern? raw))
      (str nm " is a pattern, not a function: (def " nm " …) replaced the built-in "
           nm " in this session. Use another name for your pattern; reload to get"
           " the built-in back")
      (and (core/pattern? raw) (#{"saw" "square"} nm))
      (str nm " is a signal (a continuous pattern), not a function. Use it without "
           "parentheses, e.g. (segment 8 " nm "). For the " nm " synth voice use "
           "(synth :" nm " pat), e.g. (synth :" nm " (seq :c4 :e4))")
      (core/pattern? raw)
      (str nm " is a pattern, not a function. Use it without parentheses, "
           "e.g. (segment 8 " nm ") or (pan " nm " pat)")
      (and nm shadowed?)
      (str nm " is not a function: (def " nm " …) replaced the built-in " nm
           " in this session. Use another name for your value; reload to get the"
           " built-in back")
      :else
      (str (form-str head-form) " is not a function"))))

(defn- with-call-source
  "Tag a plain value map returned by a call — (sound :bd 0), (fm :c4) — with the
   call's editor range as {:source …} metadata, so that wherever it becomes a
   pattern (core/pure) its events highlight. Patterns and tagged maps pass through."
  [result form]
  (if (and (map? result)
           (not (core/pattern? result))
           (not (:source (meta result))))
    (if-let [src (source-of form)]
      (vary-meta result assoc :source (select-keys src [:from :to]))
      result)
    result))

(defn host-error-message
  "The message for an error thrown while calling a function. A host (JS) runtime
   error — a TypeError, or ClojureScript's \"Invalid arity\" — means the function
   got arguments it cannot use; its text (\"Cannot read properties of undefined
   (reading 'cljs$core$IFn$_invoke$arity$1')\") is an implementation detail, so it
   becomes \"<name>: invalid arguments (n given)\". Typed errors pass through."
  [e head-name argc]
  (let [msg (or (.-message e) (str e))]
    (if (and (nil? (ex-data e))
             (or (instance? js/TypeError e) (re-find #"^Invalid arity" msg)))
      (str (or head-name "function") ": invalid arguments ("
           argc (if (= 1 argc) " argument" " arguments") " given)")
      msg)))

(declare eval-form)

;; Special forms and calls, one function each (QA7). eval-form below keeps
;; the dispatch and the branch order.

(defn mark-builtins!
  "Record env's string-keyed bindings as its built-ins: the names a session def
   may shadow. make-env calls it; call it again after adding built-ins to an
   env. Returns env."
  [env]
  (when-let [b (:*builtins* env)]
    (reset! b (into {} (filter (fn [[k _]] (string? k))) env)))
  env)

(defn- builtin-binding?
  "Is env's binding of n the built-in itself — not a local (let, fn parameter,
   loop) and not an override put into a derived env (a preview stub)?"
  [env n]
  (when-let [b (some-> (:*builtins* env) deref)]
    (and (contains? b n) (identical? (get b n) (get env n)))))

(defn- eval-symbol
  "Look a symbol up: locals first, then the session defs, then the built-ins —
   so (def gain 0.8) shadows the built-in gain, and a local shadows both.
   Typo hint when undefined."
  [form env]
  (let [n    (str form)
        defs (some-> (:*defs* env) deref)
        src  (source-of form)]
    (cond
      (and (contains? defs n) (builtin-binding? env n)) (get defs n)
      (contains? env n)   (get env n)
      (contains? defs n)  (get defs n)
      :else
      (let [known (concat (filter string? (keys env))
                          (filter string? (keys defs)))]
        (throw (ex-info (str "Undefined symbol: " n
                             (when-let [h (typo-hint n known)]
                               (str " — did you mean " h "?")))
                        {:type :eval-error :from (:from src) :to (:to src)}))))))

(defn- eval-def
  "(def name value): bind name in the session defs; returns the value."
  [tail env]
  (let [[sym val-form] tail
        v (eval-form val-form env)]
    (when-let [defs (:*defs* env)]
      (swap! defs assoc (str sym) v))
    v))

(defn- eval-defn
  "(defn name [params] body…): sugar for (def name (fn [params] body…))."
  [tail env]
  ;; (defn name [params] body...) — sugar for (def name (fn [params] body...))
  (let [[name-sym params & body] tail
        f (make-closure params body env (str name-sym))]
    (when-let [defs (:*defs* env)]
      (swap! defs assoc (str name-sym) f))
    f))

(defn- eval-let
  "(let [bindings…] body…): sequential local bindings."
  [tail env]
  (let [[bindings & body] tail]
    (loop [pairs (partition 2 bindings) local env]
      (if (empty? pairs)
        (last (map #(eval-form % local) body))
        (let [[s vf] (first pairs)]
          (recur (rest pairs) (assoc local (str s) (eval-form vf local))))))))

(defn- eval-if
  "(if test then else?)."
  [tail env]
  (let [[c t e] tail]
    ;; unwrap needed: a SourcedVal wrapping false/nil would be truthy as a record
    (if (unwrap (eval-form c env))
      (eval-form t env)
      (when e (eval-form e env)))))

(defn- eval-and
  "(and forms…): short-circuit, returns the deciding value."
  [tail env]
  (loop [forms tail]
    (if (empty? forms)
      true
      (let [value (eval-form (first forms) env)]
        (if (empty? (rest forms))
          value
          (if (unwrap value)
            (recur (rest forms))
            value))))))

(defn- eval-or
  "(or forms…): short-circuit, returns the deciding value."
  [tail env]
  (loop [forms tail]
    (if (empty? forms)
      nil
      (let [value (eval-form (first forms) env)]
        (if (or (unwrap value) (empty? (rest forms)))
          value
          (recur (rest forms)))))))

(defn- eval-threading
  "(->> …) / (-> …): rewrite into nested calls, then evaluate."
  [form head tail env]
  ;; Threading is a syntactic rewrite (QA1): (->> x (f a) g) evaluates
  ;; (g (f a x)), so errors highlight, macros expand and keyword steps work.
  (if (empty? tail)
    (throw (ex-info (str head " needs at least one argument")
                    (merge {:type :eval-error}
                           (select-keys (source-of form) [:from :to]))))
    (eval-form (thread-form (if (= "->>" (str head)) :last :first) tail) env)))

(defn- eval-defmacro
  "(defmacro name [params] body): store a macro function."
  [tail env]
  ;; (defmacro name [params] body)
  ;; Stores a macro function that receives unevaluated argument forms.
  (let [[name-sym params & body] tail
        macro-fn (make-closure params body env (str name-sym))]
    (when-let [macros (:*macros* env)]
      (swap! macros assoc (str name-sym) macro-fn))
    nil))

(defn- eval-master
  "(master (fx …) …): Phase WS2 global effect chain."
  [form tail env]
  ;; (master (fx …) …) — Phase WS2. Only (fx …) children; they run in order.
  ;; The app hook :*master-fn* (repulse.env.builtins.fx/run-master!) enforces one
  ;; master per evaluation and returns the result string; without it → nil.
  (let [msrc (source-of form)]
    (doseq [child tail]
      (when-not (fx-form? child)
        (throw (ex-info (str "master only takes (fx …) forms — got " (form-str child))
                        (merge {:type :eval-error}
                               (select-keys (or (source-of child) msrc) [:from :to]))))))
    (let [run (fn []
                (doseq [child tail]
                  (let [r (eval-form child env)]
                    (when (core/pattern? (unwrap r))
                      (throw (ex-info (str "master only takes global (fx …) forms — "
                                           (form-str child)
                                           " is a per-track effect; put it in the track's ->> chain")
                                      (merge {:type :eval-error}
                                             (select-keys (source-of child) [:from :to]))))))))]
      (if-let [mf (:*master-fn* env)]
        (mf msrc (count tail) run)
        (do (run) nil)))))

(defn- eval-defsynth
  "(defsynth name [params] body…): register a synth definition."
  [tail env]
  ;; (defsynth name [params] body...)
  ;; Registers a synth definition. The body (unevaluated AST) and the
  ;; current env are stored so the audio layer can build the Web Audio graph.
  (let [[name-sym params & body] tail
        synth-name  (keyword (str name-sym))
        param-names (mapv str params)]
    (when-let [synths (:*synths* env)]
      (swap! synths assoc synth-name {:params param-names :body body :env env}))
    ;; Notify the audio layer (wired in by app.cljs via :*register-synth-fn*)
    (when-let [reg-fn (:*register-synth-fn* env)]
      (reg-fn synth-name param-names body env))
    ;; Expose the name in defs so it's visible to the Lisp user
    (when-let [defs (:*defs* env)]
      (swap! defs assoc (str name-sym) synth-name))
    synth-name))

(defn- eval-loop
  "(loop [bindings…] body…): recursion point for recur."
  [tail env]
  ;; (loop [bindings...] body...)
  ;; Establishes a recursion point. `recur` jumps back with new binding values.
  (let [[bindings & body] tail
        pairs        (partition 2 bindings)
        binding-names (mapv (fn [[s _]] (str s)) pairs)]
    (loop [current-vals (mapv (fn [[_ vf]] (eval-form vf env)) pairs)
           iterations   0]
      (when (> iterations max-loop-iterations)
        (throw (ex-info (str "loop exceeded " max-loop-iterations
                             " iterations")
                        {:type :eval-error})))
      (let [local (reduce (fn [e [n v]] (assoc e n v))
                          (assoc env :*in-loop* true)
                          (map vector binding-names current-vals))
            result (reduce (fn [_ form]
                             (let [r (eval-form form local)]
                               (if (recur-sentinel? r)
                                 (reduced r)
                                 r)))
                           nil body)]
        (if (recur-sentinel? result)
          (recur (::args result) (inc iterations))
          result)))))

(defn- eval-recur
  "(recur exprs…): jump back to the enclosing loop."
  [form tail env]
  ;; (recur expr...) — jump to enclosing loop with new binding values
  (if (:*in-loop* env)
    (recur-sentinel (mapv #(eval-form % env) tail))
    (throw (ex-info "recur outside loop"
                    (merge {:type :eval-error}
                           (select-keys (source-of form) [:from :to]))))))

(defn- eval-call
  "Function call: parenthesized numeric list, macro expansion, function application or keyword lookup."
  [form head tail env]
  (let [head-name (when (symbol? head) (str head))
        macros    (some-> (:*macros* env) deref)]
    (if (and (sourced? head)
             (every? #(number? (unwrap %)) form))
      ;; Parenthesized numeric lists are useful for data passed to host
      ;; APIs, e.g. waveshaper curves: (-1.0 -0.5 0 0.5 1.0).
      (map #(eval-form % env) form)
      (if-let [macro-fn (and head-name macros (get macros head-name))]
      ;; Macro expansion: call with unevaluated forms, then eval the result
        (let [expanded (apply macro-fn tail)]
          (eval-form expanded env))
      ;; Normal function call
        (let [f   (eval-form head env)
              src (source-of head)
              raw (unwrap f)]
          (cond
            (fn? f)
            (try
              (with-call-source (apply f (map #(eval-form % env) tail)) form)
              (catch :default e
                ;; Re-throw with the source position of the call head,
                ;; unless the error already carries a more specific range.
                (let [data (ex-data e)
                      loc  (if (contains? data :from)
                             (select-keys data [:from :to])
                             {:from (:from src) :to (:to src)})]
                  (throw (ex-info (host-error-message e head-name (count tail))
                                  (merge {:type :eval-error} loc))))))
            ;; Keywords as lookup functions: (:key m) -> (get m :key [default])
            (keyword? raw)
            (let [[m & more] (map #(unwrap (eval-form % env)) tail)]
              (if (seq more)
                (get m raw (first more))
                (get m raw)))
            :else
            (throw (ex-info (not-a-function-msg
                             head f
                             (and (symbol? head)
                                  (contains? (some-> (:*defs* env) deref) (str head))
                                  (builtin-binding? env (str head))))
                            {:type :eval-error :from (:from src) :to (:to src)}))))))))

(defn eval-form [form env]
  (cond
    ;; SourcedVal from reader — treat as literal, pass through as-is
    (sourced? form)
    form

    (or (number? form) (string? form) (keyword? form)
        (true? form) (false? form) (nil? form))
    form

    (vector? form)
    (mapv #(eval-form % env) form)

    (map? form)
    (into {} (map (fn [[k v]]
                    [(unwrap (eval-form k env))
                     (unwrap (eval-form v env))])
                  form))

    (symbol? form)
    (eval-symbol form env)

    (seq? form)
    (let [[head & tail] form]
      ;; A new branch here needs an entry in `special-forms` (above) and in
      ;; builtin_meta.edn.
      (case (when (symbol? head) (str head))
        "def"
        (eval-def tail env)

        "defn"
        (eval-defn tail env)

        "let"
        (eval-let tail env)

        ("fn" "lambda")
        (let [[params & body] tail]
          (make-closure params body env))

        "if"
        (eval-if tail env)

        "and"
        (eval-and tail env)

        "or"
        (eval-or tail env)

        "quote"
        ;; (quote form) — return form unevaluated (no SourcedVal stripping)
        (first tail)

        "do"
        (last (map #(eval-form % env) tail))

        ("->>" "->")
        (eval-threading form head tail env)

        "quasiquote"
        ;; Produced by the ` reader macro
        (expand-quasiquote (first tail) env)

        "defmacro"
        (eval-defmacro tail env)

        "master"
        (eval-master form tail env)

        "defsynth"
        (eval-defsynth tail env)

        "loop"
        (eval-loop tail env)

        "recur"
        (eval-recur form tail env)

        ;; Function call — check macros first, then eval as function
        (eval-call form head tail env)))

    :else
    (throw (ex-info (str "Cannot evaluate: " (pr-str form)) {:type :eval-error}))))

(defn make-env [stop-fn bpm-fn]
  (let [defs   (atom {})
        macros (atom {})
        synths (atom {})]
    (mark-builtins!
     (merge
      (b-pattern/make-builtins)
      (b-signals/make-builtins)
      (b-structure/make-builtins)
      (b-random/make-builtins)
      (b-pick/make-builtins)
      (b-arith/make-builtins)
      (b-math/make-builtins)
      (b-music/make-builtins)
      (b-params/make-builtins)
      (b-collection/make-builtins)
      (b-types/make-builtins)
      (b-synth/make-builtins)
      (b-arrangement/make-builtins)
      (b-slider/make-builtins)
      {"bpm"     (fn [b] (bpm-fn (->num b)) nil)
       "stop"    stop-fn
       :*defs*   defs
       :*macros* macros
       :*synths* synths
       ;; the bindings a session def may shadow — see mark-builtins!
       :*builtins* (atom {})}))))
