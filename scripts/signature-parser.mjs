/**
 * signature-parser.mjs — parse the free-form :signature strings of builtin_meta.edn into
 * argument lists for the editor's argument hint (Phase WS7, spec D1/D2).
 *
 * parseSignature(sig) → [{ head, params }] | null
 *   params[i] = { name, optional, rest, keyword, value, open, close }
 *     name     text shown for the param ("val", ":tail", "(section …)", "a|b")
 *     optional inside a [ … ] group
 *     rest     followed by "..." / "…": absorbs every further argument
 *     keyword  a fixed keyword literal (":song", ":tail")
 *     option   keyword that opens a keyword option pair/flag ([:tail secs], [:realtime])
 *     value    value of the keyword option right before it ([:tail secs] → secs)
 *     open     number of "[" printed before the param, close the number of "]" after it
 *   null when the string is not a sequence of (head …) forms joined by " or " / " / ".
 */

const REST = /^(\.\.\.|…)$/;
const KEYWORD = /^:[^\s|\[\]()]+$/;

/** Split `s` into whitespace separated tokens, keeping (…) and […] groups whole. */
function tokenize(s) {
  const toks = [];
  let i = 0;
  while (i < s.length) {
    if (/\s/.test(s[i])) { i++; continue; }
    let depth = 0, j = i;
    for (; j < s.length; j++) {
      const c = s[j];
      if (c === "(" || c === "[") depth++;
      else if (c === ")" || c === "]") { depth--; if (depth < 0) return null; }
      else if (/\s/.test(c) && depth === 0) break;
    }
    if (depth !== 0) return null;
    toks.push(s.slice(i, j));
    i = j;
  }
  return toks;
}

/** Split the whole signature into top-level "(…)" groups separated by "or", "/" or nothing. */
function splitForms(sig) {
  const toks = tokenize(sig.trim());
  if (!toks || toks.length === 0) return null;
  const forms = [];
  let expectForm = true;
  for (const t of toks) {
    // forms may also simply follow each other: "(scope pat) (scope opts pat)"
    if (!expectForm && t.startsWith("(") && t.endsWith(")")) expectForm = true;
    if (expectForm) {
      if (!(t.startsWith("(") && t.endsWith(")"))) return null;
      forms.push(t.slice(1, -1));
      expectForm = false;
    } else if (t === "or" || t === "/") {
      expectForm = true;
    } else {
      return null;
    }
  }
  return expectForm ? null : forms;
}

function parseForm(inner) {
  const toks = tokenize(inner);
  if (!toks || toks.length === 0) return null;
  const head = toks[0];
  if (head.startsWith("(") || head.startsWith("[") || head.startsWith(":")) return null;
  const params = [];
  const attachRest = () => { if (params.length) params[params.length - 1].rest = true; };
  for (const t of toks.slice(1)) {
    if (REST.test(t)) { attachRest(); continue; }
    if (t.startsWith("[") && t.endsWith("]")) {
      const body = t.slice(1, -1).trim();
      const inner2 = tokenize(body);
      if (!inner2 || inner2.length === 0) return null;
      const complex = inner2.some((x) => x === "|" || /[\[\]()]/.test(x));
      if (complex) {
        // [[pat cycles] ...], [n | :tail secs]: one optional param shown as written
        params.push({ name: body, optional: true, rest: false, keyword: false, option: false, value: false, open: 1, close: 1 });
        continue;
      }
      const isOption = KEYWORD.test(inner2[0]);
      const start = params.length;
      inner2.forEach((x, k) => {
        if (REST.test(x)) { if (params.length > start) params[params.length - 1].rest = true; return; }
        const first = k === 0;
        params.push({
          name: x, optional: true, rest: false,
          keyword: first && isOption, option: first && isOption, value: isOption && !first,
          open: 0, close: 0,
        });
      });
      if (params.length === start) return null;
      params[start].open = 1;
      params[params.length - 1].close = 1;
      continue;
    }
    if (t.startsWith("[") || t.endsWith("]") || /[\[\]]/.test(t)) return null;
    params.push({
      name: t, optional: false, rest: false,
      keyword: KEYWORD.test(t), option: false, value: false, open: 0, close: 0,
    });
  }
  return { head, params };
}

export function parseSignature(sig) {
  if (typeof sig !== "string") return null;
  const forms = splitForms(sig);
  if (!forms) return null;
  const out = [];
  for (const f of forms) {
    const p = parseForm(f);
    if (!p) return null;
    out.push(p);
  }
  return out;
}
