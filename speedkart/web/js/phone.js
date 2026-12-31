/* 안드로이드 앱에서만 쓰는 연결: 뒤로 가기, 화면 켜짐, 지문, 기록 공유 (브라우저에서는 아무 일도 안 함) */
(() => {
if (!window.Droid) return;
const $ = i => document.getElementById(i), G = SK.game, ui = SK.ui, info = () => { try { return JSON.parse(Droid.info()); } catch (e) { return {}; } };
document.body.classList.add('app');
/* 펜·마우스가 연결돼 있어도 앱은 손가락 조작(자동 가속, 큰 단추)으로 시작 */
const init = G.init, finger = () => { G.setTouch(true); if (G.r) G.resize(); }; if (G.r) finger(); else G.init = function () { init.call(G); finger(); };
G.fullscreen = () => {};                       // 앱은 처음부터 전체 화면
G.wake = on => Droid.keepOn(!!on);             // 경기 중 화면이 꺼지지 않게
/* 다른 앱으로 나가면 경기와 소리를 멈춤 */
window.phoneSleep = s => { if (s) { G.pause(true); SK.audio.hold(true); } else if (G.state !== 'paused') SK.audio.hold(false); };
/* 뒤로 가기: 창 닫기 → 일시정지 → 메인 메뉴. 메인 메뉴에서는 앱 종료 */
window.goBack = () => {
  for (const id of ['help', 'dev']) if (!$(id).hidden) { document.querySelector('#' + id + ' [data-close]').click(); return true; }
  if (G.state === 'race') { G.pause(true); return true; } if (G.state === 'paused') { G.pause(false); return true; } if (G.state === 'result') { G.menu(); return true; } return false;
};
/* 개발자 화면: 비밀번호를 정한 뒤부터는 지문 먼저, 안 되면 비밀번호 */
const dev = ui.dev; window.onBio = () => ui.unlock();
ui.dev = function () {
  dev.call(ui); if ($('dv-pw')) { if (SK.store.data.dev && info().canBio) Droid.bio(); return; }
  const i = info(), b = document.createElement('button'), p = document.createElement('p'); p.textContent = `앱 ${i.ver} · ${i.phone} · 화면 엔진 ${i.web} · 지문 ${i.canBio ? '사용 가능' : '없음'}`; $('dv-st').after(p);
  b.className = 'sub'; b.textContent = '기록 공유'; b.onclick = () => Droid.share(p.textContent + `\n초당 화면 ${G.fps.toFixed(0)}장, 화질 단계 ${G.q}\n` + SK.logs.join('\n')); $('dv-lc').after(b);
};
})();
