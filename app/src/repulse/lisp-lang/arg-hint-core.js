// arg-hint-core.js — pure form / parameter choice for the argument hint (Phase WS7, D3).
// `typedArgs` is an array of { kind: "keyword" | "other", text } for the complete
// arguments between the head and the cursor; no Lezer tree is involved.

const isKeywordLit = (p) => !!p.keyword && !p.option;

/** Positional (non-option) params of a form, as indexes into form.params. */
function positionals(form) {
  const out = [];
  form.params.forEach((p, i) => { if (!p.option && !p.value) out.push(i); });
  return out;
}

/** How many arguments can the form take? Infinity with a rest param or keyword options. */
function capacity(form) {
  if (form.params.some((p) => p.rest || p.option)) return Infinity;
  return positionals(form).length;
}

/** Do the leading keyword literals of the form agree with the keywords typed so far? */
function matchesLeading(form, typedArgs) {
  const pos = positionals(form);
  for (let j = 0; j < Math.min(typedArgs.length, pos.length); j++) {
    const p = form.params[pos[j]];
    if (!isKeywordLit(p)) break; // only a leading run of literals discriminates forms
    const a = typedArgs[j];
    if (a.kind !== "keyword" || a.text !== p.name) return false;
  }
  return true;
}

/**
 * Pick the form to show: the first whose leading keywords match what is typed, then the
 * shortest of those that can hold typedArgs.length + 1 arguments, else the longest form.
 */
export function chooseForm(forms, typedArgs) {
  if (!forms || forms.length === 0) return null;
  const need = typedArgs.length + 1;
  const matching = forms.filter((f) => matchesLeading(f, typedArgs));
  const pool = matching.length ? matching : forms;
  let best = null;
  for (const f of pool) {
    const c = capacity(f);
    if (c >= need && (best === null || c < capacity(best))) best = f;
  }
  if (best) return best;
  let longest = pool[0];
  for (const f of pool) if (f.params.length > longest.params.length) longest = f;
  return longest;
}

/**
 * Index into form.params of the parameter the next argument fills, or -1 when it is at a
 * position where only an option keyword (or nothing) can go.
 */
export function activeParam(form, typedArgs, index = typedArgs.length) {
  const params = form.params;
  const pos = positionals(form);
  let p = 0;
  let pending = -1;
  for (let i = 0; i < index; i++) {
    if (pending >= 0) { pending = -1; continue; } // the value of an option keyword
    const a = typedArgs[i];
    if (a && a.kind === "keyword") {
      const o = params.findIndex((q) => q.option && q.name === a.text);
      if (o >= 0) {
        if (params[o + 1] && params[o + 1].value) pending = o + 1;
        continue;
      }
    }
    if (p < pos.length && !(params[pos[p]].rest)) p++;
  }
  if (pending >= 0) return pending;
  if (p < pos.length) return pos[p];
  return -1;
}

/** Render a form as text: "(euclidean k n val rot)". */
export function formText(form) {
  return "(" + [form.head, ...form.params.map((q) =>
    "[".repeat(q.open || 0) + q.name + (q.rest ? " ..." : "") + "]".repeat(q.close || 0))].join(" ") + ")";
}
