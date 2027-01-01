(ns repulse.midi-clock
  "Phase QA6 — pure MIDI clock math, unit-tested in repulse.midi-clock-test.

   Clock out: 24 ppqn pulses on the scheduler's tempo anchor (repulse.tempo),
   so they sit exactly on the audio grid and follow a tempo change at the bar
   where the audio changes tempo. Clock in: a moving average over one beat of
   timestamped pulses, applied at most once per beat. The context → performance
   time offset shared by clock pulses and midi-out notes is smoothed here too.

   Requires only repulse.tempo; the side effects live in repulse.audio."
  (:require [repulse.tempo :as tempo]))

(def pulses-per-cycle
  "24 pulses per quarter note × 4 beats per cycle (one cycle = one bar)."
  96)

(def max-pulse-gap-ms
  "Clock in: an interval longer than this resets the average. 60000 / 20 / 24 —
   slower than the 20 BPM floor of coerce-bpm."
  125.0)

(def clock-in-init
  "Clock-in state: the last ≤ 25 pulse timestamps (ms), pulses since the last
   tempo application, and the input id the clock follows (nil = any)."
  {:times [] :since 0 :source nil})

(def ^:private max-pulses-per-call 1024)

;;; ── Clock out ─────────────────────────────────────────────────────────

(defn segment
  "The tempo segment {:anchor-time :anchor-cycle :cycle-dur} of a scheduler
   state (anchor defaults as in repulse.tempo)."
  [state]
  {:anchor-time  (or (:anchor-time state) 0.0)
   :anchor-cycle (or (:anchor-cycle state) 0)
   :cycle-dur    (:cycle-dur state)})

(defn- grid
  "Pulse times of one segment in (after, until], at most 1024 iterations."
  [seg after until]
  (let [p0 (inc (Math/floor (* pulses-per-cycle (tempo/cycle-at-time seg after))))]
    (loop [p p0 n 0 acc []]
      (let [t (tempo/time-at-cycle seg (/ p pulses-per-cycle))]
        (cond (or (> t until) (>= n max-pulses-per-call)) acc
              (<= t (+ after 1e-9))                     (recur (inc p) (inc n) acc)
              :else                                     (recur (inc p) (inc n) (conj acc t)))))))

(defn pulse-times
  "Audio times (s) of the clock pulses in (after, until], strictly increasing,
   at most 1024. cur is the current tempo segment, prev (may be nil) the one
   before it: pulses before cur's anchor time come from prev's grid, pulses from
   the anchor on from cur's (the pulse exactly at the anchor is taken once, from
   cur)."
  [prev cur after until]
  (let [a (:anchor-time cur)]
    (if (and prev (< after a))
      (into (filterv #(< % (- a 1e-9)) (grid prev after (min until a)))
            (if (>= until a) (grid cur (- a 1e-6) until) []))
      (grid cur after until))))

(defn next-segments
  "The pump's {:prev :cur} after reading scheduler state: unchanged when the
   state's segment equals cur; {:prev cur :cur new} when the anchor time moved;
   {:prev prev :cur new} when only the tempo changed at the same anchor time.
   segs nil → {:prev nil :cur new}."
  [segs state]
  (let [nxt (segment state)
        {:keys [prev cur]} segs]
    (cond
      (nil? cur)                                   {:prev nil :cur nxt}
      (= nxt cur)                                  segs
      (not= (:anchor-time nxt) (:anchor-time cur)) {:prev cur :cur nxt}
      :else                                        {:prev prev :cur nxt})))

;;; ── Clock in ──────────────────────────────────────────────────────────

(defn clock-in-step
  "One incoming clock pulse at ts (ms, performance.now() base) from input
   source → {:state st' :bpm bpm-or-nil}. A pulse from another input than the
   one followed since the last reset is ignored. A gap > 125 ms or a negative
   interval restarts the average at this pulse. With 25 timestamps (24
   intervals = one beat) and ≥ 24 pulses since the last application, bpm =
   60000 / (last − first)."
  [st ts source]
  (let [{:keys [times since]} st
        followed (:source st)
        last-ts  (peek times)]
    (cond
      (and (some? followed) (not= followed source))
      {:state st :bpm nil}

      (and (some? last-ts)
           (let [d (- ts last-ts)] (or (> d max-pulse-gap-ms) (neg? d))))
      {:state {:times [ts] :since 1 :source source} :bpm nil}

      :else
      (let [times' (let [v (conj times ts)]
                     (if (> (count v) 25) (subvec v (- (count v) 25)) v))
            since' (inc since)
            st'    {:times times' :since since' :source source}
            span   (- (peek times') (first times'))]
        (if (and (= 25 (count times')) (>= since' 24) (pos? span))
          {:state (assoc st' :since 0) :bpm (/ 60000.0 span)}
          {:state st' :bpm nil})))))

;;; ── Shared context → performance offset ──────────────────────────────

(defn smooth-offset
  "Smoothed offset (ms) between AudioContext time and performance.now() for
   MIDI timestamps (= held + 1000·t). raw when held is nil or more than 20 ms
   away (re-sync), else held moved 5 % toward raw."
  [held raw]
  (if (or (nil? held) (> (Math/abs (- raw held)) 20))
    raw
    (+ held (* 0.05 (- raw held)))))
