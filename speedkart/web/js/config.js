/* ============================================================
   스피드 카트 - 설정값 모음
   조작감·속도감은 이 파일의 숫자만 바꾸면 됩니다.
   ============================================================ */
window.SK = window.SK || {};

SK.CFG = {
  VERSION: '0.1.5',
  LAPS: 3,

  /* ---------- 주행 물리 (가장 자주 바꾸는 값) ---------- */
  PHYS: {
    // 속도 (시속 km)
    maxSpeedKmh: 180,        // 평소 최고속도
    boostSpeedKmh: 244,      // 니트로·아이템 부스터 최고속도
    padSpeedKmh: 236,        // 부스터 패드 최고속도
    instantSpeedKmh: 224,    // 순간 부스터(순부) 최고속도
    miniSpeedKmh: 214,       // 미니 터보 최고속도
    offroadKmh: 82,          // 길 밖 최고속도
    reverseKmh: 38,          // 후진 최고속도

    // 가속·감속 (초당 m/s)
    accel: 29,               // 가속도
    boostAccel: 48,          // 부스터 때 더해지는 가속도
    brake: 50,               // 제동
    coast: 9,                // 아무것도 안 누를 때 감속
    overDecel: 13,           // 부스터가 끝난 뒤 원래 속도로 돌아오는 빠르기
    offDecel: 42,            // 길 밖 감속

    // 회전 (초당 라디안)
    turnRate: 0.98,          // 평소 회전
    steerResponse: 11.5,     // 핸들 반응 빠르기 (클수록 즉각적)

    // 드리프트 & 호핑
    driftMaxAngleDeg: 35,    // 차체가 꺾이는 최대 각도
    driftTurnRate: 1.44,     // 드리프트 회전 빠르기
    driftMinKmh: 60,         // 이 속도 이상에서만 드리프트 시작
    driftSpeedKeep: 0.95,    // 드리프트 중 최고속도 비율
    slipResponse: 6.5,       // 차체가 미끄러져 들어가는 빠르기
    hopHeight: 0.30,         // 드리프트 시작 호핑 높이(m)
    hopTime: 0.22,           // 호핑 시간(초)

    // 미니 터보 & 순간 부스터 (순부)
    miniBlueHold: 0.55,  miniBlueTime: 0.5,
    miniOrangeHold: 1.25, miniOrangeTime: 0.9,
    instantHold: 0.40,   instantWin: 0.35, instantTime: 0.58,

    // 스타트 부스터 · 부스터 패드 · 드래프트
    startBoostTime: 1.2,
    padBoostTime: 0.85,
    padCooldown: 1.5,
    draftMin: 3, draftMax: 16, draftLat: 2.6, draftHold: 0.9, draftBonus: 0.08,

    // 충돌 반발 계수 (법선/접선 분리)
    wallRestitution: 0.25,
    kartRestitution: 0.40,

    // 니트로 부스터
    nitroDuration: 2.5,      // 지속 시간(초)
    nitroFillSec: 2.8,       // 최대 각도로 드리프트할 때 한 개 채우는 시간(초)
    nitroMax: 2,             // 저장 개수

    // 코스 복귀
    // 오르막·점프 (높이가 있는 트랙에서만)
    gravity: 34,             // 떨어지는 빠르기
    slopeEffect: 0.7,        // 오르막 감속·내리막 가속 정도
    slopeMax: 0.07,          // 그 최대 비율
    airSteer: 0.45,          // 공중에서 방향이 듣는 정도

    outSeconds: 2,           // 크게 벗어나거나 거꾸로 갈 때 복귀까지 시간
  },

  /* ---------- 아이템 ---------- */
  ITEM: {
    slots: 2,
    boxRespawn: 4,
    spinTime: 1.1,           // 바나나에 미끄러지는 시간
    hitTime: 1.35,           // 미사일에 맞았을 때
    missileSpeed: 88,        // 미사일 속도 (m/s)
    shieldTime: 6,
    boostTime: 1.8,
    ufoTime: 3, ufoSlow: 0.55,
  },

  /* ---------- 경쟁 카트 난이도 ---------- */
  AI: {
    easy:   { name: '쉬움',   speed: 0.84, nitroDelay: [4, 8],  itemDelay: [3, 6],   drift: 0.45, wobble: 1.2, rubber: 0.05 },
    normal: { name: '보통',   speed: 0.93, nitroDelay: [1.5, 4], itemDelay: [1.5, 4], drift: 0.8,  wobble: 0.7, rubber: 0.05 },
    hard:   { name: '어려움', speed: 1.0,  nitroDelay: [0.2, 1], itemDelay: [0.6, 2], drift: 1,    wobble: 0.3, rubber: 0.03 },
  },

  /* ---------- 카메라 ---------- */
  CAM: { dist: 7.4, height: 3.45, lowAtSpeed: 0.6, lookAhead: 7.5, fov: 62, speedFovAdd: 13, lines: 1, wind: 1, boostFov: 80, follow: 7.4 },
};

