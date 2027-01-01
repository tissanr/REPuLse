#!/usr/bin/env node
// Phase TEST4 B2 — merge the raw V8 coverage files the e2e coverage fixture
// (e2e/helpers/coverage.ts) wrote and report per-namespace coverage.
//
// Usage: node scripts/e2e-coverage-report.mjs [raw-dir] [out-dir]
//   raw-dir  default coverage/e2e/raw
//   out-dir  default coverage/e2e
// Writes <out-dir>/summary.md and <out-dir>/summary.json. No dependencies.
//
// Function coverage: V8 functions with count > 0 / all functions of the script
// (the script's top-level function is not counted; V8 lists a function nested in a
// never-called function only as part of its parent's range). Byte coverage: bytes
// whose innermost function or block range has count > 0 / script length.
//
// Scripts: the app build (/js/cljs-runtime/repulse.*.js) and the TEST1 harness build
// (/test-js/cljs-runtime/repulse.*.js), which runs the same core and lisp code. The
// two builds differ only in gensym numbers (G__18825 vs G__8997), so harness offsets
// are mapped onto the app file by aligning the digit runs of both files; a namespace
// whose files differ in anything else keeps its app-build data only.

import { existsSync, mkdirSync, readdirSync, readFileSync, writeFileSync } from 'node:fs';
import { join } from 'node:path';

const rawDir = process.argv[2] ?? join('coverage', 'e2e', 'raw');
const outDir = process.argv[3] ?? join('coverage', 'e2e');

