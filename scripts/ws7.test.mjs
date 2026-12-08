// Phase WS7 unit tests: signature parser, form / parameter choice, rhythm names.
// Run by `npm test` through `node --test scripts/*.test.mjs`.
import test from "node:test";
import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import { parseSignature } from "./signature-parser.mjs";
import { chooseForm, activeParam, formText } from "../app/src/repulse/lisp-lang/arg-hint-core.js";
import { ARGS } from "../app/src/repulse/lisp-lang/builtins.generated.js";
import {
  RHYTHMS, PAPER_PATTERNS, bjorklund, rotateLeft, rhythmName, rhythmFromSteps,
} from "../app/src/repulse/lisp-lang/rhythm-names.js";

const builtins = JSON.parse(readFileSync(new URL("../docs/ai/builtins.json", import.meta.url), "utf8"));
const meta = readFileSync(new URL("../app/src/repulse/content/builtin_meta.edn", import.meta.url), "utf8");

// Function built-ins whose "(…)" signature is not a plain list of forms; they get no hint.
const UNPARSED_ALLOW = {
  "midi-export": "the signature carries a prose tail (\"— optionally followed by :drum-map …\")",
};

const kw = (text) => ({ kind: "keyword", text });
const ot = (text = "x") => ({ kind: "other", text });
const hint = (name, typed) => {
  const form = chooseForm(ARGS[name], typed);
  const a = activeParam(form, typed);
  return { text: formText(form), active: a >= 0 ? form.params[a].name : null };
};

