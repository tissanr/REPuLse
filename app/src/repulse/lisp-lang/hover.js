// hover.js — Hover documentation tooltips for REPuLse-Lisp built-ins
import { hoverTooltip } from "@codemirror/view";
import { syntaxTree } from "@codemirror/language";
import { DOCS } from "./builtins.generated.js";
import { rhythmName, rhythmFromSteps } from "./rhythm-names.js";

// Docs (name → { signature, description, example }) are generated from
// app/src/repulse/content/builtin_meta.edn (npm run gen:ai-docs). Do not add names here.

/**
 * Find a BuiltinName or Symbol node at the given position.
 * Returns { from, to, word } or null.
 */
/** Is `node` (a Keyword) the effect name of an (fx …) form, i.e. the argument
 * right after `fx`? Then its hover shows the effect's doc (Phase FX1). */
function isFxEffectKeyword(state, node) {
  const list = node.parent;
  if (!list || list.name !== "List") return false;
  const args = [];
  for (let c = list.firstChild; c; c = c.nextSibling) {
    if (c.name === "OpenParen" || c.name === "CloseParen" || c.name === "LineComment") continue;
    args.push(c);
  }
  return args.length >= 2 &&
    state.sliceDoc(args[0].from, args[0].to) === "fx" &&
    args[1].from === node.from;
}

function wordAt(state, pos, side = 0) {
  const tree = syntaxTree(state);
  // TEST4: resolve towards the hovered side. With side 0 a one-character name
  // (+ - * / < > = ~) is never entered: the pointer always sits on one of its
  // two boundaries, so hovering it showed nothing.
  let node = tree.resolveInner(pos, side);
  if (side !== 0 && !["BuiltinName", "Symbol", "Keyword"].includes(node.name)) {
    node = tree.resolveInner(pos, 0);
  }
  while (node) {
    if (node.name === "Keyword" && isFxEffectKeyword(state, node)) {
      // `:limiter` in (fx :limiter -1) → "limiter"; :dattorro is the reverb alias
      const name = state.sliceDoc(node.from + 1, node.to);
      return { from: node.from, to: node.to, word: name === "dattorro" ? "dattorro-reverb" : name };
    }
    if (node.name === "BuiltinName" || node.name === "Symbol") {
      const word = state.sliceDoc(node.from, node.to);
      return { from: node.from, to: node.to, word };
    }
    if (node.name === "List" || node.name === "Vector" || node.name === "Program") break;
    node = node.parent;
  }
  return null;
}

/**
 * Phase WS7: for a hovered `euclidean` / `struct` whose arguments are literals, the name of
 * the traditional rhythm (rhythm-names.js), else null.
 */
function rhythmLine(state, hit) {
  if (hit.word !== "euclidean" && hit.word !== "struct") return null;
  const node = syntaxTree(state).resolveInner(hit.from, 1);
  const list = node && node.parent;
  if (!list || list.name !== "List") return null;
  const args = [];
  for (let c = list.firstChild; c; c = c.nextSibling) {
    if (c.name === "OpenParen" || c.name === "CloseParen" || c.name === "LineComment" || c.type.isError) continue;
    args.push(c);
  }
  if (args.length < 2 || args[0].from !== node.from) return null;
  const text = (c) => state.sliceDoc(c.from, c.to);
  if (hit.word === "struct") {
    const a = args[1];
    if (a.name !== "String" || text(a).length < 2) return null;
    return rhythmFromSteps(text(a).slice(1, -1));
  }
  const int = (c) => (c && c.name === "Number" && /^-?\d+$/.test(text(c)) ? Number(text(c)) : null);
  const [k, n] = [int(args[1]), int(args[2])];
  if (k === null || n === null) return null;
  let rot = 0;
  if (args[4]) { rot = int(args[4]); if (rot === null) return null; }
  return rhythmName(k, n, rot);
}

/**
 * CM6 hoverTooltip provider for REPuLse-Lisp built-ins.
 */
export const lispHoverTooltip = hoverTooltip((view, pos, side) => {
  const hit = wordAt(view.state, pos, side);
  if (!hit) return null;

  const doc = DOCS[hit.word];
  if (!doc) return null;

  return {
    pos: hit.from,
    end: hit.to,
    above: true,
    create() {
      const container = document.createElement("div");
      container.className = "repulse-hover-doc";

      const sig = document.createElement("div");
      sig.className = "repulse-hover-sig";
      sig.textContent = doc.signature;
      container.appendChild(sig);

      const desc = document.createElement("div");
      desc.className = "repulse-hover-desc";
      desc.textContent = doc.description;
      container.appendChild(desc);

      if (doc.example) {
        const ex = document.createElement("div");
        ex.className = "repulse-hover-example";
        ex.textContent = doc.example;
        container.appendChild(ex);
      }

      const rhythm = rhythmLine(view.state, hit);
      if (rhythm) {
        const line = document.createElement("div");
        line.className = "repulse-hover-rhythm";
        line.textContent = rhythm;
        container.appendChild(line);
      }

      return { dom: container };
    },
  };
});
