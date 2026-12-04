# Phase WS7 — Argument Hints & Rhythm Names

> **Automation:** 🤖 auto. Everything here is editor UI built from data that already
> exists. Unit tests on the signature parser and the rhythm table plus Playwright checks
> on the tooltip DOM cover it end to end, and no listen check is needed (markers are
> defined at the top of `ROADMAP.md`).

**Milestone:** 2 — Full songs (editor and workspace track, after WS1–WS6)
**Depends on:** QA4 (`builtin_meta.edn` as the single source and the `gen:ai-docs`
generator), SONG3/TEST3 (`e2e/editor.spec.ts` hover tests). All of these are delivered.

## Goal

The hover tooltip only shows a built-in's signature while the mouse is over its name.
While you type `(euclidean ` nothing tells you which argument comes next, and in a live
set nobody reaches for the mouse. WS7 adds an **argument hint**: a small tooltip above
the cursor whenever the cursor sits inside the argument list of a known built-in. It
shows the signature with the current argument highlighted, and when a built-in has
several forms it picks the one that matches the argument count. As a small companion,
hovering `euclidean` with literal numbers names the **traditional rhythm** the
arguments produce (tresillo, cinquillo, …), which turns the most common teaching moment
into one glance.

```lisp
;; Before: typing this shows nothing until you hover the name with the mouse.
(euclidean 5 8 |

;; After: a hint above the cursor:
;;   (euclidean k n val rot)          ← "val" highlighted (3rd argument)
;; and hovering `euclidean` in (euclidean 3 8 :bd) adds the line
;;   3 in 8 — tresillo (Cuba, West Africa)
```

## Background

- **`app/src/repulse/content/builtin_meta.edn`** is the single source of built-in names
  (Rule 3). It has 436 `:signature` strings, and their format is free-form:
  - Single forms: `"(jux f pat)"`.
  - Alternatives joined by ` or ` (78 entries, e.g.
    `"(euclidean k n val) or (euclidean k n val rot)"`, `"(hpq q pat) or (hpq q)"`) or by
    ` / ` (`export`).
  - Optional groups in brackets (`"(export :song [:tail secs] [:realtime])"`), keyword
    option pairs (`"(fx :eq [:low dB] [:low-freq Hz] …)"`), variadics `...` or `…`
    (`"(seq val ...)"`, `"(song (section …) … [:end :stop|:loop])"`) and value
    alternatives `a|b`.
  - Signals and variables are bare names (`"sine"`, `"time"`). They get no hint.
- **`scripts/gen_builtins.mjs`** (`npm run gen:ai-docs`) turns the `.edn` into
  `app/src/repulse/lisp-lang/builtins.generated.js` (`DOCS`: name →
  `{signature, description, example}`, plus the completion list), the grammar's
  `BuiltinName` region and `docs/ai/builtins.json`. `check:ai-docs` fails CI on drift.
- **`app/src/repulse/lisp-lang/hover.js`** is a CodeMirror `hoverTooltip`. `wordAt`
  walks the Lezer tree (`syntaxTree`, nodes `List`, `BuiltinName`, `Symbol`, `Keyword`)
  and has an `(fx :effect …)` special case. The tooltip DOM uses the classes
  `repulse-hover-doc` / `-sig` / `-desc` / `-example`.
- **`app/src/repulse/lisp-lang/index.js`** builds `lispLanguage` (a `LanguageSupport`)
  with `insertHelper`, `lispHoverTooltip` and `autocompletion` (three sources). New
  editor extensions go into this array.
- **`e2e/editor.spec.ts`** (TEST3) already tests completion and hover on the full app
  page (E1, E2, …). Its helpers for typing into the editor and finding a tooltip are the
  model for the new tests.

## Design decisions (settled here)

- **D1: parse signatures at generation time, not in the browser.**
  - `gen_builtins.mjs` parses every `:signature` into `ARGS`: name → list of forms. Each
    form is a list of params `{name, optional, rest, keyword}`.
  - `ARGS` is exported from `builtins.generated.js` next to `DOCS`.
  - A signature that does not parse produces no `ARGS` entry, so there is no hint for
    that name and nothing breaks. The generator prints the list of unparsed names.
  - A unit test requires that every `:type "function"` built-in whose signature starts
    with `(` parses, except an explicit allow-list kept in the test with a reason per
    entry.
  - No new `.edn` key is introduced. The signature strings stay the one source.
- **D2: grammar of the signature parser.**
  - Split forms on ` or ` and ` / ` at depth 0. A form is `(name param*)`.
  - A param is one of:
    - a symbol (`pat`);
    - a `[ … ]` group, where every param inside is optional;
    - a keyword literal (`:song`, `:tail`), which is fixed text matched literally;
    - `...` or `…`, which marks the preceding param as `rest`;
    - an alternative `a|b`, shown as written and counting as one param;
    - a nested `( … )` such as `(section …)`, shown as written and counting as one param.
