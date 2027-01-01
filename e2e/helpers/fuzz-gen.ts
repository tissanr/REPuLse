// Phase TEST4 D1 — seeded program generator for e2e/fuzz.spec.ts.
//
//   form := atom | (name arg{0..4})      depth ≤ 3
//
// `name` is a documented built-in of a pure category (source, transform, param,
// signal, util) with no side effects; atoms come from a fixed pool. The same seed
// always yields the same programs, so a failure reproduces with
// REPULSE_FUZZ_SEED=<seed>.

/** mulberry32: a tiny 32-bit seeded PRNG → floats in [0, 1). */
export function mulberry32(seed: number): () => number {
  let a = seed >>> 0;
  return () => {
    a = (a + 0x6d2b79f5) >>> 0;
    let t = a;
    t = Math.imul(t ^ (t >>> 15), t | 1);
    t ^= t + Math.imul(t ^ (t >>> 7), t | 61);
    return ((t ^ (t >>> 14)) >>> 0) / 4294967296;
  };
}

export const FUZZ_CATEGORIES = new Set(['source', 'transform', 'param', 'signal', 'util']);

const INTS = Array.from({ length: 19 }, (_, i) => String(i - 2)); // -2 … 16
export const ATOMS = [
  ':bd', ':sd', ':hh', ':c4', ':e4', ':_', ':x',
  ...INTS,
  '0.5', '1/3', '"0 1 2"', '"<0 3>"', 'nil', 'true', '[]',
];

type Meta = Record<string, { category: string; 'side-effects': string[] }>;

/** Sorted names the generator may call. */
export function fuzzNames(meta: Meta): string[] {
  return Object.keys(meta)
    .filter((n) => FUZZ_CATEGORIES.has(meta[n].category) && meta[n]['side-effects'].length === 0)
    .sort();
}

export function generatePrograms(seed: number, n: number, names: string[], maxDepth = 3): string[] {
  const rnd = mulberry32(seed);
  const pick = <T>(xs: T[]) => xs[Math.floor(rnd() * xs.length)];
  const form = (depth: number): string => {
    if (depth >= maxDepth || rnd() < 0.35) return pick(ATOMS);
    const argc = Math.floor(rnd() * 5); // 0 … 4
    const args = Array.from({ length: argc }, () => form(depth + 1));
    return `(${[pick(names), ...args].join(' ')})`;
  };
  // the top level is always a call, so every program exercises a built-in
  return Array.from({ length: n }, () => {
    let f = form(1);
    while (!f.startsWith('(')) f = form(1);
    return f;
  });
}
