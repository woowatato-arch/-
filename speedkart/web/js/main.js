/* 경기 진행, 입력, 카메라, 화면 반복 */
(() => {
const U = SK.U, C = SK.CFG, DT = 1 / 60;

/* ============ 경기 규칙 (화면 없이도 돌아감) ============ */
SK.Race = class {
  constructor(o) {
    Object.assign(this, o); this.time = 0; this.state = 'count'; this.count = 3.6; this.done = 0; this.listener = o.listener || (() => {}); this.seed = o.seed || (Math.random() * 1e9 | 0);
    const names = ['초코', '번개콩', '구름이', '하루', '보리'], cols = SK.COLORS.filter(c => c.hex !== o.color); this.karts = [];
    for (let i = 0; i < o.rivals; i++) this.karts.push(new SK.Kart({ name: names[i], color: cols[i % cols.length].hex, char: SK.CHARS[(i + 1 + SK.CHARS.findIndex(c => c.id === o.char)) % 4].id, driver: new SK.Driver(o.level, this.seed + i * 77) }));
    this.player = new SK.Kart({ name: '나', isPlayer: true, color: o.color, char: o.char, driver: new SK.Driver('hard', this.seed + 5) }); this.karts.push(this.player);
    this.karts.forEach((k, i) => { const d = -(7 + (i >> 1) * 7 + (i & 1) * 3.5); k.reset(this.track, d, (i & 1 ? 1 : -1) * this.track.half * .36); k.dist = d; });
    this.items = o.mode === 'item' ? new SK.Items(this, o.group || null, this.seed + 9) : null; this.input = { steer: 0, throttle: 0, brake: 0, drift: false }; this.rank();
  }
  emit(k, name, data) { this.listener(k, name, data); }
  useNitro(k) { if (this.state !== 'count' && k.nitro > 0 && k.spin <= 0) { k.nitro--; k.boost(C.PHYS.nitroDuration, 'nitro'); this.emit(k, 'boost'); return true; } return false; }
  action(k) { if (this.state !== 'race' || k.finish || k.spin > 0) return; if (this.mode === 'speed') this.useNitro(k); else if (k.items.length) this.items.use(k); }
  rank() { [...this.karts].sort((a, b) => (a.finish || 1e9) - (b.finish || 1e9) || b.dist - a.dist).forEach((k, i) => k.rank = i + 1); }
  step(dt) {
    if (this.state === 'count') {
      const a = Math.ceil(this.count - .6); this.count -= dt; const b = Math.ceil(this.count - .6);
      if (b < a && b >= 0) this.emit(this.player, 'count', b);
      // 스타트 부스터 타이밍 체크: GO 직전 0.35초 내 가속/부스터 홀드
      if (this.count <= 0.95 && this.count > 0.55 && ((this.input.throttle > 0 && !this.autoGas) || this.startAct)) this.startReady = true;
      if (this.count <= .6) {
        this.state = 'race';
        if (this.startReady) { this.startReady = false; this.player.boost(C.PHYS.startBoostTime, 'start'); this.emit(this.player, 'startBoost'); }
      } else { for (const k of this.karts) { k.px = k.x; k.pz = k.z; k.ph = k.h; } return; }
    }
    this.time += dt; const T = this.track, P = C.PHYS;
    for (const k of this.karts) {
      const auto = !k.isPlayer || k.finish || this.auto, inp = auto ? k.driver.think(k, this, dt) : this.input;
      // 드래프트(슬립스트림): 스피드전, 앞 카트 뒤 3~16m · 좌우 2.6m · 0.9초 유지 → +8%
      if (this.mode === 'speed' && !k.finish && k.v > 22) {
        const behind = this.karts.some(o => o !== k && !o.finish && o.dist - k.dist >= P.draftMin && o.dist - k.dist <= P.draftMax && Math.abs(o.lat - k.lat) <= P.draftLat);
        const wasDraft = k.drafting;
        k.draftT = behind ? Math.min(P.draftHold + 0.5, (k.draftT || 0) + dt) : Math.max(0, (k.draftT || 0) - dt * 1.5);
        k.drafting = k.draftT >= P.draftHold;
        if (k.drafting && !wasDraft) this.emit(k, 'draft');
      } else { k.draftT = 0; k.drafting = false; }
      k.step(dt, inp, this);
      // 부스터 패드 체크
      if (T.pads && k.padCd <= 0 && !k.finish) {
        for (const pd of T.pads) {
          const dx = k.x - pd.x, dz = k.z - pd.z;
          if (dx * dx + dz * dz < 16) { k.padCd = P.padCooldown; k.boost(P.padBoostTime, 'pad'); this.emit(k, 'pad'); break; }
        }
      }
      // 역주행 랩 인정 방지 (!k.wrong && k.v > 0)
      const lap = Math.floor(k.dist / T.L);
      if (lap > k.lap && !k.finish && !k.wrong && k.v > 0) {
        const over = (k.dist - lap * T.L) / Math.max(5, k.v), t = this.time - over;
        k.laps.push(t - k.lapStart); k.lapStart = t; k.lap = lap;
        if (lap >= C.LAPS) { k.finish = t; this.rank(); this.emit(k, 'finish'); if (k.isPlayer) this.state = 'finish'; } else this.emit(k, 'lap', lap + 1);
      }
    }
    // 카트끼리 충돌: 법선 충격량 교환 (반발계수 e=0.4)
    for (let i = 0; i < this.karts.length; i++) for (let j = i + 1; j < this.karts.length; j++) {
      const a = this.karts[i], b = this.karts[j], dx = b.x - a.x, dz = b.z - a.z, d = Math.hypot(dx, dz);
      if (d < 2.35 && d > .01) {
        const q = (2.35 - d) / 2, nx = dx / d, nz = dz / d; if (Math.abs(a.y - b.y) > 1.6) continue; // 점프로 머리 위를 지나감
        a.x -= nx * q; a.z -= nz * q; b.x += nx * q; b.z += nz * q;
        const avx = Math.sin(a.m) * a.v, avz = Math.cos(a.m) * a.v, bvx = Math.sin(b.m) * b.v, bvz = Math.cos(b.m) * b.v;
        const rvn = (bvx - avx) * nx + (bvz - avz) * nz;
        if (rvn < 0) {
          const jImp = -(1 + P.kartRestitution) * rvn * 0.5;
          const nvax = avx - jImp * nx, nvaz = avz - jImp * nz, nvbx = bvx + jImp * nx, nvbz = bvz + jImp * nz;
          a.v = Math.max(0, Math.hypot(nvax, nvaz)); b.v = Math.max(0, Math.hypot(nvbx, nvbz));
          if (a.v > 2) a.m = Math.atan2(nvax, nvaz); if (b.v > 2) b.m = Math.atan2(nvbx, nvbz);
          if (a.bump <= 0 && b.bump <= 0 && -rvn > 2.5) { a.bump = b.bump = .35; this.emit(a.isPlayer ? a : b, 'bumpk', Math.min(1, -rvn / 18)); }
        }
      }
    }
    if (this.items) this.items.step(dt); this.rank();
  }
  results() { return [...this.karts].sort((a, b) => a.rank - b.rank).map(k => ({ k, rank: k.rank, time: k.finish || this.time + (C.LAPS * this.track.L - k.dist) / Math.max(15, k.dist / Math.max(1, this.time)), guess: !k.finish, best: k.laps.length ? Math.min(...k.laps) : null })); }
};
/* 화면 없이 끝까지 달려 보는 점검 */
SK.simulate = (trackId, level, mode, rivals = 3, seed = 3) => {
  const ev = {}, r = new SK.Race({ track: SK.makeTrack(SK.TRACKS.find(t => t.id === trackId)), level, mode, rivals, color: SK.COLORS[0].hex, char: 'tofu', auto: true, seed, listener: (k, n) => { ev[n] = (ev[n] || 0) + 1; } });
  let n = 0; while (r.karts.some(k => !k.finish) && n++ < 60 * 400) r.step(DT); return { ok: r.karts.every(k => k.finish), race: r, ev, res: r.results() };
};

/* ============ 게임 ============ */
const G = SK.game = {
  state: 'menu', keys: {}, touch: { steer: 0, drift: false, brake: false }, isTouch: false, q: 0, fps: 60, shake: 0, camH: 0, fov: C.CAM.fov,
  init() {
    const o = this.opt = Object.assign({ mode: 'speed', track: 'coast', level: 'normal', rivals: 3, color: 'red', char: 'sprout', mute: false, bgmMute: false, haptic: true }, SK.store.data.opt);
    SK.audio.muted = o.mute; SK.audio.bgmMuted = o.bgmMute; this.canvas = document.getElementById('view');
    try { this.r = new THREE.WebGLRenderer({ canvas: this.canvas, antialias: true, powerPreference: 'high-performance' }); } catch (e) { SK.log('3차원 화면을 열지 못함'); document.getElementById('nogl').hidden = false; return; }
    this.r.shadowMap.enabled = true; this.r.shadowMap.type = THREE.PCFShadowMap; this.scene = new THREE.Scene(); this.cam = new THREE.PerspectiveCamera(60, 1, .5, 1500); this.look = new THREE.Vector3();
    this.canvas.addEventListener('webglcontextlost', e => { e.preventDefault(); SK.log('3차원 화면이 끊김'); this.pause(true); });
    this.setTouch(matchMedia('(pointer: coarse)').matches); this.resize(); addEventListener('resize', () => this.resize()); addEventListener('orientationchange', () => setTimeout(() => this.resize(), 200));
    this.bind(); this.loadTrack(o.track); SK.ui.init(); this.menu(); this.last = performance.now(); SK.log('시작 ' + C.VERSION); requestAnimationFrame(t => this.frame(t));
  },
  saveOpt() { SK.store.data.opt = this.opt; SK.store.save(); },
  setTouch(v) { this.isTouch = v; document.body.classList.toggle('touch', v); },
  /* 휴대폰을 세로로 들어도 화면을 돌려 항상 가로로 보여 줌 */
  resize() {
    const w = innerWidth, h = innerHeight, rot = this.rot = this.isTouch && h > w, app = document.getElementById('app'); this.W = rot ? h : w; this.H = rot ? w : h;
    app.style.width = this.W + 'px'; app.style.height = this.H + 'px'; app.style.transform = rot ? `translateX(${w}px) rotate(90deg)` : '';
    /* 카메라 구멍·아래 막대를 피해 글자와 단추를 안쪽에 놓음 */
    const q = getComputedStyle(document.getElementById('safe')), v = n => parseFloat(q['padding' + n]) || 0, [T, R, B, L] = [v('Top'), v('Right'), v('Bottom'), v('Left')], ui = document.getElementById('ui').style;
    [ui.top, ui.right, ui.bottom, ui.left] = (rot ? [R, B, L, T] : [T, R, B, L]).map(x => x + 'px'); if (!this.r) return;
    const base = Math.min(devicePixelRatio || 1, this.isTouch ? 1.75 : 2); this.pr = Math.max(.6, base * [1, .8, .62, .62][this.q]); this.r.setPixelRatio(this.pr); this.r.setSize(this.W, this.H, false); this.r.shadowMap.enabled = this.q < 3; if (this.world) this.world.sun.castShadow = this.q < 3; this.cam.aspect = this.W / this.H; this.cam.updateProjectionMatrix();
    const l = document.getElementById('lines'); l.width = 480; l.height = Math.round(480 * this.H / this.W);
  },
  loadTrack(id) {
    if (this.track && this.track.def.id === id) return; this.clearRace(); if (this.world) this.world.dispose(); if (this.fx) this.fx.dispose();
    this.track = SK.makeTrack(SK.TRACKS.find(t => t.id === id) || SK.TRACKS[0]); this.world = SK.buildWorld(this.track, this.scene); this.fx = new SK.Effects(this.scene, this.world.night); this.world.sun.castShadow = this.q < 3; SK.log('트랙 준비: ' + this.track.def.name + ' ' + Math.round(this.track.L) + 'm');
  },
  colorHex() { return SK.COLORS.find(c => c.id === this.opt.color).hex; },
  clearRace() { if (this.race) { for (const k of this.race.karts) { this.scene.remove(k.mesh); k.mesh.userData.dispose(); } this.scene.remove(this.race.group); this.race = null; } if (this.show) { this.scene.remove(this.show.mesh); this.show.mesh.userData.dispose(); this.show = null; } },
  /* 시작 화면: 고른 카트를 보여 줌 */
  menu() { this.state = 'menu'; this.wake(false); this.loadTrack(this.opt.track); this.clearRace(); SK.audio.stopLoops(); this.showroom(); SK.ui.show('menu'); },
  showroom() { if (this.show) { this.scene.remove(this.show.mesh); this.show.mesh.userData.dispose(); } const k = new SK.Kart({}); k.reset(this.track, 11, 0); k.mesh = SK.makeKartMesh(this.colorHex(), this.opt.char); this.scene.add(k.mesh); this.show = k; },
  start() {
    SK.audio.init(); if (document.activeElement) document.activeElement.blur(); this.saveOpt(); this.loadTrack(this.opt.track); this.clearRace(); this.fx.dispose(); this.fx = new SK.Effects(this.scene, this.world.night); const o = this.opt, group = new THREE.Group(); this.scene.add(group);
    this.race = new SK.Race({ track: this.track, mode: o.mode, level: o.level, rivals: o.rivals, color: this.colorHex(), char: o.char, group, auto: this.auto, listener: (k, n, d) => this.on(k, n, d) });
    for (const k of this.race.karts) { k.mesh = SK.makeKartMesh(k.color, k.char, k.isPlayer ? null : k.name); this.scene.add(k.mesh); }
    this.acc = 0; this.keys = {}; this.touch = { steer: 0, drift: false, brake: false }; this.camH = this.race.player.h; this.camY = this.race.player.y; this.fov = C.CAM.fov; this.state = 'race'; this.endT = 0; SK.audio.startLoops(); SK.audio.startBGM(this.world.night, this.track.def.theme); SK.ui.show('hud'); SK.ui.startRace(this.race); this.wake(true); if (this.isTouch) this.fullscreen(true);
    SK.log(`경기 시작: ${this.track.def.name}, ${o.mode === 'speed' ? '스피드전' : '아이템전'}, 경쟁 ${o.rivals}대`);
  },
  fullscreen(only) { try { const d = document, e = d.documentElement; if (!d.fullscreenElement) { const p = e.requestFullscreen && e.requestFullscreen(); if (p) p.then(() => screen.orientation && screen.orientation.lock && screen.orientation.lock('landscape').catch(() => {})).catch(() => {}); } else if (!only) d.exitFullscreen(); } catch (e) { } },
  wake(on) { try { if (on && navigator.wakeLock) navigator.wakeLock.request('screen').then(l => this.wl = l).catch(() => {}); else if (this.wl) { this.wl.release(); this.wl = null; } } catch (e) { } },
  pause(p) { if (p && this.state === 'race') { this.state = 'paused'; this.keys = {}; this.touch.steer = 0; this.touch.drift = false; SK.audio.hold(true); SK.ui.show('pause'); } else if (!p && this.state === 'paused') { this.state = 'race'; this.acc = 0; SK.audio.hold(false); this.last = performance.now(); SK.ui.show('hud'); if (document.activeElement) document.activeElement.blur(); } },
  buzz(p) { if (this.opt.haptic && this.isTouch && navigator.vibrate) try { navigator.vibrate(p); } catch (e) { } },
  action() { if (this.state === 'race' && this.race) { if (this.race.state === 'count') { this.race.startAct = true; } else this.race.action(this.race.player); } },
  /* 휴대폰: 드리프트를 뗀 직후 드리프트 단추를 다시 톡 치면 순간 부스터 */
  tapInstant() { const p = this.state === 'race' && this.race.state === 'race' ? this.race.player : null; if (!p || !p.instantReady || p.instantWinT <= 0) return false; p.accelPrev = 0; return true; },
  resetKart() { if (this.state === 'race' && this.race.state === 'race') this.race.player.respawn(this.race); },

  /* 경기 중 일어난 일 → 소리·효과·안내 */
  on(k, n, d) {
    const me = this.race ? this.race.player : k, mine = k === me, a = SK.audio, fx = this.fx; fx.floor = k.y; const near = Math.hypot(k.x - me.x, k.z - me.z) < 45;
    if (mine && !['use', 'finish', 'count', 'lap', 'box', 'drift'].includes(n)) a.play(n); else if (near && ['blast', 'boost', 'slip'].includes(n) && !mine) a.play(n === 'boost' ? 'mini' : n);
    if (n === 'blast') { fx.blast(k.x, k.z); if (mine) { this.shake = 1; this.buzz([60, 40, 90]); } }
    else if (n === 'block') fx.burst(k.x, k.z, [0x59f0ff, 0xffffff], 26, 14);
    else if (n === 'box' && near) fx.burst(d.x, d.z, [0xffcf3f, 0xff7a45, 0xffffff], 18, 13, 1.4);
    else if (n === 'wall') { fx.burst(k.x, k.z, [0xffd36b, 0xffffff], 12, 11, .6); if (mine) { this.shake = Math.max(this.shake, .3 + (d || .5) * .35); this.buzz(30); } }
    else if ((n === 'boost' || n === 'startBoost' || n === 'pad') && near) { fx.burst(k.x - Math.sin(k.h) * 2.4, k.z - Math.cos(k.h) * 2.4, [0x2f9bff, 0x35f0ff, 0xffffff], 18, 13, .8); if (mine) { this.shake = Math.max(this.shake, .38); this.buzz(50); } }
    else if (n === 'instant' && near) { fx.burst(k.x - Math.sin(k.h) * 2.2, k.z - Math.cos(k.h) * 2.2, [0xffd23f, 0xff8a2a, 0xffffff], 14, 12, .7); if (mine) { this.shake = Math.max(this.shake, .22); this.buzz(28); } }
    else if (n === 'land' && near) { for (let i = 0; i < 14; i++) { fx.smoke.floor = k.y; fx.smoke.add(k.x + (Math.random() - .5) * 2.4, k.y + .3, k.z + (Math.random() - .5) * 2.4, (Math.random() - .5) * 9 + Math.sin(k.m) * k.v * .4, 1.5, (Math.random() - .5) * 9 + Math.cos(k.m) * k.v * .4, .6, 1, 0xf0d9b0, 3, 0, .55); } if (mine) { this.shake = Math.max(this.shake, Math.min(.6, .25 + d * .35)); this.buzz(28); if (d > .6) SK.ui.toast('점프! ' + d.toFixed(1) + '초'); } }
    else if (n === 'respawn') fx.burst(k.x, k.z, [0xffffff, 0xffd23f], 18, 9);
    if (!mine) { if (n === 'finish') SK.ui.toast(k.name + ' 완주'); return; }
    if (n === 'jump') this.buzz(12); if (n === 'mini' || n === 'hop') this.buzz(16); if (n === 'slip') this.buzz([30, 30, 30]); if (n === 'charge1' || n === 'charge2') this.buzz(10);
    if (n === 'instant') { SK.ui.toast(d > 1 ? `순간 부스터! ×${d}` : '순간 부스터!'); return; }
    const say = { warn: '미사일이 쫓아와요!', ufoWarn: '우주선 접근!', block: '실드로 막았다!', respawn: '코스로 복귀', nitroReady: '니트로 충전!', slow: '우주선에 붙잡힘!', startBoost: '스타트 부스터!!', pad: '부스터 패드!', draft: '드래프트 가속!' }[n]; if (say) SK.ui.toast(say, n === 'warn' || n === 'ufoWarn' || n === 'slow');
    if (n === 'count') { SK.ui.count(d); a.play(d ? 'count' : 'go'); this.buzz(d ? 20 : 60); }
    if (n === 'lap') { const last = d === C.LAPS; a.play(last ? 'finalLap' : 'lap'); SK.ui.toast((last ? '마지막 바퀴! ' : d + '바퀴째 ') + U.time(k.laps[k.laps.length - 1])); }
    if (n === 'finish') { a.play(k.rank === 1 ? 'win' : 'done'); this.buzz([80, 60, 160]); SK.ui.big(k.rank === 1 ? '1위 완주!' : '완주!'); for (let i = 0; i < 4; i++) fx.burst(k.x + (Math.random() - .5) * 10, k.z + (Math.random() - .5) * 10, SK.COLORS.map(c => c.hex), 40, 24, 3); this.endT = 3; this.record(k); }
  },
  recKey() { return this.opt.track + '_' + this.opt.mode; },
  record(k) { const b = SK.store.data.best, q = b[this.recKey()] || {}, best = Math.min(...k.laps); this.newTotal = !this.auto && (!q.total || k.finish < q.total); this.newLap = !this.auto && (!q.lap || best < q.lap); this.oldBest = q.total; if (this.auto) return; b[this.recKey()] = { total: this.newTotal ? k.finish : q.total, lap: this.newLap ? best : q.lap }; SK.log('완주 ' + U.time(k.finish) + (SK.store.save() ? '' : ' (기록 저장 실패)')); },

  bind() {
    const map = { ArrowLeft: 'l', KeyA: 'l', ArrowRight: 'r', KeyD: 'r', ArrowUp: 'u', KeyW: 'u', ArrowDown: 'd', KeyS: 'd', ShiftLeft: 'shift', ShiftRight: 'shift', Space: 'act', ControlLeft: 'act', ControlRight: 'act' };
    addEventListener('keydown', e => {
      if (e.target.tagName === 'INPUT') return; if (e.code === 'Escape' || e.code === 'KeyP') { if (this.state === 'race') this.pause(true); else if (this.state === 'paused') this.pause(false); else if (this.state === 'result') this.menu(); return; }
      if (this.state === 'result' && !e.repeat && e.code === 'Enter') { e.preventDefault(); this.start(); return; }
      if (this.state !== 'race') return; const k = map[e.code]; if (k) { e.preventDefault(); if (k === 'act' && !e.repeat) this.action(); this.keys[k] = true; if (this.isTouch) { this.setTouch(false); this.resize(); } } if (e.code === 'KeyR' && !e.ctrlKey && !e.metaKey && !e.repeat) this.resetKart(); if (e.code === 'KeyM' && !e.repeat) SK.ui.toggleMute();
    });
    addEventListener('keyup', e => { const k = map[e.code]; if (k) this.keys[k] = false; }); addEventListener('blur', () => { this.keys = {}; this.touch.steer = 0; this.touch.drift = false; });
    document.addEventListener('visibilitychange', () => { if (document.hidden) this.pause(true); }); addEventListener('touchstart', () => { if (!this.isTouch) { this.setTouch(true); this.resize(); } }, { passive: true });
    addEventListener('beforeunload', e => { if (this.state === 'race' && this.race && this.race.state === 'race') { e.preventDefault(); e.returnValue = ''; } }); document.addEventListener('contextmenu', e => e.preventDefault()); document.addEventListener('gesturestart', e => e.preventDefault());
  },
  readInput() { const k = this.keys, t = this.touch, i = this.race.input; this.race.autoGas = this.isTouch && !k.u; // 자동 가속은 스타트 부스터로 치지 않음
    i.steer = U.clamp((k.r ? 1 : 0) - (k.l ? 1 : 0) + t.steer, -1, 1); i.brake = k.d || t.brake ? 1 : 0; i.throttle = k.u || (this.isTouch && !i.brake) ? 1 : 0; i.drift = !!(k.shift || t.drift); },

  frame(now) {
    requestAnimationFrame(t => this.frame(t)); let dt = Math.min(.1, (now - this.last) / 1000); this.last = now; if (dt <= 0) return; this.fps += (1 / dt - this.fps) * .05; this.tune(dt); this.tick(dt);
  },
  tick(dt) {
    const run = this.state === 'race' || this.state === 'result'; this.t = (this.t || 0) + dt; let a = 1;
    if (this.race && run) { this.readInput(); this.acc += dt; let n = 0; while (this.acc >= DT && n++ < 7) { this.race.step(DT); this.acc -= DT; } if (n > 6) this.acc = 0; a = this.acc / DT; if (this.endT > 0 && (this.endT -= dt) <= 0) { this.state = 'result'; SK.ui.results(this.race); } }
    const vdt = this.state === 'paused' ? 0 : dt, ks = this.race ? this.race.karts : this.show ? [this.show] : []; for (const k of ks) k.mesh.userData.update(k, vdt, a, this.cam); if (this.race && this.race.items) this.race.items.draw(this.t);
    if (this.state !== 'paused') this.camera(dt);
    /* 카메라에 바짝 붙은 카트는 앞을 가리지 않게 숨김 */
    const f = ks[ks.length - 1]; if (this.race) for (const k of ks) if (k !== f) { const d = k.mesh.position.distanceTo(this.cam.position); k.mesh.visible = d > 4.2; if (k.mesh.userData.tag) k.mesh.userData.tag.visible = d > 9; }
    if (vdt > 0) this.fx.streaks(f, this.race && this.state === 'race' ? (this.fast || 0) * C.CAM.wind : 0); this.fx.update(vdt, ks, f, this.H * this.pr / (2 * Math.tan(this.cam.fov * Math.PI / 360))); this.world.update(vdt, this.cam, f.mesh.position); this.r.render(this.scene, this.cam);
    if (this.race) { const p = this.race.player; SK.audio.drive(p, this.state === 'race'); SK.ui.hud(this.race); const fast = this.state !== 'race' ? 0 : p.boostT > 0 ? (p.boostKind === 'mini' ? .7 : p.boostKind === 'instant' ? .85 : 1) : Math.max(p.drafting ? .55 : 0, U.clamp((p.kmh - 120) / 130, 0, .46)); this.fast = (this.fast || 0) + (fast - (this.fast || 0)) * Math.min(1, dt * 6); SK.drawLines(document.getElementById('lines'), this.fast * C.CAM.lines); }
  },
  camera(dt) {
    const c = this.cam, K = C.CAM, D = this;
    if (!this.race) { const k = this.show, p = k.mesh.position, h = k.h + .55 + Math.sin(this.t * .35) * .32, d = 9.6; c.position.set(p.x + Math.sin(h) * d, p.y + 2.9, p.z + Math.cos(h) * d); const rx = Math.cos(h), rz = -Math.sin(h); this.look.set(p.x - rx * 2.5, p.y - .15, p.z - rz * 2.5); c.fov = 42; c.updateProjectionMatrix(); c.lookAt(this.look); return; }
    const k = this.race.player, p = k.mesh.position;
    if (k.finish) { const h = k.h + Math.PI * .8 + (this.t * .25); c.position.lerp(new THREE.Vector3(p.x + Math.sin(h) * 9, p.y + 3.6, p.z + Math.cos(h) * 9), Math.min(1, dt * 3)); this.look.lerp(new THREE.Vector3(p.x, p.y + 1.2, p.z), Math.min(1, dt * 12)); this.fov += (58 - this.fov) * dt * 3; c.fov = this.fov; c.updateProjectionMatrix(); c.lookAt(this.look); return; }
    const goal = k.v < -1 ? k.h : k.m + k.slip * .28; this.camH += U.ang(goal - this.camH) * Math.min(1, dt * K.follow); const sn = Math.sin(this.camH), cs = Math.cos(this.camH), sp = U.clamp(k.v / 50, 0, 1.35), back = K.dist + sp * .3 + (k.boostT > 0 ? .9 : 0); this.back = (this.back || back) + (back - (this.back || back)) * Math.min(1, dt * 4);
    const intro = this.race.state === 'count' ? U.clamp((this.race.count - .8) / 2.6, 0, 1) : 0, e = intro * intro, h2 = this.camH + e * 2.4; this.shake = Math.max(0, this.shake - dt * 2.2); const s = this.shake * this.shake * .8 + (k.boostT > 0 ? .035 : 0), q = () => (Math.random() - .5) * s;
    if (this.track.hilly) this.camY += (p.y - this.camY) * Math.min(1, dt * (k.air ? 6 : 12)); else this.camY = 0; const Y = this.camY, tilt = this.track.hilly ? U.clamp(k.incline, -.14, .14) : 0; this.tilt = (this.tilt || 0) + (tilt - (this.tilt || 0)) * Math.min(1, dt * 5); const high = K.height - (K.lowAtSpeed || 0) * Math.min(1, sp);
    c.position.set(p.x - Math.sin(h2) * (this.back + e * 3) + q(), Y + high - this.tilt * this.back * .55 + e * 3 + q(), p.z - Math.cos(h2) * (this.back + e * 3) + q()); this.look.set(p.x + sn * K.lookAhead * (1 - e), Y + 1.35 + this.tilt * K.lookAhead, p.z + cs * K.lookAhead * (1 - e));
    const f = K.fov + Math.min(1, sp) * (K.speedFovAdd || 8) + (k.boostT > 0 ? (k.boostKind === 'mini' ? 7 : 13) : 0);
    this.fov += (f - this.fov) * Math.min(1, dt * (f > this.fov ? 7 : 2.5)); c.fov = this.fov; c.updateProjectionMatrix(); c.lookAt(this.look);
  },
  /* 느린 기기에서는 화질을 자동으로 낮춤 */
  tune(dt) { if (this.lockQ || this.state !== 'race') { this.ft = this.fn = 0; return; } this.ft = (this.ft || 0) + dt; this.fn = (this.fn || 0) + 1; if (this.ft > 3) { const f = this.fn / this.ft; if (f < 42 && this.q < 3) { this.q++; this.resize(); SK.log('화질 자동 조절 ' + this.q + '단계 (초당 ' + f.toFixed(0) + '장)'); } this.ft = this.fn = 0; } },
};
const go = () => G.init();
if (document.fonts && document.fonts.load) Promise.race([document.fonts.load('40px "BHS"', '스피드'), new Promise(r => setTimeout(r, 1500))]).then(go, go); else go();
})();