- **D3: which form and which param to highlight.**
  - The hint is for the innermost `List` around the cursor whose first child is a
    `BuiltinName` with an `ARGS` entry. The argument index is the number of complete
    children after the head and before the cursor.
  - Form choice:
    - Take the first form whose leading keyword literals match the keywords typed so far
      (`(export :song |` picks the `:song` form).
    - Among those, take the shortest form that can hold `index + 1` arguments.
    - Otherwise take the longest form.
  - Inside a form:
    - Positional params count left to right, and a `rest` param absorbs every further
      argument.
    - Keyword option pairs (`[:tail secs]`): if the previous argument is a keyword that
      names an option, highlight that option's value param. If the cursor is at a
      position where an option keyword could go, highlight nothing in particular and
      show the form.
- **D4: when the hint shows and hides.**
  - It shows when the selection is a single cursor inside such a list, after the head and
    a space, and the editor has focus.
  - It hides when the cursor leaves the list, on `Escape` (until the cursor next enters a
    different list), and while a selection is non-empty.
  - It renders **above** the cursor line, so it never covers the completion popup, which
    opens below.
  - It updates on every cursor move without delay. Hover tooltips keep their current
    behaviour.
  - It is implemented as a `StateField` providing `showTooltip`, the standard CM6
    cursor-tooltip pattern. It is not a second `hoverTooltip`.
- **D5: rhythm names are a small curated table, shown only on hover.**
  - The table lives in `app/src/repulse/lisp-lang/rhythm-names.js` as
    `[k, n, rot, name, origin]`. It contains only entries from Toussaint, *The Euclidean
    Algorithm Generates Traditional Musical Rhythms* (2005), Table/Section 3: E(2,3),
    E(2,5), E(3,4), E(3,5), E(3,7), E(3,8) tresillo, E(4,7), E(4,9), E(4,11), E(5,6),
    E(5,7), E(5,8) cinquillo, E(5,9), E(5,11), E(5,12), E(5,16), E(7,8), E(7,12),
    E(7,16), E(9,16), E(11,24), E(13,24).
  - The implementer copies the names and origins from the paper. Nothing is invented: an
    entry the paper does not name is left out.
  - Hovering `euclidean` whose `k` and `n` (and `rot`, if given) are integer literals
    appends one line to the tooltip: `3 in 8 — tresillo (Cuba, West Africa)`. A non-zero
    rotation matches only an entry with the same rotation. Otherwise it shows
    `rotation 2 of …` when the unrotated pattern is named.
  - A `struct` whose first argument is a string literal of `t`/`1` and `~`/`0`/`f` steps
    gets the same line when the step string equals E(k,n) or one of its rotations.
  - Non-literal arguments (patterns, mini-notation alternation) get no line.

## Implementation

1. **Signature parser** in `scripts/gen_builtins.mjs`:
   - `parseSignature(sig) → forms | null` (D2) and the `ARGS` export in
     `builtins.generated.js`.
   - Print `unparsed signatures: …` with the count.
   - Run `npm run gen:ai-docs` and commit the regenerated files (Rule 3).
2. **Pure helpers** in `app/src/repulse/lisp-lang/arg-hint-core.js`:
   - `chooseForm(forms, typedArgs)` and `activeParam(form, typedArgs, index)` (D3).
   - `typedArgs` is a small array of `{kind: "keyword"|"other", text}`, so the helpers
     never see the Lezer tree.
3. **Extension** `app/src/repulse/lisp-lang/arg-hint.js`:
   - A `StateField` computes `{pos, name, form, active}` from `syntaxTree(state)` and the
     main selection (D4), and provides `showTooltip`.
   - A keymap handles `Escape`.
   - The DOM uses `repulse-arg-hint`, plus `repulse-arg-hint-active` on the highlighted
     param.
   - Add it to the array in `index.js`.
   - Style it in the editor CSS next to `.repulse-hover-doc`, in the same tokens and in
     both themes.
4. **Rhythm names**:
   - `rhythm-names.js` holds the table and `rhythmName(k, n, rot)`.
   - It also has `rhythmFromSteps(str)`, which normalises a step string, computes k and n
     and compares it with `bjorklund(k, n)` and its rotations. `bjorklund` is a JS port
     of the same algorithm as `repulse.core`'s Euclidean. The test pins it to the core
     results for every table entry.
   - `hover.js`: when the hovered word is `euclidean` or `struct`, read the literal
     arguments of the enclosing `List` and append the `.repulse-hover-rhythm` line.
