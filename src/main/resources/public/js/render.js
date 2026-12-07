/* Make 'N' Break — drawing wooden blocks and cards on <canvas> */
(function (root) {
  'use strict';
  const { SIZE, bounds } = root.MNB.core;

  /* front / top (lit) / side (shade) for every colour */
  const PAL = {
    red:    ['#e2402e', '#f47a64', '#a52a1c'],
    yellow: ['#f4b81c', '#ffd766', '#b9850a'],
    green:  ['#2e9a52', '#5cc47c', '#1d6b37'],
    blue:   ['#2a6ae0', '#6a9cf2', '#1a469e'],
    purple: ['#8c4fd1', '#b388ea', '#5f2f99'],
    grey:   ['#9fa6b0', '#c9ced6', '#737a85']
  };

  function hash(n) { n = (n ^ 61) ^ (n >>> 16); n = n + (n << 3); n = n ^ (n >>> 4); n = Math.imul(n, 0x27d4eb2d); return ((n ^ (n >>> 15)) >>> 0) / 4294967295; }

  function geom(b, cell, ox, gy) {
    const [w, h] = SIZE[b.o];
    return { x: ox + b.x * cell, y: gy - (b.y + h) * cell, w: w * cell, h: h * cell };
  }

  function faceDepth(ctx, g, d, pal) {
    ctx.fillStyle = pal[1];
    ctx.beginPath();
    ctx.moveTo(g.x, g.y); ctx.lineTo(g.x + d, g.y - d); ctx.lineTo(g.x + g.w + d, g.y - d); ctx.lineTo(g.x + g.w, g.y);
    ctx.closePath(); ctx.fill();
    ctx.fillStyle = pal[2];
    ctx.beginPath();
    ctx.moveTo(g.x + g.w, g.y); ctx.lineTo(g.x + g.w + d, g.y - d); ctx.lineTo(g.x + g.w + d, g.y + g.h - d); ctx.lineTo(g.x + g.w, g.y + g.h);
    ctx.closePath(); ctx.fill();
  }

  function faceFront(ctx, b, g, cell, pal, seed) {
    const inset = Math.max(0.5, cell * 0.025);
    const x = g.x + inset, y = g.y + inset, w = g.w - inset * 2, h = g.h - inset * 2;
    ctx.fillStyle = pal[0];
    ctx.fillRect(x, y, w, h);
    // soft light from the top left
    const grad = ctx.createLinearGradient(x, y, x + w * 0.3, y + h);
    grad.addColorStop(0, 'rgba(255,255,255,.22)');
    grad.addColorStop(1, 'rgba(0,0,0,.14)');
    ctx.fillStyle = grad;
    ctx.fillRect(x, y, w, h);
    // wood grain
    ctx.save();
    ctx.beginPath(); ctx.rect(x, y, w, h); ctx.clip();
    ctx.strokeStyle = 'rgba(0,0,0,.10)';
    ctx.lineWidth = Math.max(0.6, cell * 0.03);
    if (b.o === 'E') {
      const cx = x + w * (0.3 + hash(seed) * 0.4), cy = y + h * (0.3 + hash(seed + 7) * 0.4);
      for (let r = cell * 0.12; r < cell * 0.9; r += cell * 0.14) {
        ctx.beginPath(); ctx.arc(cx, cy, r, 0, Math.PI * 2); ctx.stroke();
      }
    } else {
      const along = b.o === 'H';
      const lines = 3;
      for (let i = 0; i < lines; i++) {
        const off = (i + 0.5 + (hash(seed + i) - 0.5) * 0.6) / lines;
        ctx.beginPath();
        const len = along ? w : h;
        for (let s = 0; s <= 12; s++) {
          const p = s / 12;
          const wob = Math.sin(p * 6.3 + seed + i * 2) * cell * 0.05;
          const px = along ? x + p * len : x + off * w + wob;
          const py = along ? y + off * h + wob : y + p * len;
          s ? ctx.lineTo(px, py) : ctx.moveTo(px, py);
        }
        ctx.stroke();
      }
    }
    ctx.restore();
    // light top edge + crisp outline
    ctx.fillStyle = 'rgba(255,255,255,.35)';
    ctx.fillRect(x, y, w, Math.max(1, cell * 0.05));
    ctx.strokeStyle = 'rgba(0,0,0,.38)';
    ctx.lineWidth = Math.max(1, cell * 0.035);
    ctx.strokeRect(x, y, w, h);
  }

  /**
   * Draw a set of blocks: first every top/side face, then every front face,
   * so neighbours always cover each other's depth faces correctly.
   */
  function drawBlocks(ctx, blocks, o) {
    const { cell, ox, gy } = o;
    const d = cell * 0.2;
    const list = blocks.map((b, i) => ({ b, g: geom(b, cell, ox, gy - (b.lift || 0) * cell), pal: PAL[o.grey ? 'grey' : b.c] || PAL.grey, seed: b.seed ?? (i * 13 + b.x * 7 + b.y * 3) }));
    ctx.save();
    if (o.alpha != null) ctx.globalAlpha = o.alpha;
    for (const it of list) faceDepth(ctx, it.g, d, it.pal);
    for (const it of list) faceFront(ctx, it.b, it.g, cell, it.pal, it.seed);
    ctx.restore();
  }

  /** outline used for the ghost / pick-up highlight */
  function outline(ctx, b, o, color, dash) {
    const g = geom(b, o.cell, o.ox, o.gy);
    ctx.save();
    ctx.strokeStyle = color;
    ctx.lineWidth = Math.max(2, o.cell * 0.08);
    if (dash) ctx.setLineDash([o.cell * 0.22, o.cell * 0.14]);
    ctx.strokeRect(g.x + 1, g.y + 1, g.w - 2, g.h - 2);
    ctx.restore();
  }

  /** a building card: ground line, building centred, same look as the table */
  function drawCard(canvas, card, opts = {}) {
    const ctx = canvas.getContext('2d');
    const W = canvas.width, H = canvas.height;
    ctx.clearRect(0, 0, W, H);
    const bb = bounds(card.blocks);
    const padX = W * 0.1, padTop = H * 0.16, padBot = H * 0.14;
    const fitW = (W - padX * 2) / (Math.max(bb.width, 4) + 0.3);
    const fitH = (H - padTop - padBot) / (Math.max(bb.height, 5) + 0.3);
    const cell = Math.min(fitW, fitH);
    const gy = H - padBot;
    const ox = (W - bb.width * cell) / 2 - cell * 0.1;
    // ground
    ctx.strokeStyle = opts.ground || '#2b2f3a';
    ctx.lineWidth = Math.max(1.5, cell * 0.07);
    ctx.beginPath(); ctx.moveTo(W * 0.08, gy + ctx.lineWidth / 2); ctx.lineTo(W * 0.92, gy + ctx.lineWidth / 2); ctx.stroke();
    drawBlocks(ctx, card.blocks, { cell, ox, gy, grey: !card.colored });
  }

  const cache = new Map();
  /** cached PNG of a card, for thumbnails */
  function cardImage(card, w = 200, h = 140) {
    const k = card.id + ':' + w + 'x' + h;
    if (cache.has(k)) return cache.get(k);
    const c = document.createElement('canvas');
    c.width = w; c.height = h;
    drawCard(c, card);
    const url = c.toDataURL('image/png');
    cache.set(k, url);
    return url;
  }

  /** block swatch for the tray (a little canvas per block) */
  function drawSwatch(canvas, color, o) {
    const ctx = canvas.getContext('2d');
    const W = canvas.width, H = canvas.height;
    ctx.clearRect(0, 0, W, H);
    const [w, h] = SIZE[o];
    const cell = Math.min((W * 0.8) / 3, (H * 0.8) / 3);
    const ox = (W - w * cell) / 2 - cell * 0.1;
    const gy = H - (H - h * cell) / 2 + cell * 0.1;
    drawBlocks(ctx, [{ o, x: 0, y: 0, c: color, seed: 3 }], { cell, ox, gy });
  }

  root.MNB = Object.assign(root.MNB || {}, { render: { PAL, drawBlocks, outline, drawCard, cardImage, drawSwatch, geom } });
})(window);
