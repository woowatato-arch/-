/* 화면: 시작·경기·결과·일시정지·설정·도움말·개발자 (0.1.7 - 첫 터치 시작·편한 운전·큰 글씨·소리 단추) */
(() => {
const $ = i => document.getElementById(i), U = SK.U, C = SK.CFG;
const S = (p, v = 24) => `<svg viewBox="0 0 ${v} ${v}" fill="none" stroke="currentColor" stroke-width="2.4" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">${p}</svg>`;
const IC = {
  sound: S('<path d="M4 9.5v5h3.5L12 18.5v-13L7.5 9.5z" fill="currentColor"/><path d="M15.5 9a4 4 0 0 1 0 6M18 6.5a8 8 0 0 1 0 11"/>'), mute: S('<path d="M4 9.5v5h3.5L12 18.5v-13L7.5 9.5z" fill="currentColor"/><path d="M16 9.5l5 5M21 9.5l-5 5"/>'),
  bgm: S('<path d="M9 18V6l11-2v12"/><circle cx="6.5" cy="18" r="2.5"/><circle cx="17.5" cy="16" r="2.5"/>'),
  buzz: S('<rect x="8" y="4" width="8" height="16" rx="2"/><path d="M4.5 9v6M19.5 9v6"/>'), full: S('<path d="M4 9V4h5M20 9V4h-5M4 15v5h5M20 15v5h-5"/>'), help: S('<path d="M8.5 9a3.5 3.5 0 1 1 5 3.2c-1.1.6-1.5 1.2-1.5 2.3M12 18.5v.1"/>'), dev: S('<path d="M8 7l-5 5 5 5M16 7l5 5-5 5"/>'), pause: S('<path d="M8.5 5v14M15.5 5v14" stroke-width="4"/>'), reset: S('<path d="M4.5 12a7.5 7.5 0 1 0 2.5-5.6M4.5 4.5v4.2h4.2"/>'),
  l: S('<path d="M15.5 4L7 12l8.5 8" stroke-width="4"/>'), r: S('<path d="M8.5 4L17 12l-8.5 8" stroke-width="4"/>'),
  gear: S('<circle cx="12" cy="12" r="3.2"/><path d="M12 2.8v2.4M12 18.8v2.4M2.8 12h2.4M18.8 12h2.4M5.5 5.5l1.7 1.7M16.8 16.8l1.7 1.7M5.5 18.5l1.7-1.7M16.8 7.2l1.7-1.7"/>'),
  flag: S('<path d="M6 21V4M6 4h11v8H6"/><path d="M9 4v8M13 4v8"/>'),
  medal: '<svg viewBox="0 0 24 24" aria-hidden="true"><path d="M8 2h8l-2 6h-4z" fill="currentColor"/><circle cx="12" cy="15" r="6.5" fill="currentColor"/><path d="M12 11.6l1 2.2 2.4.2-1.8 1.6.5 2.3-2.1-1.2-2.1 1.2.5-2.3-1.8-1.6 2.4-.2z" fill="#14264d"/></svg>',
  speedo: S('<path d="M4 16a8 8 0 1 1 16 0"/><path d="M12 16l4.2-5"/><circle cx="12" cy="16" r="1.4" fill="currentColor"/>'),
  hourglass: S('<path d="M6 3h12M6 21h12M7 3c0 5 5 6 5 9s-5 4-5 9M17 3c0 5-5 6-5 9s5 4 5 9"/>'),
  nitro: '<svg viewBox="0 0 48 48" aria-hidden="true"><path d="M25 3c3 9 13 13 13 25a14 14 0 0 1-28 0c0-7 4-10 6-15 3 2 4 5 4 8 4-4 6-10 5-18z" fill="#1f7bff"/><path d="M24 22c2 5 7 7 7 12a7 7 0 0 1-14 0c0-5 5-7 7-12z" fill="#aef2ff"/></svg>',
  banana: '<svg viewBox="0 0 48 48" aria-hidden="true"><path d="M33 5c6 14-2 34-24 37-3 .4-4-3-1-4 13-5 20-16 20-31z" fill="#ffd21f" stroke="#14264d" stroke-width="3" stroke-linejoin="round"/><path d="M27 7l3-4 5 2-2 4z" fill="#6b4a1f"/></svg>',
  missile: '<svg viewBox="0 0 48 48" aria-hidden="true"><path d="M42 6c-12 0-20 6-26 15l11 11c9-6 15-14 15-26z" fill="#ff4b3e" stroke="#14264d" stroke-width="3" stroke-linejoin="round"/><path d="M16 21l-9 2 4 6M27 32l-2 9-6-4" fill="#ffc400" stroke="#14264d" stroke-width="3" stroke-linejoin="round"/><circle cx="31" cy="17" r="4" fill="#fff"/><path d="M12 36l-6 6" stroke="#ff8a1f" stroke-width="5" stroke-linecap="round"/></svg>',
  shield: '<svg viewBox="0 0 48 48" aria-hidden="true"><path d="M24 4l16 6v12c0 11-7 18-16 22C15 40 8 33 8 22V10z" fill="#25c9e8" stroke="#14264d" stroke-width="3" stroke-linejoin="round"/><path d="M24 11l9 3.5v8c0 7-4 11-9 13.5z" fill="#c9f8ff"/></svg>',
  boost: '<svg viewBox="0 0 48 48" aria-hidden="true"><path d="M28 3L9 27h12l-3 18 21-26H27z" fill="#ff8a1f" stroke="#14264d" stroke-width="3" stroke-linejoin="round"/></svg>',
  ufo: '<svg viewBox="0 0 48 48" aria-hidden="true"><path d="M16 26l-7 17h30l-7-17z" fill="#a6ff7a" opacity=".75"/><path d="M14 19a10 10 0 0 1 20 0z" fill="#8ff5ff" stroke="#14264d" stroke-width="3"/><ellipse cx="24" cy="22" rx="20" ry="6.5" fill="#a48dff" stroke="#14264d" stroke-width="3"/><circle cx="13" cy="23" r="2" fill="#ffd23f"/><circle cx="24" cy="25" r="2" fill="#ffd23f"/><circle cx="35" cy="23" r="2" fill="#ffd23f"/></svg>',
};
IC.opts = IC.gear;
const sha = s => { // 비밀번호는 원문이 아니라 해시로만 보관
  const K = [], H = []; let n = 2; const pr = x => { for (let i = 2; i * i <= x; i++) if (x % i === 0) return 0; return 1; }; while (K.length < 64) { if (pr(n)) { if (H.length < 8) H.push(Math.pow(n, .5) % 1 * 4294967296 | 0); K.push(Math.pow(n, 1 / 3) % 1 * 4294967296 | 0); } n++; }
  const b = [...new TextEncoder().encode(s)], l = b.length * 8; b.push(128); while (b.length % 64 !== 56) b.push(0); for (let i = 7; i >= 0; i--) b.push(i > 3 ? 0 : l >>> i * 8 & 255);
  const R = (x, c) => x >>> c | x << 32 - c; for (let o = 0; o < b.length; o += 64) { const w = []; for (let i = 0; i < 64; i++) { if (i < 16) w[i] = b[o + i * 4] << 24 | b[o + i * 4 + 1] << 16 | b[o + i * 4 + 2] << 8 | b[o + i * 4 + 3]; else { const p = w[i - 15], q = w[i - 2]; w[i] = w[i - 16] + (R(p, 7) ^ R(p, 18) ^ p >>> 3) + w[i - 7] + (R(q, 17) ^ R(q, 19) ^ q >>> 10) | 0; } } let [a, c, d, e, f, g, h, k] = H; for (let i = 0; i < 64; i++) { const t = k + (R(f, 6) ^ R(f, 11) ^ R(f, 25)) + (f & g ^ ~f & h) + K[i] + w[i] | 0, u = (R(a, 2) ^ R(a, 13) ^ R(a, 22)) + (a & c ^ a & d ^ c & d) | 0; k = h; h = g; g = f; f = e + t | 0; e = d; d = c; c = a; a = t + u | 0; } [a, c, d, e, f, g, h, k].forEach((v, i) => H[i] = H[i] + v | 0); }
  return H.map(v => (v >>> 0).toString(16).padStart(8, '0')).join('');
};
SK._sha = sha;

const TUNE = [['maxSpeedKmh', '최고속도 (시속)', 120, 260, 5], ['boostSpeedKmh', '부스터 속도 (시속)', 180, 340, 5], ['accel', '가속도', 12, 50, 1], ['turnRate', '평소 회전', .5, 1.8, .02], ['steerResponse', '핸들 반응', 4, 24, .5], ['driftMaxAngleDeg', '드리프트 각도 (도)', 15, 60, 1], ['driftTurnRate', '드리프트 회전', .8, 2.4, .02], ['driftSpeedKeep', '드리프트 속도 유지', .7, 1, .01], ['nitroDuration', '부스터 지속 (초)', 1, 5, .1], ['nitroFillSec', '게이지 충전 (초)', 1, 6, .1]];
let G, prev = '', back = '', timer = null, unlocked = false, mapBase = null, mapT = null;

const ui = SK.ui = {
  init() {
    G = SK.game; const o = G.opt;
    const set = (k, v) => { SK.audio.init(); SK.audio.play('click'); if (k === 'easy') { G.setEasy(v); this.menu(); return; } o[k] = v; G.saveOpt(); if (k === 'track') G.loadTrack(v); if (['track', 'color', 'char'].includes(k)) { G.showroom(); G.kickShow(); } if (k === 'quality') G.applyQuality(); this.menu(); };
    const make = (id, key, list, html, cls) => { const e = $(id); e.innerHTML = ''; list.forEach(x => { const b = document.createElement('button'); b.className = cls || ''; b.dataset.v = x.id; b.innerHTML = html(x); if (x.name) b.setAttribute('aria-label', x.name); b.onclick = () => { if (key === 'mode' && x.id === 'relic') { /* 혼자 기록 도전 */ } if (key === 'mode' && x.id === 'survival' && G.opt.rivals < 3) G.opt.rivals = 3; set(key, x.id); }; e.append(b); }); };
    make('o-mode', 'mode', SK.MODES, x => `<b>${x.name}</b><span>${x.sub}</span>`, 'pick');
    make('o-track', 'track', SK.TRACKS, x => `<b>${x.name}</b><span>${x.sub}</span>`, 'pick');
    make('o-level', 'level', Object.keys(C.AI).map(k => ({ id: k, name: C.AI[k].name })), x => x.name); make('o-rivals', 'rivals', [0, 3, 4, 5].map(n => ({ id: n, name: n ? n + '대' : '혼자' })), x => x.name); make('o-char', 'char', SK.CHARS, x => x.name); make('o-color', 'color', SK.COLORS, () => '');
    [...$('o-color').children].forEach((b, i) => b.style.background = '#' + SK.COLORS[i].hex.toString(16).padStart(6, '0'));
    /* 설정: 켜기/끄기, 화질 */
    const tgl = (id, key) => { const e = $(id); e.innerHTML = ''; for (const [v, nm] of [[true, '켜기'], [false, '끄기']]) { const b = document.createElement('button'); b.dataset.v = String(v); b.textContent = nm; b.onclick = () => set(key, v); e.append(b); } };
    tgl('o-easy', 'easy'); tgl('o-shake', 'shake'); tgl('o-hitstop', 'hitstop'); tgl('o-mute', 'mute');
    { const e = $('o-quality'); e.innerHTML = ''; for (const q of SK.QUALITY) { const b = document.createElement('button'); b.dataset.v = q.id; b.textContent = q.name; b.onclick = () => set('quality', q.id); e.append(b); } }
    const tools = (id, list) => { $(id).innerHTML = ''; list.forEach(([k, label, fn]) => { const b = document.createElement('button'); b.dataset.t = k; b.setAttribute('aria-label', label); b.title = label; b.innerHTML = IC[k]; b.onclick = fn; $(id).append(b); }); };
    const buzz = () => { o.haptic = !o.haptic; G.saveOpt(); G.buzz(40); this.icons(); };
    const bgm = () => { o.bgmMute = !o.bgmMute; SK.audio.init(); SK.audio.muteBgm(o.bgmMute); G.saveOpt(); this.icons(); if (G.state === 'race') this.toast(o.bgmMute ? '배경음악 끔' : '배경음악 켬'); };
    const openOpts = () => { if (!o.auto) G.saveOpt(); this.sheet('opts'); };
    tools('tools', [['opts', '설정', openOpts], ['sound', '소리 켜고 끄기', () => this.toggleMute()], ['bgm', '배경음악 켜고 끄기', bgm], ['buzz', '진동 켜고 끄기', buzz], ['full', '전체 화면', () => G.fullscreen()], ['help', '조작 방법', () => this.sheet('help')], ['dev', '개발자 화면', () => { this.dev(); this.sheet('dev'); }]]);
    tools('tools2', [['opts', '설정', openOpts], ['bgm', '배경음악 켜고 끄기', bgm], ['help', '조작 방법', () => this.sheet('help')]]);
    $('go').onclick = $('r-again').onclick = () => G.start(); $('quick').onclick = () => G.start(); $('quick-ic').innerHTML = IC.flag;
    $('p-again').onclick = () => { SK.audio.hold(false); G.start(); }; $('p-go').onclick = () => G.pause(false); $('r-menu').onclick = () => G.menu(); $('p-menu').onclick = () => { SK.audio.hold(false); G.menu(); };
    $('b-pause').innerHTML = IC.pause; $('b-reset').innerHTML = IC.reset; $('b-sound').innerHTML = IC.sound; $('b-pause').onclick = () => G.pause(true); $('b-reset').onclick = () => { G.resetKart(); $('b-reset').blur(); }; $('b-sound').onclick = () => this.toggleMute(); document.querySelectorAll('[data-close]').forEach(b => b.onclick = () => { clearInterval(timer); this.show(back); });
    /* 큰 스위치들: 편한 운전 모드, 소리 켜기/끄기 (첫 화면·일시정지·주행 HUD) */
    for (const id of ['easyBtn', 'p-easy', 'b-easy']) { const b = $(id); if (b) b.onclick = () => { G.toggleEasy(); this.easyButtons(); }; }
    for (const id of ['soundBig', 'p-sound']) { const b = $(id); if (b) b.onclick = () => this.toggleMute(); }
    /* 첫 터치 시작 막: 이 터치 안에서 소리 장치를 만들고 풀어 둠 */
    const gate = $('gate');
    gate.onclick = () => { if (gate.hidden) return; SK.audio.unlock(); SK.audio.play('click'); gate.hidden = true; G.gateDone = true; SK.log('탭하여 시작: 소리 ' + SK.audio.state); };
    $('p-l').innerHTML = IC.l; $('p-r').innerHTML = IC.r; this.touchPad();
    $('ico-rank').innerHTML = IC.medal; $('ico-lap').innerHTML = IC.flag; $('ico-speed').innerHTML = IC.speedo;
    $('help-a').innerHTML = '<div class="pc"><h3>키보드</h3><p><kbd>방향키</kbd> 또는 <kbd>W A S D</kbd> 달리기·방향<br><kbd>Shift</kbd> 누른 채 방향 = 드리프트<br><kbd>Space</kbd> 또는 <kbd>Ctrl</kbd> 부스터·아이템<br><kbd>R</kbd> 코스로 복귀, <kbd>Esc</kbd> 일시정지, <kbd>M</kbd> 소리</p></div><h3>휴대폰·태블릿</h3><p>앞으로는 저절로 달립니다. 왼손은 방향, 오른손은 드리프트와 부스터·아이템입니다.<br><b>스타트 부스터:</b> GO! 전에 파란 단추<br><b>순간 부스터:</b> 드리프트를 뗀 직후 드리프트 단추를 다시 톡</p><h3>편한 운전 모드</h3><p>첫 화면·일시정지·주행 화면의 <b>편한 운전</b> 단추 하나로 큰 글씨·큰 단추, 조향 보조(핸들이 알아서 길 안쪽으로), 자동 가속, 화면 흔들림·히트스톱 끄기를 함께 켭니다. 설정은 이 기기에 저장돼요.</p>';
    $('help-b').innerHTML = '<h3>모드 5종</h3><p><b>스피드전</b> 드리프트로 니트로 충전 · <b>아이템전</b> 상자로 역전<br><b>유물 타임어택</b> 회전하는 유물 상자를 먹으면 −1~2초, 내 최고 기록 고스트와 함께 달립니다.<br><b>서바이벌 레이스</b> 체크포인트마다 꼴찌 탈락, 마지막 1인 우승.<br><b>무한 부스터</b> 게이지가 늘 차올라 부스터를 거의 끊임없이 씁니다.</p><h3>노면과 빠르게 달리는 법</h3><p><b>빙판</b> 미끄러짐 · <b>모래</b> 감속 · <b>구름</b> 길 밖으로 나가면 추락 · <b>용암</b> 뜨거움 · <b>간헐천</b> 경고 링 뒤 분출.<br><b>스타트 부스터:</b> GO! 직전에 가속(↑/W). <b>순간 부스터:</b> 0.4초 이상 드리프트 후 손을 떼고 0.35초 안에 가속을 한 번 더.</p>';
    this.icons(); this.easyButtons(); this.menu();
  },
  icons() { const o = G.opt; document.querySelectorAll('[data-t=sound]').forEach(b => { b.innerHTML = o.mute ? IC.mute : IC.sound; b.classList.toggle('off', o.mute); }); const bs = $('b-sound'); if (bs) bs.innerHTML = o.mute ? IC.mute : IC.sound; document.querySelectorAll('[data-t=bgm]').forEach(b => b.classList.toggle('off', !!o.bgmMute)); document.querySelectorAll('[data-t=buzz]').forEach(b => b.classList.toggle('off', !o.haptic)); this.easyButtons(); },
  /* 편한 운전·소리 큰 단추의 글자와 켜짐 표시를 모두 맞춤 */
  easyButtons() {
    const ez = !!(G && G.opt && G.opt.easy), mu = !!(G && G.opt && G.opt.mute);
    const set = (id, txt, on) => { const b = $(id); if (!b) return; if (txt != null) b.textContent = txt; b.classList.toggle('on', !!on); b.setAttribute('aria-pressed', String(!!on)); };
    set('easyBtn', ez ? '✓ 편한 운전 켜짐' : '편한 운전 켜기', ez);
    set('p-easy', ez ? '✓ 편한 켜짐' : '편한 켜기', ez);
    set('b-easy', ez ? '✓ 편한 운전' : '편한 운전', ez);
    for (const id of ['soundBig', 'p-sound']) set(id, mu ? '소리 꺼짐' : '소리 켜짐', !mu);
    for (const b of ($('o-easy') ? $('o-easy').children : [])) { const on = b.dataset.v === String(ez); b.classList.toggle('on', on); b.setAttribute('aria-pressed', on); }
  },
  toggleMute() { const o = G.opt; o.mute = !o.mute; SK.audio.init(); if (!o.mute) SK.audio.resumeIfNeeded(); SK.audio.mute(o.mute); G.saveOpt(); this.icons(); this.menu(); if (G.state === 'race') this.toast(o.mute ? '소리 끔' : '소리 켬'); },
  menu() {
    const o = G.opt; for (const k of ['mode', 'track', 'level', 'rivals', 'char', 'color']) for (const b of $('o-' + k).children) { const on = b.dataset.v === String(o[k]); b.classList.toggle('on', on); b.setAttribute('aria-pressed', on); }
    for (const [k, key] of [['easy', 'easy'], ['shake', 'shake'], ['hitstop', 'hitstop'], ['mute', 'mute'], ['quality', 'quality']]) for (const b of $('o-' + k).children) { const on = b.dataset.v === String(o[key]); b.classList.toggle('on', on); b.setAttribute('aria-pressed', on); }
    this.easyButtons();
    $('rivalBox').style.visibility = o.mode === 'relic' ? 'hidden' : '';
    const mi = SK.modeInfo(o.mode), b = SK.store.data.best[G.recKey()];
    let txt = b ? `최고 기록 ${U.time(b.total)} · 한 바퀴 ${U.time(b.lap)}` : '아직 기록이 없어요. 첫 기록을 세워 보세요';
    if (o.mode === 'relic') { const gh = (SK.store.data.ghost || {})[o.track]; txt = (b ? `내 최고 기록 ${U.time(b.total)}` : '아직 기록이 없어요') + (gh ? ' · 저장된 고스트와 함께 달려요' : ' · 완주하면 고스트가 저장돼요'); }
    if (o.mode === 'survival') txt = (b ? `최고 우승 ${U.time(b.total)} · ` : '') + '탈락하면 끝! 마지막 1인이 우승';
    $('best').textContent = txt; $('best').setAttribute('data-mode', mi.id);
  },
  show(id) { prev = id; for (const s of document.querySelectorAll('.screen')) s.hidden = !(s.id === id || (id === 'pause' && s.id === 'hud')); document.body.classList.toggle('rotated', !!G.rot); if (id === 'menu') this.menu(); this.easyButtons(); },
  sheet(id) { back = prev; this.show(id); },

  /* 손가락 조작: 왼쪽 판은 밀어서 좌우를 바꿀 수 있음 */
  touchPad() {
    const pad = $('pad'), t = () => G.touch, ids = new Map(), upd = () => { let s = 0; for (const v of ids.values()) s = v; t().steer = s; $('p-l').classList.toggle('on', s < 0); $('p-r').classList.toggle('on', s > 0); };
    const side = e => { const r = pad.getBoundingClientRect(); return G.rot ? (e.clientY < r.top + r.height / 2 ? -1 : 1) : (e.clientX < r.left + r.width / 2 ? -1 : 1); };
    pad.addEventListener('pointerdown', e => { e.preventDefault(); try { pad.setPointerCapture(e.pointerId); } catch (x) { } ids.set(e.pointerId, side(e)); G.buzz(8); upd(); }); pad.addEventListener('pointermove', e => { if (ids.has(e.pointerId)) { ids.set(e.pointerId, side(e)); upd(); } });
    for (const n of ['pointerup', 'pointercancel', 'lostpointercapture']) pad.addEventListener(n, e => { ids.delete(e.pointerId); upd(); });
    const hold = (id, dn, up) => { const b = $(id); b.addEventListener('pointerdown', e => { e.preventDefault(); try { b.setPointerCapture(e.pointerId); } catch (x) { } b.classList.add('on'); G.buzz(12); dn(); }); for (const n of ['pointerup', 'pointercancel', 'lostpointercapture']) b.addEventListener(n, () => { b.classList.remove('on'); up(); }); };
    hold('t-drift', () => { if (!G.tapInstant()) t().drift = true; }, () => t().drift = false); hold('t-brake', () => t().brake = true, () => t().brake = false); hold('t-act', () => G.action(), () => {});
    this.clearTouch = () => { ids.clear(); upd(); document.querySelectorAll('.tbtn.on').forEach(b => b.classList.remove('on')); };
  },

  startRace(r) {
    this.clearTouch(); this.c = {}; $('big').className = $('toast').className = '';
    const nim = r.mode === 'speed' || r.mode === 'infinite', slots = nim ? (r.mode === 'infinite' ? C.PHYS.infiniteMax : 2) : 2;
    $('slots').innerHTML = Array(slots).fill('<div class="slot"></div>').join(''); $('slots').style.visibility = (r.mode === 'item' || nim) ? '' : 'hidden';
    $('gaugeBox').hidden = !nim; $('gaugeLbl').textContent = r.mode === 'infinite' ? '무한 부스터 게이지' : '드리프트 게이지';
    $('h-total').textContent = '/ ' + r.karts.length; $('h-laps').textContent = C.LAPS;
    const b = SK.store.data.best[G.recKey()]; $('h-best').textContent = b ? '최고 ' + U.time(b.total) : '';
    const T = r.track, B = T.box, k = 212 / Math.max(B.x1 - B.x0, B.z1 - B.z0), cx = (B.x0 + B.x1) / 2, cz = (B.z0 + B.z1) / 2; mapT = (x, z) => [130 - (x - cx) * k, 130 - (z - cz) * k]; // 위쪽이 출발 방향
    mapBase = document.createElement('canvas'); mapBase.width = mapBase.height = 260; const c = mapBase.getContext('2d'); c.lineJoin = 'round'; for (const [w, col] of [[20, '#0d1936'], [12, '#ffffff']]) { c.beginPath(); for (let i = 0; i < T.N; i++) c.lineTo(...mapT(T.px[i], T.pz[i])); c.closePath(); c.lineWidth = w; c.strokeStyle = col; c.stroke(); } const p = T.at(0, -T.half * 1.7), q = T.at(0, T.half * 1.7); c.beginPath(); c.moveTo(...mapT(p.x, p.z)); c.lineTo(...mapT(q.x, q.z)); c.lineWidth = 7; c.strokeStyle = '#ff5a36'; c.stroke();
    for (const z of T.surfZones) { if (z.type === 'ice') c.strokeStyle = '#7fd4ff'; else if (z.type === 'sand') c.strokeStyle = '#e0b165'; else if (z.type === 'lava') c.strokeStyle = '#ff5a12'; else continue; c.beginPath(); for (let i = Math.floor(z.s0 / T.ds); i <= Math.floor(z.s1 / T.ds); i++) c.lineTo(...mapT(T.px[i % T.N], T.pz[i % T.N])); c.lineWidth = 12; c.lineCap = 'round'; c.stroke(); }
  },
  put(id, v) { if (this.c[id] !== v) { this.c[id] = v; $(id).textContent = v; } },
  hud(r) {
    const p = r.player, surv = r.mode === 'survival';
    const alive = surv ? r.karts.filter(k => !k.elim).length : r.karts.length;
    this.put('h-rank', p.rank); this.put('h-total', '/ ' + alive); this.put('h-lap', U.clamp(p.lap + 1, 1, C.LAPS));
    this.put('h-time', U.time(p.finish != null ? p.finish : Math.max(0, r.time - (r.timeCut || 0)))); this.put('h-speed', Math.round(p.kmh)); $('wrong').hidden = !p.wrong || r.state !== 'race' || !!p.elim;
    /* 모드 안내 칩 */
    const chip = $('modeChip'); let ctxt = '', ccls = '';
    if (r.mode === 'relic') { const gh = (SK.store.data.ghost || {})[G.opt.track]; ctxt = `⏳ 유물 ${r.cutCount}개 · −${r.timeCut.toFixed(1)}초` + (gh ? ' · 고스트' : ''); ccls = 'relic'; }
    else if (surv) { ctxt = `서바이벌 · 남은 카트 ${alive}대`; ccls = 'surv'; }
    else if (r.mode === 'infinite') { ctxt = `무한 부스터 · ${p.boostT > 0 ? '질주 중!' : '충전 중…'}`; ccls = 'inf'; }
    if (this.c.chip !== ctxt) { this.c.chip = ctxt; chip.textContent = ctxt; chip.hidden = !ctxt; chip.className = ccls; }
    /* 서바이벌: 꼴찌 탈락 예고 */
    const sw = $('survWarn'); let swTxt = '';
    if (surv && r.state === 'race' && !p.elim && alive > 1) {
      const list = r.karts.filter(k => !k.elim && !k.finish); if (list.length && p.rank === alive) {
        const lead = Math.max(...list.map(k => k.dist)); const left = Math.max(0, (r.nextCp + 1) * r.cpStep - lead);
        swTxt = `⚠ 꼴찌 탈락 예고! 선두까지 ${Math.round(left)}m`;
      }
    }
    if (this.c.sw !== swTxt) { this.c.sw = swTxt; sw.hidden = !swTxt; sw.textContent = swTxt; }
    // 급한 코너 예고 화살표 (약 60m 앞)
    const cw = $('cornerWarn');
    if (r.state === 'race' && !p.wrong && p.v > 18 && !p.elim) {
      let maxK = 0; for (let d = 18; d <= 62; d += 8) { const kv = r.track.curv(p.s + d); if (Math.abs(kv) > Math.abs(maxK)) maxK = kv; }
      if (Math.abs(maxK) > 0.014) { cw.hidden = false; cw.textContent = maxK > 0 ? '◀◀ 좌회전' : '우회전 ▶▶'; cw.classList.toggle('right', maxK < 0); }
      else cw.hidden = true;
    } else cw.hidden = true;
    // 하단 중앙 드리프트 단계 / 순부 콤보 칩
    const dc = $('driftChip');
    if (r.state === 'race' && p.drift) {
      dc.hidden = false; dc.className = p.stage === 2 ? 's2' : '';
      dc.textContent = p.stage === 2 ? '🔥 2단 터보 준비!' : p.stage === 1 ? '⚡ 1단 터보 준비' : '드리프트 중…';
    } else if (r.state === 'race' && p.combo > 0 && p.comboT > 0) {
      dc.hidden = false; dc.className = 'combo'; dc.textContent = `순간 부스터 ×${p.combo}`;
    } else if (r.state === 'race' && p.drafting) {
      dc.hidden = false; dc.className = ''; dc.textContent = '💨 드래프트 +8%';
    } else dc.hidden = true;
    const hot = p.boostT > 0; if (this.c.hot !== hot) { this.c.hot = hot; document.querySelector('.speed').classList.toggle('hot', hot); }
    const nim = r.mode === 'speed' || r.mode === 'infinite';
    if (nim) { const nmax = r.mode === 'infinite' ? C.PHYS.infiniteMax : C.PHYS.nitroMax; $('gauge').style.transform = `scaleX(${p.nitro >= nmax ? 1 : p.gauge})`; const s2 = p.stage === 2 || p.nitro >= nmax; if (this.c.s2 !== s2) { this.c.s2 = s2; $('gaugeBox').classList.toggle('s2', s2); } }
    const list = nim ? Array(p.nitro).fill('nitro') : (r.mode === 'item' ? p.items : []), key = list.join(); if (this.c.key !== key) { this.c.key = key; [...$('slots').children].forEach((e, i) => { e.innerHTML = list[i] ? IC[list[i]] : ''; e.classList.toggle('full', !!list[i]); }); $('t-act-ic').innerHTML = list[0] ? IC[list[0]] : ''; $('t-act-n').textContent = nim ? '부스터' + (p.nitro > 1 ? ' ×' + p.nitro : '') : r.mode === 'item' ? (p.items[0] ? '사용' + (p.items.length > 1 ? ' ×2' : '') : '아이템') : '부스터'; $('t-act').classList.toggle('empty', !list[0]); }
    const c = $('map').getContext('2d'); c.clearRect(0, 0, 260, 260); c.drawImage(mapBase, 0, 0); for (const k of r.karts) { if (k.elim) continue; const [x, y] = mapT(k.x, k.z); c.beginPath(); c.arc(x, y, k.isPlayer ? 13 : 9, 0, 7); c.fillStyle = '#' + k.color.toString(16).padStart(6, '0'); c.fill(); c.lineWidth = k.isPlayer ? 5 : 3; c.strokeStyle = k.isPlayer ? '#ffffff' : '#0d1936'; c.stroke(); if (k.isPlayer) { c.beginPath(); c.arc(x, y, 16.5, 0, 7); c.lineWidth = 3; c.strokeStyle = '#0d1936'; c.stroke(); } }
  },
  anim(id, cls, txt) { const e = $(id); e.textContent = txt; e.className = cls; void e.offsetWidth; e.classList.add('on'); },
  toast(t, bad) { this.anim('toast', bad ? 'bad' : '', t); }, count(n) { this.anim('big', '', n ? n : 'GO!'); }, big(t) { this.anim('big', 'word', t); },

  results(r) {
    const p = r.player, list = r.results(), solo = r.karts.length === 1, mi = SK.modeInfo(r.mode);
    let title; if (r.mode === 'survival') title = p.elim ? '탈락!' : '최후의 1인! 우승!'; else if (solo) title = r.mode === 'relic' ? (G.newTotal ? '새 기록 달성!' : '기록 도전 완료') : '기록 도전 완료'; else title = p.rank === 1 ? '1위! 우승이에요' : p.rank + '위로 완주';
    $('r-title').textContent = title;
    $('r-sub').textContent = `${r.track.def.name} · ${mi.name}${r.karts.length > 1 ? ' · ' + C.AI[r.level].name : ''}`;
    $('r-list').innerHTML = list.map(x => `<li class="${x.k === p ? 'me' : ''}${x.elim ? ' out' : ''}"><b>${x.rank}위</b><i style="background:#${x.k.color.toString(16).padStart(6, '0')}"></i><span>${x.k.name}</span><span>${x.elim ? '탈락' : (x.guess ? '약 ' : '') + U.time(x.time)}</span></li>`).join('');
    const b = SK.store.data.best[G.recKey()] || {};
    $('r-rec').innerHTML = (r.mode === 'relic' ? `<span>유물 ${r.cutCount}개 −${r.timeCut.toFixed(1)}초</span>` : '') + p.laps.map((t, i) => `<span>${i + 1}바퀴 ${U.time(t)}</span>`).join('') + (p.finish != null ? `<span>최고 ${U.time(b.total)}</span>` : '') + (G.newTotal ? `<mark>최고 기록 갱신!${G.oldBest ? ' −' + (G.oldBest - p.finish).toFixed(2) + '초' : ''}</mark>` : '') + (G.newLap && !G.newTotal ? '<mark>한 바퀴 최고 기록!</mark>' : '') + (r.mode === 'relic' && G.newTotal ? '<mark>고스트 저장됨!</mark>' : '');
    this.show('result');
  },

  /* ---------- 개발자 화면 ---------- */
  unlock() { unlocked = true; this.dev(); },
  dev() {
    const B = $('dev-body'), D = SK.store.data; clearInterval(timer);
    if (!unlocked) {
      const first = !D.dev; B.innerHTML = `<p>${first ? '처음 들어왔습니다. 사용할 비밀번호를 정해 주세요. (4자 이상, 이 기기에만 저장)' : '비밀번호를 입력해 주세요.'}</p><div class="btns"><input type="password" id="dv-pw" autocomplete="off" aria-label="비밀번호"><button class="sub" id="dv-in">${first ? '정하기' : '들어가기'}</button></div><p id="dv-msg"></p>`;
      const go = () => { const v = $('dv-pw').value; if (first) { if (v.length < 4) { $('dv-msg').textContent = '4자 이상으로 정해 주세요.'; return; } const salt = Math.random().toString(36).slice(2); D.dev = { salt, hash: sha(salt + v) }; SK.store.save(); } else if (sha(D.dev.salt + v) !== D.dev.hash) { $('dv-msg').textContent = '비밀번호가 맞지 않습니다.'; return; } unlocked = true; this.dev(); }; $('dv-in').onclick = go; $('dv-pw').onkeydown = e => { if (e.key === 'Enter') go(); }; return;
    }
    B.innerHTML = `<div><h3>상태</h3><dl id="dv-st"></dl></div><div><h3>점검</h3><div class="btns"><button class="sub" id="dv-store">저장소 점검</button><button class="sub" id="dv-snd">소리 점검</button><button class="sub" id="dv-vib">진동 점검</button><button class="sub" id="dv-sim">자동 완주 점검</button><button class="sub" id="dv-auto"></button><button class="sub" id="dv-q">화질 최고로 되돌리기</button></div></div><div><h3>조작감 조정</h3><p>값을 움직이면 바로 저장되고 적용됩니다.</p><div class="tune" id="dv-tune"></div><div class="btns" style="margin-top:8px"><button class="sub" id="dv-def">처음 값으로</button><button class="sub" id="dv-copy">조정값 복사</button></div></div><div><h3>기록</h3><pre id="dv-log"></pre><div class="btns" style="margin-top:8px"><button class="sub" id="dv-lc">기록 복사</button></div></div>`;
    const P = C.PHYS, tune = () => { $('dv-tune').innerHTML = ''; for (const [k, n, a, b, s] of TUNE) { const l = document.createElement('label'); l.innerHTML = `<span>${n}</span><b>${P[k]}</b><input type="range" min="${a}" max="${b}" step="${s}" value="${P[k]}">`; l.lastChild.oninput = e => { P[k] = +e.target.value; l.children[1].textContent = P[k]; D.tune[k] = P[k]; SK.store.save(); }; $('dv-tune').append(l); } }; tune();
    const st = () => { if (!$('dv-st')) return; const i = G.r.info, rows = [['판 번호', C.VERSION], ['초당 화면 수', G.fps.toFixed(0)], ['화면 크기', `${G.W}×${G.H} (배율 ${G.pr.toFixed(2)})`], ['화질', G.qName() + (G.opt.quality === 'auto' ? ` (자동 단계 ${G.q})` : '')], ['그리기 횟수', i.render.calls], ['삼각형 수', i.render.triangles.toLocaleString()], ['소리', SK.audio.state], ['진동 지원', navigator.vibrate ? '있음' : '없음'], ['조작 방식', G.isTouch ? '손가락' : '키보드'], ['3차원 엔진', THREE.REVISION + '판'], ['트랙·모드', SK.TRACKS.length + '개 · ' + SK.MODES.length + '개']]; $('dv-st').innerHTML = rows.map(r => `<dt>${r[0]}</dt><dd>${r[1]}</dd>`).join(''); const t = SK.logs.slice().reverse().join('\n'); if ($('dv-log').textContent !== t) $('dv-log').textContent = t; }; st(); timer = setInterval(st, 500);
    const copy = t => { const ok = () => SK.log('복사함'), alt = () => { const a = document.createElement('textarea'); a.value = t; document.body.append(a); a.select(); let r = false; try { r = document.execCommand('copy'); } catch (e) { } a.remove(); SK.log(r ? '복사함' : '복사하지 못함'); }; if (navigator.clipboard) navigator.clipboard.writeText(t).then(ok, alt); else alt(); };
    $('dv-store').onclick = () => { const ok = SK.store.save(); let same = false; try { same = !!JSON.parse(localStorage.getItem(SK.store.KEY)); } catch (e) { } SK.log(ok && same ? '저장소 정상' : '저장소를 쓸 수 없음 (기록이 남지 않음)'); }; $('dv-snd').onclick = () => { SK.audio.init(); ['got', 'mini', 'boost', 'relic', 'win'].forEach((n, i) => setTimeout(() => SK.audio.play(n), i * 900)); SK.log('소리 점검: 획득 → 미니 터보 → 부스터 → 유물 → 팡파르'); }; $('dv-vib').onclick = () => { let r = false; try { r = navigator.vibrate && navigator.vibrate([80, 60, 160]); } catch (e) { } SK.log(r ? '진동 신호 보냄' : '진동을 쓸 수 없음'); };
    $('dv-sim').onclick = () => { SK.log('자동 완주 점검 시작 (7개 트랙 × 5개 모드)'); setTimeout(() => { for (const t of SK.TRACKS) for (const m of SK.MODES) { const r = SK.simulate(t.id, 'normal', m.id); SK.log(`${t.name} ${m.name}: ${r.ok ? '완주' : '실패'}, 1위 ${r.res[0].time != null ? U.time(r.res[0].time) : '탈락'}`); } }, 60); };
    const au = () => $('dv-auto').textContent = G.auto ? '내 카트 자동 운전 끄기' : '내 카트 자동 운전 켜기'; au(); $('dv-auto').onclick = () => { G.auto = !G.auto; au(); SK.log(G.auto ? '자동 운전 켬 (기록은 저장 안 함)' : '자동 운전 끔'); }; $('dv-q').onclick = () => { G.opt.quality = 'high'; G.q = 0; G.saveOpt(); G.applyQuality(); SK.log('화질 최고로'); };
    $('dv-def').onclick = () => { Object.assign(P, SK.PHYS_DEFAULT); D.tune = {}; SK.store.save(); tune(); SK.log('조작감 처음 값으로'); }; $('dv-copy').onclick = () => copy(TUNE.map(([k, n]) => `${k}: ${P[k]},  // ${n}`).join('\n')); $('dv-lc').onclick = () => copy(SK.logs.join('\n'));
  },
};
})();
