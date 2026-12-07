/* =====================================================================
 * Make 'N' Break — the online part of the page:
 *   accounts, home (online / same screen), lobby with chat, leaderboard,
 *   profiles, admin dashboard. The game itself is drawn by game.js.
 * Routes live in the address bar hash: #room-ABCD, #leaderboard, #profile,
 * #player-<id>, #admin (empty = home).
 * ===================================================================== */
(function () {
  'use strict';
  const { i18n, api, game } = window.MNB;
  const { t } = i18n;
  const $ = s => document.querySelector(s);
  const esc = game.esc;

  const S = {
    me: null,            // logged-in user, or null
    view: 'home',
    tab: load('tab', 'online'),
    authMode: 'login',
    room: null,          // code of the room we sit in
    roomState: null,     // last state pushed by the server
    stream: null,
    lost: false,
    lobbyFor: null,      // code the lobby skeleton was built for
    lbBy: 'wins',
    openRooms: [],
    stats: null,
    adminQ: ''
  };

  function load(k, d) { try { const v = localStorage.getItem('mnb.' + k); return v == null ? d : JSON.parse(v); } catch (e) { return d; } }
  function store(k, v) { try { localStorage.setItem('mnb.' + k, JSON.stringify(v)); } catch (e) { /* storage unavailable */ } }

  const toast = (m, k) => game.toast(m, k);
  const fail = e => toast(i18n.err(e && e.code ? e.code : 'serverError'), 'bad');
  const locale = () => (i18n.getLang() === 'de' ? 'de-DE' : 'en-GB');
  const fmtDate = ms => new Intl.DateTimeFormat(locale(), { dateStyle: 'medium' }).format(new Date(ms));
  const fmtWhen = ms => new Intl.DateTimeFormat(locale(), { dateStyle: 'short', timeStyle: 'short' }).format(new Date(ms));
  const initial = name => esc(String(name || '?').trim().slice(0, 1).toUpperCase());
  const enc = encodeURIComponent;
  /** The room we sit in (also after a page reload, before reconnecting). */
  const currentRoom = () => S.room || (S.me && S.me.room) || null;

  function go(hash) {
    const target = hash ? '#' + hash : '';
    if (location.hash === target || (!hash && !location.hash)) route();
    else location.hash = target;
  }

  /* ============================ header: account ============================ */
  function renderAccount() {
    const btn = $('#acctBtn'), menu = $('#acctMenu');
    if (!S.me) {
      btn.innerHTML = `<span class="acct-login">${esc(t('login'))}</span>`;
      btn.setAttribute('aria-haspopup', 'false');
      menu.hidden = true;
    } else {
      btn.innerHTML = `<span class="acct-av">${initial(S.me.displayName)}</span><span class="acct-nm">${esc(S.me.displayName)}</span>`;
      btn.setAttribute('aria-haspopup', 'menu');
      menu.innerHTML = `
        <a role="menuitem" href="#profile">${esc(t('profile'))}</a>
        <a role="menuitem" href="#leaderboard">${esc(t('leaderboard'))}</a>
        ${S.me.role === 'admin' ? `<a role="menuitem" href="#admin">${esc(t('adminPanel'))}</a>` : ''}
        <button type="button" role="menuitem" id="logoutBtn">${esc(t('logout'))}</button>`;
      menu.querySelector('#logoutBtn').addEventListener('click', logout);
    }
    renderRoomPill();
  }

  function renderRoomPill() {
    const pill = $('#roomPill');
    const code = currentRoom();
    const show = !!(S.me && code && S.view !== 'room');
    pill.hidden = !show;
    if (show) { pill.href = '#room-' + code; pill.textContent = t('resume', { code }); }
  }

  function bindAccount() {
    const btn = $('#acctBtn'), menu = $('#acctMenu');
    btn.addEventListener('click', () => {
      if (!S.me) { S.tab = 'online'; S.authMode = 'login'; go(''); setTimeout(() => { const u = $('#authUser'); u && u.focus(); }, 50); return; }
      menu.hidden = !menu.hidden;
      btn.setAttribute('aria-expanded', String(!menu.hidden));
    });
    document.addEventListener('click', e => {
      if (!menu.hidden && !e.target.closest('#acct')) { menu.hidden = true; btn.setAttribute('aria-expanded', 'false'); }
    });
    menu.addEventListener('click', e => { if (e.target.closest('a')) { menu.hidden = true; btn.setAttribute('aria-expanded', 'false'); } });
    $('#boardBtn').addEventListener('click', () => guardLocal(() => go('leaderboard')));
  }

  async function refreshMe() {
    try {
      const r = await api.get('/api/me');
      S.me = r.user && r.user.id ? r.user : null;
    } catch (e) { S.me = null; }
    renderAccount();
    return S.me;
  }

  async function logout() {
    try { await api.post('/api/auth/logout'); } catch (e) { /* logged out anyway */ }
    cleanupRoom();
    S.me = null;
    renderAccount();
    go('');
  }

  /** A local game is running: ask before leaving it. */
  function guardLocal(fn) {
    if (!game.isLocal() || game.active.phase === 'over') { if (game.isLocal()) game.toSetup(); fn(); return; }
    confirmBox(t('quitAsk'), () => { game.toSetup(); fn(); });
  }

  function confirmBox(text, onYes) {
    game.openModal({
      render: () => `<p>${esc(text)}</p><div class="acts"><button class="btn primary" id="cYes">${esc(t('confirm'))}</button><button class="btn ghost" id="cNo" autofocus>${esc(t('cancel'))}</button></div>`,
      bind(box) {
        box.querySelector('#cYes').addEventListener('click', () => { game.closeModal(); onYes(); });
        box.querySelector('#cNo').addEventListener('click', () => game.closeModal());
      }
    });
  }

  /* ============================ home ============================ */
  function showHome() {
    S.view = 'home';
    if (!game.active) game.showScreen('setup');
    renderTabs();
    renderOnlinePane();
    renderRoomPill();
    loadStats();
    if (S.me && S.tab === 'online') loadOpenRooms();
  }

  function renderTabs() {
    document.querySelectorAll('#modeTabs [data-tab]').forEach(b => {
      const on = b.dataset.tab === S.tab;
      b.setAttribute('aria-selected', String(on));
      b.tabIndex = on ? 0 : -1;
    });
    $('#onlinePane').hidden = S.tab !== 'online';
    $('#setupForm').hidden = S.tab !== 'local';
  }

  function bindTabs() {
    $('#modeTabs').addEventListener('click', e => {
      const b = e.target.closest('[data-tab]');
      if (!b) return;
      S.tab = b.dataset.tab;
      store('tab', S.tab);
      renderTabs();
      if (S.tab === 'online') { renderOnlinePane(); if (S.me) loadOpenRooms(); }
    });
    $('#modeTabs').addEventListener('keydown', e => {
      if (e.key !== 'ArrowLeft' && e.key !== 'ArrowRight') return;
      S.tab = S.tab === 'online' ? 'local' : 'online';
      store('tab', S.tab);
      renderTabs();
      $('#modeTabs [aria-selected=true]').focus();
    });
  }

  function renderOnlinePane() {
    const pane = $('#onlinePane');
    if (!S.me) { renderAuth(pane); return; }
    pane.innerHTML = `
      <h2>${esc(t('hello', { name: S.me.displayName }))}</h2>
      ${currentRoom() ? `<a class="resume" href="#room-${esc(currentRoom())}"><span class="dot live"></span>${esc(t('resume', { code: currentRoom() }))} →</a>` : ''}
      <div class="field">
        <button type="button" class="btn primary big" id="createRoomBtn">${esc(t('createRoom'))}</button>
        <p class="help">${esc(t('createRoomHelp'))}</p>
      </div>
      <form class="field joinrow" id="joinForm" autocomplete="off">
        <label class="lbl" for="joinCode">${esc(t('joinTitle'))}</label>
        <div class="joinline">
          <input class="inp code" id="joinCode" maxlength="4" placeholder="ABCD" autocapitalize="characters" spellcheck="false" aria-label="${esc(t('joinCode'))}">
          <button type="submit" class="btn">${esc(t('joinRoom'))}</button>
        </div>
      </form>
      <div class="field">
        <button type="button" class="btn ghost" id="trainBtn">${esc(t('rankedTraining'))}</button>
        <p class="help">${esc(t('rankedTrainingHelp'))}</p>
      </div>
      <div class="field openrooms">
        <div class="lbl rowlbl"><span>${esc(t('openRooms'))}</span><button type="button" class="linkbtn" id="refreshRooms">${esc(t('refresh'))}</button></div>
        <div id="openRoomList"></div>
      </div>`;
    renderOpenRooms();
    $('#createRoomBtn').addEventListener('click', createRoom);
    $('#trainBtn').addEventListener('click', startTraining);
    $('#refreshRooms').addEventListener('click', loadOpenRooms);
    const jc = $('#joinCode');
    jc.addEventListener('input', () => { jc.value = jc.value.toUpperCase().replace(/[^A-Z]/g, ''); });
    $('#joinForm').addEventListener('submit', e => {
      e.preventDefault();
      const code = jc.value.trim().toUpperCase();
      if (code.length !== 4) { toast(t('err_noRoomCode'), 'bad'); jc.focus(); return; }
      go('room-' + code);
    });
  }

  function renderAuth(pane) {
    const reg = S.authMode === 'register';
    pane.innerHTML = `
      <h2>${esc(t(reg ? 'authTitleRegister' : 'authTitleLogin'))}</h2>
      <p class="help lead">${esc(t('authWhy'))}</p>
      <form id="authForm" class="authform" autocomplete="on">
        <label class="fld"><span class="lbl">${esc(t('username'))}</span>
          <input class="inp" id="authUser" name="username" autocomplete="username" maxlength="20" required spellcheck="false" autocapitalize="none">
          ${reg ? `<small class="help">${esc(t('usernameHelp'))}</small>` : ''}</label>
        ${reg ? `<label class="fld"><span class="lbl">${esc(t('displayName'))}</span>
          <input class="inp" id="authName" name="nickname" autocomplete="nickname" maxlength="20"></label>` : ''}
        <label class="fld"><span class="lbl">${esc(t('password'))}</span>
          <input class="inp" id="authPass" type="password" name="password" autocomplete="${reg ? 'new-password' : 'current-password'}" minlength="${reg ? 8 : 1}" maxlength="200" required>
          ${reg ? `<small class="help">${esc(t('passwordHelp'))}</small>` : ''}</label>
        <p class="err" id="authErr" role="alert"></p>
        <button type="submit" class="btn primary big" id="authGo">${esc(t(reg ? 'register' : 'login'))}</button>
      </form>
      <p class="switch">${esc(t(reg ? 'haveAccount' : 'noAccount'))} <button type="button" class="linkbtn" id="authSwitch">${esc(t(reg ? 'login' : 'register'))}</button></p>`;
    $('#authSwitch').addEventListener('click', () => { S.authMode = reg ? 'login' : 'register'; renderOnlinePane(); $('#authUser').focus(); });
    $('#authForm').addEventListener('submit', async e => {
      e.preventDefault();
      const goBtn = $('#authGo');
      goBtn.disabled = true;
      $('#authErr').textContent = '';
      const body = { username: $('#authUser').value.trim(), password: $('#authPass').value };
      if (reg) body.displayName = $('#authName').value.trim();
      try {
        S.me = await api.post(reg ? '/api/auth/register' : '/api/auth/login', body);
        renderAccount();
        if (S.pendingRoom) { const c = S.pendingRoom; S.pendingRoom = null; go('room-' + c); return; }
        showHome();
      } catch (err) {
        $('#authErr').textContent = i18n.err(err.code);
        goBtn.disabled = false;
      }
    });
  }

  async function loadStats() {
    try { S.stats = await api.get('/api/stats'); } catch (e) { S.stats = null; }
    const ul = $('#siteStats');
    if (!S.stats) { ul.innerHTML = ''; return; }
    ul.innerHTML = `
      <li><b>${S.stats.players}</b> ${esc(t('statsPlayers', { n: '' }).trim())}</li>
      <li><b>${S.stats.games}</b> ${esc(t('statsGames', { n: '' }).trim())}</li>
      <li><span class="dot live"></span><b>${S.stats.online}</b> ${esc(t('statsOnline', { n: '' }).trim())}</li>`;
  }

  async function loadOpenRooms() {
    if (!S.me) return;
    try { S.openRooms = (await api.get('/api/rooms')).rooms; } catch (e) { S.openRooms = []; }
    renderOpenRooms();
  }

  function renderOpenRooms() {
    const box = $('#openRoomList');
    if (!box) return;
    box.innerHTML = S.openRooms.length
      ? `<ul class="roomlist">${S.openRooms.map(r => `
          <li><span class="rcode">${esc(r.code)}</span>
            <span class="rnames">${r.names.map(esc).join(', ')}</span>
            <span class="rseats">${r.players}/4</span>
            <a class="btn sm" href="#room-${esc(r.code)}">${esc(t('joinRoom'))}</a></li>`).join('')}</ul>`
      : `<p class="help">${esc(t('noOpenRooms'))}</p>`;
  }

  async function createRoom() {
    try {
      const st = await api.post('/api/rooms', { training: false });
      go('room-' + st.room.code);
    } catch (e) { fail(e); }
  }

  async function startTraining() {
    try {
      game.closeModal();
      if (S.room) cleanupRoom();
      const st = await api.post('/api/rooms', { training: true });
      S.room = null;
      go('room-' + st.room.code);
    } catch (e) { fail(e); }
  }

  /* ============================ rooms ============================ */
  async function openRoom(code) {
    if (!/^[A-Z]{4}$/.test(code)) { toast(t('err_noRoomCode'), 'bad'); go(''); return; }
    if (!S.me) { S.pendingRoom = code; S.tab = 'online'; go(''); toast(t('err_loginRequired'), 'info'); return; }
    S.view = 'room';
    if (S.room !== code || !S.stream) {
      let st;
      try { st = await api.post('/api/rooms/' + enc(code) + '/join'); } catch (e) {
        fail(e);
        if (S.room === code) cleanupRoom();
        go('');
        return;
      }
      if (S.stream) S.stream.close();
      game.leaveOnline();
      S.room = code;
      S.roomState = st;
      S.lobbyFor = null;
      S.me.room = code;
      S.stream = api.stream(code, { state: onRoomState, notice: onNotice, lost: onLost, open: onOpen });
    }
    renderRoom();
  }

  function onRoomState(st) {
    if (!S.room || st.room.code !== S.room) return;
    const wasOver = S.roomState && S.roomState.room.status === 'finished';
    S.roomState = st;
    if (st.room.status === 'finished' && !wasOver) refreshMe();     // new statistics
    if (S.view === 'room') renderRoom();
  }

  function onNotice(n) {
    if (n.type === 'closed') { toast(t('roomClosed'), 'info'); cleanupRoom(); go(''); }
    else if (n.type === 'kicked' && S.me && n.userId === S.me.id) { toast(t('kickedOut'), 'bad'); cleanupRoom(); go(''); }
  }

  function onLost(readyState) {
    if (!S.room) return;
    if (readyState === 2) {                       // the server refused the stream: the room is gone or we are out
      const code = S.room;
      api.get('/api/rooms/' + enc(code)).then(() => {
        if (S.stream) S.stream.close();
        S.stream = api.stream(code, { state: onRoomState, notice: onNotice, lost: onLost, open: onOpen });
      }).catch(() => { toast(t('roomClosed'), 'info'); cleanupRoom(); go(''); });
      return;
    }
    if (!S.lost) { S.lost = true; toast(t('connectionLost'), 'bad'); document.body.classList.add('netlost'); }
  }

  function onOpen() {
    if (S.lost) { S.lost = false; toast(t('reconnected'), 'good'); document.body.classList.remove('netlost'); }
  }

  function cleanupRoom() {
    if (S.stream) S.stream.close();
    S.stream = null;
    S.room = null;
    S.roomState = null;
    S.lobbyFor = null;
    if (S.me) S.me.room = null;
    game.leaveOnline();
    renderRoomPill();
  }

  async function leaveRoom() {
    const code = S.room;
    cleanupRoom();
    if (code) { try { await api.post('/api/rooms/' + enc(code) + '/leave'); } catch (e) { /* already gone */ } }
    go('');
  }

  async function backToLobby() {
    if (!S.room) return;
    game.closeModal();
    try { await api.post('/api/rooms/' + enc(S.room) + '/lobby'); } catch (e) { fail(e); }
  }

  function renderRoom() {
    const st = S.roomState;
    if (!st) return;
    renderRoomPill();
    if (st.room.status === 'lobby') {
      if (game.active && game.active.online) game.leaveOnline();
      game.showScreen('lobby');
      renderLobby(st);
    } else if (st.game) {
      game.syncOnline(st, S.me);
      renderChat($('#gameChat'), st, 'g');
    }
  }

  /* ---------------- lobby ---------------- */
  const roomPost = (path, body) => api.post('/api/rooms/' + enc(S.room) + path, body).catch(fail);

  function renderLobby(st) {
    const root = $('#lobby');
    const room = st.room;
    if (S.lobbyFor !== room.code) {
      S.lobbyFor = room.code;
      root.innerHTML = `
        <div class="lobby">
          <div class="panel lobby-main">
            <div class="codebox">
              <div><div class="lbl">${esc(t('roomCode'))}</div><div class="bigcode" id="lbCode"></div></div>
              <button type="button" class="btn ghost sm" id="copyLink"></button>
            </div>
            <h2 id="lbSeatsTitle"></h2>
            <div class="seats" id="lbSeats"></div>
            <div class="startbox" id="lbStart"></div>
            <button type="button" class="btn warn sm" id="lbLeave"></button>
          </div>
          <div class="lobby-side">
            <div class="panel" id="lbSettings"></div>
            <div class="panel chat" id="lbChat"></div>
          </div>
        </div>`;
      $('#copyLink').addEventListener('click', copyInvite);
      $('#lbLeave').addEventListener('click', () => confirmBox(t('leaveAsk'), leaveRoom));
    }
    const me = S.me.id, isHost = room.hostId === me;
    $('#lbCode').textContent = room.code;
    $('#copyLink').textContent = t('copyLink');
    $('#lbLeave').textContent = t('leaveRoom');
    $('#lbSeatsTitle').textContent = t('seats', { n: room.members.length });

    const seats = [];
    for (let i = 0; i < 4; i++) {
      const m = room.members[i];
      if (!m) { seats.push(`<div class="seat empty"><span class="sav"></span><span>${esc(t('emptySeat'))}</span></div>`); continue; }
      const kids = room.settings.kids;
      seats.push(`
        <div class="seat ${m.userId === me ? 'mine' : ''}">
          <span class="sav" style="background:${m.color}">${initial(m.name)}<i class="ol ${m.online ? 'on' : ''}"></i></span>
          <span class="sname"><b>${esc(m.name)}</b>${m.userId === me ? ` <small>(${esc(t('you'))})</small>` : ''}
            <small class="stag">${m.userId === room.hostId ? esc(t('host')) + ' · ' : ''}${esc(t(m.online ? 'online' : 'offline'))}</small></span>
          ${kids ? (m.userId === me
              ? `<button type="button" class="lvl ${m.level}" data-level="${m.level === 'junior' ? 'pro' : 'junior'}" title="${esc(t('levelPick'))}">${esc(t(m.level))}</button>`
              : `<span class="lvl ${m.level}">${esc(t(m.level))}</span>`) : ''}
          ${isHost && m.userId !== me ? `<button type="button" class="kick" data-kick="${esc(m.userId)}" aria-label="${esc(t('kick'))}" title="${esc(t('kick'))}">×</button>` : ''}
        </div>`);
    }
    $('#lbSeats').innerHTML = seats.join('');
    $('#lbSeats').onclick = e => {
      const k = e.target.closest('[data-kick]');
      const l = e.target.closest('[data-level]');
      if (k) roomPost('/kick', { userId: k.dataset.kick });
      if (l) roomPost('/level', { level: l.dataset.level });
    };

    const host = room.members.find(m => m.userId === room.hostId);
    $('#lbStart').innerHTML = isHost
      ? `<button type="button" class="btn primary big" id="lbGo" ${room.members.length < 2 ? 'disabled' : ''}>${esc(t('startOnline'))}</button>
         <p class="help">${esc(room.members.length < 2 ? t('needTwo') : t('startOrder'))}</p>`
      : `<p class="waiting"><span class="spinner"></span>${esc(t('waitHost', { name: host ? host.name : '…' }))}</p>`;
    const goBtn = $('#lbGo');
    goBtn && goBtn.addEventListener('click', () => { goBtn.disabled = true; roomPost('/start'); });

    renderLobbySettings(room, isHost);
    renderChat($('#lbChat'), st, 'l');
  }

  function renderLobbySettings(room, isHost) {
    const box = $('#lbSettings');
    if (box.contains(document.activeElement) && document.activeElement.matches('input[type=number]')) return;   // don't disturb typing
    const s = room.settings, dis = isHost ? '' : 'disabled';
    box.innerHTML = `
      <h3>${esc(t('roomSettings'))}</h3>
      ${isHost ? '' : `<p class="help">${esc(t('hostOnlyEdit'))}</p>`}
      <div class="field">
        <div class="lbl">${esc(t('roundsLabel'))}</div>
        <div class="seg light" role="radiogroup">${[1, 2, 3, 4].map(n => `<button type="button" role="radio" data-rounds="${n}" aria-pressed="${s.rounds === n}" ${dis}>${n}</button>`).join('')}</div>
        <p class="help">${esc(t('roundsHelp'))}</p>
      </div>
      <div class="field">
        <div class="lbl">${esc(t('timerTitle'))}</div>
        <div class="durs">${[0, 1, 2].map(i => `<label><span class="dface">${i + 1}</span><input type="number" min="15" max="300" step="5" data-dur="${i}" value="${s.durations[i]}" ${dis}><span>${esc(t('sec'))}</span></label>`).join('')}</div>
      </div>
      <div class="field">
        <label class="toggle"><input type="checkbox" data-set="reject" ${s.reject ? 'checked' : ''} ${dis}><span class="sw"></span><span><b>${esc(t('vReject'))}</b><small>${esc(t('vRejectHelp'))}</small></span></label>
        <label class="toggle"><input type="checkbox" data-set="kids" ${s.kids ? 'checked' : ''} ${dis}><span class="sw"></span><span><b>${esc(t('vKids'))}</b><small>${esc(t('vKidsHelp'))}</small></span></label>
        <label class="toggle"><input type="checkbox" data-set="listed" ${room.listed ? 'checked' : ''} ${dis}><span class="sw"></span><span><b>${esc(t('listed'))}</b><small>${esc(t('listedHelp'))}</small></span></label>
      </div>`;
    if (!isHost) return;
    const sendSettings = patch => {
      const cur = S.roomState.room;
      roomPost('/settings', Object.assign({ rounds: cur.settings.rounds, durations: cur.settings.durations, reject: cur.settings.reject, kids: cur.settings.kids, listed: cur.listed }, patch));
    };
    box.onclick = e => { const b = e.target.closest('[data-rounds]'); if (b) sendSettings({ rounds: +b.dataset.rounds }); };
    box.onchange = e => {
      const el = e.target;
      if (el.dataset.set) sendSettings({ [el.dataset.set]: el.checked });
      if (el.dataset.dur) {
        const d = S.roomState.room.settings.durations.slice();
        d[+el.dataset.dur] = Math.max(15, Math.min(300, Math.round(+el.value || 60)));
        el.blur();
        sendSettings({ durations: d });
      }
    };
  }

  async function copyInvite() {
    const url = location.origin + location.pathname + '#room-' + S.room;
    try { await navigator.clipboard.writeText(url); toast(t('copied'), 'good'); } catch (e) { toast(t('copyFailed', { url }), 'info'); }
  }

  /* ---------------- chat (lobby and game) ---------------- */
  function renderChat(box, st, prefix) {
    if (!box) return;
    if (box.dataset.room !== st.room.code) {
      box.dataset.room = st.room.code;
      box.innerHTML = `
        <h3>${esc(t('chat'))}</h3>
        <ol class="msgs" id="${prefix}Msgs" aria-live="polite"></ol>
        <form class="chatform" id="${prefix}ChatForm" autocomplete="off">
          <input class="inp" id="${prefix}ChatIn" maxlength="200" placeholder="${esc(t('chatPlaceholder'))}" aria-label="${esc(t('chat'))}">
          <button type="submit" class="btn sm">${esc(t('send'))}</button>
        </form>`;
      box.querySelector('form').addEventListener('submit', e => {
        e.preventDefault();
        const inp = box.querySelector('input');
        const text = inp.value.trim();
        if (!text) return;
        inp.value = '';
        roomPost('/chat', { text });
      });
    }
    box.querySelector('h3').textContent = t('chat');
    box.querySelector('input').placeholder = t('chatPlaceholder');
    box.querySelector('button[type=submit]').textContent = t('send');
    const list = box.querySelector('.msgs');
    const nearBottom = list.scrollHeight - list.scrollTop - list.clientHeight < 40;
    list.innerHTML = st.room.chat.map(m => m.system
      ? `<li class="sys">${esc(t(m.system === 'joined' ? 'sysJoined' : 'sysLeft', { name: m.name }))}</li>`
      : `<li class="${S.me && m.userId === S.me.id ? 'mine' : ''}"><b>${esc(m.name)}</b> ${esc(m.text)}</li>`).join('');
    if (nearBottom) list.scrollTop = list.scrollHeight;
  }

  /* ============================ leaderboard ============================ */
  async function showLeaders() {
    S.view = 'leaders';
    game.showScreen('leaders');
    renderRoomPill();
    const root = $('#leaders');
    const tabs = [['wins', 'lbWins'], ['points', 'lbPoints'], ['training', 'lbTraining']];
    root.innerHTML = `
      <div class="pagehead"><h1>${esc(t('lbTitle'))}</h1>
        <div class="seg" role="tablist">${tabs.map(([k, l]) => `<button type="button" role="tab" data-by="${k}" aria-pressed="${S.lbBy === k}">${esc(t(l))}</button>`).join('')}</div>
      </div>
      <div id="lbBody"><div class="panel loading"><span class="spinner"></span></div></div>`;
    root.querySelector('.seg').addEventListener('click', e => {
      const b = e.target.closest('[data-by]');
      if (b) { S.lbBy = b.dataset.by; showLeaders(); }
    });
    let data;
    try { data = await api.get('/api/leaderboard?by=' + S.lbBy); } catch (e) { fail(e); return; }
    if (S.view !== 'leaders') return;
    const rows = data.rows;
    const val = r => (S.lbBy === 'wins' ? r.stats.wins : S.lbBy === 'points' ? r.stats.points : r.stats.trainingBest);
    const podium = rows.slice(0, 3);
    const order = [1, 0, 2];
    $('#lbBody').innerHTML = !rows.length ? `<div class="panel empty-state"><p>${esc(t('lbEmpty'))}</p></div>` : `
      <div class="podium">${order.map(i => {
        const r = podium[i];
        if (!r) return `<span class="pod empty" aria-hidden="true"><span class="pstack">${'<i></i>'.repeat(3 - i)}</span></span>`;
        return `<a class="pod p${i + 1}" href="#player-${esc(r.id)}">
          <span class="pav">${initial(r.displayName)}</span>
          <span class="pname">${esc(r.displayName)}</span>
          <span class="pval">${val(r)}</span>
          <span class="pstack" aria-hidden="true">${'<i></i>'.repeat(3 - i)}</span>
          <span class="prank">${i + 1}</span></a>`;
      }).join('')}</div>
      <div class="panel tablewrap">
        <table class="tbl">
          <thead><tr><th class="n">#</th><th>${esc(t('colPlayer'))}</th><th class="n ${S.lbBy === 'wins' ? 'hot' : ''}">${esc(t('colWins'))}</th><th class="n">${esc(t('colGames'))}</th>
            <th class="n ${S.lbBy === 'points' ? 'hot' : ''}">${esc(t('colPts'))}</th><th class="n">${esc(t('colBest'))}</th><th class="n ${S.lbBy === 'training' ? 'hot' : ''}">${esc(t('colTraining'))}</th></tr></thead>
          <tbody>${rows.map(r => `<tr class="${S.me && r.id === S.me.id ? 'me' : ''}">
            <td class="n"><span class="medal m${r.rank}">${r.rank}</span></td>
            <td><a href="#player-${esc(r.id)}">${esc(r.displayName)}</a></td>
            <td class="n">${r.stats.wins}</td><td class="n">${r.stats.games}</td><td class="n">${r.stats.points}</td>
            <td class="n">${r.stats.bestTurn}</td><td class="n">${r.stats.trainingBest}</td></tr>`).join('')}</tbody>
        </table>
        <p class="help">${esc(t('lbNote'))}</p>
      </div>`;
  }

  /* ============================ profile ============================ */
  async function showProfile(id) {
    if (!S.me) { S.tab = 'online'; go(''); toast(t('err_loginRequired'), 'info'); return; }
    S.view = 'profile';
    game.showScreen('profile');
    renderRoomPill();
    const root = $('#profile');
    root.innerHTML = `<div class="panel loading"><span class="spinner"></span></div>`;
    let u;
    try { u = await api.get('/api/users/' + enc(id || S.me.id)); } catch (e) { fail(e); go(''); return; }
    if (S.view !== 'profile') return;
    const own = u.id === S.me.id;
    const s = u.stats;
    const rate = s.games ? Math.round((s.wins / s.games) * 100) + ' %' : '–';
    const tiles = [['colGames', s.games], ['colWins', s.wins], ['statWinRate', rate], ['colPts', s.points],
                   ['statCards', s.cards], ['statBestTurn', s.bestTurn], ['colTraining', s.trainingBest]];
    root.innerHTML = `
      <div class="profhead">
        <span class="bigav">${initial(u.displayName)}</span>
        <div><h1>${esc(u.displayName)}</h1><p>@${esc(u.username)} · ${esc(t('memberSince', { date: fmtDate(u.createdAt) }))}${u.role === 'admin' ? ` · <span class="tag">${esc(t('adminTag'))}</span>` : ''}</p></div>
      </div>
      <div class="tiles">${tiles.map(([k, v]) => `<div class="tile"><b>${esc(String(v))}</b><span>${esc(t(k))}</span></div>`).join('')}</div>
      <div class="profgrid">
        <div class="panel tablewrap">
          <h3>${esc(t('history'))}</h3>
          ${u.matches.length ? `<table class="tbl">
            <thead><tr><th>${esc(t('colWhen'))}</th><th>${esc(t('colMode'))}</th><th>${esc(t('colResult'))}</th><th class="n">${esc(t('colPts'))}</th><th>${esc(t('colPlayer'))}</th></tr></thead>
            <tbody>${u.matches.map(m => {
              const mine = m.results.find(r => r.userId === u.id) || {};
              return `<tr class="${mine.winner ? 'win' : ''}"><td class="nowrap">${esc(fmtWhen(m.endedAt))}</td>
                <td>${esc(t(m.mode === 'training' ? 'modeTraining' : 'modeMulti'))}</td>
                <td>${m.mode === 'training' ? '–' : `<span class="medal m${mine.rank}">${mine.rank}</span>`}</td>
                <td class="n">${mine.score ?? 0}</td>
                <td class="names">${m.results.map(r => esc(r.name)).join(', ')}</td></tr>`;
            }).join('')}</tbody></table>` : `<p class="help">${esc(t('historyEmpty'))}</p>`}
        </div>
        ${own ? `<div class="panel">
          <h3>${esc(t('accountSettings'))}</h3>
          <form id="nameForm" class="authform">
            <label class="fld"><span class="lbl">${esc(t('displayName'))}</span><input class="inp" id="pfName" maxlength="20" value="${esc(u.displayName)}"></label>
            <button type="submit" class="btn sm">${esc(t('save'))}</button>
          </form>
          <form id="pwForm" class="authform">
            <input type="text" name="username" autocomplete="username" value="${esc(u.username)}" hidden>
            <label class="fld"><span class="lbl">${esc(t('oldPassword'))}</span><input class="inp" type="password" id="pfOld" autocomplete="current-password" required></label>
            <label class="fld"><span class="lbl">${esc(t('newPassword'))}</span><input class="inp" type="password" id="pfNew" autocomplete="new-password" minlength="8" required><small class="help">${esc(t('passwordHelp'))}</small></label>
            <p class="err" id="pwErr" role="alert"></p>
            <button type="submit" class="btn sm">${esc(t('changePassword'))}</button>
          </form>
        </div>` : ''}
      </div>`;
    if (!own) return;
    $('#nameForm').addEventListener('submit', async e => {
      e.preventDefault();
      try { await api.post('/api/me/profile', { displayName: $('#pfName').value }); toast(t('saved'), 'good'); await refreshMe(); showProfile(S.me.id); } catch (err) { fail(err); }
    });
    $('#pwForm').addEventListener('submit', async e => {
      e.preventDefault();
      try {
        await api.post('/api/me/password', { oldPassword: $('#pfOld').value, newPassword: $('#pfNew').value });
        toast(t('passwordChanged'), 'good');
        cleanupRoom();
        S.me = null; renderAccount(); S.tab = 'online'; S.authMode = 'login'; go('');
      } catch (err) { $('#pwErr').textContent = i18n.err(err.code); }
    });
  }

  /* ============================ admin ============================ */
  async function showAdmin() {
    if (!S.me || S.me.role !== 'admin') { go(''); return; }
    S.view = 'admin';
    game.showScreen('admin');
    renderRoomPill();
    const root = $('#admin');
    if (!root.querySelector('.admin')) root.innerHTML = `<div class="panel loading"><span class="spinner"></span></div>`;
    let o, us;
    try {
      [o, us] = await Promise.all([api.get('/api/admin/overview'), api.get('/api/admin/users?q=' + enc(S.adminQ))]);
    } catch (e) { fail(e); return; }
    if (S.view !== 'admin') return;
    const n = o.numbers;
    const up = Math.floor(n.uptimeMs / 3600000) + ' h ' + Math.floor((n.uptimeMs % 3600000) / 60000) + ' min';
    const tiles = [['aUsers', n.users], ['aNew7', n.newUsers7d], ['aActive', n.activeUsers24h], ['aGames', n.games],
                   ['aGames24', n.games24h], ['aRooms', n.rooms], ['aConn', n.connections], ['aUptime', up], ['aMem', n.memoryMb + ' MB']];
    const maxDay = Math.max(1, ...o.gamesPerDay);
    const today = new Date();
    const dayLabel = back => new Intl.DateTimeFormat(locale(), { weekday: 'short' }).format(new Date(today.getTime() - back * 86400000));
    root.innerHTML = `
      <div class="admin">
        <div class="pagehead"><h1>${esc(t('adminTitle'))}</h1><button type="button" class="btn ghost sm" id="adRefresh">${esc(t('refresh'))}</button></div>
        <div class="tiles">${tiles.map(([k, v]) => `<div class="tile"><b>${esc(String(v))}</b><span>${esc(t(k))}</span></div>`).join('')}</div>
        <div class="panel">
          <h3>${esc(t('aChart'))}</h3>
          <div class="bars">${o.gamesPerDay.map((v, i) => `<div class="bar-col" title="${v}"><span class="bv">${v || ''}</span><span class="bfill" style="height:${(v / maxDay) * 100}%"></span><span class="bl">${esc(dayLabel(13 - i))}</span></div>`).join('')}</div>
        </div>
        <div class="panel tablewrap">
          <h3>${esc(t('aRoomsTitle'))}</h3>
          ${o.rooms.length ? `<table class="tbl"><thead><tr><th>${esc(t('colRoom'))}</th><th>${esc(t('colStatus'))}</th><th>${esc(t('host'))}</th><th>${esc(t('colPlayer'))}</th><th class="n">${esc(t('online'))}</th><th class="n">${esc(t('colCreated'))}</th><th></th></tr></thead>
            <tbody>${o.rooms.map(r => `<tr><td><b class="rcode">${esc(r.code)}</b>${r.training ? ` <span class="tag">${esc(t('modeTraining'))}</span>` : ''}</td>
              <td>${esc(t('st_' + r.status))}${r.status === 'playing' ? ` · ${r.round}/${r.rounds}` : ''}</td><td>${esc(r.host)}</td>
              <td class="names">${r.names.map(esc).join(', ')}</td><td class="n">${r.online}</td><td class="n nowrap">${esc(fmtWhen(r.createdAt))}</td>
              <td class="n"><button type="button" class="btn warn sm" data-close="${esc(r.code)}">${esc(t('closeRoom'))}</button></td></tr>`).join('')}</tbody></table>`
            : `<p class="help">${esc(t('noneYet'))}</p>`}
        </div>
        <div class="panel tablewrap">
          <div class="rowlbl"><h3>${esc(t('aUsersTitle'))}</h3><input class="inp search" id="adSearch" placeholder="${esc(t('search'))}" value="${esc(S.adminQ)}" aria-label="${esc(t('search'))}"></div>
          <table class="tbl"><thead><tr><th>${esc(t('colPlayer'))}</th><th class="n">${esc(t('colGames'))}</th><th class="n">${esc(t('colWins'))}</th><th class="n">${esc(t('colCreated'))}</th><th class="n">${esc(t('colLastSeen'))}</th><th></th></tr></thead>
            <tbody>${us.users.map(u => `<tr class="${u.banned ? 'banned' : ''}">
              <td><a href="#player-${esc(u.id)}">${esc(u.displayName)}</a> <small class="sub">@${esc(u.username)}</small>
                ${u.role === 'admin' ? `<span class="tag">${esc(t('adminTag'))}</span>` : ''}${u.banned ? `<span class="tag red">${esc(t('bannedTag'))}</span>` : ''}</td>
              <td class="n">${u.stats.games}</td><td class="n">${u.stats.wins}</td>
              <td class="n nowrap">${esc(fmtDate(u.createdAt))}</td><td class="n nowrap">${esc(fmtWhen(u.lastSeenAt))}</td>
              <td class="n acts">${u.id === S.me.id ? '' : `
                <button type="button" class="btn ghost sm" data-ban="${esc(u.id)}" data-v="${!u.banned}">${esc(t(u.banned ? 'unban' : 'ban'))}</button>
                <button type="button" class="btn ghost sm" data-role="${esc(u.id)}" data-v="${u.role === 'admin' ? 'player' : 'admin'}">${esc(t(u.role === 'admin' ? 'makePlayer' : 'makeAdmin'))}</button>
                <button type="button" class="btn warn sm" data-del="${esc(u.id)}" data-name="${esc(u.displayName)}">${esc(t('del'))}</button>`}</td></tr>`).join('')}</tbody></table>
        </div>
        <div class="panel tablewrap">
          <h3>${esc(t('aMatchesTitle'))}</h3>
          ${o.matches.length ? `<table class="tbl"><thead><tr><th>${esc(t('colWhen'))}</th><th>${esc(t('colRoom'))}</th><th>${esc(t('colMode'))}</th><th>${esc(t('colResult'))}</th></tr></thead>
            <tbody>${o.matches.map(m => `<tr><td class="nowrap">${esc(fmtWhen(m.endedAt))}</td><td><b class="rcode">${esc(m.roomCode)}</b></td>
              <td>${esc(t(m.mode === 'training' ? 'modeTraining' : 'modeMulti'))}</td>
              <td class="names">${m.results.map(r => `${r.winner ? '<b>' : ''}${esc(r.name)} ${r.score}${r.winner ? '</b>' : ''}`).join(' · ')}</td></tr>`).join('')}</tbody></table>`
            : `<p class="help">${esc(t('noneYet'))}</p>`}
        </div>
      </div>`;
    $('#adRefresh').addEventListener('click', showAdmin);
    let timer;
    $('#adSearch').addEventListener('input', e => {
      clearTimeout(timer);
      timer = setTimeout(() => { S.adminQ = e.target.value; showAdmin().then(() => { const s = $('#adSearch'); if (s) { s.focus(); s.setSelectionRange(s.value.length, s.value.length); } }); }, 300);
    });
    root.querySelector('.admin').onclick = e => {
      const b = e.target.closest('button[data-ban], button[data-role], button[data-del], button[data-close]');
      if (!b) return;
      if (b.dataset.close) confirmBox(t('confirmClose', { code: b.dataset.close }), () => adminDo('/api/admin/rooms/' + enc(b.dataset.close) + '/close'));
      else if (b.dataset.del) confirmBox(t('confirmDelete', { name: b.dataset.name }), () => adminDo('/api/admin/users/' + enc(b.dataset.del) + '/delete'));
      else if (b.dataset.ban) adminDo('/api/admin/users/' + enc(b.dataset.ban) + '/ban', { banned: b.dataset.v === 'true' });
      else if (b.dataset.role) adminDo('/api/admin/users/' + enc(b.dataset.role) + '/role', { role: b.dataset.v });
    };
  }

  async function adminDo(url, body) {
    try { await api.post(url, body); toast(t('saved'), 'good'); } catch (e) { fail(e); }
    showAdmin();
  }

  /* ============================ routing ============================ */
  function route() {
    const h = decodeURIComponent(location.hash.slice(1));
    document.getElementById('acctMenu').hidden = true;
    if (h.startsWith('room-')) { openRoom(h.slice(5).toUpperCase()); return; }
    if (game.active && game.active.online) game.leaveOnline();     // the stream stays open; the pill leads back
    if (h === 'leaderboard') showLeaders();
    else if (h === 'profile') showProfile(S.me && S.me.id);
    else if (h.startsWith('player-')) showProfile(h.slice(7));
    else if (h === 'admin') showAdmin();
    else showHome();
  }

  function onLang() {
    renderAccount();
    if (S.view === 'home') { renderOnlinePane(); loadStats(); }
    else if (S.view === 'room') { S.lobbyFor = null; const g = $('#gameChat'); if (g) g.dataset.room = ''; renderRoom(); }
    else if (S.view === 'leaders') showLeaders();
    else if (S.view === 'profile') route();
    else if (S.view === 'admin') showAdmin();
  }

  async function boot() {
    bindAccount();
    bindTabs();
    renderTabs();
    window.addEventListener('hashchange', () => guardLocalRoute());
    await refreshMe();
    route();
    setInterval(() => { if (S.view === 'home' && !document.hidden) { loadStats(); if (S.me && S.tab === 'online') loadOpenRooms(); } }, 20000);
  }

  /** Hash changed while a local game runs (e.g. the leaderboard button): leave it first. */
  function guardLocalRoute() {
    if (game.isLocal() && game.active.phase !== 'over') {
      const target = location.hash;
      history.replaceState(null, '', location.pathname);
      confirmBox(t('quitAsk'), () => { game.toSetup(); location.hash = target; });
      return;
    }
    if (game.isLocal()) game.toSetup();
    route();
  }

  window.MNB.app = { go, leaveRoom, backToLobby, startTraining, onLang, get state() { return S; } };
  boot();
})();
