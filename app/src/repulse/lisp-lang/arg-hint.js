// arg-hint.js — argument hint tooltip above the cursor (Phase WS7).
//
// While the cursor is inside the argument list of a built-in, show its signature with the
// current argument highlighted. The signatures come from ARGS (builtins.generated.js,
// parsed from builtin_meta.edn); form and parameter choice live in arg-hint-core.js.
// A StateField provides `showTooltip` (the CM6 cursor-tooltip pattern), so the hint follows
// every cursor move without delay. It renders above the line; completions open below.
import { StateEffect, StateField } from "@codemirror/state";
import { EditorView, keymap, showTooltip } from "@codemirror/view";
import { syntaxTree } from "@codemirror/language";
import { ARGS } from "./builtins.generated.js";
import { chooseForm, activeParam } from "./arg-hint-core.js";

const dismissHint = StateEffect.define(); // Escape
const setFocus = StateEffect.define();    // editor focus changed

/** Innermost List around `pos` (cursor strictly inside its parens), or null. */
function listAround(state, pos) {
  const tree = syntaxTree(state);
  for (let n = tree.resolveInner(pos, -1); n; n = n.parent) {
    if (n.name === "String" || n.name === "LineComment") return null;
    if (n.name !== "List") continue;
    const closed = n.lastChild && n.lastChild.name === "CloseParen";
    if (pos > n.from && (closed ? pos < n.to : pos <= n.to)) return n;
  }
  return null;
}

/** { from, name, forms, typedArgs } for the cursor, or null when no hint applies. */
export function hintInfo(state) {
  const sel = state.selection.main;
  if (!sel.empty) return null;
  const pos = sel.head;
  const list = listAround(state, pos);
  if (!list) return null;
  const kids = [];
  for (let c = list.firstChild; c; c = c.nextSibling) {
    if (c.name === "OpenParen" || c.name === "CloseParen" || c.name === "LineComment" || c.type.isError) continue;
    kids.push(c);
  }
  const head = kids[0];
  if (!head || head.name !== "BuiltinName" || head.to >= pos) return null;
  const name = state.sliceDoc(head.from, head.to);
  const forms = ARGS[name];
  if (!forms) return null;
  // Complete arguments end before the cursor; the one touching it is still being typed.
  const typedArgs = kids.slice(1).filter((c) => c.to < pos).map((c) => ({
    kind: c.name === "Keyword" ? "keyword" : "other",
    text: state.sliceDoc(c.from, c.to),
  }));
  return { from: list.from, name, forms, typedArgs };
}

function buildDom(form, active) {
  const dom = document.createElement("div");
  dom.className = "repulse-arg-hint";
  const add = (text) => dom.appendChild(document.createTextNode(text));
  add("(" + form.head);
  form.params.forEach((q, i) => {
    add(" " + "[".repeat(q.open || 0));
    const span = document.createElement("span");
    span.className = "repulse-arg-hint-param" + (i === active ? " repulse-arg-hint-active" : "");
    span.textContent = q.name;
    dom.appendChild(span);
    add((q.rest ? " ..." : "") + "]".repeat(q.close || 0));
  });
  add(")");
  return dom;
}

function makeTooltip(pos, form, active) {
  return {
    pos,
    above: true,
    strictSide: true,
    arrow: false,
    create: () => ({ dom: buildDom(form, active) }),
  };
}

const argHintField = StateField.define({
  // focused starts true: the focus event may have fired before the field existed; blur hides it
  create: () => ({ tooltip: null, dismissed: null, focused: true }),
  update(value, tr) {
    let { dismissed, focused } = value;
    let changed = tr.docChanged || tr.selection !== undefined;
    for (const e of tr.effects) {
      if (e.is(setFocus)) { focused = e.value; changed = true; }
      if (e.is(dismissHint)) changed = true;
    }
    if (!changed) return value;
    const info = focused ? hintInfo(tr.state) : null;
    if (tr.effects.some((e) => e.is(dismissHint))) dismissed = info ? info.from : null;
    else if (!info || info.from !== dismissed) dismissed = null; // entered another list
    if (!info || info.from === dismissed) return { tooltip: null, dismissed, focused };
    const form = chooseForm(info.forms, info.typedArgs);
    const active = form ? activeParam(form, info.typedArgs) : -1;
    return { tooltip: form ? makeTooltip(tr.state.selection.main.head, form, active) : null, dismissed, focused };
  },
  provide: (f) => showTooltip.from(f, (v) => v.tooltip),
});

const escapeKeymap = keymap.of([{
  key: "Escape",
  run(view) {
    if (!view.state.field(argHintField).tooltip) return false;
    view.dispatch({ effects: dismissHint.of(null) });
    return true;
  },
}]);

export const argHint = [
  argHintField,
  escapeKeymap,
  EditorView.focusChangeEffect.of((_state, focusing) => setFocus.of(focusing)),
];
