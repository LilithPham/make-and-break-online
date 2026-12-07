/* =====================================================================
 * Make 'N' Break — rules engine (pure logic, no DOM)
 * Runs in the browser and in Node (see tests/core.test.js).
 *
 * Geometry: the building is seen from the front, on a grid.
 *  - Every one of the 10 blocks is a 1 x 1 x 3 bar.
 *  - In the front view a bar can lie flat ("H", 3 wide x 1 high),
 *    stand upright ("V", 1 x 3) or point at the viewer ("E", 1 x 1).
 *  - y = 0 is the table. x grows to the right, y grows upwards.
 *
 * Balance rule (the "Break" in Make 'N' Break):
 *  - an upright or end-on bar needs something directly under it;
 *  - a lying bar needs support under its middle cell,
 *    or under BOTH of its end cells (a bridge).
 *  Anything that loses its support tumbles down.
 * ===================================================================== */
(function (root) {
  'use strict';

  const SIZE = { H: [3, 1], V: [1, 3], E: [1, 1] };
  const ORIENTS = ['H', 'V', 'E'];
  const COLORS = ['red', 'yellow', 'green', 'blue', 'purple'];
  /** the 10 physical blocks: two of every colour */
  const BLOCK_COLORS = COLORS.flatMap(c => [c, c]);

  /** Park–Miller PRNG, so the card set is identical on every device */
  function rng(seed) {
    let s = (Math.abs(Math.floor(seed)) % 2147483646) + 1;
    return () => (s = (s * 16807) % 2147483647) / 2147483647;
  }

  function shuffle(arr, rand = Math.random) {
    for (let i = arr.length - 1; i > 0; i--) {
      const j = Math.floor(rand() * (i + 1));
      [arr[i], arr[j]] = [arr[j], arr[i]];
    }
    return arr;
  }

  const key = (x, y) => x + ',' + y;

  function cells(b) {
    const [w, h] = SIZE[b.o];
    const out = [];
    for (let i = 0; i < w; i++) for (let j = 0; j < h; j++) out.push([b.x + i, b.y + j]);
    return out;
  }

  /** Map "x,y" -> index of the block filling that cell */
  function occupancy(blocks) {
    const m = new Map();
    blocks.forEach((b, i) => { for (const [x, y] of cells(b)) m.set(key(x, y), i); });
    return m;
  }

  function fits(b, occ, W, H) {
    for (const [x, y] of cells(b)) {
      if (x < 0 || y < 0 || x >= W || y >= H) return false;
      if (occ.has(key(x, y))) return false;
    }
    return true;
  }

  /** true if any cell directly under the block is filled (or it stands on the table) */
  function touchesBelow(b, occ) {
    if (b.y === 0) return true;
    const w = SIZE[b.o][0];
    for (let i = 0; i < w; i++) if (occ.has(key(b.x + i, b.y - 1))) return true;
    return false;
  }

  /** the balance rule described at the top of the file */
  function isSupported(b, occ) {
    if (b.y === 0) return true;
    const below = x => occ.has(key(x, b.y - 1));
    if (b.o !== 'H') return below(b.x);
    return below(b.x + 1) || (below(b.x) && below(b.x + 2));
  }

  /** let a block fall straight down until it rests on something */
  function drop(b, occ) {
    const c = { ...b };
    while (c.y > 0 && !touchesBelow(c, occ)) c.y--;
    return c;
  }

  /**
   * Where would a block land if the player lets go of it with its centre at cell (cx, cy)?
   * If it overlaps something it is lifted until free, then it drops.
   * Returns { block, ok, stable }.
   */
  function resolvePlacement(o, cx, cy, blocks, W, H) {
    const [w, h] = SIZE[o];
    const occ = occupancy(blocks);
    const b = {
      o,
      x: Math.max(0, Math.min(W - w, cx - Math.floor(w / 2))),
      y: Math.max(0, Math.min(H - h, cy - Math.floor(h / 2)))
    };
    while (b.y + h <= H && !fits(b, occ, W, H)) b.y++;
    if (b.y + h > H) return { block: b, ok: false, stable: false };
    const landed = drop(b, occ);
    return { block: landed, ok: true, stable: isSupported(landed, occ) };
  }

  /** remove every block that has lost its balance (repeatedly). Returns {kept, fallen}. */
  function settle(blocks) {
    let kept = blocks.slice();
    const fallen = [];
    for (;;) {
      const occ = occupancy(kept);
      const bad = kept.filter(b => !isSupported(b, occ));
      if (!bad.length) break;
      fallen.push(...bad);
      kept = kept.filter(b => !bad.includes(b));
    }
    return { kept, fallen };
  }

  /** canonical description of a building; position along the table does not matter */
  function signature(blocks, withColor) {
    if (!blocks.length) return '';
    const minX = Math.min(...blocks.map(b => b.x));
    return blocks
      .map(b => `${b.o}${b.x - minX}.${b.y}` + (withColor ? ':' + b.c : ''))
      .sort()
      .join('|');
  }

  /** grey card: arrangement only. colour card: arrangement + every colour. */
  function matches(boardBlocks, card) {
    return boardBlocks.length === card.blocks.length &&
      signature(boardBlocks, card.colored) === signature(card.blocks, card.colored);
  }

  function bounds(blocks) {
    let minX = Infinity, maxX = -Infinity, maxY = 0;
    for (const b of blocks) for (const [x, y] of cells(b)) {
      minX = Math.min(minX, x); maxX = Math.max(maxX, x); maxY = Math.max(maxY, y + 1);
    }
    return { minX, maxX, width: maxX - minX + 1, height: maxY };
  }

  /* ------------------------- card generator ------------------------- */

  function touchesAny(b, occ) {
    for (const [x, y] of cells(b)) {
      for (const [dx, dy] of [[1, 0], [-1, 0], [0, 1], [0, -1]]) {
        if (occ.has(key(x + dx, y + dy))) return true;
      }
    }
    return false;
  }

  /** build n blocks one after another, each one dropped from above and balanced */
  function buildRandom(rand, n, maxW, maxH) {
    const blocks = [];
    for (let i = 0; i < n; i++) {
      const occ = occupancy(blocks);
      const cands = [];
      let total = 0;
      for (const o of ORIENTS) {
        const [w, h] = SIZE[o];
        for (let x = 0; x <= maxW - w; x++) {
          const b = drop({ o, x, y: maxH + 2 }, occ);
          if (b.y + h > maxH || !isSupported(b, occ)) continue;
          let wgt = o === 'H' ? 1 : o === 'V' ? 0.9 : 0.4;
          if (blocks.length && !touchesAny(b, occ)) wgt *= 0.06;
          wgt *= 1 + b.y * 0.12;
          cands.push([b, wgt]);
          total += wgt;
        }
      }
      if (!cands.length) return null;
      let r = rand() * total;
      let pick = cands[cands.length - 1][0];
      for (const [b, wgt] of cands) { if ((r -= wgt) <= 0) { pick = b; break; } }
      blocks.push(pick);
    }
    return blocks;
  }

  function components(blocks) {
    const occ = occupancy(blocks);
    const seen = new Set();
    let count = 0;
    blocks.forEach((_, start) => {
      if (seen.has(start)) return;
      count++;
      const stack = [start];
      seen.add(start);
      while (stack.length) {
        const i = stack.pop();
        for (const [x, y] of cells(blocks[i])) {
          for (const [dx, dy] of [[1, 0], [-1, 0], [0, 1], [0, -1]]) {
            const j = occ.get(key(x + dx, y + dy));
            if (j !== undefined && !seen.has(j)) { seen.add(j); stack.push(j); }
          }
        }
      }
    });
    return count;
  }

  /** how "architectural" a building looks: arches, a broad base, mixed directions, a balanced silhouette */
  function beauty(blocks, rand) {
    const occ = occupancy(blocks);
    const bb = bounds(blocks);
    let holes = 0, ground = 0;
    for (let x = bb.minX; x <= bb.maxX; x++) {
      let top = -1;
      for (let y = bb.height - 1; y >= 0; y--) if (occ.has(key(x, y))) { top = y; break; }
      for (let y = 0; y < top; y++) if (!occ.has(key(x, y))) holes++;
      if (occ.has(key(x, 0))) ground++;
    }
    // left/right mirror symmetry of the silhouette (ignoring how it is split into blocks)
    let same = 0, total = 0;
    for (let y = 0; y < bb.height; y++) for (let x = bb.minX; x <= bb.maxX; x++) {
      const a = occ.has(key(x, y)), b = occ.has(key(bb.minX + bb.maxX - x, y));
      if (a || b) { total++; if (a === b) same++; }
    }
    const sym = total ? same / total : 0;
    const kinds = new Set(blocks.map(b => b.o)).size;
    const ends = blocks.filter(b => b.o === 'E').length;
    const aspect = bb.height / bb.width;
    let s = Math.min(bb.height, 7) + Math.min(bb.width, 7) * 1.1 + Math.min(holes, 8) * 1.2 +
            kinds * 2 + Math.min(ground, 4) * 0.8 + (sym > 0.85 ? 5 : sym * 2) + rand() * 3;
    if (aspect > 2.1) s -= (aspect - 2.1) * 5;
    s -= Math.max(0, ends - 3) * 1.5;
    s -= (components(blocks) - 1) * 8;
    if (blocks.length >= 5 && bb.height <= 2) s -= 6;
    return s;
  }

  function mirror(blocks) {
    const bb = bounds(blocks);
    return blocks.map(b => ({ ...b, x: bb.maxX - (b.x + SIZE[b.o][0] - 1) }));
  }

  /** how many cards of each size: 80 cards in total, like the box */
  const DECK_PLAN = [[3, 8], [4, 12], [5, 16], [6, 12], [7, 10], [8, 10], [9, 6], [10, 6]];
  const pointsFor = n => (n <= 4 ? 1 : n <= 6 ? 2 : n <= 8 ? 3 : 4);

  function generateDeck(seed = 2004) {
    const rand = rng(seed);
    const cards = [];
    const seen = new Set();
    let id = 1;
    for (const [n, count] of DECK_PLAN) {
      let made = 0, tries = 0;
      const maxW = n <= 4 ? 5 : n <= 6 ? 7 : 8;
      while (made < count && tries++ < 4000) {
        let best = null, bestScore = -Infinity;
        for (let k = 0; k < 60; k++) {
          const s = buildRandom(rand, n, maxW, 10);
          if (!s) continue;
          const sc = beauty(s, rand);
          if (sc > bestScore) { bestScore = sc; best = s; }
        }
        if (!best) continue;
        const sig = signature(best, false);
        if (seen.has(sig)) continue;
        seen.add(sig);
        seen.add(signature(mirror(best), false));
        const colored = rand() < 0.38;
        const pool = shuffle(BLOCK_COLORS.slice(), rand);
        const minX = bounds(best).minX;
        cards.push({
          id: id++,
          n,
          colored,
          points: pointsFor(n),
          level: n <= 5 ? 'easy' : 'hard',          // blue number / red number
          blocks: best.map((b, i) => ({ o: b.o, x: b.x - minX, y: b.y, c: colored ? pool[i] : 'grey' }))
        });
        made++;
      }
    }
    return cards;
  }

  const api = {
    SIZE, ORIENTS, COLORS, BLOCK_COLORS,
    rng, shuffle, cells, occupancy, fits, isSupported, drop, resolvePlacement,
    settle, signature, matches, bounds, generateDeck, pointsFor
  };
  if (typeof module !== 'undefined' && module.exports) module.exports = api;
  else root.MNB = Object.assign(root.MNB || {}, { core: api });
})(typeof window !== 'undefined' ? window : globalThis);
