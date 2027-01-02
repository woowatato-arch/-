(async () => {
  const say = t => fetch('/report', { method: 'POST', body: t }), wait = ms => new Promise(r => setTimeout(r, ms)), $ = i => document.getElementById(i);
  const until = async (n, f, s = 60) => { for (let i = 0; i < s * 5; i++) { if (f()) { await say('통과 ' + n); return; } await wait(200); } throw new Error('실패 ' + n + ' / ' + SK.logs.join(' | ')); };
  const seen = id => { const b = $(id).getBoundingClientRect(), e = document.elementFromPoint(b.x + b.width / 2, b.y + b.height / 2); return !!e && !!e.closest('#' + id) && b.left >= 0 && b.top >= 0 && b.right <= innerWidth && b.bottom <= innerHeight; };
  try {
    await until('시작 화면', () => window.SK && SK.game.show && !$('menu').hidden); const G = SK.game, u = $('ui').style; if ($('gate') && !$('gate').hidden) { await until('첫 화면 단추 보임', () => seen('gate-start'), 5); $('gate-start').click(); await until('첫 화면 닫힘', () => $('gate').hidden, 5); }
    await wait(1500); await say(`정보 ${navigator.userAgent} 화면 ${innerWidth}x${innerHeight} 손가락 ${G.isTouch} 돌림 ${G.rot} 안쪽여백 위${u.top} 오른${u.right} 아래${u.bottom} 왼${u.left} 그림판 ${G.r.capabilities.isWebGL2 ? 2 : 1}`);
    await until('출발 단추 보임', () => seen('go'), 5); await say('shot menu');
    $('go').click(); await until('경기 시작과 자동 가속', () => G.race && G.race.state === 'race' && G.race.player.kmh > 100); await until('방향 단추 보임', () => seen('pad') || seen('p-l'), 5); await until('드리프트 단추 보임', () => seen('t-drift'), 5); const hit = (a, b) => { const p = $(a).getBoundingClientRect(), q = document.querySelector(b).getBoundingClientRect(); return p.left < q.right && q.left < p.right && p.top < q.bottom && q.top < p.bottom; }; await until('단추와 속도계가 겹치지 않음', () => !hit('t-act', '.dash') && !hit('p-r', '.dash'), 3);
    await until('화면이 실제로 그려짐', () => G.r.info.render.triangles > 50000, 20); G.lockQ = true; await say('초당 화면 ' + G.fps.toFixed(0) + ', 소리 ' + SK.audio.state + ', 삼각형 ' + G.r.info.render.triangles + ', 그림 오류 ' + G.r.getContext().getError()); G.race.auto = true; await wait(5000); await say('shot race');
    const r = G.race; r.auto = true; while (!r.player.finish) r.step(1 / 60); await until('결과 화면', () => !$('result').hidden); await until('메인 메뉴 단추 보임', () => seen('r-menu'), 5); await wait(500); await say('shot result');
    $('r-menu').click(); await until('메인 메뉴로', () => !$('menu').hidden, 5); await until('기록 저장', () => !!JSON.parse(localStorage.getItem('speedkart.v1')).best, 3);
    G.opt.track = 'city'; G.opt.mode = 'item'; G.start(); await until('야간 아이템전', () => G.race.state === 'race' && G.race.time > 3); G.race.auto = true; await wait(4000); await say('shot city');
    G.menu(); G.opt.track = 'maple'; G.opt.mode = 'speed'; G.start(); let top = 0, jumped = 0; await until('단풍 고갯길 오르막과 점프', () => { const p = G.race.player; G.race.auto = true; top = Math.max(top, p.y); if (p.air) jumped = 1; return jumped && p.dist > 300; }); await until('단풍 고갯길이 그려짐', () => G.r.info.render.triangles > 50000, 20); await say('shot maple');
    G.menu(); document.querySelector('[data-t=help]').click(); await wait(500); await say('shot help'); if (SK.logs.some(x => x.includes('오류'))) throw new Error('실패 오류 기록 ' + SK.logs.join(' | ')); await say('끝 성공');
  } catch (e) { await say('끝 ' + e.message); }
})();
