/* ===== Shuō吧 중국어 회화 ===== */
const $ = s => document.querySelector(s);
const esc = s => String(s ?? '').replace(/[&<>"']/g, c => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c]));
const NA = window.ShuobaAndroid || null;
const rnd = n => Math.floor(Math.random() * n);
const shuffle = a => { a = a.slice(); for (let i = a.length - 1; i > 0; i--) { const j = rnd(i + 1); [a[i], a[j]] = [a[j], a[i]]; } return a; };
const pick = a => a[rnd(a.length)];
const DAY = 864e5;
const pad = n => String(n).padStart(2, '0');
const dstr = d => `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}`;
const today = () => dstr(new Date());
function toast(t) { const e = $('#toast'); e.textContent = t; e.classList.add('on'); clearTimeout(toast.h); toast.h = setTimeout(() => e.classList.remove('on'), 2200); }

/* ---------- 저장 ---------- */
const KEY = 'shuoba_v1';
const DEF = {
  cards: {}, my: [], decks: { phr: true, voc: true, dlg: true, gram: true, my: true },
  set: { newPerDay: 15, rate: 1, voice: '', goal: 30, remind: { on: false, t: '20:00' }, py: 'always', dir: 'ko2zh', call: { on: false, t: '21:00', days: [1, 2, 3, 4, 5], topic: 'free', lv: 6, model: 'gemini-3.1-flash-lite', ko: true } },
  log: {}, les: { d: {}, g: {} }, qs: {}, tp: {}, tone: {}, seq: 1
};
function load() {
  let o = {}; try { o = JSON.parse(localStorage.getItem(KEY)) || {}; } catch (e) { }
  const s = JSON.parse(JSON.stringify(DEF));
  for (const k in o) s[k] = (s[k] && typeof s[k] === 'object' && !Array.isArray(s[k])) ? Object.assign(s[k], o[k]) : o[k];
  s.set.remind = Object.assign({}, DEF.set.remind, s.set.remind);
  s.set.call = Object.assign({}, DEF.set.call, s.set.call);
  if (!s.mig2) { s.mig2 = 1; if (s.set.rate === 0.9) s.set.rate = 1; if (s.set.call.lv === 3) s.set.call.lv = 6; }
  return s;
}
let S = load();
function save() { try { localStorage.setItem(KEY, JSON.stringify(S)); } catch (e) { toast('저장 공간이 부족해요'); } }
function logDay(d = today()) { return S.log[d] || (S.log[d] = { n: 0, nw: 0 }); }
function bump(n = 1) { logDay().n += n; save(); }

/* ---------- 데이터 ---------- */
const { vocab: VOC, phrases: PHR, dialogues: DLG, grammar: GRM } = DATA;
const CHARPY = {}; // 한자 → 가장 흔한 병음(성조 포함)
(() => {
  const cnt = {};
  const add = (z, p) => { const a = P.align(z, p); if (!a) return; a.forEach(w => [...w.w].forEach((c, i) => { if (w.s[i] === 'r' && c === '儿') return; const k = c + '|' + w.s[i].toLowerCase(); cnt[k] = (cnt[k] || 0) + 1; })); };
  VOC.forEach(v => add(v.z, v.p)); PHR.forEach(v => add(v.z, v.p)); DLG.forEach(d => d.L.forEach(v => add(v.z, v.p))); GRM.forEach(g => g.E.forEach(v => add(v.z, v.p)));
  const best = {};
  for (const k in cnt) { const [c, s] = k.split('|'); if (!best[c] || cnt[k] > best[c][1]) best[c] = [s, cnt[k]]; }
  for (const c in best) CHARPY[c] = best[c][0];
})();
const plainOf = c => CHARPY[c] ? P.plain(CHARPY[c]).replace(/ü/g, 'v') : c;
function autoPy(z) { let out = [], buf = ''; for (const c of z) { if (P.HZ.test(c)) { if (buf) { out.push(buf); buf = ''; } out.push(CHARPY[c] || '?'); } else if (/[，。！？,.!?]/.test(c)) { out[out.length - 1] = (out[out.length - 1] || '') + ({ '，': ',', '。': '.', '！': '!', '？': '?' }[c] || c); } else if (c.trim()) buf += c; } if (buf) out.push(buf); return out.join(' '); }

const DECKS = {
  phr: { n: '회화 문장', d: `상황별 ${PHR.length}문장 · 한국어를 보고 중국어로 말하기` },
  voc: { n: '핵심 단어', d: `HSK 1~6급 ${VOC.length}단어 · 뜻 보고 떠올리기` },
  dlg: { n: '대화 레슨', d: '끝낸 회화 레슨의 대화 문장 · 레슨 탭에서 레슨을 끝내면 들어와요' },
  gram: { n: '문법 포인트', d: '끝낸 문법 레슨의 연습 문제 · 간격을 두고 다시 나와요' },
  my: { n: '내 카드', d: '직접 추가한 문장·단어 · 내 카드 탭에서 만들 수 있어요' }
};
function item(id) {
  const t = id[0];
  if (t === 'p') { const v = PHR[+id.slice(1)]; return v && { id, deck: 'phr', z: v.z, p: v.p, k: v.k, tag: v.t }; }
  if (t === 'v') { const v = VOC[+id.slice(1)]; return v && { id, deck: 'voc', z: v.z, p: v.p, k: v.k, tag: `HSK ${v.lv} · ${v.c}` }; }
  if (t === 'd') { const [a, b] = id.slice(1).split('_').map(Number); const v = DLG[a]?.L[b]; return v && { id, deck: 'dlg', z: v.z, p: v.p, k: v.k, tag: DLG[a].n }; }
  if (t === 'g') { const [a, b] = id.slice(1).split('_').map(Number); const q = GRM[a]?.Q[b]; return q && { id, deck: 'gram', q, gi: a, tag: GRM[a].n }; }
  if (t === 'm') { const v = S.my.find(x => x.id === id); return v && { id, deck: 'my', z: v.z, p: v.p, k: v.k, memo: v.memo, tag: v.g || '내 카드' }; }
}
function deckIds(dk) {
  if (dk === 'phr') return PHR.map((_, i) => 'p' + i).sort((a, b) => PHR[+a.slice(1)].lv - PHR[+b.slice(1)].lv);
  if (dk === 'voc') return VOC.map((_, i) => 'v' + i).sort((a, b) => VOC[+a.slice(1)].lv - VOC[+b.slice(1)].lv);
  if (dk === 'dlg') return DLG.flatMap((d, i) => S.les.d[i] ? d.L.map((_, j) => `d${i}_${j}`) : []);
  if (dk === 'gram') return GRM.flatMap((g, i) => S.les.g[i] ? g.Q.map((_, j) => `g${i}_${j}`) : []);
  if (dk === 'my') return S.my.map(x => x.id);
  return [];
}

/* ---------- 간격 반복 ---------- */
function nextIvl(c, g) {
  c = c || { ivl: 0, ease: 2.5, reps: 0 };
  if (g === 0) return 0;
  if (g === 1) return c.reps === 0 ? 1 : Math.max(1, Math.round(c.ivl * 1.2));
  if (g === 2) return c.reps === 0 ? 1 : c.reps === 1 ? 3 : Math.max(c.ivl + 1, Math.round(c.ivl * c.ease));
  return c.reps === 0 ? 3 : c.reps === 1 ? 5 : Math.max(c.ivl + 2, Math.round(c.ivl * c.ease * 1.3));
}
const ivlLabel = d => d === 0 ? '10분' : d < 30 ? d + '일' : d < 365 ? Math.round(d / 30) + '달' : (d / 365).toFixed(1) + '년';
function grade(id, g) {
  const now = Date.now(); const isNew = !S.cards[id];
  const c = S.cards[id] || { ivl: 0, ease: 2.5, reps: 0, lapses: 0 };
  const iv = nextIvl(c, g);
  if (g === 0) { if (c.reps) c.lapses++; c.reps = 0; c.ease = Math.max(1.3, c.ease - .2); c.ivl = 0; c.due = now + 10 * 60e3; }
  else {
    if (g === 1) c.ease = Math.max(1.3, c.ease - .15); if (g === 3) c.ease = Math.min(3.2, c.ease + .15);
    c.ivl = iv; c.reps++;
    const d = new Date(); d.setHours(4, 0, 0, 0); c.due = d.getTime() + iv * DAY;
  }
  c.last = now; S.cards[id] = c;
  const L = logDay(); L.n++; if (isNew) L.nw++;
  save();
}
function dueIds() { const now = Date.now(); const out = []; for (const dk in S.decks) if (S.decks[dk]) for (const id of deckIds(dk)) { const c = S.cards[id]; if (c && c.due <= now) out.push(id); } return out.sort((a, b) => S.cards[a].due - S.cards[b].due); }
function newLeft() { return Math.max(0, S.set.newPerDay - (logDay().nw || 0)); }
function newIds(n) {
  const lists = Object.keys(DECKS).filter(dk => S.decks[dk]).map(dk => deckIds(dk).filter(id => !S.cards[id]));
  const out = []; let k = 0;
  // 회화 문장을 중심으로, 다른 덱을 섞어 냄 (회화 2 : 나머지 1)
  while (out.length < n && lists.some(l => l.length)) {
    const order = lists.map((l, i) => i).filter(i => lists[i].length);
    const i = order[k % order.length]; k++;
    out.push(lists[i].shift());
    if (i === 0 && lists[0].length && out.length < n && Object.keys(DECKS)[0] === 'phr' && S.decks.phr) out.push(lists[0].shift());
  }
  return out.slice(0, n);
}
function streak() {
  let d = new Date(), n = 0;
  if (!(S.log[dstr(d)]?.n > 0)) d = new Date(d.getTime() - DAY);
  while (S.log[dstr(d)]?.n > 0) { n++; d = new Date(d.getTime() - DAY); }
  return n;
}

/* ---------- 음성 ---------- */
const TTS = {
  voices: [],
  init() {
    if (NA) { try { this.voices = JSON.parse(NA.voices() || '[]'); } catch (e) { } window.onVoices = j => { try { this.voices = JSON.parse(j); if (tab === 'settings' && !stack.length) render(); } catch (e) { } }; }
    else if (window.speechSynthesis) { const f = () => { this.voices = speechSynthesis.getVoices().filter(v => /^(zh|cmn|yue)/i.test(v.lang)).map(v => ({ name: v.name, locale: v.lang, network: !v.localService })); }; f(); speechSynthesis.onvoiceschanged = () => { f(); if (tab === 'settings' && !stack.length) render(); }; }
  },
  _cb: null,
  speak(t, rate, cb) {
    rate = rate || S.set.rate; t = String(t || '').replace(/＿+/g, '');
    this._cb = cb || null;
    if (!t) { if (cb) cb(); return; }
    if (NA) { NA.speak(t, rate, S.set.voice || ''); return; }
    if (!window.speechSynthesis) { toast('이 브라우저는 음성을 지원하지 않아요'); return; }
    speechSynthesis.cancel();
    const u = new SpeechSynthesisUtterance(t); u.lang = 'zh-CN'; u.rate = rate;
    const v = speechSynthesis.getVoices().find(v => v.name === S.set.voice) || speechSynthesis.getVoices().find(v => /^zh[-_]CN/i.test(v.lang));
    if (v) { u.voice = v; u.lang = v.lang; }
    u.onend = () => { const c = this._cb; if (c) { this._cb = null; c(); } };
    speechSynthesis.speak(u);
  }
};
window.onTtsDone = () => { const c = TTS._cb; if (c) { TTS._cb = null; c(); } };
const STT = {
  ok() { if (NA) return !!(NA.canListen && NA.canListen()); return !!(window.SpeechRecognition || window.webkitSpeechRecognition); },
  listen(cb) {
    if (NA) { window.onSpeech = (t, e) => cb(t, e); NA.listen('zh-CN'); return; }
    const R = new (window.SpeechRecognition || window.webkitSpeechRecognition)();
    R.lang = 'zh-CN'; R.interimResults = false; R.maxAlternatives = 1;
    let got = false;
    R.onresult = e => { got = true; cb(e.results[0][0].transcript, null); };
    R.onerror = e => { got = true; cb(null, e.error); };
    R.onend = () => { if (!got) cb(null, 'no-speech'); };
    R.start();
  }
};
// 말한 문장 비교: 한자를 병음(성조 없이)으로 바꿔 비교 → 동음자(他/她)도 맞게 처리
const NUM = { '0': '零', '1': '一', '2': '二', '3': '三', '4': '四', '5': '五', '6': '六', '7': '七', '8': '八', '9': '九' };
const hz = s => [...String(s || '')].map(c => NUM[c] || c).filter(c => P.HZ.test(c));
function lcsTable(a, b) { const m = a.length, n = b.length, T = Array.from({ length: m + 1 }, () => new Array(n + 1).fill(0)); for (let i = m - 1; i >= 0; i--) for (let j = n - 1; j >= 0; j--) T[i][j] = a[i] === b[j] ? T[i + 1][j + 1] + 1 : Math.max(T[i + 1][j], T[i][j + 1]); return T; }
function compare(target, said) {
  const A = hz(target), B = hz(said); const a = A.map(plainOf), b = B.map(plainOf);
  const T = lcsTable(a, b); const marks = new Array(A.length).fill(false);
  let i = 0, j = 0; while (i < a.length && j < b.length) { if (a[i] === b[j]) { marks[i] = true; i++; j++; } else if (T[i + 1][j] >= T[i][j + 1]) i++; else j++; }
  const score = A.length + B.length ? Math.round(200 * T[0][0] / (A.length + B.length)) : 0;
  const html = '<span class="diff zh">' + A.map((c, k) => `<span class="${marks[k] ? 'o' : 'x'}">${esc(c)}</span>`).join('') + '</span>';
  return { score, html };
}

/* ---------- 표시 도우미 ---------- */
function pyHTML(p) {
  if (!p) return '';
  return String(p).split(/(\s+|[，。！？,.!?;；:：“”"]+)/).map(tok => {
    if (!tok || /^\s+$/.test(tok) || /^[，。！？,.!?;；:：“”"]+$/.test(tok)) return esc(tok);
    return P.sylls(tok).map(s => `<span class="t${P.tone(s)}">${esc(s)}</span>`).join('');
  }).join('');
}
const spk = (z, label = '🔊') => `<button class="icon" data-a="say" data-v="${esc(z)}">${label}</button>`;
function sentHTML(v, big) { return `<div class="zh" style="font-size:${big ? 30 : 21}px">${esc(v.z)}</div>${S.set.py !== 'hide' && v.p ? `<div class="py">${pyHTML(v.p)}</div>` : ''}<div class="mut">${esc(v.k || '')}</div>`; }

/* ---------- 화면 틀 ---------- */
let tab = 'today', stack = [], A = {};
const main = $('#main');
function render() {
  document.querySelectorAll('#tabs button').forEach(b => b.classList.toggle('on', b.dataset.t === tab));
  const v = stack.length ? stack[stack.length - 1] : TABS[tab];
  A = {}; const out = v(); main.innerHTML = out.html; A = out.act || {}; out.after && out.after();
}
function go(t) { const top = stack[stack.length - 1]; if (top && top._leave) top._leave(); tab = t; stack = []; render(); scrollTo(0, 0); }
function push(fn) { stack.push(fn); render(); scrollTo(0, 0); }
function pop() { stack.pop(); render(); scrollTo(0, 0); }
window.goBack = () => { if (window.speechSynthesis) speechSynthesis.cancel(); const top = stack[stack.length - 1]; if (top && top._leave) top._leave(); if (stack.length) { pop(); return 1; } if (tab !== 'today') { go('today'); return 1; } return 0; };
document.querySelector('#tabs').onclick = e => { const b = e.target.closest('button'); if (b) go(b.dataset.t); };
main.addEventListener('click', e => {
  const b = e.target.closest('[data-a]'); if (!b) return;
  const a = b.dataset.a, v = b.dataset.v;
  if (a === 'say') { TTS.speak(v); return; }
  if (a === 'back') { pop(); return; }
  if (a === 'spd') { S.set.rate = +v; save(); render(); toast('말 속도 ' + v + '×'); return; }
  if (A[a]) A[a](v, b, e);
});
main.addEventListener('change', e => { const b = e.target.closest('[data-c]'); if (b && A[b.dataset.c]) A[b.dataset.c](b.value, b, e); });
main.addEventListener('input', e => { const b = e.target.closest('[data-i]'); if (b && A[b.dataset.i]) A[b.dataset.i](b.value, b, e); });
const BACK = '<button class="back" data-a="back">← 돌아가기</button>';
const SPEEDS = [[.6, '0.6'], [.75, '0.75'], [.9, '0.9'], [1, '1.0'], [1.15, '1.15'], [1.3, '1.3']];
const speedBar = () => `<div class="spd"><span class="mut small">🐢 말 속도</span><div class="seg sm">${SPEEDS.map(([v, l]) => `<button class="${Math.abs(v - S.set.rate) < .01 ? 'on' : ''}" data-a="spd" data-v="${v}">${l}×</button>`).join('')}</div><span class="mut small">🐇</span></div>`;
const segHTML = (name, opts, cur) => `<div class="seg">${opts.map(([v, l]) => `<button class="${String(v) === String(cur) ? 'on' : ''}" data-a="${name}" data-v="${v}">${l}</button>`).join('')}</div>`;

/* ===== 오늘 ===== */
function vToday() {
  const due = dueIds().length, nl = Math.min(newLeft(), newIds(newLeft()).length), L = logDay(), goal = S.set.goal;
  const days = []; for (let i = 6; i >= 0; i--) { const d = new Date(Date.now() - i * DAY); days.push([d, S.log[dstr(d)]?.n || 0]); }
  const max = Math.max(10, ...days.map(x => x[1]));
  const left = due + nl;
  const html = `
  <div class="row"><div class="stat"><b>${due}</b><span>복습할 카드</span></div><div class="stat"><b>${nl}</b><span>오늘 새 카드</span></div><div class="stat"><b>${streak()}<small>일</small></b><span>연속 학습</span></div></div>
  <div class="card" style="margin-top:12px"><div style="display:flex;justify-content:space-between;gap:10px"><b style="font-size:19px">오늘 목표 ${L.n} / ${goal}</b><span class="mut">카드·문제·말하기 합계</span></div><div class="bar"><i style="width:${Math.min(100, L.n / goal * 100)}%"></i></div></div>
  <button class="btn" data-a="study" ${left ? '' : 'disabled'}>${left ? `이어서 하기 · 남은 ${left}장` : '오늘 카드 끝! 🎉'}</button>
  ${left ? '' : `<button class="link" data-a="extra">새 카드 5장 더 하기</button>`}
  <button class="btn sec" data-a="prac">다른 연습 · 레벨 문제 · 듣기 · 말하기 · 단어</button>
  <h2>최근 7일</h2>
  <div class="card"><div class="chart">${days.map(([d, n], i) => `<div class="${i === 6 ? 'today' : ''}"><em>${n || ''}</em><i style="height:${n / max * 100}%"></i><span>${'일월화수목금토'[d.getDay()]}</span></div>`).join('')}</div></div>
  <h2>덱</h2>
  ${Object.entries(DECKS).map(([k, d]) => { const ids = deckIds(k), seen = ids.filter(id => S.cards[id]).length; return `<div class="card deck"><div class="t"><b>${d.n}</b><span class="c">${seen}/${ids.length}</span><div class="mut">${d.d}</div><div class="bar"><i style="width:${ids.length ? seen / ids.length * 100 : 0}%"></i></div></div><label class="toggle"><input type="checkbox" data-c="deck" value="${k}" ${S.decks[k] ? 'checked' : ''}><i></i></label></div>`; }).join('')}
  <p class="mut small" style="text-align:center">단어·문법 범위: HSK 3.0(2025 개정 「국제중국어교육 중국어수준등급표준」) 1~6급</p>`;
  return {
    html, act: {
      study: () => push(vStudy()),
      extra: () => { const L = logDay(); L.nw = Math.max(0, (L.nw || 0) - 5); save(); render(); },
      prac: () => go('practice'),
      deck: (v, el) => { S.decks[el.value] = el.checked; save(); render(); }
    }
  };
}

/* ===== 카드 학습 ===== */
function vStudy() {
  let q = [...dueIds(), ...newIds(newLeft())], i = 0, shown = false, said = null, dirZh = null, picked = null, spoken = -1; const chMap = {};
  const total = q.length;
  return function () {
    if (i >= q.length) return { html: `${BACK}<div class="card fc"><div style="font-size:48px">🎉</div><h3>오늘 카드를 다 했어요</h3><p class="mut">${total}장 학습 · 오늘 목표 ${logDay().n}/${S.set.goal}</p></div><button class="btn" data-a="back">처음 화면으로</button>`, act: {} };
    let it = item(q[i]);
    while (!it && i < q.length) { i++; it = item(q[i]); }
    if (!it) return { html: `${BACK}<div class="card fc"><h3>카드가 없어요</h3></div>`, act: {} };
    const head = `${BACK}<div class="prog"><span>${esc(DECKS[it.deck].n)}</span><span>${i + 1} / ${q.length}</span></div>`;
    const finish = g => { grade(it.id, g); if (g === 0) q.push(it.id); i++; shown = false; said = null; dirZh = null; picked = null; render(); };
    if (it.deck === 'gram') {
      const qq = it.q; const C = chMap[it.id] || (chMap[it.id] = shuffle([qq.a, ...qq.w]));
      const full = qq.q.replace('＿', qq.a);
      return {
        html: `${head}<div class="card"><span class="tag">${esc(it.tag)}</span><div class="q zh">${esc(qq.q).replace('＿', '<u>&nbsp;＿＿&nbsp;</u>')}</div><div class="mut">${esc(qq.k)}</div></div>
        ${C.map(c => `<button class="ch zh ${picked ? (c === qq.a ? 'ok' : c === picked ? 'bad' : '') : ''}" data-a="pick" data-v="${esc(c)}">${esc(c)}</button>`).join('')}
        ${picked ? `<div class="fb ${picked === qq.a ? 'ok' : 'bad'}">${picked === qq.a ? '정답!' : '정답은 ' + esc(qq.a)} <div class="zh" style="font-size:20px;margin-top:6px">${esc(full)} ${spk(full)}</div></div><button class="btn" data-a="nx">다음</button>` : ''}`,
        act: { pick: v => { if (picked) return; picked = v; TTS.speak(full); render(); }, nx: () => { delete chMap[it.id]; finish(picked === qq.a ? 2 : 0); } }
      };
    }
    if (dirZh === null) dirZh = S.set.dir === 'zh2ko' || (S.set.dir === 'mix' && Math.random() < .5);
    const c = S.cards[it.id];
    const front = dirZh
      ? `<div class="zh" style="font-size:34px">${esc(it.z)}</div>${(S.set.py === 'always' || shown) && it.p ? `<div class="py">${pyHTML(it.p)}</div>` : ''}${shown ? `<div class="ko" style="margin-top:14px">${esc(it.k)}</div>` : ''}`
      : `<div class="ko">${esc(it.k)}</div>${shown ? `<div class="zh">${esc(it.z)}</div>${it.p && S.set.py !== 'hide' ? `<div class="py">${pyHTML(it.p)}</div>` : ''}` : ''}`;
    const html = `${head}<div class="card fc"><div><span class="tag">${esc(it.tag)}${c ? '' : ' · 새 카드'}</span></div>${front}
      ${shown && it.memo ? `<div class="memo">${esc(it.memo)}</div>` : ''}
      ${said ? `<div class="memo">내 발음 인식: ${said.html} <b>${said.score}점</b></div>` : ''}
      <div style="margin-top:14px">${(shown || dirZh) ? spk(it.z) : ''}${!shown && !dirZh && STT.ok() ? '<button class="icon" data-a="mic" title="말해 보기">🎤</button>' : ''}</div></div>
      ${shown ? `<div class="grades">${['다시', '어려움', '좋음', '쉬움'].map((l, g) => `<button class="g${g}" data-a="g" data-v="${g}">${l}<small>${ivlLabel(nextIvl(c, g))}</small></button>`).join('')}</div>`
        : `<button class="btn" data-a="show">${dirZh ? '뜻 보기' : '정답 보기'}</button><p class="mut small" style="text-align:center">${dirZh ? '소리 내어 읽고 뜻을 떠올려 보세요' : '중국어로 소리 내어 말해 본 뒤 정답을 확인하세요' + (STT.ok() ? ' · 🎤로 발음 확인' : '')}</p>`}`;
    return {
      html, after: () => { if (dirZh && !shown && spoken !== i) { spoken = i; TTS.speak(it.z); } },
      act: {
        show: () => { shown = true; TTS.speak(it.z); render(); },
        g: v => finish(+v),
        mic: (v, b) => { b.classList.add('on'); STT.listen((t, e) => { if (e || !t) { toast('잘 못 들었어요. 다시 해 보세요'); b.classList.remove('on'); return; } said = compare(it.z, t); shown = true; TTS.speak(it.z); render(); }); }
      }
    };
  };
}

/* ===== 퀴즈 엔진 ===== */
function record(qid, topic, ok) {
  S.qs[qid] = { ok, t: Date.now() };
  if (topic) { const t = S.tp[topic] || (S.tp[topic] = { ok: 0, n: 0 }); t.n++; if (ok) t.ok++; }
  logDay().n++; save();
}
function weight(qid) { const r = S.qs[qid]; if (!r) return 1.2; if (!r.ok) return 3; return .25 + Math.min(1, (Date.now() - r.t) / (7 * DAY)); }
function wsample(arr, n, idf) { const pool = arr.slice(), out = []; while (out.length < n && pool.length) { const ws = pool.map(x => weight(idf(x))); let r = Math.random() * ws.reduce((a, b) => a + b, 0), k = 0; while (k < pool.length - 1 && (r -= ws[k]) > 0) k++; out.push(pool.splice(k, 1)[0]); } return out; }

function vQuiz(title, qs, onDone, hook) {
  let i = 0, st = {}, score = 0, wrong = [];
  return function () {
    if (i >= qs.length) {
      if (!st.fin) { st.fin = 1; onDone && onDone(score, qs.length); }
      return { html: `${BACK}<div class="card fc"><div style="font-size:44px">${score / qs.length >= .8 ? '🎉' : score / qs.length >= .5 ? '👍' : '💪'}</div><h3>${esc(title)}</h3><p style="font-size:26px;font-weight:800;margin:6px">${score} / ${qs.length}</p><p class="mut">틀린 문제는 다음에 더 자주 나와요</p></div>${wrong.length ? '<button class="btn sec" data-a="again">틀린 문제 다시 풀기</button>' : ''}<button class="btn" data-a="back">돌아가기</button>`, act: { again: () => { stack[stack.length - 1] = vQuiz(title + ' · 다시', shuffle(wrong).map(q => Object.assign({}, q, { _c: null }))); render(); } } };
    }
    const q = qs[i];
    const head = `${BACK}<div class="prog"><span>${esc(title)}</span><span>${i + 1} / ${qs.length} · ${score}점</span></div>`;
    const done = ok => { if (st.done) return; st.done = true; st.ok = ok; if (ok) score++; else wrong.push(q); record(q.id, q.topic, ok); hook && hook(q, ok); if (q.after) TTS.speak(q.after.z); render(); };
    const tagH = q.topic ? `<span class="tag">${esc(q.topic)}</span>` : q.lv ? `<span class="tag">HSK ${q.lv}급 구간</span>` : '';
    const next = () => { i++; st = {}; render(); scrollTo(0, 0); };
    const fb = () => st.done ? `<div class="fb ${st.ok ? 'ok' : 'bad'}"><b>${st.ok ? '정답!' : '아쉬워요'}</b>${st.msg ? '<div>' + st.msg + '</div>' : ''}${q.after ? `<div style="margin-top:8px">${sentHTML(q.after)}</div><div>${spk(q.after.z)}${spk(q.after.z, '🐢').replace('data-a="say"', 'data-a="slow"')}</div>` : ''}${q.explain ? `<div class="mut small">${esc(q.explain)}</div>` : ''}</div><button class="btn" data-a="nx">${i + 1 < qs.length ? '다음' : '결과 보기'}</button>` : '';
    const common = { nx: next, slow: v => TTS.speak(v, Math.max(.5, S.set.rate - .3)) };
    if (q.type === 'mc') {
      const C = q._c || (q._c = shuffle(q.choices));
      return {
        html: `${head}<div class="card">${tagH}${q.prompt}${q.audio ? `<div>${spk(q.audio)}</div>` : ''}</div>
        ${C.map(c => `<button class="ch ${q.zhChoices ? 'zh' : ''} ${st.done ? (c === q.ans ? 'ok' : c === st.pick ? 'bad' : '') : ''}" data-a="pick" data-v="${esc(c)}">${esc(c)}</button>`).join('')}${fb()}`,
        after: () => { if (q.audio && !st.played) { st.played = 1; TTS.speak(q.audio); } },
        act: { ...common, pick: v => { if (st.done) return; st.pick = v; if (v !== q.ans) st.msg = '정답: ' + esc(q.ans); done(v === q.ans); } }
      };
    }
    if (q.type === 'order') {
      st.sel = st.sel || []; const T = q._c || (q._c = (() => { let t; do t = shuffle(q.words.map((w, k) => k)); while (q.words.length > 1 && t.every((x, k) => q.words[x] === q.words[k])); return t; })());
      const built = st.sel.map(k => q.words[k]).join('');
      return {
        html: `${head}<div class="card"><span class="tag">${esc(q.topic || '어순 맞추기')}</span><div class="q">${esc(q.k)}</div><div class="mut small">단어를 눌러 중국어 순서대로 놓으세요</div></div>
        <div class="tiles">${st.sel.map((k, n) => `<button data-a="un" data-v="${n}">${esc(q.words[k])}</button>`).join('')}</div>
        <div class="tiles pool">${T.filter(k => !st.sel.includes(k)).map(k => `<button data-a="put" data-v="${k}">${esc(q.words[k])}</button>`).join('')}</div>
        ${st.done ? fb() : `<button class="btn" data-a="chk" ${st.sel.length === q.words.length ? '' : 'disabled'}>확인</button>`}`,
        act: { ...common, put: v => { if (st.done) return; st.sel.push(+v); render(); }, un: v => { if (st.done) return; st.sel.splice(+v, 1); render(); }, chk: () => { const ok = built === q.ans; if (!ok) st.msg = '내 답: <span class="zh">' + esc(built) + '</span>'; done(ok); } }
      };
    }
    if (q.type === 'type') {
      return {
        html: `${head}<div class="card" style="text-align:center"><span class="tag">${esc(q.topic || '받아쓰기')}</span><div>${spk(q.ans.z)}${spk(q.ans.z, '🐢').replace('data-a="say"', 'data-a="slow"')}</div><p class="mut">들리는 문장을 한자 또는 병음으로 써 보세요</p>${st.hint ? `<div class="py">${pyHTML(q.ans.p)}</div>` : ''}</div>
        <input id="ans" autocomplete="off" autocapitalize="off" placeholder="예: 你好 / ni hao" ${st.done ? 'disabled' : ''} value="${esc(st.val || '')}">
        ${st.done ? fb() : `<div class="row"><button class="btn sec" data-a="hint">힌트(병음)</button><button class="btn" data-a="chk">확인</button></div><button class="link" data-a="skip">모르겠어요</button>`}`,
        after: () => { if (!st.played) { st.played = 1; setTimeout(() => TTS.speak(q.ans.z), 250); } const e = $('#ans'); if (e && !st.done) e.focus(); },
        act: {
          ...common, hint: () => { st.val = $('#ans').value; st.hint = 1; render(); }, skip: () => { st.val = $('#ans').value; st.msg = ''; done(false); },
          chk: () => {
            const v = $('#ans').value.trim(); st.val = v; if (!v) return;
            const nz = s => hz(s).join(''), np = s => P.plain(s).replace(/[^a-zü]/g, '');
            let ok = /[㐀-鿿]/.test(v) ? compare(q.ans.z, v).score >= 100 : np(v) === np(q.ans.p);
            if (!ok && /[㐀-鿿]/.test(v)) { const c = compare(q.ans.z, v); st.msg = `일치 ${c.score}% · ${c.html}`; ok = c.score >= 100; }
            else if (!ok) st.msg = '병음은 성조 없이 써도 돼요 (예: ni hao)';
            done(ok);
          }
        }
      };
    }
    if (q.type === 'speak') {
      return {
        html: `${head}<div class="card fc">${tagH}<div class="mut small">소리 내어 읽어 보세요 (말하기)</div><div class="zh" style="font-size:26px;margin:8px 0">${esc(q.z)}</div>${q.p && S.set.py !== 'hide' ? `<div class="py">${pyHTML(q.p)}</div>` : ''}${q.k ? `<div class="mut">${esc(q.k)}</div>` : ''}${st.done ? `<div class="memo">${st.msg || ''}</div>` : `<div style="margin-top:10px"><button class="icon" data-a="mic">🎤</button></div>`}</div>
        ${st.done ? `<div class="fb ${st.ok ? 'ok' : 'bad'}"><b>${st.ok ? '잘 말했어요!' : '조금 더 연습해요'}</b> ${spk(q.z)}</div><button class="btn" data-a="nx">${i + 1 < qs.length ? '다음' : '결과 보기'}</button>` : '<button class="link" data-a="skip">건너뛰기</button>'}`,
        act: { ...common, skip: () => { st.msg = '건너뛰었어요'; done(false); }, mic: (_, b) => { b.classList.add('on'); STT.listen((t, e) => { b.classList.remove('on'); if (e || !t) return toast('잘 못 들었어요. 다시 눌러 말해 보세요'); const c = compare(q.z, t); st.msg = `${c.html} <b>${c.score}점</b><br><span class="mut">들린 말: ${esc(t)}</span>`; done(c.score >= 75); }); } }
      };
    }
    if (q.type === 'tone') {
      const C = q._c || (q._c = shuffle(q.choices));
      return {
        html: `${head}<div class="card" style="text-align:center"><span class="tag">성조 듣기</span><div>${spk(q.z)}${spk(q.z, '🐢').replace('data-a="say"', 'data-a="slow"')}</div><p class="mut">몇 성인지 골라 보세요 (0 = 경성)</p>${st.done ? `<div class="zh" style="font-size:30px">${esc(q.z)}</div><div class="py">${pyHTML(q.p)}</div><div class="mut">${esc(q.k)}</div>` : ''}</div>
        <div class="grid">${C.map(c => `<button class="ch ${st.done ? (c === q.ans ? 'ok' : c === st.pick ? 'bad' : '') : ''}" style="text-align:center" data-a="pick" data-v="${c}">${c.split('-').map(t => `<span class="py"><span class="t${t}">${['경', '1', '2', '3', '4'][t]}${t === '0' ? '' : '성'}</span></span>`).join(' + ')}</button>`).join('')}</div>
        ${st.done ? `<button class="btn" data-a="nx">${i + 1 < qs.length ? '다음' : '결과 보기'}</button>` : ''}`,
        after: () => { if (!st.played) { st.played = 1; setTimeout(() => TTS.speak(q.z), 250); } },
        act: { ...common, pick: v => { if (st.done) return; st.pick = v; const ok = v === q.ans; const t = S.tone[q.ans] || (S.tone[q.ans] = { ok: 0, n: 0 }); t.n++; if (ok) t.ok++; st.done = true; st.ok = ok; if (ok) score++; else wrong.push(q); record(q.id, null, ok); TTS.speak(q.z); render(); } }
      };
    }
  };
}

/* ---------- 문제 만들기 ---------- */
const VOC_BY_Z = {}; VOC.forEach(v => { VOC_BY_Z[v.z] = v; });
function qGram(gi, qi) {
  const g = GRM[gi], x = g.Q[qi], full = x.q.replace('＿', x.a);
  return { type: 'mc', id: `g${gi}_${qi}`, topic: g.n, lv: g.lv, zhChoices: true, prompt: `<div class="q zh">${esc(x.q).replace('＿', '<u>&nbsp;＿＿&nbsp;</u>')}</div><div class="mut">${esc(x.k)}</div>`, choices: [x.a, ...x.w], ans: x.a, after: { z: full, p: '', k: x.k } };
}
function qOrder(v, id, topic) {
  const a = P.align(v.z, v.p); if (!a || a.length < 3) return null;
  let words = a.map(w => w.w);
  while (words.length > 8) { const k = rnd(words.length - 1); words.splice(k, 2, words[k] + words[k + 1]); }
  return { type: 'order', id, topic, words, ans: words.join(''), k: v.k, after: v };
}
function qBlank(v, id, topic) {
  const a = P.align(v.z, v.p); if (!a || a.length < 2) return null;
  const cands = a.filter(w => VOC_BY_Z[w.w] && VOC.filter(x => x.c === VOC_BY_Z[w.w].c && x.z.length === w.w.length && !v.z.includes(x.z)).length >= 3);
  if (!cands.length) return null;
  const w = pick(cands), voc = VOC_BY_Z[w.w];
  const dis = shuffle(VOC.filter(x => x.c === voc.c && x.z.length === w.w.length && !v.z.includes(x.z) && x.z !== w.w)).slice(0, 3).map(x => x.z);
  const idx = v.z.indexOf(w.w); const shown = v.z.slice(0, idx) + '＿' + v.z.slice(idx + w.w.length);
  return { type: 'mc', id, topic, zhChoices: true, prompt: `<div class="q zh">${esc(shown).replace('＿', '<u>&nbsp;＿＿&nbsp;</u>')}</div><div class="mut">${esc(v.k)}</div>`, choices: [w.w, ...dis], ans: w.w, after: v };
}
function qMeaning(v, id, topic, pool) {
  const others = shuffle(pool.filter(x => x.k !== v.k)).slice(0, 3).map(x => x.k); if (others.length < 3) return null;
  return { type: 'mc', id, topic, prompt: `<div class="q zh">${esc(v.z)}</div>${S.set.py === 'always' ? `<div class="py">${pyHTML(v.p)}</div>` : ''}<div class="mut small">알맞은 뜻을 고르세요</div>`, audio: v.z, choices: [v.k, ...others], ans: v.k, after: v };
}
function qReply(di, li) {
  const d = DLG[di], a = d.L[li], b = d.L[li + 1]; if (!b) return null;
  const others = shuffle(DLG.flatMap((x, i) => i === di ? [] : x.L).filter(x => x.z !== b.z)).slice(0, 3).map(x => x.z);
  return { type: 'mc', id: `r${di}_${li}`, topic: '대화 이해', zhChoices: true, prompt: `<div class="mut small">${esc(d.n)} · 알맞은 대답을 고르세요</div><div class="q zh">${esc(a.z)}</div><div class="mut">${esc(a.k)}</div>`, audio: a.z, choices: [b.z, ...others], ans: b.z, after: b };
}
// 레벨 문제: 출처별 '문제 후보'(id + 만들기 함수) 목록
function levelPool(lv, type, mode, topic) {
  const C = [];
  const gram = type !== 'talk', talk = type !== 'gram', bank = mode !== 'gen', gen = mode !== 'bank';
  if (gram) GRM.forEach((g, gi) => {
    if (g.lv !== lv || (topic && topic !== g.n)) return;
    if (bank) g.Q.forEach((x, qi) => C.push({ id: `g${gi}_${qi}`, mk: () => qGram(gi, qi) }));
    if (gen) g.E.forEach((e, ei) => C.push({ id: `go${gi}_${ei}`, mk: () => qOrder(e, `go${gi}_${ei}`, g.n) }));
  });
  if (talk) {
    if (bank && (!topic || topic === '대화 이해')) DLG.forEach((d, di) => { if (d.lv !== lv) return; d.L.forEach((_, li) => { if (li + 1 < d.L.length) C.push({ id: `r${di}_${li}`, mk: () => qReply(di, li) }); }); });
    if (gen) PHR.forEach((v, pi) => {
      if (v.lv !== lv || (topic && topic !== v.t)) return;
      const pool = PHR.filter(x => x.t === v.t);
      C.push({ id: `pb${pi}`, mk: () => qBlank(v, `pb${pi}`, v.t) }, { id: `pm${pi}`, mk: () => qMeaning(v, `pm${pi}`, v.t, pool) }, { id: `po${pi}`, mk: () => qOrder(v, `po${pi}`, v.t) });
    });
  }
  return C;
}
function buildQs(cands, n) { const out = []; for (const c of wsample(cands, Math.min(cands.length, n * 2), x => x.id)) { if (out.length >= n) break; const q = c.mk(); if (q) out.push(q); } return out; }
function levelTopics(lv) { return [...GRM.filter(g => g.lv === lv).map(g => g.n), ...new Set(PHR.filter(p => p.lv === lv).map(p => p.t)), ...(DLG.some(d => d.lv === lv) ? ['대화 이해'] : [])]; }

/* ===== 연습 ===== */
const PR = { lv: 1, type: 'all', mode: 'mix', n: 20 };
function vPractice() {
  const T = (a, t, d) => `<button class="tile" data-a="${a}"><b>${t}</b><span>${d}</span></button>`;
  return {
    html: `<button class="card" style="width:100%;text-align:left;color:var(--tx);font-family:inherit" data-a="lt"><b style="font-size:20px">📋 레벨테스트</b><div class="mut">회화·문법·단어 실력을 HSK 1~6급과 관광통역안내사 기준으로 판정해요${S.lt && S.lt.v && S.lt.g && S.lt.t ? ` · 최근 종합 HSK ${ltOverall().hsk}급` : ''}</div></button>
      <button class="card" style="width:100%;text-align:left;color:var(--tx);font-family:inherit" data-a="call"><b style="font-size:20px">📞 전화중국어</b><div class="mut">정한 시간에 AI 선생님이 전화를 걸어 와요. 끊을 때까지 중국어로 자유롭게 대화해요${S.set.call.on ? ` · ${callSummary()}` : ''}</div></button>
      <h2>문제 풀기</h2><div class="grid">
      ${T('level', '레벨 문제', 'HSK 1~6급 · 문법·회화 · 매번 새로 섞어요')}
      ${T('order', '문장 조립', '단어 블록으로 어순 맞추기 · 10문제')}
      ${T('dict', '듣기 · 받아쓰기', '원어민 음성으로 듣고 한자나 병음으로 쓰기')}
      ${T('word', '단어 무작위', 'HSK 단어 뜻·한자 고르기')}</div>
      <h2>말하기 · 발음</h2><div class="grid">
      ${T('tone', '성조 연습', '듣고 1~4성·경성 맞히기 · 두 글자 성조 조합')}
      ${T('shadow', '따라 말하기', '듣고 따라 말하면 🎤 음성 인식으로 점수')}
      ${T('role', '상황 롤플레이', '대화 속 한 역할을 맡아 직접 말하기')}
      ${T('compose', '작문 · 비교', '한국어 보고 중국어로 써서 모범 답과 비교')}</div>
      <h2>점검</h2><div class="grid">${T('weak', '약점 지도', '주제별·성조별 정답률 · 약한 칸 바로 연습')}${T('vlist', '단어장', `HSK 1~6급 ${VOC.length}단어 찾아보기·듣기`)}</div>`,
    act: {
      lt: () => push(vLTHome), call: () => push(vCallHome),
      level: () => push(vLevel), order: () => push(vPickLv('문장 조립', lv => buildQs(PHR.map((v, i) => ({ id: `po${i}`, v, i })).filter(x => !lv || x.v.lv === lv).map(x => ({ id: x.id, mk: () => qOrder(x.v, x.id, x.v.t) })), 10))),
      dict: () => push(vPickLv('듣기 · 받아쓰기', lv => wsample(PHR.map((v, i) => ({ v, i })).filter(x => !lv || x.v.lv === lv), 10, x => `pd${x.i}`).map(x => ({ type: 'type', id: `pd${x.i}`, topic: x.v.t, ans: x.v, after: x.v })))),
      word: () => push(vPickLv('단어 무작위', lv => wsample(VOC.map((v, i) => ({ v, i })).filter(x => !lv || x.v.lv === lv), 10, x => `w${x.i}`).map(({ v, i }) => {
        const same = shuffle(VOC.filter(x => x.c === v.c && x.z !== v.z)); const pool = same.length >= 3 ? same : shuffle(VOC.filter(x => x.z !== v.z));
        if (Math.random() < .5) return { type: 'mc', id: `w${i}`, topic: '단어 · ' + v.c, prompt: `<div class="q zh" style="font-size:36px">${esc(v.z)}</div>${S.set.py === 'always' ? `<div class="py">${pyHTML(v.p)}</div>` : ''}`, audio: v.z, choices: [v.k, ...pool.slice(0, 3).map(x => x.k)], ans: v.k, after: v };
        return { type: 'mc', id: `w${i}`, topic: '단어 · ' + v.c, zhChoices: true, prompt: `<div class="q">${esc(v.k)}</div><div class="mut small">알맞은 중국어를 고르세요</div>`, choices: [v.z, ...pool.slice(0, 3).map(x => x.z)], ans: v.z, after: v };
      }))),
      tone: () => push(vPickLv('성조 연습', lv => toneQs(lv))),
      shadow: () => push(vShadowPick), role: () => push(vRolePick), compose: () => push(vCompose()), weak: () => push(vWeak), vlist: () => push(vVocab())
    }
  };
}
function toneQs(lv) {
  const C = VOC.map((v, i) => ({ v, i, a: P.align(v.z, v.p) })).filter(x => x.a && (!lv || x.v.lv === lv)).map(x => ({ ...x, s: x.a.flatMap(w => w.s).filter(s => s !== 'r') })).filter(x => x.s.length >= 1 && x.s.length <= 2);
  // 약한 성조 조합을 더 자주
  const w = x => { const key = x.s.map(P.tone).join('-'); const t = S.tone[key]; return t && t.n ? 1 + 2 * (1 - t.ok / t.n) : 1.5; };
  const out = []; const pool = C.slice();
  while (out.length < 10 && pool.length) { const ws = pool.map(w); let r = Math.random() * ws.reduce((a, b) => a + b, 0), k = 0; while (k < pool.length - 1 && (r -= ws[k]) > 0) k++; out.push(pool.splice(k, 1)[0]); }
  return out.map(x => {
    const ans = x.s.map(P.tone).join('-'), n = x.s.length, ch = new Set([ans]);
    while (ch.size < 4) ch.add(Array.from({ length: n }, (_, k) => n === 2 && k === 1 ? rnd(5) : 1 + rnd(4)).join('-'));
    return { type: 'tone', id: `t${x.i}`, z: x.v.z, p: x.v.p, k: x.v.k, ans, choices: [...ch] };
  });
}
function vPickLv(title, mk) {
  return () => ({ html: `${BACK}<h2>${esc(title)}</h2><div class="list">${[[0, '전체'], ...[1, 2, 3, 4, 5, 6].map(n => [n, `HSK ${n}급`])].map(([v, l]) => `<button class="li" data-a="go" data-v="${v}"><span class="t">${l}</span><span class="r">10문제 ›</span></button>`).join('')}</div>`, act: { go: v => { const qs = mk(+v); if (!qs.length) { toast('문제가 없어요'); return; } stack[stack.length - 1] = vQuiz(title, qs); render(); } } });
}
function vLevel() {
  const tps = levelTopics(PR.lv);
  const cnt = GRM.filter(g => g.lv === PR.lv).reduce((a, g) => a + g.Q.length, 0) + DLG.filter(d => d.lv === PR.lv).reduce((a, d) => a + d.L.length - 1, 0);
  return {
    html: `${BACK}<h2>레벨 문제</h2><p class="mut">HSK 3.0 등급 기준(2025 개정)에 맞춘 문법·회화 문제예요. 문법 문제은행과 회화 문장·대화로 매번 새로 만든 문제가 섞여 나오고, 틀린 문제와 오래 안 본 문제가 더 자주 나와요.</p>
    <h2>레벨</h2>${segHTML('lv', [1, 2, 3, 4, 5, 6].map(n => [n, n + '급']), PR.lv)}
    <h2>유형</h2>${segHTML('type', [['all', '전체'], ['gram', '문법'], ['talk', '회화']], PR.type)}
    <h2>출제 방식</h2>${segHTML('mode', [['mix', '섞기'], ['gen', '매번 생성'], ['bank', '문제은행']], PR.mode)}
    <p class="mut small">매번 생성: 회화 문장으로 빈칸·뜻·어순 문제를 새로 만들어요. 문제은행: 문법 ${GRM.filter(g => g.lv === PR.lv).length}과의 고정 문제와 대화 이해 문제 (HSK ${PR.lv}: ${cnt}개).</p>
    <h2>문제 수</h2>${segHTML('n', [[10, '10'], [20, '20'], [30, '30']], PR.n)}
    <button class="btn" data-a="start">HSK ${PR.lv}급 풀기</button>
    <h2>HSK ${PR.lv}급 주제별 정답률</h2><div class="list">${tps.map(t => { const r = S.tp[t]; return `<button class="li" data-a="topic" data-v="${esc(t)}"><span class="t">${esc(t)}</span><span class="r ${r && r.n ? (r.ok / r.n >= .8 ? 'ok' : r.ok / r.n < .5 ? 'bad' : '') : ''}">${r && r.n ? Math.round(r.ok / r.n * 100) + '% · ' + r.n + '문제' : '아직'}</span></button>`; }).join('')}</div>
    <p class="mut small">주제를 누르면 그 주제만 10문제 풀어요.</p>`,
    act: {
      lv: v => { PR.lv = +v; render(); }, type: v => { PR.type = v; render(); }, mode: v => { PR.mode = v; render(); }, n: v => { PR.n = +v; render(); },
      start: () => { const qs = buildQs(levelPool(PR.lv, PR.type, PR.mode), PR.n); if (!qs.length) return toast('이 조건에는 문제가 없어요'); push(vQuiz(`HSK ${PR.lv}급 문제`, qs)); },
      topic: v => { const qs = buildQs(levelPool(PR.lv, 'all', 'mix', v), 10); if (!qs.length) return toast('문제가 없어요'); push(vQuiz(v, qs)); }
    }
  };
}

/* 따라 말하기 */
function vShadowPick() {
  const tps = [...new Set(PHR.map(p => p.t))];
  return { html: `${BACK}<h2>따라 말하기 · 주제 고르기</h2><p class="mut">문장을 듣고 그대로 따라 말해요. ${STT.ok() ? '🎤를 누르고 말하면 음성 인식으로 점수를 매겨요.' : '이 기기에서는 음성 인식을 쓸 수 없어서 스스로 평가해요.'}</p><div class="list">${tps.map(t => `<button class="li" data-a="go" data-v="${esc(t)}"><span class="t">${esc(t)}</span><span class="r">HSK ${PHR.find(p => p.t === t).lv} · ${PHR.filter(p => p.t === t).length}문장 ›</span></button>`).join('')}</div>`, act: { go: v => push(vShadow(PHR.filter(p => p.t === v), v)) } };
}
function vShadow(list, title) {
  let i = 0, res = null, scores = [], played = -1;
  return function () {
    if (i >= list.length) { const avg = scores.length ? Math.round(scores.reduce((a, b) => a + b, 0) / scores.length) : 0; return { html: `${BACK}<div class="card fc"><div style="font-size:44px">🗣️</div><h3>${esc(title)} 완료</h3><p class="mut">${list.length}문장${scores.length ? ' · 평균 ' + avg + '점' : ''}</p></div><button class="btn" data-a="back">돌아가기</button>`, act: {} }; }
    const v = list[i];
    const nx = () => { i++; res = null; render(); };
    return {
      html: `${BACK}<div class="prog"><span>${esc(title)}</span><span>${i + 1} / ${list.length}</span></div>${speedBar()}<div class="card fc">${sentHTML(v, true)}<div style="margin-top:12px">${spk(v.z)}${spk(v.z, '🐢').replace('data-a="say"', 'data-a="slow"')}${STT.ok() ? '<button class="icon" data-a="mic">🎤</button>' : ''}</div>${res ? `<div class="memo">${res.html}<br><b style="font-size:20px;color:${res.score >= 85 ? 'var(--ok)' : res.score >= 60 ? 'var(--warn)' : 'var(--bad)'}">${res.score}점</b> <span class="mut">들린 말: ${esc(res.said)}</span></div>` : ''}</div>
      ${STT.ok() ? `<button class="btn ${res ? '' : 'sec'}" data-a="nx">${res ? '다음 문장' : '건너뛰기'}</button>` : `<div class="row"><button class="btn sec" data-a="self" data-v="0">다시 할래요</button><button class="btn" data-a="self" data-v="1">잘 말했어요</button></div>`}`,
      after: () => { if (played !== i) { played = i; TTS.speak(v.z); } },
      act: {
        slow: z => TTS.speak(z, Math.max(.5, S.set.rate - .3)), nx,
        self: x => { bump(); if (+x) nx(); else TTS.speak(v.z); },
        mic: (_, b) => { b.classList.add('on'); STT.listen((t, e) => { b.classList.remove('on'); if (e || !t) return toast('잘 못 들었어요. 다시 눌러 말해 보세요'); res = Object.assign(compare(v.z, t), { said: t }); scores.push(res.score); bump(); render(); }); }
      }
    };
  };
}
/* 롤플레이 */
function vRolePick() {
  return { html: `${BACK}<h2>상황 롤플레이</h2><p class="mut">A나 B 역할을 골라요. 상대 대사는 음성으로 나오고, 내 차례에는 한국어 뜻을 보고 중국어로 말해요.</p><div class="list">${DLG.map((d, i) => `<div class="li"><span class="t">${esc(d.n)}<div class="mut small">HSK ${d.lv} · ${esc(d.d)}</div></span><button class="icon" style="width:auto;border-radius:12px;padding:0 12px;font-size:15px" data-a="go" data-v="${i}:A">A</button><button class="icon" style="width:auto;border-radius:12px;padding:0 12px;font-size:15px" data-a="go" data-v="${i}:B">B</button></div>`).join('')}</div>`, act: { go: v => { const [i, r] = v.split(':'); push(vRole(+i, r)); } } };
}
function vRole(di, role) {
  const d = DLG[di]; let i = 0, show = false, res = {}, scores = [], played = -1;
  return function () {
    const L = d.L;
    const bubbles = L.slice(0, i + 1).map((l, k) => { const me = l.r === role; const hidden = me && k === i && !show && !res[k]; return `<div class="bub ${l.r} ${me ? 'me' : ''}"><div class="who">${l.r}${me ? ' · 나' : ''}</div>${hidden ? `<div>${esc(l.k)}</div><div class="mut small">중국어로 말해 보세요</div>` : `<div class="zh">${esc(l.z)}</div>${S.set.py !== 'hide' ? `<div class="py">${pyHTML(l.p)}</div>` : ''}<div class="k">${esc(l.k)}</div>`}${res[k] ? `<div class="small">${res[k].html} <b>${res[k].score}점</b></div>` : ''}</div>`; }).join('');
    const end = i >= L.length - 1 && (L[i].r !== role || show || res[i]);
    const myTurn = L[i].r === role && !show && !res[i];
    return {
      html: `${BACK}<h2>${esc(d.n)} · ${role} 역할</h2>${speedBar()}${bubbles}
      ${myTurn ? `<div class="row">${STT.ok() ? '<button class="btn" data-a="mic">🎤 말하기</button>' : ''}<button class="btn sec" data-a="show">정답 보기</button></div>` : end ? `<div class="card" style="text-align:center"><b>대화 끝!</b>${scores.length ? `<div class="mut">평균 ${Math.round(scores.reduce((a, b) => a + b, 0) / scores.length)}점</div>` : ''}</div><button class="btn" data-a="again">처음부터 다시</button><button class="btn sec" data-a="back">돌아가기</button>` : `<button class="btn" data-a="nx">다음 ▶</button>`}`,
      after: () => { if (played !== i) { played = i; if (L[i].r !== role) TTS.speak(L[i].z); } setTimeout(() => scrollTo(0, document.body.scrollHeight), 50); },
      act: {
        nx: () => { i++; show = false; render(); },
        show: () => { show = true; bump(); TTS.speak(L[i].z); render(); },
        again: () => { i = 0; show = false; res = {}; scores = []; played = -1; render(); },
        mic: (_, b) => { b.textContent = '🎤 듣는 중…'; STT.listen((t, e) => { if (e || !t) { b.textContent = '🎤 말하기'; return toast('잘 못 들었어요. 다시 해 보세요'); } res[i] = compare(L[i].z, t); scores.push(res[i].score); bump(); TTS.speak(L[i].z); render(); }); }
      }
    };
  };
}
/* 작문 비교 */
function vCompose() {
  let v = null, out = null, n = 0;
  const next = () => { const seen = PHR.filter((_, i) => S.cards['p' + i]); v = pick(seen.length >= 5 && Math.random() < .7 ? seen : PHR); out = null; };
  next();
  return function () {
    return {
      html: `${BACK}<h2>작문 · 비교 <span class="pill">${n}문장</span></h2><div class="card"><span class="tag">${esc(v.t)}</span><div class="q">${esc(v.k)}</div></div>
      <textarea id="w" placeholder="중국어로 써 보세요 (한자 또는 병음)" ${out ? 'disabled' : ''}>${esc(out ? out.v : '')}</textarea>
      ${out ? `<div class="card"><div class="mut small">모범 답 (빨간 글자 = 내 답에 없던 부분)</div><div style="font-size:24px;margin:6px 0">${out.html}</div><div class="py">${pyHTML(v.p)}</div><div style="margin-top:6px">${spk(v.z)} <b>${out.score}%</b> 일치</div><p class="mut small">표현이 달라도 뜻이 맞으면 맞은 거예요. 스스로 판단해 주세요.</p></div><div class="row"><button class="btn sec" data-a="self" data-v="0">틀렸어요</button><button class="btn" data-a="self" data-v="1">맞았어요</button></div>` : `<button class="btn" data-a="chk">비교하기</button><button class="link" data-a="skip">다른 문장</button>`}`,
      act: {
        chk: () => { const w = $('#w').value.trim(); if (!w) return; const c = /[㐀-鿿]/.test(w) ? compare(v.z, w) : (() => { const a = P.plain(v.p).replace(/[^a-zü ]/g, '').split(/\s+/).join(''), b = P.plain(w).replace(/[^a-zü]/g, ''); return { score: a === b ? 100 : 0, html: `<span class="zh">${esc(v.z)}</span>` }; })(); out = { ...c, v: w }; TTS.speak(v.z); render(); },
        skip: () => { next(); render(); },
        self: x => { record('c' + PHR.indexOf(v), v.t, !!+x); n++; next(); render(); }
      }
    };
  };
}
/* 약점 지도 */
function vWeak() {
  const rows = Object.entries(S.tp).filter(([, r]) => r.n >= 1).map(([t, r]) => [t, r.ok / r.n, r.n]).sort((a, b) => a[1] - b[1]);
  const col = p => p == null ? 'background:#1d2944;color:var(--mut)' : `background:hsl(${Math.round(p * 130)},55%,${28 + p * 6}%)`;
  const keys = ['1', '2', '3', '4'], second = ['1', '2', '3', '4', '0'];
  const cell = k => { const t = S.tone[k]; const p = t && t.n ? t.ok / t.n : null; return `<div style="${col(p)}">${p == null ? '·' : Math.round(p * 100)}</div>`; };
  return {
    html: `${BACK}<h2>약점 지도</h2><p class="mut">문제를 풀수록 채워져요. 빨간 칸이 약한 곳이에요.</p>
    <h2>주제별 정답률 (낮은 순)</h2>${rows.length ? `<div class="list">${rows.slice(0, 25).map(([t, p, n]) => `<div class="li"><span class="t">${esc(t)}</span><span class="r" style="${col(p)};padding:3px 9px;border-radius:8px;color:#fff">${Math.round(p * 100)}%</span><span class="r">${n}문제</span></div>`).join('')}</div><button class="btn" data-a="weak">약한 주제로 10문제</button>` : '<div class="card mut">아직 푼 문제가 없어요. 연습 탭의 레벨 문제부터 풀어 보세요.</div>'}
    <h2>성조 정답률 (한 글자·두 글자 조합)</h2>
    <div class="card"><div class="heat"><div class="h"></div>${second.map(s => `<div class="h">+${s === '0' ? '경' : s}</div>`).join('')}${keys.map(a => `<div class="h">${a}성</div>${second.map(b => cell(a + '-' + b)).join('')}`).join('')}</div>
    <div class="heat" style="margin-top:8px;grid-template-columns:auto repeat(4,1fr)"><div class="h">한 글자</div>${keys.map(k => cell(k)).join('')}</div></div>
    <button class="btn sec" data-a="tone">성조 연습 10문제</button>`,
    act: {
      weak: () => { const weakT = rows.filter(r => r[1] < .85).slice(0, 5).map(r => r[0]); const C = [1, 2, 3, 4, 5, 6].flatMap(lv => weakT.flatMap(t => levelPool(lv, 'all', 'mix', t))); const qs = buildQs(C, 10); if (!qs.length) return toast('약한 주제 문제가 없어요. 잘하고 있어요!'); push(vQuiz('약점 연습', qs)); },
      tone: () => push(vQuiz('성조 연습', toneQs(0)))
    }
  };
}
/* 단어장 */
function vVocab() {
  let lv = 0, qy = '';
  const rows = () => VOC.filter(v => (!lv || v.lv === lv) && (!qy || v.z.includes(qy) || v.k.includes(qy) || P.plain(v.p).replace(/\s/g, '').includes(P.plain(qy).replace(/\s/g, '')))).slice(0, 300).map(v => `<button class="li" data-a="say" data-v="${esc(v.z)}"><span class="zh" style="font-size:21px;min-width:72px">${esc(v.z)}</span><span class="t"><span class="py">${pyHTML(v.p)}</span><div class="mut small">${esc(v.k)}</div></span><span class="r">${v.lv}급</span></button>`).join('');
  return function () {
    return {
      html: `${BACK}<h2>단어장 · HSK 1~6급</h2>${segHTML('lv', [[0, '전체'], ...[1, 2, 3, 4, 5, 6].map(n => [n, n + '급'])], lv)}<input placeholder="찾기: 한자·병음·뜻" data-i="q" value="${esc(qy)}"><div class="list" id="vl" style="margin-top:10px">${rows()}</div>`,
      act: { lv: v => { lv = +v; render(); }, q: v => { qy = v.trim(); $('#vl').innerHTML = rows(); } }
    };
  };
}

/* ===== 레슨 ===== */
let LS = 'd';
function vLesson() {
  const isD = LS === 'd'; const L = isD ? DLG : GRM; const done = isD ? S.les.d : S.les.g;
  const nDone = L.filter((_, i) => done[i]).length; const nx = L.findIndex((_, i) => !done[i]);
  const groups = [1, 2, 3, 4, 5, 6].map(lv => [lv, L.map((x, i) => [x, i]).filter(([x]) => x.lv === lv)]).filter(g => g[1].length);
  return {
    html: `${segHTML('ls', [['d', '회화 레슨'], ['g', '문법 강좌']], LS)}
    <div style="margin:14px 2px 0"><b style="font-size:42px">${nDone}</b> <span class="mut">/ ${L.length} 레슨 완료</span></div><div class="bar"><i style="width:${nDone / L.length * 100}%"></i></div>
    ${nx >= 0 ? `<button class="btn" data-a="open" data-v="${nx}">${nDone ? '다음 레슨' : '첫 레슨 시작'} · ${esc(L[nx].n)}</button>` : '<div class="card" style="text-align:center;margin-top:12px">모든 레슨을 끝냈어요! 🎉</div>'}
    <p class="mut small">${isD ? '대화를 듣고 연습 문제를 풀면, 대화 문장이 오늘 탭의 복습 카드로 들어가서 간격을 두고 다시 나와요.' : '설명을 읽고 연습 문제를 풀면, 그 문제들이 오늘 탭의 복습 카드로 들어가서 간격을 두고 다시 나와요. 순서대로 하는 걸 추천하지만 아무 레슨이나 열 수 있어요.'}</p>
    ${groups.map(([lv, xs]) => `<h2>HSK ${lv}급 ${isD ? '회화' : '문법'} ${xs.filter(([, i]) => done[i]).length}/${xs.length}</h2><div class="list">${xs.map(([x, i]) => `<button class="li" data-a="open" data-v="${i}"><span class="n">${i + 1}</span><span class="t">${esc(x.n)}${isD ? '' : `<span class="pill">${esc(x.g)}</span>`}</span><span class="r ${done[i] ? 'ok' : i === nx ? 'nx' : ''}">${done[i] ? '✓ ' + done[i].s + '/' + done[i].n : i === nx ? '다음' : (isD ? x.L.length + '줄' : x.Q.length + 2 + '문제')}</span></button>`).join('')}</div>`).join('')}`,
    act: { ls: v => { LS = v; render(); }, open: v => push(isD ? vDlgLesson(+v) : vGramLesson(+v)) }
  };
}
function vDlgLesson(di) {
  const d = DLG[di]; let showK = true, showP = S.set.py !== 'hide';
  return function () {
    return {
      html: `${BACK}<span class="tag">HSK ${d.lv} · 회화 레슨 ${di + 1}</span><h3>${esc(d.n)}</h3><p class="mut">${esc(d.d)}</p>
      <div class="row"><button class="btn sm sec" data-a="all">▶ 전체 듣기</button><button class="btn sm sec" data-a="tp">${showP ? '병음 숨기기' : '병음 보기'}</button><button class="btn sm sec" data-a="tk">${showK ? '뜻 숨기기' : '뜻 보기'}</button></div>${speedBar()}
      ${d.L.map((l, k) => `<div class="bub ${l.r}" data-a="say" data-v="${esc(l.z)}"><div class="who">${l.r}</div><div class="zh">${esc(l.z)}</div>${showP ? `<div class="py">${pyHTML(l.p)}</div>` : ''}${showK ? `<div class="k">${esc(l.k)}</div>` : ''}</div>`).join('')}
      <p class="mut small">말풍선을 누르면 그 문장을 들려줘요. 소리 내어 따라 읽은 뒤 연습 문제를 풀어 보세요.</p>
      <button class="btn" data-a="quiz">연습 문제 풀기 · ${Math.min(8, d.L.length + 2)}문제</button><button class="btn sec" data-a="role">롤플레이로 말해 보기</button>`,
      act: {
        tp: () => { showP = !showP; render(); }, tk: () => { showK = !showK; render(); },
        all: () => { let k = 0; const play = () => { if (k >= d.L.length) return; TTS.speak(d.L[k].z); const ms = 900 + d.L[k].z.length * 330 / S.set.rate; k++; play.h = setTimeout(play, ms); }; clearTimeout(play.h); play(); },
        role: () => push(vRole(di, 'B')),
        quiz: () => {
          const qs = [];
          const lines = shuffle(d.L.map((l, k) => k));
          lines.slice(0, 3).forEach(k => { const q = qOrder(d.L[k], `do${di}_${k}`, d.n); if (q) qs.push(q); });
          shuffle(d.L.map((_, k) => k).filter(k => k + 1 < d.L.length)).slice(0, 3).forEach(k => { const q = qReply(di, k); if (q) { q.topic = d.n; qs.push(q); } });
          lines.slice(3, 5).forEach(k => { const q = qMeaning(d.L[k], `dm${di}_${k}`, d.n, DLG.flatMap(x => x.L)); if (q) qs.push(q); });
          push(vQuiz(d.n, shuffle(qs), (s, n) => { const first = !S.les.d[di]; S.les.d[di] = { s, n, t: Date.now() }; save(); if (first) toast(`대화 문장 ${d.L.length}개가 복습 카드에 들어갔어요`); }));
        }
      }
    };
  };
}
function vGramLesson(gi) {
  const g = GRM[gi];
  return () => ({
    html: `${BACK}<span class="tag">HSK ${g.lv} · ${esc(g.g)} · 문법 ${gi + 1}</span><h3>${esc(g.n)}</h3>
    <div class="card xp">${g.x.map(t => `<p>${esc(t)}</p>`).join('')}</div>
    <h2>예문</h2><div class="card">${g.E.map(e => `<div class="ex" data-a="say" data-v="${esc(e.z)}">${sentHTML(e)}</div>`).join('')}</div>
    <p class="mut small">예문을 누르면 들려줘요.</p>
    <button class="btn" data-a="quiz">연습 문제 ${g.Q.length + 2}개 풀기</button>`,
    act: {
      quiz: () => {
        const qs = g.Q.map((_, qi) => qGram(gi, qi));
        shuffle(g.E.map((e, k) => k)).slice(0, 2).forEach(k => { const q = qOrder(g.E[k], `go${gi}_${k}`, g.n); if (q) qs.push(q); });
        push(vQuiz(g.n, shuffle(qs), (s, n) => { const first = !S.les.g[gi]; S.les.g[gi] = { s, n, t: Date.now() }; save(); if (first) toast(`연습 문제 ${g.Q.length}개가 복습 카드에 들어갔어요`); }));
      }
    }
  });
}

/* ===== 내 카드 ===== */
let MS = 'add';
const hasHz = s => /[㐀-鿿]/.test(s), hasKo = s => /[가-힣]/.test(s), isPy = s => /[āáǎàēéěèīíǐìōóǒòūúǔùǖǘǚǜ]/.test(s) || /^[a-zü\s'’,.!?0-9]+$/i.test(s.trim()) && /[aeiou]/i.test(s);
function parseRow(cols) {
  cols = cols.map(c => c.trim()); const zi = cols.findIndex(hasHz); if (zi < 0) return null;
  const ki = cols.findIndex((c, i) => i !== zi && hasKo(c)); const pi = cols.findIndex((c, i) => i !== zi && i !== ki && c && !hasKo(c) && !hasHz(c) && isPy(c));
  const rest = cols.filter((c, i) => i !== zi && i !== ki && i !== pi);
  return { z: cols[zi], k: ki >= 0 ? cols[ki] : '', p: pi >= 0 ? cols[pi] : '', memo: rest[0] || '', g: rest[1] || '' };
}
function csvSplit(line) { const out = []; let cur = '', q = false; for (let i = 0; i < line.length; i++) { const c = line[i]; if (q) { if (c === '"' && line[i + 1] === '"') { cur += '"'; i++; } else if (c === '"') q = false; else cur += c; } else if (c === '"') q = true; else if (c === ',') { out.push(cur); cur = ''; } else cur += c; } out.push(cur); return out; }
function addCards(rows) {
  let n = 0; for (const r of rows) { if (!r || !r.z) continue; if (S.my.some(x => x.z === r.z && x.k === r.k)) continue; S.my.push({ id: 'm' + (S.seq++), z: r.z, k: r.k || '', p: r.p || autoPy(r.z), memo: r.memo || '', g: r.g || '', auto: !r.p }); n++; }
  save(); return n;
}
function importText(t) {
  const rows = t.split(/\r?\n/).filter(l => l.trim()).map(l => parseRow(l.includes('|') ? l.split('|') : l.includes('\t') ? l.split('\t') : csvSplit(l)));
  return addCards(rows);
}
const VV = vVocab();
function vMine() {
  const groups = {}; S.my.forEach(x => (groups[x.g || '그룹 없음'] = groups[x.g || '그룹 없음'] || []).push(x));
  if (MS === 'vocab') { const o = VV(); return { html: segHTML('ms', [['add', '카드 추가·관리'], ['vocab', '단어장']], MS) + o.html.replace(BACK, ''), act: { ...o.act, ms: v => { MS = v; render(); } } }; }
  return {
    html: `${segHTML('ms', [['add', '카드 추가·관리'], ['vocab', '단어장']], MS)}
    ${`
    <h2>CSV 파일로 한꺼번에</h2><p class="mut">엑셀·구글 시트·Anki에서 만든 CSV를 그대로 불러와요. 칸 순서는 한국어, 중국어, 메모, 그룹이고 병음 칸이 있으면 그것도 써요. 어느 칸이 한국어·중국어인지는 자동으로 찾아요.</p>
    <label class="btn sec" style="cursor:pointer">CSV 파일 고르기<input type="file" accept=".csv,.txt,text/csv,text/plain" data-c="file" style="display:none"></label>
    <h2>카드 한 장 추가</h2>
    <label class="f">한국어 (문제)</label><input id="mk" placeholder="예: 오늘 날씨 정말 좋네요.">
    <label class="f">중국어 (정답)</label><input id="mz" class="zh" placeholder="예: 今天天气真好。">
    <label class="f">병음 (비워 두면 자동으로 채워요)</label><input id="mp" placeholder="예: Jīntiān tiānqì zhēn hǎo.">
    <label class="f">메모 (선택)</label><input id="mm" placeholder="예: 真 = 정말">
    <label class="f">그룹 (선택)</label><input id="mg" placeholder="예: 여행 표현">
    <button class="btn" data-a="add">추가하기</button>
    <h2>붙여넣기로 여러 장</h2><p class="mut">한 줄에 한 장씩 <b>한국어 | 중국어 | 메모 | 그룹</b>. CSV 내용을 그대로 붙여 넣어도 돼요.</p>
    <textarea id="mt" placeholder="오늘은 비가 왔어요. | 今天下雨了。&#10;맛있어요 | 好吃 | 형용사 | 식당"></textarea>
    <button class="btn sec" data-a="paste">줄마다 카드로 추가</button>
    <h2>내 카드 ${S.my.length}</h2>
    ${S.my.length ? Object.entries(groups).map(([g, xs]) => `<div class="mut small" style="margin:10px 4px 6px">${esc(g)} · ${xs.length}</div><div class="list">${xs.map(x => `<div class="li"><span class="t" data-a="say" data-v="${esc(x.z)}"><span class="zh" style="font-size:19px">${esc(x.z)}</span><div class="py small">${pyHTML(x.p)}${x.auto ? ' <span class="pill">자동 병음</span>' : ''}</div><div class="mut small">${esc(x.k)}${x.memo ? ' · ' + esc(x.memo) : ''}</div></span><button class="icon" style="width:38px;height:38px;font-size:16px" data-a="del" data-v="${x.id}">✕</button></div>`).join('')}</div>`).join('') : '<p class="mut">아직 없어요. CSV를 불러오거나 위에서 직접 추가하세요.</p>'}`}`,
    act: {
      ms: v => { MS = v; render(); },
      add: () => { const z = $('#mz').value.trim(), k = $('#mk').value.trim(); if (!z || !hasHz(z)) return toast('중국어(한자)를 입력하세요'); const n = addCards([{ z, k, p: $('#mp').value.trim(), memo: $('#mm').value.trim(), g: $('#mg').value.trim() }]); toast(n ? '추가했어요' : '이미 있는 카드예요'); render(); },
      paste: () => { const n = importText($('#mt').value); toast(n + '장 추가했어요'); render(); },
      file: (v, el) => { const f = el.files[0]; if (!f) return; const r = new FileReader(); r.onload = () => { const n = importText(String(r.result).replace(/^﻿/, '')); toast(n + '장 불러왔어요'); render(); }; r.readAsText(f, 'utf-8'); },
      del: v => { const x = S.my.find(m => m.id === v); if (!x) return; if (A._armed !== v) { A._armed = v; toast('한 번 더 누르면 지워요'); return; } S.my = S.my.filter(m => m.id !== v); delete S.cards[v]; save(); render(); }
    }
  };
}

/* ===== 설정 ===== */
function vSettings() {
  const sel = (name, opts, cur) => `<select data-c="${name}">${opts.map(([v, l]) => `<option value="${esc(v)}" ${String(v) === String(cur) ? 'selected' : ''}>${esc(l)}</option>`).join('')}</select>`;
  const vs = TTS.voices.slice().sort((a, b) => (a.locale || '').localeCompare(b.locale || ''));
  const vname = v => { const loc = (v.locale || '').replace('_', '-'); const reg = /TW|Hant/i.test(loc) ? '대만' : /HK|yue/i.test(loc) ? '홍콩(광둥어)' : '중국 표준'; return `${reg} · ${v.name}${v.network ? ' (온라인)' : ''}`; };
  return {
    html: `<h2>학습량</h2>
    <div class="set"><span>하루 새 카드</span>${sel('newPerDay', [5, 10, 15, 20, 30, 50].map(n => [n, n + '장']), S.set.newPerDay)}</div>
    <div class="set"><span>하루 목표</span>${sel('goal', [10, 20, 30, 50, 80, 120].map(n => [n, n + '개']), S.set.goal)}</div>
    <div class="set"><span>카드 방향</span>${sel('dir', [['ko2zh', '한국어 → 중국어 (말하기)'], ['zh2ko', '중국어 → 한국어 (듣기·읽기)'], ['mix', '섞기']], S.set.dir)}</div>
    <div class="set"><span>병음 표시</span>${sel('py', [['always', '항상'], ['after', '정답 볼 때만'], ['hide', '숨기기']], S.set.py)}</div>
    <h2>중국어 목소리</h2>
    <div class="set"><span>발음 속도</span>${sel('rate', [[.6, '아주 느리게'], [.75, '느리게'], [.9, '살짝 느리게'], [1, '현지인 보통 (기본)'], [1.15, '현지인 빠르게'], [1.3, '아주 빠르게']], S.set.rate)}</div>
    <div class="set"><span>목소리</span>${sel('voice', [['', '기본 (중국 표준어)'], ...vs.map(v => [v.name, vname(v)])], S.set.voice)}</div>
    <button class="btn sec" data-a="test">🔊 미리 듣기 · 你好，很高兴认识你！</button>
    <p class="mut small">${vs.length ? `이 기기에서 쓸 수 있는 중국어 목소리 ${vs.length}개. 대만 목소리(zh-TW)는 번체 지역 발음이에요.` : '중국어 목소리를 찾는 중이에요. 소리가 안 나면 휴대폰 설정 → 일반 → 텍스트 음성 변환에서 Google 음성 엔진의 중국어(중국 본토) 음성 데이터를 내려받아 주세요.'} 음성 인식(🎤): ${STT.ok() ? '사용 가능' : '이 기기에서 사용할 수 없음'}</p>
    <h2>매일 알림</h2>
    <div class="set"><span>학습 알림</span><label class="toggle"><input type="checkbox" data-c="rem" ${S.set.remind.on ? 'checked' : ''}><i></i></label></div>
    <div class="set"><span>알림 시간</span><input type="time" data-c="remt" value="${esc(S.set.remind.t)}"></div>
    <button class="btn sec" data-a="ntest">테스트 알림 보내기</button>
    ${NA ? '' : '<p class="mut small">매일 알림은 안드로이드 앱에서만 울려요.</p>'}
    <h2>백업</h2>
    <div class="row"><button class="btn sec" data-a="exp">백업 파일 저장</button><label class="btn sec" style="cursor:pointer">백업 불러오기<input type="file" accept=".json,application/json" data-c="imp" style="display:none"></label></div>
    <p class="mut small">학습 기록·내 카드·설정이 모두 들어 있어요. 앱을 지우기 전에 꼭 저장해 두세요.</p>
    <button class="btn ghost" data-a="reset">학습 기록 초기화</button>
    <p class="mut small" style="text-align:center;margin-top:20px">Shuō吧 v1.10 · 단어·문법 범위 HSK 3.0 1~6급 · 회화는 상황별 실용 표현</p>`,
    act: {
      newPerDay: v => { S.set.newPerDay = +v; save(); }, goal: v => { S.set.goal = +v; save(); }, dir: v => { S.set.dir = v; save(); }, py: v => { S.set.py = v; save(); },
      rate: v => { S.set.rate = +v; save(); TTS.speak('你好'); }, voice: v => { S.set.voice = v; save(); TTS.speak('你好，很高兴认识你！'); },
      test: () => TTS.speak('你好，很高兴认识你！'),
      rem: (v, el) => { S.set.remind.on = el.checked; save(); syncReminder(true); },
      remt: v => { S.set.remind.t = v || '20:00'; save(); syncReminder(true); },
      ntest: () => {
        if (NA) { NA.testNotify('Shuō吧 · 오늘의 중국어', '테스트 알림이에요. 매일 이렇게 알려 드릴게요! 加油！'); return; }
        if (!('Notification' in window)) return toast('이 브라우저는 알림을 지원하지 않아요');
        Notification.requestPermission().then(p => { if (p === 'granted') new Notification('Shuō吧 · 오늘의 중국어', { body: '테스트 알림이에요. 加油！' }); else toast('알림 권한이 없어요'); });
      },
      exp: () => { const name = `shuoba-backup-${today()}.json`, txt = JSON.stringify(S); if (NA && NA.saveFile) { NA.saveFile(name, txt, 'application/json'); return; } const a = document.createElement('a'); a.href = URL.createObjectURL(new Blob([txt], { type: 'application/json' })); a.download = name; a.click(); },
      imp: (v, el) => { const f = el.files[0]; if (!f) return; const r = new FileReader(); r.onload = () => { try { const o = JSON.parse(r.result); if (!o.cards || !o.set) throw 0; localStorage.setItem(KEY, JSON.stringify(o)); S = load(); toast('백업을 불러왔어요'); syncReminder(); go('today'); } catch (e) { toast('백업 파일이 아니에요'); } }; r.readAsText(f); },
      reset: (v, b) => { if (!A._r) { A._r = 1; b.textContent = '정말 지울까요? 한 번 더 누르면 초기화돼요'; return; } const keep = { my: S.my, set: S.set, seq: S.seq }; S = load(); Object.assign(S, JSON.parse(JSON.stringify(DEF)), keep); save(); toast('학습 기록을 지웠어요 (내 카드·설정은 그대로)'); go('today'); }
    }
  };
}
function syncReminder(say) {
  if (!NA || !NA.setReminder) return;
  const [h, m] = (S.set.remind.t || '20:00').split(':').map(Number);
  NA.setReminder(!!S.set.remind.on, h, m, 'Shuō吧 · 오늘의 중국어', '오늘 복습할 카드가 기다리고 있어요. 소리 내어 말해 봐요! 加油！');
  if (say) toast(S.set.remind.on ? `매일 ${S.set.remind.t}에 알려 드릴게요` : '알림을 껐어요');
}

/* ===== 레벨테스트 ===== */
const LT = DATA.lt;
const LTN = { v: '단어', g: '문법', t: '회화' };
const LTD = { v: '뜻 고르기 · HSK 급별 핵심 어휘', g: '빈칸 채우기 · HSK 급별 문법', t: '듣고 대답 고르기 + 소리 내어 말하기' };
const fillBlank = (q, a) => { const parts = a.split('…'); let k = 0; return q.replace(/＿/g, () => parts[Math.min(k++, parts.length - 1)]); };
function ltItems(kind, lv) {
  const id = x => `lt${kind}${lv}_${x}`;
  if (kind === 'v') {
    const pool = lv <= 3 ? VOC.filter(v => v.lv === lv) : LT.V[lv];
    return shuffle(pool).slice(0, 4).map(v => ({ type: 'mc', id: id(v.z), lv, prompt: `<div class="q zh" style="font-size:34px">${esc(v.z)}</div><div class="mut small">알맞은 뜻을 고르세요</div>`, choices: [v.k, ...shuffle(pool.filter(x => x.k !== v.k)).slice(0, 3).map(x => x.k)], ans: v.k, after: v }));
  }
  if (kind === 'g') {
    if (lv <= 3) return shuffle(GRM.flatMap((g, gi) => g.lv === lv ? g.Q.map((_, qi) => [gi, qi]) : [])).slice(0, 4).map(([gi, qi]) => Object.assign(qGram(gi, qi), { id: id(gi + '_' + qi), topic: null, lv }));
    return shuffle(LT.G[lv]).slice(0, 4).map((x, k) => ({ type: 'mc', id: id(LT.G[lv].indexOf(x)), lv, zhChoices: true, prompt: `<div class="q zh">${esc(x.q).replace(/＿/g, '<u>&nbsp;＿＿&nbsp;</u>')}</div><div class="mut">${esc(x.k)}</div>`, choices: [x.a, ...x.w], ans: x.a, after: { z: fillBlank(x.q, x.a), p: '', k: x.k } }));
  }
  const nL = STT.ok() ? 3 : 4; let listen, speak;
  const lp = '<div class="mut small">🎧 듣고 알맞은 대답을 고르세요</div>';
  if (lv <= 3) {
    const pairs = shuffle(DLG.flatMap((d, di) => d.lv === lv ? d.L.slice(0, -1).map((_, li) => [di, li]) : []));
    listen = pairs.slice(0, nL).map(([di, li]) => Object.assign(qReply(di, li), { id: id(di + '_' + li), topic: null, lv, prompt: lp, after: DLG[di].L[li] }));
    const ph = pick(PHR.filter(p => p.lv === lv)); speak = { type: 'speak', id: id('s'), lv, z: ph.z, p: ph.p, k: ph.k };
  } else {
    const T = shuffle(LT.T[lv]);
    listen = T.slice(0, nL).map(x => ({ type: 'mc', id: id(LT.T[lv].indexOf(x)), lv, zhChoices: true, prompt: lp, audio: x.z, choices: [x.a, ...x.w], ans: x.a, after: { z: x.z, p: x.p, k: x.k } }));
    const x = T[T.length - 1]; speak = { type: 'speak', id: id('s'), lv, z: x.a, p: '', k: '' };
  }
  return STT.ok() ? [...listen, speak] : listen;
}
const HSKK = lv => lv <= 0 ? '입문' : lv <= 2 ? '초급' : lv <= 4 ? '중급' : '고급';
const CEFR = lv => ['Pre-A1', 'A1', 'A1~A2', 'A2', 'B1', 'B2', 'C1'][Math.max(0, Math.min(6, lv))];
const LVD = {
  0: 'HSK 1급 범위를 아직 다 익히지 못했어요. 인사·숫자·기본 단어부터 시작해요.',
  1: '아주 간단한 단어와 문장을 이해하고 기본 인사를 할 수 있어요.',
  2: '익숙한 일상 주제(가족·쇼핑·식사)로 짧고 간단한 대화를 할 수 있어요.',
  3: '생활·여행에서 필요한 기본 의사소통을 할 수 있어요. 중국 여행은 혼자서도 해 볼 만해요.',
  4: '꽤 넓은 주제로 비교적 자연스럽게 원어민과 대화할 수 있어요.',
  5: '신문·영화를 대체로 이해하고, 긴 대화나 발표를 할 수 있어요. 관광통역안내사 어학 요건(HSK 5급) 수준이에요.',
  6: '중국어로 생각을 자유롭고 정확하게 표현할 수 있어요. 통역·전문 업무 수준이에요.'
};
function ltOverall() {
  const r = S.lt || {}; if (!(r.v && r.g && r.t)) return null;
  const hsk = Math.round((r.v.lv + r.g.lv + r.t.lv) / 3);
  const guideOk = hsk >= 5 && r.t.lv >= 3;
  return { hsk, hskk: HSKK(r.t.lv), cefr: CEFR(hsk), guideOk, r };
}
function vLTHome() {
  const r = S.lt || {}; const o = ltOverall();
  const card = k => { const x = r[k]; return `<div class="card"><div style="display:flex;justify-content:space-between;align-items:center;gap:10px"><div><b style="font-size:19px">${LTN[k]} 테스트</b><div class="mut small">${LTD[k]}</div>${x ? `<div style="margin-top:4px"><b style="color:var(--ac)">HSK ${x.lv}급</b>${k === 't' ? ` · HSKK ${HSKK(x.lv)}` : ''} <span class="mut small">${dstr(new Date(x.t))}</span></div>` : ''}</div><button class="btn sm" style="width:auto;padding:10px 16px" data-a="go" data-v="${k}">${x ? '다시' : '시작'}</button></div></div>`; };
  return {
    html: `${BACK}<h2>레벨테스트</h2><p class="mut">세 테스트 모두 HSK 1급부터 시작해서 급마다 4문제씩 풀어요. 3문제 이상 맞히면 다음 급으로 올라가고, 못 넘으면 거기서 끝나요(최대 6급). ${STT.ok() ? '회화 테스트에는 🎤 말하기 문제가 급마다 하나씩 있어요.' : ''}</p>
    ${card('t')}${card('g')}${card('v')}
    ${o ? ltResultHTML(o) : '<div class="card mut">세 테스트를 모두 끝내면 종합 결과(HSK·HSKK·관광통역안내사 기준)가 나와요.</div>'}
    <p class="mut small">기준: HSK 3.0 등급표준(2025 개정, 1~6급 범위), HSKK(회화) 초·중·고급, 관광통역안내사(중국어) 응시 요건은 한국산업인력공단 Q-net 공고 기준이에요. 이 앱의 결과는 연습용 추정치이고 공식 성적이 아니에요.</p>`,
    act: { go: k => push(vLT(k)) }
  };
}
function ltResultHTML(o) {
  const r = o.r; const gap = Math.max(0, 5 - o.hsk);
  return `<h2>종합 결과</h2><div class="card" style="text-align:center"><div class="mut">예상 수준</div><div style="font-size:40px;font-weight:800;color:var(--ac)">HSK ${o.hsk}급</div><div>회화(HSKK) <b>${o.hskk}</b> · 유럽 기준(CEFR) 약 <b>${o.cefr}</b></div><p class="mut" style="margin:8px 0 0">${LVD[o.hsk]}</p></div>
  <div class="list">
    <div class="li"><span class="t">회화</span><span class="r">HSK ${r.t.lv}급 · HSKK ${HSKK(r.t.lv)}</span></div>
    <div class="li"><span class="t">문법</span><span class="r">HSK ${r.g.lv}급</span></div>
    <div class="li"><span class="t">단어</span><span class="r">HSK ${r.v.lv}급</span></div>
  </div>
  <h2>관광통역안내사 (중국어) 기준</h2><div class="card">
    <div>어학 요건 <b>HSK 5급 이상</b>${o.hsk >= 5 ? ' <span style="color:var(--ok)">✓ 도달</span>' : ` <span style="color:var(--bad)">· ${gap}급 더 필요</span>`}</div>
    <div>회화(HSKK) <b>중급 이상</b> 권장${r.t.lv >= 3 ? ' <span style="color:var(--ok)">✓ 도달</span>' : ' <span style="color:var(--bad)">· 회화 3급 이상 필요</span>'}</div>
    <div>면접(중국어 관광지 소개·상황 대응) 대비: 회화 <b>5급 이상</b>${r.t.lv >= 5 ? ' <span style="color:var(--ok)">✓</span>' : ''}</div>
    <p class="mut small" style="margin:8px 0 0">중국어는 필기 외국어 과목을 공인 성적(HSK 5급 이상)으로 대신해요. 최근 Q-net 기준표에는 HSKK 중급 이상을 함께 요구하는 항목도 있으니 응시 전 공고를 꼭 확인하세요.</p>
  </div>
  <div class="card"><b>추천 공부</b><div class="mut">${o.hsk < 3 ? `레슨 탭의 HSK ${o.hsk + 1}급 회화·문법 레슨부터 차례대로 하세요.` : o.hsk < 5 ? '레슨을 다 끝냈다면 전화중국어로 매일 10분씩 말하고, 레벨 문제로 약점을 채우세요.' : '전화중국어에서 주제를 ‘관광통역 면접’으로 바꿔 실전처럼 연습해 보세요.'}</div></div>`;
}
function vLT(kind) {
  const per = {}; let best = 0;
  const qs = ltItems(kind, 1);
  const hook = q => {
    const block = qs.filter(x => x.lv === q.lv).length, r = per[q.lv] || (per[q.lv] = { ok: 0, n: 0 });
    r.n++; if (S.qs[q.id] && S.qs[q.id].ok) r.ok++;
    if (r.n === block && r.ok >= Math.ceil(block * .75)) { best = q.lv; if (q.lv < 6) qs.push(...ltItems(kind, q.lv + 1)); }
  };
  return vQuiz(`레벨테스트 · ${LTN[kind]}`, qs, () => {
    S.lt = S.lt || {}; S.lt[kind] = { lv: best, per, t: Date.now() }; save();
    setTimeout(() => { stack[stack.length - 1] = vLTResult(kind); render(); scrollTo(0, 0); }, 0);
  }, hook);
}
function vLTResult(kind) {
  return () => {
    const x = S.lt[kind]; const nextK = ['t', 'g', 'v'].find(k => !(S.lt[k])); const o = ltOverall();
    return {
      html: `${BACK}<div class="card" style="text-align:center"><div class="mut">${LTN[kind]} 테스트 결과</div><div style="font-size:44px;font-weight:800;color:var(--ac)">HSK ${x.lv}급</div>${kind === 't' ? `<div>회화(HSKK) <b>${HSKK(x.lv)}</b></div>` : ''}<p class="mut">${LVD[x.lv]}</p></div>
      <div class="list">${Object.entries(x.per).map(([lv, r]) => `<div class="li"><span class="t">HSK ${lv}급 구간</span><span class="r ${r.ok >= 3 ? 'ok' : 'bad'}">${r.ok} / ${r.n} ${r.ok >= 3 ? '통과' : ''}</span></div>`).join('')}</div>
      ${nextK ? `<button class="btn" data-a="next" data-v="${nextK}">다음: ${LTN[nextK]} 테스트</button>` : ''}${o ? ltResultHTML(o) : ''}<button class="btn sec" data-a="back">레벨테스트 처음으로</button>`,
      act: { next: k => { stack[stack.length - 1] = vLT(k); render(); } }
    };
  };
}

/* ===== 전화중국어 ===== */
const KEYK = 'shuoba_gemini_key';
const getKey = () => { try { return localStorage.getItem(KEYK) || ''; } catch (e) { return ''; } };
const CALL_TOPICS = [['free', '자유 대화', '话题自由，从学生的日常生活、兴趣、最近的事情聊起。'], ['daily', '일상·안부', '聊日常生活：今天做了什么、吃了什么、工作学习、家人朋友、周末计划。'], ['travel', '여행·관광', '聊旅行：去过的地方、想去的中国城市、交通、酒店、美食、景点。'], ['shop', '식당·쇼핑', '模拟点菜、买东西、讨价还价、付款等场景，你扮演服务员或店员。'], ['guide', '관광통역 면접', '模拟韩国旅游翻译导游（관광통역안내사）中文面试：请学生介绍韩国的景点和文化，问处理游客问题的方法，并在每个回答后给出简短点评。']];
const CALL_MODELS = [['gemini-3.1-flash-lite', 'Gemini 3.1 Flash-Lite (빠름 · 하루 500회 무료)'], ['gemma-4-26b-a4b-it', 'Gemma 4 26B (느림 · 하루 1,500회 무료)']];
const DAYN = '일월화수목금토';
function callSummary() { const c = S.set.call; return `${c.days.length === 7 ? '매일' : c.days.slice().sort().map(d => DAYN[d]).join('·')} ${c.t}`; }
function syncCall() { if (!NA || !NA.setCall) return; const c = S.set.call; const [h, m] = c.t.split(':').map(Number); NA.setCall(!!c.on, h, m, c.days.map(d => d + 1).join(',')); }
function callSystem() {
  const c = S.set.call, tp = CALL_TOPICS.find(x => x[0] === c.topic) || CALL_TOPICS[0];
  return `你是「小林」，一位友好、有耐心的中文母语者，正在给一位韩国学生打电话，帮他练习中文口语。学生的中文水平大约是HSK ${c.lv}级。
规则：
- 这是电话聊天，只说自然的口语。每次只说一到三句短句，常常用一个问题让对话继续。
${c.lv >= 6 ? '- 学生在中国工作生活过多年，请像跟中国本地朋友打电话一样说话：用地道的口语、常用俗语和网络流行语，正常语速，不要刻意简化。学生说“听不懂”时再换个说法。' : `- 用适合HSK ${c.lv}级的词汇和语法。学生听不懂或说“听不懂”时，换更简单的说法再说一遍。`}
- 学生的话来自语音识别，可能有错字或同音字，请按最合理的意思理解，不要指出识别错误。
- 学生的句子有明显的语法或用词错误时，先自然地回应内容，再用一句话温和地告诉他更自然的说法，例如：“你也可以说：……”。
- 学生用韩语说话或说“모르겠어요”时，用很简单的中文解释，必要时可以加一句简单的韩语帮助他。
- 话题：${tp[2]}
- 学生说“再见”或想结束时，礼貌地道别。
输出格式（必须遵守）：
第一行：你要说的中文，只写汉字和标点，不要拼音、表情符号、括号说明或动作描写。
第二行：以“PY: ”开头，写第一行的汉语拼音（带声调符号，按词分写）。
第三行：以“KO: ”开头，写第一行的韩语翻译。`;
}
function parseReply(t) {
  const lines = String(t || '').split('\n').map(x => x.trim()).filter(Boolean);
  const tag = (k, x) => new RegExp('^\\**' + k + '\\**\\s*[:：]', 'i').test(x), strip = (k, x) => x ? x.replace(new RegExp('^\\**' + k + '\\**\\s*[:：]\\s*', 'i'), '').replace(/[*_#`]/g, '').trim() : '';
  const koL = lines.find(x => tag('KO', x)), pyL = lines.find(x => tag('PY', x)); const zhL = lines.filter(x => !tag('KO', x) && !tag('PY', x)).join(' ');
  return { zh: zhL.replace(/[*_#`]/g, '').replace(/\(.*?\)|（.*?）/g, '').trim(), py: strip('PY', pyL), ko: strip('KO', koL) };
}
function vCallHome() {
  const c = S.set.call, key = getKey();
  const sel = (name, opts, cur) => `<select data-c="${name}">${opts.map(([v, l]) => `<option value="${esc(v)}" ${String(v) === String(cur) ? 'selected' : ''}>${esc(l)}</option>`).join('')}</select>`;
  return {
    html: `${BACK}<h2>📞 전화중국어</h2><p class="mut">정한 시간이 되면 휴대폰이 전화처럼 울려요. 받으면 AI 선생님 ‘샤오린(小林)’과 중국어로 자유롭게 대화하고, 끊을 때까지 계속돼요. 대화는 Google Gemini API 무료 등급을 써서 비용이 들지 않아요.</p>
    <button class="btn" data-a="now" ${NA ? '' : 'disabled'}>지금 전화 받아 보기</button>${NA ? '' : '<p class="mut small">전화중국어는 안드로이드 앱에서만 돼요.</p>'}
    <h2>무료 API 키</h2>
    <div class="card"><div class="mut small">1) 구글 계정으로 <b>aistudio.google.com/apikey</b> 에 들어가 ‘API 키 만들기’를 눌러요. 2) 키를 복사해 아래에 붙여 넣어요. 키는 이 휴대폰에만 저장되고 백업 파일에도 들어가지 않아요.</div>
    <input id="gk" type="password" placeholder="AIza…" value="${esc(key)}" style="margin-top:10px" autocomplete="off"><div class="row"><button class="btn sm sec" data-a="savek">키 저장</button><button class="btn sm sec" data-a="testk">연결 확인</button></div>
    <p class="mut small">무료 등급에서는 구글이 대화 내용을 서비스 개선에 쓸 수 있어요. 이름·주소 같은 개인정보는 말하지 마세요. 무료 한도는 구글이 바꿀 수 있어요.</p></div>
    <h2>전화 예약</h2>
    <div class="set"><span>예약 전화</span><label class="toggle"><input type="checkbox" data-c="on" ${c.on ? 'checked' : ''}><i></i></label></div>
    <div class="set"><span>시간</span><input type="time" data-c="t" value="${esc(c.t)}"></div>
    <div class="seg">${[...DAYN].map((d, i) => `<button class="${c.days.includes(i) ? 'on' : ''}" data-a="day" data-v="${i}">${d}</button>`).join('')}</div>
    ${NA && NA.testCall ? '<button class="btn sm sec" data-a="tcall">🔔 10초 뒤 테스트 전화 (화면을 끄고 기다려 보세요)</button><p class="mut small">벨소리는 <b>알람 볼륨</b>으로 울려요. 무음·진동 모드에서도 들리니 알람 볼륨이 0이 아닌지 확인해 주세요.</p>' : ''}
    ${NA && NA.soundTest ? `<div class="card"><b>🔊 벨소리 확인</b><div class="mut small">버튼을 누르면 바로 3초 동안 울려요. 들리는 쪽을 고르면 그 볼륨으로 전화가 울려요. (지금: ${NA.soundMedia() ? '미디어 볼륨' : '알람 볼륨'})</div><div class="row"><button class="btn sm sec" data-a="snd" data-v="0">알람 볼륨으로 듣기</button><button class="btn sm sec" data-a="snd" data-v="1">미디어 볼륨으로 듣기</button></div>${NA.soundDiag() ? `<div class="mut small" style="margin-top:6px">마지막 벨소리 기록: ${esc(NA.soundDiag())}</div>` : ''}</div>` : ''}
    ${NA && NA.batteryOk && !NA.batteryOk() ? '<div class="card"><div class="mut small">휴대폰이 절전 중에 앱을 재우면 전화가 안 울릴 수 있어요. 배터리 최적화에서 이 앱을 ‘제한 없음’으로 바꿔 주세요.</div><button class="btn sm sec" data-a="batt">배터리 설정 열기</button></div>' : ''}
    ${NA && NA.fsiOk && !NA.fsiOk() ? '<div class="card"><div class="mut small">잠금 화면에서도 전화 화면이 뜨게 하려면 ‘전체 화면 알림’ 권한을 켜 주세요.</div><button class="btn sm sec" data-a="fsi">권한 설정 열기</button></div>' : ''}
    <h2>대화 설정</h2>
    <div class="set"><span>주제</span>${sel('topic', CALL_TOPICS.map(x => [x[0], x[1]]), c.topic)}</div>
    <div class="set"><span>내 수준</span>${sel('lv', [1, 2, 3, 4, 5, 6].map(n => [n, 'HSK ' + n + '급']), c.lv)}</div>
    <div class="set" style="display:block"><div style="margin-bottom:6px">샤오린 말 속도 <span class="mut small">(통화 중에도 바꿀 수 있어요)</span></div>${speedBar()}</div>
    <div class="set"><span>한국어 자막</span><label class="toggle"><input type="checkbox" data-c="ko" ${c.ko ? 'checked' : ''}><i></i></label></div>
    <div class="set"><span>AI 모델</span>${sel('model', CALL_MODELS, c.model)}</div>
    ${S.lt && S.lt.t ? `<p class="mut small">레벨테스트 회화 결과: HSK ${S.lt.t.lv}급</p>` : ''}
    ${(S.calls || []).length ? `<h2>통화 기록</h2><div class="list">${S.calls.slice(-10).reverse().map(x => `<div class="li"><span class="t">${dstr(new Date(x.t))} ${pad(new Date(x.t).getHours())}:${pad(new Date(x.t).getMinutes())}</span><span class="r">${Math.round(x.dur / 60)}분 · ${x.n}번 말함</span></div>`).join('')}</div>` : ''}`,
    act: {
      now: () => startCall('ring'),
      savek: () => { try { localStorage.setItem(KEYK, $('#gk').value.trim()); } catch (e) { } toast('키를 저장했어요'); },
      testk: () => { const k = $('#gk').value.trim(); if (!k) return toast('키를 먼저 넣어 주세요'); try { localStorage.setItem(KEYK, k); } catch (e) { } toast('확인 중…'); window.onChat = (t, e) => toast(e ? '연결 실패: ' + chatErr(e) : '연결 성공! ' + parseReply(t).zh); NA && NA.chat(k, S.set.call.model, '只用中文回答，一句话。第二行以“PY: ”开头写拼音，第三行以“KO: ”开头写韩语翻译。', JSON.stringify([{ role: 'user', content: '你好' }])); },
      on: (v, el) => { if (el.checked && !getKey()) { el.checked = false; return toast('무료 API 키를 먼저 저장해 주세요'); } c.on = el.checked; save(); syncCall(); toast(c.on ? `${callSummary()}에 전화할게요` : '예약 전화를 껐어요'); },
      t: v => { c.t = v || '21:00'; save(); syncCall(); },
      day: v => { v = +v; c.days = c.days.includes(v) ? c.days.filter(d => d !== v) : [...c.days, v]; if (!c.days.length) c.days = [v]; save(); syncCall(); render(); },
      fsi: () => NA.openFsiSettings && NA.openFsiSettings(),
      snd: v => { NA.soundTest(v === '1'); render(); },
      tcall: () => { NA.testCall(); toast('10초 뒤에 전화가 와요. 화면을 꺼 두세요'); },
      batt: () => NA.openBattery && NA.openBattery(),
      topic: v => { c.topic = v; save(); }, lv: v => { c.lv = +v; save(); }, model: v => { c.model = v; save(); },
      ko: (v, el) => { c.ko = el.checked; save(); }
    }
  };
}
function chatErr(e) { return /^credit/.test(e) ? 'API 크레딧이 소진되었어요. aistudio.google.com 결제(Billing)에서 충전한 뒤 다시 사용해 주세요' : /^auth/.test(e) ? 'API 키를 확인해 주세요' : /^rate/.test(e) ? '오늘 무료 한도를 다 썼거나 너무 빨라요. 잠시 뒤에 다시 해 보세요' : /^net/.test(e) ? '인터넷 연결을 확인해 주세요' : e; }
window.incomingCall = mode => { if (stack.length && stack[stack.length - 1]._call) return; tab = 'practice'; stack = []; startCall(mode || 'ring'); };
function startCall(mode) {
  if (!getKey()) { toast('전화중국어 설정에서 무료 API 키를 먼저 넣어 주세요'); push(vCallHome); return; }
  const v = vCall(mode); v._call = 1; push(v);
}
function vCall(mode) {
  let phase = mode === 'answer' ? 'talk' : 'ring', msgs = [], log = [], busy = false, status = '', t0 = 0, timer = null, silent = 0, spoke = 0, showKo = S.set.call.ko, ended = false;
  const API = () => [{ role: 'user', content: '（电话接通了。请先用一句话打招呼，问问我今天怎么样。）' }, ...msgs];
  const upd = () => { const e = $('#cst'); if (e) e.textContent = status; const tm = $('#ctm'); if (tm && t0) { const s = Math.floor((Date.now() - t0) / 1000); tm.textContent = `${pad(Math.floor(s / 60))}:${pad(s % 60)}`; } };
  const scroll = () => setTimeout(() => scrollTo(0, document.body.scrollHeight), 30);
  function listen() {
    if (ended) return; status = '🎤 듣는 중… 중국어로 말해 보세요'; render(); scroll();
    window.onCallSpeech = (t, e) => {
      if (ended) return;
      if (t) { silent = 0; spoke++; msgs.push({ role: 'user', content: t }); log.push({ who: 'me', zh: t }); bump(); ai(); return; }
      if (e === 'silence' && silent < 1) { silent++; listen(); return; }
      if (e === 'silence') { silent = 0; msgs.push({ role: 'user', content: '（学生没有说话。）' }); ai(); return; }
      status = e === 'perm' ? '마이크 권한을 허용한 뒤 🎤를 눌러 주세요' : '🎤를 눌러 다시 말해 보세요'; render();
    };
    NA.callListen();
  }
  function ai() {
    if (ended) return; busy = true; status = '💭 샤오린이 생각하는 중…'; render(); scroll();
    let item = null, ttsDone = false, full = false;
    const next = () => { if (ttsDone && full && !ended) listen(); };
    const say = zh => { status = '🔊 샤오린이 말하는 중…'; render(); scroll(); TTS.speak(zh, S.set.rate, () => { ttsDone = true; next(); }); };
    window.onChatPart = t => {
      if (ended || item) return; const zh = parseReply(t).zh; if (!zh) return;
      item = { who: 'ai', zh, py: '', ko: '' }; log.push(item); say(zh);
    };
    window.onChat = (t, e) => {
      if (ended) return; busy = false;
      if (e) { status = '연결 문제: ' + chatErr(e) + ' · 🎤를 눌러 다시 말해 보세요'; render(); return; }
      const r = parseReply(t); msgs.push({ role: 'assistant', content: t }); full = true;
      if (item) { item.py = r.py; item.ko = r.ko; render(); scroll(); next(); return; }
      item = { who: 'ai', zh: r.zh, py: r.py, ko: r.ko }; log.push(item); say(r.zh);
    };
    NA.chat(getKey(), S.set.call.model, callSystem(), JSON.stringify(API()));
  }

  function answer() { NA && NA.ring(false); phase = 'talk'; t0 = Date.now(); timer = setInterval(upd, 1000); ai(); }
  function hang() {
    ended = true; NA && NA.ring(false); NA && NA.callStop && NA.callStop(); if (NA) NA.stop(); clearInterval(timer);
    if (phase === 'talk') { S.calls = S.calls || []; S.calls.push({ t: t0 || Date.now(), dur: (Date.now() - t0) / 1000, n: spoke }); if (S.calls.length > 60) S.calls.shift(); save(); }
    phase = 'end'; render();
  }
  const v = function () {
    if (phase === 'ring') return {
      html: `<div class="card fc" style="min-height:70vh"><div style="font-size:64px">📞</div><h3 style="font-size:26px">小林 샤오린</h3><p class="mut">중국어 전화가 왔어요 · ${esc((CALL_TOPICS.find(x => x[0] === S.set.call.topic) || CALL_TOPICS[0])[1])}</p><div class="row" style="margin-top:30px"><button class="btn" style="background:var(--bad);color:#fff" data-a="decline">거절</button><button class="btn" style="background:var(--ok)" data-a="ans">받기</button></div><div class="mut small" id="sdg" style="margin-top:16px"></div></div>`,
      after: () => { if (NA && !v._rang) { v._rang = 1; NA.ring(true); } setTimeout(() => { const e = $('#sdg'); if (e && NA && NA.soundDiag) e.textContent = '벨소리 기록: ' + NA.soundDiag(); }, 1500); },
      act: { ans: answer, decline: () => { ended = true; NA && NA.ring(false); pop(); } }
    };
    if (phase === 'end') return {
      html: `${BACK}<div class="card fc"><div style="font-size:44px">☎️</div><h3>통화 종료</h3><p class="mut">${t0 ? Math.max(1, Math.round((Date.now() - t0) / 60000)) : 0}분 통화 · 내가 ${spoke}번 말했어요</p></div>
      ${log.length ? `<button class="btn" data-a="cards">샤오린의 문장 ${log.filter(x => x.who === 'ai').length}개를 내 카드에 추가</button>` : ''}
      ${log.map(x => `<div class="bub ${x.who === 'me' ? 'B' : 'A'}"><div class="who">${x.who === 'me' ? '나' : '小林'}</div><div class="zh">${esc(x.zh)}</div>${x.ko ? `<div class="k">${esc(x.ko)}</div>` : ''}</div>`).join('')}`,
      act: { cards: () => { const g = '전화중국어 ' + today(); const n = addCards(log.filter(x => x.who === 'ai' && x.zh).map(x => ({ z: x.zh, p: x.py, k: x.ko, g }))); toast(n + '장 추가했어요'); } }
    };
    return {
      html: `<div class="card" style="text-align:center;position:sticky;top:0;z-index:5"><b>小林 샤오린</b> <span class="mut" id="ctm">00:00</span><div class="small mut" id="cst">${esc(status)}</div></div>
      ${log.map((x, k) => `<div class="bub ${x.who === 'me' ? 'B' : 'A'}" ${x.who === 'ai' ? `data-a="say" data-v="${esc(x.zh)}"` : ''}><div class="who">${x.who === 'me' ? '나' : '小林'}</div><div class="zh">${esc(x.zh)}</div>${x.who === 'ai' && S.set.py !== 'hide' && (x.py || !autoPy(x.zh).includes('?')) ? `<div class="py small">${esc(x.py || autoPy(x.zh))}</div>` : ''}${x.ko && showKo ? `<div class="k">${esc(x.ko)}</div>` : ''}</div>`).join('')}
      <div style="height:200px"></div>
      <div style="position:fixed;left:0;right:0;bottom:64px;background:#111a2e;border-top:1px solid var(--line);padding:8px 14px 10px;z-index:30">
        ${speedBar()}
        <div class="row"><input id="ctx" placeholder="말 대신 입력 (중국어·한국어)" style="padding:10px"><button class="btn sm sec" style="flex:none;width:64px;margin:0" data-a="send">보내기</button></div>
        <div class="row" style="margin-top:8px"><button class="btn sm sec" data-a="mic" ${busy ? 'disabled' : ''}>🎤 말하기</button><button class="btn sm sec" data-a="ko">${showKo ? '자막 끄기' : '자막 켜기'}</button><button class="btn sm" style="background:var(--bad);color:#fff" data-a="hang">끊기</button></div>
      </div>`,
      after: upd,
      act: {
        hang, mic: () => { if (!busy) { NA.stop(); listen(); } }, ko: () => { showKo = !showKo; render(); },
        send: () => { const t = $('#ctx').value.trim(); if (!t || busy) return; NA.callStop && NA.callStop(); NA.stop(); spoke++; msgs.push({ role: 'user', content: t }); log.push({ who: 'me', zh: t }); bump(); ai(); }
      }
    };
  };
  v._leave = hang;
  if (phase === 'talk') setTimeout(answer, 300);
  return v;
}

const TABS = { today: vToday, practice: vPractice, lesson: vLesson, mine: vMine, settings: vSettings };
TTS.init(); syncReminder(); syncCall(); render();
document.addEventListener('visibilitychange', () => { if (!document.hidden && !stack.length) render(); });