5. **Tests**
   - **Node unit tests**, run under `npm run test`, either through a small
     `node --test scripts/*.test.mjs` step or the existing CLJS runner via a JS test
     namespace. Use whichever fits `package.json`'s `test` script; do not add a framework.
     - `parseSignature` over the real `.edn`: all function signatures parse except the
       allow-list.
     - `chooseForm` / `activeParam` cases for `euclidean`, `hpq`, `seq` (rest),
       `export :song` (keyword form and option value), `fx :eq` and `automate`.
     - `rhythmName` / `rhythmFromSteps` for every table entry, plus the rotations and
       the misses.
   - **Playwright**, new tests in `e2e/editor.spec.ts`:
     - Typing `(euclidean 5 8 ` shows `.repulse-arg-hint` with `val` active.
     - Typing `:bd ` moves the highlight to `rot`.
     - `(hpq 0.5 ` picks the two-argument form after the second argument.
     - `Escape` hides the hint.
     - Moving the cursor out of the list hides it.
     - The completion popup and the hint are both visible and do not overlap (compare
       their bounding boxes).
     - Hovering `euclidean` in `(euclidean 3 8 :bd)` shows `tresillo`.
     - `(euclidean 3 8 :bd 1)` shows `rotation 1 of` unless the paper names that
       rotation.
     - `(struct "t ~ ~ t ~ ~ t ~" (pure :hh))` shows `tresillo`.
     - `(euclidean 4 8 :bd)` shows no rhythm line, because the paper does not name it.
6. **Docs**:
   - `docs/USAGE.md` editor section: a paragraph on argument hints (Escape hides them),
     and a short paragraph on rhythm names with the `struct` case.
   - In `docs/FUTURE-FEATURES.md`'s "Removed — delivered or scheduled" table, change
     the "Signature hints, rhythm-name hover" row from "WS7, planned" to "WS7, delivered".

## Files to change

| File | Change |
|---|---|
| `scripts/gen_builtins.mjs` | `parseSignature`, `ARGS` export, unparsed report |
| `app/src/repulse/lisp-lang/builtins.generated.js` | regenerated (`npm run gen:ai-docs`) |
| `app/src/repulse/lisp-lang/arg-hint-core.js` | new, pure form and param choice |
| `app/src/repulse/lisp-lang/arg-hint.js` | new, `StateField` + `showTooltip` + Escape keymap |
| `app/src/repulse/lisp-lang/rhythm-names.js` | new, curated table, `rhythmName`, `rhythmFromSteps`, `bjorklund` |
| `app/src/repulse/lisp-lang/hover.js` | rhythm line for `euclidean` / `struct` |
| `app/src/repulse/lisp-lang/index.js` | add the arg-hint extension |
| editor CSS (`app/public/css/…`, where `.repulse-hover-doc` is styled) | `.repulse-arg-hint`, active param, rhythm line |
| `scripts/*.test.mjs` or a JS test namespace + `package.json` `test` | unit tests (see step 5) |
| `e2e/editor.spec.ts` | arg-hint and rhythm-name tests |
| `docs/USAGE.md`, `docs/FUTURE-FEATURES.md`, `ROADMAP.md` | docs, delivered |

## Definition of done

- [ ] `npm run gen:ai-docs` emits `ARGS`, and every `:type "function"` built-in with a
      `(`-signature parses except the allow-list in the test (each entry with a reason).
- [ ] Typing `(euclidean 5 8 ` shows `(euclidean k n val rot)` above the cursor with
      `val` highlighted. After `:bd ` the highlight is on `rot`.
- [ ] `(hpq 0.5 ` shows the `(hpq q pat)` form. `(seq :bd :sd :hh ` keeps `val`
      highlighted (rest param).
- [ ] `(export :song :tail ` highlights `secs` in the `:song` form.
- [ ] Nested lists: in `(fast 2 (euclidean 3 8 ` the hint is for `euclidean`, and after
      the closing `)` it is for `fast` with `pat` highlighted.
- [ ] `Escape` hides the hint. Leaving the list or selecting text hides it too.
- [ ] Completion popup and hint never overlap (Playwright bounding-box check).
- [ ] Hovering `euclidean` in `(euclidean 3 8 :bd)` adds `3 in 8 — tresillo …`, and
      `(euclidean 5 8 :bd)` adds `cinquillo`.
- [ ] `(struct "t ~ ~ t ~ ~ t ~" (pure :hh))` hover on `struct` shows `tresillo`.
      `(euclidean 4 8 :bd)` shows no rhythm line.
- [ ] Every rhythm-table entry is cross-checked in a test against the Björklund output of
      `repulse.core`.
- [ ] No change to evaluation or audio. `npm run test:all` and `npx shadow-cljs compile
      app` pass, and `check:ai-docs` is clean.
- [ ] `docs/USAGE.md` documents argument hints and rhythm names.
- [ ] The PR description ends with a test protocol (CLAUDE.md Rule 5)

## What NOT to do

- No hints for user `def`/`defn` functions in this phase. Their arity would need the
  evaluator's environment; that is a possible follow-up.
- No new `.edn` key and no hand-edited `builtins.generated.js` (Rule 3). If a signature
  string is too irregular to parse, fix the string in the `.edn`, not the parser.
- No music-theory analysis beyond the curated table: no key detection, no scale-degree
  labels, no "why it grooves" text (backlog in `docs/FUTURE-FEATURES.md`).
- Do not change the existing hover behaviour or its classes; the rhythm line is an
  addition.
