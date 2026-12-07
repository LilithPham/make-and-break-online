/* =====================================================================
 * Make 'N' Break — game flow and user interface
 *   setup  →  turn intro (die + timer)  →  building  →  scoring  → … → results
 * ===================================================================== */
(function () {
  'use strict';
  const { core: C, i18n, render: R, audio, api } = window.MNB;
  const { t } = i18n;
  const sfx = audio.sfx;
  const $ = s => document.querySelector(s);
  const esc = s => String(s).replace(/[&<>"']/g, c => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c]));

  const W = 14, H = 12;                       // the build table, in block units
  const ROUNDS = 4;                           // "nachdem jeder Spieler vier Mal an der Reihe war"
  const AVATAR = ['#e2402e', '#0f9d9a', '#e0920a', '#7a4fd0'];
  const NAMES = { en: ['Alex', 'Billie', 'Charlie', 'Dana'], de: ['Anna', 'Ben', 'Clara', 'David'] };
  const DIE_FACES = [1, 2, 3, 1, 2, 3];       // the die shows 1, 2 and 3, twice each
  const FACE_ROT = ['rotateX(0deg) rotateY(0deg)', 'rotateY(180deg)', 'rotateY(-90deg)', 'rotateY(90deg)', 'rotateX(-90deg)', 'rotateX(90deg)'];

  /* ---------------- settings (remembered in this browser) ---------------- */
  const store = {
    get(k, d) { try { const v = localStorage.getItem('mnb.' + k); return v == null ? d : JSON.parse(v); } catch (e) { return d; } },
    set(k, v) { try { localStorage.setItem('mnb.' + k, JSON.stringify(v)); } catch (e) { /* storage unavailable */ } }
  };
  const settings = Object.assign({
    lang: 'en', sound: true, durations: [60, 80, 100], reject: false, kids: false,
    players: [{ name: '', age: '', level: 'pro' }, { name: '', age: '', level: 'pro' }, { name: '', age: '', level: 'pro' }]
  }, store.get('settings', {}));
  // only English and German are offered; an older saved language (or none) falls back to the browser's language
  if (!['en', 'de'].includes(settings.lang)) {
    let nav = 'en'; try { nav = (navigator.language || 'en').slice(0, 2).toLowerCase(); } catch (e) { /* no navigator */ }
    settings.lang = nav === 'de' ? 'de' : 'en';
  }
  const save = () => store.set('settings', settings);

  let DECK = [];       // the 80 building cards, generated once
  let G = null;        // the running game (local, or a mirror of the server's game when G.online)

  /* online play: the server runs the game, this page shows it and sends the builder's moves */
  const NET = { me: null, state: null, offset: 0, inflight: 0, phaseKey: '', cardKey: null, rollFace: 0, rollAnimated: false, doneFx: false, overShown: false, scoreKey: '' };
  const meId = () => (NET.me ? NET.me.id : null);
  const iAmBuilder = () => !!(G && G.online && G.turn >= 0 && G.players[G.turn] && G.players[G.turn].userId === meId());

  /** Shows one screen (home, lobby, game, leaderboard, …) and hides the others. */
  function showScreen(id) {
    document.querySelectorAll('section.screen').forEach(s => { s.hidden = s.id !== id; });
    window.scrollTo(0, 0);
  }

  /* ======================= small UI helpers ======================= */
  function toast(msg, kind = '') {
    const el = document.createElement('div');
    el.className = 'toast ' + kind;
    el.textContent = msg;
    $('#toasts').appendChild(el);
    setTimeout(() => el.remove(), 2700);
  }

  let modalState = null;   // { render(): html, bind(root) } — re-rendered when the language changes
  function openModal(m) {
    modalState = m;
    drawModal();
    $('#overlay').hidden = false;
  }
  function drawModal() {
    if (!modalState) return;
    const box = $('#modal');
    box.className = 'modal ' + (modalState.cls || '');
    box.innerHTML = modalState.render();
    modalState.bind && modalState.bind(box);
    const f = box.querySelector('[autofocus]') || box.querySelector('.btn');
    f && f.focus({ preventScroll: true });
  }
  function closeModal() { modalState = null; $('#overlay').hidden = true; $('#modal').innerHTML = ''; }

  function applyI18n() {
    i18n.setLang(settings.lang);
    document.querySelectorAll('[data-i18n]').forEach(el => { el.textContent = t(el.dataset.i18n); });
    document.querySelectorAll('[data-i18n-title]').forEach(el => { el.title = t(el.dataset.i18nTitle); el.setAttribute('aria-label', el.title); });
    document.querySelectorAll('#langSeg button').forEach(b => b.setAttribute('aria-pressed', String(b.dataset.lang === settings.lang)));
    renderSetupRows();
    renderBest();
    if (G) { renderPlayers(); renderBar(); renderCardInfo(); renderHint(); renderSide(); renderWatch(); }
    drawModal();
    if (window.MNB.app && window.MNB.app.onLang) window.MNB.app.onLang();
  }

  /* ============================ SETUP ============================ */
  function defaultName(i) { return (NAMES[settings.lang] || NAMES.en)[i]; }

  function renderSetupRows() {
    const box = $('#playerRows');
    box.innerHTML = settings.players.map((p, i) => `
      <div class="prow">
        <span class="av" style="background:${AVATAR[i]}">${i + 1}</span>
        <input id="pname${i}" data-i="${i}" data-k="name" maxlength="14" value="${esc(p.name)}" placeholder="${esc(defaultName(i))}" aria-label="${esc(t('name'))} ${i + 1}">
        <input id="page${i}" data-i="${i}" data-k="age" type="number" min="3" max="120" inputmode="numeric" value="${esc(p.age)}" placeholder="${esc(t('age'))}" aria-label="${esc(t('age'))} ${i + 1}">
        <button type="button" class="lvl ${p.level === 'junior' ? 'junior' : 'pro'}" data-lvl="${i}">${esc(t(p.level === 'junior' ? 'junior' : 'pro'))}</button>
        <button type="button" class="del" data-del="${i}" ${settings.players.length <= 2 ? 'disabled' : ''} aria-label="${esc(t('remove'))}">×</button>
      </div>`).join('');
    $('#addPlayer').hidden = settings.players.length >= 4;
    $('#setupForm').classList.toggle('kids', settings.kids);
  }

  function bindSetup() {
    $('#playerRows').addEventListener('input', e => {
      const el = e.target;
      if (!el.dataset.k) return;
      settings.players[+el.dataset.i][el.dataset.k] = el.value;
      save();
    });
    $('#playerRows').addEventListener('click', e => {
      const del = e.target.closest('[data-del]');
      const lvl = e.target.closest('[data-lvl]');
      if (del && settings.players.length > 2) { settings.players.splice(+del.dataset.del, 1); save(); renderSetupRows(); }
      if (lvl) { const p = settings.players[+lvl.dataset.lvl]; p.level = p.level === 'junior' ? 'pro' : 'junior'; save(); renderSetupRows(); }
    });
    $('#addPlayer').addEventListener('click', () => {
      if (settings.players.length < 4) { settings.players.push({ name: '', age: '', level: 'pro' }); save(); renderSetupRows(); $('#pname' + (settings.players.length - 1)).focus(); }
    });
    $('#vReject').checked = settings.reject;
    $('#vKids').checked = settings.kids;
    $('#vReject').addEventListener('change', e => { settings.reject = e.target.checked; save(); });
    $('#vKids').addEventListener('change', e => { settings.kids = e.target.checked; save(); renderSetupRows(); });
    [1, 2, 3].forEach(n => {
      const el = $('#dur' + n);
      el.value = settings.durations[n - 1];
      el.addEventListener('change', () => {
        const v = Math.max(15, Math.min(300, Math.round(+el.value || 60)));
        el.value = v; settings.durations[n - 1] = v; save();
      });
    });
    $('#setupForm').addEventListener('submit', e => {
      e.preventDefault();
      const n = settings.players.length;
      if (n < 2 || n > 4) { $('#setupErr').textContent = t('minPlayers'); return; }
      $('#setupErr').textContent = '';
      startGame(false);
    });
    $('#startTraining').addEventListener('click', () => startGame(true));
    $('#openRules').addEventListener('click', showRules);
  }

  function renderBest() {
    const best = store.get('best', 0);
    $('#bestLine').textContent = best ? t('bestScore', { n: best }) : '';
  }

  /* ---------- the little building demo on the setup screen ---------- */
  const demo = { card: null, step: 0, t0: 0, canvas: null, cell: 0 };
  function setupDemo() {
    demo.card = DECK.find(c => c.n === 7 && !c.colored && C.bounds(c.blocks).height >= 7) || DECK.find(c => c.n === 7);
    demo.canvas = $('#demoBoard');
    const cc = $('#demoCard');
    R.drawCard(cc, demo.card);
  }
  function drawDemo(now) {
    const cv = demo.canvas;
    if (!cv || !demo.card || $('#setup').hidden) return;
    const dpr = window.devicePixelRatio || 1;
    const cw = cv.clientWidth, ch = cv.clientHeight;
    if (!cw) return;
    if (cv.width !== Math.round(cw * dpr)) { cv.width = Math.round(cw * dpr); cv.height = Math.round(ch * dpr); }
    const ctx = cv.getContext('2d');
    ctx.setTransform(dpr, 0, 0, dpr, 0, 0);
    ctx.clearRect(0, 0, cw, ch);
    const bb = C.bounds(demo.card.blocks);
    const cell = Math.min(cw / 11, (ch - 20) / (bb.height + 1.5));
    const gy = ch - cell * 0.6;
    ctx.fillStyle = '#c89a5c'; ctx.fillRect(0, gy, cw, ch - gy);
    ctx.fillStyle = 'rgba(255,255,255,.25)'; ctx.fillRect(0, gy, cw, 2);
    const ox = (cw - bb.width * cell) / 2;
    const n = demo.card.blocks.length;
    const period = 650;
    const elapsed = now - demo.t0;
    const shown = Math.min(n, Math.floor(elapsed / period) + 1);
    if (elapsed > period * (n + 4)) demo.t0 = now;
    const blocks = demo.card.blocks.slice(0, shown).map((b, i) => {
      const p = i === shown - 1 && shown <= n ? Math.min(1, (elapsed - i * period) / 260) : 1;
      return { ...b, c: C.BLOCK_COLORS[(i * 3) % 10], lift: (1 - p * p) * 3, seed: i * 11 };
    });
    R.drawBlocks(ctx, blocks, { cell, ox, gy });
  }

  /* ============================ GAME ============================ */
  function pile(cards) { return { draw: C.shuffle(cards.slice()), discard: [] }; }

  function startGame(training) {
    audio.unlock();
    const src = training ? [{ name: '', age: '', level: 'pro' }] : settings.players;
    let players = src.map((p, i) => ({
      name: (p.name || '').trim() || (training ? t('practice') : defaultName(i)),
      age: parseInt(p.age, 10),
      level: p.level === 'junior' ? 'junior' : 'pro',
      color: AVATAR[i], score: 0, cards: 0, best: 0, pending: []
    }));
    // "Der jüngste Spieler ist der Startspieler" — seating order stays clockwise
    let start = 0;
    players.forEach((p, i) => { if (!isNaN(p.age) && (isNaN(players[start].age) || p.age < players[start].age)) start = i; });
    players = players.slice(start).concat(players.slice(0, start));

    const kids = !training && settings.kids;
    G = {
      training, players, kids,
      reject: !training && settings.reject,
      rounds: training ? 1 : ROUNDS,
      round: 1, turn: 0, phase: 'intro',
      decks: kids ? { easy: pile(DECK.filter(c => c.level === 'easy')), hard: pile(DECK.filter(c => c.level === 'hard')) } : { all: pile(DECK) },
      board: [], hold: 0, orient: 'H', hover: null, history: [], falls: [], busy: false, tn: null
    };
    showScreen('game');
    $('#gameChat').hidden = true;
    buildTray();
    renderWatch();
    resizeAll();
    startIntro();
  }

  const player = () => G.players[G.turn];
  const neighbourOf = i => G.players[(i + 1) % G.players.length];
  const deckFor = p => (G.kids ? G.decks[p.level === 'junior' ? 'easy' : 'hard'] : G.decks.all);
  const deckOfCard = c => (G.kids ? G.decks[c.level] : G.decks.all);
  const discard = c => deckOfCard(c).discard.push(c);
  const cardValue = c => (G.kids ? 1 : c.points);

  function drawFrom(p) {
    const d = deckFor(p);
    if (!d.draw.length) { d.draw = C.shuffle(d.discard); d.discard = []; toast(t('reshuffle'), 'info'); }
    return d.draw.pop();
  }

  /* ---------- 1. turn intro: neighbour rolls the die and sets the timer ---------- */
  function startIntro() {
    G.phase = 'intro';
    G.tn = null;
    // "Geht der Baukartenstapel zur Neige … bevor der Spieler mit dem Bauen beginnt"
    const d = deckFor(player());
    if (d.draw.length < 10 && d.discard.length) { d.draw = C.shuffle(d.discard).concat(d.draw); d.discard = []; toast(t('reshuffle'), 'info'); }
    clearBoard(true);
    renderPlayers(); renderBar(); renderSide(); renderCardInfo(); renderHint();
    showCardBack();

    const roll = { face: -1, value: 0, spins: 0 };
    openModal({
      render() {
        const p = player(), nb = neighbourOf(G.turn);
        const pend = p.pending.length;
        return `
          <p class="sub">${G.training ? esc(t('practice')) : esc(t('round', { r: G.round, n: G.rounds }))}</p>
          <h2>${esc(t('introTitle', { name: p.name }))}</h2>
          <p>${esc(G.players.length > 1 ? t('introNeighbor', { nb: nb.name }) : t('introSolo'))}</p>
          ${pend ? `<p><b style="color:var(--red)">${esc(t('introPending', { n: pend }))}</b></p>` : ''}
          <div class="dicebox">
            <div class="die"><div class="cube" id="cube" style="transform:${roll.face < 0 ? 'rotateX(-20deg) rotateY(25deg)' : spinTransform(roll)}">
              ${DIE_FACES.map((v, i) => `<div class="face f${i}">${v}</div>`).join('')}
            </div></div>
            <div class="rollres" id="rollRes">${roll.value ? esc(t('rolled', { d: roll.value, s: G.tnDur })) + '' : ''}</div>
          </div>
          <div class="acts">
            ${roll.value ? `<button class="btn primary big" id="goBtn" autofocus>${esc(t('startTimer'))}</button>`
                         : `<button class="btn big" id="rollBtn" autofocus>${esc(t('roll'))}</button>`}
          </div>`;
      },
      bind(box) {
        const rb = box.querySelector('#rollBtn');
        rb && rb.addEventListener('click', () => {
          rb.disabled = true;
          roll.face = Math.floor(Math.random() * 6);
          roll.value = DIE_FACES[roll.face];
          roll.spins = 2 + Math.floor(Math.random() * 2);
          G.tnRoll = roll.value;
          G.tnDur = settings.durations[roll.value - 1];
          sfx.dice();
          const cube = box.querySelector('#cube');
          requestAnimationFrame(() => { cube.style.transform = spinTransform(roll); });
          setTimeout(() => { if (modalState) drawModal(); }, 1200);
        });
        const gb = box.querySelector('#goBtn');
        gb && gb.addEventListener('click', () => { closeModal(); beginBuilding(G.tnRoll, G.tnDur); });
      }
    });
  }
  function spinTransform(r) { return `rotateX(${r.spins * 360}deg) rotateY(${r.spins * 360}deg) ${FACE_ROT[r.face]}`; }

  /* ---------- 2. building against the clock ---------- */
  function beginBuilding(roll, dur) {
    sfx.start();
    G.phase = 'build';
    G.tn = { roll, dur, endAt: performance.now() + dur * 1000, left: dur, completed: [], card: null, from: null, paused: false, lastSec: dur };
    G.hold = 0; G.orient = 'H';
    clearBoard(true);
    nextCard();
    renderPlayers(); renderSide();
    $('#board').focus({ preventScroll: true });
  }

  function nextCard() {
    const p = player();
    if (p.pending.length) { const pc = p.pending.shift(); G.tn.card = pc.card; G.tn.from = pc.from; }
    else { G.tn.card = drawFrom(p); G.tn.from = null; }
    clearBoard(true);
    showCard(true);
    renderCardInfo(); renderPlayers();
  }

  function rejectCard() {
    if (!canAct() || !G.reject || G.tn.from) return;
    if (G.online) { send({ type: 'reject' }); return; }
    const p = player(), rec = neighbourOf(G.turn);
    const card = G.tn.card;
    // does the left neighbour still get a turn? (hint for the last player of the last round)
    const recPlaysAgain = G.turn < G.players.length - 1 || G.round < G.rounds;
    rec.score += 1;                                   // "jeweils sofort einen 1-er Chip"
    if (recPlaysAgain) { rec.pending.push({ card, from: p.name }); toast(t('rejectChip', { name: rec.name }), 'info'); }
    else { discard(card); toast(t('rejectFree', { name: rec.name }), 'info'); }
    sfx.chip();
    bump(rec);
    $('#card').classList.add('shake');
    setTimeout(() => $('#card').classList.remove('shake'), 400);
    nextCard();
  }

  function canAct() {
    if (!G || G.phase !== 'build' || !G.tn || G.busy) return false;
    if (G.online) return iAmBuilder() && G.tn.endAt > performance.now();
    return !G.tn.paused;
  }

  /* ---------- board actions ---------- */
  function freeIds() { const used = new Set(G.board.map(b => b.id)); return [...Array(10).keys()].filter(i => !used.has(i)); }
  function nextFree(color) {
    const free = freeIds();
    return free.find(i => C.BLOCK_COLORS[i] === color) ?? free[0] ?? null;
  }
  function blockAt(cell) {
    if (!cell) return -1;
    const occ = C.occupancy(G.board);
    const i = occ.get(cell.cx + ',' + cell.cy);
    return i === undefined ? -1 : i;
  }

  function act() {
    if (!canAct() || !G.hover) return;
    const i = blockAt(G.hover);
    if (i >= 0) liftBlock(i); else placeHeld();
  }

  function placeHeld() {
    if (G.hold == null) { toast(t('allUsed'), 'info'); return; }
    const res = C.resolvePlacement(G.orient, G.hover.cx, G.hover.cy, G.board, W, H);
    if (!res.ok) return;
    const id = G.hold;
    const b = { ...res.block, c: C.BLOCK_COLORS[id], id, seed: id * 17 + 3, t0: performance.now() };
    if (!res.stable) {                // it tips over and comes back to the tray
      fall(b, res.block);
      sfx.topple();
      toast(t('topple'), 'bad');
      return;
    }
    G.board.push(b);
    G.history.push(id);
    sfx.place();
    G.hold = nextFree(b.c);
    renderTray(); renderHint();
    if (G.online) send({ type: 'place', id, o: G.orient, cx: G.hover.cx, cy: G.hover.cy });
    check();
  }

  function liftBlock(i) {
    const b = G.board[i];
    G.board.splice(i, 1);
    const { kept, fallen } = C.settle(G.board);
    G.board = kept;
    fallen.forEach(f => fall(f));
    sfx.lift();
    if (fallen.length) { sfx.topple(); toast(t('collapse', { n: fallen.length }), 'bad'); }
    G.hold = b.id;
    G.orient = b.o;
    renderTray(); renderHint();
    if (G.online) send({ type: 'lift', id: b.id });
    check();
  }

  function undo() {
    if (!canAct()) return;
    while (G.history.length) {
      const id = G.history.pop();
      const i = G.board.findIndex(b => b.id === id);
      if (i >= 0) { liftBlock(i); return; }
    }
  }

  function clearBoard(silent) {
    if (!silent && G.board.length) sfx.lift();
    G.board = []; G.history = [];
    G.hold = 0;
    renderTray(); renderHint();
  }

  function fall(b) {
    const dir = b.o === 'H' ? (Math.random() < 0.5 ? -1 : 1) : (b.x < W / 2 ? -1 : 1);
    G.falls.push({ b: { ...b }, t0: performance.now(), dir });
  }

  function rotate(step = 1) {
    const o = C.ORIENTS;
    G.orient = o[(o.indexOf(G.orient) + step + 3) % 3];
    sfx.select();
    renderTray();
  }

  function selectBlock(id) {
    if (!canAct()) return;
    const onBoard = G.board.findIndex(b => b.id === id);
    if (onBoard >= 0) { liftBlock(onBoard); return; }
    G.hold = id;
    sfx.select();
    renderTray(); renderHint();
  }

  /* ---------- a card is complete when the building matches exactly ---------- */
  function check() {
    if (G.online) return;                       // online, the server checks the building
    if (!G.tn || !G.tn.card || !C.matches(G.board, G.tn.card)) return;
    G.busy = true;
    G.tn.completed.push(G.tn.card);
    sfx.done();
    toast(t('cardDone', { n: cardValue(G.tn.card) }), 'good');
    $('#card').classList.remove('flip');
    $('#card').classList.add('done');
    const bw = $('#boardWrap');
    bw.classList.remove('flash'); void bw.offsetWidth; bw.classList.add('flash');
    renderSide();
    setTimeout(() => {
      $('#card').classList.remove('done');
      G.busy = false;
      if (G.phase === 'build') nextCard();    // "dreht er die nächste Karte um"
    }, 700);
  }

  /* ---------- 3. time is up: scoring ---------- */
  function endTurn() {
    const tn = G.tn, p = player();
    G.phase = 'score';
    G.busy = false;
    sfx.buzzer();
    const lost = [];
    if (tn.card && !tn.completed.includes(tn.card)) lost.push({ card: tn.card, from: tn.from });
    p.pending.forEach(pc => lost.push(pc));                // unfulfilled rejected cards go to the discard pile
    p.pending = [];
    tn.completed.forEach(discard);
    lost.forEach(l => discard(l.card));
    const sum = tn.completed.reduce((s, c) => s + cardValue(c), 0);
    p.score += sum; p.cards += tn.completed.length; p.best = Math.max(p.best, sum);
    clearBoard(true);
    renderPlayers(); renderSide();
    const last = G.turn === G.players.length - 1 && G.round === G.rounds;
    const nextName = last ? '' : G.players[(G.turn + 1) % G.players.length].name;

    openModal({
      render() {
        const tens = Math.floor(sum / 10), ones = sum % 10;
        let k = 0;
        const chips = Array.from({ length: tens }, () => `<span class="chip ten" style="animation-delay:${(k++) * 70}ms">10</span>`).join('') +
                      Array.from({ length: ones }, () => `<span class="chip" style="animation-delay:${(k++) * 70}ms">1</span>`).join('');
        return `
          <p class="sub">${G.training ? esc(t('practice')) : esc(t('round', { r: G.round, n: G.rounds }))}</p>
          <h2>${esc(t('timeUp'))}</h2>
          <p><b>${esc(t('turnSum', { name: p.name, n: sum }))} ${esc(t('points'))}</b></p>
          <div class="score-cards">
            ${tn.completed.map(c => `<div class="sc-card ${c.level}"><img alt="" src="${R.cardImage(c)}"><b>${cardValue(c)}</b></div>`).join('')}
            ${lost.map(l => `<div class="sc-card lost ${l.card.level}"><span class="im"><img alt="" src="${R.cardImage(l.card)}"></span><small>${esc(t('unfinished'))}</small></div>`).join('')}
            ${!tn.completed.length && !lost.length ? `<p class="sub">${esc(t('builtNone'))}</p>` : ''}
          </div>
          <div class="chips">${chips}</div>
          <div class="big-sum">+${sum}</div>
          <div class="acts"><button class="btn primary big" id="nextBtn" autofocus>${esc(last ? t('showResult') : t('nextPlayer', { name: nextName }))}</button></div>`;
      },
      bind(box) {
        box.querySelector('#nextBtn').addEventListener('click', () => { closeModal(); advance(); });
        if (!this.played) { this.played = true; for (let i = 0; i < Math.min(sum, 12); i++) setTimeout(() => sfx.chip(i), 300 + i * 70); }
      }
    });
  }

  function advance() {
    G.turn++;
    if (G.turn >= G.players.length) { G.turn = 0; G.round++; }
    if (G.round > G.rounds) gameOver(); else startIntro();
  }

  /* ---------- 4. end of the game ---------- */
  function gameOver() {
    G.phase = 'over';
    renderPlayers(); renderBar();
    const ranked = G.players.slice().sort((a, b) => b.score - a.score || b.cards - a.cards);
    const top = ranked[0].score;
    const winners = ranked.filter(p => p.score === top);
    let isBest = false;
    if (G.training) {
      const best = store.get('best', 0);
      if (top > best) { store.set('best', top); isBest = top > 0; }
    }
    sfx.fanfare();
    confetti();
    openModal({
      cls: 'wide',
      render() {
        let head;
        if (G.training) head = `<h2>${esc(t('soloDone', { n: top }))}</h2><p class="sub">${esc(isBest ? t('newBest') : t('bestScore', { n: store.get('best', 0) }))}</p>`;
        else head = `<p class="sub">${esc(t('overTitle'))}</p><h2>${esc(winners.length > 1 ? t('tie', { names: winners.map(w => w.name).join(', ') }) : t('winner', { name: winners[0].name }))}</h2>`;
        return head + `
          <table class="rank">
            <thead><tr><th>${esc(t('colPlayer'))}</th><th class="n">${esc(t('colPts'))}</th><th class="n">${esc(t('colCards'))}</th><th class="n">${esc(t('colBest'))}</th></tr></thead>
            <tbody>${ranked.map((p, i) => `<tr class="${p.score === top ? 'win' : ''}"><td><span class="medal">${i + 1}</span>${esc(p.name)}</td><td class="n">${p.score}</td><td class="n">${p.cards}</td><td class="n">${p.best}</td></tr>`).join('')}</tbody>
          </table>
          <div class="acts">
            <button class="btn primary big" id="againBtn" autofocus>${esc(t('again'))}</button>
            <button class="btn ghost big" id="setupBtn">${esc(t('newSetup'))}</button>
          </div>`;
      },
      bind(box) {
        box.querySelector('#againBtn').addEventListener('click', () => { const tr = G.training; closeModal(); startGame(tr); });
        box.querySelector('#setupBtn').addEventListener('click', () => { closeModal(); toSetup(); });
      }
    });
  }

  function toSetup() {
    G = null;
    closeModal();
    showScreen('setup');
    renderBar(); renderBest();
  }

  function askQuit() {
    if (!G) return;
    if (G.online) {
      const prev = modalState;
      openModal({
        render: () => `<h2>${esc(t('leaveRoom'))}</h2><p>${esc(t('leaveAsk'))}</p>
          <div class="acts"><button class="btn primary" id="qYes">${esc(t('leaveRoom'))}</button><button class="btn ghost" id="qNo" autofocus>${esc(t('close'))}</button></div>`,
        bind(box) {
          box.querySelector('#qYes').addEventListener('click', () => { closeModal(); window.MNB.app.leaveRoom(); });
          box.querySelector('#qNo').addEventListener('click', () => { if (prev && G) openModal(prev); else closeModal(); });
        }
      });
      return;
    }
    const wasPaused = G.tn && G.tn.paused;
    if (G.phase === 'build' && !wasPaused) togglePause(true);
    openModal({
      render: () => `<h2>${esc(t('quit'))}</h2><p>${esc(t('quitAsk'))}</p>
        <div class="acts"><button class="btn primary" id="qYes">${esc(t('quit'))}</button><button class="btn ghost" id="qNo" autofocus>${esc(G.phase === 'build' ? t('resume') : t('close'))}</button></div>`,
      bind(box) {
        box.querySelector('#qYes').addEventListener('click', toSetup);
        box.querySelector('#qNo').addEventListener('click', () => {
          closeModal();
          if (G.phase === 'intro') startIntro();
          else if (G.phase === 'build' && !wasPaused) togglePause(false);
        });
      }
    });
  }

  function togglePause(force) {
    if (!G || G.phase !== 'build' || G.online) return;
    const tn = G.tn;
    const want = force ?? !tn.paused;
    if (want === tn.paused) return;
    if (want) { tn.left = Math.max(0, (tn.endAt - performance.now()) / 1000); tn.paused = true; }
    else { tn.endAt = performance.now() + tn.left * 1000; tn.paused = false; }
    $('#pauseCover').hidden = !tn.paused;
    $('#card').style.visibility = tn.paused ? 'hidden' : '';
    $('#pauseBtn').textContent = t(tn.paused ? 'resume' : 'pause');
  }

  function showRules() {
    const wasRunning = G && G.phase === 'build' && !G.tn.paused;
    if (wasRunning) togglePause(true);
    const prev = modalState;
    openModal({
      cls: 'wide rules',
      render: () => `<h2>${esc(t('rules'))}</h2>` +
        i18n.rules().map(([h, p]) => `<h3>${esc(h)}</h3><p>${esc(p)}</p>`).join('') +
        `<p class="keys">${esc(t('keys'))}</p><div class="acts"><button class="btn" id="rClose" autofocus>${esc(t('close'))}</button></div>`,
      bind(box) {
        box.querySelector('#rClose').addEventListener('click', () => {
          if (prev) openModal(prev); else closeModal();
          if (wasRunning) togglePause(false);
        });
      }
    });
  }

  /* ============================ RENDERING ============================ */
  function renderBar() {
    const mid = $('#barMid');
    if (!G) { mid.innerHTML = ''; return; }
    mid.innerHTML = `<span class="round">${esc(G.training ? t('practice') : t('round', { r: Math.min(G.round, G.rounds), n: G.rounds }))}</span>` +
      (G.online && !G.training ? `<span class="round code" title="${esc(t('roomCode'))}">${esc(G.code)}</span>` : '');
  }

  function renderPlayers() {
    const builder = G.phase === 'over' ? -1 : G.turn;
    const timerIdx = G.online ? G.timerKeeper : (G.players.length > 1 && builder >= 0 ? (builder + 1) % G.players.length : -1);
    const members = G.online && NET.state ? NET.state.room.members : [];
    $('#players').innerHTML = G.players.map((p, i) => {
      const m = members.find(x => x.userId === p.userId);
      const live = G.online ? `<i class="ol ${m && m.online ? 'on' : ''}" aria-label="${esc(t(m && m.online ? 'online' : 'offline'))}"></i>` : '';
      const role = p.left ? t('leftGame') : i === builder ? t('roleBuilder') : i === timerIdx && timerIdx !== builder ? t('roleTimer') : '';
      return `
      <div class="pchip ${i === builder ? 'on' : ''} ${p.left ? 'gone' : ''} ${G.online && p.userId === meId() ? 'me' : ''}" data-p="${i}">
        <span class="av" style="background:${p.color}">${esc(p.name.slice(0, 1).toUpperCase())}${live}</span>
        <span><span class="nm">${esc(p.name)}${G.online && p.userId === meId() ? ` <small>(${esc(t('you'))})</small>` : ''}</span><span class="role">${role ? esc(role) : '&nbsp;'}</span></span>
        ${G.kids ? `<span class="pend" style="background:${p.level === 'junior' ? 'var(--blue)' : 'var(--red)'}">${p.level === 'junior' ? '●' : '●'}</span>` : ''}
        ${p.pending.length ? `<span class="pend" title="${esc(t('pendingTitle'))}">+${p.pending.length}</span>` : ''}
        <span class="sc">${p.score}</span>
      </div>`;
    }).join('');
  }
  function bump(p) {
    renderPlayers();
    const el = $(`.pchip[data-p="${G.players.indexOf(p)}"]`);
    if (el) { el.classList.add('bump'); setTimeout(() => el.classList.remove('bump'), 600); }
  }

  function renderCardInfo() {
    if (!G) return;
    const tn = G.tn, card = tn && tn.card;
    const kind = $('#cardKind');
    kind.className = 'cardkind' + (card && card.colored ? ' color' : '');
    kind.textContent = card ? t(card.colored ? 'cardColor' : 'cardGrey') : '';
    const tag = $('#cardTag');
    tag.hidden = !(tn && tn.from);
    if (tn && tn.from) tag.textContent = t('fromPending', { name: tn.from });
    const deckCount = k => (G.online ? (G.decks[k] || 0) : G.decks[k].draw.length);
    if (G.kids) {
      $('#deckInfo').innerHTML = `<b class="easy">${deckCount('easy')}</b>${esc(t('deckEasy', { n: '' }).trim())} <b class="hard">${deckCount('hard')}</b>${esc(t('deckHard', { n: '' }).trim())}`;
    } else {
      $('#deckInfo').innerHTML = `<b>${deckCount('all')}</b>${esc(t('deck', { n: '' }).trim())}`;
    }
    const rb = $('#rejectBtn');
    rb.hidden = !G.reject || (G.online && !iAmBuilder());
    rb.disabled = !(G.phase === 'build' && tn && !tn.from);
    const p = player();
    const pend = G.phase === 'build' && p ? p.pending : [];
    $('#pendingBox').hidden = !pend.length;
    $('#pendingList').innerHTML = pend.map(pc => `<span class="tw ${pc.card.level}"><img alt="" src="${R.cardImage(pc.card)}"><span>${cardValue(pc.card)}</span></span>`).join('');
  }

  function renderSide() {
    if (!G) return;
    const tn = G.tn;
    const done = tn ? tn.completed : (G.online && G.phase === 'score' && G.last ? G.last.completed : []);
    $('#builtList').innerHTML = done.length
      ? done.map(c => `<span class="tw ${c.level}"><img alt="" src="${R.cardImage(c)}"><span>${cardValue(c)}</span></span>`).join('')
      : `<span class="none">${esc(t('builtNone'))}</span>`;
    const sum = done.reduce((s, c) => s + cardValue(c), 0);
    $('#turnPts').textContent = tn || done.length ? '+' + sum + ' ' + t('points') : '';
    $('#pauseBtn').textContent = t(tn && tn.paused ? 'resume' : 'pause');
    $('#pauseBtn').disabled = G.phase !== 'build';
    $('#pauseBtn').hidden = !!G.online;
    $('#quitBtn').textContent = t(G.online ? 'leaveRoom' : 'quit');
    updateTimer();
  }

  function renderHint() {
    if (!G) return;
    if (G.online && !iAmBuilder()) { $('#boardHint').textContent = G.phase === 'over' ? '' : t('watchHint'); return; }
    $('#boardHint').textContent = G.phase === 'build' && G.hold == null ? t('allUsed') : t('boardHint');
  }

  /** Online: everybody but the builder watches; the tray is switched off for them. */
  function renderWatch() {
    if (!G) return;
    const watching = !!G.online && G.phase === 'build' && !iAmBuilder() && G.turn >= 0;
    $('#watchCover').hidden = !watching;
    if (watching) $('#watchCover').textContent = t('watching', { name: G.players[G.turn].name });
    $('#tray').classList.toggle('off', !!G.online && !iAmBuilder());
  }

  /* ---------- tray of the 10 blocks ---------- */
  function buildTray() {
    const box = $('#blocks');
    box.innerHTML = C.BLOCK_COLORS.map((c, i) => `<button type="button" class="blk" data-id="${i}" aria-label="${c}"><canvas width="96" height="100"></canvas><kbd>${C.COLORS.indexOf(c) + 1}</kbd></button>`).join('');
  }
  function renderTray() {
    if (!G) return;
    const used = new Set(G.board.map(b => b.id));
    document.querySelectorAll('.blk').forEach(btn => {
      const id = +btn.dataset.id;
      btn.classList.toggle('used', used.has(id));
      btn.setAttribute('aria-pressed', String(G.hold === id));
      const cv = btn.querySelector('canvas');
      if (cv.dataset.o !== G.orient) { R.drawSwatch(cv, C.BLOCK_COLORS[id], G.orient); cv.dataset.o = G.orient; }
    });
    document.querySelectorAll('#orients button').forEach(b => b.setAttribute('aria-checked', String(b.dataset.o === G.orient)));
  }

  /* ---------- card ---------- */
  function sizeCanvas(cv) {
    const dpr = Math.min(2, window.devicePixelRatio || 1);
    const w = Math.round(cv.clientWidth * dpr), h = Math.round(cv.clientHeight * dpr);
    if (w && (cv.width !== w || cv.height !== h)) { cv.width = w; cv.height = h; return true; }
    return false;
  }
  function showCard(flip) {
    const card = G.tn && G.tn.card;
    const el = $('#card');
    el.style.visibility = '';
    const cv = $('#cardCanvas');
    sizeCanvas(cv);
    if (card) R.drawCard(cv, card); else cv.getContext('2d').clearRect(0, 0, cv.width, cv.height);
    const cls = card ? (card.level === 'easy' ? 'blue' : 'red') : '';
    ['ptL', 'ptR'].forEach(id => { const s = $('#' + id); s.textContent = card ? cardValue(card) : ''; s.className = 'pt ' + (id === 'ptL' ? 'tl ' : 'tr ') + cls; });
    el.style.background = '';
    if (flip) { el.classList.remove('flip'); void el.offsetWidth; el.classList.add('flip'); }
  }
  function showCardBack() {
    const el = $('#card');
    const cv = $('#cardCanvas');
    sizeCanvas(cv);
    const ctx = cv.getContext('2d');
    ctx.clearRect(0, 0, cv.width, cv.height);
    ['ptL', 'ptR'].forEach(id => { $('#' + id).textContent = ''; });
    el.style.background = 'repeating-linear-gradient(45deg,#2a52c9 0 14px,#234ab8 14px 28px)';
    ctx.fillStyle = '#fff';
    ctx.font = `${Math.round(cv.height * 0.16)}px 'Alfa Slab One', Georgia, serif`;
    ctx.textAlign = 'center'; ctx.textBaseline = 'middle';
    ctx.fillText("Make 'N' Break", cv.width / 2, cv.height / 2);
  }

  /* ---------- timer dial ---------- */
  function buildDial() {
    const g = $('#tTicks');
    let s = '';
    for (let i = 0; i < 60; i++) {
      const a = (i / 60) * Math.PI * 2;
      const r1 = i % 5 ? 82 : 78, r2 = 87;
      s += `<line x1="${100 + Math.sin(a) * r1}" y1="${112 - Math.cos(a) * r1}" x2="${100 + Math.sin(a) * r2}" y2="${112 - Math.cos(a) * r2}" stroke="#0e1f5c" stroke-width="${i % 5 ? 1.2 : 2.4}" stroke-linecap="round"/>`;
    }
    g.innerHTML = s;
  }
  function fmt(sec) { sec = Math.ceil(sec); return Math.floor(sec / 60) + ':' + String(sec % 60).padStart(2, '0'); }
  function updateTimer() {
    const tn = G && G.tn;
    const arc = $('#tArc');
    if (!tn) {
      $('#tNum').textContent = '0:00';
      $('#tSet').textContent = '';
      arc.setAttribute('stroke-dasharray', '0 1000');
      $('#timer').classList.remove('urgent');
      return;
    }
    const left = tn.paused ? tn.left : Math.max(0, (tn.endAt - performance.now()) / 1000);
    $('#tNum').textContent = fmt(left);
    $('#tSet').textContent = `● ${tn.roll} · ${tn.dur} s`;
    arc.setAttribute('stroke-dasharray', `${(left / tn.dur) * 1000} 1000`);
    $('#timer').classList.toggle('urgent', left <= 10 && G.phase === 'build');
  }

  /* ---------- the build table ---------- */
  const view = { cell: 20, ox: 0, gy: 0, cw: 0, ch: 0 };
  function layoutBoard() {
    const cv = $('#board');
    const dpr = Math.min(2, window.devicePixelRatio || 1);
    view.cw = cv.clientWidth; view.ch = cv.clientHeight;
    if (!view.cw) return;
    cv.width = Math.round(view.cw * dpr); cv.height = Math.round(view.ch * dpr);
    view.dpr = dpr;
    view.cell = Math.min(view.cw / (W + 0.5), view.ch / (H + 0.9));
    view.ox = (view.cw - W * view.cell) / 2 - view.cell * 0.1;
    view.gy = view.ch - view.cell * 0.55;
  }

  function drawBoard(now) {
    const cv = $('#board');
    if (!G || !view.cw) return;
    const ctx = cv.getContext('2d');
    const { cell, ox, gy, cw, ch } = view;
    ctx.setTransform(view.dpr, 0, 0, view.dpr, 0, 0);
    ctx.fillStyle = '#f6f8fc';
    ctx.fillRect(0, 0, cw, ch);
    // grid
    ctx.strokeStyle = '#e3e8f2';
    ctx.lineWidth = 1;
    ctx.beginPath();
    for (let x = 0; x <= W; x++) { ctx.moveTo(ox + x * cell + 0.5, gy - H * cell); ctx.lineTo(ox + x * cell + 0.5, gy); }
    for (let y = 0; y <= H; y++) { ctx.moveTo(ox, gy - y * cell + 0.5); ctx.lineTo(ox + W * cell, gy - y * cell + 0.5); }
    ctx.stroke();
    // table top
    const wood = ctx.createLinearGradient(0, gy, 0, ch);
    wood.addColorStop(0, '#d3a466'); wood.addColorStop(1, '#a8743a');
    ctx.fillStyle = wood; ctx.fillRect(0, gy, cw, ch - gy);
    ctx.fillStyle = 'rgba(255,255,255,.35)'; ctx.fillRect(0, gy, cw, 2);

    const o = { cell, ox, gy };
    const blocks = G.board.map(b => {
      const p = b.t0 ? Math.min(1, (now - b.t0) / 140) : 1;
      return p < 1 ? { ...b, lift: (1 - p) * 0.7 } : b;
    });
    R.drawBlocks(ctx, blocks, o);

    if (canAct() && G.hover) {
      const i = blockAt(G.hover);
      if (i >= 0) {
        R.outline(ctx, G.board[i], o, '#1d3fae', true);
        cv.classList.add('lift');
      } else {
        cv.classList.remove('lift');
        if (G.hold != null) {
          const res = C.resolvePlacement(G.orient, G.hover.cx, G.hover.cy, G.board, W, H);
          if (res.ok) {
            const ghost = { ...res.block, c: C.BLOCK_COLORS[G.hold], seed: G.hold * 17 + 3 };
            R.drawBlocks(ctx, [ghost], { ...o, alpha: 0.5 });
            R.outline(ctx, ghost, o, res.stable ? '#1f9a50' : '#e2402e', !res.stable);
            if (!res.stable) {
              const g = R.geom(ghost, cell, ox, gy);
              ctx.fillStyle = '#e2402e';
              ctx.font = `800 ${Math.round(cell * 0.8)}px system-ui, sans-serif`;
              ctx.textAlign = 'center'; ctx.textBaseline = 'middle';
              ctx.fillText('!', g.x + g.w / 2, g.y + g.h / 2);
            }
          }
        }
      }
    }

    // blocks tumbling away
    G.falls = G.falls.filter(f => now - f.t0 < 750);
    for (const f of G.falls) {
      const p = (now - f.t0) / 750;
      const g = R.geom(f.b, cell, ox, gy);
      const px = f.dir > 0 ? g.x + g.w : g.x, py = g.y + g.h;
      ctx.save();
      ctx.globalAlpha = 1 - p;
      ctx.translate(px + f.dir * p * cell * 1.2, py + p * p * cell * 5);
      ctx.rotate(f.dir * p * p * 2.2);
      ctx.translate(-px, -py);
      R.drawBlocks(ctx, [{ ...f.b, t0: 0 }], o);
      ctx.restore();
    }
  }

  function pointerCell(e) {
    const r = $('#board').getBoundingClientRect();
    const x = e.clientX - r.left, y = e.clientY - r.top;
    const cx = Math.floor((x - view.ox) / view.cell);
    const cy = Math.floor((view.gy - y) / view.cell);
    if (cx < 0 || cx >= W || cy >= H + 1) return null;
    return { cx, cy: Math.max(0, Math.min(H - 1, cy)) };
  }

  function bindBoard() {
    const cv = $('#board');
    cv.addEventListener('pointermove', e => { if (G) G.hover = pointerCell(e); });
    cv.addEventListener('pointerleave', e => { if (G && e.pointerType === 'mouse') G.hover = null; });
    cv.addEventListener('pointerdown', e => {
      if (!G) return;
      audio.unlock();
      G.hover = pointerCell(e);
      if (e.pointerType !== 'mouse') cv.setPointerCapture(e.pointerId);
    });
    cv.addEventListener('pointerup', e => {
      if (!G || e.button !== 0) return;
      G.hover = pointerCell(e);
      act();
      if (e.pointerType !== 'mouse') G.hover = null;
    });
    cv.addEventListener('contextmenu', e => {
      e.preventDefault();
      if (!canAct()) return;
      G.hover = pointerCell(e);
      const i = blockAt(G.hover);
      if (i >= 0) liftBlock(i); else rotate(1);
    });
    cv.addEventListener('wheel', e => { if (canAct()) { e.preventDefault(); rotate(e.deltaY > 0 ? 1 : -1); } }, { passive: false });

    $('#blocks').addEventListener('click', e => { const b = e.target.closest('.blk'); if (b) selectBlock(+b.dataset.id); });
    $('#orients').addEventListener('click', e => { const b = e.target.closest('button'); if (b && G) { G.orient = b.dataset.o; sfx.select(); renderTray(); } });
    $('#undoBtn').addEventListener('click', undo);
    $('#clearBtn').addEventListener('click', () => {
      if (!canAct()) return;
      clearBoard(false);
      if (G.online) send({ type: 'clear' });
    });
    $('#rejectBtn').addEventListener('click', rejectCard);
    $('#pauseBtn').addEventListener('click', () => togglePause());
    $('#quitBtn').addEventListener('click', askQuit);

    document.addEventListener('keydown', e => {
      if (e.target.closest('input')) return;
      if (e.key === 'Escape') {
        if (modalState && G && G.tn && G.tn.paused && G.phase === 'build' && !$('#overlay').hidden) return;
        if (G && G.phase === 'build') { togglePause(); e.preventDefault(); }
        return;
      }
      if (!canAct() || modalState) return;
      const h = G.hover || (G.hover = { cx: 6, cy: H - 1 });
      const k = e.key.toLowerCase();
      if (k === 'arrowleft') h.cx = Math.max(0, h.cx - 1);
      else if (k === 'arrowright') h.cx = Math.min(W - 1, h.cx + 1);
      else if (k === 'arrowup') h.cy = Math.min(H - 1, h.cy + 1);
      else if (k === 'arrowdown') h.cy = Math.max(0, h.cy - 1);
      else if (k === 'enter' || k === ' ') act();
      else if (k === 'r') rotate(1);
      else if (k === 'z' || k === 'backspace') undo();
      else if (k >= '1' && k <= '5') { const id = nextFree(C.COLORS[+k - 1]); if (id != null && C.BLOCK_COLORS[id] === C.COLORS[+k - 1]) selectBlock(id); }
      else return;
      e.preventDefault();
    });
  }

  /* ---------- confetti made of tiny blocks ---------- */
  function confetti() {
    const cv = $('#fx');
    const ctx = cv.getContext('2d');
    cv.width = innerWidth; cv.height = innerHeight;
    const cols = Object.values(R.PAL).slice(0, 5);
    const parts = Array.from({ length: 140 }, () => ({
      x: Math.random() * cv.width, y: -20 - Math.random() * cv.height * 0.5,
      vx: (Math.random() - 0.5) * 3, vy: 2 + Math.random() * 3,
      a: Math.random() * 6, va: (Math.random() - 0.5) * 0.2,
      w: 8 + Math.random() * 14, h: 6 + Math.random() * 4, c: cols[Math.floor(Math.random() * cols.length)]
    }));
    const t0 = performance.now();
    (function frame(now) {
      ctx.clearRect(0, 0, cv.width, cv.height);
      for (const p of parts) {
        p.x += p.vx; p.y += p.vy; p.a += p.va; p.vy += 0.03;
        ctx.save(); ctx.translate(p.x, p.y); ctx.rotate(p.a);
        ctx.fillStyle = p.c[0]; ctx.fillRect(-p.w / 2, -p.h / 2, p.w, p.h);
        ctx.fillStyle = p.c[1]; ctx.fillRect(-p.w / 2, -p.h / 2, p.w, 2);
        ctx.restore();
      }
      if (now - t0 < 4200) requestAnimationFrame(frame); else ctx.clearRect(0, 0, cv.width, cv.height);
    })(t0);
  }

  /* ============================ ONLINE MIRROR ============================ */
  /** Server time (ms since 1970) → this page's performance.now() clock. */
  function serverToLocal(ms) { return performance.now() + (ms - (Date.now() + NET.offset)); }

  /** Sends one move of the builder. The answer arrives as a new state on the live stream. */
  function send(action) {
    if (!G || !G.online) return;
    const code = G.code;
    NET.inflight++;
    api.post('/api/rooms/' + encodeURIComponent(code) + '/action', action)
      .catch(e => toast(i18n.err(e.code), 'bad'))
      .finally(() => {
        NET.inflight = Math.max(0, NET.inflight - 1);
        // the last state may have arrived while the move was on its way: show the server's truth now
        if (!NET.inflight && G && G.online && G.code === code && NET.state && NET.state.game) {
          applyServerBoard(NET.state.game.board);
          fixHold(); renderTray(); renderHint();
        }
      });
  }

  function applyServerBoard(list) {
    const old = new Map(G.board.map(b => [b.id, b]));
    G.board = (list || []).map(s => {
      const o = old.get(s.id);
      const same = o && o.x === s.x && o.y === s.y && o.o === s.o;
      return { id: s.id, o: s.o, x: s.x, y: s.y, c: s.c, seed: s.id * 17 + 3, t0: same ? o.t0 : performance.now() };
    });
    G.history = G.history.filter(id => G.board.some(b => b.id === id));
  }

  function fixHold() {
    if (G.hold != null && G.board.some(b => b.id === G.hold)) G.hold = null;
    if (G.hold == null) G.hold = nextFree();
  }

  /** Called by app.js with every state the server pushes for the room. */
  function syncOnline(state, me) {
    NET.me = me;
    NET.state = state;
    NET.offset = state.serverNow - Date.now();
    const g = state.game, room = state.room;
    if (!g) return;
    if (!G || !G.online || G.code !== room.code) {
      closeModal();
      G = { online: true, code: room.code, players: [], decks: {}, board: [], hold: 0, orient: 'H', hover: null,
            history: [], falls: [], busy: false, tn: null, phase: null, turn: 0, round: 1, rounds: 1, timerKeeper: -1 };
      Object.assign(NET, { inflight: 0, phaseKey: '', cardKey: null, rollAnimated: false, doneFx: false, overShown: false, scoreKey: '' });
      showScreen('game');
      $('#gameChat').hidden = false;
      buildTray();
      resizeAll();
    }
    const prevPhase = G.phase;
    Object.assign(G, {
      players: g.players, kids: g.settings.kids, reject: g.settings.reject, training: g.settings.training,
      rounds: g.rounds, round: g.round, turn: g.turn, timerKeeper: g.timerKeeper, phase: g.phase,
      decks: g.decks, last: g.last, ranking: g.ranking, winners: g.winners, finish: state.finish || {},
      deadline: g.deadline ? serverToLocal(g.deadline) : 0
    });
    if (g.phase === 'build' && g.tn) {
      const endAt = serverToLocal(g.tn.endsAt);
      const keep = G.tn && prevPhase === 'build' ? G.tn : { lastSec: Math.ceil((endAt - performance.now()) / 1000) };
      G.tn = Object.assign(keep, { roll: g.tn.roll, dur: g.tn.dur, endAt, completed: g.tn.completed, card: g.tn.card, from: g.tn.from, paused: false });
    } else {
      G.tn = null;
    }
    G.intro = g.phase === 'intro' && g.tn ? { roll: g.tn.roll, dur: g.tn.dur } : null;
    if (!NET.inflight) applyServerBoard(g.board);

    for (const ev of state.events || []) onNetEvent(ev);

    const key = g.phase + ':' + g.round + ':' + g.turn;
    if (key !== NET.phaseKey) { NET.phaseKey = key; onPhaseChange(); }
    else if (modalState && modalState.online) drawModal();

    const cardKey = G.tn && G.tn.card ? G.tn.card.id + ':' + G.tn.completed.length + ':' + (G.tn.from || '') : null;
    if (cardKey !== NET.cardKey) {
      NET.cardKey = cardKey;
      if (cardKey) {
        if (NET.doneFx) { NET.doneFx = false; setTimeout(() => { if (G && G.online && G.tn) { $('#card').classList.remove('done'); showCard(true); } }, 650); }
        else showCard(true);
      }
    }
    if (G.phase === 'build') fixHold();
    renderPlayers(); renderBar(); renderCardInfo(); renderSide(); renderHint(); renderTray(); renderWatch();
  }

  function onNetEvent(ev) {
    const mine = iAmBuilder();
    switch (ev.type) {
      case 'rolled': NET.rollAnimated = false; NET.rollFace = DIE_FACES.indexOf(ev.value) + (Math.random() < 0.5 ? 0 : 3); sfx.dice(); break;
      case 'start': sfx.start(); break;
      case 'placed': if (!mine) sfx.place(); break;
      case 'toppled': if (!mine) sfx.topple(); break;
      case 'lifted':
        if (!mine) { sfx.lift(); if (ev.fallen) { sfx.topple(); toast(t('collapse', { n: ev.fallen }), 'bad'); } }
        break;
      case 'cardDone': {
        NET.doneFx = true;
        sfx.done();
        toast(t('cardDone', { n: ev.points }), 'good');
        $('#card').classList.remove('flip');
        $('#card').classList.add('done');
        const bw = $('#boardWrap');
        bw.classList.remove('flash'); void bw.offsetWidth; bw.classList.add('flash');
        G.busy = true;
        setTimeout(() => { if (G) G.busy = false; }, 650);
        break;
      }
      case 'rejected':
        sfx.chip();
        toast(t(ev.free ? 'rejectFree' : 'rejectChip', { name: ev.to }), 'info');
        $('#card').classList.add('shake');
        setTimeout(() => $('#card').classList.remove('shake'), 400);
        break;
      case 'reshuffle': toast(t('reshuffle'), 'info'); break;
      case 'timeUp': sfx.buzzer(); break;
      default: break;
    }
  }

  function onPhaseChange() {
    if (G.phase === 'intro') {
      G.board = []; G.history = []; G.hold = 0; G.orient = 'H';
      NET.rollAnimated = !!(G.intro && G.intro.roll);         // joined after the roll: no animation
      NET.rollFace = G.intro && G.intro.roll ? DIE_FACES.indexOf(G.intro.roll) : 0;
      showCardBack();
      openOnlineIntro();
    } else if (G.phase === 'build') {
      if (modalState && modalState.online) closeModal();
      G.hold = nextFree(); G.orient = 'H';
      if (iAmBuilder()) { toast(t('yourTurn'), 'good'); $('#board').focus({ preventScroll: true }); }
    } else if (G.phase === 'score') {
      showCardBack();
      openOnlineScore();
    } else if (G.phase === 'over') {
      showCardBack();
      openOnlineOver();
    }
  }

  function openOnlineIntro() {
    openModal({
      online: true,
      render() {
        const p = G.players[G.turn], keeper = G.players[G.timerKeeper] || p, me = meId();
        const iRun = p.userId === me || keeper.userId === me;
        const rolled = !!(G.intro && G.intro.roll);
        const showResult = rolled && NET.rollAnimated;
        const r = { face: NET.rollFace, spins: 2 };
        let line;
        if (p.userId === me) line = t('onlineIntroYou');
        else if (keeper.userId === me) line = t('onlineIntroKeeper', { name: p.name });
        else line = t('onlineIntroWait', { name: keeper.name });
        return `
          <p class="sub">${G.training ? esc(t('practice')) : esc(t('round', { r: G.round, n: G.rounds }))}</p>
          <h2>${esc(p.userId === me ? t('yourTurn') : t('introTitle', { name: p.name }))}</h2>
          <p>${esc(line)}</p>
          ${p.pending.length ? `<p><b style="color:var(--red)">${esc(t('introPending', { n: p.pending.length }))}</b></p>` : ''}
          <div class="dicebox">
            <div class="die"><div class="cube" id="cube" style="transform:${showResult ? spinTransform(r) : 'rotateX(-20deg) rotateY(25deg)'}">
              ${DIE_FACES.map((v, i) => `<div class="face f${i}">${v}</div>`).join('')}
            </div></div>
            <div class="rollres">${showResult ? esc(t('rolled', { d: G.intro.roll, s: G.intro.dur })) : ''}</div>
          </div>
          <div class="acts">
            ${iRun ? (rolled ? `<button class="btn primary big" id="goBtn" ${showResult ? 'autofocus' : 'disabled'}>${esc(t('startTimer'))}</button>`
                             : `<button class="btn big" id="rollBtn" autofocus>${esc(t('roll'))}</button>`) : ''}
          </div>
          <p class="sub autoline" id="autoLine"></p>`;
      },
      bind(box) {
        const rolled = !!(G.intro && G.intro.roll);
        if (rolled && !NET.rollAnimated) {
          const cube = box.querySelector('#cube');
          requestAnimationFrame(() => { cube.style.transform = spinTransform({ face: NET.rollFace, spins: 2 }); });
          NET.rollAnimated = true;
          setTimeout(() => { if (modalState && modalState.online && G && G.phase === 'intro') drawModal(); }, 1200);
        }
        const rb = box.querySelector('#rollBtn');
        rb && rb.addEventListener('click', () => { rb.disabled = true; send({ type: 'roll' }); });
        const gb = box.querySelector('#goBtn');
        gb && gb.addEventListener('click', () => { gb.disabled = true; send({ type: 'start' }); });
      }
    });
  }

  function cardValueOnline(c) { return G.kids ? 1 : c.points; }

  function openOnlineScore() {
    const L = G.last;
    if (!L) return;
    const key = NET.phaseKey;
    openModal({
      online: true,
      render() {
        const p = G.players[L.player] || { name: L.name };
        const sum = L.sum, tens = Math.floor(sum / 10), ones = sum % 10;
        let k = 0;
        const chips = Array.from({ length: tens }, () => `<span class="chip ten" style="animation-delay:${(k++) * 70}ms">10</span>`).join('') +
                      Array.from({ length: ones }, () => `<span class="chip" style="animation-delay:${(k++) * 70}ms">1</span>`).join('');
        const inGame = G.players.some(x => x.userId === meId() && !x.left);
        return `
          <p class="sub">${G.training ? esc(t('practice')) : esc(t('round', { r: G.round, n: G.rounds }))}</p>
          <h2>${esc(t('timeUp'))}</h2>
          <p><b>${esc(t('turnSum', { name: p.name, n: sum }))} ${esc(t('points'))}</b></p>
          <div class="score-cards">
            ${L.completed.map(c => `<div class="sc-card ${c.level}"><img alt="" src="${R.cardImage(c)}"><b>${cardValueOnline(c)}</b></div>`).join('')}
            ${L.lost.map(l => `<div class="sc-card lost ${l.card.level}"><span class="im"><img alt="" src="${R.cardImage(l.card)}"></span><small>${esc(t('unfinished'))}</small></div>`).join('')}
            ${!L.completed.length && !L.lost.length ? `<p class="sub">${esc(t('builtNone'))}</p>` : ''}
          </div>
          <div class="chips">${chips}</div>
          <div class="big-sum">+${sum}</div>
          <div class="acts">${inGame ? `<button class="btn primary big" id="nextBtn" autofocus>${esc(t('continue'))}</button>` : ''}</div>
          <p class="sub autoline" id="autoLine"></p>`;
      },
      bind(box) {
        const nb = box.querySelector('#nextBtn');
        nb && nb.addEventListener('click', () => { nb.disabled = true; send({ type: 'next' }); });
        if (NET.scoreKey !== key) {
          NET.scoreKey = key;
          for (let i = 0; i < Math.min(L.sum, 12); i++) setTimeout(() => sfx.chip(i), 300 + i * 70);
        }
      }
    });
  }

  function openOnlineOver() {
    if (!NET.overShown) { NET.overShown = true; sfx.fanfare(); confetti(); }
    openModal({
      online: true,
      cls: 'wide',
      render() {
        const ranked = (G.ranking || []).map(i => G.players[i]);
        const winners = (G.winners || []).map(i => G.players[i]);
        const top = ranked.length ? ranked[0].score : 0;
        const room = NET.state.room;
        const isHost = room.hostId === meId();
        let head;
        if (G.training) {
          head = `<h2>${esc(t('soloDone', { n: top }))}</h2>` + (G.finish.trainingRecord ? `<p class="sub"><b>${esc(t('trainingRecord'))}</b></p>` : '');
        } else {
          head = `<p class="sub">${esc(t('overTitle'))}</p><h2>${esc(winners.length > 1 ? t('tie', { names: winners.map(w => w.name).join(', ') })
                 : winners.length ? t('winner', { name: winners[0].name }) : t('overTitle'))}</h2>`;
        }
        const acts = G.training
          ? `<button class="btn primary big" id="againBtn" autofocus>${esc(t('trainingAgain'))}</button><button class="btn ghost big" id="homeBtn2">${esc(t('home'))}</button>`
          : (isHost ? `<button class="btn primary big" id="lobbyBtn" autofocus>${esc(t('backLobby'))}</button>` : '') +
            `<button class="btn ghost big" id="leaveBtn">${esc(t('leaveRoom'))}</button>`;
        return head + `
          <table class="rank">
            <thead><tr><th>${esc(t('colPlayer'))}</th><th class="n">${esc(t('colPts'))}</th><th class="n">${esc(t('colCards'))}</th><th class="n">${esc(t('colBest'))}</th></tr></thead>
            <tbody>${ranked.map((p, i) => `<tr class="${winners.includes(p) ? 'win' : ''}"><td><span class="medal">${i + 1}</span>${esc(p.name)}${p.left ? ` <small class="sub">(${esc(t('leftGame'))})</small>` : ''}</td><td class="n">${p.score}</td><td class="n">${p.cards}</td><td class="n">${p.best}</td></tr>`).join('')}</tbody>
          </table>
          ${!G.training && !isHost ? `<p class="sub">${esc(t('waitRematch'))}</p>` : ''}
          <div class="acts">${acts}</div>`;
      },
      bind(box) {
        const app = window.MNB.app;
        const q = s => box.querySelector(s);
        q('#againBtn') && q('#againBtn').addEventListener('click', () => app.startTraining());
        q('#homeBtn2') && q('#homeBtn2').addEventListener('click', () => app.leaveRoom());
        q('#lobbyBtn') && q('#lobbyBtn').addEventListener('click', () => app.backToLobby());
        q('#leaveBtn') && q('#leaveBtn').addEventListener('click', () => app.leaveRoom());
      }
    });
  }

  /** Leaves the online game view (the app decides where to go next). */
  function leaveOnline() {
    if (G && G.online) { G = null; closeModal(); }
    NET.state = null;
    $('#gameChat').hidden = true;
    renderBar();
  }

  /* ============================ MAIN LOOP ============================ */
  function loop(now) {
    if (G && G.phase === 'build' && G.tn && !G.tn.paused) {
      const left = (G.tn.endAt - now) / 1000;
      const sec = Math.ceil(left);
      if (sec < G.tn.lastSec) { G.tn.lastSec = sec; if (sec <= 10 && sec > 0) sfx.tick(sec <= 5); }
      if (left <= 0 && !G.online) endTurn();
    }
    if (G && G.online && G.deadline) {
      const el = document.getElementById('autoLine');
      if (el) el.textContent = t(G.phase === 'intro' ? 'autoStart' : 'autoNext', { s: Math.max(0, Math.ceil((G.deadline - now) / 1000)) });
    }
    if (G && !$('#game').hidden) { drawBoard(now); updateTimer(); }
    else drawDemo(now);
    requestAnimationFrame(loop);
  }

  function resizeAll() {
    layoutBoard();
    if (G && G.tn && G.tn.card) showCard(false);
    else if (G) showCardBack();
  }

  /* ============================ BOOT ============================ */
  function boot() {
    i18n.setLang(settings.lang);
    audio.setEnabled(settings.sound);
    $('#soundBtn').setAttribute('aria-pressed', String(settings.sound));
    $('#soundBtn').addEventListener('click', () => {
      settings.sound = !settings.sound; save();
      audio.setEnabled(settings.sound);
      $('#soundBtn').setAttribute('aria-pressed', String(settings.sound));
      if (settings.sound) sfx.select();
    });
    $('#langSeg').addEventListener('click', e => {
      const b = e.target.closest('[data-lang]');
      if (b) { settings.lang = b.dataset.lang; save(); applyI18n(); }
    });
    $('#rulesBtn').addEventListener('click', showRules);
    $('#homeBtn').addEventListener('click', () => {
      if (G && G.online) askQuit();
      else if (G && G.phase !== 'over') askQuit();
      else if (G) toSetup();
      else if (window.MNB.app) window.MNB.app.go('');
    });
    bindSetup();
    bindBoard();
    buildDial();
    applyI18n();

    const ro = new ResizeObserver(() => resizeAll());
    ro.observe($('#boardWrap'));
    ro.observe($('#card'));

    // generate the 80 cards after the first paint
    setTimeout(() => {
      DECK = C.generateDeck(2004);
      setupDemo();
      demo.t0 = performance.now();
      requestAnimationFrame(loop);
    }, 30);
  }

  // used by app.js (accounts, lobby, …) and by automated tests
  window.MNB.game = {
    syncOnline, leaveOnline, showScreen, toast, openModal, closeModal, esc, sfx,
    get active() { return G; }, isLocal: () => !!(G && !G.online), toSetup
  };
  window.MNB.debug = { get G() { return G; }, get NET() { return NET; }, get view() { return view; }, get deck() { return DECK; }, W, H };

  boot();
})();
