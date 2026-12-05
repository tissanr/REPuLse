// rhythm-names.js — names of traditional rhythms for euclidean / struct hover (Phase WS7).
//
// The table is copied from G. Toussaint, "The Euclidean Algorithm Generates Traditional
// Musical Rhythms" (Bridges 2005 / Proc. BRIDGES), section 4 ("Euclidean Rhythms"). Only
// rhythms the paper names are listed. Each row is [k, n, rot, name, origin]: `rot` is the
// left rotation of repulse's (Tidal) bjorklund(k, n) that gives the pattern exactly as the
// paper prints it (a test checks it). The paper names the rhythm *necklace*, so the name
// applies to every rotation: user rotation 0 is the plain name, rotation r is "rotation r of …".

/** JS port of repulse.core.structure/bjorklund (Tidal's algorithm), k >= 0, n > 0. */
export function bjorklund(k, n) {
  if (n <= 0) return [];
  if (k < 0) return bjorklund(-k, n).map((b) => !b);
  k = Math.min(k, n);
  let i = k, j = n - k;
  let xs = Array.from({ length: k }, () => [true]);
  let ys = Array.from({ length: n - k }, () => [false]);
  while (Math.min(i, j) > 1) {
    if (i > j) {
      const nx = xs.slice(0, j).map((x, ix) => x.concat(ys[ix]));
      const ny = xs.slice(j);
      xs = nx; ys = ny;
      const ni = j, nj = i - j;
      i = ni; j = nj;
    } else {
      const nx = xs.map((x, ix) => x.concat(ys[ix]));
      const ny = ys.slice(i);
      xs = nx; ys = ny;
      j = j - i;
    }
  }
  return xs.flat().concat(ys.flat());
}

export const rotateLeft = (bs, r) => {
  const n = bs.length;
  if (n === 0) return bs;
  const m = ((r % n) + n) % n;
  return bs.slice(m).concat(bs.slice(0, m));
};

// The paper's pattern for each entry, "x" = onset (used to derive and test `rot`).
export const PAPER_PATTERNS = {
  "2,3": "x.x", "2,5": "x.x..", "3,4": "x.xx", "3,5": "x.x.x", "3,7": "x.x.x..",
  "3,8": "x..x..x.", "4,7": "x.x.x.x", "4,9": "x.x.x.x..", "4,11": "x..x..x..x.",
  "5,6": "x.xxxx", "5,7": "x.xx.xx", "5,8": "x.xx.xx.", "5,9": "x.x.x.x.x",
  "5,11": "x.x.x.x.x..", "5,12": "x..x.x..x.x.", "5,16": "x..x..x..x..x...", // paper prints one dot too many; interval vector (33334) fixes it
  "7,8": "x.xxxxxx", "7,12": "x.xx.x.xx.x.", "7,16": "x..x.x.x..x.x.x.",
  "9,16": "x.xx.x.x.xx.x.x.", "11,24": "x..x.x.x.x.x..x.x.x.x.x.",
  "13,24": "x.xx.x.x.x.x.xx.x.x.x.x.",
};

const toBools = (s) => [...s].map((c) => c === "x");
const same = (a, b) => a.length === b.length && a.every((v, i) => v === b[i]);

/** Left rotation of bjorklund(k, n) that equals `pattern`, or null (never for table rows). */
function rotationFor(k, n, pattern) {
  const b = bjorklund(k, n), p = toBools(pattern);
  for (let r = 0; r < n; r++) if (same(rotateLeft(b, r), p)) return r;
  return null;
}

const ROWS = [
  [2, 3, "Afro-Cuban drum pattern", "Cuba, Latin America, West Africa"],
  [2, 5, "Khafif-e-ramal", "Persia"],
  [3, 4, "Cumbia", "Colombia, Trinidad, Persia"],
  [3, 5, "Khafif-e-ramal", "Persia, Romania"],
  [3, 7, "Ruchenitza", "Bulgaria"],
  [3, 8, "tresillo", "Cuba, West Africa"],
  [4, 7, "Ruchenitza", "Bulgaria"],
  [4, 9, "Aksak", "Turkey"],
  [4, 11, "Outside Now", "Frank Zappa, metric pattern"],
  [5, 6, "York-Samai", "Arab"],
  [5, 7, "Nawakhat", "Arab"],
  [5, 8, "cinquillo", "Cuba"],
  [5, 9, "Agsag-Samai", "Arab"],
  [5, 11, "Pictures at an Exhibition", "Moussorgsky, metric pattern"],
  [5, 12, "Venda clapping pattern", "South Africa"],
  [5, 16, "Bossa-Nova necklace", "Brazil"],
  [7, 8, "Bendir frame-drum rhythm", "Tuareg, Libya"],
  [7, 12, "West African bell pattern", "Ghana (Ashanti)"],
  [7, 16, "Samba necklace", "Brazil"],
  [9, 16, "rhythm necklace", "Central African Republic"],
  [11, 24, "Aka Pygmies necklace", "Central Africa"],
  [13, 24, "Aka Pygmies necklace", "upper Sangha, Central Africa"],
];

/** [k, n, rot, name, origin] rows. */
export const RHYTHMS = ROWS.map(([k, n, name, origin]) => [
  k, n, rotationFor(k, n, PAPER_PATTERNS[`${k},${n}`]), name, origin,
]);

/**
 * Describe (euclidean k n _ rot). Returns a line like "3 in 8 — tresillo (Cuba, West Africa)",
 * "rotation 2 of 3 in 8 — tresillo (…)" or null when the paper names nothing.
 */
export function rhythmName(k, n, rot = 0) {
  if (!Number.isInteger(k) || !Number.isInteger(n) || !Number.isInteger(rot) || n <= 0 || k <= 0 || k > n) return null;
  const r = ((rot % n) + n) % n;
  const row = RHYTHMS.find((x) => x[0] === k && x[1] === n);
  if (!row) return null;
  const label = `${k} in ${n} — ${row[3]} (${row[4]})`;
  return r === 0 ? label : `rotation ${r} of ${label}`;
}

/** Parse a step string ("t ~ ~ t", "1 0 0 1") into booleans, or null if not literal. */
export function parseSteps(str) {
  const toks = str.trim().split(/\s+/).filter(Boolean);
  if (toks.length === 0) return null;
  const out = [];
  for (const t of toks) {
    if (t === "t" || t === "1") out.push(true);
    else if (t === "~" || t === "0" || t === "f") out.push(false);
    else return null;
  }
  return out;
}

/** Rhythm line for a struct step string equal to E(k,n) or one of its rotations, else null. */
export function rhythmFromSteps(str) {
  const steps = parseSteps(str);
  if (!steps) return null;
  const n = steps.length, k = steps.filter(Boolean).length;
  if (k === 0 || k > n) return null;
  const b = bjorklund(k, n);
  for (let r = 0; r < n; r++) {
    if (same(rotateLeft(b, r), steps)) return rhythmName(k, n, r);
  }
  return null;
}
