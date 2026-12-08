// 원본(src/*.txt, src/app.*)을 합쳐 web/index.html 하나로 만듭니다.  사용: node scripts/build.js
const fs = require('fs'), path = require('path');
const S = p => fs.readFileSync(path.join(__dirname, '..', 'src', p), 'utf8');
const lines = t => t.split('\n').map(l => l.trim()).filter(l => l && !l.startsWith('#') || l.startsWith('##'));
const P = require('../src/pinyin.js');

const vocab = lines(S('vocab.txt')).filter(l => !l.startsWith('#')).map(l => { const [z, p, k, lv, c] = l.split('|'); return { z, p, k, lv: +lv, c }; });

const phrases = []; let topic = null;
for (const l of lines(S('phrases.txt'))) {
  if (l.startsWith('##')) { const [n, lv] = l.slice(2).trim().split('|'); topic = { n, lv: +lv }; continue; }
  const [z, p, k] = l.split('|'); phrases.push({ z, p, k, t: topic.n, lv: topic.lv });
}
const dialogues = [];
for (const l of lines(S('dialogues.txt'))) {
  if (l.startsWith('##')) { const [n, lv, d] = l.slice(2).trim().split('|'); dialogues.push({ n, lv: +lv, d, L: [] }); continue; }
  const [r, z, p, k] = l.split('|'); dialogues.at(-1).L.push({ r, z, p, k });
}
const grammar = [];
for (const l of lines(S('grammar.txt'))) {
  if (l.startsWith('##')) { const [n, lv, g] = l.slice(2).trim().split('|'); grammar.push({ n, lv: +lv, g, x: [], E: [], Q: [] }); continue; }
  const g = grammar.at(-1);
  if (l.startsWith('>')) g.x.push(l.slice(1).trim());
  else if (l.startsWith('E|')) { const [, z, p, k] = l.split('|'); g.E.push({ z, p, k }); }
  else if (l.startsWith('Q|')) { const [, q, a, w, k] = l.split('|'); if (!q.includes('＿')) throw 'no blank: ' + l; g.Q.push({ q, a, w: w.split(','), k }); }
}
// 레벨테스트 4~6급 문제
const lt = { V: {}, G: {}, T: {} }; let cur = null;
for (const l of lines(S('leveltest.txt'))) {
  if (l.startsWith('##')) { const [k, lv] = l.slice(2).trim().split('|'); cur = (lt[k][lv] = []); continue; }
  if (l.startsWith('#')) continue;
  const f = l.split('|');
  if (cur === null) throw 'no section: ' + l;
  cur.push(f);
}
for (const lv in lt.G) lt.G[lv] = lt.G[lv].map(([q, a, w, k]) => { if (!q.includes('＿')) throw 'no blank ' + q; return { q, a, w: w.split(','), k }; });
for (const lv in lt.V) lt.V[lv] = lt.V[lv].map(([z, p, k]) => ({ z, p, k }));
for (const lv in lt.T) lt.T[lv] = lt.T[lv].map(([z, p, a, w, k]) => ({ z, p, a, w: w.split(','), k }));
// 병음 음절 수 = 한자 수 검사
let bad = 0;
const check = (z, p, where) => { const r = P.align(z, p); if (!r) { bad++; console.error('정렬 실패', where, z, p); } };
vocab.forEach(v => check(v.z, v.p, 'vocab'));
phrases.forEach(v => check(v.z, v.p, 'phrase'));
dialogues.forEach(d => d.L.forEach(v => check(v.z, v.p, 'dlg ' + d.n)));
grammar.forEach(g => g.E.forEach(v => check(v.z, v.p, 'gram ' + g.n)));
for (const lv in lt.V) lt.V[lv].forEach(v => check(v.z, v.p, 'lt V'));
for (const lv in lt.T) lt.T[lv].forEach(v => { check(v.z, v.p, 'lt T'); if (v.w.length !== 3) { bad++; console.error('오답 3개 아님', v.z); } });
for (const lv in lt.G) lt.G[lv].forEach(v => { if (v.w.length !== 3) { bad++; console.error('오답 3개 아님', v.q); } });
if (bad) { console.error(bad + '개 문장 병음 오류'); process.exit(1); }

const DATA = { vocab, phrases, dialogues, grammar, lt };
let html = S('app.html')
  .replace('/*CSS*/', () => S('app.css'))
  .replace('/*PINYIN*/', () => S('pinyin.js'))
  .replace('/*DATA*/', () => 'const DATA=' + JSON.stringify(DATA) + ';')
  .replace('/*APP*/', () => S('app.js'));
fs.writeFileSync(path.join(__dirname, '..', 'web', 'index.html'), html);
console.log(`ok: 단어 ${vocab.length}, 문장 ${phrases.length}, 대화 ${dialogues.length}(${dialogues.reduce((a, d) => a + d.L.length, 0)}줄), 문법 ${grammar.length}과 ${grammar.reduce((a, g) => a + g.Q.length, 0)}문제, ${Math.round(html.length / 1024)}KB`);
