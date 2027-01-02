/* ============================================================
   스피드 카트 - 설정값 모음 (0.1.9)
   조작감·속도감은 이 파일의 숫자만 바꾸면 됩니다.
   ============================================================ */
window.SK = window.SK || {};

SK.CFG = {
  VERSION: '0.1.10',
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

    // 무한 부스터 모드: 게이지가 늘 차오르고 부스터가 거의 끊이지 않음
    infiniteFillSec: 0.55,   // 한 개 차는 시간(초)
    infiniteMax: 3,          // 저장 개수
    infiniteBoostMul: 1.06,  // 부스터 최고속도 배율

    // 타격감: 강한 충돌 때 짧게 멈추는 시간(초)
    hitstopWall: 0.055,
    hitstopKart: 0.075,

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

  /* ---------- 신규 모드 ---------- */
  MODE: {
    // 유물 타임어택: 유물 상자를 먹으면 레이스 시간에서 이만큼 뺌
    relicCutMin: 1.0, relicCutMax: 2.0, relicRespawn: 5.0, relicCount: 8,
    // 서바이벌: 한 번에 탈락하는 카트 수
    survivalDrop: 1,
    // 용암 화산 간헐천
    geyser: { radius: 2.7, warn: 1.3, erupt: 1.0, period: 4.2, knockUp: 11.5, slowTime: 0.55 },
  },

  /* ---------- 경쟁 카트 난이도 ---------- */
  AI: {
    easy:   { name: '쉬움',   speed: 0.84, nitroDelay: [4, 8],  itemDelay: [3, 6],   drift: 0.45, wobble: 1.2, rubber: 0.05 },
    normal: { name: '보통',   speed: 0.93, nitroDelay: [1.5, 4], itemDelay: [1.5, 4], drift: 0.8,  wobble: 0.7, rubber: 0.05 },
    hard:   { name: '어려움', speed: 1.0,  nitroDelay: [0.2, 1], itemDelay: [0.6, 2], drift: 1,    wobble: 0.3, rubber: 0.03 },
  },

  /* ---------- 카메라 ---------- */
  /* 0.1.9: 0.1.8에서 바꿨던 카메라를 0.1.7 값 그대로 되돌림 (수평 기울기 camRoll 도 제거) */
  CAM: { dist: 7.4, height: 3.45, lowAtSpeed: 0.6, lookAhead: 7.5, fov: 62, speedFovAdd: 13, lines: 1, wind: 1, boostFov: 80, follow: 7.4, shake: 1 },

  /* ---------- 편한 운전 모드 (0.1.7) ----------
     스위치 하나로 큰 글씨·큰 버튼, 조향 보조, 자동 가속, 흔들림·히트스톱 끄기를 함께 켬.
     속도감(속도선·시야 넓힘)은 줄이되 남겨 둠 */
  EASY: {
    steerScale: 0.22,     // 고속일 때 내 조향 민감도를 줄이는 비율 (예전 0.78배는 드리프트·후진·저속에도 걸려 폐기)
    assistLat: 0.085,     // 길 옆으로 벗어난 만큼 되돌리는 조향 (라디안/조향 단위)
    assistHeading: 1.15,  // 코스 방향과 틀어진 만큼 되돌리는 조향
    assistMax: 0.5,       // 보조 조향 최대 크기 (내 조향을 완전히 덮지 않음)
    assistGive: 0.39,     // 반대 조작 중에는 내 조향의 이 비율까지만 보조가 이김
    assistDead: 0.15,     // 내 조작이 이보다 약하면 보조가 우선함
    fovScale: 0.45,       // 속도에 따른 시야각 변화 배율
    boostFov: 4,          // 부스터 때 시야각 추가 (기본 7~15 대신)
    lines: 0.65,          // 화면 위 속도선 배율
    wind: 0.5,            // 바람 줄기 배율
    showKartBob: 0,       // 차체 상하 떨림 (0 = 끔)
  },
};

/* 게임 모드 5종 */
SK.MODES = [
  { id: 'speed',    name: '스피드전',       sub: '드리프트로 니트로 충전', icon: 'bolt' },
  { id: 'item',     name: '아이템전',       sub: '상자를 먹고 역전 승부',  icon: 'box' },
  { id: 'relic',    name: '유물 타임어택',   sub: '유물 상자로 시간 단축',  icon: 'hourglass' },
  { id: 'survival', name: '서바이벌 레이스', sub: '꼴찌 탈락, 최후의 1인', icon: 'skull' },
  { id: 'infinite', name: '무한 부스터',     sub: '끊임없는 초고속 질주', icon: 'flame' },
];
SK.modeInfo = id => SK.MODES.find(m => m.id === id) || SK.MODES[0];

/* 노면(표면) 5종: 마찰·그립·최고속·감속 보정과 먼지/눈보라/불티 종류 */
SK.SURF = {
  asphalt: { id: 'asphalt', name: '아스팔트', grip: 1.00, speed: 1.00, drag: 0,  slip: 1.0,  driftTurn: 1.00, dust: null },
  ice:     { id: 'ice',     name: '빙판',     grip: 0.60, speed: 1.00, drag: 3,  slip: 2.3,  driftTurn: 0.80, dust: 'snow' },
  sand:    { id: 'sand',    name: '모래',     grip: 0.80, speed: 0.72, drag: 18, slip: 1.5,  driftTurn: 0.92, dust: 'sand' },
  cloud:   { id: 'cloud',   name: '구름',     grip: 0.92, speed: 1.05, drag: 0,  slip: 1.2,  driftTurn: 1.05, dust: 'mist' },
  lava:    { id: 'lava',    name: '용암',     grip: 0.74, speed: 0.78, drag: 22, slip: 1.6,  driftTurn: 0.90, dust: 'ember' },
};
SK.surfInfo = id => SK.SURF[id] || SK.SURF.asphalt;

/* 화질 설정 4종 */
SK.QUALITY = [
  { id: 'auto', name: '자동' },
  { id: 'low',  name: '하' },
  { id: 'mid',  name: '중' },
  { id: 'high', name: '상' },
];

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
    const c = Math.floor(Math.max(0, t) * 100 + 1e-6), m = Math.floor(c / 6000), s = Math.floor(c / 100) % 60;
    return m + ':' + String(s).padStart(2, '0') + '.' + String(c % 100).padStart(2, '0');
  },
  range: (r, a) => a[0] + (a[1] - a[0]) * r,
};

/* 저장소 (이 기기 안에만 저장) */
SK.store = {
  KEY: 'speedkart.v1',
  data: { opt: {}, best: {}, ghost: {}, tune: {}, dev: null },
  load() { try { const d = JSON.parse(localStorage.getItem(this.KEY)); if (d) Object.assign(this.data, d); } catch (e) { SK.log('저장된 기록을 읽지 못함'); } if (!this.data.ghost) this.data.ghost = {}; },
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