const NS_RE = /\/(test-js|js)\/cljs-runtime\/(repulse\.[^/?#]+)\.js(?:[?#].*)?$/;
const BUILD_DIR = { js: join('app', 'public', 'js', 'cljs-runtime'), 'test-js': join('app', 'public', 'test-js', 'cljs-runtime') };
const DROP = (ns) => /_test$/.test(ns) || ns === 'repulse.test_api' || ns === 'repulse.test_runner';

/** repulse$ui$inspector$render_row → repulse.ui.inspector/render-row */
export function demunge(fn, ns) {
  const nsMunged = ns.replace(/\./g, '$');
  const munged = fn.replace(/\./g, '$');
  let name = munged.startsWith(nsMunged + '$') ? munged.slice(nsMunged.length + 1) : munged;
  name = name
    .replace(/_QMARK_/g, '?').replace(/_BANG_/g, '!').replace(/_GT_/g, '>')
    .replace(/_LT_/g, '<').replace(/_EQ_/g, '=').replace(/_STAR_/g, '*')
    .replace(/_PLUS_/g, '+').replace(/_SLASH_/g, '/').replace(/_SHARP_/g, '#')
    .replace(/_PERCENT_/g, '%').replace(/_AMPERSAND_/g, '&').replace(/_SINGLEQUOTE_/g, "'")
    .replace(/_COLON_/g, ':').replace(/__\d+$/, '')
    .replace(/_/g, '-').replace(/\$/g, '.');
  const nsName = ns.replace(/_/g, '-');
  return `${nsName}/${name}`;
}

function nsOf(url) {
  const m = NS_RE.exec(url);
  return m ? { build: m[1], ns: m[2] } : null;
}

/** harness offset → app offset for one namespace, or null when the files differ
 *  in more than their digit runs (or one is missing). */
const mappers = new Map();
function harnessMapper(ns) {
  if (mappers.has(ns)) return mappers.get(ns);
  let mapper = null;
  const a = join(BUILD_DIR.js, `${ns}.js`);
  const h = join(BUILD_DIR['test-js'], `${ns}.js`);
  if (existsSync(a) && existsSync(h)) {
    const pa = readFileSync(a, 'utf8').match(/\d+|\D+/g) ?? [];
    const ph = readFileSync(h, 'utf8').match(/\d+|\D+/g) ?? [];
    const same = pa.length === ph.length &&
      pa.every((x, i) => (/^\d/.test(x) ? /^\d/.test(ph[i]) : x === ph[i]));
    if (same) {
      const sa = [];
      const sh = [];
      let oa = 0;
      let oh = 0;
      for (let i = 0; i < pa.length; i++) {
        sa.push(oa);
        sh.push(oh);
        oa += pa[i].length;
        oh += ph[i].length;
      }
      mapper = (o) => {
        if (o >= oh) return oa + (o - oh); // the appended sourceURL comment
        let lo = 0;
        let hi = sh.length - 1;
        while (lo < hi) {
          const mid = (lo + hi + 1) >> 1;
          if (sh[mid] <= o) lo = mid; else hi = mid - 1;
        }
        return sa[lo] + Math.min(o - sh[lo], pa[lo].length);
      };
    }
  }
  mappers.set(ns, mapper);
  return mapper;
}

/** Functions are keyed by their range (in app-build offsets), so the same function
 *  from several raw files (one per test, either build) merges into one entry. */
function key(f) {
  const r = f.ranges[0];
  return `${r.startOffset}-${r.endOffset}`;
}

const skippedHarness = new Set();

function load() {
  if (!existsSync(rawDir)) {
    console.error(`no raw coverage in ${rawDir} — run with REPULSE_E2E_COVERAGE=1 first`);
    process.exit(1);
  }
  const files = readdirSync(rawDir).filter((f) => f.endsWith('.json'));
  const scripts = new Map(); // ns → {length, fns: Map(key → {name, count}), blocks: Map(range → count)}
  for (const file of files) {
    let entries;
    try {
      entries = JSON.parse(readFileSync(join(rawDir, file), 'utf8'));
    } catch {
      continue; // a test killed mid-write
    }
    for (const e0 of entries) {
      const where = nsOf(e0.url);
      if (!where || DROP(where.ns)) continue;
      const { ns } = where;
      let e = e0;
      if (where.build === 'test-js') {
        const map = harnessMapper(ns);
        if (!map) { skippedHarness.add(ns); continue; }
        e = {
          length: map(e0.length),
          functions: e0.functions.map((f) => ({
            functionName: f.functionName,
            ranges: f.ranges.map((r) => ({ startOffset: map(r.startOffset), endOffset: map(r.endOffset), count: r.count })),
          })),
        };
      }
      let s = scripts.get(ns);
      if (!s) {
        s = { length: e.length, fns: new Map(), ranges: new Map() };
        scripts.set(ns, s);
      }
      s.length = Math.max(s.length, e.length);
      for (const f of e.functions) {
        const r0 = f.ranges[0];
        const isTop = r0.startOffset === 0 && f.functionName === '';
        if (!isTop) {
          const k = key(f);
          const prev = s.fns.get(k);
          // the app build's name wins: harness gensyms (G__9958) differ from the app's
          const name = prev && (where.build === 'test-js' || !f.functionName) ? prev.name : f.functionName;
          s.fns.set(k, { name: name || prev?.name || '', start: r0.startOffset, count: (prev?.count ?? 0) + r0.count });
        }
        for (const r of f.ranges) {
          const rk = `${r.startOffset}-${r.endOffset}`;
          s.ranges.set(rk, (s.ranges.get(rk) ?? 0) + r.count);
        }
      }
    }
  }
  return { files: files.length, scripts };
}

/** Bytes whose innermost enclosing range has count > 0 (V8 block-coverage semantics). */
function coveredBytes(length, ranges) {
  const list = [...ranges].map(([k, count]) => {
    const [a, b] = k.split('-').map(Number);
    return { a, b: Math.min(b, length), count };
  });
  // outer ranges first; inner ranges overwrite
  list.sort((x, y) => (y.b - y.a) - (x.b - x.a));
  const cov = new Uint8Array(length);
  for (const { a, b, count } of list) cov.fill(count > 0 ? 1 : 0, a, b);
  let n = 0;
  for (let i = 0; i < length; i++) n += cov[i];
  return n;
}

function pct(a, b) {
  return b === 0 ? 100 : Math.round((1000 * a) / b) / 10;
}

const { files, scripts } = load();
const rows = [];
let fnAll = 0;
let fnHit = 0;
let bytesAll = 0;
let bytesHit = 0;
/** Boilerplate the compiler generates for defrecord / deftype / reify: the
 *  cljs.core protocol methods of a record (IHash, ILookup, IPrintWithWriter, …),
 *  getBasis, the printer constructors, the map->X / ->X factories and a reify's
 *  type constructor. It is not code anyone wrote, so it is not counted. A
 *  reify's or record's own protocol methods (e.g. HistoryStorage/-load) are. */
const GENERATED = /\.prototype\.cljs\$core\$|\.prototype\.cljs\.core\.|\.getBasis$|\.cljs\$lang\$ctorPr|\.cljs\.lang\.ctorPr|(?:^|\$)map__GT_[A-Z]|(?:^|\$)__GT_(?:[A-Z]|t_)|[.$]dyn[_$]\d+$|(?:^|\.)t_repulse\$[\w$]*\d+$/;

const ARITY = /^(.+)\.cljs\$(?:core\$IFn\$_invoke\$arity\$\w+|lang\$applyTo)$/;

/** CLJS functions of one namespace. An anonymous V8 function gets the name of the
 *  property it is assigned to (`a.b.f.cljs$core$IFn$_invoke$arity$2 = (function …`),
 *  read from the app-build file. A multi-arity or variadic CLJS function compiles to a
 *  dispatcher plus one JS function per arity, and direct calls skip the dispatcher:
 *  the group counts as one function, called when any member was called. */
function cljsFunctions(ns, fns) {
  const file = join(BUILD_DIR.js, `${ns}.js`);
  const src = existsSync(file) ? readFileSync(file, 'utf8') : '';
  const named = fns.map((f) => {
    if (f.name || !src) return f;
    const m = /([\w$.]+)\s*=\s*\(?\s*$/.exec(src.slice(Math.max(0, f.start - 200), f.start));
    return m ? { ...f, name: m[1] } : f;
  });
  // `a.b.f.cljs$core$IFn$_invoke$arity$2 = (function …` (a named multi-arity fn) and
  // `var G__123__2 = (function …` (an anonymous one, e.g. a built-in in a map)
  const names = new Set(named.map((f) => f.name));
  const baseOf = (f) => {
    const m = ARITY.exec(f.name);
    if (m) return m[1].replace(/\./g, '$');
    const g = /^(.+?)__(?:\d+|delegate)$/.exec(f.name);
    return g && names.has(g[1]) ? g[1] : null;
  };
  const bases = new Set(named.map(baseOf).filter(Boolean));
  const groups = new Map();
  const out = [];
  for (const f of named) {
    if (GENERATED.test(f.name)) continue;
    const base = baseOf(f) ?? (bases.has(f.name) ? f.name : null);
    if (!base) { out.push(f); continue; }
    const g = groups.get(base) ?? { name: base, start: f.start, count: 0 };
    g.count += f.count;
    g.start = Math.min(g.start, f.start);
    groups.set(base, g);
  }
  return [...out, ...groups.values()];
}

for (const [ns, s] of scripts) {
  const fns = cljsFunctions(ns, [...s.fns.values()]);
  const hit = fns.filter((f) => f.count > 0).length;
  const bytes = coveredBytes(s.length, s.ranges);
  const file = join(BUILD_DIR.js, `${ns}.js`);
  const src = existsSync(file) ? readFileSync(file, 'utf8') : '';
  const lineOf = (o) => src.slice(0, o).split('\n').length;
  // anonymous functions (no name, or a gensym like G__19860) are listed by the line
  // of the compiled file in app/public/js/cljs-runtime/
  const never = fns
    .filter((f) => f.count === 0)
    .sort((x, y) => x.start - y.start)
    .map((f) => (f.name && !/^(G|fexpr|p|map|vec|seq|temp)__\d+$/.test(f.name)
      ? demunge(f.name, ns)
      : `${ns.replace(/_/g, '-')}/(fn) at ${ns}.js:${lineOf(f.start)}`));
  rows.push({
    namespace: ns.replace(/_/g, '-'),
    functions: fns.length,
    functionsCalled: hit,
    functionPct: pct(hit, fns.length),
    bytes: s.length,
    bytesCovered: bytes,
    bytePct: pct(bytes, s.length),
    neverCalled: [...new Set(never)],
  });
  fnAll += fns.length;
  fnHit += hit;
  bytesAll += s.length;
  bytesHit += bytes;
}
rows.sort((a, b) => a.functionPct - b.functionPct || a.namespace.localeCompare(b.namespace));

/** Namespaces of packages/core and packages/lisp (file path → ns name); the rest are app namespaces. */
function packageNamespaces() {
  const out = new Set();
  const walk = (dir, prefix) => {
    if (!existsSync(dir)) return;
    for (const e of readdirSync(dir, { withFileTypes: true })) {
      if (e.isDirectory()) walk(join(dir, e.name), `${prefix}${e.name}.`);
      else if (e.name.endsWith('.cljs')) out.add(`${prefix}${e.name.slice(0, -5)}`.replace(/_/g, '-'));
    }
  };
  walk(join('packages', 'core', 'src', 'repulse'), 'repulse.');
  walk(join('packages', 'lisp', 'src', 'repulse'), 'repulse.');
  return out;
}
const pkgNs = packageNamespaces();
const isApp = (r) => !pkgNs.has(r.namespace);
const app = rows.filter(isApp);
const appFns = app.reduce((n, r) => n + r.functions, 0);
const appHit = app.reduce((n, r) => n + r.functionsCalled, 0);

const summary = {
  generatedAt: new Date().toISOString(),
  rawFiles: files,
  harnessSkipped: [...skippedHarness].sort(),
  overall: { functions: fnAll, functionsCalled: fnHit, functionPct: pct(fnHit, fnAll),
             bytes: bytesAll, bytesCovered: bytesHit, bytePct: pct(bytesHit, bytesAll) },
  app: { namespaces: app.length, functions: appFns, functionsCalled: appHit, functionPct: pct(appHit, appFns) },
  namespaces: rows,
};

mkdirSync(outDir, { recursive: true });
writeFileSync(join(outDir, 'summary.json'), JSON.stringify(summary, null, 2));

const md = [];
md.push('# E2E coverage (V8, Chromium)', '');
md.push(`Raw files merged: ${files}. Generated ${summary.generatedAt}.`, '');
if (skippedHarness.size) {
  md.push(`Harness-build data dropped (files differ beyond gensym numbers): ${[...skippedHarness].sort().join(', ')}`, '');
}
md.push(`- App namespaces (${app.length}): **${summary.app.functionPct} %** function coverage ` +
        `(${appHit}/${appFns} functions)`);
md.push(`- All REPuLse namespaces incl. packages/core and packages/lisp: ${summary.overall.functionPct} % functions, ` +
        `${summary.overall.bytePct} % bytes`, '');
md.push('| Namespace | Functions | Function % | Byte % |', '|---|---:|---:|---:|');
for (const r of rows) {
  md.push(`| \`${r.namespace}\` | ${r.functionsCalled}/${r.functions} | ${r.functionPct} | ${r.bytePct} |`);
}
md.push('', '## Never-called functions', '');
for (const r of rows) {
  if (r.neverCalled.length === 0) continue;
  md.push(`### ${r.namespace} (${r.functionPct} %)`, '');
  for (const f of r.neverCalled) md.push(`- \`${f}\``);
  md.push('');
}
writeFileSync(join(outDir, 'summary.md'), md.join('\n'));
console.log(`e2e coverage: app ${summary.app.functionPct} % functions (${appHit}/${appFns}), ` +
            `all ${summary.overall.functionPct} % functions / ${summary.overall.bytePct} % bytes — ` +
            `${join(outDir, 'summary.md')}`);
