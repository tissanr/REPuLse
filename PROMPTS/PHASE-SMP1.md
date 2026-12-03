# Phase SMP1 — Own Samples & Audio Input

> **Automation:** 🤖👂 auto + human check — import, storage, registration and the
> recording timing are testable with Playwright (file chooser, fake microphone via
> Chromium's `--use-fake-device-for-media-stream`); acceptance needs a human to record a
> real microphone and drop a real sample folder, and to listen that recorded loops sit on
> the grid (markers are defined at the top of `ROADMAP.md`).

**Milestone:** 4 — Sketchpad
**Depends on:** TL6 (`loop-at`, sample playback control), SK2 (IndexedDB pattern in
`history_idb.cljs`), EXP1/SONG1 (`recorder-processor.js` frame-exact recorder) — all
delivered. Recommended: TEST2 for the e2e tests — `captureLive` / `playAndCapture` from
`e2e/helpers/live.ts` for recorded takes, `routeFixtureRepo` from
`e2e/helpers/sample-fixtures.ts` for network sample fixtures.

## Goal

REPuLse can only play samples it fetches from a URL (`samples!`, the default manifests).
There is no way to use a sample folder on your own disk, and no way to record anything.
For a sketchpad that is the shortest path from idea to pattern: drop your drum folder,
or sing/play two bars into the microphone, and pattern it right away. SMP1 adds local
sample banks that persist in the browser (IndexedDB) and `(rec …)`, which records a
whole number of cycles from the audio input, quantised to the cycle grid, into a sample
bank.

```lisp
;; Before — only remote samples:
(samples! "github:tidalcycles/Dirt-Samples")
(seq :bd :sd)

;; After — drop the folder "my-kit/" (kick.wav, snare.wav, hat1.wav, hat2.wav) on the
;; window, or use "Add samples…" in the outline's Sources group:
(local-samples)                      ; => ("my-kit")
(seq (sound :my-kit 0) (sound :my-kit 1))

;; Record 2 cycles from the microphone, starting at the next cycle:
(rec :vox 2)
(loop-at 2 (seq :vox))               ; the take, fitted to 2 cycles
(forget-samples :vox)                ; delete it again
```

## Background

### Samples today (`app/src/repulse/samples.cljs`)

- `registry` — atom `{bank-name-string [url …]}`; `register-url!`, `bank-names`,
  `has-bank?`, `pick-url` / `select-url` / `get-url`.
- `get-buffer!` `[url ac]` — `fetch` → `decodeAudioData`, LRU `buffer-cache`
  (`cache-buffer!`, `buffer-cache-cap`), `in-flight`, negative cache `failed-urls`.
- `loaded-sources` — list shown in the outline panel's sources group
  (`app/src/repulse/ui/outline_panel.cljs` ≈ line 194).
- `load-github!` groups files by parent folder into banks — the same grouping rule SMP1
  uses for dropped folders. `AUDIO-EXTS` = wav mp3 ogg flac aiff.
- Test precedent: `test_api.cljs › register-test-sample!` registers a bank under a
  synthetic `test://name` URL and pre-fills `buffer-cache`, bypassing `fetch`.
- CSP (`vercel.json`): `connect-src 'self' https: wss: http://localhost:* …`,
  `media-src 'self' blob:`. `fetch` of a `blob:` URL is **not** allowed by `connect-src`,
  so local samples must not go through `fetch`. There is no `Permissions-Policy` header,
  so `getUserMedia` is allowed.

### Recording today (`app/src/repulse/audio.cljs`, `app/public/worklets/recorder-processor.js`)

- `recorder-processor.js` is a pass-through processor that records the frames
  `[startFrame, endFrame)` of the AudioContext clock and streams them as `chunk`
  messages, then `done {frames, late}`. One instance sits on the master tap
  (`init-recorder!`) for `(export :song :realtime)`.
- `arm-capture!` (≈ line 1431) shows how a capture start is aligned to a bar:
  `tempo/time-at-cycle` → `start-frame`, `export-frames`.
- `status_head.cljs` shows a REC status while a song capture runs
  (`status_model/rec-status-text`).

### Storage precedent (`app/src/repulse/history_idb.cljs`)

Hand-written IndexedDB adapter (no library), object stores opened in `open!`, browser
only and never required by a test namespace; the pure logic lives in `history.cljs`.

## Design decisions (settled here)

- **D1. URL scheme `local://<bank>/<index>`.** Local samples are registered in `registry`
  like any bank. `get-buffer!` gets one branch: a `local://` URL reads the Blob from
  IndexedDB (`samples_idb.cljs`) → `arrayBuffer` → `decodeAudioData`, then the normal
  cache. No `blob:` URLs, no CSP change.
- **D2. Storage.** IndexedDB database `repulse-samples`, store `files`
  (key `[bank index]`, value `{name, type, blob, bytes}`) and store `banks`
  (key bank, value `{source: "files" | "rec", count, created}`). On startup the banks
  are registered from `banks` without decoding anything (lazy, like remote banks).
  Quota: refuse an import that would exceed 200 MB total, with a clear message.
- **D3. Bank names.** Folder name (or `local` for loose files), lower-cased, spaces and
  dots → `-`, `[a-z0-9-]` only. An existing remote bank with the same name is not
  overwritten: the local bank gets a `-local` suffix and the output line says so. Inside
  a bank, files are sorted by name (natural sort: `hat2` before `hat10`), as
  `load-github!` does.
- **D4. Import UI.** (a) Drag & drop of files or folders anywhere on the window
  (`DataTransferItem.webkitGetAsEntry` for folders), with a drop overlay; (b) an
  "Add samples…" button in the outline's Sources group opening
  `<input type="file" multiple webkitdirectory>`. Both call
  `samples-local/import-files!`. A file picker cannot be opened from an evaluated
  expression (no reliable user gesture), so there is no `(import-samples)` built-in.
- **D5. `(rec name cycles)`.** First call asks for microphone permission
  (`getUserMedia {audio {:echoCancellation false :noiseSuppression false
  :autoGainControl false}}`). It creates a second `repulse-recorder` node fed by a
  `MediaStreamAudioSourceNode`, connected to a zero-gain node into the destination (so
  the worklet is pulled, nothing is audible — no monitoring, no feedback). Recording
  starts at the next cycle boundary (`tempo/time-at-cycle`) and lasts exactly `cycles`
  cycles at the current tempo; if nothing is playing it starts now and uses the current
  BPM. The take is encoded as 16-bit WAV (the existing export encoder), stored as bank
  `name` index 0 (replacing an earlier take of the same name) and its decoded buffer is
  put into `buffer-cache` directly. The status head shows `REC vox 1/2`.
  Input latency: shift the take earlier by `ac.baseLatency` plus the track's
  `getSettings().latency` when available; `(rec :vox 2 :offset -0.01)` adjusts by hand.
- **D6. Built-ins (app layer, `env/builtins/samples.cljs`).** `rec`, `local-samples`
  (list of local banks, `:rec` takes marked), `forget-samples` (delete one bank, or all
  with `:all` — asks `confirm`). Sharing: a project link that references a local bank gets
  the warning `Note: :vox is a local sample bank and is not included in the link`.

## Implementation

1. **`app/src/repulse/samples_local.cljs`** (pure where possible): name sanitising and
   collision rule (D3), natural sort, grouping of `{path, file}` lists into banks, quota
   check, `local-url` / `parse-local-url`. Unit tests in `samples_local_test.cljs`.
2. **`app/src/repulse/samples_idb.cljs`** (browser only, modelled on `history_idb.cljs`):
   `open!`, `put-bank!`, `get-blob`, `delete-bank!`, `list-banks`. On app start
   (`app.cljs`, next to the SK2 store init) register every stored bank.
3. **`samples.cljs`**: `local://` branch in `get-buffer!` (D1); `register-local-bank!`
   (adds to `registry` and to `loaded-sources` as `{:type :local …}`).
4. **Import UI**: window drop handler + overlay (`ui/` new small namespace or
   `outline_panel.cljs`), "Add samples…" button in the Sources group; progress and result
   in the output line (`Loaded 4 samples into :my-kit`).
5. **Recording**: `audio.cljs` `rec!` (D5), reusing `recorder-processor.js` unchanged
   and `repulse.wav/encode-wav-16` (as `song_transport.cljs` uses it) for the stored take;
   `status_model.cljs` REC text for input takes.
6. **Built-ins** (D6) + `builtin_meta.edn` entries (Rule 3) → `npm run gen:ai-docs`.
7. **Share warning** in `session.cljs` where the share link is built.
8. **Tests**
   - CLJS: `samples_local_test` (naming, collisions, sort, grouping, quota).
   - Playwright `e2e/local-samples.spec.ts` (full app): import a fixture folder through
     the file chooser (`page.setInputFiles` with a directory) and through a synthetic
     `drop` event; `(local-samples)` lists it; a reload keeps it; `(sound :my-kit 0)`
     renders non-silent in `(export 1)`; `(forget-samples :my-kit)` removes it; a name
     collision gets `-local`.
   - Playwright `e2e/rec.spec.ts`: launch Chromium with
     `--use-fake-ui-for-media-stream --use-fake-device-for-media-stream` (a 440 Hz
     beep), `(bpm 120) (rec :t 1)` while a pattern plays → after one cycle `(local-samples)`
     contains `:t`, the stored take is 2.0 s ± 1 block long, `estimatePitch` ≈ 440 Hz,
     and `(seq :t)` exports non-silent. Use a separate Playwright project for the fake
     device flags.
9. **Docs**: `docs/USAGE.md` "Own samples & recording" section (drop, button, `rec`,
   `local-samples`, `forget-samples`, storage limits, links don't carry local samples);
   `README.md` quick-start line.

## Files to change

| File | Change |
|---|---|
| `app/src/repulse/samples_local.cljs` + `_test.cljs` | new, pure helpers |
| `app/src/repulse/samples_idb.cljs` | new, IndexedDB adapter |
| `app/src/repulse/samples.cljs` | `local://` in `get-buffer!`, `register-local-bank!` |
| `app/src/repulse/app.cljs` | open the store, register banks at start |
| `app/src/repulse/ui/outline_panel.cljs` (+ new drop-overlay namespace?) | "Add samples…", drop handling |
| `app/src/repulse/audio.cljs` | `rec!` input recorder |
| `app/src/repulse/ui/status_model.cljs`, `status_head.cljs` | REC text for input takes |
| `app/src/repulse/env/builtins/samples.cljs` | `rec`, `local-samples`, `forget-samples` |
| `app/src/repulse/session.cljs` | share-link warning |
| `app/src/repulse/content/builtin_meta.edn` + `npm run gen:ai-docs` | names |
| `app/public/css/…` | drop overlay style |
| `playwright.config.ts` | second Chromium project with fake media flags |
| `e2e/local-samples.spec.ts`, `e2e/rec.spec.ts`, `e2e/fixtures/local-kit/` | tests |
| `docs/USAGE.md`, `README.md`, `ROADMAP.md` | docs |

## Definition of done

- [ ] Dropping the folder `my-kit/` with 4 WAVs registers bank `my-kit` with 4 samples in
      natural order; `(local-samples)` → `("my-kit")`.
- [ ] The same import through "Add samples…" gives the same result.
- [ ] After a page reload `(sound :my-kit 1)` still plays (render non-silent) without
      re-importing.
- [ ] Importing a folder named `dirt` while a remote `dirt` bank exists creates
      `dirt-local` and prints that name.
- [ ] An import over the 200 MB quota is refused with a message; nothing partial is stored.
- [ ] `(bpm 120) (rec :t 1)` with the fake microphone stores a 2.0 s take (± one 128-frame
      block) that starts on the next cycle boundary; the status head shows `REC t 1/1`
      while it runs.
- [ ] `(loop-at 2 (seq :t))` plays the take; `(forget-samples :t)` removes it from
      `(local-samples)` and IndexedDB.
- [ ] Recording does not route the microphone to the speakers (master RMS stays at the
      pattern's level with the fake beep running).
- [ ] Denying microphone permission gives `rec: microphone access was denied` and no
      stuck REC status.
- [ ] A share link of a project using `:my-kit` shows the local-bank warning.
- [ ] No CSP change: `e2e/smoke.spec.ts` (production headers) stays green.
- [ ] `builtin_meta.edn` entries for `rec`, `local-samples`, `forget-samples`;
      `check:ai-docs` clean; `npm run test:all` and `npx shadow-cljs compile app` pass.
- [ ] Human check (🤖👂): record two bars of a real instrument or voice over a running beat
      and confirm the loop sits on the grid; drop a real sample folder.
- [ ] The PR description ends with a test protocol (CLAUDE.md Rule 5)

## What NOT to do

- No input monitoring, input FX or live-input pattern (`(input)` as a signal) — a later
  phase if needed.
- No sample editing (trim, normalise, slice points); `chop`/`slice`/`begin`/`end` (TL6)
  cover playback-time trimming.
- No upload of local samples to Supabase or into share links.
- No `showDirectoryPicker`-only path; the `<input webkitdirectory>` route must work in
  Chrome, Firefox and Safari.
- Don't change `recorder-processor.js` or the master-tap recorder used by
  `(export :song :realtime)`.
