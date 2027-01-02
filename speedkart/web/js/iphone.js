/* 아이폰·아이패드 사파리와 홈 화면 앱을 위한 처리 (안드로이드 앱에서는 쓰지 않음) */
(() => {
if (window.Droid) return;
const D = document, G = SK.game;
if (!navigator.vibrate) D.body.classList.add('nobuzz');                      // 아이폰 웹에는 진동 기능이 없음
if (!D.documentElement.requestFullscreen) D.body.classList.add('nofull');    // 아이폰은 홈 화면에 추가해야 전체 화면
/* 화면이 끌려가거나 확대되는 것 막기 (글 목록·막대는 그대로 움직임) */
const free = e => e.target.closest && e.target.closest('.card, input');
D.addEventListener('touchmove', e => { if (e.touches.length > 1 || !free(e)) e.preventDefault(); }, { passive: false });
D.addEventListener('dblclick', e => e.preventDefault(), { passive: false });
for (const s of ['#pad', '.tbtn']) D.querySelectorAll(s).forEach(b => b.addEventListener('touchstart', e => e.preventDefault(), { passive: false })); // 길게 눌러도 돋보기·뒤로 가기가 나오지 않게
/* 전화·다른 앱을 다녀와 소리가 끊겼어도, 화면을 건드리거나 돌아오면 다시 살림 */
for (const n of ['touchend', 'click', 'pointerdown']) D.addEventListener(n, () => { SK.audio.resumeIfNeeded(); }, { passive: true });
addEventListener('pagehide', () => G.pause(true));
if (window.visualViewport) visualViewport.addEventListener('resize', () => { if (visualViewport.scale === 1) G.resize(); });
/* 홈 화면 앱은 인터넷이 없어도 열림 */
if ('serviceWorker' in navigator && location.protocol === 'https:') navigator.serviceWorker.register('sw.js').catch(() => SK.log('오프라인 저장을 쓸 수 없음'));
/* 아이폰 사파리에서만 홈 화면 추가 안내 */
const ios = /iPhone|iPod|iPad/.test(navigator.userAgent) || (/Mac/.test(navigator.userAgent) && navigator.maxTouchPoints > 1), home = navigator.standalone || matchMedia('(display-mode: standalone)').matches || matchMedia('(display-mode: fullscreen)').matches;
if (ios) { const p = D.createElement('p'); p.innerHTML = (home ? '' : '<b>전체 화면으로 하려면:</b> 사파리 공유 단추 → 홈 화면에 추가<br>') + '<b>소리는 첫 화면의 「탭하여 시작」을 누른 뒤부터 나와요.</b> 다른 앱에 다녀와도 화면을 한 번 톡 누르면 다시 살아나요.'; const go = () => D.getElementById('help-b').append(p); if (SK.game.show) go(); else { const f = SK.ui.init; SK.ui.init = function () { f.call(SK.ui); go(); }; } }
/* 아이패드의 전체 화면은 왼쪽 위에 닫기 단추가 겹치고 쓸어내리면 풀리므로, 저절로 켜지 않고 단추를 눌렀을 때만 */
if (ios) { const f = G.fullscreen; G.fullscreen = only => { if (!only) f.call(G); }; }
SK.log('기기: ' + (ios ? '아이폰·아이패드' : '브라우저') + (home ? ' (홈 화면 앱)' : ''));
})();