test("every function builtin with a ( signature parses, except the allow-list", () => {
  const typeOf = {};
  for (const m of meta.matchAll(/^ (?::([^\s{]+)|"((?:[^"\\]|\\.)+)")\s+\{:type "(\w+)"/gm)) typeOf[m[1] ?? m[2]] = m[3];
  let checked = 0;
  for (const [name, e] of Object.entries(builtins)) {
    if (typeOf[name] !== "function" || !e.signature.startsWith("(")) continue;
    checked++;
    if (name in UNPARSED_ALLOW) {
      assert.equal(parseSignature(e.signature), null, `${name} is allow-listed but parses; remove it`);
    } else {
      assert.ok(parseSignature(e.signature), `signature of ${name} does not parse: ${e.signature}`);
    }
  }
  assert.ok(checked > 300);
});

test("parseSignature: forms, optional groups, options, rest, alternatives", () => {
  const f = parseSignature("(export :song [:tail secs] [:realtime])")[0];
  assert.equal(f.head, "export");
  assert.deepEqual(f.params.map((p) => p.name), [":song", ":tail", "secs", ":realtime"]);
  assert.ok(f.params[1].option && f.params[2].value && f.params[3].option);
  assert.equal(parseSignature("(seq val ...)")[0].params[0].rest, true);
  assert.equal(parseSignature("(seq val …)")[0].params[0].rest, true);
  assert.equal(parseSignature("(a x) or (a x y)").length, 2);
  assert.equal(parseSignature("(scope pat) (scope opts pat)").length, 2);
  assert.equal(parseSignature("(automate :track|:all :param curve)")[0].params[0].name, ":track|:all");
  assert.equal(parseSignature("(song (section …) … [:end :stop|:loop])")[0].params[0].name, "(section …)");
  assert.equal(parseSignature("sine"), null);
  assert.equal(parseSignature("(a b"), null);
});

test("ARGS keeps only forms headed by the builtin itself", () => {
  assert.equal(ARGS.western, undefined); // (synth :western)
  assert.ok(ARGS.euclidean && ARGS.euclidean.length === 2);
  assert.equal(ARGS.sine, undefined);
});

test("euclidean: val, then rot", () => {
  assert.deepEqual(hint("euclidean", []), { text: "(euclidean k n val)", active: "k" });
  assert.deepEqual(hint("euclidean", [ot(), ot()]), { text: "(euclidean k n val)", active: "val" });
  assert.deepEqual(hint("euclidean", [ot(), ot(), kw(":bd")]), { text: "(euclidean k n val rot)", active: "rot" });
});

test("hpq: the two-argument form after the first argument", () => {
  assert.deepEqual(hint("hpq", []), { text: "(hpq q)", active: "q" });
  assert.deepEqual(hint("hpq", [ot("0.5")]), { text: "(hpq q pat)", active: "pat" });
});

test("seq: the rest param stays highlighted", () => {
  for (let n = 0; n < 5; n++) {
    assert.deepEqual(hint("seq", Array.from({ length: n }, () => kw(":bd"))), { text: "(seq val ...)", active: "val" });
  }
});

test("export :song picks the keyword form and highlights option values", () => {
  const t = hint("export", [kw(":song")]);
  assert.equal(t.text, "(export :song [:tail secs] [:realtime] [:from a] [:to b])");
  assert.equal(t.active, null);
  assert.deepEqual(hint("export", [kw(":song"), kw(":tail")]).active, "secs");
  // SMP1: the loop-region options highlight their values too
  assert.deepEqual(hint("export", [kw(":song"), kw(":from")]).active, "a");
  assert.deepEqual(hint("export", [kw(":song"), kw(":to")]).active, "b");
  assert.equal(hint("export", [kw(":song"), kw(":tail"), ot("2")]).active, null);
  assert.ok(hint("export", [kw(":track")]).text.startsWith("(export :track"));
  assert.equal(hint("export", []).text, "(export [n])");
});

test("fx :eq (option pairs) and automate", () => {
  const eq = parseSignature(builtins.eq.signature);
  const at = (typed) => {
    const form = chooseForm(eq, typed);
    const a = activeParam(form, typed);
    return a >= 0 ? form.params[a].name : null;
  };
  assert.equal(at([]), ":eq");
  assert.equal(at([kw(":eq")]), null); // an option keyword goes here
  assert.equal(at([kw(":eq"), kw(":low")]), "dB");
  assert.equal(at([kw(":eq"), kw(":low"), ot("3")]), null);
  assert.equal(at([kw(":eq"), kw(":low"), ot("3"), kw(":mid-freq")]), "Hz");
  assert.equal(at([kw(":eq"), kw(":mid-q")]), "Q");
  assert.equal(hint("automate", []).active, ":track|:all");
  assert.equal(hint("automate", [kw(":track"), kw(":gain")]).active, "curve");
  assert.equal(hint("automate", [kw(":track"), kw(":gain"), ot("c")]).active, ":bars [a b]");
});

test("rhythm table: every row matches the paper pattern and has a name", () => {
  assert.equal(RHYTHMS.length, 22);
  for (const [k, n, rot, name, origin] of RHYTHMS) {
    const paper = [...PAPER_PATTERNS[`${k},${n}`]].map((c) => c === "x");
    assert.equal(paper.length, n);
    assert.equal(paper.filter(Boolean).length, k);
    assert.deepEqual(rotateLeft(bjorklund(k, n), rot), paper, `E(${k},${n})`);
    assert.ok(name && origin);
  }
});

test("rhythmName: names, rotations, misses", () => {
  assert.equal(rhythmName(3, 8), "3 in 8 — tresillo (Cuba, West Africa)");
  assert.equal(rhythmName(5, 8, 0), "5 in 8 — cinquillo (Cuba)");
  assert.equal(rhythmName(3, 8, 1), "rotation 1 of 3 in 8 — tresillo (Cuba, West Africa)");
  assert.equal(rhythmName(3, 8, 9), rhythmName(3, 8, 1));
  assert.equal(rhythmName(4, 8), null);
  assert.equal(rhythmName(0, 8), null);
  assert.equal(rhythmName(3, 0), null);
  assert.equal(rhythmName(3.5, 8), null);
  for (const [k, n, , name] of RHYTHMS) assert.match(rhythmName(k, n), new RegExp(`^${k} in ${n} — ${name.replace(/[()]/g, "\\$&")}`));
});

test("rhythmFromSteps: struct step strings", () => {
  assert.equal(rhythmFromSteps("t ~ ~ t ~ ~ t ~"), "3 in 8 — tresillo (Cuba, West Africa)");
  assert.equal(rhythmFromSteps("1 0 0 1 0 0 1 0"), "3 in 8 — tresillo (Cuba, West Africa)");
  assert.equal(rhythmFromSteps("~ t ~ ~ t ~ ~ t"), "rotation 7 of 3 in 8 — tresillo (Cuba, West Africa)");
  assert.equal(rhythmFromSteps("t ~ t t ~ t t ~"), "5 in 8 — cinquillo (Cuba)");
  assert.equal(rhythmFromSteps("t ~ t ~ t ~ t ~"), null); // 4 in 8
  assert.equal(rhythmFromSteps("t ~ x"), null);
  assert.equal(rhythmFromSteps(""), null);
  for (const [k, n, , name] of RHYTHMS) {
    const s = bjorklund(k, n).map((b) => (b ? "t" : "~")).join(" ");
    assert.ok(rhythmFromSteps(s).includes(name), `E(${k},${n})`);
  }
});