/* 카트 색상과 캐릭터 (모두 새로 만든 디자인) */
SK.COLORS = [
  { id: 'red',    name: '토마토', hex: 0xff4b3e },
  { id: 'yellow', name: '레몬',   hex: 0xffc400 },
  { id: 'blue',   name: '바다',   hex: 0x1f7bff },
  { id: 'mint',   name: '민트',   hex: 0x16c79a },
  { id: 'purple', name: '포도',   hex: 0x8b4dff },
  { id: 'pink',   name: '복숭아', hex: 0xff6fae },
];
SK.CHARS = [
  { id: 'sprout', name: '새싹이' },
  { id: 'tofu',   name: '두부' },
  { id: 'cat',    name: '냥이' },
  { id: 'star',   name: '별똥이' },
];

/* 공통 도구 */
SK.U = {
  clamp: (v, a, b) => v < a ? a : v > b ? b : v,
  lerp: (a, b, t) => a + (b - a) * t,
  ang: a => { while (a > Math.PI) a -= Math.PI * 2; while (a < -Math.PI) a += Math.PI * 2; return a; },
  rng(seed) { let s = seed >>> 0; return () => { s = (s + 0x6D2B79F5) >>> 0; let t = Math.imul(s ^ s >>> 15, 1 | s); t = t + Math.imul(t ^ t >>> 7, 61 | t) ^ t; return ((t ^ t >>> 14) >>> 0) / 4294967296; }; },
  time(t) {
    if (t == null || !isFinite(t)) return '--:--.--';
    const c = Math.floor(t * 100 + 1e-6), m = Math.floor(c / 6000), s = Math.floor(c / 100) % 60;
    return m + ':' + String(s).padStart(2, '0') + '.' + String(c % 100).padStart(2, '0');
  },
  range: (r, a) => a[0] + (a[1] - a[0]) * r,
};

/* 저장소 (이 기기 안에만 저장) */
SK.store = {
  KEY: 'speedkart.v1',
  data: { opt: {}, best: {}, tune: {}, dev: null },
  load() { try { const d = JSON.parse(localStorage.getItem(this.KEY)); if (d) Object.assign(this.data, d); } catch (e) { SK.log('저장된 기록을 읽지 못함'); } },
  save() { try { localStorage.setItem(this.KEY, JSON.stringify(this.data)); return true; } catch (e) { return false; } },
};

/* 점검 기록 */
SK.logs = [];
SK.log = m => { SK.logs.push(new Date().toTimeString().slice(0, 8) + '  ' + m); if (SK.logs.length > 200) SK.logs.shift(); };
window.addEventListener('error', e => SK.log('오류: ' + e.message + ' (' + String(e.filename).split('/').pop() + ':' + e.lineno + ')'));
window.addEventListener('unhandledrejection', e => SK.log('오류: ' + (e.reason && e.reason.message || e.reason)));

SK.PHYS_DEFAULT = Object.assign({}, SK.CFG.PHYS);
SK.store.load();
Object.assign(SK.CFG.PHYS, SK.store.data.tune || {});
