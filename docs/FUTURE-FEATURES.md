# REPuLse — Future Features

Unscheduled ideas. Reviewed 2026-11-30 against the code: delivered or already scheduled
ideas were removed, the rest was questioned and either kept with a reason or dropped.

Where other things live:

- Planned phases and their order: [`ROADMAP.md`](../ROADMAP.md).
- Pattern vocabulary (Strudel/Tidal): [`STRUDEL-PARITY.md`](STRUDEL-PARITY.md).
- Sounds and effects (wavetable, granular synthesis, multi-operator FM, wind waveguides,
  high-fidelity piano): [`SYNTHESIS-COVERAGE.md`](SYNTHESIS-COVERAGE.md). They are tracked
  there as 💤 and no longer listed here, so there is one place for the sound palette.

---

## Candidates for a phase

These fit the four milestones and are worth a spec. Ordered by value for the effort.
The two strongest candidates of the 2026-11-30 review are now phases: **TL8** (Strudel
parity remainder) and **SMP1** (own samples & audio input).

| Idea | Why it is needed | Fits | Size |
|---|---|---|---|
| **Signature hints** | Hover shows the signature only when the mouse is over a name. While typing `(euclidean ` there is no hint which argument comes next. The data is already in `builtin_meta.edn` (`:signature`), so a CodeMirror tooltip that highlights the current argument is cheap. | Editor | Small, 🤖 |
| **`morph`** | `(morph t pat-a pat-b)` blends two patterns event by event (probabilistic, by time proximity) and works with `tween` and song-time automation (SONG2), so a song can move from verse groove to chorus groove instead of cutting. Strudel recently added a `morph` (parity row ❓); this settles that row with REPuLse semantics. | M2 | Medium, 🤖 (pure `core`) |
| **Loop-region export** | `(export :song)` always renders the whole song. Exporting only some sections (`(export :song :from :b :to :c)`) makes handing one part to a DAW cheap. `play-from` already resolves section names. | M4 | Small, 🤖 |
| **Pattern decomposition view** | Step through `(fast 2 (every 4 rev (euclidean 5 8 :bd)))` stage by stage, see and solo each intermediate pattern. It is REPuLse's most distinctive teaching idea, and the outline (SONG3) and inline widgets (WS3/VIZ1) provide the UI building blocks. Merges the former "intermediate event overlay" and "why does this groove work" rows. | Learning | Medium, 🤖👂 (visual check) |

## Backlog — keep, but not now

| Idea | Verdict |
|---|---|
| Rhythm-name hover | A small lookup (tresillo, son clave, bossa, cinquillo …) shown when hovering `euclidean` or a boolean `struct`. Cheap, but only after signature hints. Replaces the larger "pedagogical annotation mode". |
| Scale-degree labels / key detection | Label notes with their scale degree in the VIZ1 piano roll and show a detected key in the status head. Wait for VIZ1; then it is a small add-on. |
| Arrangement energy map | A heat strip over the song outline (event density × register × track count per section). Useful before a drop, but only once songs are long enough to need it. Replaces the "tension score" and live "energy curve" rows. |
| Session replay | Step through the SK2 eval history at the original pace, with playback. History and diff already exist (SK2); replay is the missing piece. "Export as story" (HTML journal) was dropped: low value. |
| A/B playback of two snapshots | SK2 shows the diff; switching playback between two snapshots with one key would finish "session comparison". Small add-on to the history panel. |
| Event log | A scrolling list of fired events (time, track, value). Mostly a debugging and teaching aid; could be a VIZ1 panel mode. |
| MIDI output controls | `ccn` / `ccv`, program change, pitch bend, port selection (`STRUDEL-PARITY.md` 🟡/📋, M3). Belongs in an M3 phase after N1, not as a separate idea. |

## Dropped, with reason

| Idea | Reason |
|---|---|
| SC-style UGen aliases (`sin-osc`, `saw-osc` …) | Contradicts the naming rule in `STRUDEL-PARITY.md` (aliases only when they add clarity) and doubles every completion entry. |
| CV/Gate via WebSerial/WebUSB | Niche, Chrome-only. If ever needed, the LIVE1 companion bridge is the better place. |
| Jitter histogram | Developer diagnostics; QA6 and LIVE2 cover timing quality and the latency readout. |
| Cycle clock, Lissajous scope | Cosmetic. The status head shows bar/beat; VIZ1's `scope` covers the oscilloscope role. |
| FLAC export | WAV and stems import into every DAW; an encoder in WASM is not worth the size. |
| Editable timeline arranger | Code is the source of truth (WS5). The read-only part exists: outline with sections and playing-section highlight (SONG3), `play-from`, song progress in the status head. |
| Voice-leading warnings, tension score | Music-theory policing; not what a live-coding instrument should interrupt with. |
| Constraint watcher (voice count, repetition, silence toasts) | Toasts during a live set are noise. The runtime-aware outline (WS6) already shows per-track run state. |
| AI-powered annotation | The assistant rail (WS4/AI3) already explains code on request. |
| Granular processor (effect) | Already part of FX2 (deferred). |

## Removed — delivered or scheduled

Kept as a list so old links make sense.

| Idea | Where |
|---|---|
| `struct`, `ply`, `chunk`, `range` / `segment`, `polymeter` | TL3/TL3b, delivered |
| Multi-buffer editor | SONG4, delivered |
| Ring modulator, parametric EQ | FX1, delivered |
| Wavefolder | Basic version delivered: `(fx :waveshape (fold))`; a dedicated effect stays in FX2 (deferred) |
| Stem export, MIDI export | SK1, delivered |
| Project snapshots, eval history timeline, snapshot diff | SK2, delivered |
| Latency monitor | Audio latency in the status head (WS1); scheduling latency readout in LIVE2 |
| OSC out/in, Ableton Link | LIVE1, planned |
| Punchcard, piano roll, VU meters, scope | VIZ1, implemented 2026-11-24, watch-and-listen check open (`punchcard`, `pianoroll`, `scope`, `spectrum`, level mode) |
| Wavetable, granular synthesis, multi-operator FM, wind waveguides, high-fidelity piano | Moved to `SYNTHESIS-COVERAGE.md` (💤) |
| Strudel parity remainder | TL8, planned |
| Own samples & audio input | SMP1, planned |
